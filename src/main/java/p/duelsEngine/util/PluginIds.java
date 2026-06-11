package p.duelsEngine.util;

import java.util.regex.Pattern;

public final class PluginIds {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{2,32}");

    private PluginIds() {}

    public static boolean isSafeId(String id) {
        return id != null && SAFE_ID.matcher(id).matches();
    }
}
