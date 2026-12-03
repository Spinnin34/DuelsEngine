package p.duelsEngine.practice;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.ui.PracticeMenu;
import p.duelsEngine.util.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PracticeCommand implements CommandExecutor, TabCompleter {

    private final DuelsEngine plugin;

    public PracticeCommand(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            Messages.send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("duelsengine.use")) {
            Messages.send(player, "no-permission");
            return true;
        }
        if (!plugin.getConfig().getBoolean("practice.enabled", true)) {
            Messages.sendRaw(player, "<red>La práctica contra bots está desactivada.");
            return true;
        }
        if (plugin.getDuelManager().isInDuel(player.getUniqueId())) {
            Messages.send(player, "already-in-duel");
            return true;
        }
        plugin.getMatchmakingManager().leave(player.getUniqueId());

        if (args.length == 0) {
            new PracticeMenu(plugin).open(player);
            return true;
        }

        PracticeDifficulty difficulty = args.length >= 1 ? PracticeDifficulty.parse(args[0]) : PracticeDifficulty.NORMAL;
        KitSelection selection = selectKit(args.length >= 2 ? args[1] : null);
        if (selection == null) {
            if (args.length >= 2) {
                Messages.sendRaw(player, "<red>El kit <white>" + args[1] + "</white> no existe.");
            } else {
                Messages.sendRaw(player, "<red>No hay kits disponibles para practicar.");
            }
            return true;
        }
        if (!plugin.requestPracticeStart(player, difficulty,
                selection.kitType(), selection.kit())) {
            Messages.sendRaw(player, "<red>No se pudo iniciar la práctica. Revisa que haya una arena libre.");
        }
        return true;
    }

    private KitSelection selectKit(String value) {
        if (value != null) {
            String normalized = value.toLowerCase(Locale.ROOT);
            if (normalized.equals("current")) return new KitSelection(KitType.CURRENT, null);
            if (normalized.equals("mirror")) return new KitSelection(KitType.MIRROR, null);
            Kit kit = plugin.getKitManager().get(value);
            if (kit != null) return new KitSelection(KitType.PREDEFINED, kit);
            return null;
        }
        Kit first = plugin.getKitManager().all().stream().findFirst().orElse(null);
        return first == null ? null : new KitSelection(KitType.PREDEFINED, first);
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) return List.of("easy", "normal", "hard");
        if (args.length == 2) {
            List<String> values = new ArrayList<>(List.of("current", "mirror"));
            plugin.getKitManager().all().forEach(kit -> values.add(kit.id()));
            return values;
        }
        return List.of();
    }

    private record KitSelection(KitType kitType, Kit kit) {}
}
