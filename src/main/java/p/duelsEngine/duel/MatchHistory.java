package p.duelsEngine.duel;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Modelo compartido del historial persistido en base de datos.
 */
public class MatchHistory {

    public record Entry(long endedAt, String mode, boolean won, boolean draw,
                        String opponent, int eloDelta, long durationMs,
                        int hits, double damage, String arena, String kit,
                        int kills, int longestCombo, int criticalHits,
                        double damageTaken) {}

    private final int maxPerPlayer;
    private final Map<UUID, Deque<Entry>> map = new ConcurrentHashMap<>();

    public MatchHistory(int maxPerPlayer) {
        this.maxPerPlayer = maxPerPlayer;
    }

    public void push(UUID player, Entry entry) {
        Deque<Entry> q = map.computeIfAbsent(player, k -> new ArrayDeque<>());
        synchronized (q) {
            q.addFirst(entry);
            while (q.size() > maxPerPlayer) q.removeLast();
        }
    }

    public List<Entry> last(UUID player) {
        Deque<Entry> q = map.get(player);
        if (q == null) return Collections.emptyList();
        synchronized (q) { return new ArrayList<>(q); }
    }
}

