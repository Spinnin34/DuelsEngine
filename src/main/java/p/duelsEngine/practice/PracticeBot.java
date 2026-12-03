package p.duelsEngine.practice;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

final class PracticeBot {
    private final UUID virtualId;
    private final UUID duelId;
    private final UUID targetId;
    private final PracticeDifficulty difficulty;
    private UUID entityId;
    private long nextAttackAt;
    private long nextStrafeAt;
    private long nextDecisionAt;
    private long nextHealAt;
    private long nextGapAt;
    private long nextPotionAt;
    private long nextUtilityAt;
    private long nextRangedAt;
    private long nextPearlAt;
    private long nextTotemEquipAt;
    private long nextTabHideAt;
    private long blockingUntil;
    private long nextBlockAt;
    private long comboUntil;
    private long usingItemUntil;
    private long jumpStartedAt;
    private long jumpUntil;
    private long knockbackUntil;
    private long lastJumpAt;
    private long nextChaseJumpAt;
    private long visualUseToken;
    private long strengthUntil;
    private long resistanceUntil;
    private long fireResistanceUntil;
    private long speedUntil;
    private long regenerationUntil;
    private int strafeDirection = 1;
    private boolean retreating;
    private int totems;
    private int goldenApples;
    private int strengthPotions;
    private int resistancePotions;
    private int fireResistancePotions;
    private int speedPotions;
    private int regenerationPotions;
    private int arrows;
    private int enderPearls;
    private int snowballs;
    private int eggs;
    private boolean shieldAvailable;
    private boolean bowAvailable;
    private boolean crossbowAvailable;
    private boolean tridentAvailable;
    private boolean fishingRodAvailable;
    private ItemStack weapon = new ItemStack(Material.AIR);
    private ItemStack heldItem = new ItemStack(Material.AIR);
    private OffhandMode offhandMode = OffhandMode.SHIELD;

    PracticeBot(UUID virtualId, UUID duelId, UUID targetId, PracticeDifficulty difficulty) {
        this.virtualId = virtualId;
        this.duelId = duelId;
        this.targetId = targetId;
        this.difficulty = difficulty;
    }

