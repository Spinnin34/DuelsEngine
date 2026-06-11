package p.duelsEngine.ui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelStats;
import p.duelsEngine.util.Messages;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sidebar profesional por jugador durante un duelo.
 * Coloriza nombres por equipo (rojo / azul) usando Scoreboard Teams y aplica
 * glow al equipo aliado.
 */
public class DuelScoreboard {

    private final DuelsEngine plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, Scoreboard> previousBoards = new HashMap<>();

    public DuelScoreboard(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void apply(Duel duel, Player viewer) {
        previousBoards.putIfAbsent(viewer.getUniqueId(), viewer.getScoreboard());
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = sb.registerNewObjective("duel", Criteria.DUMMY,
                Messages.raw("<gradient:#ff5cab:#5fc8ff>⚔ DuelsEngine ⚔</gradient>"));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);

        // Crear teams
        Team allies = sb.registerNewTeam("allies");
        allies.color(net.kyori.adventure.text.format.NamedTextColor.AQUA);
        allies.setAllowFriendlyFire(false);
        allies.setCanSeeFriendlyInvisibles(true);

        Team enemies = sb.registerNewTeam("enemies");
        enemies.color(net.kyori.adventure.text.format.NamedTextColor.RED);

        boolean inA = duel.teamA().contains(viewer.getUniqueId());
        for (UUID u : duel.teamA()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) (inA ? allies : enemies).addEntry(p.getName());
        }
        for (UUID u : duel.teamB()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) (inA ? enemies : allies).addEntry(p.getName());
        }

        boards.put(viewer.getUniqueId(), sb);
        viewer.setScoreboard(sb);
        update(duel);
    }

    public void update(Duel duel) {
        for (UUID viewerId : duel.allParticipants()) {
            Scoreboard sb = boards.get(viewerId);
            Player viewer = Bukkit.getPlayer(viewerId);
            if (sb == null || viewer == null) continue;
            Objective obj = sb.getObjective("duel");
            if (obj == null) continue;

            // Limpiar líneas previas
            for (String entry : sb.getEntries()) sb.resetScores(entry);

            DuelStats.Entry mine = duel.stats().of(viewerId);
            long elapsed = (System.currentTimeMillis() - duel.startTime()) / 1000L;
            int aliveA = (int) duel.teamA().stream().filter(duel.alive()::contains).count();
            int aliveB = (int) duel.teamB().stream().filter(duel.alive()::contains).count();

            // Las líneas se ordenan por score descendente.
            line(obj, 12, "&8&m──────────────");
            line(obj, 11, "&fModo: &b" + duel.mode().name());
            line(obj, 10, "&fArena: &b" + duel.arena().displayName());
            line(obj, 9,  "&fEstado: " + stateColor(duel) + duel.state().name());
            line(obj, 8,  " ");
            line(obj, 7,  "&fEquipo A: &a" + aliveA + "&7/" + duel.teamA().size());
            line(obj, 6,  "&fEquipo B: &a" + aliveB + "&7/" + duel.teamB().size());
            line(obj, 5,  " ");
            line(obj, 4,  "&fHits: &e" + mine.hits.get());
            line(obj, 3,  "&fDaño: &c" + String.format("%.1f", mine.damageDealt.sum()));
            line(obj, 2,  "&fCombo: &6" + mine.currentCombo.get() + "&7 (max " + mine.longestCombo.get() + ")");
            line(obj, 1,  "&fTiempo: &b" + elapsed + "s");
            line(obj, 0,  "&8&m──────────────");
        }
    }

    private String stateColor(Duel d) {
        return switch (d.state()) {
            case FIGHTING -> "&a";
            case COUNTDOWN -> "&e";
            case ENDING, FINISHED -> "&c";
            default -> "&7";
        };
    }

    /** Códigos de color válidos como "prefijo único" por línea (sin formatos). */
    private static final char[] UNIQUE = {'0','1','2','3','4','5','6','7','8','9','a','b','c','d','e','f'};

    private void line(Objective obj, int score, String legacy) {
        // Prefijo único = §X §r para que cada entry sea distinto sin afectar al texto.
        char c = UNIQUE[Math.floorMod(score, UNIQUE.length)];
        String key = "§" + c + "§r" + legacyToSection(legacy);
        if (key.length() > 40) key = key.substring(0, 40);
        Score s = obj.getScore(key);
        s.setScore(score);
    }

    private String legacyToSection(String s) {
        return s.replace('&', '§');
    }

    public void remove(Player viewer) {
        boards.remove(viewer.getUniqueId());
        Scoreboard previous = previousBoards.remove(viewer.getUniqueId());
        viewer.setScoreboard(previous != null ? previous : Bukkit.getScoreboardManager().getMainScoreboard());
    }
}

