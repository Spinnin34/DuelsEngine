package p.duelsEngine.ui.admin;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.ui.ChatInput;
import p.duelsEngine.ui.ConfirmMenu;
import p.duelsEngine.ui.PaginatedMenu;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.PluginIds;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

import java.util.ArrayList;

/**
 * Lista paginada de kits con acciones: editar, previsualizar, eliminar, crear nuevo.
 */
public class KitManagementMenu extends PaginatedMenu<Kit> {

    public KitManagementMenu(DuelsEngine plugin) {
        super(plugin, "<#ff5cab>Gestión de Kits", new ArrayList<>(plugin.getKitManager().all()));
    }

    @Override
    protected ItemStack renderItem(Kit item, Player viewer) {
        return new ItemBuilder(item.icon())
                .name("<#5fc8ff>" + item.promoDisplayName())
                .lore("<gray>ID: <yellow>" + item.id(),
                      "<gray>Promo: <yellow>" + (item.hasPromoTag() ? item.promoTag() : "Sin tag"),
                      "<gray>Items: <yellow>" + countNonNull(item.contents()),
                      " ",
                      "<yellow>▶ Click izq.: <gray>editar contenidos",
                      "<yellow>▶ Click der.: <gray>cambiar icono",
                      "<red>▶ Shift+Click: <gray>eliminar")
                .glow().build();
    }

    private static int countNonNull(org.bukkit.inventory.ItemStack[] arr) {
        int n = 0;
        for (var i : arr) if (i != null && i.getType() != Material.AIR) n++;
        return n;
    }

    @Override
    protected void onItemClick(Player viewer, Kit kit, org.bukkit.event.inventory.ClickType type) {
        if (type.isShiftClick()) {
            Sounds.click(viewer);
            new ConfirmMenu(plugin(),
                    "Eliminar el kit '" + kit.id() + "'",
                    p -> {
                        if (plugin().getKitManager().delete(kit.id())) {
                            Messages.sendRaw(p, "&cKit &f" + kit.id() + " &celiminado.");
                            new KitManagementMenu(plugin()).open(p);
                        }
                    },
                    p -> new KitManagementMenu(plugin()).open(p)
            ).open(viewer);
            return;
        }
        if (type.isRightClick()) {
            Sounds.click(viewer);
            ChatInput.await(viewer, "Escribe el nombre del Material para el icono (ej: NETHERITE_SWORD)",
                    text -> {
                        if (text == null) { new KitManagementMenu(plugin()).open(viewer); return; }
                        Material m = Material.matchMaterial(text.toUpperCase());
                        if (m == null) { Messages.sendRaw(viewer, "&cMaterial inválido."); }
                        else {
                            try {
                                plugin().getKitManager().saveFromPlayerLike(kit, m);
                                Messages.sendRaw(viewer, "&aIcono actualizado.");
                            } catch (Exception ex) { Messages.sendRaw(viewer, "&cError: " + ex.getMessage()); }
                        }
                        new KitManagementMenu(plugin()).open(viewer);
                    });
            return;
        }
        Sounds.click(viewer);
        new KitEditorMenu(plugin(), kit).open(viewer);
    }

    @Override
    protected void renderExtras(Player viewer) {
        set(45, new ItemBuilder(Material.OAK_DOOR).name("<gray>Volver").build(),
                (p, t) -> { Sounds.back(p); new AdminMenu(plugin()).open(p); });

        set(53, new ItemBuilder(Material.EMERALD)
                        .name("<#43d684><b>+ Crear nuevo kit</b>")
                        .lore("<gray>Equípate con el kit y escribe el ID.",
                              "<gray>Se guardará tu inventario actual.").glow().build(),
                (p, t) -> {
                    Sounds.click(p);
                    ChatInput.await(p, "Escribe el ID del nuevo kit (sin espacios)", text -> {
                        if (text == null) { new KitManagementMenu(plugin()).open(p); return; }
                        if (!PluginIds.isSafeId(text)) {
                            Messages.sendRaw(p, "&cID inválido. Usa 2-32 caracteres alfanuméricos, _ o -.");
                            new KitManagementMenu(plugin()).open(p);
                            return;
                        }
                        try {
                            plugin().getKitManager().saveFromPlayer(p, text, "&f" + text, Material.DIAMOND_SWORD);
                            Messages.sendRaw(p, "&aKit &f" + text + " &acreado.");
                        } catch (Exception ex) {
                            Messages.sendRaw(p, "&cError: " + ex.getMessage());
                        }
                        new KitManagementMenu(plugin()).open(p);
                    });
                });
    }
}

