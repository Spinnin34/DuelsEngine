package p.duelsEngine.api;

import org.bukkit.OfflinePlayer;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * API pública del plugin DuelsEngine.
 * Otros plugins pueden hacer:
 *   DuelsAPI api = DuelsEngine.getInstance().getAPI();
 */
public class DuelsAPI {

    private final DuelsEngine plugin;

    public DuelsAPI(DuelsEngine plugin) { this.plugin = plugin; }

    /** Inicia un duelo con la configuración indicada. */
    public Duel startDuel(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                          KitType kitType, Kit predefinedKit) {
        if (plugin.getTransferManager() != null && plugin.getTransferManager().shouldDispatch(mode)) {
            plugin.getTransferManager().dispatch(mode, teamA, teamB, kitType, predefinedKit);
            return null;
        }
        return plugin.getDuelManager().start(mode, teamA, teamB, kitType, predefinedKit, null);
    }

    /** Solicita un duelo local o remoto y devuelve si fue aceptado para preparación. */
    public boolean requestDuel(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                               KitType kitType, Kit predefinedKit) {
        return plugin.requestDuelStart(mode, teamA, teamB, kitType, predefinedKit);
    }

    public boolean isInDuel(UUID uuid) { return plugin.getDuelManager().isInDuel(uuid); }

    public Duel getDuel(UUID uuid) { return plugin.getDuelManager().getDuel(uuid); }

    /** Carga (o crea) el perfil del jugador. */
    public CompletableFuture<PlayerProfile> getProfile(OfflinePlayer player) {
        return plugin.getProfileRepository().loadOrCreate(player.getUniqueId(),
                player.getName() == null ? "Unknown" : player.getName());
    }

    public CompletableFuture<List<PlayerProfile>> topElo(int limit) {
        return plugin.getProfileRepository().topByElo(limit);
    }

    public Kit getKit(String id) { return plugin.getKitManager().get(id); }
    public List<Kit> getKits() { return List.copyOf(plugin.getKitManager().all()); }

    public void enqueue(UUID uuid, DuelMode mode, KitType kitType, Kit kit) {
        org.bukkit.entity.Player p = plugin.getServer().getPlayer(uuid);
        if (p != null) plugin.getMatchmakingManager().enqueue(p, mode, kitType, kit);
    }
    public void leaveQueue(UUID uuid) { plugin.getMatchmakingManager().leave(uuid); }
}