    UUID virtualId() { return virtualId; }
    UUID duelId() { return duelId; }
    UUID targetId() { return targetId; }
    PracticeDifficulty difficulty() { return difficulty; }
    UUID entityId() { return entityId; }
    void entityId(UUID entityId) { this.entityId = entityId; }
    long nextAttackAt() { return nextAttackAt; }
    void nextAttackAt(long nextAttackAt) { this.nextAttackAt = nextAttackAt; }
    long nextStrafeAt() { return nextStrafeAt; }
    void nextStrafeAt(long nextStrafeAt) { this.nextStrafeAt = nextStrafeAt; }
    long nextDecisionAt() { return nextDecisionAt; }
    void nextDecisionAt(long nextDecisionAt) { this.nextDecisionAt = nextDecisionAt; }
    long nextHealAt() { return nextHealAt; }
    void nextHealAt(long nextHealAt) { this.nextHealAt = nextHealAt; }
    long nextGapAt() { return nextGapAt; }
    void nextGapAt(long nextGapAt) { this.nextGapAt = nextGapAt; }
    long nextPotionAt() { return nextPotionAt; }
    void nextPotionAt(long nextPotionAt) { this.nextPotionAt = nextPotionAt; }
    long nextUtilityAt() { return nextUtilityAt; }
    void nextUtilityAt(long nextUtilityAt) { this.nextUtilityAt = nextUtilityAt; }
    long nextRangedAt() { return nextRangedAt; }
    void nextRangedAt(long nextRangedAt) { this.nextRangedAt = nextRangedAt; }
    long nextPearlAt() { return nextPearlAt; }
    void nextPearlAt(long nextPearlAt) { this.nextPearlAt = nextPearlAt; }
    long nextTotemEquipAt() { return nextTotemEquipAt; }
    void nextTotemEquipAt(long nextTotemEquipAt) { this.nextTotemEquipAt = nextTotemEquipAt; }
    long nextTabHideAt() { return nextTabHideAt; }
    void nextTabHideAt(long nextTabHideAt) { this.nextTabHideAt = nextTabHideAt; }
    long blockingUntil() { return blockingUntil; }
    void blockingUntil(long blockingUntil) { this.blockingUntil = blockingUntil; }
    long nextBlockAt() { return nextBlockAt; }
    void nextBlockAt(long nextBlockAt) { this.nextBlockAt = nextBlockAt; }
    long comboUntil() { return comboUntil; }
    void comboUntil(long comboUntil) { this.comboUntil = comboUntil; }
    long usingItemUntil() { return usingItemUntil; }
    void usingItemUntil(long usingItemUntil) { this.usingItemUntil = usingItemUntil; }
    long jumpStartedAt() { return jumpStartedAt; }
    void jumpStartedAt(long jumpStartedAt) { this.jumpStartedAt = jumpStartedAt; }
    long jumpUntil() { return jumpUntil; }
    void jumpUntil(long jumpUntil) { this.jumpUntil = jumpUntil; }
    long knockbackUntil() { return knockbackUntil; }
    void knockbackUntil(long knockbackUntil) { this.knockbackUntil = knockbackUntil; }
    long lastJumpAt() { return lastJumpAt; }
    void lastJumpAt(long lastJumpAt) { this.lastJumpAt = lastJumpAt; }
    long nextChaseJumpAt() { return nextChaseJumpAt; }
    void nextChaseJumpAt(long nextChaseJumpAt) { this.nextChaseJumpAt = nextChaseJumpAt; }
    long nextVisualUseToken() { return ++visualUseToken; }
    boolean isCurrentVisualUseToken(long token) { return visualUseToken == token; }
    long strengthUntil() { return strengthUntil; }
    void strengthUntil(long strengthUntil) { this.strengthUntil = strengthUntil; }
    long resistanceUntil() { return resistanceUntil; }
    void resistanceUntil(long resistanceUntil) { this.resistanceUntil = resistanceUntil; }
    long fireResistanceUntil() { return fireResistanceUntil; }
    void fireResistanceUntil(long fireResistanceUntil) { this.fireResistanceUntil = fireResistanceUntil; }
    long speedUntil() { return speedUntil; }
    void speedUntil(long speedUntil) { this.speedUntil = speedUntil; }
    long regenerationUntil() { return regenerationUntil; }
    void regenerationUntil(long regenerationUntil) { this.regenerationUntil = regenerationUntil; }
    int strafeDirection() { return strafeDirection; }
    void flipStrafeDirection() { this.strafeDirection *= -1; }
    boolean retreating() { return retreating; }
    void retreating(boolean retreating) { this.retreating = retreating; }
    int totems() { return totems; }
    boolean consumeTotem() { if (totems <= 0) return false; totems--; return true; }
    int goldenApples() { return goldenApples; }
    boolean consumeGoldenApple() { if (goldenApples <= 0) return false; goldenApples--; return true; }
    boolean consumeStrengthPotion() { if (strengthPotions <= 0) return false; strengthPotions--; return true; }
    boolean consumeResistancePotion() { if (resistancePotions <= 0) return false; resistancePotions--; return true; }
    boolean consumeFireResistancePotion() { if (fireResistancePotions <= 0) return false; fireResistancePotions--; return true; }
    boolean consumeSpeedPotion() { if (speedPotions <= 0) return false; speedPotions--; return true; }
    boolean consumeRegenerationPotion() { if (regenerationPotions <= 0) return false; regenerationPotions--; return true; }
    boolean consumeArrow() { if (arrows <= 0) return false; arrows--; return true; }
    boolean consumeEnderPearl() { if (enderPearls <= 0) return false; enderPearls--; return true; }
    int enderPearls() { return enderPearls; }
    boolean consumeSnowball() { if (snowballs <= 0) return false; snowballs--; return true; }
    boolean consumeEgg() { if (eggs <= 0) return false; eggs--; return true; }
    boolean shieldAvailable() { return shieldAvailable; }
    void shieldAvailable(boolean shieldAvailable) { this.shieldAvailable = shieldAvailable; }
    boolean bowAvailable() { return bowAvailable; }
    void bowAvailable(boolean bowAvailable) { this.bowAvailable = bowAvailable; }
    boolean crossbowAvailable() { return crossbowAvailable; }
    void crossbowAvailable(boolean crossbowAvailable) { this.crossbowAvailable = crossbowAvailable; }
    boolean tridentAvailable() { return tridentAvailable; }
    void tridentAvailable(boolean tridentAvailable) { this.tridentAvailable = tridentAvailable; }
    boolean fishingRodAvailable() { return fishingRodAvailable; }
    void fishingRodAvailable(boolean fishingRodAvailable) { this.fishingRodAvailable = fishingRodAvailable; }
    boolean hasRangedPressure() { return (bowAvailable || crossbowAvailable) && arrows > 0 || tridentAvailable; }
    boolean hasComboUtility() { return fishingRodAvailable || snowballs > 0 || eggs > 0; }
    ItemStack weapon() { return weapon == null ? new ItemStack(Material.AIR) : weapon.clone(); }
    void weapon(ItemStack weapon) {
        this.weapon = weapon == null ? new ItemStack(Material.AIR) : weapon.clone();
    }
    ItemStack heldItem() { return heldItem == null ? new ItemStack(Material.AIR) : heldItem.clone(); }
    void heldItem(ItemStack heldItem) {
        this.heldItem = heldItem == null ? new ItemStack(Material.AIR) : heldItem.clone();
    }
    OffhandMode offhandMode() { return offhandMode; }
    void offhandMode(OffhandMode offhandMode) { this.offhandMode = offhandMode; }
    void totems(int totems) { this.totems = Math.max(0, totems); }
    void goldenApples(int goldenApples) { this.goldenApples = Math.max(0, goldenApples); }
    void strengthPotions(int strengthPotions) { this.strengthPotions = Math.max(0, strengthPotions); }
    void resistancePotions(int resistancePotions) { this.resistancePotions = Math.max(0, resistancePotions); }
    void fireResistancePotions(int fireResistancePotions) { this.fireResistancePotions = Math.max(0, fireResistancePotions); }
    void speedPotions(int speedPotions) { this.speedPotions = Math.max(0, speedPotions); }
    void regenerationPotions(int regenerationPotions) { this.regenerationPotions = Math.max(0, regenerationPotions); }
    void arrows(int arrows) { this.arrows = Math.max(0, arrows); }
    void enderPearls(int enderPearls) { this.enderPearls = Math.max(0, enderPearls); }
    void snowballs(int snowballs) { this.snowballs = Math.max(0, snowballs); }
    void eggs(int eggs) { this.eggs = Math.max(0, eggs); }

    enum OffhandMode {
        SHIELD,
        TOTEM
    }
}
