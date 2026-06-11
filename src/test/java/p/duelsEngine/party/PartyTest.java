package p.duelsEngine.party;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartyTest {

    @Test
    void leaderIsInitialMember() {
        UUID leader = UUID.randomUUID();

        Party party = new Party(leader);

        assertEquals(leader, party.leader());
        assertEquals(1, party.size());
        assertTrue(party.isMember(leader));
    }
}
