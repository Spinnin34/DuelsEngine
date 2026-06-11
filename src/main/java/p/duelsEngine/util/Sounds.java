package p.duelsEngine.util;

import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Sonidos centralizados para feedback consistente en toda la UI.
 */
public final class Sounds {
    private Sounds() {}

    public static void click(Player p)   { p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f); }
    public static void open(Player p)    { p.playSound(p.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.5f, 1.6f); }
    public static void success(Player p) { p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f); }
    public static void error(Player p)   { p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f); }
    public static void back(Player p)    { p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 0.9f); }
    public static void win(Player p)     { p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f); }
    public static void lose(Player p)    { p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f); }
    public static void countdown(Player p, int n) {
        float pitch = n <= 1 ? 1.6f : 1.0f;
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, pitch);
    }
    public static void rankUp(Player p)  { p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f); }
}

