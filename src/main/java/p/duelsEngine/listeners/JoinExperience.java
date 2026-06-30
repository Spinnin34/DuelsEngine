package p.duelsEngine.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import p.duelsEngine.DuelsEngine;

/**
 * Pequeños toques de bienvenida:
 *  - Mensaje breve la primera vez que el jugador entra.
 */
public class JoinExperience implements Listener {

    private final DuelsEngine plugin;

    public JoinExperience(DuelsEngine plugin) {
        this.plugin = plugin;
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
