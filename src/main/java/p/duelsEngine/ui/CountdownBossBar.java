package p.duelsEngine.ui;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.util.Messages;

import java.util.UUID;

/**
 * BossBar de cuenta atrás antes de que comience el duelo.
 */
public class CountdownBossBar {

    private final BossBar bar;
    private BukkitTask task;
    private final Duel duel;
    private DuelsEngine plugin;

    public CountdownBossBar(Duel duel) {
        this.duel = duel;
        this.bar = BossBar.bossBar(
                Messages.raw("<#5fc8ff>Preparando duelo..."),
                1.0f, BossBar.Color.PINK, BossBar.Overlay.NOTCHED_10);
    }

    public void start(DuelsEngine plugin, int seconds, Runnable onComplete) {
        this.plugin = plugin;
        for (UUID u : duel.allParticipants()) {
            if (plugin.getPracticeManager() != null && plugin.getPracticeManager().isPracticeBotId(u)) continue;
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.showBossBar(bar);
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int remaining = Math.min(seconds, 300) * 10; // décimas, max 300s
            @Override public void run() {
                if (remaining <= 0) {
                    cleanup();
                    onComplete.run();
                    return;
                }
                float progress = remaining / (float) (seconds * 10);
                bar.progress(Math.max(0, Math.min(1, progress)));
                int wholeSec = (int) Math.ceil(remaining / 10.0);
                bar.name(Messages.raw("<#ff5cab><b>⚔ Comienza en <yellow>" + wholeSec + "<#ff5cab>s ⚔"));
                remaining--;
            }
        }, 0L, 2L);
    }

    public void cancel() { cleanup(); }

    private void cleanup() {
        if (task != null) { task.cancel(); task = null; }
        for (UUID u : duel.allParticipants()) {
            if (plugin != null && plugin.getPracticeManager() != null
                    && plugin.getPracticeManager().isPracticeBotId(u)) continue;
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(bar);
        }
    }
}

