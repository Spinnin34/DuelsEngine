package p.duelsEngine.arena;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.PluginIds;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class ArenaManager {

    private final DuelsEngine plugin;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();
    private File folder;

    public ArenaManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void load() {
        arenas.clear();
        folder = new File(plugin.getDataFolder(), plugin.getConfig().getString("arenas.folder", "arenas"));
        if (!folder.exists()) folder.mkdirs();

        File[] files = folder.listFiles((d, n) -> n.endsWith(".yml"));
        if (files == null) return;
        for (File f : files) {
            try {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                String id = cfg.getString("id", f.getName().replace(".yml", ""));
                if (!PluginIds.isSafeId(id)) {
                    plugin.getLogger().warning("Arena ignorada por ID inválido: " + id);
                    continue;
                }
                String name = cfg.getString("name", id);
                String worldName = cfg.getString("world");
                if (worldName == null) continue;
                World w = Bukkit.getWorld(worldName);
                if (w == null) {
                    plugin.getLogger().warning("Mundo no cargado para arena " + id + ": " + worldName);
                    continue;
                }
                Location pos1 = readLoc(cfg, "pos1", w, false);
                Location pos2 = readLoc(cfg, "pos2", w, false);
                Location spawnGroup1 = readLoc(cfg, "spawn-group-1", w, true);
                Location spawnGroup2 = readLoc(cfg, "spawn-group-2", w, true);
                Arena arena = new Arena(id, name, w, pos1, pos2, spawnGroup1, spawnGroup2);
                arenas.put(id.toLowerCase(), arena);
                if (!arena.isComplete()) {
                    plugin.getLogger().warning("Arena incompleta cargada y deshabilitada hasta completarla: " + id);
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Error cargando arena " + f.getName() + ": " + e.getMessage());
            }
        }
        plugin.getLogger().info("Arenas cargadas: " + arenas.size());
    }

    private Location readLoc(YamlConfiguration cfg, String key, World w, boolean includeFacing) {
        if (!cfg.isConfigurationSection(key)) return null;
        var s = cfg.getConfigurationSection(key);
        float yaw = includeFacing ? (float) s.getDouble("yaw", 0) : 0f;
        float pitch = includeFacing ? (float) s.getDouble("pitch", 0) : 0f;
        return new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), yaw, pitch);
    }

    public Arena get(String id) { return id == null ? null : arenas.get(id.toLowerCase()); }
    public Collection<Arena> all() { return arenas.values(); }

    public boolean delete(String id) {
        if (id == null) return false;
        Arena removed = arenas.remove(id.toLowerCase());
        if (removed == null) return false;
        File f = new File(folder, removed.id() + ".yml");
        if (f.exists()) //noinspection ResultOfMethodCallIgnored
            f.delete();
        return true;
    }

    public File folder() { return folder; }

    /** Devuelve una arena libre aleatoria, o null si todas están en uso. */
    public Arena claimRandomFree() {
        List<Arena> free = arenas.values().stream()
                .filter(a -> a.isComplete() && !a.isInUse())
                .toList();
        if (free.isEmpty()) return null;
        Arena pick = free.get(ThreadLocalRandom.current().nextInt(free.size()));
        return pick.tryClaim() ? pick : null;
    }

    public void save(Arena arena) throws IOException {
        if (!PluginIds.isSafeId(arena.id())) throw new IllegalArgumentException("ID de arena inválido");
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("id", arena.id());
        cfg.set("name", arena.displayName());
        cfg.set("world", arena.world().getName());
        cfg.set("pos1", locMap(arena.pos1(), false));
        cfg.set("pos2", locMap(arena.pos2(), false));
        cfg.set("spawn-group-1", locMap(arena.spawnGroup1(), true));
        cfg.set("spawn-group-2", locMap(arena.spawnGroup2(), true));
        cfg.save(new File(folder, arena.id() + ".yml"));
    }

    private Map<String, Object> locMap(Location l, boolean includeFacing) {
        if (l == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("x", l.getX()); m.put("y", l.getY()); m.put("z", l.getZ());
        if (includeFacing) {
            m.put("yaw", l.getYaw());
            m.put("pitch", l.getPitch());
        }
        return m;
    }

    public void register(Arena arena) {
        if (!PluginIds.isSafeId(arena.id())) throw new IllegalArgumentException("ID de arena inválido");
        arenas.put(arena.id().toLowerCase(), arena);
    }
}

