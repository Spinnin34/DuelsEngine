package p.duelsEngine.cosmetics;

import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;

/**
 * Animación de victoria al final del duelo.
 */
public enum WinEffect {
    NONE("Ninguno", Material.BARRIER, null),
    PINK_BURST("Estallido Rosa", Material.PINK_DYE, FireworkEffect.builder()
            .withColor(Color.fromRGB(0xFF5CAB), Color.fromRGB(0xFFD700))
            .with(FireworkEffect.Type.BALL_LARGE).flicker(true).trail(true).build()),
    BLUE_STAR("Estrella Azul", Material.NETHER_STAR, FireworkEffect.builder()
            .withColor(Color.fromRGB(0x5FC8FF), Color.WHITE)
            .with(FireworkEffect.Type.STAR).flicker(true).trail(true).build()),
    GOLDEN_BURST("Lluvia Dorada", Material.GOLD_INGOT, FireworkEffect.builder()
            .withColor(Color.fromRGB(0xFFD700))
            .with(FireworkEffect.Type.BURST).trail(true).build()),
    PURPLE_RAIN("Lluvia Púrpura", Material.AMETHYST_SHARD, FireworkEffect.builder()
            .withColor(Color.fromRGB(0xA455FF), Color.fromRGB(0xFF5CAB))
            .with(FireworkEffect.Type.CREEPER).flicker(true).build()),
    CONFETTI("Confeti", Material.PAPER, FireworkEffect.builder()
            .withColor(Color.RED, Color.LIME, Color.AQUA, Color.YELLOW)
            .with(FireworkEffect.Type.BALL).flicker(true).trail(true).build());

    public final String displayName;
    public final Material icon;
    public final FireworkEffect effect;

    WinEffect(String displayName, Material icon, FireworkEffect effect) {
        this.displayName = displayName;
        this.icon = icon;
        this.effect = effect;
    }

    public static WinEffect fromId(String id) {
        if (id == null) return NONE;
        try { return WinEffect.valueOf(id); } catch (Exception e) { return NONE; }
    }
}

