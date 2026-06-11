package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.cosmetics.KillEffect;
import p.duelsEngine.cosmetics.Trail;
import p.duelsEngine.cosmetics.WinEffect;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Sounds;

/**
 * Selector de cosméticos: trail, kill effect y win effect.
 */
public class CosmeticsMenu extends Menu {

    public CosmeticsMenu(DuelsEngine plugin) {
        super(plugin, 6, "<gradient:#a455ff:#ff5cab>✦ Cosméticos ✦</gradient>");
    }

    @Override
    protected void build(Player viewer) {
        for (int i = 0; i < 54; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8)
                set(i, new ItemBuilder(Material.MAGENTA_STAINED_GLASS_PANE).name(" ").build());
        }

        PlayerProfile prof = plugin().getProfileRepository().getCached(viewer.getUniqueId());
        if (prof == null) {
            set(22, new ItemBuilder(Material.BARRIER).name("<red>Cargando perfil...").build());
            return;
        }

        // Trails
        set(10, header("Trails", "<gray>Estela que te sigue durante el duelo."));
        Trail current1 = Trail.fromId(prof.getTrail());
        int slot = 19;
        for (Trail t : Trail.values()) {
            if (slot >= 28) break;
            boolean eq = t == current1;
            set(slot++, item(t.icon, t.displayName, eq, "Trail"),
                    (p, type) -> { Sounds.click(p); prof.setTrail(t.name());
                        plugin().getProfileRepository().save(prof);
                        new CosmeticsMenu(plugin()).open(p); });
        }

        // Kill Effects
        set(28, header("Kill Effects", "<gray>Efecto al eliminar un oponente."));
        KillEffect current2 = KillEffect.fromId(prof.getKillEffect());
        slot = 37;
        for (KillEffect k : KillEffect.values()) {
            if (slot >= 44) break;
            boolean eq = k == current2;
            set(slot++, item(k.icon, k.displayName, eq, "Kill Effect"),
                    (p, type) -> { Sounds.click(p); prof.setKillEffect(k.name());
                        plugin().getProfileRepository().save(prof);
                        new CosmeticsMenu(plugin()).open(p); });
        }

        // Win Effects
        set(46, header("Win Effects", "<gray>Animación al ganar."));
        WinEffect current3 = WinEffect.fromId(prof.getWinEffect());
        slot = 47;
        for (WinEffect w : WinEffect.values()) {
            if (slot >= 53) break;
            boolean eq = w == current3;
            set(slot++, item(w.icon, w.displayName, eq, "Win Effect"),
                    (p, type) -> { Sounds.click(p); prof.setWinEffect(w.name());
                        plugin().getProfileRepository().save(prof);
                        new CosmeticsMenu(plugin()).open(p); });
        }

        set(45, new ItemBuilder(Material.OAK_DOOR).name("<gray>Volver").build(),
                (p, t) -> { Sounds.back(p); new MainMenu(plugin()).open(p); });
    }

    private org.bukkit.inventory.ItemStack header(String name, String lore) {
        return new ItemBuilder(Material.BOOK)
                .name("<#a455ff><b>" + name + "</b>")
                .lore(lore).glow().build();
    }

    private org.bukkit.inventory.ItemStack item(Material icon, String name, boolean equipped, String category) {
        ItemBuilder b = new ItemBuilder(icon)
                .name((equipped ? "<#43d684><b>● " : "<gray>") + name)
                .lore(equipped ? "<green>Equipado." : "<yellow>Click para equipar.");
        if (equipped) b.glow();
        return b.build();
    }
}

