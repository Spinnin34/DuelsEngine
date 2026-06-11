package p.duelsEngine.elo;

/**
 * Cálculo de cambios de ELO estilo Elo clásico (k-factor).
 */
public final class EloCalculator {

    private EloCalculator() {}

    /**
     * @param winnerElo ELO del ganador
     * @param loserElo  ELO del perdedor
     * @param kFactor   factor base (típico 25-32)
     * @return delta que se SUMA al ganador y se RESTA al perdedor.
     */
    public static int delta(int winnerElo, int loserElo, int kFactor) {
        double expected = 1.0 / (1.0 + Math.pow(10.0, (loserElo - winnerElo) / 400.0));
        double change = kFactor * (1.0 - expected);
        return Math.max(1, (int) Math.round(change));
    }
}

