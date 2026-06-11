package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.util.ItemBuilder;

import java.util.List;

/**
 * Selector de tipo de kit (Predefinido, Actual, Espejo) -> luego abre KitSelectorMenu si hace falta.
 */
public class ModeFlowMenu extends Menu {

    private final DuelMode mode;

    public ModeFlowMenu(DuelsEngine plugin, DuelMode mode) {
        super(plugin, 3, "<#ff5cab>Tipo de kit");
        this.mode = mode;
    }

    @Override
    protected void build(Player viewer) {
        List<String> enabled = plugin().getConfig().getStringList("kits.enabled-types");
        if (enabled.isEmpty()) enabled = List.of("PREDEFINED", "CURRENT", "MIRROR");

        if (enabled.contains("PREDEFINED")) {
            set(11, new ItemBuilder(Material.DIAMOND_CHESTPLATE)
                    .name("<#5fc8ff><b>Kit predefinido</b>")
                    .lore("<gray>Elige uno de los kits del menú.").glow().build(),
                    (p, t) -> new KitSelectorMenu(plugin(), mode).open(p));
        }
        if (enabled.contains("CURRENT")) {
            set(13, new ItemBuilder(Material.CHEST)
                    .name("<#ffd700><b>Kit actual</b>")
                    .lore("<gray>Cada jugador conserva su inventario.").glow().build(),
                    (p, t) -> startQueue(p, KitType.CURRENT, null));
        }
        if (enabled.contains("MIRROR")) {
            set(15, new ItemBuilder(Material.GLASS)
                    .name("<#a455ff><b>Kit espejo</b>")
                    .lore("<gray>Tu kit se copia para los dos jugadores.").glow().build(),
                    (p, t) -> startQueue(p, KitType.MIRROR, null));
        }

        set(22, new ItemBuilder(Material.ARROW).name("<gray>Volver").build(),
                (p, t) -> new MainMenu(plugin()).open(p));
    }

    private void startQueue(Player p, KitType type, p.duelsEngine.kit.Kit kit) {
        p.closeInventory();
        if (mode == DuelMode.PARTY) {
            // En party, el líder lanza una pelea contra otra party (no implementado en v1: convertimos en 1v1 casual)
            p.sendMessage("§eParty: lanza un duelo casual con /duel <jugador>.");
            return;
        }
        plugin().getMatchmakingManager().enqueue(p, mode, type, kit);
        p.sendMessage("§aHas entrado a la cola de §f" + mode.name() + "§a (" + type.name() + ")");
    }
}

