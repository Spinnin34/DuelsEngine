package p.duelsEngine.matchmaking;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.party.Party;
import p.duelsEngine.util.Clickable;
import p.duelsEngine.util.Messages;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cola de matchmaking por modo. Empareja a los jugadores cuyo ELO esté dentro
 * de un rango que CRECE con el tiempo de espera.
 */
public class MatchmakingManager {

    private final DuelsEngine plugin;
    private final Map<UUID, QueueEntry> entries = new ConcurrentHashMap<>();
    private BukkitTask task;

    public MatchmakingManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void start() {
        task = new BukkitRunnable() {
            @Override public void run() { tick(); }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void stop() {
        if (task != null) task.cancel();
        entries.clear();
    }

    public boolean isQueued(UUID uuid) { return entries.containsKey(uuid); }

    public QueueEntry entry(UUID uuid) { return entries.get(uuid); }

    public int compatibleQueued(QueueEntry reference) {
        if (reference == null) return 0;
        MatchKey key = keyOf(reference);
        return (int) entries.values().stream().filter(entry -> keyOf(entry).equals(key)).count();
    }

    public boolean enqueue(Player player, DuelMode mode, KitType kitType, Kit kit) {
        return enqueue(player, mode, kitType, kit, null);
    }

    public boolean enqueueFromChat(Player player, DuelMode mode, KitType kitType, Kit kit, String groupId) {
        if (groupId == null || groupId.isBlank()) {
            return enqueue(player, mode, kitType, kit);
        }
        MatchKey key = new MatchKey(mode, kitType, kit == null ? null : kit.id());
        if (mode == DuelMode.TWO_V_TWO) {
            return enqueue(player, mode, kitType, kit, existingGroupIdForKey(key).orElse(groupId));
        }
        boolean groupExists = entries.values().stream()
                .anyMatch(q -> groupId.equals(q.groupId) && keyOf(q).equals(key));
        if (!groupExists) {
            Messages.sendRaw(player, "&eEsa invitación ya no estaba activa. Te he puesto en la cola actual.");
            return enqueue(player, mode, kitType, kit);
        }
        return enqueue(player, mode, kitType, kit, groupId);
    }

    private boolean enqueue(Player player, DuelMode mode, KitType kitType, Kit kit, String groupId) {
        if (!canQueue(player, mode, kitType, kit)) return false;
        if (kitType == KitType.PREDEFINED && kit == null) {
            Messages.sendRaw(player, "&cNo hay kits predefinidos disponibles.");
            return false;
        }
        if (entries.containsKey(player.getUniqueId())) {
            Messages.sendRaw(player, "&eYa estás en cola.");
            return false;
        }
        PlayerProfile prof = plugin.getProfileRepository().getCached(player.getUniqueId());
        int elo = prof != null ? plugin.getRankManager().totalElo(prof)
                : plugin.getConfig().getInt("elo.start", 100);
        MatchKey key = new MatchKey(mode, kitType, kit == null ? null : kit.id());
        boolean firstForKey = entries.values().stream().noneMatch(q -> keyOf(q).equals(key));
        String assignedGroupId = assignedGroupId(mode, key, groupId, firstForKey);
        QueueEntry entry = new QueueEntry(player.getUniqueId(), mode, kitType, kit, elo,
                System.currentTimeMillis(), assignedGroupId);
        entries.put(player.getUniqueId(), entry);
        notifyWebQueueChanged(player);
        if (firstForKey) announceFirstSearcher(player, entry);
        notifyGroupStatus(entry);
        warnIfNoConfiguredArena(player);
        matchQueuedPlayers(System.currentTimeMillis());
        return true;
    }

    /**
     * Cola rapida 1v1: si hay alguien esperando, lo empareja al instante
     * ignorando el rango de ELO y respetando el kit elegido por quien esperaba.
     */
    public boolean enqueueQuick(Player player) {
        Kit defaultKit = plugin.getKitManager().all().stream().findFirst().orElse(null);
        KitType defaultType = defaultKit == null ? KitType.CURRENT : KitType.PREDEFINED;
        if (!canQueue(player, DuelMode.ONE_V_ONE, defaultType, defaultKit)) return false;

        Party party = plugin.getPartyManager().getParty(player.getUniqueId());
        if (party != null && party.size() == 2 && party.leader().equals(player.getUniqueId())) {
            return enqueueQuickDuoParty(player, party, defaultType, defaultKit);
        }

        Optional<List<QueueEntry>> duoGroup = findCompletableDuoGroup(3);
        if (duoGroup.isPresent()) {
            List<QueueEntry> group = new ArrayList<>(duoGroup.get());
            PlayerProfile prof = plugin.getProfileRepository().getCached(player.getUniqueId());
            int elo = prof != null ? plugin.getRankManager().totalElo(prof)
                    : plugin.getConfig().getInt("elo.start", 100);
            group.add(new QueueEntry(player.getUniqueId(), DuelMode.TWO_V_TWO,
                    group.get(0).kitType, group.get(0).kit, elo, System.currentTimeMillis(), group.get(0).groupId));
            group.sort(Comparator.comparingLong(q -> q.joinedAt));
            if (startGroup(DuelMode.TWO_V_TWO, group)) {
                player.sendActionBar(Messages.raw("<green>Dúos rápido encontrado."));
                return true;
            }
        }

        Optional<QueueEntry> opponent = entries.values().stream()
                .filter(q -> q.mode == DuelMode.ONE_V_ONE)
                .filter(q -> !q.uuid.equals(player.getUniqueId()))
                .filter(q -> q.kitType != KitType.PREDEFINED || q.kit != null)
                .filter(q -> {
                    Player queued = Bukkit.getPlayer(q.uuid);
                    return queued != null && queued.isOnline()
                            && !plugin.getDuelManager().isInDuel(q.uuid);
                })
                .min(Comparator.comparingLong(q -> q.joinedAt));

        if (opponent.isPresent()) {
            QueueEntry q = opponent.get();
            List<UUID> teamA = new ArrayList<>();
            List<UUID> teamB = new ArrayList<>();
            if (q.kitType == KitType.MIRROR) {
                teamA.add(q.uuid);
                teamB.add(player.getUniqueId());
            } else {
                teamA.add(player.getUniqueId());
                teamB.add(q.uuid);
            }
            boolean started = plugin.requestDuelStart(DuelMode.ONE_V_ONE, teamA, teamB,
                    q.kitType, q.kit);
            if (started) {
                entries.remove(q.uuid);
                player.sendActionBar(Messages.raw("<green>Duelo rapido encontrado."));
                Player queued = Bukkit.getPlayer(q.uuid);
                if (queued != null) queued.sendActionBar(Messages.raw("<green>Duelo rapido encontrado."));
                return true;
            }
            boolean queued = enqueue(player, DuelMode.ONE_V_ONE, q.kitType, q.kit);
            if (queued) {
                Messages.sendRaw(player, "&aCola rapida activada: te emparejare cuando haya una arena libre.");
            }
            return queued;
        }

        boolean queued = enqueue(player, DuelMode.ONE_V_ONE, defaultType, defaultKit);
        if (queued) {
            Messages.sendRaw(player, "&aCola rapida activada: te emparejare con el primer 1v1 disponible.");
        }
        return queued;
    }

    private boolean enqueueQuickDuoParty(Player leader, Party party, KitType kitType, Kit kit) {
        List<UUID> members = new ArrayList<>(party.members());
        for (UUID uuid : members) {
            Player member = Bukkit.getPlayer(uuid);
            if (member == null || !member.isOnline()) {
                Messages.sendRaw(leader, "&cTodos los miembros de la party deben estar conectados.");
                return false;
            }
            if (!canQueue(member, DuelMode.TWO_V_TWO, kitType, kit)) return false;
        }
        long now = System.currentTimeMillis();
        QueueEntry leaderEntry = new QueueEntry(leader.getUniqueId(), DuelMode.TWO_V_TWO,
                kitType, kit, 0, now, newGroupId());
        boolean firstForKey = isFirstForKey(leaderEntry);
        for (UUID uuid : members) {
            Player member = Bukkit.getPlayer(uuid);
            PlayerProfile prof = plugin.getProfileRepository().getCached(uuid);
            int elo = prof != null ? plugin.getRankManager().totalElo(prof)
                    : plugin.getConfig().getInt("elo.start", 100);
            entries.put(uuid, new QueueEntry(uuid, DuelMode.TWO_V_TWO, kitType, kit, elo, now, leaderEntry.groupId));
            if (member != null) notifyWebQueueChanged(member);
            if (member != null) Messages.sendRaw(member, "&aTu party ha entrado a cola rápida de &fDúos&a.");
        }
        if (firstForKey) announceFirstSearcher(leader, leaderEntry);
        notifyGroupStatus(leaderEntry);
        matchQueuedPlayers(now);
        return true;
    }

    public boolean leave(UUID uuid) {
        boolean removed = entries.remove(uuid) != null;
        if (removed) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) notifyWebQueueChanged(player);
        }
        return removed;
    }

