package p.duelsEngine.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;

/**
 * Helpers para componer botones clicables en chat (acepta/rechaza).
 */
public final class Clickable {

    private Clickable() {}

    public static Component button(String label, String runCommand, String hoverText, String color) {
        return Messages.parse(color + label)
                .clickEvent(ClickEvent.runCommand(runCommand))
                .hoverEvent(HoverEvent.showText(Messages.parse("<gray>" + hoverText)));
    }

    public static Component acceptDeny(String challengerName) {
        Component accept = button("[✔ ACEPTAR]", "/duel accept " + challengerName,
                "Aceptar el reto de " + challengerName, "<green>");
        Component deny = button("[✘ RECHAZAR]", "/duel deny " + challengerName,
                "Rechazar el reto", "<red>");
        return Component.empty()
                .append(accept)
                .append(Component.text("  "))
                .append(deny);
    }
}

