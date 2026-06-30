package p.duelsEngine.commands;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.arena.Arena;
import p.duelsEngine.ui.admin.AdminMenu;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.PluginIds;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

public class AdminCommand implements CommandExecutor, TabCompleter {

    private final DuelsEngine plugin;
    public AdminCommand(DuelsEngine plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("duelsengine.admin")) {
            Messages.sendRaw(sender, "&cSin permiso."); return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("menu")) {
            if (!(sender instanceof Player p)) { Messages.sendRaw(sender, "&7/duelsadmin <menu|reload|arena|kit|stats>"); return true; }
            new AdminMenu(plugin).open(p);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "reload" -> {
                plugin.reloadConfig();
                plugin.reloadAll();
                Messages.sendRaw(sender, "&aDuelsEngine recargado.");
            }
            case "arena" -> {
                if (!(sender instanceof Player p)) { Messages.sendRaw(sender, "&cSolo jugadores."); return true; }
                if (args.length < 2) {
                    Messages.sendRaw(p, "&7/duelsadmin arena <create|setpos|setspawn|save|delete|list> ..."); return true;
                }
                handleArena(p, args);
            }
            case "kit" -> {
                if (!(sender instanceof Player p)) { Messages.sendRaw(sender, "&cSolo jugadores."); return true; }
                if (args.length < 2) { Messages.sendRaw(p, "&7/duelsadmin kit <save|delete|list> ..."); return true; }
                handleKit(p, args);
            }
            case "stats" -> Messages.sendRaw(sender, "&7Duelos activos: &f" + plugin.getDuelManager().activeDuels().size()
                    + " &7| Cola: &f" + plugin.getMatchmakingManager().size()
                    + " &7| Arenas: &f" + plugin.getArenaManager().all().size()
                    + " &7| Kits: &f" + plugin.getKitManager().all().size());
            default -> Messages.sendRaw(sender, "&cSubcomando desconocido. Usa /duelsadmin menu");
        }
        return true;
    }

    private void handleArena(Player p, String[] args) {
        String sub = args[1].toLowerCase();
        switch (sub) {
            case "create" -> {
                if (args.length < 3) { Messages.sendRaw(p, "&7/duelsadmin arena create <id>"); return; }
                String id = args[2];
                if (!PluginIds.isSafeId(id)) { Messages.sendRaw(p, "&cID inválido. Usa 2-32 caracteres alfanuméricos, _ o -."); return; }
                if (plugin.getArenaManager().get(id) != null) { Messages.sendRaw(p, "&cYa existe."); return; }
                Arena arena = new Arena(id, "&f" + id, p.getWorld(), null, null, null, null);
                plugin.getArenaManager().register(arena);
                save(arena, p);
                Messages.sendRaw(p, "&eAhora define &fpos1&e, &fpos2&e, &fgrupo1&e y &fgrupo2&e.");
            }
            case "setpos" -> {
                if (args.length < 4) { Messages.sendRaw(p, "&7/duelsadmin arena setpos <id> <pos1|pos2>"); return; }
                Arena arena = plugin.getArenaManager().get(args[2]);
                if (arena == null) { Messages.sendRaw(p, "&cArena no existe."); return; }
                String pos = args[3].toLowerCase();
                if (!pos.equals("pos1") && !pos.equals("pos2")) { Messages.sendRaw(p, "&cPosición: pos1 o pos2."); return; }
                if (pos.equals("pos1")) arena.setPos1(p.getLocation());
                else arena.setPos2(p.getLocation());
                save(arena, p);
                Messages.sendRaw(p, "&a" + pos + " definida en tu ubicación.");
            }
            case "setspawn" -> {
                if (args.length < 4) { Messages.sendRaw(p, "&7/duelsadmin arena setspawn <id> <grupo1|grupo2>"); return; }
                Arena arena = plugin.getArenaManager().get(args[2]);
                if (arena == null) { Messages.sendRaw(p, "&cArena no existe."); return; }
                int group = parseSpawnGroup(args[3]);
                if (group == 0) { Messages.sendRaw(p, "&cGrupo: grupo1 o grupo2."); return; }
                if (group == 1) arena.setSpawnGroup1(p.getLocation());
                else arena.setSpawnGroup2(p.getLocation());
                save(arena, p);
                Messages.sendRaw(p, "&aSpawn &fgrupo" + group + " &adefinido.");
            }
            case "save" -> {
                if (args.length < 3) return;
                Arena arena = plugin.getArenaManager().get(args[2]);
                if (arena == null) { Messages.sendRaw(p, "&cArena no existe."); return; }
                save(arena, p);
            }
            case "delete" -> {
                if (args.length < 3) return;
                if (plugin.getArenaManager().delete(args[2])) Messages.sendRaw(p, "&cArena eliminada.");
                else Messages.sendRaw(p, "&cNo existe.");
            }
            case "list" -> {
                Messages.sendRaw(p, "&eArenas (" + plugin.getArenaManager().all().size() + "):");
                plugin.getArenaManager().all().forEach(a ->
                        Messages.sendRaw(p, "&7- &f" + a.id() + " &7(" + a.world().getName()
                                + ", " + (a.isComplete() ? "&acompleta" : "&eincompleta")
                                + ", " + (a.isInUse() ? "&cen uso" : "&alibre") + "&7)"));
            }
            default -> Messages.sendRaw(p, "&cSubcomando desconocido.");
        }
    }

    private void save(Arena arena, Player p) {
        try { plugin.getArenaManager().save(arena); Messages.sendRaw(p, "&aArena &f" + arena.id() + " &aguardada."); }
        catch (IOException e) { Messages.sendRaw(p, "&cError: " + e.getMessage()); }
    }

    private int parseSpawnGroup(String input) {
        return switch (input.toLowerCase()) {
            case "1", "g1", "grupo1", "group1", "a" -> 1;
            case "2", "g2", "grupo2", "group2", "b" -> 2;
            default -> 0;
        };
    }

    private void handleKit(Player p, String[] args) {
        String sub = args[1].toLowerCase();
        switch (sub) {
            case "save" -> {
                if (args.length < 3) { Messages.sendRaw(p, "&7/duelsadmin kit save <id>"); return; }
                if (!PluginIds.isSafeId(args[2])) { Messages.sendRaw(p, "&cID inválido. Usa 2-32 caracteres alfanuméricos, _ o -."); return; }
                try {
                    plugin.getKitManager().saveFromPlayer(p, args[2], "&f" + args[2], Material.DIAMOND_SWORD);
                    Messages.sendRaw(p, "&aKit &f" + args[2] + " &aguardado.");
                } catch (IOException e) { Messages.sendRaw(p, "&cError: " + e.getMessage()); }
            }
            case "delete" -> {
                if (args.length < 3) return;
                if (plugin.getKitManager().delete(args[2])) Messages.sendRaw(p, "&cKit eliminado.");
                else Messages.sendRaw(p, "&cNo existe.");
            }
            case "list" -> {
                Messages.sendRaw(p, "&eKits (" + plugin.getKitManager().all().size() + "):");
                plugin.getKitManager().all().forEach(k ->
                        Messages.sendRaw(p, "&7- &f" + k.id() + " &7(" + k.icon().name() + ")"));
            }
            default -> Messages.sendRaw(p, "&cSubcomando desconocido.");
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd,
                                      @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("duelsengine.admin")) return Collections.emptyList();
        if (args.length == 1) return filter(List.of("menu", "reload", "arena", "kit", "stats"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("arena"))
            return filter(List.of("create", "setpos", "setspawn", "save", "delete", "list"), args[1]);
        if (args.length == 2 && args[0].equalsIgnoreCase("kit"))
            return filter(List.of("save", "delete", "list"), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("arena") &&
                List.of("setpos", "setspawn", "save", "delete").contains(args[1].toLowerCase()))
            return filter(plugin.getArenaManager().all().stream().map(Arena::id).toList(), args[2]);
        if (args.length == 4 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("setpos"))
            return filter(List.of("pos1", "pos2"), args[3]);
        if (args.length == 4 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("setspawn"))
            return filter(List.of("grupo1", "grupo2", "g1", "g2", "A", "B"), args[3]);
        if (args.length == 3 && args[0].equalsIgnoreCase("kit") &&
                List.of("delete").contains(args[1].toLowerCase()))
            return filter(plugin.getKitManager().all().stream().map(p.duelsEngine.kit.Kit::id).toList(), args[2]);
        return Collections.emptyList();
    }

    private List<String> filter(List<String> opts, String prefix) {
        String p2 = prefix.toLowerCase();
        return opts.stream().filter(o -> o.toLowerCase().startsWith(p2)).collect(Collectors.toList());
    }
}
