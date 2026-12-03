package p.duelsEngine.duel;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.api.events.DuelEndEvent;
import p.duelsEngine.api.events.DuelStartEvent;
import p.duelsEngine.api.events.EloChangeEvent;
import p.duelsEngine.arena.Arena;
import p.duelsEngine.database.entity.DuelRecord;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.elo.EloCalculator;
import p.duelsEngine.elo.EloSettings;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.practice.PracticeDifficulty;
import p.duelsEngine.ui.CountdownBossBar;
import p.duelsEngine.ui.DuelScoreboard;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.PlayerSnapshot;
import p.duelsEngine.util.Sounds;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Núcleo del sistema de duelos. Gestiona inicio, conteo, finalización y limpieza.
 */
public class DuelManager {

    private final DuelsEngine plugin;
    private final Map<UUID, Duel> activeByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Duel> activeById = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerSnapshot> pendingRestore = new ConcurrentHashMap<>();
    private final Map<UUID, CountdownBossBar> activeBars = new ConcurrentHashMap<>();
    private final DuelScoreboard scoreboard;
    private final WinStreakTracker streakTracker = new WinStreakTracker();
    /** Último oponente registrado, para /duel rematch. */
    private final Map<UUID, UUID> lastOpponent = new ConcurrentHashMap<>();

    public DuelManager(DuelsEngine plugin) {
        this.plugin = plugin;
        this.scoreboard = new DuelScoreboard(plugin);
    }

    public DuelScoreboard scoreboard() { return scoreboard; }
    public Duel getDuel(UUID player) { return activeByPlayer.get(player); }
    public Duel duelById(UUID id) { return activeById.get(id); }
    public Collection<Duel> activeDuels() { return activeById.values(); }
    public boolean isInDuel(UUID player) {
        return activeByPlayer.containsKey(player)
                || (plugin.getTransferManager() != null && plugin.getTransferManager().isInTransit(player));
    }
    public PlayerSnapshot consumePendingRestore(UUID uuid) { return pendingRestore.remove(uuid); }
    public UUID lastOpponentOf(UUID uuid) { return lastOpponent.get(uuid); }

    public void queuePendingRestore(UUID uuid) {
        Duel duel = activeByPlayer.get(uuid);
        if (duel == null) return;
        PlayerSnapshot snap = duel.snapshots().get(uuid);
        if (snap != null) pendingRestore.put(uuid, snap);
    }

