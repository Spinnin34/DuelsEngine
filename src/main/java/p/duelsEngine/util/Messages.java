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
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .hexColors()
            .character('&')
            .build();
    private static final Map<Character, String> LEGACY_TO_MINI = Map.ofEntries(
            Map.entry('0', "black"),
            Map.entry('1', "dark_blue"),
            Map.entry('2', "dark_green"),
            Map.entry('3', "dark_aqua"),
            Map.entry('4', "dark_red"),
            Map.entry('5', "dark_purple"),
            Map.entry('6', "gold"),
            Map.entry('7', "gray"),
            Map.entry('8', "dark_gray"),
            Map.entry('9', "blue"),
            Map.entry('a', "green"),
            Map.entry('b', "aqua"),
            Map.entry('c', "red"),
            Map.entry('d', "light_purple"),
            Map.entry('e', "yellow"),
            Map.entry('f', "white"),
            Map.entry('k', "obfuscated"),
            Map.entry('l', "bold"),
            Map.entry('m', "strikethrough"),
            Map.entry('n', "underlined"),
            Map.entry('o', "italic"),
            Map.entry('r', "reset")
    );

    private Messages() {}

    public static Component parse(String raw) {
        if (raw == null || raw.isEmpty()) return Component.empty();
        String converted = legacyToMini(raw);
        Component parsed = isMiniMessage(converted) ? MINI.deserialize(converted) : LEGACY.deserialize(raw);
        return parsed.decoration(TextDecoration.ITALIC, false);
    }

    public static Component raw(String raw) {
        return parse(raw);
    }

    public static String prefix() {
        DuelsEngine plugin = DuelsEngine.getInstance();
        if (plugin == null) return "";
        String prefix = plugin.getMessagesConfig() == null
                ? ""
                : plugin.getMessagesConfig().getString("prefix", "");
        if (prefix == null || prefix.isEmpty()) {
            prefix = plugin.getConfig().getString("messages.prefix", "");
        }
        return prefix == null ? "" : prefix;
    }

    public static Component rawPrefixed(String raw) {
        return parse(prefix() + raw);
    }

    public static void sendRaw(CommandSender to, String raw) {
        to.sendMessage(rawPrefixed(raw));
    }

    private static boolean isMiniMessage(String raw) {
        return raw.matches("(?s).*<(/?)(#[0-9a-fA-F]{6}|black|dark_blue|dark_green|dark_aqua|dark_red|dark_purple|gold|gray|dark_gray|blue|green|aqua|red|light_purple|yellow|white|gradient:[^>]+|rainbow|bold|b|italic|i|underlined|u|strikethrough|st|obfuscated|obf|reset)[^>]*>.*");
    }

    private static String legacyToMini(String raw) {
        StringBuilder out = new StringBuilder(raw.length() + 16);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < raw.length()) {
                char code = Character.toLowerCase(raw.charAt(i + 1));
                if (code == '#'
                        && i + 7 < raw.length()
                        && raw.substring(i + 2, i + 8).matches("[0-9a-fA-F]{6}")) {
                    out.append("<#").append(raw, i + 2, i + 8).append(">");
                    i += 7;
                    continue;
                }
                String tag = LEGACY_TO_MINI.get(code);
                if (tag != null) {
                    out.append('<').append(tag).append('>');
                    i++;
                    continue;
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    public static Component prefixed(String key, Map<String, String> placeholders) {
        DuelsEngine plugin = DuelsEngine.getInstance();
        String prefix = prefix();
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
