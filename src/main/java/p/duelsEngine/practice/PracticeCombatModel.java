package p.duelsEngine.practice;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

final class PracticeCombatModel {

    private PracticeCombatModel() {}

    static boolean isMeleeWeapon(Material material) {
        if (material == null || isAir(material)) return false;
        String type = material.name();
        return type.endsWith("_SWORD") || type.endsWith("_AXE")
                || type.endsWith("_PICKAXE") || type.endsWith("_SHOVEL") || type.endsWith("_HOE")
                || type.equals("MACE") || type.equals("TRIDENT");
    }

    static double effectiveReach(PracticeDifficulty difficulty, Material material) {
        double reach = difficulty.reach();
        if (material == Material.TRIDENT || material.name().endsWith("_AXE")) reach += 0.12;
        return Math.min(3.15, reach);
    }

    static double weaponDamage(ItemStack weapon) {
        return weaponDamage(weapon == null ? Material.AIR : weapon.getType());
    }

    static double weaponScore(ItemStack weapon) {
        if (weapon == null) return 0.0;
        return weaponScore(weapon.getType(), enchantmentBonus(weapon));
    }

    static double weaponScore(Material material) {
        return weaponScore(material, 0.0);
    }

    private static double weaponScore(Material material, double enchantmentBonus) {
        double damage = weaponDamage(material) + enchantmentBonus;
        double attacksPerSecond = 1000.0 / weaponCooldownMillis(material);
        double burstWeight = material.name().endsWith("_AXE") ? 1.18 : 1.0;
        if (material == Material.MACE) burstWeight = 1.22;
        if (material == Material.TRIDENT) burstWeight = 1.08;
        return damage * (0.72 + attacksPerSecond * 0.28) * burstWeight;
    }

    static double weaponDamage(Material material) {
        if (material == null) return 1.0;
        String type = material.name();
        if (type.endsWith("_SWORD")) {
            return switch (tier(type)) {
                case "WOOD", "GOLD" -> 4.0;
                case "STONE" -> 5.0;
                case "IRON" -> 6.0;
                case "DIAMOND" -> 7.0;
                case "NETHERITE" -> 8.0;
                default -> 4.0;
            };
        }
        if (type.endsWith("_AXE")) {
            return switch (tier(type)) {
                case "WOOD", "GOLD" -> 7.0;
                case "STONE", "IRON", "DIAMOND" -> 9.0;
                case "NETHERITE" -> 10.0;
                default -> 6.0;
            };
        }
        if (type.endsWith("_PICKAXE")) {
            return switch (tier(type)) {
                case "WOOD", "GOLD" -> 2.0;
                case "STONE" -> 3.0;
                case "IRON" -> 4.0;
                case "DIAMOND" -> 5.0;
                case "NETHERITE" -> 6.0;
                default -> 2.0;
            };
        }
        if (type.endsWith("_SHOVEL")) {
            return switch (tier(type)) {
                case "WOOD", "GOLD" -> 2.5;
                case "STONE" -> 3.5;
                case "IRON" -> 4.5;
                case "DIAMOND" -> 5.5;
                case "NETHERITE" -> 6.5;
                default -> 2.5;
            };
        }
        if (type.endsWith("_HOE")) return 1.0;
        if (material == Material.TRIDENT) return 9.0;
        if (material == Material.MACE) return 6.0;
        return 1.0;
    }

    static long weaponCooldownMillis(ItemStack weapon) {
        return weaponCooldownMillis(weapon == null ? Material.AIR : weapon.getType());
    }

    static long weaponCooldownMillis(Material material) {
        if (material == null) return 500L;
        String type = material.name();
        if (type.endsWith("_SWORD")) return 625L;
        if (type.endsWith("_PICKAXE")) return 833L;
        if (type.endsWith("_SHOVEL")) return 1000L;
        if (type.endsWith("_HOE")) return switch (tier(type)) {
            case "WOOD", "GOLD" -> 1000L;
            case "STONE" -> 500L;
            case "IRON" -> 333L;
            case "DIAMOND", "NETHERITE" -> 250L;
            default -> 1000L;
        };
        if (type.endsWith("_AXE")) return switch (tier(type)) {
            case "WOOD", "STONE" -> 1250L;
            case "IRON" -> 1110L;
            case "DIAMOND", "NETHERITE", "GOLD" -> 1000L;
            default -> 1100L;
        };
        if (material == Material.TRIDENT) return 900L;
        if (material == Material.MACE) return 1600L;
        return 500L;
    }

    static double cooldownDamageMultiplier(long cooldownMillis, long elapsedMillis) {
        double charged = Math.min(1.0, Math.max(0.0, elapsedMillis / (double) cooldownMillis));
        return Math.max(0.22, 0.2 + charged * charged * 0.8);
    }

    static double enchantmentBonus(ItemStack item) {
        int sharpness = enchantmentLevel(item, "sharpness");
        return sharpness <= 0 ? 0.0 : 0.5 * sharpness + 0.5;
    }

    static int enchantmentLevel(ItemStack item, String keyPart) {
        if (item == null || isAir(item.getType()) || !item.hasItemMeta()) return 0;
        return item.getEnchantments().entrySet().stream()
                .filter(entry -> entry.getKey().key().value().contains(keyPart))
                .mapToInt(Map.Entry::getValue)
                .max()
                .orElse(0);
    }

    static boolean hasFireAspect(ItemStack item) {
        return item != null && item.containsEnchantment(Enchantment.FIRE_ASPECT);
    }

    private static boolean isAir(Material material) {
        return material == Material.AIR || material == Material.CAVE_AIR || material == Material.VOID_AIR;
    }

    private static String tier(String materialName) {
        int idx = materialName.indexOf('_');
        return idx <= 0 ? materialName : materialName.substring(0, idx);
    }
}
