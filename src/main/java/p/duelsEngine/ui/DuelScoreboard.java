package p.duelsEngine.ui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelStats;
import p.duelsEngine.util.Messages;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sidebar profesional por jugador durante un duelo.
 * Coloriza nombres por equipo (rojo / azul) usando Scoreboard Teams.
 */
public class DuelScoreboard {

    private final DuelsEngine plugin;
    private final Map<UUID, Scoreboard> boards = new ConcurrentHashMap<>();
    private final Map<UUID, Scoreboard> previousBoards = new ConcurrentHashMap<>();

    public DuelScoreboard(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void apply(Duel duel, Player viewer) {
        previousBoards.putIfAbsent(viewer.getUniqueId(), viewer.getScoreboard());
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = sb.registerNewObjective("duel", Criteria.DUMMY,
                Messages.raw("<#FF1A3C><b>ARENA PVP"));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);

        // Crear teams
        Team allies = sb.registerNewTeam("allies");
        allies.color(net.kyori.adventure.text.format.NamedTextColor.AQUA);
        allies.setAllowFriendlyFire(false);
        allies.setCanSeeFriendlyInvisibles(true);

        Team enemies = sb.registerNewTeam("enemies");
        enemies.color(net.kyori.adventure.text.format.NamedTextColor.RED);

        if (duel.mode().isFreeForAll()) {
            enemies.setAllowFriendlyFire(true);
            for (UUID u : duel.allParticipants()) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) enemies.addEntry(p.getName());
            }
        } else {
            boolean inA = duel.teamA().contains(viewer.getUniqueId());
            for (UUID u : duel.teamA()) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) (inA ? allies : enemies).addEntry(p.getName());
            }
            for (UUID u : duel.teamB()) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) (inA ? enemies : allies).addEntry(p.getName());
            }
        }

        boards.put(viewer.getUniqueId(), sb);
        viewer.setScoreboard(sb);
        update(duel);
    }

    public void update(Duel duel) {
        for (UUID viewerId : duel.allParticipants()) {
            if (plugin.getPracticeManager() != null && plugin.getPracticeManager().isPracticeBotId(viewerId)) continue;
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
            int aliveTotal = duel.alive().size();

            // Las líneas se ordenan por score descendente.
            line(obj, 12, " ");
            line(obj, 11, "&fModo: <#429eff>" + duel.mode().displayName());
            line(obj, 10, "&fArena: <#429eff>" + duel.arena().displayName());
            line(obj, 9,  "&fEstado: " + stateColor(duel) + duel.state().name());
            line(obj, 8,  " ");
            if (duel.mode().isFreeForAll()) {
                line(obj, 7,  "&fVivos: &a" + aliveTotal + "&7/" + duel.allParticipants().size());
                line(obj, 6,  "&fFormato: <#ff5cab>Todos contra todos");
            } else {
                line(obj, 7,  "&fEquipo 1: &a" + aliveA + "&7/" + duel.teamA().size());
                line(obj, 6,  "&fEquipo 2: &a" + aliveB + "&7/" + duel.teamB().size());
            }
            line(obj, 5,  " ");
            line(obj, 4,  "&fHits: <#f566ff>" + mine.hits.get());
            line(obj, 3,  "&fDaño: <#f566ff>" + String.format("%.1f", mine.damageDealt.sum()));
            line(obj, 2,  "&fCombo: &6" + mine.currentCombo.get() + "&7 (max " + mine.longestCombo.get() + ")");
            line(obj, 1,  "&fTiempo: <#fff566>" + elapsed + "s");
            line(obj, 0,  " ");
        }
    }

    private String stateColor(Duel d) {
        return switch (d.state()) {
            case FIGHTING -> "<#6ee7b7><bold>";
            case COUNTDOWN -> "<#f9c74f><bold>";
            case ENDING, FINISHED -> "<#ff8fa3><bold>";
            default -> "<#b8c0ff><bold>";
        };
    }

    /** Códigos de color válidos como "prefijo único" por línea (sin formatos). */
    private static final char[] UNIQUE = {'0','1','2','3','4','5','6','7','8','9','a','b','c','d','e','f'};

    private void line(Objective obj, int score, String legacy) {
        Scoreboard sb = obj.getScoreboard();
        if (sb == null) return;

        char c = UNIQUE[Math.floorMod(score, UNIQUE.length)];
        String key = "§" + c + "§r";
        Team team = sb.getTeam("line_" + score);
        if (team == null) {
            team = sb.registerNewTeam("line_" + score);
            team.addEntry(key);
        }
        team.prefix(Messages.raw(legacy));
        Score s = obj.getScore(key);
        s.setScore(score);
    }

    public void remove(Player viewer) {
        boards.remove(viewer.getUniqueId());
        Scoreboard previous = previousBoards.remove(viewer.getUniqueId());
        viewer.setScoreboard(previous != null ? previous : Bukkit.getScoreboardManager().getMainScoreboard());
    }
}

