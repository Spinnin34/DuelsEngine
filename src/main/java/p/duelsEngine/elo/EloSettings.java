package p.duelsEngine.elo;

import org.bukkit.configuration.file.FileConfiguration;

public final class EloSettings {

    private EloSettings() {}

    public static double duelMultiplier(FileConfiguration config, String mode, String kitType, String predefinedKit) {
        return modeMultiplier(config, mode) * kitMultiplier(config, kitType, predefinedKit);
    }

    public static double scopedMultiplier(FileConfiguration config, String mode, String kit) {
        return modeMultiplier(config, mode) * scopedKitMultiplier(config, kit);
    }

    private static double modeMultiplier(FileConfiguration config, String mode) {
        return multiplier(config, "duel.elo-mode-multipliers", mode, 1.0);
    }

    private static double kitMultiplier(FileConfiguration config, String kitType, String predefinedKit) {
        if (predefinedKit != null && !predefinedKit.isBlank()) {
            Double specific = configuredMultiplier(config, "duel.elo-kit-multipliers", predefinedKit);
            if (specific != null) return specific;
        }
        return multiplier(config, "duel.elo-kit-type-multipliers", kitType, 1.0);
    }

    private static double scopedKitMultiplier(FileConfiguration config, String kit) {
        Double specific = configuredMultiplier(config, "duel.elo-kit-multipliers", kit);
        if (specific != null) return specific;
        return multiplier(config, "duel.elo-kit-type-multipliers", kit, 1.0);
    }

    private static double multiplier(FileConfiguration config, String basePath, String key, double fallback) {
        Double configured = configuredMultiplier(config, basePath, key);
        return configured == null ? fallback : configured;
    }

    private static Double configuredMultiplier(FileConfiguration config, String basePath, String key) {
        if (config == null || key == null || key.isBlank()) return null;
        String clean = key.trim();
        for (String candidate : new String[] { clean, clean.toUpperCase(java.util.Locale.ROOT),
                clean.toLowerCase(java.util.Locale.ROOT) }) {
            String path = basePath + "." + candidate;
            if (config.isSet(path)) return Math.max(0.0, config.getDouble(path));
        }
        return null;
    }
}
