package p.duelsEngine.arena;

import org.bukkit.Bukkit;
import org.bukkit.Location;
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

    private final Arena arena;
    private final Map<Long, BlockData> originals = new LinkedHashMap<>();

    public ArenaSnapshot(Arena arena) {
        this.arena = arena;
    }

    public Arena arena() { return arena; }

    private long key(Block b) {
        // Empaqueta x,y,z en un long (suficiente para arenas razonables).
        return ((long) (b.getX() & 0x3FFFFFF) << 38)
                | ((long) (b.getZ() & 0x3FFFFFF) << 12)
                | ((long) (b.getY() + 2048) & 0xFFF);
    }

    /** Llamar ANTES de que cambie el bloque (BlockPlace/BlockBreak). */
    public void recordIfAbsent(Block block) {
        long k = key(block);
        if (!originals.containsKey(k)) {
            originals.put(k, block.getBlockData().clone());
        }
    }

    public void restore() {
        if (originals.isEmpty()) return;
        // Restauramos del último cambiado al primero.
        var entries = new java.util.ArrayList<>(originals.entrySet());
        java.util.Collections.reverse(entries);
        for (var e : entries) {
            long k = e.getKey();
            int x = (int) ((k >> 38) & 0x3FFFFFF);
            // sign-extend 26 bits
            if ((x & 0x2000000) != 0) x |= 0xFC000000;
            int z = (int) ((k >> 12) & 0x3FFFFFF);
            if ((z & 0x2000000) != 0) z |= 0xFC000000;
            int y = (int) (k & 0xFFF) - 2048;
            Block b = new Location(arena.world(), x, y, z).getBlock();
            b.setBlockData(e.getValue(), false);
        }
        originals.clear();
    }

    public int size() { return originals.size(); }
}

