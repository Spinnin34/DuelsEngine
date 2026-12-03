package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;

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
            boolean personal = plugin().getKitManager().hasPersonalLoadout(viewer.getUniqueId(), kit);
            set(slot, new ItemBuilder(kit.icon())
                            .name("<#5fc8ff>" + kit.promoDisplayName())
                            .lore("<gray>Click izquierdo para usar.",
                                  "<gray>Click derecho para ver/organizar.",
                                  personal ? "<green>Layout personal guardado." : "<dark_gray>Sin layout personal.").glow().build(),
                    (p, t) -> {
                        if (t.isRightClick()) {
                            new KitLayoutMenu(plugin(), mode, kit).open(p);
                            return;
                        }
                        p.closeInventory();
                        if (mode == DuelMode.PARTY) {
                            plugin().getPartyManager().startPartyDuel(p, KitType.PREDEFINED, kit);
                            return;
                        }
                        if (plugin().getMatchmakingManager().enqueue(p, mode, KitType.PREDEFINED, kit)) {
                            Messages.sendRaw(p, "&aHas entrado a la cola con kit &f" + kit.promoDisplayName());
                        }
                    });
            slot++;
        }
        set(49, new ItemBuilder(Material.ARROW).name("<gray>Volver").build(),
                (p, t) -> new ModeFlowMenu(plugin(), mode).open(p));
    }
}

