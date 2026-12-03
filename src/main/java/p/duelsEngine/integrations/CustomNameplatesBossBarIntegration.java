package p.duelsEngine.integrations;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelState;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

public class CustomNameplatesBossBarIntegration implements Listener {

    private static final List<String> PLACEHOLDERS = List.of(
            "%duelsengine_bossbar_enabled%",
            "%duelsengine_bossbar_line%",
            "%duelsengine_bossbar_line_primary%",
            "%duelsengine_bossbar_line_stats%",
            "%duelsengine_bossbar_line_arena%",
            "%duelsengine_bossbar_mode%",
            "%duelsengine_bossbar_opponent%",
            "%duelsengine_bossbar_arena%",
            "%duelsengine_bossbar_time%",
            "%duelsengine_bossbar_alive%",
            "%duelsengine_bossbar_health%",
            "%duelsengine_bossbar_hits%",
            "%duelsengine_bossbar_combo%",
            "%duelsengine_bossbar_damage%",
            "%duelsengine_bossbar_crits%"
    );

    private final DuelsEngine plugin;
    private boolean enabled;
    private boolean hooked;
    private Object customNameplates;
    private Object placeholderManager;

    public CustomNameplatesBossBarIntegration(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void start() {
        this.enabled = plugin.getConfig().getBoolean("integrations.custom-nameplates-bossbar.enabled", false);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        hook();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("integrations.custom-nameplates-bossbar.enabled", false);
        hook();
    }

    public void stop() {
        if (!hooked || placeholderManager == null) return;
        try {
            Method unregister = placeholderManager.getClass().getMethod("unregisterPlaceholder", String.class);
            for (String id : PLACEHOLDERS) unregister.invoke(placeholderManager, id);
        } catch (ReflectiveOperationException ignored) {
            // CustomNameplates is optional and may already be disabled.
        }
    }

    public boolean setEnabled(boolean enabled, boolean save) {
        this.enabled = enabled;
        plugin.getConfig().set("integrations.custom-nameplates-bossbar.enabled", enabled);
        if (save) plugin.saveConfig();
        boolean available = hook();
        reloadBossBarManager();
        return available;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isHooked() {
        return hooked;
    }

    public String statusLine() {
        return "&7CustomNameplates: " + (hooked ? "&aenganchado" : "&cno disponible")
                + " &8| &7Bossbar experimental: " + (enabled ? "&aON" : "&cOFF");
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        if (event.getPlugin().getName().equalsIgnoreCase("CustomNameplates")) {
            Bukkit.getScheduler().runTaskLater(plugin, this::hook, 5L);
        }
    }

    private boolean hook() {
        Plugin cnPlugin = Bukkit.getPluginManager().getPlugin("CustomNameplates");
        if (cnPlugin == null || !cnPlugin.isEnabled()) {
            hooked = false;
            return false;
        }

        try {
            Class<?> apiClass = Class.forName("net.momirealms.customnameplates.api.CustomNameplates");
            Method getInstance = apiClass.getMethod("getInstance");
            customNameplates = getInstance.invoke(null);
            if (customNameplates == null) {
                hooked = false;
                return false;
            }
            placeholderManager = customNameplates.getClass().getMethod("getPlaceholderManager").invoke(customNameplates);
            registerPlaceholders();
            hooked = true;
            ensureBossBarConfig(cnPlugin);
            reloadBossBarManager();
            return true;
        } catch (ReflectiveOperationException | LinkageError ex) {
            hooked = false;
            plugin.getLogger().warning("No se pudo enganchar la bossbar experimental de CustomNameplates: " + ex.getMessage());
            return false;
        }
    }

    private void registerPlaceholders() throws ReflectiveOperationException {
        Method register = placeholderManager.getClass().getMethod(
                "registerPlayerPlaceholder", String.class, int.class, Function.class);
        register.invoke(placeholderManager, "%duelsengine_bossbar_enabled%", 5,
                (Function<Object, String>) cnPlayer -> visibleFor(cnPlayer) ? "true" : "false");
        register.invoke(placeholderManager, "%duelsengine_bossbar_line%", 5,
                (Function<Object, String>) cnPlayer -> linePrimary(playerId(cnPlayer)));
        register.invoke(placeholderManager, "%duelsengine_bossbar_line_primary%", 5,
                (Function<Object, String>) cnPlayer -> linePrimary(playerId(cnPlayer)));
        register.invoke(placeholderManager, "%duelsengine_bossbar_line_stats%", 5,
                (Function<Object, String>) cnPlayer -> lineStats(playerId(cnPlayer)));
        register.invoke(placeholderManager, "%duelsengine_bossbar_line_arena%", 10,
                (Function<Object, String>) cnPlayer -> lineArena(playerId(cnPlayer)));
        register.invoke(placeholderManager, "%duelsengine_bossbar_mode%", 10,
                (Function<Object, String>) cnPlayer -> duelValue(playerId(cnPlayer), d -> d.mode().displayName()));
        register.invoke(placeholderManager, "%duelsengine_bossbar_opponent%", 10,
                (Function<Object, String>) cnPlayer -> opponentName(playerId(cnPlayer)));
        register.invoke(placeholderManager, "%duelsengine_bossbar_arena%", 20,
                (Function<Object, String>) cnPlayer -> duelValue(playerId(cnPlayer), d -> d.arena().displayName()));
        register.invoke(placeholderManager, "%duelsengine_bossbar_time%", 10,
                (Function<Object, String>) cnPlayer -> timeText(playerId(cnPlayer)));
        register.invoke(placeholderManager, "%duelsengine_bossbar_alive%", 10,
                (Function<Object, String>) cnPlayer -> duelValue(playerId(cnPlayer), d -> d.alive().size() + "/" + d.allParticipants().size()));
        register.invoke(placeholderManager, "%duelsengine_bossbar_health%", 5,
                (Function<Object, String>) cnPlayer -> healthText(playerId(cnPlayer)));
        register.invoke(placeholderManager, "%duelsengine_bossbar_hits%", 5,
                (Function<Object, String>) cnPlayer -> statsValue(playerId(cnPlayer), "hits"));
        register.invoke(placeholderManager, "%duelsengine_bossbar_combo%", 5,
                (Function<Object, String>) cnPlayer -> statsValue(playerId(cnPlayer), "combo"));
        register.invoke(placeholderManager, "%duelsengine_bossbar_damage%", 5,
                (Function<Object, String>) cnPlayer -> statsValue(playerId(cnPlayer), "damage"));
        register.invoke(placeholderManager, "%duelsengine_bossbar_crits%", 5,
                (Function<Object, String>) cnPlayer -> statsValue(playerId(cnPlayer), "crits"));
    }

    private void ensureBossBarConfig(Plugin cnPlugin) {
        File file = new File(cnPlugin.getDataFolder(), "configs" + File.separator + "bossbar.yml");
        if (file.exists()) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
            writeBossBarSection(config);
            saveBossBarConfig(config, file);
            return;
        }

        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            plugin.getLogger().warning("No se pudo crear la carpeta de bossbar de CustomNameplates.");
            return;
        }
        YamlConfiguration config = new YamlConfiguration();
        writeBossBarSection(config);
        saveBossBarConfig(config, file);
    }

