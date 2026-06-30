package p.duelsEngine.cosmetics;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.api.events.DuelEndEvent;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.duel.DuelState;

import java.util.UUID;

/**
 * Aplica los cosméticos seleccionados por cada jugador:
 *  - Trail: bucle de partículas a sus pies (sólo cuando está en duelo).
 *  - WinEffect: lanza un firework al ganar.
 *  - KillEffect: invocado por el listener al matar.
 */
public class CosmeticsManager implements Listener {

    private final DuelsEngine plugin;
    private BukkitTask trailTask;

    public CosmeticsManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void start() {
        trailTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickTrails, 4L, 4L);
    }

    public void stop() {
        if (trailTask != null) trailTask.cancel();
    }

    private void tickTrails() {
        if (!plugin.getConfig().getBoolean("cosmetics.enabled", true)) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            var duel = plugin.getDuelManager().getDuel(p.getUniqueId());
            if (duel == null || duel.state() != DuelState.FIGHTING) continue;
            PlayerProfile prof = plugin.getProfileRepository().getCached(p.getUniqueId());
            if (prof == null) continue;
            Trail trail = Trail.fromId(prof.getTrail());
            if (trail == Trail.NONE || trail.particle == null) continue;
            Location loc = p.getLocation().add(0, 0.1, 0);
            p.getWorld().spawnParticle(trail.particle, loc, 6, 0.25, 0.05, 0.25, 0.0);
        }
    }

    @EventHandler
    public void onDuelEnd(DuelEndEvent e) {
        if (!plugin.getConfig().getBoolean("cosmetics.enabled", true)) return;
        if (e.isDraw() || e.getWinners() == null) return;
        for (UUID u : e.getWinners()) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            PlayerProfile prof = plugin.getProfileRepository().getCached(u);
            WinEffect we = prof == null ? WinEffect.PINK_BURST : WinEffect.fromId(prof.getWinEffect());
            if (we == WinEffect.NONE) continue;
            if (we.effect == null) we = WinEffect.PINK_BURST;
            spawnFirework(p.getLocation(), we);
        }
    }

    private void spawnFirework(Location loc, WinEffect we) {
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc.clone().add(0, 1, 0),
                org.bukkit.entity.EntityType.FIREWORK_ROCKET);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(we.effect);
        meta.setPower(1);
        fw.setFireworkMeta(meta);
        loc.getWorld().spawnParticle(Particle.HEART, loc.clone().add(0, 1.5, 0), 5, 0.4, 0.4, 0.4);
    }

    /** Llamado por DuelListener cuando un jugador muere por otro durante un duelo. */
    public void playKillEffect(Player killer, Location at) {
        PlayerProfile prof = plugin.getProfileRepository().getCached(killer.getUniqueId());
        KillEffect ke = prof == null ? KillEffect.NONE : KillEffect.fromId(prof.getKillEffect());
        if (ke == KillEffect.NONE) return;
        if (ke.particle != null) at.getWorld().spawnParticle(ke.particle, at.clone().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.05);
        if (ke.sound != null) at.getWorld().playSound(at, ke.sound, 1f, 1f);
    }
}
