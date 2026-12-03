package p.duelsEngine.ui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.practice.PracticeDifficulty;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;

import java.util.List;

public class PracticeMenu extends Menu {

    private final PracticeDifficulty selectedDifficulty;

    public PracticeMenu(DuelsEngine plugin) {
        this(plugin, PracticeDifficulty.NORMAL);
    }

    private PracticeMenu(DuelsEngine plugin, PracticeDifficulty selectedDifficulty) {
        super(plugin, 6, "<#5fc8ff>Practice");
        this.selectedDifficulty = selectedDifficulty == null ? PracticeDifficulty.NORMAL : selectedDifficulty;
    }

    @Override
    protected void build(Player viewer) {
        difficultyButton(10, PracticeDifficulty.EASY, Material.LIME_DYE);
        difficultyButton(13, PracticeDifficulty.NORMAL, Material.YELLOW_DYE);
        difficultyButton(16, PracticeDifficulty.HARD, Material.RED_DYE);

        List<String> enabled = plugin().getConfig().getStringList("kits.enabled-types");
        if (enabled.isEmpty()) enabled = List.of("PREDEFINED", "CURRENT", "MIRROR");

        if (enabled.contains("CURRENT")) {
            set(28, new ItemBuilder(Material.CHEST)
                            .name("<#ffd700><b>Kit actual</b>")
                            .lore("<gray>Dificultad: <white>" + selectedDifficulty.displayName())
                            .glow().build(),
                    (p, t) -> startPractice(p, KitType.CURRENT, null));
        }
        if (enabled.contains("MIRROR")) {
            set(30, new ItemBuilder(Material.GLASS)
                            .name("<#a455ff><b>Kit espejo</b>")
                            .lore("<gray>Dificultad: <white>" + selectedDifficulty.displayName())
                            .glow().build(),
                    (p, t) -> startPractice(p, KitType.MIRROR, null));
        }

        if (enabled.contains("PREDEFINED")) {
            int slot = 32;
            for (Kit kit : plugin().getKitManager().all()) {
                if (slot >= 44) break;
                if (slot % 9 == 8) slot += 2;
                set(slot, new ItemBuilder(kit.icon())
                                .name("<#5fc8ff>" + kit.promoDisplayName())
                                .lore("<gray>Dificultad: <white>" + selectedDifficulty.displayName())
                                .glow().build(),
                        (p, t) -> startPractice(p, KitType.PREDEFINED, kit));
                slot++;
            }
            if (plugin().getKitManager().all().isEmpty()) {
                set(32, new ItemBuilder(Material.BARRIER)
                        .name("<red>No hay kits")
                        .lore("<gray>Crea un kit desde el menú admin.").build());
            }
        }

        set(49, new ItemBuilder(Material.ARROW).name("<gray>Volver").build(),
                (p, t) -> new MainMenu(plugin()).open(p));
    }

    private void difficultyButton(int slot, PracticeDifficulty difficulty, Material material) {
        boolean selected = selectedDifficulty == difficulty;
        ItemBuilder builder = new ItemBuilder(material)
                .name((selected ? "<green><b>" : "<gray>") + difficulty.displayName())
                .lore(selected ? "<green>Seleccionada" : "<gray>Click para seleccionar");
        if (selected) builder.glow();
        ItemStack item = builder.build();
        set(slot, item,
                (p, t) -> new PracticeMenu(plugin(), difficulty).open(p));
    }

    private void startPractice(Player player, KitType type, Kit kit) {
        if (plugin().getDuelManager().isInDuel(player.getUniqueId())) {
            Messages.send(player, "already-in-duel");
            return;
        }
        plugin().getMatchmakingManager().leave(player.getUniqueId());
        player.closeInventory();
        if (!plugin().requestPracticeStart(player, selectedDifficulty, type, kit)) {
            Messages.sendRaw(player, "<red>No se pudo iniciar la práctica. Revisa que haya una arena libre.");
        }
    }
}
