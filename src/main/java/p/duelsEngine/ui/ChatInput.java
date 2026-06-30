package p.duelsEngine.ui;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.Messages;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Captura la siguiente línea de chat de un jugador.
 * Al introducir "cancelar" o "cancel", se aborta y se llama al callback con null.
 */
public class ChatInput implements Listener {

    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    public static void await(Player player, String prompt, Consumer<String> callback) {
        player.closeInventory();
        Messages.sendRaw(player, "<#5fc8ff>" + prompt);
        Messages.sendRaw(player, "<gray>Escribe <red>cancelar<gray> para abortar.");
        PENDING.put(player.getUniqueId(), new Pending(callback, DuelsEngine.getInstance()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Pending pending = PENDING.remove(e.getPlayer().getUniqueId());
        if (pending == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        if (pending.plugin == null || !pending.plugin.isEnabled()) return;
        Bukkit.getScheduler().runTask(pending.plugin, () -> {
            if (text.equalsIgnoreCase("cancelar") || text.equalsIgnoreCase("cancel")) {
                Messages.sendRaw(e.getPlayer(), "<red>Acción cancelada.");
                pending.callback.accept(null);
            } else {
                pending.callback.accept(text);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        PENDING.remove(e.getPlayer().getUniqueId());
    }

    private record Pending(Consumer<String> callback, DuelsEngine plugin) {}
}

