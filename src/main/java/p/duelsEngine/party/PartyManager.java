package p.duelsEngine.party;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.util.Messages;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PartyManager {

    private final DuelsEngine plugin;
    private final Map<UUID, Party> partiesByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Party> partiesByLeader = new ConcurrentHashMap<>();
    private final Map<UUID, Map<UUID, Long>> invites = new ConcurrentHashMap<>(); // invited -> (leader -> expiry)

    public PartyManager(DuelsEngine plugin) { this.plugin = plugin; }

    public Party getParty(UUID uuid) { return partiesByPlayer.get(uuid); }

    public Party create(Player leader) {
        if (partiesByPlayer.containsKey(leader.getUniqueId())) return partiesByPlayer.get(leader.getUniqueId());
        Party party = new Party(leader.getUniqueId());
        partiesByPlayer.put(leader.getUniqueId(), party);
        partiesByLeader.put(leader.getUniqueId(), party);
        Messages.send(leader, "party-created");
        return party;
    }

    public void invite(Player leader, Player target) {
        Party party = create(leader);
        if (!party.leader().equals(leader.getUniqueId())) return;
        int max = plugin.getConfig().getInt("party.max-members", 8);
        if (party.size() >= max) { leader.sendMessage("§cParty llena."); return; }
        invites.computeIfAbsent(target.getUniqueId(), k -> new HashMap<>())
                .put(leader.getUniqueId(), System.currentTimeMillis() + 60_000L);
        Messages.send(leader, "party-invited", Map.of("player", target.getName()));
        Messages.send(target, "party-invite-received", Map.of("player", leader.getName()));
    }

    public boolean accept(Player target, Player leader) {
        Map<UUID, Long> map = invites.get(target.getUniqueId());
        if (map == null) return false;
        Long exp = map.remove(leader.getUniqueId());
        if (exp == null || exp < System.currentTimeMillis()) return false;
        Party party = partiesByLeader.get(leader.getUniqueId());
        if (party == null) return false;
        int max = plugin.getConfig().getInt("party.max-members", 8);
        if (party.size() >= max) return false;
        party.members().add(target.getUniqueId());
        partiesByPlayer.put(target.getUniqueId(), party);
        Messages.send(target, "party-joined", Map.of("leader", leader.getName()));
        broadcast(party, "&e" + target.getName() + " §7se ha unido a la party.");
        return true;
    }

    public void leave(Player p) {
        Party party = partiesByPlayer.remove(p.getUniqueId());
        if (party == null) return;
        party.members().remove(p.getUniqueId());
        Messages.send(p, "party-left");
        if (party.leader().equals(p.getUniqueId()) || party.members().isEmpty()) disband(party);
        else broadcast(party, "&c" + p.getName() + " §7ha salido de la party.");
    }

    public void disband(Party party) {
        partiesByLeader.remove(party.leader());
        for (UUID u : new ArrayList<>(party.members())) {
            partiesByPlayer.remove(u);
            Player p = Bukkit.getPlayer(u);
            if (p != null) Messages.send(p, "party-disbanded");
        }
        party.members().clear();
    }

    public void broadcast(Party party, String mini) {
        for (UUID u : party.members()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(Messages.raw(mini));
        }
    }
}

