package p.duelsEngine.cosmetics;

import org.bukkit.Material;
import org.bukkit.Particle;

/**
 * Trails (estela de partículas) que el jugador puede equipar.
 */
public enum Trail {
    NONE("Ninguno", Material.BARRIER, null),
    HEARTS("Corazones", Material.RED_DYE, Particle.HEART),
    FLAME("Llama", Material.BLAZE_POWDER, Particle.FLAME),
    SOUL("Alma", Material.SOUL_SAND, Particle.SOUL),
    NOTES("Notas", Material.NOTE_BLOCK, Particle.NOTE),
    END_ROD("Estrellas", Material.END_ROD, Particle.END_ROD),
    PORTAL("Portal", Material.ENDER_PEARL, Particle.PORTAL),
    SNOWFLAKE("Nieve", Material.SNOWBALL, Particle.SNOWFLAKE),
    HAPPY_VILLAGER("Felicidad", Material.EMERALD, Particle.HAPPY_VILLAGER);

    public final String displayName;
    public final Material icon;
    public final Particle particle;

    Trail(String displayName, Material icon, Particle particle) {
        this.displayName = displayName;
        this.icon = icon;
        this.particle = particle;
    }

    public static Trail fromId(String id) {
        if (id == null) return NONE;
        try { return Trail.valueOf(id); } catch (Exception e) { return NONE; }
    }
}

