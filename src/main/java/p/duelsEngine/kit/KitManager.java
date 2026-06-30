package p.duelsEngine.kit;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.PluginIds;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Carga, guarda y proporciona acceso a los kits predefinidos.
 */
public class KitManager {

    private final DuelsEngine plugin;
    private final Map<String, Kit> kits = new LinkedHashMap<>();
    private File folder;
    private File personalFolder;

    public KitManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void load() {
        kits.clear();
        folder = new File(plugin.getDataFolder(), plugin.getConfig().getString("kits.folder", "kits"));
        if (!folder.exists()) folder.mkdirs();
        personalFolder = new File(plugin.getDataFolder(), plugin.getConfig().getString("kits.personal-folder", "kit-layouts"));
        if (!personalFolder.exists()) personalFolder.mkdirs();

        File[] files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null || files.length == 0) {
            createDefaults();
            files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        }
        if (files == null) return;

        for (File f : files) {
            try {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                String id = cfg.getString("id", f.getName().replace(".yml", ""));
                if (!PluginIds.isSafeId(id)) {
                    plugin.getLogger().warning("Kit ignorado por ID inválido: " + id);
                    continue;
                }
                String name = cfg.getString("name", id);
                Material icon = Material.matchMaterial(cfg.getString("icon", "DIAMOND_SWORD"));
                if (icon == null) icon = Material.DIAMOND_SWORD;
                ItemStack[] contents = readArray(cfg, "contents", 36);
                ItemStack[] armor = readArray(cfg, "armor", 4);
                ItemStack offhand = cfg.getItemStack("offhand");
                kits.put(id.toLowerCase(), new Kit(id, name, icon, contents, armor, offhand));
            } catch (Exception e) {
                plugin.getLogger().warning("No se pudo cargar el kit " + f.getName() + ": " + e.getMessage());
            }
        }
        plugin.getLogger().info("Kits cargados: " + kits.size());
    }

    private ItemStack[] readArray(YamlConfiguration cfg, String key, int size) {
        ItemStack[] arr = new ItemStack[size];
        List<?> raw = cfg.getList(key);
        if (raw == null) return arr;
        int i = 0;
        for (Object o : raw) {
            if (i >= size) break;
            if (o instanceof ItemStack is) arr[i] = is;
            i++;
        }
        return arr;
    }

    public Kit get(String id) {
        return id == null ? null : kits.get(id.toLowerCase());
    }

    public Collection<Kit> all() { return kits.values(); }

    public record KitLoadout(ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {}

    public KitLoadout loadoutFor(Player player, Kit kit) {
        return loadoutFor(player.getUniqueId(), kit);
    }

    public KitLoadout loadoutFor(UUID uuid, Kit kit) {
        KitLoadout personal = loadPersonalLoadout(uuid, kit);
        if (personal != null) return personal;
        return new KitLoadout(cloneArr(kit.contents()), cloneArr(kit.armor()), kit.offhand() == null ? null : kit.offhand().clone());
    }

    public boolean hasPersonalLoadout(UUID uuid, Kit kit) {
        return kit != null && personalFile(uuid, kit).exists();
    }

    public void applyTo(Player player, Kit kit) {
        KitLoadout loadout = loadoutFor(player, kit);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setContents(cloneArr(loadout.contents()));
        player.getInventory().setArmorContents(cloneArr(loadout.armor()));
        if (loadout.offhand() != null) player.getInventory().setItemInOffHand(loadout.offhand().clone());
        player.updateInventory();
    }

    public void savePersonalLoadout(UUID uuid, Kit kit, ItemStack[] contents, ItemStack[] armor, ItemStack offhand) throws IOException {
        if (kit == null || !PluginIds.isSafeId(kit.id())) throw new IllegalArgumentException("Kit inválido");
        File file = personalFile(uuid, kit);
        File parent = file.getParentFile();
        if (!parent.exists()) parent.mkdirs();

        KitLoadout loadout = new KitLoadout(cloneArr(contents), cloneArr(armor), offhand == null ? null : offhand.clone());
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("kit", kit.id());
        cfg.set("contents", Arrays.asList(loadout.contents()));
        cfg.set("armor", Arrays.asList(loadout.armor()));
        cfg.set("offhand", loadout.offhand());
        cfg.save(file);
    }

    public boolean deletePersonalLoadout(UUID uuid, Kit kit) {
        if (kit == null) return false;
        File file = personalFile(uuid, kit);
        return file.exists() && file.delete();
    }

    public boolean delete(String id) {
        if (id == null) return false;
        Kit removed = kits.remove(id.toLowerCase());
        if (removed == null) return false;
        File f = new File(folder, removed.id() + ".yml");
        if (f.exists()) //noinspection ResultOfMethodCallIgnored
            f.delete();
        return true;
    }

    public File folder() { return folder; }

    private KitLoadout loadPersonalLoadout(UUID uuid, Kit kit) {
        if (kit == null) return null;
        File file = personalFile(uuid, kit);
        if (!file.exists()) return null;
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            return new KitLoadout(
                    readArray(cfg, "contents", 36),
                    readArray(cfg, "armor", 4),
                    cfg.getItemStack("offhand"));
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("No se pudo cargar el layout personal de " + uuid + " para " + kit.id()
                    + ": " + ex.getMessage());
            return null;
        }
    }

    private File personalFile(UUID uuid, Kit kit) {
        String safeKitId = PluginIds.isSafeId(kit.id()) ? kit.id() : kit.id().replaceAll("[^a-zA-Z0-9_-]", "_");
        return new File(new File(personalFolder, uuid.toString()), safeKitId + ".yml");
    }

    public void saveFromPlayer(Player player, String id, String displayName, Material icon) throws IOException {
        if (!PluginIds.isSafeId(id)) throw new IllegalArgumentException("ID de kit inválido");
        Kit kit = new Kit(id, displayName, icon,
                cloneArr(player.getInventory().getContents()),
                cloneArr(player.getInventory().getArmorContents()),
                player.getInventory().getItemInOffHand() == null ? null : player.getInventory().getItemInOffHand().clone());
        kits.put(id.toLowerCase(), kit);

        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("id", id);
        cfg.set("name", displayName);
        cfg.set("icon", icon.name());
        cfg.set("contents", Arrays.asList(kit.contents()));
        cfg.set("armor", Arrays.asList(kit.armor()));
        cfg.set("offhand", kit.offhand());
        cfg.save(new File(folder, id + ".yml"));
    }

    /**
     * Re-guarda un kit existente con un nuevo material de icono manteniendo
     * sus contenidos.
     */
    public void saveFromPlayerLike(Kit existing, Material newIcon) throws IOException {
        Kit updated = new Kit(existing.id(), existing.displayName(), newIcon,
                existing.contents(), existing.armor(), existing.offhand());
        kits.put(existing.id().toLowerCase(), updated);
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("id", updated.id());
        cfg.set("name", updated.displayName());
        cfg.set("icon", newIcon.name());
        cfg.set("contents", Arrays.asList(updated.contents()));
        cfg.set("armor", Arrays.asList(updated.armor()));
        cfg.set("offhand", updated.offhand());
        cfg.save(new File(folder, updated.id() + ".yml"));
    }

    /**
     * Re-guarda un kit existente con nuevos contenidos completos.
     */
    public void saveContents(Kit kit, ItemStack[] contents, ItemStack[] armor, ItemStack offhand) throws IOException {
        Kit updated = new Kit(kit.id(), kit.displayName(), kit.icon(), contents, armor, offhand);
        kits.put(kit.id().toLowerCase(), updated);
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("id", updated.id());
        cfg.set("name", updated.displayName());
        cfg.set("icon", updated.icon().name());
        cfg.set("contents", Arrays.asList(updated.contents()));
        cfg.set("armor", Arrays.asList(updated.armor()));
        cfg.set("offhand", updated.offhand());
        cfg.save(new File(folder, updated.id() + ".yml"));
    }

    /** Renombra el display name de un kit y persiste. */
    public void rename(Kit kit, String newDisplayName) throws IOException {
        Kit updated = new Kit(kit.id(), newDisplayName, kit.icon(),
                kit.contents(), kit.armor(), kit.offhand());
        kits.put(kit.id().toLowerCase(), updated);
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("id", updated.id());
        cfg.set("name", newDisplayName);
        cfg.set("icon", updated.icon().name());
        cfg.set("contents", Arrays.asList(updated.contents()));
        cfg.set("armor", Arrays.asList(updated.armor()));
        cfg.set("offhand", updated.offhand());
        cfg.save(new File(folder, updated.id() + ".yml"));
    }

    private static ItemStack[] cloneArr(ItemStack[] src) {
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) out[i] = src[i] == null ? null : src[i].clone();
        return out;
    }

    private void createDefaults() {
        try {
            // Kit base: armadura de hierro + espada y comida.
            ItemStack[] contents = new ItemStack[36];
            contents[0] = new ItemStack(Material.IRON_SWORD);
            contents[1] = new ItemStack(Material.BOW);
            contents[2] = new ItemStack(Material.GOLDEN_APPLE, 8);
            contents[8] = new ItemStack(Material.ARROW, 16);
            ItemStack[] armor = new ItemStack[]{
                    new ItemStack(Material.IRON_BOOTS),
                    new ItemStack(Material.IRON_LEGGINGS),
                    new ItemStack(Material.IRON_CHESTPLATE),
                    new ItemStack(Material.IRON_HELMET)
            };
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("id", "iron");
            cfg.set("name", "&fIron Duel");
            cfg.set("icon", Material.IRON_SWORD.name());
            cfg.set("contents", Arrays.asList(contents));
            cfg.set("armor", Arrays.asList(armor));
            cfg.save(new File(folder, "iron.yml"));
        } catch (Exception e) {
            plugin.getLogger().warning("No se pudo crear el kit por defecto: " + e.getMessage());
        }
    }
}
