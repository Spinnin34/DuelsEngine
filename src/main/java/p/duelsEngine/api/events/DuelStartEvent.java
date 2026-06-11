package p.duelsEngine.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import p.duelsEngine.duel.Duel;

public class DuelStartEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Duel duel;
    public DuelStartEvent(Duel duel) { this.duel = duel; }
    public Duel getDuel() { return duel; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}

