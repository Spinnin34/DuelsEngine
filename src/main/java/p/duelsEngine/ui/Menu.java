package p.duelsEngine.ui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Menú base con soporte de botones, animaciones y holder seguro.
 * Inspirado en KarmancosUI; si KarmancosUI está disponible, se puede
 * extender este framework para delegar en sus menús nativos.
 */
public abstract class Menu implements InventoryHolder {

    public interface ClickAction {
        void onClick(Player player, ClickType type);
    }

    private final DuelsEngine plugin;
    private final int rows;
    private final String title;
    private Inventory inventory;
    protected final Map<Integer, ClickAction> actions = new HashMap<>();
    private BukkitTask animationTask;

    protected Menu(DuelsEngine plugin, int rows, String title) {
        this.plugin = plugin;
        this.rows = Math.max(1, Math.min(6, rows));
        this.title = title;
    }

    @Override
    public Inventory getInventory() { return inventory; }

    public void open(Player player) {
        inventory = Bukkit.createInventory(this, rows * 9, Messages.raw(title));
        build(player);
        player.openInventory(inventory);
        startAnimation(player);
    }

    /** Construye los items iniciales. */
    protected abstract void build(Player viewer);

    /** Animación opcional, sobrescribir. */
    protected void animate(Player viewer, int tick) {}

    public void set(int slot, ItemStack item, ClickAction action) {
        if (slot < 0 || slot >= inventory.getSize()) return;
        if (item == null) {
            inventory.clear(slot);
            actions.remove(slot);
            return;
        }
        ItemMeta m = item.getItemMeta();
        if (m != null) {
            ItemBuilder.hideUiDetails(m);
            item.setItemMeta(m);
        }
        inventory.setItem(slot, item);
        if (action != null) actions.put(slot, action);
        else actions.remove(slot);
    }

    public void set(int slot, ItemStack item) { set(slot, item, null); }

    public void handleClick(InventoryClickEvent e) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ClickAction a = actions.get(e.getRawSlot());
        if (a != null) a.onClick(p, e.getClick());
    }

    public void handleClose(InventoryCloseEvent e) {
        if (animationTask != null) { animationTask.cancel(); animationTask = null; }
    }

    private void startAnimation(Player viewer) {
        int speed = Math.max(1, plugin.getConfig().getInt("cosmetics.menu-animation-speed", 2));
        animationTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int tick = 0;
            @Override public void run() { animate(viewer, tick++); }
        }, speed, speed);
    }

    protected DuelsEngine plugin() { return plugin; }
}

