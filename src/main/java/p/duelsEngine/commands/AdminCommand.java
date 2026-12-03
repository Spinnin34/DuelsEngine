package p.duelsEngine.commands;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.arena.Arena;
import p.duelsEngine.database.SqliteToMysqlMigrator;
import p.duelsEngine.kit.Kit;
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
            if (!(sender instanceof Player p)) { Messages.sendRaw(sender, "&7/duelsadmin <menu|reload|arena|kit|stats|elo|migratemysql>"); return true; }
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
            case "stats" -> {
                Messages.sendRaw(sender, "&7Duelos activos: &f" + plugin.getDuelManager().activeDuels().size()
                        + " &7| Cola: &f" + plugin.getMatchmakingManager().size()
                        + " &7| Arenas: &f" + plugin.getArenaManager().all().size()
                        + " &7| Kits: &f" + plugin.getKitManager().all().size());
                if (plugin.getTransferManager() != null) {
                    Messages.sendRaw(sender, plugin.getTransferManager().statusLine());
                }
            }
            case "elo" -> handleElo(sender, args);
            case "migratemysql" -> handleMysqlMigration(sender, args);
            case "experimental", "experimentalbossbar", "bossbarx" -> handleExperimentalBossBar(sender, args);
            default -> Messages.sendRaw(sender, "&cSubcomando desconocido. Usa /duelsadmin menu");
        }
        return true;
    }

    private void handleExperimentalBossBar(CommandSender sender, String[] args) {
        var integration = plugin.getCustomNameplatesBossBarIntegration();
        if (integration == null) {
            Messages.sendRaw(sender, "&cLa integración experimental no está inicializada.");
            return;
        }
        if (args.length < 2 || args[1].equalsIgnoreCase("status")) {
            Messages.sendRaw(sender, integration.statusLine());
            Messages.sendRaw(sender, "&7Uso: &f/duelsadmin experimental <on|off|status|reload>");
            return;
        }
        switch (args[1].toLowerCase()) {
            case "on", "enable", "activar" -> {
                boolean hooked = integration.setEnabled(true, true);
                Messages.sendRaw(sender, "&aBossbar experimental activada.");
                if (!hooked) {
                    Messages.sendRaw(sender, "&eCustomNameplates no está disponible ahora mismo. Se enganchará cuando el plugin cargue.");
                }
            }
            case "off", "disable", "desactivar" -> {
                integration.setEnabled(false, true);
                Messages.sendRaw(sender, "&cBossbar experimental desactivada.");
            }
            case "reload", "rehook" -> {
                integration.reload();
                Messages.sendRaw(sender, integration.statusLine());
            }
            default -> Messages.sendRaw(sender, "&7/duelsadmin experimental <on|off|status|reload>");
        }
    }

    @SuppressWarnings("deprecation")
    private void handleElo(CommandSender sender, String[] args) {
        if (args.length < 4) {
            Messages.sendRaw(sender, "&7/duelsadmin elo <jugador> <set|add|remove> <cantidad>");
            Messages.sendRaw(sender, "&8Ejemplos: &f/duelsadmin elo Ahmed add 250 &8| &f/duelsadmin elo Ahmed set 1200");
            return;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        String targetName = target.getName() == null ? args[1] : target.getName();
        String action = args[2].toLowerCase();
        int amount;
        try {
            amount = Integer.parseInt(args[3]);
        } catch (NumberFormatException e) {
            Messages.sendRaw(sender, "&cLa cantidad debe ser un número entero.");
            return;
        }
        if (amount < 0) {
            Messages.sendRaw(sender, "&cUsa una cantidad positiva. Para quitar ELO usa &fremove&c.");
            return;
        }

        java.util.concurrent.CompletableFuture<p.duelsEngine.database.ProfileRepository.ManualEloResult> future;
        switch (action) {
            case "set" -> future = plugin.getProfileRepository().setManualElo(target.getUniqueId(), targetName, amount);
            case "add" -> future = plugin.getProfileRepository().addManualElo(target.getUniqueId(), targetName, amount);
            case "remove", "take", "del" -> future = plugin.getProfileRepository().addManualElo(target.getUniqueId(), targetName, -amount);
            default -> {
                Messages.sendRaw(sender, "&cAcción inválida. Usa &fset&c, &fadd&c o &fremove&c.");
                return;
            }
        }

        Messages.sendRaw(sender, "&eActualizando ELO de &f" + targetName + "&e...");
        future.whenComplete((result, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (error != null) {
                plugin.getLogger().warning("Error actualizando ELO manual: " + error.getMessage());
                Messages.sendRaw(sender, "&cNo se pudo actualizar el ELO: &f" + error.getMessage());
                return;
            }
            String delta = result.delta() >= 0 ? "+" + result.delta() : String.valueOf(result.delta());
            Messages.sendRaw(sender, "&aELO actualizado para &f" + result.name()
                    + "&a: &e" + result.oldElo() + " &7-> &e" + result.newElo()
                    + " &8(" + delta + ")");
            Messages.sendRaw(sender, "&7Nota: si tiene 0 partidas, no saldrá en el top hasta jugar una.");
        }));
    }

    private void handleMysqlMigration(CommandSender sender, String[] args) {
        if (args.length < 2 || !args[1].equalsIgnoreCase("confirm")) {
            Messages.sendRaw(sender, "&eEsto copiará SQLite a MySQL usando la sección &fdatabase&e del config.yml.");
            Messages.sendRaw(sender, "&eNo borra SQLite. En MySQL hará upsert de players, kit stats y duelos.");
            Messages.sendRaw(sender, "&7Usa: &f/duelsadmin migratemysql confirm");
            return;
        }

        Messages.sendRaw(sender, "&eMigración SQLite -> MySQL iniciada en segundo plano...");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                SqliteToMysqlMigrator.MigrationResult result =
                        new SqliteToMysqlMigrator(plugin).migrate();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Messages.sendRaw(sender, "&aMigración completada.");
                    Messages.sendRaw(sender, "&7Players: &f" + result.players()
                            + " &7| Kit stats: &f" + result.kitStats()
                            + " &7| Duel records: &f" + result.duelRecords()
                            + " &7| Total: &f" + result.total());
                });
            } catch (Exception e) {
                plugin.getLogger().severe("Error migrando SQLite a MySQL: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                        Messages.sendRaw(sender, "&cError migrando a MySQL: &f" + e.getMessage()));
            }
        });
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
            case "promo" -> {
                if (args.length < 4) {
                    Messages.sendRaw(p, "&7/duelsadmin kit promo <kit> <tag|off>");
                    Messages.sendRaw(p, "&8Ejemplo: &f/duelsadmin kit promo iron &#ff5cab&lNEW");
                    return;
                }
                Kit kit = plugin.getKitManager().get(args[2]);
                if (kit == null) {
                    Messages.sendRaw(p, "&cNo existe ese kit.");
                    return;
                }
                try {
                    plugin.getKitManager().setPromoTag(kit, String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length)));
                    Kit updated = plugin.getKitManager().get(kit.id());
                    Messages.sendRaw(p, "&aPromo del kit &f" + updated.id() + " &aactualizada: &f"
                            + (updated.hasPromoTag() ? updated.promoTag() : "Sin tag"));
                } catch (IOException e) {
                    Messages.sendRaw(p, "&cError: " + e.getMessage());
                }
            }
            case "list" -> {
                Messages.sendRaw(p, "&eKits (" + plugin.getKitManager().all().size() + "):");
                plugin.getKitManager().all().forEach(k ->
                        Messages.sendRaw(p, "&7- &f" + k.id() + " &7(" + k.icon().name() + ") &8- &f"
                                + k.promoDisplayName()));
            }
            default -> Messages.sendRaw(p, "&cSubcomando desconocido.");
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd,
                                      @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("duelsengine.admin")) return Collections.emptyList();
        if (args.length == 1) return filter(List.of("menu", "reload", "arena", "kit", "stats", "elo", "migratemysql", "experimental", "experimentalbossbar", "bossbarx"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("elo"))
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("elo"))
            return filter(List.of("set", "add", "remove"), args[2]);
        if (args.length == 4 && args[0].equalsIgnoreCase("elo"))
            return filter(List.of("50", "100", "250", "500", "1000"), args[3]);
        if (args.length == 2 && args[0].equalsIgnoreCase("migratemysql"))
            return filter(List.of("confirm"), args[1]);
        if (args.length == 2 && (args[0].equalsIgnoreCase("experimental") || args[0].equalsIgnoreCase("experimentalbossbar") || args[0].equalsIgnoreCase("bossbarx")))
            return filter(List.of("on", "off", "status", "reload"), args[1]);
        if (args.length == 2 && args[0].equalsIgnoreCase("arena"))
            return filter(List.of("create", "setpos", "setspawn", "save", "delete", "list"), args[1]);
        if (args.length == 2 && args[0].equalsIgnoreCase("kit"))
            return filter(List.of("save", "delete", "list", "promo"), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("arena") &&
                List.of("setpos", "setspawn", "save", "delete").contains(args[1].toLowerCase()))
            return filter(plugin.getArenaManager().all().stream().map(Arena::id).toList(), args[2]);
        if (args.length == 4 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("setpos"))
            return filter(List.of("pos1", "pos2"), args[3]);
        if (args.length == 4 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("setspawn"))
            return filter(List.of("grupo1", "grupo2", "g1", "g2", "A", "B"), args[3]);
        if (args.length == 3 && args[0].equalsIgnoreCase("kit") &&
                List.of("delete", "promo").contains(args[1].toLowerCase()))
            return filter(plugin.getKitManager().all().stream().map(p.duelsEngine.kit.Kit::id).toList(), args[2]);
        if (args.length == 4 && args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("promo"))
            return filter(List.of("NEW", "PREVIEW", "HOT", "LIMITED", "SALE", "BETA", "off"), args[3]);
        return Collections.emptyList();
    }

    private List<String> filter(List<String> opts, String prefix) {
        String p2 = prefix.toLowerCase();
        return opts.stream().filter(o -> o.toLowerCase().startsWith(p2)).collect(Collectors.toList());
    }
}
