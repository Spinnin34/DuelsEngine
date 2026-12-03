package p.duelsEngine.ui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitManager;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

/**
 * Vista y editor de layout personal para un kit predefinido.
 */
public class KitLayoutMenu implements org.bukkit.inventory.InventoryHolder {

    public static final String EDIT_PERMISSION = "duelsengine.kit.customize";

    private final DuelsEngine plugin;
    private final DuelMode mode;
    private final Kit kit;
    private Inventory inv;
    private boolean editable;

    public KitLayoutMenu(DuelsEngine plugin, DuelMode mode, Kit kit) {
        this.plugin = plugin;
        this.mode = mode;
        this.kit = kit;
    }

    @Override
    public Inventory getInventory() { return inv; }

    public void open(Player viewer) {
        editable = viewer.hasPermission(EDIT_PERMISSION);
        inv = Bukkit.createInventory(this, 54,
                Messages.raw((editable ? "<#5fc8ff>Editar kit: " : "<#5fc8ff>Ver kit: ") + "<yellow>" + kit.id()));

        KitManager.KitLoadout loadout = plugin.getKitManager().loadoutFor(viewer, kit);
        for (int i = 0; i < 36 && i < loadout.contents().length; i++) {
            inv.setItem(i, clone(loadout.contents()[i]));
        }

        ItemStack[] armor = loadout.armor();
        inv.setItem(36, armor.length > 3 ? clone(armor[3]) : null); // helmet
        inv.setItem(37, armor.length > 2 ? clone(armor[2]) : null); // chest
        inv.setItem(38, armor.length > 1 ? clone(armor[1]) : null); // legs
        inv.setItem(39, armor.length > 0 ? clone(armor[0]) : null); // boots
        inv.setItem(40, clone(loadout.offhand()));

        ItemStack pane = new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(" ").build();
        for (int i = 41; i <= 44; i++) inv.setItem(i, pane);
        for (int i = 46; i <= 47; i++) inv.setItem(i, pane);
        for (int i = 51; i <= 52; i++) inv.setItem(i, pane);

        boolean personal = plugin.getKitManager().hasPersonalLoadout(viewer.getUniqueId(), kit);
        inv.setItem(45, new ItemBuilder(Material.DIAMOND_SWORD)
                .name("<green><b>Usar este kit</b>")
                .lore("<gray>Entra a la cola con este kit.").glow().build());
        inv.setItem(48, new ItemBuilder(personal ? Material.CAULDRON : Material.LIGHT_GRAY_DYE)
                .name(personal ? "<yellow><b>Resetear layout</b>" : "<gray>Layout base")
                .lore(personal
                        ? "<gray>Borra solo tu organización personal."
                        : "<gray>Aún no tienes layout guardado.").build());
        inv.setItem(49, new ItemBuilder(editable ? Material.LIME_CONCRETE : Material.BARRIER)
                .name(editable ? "<green><b>Guardar para mí</b>" : "<red><b>Sin permiso para editar</b>")
                .lore(editable
                        ? "<gray>Guarda esta organización solo para ti."
                        : "<gray>Puedes ver el kit, pero no modificarlo.").glow().build());
        inv.setItem(50, new ItemBuilder(Material.ARROW)
                .name("<gray>Volver").build());
        inv.setItem(53, new ItemBuilder(Material.BOOK)
                .name("<#5fc8ff>Slots del kit")
                .lore("<gray>0-35: inventario y hotbar.",
                      "<gray>36-40: casco, peto, leggings, botas y offhand.").build());

        viewer.openInventory(inv);
        Sounds.open(viewer);
    }

    private static ItemStack clone(ItemStack item) {
        return item == null ? null : item.clone();
    }

    public void handleClick(InventoryClickEvent e) {
        int slot = e.getRawSlot();
        if (!(e.getWhoClicked() instanceof Player p)) {
            e.setCancelled(true);
            return;
        }
        if (e.getClickedInventory() != inv || slot < 0) {
            e.setCancelled(true);
            return;
        }

        if (slot >= 0 && slot <= 40) {
            if (!editable || !isEditableClick(e.getClick())) {
                e.setCancelled(true);
                if (!editable) Sounds.error(p);
            }
            return;
        }

        e.setCancelled(true);
        switch (slot) {
            case 45 -> useKit(p);
            case 48 -> reset(p);
            case 49 -> save(p);
            case 50 -> {
                Sounds.back(p);
                p.closeInventory();
                new KitSelectorMenu(plugin, mode).open(p);
            }
            default -> { /* decorative */ }
        }
    }

