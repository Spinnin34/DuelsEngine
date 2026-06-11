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

    public CountdownBossBar(Duel duel) {
        this.duel = duel;
        this.bar = BossBar.bossBar(
                Messages.raw("<#5fc8ff>Preparando duelo..."),
                1.0f, BossBar.Color.PINK, BossBar.Overlay.NOTCHED_10);
    }

    public void start(DuelsEngine plugin, int seconds, Runnable onComplete) {
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.showBossBar(bar);
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            int remaining = seconds * 10; // décimas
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
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(bar);
        }
    }
}

