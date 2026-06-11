package p.duelsEngine.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.ui.MainMenu;
import p.duelsEngine.util.Messages;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class DuelCommand implements CommandExecutor, TabCompleter {

    private final DuelsEngine plugin;
    /** invited -> (challenger -> expiry millis) */
    private final Map<UUID, Map<UUID, PendingRequest>> requests = new ConcurrentHashMap<>();

    public DuelCommand(DuelsEngine plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            Messages.send(sender, "player-only");
            return true;
        }
        if (!p.hasPermission("duelsengine.use")) {
            Messages.send(p, "no-permission");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("menu")) {
            new MainMenu(plugin).open(p);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "queue", "q" -> {
                if (args.length < 2) { p.sendMessage("§cUso: /duel queue <1v1|2v2|party>"); return true; }
                DuelMode mode = parseMode(args[1]);
                if (mode == null) { p.sendMessage("§cModo inválido."); return true; }
                boolean queued = plugin.getMatchmakingManager().enqueue(p, mode, KitType.PREDEFINED,
                        plugin.getKitManager().all().stream().findFirst().orElse(null));
                if (queued) {
                    Messages.send(p, "in-queue", Map.of("mode", mode.name(), "elo",
                            String.valueOf(eloOf(p)), "time", "0"));
                }
            }
            case "leave" -> {
                // Salir de cola y/o espectador
                if (plugin.getDuelManager().isInDuel(p.getUniqueId())) {
                    var d = plugin.getDuelManager().getDuel(p.getUniqueId());
                    if (d != null && d.spectators().contains(p.getUniqueId())) {
                        plugin.getDuelManager().removeSpectator(p);
                    }
                }
                plugin.getMatchmakingManager().leave(p.getUniqueId());
                Messages.send(p, "left-queue");
            }
            case "accept" -> {
                if (args.length < 2) { p.sendMessage("§cUso: /duel accept <jugador>"); return true; }
                Player ch = Bukkit.getPlayerExact(args[1]);
                if (ch == null) { Messages.send(p, "player-not-found", Map.of("player", args[1])); return true; }
                acceptRequest(p, ch);
            }
            case "deny" -> {
                if (args.length < 2) return true;
                Player ch = Bukkit.getPlayerExact(args[1]);
                if (ch == null) return true;
                Map<UUID, PendingRequest> map = requests.get(p.getUniqueId());
                if (map != null) map.remove(ch.getUniqueId());
                p.sendMessage("§cHas rechazado el duelo.");
            }
            case "cancel" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) return true;
                Map<UUID, PendingRequest> map = requests.get(target.getUniqueId());
                if (map != null) map.remove(p.getUniqueId());
                p.sendMessage("§eHas cancelado tu petición.");
            }
            case "stats" -> {
                String target = args.length >= 2 ? args[1] : p.getName();
                Player tp = Bukkit.getPlayerExact(target);
                if (tp == null) { Messages.send(p, "player-not-found", Map.of("player", target)); return true; }
                var prof = plugin.getProfileRepository().getCached(tp.getUniqueId());
                if (prof == null) { p.sendMessage("§cPerfil no cargado todavía."); return true; }
                int total = prof.getWins() + prof.getLosses() + prof.getDraws();
                double wr = total == 0 ? 0 : (prof.getWins() * 100.0 / total);
                p.sendMessage(Messages.raw("<#ff5cab>━━━━━━━━━━ <#5fc8ff>" + tp.getName() + " <#ff5cab>━━━━━━━━━━"));
                p.sendMessage(Messages.raw("<gray>Rango: " + plugin.getRankManager().rankOf(prof).displayName()));
                p.sendMessage(Messages.raw("<gray>ELO: <yellow>" + prof.getElo()));
                p.sendMessage(Messages.raw("<gray>V/D/E: <green>" + prof.getWins()
                        + " <gray>/ <red>" + prof.getLosses() + " <gray>/ <yellow>" + prof.getDraws()));
                p.sendMessage(Messages.raw("<gray>Winrate: <gold>" + String.format("%.1f%%", wr)));
            }
            case "top" -> new p.duelsEngine.ui.LeaderboardMenu(plugin).open(p);
            case "history" -> new p.duelsEngine.ui.HistoryMenu(plugin, p).open(p);
            case "rematch" -> {
                UUID last = plugin.getDuelManager().lastOpponentOf(p.getUniqueId());
                if (last == null) { p.sendMessage("§cNo tienes ningún oponente reciente."); return true; }
                Player opp = Bukkit.getPlayer(last);
                if (opp == null || !opp.isOnline()) { p.sendMessage("§cTu rival no está conectado."); return true; }
                if (plugin.getDuelManager().isInDuel(p.getUniqueId()) ||
                        plugin.getDuelManager().isInDuel(opp.getUniqueId())) {
                    Messages.send(p, "already-in-duel"); return true;
                }
                sendRequest(p, opp);
                p.sendMessage("§aRevancha enviada a §f" + opp.getName());
            }
            case "spectate", "spec" -> {
                if (args.length < 2) { p.sendMessage("§7/duel spectate <jugador>"); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { Messages.send(p, "player-not-found", Map.of("player", args[1])); return true; }
                var d = plugin.getDuelManager().getDuel(target.getUniqueId());
                if (d == null) { p.sendMessage("§cEse jugador no está en un duelo."); return true; }
                if (!plugin.getDuelManager().spectate(p, d))
                    p.sendMessage("§cNo puedes espectar (ya estás en un duelo o el duelo terminó).");
            }
            default -> {
                // /duel <jugador> => enviar reto 1v1 con kit actual
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { Messages.send(p, "player-not-found", Map.of("player", args[0])); return true; }
                if (target.equals(p)) { p.sendMessage("§cNo puedes retarte a ti mismo."); return true; }
                sendRequest(p, target);
            }
        }
        return true;
    }

    private void sendRequest(Player challenger, Player target) {
        if (!challenger.hasPermission("duelsengine.use") || !target.hasPermission("duelsengine.use")) {
            Messages.send(challenger, "no-permission");
            return;
        }
        if (plugin.getDuelManager().isInDuel(challenger.getUniqueId())
                || plugin.getDuelManager().isInDuel(target.getUniqueId())) {
            Messages.send(challenger, "already-in-duel");
            return;
        }
        if (plugin.getMatchmakingManager().isQueued(challenger.getUniqueId())
                || plugin.getMatchmakingManager().isQueued(target.getUniqueId())) {
            challenger.sendMessage("§cNo puedes retar a jugadores que están en cola.");
            return;
        }
        long timeout = plugin.getConfig().getInt("duel.request-timeout-seconds", 30) * 1000L;
        requests.computeIfAbsent(target.getUniqueId(), k -> new ConcurrentHashMap<>())
                .put(challenger.getUniqueId(),
                        new PendingRequest(DuelMode.ONE_V_ONE, KitType.CURRENT, null,
                                System.currentTimeMillis() + timeout));
        Messages.send(challenger, "duel-request-sent", Map.of("player", target.getName()));
        Messages.send(target, "duel-request-received", Map.of(
                "player", challenger.getName(),
                "time", String.valueOf(timeout / 1000)));
        // Botones clicables [✔ ACEPTAR] [✘ RECHAZAR]
        target.sendMessage(p.duelsEngine.util.Clickable.acceptDeny(challenger.getName()));
        p.duelsEngine.util.Sounds.click(target);
    }

    private void acceptRequest(Player target, Player challenger) {
        Map<UUID, PendingRequest> map = requests.get(target.getUniqueId());
        if (map == null) { Messages.send(target, "duel-request-expired"); return; }
        PendingRequest req = map.remove(challenger.getUniqueId());
        if (req == null || req.expiresAt < System.currentTimeMillis()) {
            Messages.send(target, "duel-request-expired");
            return;
        }
        if (plugin.getDuelManager().isInDuel(challenger.getUniqueId())
                || plugin.getDuelManager().isInDuel(target.getUniqueId())) {
            Messages.send(target, "already-in-duel");
            return;
        }
        plugin.getMatchmakingManager().leave(challenger.getUniqueId());
        plugin.getMatchmakingManager().leave(target.getUniqueId());
        plugin.getDuelManager().start(req.mode,
                List.of(challenger.getUniqueId()), List.of(target.getUniqueId()),
                req.kitType, req.kit, null);
    }

    private DuelMode parseMode(String s) {
        return switch (s.toLowerCase()) {
            case "1v1", "one", "solo" -> DuelMode.ONE_V_ONE;
            case "2v2", "duo", "team" -> DuelMode.TWO_V_TWO;
            case "party" -> DuelMode.PARTY;
            default -> null;
        };
    }

    private int eloOf(Player p) {
        var pf = plugin.getProfileRepository().getCached(p.getUniqueId());
        return pf == null ? plugin.getConfig().getInt("elo.start", 100) : pf.getElo();
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd,
                                      @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> base = new ArrayList<>(List.of(
                    "menu", "queue", "leave", "accept", "deny", "cancel",
                    "stats", "top", "history", "rematch", "spectate"));
            Bukkit.getOnlinePlayers().forEach(p -> base.add(p.getName()));
            return base;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("queue"))
            return List.of("1v1", "2v2", "party");
        if (args.length == 2)
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        return Collections.emptyList();
    }

    private record PendingRequest(DuelMode mode, KitType kitType, p.duelsEngine.kit.Kit kit, long expiresAt) {}
}

