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

    public RankManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    RankManager(int threshold, List<Rank> ranks) {
        this.plugin = null;
        this.threshold = Math.max(1, threshold);
        if (ranks != null) this.ranks.addAll(ranks);
        if (this.ranks.isEmpty()) this.ranks.add(new Rank("DEFAULT", "Sin rango", 0));
    }

    public void load() {
        ranks.clear();
        this.threshold = Math.max(1, plugin.getConfig().getInt("elo.rank-threshold", 2000));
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

    /** ELO público: suelo permanente del rango más el progreso dentro de él. */
    public int totalElo(PlayerProfile profile) {
        if (profile == null) return 0;
        long floor = (long) boundedRankIndex(profile.getRankIndex()) * threshold;
        return clampToInt(floor + Math.max(0, profile.getElo()));
    }

    public int progressElo(PlayerProfile profile) {
        return profile == null ? 0 : Math.max(0, profile.getElo());
    }

    /**
     * Aplica un cambio al ELO total. El rango alcanzado actúa como suelo permanente:
     * las derrotas pueden dejar el progreso en cero, pero nunca degradan el rango.
     * Devuelve true si hubo ascenso.
     */
    public boolean applyEloDelta(PlayerProfile profile, int delta) {
        long target = (long) totalElo(profile) + delta;
        return setTotalElo(profile, clampToInt(Math.max(0L, target)));
    }

    /**
     * Fija el ELO total, promoviendo tantas divisiones como correspondan y conservando
     * el rango histórico cuando el valor solicitado cae por debajo de su suelo.
     */
    public boolean setTotalElo(PlayerProfile profile, int requestedTotal) {
        if (profile == null) return false;
        int oldRank = boundedRankIndex(profile.getRankIndex());
        int maxRank = Math.max(0, ranks.size() - 1);
        long permanentFloor = (long) oldRank * threshold;
        long target = Math.max(permanentFloor, Math.max(0L, requestedTotal));
        int targetRank = Math.min(maxRank, (int) Math.min(Integer.MAX_VALUE, target / threshold));
        targetRank = Math.max(oldRank, targetRank);
        long progress = target - (long) targetRank * threshold;
        profile.setRankIndex(targetRank);
        profile.setElo(clampToInt(Math.max(0L, progress)));
        return targetRank > oldRank;
    }

    /** Corrige perfiles antiguos que guardaron 2000+ como progreso sin ascender. */
    public boolean normalize(PlayerProfile profile) {
        return profile != null && setTotalElo(profile, totalElo(profile));
    }

    private int boundedRankIndex(int rankIndex) {
        return Math.max(0, Math.min(rankIndex, Math.max(0, ranks.size() - 1)));
    }

    private int clampToInt(long value) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, value));
    }
}

