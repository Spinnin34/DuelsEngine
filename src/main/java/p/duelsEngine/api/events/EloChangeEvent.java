package p.duelsEngine.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

public class EloChangeEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final UUID player;
    private final int oldElo;
    private final int newElo;
    private final boolean rankUp;

    public EloChangeEvent(UUID player, int oldElo, int newElo, boolean rankUp) {
        this.player = player;
        this.oldElo = oldElo;
        this.newElo = newElo;
        this.rankUp = rankUp;
    }
    public UUID getPlayer() { return player; }
    public int getOldElo() { return oldElo; }
    public int getNewElo() { return newElo; }
    public boolean isRankUp() { return rankUp; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}

