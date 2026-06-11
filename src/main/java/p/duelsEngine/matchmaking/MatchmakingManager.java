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

    public boolean enqueue(Player player, DuelMode mode, KitType kitType, Kit kit) {
        if (mode == DuelMode.PARTY) {
            player.sendMessage("§cEl matchmaking de Party no está disponible en esta versión.");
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
        if (kitType == KitType.PREDEFINED && kit == null) {
            player.sendMessage("§cNo hay kits predefinidos disponibles.");
            return false;
        }
        if (entries.containsKey(player.getUniqueId())) {
            player.sendMessage("§eYa estás en cola.");
            return false;
        }
        PlayerProfile prof = plugin.getProfileRepository().getCached(player.getUniqueId());
        int elo = prof != null ? prof.getElo() : plugin.getConfig().getInt("elo.start", 100);
        entries.put(player.getUniqueId(), new QueueEntry(player.getUniqueId(), mode, kitType, kit, elo, System.currentTimeMillis()));
        return true;
    }

    public void leave(UUID uuid) { entries.remove(uuid); }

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
                if (p != null) p.sendMessage("§cTu cola ha expirado.");
                return true;
            }
            int afkSec = plugin.getConfig().getInt("matchmaking.afk-kick-seconds", 60);
            if (afkSec > 0 && now - q.lastActivity > afkSec * 1000L) {
                if (p != null) p.sendMessage("§eHas sido sacado de la cola por inactividad.");
                return true;
            }
            return false;
        });

        // Action bar para todos los jugadores en cola.
        for (QueueEntry q : entries.values()) {
            Player p = Bukkit.getPlayer(q.uuid);
            if (p == null) continue;
            int waited = (int) ((now - q.joinedAt) / 1000L);
            int range = Math.min(maxRange, initialRange + (waited / Math.max(1, stepSec)) * step);
            p.sendActionBar(Messages.raw(
                    "<#5fc8ff>⌚ <gray>En cola <yellow>" + q.mode.name()
                          + " <dark_gray>| <gray>ELO ±<yellow>" + range
                          + " <dark_gray>| <gray>" + waited + "s"));
        }

        boolean hasFreeArena = plugin.getArenaManager().all().stream()
                .anyMatch(a -> a.isComplete() && !a.isInUse());
        if (!hasFreeArena) return;

        // Agrupar por (modo, kitType, kit)
        Map<MatchKey, List<QueueEntry>> grouped = new HashMap<>();
        for (QueueEntry q : entries.values()) {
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
                int waited = (int) ((now - group.get(0).joinedAt) / 1000L);
                int range = Math.min(maxRange, initialRange + (waited / stepSec) * step);
                if (max - min <= range) {
                    // Emparejar
                    List<UUID> teamA = new ArrayList<>();
                    List<UUID> teamB = new ArrayList<>();
                    for (int k = 0; k < teamSize; k++) teamA.add(group.get(k).uuid);
                    for (int k = teamSize; k < needed; k++) teamB.add(group.get(k).uuid);
                    QueueEntry first = group.get(0);
                    var duel = plugin.getDuelManager().start(mode, teamA, teamB, first.kitType, first.kit, null);
                    if (duel != null) {
                        for (QueueEntry q : group) entries.remove(q.uuid);
                    }
                    i += needed;
                } else {
                    i++;
                }
            }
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
        public long lastActivity;
        public QueueEntry(UUID uuid, DuelMode mode, KitType kitType, Kit kit, int elo, long joinedAt) {
            this.uuid = uuid; this.mode = mode; this.kitType = kitType;
            this.kit = kit; this.elo = elo; this.joinedAt = joinedAt;
            this.lastActivity = joinedAt;
        }
    }
}