    private void writeBossBarSection(YamlConfiguration config) {
        config.set("duelsengine_experimental.color", "YELLOW");
        config.set("duelsengine_experimental.overlay", "PROGRESS");
        config.set("duelsengine_experimental.progress", 1.0);
        config.set("duelsengine_experimental.conditions.enabled_by_duelsengine.type", "equals");
        config.set("duelsengine_experimental.conditions.enabled_by_duelsengine.refresh-interval", 5);
        config.set("duelsengine_experimental.conditions.enabled_by_duelsengine.value.value1", "%duelsengine_bossbar_enabled%");
        config.set("duelsengine_experimental.conditions.enabled_by_duelsengine.value.value2", "true");
        config.set("duelsengine_experimental.text-display-order.1.duration", 60);
        config.set("duelsengine_experimental.text-display-order.1.text", "<shadow:#00000000>%np_image_duel_top_duel%</shadow> %duelsengine_bossbar_line_primary%");
        config.set("duelsengine_experimental.text-display-order.2.duration", 60);
        config.set("duelsengine_experimental.text-display-order.2.text", "<shadow:#00000000>%np_image_duel_top_stats%</shadow> %duelsengine_bossbar_line_stats%");
        config.set("duelsengine_experimental.text-display-order.3.duration", 60);
        config.set("duelsengine_experimental.text-display-order.3.text", "<shadow:#00000000>%np_image_duel_top_arena%</shadow> %duelsengine_bossbar_line_arena%");
    }

