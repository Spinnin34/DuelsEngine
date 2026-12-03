package p.duelsEngine.ui.admin;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.ui.ChatInput;
import p.duelsEngine.ui.Menu;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

/**
 * Editor visual de kit. Layout (6 filas):
 *  - Filas 0..3 (slots 0..35): hotbar + 3 filas de inventario (contents 0..35).
 *  - Fila 4 (36..44): armadura (36=helmet, 37=chest, 38=legs, 39=boots, 40=offhand) + acciones.
 *  - Fila 5 (45..53): controles (renombrar, guardar, cancelar).
 */
public class KitEditorMenu implements org.bukkit.inventory.InventoryHolder {

    private final DuelsEngine plugin;
    private final Kit kit;
    private Inventory inv;

    public KitEditorMenu(DuelsEngine plugin, Kit kit) {
        this.plugin = plugin;
        this.kit = kit;
    }

    @Override
    public Inventory getInventory() { return inv; }

    public void open(Player viewer) {
        inv = Bukkit.createInventory(this, 54,
                Messages.raw("<#5fc8ff>Editor: <yellow>" + kit.id()));

        // Cargar contenidos
        ItemStack[] contents = kit.contents();
        for (int i = 0; i < 36 && i < contents.length; i++) inv.setItem(i, contents[i] == null ? null : contents[i].clone());
        // Armadura: en Bukkit, getArmorContents() = [boots, legs, chest, helmet]
        ItemStack[] armor = kit.armor();
        inv.setItem(36, armor.length > 3 ? clone(armor[3]) : null); // helmet
        inv.setItem(37, armor.length > 2 ? clone(armor[2]) : null); // chest
        inv.setItem(38, armor.length > 1 ? clone(armor[1]) : null); // legs
        inv.setItem(39, armor.length > 0 ? clone(armor[0]) : null); // boots
        inv.setItem(40, kit.offhand() == null ? null : kit.offhand().clone());

        // Separadores
        ItemStack pane = new ItemBuilder(Material.PURPLE_STAINED_GLASS_PANE).name(" ").build();
        for (int i = 41; i <= 44; i++) inv.setItem(i, pane);
        for (int i = 45; i <= 53; i++) inv.setItem(i, pane);

        // Controles
        inv.setItem(45, new ItemBuilder(Material.NAME_TAG)
                .name("<#ffd700><b>Renombrar</b>")
                .lore("<gray>Display actual: " + kit.displayName(),
                      "<yellow>Click para cambiar.").build());
        inv.setItem(46, new ItemBuilder(Material.PAPER)
                .name("<#43d684><b>Tag promo</b>")
                .lore("<gray>Actual: <yellow>" + (kit.hasPromoTag() ? kit.promoTag() : "Sin tag"),
                      "<gray>Ejemplos: <white>&#ff5cab&lNEW<gray>, <white><#5fc8ff><b>PREVIEW",
                      "<gray>Sale delante del nombre, sin corchetes.",
                      "<gray>Escribe <white>off <gray>para quitarlo.").build());
        inv.setItem(48, new ItemBuilder(Material.HOPPER)
                .name("<#a455ff><b>Cargar a tu inventario</b>")
                .lore("<gray>Te equipa con este kit",
                      "<gray>(no afecta al guardado).").build());
        inv.setItem(49, new ItemBuilder(Material.LIME_CONCRETE)
                .name("<green><b>Guardar</b>")
                .lore("<gray>Persiste los cambios a disco.").glow().build());
        inv.setItem(50, new ItemBuilder(Material.BARRIER)
                .name("<red><b>Descartar y volver</b>").build());
        inv.setItem(53, new ItemBuilder(Material.BOOK)
                .name("<gray>Ayuda")
                .lore("<gray>Coloca items en los 36 slots superiores.",
                      "<gray>Slots 36-40 = casco, peto, leggings, botas, offhand.").build());

        viewer.openInventory(inv);
        Sounds.open(viewer);
    }

