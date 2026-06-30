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
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta de arenas: " + folder);
        }

        File[] files = folder.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files == null) {
            plugin.getLogger().warning("No se pudieron listar las arenas en: " + folder);
            return;
        }
        int skipped = 0;
        for (File f : files) {
            if (!loadFile(f, null, true)) skipped++;
        }
        plugin.getLogger().info("Arenas cargadas: " + arenas.size()
                + (skipped > 0 ? " | ignoradas temporalmente/error: " + skipped : ""));
    }

    public int loadForWorld(World world) {
        if (world == null) return 0;
        ensureFolder();
        File[] files = folder.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files == null) return 0;
        int before = arenas.size();
        for (File file : files) {
            loadFile(file, world, false);
        }
        return arenas.size() - before;
    }

    private boolean loadFile(File file, World onlyWorld, boolean warnMissingWorld) {
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            String id = cfg.getString("id", file.getName().replaceFirst("(?i)\\.yml$", ""));
            if (!PluginIds.isSafeId(id)) {
                plugin.getLogger().warning("Arena ignorada por ID inválido: " + id);
                return false;
            }
            String name = cfg.getString("name", id);
            String worldName = cfg.getString("world");
            if (worldName == null || worldName.isBlank()) {
                plugin.getLogger().warning("Arena ignorada sin mundo definido: " + id + " (" + file.getName() + ")");
                return false;
            }
            if (onlyWorld != null && !worldName.equals(onlyWorld.getName())) return false;
            World world = onlyWorld != null ? onlyWorld : Bukkit.getWorld(worldName);
            if (world == null) {
                if (warnMissingWorld) {
                    plugin.getLogger().warning("Arena pendiente hasta que cargue el mundo " + worldName + ": " + id);
                }
                return false;
            }
            Location pos1 = readLoc(cfg, "pos1", world, false);
            Location pos2 = readLoc(cfg, "pos2", world, false);
            Location spawnGroup1 = readLoc(cfg, "spawn-group-1", world, true);
            Location spawnGroup2 = readLoc(cfg, "spawn-group-2", world, true);
            Arena arena = new Arena(id, name, world, pos1, pos2, spawnGroup1, spawnGroup2);
            arenas.put(id.toLowerCase(Locale.ROOT), arena);
            if (!arena.isComplete()) {
                plugin.getLogger().warning("Arena incompleta cargada y deshabilitada hasta completarla: " + id);
            }
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("Error cargando arena " + file.getName() + ": " + e.getMessage());
            return false;
        }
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
        Arena removed = arenas.get(id.toLowerCase());
        if (removed == null) return false;
        if (removed.isInUse()) {
            plugin.getLogger().warning("No se puede eliminar arena en uso: " + id);
            return false;
        }
        arenas.remove(id.toLowerCase());
        File f = new File(folder, removed.id() + ".yml");
        if (f.exists() && !f.delete()) {
            plugin.getLogger().warning("No se pudo eliminar el archivo de arena: " + f);
        }
        return true;
    }

    public File folder() { return folder; }

    /** Devuelve una arena libre aleatoria, o null si todas están en uso. */
    public Arena claimRandomFree() {
        List<Arena> free = arenas.values().stream()
                .filter(a -> a.isComplete() && !a.isInUse())
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        if (free.isEmpty()) return null;
        Collections.shuffle(free, ThreadLocalRandom.current());
        for (Arena arena : free) {
            if (arena.tryClaim()) return arena;
        }
        return null;
    }

    public void save(Arena arena) throws IOException {
        if (!PluginIds.isSafeId(arena.id())) throw new IllegalArgumentException("ID de arena inválido");
        ensureFolder();
        if (!folder.exists() && !folder.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta de arenas: " + folder);
        }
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

    private void ensureFolder() {
        if (folder == null) {
            folder = new File(plugin.getDataFolder(), plugin.getConfig().getString("arenas.folder", "arenas"));
        }
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta de arenas: " + folder);
        }
    }
}

