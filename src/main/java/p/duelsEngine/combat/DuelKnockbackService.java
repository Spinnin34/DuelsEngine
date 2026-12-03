package p.duelsEngine.combat;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelState;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class DuelKnockbackService {

    private static final double MIN_DIRECTION_LENGTH_SQUARED = 1.0E-4;

    private final DuelsEngine plugin;
    private final Map<UUID, PendingKnockback> pending = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lastAppliedSequence = new ConcurrentHashMap<>();
    private final AtomicInteger sequence = new AtomicInteger();

    public DuelKnockbackService(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void schedulePlayerKnockback(Duel duel, Player attacker, Player victim,
                                        boolean sprintHit, int knockbackLevel) {
        schedulePlayerKnockback(duel, attacker, victim, sprintHit, knockbackLevel, false);
    }

    public void schedulePlayerKnockback(Duel duel, Player attacker, Player victim,
                                        boolean sprintHit, int knockbackLevel, boolean immediate) {
        if (!plugin.getConfig().getBoolean("duel.knockback.enabled", true)) return;
        if (duel == null || attacker == null || victim == null) return;
        if (!attacker.getWorld().equals(victim.getWorld())) return;
        if (duel.state() != DuelState.FIGHTING || !duel.alive().contains(victim.getUniqueId())) return;

        Vector direction = victim.getLocation().toVector().subtract(attacker.getLocation().toVector());
        direction.setY(0.0);
        if (direction.lengthSquared() < MIN_DIRECTION_LENGTH_SQUARED) {
            direction = attacker.getLocation().getDirection();
            direction.setY(0.0);
        }
        if (direction.lengthSquared() < MIN_DIRECTION_LENGTH_SQUARED) return;

        double horizontal = plugin.getConfig().getDouble("duel.knockback.horizontal", 0.40);
        if (sprintHit) {
            horizontal += plugin.getConfig().getDouble("duel.knockback.sprint-horizontal-bonus", 0.20);
        }
        horizontal += Math.max(0, knockbackLevel)
                * plugin.getConfig().getDouble("duel.knockback.enchantment-horizontal-bonus", 0.28);

        double vertical = plugin.getConfig().getDouble("duel.knockback.vertical", 0.36);
        double verticalCap = plugin.getConfig().getDouble("duel.knockback.vertical-cap", 0.40);
        Vector velocity = direction.normalize().multiply(horizontal);
        velocity.setY(Math.min(vertical, verticalCap));

        PendingKnockback knockback = new PendingKnockback(duel.id(), velocity, sequence.incrementAndGet());
        UUID victimId = victim.getUniqueId();
        pending.put(victimId, knockback);

        long delay = immediate ? 0L : Math.max(0L, plugin.getConfig().getLong("duel.knockback.delay-ticks", 1L));
        if (delay <= 0L && Bukkit.isPrimaryThread()) {
            apply(victimId, knockback);
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, () -> apply(victimId, knockback), delay);
        }
    }

    public void clear(UUID playerId) {
        pending.remove(playerId);
        lastAppliedSequence.remove(playerId);
    }

    public void clearAll() {
        pending.clear();
        lastAppliedSequence.clear();
    }

    private void apply(UUID victimId, PendingKnockback knockback) {
        if (!pending.remove(victimId, knockback)) return;
        if (!applyVelocity(victimId, knockback, 1.0, true)) return;
        lastAppliedSequence.put(victimId, knockback.sequence());
        scheduleCorrection(victimId, knockback);
    }

    private boolean applyVelocity(UUID victimId, PendingKnockback knockback,
                                  double horizontalMultiplier, boolean applyVertical) {
        Player victim = Bukkit.getPlayer(victimId);
        if (victim == null || !victim.isOnline() || victim.isDead()) return false;

        Duel duel = plugin.getDuelManager().getDuel(victimId);
        if (duel == null || !duel.id().equals(knockback.duelId())) return false;
        if (duel.state() != DuelState.FIGHTING || !duel.alive().contains(victimId)
                || duel.spectators().contains(victimId)) {
            return false;
        }

        Vector current = victim.getVelocity();
        Vector velocity = knockback.velocity().clone();
        velocity.setX(velocity.getX() * horizontalMultiplier);
        velocity.setZ(velocity.getZ() * horizontalMultiplier);
        double verticalCap = plugin.getConfig().getDouble("duel.knockback.vertical-cap", 0.40);
        boolean preservedExistingUpwardVelocity = false;
        if (applyVertical) {
            if (plugin.getConfig().getBoolean("duel.knockback.preserve-upward-velocity", true)
                    && current.getY() > velocity.getY()) {
                velocity.setY(current.getY());
                preservedExistingUpwardVelocity = true;
            }
            if (!preservedExistingUpwardVelocity
                    || !plugin.getConfig().getBoolean("duel.knockback.preserve-wind-burst-velocity", true)) {
                velocity.setY(Math.min(velocity.getY(), verticalCap));
            }
        } else {
            velocity.setY(current.getY());
        }

        victim.setVelocity(velocity);
        return true;
    }

    private void scheduleCorrection(UUID victimId, PendingKnockback knockback) {
        if (!plugin.getConfig().getBoolean("duel.knockback.correction.enabled", true)) return;
        long delay = Math.max(1L, plugin.getConfig().getLong("duel.knockback.correction.delay-ticks", 1L));
        Bukkit.getScheduler().runTaskLater(plugin, () -> applyCorrection(victimId, knockback), delay);
    }

    private void applyCorrection(UUID victimId, PendingKnockback knockback) {
        if (!Integer.valueOf(knockback.sequence()).equals(lastAppliedSequence.get(victimId))) return;

        Player victim = Bukkit.getPlayer(victimId);
        if (victim == null || !victim.isOnline() || victim.isDead()) return;

        Vector current = victim.getVelocity();
        double currentHorizontal = horizontalLength(current);
        double expectedHorizontal = horizontalLength(knockback.velocity());
        double minRatio = plugin.getConfig().getDouble("duel.knockback.correction.min-horizontal-ratio", 0.55);
        if (expectedHorizontal <= 0.0 || currentHorizontal >= expectedHorizontal * minRatio) return;

        double multiplier = plugin.getConfig().getDouble("duel.knockback.correction.horizontal-multiplier", 0.72);
        applyVelocity(victimId, knockback, Math.max(0.0, multiplier), false);
    }

    private double horizontalLength(Vector vector) {
        return Math.sqrt(vector.getX() * vector.getX() + vector.getZ() * vector.getZ());
    }

    private record PendingKnockback(UUID duelId, Vector velocity, int sequence) {}
}
