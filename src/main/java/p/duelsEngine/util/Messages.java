package p.duelsEngine.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import p.duelsEngine.DuelsEngine;

import java.util.Map;

/**
 * Manejador unificado de mensajes.
 * <ul>
 *   <li>Si el texto contiene tags MiniMessage ({@code <color>}, {@code <gradient>}, ...) se
 *       parsea con {@link MiniMessage}.</li>
 *   <li>En caso contrario se parsea como legacy ({@code &a}, {@code &lBold}, ...).</li>
 *   <li>Se elimina la cursiva por defecto que aplica el cliente a items con nombre/lore.</li>
 * </ul>
 */
public final class Messages {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private Messages() {}

    public static Component parse(String raw) {
        if (raw == null || raw.isEmpty()) return Component.empty();
        Component parsed = isMiniMessage(raw) ? MINI.deserialize(raw) : LEGACY.deserialize(raw);
        // Quitar cursiva por defecto en items.
        return parsed.decoration(TextDecoration.ITALIC, false);
    }

    public static Component raw(String raw) {
        return parse(raw);
    }

    private static boolean isMiniMessage(String raw) {
        // Heurística: contiene una etiqueta tipo <algo> o </algo>.
        int open = raw.indexOf('<');
        if (open < 0) return false;
        int close = raw.indexOf('>', open + 1);
        return close > open;
    }

    public static Component prefixed(String key, Map<String, String> placeholders) {
        DuelsEngine plugin = DuelsEngine.getInstance();
        String prefix = plugin.getMessagesConfig().getString("prefix", "");
        String raw = plugin.getMessagesConfig().getString(key, key);
        for (Map.Entry<String, String> e : placeholders.entrySet()) {
            raw = raw.replace("{" + e.getKey() + "}", e.getValue());
        }
        return parse(prefix + raw);
    }

    public static Component prefixed(String key) {
        return prefixed(key, Map.of());
    }

    public static void send(CommandSender to, String key) {
        to.sendMessage(prefixed(key));
    }

    public static void send(CommandSender to, String key, Map<String, String> placeholders) {
        to.sendMessage(prefixed(key, placeholders));
    }
}
