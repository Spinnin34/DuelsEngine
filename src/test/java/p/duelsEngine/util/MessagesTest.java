package p.duelsEngine.util;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessagesTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void parsesLegacyCodesInPlainText() {
        assertEquals("Usa /duel", PLAIN.serialize(Messages.raw("&7Usa &f/duel")));
    }

    @Test
    void parsesLegacyCodesMixedWithMiniMessage() {
        assertEquals("Duels Engine", PLAIN.serialize(Messages.raw("<#ff5cab>&lDuels &fEngine")));
    }

    @Test
    void keepsCommandPlaceholdersLiteral() {
        assertEquals("Usa /duel <jugador>",
                PLAIN.serialize(Messages.raw("&7Usa &f/duel <jugador>")));
    }
}
