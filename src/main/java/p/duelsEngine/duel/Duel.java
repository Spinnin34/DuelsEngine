package p.duelsEngine.duel;

import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.arena.Arena;
import p.duelsEngine.arena.ArenaSnapshot;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.util.PlayerSnapshot;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Representa una partida de duelo activa.
 */
public class Duel {

    private final UUID id = UUID.randomUUID();
    private final DuelMode mode;
    private final Arena arena;
    private final ArenaSnapshot blockSnapshot;
    private final List<UUID> teamA;
    private final List<UUID> teamB;
    private final Map<UUID, PlayerSnapshot> snapshots = new ConcurrentHashMap<>();
    private final Map<UUID, String> participantNames = new ConcurrentHashMap<>();
    private final Set<UUID> initialArenaEntities;
    private final Set<UUID> alive = ConcurrentHashMap.newKeySet();
    private final Set<UUID> spectators = ConcurrentHashMap.newKeySet();
    private final KitType kitType;
    private final Kit predefinedKit;
    private final long startTime;
    private final DuelStats stats = new DuelStats();
    private final AtomicBoolean ended = new AtomicBoolean(false);
    private final AtomicBoolean cleaned = new AtomicBoolean(false);

    private volatile DuelState state = DuelState.PREPARING;
    private List<UUID> winnerTeam;
    private boolean firstBloodDone = false;
    private BukkitTask countdownTask;

    public Duel(DuelMode mode, Arena arena, List<UUID> teamA, List<UUID> teamB,
                KitType kitType, Kit predefinedKit) {
        this.mode = mode;
        this.arena = arena;
        this.blockSnapshot = new ArenaSnapshot(arena);
        this.initialArenaEntities = snapshotArenaEntities(arena);
        this.teamA = new ArrayList<>(teamA);
        this.teamB = new ArrayList<>(teamB);
        this.alive.addAll(teamA);
        this.alive.addAll(teamB);
        this.kitType = kitType;
        this.predefinedKit = predefinedKit;
        this.startTime = System.currentTimeMillis();
    }

    public UUID id() { return id; }
    public DuelMode mode() { return mode; }
    public Arena arena() { return arena; }
    public ArenaSnapshot blockSnapshot() { return blockSnapshot; }
    public List<UUID> teamA() { return teamA; }
    public List<UUID> teamB() { return teamB; }
    public Set<UUID> alive() { return Collections.unmodifiableSet(alive); }
    public Set<UUID> spectators() { return Collections.unmodifiableSet(spectators); }
    public boolean removeAlive(UUID uuid) { return alive.remove(uuid); }
    public boolean addSpectator(UUID uuid) { return spectators.add(uuid); }
    public boolean removeSpectator(UUID uuid) { return spectators.remove(uuid); }
    public KitType kitType() { return kitType; }
    public Kit predefinedKit() { return predefinedKit; }
    public long startTime() { return startTime; }
    public DuelStats stats() { return stats; }

    public DuelState state() { return state; }
    public void setState(DuelState s) { this.state = s; }

    public List<UUID> winnerTeam() { return winnerTeam; }
    public void setWinnerTeam(List<UUID> w) { this.winnerTeam = w; }

    public Map<UUID, PlayerSnapshot> snapshots() { return snapshots; }
    public Set<UUID> initialArenaEntities() { return initialArenaEntities; }
    public void setParticipantName(UUID uuid, String name) { participantNames.put(uuid, name); }
    public String participantName(UUID uuid) {
        String knownName = participantNames.get(uuid);
        if (knownName != null) return knownName;
        Player player = org.bukkit.Bukkit.getPlayer(uuid);
        if (player != null) return player.getName();
        return "?";
    }

    public boolean contains(UUID uuid) {
        return teamA.contains(uuid) || teamB.contains(uuid);
    }

    public List<UUID> teamOf(UUID uuid) {
        if (mode.isFreeForAll() && contains(uuid)) return List.of(uuid);
        return teamA.contains(uuid) ? teamA : (teamB.contains(uuid) ? teamB : null);
    }

    public List<UUID> oppositeTeam(UUID uuid) {
        if (mode.isFreeForAll() && contains(uuid)) {
            List<UUID> opponents = allParticipants();
            opponents.remove(uuid);
            return opponents;
        }
        return teamA.contains(uuid) ? teamB : (teamB.contains(uuid) ? teamA : null);
    }

    public boolean teamAEliminated() {
        return teamA.stream().noneMatch(alive::contains);
    }

    public boolean teamBEliminated() {
        return teamB.stream().noneMatch(alive::contains);
    }

    public List<UUID> allParticipants() {
        List<UUID> all = new ArrayList<>(teamA);
        all.addAll(teamB);
        return all;
    }

    public boolean isFirstBloodDone() { return firstBloodDone; }
    public void markFirstBlood() { this.firstBloodDone = true; }

    public boolean tryEnd() { return ended.compareAndSet(false, true); }
    public boolean isEnded() { return ended.get(); }
    public boolean tryCleanup() { return cleaned.compareAndSet(false, true); }

    public void setCountdownTask(BukkitTask task) { this.countdownTask = task; }
    public void cancelCountdownTask() { if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; } }

    private Set<UUID> snapshotArenaEntities(Arena arena) {
        Set<UUID> ids = ConcurrentHashMap.newKeySet();
        if (arena == null || arena.world() == null) return ids;
        arena.world().getEntities().stream()
                .filter(entity -> !(entity instanceof Player))
                .filter(entity -> arena.contains(entity.getLocation()))
                .map(org.bukkit.entity.Entity::getUniqueId)
                .forEach(ids::add);
        return ids;
    }
}
