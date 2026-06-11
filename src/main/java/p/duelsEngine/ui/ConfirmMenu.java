package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Sounds;

import java.util.function.Consumer;

/**
 * Menú genérico de confirmación SÍ / NO.
 */
public class ConfirmMenu extends Menu {

    private final String question;
    private final Consumer<Player> onConfirm;
    private final Consumer<Player> onCancel;

    public ConfirmMenu(DuelsEngine plugin, String question,
                       Consumer<Player> onConfirm, Consumer<Player> onCancel) {
        super(plugin, 3, "<#ff5cab>¿Estás seguro?");
        this.question = question;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    @Override
    protected void build(Player viewer) {
        for (int i = 0; i < 27; i++) {
            set(i, new ItemBuilder(Material.BLACK_STAINED_GLASS_PANE).name(" ").build());
        }
        set(13, new ItemBuilder(Material.PAPER)
                .name("<#ffd700>" + question)
                .lore("<gray>Esta acción puede ser <red>irreversible<gray>.").build());
        set(11, new ItemBuilder(Material.LIME_CONCRETE)
                .name("<green><b>Confirmar</b>")
                .lore("<gray>Click para continuar.").glow().build(),
                (p, t) -> { Sounds.success(p); p.closeInventory(); if (onConfirm != null) onConfirm.accept(p); });
        set(15, new ItemBuilder(Material.RED_CONCRETE)
                .name("<red><b>Cancelar</b>")
                .lore("<gray>Click para cancelar.").build(),
                (p, t) -> { Sounds.back(p); p.closeInventory(); if (onCancel != null) onCancel.accept(p); });
    }
}

