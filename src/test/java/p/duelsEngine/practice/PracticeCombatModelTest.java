package p.duelsEngine.practice;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PracticeCombatModelTest {

    @Test
    void identifiesCombatWeaponsWithoutTreatingBlocksAsWeapons() {
        assertTrue(PracticeCombatModel.isMeleeWeapon(Material.DIAMOND_SWORD));
        assertTrue(PracticeCombatModel.isMeleeWeapon(Material.NETHERITE_AXE));
        assertTrue(PracticeCombatModel.isMeleeWeapon(Material.MACE));
        assertTrue(PracticeCombatModel.isMeleeWeapon(Material.TRIDENT));

        assertFalse(PracticeCombatModel.isMeleeWeapon(Material.OBSIDIAN));
        assertFalse(PracticeCombatModel.isMeleeWeapon(Material.GOLDEN_APPLE));
    }

    @Test
    void usesJavaCombatWeaponDamageValues() {
        assertEquals(7.0, PracticeCombatModel.weaponDamage(Material.DIAMOND_SWORD), 0.001);
        assertEquals(8.0, PracticeCombatModel.weaponDamage(Material.NETHERITE_SWORD), 0.001);
        assertEquals(9.0, PracticeCombatModel.weaponDamage(Material.IRON_AXE), 0.001);
        assertEquals(10.0, PracticeCombatModel.weaponDamage(Material.NETHERITE_AXE), 0.001);
        assertEquals(9.0, PracticeCombatModel.weaponDamage(Material.TRIDENT), 0.001);
        assertEquals(6.0, PracticeCombatModel.weaponDamage(Material.MACE), 0.001);
    }

    @Test
    void usesAttackSpeedAsCooldownMillis() {
        assertEquals(625L, PracticeCombatModel.weaponCooldownMillis(Material.DIAMOND_SWORD));
        assertEquals(1000L, PracticeCombatModel.weaponCooldownMillis(Material.NETHERITE_AXE));
        assertEquals(1110L, PracticeCombatModel.weaponCooldownMillis(Material.IRON_AXE));
        assertEquals(250L, PracticeCombatModel.weaponCooldownMillis(Material.DIAMOND_HOE));
        assertEquals(900L, PracticeCombatModel.weaponCooldownMillis(Material.TRIDENT));
        assertEquals(1600L, PracticeCombatModel.weaponCooldownMillis(Material.MACE));
    }

    @Test
    void clampsPracticeReachNearVanillaPlayerReach() {
        assertEquals(3.05, PracticeCombatModel.effectiveReach(PracticeDifficulty.HARD, Material.DIAMOND_SWORD), 0.001);
        assertEquals(3.15, PracticeCombatModel.effectiveReach(PracticeDifficulty.HARD, Material.DIAMOND_AXE), 0.001);
        assertEquals(3.02, PracticeCombatModel.effectiveReach(PracticeDifficulty.NORMAL, Material.TRIDENT), 0.001);
    }

    @Test
    void cooldownMultiplierStartsLowAndReachesFullDamage() {
        long swordCooldown = PracticeCombatModel.weaponCooldownMillis(Material.DIAMOND_SWORD);

        assertEquals(0.22, PracticeCombatModel.cooldownDamageMultiplier(swordCooldown, 0L), 0.001);
        assertTrue(PracticeCombatModel.cooldownDamageMultiplier(swordCooldown, swordCooldown / 2) < 0.55);
        assertEquals(1.0, PracticeCombatModel.cooldownDamageMultiplier(swordCooldown, swordCooldown), 0.001);
        assertEquals(1.0, PracticeCombatModel.cooldownDamageMultiplier(swordCooldown, swordCooldown * 2), 0.001);
    }

    @Test
    void weaponScorePrefersStrongerPracticeWeapons() {
        assertTrue(PracticeCombatModel.weaponScore(Material.NETHERITE_SWORD)
                > PracticeCombatModel.weaponScore(Material.WOODEN_SWORD));
        assertTrue(PracticeCombatModel.weaponScore(Material.NETHERITE_AXE)
                > PracticeCombatModel.weaponScore(Material.IRON_SWORD));
        assertTrue(PracticeCombatModel.weaponScore(Material.MACE)
                > PracticeCombatModel.weaponScore(Material.WOODEN_SHOVEL));
    }
}
