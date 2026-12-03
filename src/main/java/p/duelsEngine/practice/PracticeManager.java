package p.duelsEngine.practice;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Egg;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelState;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class PracticeManager implements Listener {

    private final DuelsEngine plugin;
    private final Map<UUID, PracticeBot> botsByVirtualId = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> virtualByEntityId = new ConcurrentHashMap<>();
    private final Map<UUID, PlannedAttack> plannedAttacks = new HashMap<>();
    private BukkitTask task;

    public PracticeManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void start() {
        plugin.getLogger().info("Practice usará bots propios con avatar de jugador, sin Citizens.");
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 2L);
    }

    public void stop() {
        if (task != null) task.cancel();
        for (PracticeBot bot : botsByVirtualId.values()) removeBotEntity(bot, false);
        botsByVirtualId.clear();
        virtualByEntityId.clear();
        plannedAttacks.clear();
    }

    public String botName(PracticeDifficulty difficulty) {
        String prefix = plugin.getConfig().getString("practice.bot-name-prefix", "Bot");
        return prefix + " " + difficulty.displayName();
    }

    public boolean spawn(Duel duel, UUID virtualId, PracticeDifficulty difficulty, Location spawn,
                         ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {
        if (spawn == null || spawn.getWorld() == null) return false;
        PracticeBot bot = new PracticeBot(virtualId, duel.id(), duel.teamA().get(0), difficulty);
        LivingEntity entity;
        try {
            entity = NmsPracticePlayerFactory.spawn(plugin, virtualId, botName(difficulty), spawn);
        } catch (IllegalStateException ex) {
            return false;
        }
        configureAttributes(entity, difficulty);
        configureSupplies(bot, contents, offhand);
        ItemStack weapon = bestWeapon(contents);
        ItemStack heldItem = preferredHeldItem(contents, weapon);
        bot.weapon(weapon);
        bot.heldItem(heldItem);
        equip(entity, heldItem, armor, offhand);
        bot.entityId(entity.getUniqueId());
        long now = System.currentTimeMillis();
        bot.nextAttackAt(now + 700L + difficulty.reactionMillis());
        bot.nextTabHideAt(now + 4000L);
        bot.nextBlockAt(now + 900L);
        bot.nextChaseJumpAt(now + 1200L);
        equipSmartOffhand(bot, entity);
        botsByVirtualId.put(virtualId, bot);
        virtualByEntityId.put(entity.getUniqueId(), virtualId);
        NmsPracticePlayerFactory.showToViewers(plugin, entity);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            LivingEntity current = entity(bot);
            if (current != null && current.isValid()) NmsPracticePlayerFactory.showToViewers(plugin, current);
        }, 5L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            LivingEntity current = entity(bot);
            if (current != null && current.isValid()) {
                NmsPracticePlayerFactory.showToViewers(plugin, current);
                NmsPracticePlayerFactory.hideFromTab(plugin, current);
            }
        }, 45L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            LivingEntity current = entity(bot);
            if (current != null && current.isValid()) NmsPracticePlayerFactory.hideFromTab(plugin, current);
        }, 80L);
        return true;
    }

    public boolean isSpawningPracticeBot() {
        return false;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        showBotsTo(event.getPlayer(), 10L);
        showBotsTo(event.getPlayer(), 35L);
        hideBotsFrom(event.getPlayer(), 70L);
    }

    private void showBotsTo(Player viewer, long delayTicks) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!viewer.isOnline()) return;
            for (PracticeBot bot : botsByVirtualId.values()) {
                LivingEntity entity = entity(bot);
                if (entity == null || !entity.isValid()) continue;
                try {
                    NmsPracticePlayerFactory.showToViewer(viewer, entity);
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    plugin.getLogger().warning("No se pudo mostrar el bot NMS a "
                            + viewer.getName() + ": " + ex.getMessage());
                }
            }
        }, delayTicks);
    }

    private void hideBotsFrom(Player viewer, long delayTicks) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!viewer.isOnline()) return;
            for (PracticeBot bot : botsByVirtualId.values()) {
                LivingEntity entity = entity(bot);
                if (entity == null || !entity.isValid()) continue;
                try {
                    NmsPracticePlayerFactory.hideFromTab(viewer, entity);
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    plugin.getLogger().warning("No se pudo ocultar el bot NMS de la tablist de "
                            + viewer.getName() + ": " + ex.getMessage());
                }
            }
        }, delayTicks);
    }

    private void configureAttributes(LivingEntity entity, PracticeDifficulty difficulty) {
        double health = plugin.getConfig().getDouble("practice.base-health", 20.0);
        if (difficulty == PracticeDifficulty.HARD) health += 4.0;
        var maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(health);
        entity.setHealth(Math.min(health, maxHealth == null ? health : maxHealth.getValue()));
        entity.setMaximumNoDamageTicks(0);
        entity.setNoDamageTicks(0);
        var attack = entity.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) attack.setBaseValue(0.0);
        entity.setInvisible(false);
        entity.setCollidable(true);
        entity.setSilent(false);
    }

    private void equip(LivingEntity entity, ItemStack weapon, ItemStack[] armor, ItemStack offhand) {
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return;
        equipment.setItemInMainHand(weapon != null ? weapon.clone() : new ItemStack(Material.AIR));
        equipment.setItemInOffHand(offhand != null ? offhand.clone() : new ItemStack(Material.AIR));

        ItemStack[] finalArmor = armor == null ? new ItemStack[4] : armor;
        equipment.setBoots(finalArmor.length > 0 && finalArmor[0] != null
                ? finalArmor[0].clone() : new ItemStack(Material.AIR));
        equipment.setLeggings(finalArmor.length > 1 && finalArmor[1] != null
                ? finalArmor[1].clone() : new ItemStack(Material.AIR));
        equipment.setChestplate(finalArmor.length > 2 && finalArmor[2] != null
                ? finalArmor[2].clone() : new ItemStack(Material.AIR));
        equipment.setHelmet(finalArmor.length > 3 && finalArmor[3] != null
                ? finalArmor[3].clone() : new ItemStack(Material.AIR));

        clearDropChancesIfSupported(entity, equipment);
    }

    private void configureSupplies(PracticeBot bot, ItemStack[] contents, ItemStack offhand) {
        SupplyCounts counts = new SupplyCounts();
        if (contents != null) {
            for (ItemStack item : contents) countSupply(counts, item);
        }
        countSupply(counts, offhand);
        bot.totems(counts.totems);
        bot.goldenApples(counts.goldenApples);
        bot.strengthPotions(counts.strengthPotions);
        bot.resistancePotions(counts.resistancePotions);
        bot.fireResistancePotions(counts.fireResistancePotions);
        bot.speedPotions(counts.speedPotions);
        bot.regenerationPotions(counts.regenerationPotions);
        bot.arrows(counts.arrows);
        bot.enderPearls(counts.enderPearls);
        bot.snowballs(counts.snowballs);
        bot.eggs(counts.eggs);
        bot.shieldAvailable(counts.shields > 0);
        bot.bowAvailable(counts.bows > 0);
        bot.crossbowAvailable(counts.crossbows > 0);
        bot.tridentAvailable(counts.tridents > 0);
        bot.fishingRodAvailable(counts.fishingRods > 0);
        if (offhand != null && offhand.getType() == Material.TOTEM_OF_UNDYING && counts.totems > 0) {
            bot.offhandMode(PracticeBot.OffhandMode.TOTEM);
        } else {
            bot.offhandMode(PracticeBot.OffhandMode.SHIELD);
        }
    }

    private void countSupply(SupplyCounts counts, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        int amount = Math.max(1, item.getAmount());
        if (item.getType() == Material.TOTEM_OF_UNDYING) counts.totems += amount;
        else if (item.getType() == Material.SHIELD) counts.shields += amount;
        else if (item.getType() == Material.BOW) counts.bows += amount;
        else if (item.getType() == Material.CROSSBOW) counts.crossbows += amount;
        else if (item.getType() == Material.TRIDENT) counts.tridents += amount;
        else if (item.getType() == Material.FISHING_ROD) counts.fishingRods += amount;
        else if (item.getType() == Material.ARROW || item.getType() == Material.SPECTRAL_ARROW
                || item.getType() == Material.TIPPED_ARROW) counts.arrows += amount;
        else if (item.getType() == Material.ENDER_PEARL) counts.enderPearls += amount;
        else if (item.getType() == Material.SNOWBALL) counts.snowballs += amount;
        else if (item.getType() == Material.EGG) counts.eggs += amount;
        else if (item.getType() == Material.GOLDEN_APPLE || item.getType() == Material.ENCHANTED_GOLDEN_APPLE) {
            counts.goldenApples += amount;
        } else if ((item.getType() == Material.POTION || item.getType() == Material.SPLASH_POTION
                || item.getType() == Material.LINGERING_POTION)
                && item.getItemMeta() instanceof PotionMeta meta) {
            boolean counted = false;
            if (meta.getBasePotionType() != null) {
                counted = countPotionName(counts, meta.getBasePotionType().name(), amount);
            }
            if (!counted) {
                for (PotionEffect effect : meta.getCustomEffects()) {
                    if (countPotionEffect(counts, effect.getType(), amount)) break;
                }
            }
        }
    }

    private boolean countPotionName(SupplyCounts counts, String name, int amount) {
        if (name == null) return false;
        if (name.contains("STRENGTH")) counts.strengthPotions += amount;
        else if (name.contains("FIRE_RESISTANCE")) counts.fireResistancePotions += amount;
        else if (name.contains("SWIFTNESS") || name.contains("SPEED")) counts.speedPotions += amount;
        else if (name.contains("REGENERATION")) counts.regenerationPotions += amount;
        else if (name.contains("TURTLE") || name.contains("RESISTANCE")) counts.resistancePotions += amount;
        else return false;
        return true;
    }

    private boolean countPotionEffect(SupplyCounts counts, PotionEffectType type, int amount) {
        if (type == null) return false;
        if (type.equals(PotionEffectType.STRENGTH)) counts.strengthPotions += amount;
        else if (type.equals(PotionEffectType.FIRE_RESISTANCE)) counts.fireResistancePotions += amount;
        else if (type.equals(PotionEffectType.SPEED)) counts.speedPotions += amount;
        else if (type.equals(PotionEffectType.REGENERATION)) counts.regenerationPotions += amount;
        else if (type.equals(PotionEffectType.RESISTANCE)) counts.resistancePotions += amount;
        else return false;
        return true;
    }

    private ItemStack bestWeapon(ItemStack[] contents) {
        if (contents == null) return null;
        ItemStack best = null;
        double bestScore = 0.0;
        for (ItemStack item : contents) {
            if (item == null || item.getType().isAir()) continue;
            if (PracticeCombatModel.isMeleeWeapon(item.getType())) {
                double score = PracticeCombatModel.weaponScore(item);
                if (best == null || score > bestScore) {
                    best = item;
                    bestScore = score;
                }
            }
        }
        return best;
    }

    private ItemStack preferredHeldItem(ItemStack[] contents, ItemStack weapon) {
        if (weapon != null && !weapon.getType().isAir()) return weapon;
        if (contents == null) return null;
        Material[] fallbackOrder = {
                Material.CROSSBOW,
                Material.BOW,
                Material.TRIDENT,
                Material.FISHING_ROD,
                Material.SNOWBALL,
                Material.EGG,
                Material.ENDER_PEARL
        };
        for (Material material : fallbackOrder) {
            for (ItemStack item : contents) {
                if (item != null && item.getType() == material) return item;
            }
        }
        return null;
    }

    private void tick() {
        for (PracticeBot bot : botsByVirtualId.values()) {
            Duel duel = plugin.getDuelManager().duelById(bot.duelId());
            LivingEntity entity = entity(bot);
            Player target = Bukkit.getPlayer(bot.targetId());
            if (duel == null || entity == null || target == null || !target.isOnline()) continue;
            maintainHiddenTab(bot, entity);
            if (entity.isDead()) {
                plugin.getDuelManager().onPlayerDown(bot.virtualId());
                continue;
            }
            if (duel.state() != DuelState.FIGHTING || !duel.alive().contains(bot.virtualId())) {
                animateIdle(entity);
                continue;
            }
            if (plugin.getConfig().getBoolean("practice.leash-to-arena", true)
                    && !duel.arena().contains(entity.getLocation())) {
                NmsPracticePlayerFactory.move(entity, duel.arena().spawnGroup2());
                continue;
            }
            drive(duel, bot, entity, target);
        }
    }

    private void maintainHiddenTab(PracticeBot bot, LivingEntity entity) {
        long now = System.currentTimeMillis();
        if (now < bot.nextTabHideAt()) return;
        NmsPracticePlayerFactory.hideFromTab(plugin, entity);
        bot.nextTabHideAt(now + 2500L);
    }

    private void drive(Duel duel, PracticeBot bot, LivingEntity entity, Player target) {
        long now = System.currentTimeMillis();
        keepGrounded(duel, bot, entity, now);
        face(entity, target.getLocation());
        double distance = entity.getLocation().distance(target.getLocation());

        if (now >= bot.nextDecisionAt()) {
            updateDecision(bot, entity, target, distance, now);
        }

        applyPassiveEffects(bot, entity, now);
        maybeHeal(bot, entity, now);
        maybeUsePotion(bot, entity, target, distance, now);
        maybeUseCombatUtility(duel, bot, entity, target, distance, now);
        maybeEquipTotem(bot, entity, target, distance, now);
        moveLikePlayer(duel, bot, entity, target, distance);
        maybePrepareCriticalJump(duel, bot, entity, target, distance, now);
        animateCombat(bot, entity, now);

        if (distance <= effectiveReach(bot)
                && now >= bot.nextAttackAt()
                && now >= bot.usingItemUntil()
                && now >= bot.blockingUntil()
                && canSee(entity, target)) {
            attack(bot, entity, target, now);
        }
    }

    private void startBlocking(PracticeBot bot, long now, long durationMillis) {
        long duration = Math.max(180L, durationMillis);
        bot.blockingUntil(now + duration);
        bot.nextBlockAt(now + duration + blockCooldown(bot));
    }

    private long blockDuration(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 420L;
            case NORMAL -> 520L;
            case HARD -> 620L;
        };
    }

    private long blockCooldown(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 1700L;
            case NORMAL -> 1250L;
            case HARD -> 850L;
        };
    }

    private void updateDecision(PracticeBot bot, LivingEntity entity, Player target, double distance, long now) {
        if (now >= bot.nextStrafeAt()) {
            bot.flipStrafeDirection();
            bot.nextStrafeAt(now + ThreadLocalRandom.current().nextLong(350L, 850L));
        }
        double maxHealth = maxHealth(entity);
        boolean low = entity.getHealth() <= maxHealth * 0.35;
        bot.retreating(low && distance < 5.0 && ThreadLocalRandom.current().nextDouble() < 0.58);
        if (!low && distance < 1.55) bot.retreating(true);
        if (distance > effectiveReach(bot) + 0.9) bot.retreating(false);

        if (target.getAttackCooldown() > 0.8f
                && distance < 3.3
                && bot.shieldAvailable()
                && bot.offhandMode() == PracticeBot.OffhandMode.SHIELD
                && now >= bot.nextBlockAt()
                && now >= bot.usingItemUntil()
                && ThreadLocalRandom.current().nextDouble() < bot.difficulty().blockChance()) {
            startBlocking(bot, now, ThreadLocalRandom.current().nextLong(240L, blockDuration(bot)));
        }
        bot.nextDecisionAt(now + bot.difficulty().reactionMillis()
                + ThreadLocalRandom.current().nextLong(60L, 150L));
    }

    private void maybeHeal(PracticeBot bot, LivingEntity entity, long now) {
        if (now < bot.nextHealAt()) return;
        double maxHealth = maxHealth(entity);
        double healthRatio = entity.getHealth() / maxHealth;
        if (healthRatio > 0.58) return;
        if (bot.goldenApples() > 0 && now >= bot.nextGapAt()
                && (healthRatio < 0.48 || bot.difficulty() == PracticeDifficulty.HARD && healthRatio < 0.68)) {
            if (eatGoldenApple(bot, entity, now)) return;
        }
        if (healthRatio > 0.34 || now < bot.nextPotionAt()) return;
        if (bot.consumeRegenerationPotion()) {
            usePotion(bot, entity, PotionUse.REGENERATION, now);
            return;
        }
        bot.nextHealAt(now + 2400L);
    }

    private boolean eatGoldenApple(PracticeBot bot, LivingEntity entity, long now) {
        if (!bot.consumeGoldenApple()) return false;
        long useMillis = switch (bot.difficulty()) {
            case EASY -> 1900L;
            case NORMAL -> 1650L;
            case HARD -> 1400L;
        };
        long useTicks = Math.max(1L, useMillis / 50L);
        bot.usingItemUntil(now + useMillis);
        bot.retreating(true);
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_GENERIC_EAT, 0.75f, 0.95f);
        showUseItem(bot, entity, new ItemStack(Material.GOLDEN_APPLE), useTicks);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            LivingEntity current = entity(bot);
            if (current == null || !current.isValid() || current.isDead()) return;
            double maxHealth = maxHealth(current);
            current.setHealth(Math.min(maxHealth, current.getHealth() + 6.0));
            current.setAbsorptionAmount(Math.min(8.0, current.getAbsorptionAmount() + 4.0));
            bot.regenerationUntil(System.currentTimeMillis() + 4500L);
            current.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 90, 1, true, true, true));
            current.getWorld().playSound(current.getLocation(), Sound.ENTITY_PLAYER_BURP, 0.55f, 1.25f);
            current.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, current.getLocation().add(0, 1.5, 0),
                    12, 0.25, 0.4, 0.25, 0.03);
        }, Math.max(1L, useTicks - 2L));
        bot.nextGapAt(now + switch (bot.difficulty()) {
            case EASY -> 15000L;
            case NORMAL -> 9500L;
            case HARD -> 6200L;
        });
        bot.nextHealAt(now + useMillis + 900L);
        return true;
    }

    private void applyPassiveEffects(PracticeBot bot, LivingEntity entity, long now) {
        if (now < bot.regenerationUntil() && now >= bot.nextHealAt()) {
            entity.setHealth(Math.min(maxHealth(entity), entity.getHealth() + 1.0));
            bot.nextHealAt(now + 1000L);
        }
        if (now < bot.fireResistanceUntil() && entity.getFireTicks() > 0) {
            entity.setFireTicks(0);
        }
    }

    private void maybeUsePotion(PracticeBot bot, LivingEntity entity, Player target, double distance, long now) {
        if (now < bot.nextPotionAt() || now < bot.usingItemUntil()) return;
        double healthRatio = entity.getHealth() / maxHealth(entity);
        if (healthRatio < 0.55 && now > bot.resistanceUntil() && bot.consumeResistancePotion()) {
            usePotion(bot, entity, PotionUse.RESISTANCE, now);
            return;
        }
        if (healthRatio < 0.62 && now > bot.regenerationUntil() && bot.consumeRegenerationPotion()) {
            usePotion(bot, entity, PotionUse.REGENERATION, now);
            return;
        }
        if ((entity.getFireTicks() > 0 || hasFireWeapon(target))
                && now > bot.fireResistanceUntil()
                && bot.consumeFireResistancePotion()) {
            usePotion(bot, entity, PotionUse.FIRE_RESISTANCE, now);
            return;
        }
        if (distance < 7.0 && now > bot.strengthUntil() && bot.consumeStrengthPotion()) {
            usePotion(bot, entity, PotionUse.STRENGTH, now);
            return;
        }
        if (distance > 4.5 && now > bot.speedUntil() && bot.consumeSpeedPotion()) {
            usePotion(bot, entity, PotionUse.SPEED, now);
        }
    }

    private void maybeUseCombatUtility(Duel duel, PracticeBot bot, LivingEntity entity,
                                       Player target, double distance, long now) {
        if (now < bot.nextUtilityAt() || now < bot.usingItemUntil() || !canSee(entity, target)) return;

        double healthRatio = entity.getHealth() / maxHealth(entity);
        boolean hasMeleeWeapon = PracticeCombatModel.isMeleeWeapon(bot.weapon().getType());
        boolean tacticalRanged = !hasMeleeWeapon
                || distance > 12.5
                || bot.retreating() && healthRatio < 0.55
                || ThreadLocalRandom.current().nextDouble() < rangedMixChance(bot);
        if (distance > 8.0 && distance < 18.0 && bot.hasRangedPressure()
                && tacticalRanged && now >= bot.nextRangedAt()) {
            if (shootRanged(bot, entity, target, distance, now)) return;
        }
        if (distance > 7.5 && distance < 22.0 && healthRatio > 0.45
                && now >= bot.nextPearlAt() && bot.enderPearls() > 0) {
            if (pearlToward(duel, bot, entity, target, now)) return;
        }
        if (distance > effectiveReach(bot) + 0.7 && distance < 7.0
                && bot.hasComboUtility() && ThreadLocalRandom.current().nextDouble() < utilityChance(bot)) {
            if (throwComboUtility(bot, entity, target, distance, now)) return;
        }
        bot.nextUtilityAt(now + 350L);
    }

    private boolean shootRanged(PracticeBot bot, LivingEntity entity, Player target, double distance, long now) {
        Class<? extends Projectile> projectileClass;
        ItemStack visual;
        double damage;
        float pitch;
        long useMillis;
        if (bot.tridentAvailable() && distance < 13.0) {
            projectileClass = org.bukkit.entity.Trident.class;
            visual = new ItemStack(Material.TRIDENT);
            damage = 7.0 + PracticeCombatModel.enchantmentLevel(bot.weapon(), "impaling");
            pitch = 0.85f;
            useMillis = 650L;
        } else if ((bot.bowAvailable() || bot.crossbowAvailable()) && bot.consumeArrow()) {
            projectileClass = Arrow.class;
            visual = new ItemStack(bot.crossbowAvailable() ? Material.CROSSBOW : Material.BOW);
            damage = bot.crossbowAvailable() ? 7.0 : 6.0;
            pitch = bot.crossbowAvailable() ? 0.9f : 1.15f;
            useMillis = bot.crossbowAvailable() ? 900L : 720L;
        } else {
            return false;
        }

        Vector direction = aimVector(entity, target, distance, 0.035);
        Projectile projectile = entity.launchProjectile(projectileClass, direction.multiply(2.6));
        plannedAttacks.put(projectile.getUniqueId(), new PlannedAttack(damage, false));
        Bukkit.getScheduler().runTaskLater(plugin, () -> plannedAttacks.remove(projectile.getUniqueId()), 80L);
        bot.usingItemUntil(now + useMillis);
        bot.nextRangedAt(now + switch (bot.difficulty()) {
            case EASY -> 4200L;
            case NORMAL -> 2600L;
            case HARD -> 1500L;
        });
        bot.nextUtilityAt(now + 750L);
        showUseItem(bot, entity, visual, Math.max(4L, useMillis / 50L));
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.8f, pitch);
        return true;
    }

    private boolean throwComboUtility(PracticeBot bot, LivingEntity entity, Player target, double distance, long now) {
        Class<? extends Projectile> projectileClass;
        ItemStack visual;
        if (bot.fishingRodAvailable()) {
            projectileClass = Snowball.class;
            visual = new ItemStack(Material.FISHING_ROD);
        } else if (bot.consumeSnowball()) {
            projectileClass = Snowball.class;
            visual = new ItemStack(Material.SNOWBALL);
        } else if (bot.consumeEgg()) {
            projectileClass = Egg.class;
            visual = new ItemStack(Material.EGG);
        } else {
            return false;
        }

        Projectile projectile = entity.launchProjectile(projectileClass, aimVector(entity, target, distance, 0.02).multiply(2.2));
        plannedAttacks.put(projectile.getUniqueId(), new PlannedAttack(0.6, false));
        Bukkit.getScheduler().runTaskLater(plugin, () -> plannedAttacks.remove(projectile.getUniqueId()), 50L);
        bot.nextUtilityAt(now + switch (bot.difficulty()) {
            case EASY -> 3600L;
            case NORMAL -> 2100L;
            case HARD -> 1050L;
        });
        bot.comboUntil(now + 800L);
        showUseItem(bot, entity, visual, 6L);
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_SNOWBALL_THROW, 0.7f, 1.1f);
        return true;
    }

    private boolean pearlToward(Duel duel, PracticeBot bot, LivingEntity entity, Player target, long now) {
        Vector awayFromTarget = entity.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
        if (awayFromTarget.lengthSquared() < 0.01) awayFromTarget = new Vector(1, 0, 0);
        Location destination = target.getLocation().clone().add(awayFromTarget.normalize().multiply(2.8));
        destination = grounded(destination);
        if (destination == null || !duel.arena().contains(destination) || !isPassable(destination)) {
            bot.nextPearlAt(now + 2500L);
            return false;
        }
        if (!bot.consumeEnderPearl()) return false;
        entity.getWorld().spawnParticle(Particle.PORTAL, entity.getLocation().add(0, 1.0, 0),
                20, 0.35, 0.55, 0.35, 0.08);
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_ENDER_PEARL_THROW, 0.8f, 1.15f);
        showUseItem(bot, entity, new ItemStack(Material.ENDER_PEARL), 7L);
        destination.setYaw(entity.getLocation().getYaw());
        destination.setPitch(0f);
        Location finalDestination = destination.clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            LivingEntity current = entity(bot);
            if (current == null || !current.isValid() || current.isDead()) return;
            NmsPracticePlayerFactory.move(current, finalDestination);
            current.setHealth(Math.max(1.0, current.getHealth() - 3.0));
            current.getWorld().spawnParticle(Particle.PORTAL, current.getLocation().add(0, 1.0, 0),
                    28, 0.4, 0.6, 0.4, 0.1);
            current.getWorld().playSound(current.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.85f, 1.2f);
        }, 8L);
        bot.usingItemUntil(now + 600L);
        bot.nextPearlAt(now + switch (bot.difficulty()) {
            case EASY -> 18000L;
            case NORMAL -> 11000L;
            case HARD -> 7000L;
        });
        bot.nextUtilityAt(now + 900L);
        return true;
    }

    private Vector aimVector(LivingEntity entity, Player target, double distance, double lift) {
        Vector origin = entity.getEyeLocation().toVector();
        double verticalCompensation = Math.min(0.42, distance * lift);
        Vector aimAt = target.getEyeLocation().toVector().add(new Vector(0, verticalCompensation - 0.18, 0));
        Vector direction = aimAt.subtract(origin);
        double error = switch (practiceDifficulty(entity)) {
            case EASY -> 0.16;
            case NORMAL -> 0.07;
            case HARD -> 0.025;
        };
        direction.add(new Vector(randomError(error), randomError(error * 0.6), randomError(error)));
        return direction.lengthSquared() < 0.01 ? entity.getLocation().getDirection() : direction.normalize();
    }

    private double randomError(double error) {
        return ThreadLocalRandom.current().nextDouble(-error, error);
    }

    private PracticeDifficulty practiceDifficulty(LivingEntity entity) {
        UUID virtual = virtualByEntityId.get(entity.getUniqueId());
        PracticeBot bot = virtual == null ? null : botsByVirtualId.get(virtual);
        return bot == null ? PracticeDifficulty.NORMAL : bot.difficulty();
    }

    private void usePotion(PracticeBot bot, LivingEntity entity, PotionUse use, long now) {
        bot.usingItemUntil(now + 650L);
        bot.nextPotionAt(now + switch (bot.difficulty()) {
            case EASY -> 10000L;
            case NORMAL -> 6200L;
            case HARD -> 3600L;
        });
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_GENERIC_DRINK, 0.85f, 1.05f);
        showUseItem(bot, entity, new ItemStack(Material.POTION), 13L);
        switch (use) {
            case STRENGTH -> {
                bot.strengthUntil(now + 22000L);
                entity.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 440, 0, true, true, true));
                potionParticles(entity, Particle.CRIT, 14);
            }
            case RESISTANCE -> {
                bot.resistanceUntil(now + 18000L);
                entity.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 360, 0, true, true, true));
                potionParticles(entity, Particle.ENCHANT, 18);
            }
            case FIRE_RESISTANCE -> {
                bot.fireResistanceUntil(now + 36000L);
                entity.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 720, 0, true, true, true));
                entity.setFireTicks(0);
                potionParticles(entity, Particle.FLAME, 10);
            }
            case SPEED -> {
                bot.speedUntil(now + 18000L);
                entity.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 360, 0, true, true, true));
                potionParticles(entity, Particle.CLOUD, 14);
            }
            case REGENERATION -> {
                bot.regenerationUntil(now + 7000L);
                entity.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 140, 1, true, true, true));
                potionParticles(entity, Particle.HEART, 4);
            }
        }
    }

    private void maybeEquipTotem(PracticeBot bot, LivingEntity entity, Player target, double distance, long now) {
        if (now < bot.nextTotemEquipAt() || now < bot.usingItemUntil()) return;
        double healthRatio = entity.getHealth() / maxHealth(entity);
        boolean danger = healthRatio < 0.34
                || (distance < 3.2 && target.getAttackCooldown() > 0.85f && healthRatio < 0.55);
        if (danger && bot.totems() > 0 && bot.offhandMode() != PracticeBot.OffhandMode.TOTEM) {
            bot.offhandMode(PracticeBot.OffhandMode.TOTEM);
            bot.nextTotemEquipAt(now + 1200L);
            equipSmartOffhand(bot, entity);
            entity.getWorld().playSound(entity.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.7f, 1.3f);
            return;
        }
        boolean stable = bot.shieldAvailable() && (healthRatio > 0.62 || bot.totems() <= 0);
        if (stable && bot.offhandMode() != PracticeBot.OffhandMode.SHIELD) {
            bot.offhandMode(PracticeBot.OffhandMode.SHIELD);
            bot.nextTotemEquipAt(now + 950L);
            equipSmartOffhand(bot, entity);
            entity.getWorld().playSound(entity.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.6f, 1.2f);
        }
    }

    private void moveLikePlayer(Duel duel, PracticeBot bot, LivingEntity entity, Player target, double distance) {
        long now = System.currentTimeMillis();
        if (now < bot.knockbackUntil()) {
            setSprinting(entity, false);
            animateIdle(entity);
            return;
        }
        Vector toTarget = target.getLocation().toVector().subtract(entity.getLocation().toVector());
        toTarget.setY(0);
        if (toTarget.lengthSquared() < 0.01) return;
        Vector forward = toTarget.clone().normalize();
        Vector strafe = new Vector(-forward.getZ(), 0, forward.getX())
                .multiply(bot.strafeDirection() * 0.48 * bot.difficulty().strafeStrength());

        Vector desired = new Vector();
        if (distance > effectiveReach(bot) * 0.85) desired.add(forward);
        if (bot.retreating()) desired.subtract(forward.multiply(1.15));
        if (distance < 6.0) desired.add(strafe);
        if (desired.lengthSquared() < 0.01) {
            animateIdle(entity);
            return;
        }

        double speed = switch (bot.difficulty()) {
            case EASY -> 0.26;
            case NORMAL -> 0.36;
            case HARD -> 0.43;
        };
        double healthRatio = entity.getHealth() / maxHealth(entity);
        boolean sprintChase = !bot.retreating()
                && distance > Math.max(5.8, effectiveReach(bot) + 2.6)
                && now >= bot.blockingUntil()
                && now >= bot.usingItemUntil();
        boolean sprintEscape = bot.retreating()
                && distance < 6.5
                && (now < bot.usingItemUntil() || healthRatio < 0.38)
                && now >= bot.blockingUntil();
        boolean sprinting = sprintChase || sprintEscape;
        setSprinting(entity, sprinting);
        if (sprinting) speed *= 1.42;
        maybePrepareChaseJump(bot, entity, target, distance, now, sprinting);
        if (now < bot.speedUntil()) speed += 0.10;
        if (now < bot.blockingUntil()) speed *= 0.45;
        if (now < bot.usingItemUntil()) speed *= sprintEscape ? 0.55 : 0.28;
        if (now < bot.comboUntil()) speed += 0.07;
        Location current = entity.getLocation();
        Location next = current.clone().add(desired.normalize().multiply(speed));
        Location ground = grounded(next);
        if (ground != null) maybePrepareTerrainJump(bot, current, ground, now);
        if (ground != null && now < bot.jumpUntil()) next = applyJumpArc(bot, ground, now);
        else next = ground;
        if (next == null) {
            bot.flipStrafeDirection();
            setSprinting(entity, false);
            animateIdle(entity);
            return;
        }
        next.setYaw(entity.getLocation().getYaw());
        next.setPitch(0f);
        if (duel.arena().contains(next) && canMoveTo(current, next, now < bot.jumpUntil())) {
            NmsPracticePlayerFactory.move(entity, next);
            animateWalk(entity);
        } else {
            bot.flipStrafeDirection();
            animateIdle(entity);
        }
    }

    private void maybePrepareChaseJump(PracticeBot bot, LivingEntity entity, Player target,
                                       double distance, long now, boolean sprinting) {
        if (!sprinting || bot.retreating() || now < bot.nextChaseJumpAt()) return;
        if (now < bot.usingItemUntil() || now < bot.blockingUntil() || now < bot.jumpUntil()) return;
        if (distance < 5.2 || !canSee(entity, target)) return;
        double chance = switch (bot.difficulty()) {
            case EASY -> 0.25;
            case NORMAL -> 0.46;
            case HARD -> 0.68;
        };
        long cooldown = switch (bot.difficulty()) {
            case EASY -> 2400L;
            case NORMAL -> 1550L;
            case HARD -> 950L;
        };
        bot.nextChaseJumpAt(now + cooldown + ThreadLocalRandom.current().nextLong(0L, 450L));
        if (ThreadLocalRandom.current().nextDouble() > chance) return;
        startJump(bot, now, jumpDuration(bot));
    }

    private Location applyJumpArc(PracticeBot bot, Location grounded, long now) {
        long duration = Math.max(1L, bot.jumpUntil() - bot.jumpStartedAt());
        double progress = Math.min(1.0, Math.max(0.0, (now - bot.jumpStartedAt()) / (double) duration));
        double height = Math.sin(progress * Math.PI) * 0.72;
        Location jumped = grounded.clone().add(0, height, 0);
        if (!jumped.getBlock().isPassable() || !jumped.clone().add(0, 1, 0).getBlock().isPassable()) return grounded;
        return jumped;
    }

    private void maybePrepareTerrainJump(PracticeBot bot, Location current, Location ground, long now) {
        if (now < bot.jumpUntil() || now - bot.lastJumpAt() < 180L) return;
        double climb = ground.getY() - current.getY();
        if (climb < 0.35 || climb > 1.25) return;
        startJump(bot, now, jumpDuration(bot));
        bot.lastJumpAt(now);
    }

    private void startJump(PracticeBot bot, long now, long durationMillis) {
        bot.jumpStartedAt(now);
        bot.jumpUntil(now + durationMillis);
    }

    private boolean canMoveTo(Location from, Location to) {
        return canMoveTo(from, to, false);
    }

    private boolean canMoveTo(Location from, Location to, boolean allowStepOrJump) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() == null) return false;
        if (!from.getWorld().equals(to.getWorld())) return false;
        Vector delta = to.toVector().subtract(from.toVector());
        double distance = delta.length();
        int steps = Math.max(1, (int) Math.ceil(distance / 0.22));
        for (int i = 1; i <= steps; i++) {
            Location sample = from.clone().add(delta.clone().multiply(i / (double) steps));
            Location groundedSample = grounded(sample);
            if (groundedSample == null) return false;
            if (!isStandable(groundedSample)) return false;
            double verticalChange = groundedSample.getY() - from.getY();
            if (verticalChange > 1.25 || verticalChange < -3.25) return false;
            if (!allowStepOrJump
                    && verticalChange > 0.65
                    && (!sample.getBlock().isPassable() || !sample.clone().add(0, 1, 0).getBlock().isPassable())) {
                return false;
            }
        }
        return true;
    }

    private boolean isPassable(Location location) {
        if (location.getWorld() == null) return false;
        return isStandable(location);
    }

    private void keepGrounded(Duel duel, PracticeBot bot, LivingEntity entity, long now) {
        if (now < bot.jumpUntil()) return;
        Location current = entity.getLocation();
        Location grounded = grounded(current);
        if (grounded == null || !duel.arena().contains(grounded)) return;
        if (Math.abs(grounded.getY() - current.getY()) < 0.04) return;
        grounded.setYaw(current.getYaw());
        grounded.setPitch(0f);
        NmsPracticePlayerFactory.move(entity, grounded);
    }

    private Location grounded(Location base) {
        if (base == null || base.getWorld() == null) return null;
        double startY = Math.floor(base.getY());
        for (int offset = 1; offset >= -5; offset--) {
            Location candidate = base.clone();
            candidate.setY(startY + offset);
            if (isStandable(candidate)) return candidate;
        }
        return null;
    }

    private boolean isStandable(Location location) {
        if (location == null || location.getWorld() == null) return false;
        return location.getBlock().isPassable()
                && location.clone().add(0, 1, 0).getBlock().isPassable()
                && !location.clone().subtract(0, 1, 0).getBlock().isPassable();
    }

    private void maybePrepareCriticalJump(Duel duel, PracticeBot bot, LivingEntity entity,
                                          Player target, double distance, long now) {
        if (now < bot.usingItemUntil() || now < bot.blockingUntil()) return;
        if (now < bot.jumpUntil()) return;
        if (now - bot.lastJumpAt() < jumpSpacing(bot)) return;
        if (distance > effectiveReach(bot) + 0.25 || !canSee(entity, target)) return;
        if (ThreadLocalRandom.current().nextDouble() > bot.difficulty().criticalChance()) return;

        Location base = grounded(entity.getLocation());
        if (base == null || !duel.arena().contains(base)) return;
        Location jump = base.clone().add(0, 0.42, 0);
        jump.setYaw(entity.getLocation().getYaw());
        jump.setPitch(0f);
        if (!jump.getBlock().isPassable() || !jump.clone().add(0, 1, 0).getBlock().isPassable()) return;

        bot.lastJumpAt(now);
        startJump(bot, now, jumpDuration(bot));
        setSprinting(entity, false);
        entity.setFallDistance(0.18f);
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.25f, 1.8f);
    }

    private void attack(PracticeBot bot, LivingEntity entity, Player target, long now) {
        if (now < bot.usingItemUntil()) return;
        ItemStack weapon = bot.weapon();
        boolean readyCritical = now < bot.jumpUntil() && now - bot.lastJumpAt() > 110L;
        boolean critical = readyCritical && ThreadLocalRandom.current().nextDouble() < criticalCommitChance(bot);
        boolean sprintHit = isSprinting(entity) && !critical;
        boolean combo = ThreadLocalRandom.current().nextDouble() < bot.difficulty().comboChance();
        double damage = PracticeCombatModel.weaponDamage(weapon) * cooldownDamageMultiplier(bot, now);
        damage += PracticeCombatModel.enchantmentBonus(weapon);
        if (critical) damage *= 1.5;
        if (now < bot.strengthUntil()) damage += 3.0;
        if (ThreadLocalRandom.current().nextDouble() < missChance(bot)) {
            animateSwing(entity);
            bot.nextAttackAt(now + Math.max(260L, Math.round(PracticeCombatModel.weaponCooldownMillis(weapon) * 0.42)));
            return;
        }
        entity.swingMainHand();
        animateSwing(entity);
        plannedAttacks.put(entity.getUniqueId(), new PlannedAttack(damage, critical));
        try {
            target.damage(damage, entity);
        } finally {
            plannedAttacks.remove(entity.getUniqueId());
        }
        if (sprintHit || combo) applyKnockback(entity, target, sprintHit ? 0.20 : 0.12);
        if (PracticeCombatModel.hasFireAspect(weapon)) target.setFireTicks(Math.max(target.getFireTicks(), 80));
        long cooldown = PracticeCombatModel.weaponCooldownMillis(weapon);
        if (combo) {
            bot.comboUntil(now + 900L);
            cooldown = Math.round(cooldown * 0.72);
        }
        long humanDelay = bot.difficulty().reactionMillis() / 3L + ThreadLocalRandom.current().nextLong(0L, 95L);
        bot.nextAttackAt(now + Math.max(260L, cooldown) + humanDelay);
        if (critical) bot.jumpUntil(now);
    }

    private double effectiveReach(PracticeBot bot) {
        return PracticeCombatModel.effectiveReach(bot.difficulty(), bot.weapon().getType());
    }

    private long jumpSpacing(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 1500L;
            case NORMAL -> 850L;
            case HARD -> 560L;
        };
    }

    private long jumpDuration(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 430L;
            case NORMAL -> 390L;
            case HARD -> 350L;
        };
    }

    private double criticalCommitChance(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 0.55;
            case NORMAL -> 0.78;
            case HARD -> 0.92;
        };
    }

    private double missChance(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 0.16;
            case NORMAL -> 0.055;
            case HARD -> 0.018;
        };
    }

    private double utilityChance(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 0.28;
            case NORMAL -> 0.52;
            case HARD -> 0.78;
        };
    }

    private double rangedMixChance(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 0.05;
            case NORMAL -> 0.10;
            case HARD -> 0.16;
        };
    }

    private double cooldownDamageMultiplier(PracticeBot bot, long now) {
        long cooldown = PracticeCombatModel.weaponCooldownMillis(bot.weapon());
        long elapsed = Math.max(0L, now - (bot.nextAttackAt() - cooldown));
        return PracticeCombatModel.cooldownDamageMultiplier(cooldown, elapsed);
    }

    private boolean isSprinting(LivingEntity entity) {
        return entity instanceof Player player && player.isSprinting();
    }

    private void applyKnockback(LivingEntity entity, Player target, double strength) {
        Vector direction = target.getLocation().toVector().subtract(entity.getLocation().toVector());
        direction.setY(0);
        if (direction.lengthSquared() < 0.01) return;
        Vector current = target.getVelocity();
        Vector horizontal = current.clone().setY(0);
        if (horizontal.lengthSquared() > 0.18) return;
        Vector nudge = direction.normalize().multiply(strength);
        target.setVelocity(new Vector(nudge.getX(), Math.max(current.getY(), 0.12), nudge.getZ()));
    }

    public double adjustIncomingDamage(UUID virtualId, Player attacker, double damage) {
        PracticeBot bot = botsByVirtualId.get(virtualId);
        LivingEntity entity = bot == null ? null : entity(bot);
        if (bot == null || entity == null) return damage;
        long now = System.currentTimeMillis();
        if (entity.getFireTicks() > 0 && now < bot.fireResistanceUntil()) entity.setFireTicks(0);
        if (now < bot.resistanceUntil()) damage *= 0.72;
        if (!bot.shieldAvailable() || bot.offhandMode() != PracticeBot.OffhandMode.SHIELD) return damage;
        boolean activeBlock = now < bot.blockingUntil();
        boolean reactiveBlock = attacker.getAttackCooldown() > 0.8f
                && entity.getLocation().distance(attacker.getLocation()) < 3.4
                && now >= bot.nextBlockAt()
                && now >= bot.usingItemUntil()
                && ThreadLocalRandom.current().nextDouble() < bot.difficulty().blockChance();
        if (!activeBlock && !reactiveBlock) return damage;

        if (reactiveBlock) startBlocking(bot, now, blockDuration(bot));
        animateBlock(entity);
        entity.getWorld().playSound(entity.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.9f, 1.0f);
        entity.getWorld().spawnParticle(Particle.CRIT, entity.getLocation().add(0, 1.3, 0),
                6, 0.2, 0.2, 0.2, 0.01);
        return Math.max(0.8, damage * shieldReduction(bot));
    }

    private double shieldReduction(PracticeBot bot) {
        return switch (bot.difficulty()) {
            case EASY -> 0.62;
            case NORMAL -> 0.50;
            case HARD -> 0.42;
        };
    }

    public boolean tryPopTotem(UUID virtualId, double incomingDamage) {
        PracticeBot bot = botsByVirtualId.get(virtualId);
        LivingEntity entity = bot == null ? null : entity(bot);
        if (bot == null || entity == null || bot.totems() <= 0) return false;
        if (incomingDamage < entity.getHealth() + entity.getAbsorptionAmount()) return false;
        if (!bot.consumeTotem()) return false;

        long now = System.currentTimeMillis();
        entity.setHealth(Math.min(maxHealth(entity), 8.0));
        entity.setAbsorptionAmount(8.0);
        entity.setMaximumNoDamageTicks(0);
        entity.setNoDamageTicks(0);
        entity.setFireTicks(0);
        bot.regenerationUntil(now + 9000L);
        bot.resistanceUntil(Math.max(bot.resistanceUntil(), now + 5000L));
        bot.usingItemUntil(now + 900L);
        bot.retreating(true);
        entity.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 180, 1, true, true, true));
        entity.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100, 1, true, true, true));
        entity.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 800, 0, true, true, true));
        entity.getWorld().playSound(entity.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
        entity.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, entity.getLocation().add(0, 1.1, 0),
                48, 0.45, 0.75, 0.45, 0.12);
        animateTotem(entity);

        bot.offhandMode(bot.totems() > 0 ? PracticeBot.OffhandMode.TOTEM : PracticeBot.OffhandMode.SHIELD);
        bot.nextTotemEquipAt(now + 850L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            LivingEntity current = entity(bot);
            if (current != null && current.isValid()) equipSmartOffhand(bot, current);
        }, 2L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            LivingEntity current = entity(bot);
            if (current == null || !current.isValid()) return;
            current.setMaximumNoDamageTicks(0);
            current.setNoDamageTicks(0);
        }, 3L);
        return true;
    }

    public double applyIncomingDamage(UUID virtualId, double damage) {
        PracticeBot bot = botsByVirtualId.get(virtualId);
        LivingEntity entity = bot == null ? null : entity(bot);
        if (bot == null || entity == null || damage <= 0.0) return 0.0;

        double remaining = damage;
        double absorbed = Math.min(entity.getAbsorptionAmount(), remaining);
        if (absorbed > 0.0) {
            entity.setAbsorptionAmount(Math.max(0.0, entity.getAbsorptionAmount() - absorbed));
            remaining -= absorbed;
        }
        if (remaining > 0.0) {
            entity.setHealth(Math.max(0.1, entity.getHealth() - remaining));
        }
        entity.setMaximumNoDamageTicks(0);
        entity.setNoDamageTicks(0);
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.65f, 1.05f);
        entity.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, entity.getLocation().add(0, 1.0, 0),
                Math.max(1, (int) Math.ceil(damage / 2.0)), 0.25, 0.35, 0.25, 0.02);
        return absorbed + remaining;
    }

    public void applyIncomingKnockback(UUID virtualId, Entity source, boolean sprintHit, int knockbackLevel) {
        PracticeBot bot = botsByVirtualId.get(virtualId);
        LivingEntity entity = bot == null ? null : entity(bot);
        if (bot == null || entity == null || source == null) return;
        Duel duel = plugin.getDuelManager().duelById(bot.duelId());
        if (duel == null) return;

        Vector direction = entity.getLocation().toVector().subtract(source.getLocation().toVector());
        direction.setY(0);
        if (direction.lengthSquared() < 0.01) direction = entity.getLocation().getDirection().multiply(-1);
        direction.setY(0);
        if (direction.lengthSquared() < 0.01) return;

        double strength = 0.38 + Math.max(0, knockbackLevel) * 0.28 + (sprintHit ? 0.24 : 0.0);
        if (System.currentTimeMillis() < bot.blockingUntil()) strength *= 0.55;
        Vector horizontal = direction.normalize().multiply(strength);
        entity.setVelocity(horizontal.clone().setY(0.26));
        bot.knockbackUntil(System.currentTimeMillis() + 340L);
        bot.retreating(true);
        bot.nextDecisionAt(System.currentTimeMillis() + 320L);

        for (int step = 1; step <= 4; step++) {
            final int currentStep = step;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                LivingEntity current = entity(bot);
                if (current == null || !current.isValid() || current.isDead()) return;
                Location previous = current.getLocation();
                Location next = previous.clone().add(horizontal.clone().multiply(0.45));
                Location grounded = grounded(next);
                if (grounded == null || !duel.arena().contains(grounded) || !canMoveTo(previous, grounded)) return;
                grounded.setYaw(current.getLocation().getYaw());
                grounded.setPitch(0f);
                NmsPracticePlayerFactory.move(current, grounded);
                if (currentStep == 4) current.setFallDistance(0f);
            }, step);
        }
    }

    private boolean canSee(LivingEntity entity, Player target) {
        return entity.hasLineOfSight(target) || entity.getLocation().distanceSquared(target.getLocation()) < 6.5;
    }

    private void face(LivingEntity entity, Location target) {
        Location loc = entity.getLocation();
        Vector direction = target.toVector().subtract(loc.toVector());
        direction.setY(0);
        if (direction.lengthSquared() > 0.001) loc.setDirection(direction);
        loc.setPitch(0f);
        NmsPracticePlayerFactory.move(entity, loc);
    }

    public Optional<UUID> virtualId(Entity entity) {
        if (entity == null) return Optional.empty();
        return Optional.ofNullable(virtualByEntityId.get(entity.getUniqueId()));
    }

    public boolean isPracticeBotId(UUID uuid) {
        return uuid != null && botsByVirtualId.containsKey(uuid);
    }

    public boolean isPracticeBotEntity(Entity entity) {
        return entity != null && virtualByEntityId.containsKey(entity.getUniqueId());
    }

    public Optional<PlannedAttack> plannedAttack(Entity entity) {
        if (entity == null) return Optional.empty();
        return Optional.ofNullable(plannedAttacks.get(entity.getUniqueId()));
    }

    public LivingEntity botEntity(UUID virtualId) {
        PracticeBot bot = botsByVirtualId.get(virtualId);
        return bot == null ? null : entity(bot);
    }

    public void removeForDuel(Duel duel) {
        botsByVirtualId.values().removeIf(bot -> {
            if (!bot.duelId().equals(duel.id())) return false;
            removeBotEntity(bot, false);
            return true;
        });
    }

    public void defeatBot(UUID virtualId) {
        PracticeBot bot = botsByVirtualId.remove(virtualId);
        if (bot == null) return;
        removeBotEntity(bot, true);
        plugin.getDuelManager().onPlayerDown(virtualId);
    }

    public void playCritical(LivingEntity entity) {
        entity.getWorld().spawnParticle(Particle.CRIT, entity.getLocation().add(0, 1.0, 0),
                12, 0.35, 0.35, 0.35, 0.02);
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.8f, 1.1f);
    }

    @EventHandler
    public void onBotDeath(EntityDeathEvent event) {
        UUID virtual = virtualByEntityId.remove(event.getEntity().getUniqueId());
        if (virtual == null) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
        botsByVirtualId.remove(virtual);
        NmsPracticePlayerFactory.hideFromTab(plugin, event.getEntity());
        plugin.getDuelManager().onPlayerDown(virtual);
    }

    private void removeBotEntity(PracticeBot bot, boolean particles) {
        LivingEntity entity = entity(bot);
        if (entity != null) {
            virtualByEntityId.remove(entity.getUniqueId());
            NmsPracticePlayerFactory.hideFromTab(plugin, entity);
            if (particles) {
                entity.getWorld().spawnParticle(Particle.CLOUD, entity.getLocation().add(0, 1.0, 0),
                        16, 0.25, 0.35, 0.25, 0.02);
            }
            if (entity.isValid()) NmsPracticePlayerFactory.remove(entity);
        }
    }

    private LivingEntity entity(PracticeBot bot) {
        if (bot.entityId() == null) return null;
        Entity entity = Bukkit.getEntity(bot.entityId());
        return entity instanceof LivingEntity living ? living : null;
    }

    private double maxHealth(LivingEntity entity) {
        var attribute = entity.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 20.0 : attribute.getValue();
    }

    private boolean hasFireWeapon(Player target) {
        ItemStack item = target.getInventory().getItemInMainHand();
        return item != null && item.containsEnchantment(Enchantment.FIRE_ASPECT);
    }

    private void setSprinting(LivingEntity entity, boolean sprinting) {
        if (entity instanceof Player player) player.setSprinting(sprinting);
    }

    private void equipSmartOffhand(PracticeBot bot, LivingEntity entity) {
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return;
        if (bot.offhandMode() == PracticeBot.OffhandMode.TOTEM && bot.totems() > 0) {
            equipment.setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
        } else if (bot.shieldAvailable()) {
            bot.offhandMode(PracticeBot.OffhandMode.SHIELD);
            equipment.setItemInOffHand(new ItemStack(Material.SHIELD));
        } else {
            bot.offhandMode(PracticeBot.OffhandMode.SHIELD);
            equipment.setItemInOffHand(new ItemStack(Material.AIR));
        }
        clearDropChancesIfSupported(entity, equipment);
    }

    private void clearDropChancesIfSupported(LivingEntity entity, EntityEquipment equipment) {
        if (!(entity instanceof Mob)) return;
        equipment.setItemInMainHandDropChance(0f);
        equipment.setItemInOffHandDropChance(0f);
        equipment.setHelmetDropChance(0f);
        equipment.setChestplateDropChance(0f);
        equipment.setLeggingsDropChance(0f);
        equipment.setBootsDropChance(0f);
    }

    private void showUseItem(PracticeBot bot, LivingEntity entity, ItemStack item, long ticks) {
        EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return;
        long token = bot.nextVisualUseToken();
        ItemStack restore = bot.heldItem();
        equipment.setItemInMainHand(item);
        animateUseItem(entity);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!entity.isValid()) return;
            if (!bot.isCurrentVisualUseToken(token)) return;
            EntityEquipment current = entity.getEquipment();
            if (current != null) current.setItemInMainHand(restore);
            animateIdle(entity);
        }, ticks);
    }

    private void potionParticles(LivingEntity entity, Particle particle, int count) {
        entity.getWorld().spawnParticle(particle, entity.getLocation().add(0, 1.2, 0),
                count, 0.35, 0.45, 0.35, 0.03);
    }

    private void animateCombat(PracticeBot bot, LivingEntity entity, long now) {
        if (now < bot.blockingUntil()) animateBlock(entity);
    }

    private void animateIdle(LivingEntity entity) {
        setSprinting(entity, false);
        // NMS player avatars use native player animations.
    }

    private void animateWalk(LivingEntity entity) {
        // Movement packets are emitted by the server entity tracker.
    }

    private void animateSwing(LivingEntity entity) {
        entity.swingMainHand();
    }

    private void animateBlock(LivingEntity entity) {
        // Shield item + block sound/particles communicate the state for fake players.
    }

    private void animateUseItem(LivingEntity entity) {
        entity.swingMainHand();
    }

    private void animateTotem(LivingEntity entity) {
        if (entity instanceof Player player) player.swingOffHand();
        else entity.swingMainHand();
    }

    public record PlannedAttack(double damage, boolean critical) {}

    private enum PotionUse {
        STRENGTH,
        RESISTANCE,
        FIRE_RESISTANCE,
        SPEED,
        REGENERATION
    }

    private static final class SupplyCounts {
        int totems;
        int goldenApples;
        int strengthPotions;
        int resistancePotions;
        int fireResistancePotions;
        int speedPotions;
        int regenerationPotions;
        int shields;
        int bows;
        int crossbows;
        int tridents;
        int fishingRods;
        int arrows;
        int enderPearls;
        int snowballs;
        int eggs;
    }
}
