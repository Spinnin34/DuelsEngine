package p.duelsEngine.ui.admin;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.ui.MainMenu;
import p.duelsEngine.ui.Menu;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

/**
 * Hub de administración: gestionar kits, arenas, ver estado del sistema y recargar.
 */
public class AdminMenu extends Menu {

    public AdminMenu(DuelsEngine plugin) {
        super(plugin, 5, "<gradient:#ff5cab:#a455ff>⚙ Panel de Administración ⚙</gradient>");
    }

    @Override
    protected void build(Player viewer) {
        for (int i = 0; i < 45; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == 4 || col == 0 || col == 8)
                set(i, new ItemBuilder(Material.PURPLE_STAINED_GLASS_PANE).name(" ").build());
        }

        int active = plugin().getDuelManager().activeDuels().size();
        int queue  = plugin().getMatchmakingManager().size();

        set(11, new ItemBuilder(Material.DIAMOND_SWORD)
                        .name("<#ff5cab><b>Gestionar Kits</b>")
                        .lore("<gray>Crear, editar, eliminar y previsualizar kits.",
                              " ",
                              "<gray>Total: <yellow>" + plugin().getKitManager().all().size(),
                              " ",
                              "<yellow>▶ Click para abrir").glow().build(),
                (p, t) -> { Sounds.click(p); new KitManagementMenu(plugin()).open(p); });

        set(13, new ItemBuilder(Material.RED_BED)
                        .name("<#5fc8ff><b>Gestionar Arenas</b>")
                        .lore("<gray>Crear arenas, definir spawns, eliminar.",
                              " ",
                              "<gray>Total: <yellow>" + plugin().getArenaManager().all().size(),
                              " ",
                              "<yellow>▶ Click para abrir").glow().build(),
                (p, t) -> { Sounds.click(p); new ArenaManagementMenu(plugin()).open(p); });

        set(15, new ItemBuilder(Material.NETHER_STAR)
                        .name("<#ffd700><b>Estado del sistema</b>")
                        .lore("<gray>Duelos activos: <yellow>" + active,
                              "<gray>En cola: <yellow>" + queue,
                              "<gray>Arenas libres: <yellow>" +
                                  plugin().getArenaManager().all().stream().filter(a -> !a.isInUse()).count(),
                              "<gray>BBDD: <green>OK").build());

        set(29, new ItemBuilder(Material.BOOK)
                        .name("<#a455ff><b>Recargar configuración</b>")
                        .lore("<gray>Recarga config.yml, messages.yml, kits y arenas.").build(),
                (p, t) -> {
                    Sounds.success(p);
                    plugin().reloadConfig();
                    plugin().reloadAll();
                    Messages.sendRaw(p, "&aDuelsEngine recargado.");
                });

        set(31, new ItemBuilder(Material.PLAYER_HEAD)
                        .name("<#5fc8ff><b>Ver Top ELO</b>")
                        .lore("<gray>Tabla de líderes en vivo.").build(),
                (p, t) -> { Sounds.click(p); new p.duelsEngine.ui.LeaderboardMenu(plugin()).open(p); });

        set(33, new ItemBuilder(Material.OAK_DOOR)
                        .name("<gray>Volver al menú principal").build(),
                (p, t) -> { Sounds.back(p); new MainMenu(plugin()).open(p); });

        set(40, new ItemBuilder(Material.BARRIER)
                        .name("<red>Cerrar").build(),
                (p, t) -> { Sounds.back(p); p.closeInventory(); });
    }
}

