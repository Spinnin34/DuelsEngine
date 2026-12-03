package p.duelsEngine.listeners;

import org.bukkit.EntityEffect;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelState;
import p.duelsEngine.practice.PracticeDamageScaler;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.PlayerSnapshot;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reglas anti-bug, tracking de stats y restauración tras desconexión.
 */
public class DuelListener implements Listener {

    private final DuelsEngine plugin;
    private final Map<UUID, BukkitTask> goldenAppleFallbackTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> reachViolations = new ConcurrentHashMap<>();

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
            return;
        }
        if (e instanceof EntityDamageByEntityEvent) return;
        if (duel.state() == DuelState.FIGHTING && isFatal(e, p)) {
            e.setCancelled(true);
            if (tryPopTotem(p, e.getFinalDamage())) {
                plugin.getDuelManager().scoreboard().update(duel);
                return;
            }
            keepAliveForSpectator(p);
            handlePlayerElimination(p, duel, p.getKiller());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvP(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Player victim) {
            var botAttacker = plugin.getPracticeManager().virtualId(e.getDamager());
            if (botAttacker.isEmpty()
                    && e.getDamager() instanceof org.bukkit.entity.Projectile projectile
                    && projectile.getShooter() instanceof org.bukkit.entity.Entity shooter) {
                botAttacker = plugin.getPracticeManager().virtualId(shooter);
            }
            if (botAttacker.isPresent()) {
                handlePracticeBotAttack(e, victim, botAttacker.get());
                return;
            }
        }
        var botVictim = plugin.getPracticeManager().virtualId(e.getEntity());
        if (botVictim.isPresent()) {
            Player attacker = attackingPlayer(e);
            if (attacker == null) {
                e.setCancelled(true);
                return;
            }
            handlePlayerAttackBot(e, attacker, botVictim.get());
            return;
        }
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = attackingPlayer(e);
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
        // Friendly fire bloqueado, excepto en party FFA.
        if (!a.mode().isFreeForAll()) {
            var team = a.teamOf(attacker.getUniqueId());
            if (team != null && team.contains(victim.getUniqueId())) { e.setCancelled(true); return; }
        }

        // Tracking de stats sólo cuando la pelea está activa.
        if (a.state() == DuelState.FIGHTING) {
            if (isReachBlocked(attacker, victim)) {
                e.setCancelled(true);
                return;
            }
            boolean critical = isCritical(attacker, e);
            a.stats().registerHit(attacker.getUniqueId(), victim.getUniqueId(),
                    e.getFinalDamage(), critical);
            if (isFatal(e, victim)) {
                e.setCancelled(true);
                plugin.getKnockbackService().clear(victim.getUniqueId());
                if (tryPopTotem(victim, e.getFinalDamage())) {
                    if (e.getDamager() instanceof Player) {
                        plugin.getKnockbackService().schedulePlayerKnockback(a, attacker, victim,
                                attacker.isSprinting() && !critical, knockbackLevel(attacker),
                                isImmediateMaceHit(attacker));
                    }
                    plugin.getDuelManager().scoreboard().update(a);
                    return;
                }
                keepAliveForSpectator(victim);
                handlePlayerElimination(victim, a, attacker);
            } else if (e.getDamager() instanceof Player && e.getFinalDamage() > 0.0) {
                plugin.getKnockbackService().schedulePlayerKnockback(a, attacker, victim,
                        attacker.isSprinting() && !critical, knockbackLevel(attacker),
                        isImmediateMaceHit(attacker));
            }
            plugin.getDuelManager().scoreboard().update(a);
        }
    }

    private void handlePracticeBotAttack(EntityDamageByEntityEvent event, Player victim, UUID botId) {
        Duel duel = plugin.getDuelManager().getDuel(victim.getUniqueId());
        if (duel == null || !duel.contains(botId) || duel.spectators().contains(victim.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (duel.state() != DuelState.FIGHTING || !duel.alive().contains(botId)) {
            event.setCancelled(true);
            return;
        }

        var planned = plugin.getPracticeManager().plannedAttack(event.getDamager());
        if (planned.isEmpty()) {
            if (!(event.getDamager() instanceof org.bukkit.entity.Projectile)) {
                event.setCancelled(true);
                return;
            }
        } else {
            event.setDamage(planned.get().damage());
        }
        boolean critical = planned.map(p.duelsEngine.practice.PracticeManager.PlannedAttack::critical).orElse(false);
        if (critical && event.getDamager() instanceof LivingEntity living) {
            plugin.getPracticeManager().playCritical(living);
        }
        double finalDamage = event.getFinalDamage();
        duel.stats().registerHit(botId, victim.getUniqueId(), finalDamage, critical);

        if (isFatal(event, victim)) {
            event.setCancelled(true);
            if (tryPopTotem(victim, event.getFinalDamage())) {
                plugin.getDuelManager().scoreboard().update(duel);
                return;
            }
            keepAliveForSpectator(victim);
            duel.stats().registerKill(botId);
            if (!duel.isFirstBloodDone()) {
                duel.markFirstBlood();
                announceFirstBlood(duel, duel.participantName(botId), victim.getName());
            }
            plugin.getDuelManager().onPlayerDown(victim.getUniqueId());
        }
        plugin.getDuelManager().scoreboard().update(duel);
    }

    private Player attackingPlayer(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) return player;
        if (event.getDamager() instanceof org.bukkit.entity.Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    private void handlePlayerAttackBot(EntityDamageByEntityEvent event, Player attacker, UUID botId) {
        Duel duel = plugin.getDuelManager().getDuel(attacker.getUniqueId());
        if (duel == null || !duel.contains(botId) || duel.spectators().contains(attacker.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (duel.state() != DuelState.FIGHTING || !duel.alive().contains(botId)) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity botEntity)) {
            event.setCancelled(true);
            return;
        }

        boolean critical = isCritical(attacker, event);
        double originalFinalDamage = event.getFinalDamage();
        double desiredFinalDamage = plugin.getPracticeManager().adjustIncomingDamage(
                botId, attacker, originalFinalDamage);
        event.setDamage(PracticeDamageScaler.scaledBaseDamage(
                event.getDamage(), originalFinalDamage, desiredFinalDamage));
        double finalDamage = event.getFinalDamage();
        event.setCancelled(true);
        duel.stats().registerHit(attacker.getUniqueId(), botId, finalDamage, critical);
        boolean sprintHit = event.getDamager() instanceof Player && attacker.isSprinting() && !critical;
        int knockbackLevel = event.getDamager() instanceof Player ? knockbackLevel(attacker) : 0;

        if (finalDamage >= botEntity.getHealth() + botEntity.getAbsorptionAmount()) {
            if (plugin.getPracticeManager().tryPopTotem(botId, finalDamage)) {
                plugin.getPracticeManager().applyIncomingKnockback(botId, event.getDamager(), sprintHit, knockbackLevel);
                plugin.getDuelManager().scoreboard().update(duel);
                return;
            }
            duel.stats().registerKill(attacker.getUniqueId());
            if (!duel.isFirstBloodDone()) {
                duel.markFirstBlood();
                announceFirstBlood(duel, attacker.getName(), duel.participantName(botId));
            }
            plugin.getPracticeManager().defeatBot(botId);
        } else {
            plugin.getPracticeManager().applyIncomingDamage(botId, finalDamage);
            plugin.getPracticeManager().applyIncomingKnockback(botId, event.getDamager(), sprintHit, knockbackLevel);
        }
        plugin.getDuelManager().scoreboard().update(duel);
    }

    private int knockbackLevel(Player attacker) {
        return attacker.getInventory().getItemInMainHand().getEnchantments().entrySet().stream()
                .filter(entry -> entry.getKey().key().value().contains("knockback"))
                .mapToInt(java.util.Map.Entry::getValue)
                .max()
                .orElse(0);
    }

    private boolean isImmediateMaceHit(Player attacker) {
        return plugin.getConfig().getBoolean("duel.knockback.mace-immediate", true)
                && attacker.getInventory().getItemInMainHand().getType() == Material.MACE;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        Duel duel = plugin.getDuelManager().getDuel(p.getUniqueId());
        if (duel == null) return;
        plugin.getKnockbackService().clear(p.getUniqueId());
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setKeepInventory(true);
        e.setKeepLevel(true);

        handlePlayerElimination(p, duel, p.getKiller());
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) p.spigot().respawn();
        });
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

    @EventHandler(priority = EventPriority.LOWEST)
    public void onGoldenAppleUse(PlayerInteractEvent e) {
        if (!plugin.getConfig().getBoolean("duel.fast-golden-apples.enabled", true)) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() == null || !isGoldenApple(e.getItem())) return;

        Player player = e.getPlayer();
        Duel duel = plugin.getDuelManager().getDuel(player.getUniqueId());
        if (duel == null || duel.state() != DuelState.FIGHTING) return;
        if (duel.spectators().contains(player.getUniqueId()) || !duel.alive().contains(player.getUniqueId())) return;

        scheduleGoldenAppleFallback(player, duel, e.getHand(), e.getItem().getType());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGoldenAppleConsumed(PlayerItemConsumeEvent e) {
        if (!isGoldenApple(e.getItem())) return;
        cancelGoldenAppleFallback(e.getPlayer().getUniqueId());
        Duel duel = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (duel != null) {
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> plugin.getDuelManager().scoreboard().update(duel));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (sameBlock(e.getFrom(), e.getTo())) return;
        Duel duel = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (duel == null || duel.state() == DuelState.FINISHED) return;
        if (duel.arena().contains(e.getTo())) return;
        e.setCancelled(true);
        if (!duel.arena().contains(e.getFrom())) {
            org.bukkit.Location fallback = safeArenaFallback(duel, e.getPlayer().getUniqueId());
            if (fallback != null) e.getPlayer().teleportAsync(fallback);
        }
        e.getPlayer().sendActionBar(Messages.raw("<red>No puedes salir de la arena."));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Duel duel = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (duel == null || duel.state() == DuelState.FINISHED) return;
        if (duel.arena().contains(e.getTo())) return;
        e.setCancelled(true);
        e.getPlayer().sendActionBar(Messages.raw("<red>No puedes salir de la arena."));
    }

    @EventHandler(ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (!plugin.getDuelManager().isInDuel(e.getPlayer().getUniqueId())) return;
        if (e.getPlayer().hasPermission("duelsengine.admin")) return;
        String cmd = e.getMessage().toLowerCase().split(" ")[0];
        if (cmd.startsWith("/duel") || cmd.startsWith("/d ") || cmd.equals("/d")) return;
        e.setCancelled(true);
        Messages.sendRaw(e.getPlayer(), "&cNo puedes usar comandos durante un duelo.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null) return;
        e.setCancelled(true);
        e.setDropItems(false);
        e.setExpToDrop(0);
        if (!d.spectators().contains(e.getPlayer().getUniqueId())) {
            e.getPlayer().sendActionBar(Messages.raw("<red>No puedes romper bloques durante el duelo."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null) return;
        e.setCancelled(true);
        if (!d.spectators().contains(e.getPlayer().getUniqueId())) {
            e.getPlayer().sendActionBar(Messages.raw("<red>No puedes colocar bloques durante el duelo."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractBlock(PlayerInteractEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null || d.state() == DuelState.FINISHED) return;
        if (e.getAction() == Action.PHYSICAL) {
            e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!d.arena().contains(e.getClickedBlock().getLocation())) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.ALLOW);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent e) {
        Player player = e.getPlayer();
        if (player == null) return;
        Duel d = plugin.getDuelManager().getDuel(player.getUniqueId());
        if (d == null || d.state() == DuelState.FINISHED) return;
        if (!d.arena().contains(e.getEntity().getLocation())) return;
        if (isAllowedCombatPlacement(e.getEntity().getType())) return;
        e.setCancelled(true);
        if (!d.spectators().contains(player.getUniqueId())) {
            player.sendActionBar(Messages.raw("<red>No puedes colocar entidades durante el duelo."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) {
        Player player = e.getPlayer();
        if (player == null) return;
        Duel d = plugin.getDuelManager().getDuel(player.getUniqueId());
        if (d == null || d.state() == DuelState.FINISHED) return;
        if (!d.arena().contains(e.getEntity().getLocation())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null || d.state() == DuelState.FINISHED) return;
        if (!d.arena().contains(e.getRightClicked().getLocation())) return;
        e.setCancelled(true);
    }

    private boolean isAllowedCombatPlacement(EntityType type) {
        return type == EntityType.END_CRYSTAL;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null) return;
        e.setCancelled(true);
        if (!d.spectators().contains(e.getPlayer().getUniqueId())) {
            e.getPlayer().sendActionBar(Messages.raw("<red>No puedes colocar fluidos durante el duelo."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        Duel d = plugin.getDuelManager().getDuel(e.getPlayer().getUniqueId());
        if (d == null) return;
        e.setCancelled(true);
        if (!d.spectators().contains(e.getPlayer().getUniqueId())) {
            e.getPlayer().sendActionBar(Messages.raw("<red>No puedes modificar bloques durante el duelo."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent e) {
        if (!plugin.getConfig().getBoolean("arenas.prevent-mob-spawns", true)) return;
        if (!(e.getEntity() instanceof org.bukkit.entity.Mob)) return;
        if (plugin.getPracticeManager() != null && plugin.getPracticeManager().isSpawningPracticeBot()) return;
        if (isInsideAnyArena(e.getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPhysics(BlockPhysicsEvent e) {
        if (shouldFreezeArenaBlock(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLeavesDecay(LeavesDecayEvent e) {
        if (shouldFreezeArenaBlock(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent e) {
        if (shouldFreezeArenaBlock(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent e) {
        if (shouldFreezeArenaBlock(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent e) {
        if (shouldFreezeArenaBlock(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent e) {
        if (shouldFreezeArenaBlock(e.getBlock().getLocation())
                || shouldFreezeArenaBlock(e.getSource().getLocation())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockFromTo(BlockFromToEvent e) {
        if (shouldFreezeArenaBlock(e.getBlock().getLocation())
                || shouldFreezeArenaBlock(e.getToBlock().getLocation())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent e) {
        if (!shouldFreezeArenaBlock(e.getBlock().getLocation())) return;
        e.setCancelled(true);
        if (e.getEntity() instanceof org.bukkit.entity.FallingBlock) e.getEntity().remove();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        if (!plugin.getConfig().getBoolean("arenas.prevent-block-physics", true)) return;
        if (isInsideAnyArena(e.getLocation())) {
            e.blockList().clear();
            e.setYield(0f);
            return;
        }
        int before = e.blockList().size();
        e.blockList().removeIf(block -> isInsideAnyArena(block.getLocation()));
        if (e.blockList().size() != before) e.setYield(0f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (!plugin.getConfig().getBoolean("arenas.prevent-block-physics", true)) return;
        if (isInsideAnyArena(e.getBlock().getLocation())) {
            e.blockList().clear();
            e.setYield(0f);
            return;
        }
        int before = e.blockList().size();
        e.blockList().removeIf(block -> isInsideAnyArena(block.getLocation()));
        if (e.blockList().size() != before) e.setYield(0f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (!plugin.getConfig().getBoolean("arenas.prevent-block-physics", true)) return;
        if (isInsideAnyArena(e.getBlock().getLocation())
                || e.getBlocks().stream().anyMatch(block -> isInsideAnyArena(block.getLocation()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (!plugin.getConfig().getBoolean("arenas.prevent-block-physics", true)) return;
        if (isInsideAnyArena(e.getBlock().getLocation())
                || e.getBlocks().stream().anyMatch(block -> isInsideAnyArena(block.getLocation()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        var profileLoad = plugin.getProfileRepository().loadOrCreate(p.getUniqueId(), p.getName());
        // Cookie, sesión y perfil se procesan en paralelo; el perfil despierta el inicio sin sondeos por ticks.
        if (plugin.getTransferManager() != null) plugin.getTransferManager().handleJoin(p, profileLoad);
        if (plugin.getDuelManager().restorePending(p)) return;
        PlayerSnapshot snap = plugin.getDuelManager().consumePendingRestore(p.getUniqueId());
        if (snap != null) snap.restore(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (plugin.getTransferManager() != null) plugin.getTransferManager().handleQuit(p);
        plugin.getKnockbackService().clear(p.getUniqueId());
        Duel d = plugin.getDuelManager().getDuel(p.getUniqueId());
        if (d != null && d.spectators().contains(p.getUniqueId())) {
            plugin.getDuelManager().handleSpectatorQuit(p);
        } else if (d != null) {
            boolean handledAsLoss = plugin.getDuelManager().forfeit(p.getUniqueId());
            plugin.getDuelManager().queuePendingRestore(p.getUniqueId());
            if (!handledAsLoss && d.state() != DuelState.ENDING && d.state() != DuelState.FINISHED
                    && d.state() != DuelState.ABORTED) {
                plugin.getDuelManager().abort(d, "un jugador se ha desconectado.");
            }
        }
        reachViolations.remove(p.getUniqueId());
        cancelGoldenAppleFallback(p.getUniqueId());
        plugin.getMatchmakingManager().leave(p.getUniqueId());
        plugin.getProfileRepository().unload(p.getUniqueId());
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent e) {
        int loaded = plugin.getArenaManager().loadForWorld(e.getWorld());
        if (loaded > 0) {
            plugin.getLogger().info("Arenas cargadas al aparecer el mundo "
                    + e.getWorld().getName() + ": +" + loaded);
        }
    }

    @SuppressWarnings("unused")
    private boolean owns(UUID uuid, Duel d) { return d.allParticipants().contains(uuid); }

    private boolean isCritical(Player attacker, EntityDamageByEntityEvent e) {
        return e.getDamager() instanceof Player
                && attacker.getFallDistance() > 0.0f
                && !attacker.isOnGround()
                && !attacker.isInsideVehicle()
                && !attacker.isSprinting()
                && !attacker.hasPotionEffect(org.bukkit.potion.PotionEffectType.BLINDNESS);
    }

    private boolean isReachBlocked(Player attacker, Player victim) {
        if (!plugin.getConfig().getBoolean("duel.anti-reach.enabled", true)) return false;
        if (attacker.getWorld() == null || victim.getWorld() == null
                || !attacker.getWorld().equals(victim.getWorld())) return true;

        double distance = reachDistance(attacker, victim);
        double allowed = allowedReach(attacker);
        UUID attackerId = attacker.getUniqueId();
        if (distance <= allowed) {
            reachViolations.computeIfPresent(attackerId, (uuid, value) -> value <= 1 ? null : value - 1);
            return false;
        }

        int violations = reachViolations.merge(attackerId, 1, Integer::sum);
        if (plugin.getConfig().getBoolean("duel.anti-reach.debug-log", false)) {
            plugin.getLogger().info("AntiReach " + attacker.getName()
                    + " -> " + victim.getName()
                    + " dist=" + String.format(java.util.Locale.ROOT, "%.2f", distance)
                    + " allowed=" + String.format(java.util.Locale.ROOT, "%.2f", allowed)
                    + " ping=" + attacker.getPing()
                    + " vl=" + violations);
        }
        int cancelThreshold = Math.max(1, plugin.getConfig().getInt("duel.anti-reach.cancel-threshold", 1));
        return violations >= cancelThreshold;
    }

    private double allowedReach(Player attacker) {
        double base = plugin.getConfig().getDouble("duel.anti-reach.max-distance", 3.35);
        double pingPer100 = Math.max(0.0, plugin.getConfig().getDouble("duel.anti-reach.ping-leniency-per-100ms", 0.05));
        double maxPingLeniency = Math.max(0.0, plugin.getConfig().getDouble("duel.anti-reach.max-ping-leniency", 0.30));
        double pingLeniency = Math.min(maxPingLeniency, Math.max(0, attacker.getPing()) / 100.0 * pingPer100);
        return base + pingLeniency;
    }

    private double reachDistance(Player attacker, Player victim) {
        double expand = Math.max(0.0, plugin.getConfig().getDouble("duel.anti-reach.hitbox-leniency", 0.08));
        BoundingBox box = victim.getBoundingBox().expand(expand);
        org.bukkit.Location eye = attacker.getEyeLocation();
        double x = clamp(eye.getX(), box.getMinX(), box.getMaxX());
        double y = clamp(eye.getY(), box.getMinY(), box.getMaxY());
        double z = clamp(eye.getZ(), box.getMinZ(), box.getMaxZ());
        double dx = eye.getX() - x;
        double dy = eye.getY() - y;
        double dz = eye.getZ() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private boolean isGoldenApple(ItemStack item) {
        return item != null
                && (item.getType() == Material.GOLDEN_APPLE
                || item.getType() == Material.ENCHANTED_GOLDEN_APPLE);
    }

    private void scheduleGoldenAppleFallback(Player player, Duel duel, EquipmentSlot hand, Material type) {
        cancelGoldenAppleFallback(player.getUniqueId());
        int vanillaEatTicks = Math.max(1, plugin.getConfig().getInt("duel.fast-golden-apples.vanilla-eat-ticks", 32));
        int graceTicks = Math.max(0, plugin.getConfig().getInt("duel.fast-golden-apples.fallback-grace-ticks", 2));
        BukkitTask task = new org.bukkit.scheduler.BukkitRunnable() {
            private int ticks;

            @Override public void run() {
                ticks++;
                if (!canFallbackGoldenApple(player, duel, hand, type)) {
                    goldenAppleFallbackTasks.remove(player.getUniqueId());
                    cancel();
                    return;
                }
                Boolean handRaised = isRaisingExpectedHand(player, hand);
                if (ticks < vanillaEatTicks && Boolean.FALSE.equals(handRaised)) {
                    goldenAppleFallbackTasks.remove(player.getUniqueId());
                    cancel();
                    return;
                }
                if (ticks < vanillaEatTicks + graceTicks) return;

                goldenAppleFallbackTasks.remove(player.getUniqueId());
                consumeFallbackGoldenApple(player, duel, hand, type);
                cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
        goldenAppleFallbackTasks.put(player.getUniqueId(), task);
    }

    private void cancelGoldenAppleFallback(UUID uuid) {
        BukkitTask task = goldenAppleFallbackTasks.remove(uuid);
        if (task != null) task.cancel();
    }

    private boolean canFallbackGoldenApple(Player player, Duel duel, EquipmentSlot hand, Material type) {
        if (player == null || !player.isOnline()) return false;
        Duel active = plugin.getDuelManager().getDuel(player.getUniqueId());
        if (active == null || !active.id().equals(duel.id()) || active.state() != DuelState.FIGHTING) return false;
        if (active.spectators().contains(player.getUniqueId()) || !active.alive().contains(player.getUniqueId())) return false;
        ItemStack current = itemInHand(player, hand);
        return current != null && current.getType() == type && current.getAmount() > 0;
    }

    private ItemStack itemInHand(Player player, EquipmentSlot hand) {
        return hand == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
    }

    private void consumeFallbackGoldenApple(Player player, Duel duel, EquipmentSlot hand, Material type) {
        ItemStack current = hand == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        if (current == null || current.getType() != type || current.getAmount() <= 0) return;

        if (hand == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(decrementedHandItem(current));
        } else {
            player.getInventory().setItemInMainHand(decrementedHandItem(current));
        }

        int food = Math.min(20, player.getFoodLevel() + 4);
        player.setFoodLevel(food);
        player.setSaturation(Math.min(food, player.getSaturation() + 9.6f));
        applyGoldenAppleEffects(player, type == Material.ENCHANTED_GOLDEN_APPLE);

        if (plugin.getConfig().getBoolean("duel.fast-golden-apples.effects", true)) {
            player.swingHand(hand);
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_GENERIC_EAT, 0.9f, 1.15f);
            player.getWorld().spawnParticle(Particle.ITEM, player.getEyeLocation().add(0.0, -0.15, 0.0),
                    12, 0.18, 0.18, 0.18, 0.02, new ItemStack(type));
        }
        player.updateInventory();
        plugin.getDuelManager().scoreboard().update(duel);
    }

    private Boolean isRaisingExpectedHand(Player player, EquipmentSlot hand) {
        try {
            Method raisedMethod = player.getClass().getMethod("isHandRaised");
            if (!(Boolean) raisedMethod.invoke(player)) return false;
            Method handMethod = player.getClass().getMethod("getHandRaised");
            Object raisedHand = handMethod.invoke(player);
            if (raisedHand instanceof EquipmentSlot slot) return slot == hand;
            return true;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    private void applyGoldenAppleEffects(Player player, boolean enchanted) {
        if (enchanted) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 400, 1, true, true, true), true);
            player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 3, true, true, true), true);
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 6000, 0, true, true, true), true);
            player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 6000, 0, true, true, true), true);
            return;
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1, true, true, true), true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0, true, true, true), true);
    }

    private boolean sameBlock(org.bukkit.Location from, org.bukkit.Location to) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() == null) return false;
        return from.getWorld().equals(to.getWorld())
                && from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ();
    }

    private org.bukkit.Location safeArenaFallback(Duel duel, UUID uuid) {
        if (duel.spectators().contains(uuid)) return duel.arena().center();
        if (duel.mode().isFreeForAll()) return duel.arena().center();
        if (duel.teamA().contains(uuid)) return duel.arena().spawnGroup1();
        if (duel.teamB().contains(uuid)) return duel.arena().spawnGroup2();
        return duel.arena().center();
    }

    private boolean isInsideAnyArena(org.bukkit.Location location) {
        return plugin.getArenaManager().all().stream()
                .filter(p.duelsEngine.arena.Arena::isComplete)
                .anyMatch(arena -> arena.contains(location));
    }

    private boolean shouldFreezeArenaBlock(org.bukkit.Location location) {
        return plugin.getConfig().getBoolean("arenas.prevent-block-physics", true)
                && isInsideAnyArena(location);
    }

    private boolean isFatal(EntityDamageEvent event, Player player) {
        return event.getFinalDamage() >= player.getHealth() + player.getAbsorptionAmount();
    }

    private boolean tryPopTotem(Player player, double incomingDamage) {
        if (incomingDamage < player.getHealth() + player.getAbsorptionAmount()) return false;
        if (!consumeTotem(player)) return false;

        player.clearActivePotionEffects();
        player.setHealth(Math.min(maxHealth(player), 1.0));
        player.setAbsorptionAmount(8.0);
        player.setFireTicks(0);
        player.setFallDistance(0.0f);
        player.setNoDamageTicks(0);
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 900, 1, true, true, true), true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100, 1, true, true, true), true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 800, 0, true, true, true), true);
        player.playEffect(EntityEffect.PROTECTED_FROM_DEATH);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
        player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0.0, 1.1, 0.0),
                48, 0.45, 0.75, 0.45, 0.12);
        player.updateInventory();
        return true;
    }

    private boolean consumeTotem(Player player) {
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.getType() == Material.TOTEM_OF_UNDYING) {
            player.getInventory().setItemInOffHand(decrementedHandItem(offhand));
            return true;
        }

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (mainHand.getType() == Material.TOTEM_OF_UNDYING) {
            player.getInventory().setItemInMainHand(decrementedHandItem(mainHand));
            return true;
        }
        return false;
    }

    private ItemStack decrementedHandItem(ItemStack item) {
        if (item.getAmount() <= 1) return new ItemStack(Material.AIR);
        ItemStack remaining = item.clone();
        remaining.setAmount(item.getAmount() - 1);
        return remaining;
    }

    private double maxHealth(Player player) {
        var attribute = player.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 20.0 : attribute.getValue();
    }

    private void keepAliveForSpectator(Player player) {
        player.setFireTicks(0);
        player.setFallDistance(0);
        if (player.getHealth() <= 0.0) player.setHealth(1.0);
        player.setAbsorptionAmount(0.0);
    }

    private void handlePlayerElimination(Player victim, Duel duel, Player killer) {
        UUID victimId = victim.getUniqueId();
        if (duel.state() != DuelState.FIGHTING || !duel.alive().contains(victimId)) return;

        Player validKiller = validKiller(duel, victim, killer);
        if (validKiller != null) {
            duel.stats().registerKill(validKiller.getUniqueId());
            if (!duel.isFirstBloodDone()) {
                duel.markFirstBlood();
                announceFirstBlood(duel, validKiller, victim);
            }
            if (plugin.getCosmeticsManager() != null) {
                plugin.getCosmeticsManager().playKillEffect(validKiller, victim.getLocation());
            }
        }

        plugin.getDuelManager().onPlayerDown(victimId);
    }

    private Player validKiller(Duel duel, Player victim, Player killer) {
        if (killer == null || killer.equals(victim)) return null;
        Duel killerDuel = plugin.getDuelManager().getDuel(killer.getUniqueId());
        if (killerDuel == null || !killerDuel.id().equals(duel.id())) return null;
        if (duel.spectators().contains(killer.getUniqueId())) return null;
        return killer;
    }

    /** Anuncia "FIRST BLOOD" a todos los participantes y espectadores. */
    private void announceFirstBlood(Duel duel, Player killer, Player victim) {
        announceFirstBlood(duel, killer.getName(), victim.getName());
    }

    private void announceFirstBlood(Duel duel, String killerName, String victimName) {
        java.util.Set<UUID> all = new java.util.HashSet<>(duel.allParticipants());
        all.addAll(duel.spectators());
        for (UUID u : all) {
            Player viewer = org.bukkit.Bukkit.getPlayer(u);
            if (viewer == null) continue;
            viewer.showTitle(net.kyori.adventure.title.Title.title(
                    Messages.raw("<dark_red><b>FIRST BLOOD"),
                    Messages.raw(
                            "<red>" + killerName + " <gray>eliminó a <white>" + victimName),
                    net.kyori.adventure.title.Title.Times.times(
                            java.time.Duration.ofMillis(150),
                            java.time.Duration.ofMillis(2000),
                            java.time.Duration.ofMillis(400))));
            viewer.playSound(viewer.getLocation(), org.bukkit.Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.4f);
        }
    }
}
