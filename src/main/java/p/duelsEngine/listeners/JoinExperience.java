package p.duelsEngine.listeners;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;

/**
 * Pequeños toques de bienvenida:
 *  - Brújula‑menú en el slot 8 (configurable).
 *  - Mensaje breve la primera vez que el jugador entra.
 */
public class JoinExperience implements Listener {

    private final DuelsEngine plugin;

    public JoinExperience(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();

        // Hotbar item (sólo si está habilitado y el jugador no está en duelo)
        if (plugin.getConfig().getBoolean("ux.hotbar-compass", true)
                && !plugin.getDuelManager().isInDuel(p.getUniqueId())) {
            int slot = plugin.getConfig().getInt("ux.hotbar-compass-slot", 8);
            ItemStack current = p.getInventory().getItem(slot);
            // Sólo poner si está vacío
            if (current == null || current.getType().isAir()) {
                p.getInventory().setItem(slot, makeCompass());
            }
        }

        // Mensaje de bienvenida una sola vez por jugador
        var pdc = p.getPersistentDataContainer();
        var key = new org.bukkit.NamespacedKey(plugin, "welcomed");
        Boolean welcomed = pdc.get(key, PersistentDataType.BOOLEAN);
        if (welcomed == null || !welcomed) {
            pdc.set(key, PersistentDataType.BOOLEAN, true);
            p.sendMessage(Messages.raw(""));
            p.sendMessage(Messages.raw("<gradient:#ff5cab:#5fc8ff>━━━━━━━━━━ ⚔ DuelsEngine ⚔ ━━━━━━━━━━</gradient>"));
            p.sendMessage(Messages.raw("<gray>¡Bienvenido a los duelos profesionales!"));
            p.sendMessage(Messages.raw("<gray>Usa <yellow>/duel</yellow> para abrir el menú."));
            p.sendMessage(Messages.raw("<gray>O <yellow>/d <jugador></yellow> para retar a alguien."));
            p.sendMessage(Messages.raw("<gradient:#ff5cab:#5fc8ff>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</gradient>"));
            p.sendMessage(Messages.raw(""));
        }
    }

    private ItemStack makeCompass() {
        ItemStack item = new ItemBuilder(Material.COMPASS)
                .name("<#ff5cab><b>⚔ Menú de Duelos</b>")
                .lore("<gray>Click derecho para abrir.").glow().build();
        // Marcar para protegerlo de drops/intercambios desde DuelListener
        var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(
                new org.bukkit.NamespacedKey(plugin, "menu-compass"),
                PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick()) return;
        var item = e.getItem();
        if (item == null || item.getType() != org.bukkit.Material.COMPASS) return;
        var meta = item.getItemMeta();
        if (meta == null) return;
        Boolean tag = meta.getPersistentDataContainer().get(
                new org.bukkit.NamespacedKey(plugin, "menu-compass"),
                PersistentDataType.BYTE) != null ? Boolean.TRUE : null;
        if (tag == null) return;
        e.setCancelled(true);
        new p.duelsEngine.ui.MainMenu(plugin).open(e.getPlayer());
        p.duelsEngine.util.Sounds.open(e.getPlayer());
    }

    /** AFK kick de la cola si el jugador no se mueve. */
    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getX() == e.getTo().getX()
                && e.getFrom().getZ() == e.getTo().getZ()
                && e.getFrom().getY() == e.getTo().getY()) return;
        plugin.getMatchmakingManager().markActive(e.getPlayer().getUniqueId());
    }
}
