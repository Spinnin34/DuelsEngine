package p.duelsEngine.ui;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import p.duelsEngine.ui.admin.KitEditorMenu;

public class MenuListener implements Listener {

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (KitEditorMenu.Bridge.handle(e)) return;
        if (KitLayoutMenu.Bridge.handle(e)) return;
        if (e.getInventory().getHolder() instanceof Menu menu) menu.handleClick(e);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (KitLayoutMenu.Bridge.handleDrag(e)) return;
        if (e.getInventory().getHolder() instanceof KitEditorMenu) return; // permitir drag en editor
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (KitEditorMenu.Bridge.handleClose(e)) return;
        if (KitLayoutMenu.Bridge.handleClose(e)) return;
        if (e.getInventory().getHolder() instanceof Menu menu) menu.handleClose(e);
    }
}