    public void handleDrag(InventoryDragEvent e) {
        if (!editable) {
            e.setCancelled(true);
            return;
        }
        for (int slot : e.getRawSlots()) {
            if (slot < 0 || slot > 40) {
                e.setCancelled(true);
                return;
            }
        }
    }

    public void handleClose(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player p && !isEmpty(p.getItemOnCursor())) {
            p.setItemOnCursor(null);
        }
    }

    private boolean isEditableClick(ClickType type) {
        return type == ClickType.LEFT || type == ClickType.RIGHT;
    }

    private void useKit(Player p) {
        if (!isEmpty(p.getItemOnCursor())) {
            Messages.sendRaw(p, "<red>Coloca el item que tienes en el cursor antes de continuar.");
            Sounds.error(p);
            return;
        }
        p.closeInventory();
        if (mode == DuelMode.PARTY) {
            plugin.getPartyManager().startPartyDuel(p, KitType.PREDEFINED, kit);
            return;
        }
        if (plugin.getMatchmakingManager().enqueue(p, mode, KitType.PREDEFINED, kit)) {
            Messages.sendRaw(p, "&aHas entrado a la cola con kit &f" + kit.promoDisplayName());
        }
    }

    private void reset(Player p) {
        if (!editable) {
            Messages.sendRaw(p, "<red>No tienes permiso para modificar layouts.");
            Sounds.error(p);
            return;
        }
        if (!isEmpty(p.getItemOnCursor())) {
            Messages.sendRaw(p, "<red>Coloca el item que tienes en el cursor antes de resetear.");
            Sounds.error(p);
            return;
        }
        if (plugin.getKitManager().deletePersonalLoadout(p.getUniqueId(), kit)) {
            Messages.sendRaw(p, "<yellow>Tu layout de &f" + kit.promoDisplayName() + " <yellow>se ha reseteado.");
        } else {
            Messages.sendRaw(p, "<gray>No tenías layout personal para este kit.");
        }
        new KitLayoutMenu(plugin, mode, kit).open(p);
    }

    private void save(Player p) {
        if (!editable) {
            Messages.sendRaw(p, "<red>No tienes permiso para modificar layouts.");
            Sounds.error(p);
            return;
        }
        if (!isEmpty(p.getItemOnCursor())) {
            Messages.sendRaw(p, "<red>Coloca el item que tienes en el cursor antes de guardar.");
            Sounds.error(p);
            return;
        }

        ItemStack[] contents = new ItemStack[36];
        for (int i = 0; i < 36; i++) contents[i] = clone(inv.getItem(i));
        ItemStack[] armor = new ItemStack[4];
        armor[0] = clone(inv.getItem(39));
        armor[1] = clone(inv.getItem(38));
        armor[2] = clone(inv.getItem(37));
        armor[3] = clone(inv.getItem(36));
        ItemStack offhand = clone(inv.getItem(40));

        try {
            plugin.getKitManager().savePersonalLoadout(p.getUniqueId(), kit, contents, armor, offhand);
            Messages.sendRaw(p, "<green>Layout guardado para &f" + kit.promoDisplayName() + "<green>.");
            Sounds.success(p);
        } catch (Exception ex) {
            Messages.sendRaw(p, "<red>Error al guardar: " + ex.getMessage());
            Sounds.error(p);
        }
        new KitLayoutMenu(plugin, mode, kit).open(p);
    }

    private boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir();
    }

    public static class Bridge {
        public static boolean handle(InventoryClickEvent e) {
            if (e.getInventory().getHolder() instanceof KitLayoutMenu m) {
                m.handleClick(e);
                return true;
            }
            return false;
        }

        public static boolean handleDrag(InventoryDragEvent e) {
            if (e.getInventory().getHolder() instanceof KitLayoutMenu m) {
                m.handleDrag(e);
                return true;
            }
            return false;
        }

        public static boolean handleClose(InventoryCloseEvent e) {
            if (e.getInventory().getHolder() instanceof KitLayoutMenu m) {
                m.handleClose(e);
                return true;
            }
            return false;
        }
    }
}
