package p.duelsEngine.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import p.duelsEngine.duel.Duel;

import java.util.List;
import java.util.UUID;

public class DuelEndEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Duel duel;
    private final List<UUID> winners;
    private final List<UUID> losers;
    private final boolean draw;

    public DuelEndEvent(Duel duel, List<UUID> winners, List<UUID> losers, boolean draw) {
        this.duel = duel;
        this.winners = winners;
        this.losers = losers;
        this.draw = draw;
    }
    public Duel getDuel() { return duel; }
    public List<UUID> getWinners() { return winners; }
    public List<UUID> getLosers() { return losers; }
    public boolean isDraw() { return draw; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}

