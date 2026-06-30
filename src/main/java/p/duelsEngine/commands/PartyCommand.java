package p.duelsEngine.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.party.Party;
import p.duelsEngine.ui.PartyMenu;
import p.duelsEngine.util.Messages;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class PartyCommand implements CommandExecutor, TabCompleter {

    private final DuelsEngine plugin;
    public PartyCommand(DuelsEngine plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) { Messages.sendRaw(sender, "<red>Sólo jugadores."); return true; }
        if (!p.hasPermission("duelsengine.party")) {
            Messages.sendRaw(p, "<red>No tienes permiso para usar parties.");
            return true;
        }
        if (args.length == 0) {
            new PartyMenu(plugin).open(p);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "menu", "open", "inventario" -> new PartyMenu(plugin).open(p);
            case "create" -> plugin.getPartyManager().create(p);
            case "invite" -> {
                if (args.length < 2) return true;
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { Messages.sendRaw(p, "<red>Jugador no encontrado."); return true; }
                if (t.equals(p)) { Messages.sendRaw(p, "<red>No puedes invitarte a ti mismo."); return true; }
                if (!t.hasPermission("duelsengine.party")) { Messages.sendRaw(p, "<red>Ese jugador no puede usar parties."); return true; }
                plugin.getPartyManager().invite(p, t);
            }
            case "accept" -> {
                if (args.length < 2) return true;
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { Messages.sendRaw(p, "<red>Jugador no encontrado."); return true; }
                if (!plugin.getPartyManager().accept(p, t)) Messages.sendRaw(p, "<red>No hay invitación válida.");
            }
            case "kick" -> {
                if (args.length < 2) { Messages.sendRaw(p, "<red>Uso: /party kick <jugador>"); return true; }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { Messages.sendRaw(p, "<red>Jugador no encontrado."); return true; }
                if (!plugin.getPartyManager().kick(p, t)) Messages.sendRaw(p, "<red>No puedes expulsar a ese jugador.");
            }
            case "giveowner", "owner", "leader" -> {
                if (args.length < 2) { Messages.sendRaw(p, "<red>Uso: /party giveowner <jugador>"); return true; }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { Messages.sendRaw(p, "<red>Jugador no encontrado."); return true; }
                if (!plugin.getPartyManager().transferOwner(p, t)) Messages.sendRaw(p, "<red>No puedes transferir la party a ese jugador.");
            }
            case "leave" -> plugin.getPartyManager().leave(p);
            case "disband" -> {
                Party party = plugin.getPartyManager().getParty(p.getUniqueId());
                if (party != null && party.leader().equals(p.getUniqueId())) plugin.getPartyManager().disband(party);
                else Messages.sendRaw(p, "<red>Sólo el líder puede disolver la party.");
            }
            case "list" -> {
                Party party = plugin.getPartyManager().getParty(p.getUniqueId());
                if (party == null) { Messages.sendRaw(p, "<gray>No estás en ninguna party."); return true; }
                StringBuilder sb = new StringBuilder("<yellow>Partys (" + party.size() + "): ");
                for (var u : party.members()) {
                    Player m = Bukkit.getPlayer(u);
                    sb.append(m != null ? "<green>" + m.getName() : "<gray>?").append("<gray>, ");
                }
                Messages.sendRaw(p, sb.toString());
            }
            default -> Messages.sendRaw(p, "<red>Subcomando desconocido.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            return List.of("menu", "create", "invite", "accept", "kick", "giveowner", "leave", "disband", "list");
        }
        if (args.length == 2 && sender instanceof Player p) {
            List<String> names = new ArrayList<>();
            Bukkit.getOnlinePlayers().forEach(player -> {
                if (!player.equals(p)) names.add(player.getName());
            });
            return names;
        }
        return Collections.emptyList();
    }
}

