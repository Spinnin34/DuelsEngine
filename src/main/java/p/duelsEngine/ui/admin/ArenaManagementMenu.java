package p.duelsEngine.ui.admin;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.arena.Arena;
import p.duelsEngine.ui.ChatInput;
import p.duelsEngine.ui.ConfirmMenu;
import p.duelsEngine.ui.PaginatedMenu;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.PluginIds;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

import java.io.IOException;
import java.util.ArrayList;

/**
 * Lista paginada de arenas con creación, eliminación, teleport y gestión de spawns.
 */
public class ArenaManagementMenu extends PaginatedMenu<Arena> {

    public ArenaManagementMenu(DuelsEngine plugin) {
        super(plugin, "<#5fc8ff>Gestión de Arenas", new ArrayList<>(plugin.getArenaManager().all()));
    }

    @Override
    protected ItemStack renderItem(Arena arena, Player viewer) {
        Material icon = arena.isInUse() ? Material.RED_BED : Material.LIME_BED;
        return new ItemBuilder(icon)
                .name("<#5fc8ff>" + arena.displayName())
                .lore("<gray>ID: <yellow>" + arena.id(),
                      "<gray>Mundo: <yellow>" + arena.world().getName(),
                      "<gray>Estado: " + (arena.isInUse() ? "<red>En uso" : "<green>Libre"),
                      "<gray>Configuración: " + (arena.isComplete() ? "<green>Completa" : "<yellow>Incompleta"),
                      "<gray>pos1: " + marker(arena.pos1())
                          + " <gray>| pos2: " + marker(arena.pos2()),
                      "<gray>Grupo 1: " + marker(arena.spawnGroup1())
                          + " <gray>| Grupo 2: " + marker(arena.spawnGroup2()),
                      " ",
                      "<yellow>▶ Click izq.: <gray>Teleport al centro",
                      "<yellow>▶ Click der.: <gray>Definir punto en tu posición",
                      "<red>▶ Shift+Click: <gray>Eliminar arena")
                .glow().build();
    }

    @Override
    protected void onItemClick(Player viewer, Arena arena, org.bukkit.event.inventory.ClickType type) {
        if (type.isShiftClick()) {
            Sounds.click(viewer);
            new ConfirmMenu(plugin(),
                    "Eliminar la arena '" + arena.id() + "'",
                    p -> {
                        if (plugin().getArenaManager().delete(arena.id())) {
                            Messages.sendRaw(p, "&cArena &f" + arena.id() + " &celiminada.");
                            new ArenaManagementMenu(plugin()).open(p);
                        }
                    },
                    p -> new ArenaManagementMenu(plugin()).open(p)
            ).open(viewer);
            return;
        }
        if (type.isRightClick()) {
            Sounds.click(viewer);
            ChatInput.await(viewer, "Escribe qué definir: pos1, pos2, grupo1 o grupo2", text -> {
                if (text == null) { new ArenaManagementMenu(plugin()).open(viewer); return; }
                String t = text.trim().toLowerCase();
                switch (t) {
                    case "pos1" -> arena.setPos1(viewer.getLocation());
                    case "pos2" -> arena.setPos2(viewer.getLocation());
                    case "1", "g1", "grupo1", "group1", "a" -> arena.setSpawnGroup1(viewer.getLocation());
                    case "2", "g2", "grupo2", "group2", "b" -> arena.setSpawnGroup2(viewer.getLocation());
                    default -> {
                        Messages.sendRaw(viewer, "&cDebe ser pos1, pos2, grupo1 o grupo2.");
                        new ArenaManagementMenu(plugin()).open(viewer);
                        return;
                    }
                }
                try { plugin().getArenaManager().save(arena); Messages.sendRaw(viewer, "&aPunto definido y guardado."); }
                catch (IOException ex) { Messages.sendRaw(viewer, "&cError: " + ex.getMessage()); }
                new ArenaManagementMenu(plugin()).open(viewer);
            });
            return;
        }
        Sounds.click(viewer);
        if (arena.center() != null) viewer.teleportAsync(arena.center());
        Messages.sendRaw(viewer, "&aTeleportado al centro de &f" + arena.id());
    }

    @Override
    protected void renderExtras(Player viewer) {
        set(45, new ItemBuilder(Material.OAK_DOOR).name("<gray>Volver").build(),
                (p, t) -> { Sounds.back(p); new AdminMenu(plugin()).open(p); });

        set(53, new ItemBuilder(Material.EMERALD)
                        .name("<#43d684><b>+ Crear nueva arena</b>")
                        .lore("<gray>Se creará en tu mundo actual.",
                              "<gray>Define pos1, pos2, grupo1 y grupo2.").glow().build(),
                (p, t) -> {
                    Sounds.click(p);
                    ChatInput.await(p, "Escribe el ID de la nueva arena", text -> {
                        if (text == null) { new ArenaManagementMenu(plugin()).open(p); return; }
                        if (!PluginIds.isSafeId(text)) {
                            Messages.sendRaw(p, "&cID inválido. Usa 2-32 caracteres alfanuméricos, _ o -.");
                            new ArenaManagementMenu(plugin()).open(p); return;
                        }
                        if (plugin().getArenaManager().get(text) != null) {
                            Messages.sendRaw(p, "&cYa existe una arena con ese ID.");
                            new ArenaManagementMenu(plugin()).open(p); return;
                        }
                        Arena arena = new Arena(text, "&f" + text, p.getWorld(), null, null, null, null);
                        plugin().getArenaManager().register(arena);
                        try { plugin().getArenaManager().save(arena); Messages.sendRaw(p, "&aArena &f" + text + " &acreada."); }
                        catch (IOException ex) { Messages.sendRaw(p, "&cError: " + ex.getMessage()); }
                        new ArenaManagementMenu(plugin()).open(p);
                    });
                });
    }

    private String marker(org.bukkit.Location loc) {
        return loc == null ? "<red>Falta" : "<green>OK";
    }
}

