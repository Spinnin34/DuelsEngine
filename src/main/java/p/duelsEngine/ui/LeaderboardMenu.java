package p.duelsEngine.ui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.elo.Rank;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Sounds;

import java.util.List;

/**
 * Tabla de líderes. Carga el top en background y muestra los 28 mejores con
 * iconos de jugador.
 */
public class LeaderboardMenu extends Menu {

    public LeaderboardMenu(DuelsEngine plugin) {
        super(plugin, 6, "<gradient:#ffd700:#ff5cab>★ Top ELO ★</gradient>");
    }

    @Override
    protected void build(Player viewer) {
        for (int i = 0; i < 54; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8)
                set(i, new ItemBuilder(Material.YELLOW_STAINED_GLASS_PANE).name(" ").build());
        }
        set(4, new ItemBuilder(Material.GOLDEN_HELMET).name("<#ffd700>Cargando datos...").build());
        set(45, new ItemBuilder(Material.OAK_DOOR).name("<gray>Volver").build(),
                (p, t) -> { Sounds.back(p); new MainMenu(plugin()).open(p); });

        plugin().getProfileRepository().topByElo(28).thenAcceptAsync(top -> {
            // Volver al hilo principal antes de tocar el inventario.
            Bukkit.getScheduler().runTask(plugin(), () -> render(viewer, top));
        });
    }

    private void render(Player viewer, List<PlayerProfile> top) {
        if (getInventory() == null || !viewer.isOnline()) return;
        for (int slot : PaginatedMenu.CONTENT_SLOTS) set(slot, null);
        int idx = 0;
        for (PlayerProfile prof : top) {
            if (idx >= PaginatedMenu.CONTENT_SLOTS.length) break;
            Rank rank = plugin().getRankManager().rankOf(prof);
            int total = prof.getWins() + prof.getLosses() + prof.getDraws();
            double wr = total == 0 ? 0 : (prof.getWins() * 100.0 / total);

            ItemStack pretty = new ItemBuilder(Material.PLAYER_HEAD)
                    .name("<#ffd700>#" + (idx + 1) + " <white>" + prof.getName())
                    .lore("<gray>Rango: " + rank.displayName(),
                          "<gray>ELO total: <yellow>" + plugin().getRankManager().totalElo(prof),
                          "<gray>V/D/E: <green>" + prof.getWins() + " <gray>/ <red>" + prof.getLosses()
                              + " <gray>/ <yellow>" + prof.getDraws(),
                          "<gray>Winrate: <gold>" + String.format("%.1f%%", wr))
                    .build();
            set(PaginatedMenu.CONTENT_SLOTS[idx], pretty);
            idx++;
        }
        set(4, new ItemBuilder(Material.GOLDEN_HELMET)
                .name("<#ffd700><b>Top " + idx + " jugadores</b>")
                .lore("<gray>Ordenados por ELO + rango.").build());
    }
}

