package p.duelsEngine.util;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Constructor fluido de ItemStacks para menús y kits.
 */
public final class ItemBuilder {

    private final ItemStack item;
    private final ItemMeta meta;

    public ItemBuilder(Material material) {
        this.item = new ItemStack(material);
        this.meta = item.getItemMeta();
    }

    public static ItemBuilder of(Material m) { return new ItemBuilder(m); }

    public ItemBuilder name(String mini) {
        if (meta != null) meta.displayName(Messages.raw(mini));
        return this;
    }

    public ItemBuilder lore(String... lines) {
        if (meta != null) {
            List<Component> list = Arrays.stream(lines)
                    .map(Messages::raw)
                    .collect(Collectors.toList());
            meta.lore(list);
        }
        return this;
    }

    public ItemBuilder enchant(Enchantment ench, int level) {
        if (meta != null) meta.addEnchant(ench, level, true);
        return this;
    }

    public ItemBuilder glow() {
        if (meta != null) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        return this;
    }

    public ItemBuilder amount(int amount) {
        item.setAmount(amount);
        return this;
    }

    public ItemBuilder flags(ItemFlag... flags) {
        if (meta != null) meta.addItemFlags(flags);
        return this;
    }

    public ItemBuilder modify(Consumer<ItemMeta> mod) {
        if (meta != null) mod.accept(meta);
        return this;
    }

    public ItemStack build() {
        if (meta != null) {
            hideUiDetails(meta);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static void hideUiDetails(ItemMeta meta) {
        if (meta == null) return;
        for (ItemFlag flag : ItemFlag.values()) {
            String name = flag.name();
            if (name.equals("HIDE_TOOLTIP") || name.equals("HIDE_ITEM_NAME")) continue;
            meta.addItemFlags(flag);
        }
    }
}

