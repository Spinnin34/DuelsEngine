package p.duelsEngine.listeners;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelState;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.PlayerSnapshot;

import java.util.UUID;

/**
 * Reglas anti-bug, tracking de stats y restauración tras desconexión.
 */
public class DuelListener implements Listener {

    private final DuelsEngine plugin;

    public DuelListener(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Duel duel = plugin.getDuelManager().getDuel(p.getUniqueId());
        if (duel == null) return;
        // Espectadores de duelo no deben recibir daño bajo ningún concepto.
        if (duel.spectators().contains(p.getUniqueId())) { e.setCancelled(true); return; }
        if (duel.state() == DuelState.PREPARING || duel.state() == DuelState.COUNTDOWN
                || duel.state() == DuelState.ENDING || duel.state() == DuelState.FINISHED) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvP(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (e.getDamager() instanceof Player p) attacker = p;
        else if (e.getDamager() instanceof org.bukkit.entity.Projectile pr
                && pr.getShooter() instanceof Player shooter) attacker = shooter;
        if (attacker == null) return;
        Duel a = plugin.getDuelManager().getDuel(attacker.getUniqueId());
        Duel b = plugin.getDuelManager().getDuel(victim.getUniqueId());
        if (a == null || b == null || !a.id().equals(b.id())) {
            if (a != null || b != null) e.setCancelled(true);
            return;
        }
        // FIX: espectadores no pueden infligir daño aunque su gamemode lo permita.
        if (a.spectators().contains(attacker.getUniqueId())
                || a.spectators().contains(victim.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        // Friendly fire bloqueado
        var team = a.teamOf(attacker.getUniqueId());
        if (team != null && team.contains(victim.getUniqueId())) { e.setCancelled(true); return; }

        // Tracking de stats sólo cuando la pelea está activa.
        if (a.state() == DuelState.FIGHTING) {
            a.stats().registerHit(attacker.getUniqueId(), victim.getUniqueId(), e.getFinalDamage());
            plugin.getDuelManager().scoreboard().update(a);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        Duel duel = plugin.getDuelManager().getDuel(p.getUniqueId());
        if (duel == null) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setKeepInventory(true);
        e.setKeepLevel(true);

        // Kill effect del killer (si lo hay)
        Player killer = p.getKiller();
        if (killer != null && plugin.getCosmeticsManager() != null) {
            plugin.getCosmeticsManager().playKillEffect(killer, p.getLocation());
        }

        plugin.getDuelManager().onPlayerDown(p.getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Duel duel = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (duel == null) return;
        if (e.getPlayer().getLastDeathLocation() != null) {
            e.setRespawnLocation(e.getPlayer().getLastDeathLocation());
        }
        // Re-aplicar SPECTATOR tras el respawn.
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (e.getPlayer().isOnline()
                    && plugin.getDuelManager().isInDuel(e.getPlayer().getUniqueId())) {
                e.getPlayer().setGameMode(org.bukkit.GameMode.SPECTATOR);
            }
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (!plugin.getDuelManager().isInDuel(e.getPlayer().getUniqueId())) return;
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null) return;
        // Espectadores no pueden tirar nada.
        if (d.spectators().contains(e.getPlayer().getUniqueId())) { e.setCancelled(true); return; }
        if (d.state() != DuelState.FIGHTING) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!plugin.getDuelManager().isInDuel(e.getPlayer().getUniqueId())) return;
        if (e.getPlayer().hasPermission("duelsengine.admin")) return;
        String cmd = e.getMessage().toLowerCase().split(" ")[0];
        if (cmd.startsWith("/duel") || cmd.startsWith("/d ") || cmd.equals("/d")) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage("§cNo puedes usar comandos durante un duelo.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null) return;
        if (d.spectators().contains(e.getPlayer().getUniqueId())) { e.setCancelled(true); return; }
        d.blockSnapshot().recordIfAbsent(e.getBlock());
        e.setDropItems(false);
        e.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null) return;
        if (d.spectators().contains(e.getPlayer().getUniqueId())) { e.setCancelled(true); return; }
        d.blockSnapshot().recordIfAbsent(e.getBlockPlaced());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.getProfileRepository().loadOrCreate(p.getUniqueId(), p.getName());
        PlayerSnapshot snap = plugin.getDuelManager().consumePendingRestore(p.getUniqueId());
        if (snap != null) snap.restore(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Duel d = plugin.getDuelManager().getDuel(p.getUniqueId());
        if (d != null && d.state() == DuelState.FIGHTING) {
            // Penalización: cuenta como derrota inmediata.
            plugin.getDuelManager().onPlayerDown(p.getUniqueId());
        } else if (d != null) {
            plugin.getDuelManager().abort(d, "un jugador se ha desconectado.");
        }
        plugin.getMatchmakingManager().leave(p.getUniqueId());
        plugin.getProfileRepository().unload(p.getUniqueId());
    }

    @SuppressWarnings("unused")
    private boolean owns(UUID uuid, Duel d) { return d.allParticipants().contains(uuid); }

    /** Anuncia "FIRST BLOOD" a todos los participantes y espectadores. */
    private void announceFirstBlood(Duel duel, Player killer, Player victim) {
        java.util.Set<UUID> all = new java.util.HashSet<>(duel.allParticipants());
        all.addAll(duel.spectators());
        for (UUID u : all) {
            Player viewer = org.bukkit.Bukkit.getPlayer(u);
            if (viewer == null) continue;
            viewer.showTitle(net.kyori.adventure.title.Title.title(
                    Messages.raw("<dark_red><b>⚔ FIRST BLOOD ⚔"),
                    Messages.raw(
                            "<red>" + killer.getName() + " <gray>eliminó a <white>" + victim.getName()),
                    net.kyori.adventure.title.Title.Times.times(
                            java.time.Duration.ofMillis(150),
                            java.time.Duration.ofMillis(2000),
                            java.time.Duration.ofMillis(400))));
            viewer.playSound(viewer.getLocation(), org.bukkit.Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.4f);
        }
    }
}
