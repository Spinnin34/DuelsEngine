package p.duelsEngine.arena;

import org.bukkit.Location;
import org.bukkit.World;

/**
 * Definicion de una arena: nombre, mundo, limites y spawn por grupo.
 */
public class Arena {

    private static final int WORLD_LIMIT = 29_999_984;

    private final String id;
    private final String displayName;
    private final World world;
    private Location pos1;
    private Location pos2;
    private Location spawnGroup1;
    private Location spawnGroup2;
    private boolean inUse;

    public Arena(String id, String displayName, World world, Location pos1, Location pos2,
                 Location spawnGroup1, Location spawnGroup2) {
        this.id = id;
        this.displayName = displayName;
        this.world = world;
        this.pos1 = pos1;
        this.pos2 = pos2;
        this.spawnGroup1 = spawnGroup1;
        this.spawnGroup2 = spawnGroup2;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public World world() { return world; }
    public Location pos1() { return pos1; }
    public Location pos2() { return pos2; }
    public Location spawnGroup1() { return spawnGroup1; }
    public Location spawnGroup2() { return spawnGroup2; }

    public void setPos1(Location pos1) { this.pos1 = pos1; }
    public void setPos2(Location pos2) { this.pos2 = pos2; }
    public void setSpawnGroup1(Location spawnGroup1) { this.spawnGroup1 = spawnGroup1; }
    public void setSpawnGroup2(Location spawnGroup2) { this.spawnGroup2 = spawnGroup2; }

    public boolean isComplete() {
        return world != null
                && sameWorld(pos1)
                && sameWorld(pos2)
                && sameWorld(spawnGroup1)
                && sameWorld(spawnGroup2)
                && validLocation(pos1)
                && validLocation(pos2)
                && validLocation(spawnGroup1)
                && validLocation(spawnGroup2);
    }

    public Location center() {
        if (pos1 == null || pos2 == null || world == null) return null;
        return new Location(world,
                (pos1.getX() + pos2.getX()) / 2.0,
                (pos1.getY() + pos2.getY()) / 2.0,
                (pos1.getZ() + pos2.getZ()) / 2.0);
    }

    public synchronized boolean tryClaim() {
        if (inUse || !isComplete()) return false;
        inUse = true;
        return true;
    }

    public synchronized void release() { inUse = false; }
    public synchronized boolean isInUse() { return inUse; }

    public boolean contains(Location loc) {
        if (loc == null || loc.getWorld() == null || world == null) return false;
        if (!loc.getWorld().equals(world)) return false;
        if (pos1 == null || pos2 == null) return false;
        double minX = Math.min(pos1.getX(), pos2.getX());
        double maxX = Math.max(pos1.getX(), pos2.getX());
        double minY = Math.min(pos1.getY(), pos2.getY());
        double maxY = Math.max(pos1.getY(), pos2.getY());
        double minZ = Math.min(pos1.getZ(), pos2.getZ());
        double maxZ = Math.max(pos1.getZ(), pos2.getZ());
        return loc.getX() >= minX && loc.getX() <= maxX
                && loc.getY() >= minY && loc.getY() <= maxY
                && loc.getZ() >= minZ && loc.getZ() <= maxZ;
    }

    private boolean sameWorld(Location loc) {
        return loc != null && loc.getWorld() != null && loc.getWorld().equals(world);
    }

    private boolean validLocation(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!Double.isFinite(loc.getX()) || !Double.isFinite(loc.getY()) || !Double.isFinite(loc.getZ())) return false;
        if (Math.abs(loc.getX()) > WORLD_LIMIT || Math.abs(loc.getZ()) > WORLD_LIMIT) return false;
        return loc.getY() >= world.getMinHeight() && loc.getY() < world.getMaxHeight();
    }
}

