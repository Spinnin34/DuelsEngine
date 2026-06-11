package p.duelsEngine.elo;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EloCalculatorTest {

    @Test
    void equalEloUsesHalfKFactor() {
        assertEquals(13, EloCalculator.delta(1000, 1000, 25));
    }

    @Test
    void upsetAwardsMoreThanExpectedWin() {
        int upset = EloCalculator.delta(800, 1200, 25);
        int expected = EloCalculator.delta(1200, 800, 25);

        assertTrue(upset > expected);
        assertTrue(expected >= 1);
    }
}
