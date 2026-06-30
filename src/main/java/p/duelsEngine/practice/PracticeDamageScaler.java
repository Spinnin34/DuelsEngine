package p.duelsEngine.practice;

public final class PracticeDamageScaler {

    private PracticeDamageScaler() {}

    public static double scaledBaseDamage(double originalBaseDamage, double originalFinalDamage, double desiredFinalDamage) {
        if (desiredFinalDamage <= 0.0) return 0.0;
        if (originalBaseDamage <= 0.0 || originalFinalDamage <= 0.0) return desiredFinalDamage;
        return Math.max(0.0, originalBaseDamage * (desiredFinalDamage / originalFinalDamage));
    }
}
