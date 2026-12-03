package p.duelsEngine.transfer;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Codec versionado para transportar inventarios CURRENT/MIRROR sin depender del playerdata del backend. */
final class TransferLoadoutCodec {

    private static final int FORMAT_VERSION = 1;
    private static final int MAX_PLAYERS = 32;
    private static final int MAX_BINARY_BYTES = 4 * 1024 * 1024;
    private static final int MAX_BASE64_CHARS = ((MAX_BINARY_BYTES + 2) / 3) * 4;

    private TransferLoadoutCodec() {}

    static String encode(List<UUID> participants) throws IOException {
        Map<UUID, Loadout> loadouts = new LinkedHashMap<>();
        for (UUID uuid : participants) {
            Player player = org.bukkit.Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                throw new IOException("El jugador " + uuid + " dejó de estar conectado");
            }
            loadouts.put(uuid, Loadout.fromPlayer(player));
        }
        return encode(loadouts);
    }

    static String encode(Map<UUID, Loadout> loadouts) throws IOException {
        if (loadouts == null || loadouts.isEmpty() || loadouts.size() > MAX_PLAYERS) {
            throw new IOException("Cantidad de loadouts inválida");
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(bytes)) {
            out.writeInt(FORMAT_VERSION);
            out.writeInt(loadouts.size());
            for (Map.Entry<UUID, Loadout> entry : loadouts.entrySet()) {
                UUID uuid = entry.getKey();
                Loadout loadout = entry.getValue();
                if (uuid == null || loadout == null) throw new IOException("Loadout nulo");
                out.writeUTF(uuid.toString());
                out.writeObject(cloneItems(loadout.contents()));
                out.writeObject(cloneItems(loadout.armor()));
                out.writeObject(loadout.offhand() == null ? null : loadout.offhand().clone());
            }
        }
        if (bytes.size() > MAX_BINARY_BYTES) {
            throw new IOException("Los inventarios exceden el límite seguro de 4 MiB");
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    static Map<UUID, Loadout> decode(String encoded) throws IOException, ClassNotFoundException {
        if (encoded == null || encoded.isBlank()) return Map.of();
        if (encoded.length() > MAX_BASE64_CHARS) throw new IOException("Payload de inventarios demasiado grande");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException ex) {
            throw new IOException("Payload de inventarios Base64 inválido", ex);
        }
        Map<UUID, Loadout> result = new LinkedHashMap<>();
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(bytes))) {
            int version = in.readInt();
            if (version != FORMAT_VERSION) throw new IOException("Versión de loadout no soportada: " + version);
            int size = in.readInt();
            if (size < 1 || size > MAX_PLAYERS) throw new IOException("Cantidad de jugadores inválida: " + size);
            for (int i = 0; i < size; i++) {
                UUID uuid = UUID.fromString(in.readUTF());
                ItemStack[] contents = checkedItems(in.readObject(), 54, "inventario");
                ItemStack[] armor = checkedItems(in.readObject(), 4, "armadura");
                Object rawOffhand = in.readObject();
                if (rawOffhand != null && !(rawOffhand instanceof ItemStack)) {
                    throw new IOException("Offhand inválida para " + uuid);
                }
                result.put(uuid, new Loadout(contents, armor,
                        rawOffhand == null ? null : ((ItemStack) rawOffhand).clone()));
            }
        }
        return result;
    }

    private static ItemStack[] checkedItems(Object raw, int max, String label) throws IOException {
        if (!(raw instanceof ItemStack[] items) || items.length > max) {
            throw new IOException("Array de " + label + " inválido");
        }
        return cloneItems(items);
    }

    private static ItemStack[] cloneItems(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) copy[i] = source[i] == null ? null : source[i].clone();
        return copy;
    }

    record Loadout(ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {
        static Loadout fromPlayer(Player player) {
            ItemStack offhand = player.getInventory().getItemInOffHand();
            return new Loadout(
                    cloneItems(player.getInventory().getContents()),
                    cloneItems(player.getInventory().getArmorContents()),
                    offhand == null ? null : offhand.clone());
        }

        static Loadout of(ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {
            return new Loadout(cloneItems(contents), cloneItems(armor),
                    offhand == null ? null : offhand.clone());
        }

        void apply(Player player) {
            player.setItemOnCursor(null);
            player.closeInventory();
            player.getInventory().clear();
            player.getInventory().setArmorContents(new ItemStack[4]);
            player.getInventory().setContents(cloneItems(contents));
            player.getInventory().setArmorContents(cloneItems(armor));
            player.getInventory().setItemInOffHand(offhand == null ? null : offhand.clone());
            player.updateInventory();
        }
    }
}
