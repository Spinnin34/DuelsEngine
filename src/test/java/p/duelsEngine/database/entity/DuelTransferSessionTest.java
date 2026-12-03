package p.duelsEngine.database.entity;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DuelTransferSessionTest {

    @Test
    void startsWaitingAndTracksArrivalAndClaimTransitions() {
        Instant created = Instant.parse("2026-07-21T12:00:00Z");
        Instant expires = created.plusSeconds(30);
        DuelTransferSession session = new DuelTransferSession(
                "session-id", "ONE_V_ONE", "CURRENT", null,
                "a", "b", "a,b", "payload", created, expires);

        assertEquals("WAITING", session.getState());
        assertEquals("", session.getArrived());
        assertNull(session.getClaimedBy());
        assertEquals(expires, session.getExpiresAt());

        session.setArrived("a,b");
        session.setState("ACTIVE");
        session.setClaimedBy("duels-1");

        assertEquals("a,b", session.getArrived());
        assertEquals("ACTIVE", session.getState());
        assertEquals("duels-1", session.getClaimedBy());
        assertTrue(!session.getUpdatedAt().isBefore(created));
    }

    @Test
    void storesPracticeDifficultyForRemotePractice() {
        Instant created = Instant.parse("2026-07-21T12:00:00Z");
        DuelTransferSession session = new DuelTransferSession(
                "practice-session", "PRACTICE", "MIRROR", null, "HARD",
                "player", "", "player", "payload", created, created.plusSeconds(30));

        assertEquals("PRACTICE", session.getMode());
        assertEquals("HARD", session.getPracticeDifficulty());
        assertEquals("player", session.getParticipants());
    }

    @Test
    void rejectsInvalidStateRegressionAfterClaim() {
        Instant created = Instant.parse("2026-07-21T12:00:00Z");
        DuelTransferSession session = new DuelTransferSession(
                "state-session", "ONE_V_ONE", "CURRENT", null,
                "a", "b", "a,b", "payload", created, created.plusSeconds(30));

        assertTrue(session.transitionTo(DuelTransferSession.ACTIVE, DuelTransferSession.WAITING));
        assertTrue(!session.transitionTo(DuelTransferSession.CANCELLED, DuelTransferSession.WAITING));
        assertEquals(DuelTransferSession.ACTIVE, session.getState());
        assertTrue(session.transitionTo(DuelTransferSession.COMPLETED, DuelTransferSession.ACTIVE));
        assertTrue(!session.transitionTo(DuelTransferSession.CANCELLED,
                DuelTransferSession.WAITING, DuelTransferSession.ACTIVE));
        assertEquals(DuelTransferSession.COMPLETED, session.getState());
    }
}
