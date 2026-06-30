package p.duelsEngine.ui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.party.Party;
import p.duelsEngine.util.ItemBuilder;
import p.duelsEngine.util.Messages;
import p.duelsEngine.util.Sounds;

import java.util.UUID;

public class PartyMenu extends Menu {

    public PartyMenu(DuelsEngine plugin) {
        super(plugin, 5, "<#ffd700>Party");
    }

    @Override
    protected void build(Player viewer) {
        for (int i = 0; i < 45; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == 4 || col == 0 || col == 8) {
                set(i, new ItemBuilder(Material.YELLOW_STAINED_GLASS_PANE).name(" ").build());
            }
        }

        Party party = plugin().getPartyManager().getParty(viewer.getUniqueId());
        if (party == null) {
            set(20, new ItemBuilder(Material.EMERALD)
                    .name("<green><b>Crear party</b>")
                    .lore("<gray>Crea un grupo para jugar con amigos.").glow().build(),
                    (p, t) -> {
                        Sounds.click(p);
                        plugin().getPartyManager().create(p);
                        new PartyMenu(plugin()).open(p);
                    });
            set(24, new ItemBuilder(Material.NAME_TAG)
                    .name("<#5fc8ff><b>Invitar</b>")
                    .lore("<gray>Usa <yellow>/duels party invite <jugador>").build(),
                    (p, t) -> {
                        Sounds.click(p);
                        p.closeInventory();
                        Messages.sendRaw(p, "<gray>Usa <yellow>/duels party invite <jugador>");
                    });
            setBackButton();
            return;
        }

        boolean leader = party.leader().equals(viewer.getUniqueId());
        Player owner = Bukkit.getPlayer(party.leader());
        set(4, new ItemBuilder(Material.NETHER_STAR)
                .name("<#ffd700><b>Tu party</b>")
                .lore("<gray>Líder: <yellow>" + (owner == null ? "?" : owner.getName()),
                        "<gray>Miembros: <yellow>" + party.size(),
                        leader ? "<green>Eres el líder." : "<gray>El líder puede iniciar partida.")
                .glow().build());

        int slot = 10;
        for (UUID uuid : party.members()) {
            Player member = Bukkit.getPlayer(uuid);
            if (member == null) continue;
            Material icon = uuid.equals(party.leader()) ? Material.GOLDEN_HELMET : Material.PLAYER_HEAD;
            set(slot, new ItemBuilder(icon)
                    .name((uuid.equals(party.leader()) ? "<#ffd700>" : "<white>") + member.getName())
                    .lore(uuid.equals(viewer.getUniqueId())
                                    ? "<gray>Este eres tú."
                                    : (leader ? "<yellow>Click izq: transferir líder" : "<gray>Miembro"),
                            leader && !uuid.equals(viewer.getUniqueId())
                                    ? "<red>Click der: expulsar" : "<dark_gray>")
                    .build(), (p, click) -> {
                if (!party.leader().equals(p.getUniqueId()) || uuid.equals(p.getUniqueId())) return;
                Player target = Bukkit.getPlayer(uuid);
                if (target == null) return;
                if (click.isRightClick()) plugin().getPartyManager().kick(p, target);
                else plugin().getPartyManager().transferOwner(p, target);
                new PartyMenu(plugin()).open(p);
            });
            slot++;
            if (slot % 9 == 8) slot += 2;
            if (slot > 34) break;
        }

        set(37, new ItemBuilder(Material.NAME_TAG)
                .name("<#5fc8ff>Invitar jugador")
                .lore("<gray>Usa <yellow>/duels party invite <jugador>").build(),
                (p, t) -> {
                    Sounds.click(p);
                    p.closeInventory();
                    Messages.sendRaw(p, "<gray>Usa <yellow>/duels party invite <jugador>");
                });

        set(39, new ItemBuilder(Material.IRON_SWORD)
                .name("<#ff5cab>Iniciar Party")
                .lore("<gray>Elige kit e inicia una pelea", "<gray>todos contra todos.").glow().build(),
                (player, t) -> {
                    Sounds.click(player);
                    new ModeFlowMenu(plugin(), p.duelsEngine.duel.DuelMode.PARTY).open(player);
                });

        set(41, new ItemBuilder(Material.OAK_DOOR)
                .name("<yellow>Salir de la party").build(),
                (p, t) -> {
                    Sounds.back(p);
                    plugin().getPartyManager().leave(p);
                    p.closeInventory();
                });

        setBackButton();
    }

    private void setBackButton() {
        set(44, new ItemBuilder(Material.BARRIER).name("<red>Volver").build(),
                (p, t) -> { Sounds.back(p); new MainMenu(plugin()).open(p); });
    }
}