    private static ItemStack clone(ItemStack i) { return i == null ? null : i.clone(); }

    public void handleClick(InventoryClickEvent e) {
        int slot = e.getRawSlot();
        if (slot < 0 || e.getClickedInventory() != inv) return;

        // Slots editables (contenidos + armadura + offhand): permitir movimiento.
        boolean editable = (slot >= 0 && slot <= 40);
        if (!editable) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p)) return;
            switch (slot) {
                case 45 -> {
                    Sounds.click(p);
                    ChatInput.await(p, "Escribe el nuevo nombre del kit (admite & y MiniMessage)", text -> {
                        if (text == null) { open(p); return; }
                        try { plugin.getKitManager().rename(kit, text); Messages.sendRaw(p, "&aRenombrado."); }
                        catch (Exception ex) { Messages.sendRaw(p, "&cError: " + ex.getMessage()); }
                        new KitEditorMenu(plugin, plugin.getKitManager().get(kit.id())).open(p);
                    });
                }
                case 46 -> {
                    Sounds.click(p);
                    ChatInput.await(p, "Escribe el tag promo con color/bold (ej: &#ff5cab&lNEW) o off para quitarlo", text -> {
                        if (text == null) { open(p); return; }
                        try {
                            plugin.getKitManager().setPromoTag(kit, text);
                            Messages.sendRaw(p, "&aPromo actualizada.");
                        } catch (Exception ex) {
                            Messages.sendRaw(p, "&cError: " + ex.getMessage());
                        }
                        new KitEditorMenu(plugin, plugin.getKitManager().get(kit.id())).open(p);
                    });
                }
                case 48 -> {
                    Sounds.click(p);
                    plugin.getKitManager().get(kit.id()).apply(p);
                    Messages.sendRaw(p, "&aTe has equipado el kit &f" + kit.id());
                }
                case 49 -> {
                    Sounds.success(p);
                    saveAndClose(p, true);
                }
                case 50 -> {
                    Sounds.back(p);
                    p.closeInventory();
                    new KitManagementMenu(plugin).open(p);
                }
                default -> { /* no-op */ }
            }
        }
        // Si es editable, NO cancelar => el admin puede mover items libremente.
    }

    public void handleClose(InventoryCloseEvent e) {
        // No autoguardar al cerrar para no sobrescribir accidentalmente.
        // El usuario debe usar el botón "Guardar".
    }

    private void saveAndClose(Player p, boolean back) {
        ItemStack[] contents = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            ItemStack it = inv.getItem(i);
            contents[i] = it == null ? null : it.clone();
        }
        ItemStack[] armor = new ItemStack[4];
        // Bukkit armor order: [boots, legs, chest, helmet]
        armor[0] = clone(inv.getItem(39));
        armor[1] = clone(inv.getItem(38));
        armor[2] = clone(inv.getItem(37));
        armor[3] = clone(inv.getItem(36));
        ItemStack offhand = clone(inv.getItem(40));

        try {
            plugin.getKitManager().saveContents(kit, contents, armor, offhand);
            Messages.sendRaw(p, "&aKit &f" + kit.id() + " &aguardado.");
        } catch (Exception ex) {
            Messages.sendRaw(p, "&cError al guardar: " + ex.getMessage());
        }
        p.closeInventory();
        if (back) new KitManagementMenu(plugin).open(p);
    }

    /** Listener específico (registrado en MenuListener). */
    public static class Bridge {
        public static boolean handle(InventoryClickEvent e) {
            if (e.getInventory().getHolder() instanceof KitEditorMenu m) {
                m.handleClick(e); return true;
            }
            return false;
        }
        public static boolean handleClose(InventoryCloseEvent e) {
            if (e.getInventory().getHolder() instanceof KitEditorMenu m) {
                m.handleClose(e); return true;
            }
            return false;
        }
    }
}