    public int size() { return entries.size(); }

    /** Marca al jugador como "activo" para evitar el AFK kick. */
    public void markActive(UUID uuid) {
        QueueEntry e = entries.get(uuid);
        if (e != null) e.lastActivity = System.currentTimeMillis();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        int initialRange = plugin.getConfig().getInt("matchmaking.initial-range", 100);
        int step = plugin.getConfig().getInt("matchmaking.range-step", 50);
        int stepSec = Math.max(1, plugin.getConfig().getInt("matchmaking.range-step-seconds", 5));
        int maxRange = plugin.getConfig().getInt("matchmaking.max-range", 1000);
        long timeoutMs = plugin.getConfig().getLong("matchmaking.timeout-seconds", 120) * 1000L;

        // Expirar
        entries.entrySet().removeIf(e -> {
            QueueEntry q = e.getValue();
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null || !p.isOnline()) return true;
            if (plugin.getDuelManager().isInDuel(e.getKey())) return true;
            if (now - q.joinedAt > timeoutMs) {
                if (p != null) Messages.sendRaw(p, "&cTu cola ha expirado.");
                return true;
            }
            int afkSec = plugin.getConfig().getInt("matchmaking.afk-kick-seconds", 60);
            if (afkSec > 0 && now - q.lastActivity > afkSec * 1000L) {
                if (p != null) Messages.sendRaw(p, "&eHas sido sacado de la cola por inactividad.");
                return true;
            }
            return false;
        });

