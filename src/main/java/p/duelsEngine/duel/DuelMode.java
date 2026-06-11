package p.duelsEngine.duel;

public enum DuelMode {
    ONE_V_ONE(1, true),
    TWO_V_TWO(2, true),
    PARTY(0, false); // tamaño dinámico, no afecta al ELO

    private final int teamSize;
    private final boolean ranked;

    DuelMode(int teamSize, boolean ranked) {
        this.teamSize = teamSize;
        this.ranked = ranked;
    }

    public int teamSize() { return teamSize; }
    public boolean isRanked() { return ranked; }
}

