package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.ui.admin.AdminMenu;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

/**
 * Menú principal: elige modo (1v1, 2v2, Party).
 */
public class MainMenu extends Menu {

    private static final Material FRAME_MATERIAL = Material.GRAY_STAINED_GLASS_PANE;

    public MainMenu(DuelsEngine plugin) {
        super(plugin, 6, "<gradient:#ff5cab:#5fc8ff>DuelsEngine</gradient>");
    }

    @Override
    protected void build(Player viewer) {
        // Marco
        for (int s = 0; s < 54; s++) {
            int row = s / 9, col = s % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                set(s, new ItemBuilder(FRAME_MATERIAL).name(" ").build());
            }
        }
        set(20, new ItemBuilder(Material.IRON_SWORD)
                        .name("<#ff5cab><b>Modo 1 vs 1</b>")
                        .lore("<gray>Duelo clásico ranked.", " ", "<yellow>▶ Click para elegir kit").glow().build(),
                (p, t) -> new ModeFlowMenu(plugin(), DuelMode.ONE_V_ONE).open(p));

        set(22, new ItemBuilder(Material.DIAMOND_SWORD)
                        .name("<#5fc8ff><b>Modo 2 vs 2</b>")
                        .lore("<gray>Duelo en equipo ranked.", " ", "<yellow>▶ Necesitas una party de 2").glow().build(),
                (p, t) -> new ModeFlowMenu(plugin(), DuelMode.TWO_V_TWO).open(p));

        set(24, new ItemBuilder(Material.TOTEM_OF_UNDYING)
                        .name("<#ffd700><b>Modo Party</b>")
                        .lore("<gray>Casual: NO afecta al ELO.", " ", "<yellow>▶ Diviértete con tus amigos").glow().build(),
                (p, t) -> new PartyMenu(plugin()).open(p));

        set(31, new ItemBuilder(Material.NETHER_STAR)
                        .name("<#a455ff><b>Mis estadísticas</b>")
                        .lore("<gray>Consulta tu ELO, rango y más.").build(),
                (p, t) -> { Sounds.click(p); new StatsMenu(plugin()).open(p); });

        set(32, new ItemBuilder(Material.GOLDEN_HELMET)
                        .name("<#ffd700><b>Top ELO</b>")
                        .lore("<gray>Tabla de líderes global.").build(),
                (p, t) -> { Sounds.click(p); new LeaderboardMenu(plugin()).open(p); });

        set(30, new ItemBuilder(Material.COMMAND_BLOCK)
                        .name("<#ff5cab><b>Panel Admin</b>")
                        .lore("<gray>Sólo para staff.").build(),
                (p, t) -> {
                    if (!p.hasPermission("duelsengine.admin")) { Sounds.error(p); Messages.sendRaw(p, "&cSin permiso."); return; }
                    Sounds.click(p);
                    new AdminMenu(plugin()).open(p);
                });

        set(28, new ItemBuilder(Material.NETHERITE_HELMET)
                        .name("<#a455ff><b>Cosméticos</b>")
                        .lore("<gray>Trails, kill effects y win effects.").build(),
                (p, t) -> { Sounds.click(p); new CosmeticsMenu(plugin()).open(p); });

        set(34, new ItemBuilder(Material.SPYGLASS)
                        .name("<#5fc8ff><b>Espectar duelo</b>")
                        .lore("<gray>Usa <white>/duel spectate <yellow>jugador").build(),
                (p, t) -> { Sounds.click(p); p.closeInventory();
                            Messages.sendRaw(p, "&7Usa &f/duel spectate <jugador>&7 para ver un duelo en curso."); });

        // Fila 4 — extras
        set(38, new ItemBuilder(Material.WRITABLE_BOOK)
                        .name("<#5fc8ff><b>Historial de Duelos</b>")
                        .lore("<gray>Revisa tus últimos duelos.").build(),
                (p, t) -> { Sounds.click(p); HistoryMenu.openFromDatabase(plugin(), p); });

        set(40, new ItemBuilder(Material.CLOCK)
                        .name("<#ffd700><b>Duelo Rápido</b>")
                        .lore("<gray>1v1 inmediato con el primer", "<gray>jugador disponible.").glow().build(),
                (p, t) -> { Sounds.click(p); p.closeInventory();
                            plugin().getMatchmakingManager().enqueueQuick(p); });

        set(42, new ItemBuilder(Material.ENDER_PEARL)
                        .name("<#a455ff><b>Invitar a Duelo</b>")
                        .lore("<gray>Usa <yellow>/duel <jugador>").build(),
                (p, t) -> { Sounds.click(p); p.closeInventory();
                            Messages.sendRaw(p, "&7Usa &f/duel <jugador>&7 para retar a alguien."); });

        set(49, new ItemBuilder(Material.BARRIER)
                        .name("<red>Cerrar")
                        .build(),
                (p, t) -> { Sounds.back(p); p.closeInventory(); });
    }
}
