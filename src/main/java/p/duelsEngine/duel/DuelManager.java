package p.duelsEngine.duel;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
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
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.ui.CountdownBossBar;
import p.duelsEngine.ui.DuelScoreboard;
import p.duelsEngine.ui.DuelTabList;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.PlayerSnapshot;
import p.duelsEngine.util.Sounds;

import java.time.Duration;
import java.util.*;

/**
 * Núcleo del sistema de duelos. Gestiona inicio, conteo, finalización y limpieza.
 */
public class DuelManager {

    private final DuelsEngine plugin;
    private final Map<UUID, Duel> activeByPlayer = new HashMap<>();
    private final Map<UUID, Duel> activeById = new HashMap<>();
    private final Map<UUID, PlayerSnapshot> pendingRestore = new HashMap<>();
    private final Map<UUID, CountdownBossBar> activeBars = new HashMap<>();
    private final DuelScoreboard scoreboard;
    private final WinStreakTracker streakTracker = new WinStreakTracker();
    /** Último oponente registrado, para /duel rematch. */
    private final Map<UUID, UUID> lastOpponent = new HashMap<>();

    public DuelManager(DuelsEngine plugin) {
        this.plugin = plugin;
        this.scoreboard = new DuelScoreboard(plugin);
    }

    public DuelScoreboard scoreboard() { return scoreboard; }
    public Duel getDuel(UUID player) { return activeByPlayer.get(player); }
    public Collection<Duel> activeDuels() { return activeById.values(); }
    public boolean isInDuel(UUID player) { return activeByPlayer.containsKey(player); }
    public PlayerSnapshot consumePendingRestore(UUID uuid) { return pendingRestore.remove(uuid); }
    public UUID lastOpponentOf(UUID uuid) { return lastOpponent.get(uuid); }