        // Action bar para todos los jugadores en cola.
        for (QueueEntry q : entries.values()) {
            Player p = Bukkit.getPlayer(q.uuid);
            if (p == null) continue;
            if (plugin.getDuelsWebOverlayService() != null
                    && plugin.getDuelsWebOverlayService().usesWebOverlay(p)) continue;
            int waited = (int) ((now - q.joinedAt) / 1000L);
            int range = Math.min(maxRange, initialRange + (waited / Math.max(1, stepSec)) * step);
            String groupProgress = groupProgress(q);
            p.sendActionBar(Messages.raw(
                    "<#5fc8ff>⌚ <gray>En cola <yellow>" + q.mode.displayName()
                          + groupProgress
                          + " <dark_gray>| <gray>ELO ±<yellow>" + range
                          + " <dark_gray>| <gray>" + waited + "s"));
        }

        matchQueuedPlayers(now);
    }

    private boolean canQueue(Player player, DuelMode mode, KitType kitType, Kit kit) {
        if (mode == DuelMode.PARTY) {
            Messages.sendRaw(player, "&cEl matchmaking de Party no está disponible en esta versión.");
            return false;
        }
        if (!player.hasPermission("duelsengine.use")) {
            Messages.send(player, "no-permission");
            return false;
        }
        if (plugin.getDuelManager().isInDuel(player.getUniqueId())) {
            Messages.send(player, "already-in-duel");
            return false;
        }
        if (mode == null || kitType == null) {
            Messages.sendRaw(player, "&cModo o tipo de kit invalido.");
            return false;
        }
        if (entries.containsKey(player.getUniqueId())) {
            Messages.sendRaw(player, "&eYa estas en cola.");
            return false;
        }
        if (kitType == KitType.PREDEFINED && kit == null) {
            Messages.sendRaw(player, "&cNo hay kits predefinidos disponibles.");
            return false;
        }
        return true;
    }

    private void warnIfNoConfiguredArena(Player player) {
        boolean hasConfiguredArena = plugin.getTransferManager() != null
                && plugin.getTransferManager().shouldDispatch(DuelMode.ONE_V_ONE)
                || plugin.getArenaManager().all().stream().anyMatch(a -> a.isComplete());
        if (!hasConfiguredArena) Messages.send(player, "arena-none-available");
    }

    private void matchQueuedPlayers(long now) {
        int initialRange = plugin.getConfig().getInt("matchmaking.initial-range", 100);
        int step = plugin.getConfig().getInt("matchmaking.range-step", 50);
        int stepSec = Math.max(1, plugin.getConfig().getInt("matchmaking.range-step-seconds", 5));
        int maxRange = plugin.getConfig().getInt("matchmaking.max-range", 1000);
        int forceAfter = plugin.getConfig().getInt("matchmaking.force-match-after-seconds", 45);
        boolean hasFreeArena = plugin.getTransferManager() != null
                && plugin.getTransferManager().shouldDispatch(DuelMode.ONE_V_ONE)
                || plugin.getArenaManager().all().stream()
                .anyMatch(a -> a.isComplete() && !a.isInUse());
        if (!hasFreeArena) return;

        matchChatGroups();

        // Agrupar por (modo, kitType, kit)
        List<QueueEntry> snapshot = new ArrayList<>(entries.values());
        Map<MatchKey, List<QueueEntry>> grouped = new HashMap<>();
        for (QueueEntry q : snapshot) {
            grouped.computeIfAbsent(new MatchKey(q.mode, q.kitType, q.kit == null ? null : q.kit.id()),
                    k -> new ArrayList<>()).add(q);
        }

        for (Map.Entry<MatchKey, List<QueueEntry>> e : grouped.entrySet()) {
            DuelMode mode = e.getKey().mode;
            int teamSize = mode.teamSize();
            if (teamSize <= 0) continue;
            int needed = teamSize * 2;
            List<QueueEntry> list = new ArrayList<>(e.getValue());
            // Ordenar por ELO para emparejar cercanos
            list.sort(Comparator.comparingInt(q -> q.elo));

            for (int i = 0; i + needed - 1 < list.size(); ) {
                List<QueueEntry> group = list.subList(i, i + needed);
                int min = group.get(0).elo, max = group.get(group.size() - 1).elo;
                int waited = waitedSeconds(group, now);
                int range = Math.min(maxRange, initialRange + (waited / stepSec) * step);
                if (max - min <= range || (forceAfter > 0 && waited >= forceAfter)) {
                    // Emparejar
                    List<UUID> teamA = new ArrayList<>();
                    List<UUID> teamB = new ArrayList<>();
                    for (int k = 0; k < teamSize; k++) teamA.add(group.get(k).uuid);
                    for (int k = teamSize; k < needed; k++) teamB.add(group.get(k).uuid);
                    QueueEntry first = group.get(0);
                    boolean started = plugin.requestDuelStart(mode, teamA, teamB, first.kitType, first.kit);
                    if (started) {
                        for (QueueEntry q : group) entries.remove(q.uuid);
                    }
                    i += needed;
                } else {
                    i++;
                }
            }
        }
    }

    private int waitedSeconds(List<QueueEntry> group, long now) {
        long oldestJoin = group.stream().mapToLong(q -> q.joinedAt).min().orElse(now);
        return (int) Math.max(0, (now - oldestJoin) / 1000L);
    }

    private void matchChatGroups() {
        Map<String, List<QueueEntry>> grouped = new HashMap<>();
        for (QueueEntry q : entries.values()) {
            if (q.groupId == null) continue;
            Player queued = Bukkit.getPlayer(q.uuid);
            if (queued == null || !queued.isOnline() || plugin.getDuelManager().isInDuel(q.uuid)) continue;
            grouped.computeIfAbsent(q.groupId, key -> new ArrayList<>()).add(q);
        }
        for (List<QueueEntry> group : grouped.values()) {
            if (group.isEmpty()) continue;
            QueueEntry first = group.get(0);
            int needed = first.mode.teamSize() * 2;
            if (needed <= 0 || group.size() < needed) continue;
            group.sort(Comparator.comparingLong(q -> q.joinedAt));
            startGroup(first.mode, new ArrayList<>(group.subList(0, needed)));
        }
    }

    private Optional<List<QueueEntry>> findCompletableDuoGroup(int neededWaiting) {
        Map<MatchKey, List<QueueEntry>> grouped = new HashMap<>();
        for (QueueEntry q : entries.values()) {
            if (q.mode != DuelMode.TWO_V_TWO) continue;
            Player queued = Bukkit.getPlayer(q.uuid);
            if (queued == null || !queued.isOnline() || plugin.getDuelManager().isInDuel(q.uuid)) continue;
            grouped.computeIfAbsent(new MatchKey(q.mode, q.kitType, q.kit == null ? null : q.kit.id()),
                    key -> new ArrayList<>()).add(q);
        }
        return grouped.values().stream()
                .filter(list -> list.size() >= neededWaiting)
                .peek(list -> list.sort(Comparator.comparingLong(q -> q.joinedAt)))
                .min(Comparator.comparingLong(list -> list.get(0).joinedAt))
                .map(list -> new ArrayList<>(list.subList(0, neededWaiting)));
    }

    private boolean startGroup(DuelMode mode, List<QueueEntry> group) {
        int teamSize = mode.teamSize();
        int needed = teamSize * 2;
        if (teamSize <= 0 || group.size() < needed) return false;
        List<UUID> teamA = new ArrayList<>();
        List<UUID> teamB = new ArrayList<>();
        for (int i = 0; i < teamSize; i++) teamA.add(group.get(i).uuid);
        for (int i = teamSize; i < needed; i++) teamB.add(group.get(i).uuid);
        QueueEntry first = group.get(0);
        boolean started = plugin.requestDuelStart(mode, teamA, teamB, first.kitType, first.kit);
        if (!started) return false;
        for (QueueEntry q : group) entries.remove(q.uuid);
        return true;
    }

    private boolean isFirstForKey(QueueEntry entry) {
        MatchKey key = keyOf(entry);
        return entries.values().stream().noneMatch(q -> keyOf(q).equals(key));
    }

    private MatchKey keyOf(QueueEntry entry) {
        return new MatchKey(entry.mode, entry.kitType, entry.kit == null ? null : entry.kit.id());
    }

    private void announceFirstSearcher(Player searcher, QueueEntry entry) {
        String command = "/duel joinqueue " + modeArgument(entry.mode) + " "
                + entry.kitType.name() + " " + kitArgument(entry) + " " + entry.groupId;
        String kitName = entry.kit == null ? entry.kitType.name() : entry.kit.promoDisplayName();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.equals(searcher)
                    || plugin.getDuelManager().isInDuel(online.getUniqueId())
                    || entries.containsKey(online.getUniqueId())) continue;
            Messages.sendRaw(online, "<#5fc8ff>" + searcher.getName()
                    + " <gray>está buscando <yellow>" + entry.mode.displayName() + "<gray>. ");
            online.sendMessage(Clickable.button("[ENTRAR A LA COLA]", command,
                    "Unirte a " + entry.mode.displayName() + " con " + kitName, "<green>"));
        }
        if (plugin.getDuelsWebOverlayService() != null) {
            plugin.getDuelsWebOverlayService().announceQueueSearch(searcher, entry);
        }
    }

    private void notifyWebQueueChanged(Player player) {
        if (plugin.getDuelsWebOverlayService() != null) {
            plugin.getDuelsWebOverlayService().onQueueChanged(player);
        }
    }

    private String modeArgument(DuelMode mode) {
        return mode == DuelMode.TWO_V_TWO ? "2v2" : "1v1";
    }

    private String kitArgument(QueueEntry entry) {
        return entry.kit == null ? "-" : entry.kit.id();
    }

    private String newGroupId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private String assignedGroupId(DuelMode mode, MatchKey key, String requestedGroupId, boolean firstForKey) {
        if (mode == DuelMode.TWO_V_TWO) {
            return existingGroupIdForKey(key).orElseGet(() ->
                    requestedGroupId != null && !requestedGroupId.isBlank() ? requestedGroupId : newGroupId());
        }
        return requestedGroupId != null && !requestedGroupId.isBlank()
                ? requestedGroupId
                : (firstForKey ? newGroupId() : null);
    }

    private Optional<String> existingGroupIdForKey(MatchKey key) {
        return entries.values().stream()
                .filter(q -> keyOf(q).equals(key))
                .map(q -> q.groupId)
                .filter(Objects::nonNull)
                .findFirst();
    }

    private String groupProgress(QueueEntry entry) {
        int needed = entry.mode.teamSize() * 2;
        if (needed <= 0 || entry.groupId == null) return "";
        long queued = entries.values().stream()
                .filter(q -> entry.groupId.equals(q.groupId))
                .count();
        return " <dark_gray>| <gray>Grupo <yellow>" + Math.min(queued, needed) + "/" + needed;
    }

    private void notifyGroupStatus(QueueEntry entry) {
        int needed = entry.mode.teamSize() * 2;
        if (needed <= 0 || entry.groupId == null) return;
        List<QueueEntry> group = entries.values().stream()
                .filter(q -> entry.groupId.equals(q.groupId))
                .sorted(Comparator.comparingLong(q -> q.joinedAt))
                .toList();
        int queued = group.size();
        if (queued >= needed) return;
        String message = "<#5fc8ff>Cola " + entry.mode.displayName()
                + " <dark_gray>| <gray>Grupo <yellow>" + queued + "/" + needed
                + " <dark_gray>| <gray>Faltan <yellow>" + (needed - queued);
        for (QueueEntry q : group) {
            Player player = Bukkit.getPlayer(q.uuid);
            if (player != null) Messages.sendRaw(player, message);
        }
    }

    private record MatchKey(DuelMode mode, KitType kitType, String kitId) {}

    public static class QueueEntry {
        public final UUID uuid;
        public final DuelMode mode;
        public final KitType kitType;
        public final Kit kit;
        public final int elo;
        public final long joinedAt;
        public final String groupId;
        public long lastActivity;
        public QueueEntry(UUID uuid, DuelMode mode, KitType kitType, Kit kit, int elo, long joinedAt) {
            this(uuid, mode, kitType, kit, elo, joinedAt, null);
        }
        public QueueEntry(UUID uuid, DuelMode mode, KitType kitType, Kit kit,
                          int elo, long joinedAt, String groupId) {
            this.uuid = uuid; this.mode = mode; this.kitType = kitType;
            this.kit = kit; this.elo = elo; this.joinedAt = joinedAt;
            this.groupId = groupId;
            this.lastActivity = joinedAt;
        }
    }
}

