package p.duelsEngine.transfer;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TransferLoadoutCodecTest {

    @Test
    void roundTripsEffectivePerPlayerLoadouts() throws Exception {
        UUID first = UUID.fromString("4f5169c2-d1b1-4e61-9f19-ffdb85039bb2");
        UUID second = UUID.fromString("6e048240-6f78-4449-9721-309195e32618");
        Map<UUID, TransferLoadoutCodec.Loadout> original = new LinkedHashMap<>();
        original.put(first, TransferLoadoutCodec.Loadout.of(
                new ItemStack[36], new ItemStack[4], null));
        original.put(second, TransferLoadoutCodec.Loadout.of(
                new ItemStack[9],
                new ItemStack[4], null));

        Map<UUID, TransferLoadoutCodec.Loadout> decoded =
                TransferLoadoutCodec.decode(TransferLoadoutCodec.encode(original));

        assertEquals(36, decoded.get(first).contents().length);
        assertEquals(4, decoded.get(first).armor().length);
        assertEquals(9, decoded.get(second).contents().length);
        assertEquals(null, decoded.get(first).offhand());
    }
}
