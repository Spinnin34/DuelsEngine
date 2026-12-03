package p.duelsEngine.elo;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EloSettingsTest {

    @Test
    void combinesModeAndKitTypeMultipliers() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("duel.elo-mode-multipliers.TWO_V_TWO", 1.10);
        config.set("duel.elo-kit-type-multipliers.MIRROR", 1.05);

        assertEquals(1.155, EloSettings.duelMultiplier(config, "TWO_V_TWO", "MIRROR", null), 0.0001);
    }

    @Test
    void predefinedKitOverrideWinsOverKitType() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("duel.elo-mode-multipliers.ONE_V_ONE", 1.00);
        config.set("duel.elo-kit-type-multipliers.PREDEFINED", 0.75);
        config.set("duel.elo-kit-multipliers.iron", 1.20);

        assertEquals(1.20, EloSettings.duelMultiplier(config, "ONE_V_ONE", "PREDEFINED", "iron"), 0.0001);
    }
}
