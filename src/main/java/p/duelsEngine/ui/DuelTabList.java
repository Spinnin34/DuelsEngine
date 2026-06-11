package p.duelsEngine.ui;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.util.Messages;

import java.util.UUID;

/**
 * Cabecera y pie de la lista de jugadores (TAB) durante un duelo.
 */
public final class DuelTabList {

    private DuelTabList() {}

    public static void apply(Duel duel) {
        for (UUID u : duel.allParticipants()) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            int aliveA = (int) duel.teamA().stream().filter(duel.alive()::contains).count();
            int aliveB = (int) duel.teamB().stream().filter(duel.alive()::contains).count();
            var header = Messages.raw(
                    "<gradient:#ff5cab:#5fc8ff>⚔ DuelsEngine ⚔</gradient>\n"
                  + "<gray>Modo: <yellow>" + duel.mode().name()
                  + " <dark_gray>| <gray>Arena: <yellow>" + duel.arena().displayName());
            var footer = Messages.raw(
                    "\n<gray>Equipo <aqua>A</aqua>: <green>" + aliveA + "<gray>/<yellow>" + duel.teamA().size()
                  + " <dark_gray>| <gray>Equipo <red>B</red>: <green>" + aliveB + "<gray>/<yellow>" + duel.teamB().size()
                  + "\n<dark_gray>Powered by DuelsEngine");
            p.sendPlayerListHeaderAndFooter(header, footer);
        }
    }

    public static void clear(Player p) {
        p.sendPlayerListHeaderAndFooter(net.kyori.adventure.text.Component.empty(),
                net.kyori.adventure.text.Component.empty());
    }
}

