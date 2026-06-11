package p.duelsEngine.elo;

/**
 * Bonus al ELO por circunstancias especiales:
 *  - Upset: vencer a alguien con más ELO.
 *  - Comeback: ganar siendo minoría en alive count (2v2).
 */
public final class EloBonus {

    private EloBonus() {}

    /**
     * Devuelve un multiplicador para el delta base de ELO.
     * Ejemplo: 1.0 = sin bonus, 1.5 = +50%.
     */
    public static double upsetMultiplier(int winnerElo, int loserElo) {
        int diff = loserElo - winnerElo;
        if (diff <= 0) return 1.0;
        // +5% por cada 100 puntos de diferencia, hasta +75%
        return Math.min(1.75, 1.0 + (diff / 100.0) * 0.05);
    }
}

