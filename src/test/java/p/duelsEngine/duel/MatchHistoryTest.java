package p.duelsEngine.duel;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MatchHistoryTest {

    @Test
    void keepsMostRecentEntriesPerPlayer() {
        MatchHistory history = new MatchHistory(2);
        UUID player = UUID.randomUUID();

        history.push(player, entry(1));
        history.push(player, entry(2));
        history.push(player, entry(3));

        assertEquals(2, history.last(player).size());
        assertEquals(3, history.last(player).get(0).endedAt());
        assertEquals(2, history.last(player).get(1).endedAt());
    }

    private MatchHistory.Entry entry(long endedAt) {
        return new MatchHistory.Entry(endedAt, "ONE_V_ONE", true, false,
                "Opponent", 10, 1000L, 3, 12.5, "arena", "kit",
                1, 2, 1, 4.0);
    }
}
