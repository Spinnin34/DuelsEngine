package p.duelsEngine.party;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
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
        if (partiesByPlayer.containsKey(target.getUniqueId())) {
            Messages.sendRaw(leader, "&cEse jugador ya está en una party.");
            return;
        }
        int max = plugin.getConfig().getInt("party.max-members", 8);
        if (party.size() >= max) { Messages.sendRaw(leader, "&cParty llena."); return; }
        invites.computeIfAbsent(target.getUniqueId(), k -> new HashMap<>())
                .put(leader.getUniqueId(), System.currentTimeMillis() + 60_000L);
        Messages.send(leader, "party-invited", Map.of("player", target.getName()));
        Messages.send(target, "party-invite-received", Map.of("player", leader.getName()));
        target.sendMessage(p.duelsEngine.util.Clickable.button("[ACEPTAR PARTY]",
                "/duels party accept " + leader.getName(), "Unirte a la party", "<green>"));
    }

    public boolean accept(Player target, Player leader) {
        if (partiesByPlayer.containsKey(target.getUniqueId())) return false;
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

    public boolean kick(Player actor, Player target) {
        Party party = partiesByPlayer.get(actor.getUniqueId());
        if (party == null || !party.leader().equals(actor.getUniqueId())) return false;
        if (target.getUniqueId().equals(actor.getUniqueId()) || !party.isMember(target.getUniqueId())) return false;
        party.members().remove(target.getUniqueId());
        partiesByPlayer.remove(target.getUniqueId());
        Messages.sendRaw(target, "&cHas sido expulsado de la party.");
        broadcast(party, "&c" + target.getName() + " &7ha sido expulsado de la party.");
        return true;
    }

    public boolean transferOwner(Player actor, Player target) {
        Party party = partiesByPlayer.get(actor.getUniqueId());
        if (party == null || !party.leader().equals(actor.getUniqueId())) return false;
        if (!party.isMember(target.getUniqueId())) return false;
        partiesByLeader.remove(actor.getUniqueId());
        party.setLeader(target.getUniqueId());
        partiesByLeader.put(target.getUniqueId(), party);
        broadcast(party, "&e" + target.getName() + " &7ahora es el líder de la party.");
        return true;
    }

    public void leave(Player p) {
        Party party = partiesByPlayer.get(p.getUniqueId());
        if (party == null) return;
        party.members().remove(p.getUniqueId());
        partiesByPlayer.remove(p.getUniqueId());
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
            if (p != null) Messages.sendRaw(p, mini);
        }
    }

    public boolean startPartyDuel(Player leader, KitType kitType, Kit kit) {
        Party party = partiesByPlayer.get(leader.getUniqueId());
        if (party == null) {
            Messages.sendRaw(leader, "&cCrea una party primero con &f/duels party create&c.");
            return false;
        }
        if (!party.leader().equals(leader.getUniqueId())) {
            Messages.sendRaw(leader, "&cSólo el líder puede iniciar una partida party.");
            return false;
        }
        if (party.size() < 2) {
            Messages.sendRaw(leader, "&cNecesitas al menos 2 jugadores en la party.");
            return false;
        }
        if (kitType == KitType.PREDEFINED && kit == null) {
            Messages.sendRaw(leader, "&cNo hay ningún kit predefinido disponible.");
            return false;
        }

        List<UUID> online = new ArrayList<>();
        for (UUID uuid : party.members()) {
            Player member = Bukkit.getPlayer(uuid);
            if (member == null || !member.isOnline()) {
                Messages.sendRaw(leader, "&cTodos los miembros deben estar conectados.");
                return false;
            }
            if (plugin.getDuelManager().isInDuel(uuid) || plugin.getMatchmakingManager().isQueued(uuid)) {
                Messages.sendRaw(leader, "&cTodos los miembros deben estar libres y fuera de cola.");
                return false;
            }
            online.add(uuid);
        }
        Collections.shuffle(online);
        return plugin.getDuelManager().start(DuelMode.PARTY, online, List.of(), kitType, kit, null) != null;
    }
}

