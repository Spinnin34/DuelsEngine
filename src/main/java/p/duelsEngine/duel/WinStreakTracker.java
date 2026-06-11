package p.duelsEngine.duel;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracker en memoria de la racha actual de victorias por jugador (sesión).
 * Se guarda también en PlayerProfile para persistir entre sesiones.
 */
public class WinStreakTracker {

    private final ConcurrentHashMap<UUID, Integer> sessionStreaks = new ConcurrentHashMap<>();

    public int onWin(UUID uuid) {
        return sessionStreaks.merge(uuid, 1, Integer::sum);
    }

    public void onLoss(UUID uuid) {
        sessionStreaks.put(uuid, 0);
    }

    public int current(UUID uuid) {
        return sessionStreaks.getOrDefault(uuid, 0);
    }

    public void reset(UUID uuid) {
        sessionStreaks.remove(uuid);
    }
}