    public boolean restorePending(Player player) {
        UUID uuid = player.getUniqueId();
        PlayerSnapshot snap = pendingRestore.remove(uuid);
        if (snap == null) return false;
        Duel duel = activeByPlayer.remove(uuid);
        if (duel != null) {
            duel.removeSpectator(uuid);
            duel.snapshots().remove(uuid);
        }
        scoreboard.remove(player);
        if (plugin.getEnemyHealthBar() != null) plugin.getEnemyHealthBar().clearFor(player);
        player.removePotionEffect(PotionEffectType.GLOWING);
        snap.restore(player);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) snap.restore(player);
        });
        return true;
    }

    public boolean handleSpectatorQuit(Player viewer) {
        UUID uuid = viewer.getUniqueId();
        Duel duel = activeByPlayer.get(uuid);
        if (duel == null || !duel.spectators().contains(uuid)) return false;
        PlayerSnapshot snap = duel.snapshots().remove(uuid);
        if (snap != null) pendingRestore.put(uuid, snap);
        duel.removeSpectator(uuid);
        activeByPlayer.remove(uuid);
        scoreboard.remove(viewer);
        if (plugin.getEnemyHealthBar() != null) plugin.getEnemyHealthBar().clearFor(viewer);
        viewer.removePotionEffect(PotionEffectType.GLOWING);
        return true;
    }

    public Duel start(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                      KitType kitType, Kit predefinedKit, Arena requested) {
        return startInternal(mode, teamA, teamB, kitType, predefinedKit, requested, false);
    }

    public Duel startTransferred(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                                 KitType kitType, Kit predefinedKit, Arena requested) {
        return startInternal(mode, teamA, teamB, kitType, predefinedKit, requested, true);
    }

    private Duel startInternal(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                               KitType kitType, Kit predefinedKit, Arena requested,
                               boolean preserveTransferredLoadouts) {
        if (!canStart(mode, teamA, teamB, kitType, predefinedKit)) return null;
        teamB = safeTeam(teamB);
        Arena arena = requested;
        if (arena == null) arena = plugin.getArenaManager().claimRandomFree();
        else if (!arena.tryClaim()) arena = null;
        if (arena == null) {
            broadcast(teamA, teamB, "arena-none-available");
            return null;
        }
        removeArenaMobs(arena);

        Duel duel = new Duel(mode, arena, teamA, teamB, kitType, predefinedKit);
        activeById.put(duel.id(), duel);
        for (UUID u : duel.allParticipants()) activeByPlayer.put(u, duel);

        // Mirror kit base = inventario del primer jugador del equipo A.
        ItemSnapshotPair mirrorBase = null;
        if (kitType == KitType.MIRROR && !teamA.isEmpty()) {
            Player ch = Bukkit.getPlayer(teamA.get(0));
            if (ch != null) {
                mirrorBase = new ItemSnapshotPair(
                        cloneArr(ch.getInventory().getContents()),
                        cloneArr(ch.getInventory().getArmorContents()),
                        ch.getInventory().getItemInOffHand() == null ? null
                                : ch.getInventory().getItemInOffHand().clone());
            }
        }

        if (mode.isFreeForAll()) {
            prepareFreeForAll(duel, arena, kitType, predefinedKit, mirrorBase,
                    preserveTransferredLoadouts);
        } else {
            prepareTeam(duel, teamA, arena.spawnGroup1(), kitType, predefinedKit, mirrorBase,
                    preserveTransferredLoadouts);
            prepareTeam(duel, teamB, arena.spawnGroup2(), kitType, predefinedKit, mirrorBase,
                    preserveTransferredLoadouts);
        }

        // Sidebar por jugador
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) scoreboard.apply(duel, p);
        }

        // Notificación "¡Match encontrado!"
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            String opponentNames = mode.isFreeForAll() ? "Todos contra todos" : namesOf(duel, duel.oppositeTeam(u));
            p.showTitle(Title.title(
                    Messages.raw("<green><bold>¡Match encontrado!"),
                    Messages.raw("<gray>Vs <red>" + opponentNames),
                    Title.Times.times(
                            Duration.ofMillis(150), Duration.ofMillis(1500), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.UI_TOAST_IN, 0.8f, 1.4f);
        }

        // Registrar rivales para rematch (sólo 1v1)
        if (mode == DuelMode.ONE_V_ONE && !teamA.isEmpty() && !teamB.isEmpty()) {
            lastOpponent.put(teamA.get(0), teamB.get(0));
            lastOpponent.put(teamB.get(0), teamA.get(0));
        }

        if (plugin.getTransferManager() != null) plugin.getTransferManager().bindStartingDuel(duel);
        Bukkit.getPluginManager().callEvent(new DuelStartEvent(duel));
        if (duel.state() == DuelState.PREPARING) {
            startCountdown(duel);
        }
        return duel;
    }

    public Duel startPractice(Player player, PracticeDifficulty difficulty, KitType kitType,
                              Kit predefinedKit, Arena requested) {
        return startPracticeInternal(player, difficulty, kitType, predefinedKit, requested, false);
    }

    public Duel startPracticeTransferred(Player player, PracticeDifficulty difficulty, KitType kitType,
                                         Kit predefinedKit, Arena requested) {
        return startPracticeInternal(player, difficulty, kitType, predefinedKit, requested, true);
    }

    private Duel startPracticeInternal(Player player, PracticeDifficulty difficulty, KitType kitType,
                                       Kit predefinedKit, Arena requested,
                                       boolean preserveTransferredLoadout) {
        if (player == null || !player.isOnline() || difficulty == null || kitType == null) return null;
        if (activeByPlayer.containsKey(player.getUniqueId())) {
            Messages.send(player, "already-in-duel");
            return null;
        }
        if (kitType == KitType.PREDEFINED && predefinedKit == null) {
            Messages.sendRaw(player, "<red>No hay ningún kit predefinido disponible.");
            return null;
        }

        Arena arena = requested;
        if (arena == null) arena = plugin.getArenaManager().claimRandomFree();
        else if (!arena.tryClaim()) arena = null;
        if (arena == null) {
            Messages.send(player, "arena-none-available");
            return null;
        }
        removeArenaMobs(arena);

        UUID playerId = player.getUniqueId();
        UUID botId = UUID.randomUUID();
        ItemSnapshotPair playerItems = snapshotItems(player);
        ItemSnapshotPair botItems = preserveTransferredLoadout
                ? playerItems
                : botItems(player, kitType, predefinedKit, playerItems);

        Duel duel = new Duel(DuelMode.PRACTICE, arena, List.of(playerId), List.of(botId), kitType, predefinedKit);
        duel.setParticipantName(botId, plugin.getPracticeManager().botName(difficulty));
        activeById.put(duel.id(), duel);
        activeByPlayer.put(playerId, duel);
        activeByPlayer.put(botId, duel);

        ItemSnapshotPair mirror = kitType == KitType.MIRROR ? playerItems : null;
        if (!plugin.getPracticeManager().spawn(duel, botId, difficulty, safeSpawn(arena.spawnGroup2()),
                botItems.contents(), botItems.armor(), botItems.offhand())) {
            activeByPlayer.remove(playerId);
            activeByPlayer.remove(botId);
            activeById.remove(duel.id());
            duel.arena().release();
            return null;
        }
        preparePlayer(duel, playerId, arena.spawnGroup1(), 0, kitType, predefinedKit, mirror,
                preserveTransferredLoadout);

        scoreboard.apply(duel, player);
        player.showTitle(Title.title(
                Messages.raw("<green><bold>Práctica iniciada"),
                Messages.raw("<gray>Vs <red>" + duel.participantName(botId)
                        + " <dark_gray>| <yellow>Sin ELO"),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1500), Duration.ofMillis(300))));
        player.playSound(player.getLocation(), Sound.UI_TOAST_IN, 0.8f, 1.4f);

        if (plugin.getTransferManager() != null) plugin.getTransferManager().bindStartingDuel(duel);
        Bukkit.getPluginManager().callEvent(new DuelStartEvent(duel));
        if (duel.state() == DuelState.PREPARING) {
            startCountdown(duel);
        }
        return duel;
    }

    private boolean canStart(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                             KitType kitType, Kit predefinedKit) {
        if (mode == null || teamA == null || kitType == null) return false;
        if (mode.isFreeForAll()) {
            int total = teamA.size() + (teamB == null ? 0 : teamB.size());
            if (total < 2) return false;
        } else if (teamB == null || teamA.isEmpty() || teamB.isEmpty()) {
            return false;
        }
        if (kitType == KitType.PREDEFINED && predefinedKit == null) {
            broadcast(teamA, safeTeam(teamB), "&cNo hay ningún kit predefinido disponible.");
            return false;
        }
        Set<UUID> seen = new HashSet<>();
        for (UUID u : concat(teamA, safeTeam(teamB))) {
            if (u == null || !seen.add(u)) return false;
            Player p = Bukkit.getPlayer(u);
            if (p == null || !p.isOnline()) {
                broadcast(teamA, safeTeam(teamB), "&cTodos los jugadores deben estar conectados para iniciar el duelo.");
                return false;
            }
            if (activeByPlayer.containsKey(u)) {
                broadcast(teamA, safeTeam(teamB), "already-in-duel");
                return false;
            }
        }
        if (!mode.isFreeForAll() && mode.teamSize() > 0
                && (teamA.size() != mode.teamSize() || teamB.size() != mode.teamSize())) {
            broadcast(teamA, safeTeam(teamB), "&cEl tamaño de equipos no coincide con el modo seleccionado.");
            return false;
        }
        return true;
    }

    private List<UUID> concat(List<UUID> teamA, List<UUID> teamB) {
        List<UUID> all = new ArrayList<>(teamA);
        all.addAll(teamB);
        return all;
    }

    private List<UUID> safeTeam(List<UUID> team) {
        return team == null ? List.of() : team;
    }

    private record ItemSnapshotPair(org.bukkit.inventory.ItemStack[] contents,
                                    org.bukkit.inventory.ItemStack[] armor,
                                    org.bukkit.inventory.ItemStack offhand) {}

    private static org.bukkit.inventory.ItemStack[] cloneArr(org.bukkit.inventory.ItemStack[] src) {
        org.bukkit.inventory.ItemStack[] o = new org.bukkit.inventory.ItemStack[src.length];
        for (int i = 0; i < src.length; i++) o[i] = src[i] == null ? null : src[i].clone();
        return o;
    }

    private ItemSnapshotPair snapshotItems(Player player) {
        return new ItemSnapshotPair(
                cloneArr(player.getInventory().getContents()),
                cloneArr(player.getInventory().getArmorContents()),
                player.getInventory().getItemInOffHand() == null ? null
                        : player.getInventory().getItemInOffHand().clone());
    }

    private ItemSnapshotPair botItems(Player player, KitType kitType, Kit predefined, ItemSnapshotPair playerItems) {
        if (kitType == KitType.PREDEFINED && predefined != null) {
            var loadout = plugin.getKitManager().loadoutFor(player, predefined);
            return new ItemSnapshotPair(cloneArr(loadout.contents()), cloneArr(loadout.armor()),
                    loadout.offhand() == null ? null : loadout.offhand().clone());
        }
        return playerItems;
    }

    private ItemStack firstWeapon(ItemStack[] contents) {
        if (contents == null) return null;
        for (ItemStack item : contents) {
            if (isWeapon(item)) return item;
        }
        for (ItemStack item : contents) {
            if (item != null && !item.getType().isAir()) return item;
        }
        return null;
    }

    private boolean isWeapon(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        String type = item.getType().name();
        return type.endsWith("_SWORD") || type.endsWith("_AXE")
                || type.equals("MACE") || type.equals("TRIDENT");
    }

    private void prepareTeam(Duel duel, List<UUID> team, Location spawn,
                             KitType kitType, Kit predefined, ItemSnapshotPair mirror,
                             boolean preserveTransferredLoadouts) {
        int idx = 0;
        for (UUID uuid : team) {
            preparePlayer(duel, uuid, spawn, idx, kitType, predefined, mirror,
                    preserveTransferredLoadouts);
            idx++;
        }
    }

    private void prepareFreeForAll(Duel duel, Arena arena, KitType kitType,
                                   Kit predefined, ItemSnapshotPair mirror,
                                   boolean preserveTransferredLoadouts) {
        int idx = 0;
        for (UUID uuid : duel.allParticipants()) {
            Location spawn = (idx % 2 == 0 || arena.spawnGroup2() == null)
                    ? arena.spawnGroup1()
                    : arena.spawnGroup2();
            if (spawn == null) spawn = arena.spawnGroup2();
            preparePlayer(duel, uuid, spawn, idx / 2, kitType, predefined, mirror,
                    preserveTransferredLoadouts);
            idx++;
        }
    }

    private void preparePlayer(Duel duel, UUID uuid, Location spawn, int offsetIndex,
                               KitType kitType, Kit predefined, ItemSnapshotPair mirror,
                               boolean preserveTransferredLoadout) {
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) return;
        PlayerSnapshot snap = PlayerSnapshot.of(p);
        duel.snapshots().put(uuid, snap);
        p.setItemOnCursor(null);
        p.closeInventory();

        Location sp = safeSpawn(offsetSpawn(spawn, offsetIndex));
        if (sp != null && sp.getWorld() != null) sp.getChunk().load();
        p.teleport(sp);
        p.setGameMode(GameMode.SURVIVAL);
        var maxHealth = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        if (maxHealth != null) p.setHealth(maxHealth.getValue());
        p.setFoodLevel(20);
        p.setSaturation(10f);
        p.setFireTicks(0);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));

        switch (kitType) {
            case PREDEFINED -> {
                if (!preserveTransferredLoadout && predefined != null) {
                    plugin.getKitManager().applyTo(p, predefined);
                }
            }
            case MIRROR -> {
                if (mirror != null) {
                    p.getInventory().clear();
                    p.getInventory().setArmorContents(new org.bukkit.inventory.ItemStack[4]);
                    p.getInventory().setContents(cloneArr(mirror.contents()));
                    p.getInventory().setArmorContents(cloneArr(mirror.armor()));
                    if (mirror.offhand() != null) p.getInventory().setItemInOffHand(mirror.offhand().clone());
                }
            }
            case CURRENT -> { /* mantiene su inventario */ }
        }
        p.updateInventory();
    }

    private Location offsetSpawn(Location spawn, int index) {
        if (spawn == null) return null;
        int[][] offsets = {
                {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {1, 1}, {-1, 1}, {1, -1}, {-1, -1}
        };
        int[] offset = offsets[index % offsets.length];
        Location loc = spawn.clone().add(offset[0], 0, offset[1]);
        loc.setYaw(spawn.getYaw());
        loc.setPitch(spawn.getPitch());
        return loc;
    }

    /** Encuentra una ubicación segura cercana si la propuesta tiene bloque sólido. */
    private Location safeSpawn(Location proposed) {
        if (proposed == null || proposed.getWorld() == null) return proposed;
        Location loc = proposed.clone();
        for (int dy = 0; dy < 8; dy++) {
            Location feet = loc.clone().add(0, dy, 0);
            Location head = feet.clone().add(0, 1, 0);
            if (feet.getBlock().isPassable() && head.getBlock().isPassable()) return feet;
        }
        return proposed;
    }

    private void removeArenaMobs(Arena arena) {
        if (!plugin.getConfig().getBoolean("arenas.prevent-mob-spawns", true)) return;
        arena.world().getEntitiesByClass(org.bukkit.entity.Mob.class).forEach(entity -> {
            if (arena.contains(entity.getLocation())) entity.remove();
        });
    }

    private void startCountdown(Duel duel) {
        duel.setState(DuelState.COUNTDOWN);
        int seconds = plugin.getConfig().getInt("duel.countdown-seconds", 5);
        CountdownBossBar bar = new CountdownBossBar(duel);
        activeBars.put(duel.id(), bar);
        bar.start(plugin, seconds, () -> {
            activeBars.remove(duel.id());
            if (duel.state() == DuelState.ABORTED || duel.state() == DuelState.FINISHED) return;
            duel.setState(DuelState.FIGHTING);
            if (plugin.getDuelsWebOverlayService() != null) {
                plugin.getDuelsWebOverlayService().onFightStarted(duel);
            }
            for (UUID u : duel.allParticipants()) {
                if (isPracticeBot(duel, u)) continue;
                Player p = Bukkit.getPlayer(u);
                if (p == null) continue;
                p.showTitle(Title.title(Messages.raw("<green><bold>¡LUCHA!"), Component.empty(),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(800), Duration.ofMillis(200))));
                boolean customCountdown = plugin.getDuelsWebOverlayService() != null
                        && plugin.getDuelsWebOverlayService().usesCustomSounds(p);
                if (!customCountdown) {
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1.5f);
                }
            }
            scoreboard.update(duel);
        });

        // Tick visual durante el countdown (titles)
        duel.setCountdownTask(new BukkitRunnable() {
            int remaining = seconds;
            @Override public void run() {
                if (duel.state() != DuelState.COUNTDOWN) { cancel(); return; }
                if (remaining <= 0) { cancel(); return; }
                for (UUID u : duel.allParticipants()) {
                    if (isPracticeBot(duel, u)) continue;
                    Player p = Bukkit.getPlayer(u);
                    if (p != null) {
                        p.showTitle(Title.title(
                                Messages.raw("<yellow><bold>" + remaining),
                                Messages.raw("<gray>Prepárate..."),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(100))));
                        boolean handledByWebAudio = plugin.getDuelsWebOverlayService() != null
                                && plugin.getDuelsWebOverlayService().playCountdownSound(p, remaining);
                        if (!handledByWebAudio) Sounds.countdown(p, remaining);
                    }
                }
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L));
    }

    /** Llamado cuando un jugador muere o queda fuera. */
    public void onPlayerDown(UUID uuid) {
        Duel duel = activeByPlayer.get(uuid);
        if (duel == null || duel.state() != DuelState.FIGHTING) return;
        if (!duel.removeAlive(uuid)) return;
        if (plugin.getDuelsWebOverlayService() != null) {
            plugin.getDuelsWebOverlayService().onPlayerEliminated(duel, uuid);
        }
        Player p = Bukkit.getPlayer(uuid);
        if (p != null && !isPracticeBot(duel, uuid)) {
            p.setGameMode(GameMode.SPECTATOR);
            duel.addSpectator(uuid);
        }
        scoreboard.update(duel);

        if (duel.mode().isFreeForAll()) {
            List<UUID> alive = new ArrayList<>(duel.alive());
            if (alive.isEmpty()) end(duel, null, true);
            else if (alive.size() == 1) end(duel, alive, false);
            return;
        }

        boolean aDead = duel.teamAEliminated();
        boolean bDead = duel.teamBEliminated();
        if (aDead && bDead) end(duel, null, true);             // empate simultáneo
        else if (aDead) end(duel, duel.teamB(), false);
        else if (bDead) end(duel, duel.teamA(), false);
    }

    /** Fuerza una derrota cuando un participante abandona el duelo. */
    public boolean forfeit(UUID uuid) {
        Duel duel = activeByPlayer.get(uuid);
        if (duel == null || duel.spectators().contains(uuid)) return false;
        if (duel.state() == DuelState.ENDING || duel.state() == DuelState.FINISHED
                || duel.state() == DuelState.ABORTED) {
            return false;
        }
        if (!duel.contains(uuid)) return false;

        duel.removeAlive(uuid);
        scoreboard.update(duel);

        if (duel.mode().isFreeForAll()) {
            List<UUID> alive = new ArrayList<>(duel.alive());
            if (alive.isEmpty()) end(duel, null, true);
            else if (alive.size() == 1) end(duel, alive, false);
            return true;
        }

        List<UUID> winners = duel.oppositeTeam(uuid);
        if (winners == null || winners.isEmpty()) end(duel, null, true);
        else end(duel, winners, false);
        return true;
    }

    /** Finaliza el duelo aplicando ELO, restaurando snapshots y limpiando arena. */
    public void end(Duel duel, List<UUID> winners, boolean draw) {
        if (!duel.tryEnd()) return;
        duel.cancelCountdownTask();
        CountdownBossBar bar = activeBars.remove(duel.id());
        if (bar != null) bar.cancel();
        duel.setState(DuelState.ENDING);
        duel.setWinnerTeam(winners);

        List<UUID> losers = new ArrayList<>(duel.allParticipants());
        if (winners != null) losers.removeAll(winners);

        Map<UUID, Integer> eloDeltas = Collections.emptyMap();
        if (duel.mode().isRanked() && !draw && winners != null && !winners.isEmpty() && !losers.isEmpty()) {
            eloDeltas = applyElo(duel, winners, losers);
        }
        // Incrementar contadores W/L/D solo en modos ranked.
        if (duel.mode().isRanked()) {
            for (UUID u : duel.allParticipants()) {
                PlayerProfile prof = plugin.getProfileRepository().getCached(u);
                if (prof == null) continue;
                if (draw) prof.setDraws(prof.getDraws() + 1);
                else if (winners != null && winners.contains(u)) prof.setWins(prof.getWins() + 1);
                else prof.setLosses(prof.getLosses() + 1);
                plugin.getProfileRepository().save(prof);
            }
        }
        if (duel.mode().isRanked()) {
            plugin.getProfileRepository().saveKitRankResult(
                    duel.mode().name(),
                    kitScope(duel),
                    draw ? duel.allParticipants() : winners,
                    draw ? List.of() : losers,
                    draw,
                    winnerKitBonuses(duel, winners));
        }

        // Mensajes y feedback final
        for (UUID u : duel.allParticipants()) {
            if (isPracticeBot(duel, u)) continue;
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            boolean won = winners != null && winners.contains(u);
            boolean customResultSound = plugin.getDuelsWebOverlayService() != null
                    && plugin.getDuelsWebOverlayService().usesCustomSounds(p);
            int playerEloDelta = eloDeltas.getOrDefault(u, 0);
            if (draw) {
                Messages.send(p, "duel-draw");
            } else if (won) {
                if (!customResultSound) Sounds.win(p);
                Messages.send(p, "duel-won", Map.of(
                        "opponent", namesOf(duel, losers),
                        "elo", String.valueOf(Math.max(0, playerEloDelta))));
            } else {
                if (!customResultSound) Sounds.lose(p);
                Messages.send(p, "duel-lost", Map.of(
                        "opponent", namesOf(duel, winners),
                        "elo", String.valueOf(playerEloDelta)));
            }
            // FIX: resumen en action bar
            sendSummary(p, duel, won, draw, playerEloDelta);

            // Win streak (sólo en ranked, no en empates)
            if (duel.mode().isRanked() && !draw) {
                int streak;
                if (won) streak = streakTracker.onWin(u);
                else { streakTracker.onLoss(u); streak = 0; }
                String title = StreakNames.winStreak(streak);
                boolean usesWebResult = plugin.getDuelsWebOverlayService() != null
                        && plugin.getDuelsWebOverlayService().usesWebOverlay(p);
                if (won && title != null && !usesWebResult) {
                    p.showTitle(net.kyori.adventure.title.Title.title(
                            Messages.raw(title),
                            Messages.raw("<gray>Racha de victorias"),
                            net.kyori.adventure.title.Title.Times.times(
                                    Duration.ofMillis(200), Duration.ofMillis(2200), Duration.ofMillis(400))));
                    if (!customResultSound) {
                        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.6f);
                    }
                }
            }

        }

        // Persistir registro solo para partidas ranked visibles en historial/web.
        if (duel.mode().isRanked()) {
            persistDuelRecord(duel, winners, losers, draw, eloDeltas);
        }

        Bukkit.getPluginManager().callEvent(new DuelEndEvent(duel, winners, losers, draw, eloDeltas));

        int delay = plugin.getConfig().getInt("duel.end-delay-seconds", 4) * 20;
        Bukkit.getScheduler().runTaskLater(plugin, () -> cleanup(duel), delay);
    }

    private Map<UUID, Integer> applyElo(Duel duel, List<UUID> winners, List<UUID> losers) {
        int avgWinner = winners.stream().mapToInt(this::eloOf).sum() / winners.size();
        int avgLoser = losers.stream().mapToInt(this::eloOf).sum() / losers.size();
        int k = plugin.getConfig().getInt("duel.base-elo-change", 25);
        int delta = EloCalculator.delta(avgWinner, avgLoser, k);
        // Bonus por upset (vencer a alguien con más ELO).
        double mult = p.duelsEngine.elo.EloBonus.upsetMultiplier(avgWinner, avgLoser);
        double globalMultiplier = plugin.getConfig().getDouble("duel.elo-multiplier", 1.35);
        double scopedMultiplier = EloSettings.duelMultiplier(plugin.getConfig(), duel.mode().name(),
                duel.kitType().name(), duel.predefinedKit() == null ? null : duel.predefinedKit().id());
        int minimumDelta = plugin.getConfig().getInt("duel.min-elo-change", 3);
        delta = Math.max(minimumDelta, (int) Math.round(delta * mult * globalMultiplier * scopedMultiplier));
        int lossDelta = eloLossDelta(delta);
        Map<UUID, Integer> deltas = new HashMap<>();
        for (UUID u : winners) {
            int playerDelta = delta + killEloBonus(duel, u, winners);
            updateElo(u, playerDelta);
            deltas.put(u, playerDelta);
        }
        for (UUID u : losers) {
            int playerDelta = -lossDelta;
            updateElo(u, playerDelta);
            deltas.put(u, playerDelta);
        }
        return deltas;
    }

    private int eloLossDelta(int winnerDelta) {
        double lossMultiplier = plugin.getConfig().getDouble("duel.elo-loss-multiplier", 0.78);
        int maxLoss = plugin.getConfig().getInt("duel.max-elo-loss", 38);
        int profitMargin = Math.max(0, plugin.getConfig().getInt("duel.min-elo-profit-margin", 8));
        int loss = (int) Math.round(winnerDelta * Math.max(0.0, lossMultiplier));
        loss = Math.max(1, loss);
        if (maxLoss > 0) loss = Math.min(loss, maxLoss);
        int maxLossForProfit = Math.max(1, winnerDelta - profitMargin);
        return Math.min(loss, maxLossForProfit);
    }

    private void persistDuelRecord(Duel duel, List<UUID> winners, List<UUID> losers,
                                   boolean draw, Map<UUID, Integer> eloDeltas) {
        List<UUID> safeWinners = draw || winners == null ? List.of() : List.copyOf(winners);
        List<UUID> safeLosers = draw ? List.of() : List.copyOf(losers);
        List<UUID> participants = duel.allParticipants();
        int recordEloDelta = safeWinners.stream()
                .mapToInt(u -> Math.max(0, eloDeltas.getOrDefault(u, 0)))
                .max()
                .orElse(0);

        DuelRecord record = new DuelRecord(
                safeWinners.isEmpty() ? null : safeWinners.get(0),
                safeLosers.isEmpty() ? null : safeLosers.get(0),
                duel.mode().displayName(),
                duel.predefinedKit() != null ? duel.predefinedKit().id() : duel.kitType().name(),
                duel.arena().id(),
                recordEloDelta,
                System.currentTimeMillis() - duel.startTime());
        record.setDraw(draw);
        record.setWinnerUuids(joinUuids(safeWinners));
        record.setLoserUuids(joinUuids(safeLosers));
        record.setWinnerNames(joinNames(duel, safeWinners));
        record.setLoserNames(joinNames(duel, safeLosers));
        record.setParticipantUuids(joinUuids(participants));
        record.setParticipantNames(joinNames(duel, participants));
        record.setEloDeltas(encodeInts(participants, uuid -> eloDeltas.getOrDefault(uuid, 0)));
        record.setHits(encodeInts(participants, uuid -> duel.stats().of(uuid).hits.get()));
        record.setDamageDealt(encodeDoubles(participants, uuid -> duel.stats().of(uuid).damageDealt.sum()));
        record.setDamageTaken(encodeDoubles(participants, uuid -> duel.stats().of(uuid).damageTaken.sum()));
        record.setHealthRemaining(encodeDoubles(participants, uuid -> remainingHealth(uuid, safeWinners, draw)));
        record.setKills(encodeInts(participants, uuid -> duel.stats().of(uuid).kills.get()));
        record.setLongestCombo(encodeInts(participants, uuid -> duel.stats().of(uuid).longestCombo.get()));
        record.setCriticalHits(encodeInts(participants, uuid -> duel.stats().of(uuid).criticalHits.get()));
        plugin.getProfileRepository().saveRecord(record);
    }

    private double remainingHealth(UUID uuid, List<UUID> winners, boolean draw) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || player.isDead()) return 0.0;
        if (!draw && !winners.contains(uuid)) return 0.0;
        return Math.max(0.0, Math.min(player.getHealth(), player.getMaxHealth()));
    }

    private String joinUuids(List<UUID> uuids) {
        if (uuids == null || uuids.isEmpty()) return "";
        return uuids.stream().map(UUID::toString).collect(java.util.stream.Collectors.joining(","));
    }

    private String joinNames(Duel duel, List<UUID> uuids) {
        if (uuids == null || uuids.isEmpty()) return "";
        return uuids.stream().map(duel::participantName).collect(java.util.stream.Collectors.joining("|"));
    }

    private String encodeInts(List<UUID> uuids, java.util.function.Function<UUID, Integer> value) {
        return uuids.stream()
                .map(uuid -> uuid + ":" + value.apply(uuid))
                .collect(java.util.stream.Collectors.joining(","));
    }

    private String encodeDoubles(List<UUID> uuids, java.util.function.Function<UUID, Double> value) {
        return uuids.stream()
                .map(uuid -> uuid + ":" + String.format(Locale.ROOT, "%.2f", value.apply(uuid)))
                .collect(java.util.stream.Collectors.joining(","));
    }

    private int killEloBonus(Duel duel, UUID winner, List<UUID> winners) {
        if (winners.size() <= 1) return 0;
        int kills = duel.stats().of(winner).kills.get();
        if (kills <= 0) return 0;
        int perKill = Math.max(0, plugin.getConfig().getInt("duel.elo-kill-bonus", 3));
        int maxBonus = Math.max(0, plugin.getConfig().getInt("duel.max-kill-elo-bonus", 12));
        return Math.min(maxBonus, kills * perKill);
    }

    private Map<UUID, Integer> winnerKitBonuses(Duel duel, List<UUID> winners) {
        if (winners == null || winners.isEmpty()) return Map.of();
        Map<UUID, Integer> bonuses = new HashMap<>();
        for (UUID winner : winners) {
            int bonus = killEloBonus(duel, winner, winners);
            if (bonus > 0) bonuses.put(winner, bonus);
        }
        return bonuses;
    }

    private String kitScope(Duel duel) {
        return duel.predefinedKit() != null ? duel.predefinedKit().id() : duel.kitType().name();
    }

    private int eloOf(UUID u) {
        PlayerProfile p = plugin.getProfileRepository().getCached(u);
        return p == null ? plugin.getConfig().getInt("elo.start", 100)
                : plugin.getRankManager().totalElo(p);
    }

    private void updateElo(UUID u, int delta) {
        PlayerProfile profile = plugin.getProfileRepository().getCached(u);
        if (profile == null) return;
        int old = plugin.getRankManager().totalElo(profile);
        boolean rankUp = plugin.getRankManager().applyEloDelta(profile, delta);
        int current = plugin.getRankManager().totalElo(profile);
        plugin.getProfileRepository().save(profile);
        Bukkit.getPluginManager().callEvent(new EloChangeEvent(u, old, current, rankUp));
        if (rankUp) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                Messages.send(p, "rank-up", Map.of(
                        "rank", plugin.getRankManager().rankOf(profile).displayName(),
                        "elo", String.valueOf(current)));
                Sounds.rankUp(p);
            }
        }
    }

    private String namesOf(Duel duel, List<UUID> uuids) {
        if (uuids == null || uuids.isEmpty()) return "?";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < uuids.size(); i++) {
            sb.append(duel.participantName(uuids.get(i)));
            if (i < uuids.size() - 1) sb.append(", ");
        }
        return sb.toString();
    }

    public void cleanup(Duel duel) {
        if (duel == null || !duel.tryCleanup()) return;
        boolean aborted = duel.state() == DuelState.ABORTED;
        duel.cancelCountdownTask();

        CountdownBossBar bar = activeBars.remove(duel.id());
        if (bar != null) bar.cancel();
        duel.setState(DuelState.FINISHED);

        if (plugin.getConfig().getBoolean("arenas.restore-blocks", true)) {
            try {
                duel.blockSnapshot().restore();
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("No se pudo restaurar la arena " + duel.arena().id()
                        + " sin riesgo; se ignora para evitar crash: " + ex.getMessage());
            }
        }
        if (plugin.getConfig().getBoolean("arenas.cleanup-entities", true)) {
            try {
                cleanupDuelEntities(duel);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("No se pudieron limpiar todas las entidades de "
                        + duel.arena().id() + ": " + ex.getMessage());
            }
        }
        if (plugin.getPracticeManager() != null) {
            try {
                plugin.getPracticeManager().removeForDuel(duel);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("No se pudo retirar el bot de práctica: " + ex.getMessage());
            }
        }

        // Restaurar a participantes y a espectadores
        boolean remoteDuel = plugin.getTransferManager() != null
                && plugin.getTransferManager().ownsTransferredDuel(duel);
        Set<UUID> all = new HashSet<>(duel.allParticipants());
        all.addAll(duel.spectators());
        for (UUID u : all) {
            activeByPlayer.remove(u);
            if (isPracticeBot(duel, u)) continue;
            try {
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    scoreboard.remove(p);
                    if (plugin.getEnemyHealthBar() != null) plugin.getEnemyHealthBar().clearFor(p);
                    p.removePotionEffect(PotionEffectType.GLOWING);
                }
                PlayerSnapshot snap = duel.snapshots().get(u);
                if (snap == null) continue;
                if (p == null || !p.isOnline()) {
                    if (!remoteDuel) pendingRestore.put(u, snap);
                }
                else snap.restore(p);
            } catch (RuntimeException ex) {
                PlayerSnapshot fallback = duel.snapshots().get(u);
                if (!remoteDuel && fallback != null) pendingRestore.put(u, fallback);
                plugin.getLogger().warning("No se pudo restaurar completamente al jugador " + u
                        + ": " + ex.getMessage());
            }
        }
        activeById.remove(duel.id());
        duel.arena().release();

        // Auto-requeue (si está activado y el duelo era ranked)
        boolean returnedToLobby = false;
        try {
            returnedToLobby = plugin.getTransferManager() != null
                    && plugin.getTransferManager().finishAndReturn(duel, aborted);
        } catch (RuntimeException ex) {
            plugin.getLogger().severe("No se pudo programar el retorno del duelo " + duel.id()
                    + ": " + ex.getMessage());
        }
        if (!returnedToLobby && plugin.getConfig().getBoolean("ux.auto-requeue", false)
                && duel.mode().isRanked() && duel.kitType() != null) {
            for (UUID u : duel.allParticipants()) {
                if (isPracticeBot(duel, u)) continue;
                Player p = Bukkit.getPlayer(u);
                if (p != null && p.isOnline()) {
                    try {
                        plugin.getMatchmakingManager().enqueue(p, duel.mode(),
                                duel.kitType(), duel.predefinedKit());
                        p.sendActionBar(Messages.raw("<#5fc8ff>Auto-requeue activado..."));
                    } catch (RuntimeException ex) {
                        plugin.getLogger().warning("No se pudo reencolar a " + u + ": " + ex.getMessage());
                    }
                }
            }
        }
    }

    public boolean removeSpectator(Player viewer) {
        Duel duel = activeByPlayer.get(viewer.getUniqueId());
        if (duel == null) return false;
        if (!duel.removeSpectator(viewer.getUniqueId())) return false;
        activeByPlayer.remove(viewer.getUniqueId());
        scoreboard.remove(viewer);
        if (plugin.getEnemyHealthBar() != null) plugin.getEnemyHealthBar().clearFor(viewer);
        PlayerSnapshot snap = duel.snapshots().remove(viewer.getUniqueId());
        if (snap != null) snap.restore(viewer);
        Messages.sendRaw(viewer, "<#5fc8ff>Has dejado de espectar el duelo.");
        return true;
    }

    /** Resumen del duelo en action bar y chat. */
    private void sendSummary(Player p, Duel duel, boolean won, boolean draw, int eloDelta) {
        var stats = duel.stats().of(p.getUniqueId());
        int hits = stats.hits.get();
        int taken = stats.hitsTaken.get();
        int total = hits + taken;
        double acc = total == 0 ? 0 : (hits * 100.0 / total);
        String result = draw ? "<yellow>EMPATE" : (won ? "<green>VICTORIA" : "<red>DERROTA");
        String elo = draw ? "" : formatEloDelta(eloDelta);
        String actionLine = result
                + " <dark_gray>| <gray>ELO " + (elo.isEmpty() ? "<gray>0" : elo)
                + " <dark_gray>| <gray>Hits <yellow>" + hits
                + " <dark_gray>| <gray>Daño <red>" + String.format("%.0f", stats.damageDealt.sum())
                + " <dark_gray>| <gray>Crit <gold>" + stats.criticalHits.get()
                + " <dark_gray>| <gray>Acc <gold>" + String.format("%.0f%%", acc);
        int seconds = Math.max(3, plugin.getConfig().getInt("duel.summary-actionbar-seconds", 10));
        new BukkitRunnable() {
            int ticks = 0;
            @Override public void run() {
                if (!p.isOnline() || ticks++ >= seconds * 2) { cancel(); return; }
                p.sendActionBar(Messages.raw(actionLine));
            }
        }.runTaskTimer(plugin, 0L, 10L);

        double enemyDamage = averageDamage(duel, duel.oppositeTeam(p.getUniqueId()));
        int enemyHits = averageHits(duel, duel.oppositeTeam(p.getUniqueId()));
        p.sendMessage(Component.empty());
        p.sendMessage(Messages.raw("<dark_gray>━━━━━━━━ <#5fc8ff><bold>Resumen del combate</bold> <dark_gray>━━━━━━━━"));
        p.sendMessage(Component.empty());
        p.sendMessage(Messages.raw("<gray>Resultado: " + result
                + " <dark_gray>| <gray>Duración: <yellow>" + formatDuration(System.currentTimeMillis() - duel.startTime())
                + " <dark_gray>| <gray>ELO: " + (elo.isEmpty() ? "<gray>0" : elo)));
        p.sendMessage(Messages.raw("<gray>Modo: <yellow>" + duel.mode().displayName()
                + " <dark_gray>| <gray>Arena: <yellow>" + duel.arena().displayName()));
        p.sendMessage(Messages.raw("<dark_gray>• <gray>Combate: <yellow>" + hits + " hits"
                + " <dark_gray>| <gray>Recibidos: <yellow>" + taken
                + " <dark_gray>| <gray>Mejor combo: <gold>" + stats.longestCombo.get()
                + " <dark_gray>| <gray>Kills: <red>" + stats.kills.get()));
        p.sendMessage(Messages.raw("<dark_gray>• <gray>Daño: <red>" + String.format("%.1f", stats.damageDealt.sum())
                + " <dark_gray>| <gray>Recibido: <red>" + String.format("%.1f", stats.damageTaken.sum())
                + " <dark_gray>| <gray>Críticos: <gold>" + stats.criticalHits.get()
                + " <dark_gray>| <gray>Daño crítico: <gold>" + String.format("%.1f", stats.criticalDamage.sum())));
        p.sendMessage(Messages.raw("<dark_gray>• <gray>Frente al rival: <yellow>" + signed(stats.damageDealt.sum() - enemyDamage)
                + " daño <gray>y <yellow>" + signed(hits - enemyHits)
                + " hits <gray>respecto a su media."));
        p.sendMessage(Component.empty());
    }

    private double averageDamage(Duel duel, List<UUID> team) {
        if (team == null || team.isEmpty()) return 0;
        return team.stream().map(duel.stats()::of).mapToDouble(e -> e.damageDealt.sum()).average().orElse(0);
    }

    private int averageHits(Duel duel, List<UUID> team) {
        if (team == null || team.isEmpty()) return 0;
        return (int) Math.round(team.stream().map(duel.stats()::of).mapToInt(e -> e.hits.get()).average().orElse(0));
    }

    private String signed(double value) {
        return (value >= 0 ? "+" : "") + String.format("%.1f", value);
    }

    private String formatEloDelta(int delta) {
        if (delta > 0) return "<green>+" + delta;
        if (delta < 0) return "<red>" + delta;
        return "<gray>0";
    }

    private String signed(int value) {
        return (value >= 0 ? "+" : "") + value;
    }

    private String formatDuration(long millis) {
        long seconds = Math.max(0, millis / 1000L);
        return (seconds / 60) + "m " + (seconds % 60) + "s";
    }

    public void abort(Duel duel, String reason) {
        duel.setState(DuelState.ABORTED);
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) Messages.sendRaw(p, "<red><bold>Duelo cancelado: <gray>" + reason);
        }
        cleanup(duel);
    }

    /**
     * Añade un espectador al duelo (modo SPECTATOR + teleport al centro).
     * Su snapshot se guardará para restaurar.
     */
    public boolean spectate(Player viewer, Duel duel) {
        if (duel == null || duel.state() == DuelState.FINISHED) return false;
        if (isInDuel(viewer.getUniqueId())) return false;
        duel.snapshots().put(viewer.getUniqueId(), PlayerSnapshot.of(viewer));
        duel.addSpectator(viewer.getUniqueId());
        activeByPlayer.put(viewer.getUniqueId(), duel);
        viewer.setGameMode(GameMode.SPECTATOR);
        Location target = duel.arena().center() != null ? duel.arena().center() : duel.arena().world().getSpawnLocation();
        viewer.teleportAsync(target);
        Messages.sendRaw(viewer, "<#5fc8ff>Estás espectando el duelo. Sal con <yellow>/duel leave</yellow>.");
        return true;
    }

    private void broadcast(List<UUID> a, List<UUID> b, String key) {
        for (UUID u : a) { Player p = Bukkit.getPlayer(u); if (p != null) sendBroadcast(p, key); }
        for (UUID u : b) { Player p = Bukkit.getPlayer(u); if (p != null) sendBroadcast(p, key); }
    }

    private void sendBroadcast(Player p, String key) {
        if (key.startsWith("§") || key.startsWith("&") || key.startsWith("<")) Messages.sendRaw(p, key);
        else Messages.send(p, key);
    }

    private void cleanupDuelEntities(Duel duel) {
        duel.arena().world().getEntities().forEach(entity -> {
            if (entity instanceof Player) return;
            if (!duel.arena().contains(entity.getLocation())) return;
            if (duel.initialArenaEntities().contains(entity.getUniqueId())) return;
            entity.remove();
        });
    }

    private boolean isPracticeBot(Duel duel, UUID uuid) {
        if (plugin.getPracticeManager() != null && plugin.getPracticeManager().isPracticeBotId(uuid)) return true;
        return duel != null && duel.mode().isPractice() && duel.teamB().contains(uuid);
    }
}
