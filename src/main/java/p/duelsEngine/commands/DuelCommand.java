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
import p.duelsEngine.party.Party;
import p.duelsEngine.ui.HistoryMenu;
import p.duelsEngine.ui.MainMenu;
import p.duelsEngine.ui.PartyMenu;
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
                if (args.length < 2) { Messages.sendRaw(p, "<red>Uso: /duel queue <1v1|2v2|party>"); return true; }
                DuelMode mode = parseMode(args[1]);
                if (mode == null) { Messages.sendRaw(p, "<red>Modo inválido."); return true; }
                boolean queued = plugin.getMatchmakingManager().enqueue(p, mode, KitType.PREDEFINED,
                        plugin.getKitManager().all().stream().findFirst().orElse(null));
                if (queued) {
                    Messages.send(p, "in-queue", Map.of("mode", mode.displayName(), "elo",
                            String.valueOf(eloOf(p)), "time", "0"));
                }
            }
            case "joinqueue" -> joinQueueFromChat(p, args);
            case "quick", "rapido", "rápido" -> plugin.getMatchmakingManager().enqueueQuick(p);
            case "party" -> handlePartyCommand(p, args);
            case "leave" -> {
                // Salir de cola y/o espectador
                boolean leftQueue = plugin.getMatchmakingManager().leave(p.getUniqueId());
                if (plugin.getDuelManager().isInDuel(p.getUniqueId())) {
                    var d = plugin.getDuelManager().getDuel(p.getUniqueId());
                    if (d != null && d.spectators().contains(p.getUniqueId())) {
                        plugin.getDuelManager().removeSpectator(p);
                        return true;
                    }
                    Messages.sendRaw(p, "<red>No puedes salir de un duelo en curso con este comando.");
                    return true;
                }
                if (leftQueue) Messages.send(p, "left-queue");
                else Messages.sendRaw(p, "<yellow>No estas en cola.");
            }
            case "accept" -> {
                if (args.length < 2) { Messages.sendRaw(p, "<red>Uso: /duel accept <jugador>"); return true; }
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
                Messages.sendRaw(p, "<red>Has rechazado el duelo.");
            }
            case "cancel" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) return true;
                Map<UUID, PendingRequest> map = requests.get(target.getUniqueId());
                if (map != null) map.remove(p.getUniqueId());
                Messages.sendRaw(p, "<yellow>Has cancelado tu petición.");
            }
            case "stats" -> {
                String target = args.length >= 2 ? args[1] : p.getName();
                Player tp = Bukkit.getPlayerExact(target);
                if (tp == null) { Messages.send(p, "player-not-found", Map.of("player", target)); return true; }
                var prof = plugin.getProfileRepository().getCached(tp.getUniqueId());
                if (prof == null) { Messages.sendRaw(p, "<red>Perfil no cargado todavía."); return true; }
                int total = prof.getWins() + prof.getLosses() + prof.getDraws();
                double wr = total == 0 ? 0 : (prof.getWins() * 100.0 / total);
                Messages.sendRaw(p, "<#ff5cab>━━━━━━━━━━ <#5fc8ff>" + tp.getName() + " <#ff5cab>━━━━━━━━━━");
                Messages.sendRaw(p, "<gray>Rango: " + plugin.getRankManager().rankOf(prof).displayName());
                Messages.sendRaw(p, "<gray>ELO total: <yellow>" + plugin.getRankManager().totalElo(prof));
                Messages.sendRaw(p, "<gray>V/D/E: <green>" + prof.getWins()
                        + " <gray>/ <red>" + prof.getLosses() + " <gray>/ <yellow>" + prof.getDraws());
                Messages.sendRaw(p, "<gray>Winrate: <gold>" + String.format("%.1f%%", wr));
            }
            case "top" -> new p.duelsEngine.ui.LeaderboardMenu(plugin).open(p);
            case "history" -> HistoryMenu.openFromDatabase(plugin, p);
            case "rematch" -> {
                UUID last = plugin.getDuelManager().lastOpponentOf(p.getUniqueId());
                if (last == null) { Messages.sendRaw(p, "<red>No tienes ningún oponente reciente."); return true; }
                Player opp = Bukkit.getPlayer(last);
                if (opp == null || !opp.isOnline()) { Messages.sendRaw(p, "<red>Tu rival no está conectado."); return true; }
                if (plugin.getDuelManager().isInDuel(p.getUniqueId()) ||
                        plugin.getDuelManager().isInDuel(opp.getUniqueId())) {
                    Messages.send(p, "already-in-duel"); return true;
                }
                sendRequest(p, opp);
                Messages.sendRaw(p, "<green>Revancha enviada a <white>" + opp.getName());
            }
            case "spectate", "spec" -> {
                if (args.length < 2) { Messages.sendRaw(p, "<gray>/duel spectate <jugador>"); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { Messages.send(p, "player-not-found", Map.of("player", args[1])); return true; }
                var d = plugin.getDuelManager().getDuel(target.getUniqueId());
                if (d == null) { Messages.sendRaw(p, "<red>Ese jugador no está en un duelo."); return true; }
                if (!plugin.getDuelManager().spectate(p, d))
                    Messages.sendRaw(p, "<red>No puedes espectar (ya estás en un duelo o el duelo terminó).");
            }
            default -> {
                // /duel <jugador> => enviar reto 1v1 con kit actual
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { Messages.send(p, "player-not-found", Map.of("player", args[0])); return true; }
                if (target.equals(p)) { Messages.sendRaw(p, "<red>No puedes retarte a ti mismo."); return true; }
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
            Messages.sendRaw(challenger, "<red>No puedes retar a jugadores que están en cola.");
            return;
        }
        if (plugin.getPartyManager().getParty(challenger.getUniqueId()) != null
                || plugin.getPartyManager().getParty(target.getUniqueId()) != null) {
            Messages.sendRaw(challenger, "<red>No puedes retar mientras estás en una party.");
            return;
        }
        // Limpiar peticiones expiradas antes de crear una nueva
        requests.values().forEach(m -> m.entrySet().removeIf(e -> e.getValue().expiresAt < System.currentTimeMillis()));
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
        plugin.requestDuelStart(req.mode,
                List.of(challenger.getUniqueId()), List.of(target.getUniqueId()),
                req.kitType, req.kit);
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
        return pf == null ? plugin.getConfig().getInt("elo.start", 100)
                : plugin.getRankManager().totalElo(pf);
    }

    private void joinQueueFromChat(Player p, String[] args) {
        if (args.length < 4) {
            Messages.sendRaw(p, "<red>Esta invitación de cola ya no es válida.");
            return;
        }
        DuelMode mode = parseMode(args[1]);
        if (mode == null || mode == DuelMode.PARTY) {
            Messages.sendRaw(p, "<red>Modo inválido.");
            return;
        }
        KitType kitType;
        try {
            kitType = KitType.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            Messages.sendRaw(p, "<red>Tipo de kit inválido.");
            return;
        }

        p.duelsEngine.kit.Kit kit = null;
        if (kitType == KitType.PREDEFINED) {
            kit = plugin.getKitManager().get(args[3]);
            if (kit == null) {
                Messages.sendRaw(p, "<red>Ese kit ya no está disponible.");
                return;
            }
        }

        String groupId = args.length >= 5 ? args[4] : null;
        boolean queued = plugin.getMatchmakingManager().enqueueFromChat(p, mode, kitType, kit, groupId);
        if (queued) {
            Messages.send(p, "in-queue", Map.of("mode", mode.displayName(), "elo",
                    String.valueOf(eloOf(p)), "time", "0"));
        }
    }

    private void handlePartyCommand(Player p, String[] args) {
        if (!p.hasPermission("duelsengine.party")) {
            Messages.sendRaw(p, "<red>No tienes permiso para usar parties.");
            return;
        }
        if (args.length == 1) {
            new PartyMenu(plugin).open(p);
            return;
        }
        switch (args[1].toLowerCase()) {
            case "menu", "open", "inventario" -> new PartyMenu(plugin).open(p);
            case "create" -> plugin.getPartyManager().create(p);
            case "invite" -> {
                if (args.length < 3) { Messages.sendRaw(p, "<red>Uso: /duels party invite <jugador>"); return; }
                Player target = Bukkit.getPlayerExact(args[2]);
                if (target == null) { Messages.send(p, "player-not-found", Map.of("player", args[2])); return; }
                if (target.equals(p)) { Messages.sendRaw(p, "<red>No puedes invitarte a ti mismo."); return; }
                plugin.getPartyManager().invite(p, target);
            }
            case "accept" -> {
                if (args.length < 3) { Messages.sendRaw(p, "<red>Uso: /duels party accept <jugador>"); return; }
                Player leader = Bukkit.getPlayerExact(args[2]);
                if (leader == null) { Messages.send(p, "player-not-found", Map.of("player", args[2])); return; }
                if (!plugin.getPartyManager().accept(p, leader)) Messages.sendRaw(p, "<red>No hay invitación válida.");
            }
            case "kick" -> {
                if (args.length < 3) { Messages.sendRaw(p, "<red>Uso: /duels party kick <jugador>"); return; }
                Player target = Bukkit.getPlayerExact(args[2]);
                if (target == null) { Messages.send(p, "player-not-found", Map.of("player", args[2])); return; }
                if (!plugin.getPartyManager().kick(p, target)) Messages.sendRaw(p, "<red>No puedes expulsar a ese jugador.");
            }
            case "giveowner", "owner", "leader" -> {
                if (args.length < 3) { Messages.sendRaw(p, "<red>Uso: /duels party giveowner <jugador>"); return; }
                Player target = Bukkit.getPlayerExact(args[2]);
                if (target == null) { Messages.send(p, "player-not-found", Map.of("player", args[2])); return; }
                if (!plugin.getPartyManager().transferOwner(p, target)) {
                    Messages.sendRaw(p, "<red>No puedes transferir la party a ese jugador.");
                }
            }
            case "leave" -> plugin.getPartyManager().leave(p);
            case "disband" -> {
                Party party = plugin.getPartyManager().getParty(p.getUniqueId());
                if (party != null && party.leader().equals(p.getUniqueId())) plugin.getPartyManager().disband(party);
                else Messages.sendRaw(p, "<red>Sólo el líder puede disolver la party.");
            }
            case "list" -> sendPartyList(p);
            default -> Messages.sendRaw(p, "<gray>/duels party <create|invite|accept|kick|giveowner|menu>");
        }
    }

    private void sendPartyList(Player p) {
        Party party = plugin.getPartyManager().getParty(p.getUniqueId());
        if (party == null) { Messages.sendRaw(p, "<gray>No estás en ninguna party."); return; }
        StringBuilder sb = new StringBuilder("<yellow>Party (" + party.size() + "): ");
        for (var u : party.members()) {
            Player member = Bukkit.getPlayer(u);
            sb.append(member != null ? "<green>" + member.getName() : "<gray>?").append("<gray>, ");
        }
        Messages.sendRaw(p, sb.toString());
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd,
                                      @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> base = new ArrayList<>(List.of(
                    "menu", "queue", "quick", "leave", "accept", "deny", "cancel",
                    "stats", "top", "history", "rematch", "spectate", "party"));
            Bukkit.getOnlinePlayers().forEach(p -> base.add(p.getName()));
            return base;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("queue"))
            return List.of("1v1", "2v2", "party");
        if (args.length == 2 && args[0].equalsIgnoreCase("party"))
            return List.of("menu", "create", "invite", "accept", "kick", "giveowner", "leave", "disband", "list");
        if (args.length == 3 && args[0].equalsIgnoreCase("party"))
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        if (args.length == 2)
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        return Collections.emptyList();
    }

    private record PendingRequest(DuelMode mode, KitType kitType, p.duelsEngine.kit.Kit kit, long expiresAt) {}
}

