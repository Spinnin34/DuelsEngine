package p.duelsEngine.elo;

import org.junit.jupiter.api.Test;
import p.duelsEngine.database.entity.PlayerProfile;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RankManagerTest {

    private final RankManager ranks = new RankManager(2000, List.of(
            new Rank("BRONZE", "Bronce", 0),
            new Rank("SILVER", "Plata", 1),
            new Rank("GOLD", "Oro", 2),
            new Rank("PLATINUM", "Platino", 3)
    ));

    @Test
    void promotesWithOverflowAndNeverDemotes() {
        PlayerProfile profile = new PlayerProfile(UUID.randomUUID(), "Player", 100);

        assertTrue(ranks.applyEloDelta(profile, 1900));
        assertEquals(1, profile.getRankIndex());
        assertEquals(0, ranks.progressElo(profile));
        assertEquals(2000, ranks.totalElo(profile));

        assertFalse(ranks.applyEloDelta(profile, -500));
        assertEquals(1, profile.getRankIndex());
        assertEquals(0, ranks.progressElo(profile));
        assertEquals(2000, ranks.totalElo(profile));

        assertTrue(ranks.applyEloDelta(profile, 2500));
        assertEquals(2, profile.getRankIndex());
        assertEquals(500, ranks.progressElo(profile));
        assertEquals(4500, ranks.totalElo(profile));
    }

    @Test
    void manualTotalPromotesButCannotCrossPermanentFloorDownwards() {
        PlayerProfile profile = new PlayerProfile(UUID.randomUUID(), "Player", 100);

        assertTrue(ranks.setTotalElo(profile, 6100));
        assertEquals(3, profile.getRankIndex());
        assertEquals(100, ranks.progressElo(profile));
        assertEquals(6100, ranks.totalElo(profile));

        assertFalse(ranks.setTotalElo(profile, 50));
        assertEquals(3, profile.getRankIndex());
        assertEquals(0, ranks.progressElo(profile));
        assertEquals(6000, ranks.totalElo(profile));
    }

    @Test
    void normalizesLegacyProgressThatAlreadyReachedThreshold() {
        PlayerProfile profile = new PlayerProfile(UUID.randomUUID(), "Player", 2000);

        assertTrue(ranks.normalize(profile));
        assertEquals(1, profile.getRankIndex());
        assertEquals(0, ranks.progressElo(profile));
        assertEquals(2000, ranks.totalElo(profile));
    }
}
