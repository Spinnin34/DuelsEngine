package p.duelsEngine.ui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.elo.Rank;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Sounds;

import java.util.List;
import java.util.UUID;

/**
 * Tabla de líderes. Carga el top en background y muestra los 28 mejores con
 * cabezas de jugador.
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

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                OfflinePlayer op = Bukkit.getOfflinePlayer(safeUuid(prof));
                sm.setOwningPlayer(op);
                head.setItemMeta(sm);
            }
            ItemStack pretty = new ItemBuilder(Material.PLAYER_HEAD)
                    .name("<#ffd700>#" + (idx + 1) + " <white>" + prof.getName())
                    .lore("<gray>Rango: " + rank.displayName(),
                          "<gray>ELO: <yellow>" + prof.getElo(),
                          "<gray>V/D/E: <green>" + prof.getWins() + " <gray>/ <red>" + prof.getLosses()
                              + " <gray>/ <yellow>" + prof.getDraws(),
                          "<gray>Winrate: <gold>" + String.format("%.1f%%", wr))
                    .build();
            // Inyectar el SkullMeta en el item construido.
            if (pretty.getItemMeta() instanceof SkullMeta sm2 && head.getItemMeta() instanceof SkullMeta src) {
                sm2.setOwningPlayer(src.getOwningPlayer());
                pretty.setItemMeta(sm2);
            }
            set(PaginatedMenu.CONTENT_SLOTS[idx], pretty);
            idx++;
        }
        set(4, new ItemBuilder(Material.GOLDEN_HELMET)
                .name("<#ffd700><b>Top " + idx + " jugadores</b>")
                .lore("<gray>Ordenados por ELO + rango.").build());
    }

    private UUID safeUuid(PlayerProfile p) {
        try { return p.getUuid(); } catch (Exception e) { return new UUID(0, 0); }
    }
}

