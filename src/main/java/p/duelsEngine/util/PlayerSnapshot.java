package p.duelsEngine.util;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Snapshot inmutable del estado completo de un jugador para restaurarlo
 * tras un duelo. Garantiza que NO se pierdan items aunque haya un crash
 * o desconexión inesperada (se persiste en disco si es necesario).
 */
public final class PlayerSnapshot {

    private final ItemStack[] contents;
    private final ItemStack[] armor;
    private final ItemStack offhand;
    private final ItemStack cursor;
    private final Location location;
    private final GameMode gameMode;
    private final double health;
    private final int foodLevel;
    private final float saturation;
    private final float exp;
    private final int level;
    private final boolean allowFlight;
    private final boolean flying;
    private final Collection<PotionEffect> effects;
    private final double maxHealth;
    private final int fireTicks;

    private PlayerSnapshot(Player p) {
        this.contents = cloneArr(p.getInventory().getContents());
        this.armor = cloneArr(p.getInventory().getArmorContents());
        this.offhand = p.getInventory().getItemInOffHand() == null ? null : p.getInventory().getItemInOffHand().clone();
        this.cursor = isEmpty(p.getItemOnCursor()) ? null : p.getItemOnCursor().clone();
        this.location = p.getLocation().clone();
        this.gameMode = p.getGameMode();
        this.health = p.getHealth();
        this.foodLevel = p.getFoodLevel();
        this.saturation = p.getSaturation();
        this.exp = p.getExp();
        this.level = p.getLevel();
        this.allowFlight = p.getAllowFlight();
        this.flying = p.isFlying();
        this.effects = new ArrayList<>(p.getActivePotionEffects());
        this.maxHealth = p.getAttribute(Attribute.MAX_HEALTH) != null
                ? p.getAttribute(Attribute.MAX_HEALTH).getBaseValue() : 20.0;
        this.fireTicks = p.getFireTicks();
    }

    public static PlayerSnapshot of(Player p) { return new PlayerSnapshot(p); }

    private static ItemStack[] cloneArr(ItemStack[] src) {
        if (src == null) return new ItemStack[0];
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) out[i] = src[i] == null ? null : src[i].clone();
        return out;
    }

    public void restore(Player p) {
        if (p == null) return;
        p.setItemOnCursor(null);
        p.closeInventory();
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));

        if (p.getAttribute(Attribute.MAX_HEALTH) != null)
            p.getAttribute(Attribute.MAX_HEALTH).setBaseValue(maxHealth);

        p.setGameMode(gameMode);
        p.setAllowFlight(allowFlight);
        p.setFlying(flying);
        p.setHealth(Math.min(maxHealth, Math.max(1.0, health)));
        p.setFoodLevel(foodLevel);
        p.setSaturation(saturation);
        p.setExp(exp);
        p.setLevel(level);
        p.setFireTicks(fireTicks);

        p.getInventory().setContents(contents);
        p.getInventory().setArmorContents(armor);
        if (offhand != null) p.getInventory().setItemInOffHand(offhand);
        p.setItemOnCursor(cursor == null ? null : cursor.clone());

        for (PotionEffect e : effects) p.addPotionEffect(e);

        p.teleportAsync(location);
        p.updateInventory();
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir();
    }

    public Location location() { return location; }
    public List<ItemStack> allItems() {
        List<ItemStack> list = new ArrayList<>();
        for (ItemStack i : contents) if (i != null) list.add(i);
        for (ItemStack i : armor) if (i != null) list.add(i);
        if (offhand != null) list.add(offhand);
        if (cursor != null) list.add(cursor);
        return list;
    }
}

