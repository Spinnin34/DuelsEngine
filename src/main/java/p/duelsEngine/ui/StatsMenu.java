package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.elo.Rank;
import p.duelsEngine.util.ItemBuilder;

public class StatsMenu extends Menu {

    public StatsMenu(DuelsEngine plugin) {
        super(plugin, 3, "<#a455ff>Tus estadísticas");
    }

    @Override
    protected void build(Player viewer) {
        PlayerProfile prof = plugin().getProfileRepository().getCached(viewer.getUniqueId());
        if (prof == null) {
            set(13, new ItemBuilder(Material.BARRIER).name("<red>Cargando datos...").build());
            return;
        }
        Rank rank = plugin().getRankManager().rankOf(prof);
        int total = prof.getWins() + prof.getLosses() + prof.getDraws();
        double wr = total == 0 ? 0 : (prof.getWins() * 100.0 / total);
        boolean isMaxRank = prof.getRankIndex() >= plugin().getRankManager().ranks().size() - 1;
        String thresholdText = isMaxRank ? "<gold>RANGO MÁXIMO" : "<yellow>" + plugin().getRankManager().threshold();
        set(11, new ItemBuilder(Material.PLAYER_HEAD).name("<#ff5cab>" + viewer.getName())
                .lore("<gray>Rango: " + rank.displayName(),
                      "<gray>ELO total: <yellow>" + plugin().getRankManager().totalElo(prof),
                      "<gray>Progreso: <aqua>" + plugin().getRankManager().progressElo(prof)
                              + "<gray>/" + plugin().getRankManager().threshold(),
                      "<gray>Umbral siguiente: " + thresholdText).build());
        set(13, new ItemBuilder(Material.DIAMOND).name("<#5fc8ff>Estadísticas")
                .lore("<gray>Victorias: <green>" + prof.getWins(),
                      "<gray>Derrotas: <red>" + prof.getLosses(),
                      "<gray>Empates: <yellow>" + prof.getDraws(),
                      "<gray>Winrate: <gold>" + String.format("%.1f%%", wr)).build());
        set(15, new ItemBuilder(Material.ENDER_EYE).name("<#a455ff>Cosméticos")
                .lore("<gray>Próximamente: trails, kill effects, victory animations.").build());
        set(22, new ItemBuilder(Material.ARROW).name("<gray>Volver").build(),
                (p, t) -> new MainMenu(plugin()).open(p));
    }
}

