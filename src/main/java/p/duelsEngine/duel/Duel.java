package p.duelsEngine.duel;

import org.bukkit.entity.Player;
import p.duelsEngine.arena.Arena;
import p.duelsEngine.arena.ArenaSnapshot;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.util.PlayerSnapshot;

import java.util.*;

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
    private final Map<UUID, PlayerSnapshot> snapshots = new HashMap<>();
    private final Set<UUID> alive = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final KitType kitType;
    private final Kit predefinedKit;
    private final long startTime;
    private final DuelStats stats = new DuelStats();

    private DuelState state = DuelState.PREPARING;
    private List<UUID> winnerTeam;
    /** True una vez que se haya anunciado la primera muerte. */
    private boolean firstBloodDone = false;

    public Duel(DuelMode mode, Arena arena, List<UUID> teamA, List<UUID> teamB,
                KitType kitType, Kit predefinedKit) {
        this.mode = mode;
        this.arena = arena;
        this.blockSnapshot = new ArenaSnapshot(arena);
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
    public Set<UUID> alive() { return alive; }
    public Set<UUID> spectators() { return spectators; }
    public KitType kitType() { return kitType; }
    public Kit predefinedKit() { return predefinedKit; }
    public long startTime() { return startTime; }
    public DuelStats stats() { return stats; }

    public DuelState state() { return state; }
    public void setState(DuelState s) { this.state = s; }

    public List<UUID> winnerTeam() { return winnerTeam; }
    public void setWinnerTeam(List<UUID> w) { this.winnerTeam = w; }

    public Map<UUID, PlayerSnapshot> snapshots() { return snapshots; }

    public boolean contains(UUID uuid) {
        return teamA.contains(uuid) || teamB.contains(uuid);
    }

    public List<UUID> teamOf(UUID uuid) {
        return teamA.contains(uuid) ? teamA : (teamB.contains(uuid) ? teamB : null);
    }

    public List<UUID> oppositeTeam(UUID uuid) {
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
}
