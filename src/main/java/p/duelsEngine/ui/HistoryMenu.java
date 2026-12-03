package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.MatchHistory;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * Historial de los últimos N duelos del jugador.
 */
public class HistoryMenu extends PaginatedMenu<MatchHistory.Entry> {

    private static final SimpleDateFormat FMT = new SimpleDateFormat("dd/MM HH:mm");
    private final List<MatchHistory.Entry> entries;

    public HistoryMenu(DuelsEngine plugin, Player viewer, List<MatchHistory.Entry> entries) {
        super(plugin, "<#5fc8ff>Historial — <yellow>" + viewer.getName(),
                entries);
        this.entries = List.copyOf(entries);
    }

    public static void openFromDatabase(DuelsEngine plugin, Player viewer) {
        Messages.sendRaw(viewer, "<gray>Cargando historial desde la base de datos...");
        int limit = plugin.getConfig().getInt("duel.match-history-size", 20);
        plugin.getProfileRepository().recentHistory(viewer.getUniqueId(), limit)
                .thenAccept(entries -> org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                    if (viewer.isOnline()) new HistoryMenu(plugin, viewer, entries).open(viewer);
                }))
                .exceptionally(error -> {
                    org.bukkit.Bukkit.getScheduler().runTask(plugin, () ->
                            Messages.sendRaw(viewer, "<red>No se pudo cargar el historial: <gray>"
                                    + error.getMessage()));
                    return null;
                });
    }

    @Override
    protected ItemStack renderItem(MatchHistory.Entry e, Player viewer) {
        Material icon = e.draw() ? Material.YELLOW_WOOL
                : (e.won() ? Material.LIME_WOOL : Material.RED_WOOL);
        String result = e.draw() ? "<yellow>EMPATE"
                : (e.won() ? "<green>VICTORIA" : "<red>DERROTA");
        String elo = e.draw() ? "" : (e.won() ? "<green>+" + e.eloDelta()
                : "<red>" + e.eloDelta());
        long secs = e.durationMs() / 1000L;
        return new ItemBuilder(icon)
                .name(result + " <gray>vs <white>" + e.opponent())
                .lore(
                        "<dark_gray>" + FMT.format(new Date(e.endedAt())),
                        "<gray>Modo: <yellow>" + e.mode(),
                        "<gray>Kit: <yellow>" + e.kit(),
                        "<gray>Arena: <yellow>" + e.arena(),
                        "<gray>Duración: <yellow>" + (secs / 60) + "m " + (secs % 60) + "s",
                        "<gray>ELO: " + (elo.isEmpty() ? "<gray>0" : elo),
                        "<gray>Hits: <yellow>" + e.hits()
                            + " <dark_gray>| <gray>Daño: <red>" + String.format("%.0f", e.damage()),
                        "<gray>Kills: <red>" + e.kills()
                            + " <dark_gray>| <gray>Combo: <gold>" + e.longestCombo()
                            + " <dark_gray>| <gray>Críticos: <gold>" + e.criticalHits()
                ).build();
    }

    @Override
    protected void onItemClick(Player viewer, MatchHistory.Entry item, org.bukkit.event.inventory.ClickType type) {
        Sounds.click(viewer);
    }

    @Override
    protected void renderExtras(Player viewer) {
        set(45, new ItemBuilder(Material.OAK_DOOR).name("<gray>Volver").build(),
                (p, t) -> { Sounds.back(p); new MainMenu(plugin()).open(p); });

        List<MatchHistory.Entry> all = entries;
        long wins = all.stream().filter(MatchHistory.Entry::won).count();
        long losses = all.stream().filter(e -> !e.won() && !e.draw()).count();
        long draws = all.stream().filter(MatchHistory.Entry::draw).count();
        int eloNet = all.stream().mapToInt(e -> e.draw() ? 0 : e.eloDelta()).sum();

        set(49, new ItemBuilder(Material.NETHER_STAR)
                .name("<#ffd700><b>Resumen reciente</b>")
                .lore(
                        "<gray>Total: <yellow>" + all.size() + " duelos",
                        "<gray>V/D/E: <green>" + wins + " <gray>/ <red>" + losses + " <gray>/ <yellow>" + draws,
                        "<gray>Δ ELO: " + (eloNet >= 0 ? "<green>+" + eloNet : "<red>" + eloNet)
                ).glow().build());
    }
}

