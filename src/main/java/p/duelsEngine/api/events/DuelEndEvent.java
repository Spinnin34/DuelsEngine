package p.duelsEngine.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import p.duelsEngine.duel.Duel;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class DuelEndEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Duel duel;
    private final List<UUID> winners;
    private final List<UUID> losers;
    private final boolean draw;
    private final Map<UUID, Integer> eloDeltas;

    public DuelEndEvent(Duel duel, List<UUID> winners, List<UUID> losers, boolean draw) {
        this(duel, winners, losers, draw, Map.of());
    }

    public DuelEndEvent(Duel duel, List<UUID> winners, List<UUID> losers, boolean draw,
                        Map<UUID, Integer> eloDeltas) {
        this.duel = duel;
        this.winners = winners;
        this.losers = losers;
        this.draw = draw;
        this.eloDeltas = eloDeltas == null ? Map.of() : Map.copyOf(eloDeltas);
    }
    public Duel getDuel() { return duel; }
    public List<UUID> getWinners() { return winners; }
    public List<UUID> getLosers() { return losers; }
    public boolean isDraw() { return draw; }
    public int getEloDelta(UUID playerId) { return eloDeltas.getOrDefault(playerId, 0); }
    public Map<UUID, Integer> getEloDeltas() { return eloDeltas; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}

