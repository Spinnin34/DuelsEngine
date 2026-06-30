package p.duelsEngine.arena;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Registra cambios de bloques durante un duelo para revertirlos al finalizar.
 * - Sólo guarda el ESTADO ORIGINAL la primera vez que un bloque cambia.
 * - Restaura en orden inverso (LIFO conceptual) para evitar bloques flotantes.
 */
public class ArenaSnapshot {

    private static final int WORLD_LIMIT = 29_999_984;

    private final Arena arena;
    private final Map<BlockKey, BlockData> originals = new LinkedHashMap<>();

    public ArenaSnapshot(Arena arena) {
        this.arena = arena;
    }

    public Arena arena() { return arena; }

    /** Llamar ANTES de que cambie el bloque (BlockPlace/BlockBreak). */
    public void recordIfAbsent(Block block) {
        if (block == null || !canTouch(block.getWorld(), block.getX(), block.getY(), block.getZ())) return;
        BlockKey k = new BlockKey(block.getX(), block.getY(), block.getZ());
        if (!originals.containsKey(k)) {
            originals.put(k, block.getBlockData().clone());
        }
    }

    public void restore() {
        if (originals.isEmpty()) return;
        var entries = new java.util.ArrayList<>(originals.entrySet());
        java.util.Collections.reverse(entries);
        for (var e : entries) {
            BlockKey k = e.getKey();
            if (!canTouch(arena.world(), k.x(), k.y(), k.z())) continue;
            try {
                Block b = arena.world().getBlockAt(k.x(), k.y(), k.z());
                b.setBlockData(e.getValue(), false);
            } catch (RuntimeException ex) {
                Bukkit.getLogger().warning("[DuelsEngine] Bloque de arena ignorado al restaurar "
                        + arena.id() + " en " + k.x() + "," + k.y() + "," + k.z()
                        + ": " + ex.getMessage());
            }
        }
        originals.clear();
    }

    public int size() { return originals.size(); }

    private boolean canTouch(World world, int x, int y, int z) {
        if (world == null || !world.equals(arena.world())) return false;
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) return false;
        if (Math.abs(x) > WORLD_LIMIT || Math.abs(z) > WORLD_LIMIT) return false;
        Location loc = new Location(world, x + 0.5, y, z + 0.5);
        if (!arena.contains(loc)) return false;
        return world.isChunkLoaded(x >> 4, z >> 4);
    }

    private record BlockKey(int x, int y, int z) {}
}