    private void saveBossBarConfig(YamlConfiguration config, File file) {
        try {
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar la bossbar experimental de CustomNameplates: " + ex.getMessage());
        }
    }

    private boolean visibleFor(Object cnPlayer) {
        UUID uuid = playerId(cnPlayer);
        if (!enabled || uuid == null) return false;
        Duel duel = plugin.getDuelManager().getDuel(uuid);
        return duel != null
                && duel.state() != DuelState.FINISHED
                && duel.state() != DuelState.ABORTED;
    }

    private UUID playerId(Object cnPlayer) {
        if (cnPlayer == null) return null;
        try {
            Object result = cnPlayer.getClass().getMethod("uuid").invoke(cnPlayer);
            return result instanceof UUID uuid ? uuid : null;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private String linePrimary(UUID uuid) {
        Duel duel = duel(uuid);
        if (duel == null) return "";
        return "<#ff5cab><bold>DUEL</bold> <dark_gray>| <gray>Vs <white>" + opponentName(uuid)
                + " <dark_gray>| <gray>Modo <#5fc8ff>" + duel.mode().displayName()
                + " <dark_gray>| <gray>HP <red>" + healthText(uuid);
    }

    private String lineStats(UUID uuid) {
        return "<#ff5cab><bold>STATS</bold> <dark_gray>| <gray>Hits <yellow>" + statsValue(uuid, "hits")
                + " <dark_gray>| <gray>Combo <gold>" + statsValue(uuid, "combo")
                + " <dark_gray>| <gray>Damage <red>" + statsValue(uuid, "damage")
                + " <dark_gray>| <gray>Crits <#ffb347>" + statsValue(uuid, "crits");
    }

    private String lineArena(UUID uuid) {
        Duel duel = duel(uuid);
        if (duel == null) return "";
        return "<#ff5cab><bold>ARENA</bold> <dark_gray>| <gray>" + duel.arena().displayName()
                + " <dark_gray>| <gray>Vivos <green>" + duel.alive().size() + "/" + duel.allParticipants().size()
                + " <dark_gray>| <gray>Tiempo <aqua>" + timeText(uuid);
    }

    private Duel duel(UUID uuid) {
        return uuid == null ? null : plugin.getDuelManager().getDuel(uuid);
    }

    private String duelValue(UUID uuid, java.util.function.Function<Duel, String> value) {
        Duel duel = duel(uuid);
        return duel == null ? "-" : value.apply(duel);
    }

    private String opponentName(UUID uuid) {
        Duel duel = duel(uuid);
        if (duel == null) return "-";
        List<UUID> opponents = duel.oppositeTeam(uuid);
        if (opponents == null || opponents.isEmpty()) return "Todos";
        return opponents.stream()
                .map(duel::participantName)
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private String timeText(UUID uuid) {
        Duel duel = duel(uuid);
        if (duel == null) return "0:00";
        long seconds = Math.max(0L, (System.currentTimeMillis() - duel.startTime()) / 1000L);
        return (seconds / 60L) + ":" + String.format(Locale.ROOT, "%02d", seconds % 60L);
    }

    private String healthText(UUID uuid) {
        Player player = uuid == null ? null : Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return "0.0/0.0";
        double max = player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) == null
                ? player.getMaxHealth()
                : player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
        return String.format(Locale.ROOT, "%.1f/%.1f", Math.max(0.0, player.getHealth()), max);
    }

    private String statsValue(UUID uuid, String key) {
        Duel duel = duel(uuid);
        if (duel == null || uuid == null) return "0";
        var stats = duel.stats().of(uuid);
        return switch (key) {
            case "hits" -> String.valueOf(stats.hits.get());
            case "combo" -> String.valueOf(stats.currentCombo.get());
            case "damage" -> String.format(Locale.ROOT, "%.1f", stats.damageDealt.sum());
            case "crits" -> String.valueOf(stats.criticalHits.get());
            default -> "0";
        };
    }

    private void reloadBossBarManager() {
        if (customNameplates == null) return;
        try {
            Field field = findField(customNameplates.getClass(), "bossBarManager");
            if (field == null) return;
            field.setAccessible(true);
            Object manager = field.get(customNameplates);
            if (manager != null) manager.getClass().getMethod("reload").invoke(manager);
        } catch (ReflectiveOperationException | SecurityException ignored) {
            // The placeholders still work; a manual /nameplates reload can rebuild the bossbar if needed.
        }
    }

    private Field findField(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }
}
