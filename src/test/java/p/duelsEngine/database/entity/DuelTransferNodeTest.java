package p.duelsEngine.database.entity;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DuelTransferNodeTest {

    @Test
    void readinessRequiresFreshReadyHeartbeatAndMatchingKit() {
        Instant now = Instant.parse("2026-07-21T12:00:00Z");
        DuelTransferNode node = new DuelTransferNode(
                "duels-1", "1.0.0", 2, 1, true, "ENABLED", "iron,crystal", now);

        assertTrue(node.isReadyAt(now.plusSeconds(10), Duration.ofSeconds(20)));
        assertTrue(node.hasKit("IRON"));
        assertFalse(node.hasKit("missing"));
        assertFalse(node.isReadyAt(now.plusSeconds(26), Duration.ofSeconds(20)));
        assertTrue(node.isReadyAt(now.plusSeconds(25), Duration.ofSeconds(20), Duration.ofSeconds(10)));
        assertFalse(node.isReadyAt(now.plusSeconds(31), Duration.ofSeconds(20), Duration.ofSeconds(10)));

        node.markOffline(now.plusSeconds(11));
        assertFalse(node.isReadyAt(now.plusSeconds(11), Duration.ofSeconds(20)));
    }
}
