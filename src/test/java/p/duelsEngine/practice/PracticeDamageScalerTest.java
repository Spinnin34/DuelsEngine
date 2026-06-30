package p.duelsEngine.practice;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PracticeDamageScalerTest {

    @Test
    void scalesBaseDamageToPreserveDesiredFinalDamageRatio() {
        assertEquals(5.0, PracticeDamageScaler.scaledBaseDamage(10.0, 8.0, 4.0), 0.001);
        assertEquals(15.0, PracticeDamageScaler.scaledBaseDamage(10.0, 8.0, 12.0), 0.001);
    }

    @Test
    void fallsBackSafelyWhenOriginalDamageCannotBeScaled() {
        assertEquals(6.0, PracticeDamageScaler.scaledBaseDamage(0.0, 3.0, 6.0), 0.001);
        assertEquals(6.0, PracticeDamageScaler.scaledBaseDamage(8.0, 0.0, 6.0), 0.001);
        assertEquals(0.0, PracticeDamageScaler.scaledBaseDamage(8.0, 4.0, -1.0), 0.001);
    }
}
