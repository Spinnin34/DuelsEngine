package p.duelsEngine.duel;

/**
 * Niveles épicos de combo / racha. Devuelve el nombre y color para distintos
 * umbrales de hits o victorias consecutivas.
 */
public final class StreakNames {

    private StreakNames() {}

    /** Nombre épico para una racha de N victorias consecutivas. Null si N&lt;3. */
    public static String winStreak(int n) {
        if (n < 3)  return null;
        if (n < 5)  return "<gold><b>RACHA DE " + n + "!";
        if (n < 7)  return "<#ffae00><b>DOMINANDO! (" + n + ")";
        if (n < 10) return "<#ff7e00><b>RAMPAGE! (" + n + ")";
        if (n < 15) return "<#ff5500><b>UNSTOPPABLE! (" + n + ")";
        if (n < 20) return "<#ff2222><b>GODLIKE! (" + n + ")";
        if (n < 30) return "<#ff00aa><b>WICKED SICK! (" + n + ")";
        return "<gradient:#ff00aa:#5fc8ff><b>BEYOND GODLIKE! (" + n + ")</gradient>";
    }

    /** Anuncio de combo de hits dentro de un duelo. Null si N no es múltiplo significativo. */
    public static String hitCombo(int n) {
        return switch (n) {
            case 3  -> "<yellow>3 HIT COMBO!";
            case 5  -> "<gold>5 HIT COMBO!";
            case 7  -> "<#ff7e00>7 HIT COMBO!";
            case 10 -> "<red><b>10 HIT MEGA COMBO!";
            case 15 -> "<#ff00aa><b>15 HIT INSANE!";
            case 20 -> "<gradient:#ff5cab:#ffd700><b>20 HIT GODLY!</gradient>";
            default -> null;
        };
    }
}

