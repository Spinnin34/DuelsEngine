package p.duelsEngine.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.party.Party;

public class PartyCommand implements CommandExecutor {

    private final DuelsEngine plugin;
    public PartyCommand(DuelsEngine plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("§cSólo jugadores."); return true; }
        if (!p.hasPermission("duelsengine.party")) {
            p.sendMessage("§cNo tienes permiso para usar parties.");
            return true;
        }
        if (args.length == 0) {
            p.sendMessage("§7/party <create|invite|accept|leave|disband|list>");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "create" -> plugin.getPartyManager().create(p);
            case "invite" -> {
                if (args.length < 2) return true;
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { p.sendMessage("§cJugador no encontrado."); return true; }
                if (t.equals(p)) { p.sendMessage("§cNo puedes invitarte a ti mismo."); return true; }
                if (!t.hasPermission("duelsengine.party")) { p.sendMessage("§cEse jugador no puede usar parties."); return true; }
                plugin.getPartyManager().invite(p, t);
            }
            case "accept" -> {
                if (args.length < 2) return true;
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { p.sendMessage("§cJugador no encontrado."); return true; }
                if (!plugin.getPartyManager().accept(p, t)) p.sendMessage("§cNo hay invitación válida.");
            }
            case "leave" -> plugin.getPartyManager().leave(p);
            case "disband" -> {
                Party party = plugin.getPartyManager().getParty(p.getUniqueId());
                if (party != null && party.leader().equals(p.getUniqueId())) plugin.getPartyManager().disband(party);
                else p.sendMessage("§cSólo el líder puede disolver la party.");
            }
            case "list" -> {
                Party party = plugin.getPartyManager().getParty(p.getUniqueId());
                if (party == null) { p.sendMessage("§7No estás en ninguna party."); return true; }
                StringBuilder sb = new StringBuilder("§ePartys (" + party.size() + "): ");
                for (var u : party.members()) {
                    Player m = Bukkit.getPlayer(u);
                    sb.append(m != null ? "§a" + m.getName() : "§7?").append("§7, ");
                }
                p.sendMessage(sb.toString());
            }
            default -> p.sendMessage("§cSubcomando desconocido.");
        }
        return true;
    }
}

