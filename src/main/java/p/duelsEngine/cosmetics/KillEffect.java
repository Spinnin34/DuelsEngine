package p.duelsEngine.cosmetics;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;

/**
 * Efecto al matar a un oponente.
 */
public enum KillEffect {
    NONE("Ninguno", Material.BARRIER, null, null),
    LIGHTNING("Rayo", Material.LIGHTNING_ROD, Particle.ELECTRIC_SPARK, Sound.ENTITY_LIGHTNING_BOLT_THUNDER),
    EXPLOSION("Explosión", Material.TNT, Particle.EXPLOSION_EMITTER, Sound.ENTITY_GENERIC_EXPLODE),
    FIREWORK("Fuegos", Material.FIREWORK_ROCKET, Particle.FIREWORK, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST),
    SOULS("Almas", Material.SOUL_LANTERN, Particle.SOUL, Sound.BLOCK_SOUL_SAND_BREAK),
    WITCH("Bruja", Material.POTION, Particle.WITCH, Sound.ENTITY_WITCH_DEATH),
    DRAGON("Dragón", Material.DRAGON_HEAD, Particle.DRAGON_BREATH, Sound.ENTITY_ENDER_DRAGON_GROWL);

    public final String displayName;
    public final Material icon;
    public final Particle particle;
    public final Sound sound;

    KillEffect(String displayName, Material icon, Particle particle, Sound sound) {
        this.displayName = displayName;
        this.icon = icon;
        this.particle = particle;
        this.sound = sound;
    }

    public static KillEffect fromId(String id) {
        if (id == null) return NONE;
        try { return KillEffect.valueOf(id); } catch (Exception e) { return NONE; }
    }
}

