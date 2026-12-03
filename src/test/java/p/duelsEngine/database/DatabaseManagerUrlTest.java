package p.duelsEngine.database;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DatabaseManagerUrlTest {

    @Test
    void buildsNativeMariaDbUrlWithVerifiedTls() {
        YamlConfiguration config = baseConfig();
        config.set("ssl-mode", "verify-full");

        assertEquals(
                "jdbc:mariadb://db.internal:3307/duels?sslMode=verify-full&timezone=UTC",
                DatabaseManager.jdbcUrl(config, true));
    }

    @Test
    void rejectsUnknownMariaDbSslModeInsteadOfInjectingIt() {
        YamlConfiguration config = baseConfig();
        config.set("ssl-mode", "verify-full&allowMultiQueries=true");

        assertEquals(
                "jdbc:mariadb://db.internal:3307/duels?sslMode=disable&timezone=UTC",
                DatabaseManager.jdbcUrl(config, true));
    }

    @Test
    void keepsMysqlConnectorPathAvailable() {
        YamlConfiguration config = baseConfig();

        assertEquals(
                "jdbc:mysql://db.internal:3307/duels?sslMode=DISABLED&autoReconnect=true"
                        + "&characterEncoding=utf8&serverTimezone=UTC",
                DatabaseManager.jdbcUrl(config, false));
    }

    private YamlConfiguration baseConfig() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("host", "db.internal");
        config.set("port", 3307);
        config.set("name", "duels");
        return config;
    }
}
