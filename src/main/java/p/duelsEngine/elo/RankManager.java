package p.duelsEngine.elo;

import org.bukkit.configuration.ConfigurationSection;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.PlayerProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestiona los rangos y la promoción al alcanzar el ELO umbral.
 */
public class RankManager {

    private final DuelsEngine plugin;
    private final List<Rank> ranks = new ArrayList<>();
    private int threshold;
    private int resetTo;

    public RankManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void load() {
        ranks.clear();
        this.threshold = plugin.getConfig().getInt("elo.rank-threshold", 2000);
        this.resetTo = plugin.getConfig().getInt("elo.reset-to", 100);
        List<?> raw = plugin.getConfig().getList("elo.ranks");
        if (raw != null) {
            for (Object o : raw) {
                if (o instanceof java.util.Map<?, ?> m) {
                    String id = String.valueOf(m.get("id"));
                    String name = String.valueOf(m.get("name"));
                    int order = m.get("min") instanceof Number n ? n.intValue() : 0;
                    ranks.add(new Rank(id, name, order));
                }
            }
        }
        ranks.sort((a, b) -> Integer.compare(a.order(), b.order()));
        if (ranks.isEmpty()) ranks.add(new Rank("DEFAULT", "&7Sin rango", 0));
    }

    public Rank rankOf(PlayerProfile profile) {
        int idx = Math.min(profile.getRankIndex(), ranks.size() - 1);
        return ranks.get(Math.max(0, idx));
    }

    public List<Rank> ranks() { return ranks; }
    public int threshold() { return threshold; }
    public int resetTo() { return resetTo; }

    /**
     * Aplica un cambio de ELO; si supera el umbral, asciende de rango y reinicia el ELO.
     * Devuelve true si hubo ascenso.
     */
    public boolean applyEloDelta(PlayerProfile profile, int delta) {
        int newElo = profile.getElo() + delta;
        boolean rankUp = false;
        int maxIterations = ranks.size();
        while (newElo >= threshold && profile.getRankIndex() < ranks.size() - 1 && maxIterations-- > 0) {
            profile.setRankIndex(profile.getRankIndex() + 1);
            newElo = resetTo;
            rankUp = true;
        }
        if (newElo < 0) newElo = 0;
        profile.setElo(newElo);
        return rankUp;
    }
}