    public Duel start(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                      KitType kitType, Kit predefinedKit, Arena requested) {
        if (!canStart(mode, teamA, teamB, kitType, predefinedKit)) return null;
        Arena arena = requested;
        if (arena == null) arena = plugin.getArenaManager().claimRandomFree();
        else if (!arena.tryClaim()) arena = null;
        if (arena == null) {
            broadcast(teamA, teamB, "arena-none-available");
            return null;
        }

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

        prepareTeam(duel, teamA, arena.spawnGroup1(), kitType, predefinedKit, mirrorBase);
        prepareTeam(duel, teamB, arena.spawnGroup2(), kitType, predefinedKit, mirrorBase);

        // Sidebar y glow aliado
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) scoreboard.apply(duel, p);
        }
        applyAllyGlow(duel);
        DuelTabList.apply(duel);

        // Notificación "¡Match encontrado!"
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            String opponentNames = namesOf(duel.oppositeTeam(u));
            p.showTitle(net.kyori.adventure.title.Title.title(
                    Component.text("§a§l¡Match encontrado!"),
                    Component.text("§7Vs §c" + opponentNames),
                    net.kyori.adventure.title.Title.Times.times(
                            Duration.ofMillis(150), Duration.ofMillis(1500), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.UI_TOAST_IN, 0.8f, 1.4f);
        }

        // Registrar rivales para rematch (sólo 1v1)
        if (mode == DuelMode.ONE_V_ONE && !teamA.isEmpty() && !teamB.isEmpty()) {
            lastOpponent.put(teamA.get(0), teamB.get(0));
            lastOpponent.put(teamB.get(0), teamA.get(0));
        }

        Bukkit.getPluginManager().callEvent(new DuelStartEvent(duel));
        startCountdown(duel);
        return duel;
    }

    private boolean canStart(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                             KitType kitType, Kit predefinedKit) {
        if (mode == null || teamA == null || teamB == null || teamA.isEmpty() || teamB.isEmpty()
                || kitType == null) return false;
        if (kitType == KitType.PREDEFINED && predefinedKit == null) {
            broadcast(teamA, teamB, "§cNo hay ningún kit predefinido disponible.");
            return false;
        }
        Set<UUID> seen = new HashSet<>();
        for (UUID u : concat(teamA, teamB)) {
            if (u == null || !seen.add(u)) return false;
            Player p = Bukkit.getPlayer(u);
            if (p == null || !p.isOnline()) {
                broadcast(teamA, teamB, "§cTodos los jugadores deben estar conectados para iniciar el duelo.");
                return false;
            }
            if (activeByPlayer.containsKey(u)) {
                broadcast(teamA, teamB, "already-in-duel");
                return false;
            }
        }
        if (mode.teamSize() > 0 && (teamA.size() != mode.teamSize() || teamB.size() != mode.teamSize())) {
            broadcast(teamA, teamB, "§cEl tamaño de equipos no coincide con el modo seleccionado.");
            return false;
        }
        return true;
    }

    private List<UUID> concat(List<UUID> teamA, List<UUID> teamB) {
        List<UUID> all = new ArrayList<>(teamA);
        all.addAll(teamB);
        return all;
    }

    private record ItemSnapshotPair(org.bukkit.inventory.ItemStack[] contents,
                                    org.bukkit.inventory.ItemStack[] armor,
                                    org.bukkit.inventory.ItemStack offhand) {}

    private static org.bukkit.inventory.ItemStack[] cloneArr(org.bukkit.inventory.ItemStack[] src) {
        org.bukkit.inventory.ItemStack[] o = new org.bukkit.inventory.ItemStack[src.length];
        for (int i = 0; i < src.length; i++) o[i] = src[i] == null ? null : src[i].clone();
        return o;
    }

    private void prepareTeam(Duel duel, List<UUID> team, Location spawn,
                             KitType kitType, Kit predefined, ItemSnapshotPair mirror) {
        int idx = 0;
        for (UUID uuid : team) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            PlayerSnapshot snap = PlayerSnapshot.of(p);
            duel.snapshots().put(uuid, snap);

            Location sp = safeSpawn(offsetSpawn(spawn, idx));
            idx++;
            p.teleportAsync(sp);
            p.setGameMode(GameMode.SURVIVAL);
            var maxHealth = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            if (maxHealth != null) p.setHealth(maxHealth.getValue());
            p.setFoodLevel(20);
            p.setSaturation(10f);
            p.setFireTicks(0);
            p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));

            switch (kitType) {
                case PREDEFINED -> { if (predefined != null) predefined.apply(p); }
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

    private void applyAllyGlow(Duel duel) {
        if (duel.mode() != DuelMode.TWO_V_TWO) return;
        glowTeam(duel.teamA());
        glowTeam(duel.teamB());
    }

    private void glowTeam(List<UUID> team) {
        for (UUID u : team) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 60 * 30, 0, true, false, false));
        }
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
            for (UUID u : duel.allParticipants()) {
                Player p = Bukkit.getPlayer(u);
                if (p == null) continue;
                p.showTitle(Title.title(Component.text("§a§l¡LUCHA!"), Component.empty(),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(800), Duration.ofMillis(200))));
                p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1.5f);
            }
            scoreboard.update(duel);
        });

        // Tick visual durante el countdown (titles)
        new BukkitRunnable() {
            int remaining = seconds;
            @Override public void run() {
                if (duel.state() != DuelState.COUNTDOWN) { cancel(); return; }
                if (remaining <= 0) { cancel(); return; }
                for (UUID u : duel.allParticipants()) {
                    Player p = Bukkit.getPlayer(u);
                    if (p != null) {
                        p.showTitle(Title.title(
                                Component.text("§e§l" + remaining),
                                Component.text("§7Prepárate..."),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(100))));
                        Sounds.countdown(p, remaining);
                    }
                }
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    /** Llamado cuando un jugador muere o queda fuera. */
    public void onPlayerDown(UUID uuid) {
        Duel duel = activeByPlayer.get(uuid);
        if (duel == null || duel.state() != DuelState.FIGHTING) return;
        duel.alive().remove(uuid);
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) {
            p.setGameMode(GameMode.SPECTATOR);
            duel.spectators().add(uuid);
        }
        scoreboard.update(duel);

        boolean aDead = duel.teamAEliminated();
        boolean bDead = duel.teamBEliminated();
        if (aDead && bDead) end(duel, null, true);             // empate simultáneo
        else if (aDead) end(duel, duel.teamB(), false);
        else if (bDead) end(duel, duel.teamA(), false);
    }

    /** Finaliza el duelo aplicando ELO, restaurando snapshots y limpiando arena. */
    public void end(Duel duel, List<UUID> winners, boolean draw) {
        if (duel.state() == DuelState.ENDING || duel.state() == DuelState.FINISHED) return;
        duel.setState(DuelState.ENDING);
        duel.setWinnerTeam(winners);

        List<UUID> losers = new ArrayList<>(duel.allParticipants());
        if (winners != null) losers.removeAll(winners);

        int eloDelta = 0;
        if (duel.mode().isRanked() && !draw && winners != null && !winners.isEmpty() && !losers.isEmpty()) {
            eloDelta = applyElo(winners, losers);
        }
        // Incrementar contadores W/L/D (siempre, también en duelos casuales)
        for (UUID u : duel.allParticipants()) {
            PlayerProfile prof = plugin.getProfileRepository().getCached(u);
            if (prof == null) continue;
            if (draw) prof.setDraws(prof.getDraws() + 1);
            else if (winners != null && winners.contains(u)) prof.setWins(prof.getWins() + 1);
            else prof.setLosses(prof.getLosses() + 1);
            plugin.getProfileRepository().save(prof);
        }

        // Mensajes y feedback final
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            boolean won = winners != null && winners.contains(u);
            if (draw) {
                Messages.send(p, "duel-draw");
            } else if (won) {
                Sounds.win(p);
                Messages.send(p, "duel-won", Map.of(
                        "opponent", namesOf(losers),
                        "elo", String.valueOf(eloDelta)));
            } else {
                Sounds.lose(p);
                Messages.send(p, "duel-lost", Map.of(
                        "opponent", namesOf(winners),
                        "elo", String.valueOf(-eloDelta)));
            }
            // FIX: resumen en action bar
            sendSummary(p, duel, won, draw, eloDelta);

            // Win streak (sólo en ranked, no en empates)
            if (duel.mode().isRanked() && !draw) {
                int streak;
                if (won) streak = streakTracker.onWin(u);
                else { streakTracker.onLoss(u); streak = 0; }
                String title = StreakNames.winStreak(streak);
                if (won && title != null) {
                    p.showTitle(net.kyori.adventure.title.Title.title(
                            Messages.raw(title),
                            Messages.raw("<gray>Racha de victorias"),
                            net.kyori.adventure.title.Title.Times.times(
                                    Duration.ofMillis(200), Duration.ofMillis(2200), Duration.ofMillis(400))));
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.6f);
                }
            }

            // Match history
            List<UUID> opp = won ? losers : winners;
            String oppName = (opp == null || opp.isEmpty()) ? "?" : namesOf(opp);
            var stats = duel.stats().of(u);
            plugin.getMatchHistory().push(u, new MatchHistory.Entry(
                    System.currentTimeMillis(), duel.mode().name(), won, draw,
                    oppName, won ? eloDelta : -eloDelta,
                    System.currentTimeMillis() - duel.startTime(),
                    stats.hits.get(), stats.damageDealt.sum(), duel.arena().displayName()));
        }

        // Persistir registro
        if (winners != null && !winners.isEmpty() && !losers.isEmpty()) {
            DuelRecord record = new DuelRecord(
                    winners.get(0), losers.get(0), duel.mode().name(),
                    duel.predefinedKit() != null ? duel.predefinedKit().id() : duel.kitType().name(),
                    duel.arena().id(), eloDelta,
                    System.currentTimeMillis() - duel.startTime());
            plugin.getProfileRepository().saveRecord(record);
        }

        Bukkit.getPluginManager().callEvent(new DuelEndEvent(duel, winners, losers, draw));

        int delay = plugin.getConfig().getInt("duel.end-delay-seconds", 4) * 20;
        Bukkit.getScheduler().runTaskLater(plugin, () -> cleanup(duel), delay);
    }

    private int applyElo(List<UUID> winners, List<UUID> losers) {
        int avgWinner = winners.stream().mapToInt(this::eloOf).sum() / winners.size();
        int avgLoser = losers.stream().mapToInt(this::eloOf).sum() / losers.size();
        int k = plugin.getConfig().getInt("duel.base-elo-change", 25);
        int delta = EloCalculator.delta(avgWinner, avgLoser, k);
        // Bonus por upset (vencer a alguien con más ELO).
        double mult = p.duelsEngine.elo.EloBonus.upsetMultiplier(avgWinner, avgLoser);
        delta = (int) Math.round(delta * mult);
        for (UUID u : winners) updateElo(u, delta);
        for (UUID u : losers) updateElo(u, -delta);
        return delta;
    }

    private int eloOf(UUID u) {
        PlayerProfile p = plugin.getProfileRepository().getCached(u);
        return p == null ? plugin.getConfig().getInt("elo.start", 100) : p.getElo();
    }

    private void updateElo(UUID u, int delta) {
        PlayerProfile profile = plugin.getProfileRepository().getCached(u);
        if (profile == null) return;
        int old = profile.getElo();
        boolean rankUp = plugin.getRankManager().applyEloDelta(profile, delta);
        plugin.getProfileRepository().save(profile);
        Bukkit.getPluginManager().callEvent(new EloChangeEvent(u, old, profile.getElo(), rankUp));
        if (rankUp) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                Messages.send(p, "rank-up", Map.of(
                        "rank", plugin.getRankManager().rankOf(profile).displayName(),
                        "elo", String.valueOf(profile.getElo())));
                Sounds.rankUp(p);
            }
        }
    }

    private String namesOf(List<UUID> uuids) {
        if (uuids == null || uuids.isEmpty()) return "?";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < uuids.size(); i++) {
            Player p = Bukkit.getPlayer(uuids.get(i));
            sb.append(p != null ? p.getName() : "?");
            if (i < uuids.size() - 1) sb.append(", ");
        }
        return sb.toString();
    }

    public void cleanup(Duel duel) {
        if (duel.state() == DuelState.FINISHED) return;
        duel.setState(DuelState.FINISHED);

        // Cancelar bossbar pendiente si la hubiera (FIX: leak si se abortó en COUNTDOWN)
        CountdownBossBar bar = activeBars.remove(duel.id());
        if (bar != null) bar.cancel();

        if (plugin.getConfig().getBoolean("arenas.restore-blocks", true)) duel.blockSnapshot().restore();
        if (plugin.getConfig().getBoolean("arenas.cleanup-entities", true)) {
            duel.arena().world().getEntities().forEach(ent -> {
                if (duel.arena().contains(ent.getLocation()) &&
                    (ent instanceof org.bukkit.entity.Item || ent instanceof org.bukkit.entity.Projectile)) {
                    ent.remove();
                }
            });
        }

        // Restaurar a participantes y a espectadores
        Set<UUID> all = new HashSet<>(duel.allParticipants());
        all.addAll(duel.spectators());
        for (UUID u : all) {
            activeByPlayer.remove(u);
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                scoreboard.remove(p);
                if (plugin.getEnemyHealthBar() != null) plugin.getEnemyHealthBar().clearFor(p);
                p.removePotionEffect(PotionEffectType.GLOWING);
                DuelTabList.clear(p);
            }
            PlayerSnapshot snap = duel.snapshots().get(u);
            if (snap == null) continue;
            if (p == null || !p.isOnline()) {
                pendingRestore.put(u, snap);
            } else {
                snap.restore(p);
            }
        }
        // Auto-requeue (si está activado y el duelo era ranked)
        if (plugin.getConfig().getBoolean("ux.auto-requeue", false)
                && duel.mode().isRanked() && duel.kitType() != null) {
            for (UUID u : duel.allParticipants()) {
                Player p = Bukkit.getPlayer(u);
                if (p != null && p.isOnline()) {
                    plugin.getMatchmakingManager().enqueue(p, duel.mode(),
                            duel.kitType(), duel.predefinedKit());
                    p.sendActionBar(Messages.raw("<#5fc8ff>Auto-requeue activado..."));
                }
            }
        }
        activeById.remove(duel.id());
        duel.arena().release();
    }

    public boolean removeSpectator(Player viewer) {
        Duel duel = activeByPlayer.get(viewer.getUniqueId());
        if (duel == null || !duel.spectators().remove(viewer.getUniqueId())) return false;
        activeByPlayer.remove(viewer.getUniqueId());
        scoreboard.remove(viewer);
        if (plugin.getEnemyHealthBar() != null) plugin.getEnemyHealthBar().clearFor(viewer);
        DuelTabList.clear(viewer);
        PlayerSnapshot snap = duel.snapshots().remove(viewer.getUniqueId());
        if (snap != null) snap.restore(viewer);
        viewer.sendMessage(Messages.raw("<#5fc8ff>Has dejado de espectar el duelo."));
        return true;
    }

    /** Resumen del duelo en action bar. */
    private void sendSummary(Player p, Duel duel, boolean won, boolean draw, int eloDelta) {
        var stats = duel.stats().of(p.getUniqueId());
        int hits = stats.hits.get();
        int taken = stats.hitsTaken.get();
        int total = hits + taken;
        double acc = total == 0 ? 0 : (hits * 100.0 / total);
        String result = draw ? "<yellow>EMPATE" : (won ? "<green>VICTORIA" : "<red>DERROTA");
        String elo = draw ? "" : (won ? "<green>+" + eloDelta : "<red>-" + eloDelta);
        p.sendActionBar(Messages.raw(result
                + " <dark_gray>| <gray>ELO " + (elo.isEmpty() ? "<gray>0" : elo)
                + " <dark_gray>| <gray>Hits <yellow>" + hits
                + " <dark_gray>| <gray>Daño <red>" + String.format("%.0f", stats.damageDealt.sum())
                + " <dark_gray>| <gray>Acc <gold>" + String.format("%.0f%%", acc)));
    }

    public void abort(Duel duel, String reason) {
        duel.setState(DuelState.ABORTED);
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(Messages.raw("&c&lDuelo cancelado: &r" + reason));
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
        duel.spectators().add(viewer.getUniqueId());
        activeByPlayer.put(viewer.getUniqueId(), duel);
        viewer.setGameMode(GameMode.SPECTATOR);
        Location target = duel.arena().center() != null ? duel.arena().center() : duel.arena().world().getSpawnLocation();
        viewer.teleportAsync(target);
        viewer.sendMessage(Messages.raw("<#5fc8ff>Estás espectando el duelo. Sal con <yellow>/duel leave</yellow>."));
        return true;
    }

    private void broadcast(List<UUID> a, List<UUID> b, String key) {
        for (UUID u : a) { Player p = Bukkit.getPlayer(u); if (p != null) sendBroadcast(p, key); }
        for (UUID u : b) { Player p = Bukkit.getPlayer(u); if (p != null) sendBroadcast(p, key); }
    }

    private void sendBroadcast(Player p, String key) {
        if (key.startsWith("§") || key.startsWith("&") || key.startsWith("<")) p.sendMessage(Messages.raw(key));
        else Messages.send(p, key);
    }
}
