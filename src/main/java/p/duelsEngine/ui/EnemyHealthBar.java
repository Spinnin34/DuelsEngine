package p.duelsEngine.ui;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.duel.DuelState;
import p.duelsEngine.util.Messages;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bossbar roja con la vida del rival, sólo en 1v1.
 * Refresca cada 5 ticks; muy ligera.
 */
public class EnemyHealthBar {

    private final DuelsEngine plugin;
    /** viewerUUID -> bar mostrada a ese viewer. */
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();
    private BukkitTask task;

    public EnemyHealthBar(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
    }

    public void stop() {
        if (task != null) task.cancel();
        bars.forEach((u, b) -> {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(b);
        });
        bars.clear();
    }

    private void tick() {
        for (Duel duel : plugin.getDuelManager().activeDuels()) {
            if (duel.mode() != DuelMode.ONE_V_ONE && duel.mode() != DuelMode.PRACTICE) continue;
            if (duel.state() != DuelState.FIGHTING) continue;
            renderForDuel(duel);
        }
        // Limpiar barras de viewers que ya no están en duelo 1v1.
        bars.entrySet().removeIf(e -> {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) return true;
            Duel d = plugin.getDuelManager().getDuel(e.getKey());
            if (d == null || (d.mode() != DuelMode.ONE_V_ONE && d.mode() != DuelMode.PRACTICE)
                    || d.state() != DuelState.FIGHTING) {
                p.hideBossBar(e.getValue());
                return true;
            }
            return false;
        });
    }

    private void renderForDuel(Duel duel) {
        for (UUID u : duel.allParticipants()) {
            if (plugin.getPracticeManager() != null && plugin.getPracticeManager().isPracticeBotId(u)) continue;
            Player viewer = Bukkit.getPlayer(u);
            if (viewer == null) continue;
            UUID enemyId = duel.oppositeTeam(u).get(0);
            LivingEntity enemy = enemyEntity(enemyId);
            if (enemy == null || enemy.isDead()) continue;

            double max = enemy.getAttribute(Attribute.MAX_HEALTH) != null
                    ? enemy.getAttribute(Attribute.MAX_HEALTH).getValue() : 20;
            double hp = Math.max(0, Math.min(max, enemy.getHealth()));
            float progress = (float) (hp / max);

            BossBar bar = bars.computeIfAbsent(u, k -> {
                BossBar b = BossBar.bossBar(Messages.raw(" "), 1f,
                        BossBar.Color.RED, BossBar.Overlay.PROGRESS);
                viewer.showBossBar(b);
                return b;
            });
            BossBar.Color color = progress > 0.66f ? BossBar.Color.RED
                    : progress > 0.33f ? BossBar.Color.YELLOW : BossBar.Color.PURPLE;
            bar.color(color);
            bar.progress(Math.max(0, Math.min(1, progress)));
            bar.name(Messages.raw(
                    "<red>❤ <white>" + duel.participantName(enemyId)
                  + " <dark_gray>| <red>" + String.format("%.0f", hp)
                  + " <gray>/ <yellow>" + String.format("%.0f", max)));
        }
    }

    private LivingEntity enemyEntity(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) return player;
        return plugin.getPracticeManager() == null ? null : plugin.getPracticeManager().botEntity(uuid);
    }

    public void clearFor(Player p) {
        BossBar bar = bars.remove(p.getUniqueId());
        if (bar != null) p.hideBossBar(bar);
    }
}

