package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.util.ItemBuilder;

public class KitSelectorMenu extends Menu {

    private final DuelMode mode;

    public KitSelectorMenu(DuelsEngine plugin, DuelMode mode) {
        super(plugin, 6, "<#5fc8ff>Selecciona un kit");
        this.mode = mode;
    }

    @Override
    protected void build(Player viewer) {
        int slot = 10;
        for (Kit kit : plugin().getKitManager().all()) {
            if (slot >= 44) break;
            if (slot % 9 == 8) slot += 2;
            set(slot, new ItemBuilder(kit.icon())
                            .name("<#5fc8ff>" + kit.displayName())
                            .lore("<gray>Click para usar este kit.").glow().build(),
                    (p, t) -> {
                        p.closeInventory();
                        plugin().getMatchmakingManager().enqueue(p, mode, KitType.PREDEFINED, kit);
                        p.sendMessage("§aHas entrado a la cola con kit §f" + kit.displayName());
                    });
            slot++;
        }
        set(49, new ItemBuilder(Material.ARROW).name("<gray>Volver").build(),
                (p, t) -> new ModeFlowMenu(plugin(), mode).open(p));
    }
}

