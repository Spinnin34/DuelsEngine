package p.duelsEngine.kit;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Kit predefinido (nombre, icono, contenidos y armadura).
 */
public class Kit {

    private final String id;
    private final String displayName;
    private final String promoTag;
    private final Material icon;
    private final ItemStack[] contents;
    private final ItemStack[] armor;
    private final ItemStack offhand;

    public Kit(String id, String displayName, Material icon,
               ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {
        this(id, displayName, "", icon, contents, armor, offhand);
    }

    public Kit(String id, String displayName, String promoTag, Material icon,
               ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {
        this.id = id;
        this.displayName = displayName;
        this.promoTag = cleanPromoTag(promoTag);
        this.icon = icon;
        this.contents = contents == null ? new ItemStack[36] : contents;
        this.armor = armor == null ? new ItemStack[4] : armor;
        this.offhand = offhand;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public String promoTag() { return promoTag; }
    public boolean hasPromoTag() { return !promoTag.isBlank(); }

    public String promoDisplayName() {
        if (!hasPromoTag()) return displayName;
        return promoTag + "<reset> " + displayName;
    }

    public Material icon() { return icon; }

    public void apply(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        p.getInventory().setContents(cloneArr(contents));
        p.getInventory().setArmorContents(cloneArr(armor));
        if (offhand != null) p.getInventory().setItemInOffHand(offhand.clone());
        p.updateInventory();
    }

    public ItemStack[] contents() { return contents; }
    public ItemStack[] armor() { return armor; }
    public ItemStack offhand() { return offhand; }

    private static ItemStack[] cloneArr(ItemStack[] src) {
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) out[i] = src[i] == null ? null : src[i].clone();
        return out;
    }

    private static String cleanPromoTag(String raw) {
        if (raw == null) return "";
        String clean = raw.trim();
        if (clean.equalsIgnoreCase("off") || clean.equalsIgnoreCase("none")
                || clean.equalsIgnoreCase("null") || clean.equals("-")) {
            return "";
        }
        return clean.length() > 96 ? clean.substring(0, 96) : clean;
    }
}

