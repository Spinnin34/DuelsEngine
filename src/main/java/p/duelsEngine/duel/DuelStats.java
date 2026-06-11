package p.duelsEngine.duel;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.DoubleAdder;

/**
 * Estadísticas en vivo de un duelo, agregadas por jugador.
 * Thread-safe para el caso (raro) en el que eventos asíncronos las toquen.
 */
public class DuelStats {

    public static class Entry {
        public final AtomicInteger hits = new AtomicInteger();
        public final AtomicInteger hitsTaken = new AtomicInteger();
        public final DoubleAdder damageDealt = new DoubleAdder();
        public final DoubleAdder damageTaken = new DoubleAdder();
        public final AtomicInteger longestCombo = new AtomicInteger();
        public final AtomicInteger currentCombo = new AtomicInteger();
        public final AtomicInteger kills = new AtomicInteger();
    }

    private final ConcurrentHashMap<UUID, Entry> map = new ConcurrentHashMap<>();

    public Entry of(UUID uuid) {
        return map.computeIfAbsent(uuid, k -> new Entry());
    }

    public void registerHit(UUID attacker, UUID victim, double damage) {
        Entry a = of(attacker);
        a.hits.incrementAndGet();
        a.damageDealt.add(damage);
        int combo = a.currentCombo.incrementAndGet();
        a.longestCombo.accumulateAndGet(combo, Math::max);

        Entry v = of(victim);
        v.hitsTaken.incrementAndGet();
        v.damageTaken.add(damage);
        v.currentCombo.set(0); // se rompe el combo del que recibe
    }
}
