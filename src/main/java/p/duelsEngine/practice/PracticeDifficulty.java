package p.duelsEngine.practice;

import java.util.Locale;

public enum PracticeDifficulty {
    EASY("Easy", 3.7, 1150L, 2.7, 0.12, 0.35, 0.18, 0.18, 320L),
    NORMAL("Normal", 4.8, 760L, 2.9, 0.34, 0.72, 0.45, 0.42, 170L),
    HARD("Hard", 5.6, 520L, 3.05, 0.62, 1.0, 0.72, 0.72, 70L);

    private final String displayName;
    private final double baseDamage;
    private final long attackCooldownMillis;
    private final double reach;
    private final double criticalChance;
    private final double strafeStrength;
    private final double blockChance;
    private final double comboChance;
    private final long reactionMillis;

    PracticeDifficulty(String displayName, double baseDamage, long attackCooldownMillis,
                       double reach, double criticalChance, double strafeStrength,
                       double blockChance, double comboChance, long reactionMillis) {
        this.displayName = displayName;
        this.baseDamage = baseDamage;
        this.attackCooldownMillis = attackCooldownMillis;
        this.reach = reach;
        this.criticalChance = criticalChance;
        this.strafeStrength = strafeStrength;
        this.blockChance = blockChance;
        this.comboChance = comboChance;
        this.reactionMillis = reactionMillis;
    }

    public String displayName() { return displayName; }
    public double baseDamage() { return baseDamage; }
    public long attackCooldownMillis() { return attackCooldownMillis; }
    public double reach() { return reach; }
    public double criticalChance() { return criticalChance; }
    public double strafeStrength() { return strafeStrength; }
    public double blockChance() { return blockChance; }
    public double comboChance() { return comboChance; }
    public long reactionMillis() { return reactionMillis; }

    public static PracticeDifficulty parse(String value) {
        if (value == null || value.isBlank()) return NORMAL;
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "easy", "facil", "fácil", "e" -> EASY;
            case "hard", "dificil", "difícil", "h" -> HARD;
            default -> NORMAL;
        };
    }
}
