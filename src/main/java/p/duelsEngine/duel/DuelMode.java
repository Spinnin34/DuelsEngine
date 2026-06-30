package p.duelsEngine.duel;

public enum DuelMode {
    ONE_V_ONE(1, true, "Duelo", false),
    TWO_V_TWO(2, true, "Dúos", false),
    PARTY(0, false, "Party FFA", true), // tamaño dinámico, no afecta al ELO
    PRACTICE(1, false, "Práctica", false);

    private final int teamSize;
    private final boolean ranked;
    private final String displayName;
    private final boolean freeForAll;

    DuelMode(int teamSize, boolean ranked, String displayName, boolean freeForAll) {
        this.teamSize = teamSize;
        this.ranked = ranked;
        this.displayName = displayName;
        this.freeForAll = freeForAll;
    }

    public int teamSize() { return teamSize; }
    public boolean isRanked() { return ranked; }
    public String displayName() { return displayName; }
    public boolean isFreeForAll() { return freeForAll; }
    public boolean isPractice() { return this == PRACTICE; }
}

