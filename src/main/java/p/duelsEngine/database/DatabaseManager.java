package p.duelsEngine.database;

import org.bukkit.configuration.ConfigurationSection;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.DuelRecord;
import p.duelsEngine.database.entity.DuelTransferSession;
import p.duelsEngine.database.entity.DuelTransferNode;
import p.duelsEngine.database.entity.PlayerKitRankStats;
import p.duelsEngine.database.entity.PlayerProfile;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Gestiona Hibernate ORM con HikariCP como pool de conexiones.
 * Soporta SQLite (por defecto), MySQL y MariaDB con su driver oficial.
 */
public class DatabaseManager {

    private final DuelsEngine plugin;
    private SessionFactory sessionFactory;
    private String type = "SQLITE";

    public DatabaseManager(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void start() {
        ConfigurationSection cfg = plugin.getConfig().getConfigurationSection("database");
        if (cfg == null) throw new IllegalStateException("Falta sección 'database' en config.yml");
        this.type = cfg.getString("type", "SQLITE").toUpperCase();
        boolean sqlite = "SQLITE".equals(type);

        Map<String, Object> settings = new HashMap<>();
        settings.put(AvailableSettings.HBM2DDL_AUTO, "update");
        settings.put(AvailableSettings.SHOW_SQL, cfg.getBoolean("show-sql", false));
        settings.put(AvailableSettings.FORMAT_SQL, false);
        settings.put(AvailableSettings.CONNECTION_PROVIDER,
                "org.hibernate.hikaricp.internal.HikariCPConnectionProvider");
        settings.put("hibernate.hikari.maximumPoolSize", String.valueOf(sqlite ? 1 : cfg.getInt("pool-size", 10)));
        settings.put("hibernate.hikari.minimumIdle", "1");
        settings.put("hibernate.hikari.idleTimeout", "30000");
        settings.put("hibernate.hikari.connectionTimeout", "30000");

        if ("MYSQL".equals(type) || "MARIADB".equals(type)) {
            boolean mariaDb = "MARIADB".equals(type);
            String url = jdbcUrl(cfg, mariaDb);
            settings.put(AvailableSettings.JAKARTA_JDBC_DRIVER,
                    mariaDb ? "org.mariadb.jdbc.Driver" : "com.mysql.cj.jdbc.Driver");
            settings.put(AvailableSettings.JAKARTA_JDBC_URL, url);
            settings.put(AvailableSettings.JAKARTA_JDBC_USER, cfg.getString("user", "root"));
            settings.put(AvailableSettings.JAKARTA_JDBC_PASSWORD, cfg.getString("password", ""));
            settings.put(AvailableSettings.DIALECT, mariaDb
                    ? "org.hibernate.dialect.MariaDBDialect"
                    : "org.hibernate.dialect.MySQLDialect");
            repairMysqlDuelRecordTextColumns(cfg, url);
        } else {
            // SQLite (community dialect)
            String dbFile = plugin.getDataFolder().getAbsolutePath().replace("\\", "/") + "/duelsengine.db";
            String url = "jdbc:sqlite:" + dbFile
                    + "?journal_mode=WAL&synchronous=NORMAL&busy_timeout=10000";
            settings.put(AvailableSettings.JAKARTA_JDBC_DRIVER, "org.sqlite.JDBC");
            settings.put(AvailableSettings.JAKARTA_JDBC_URL, url);
            settings.put(AvailableSettings.JAKARTA_JDBC_USER, "");
            settings.put(AvailableSettings.JAKARTA_JDBC_PASSWORD, "");
            settings.put(AvailableSettings.DIALECT, "org.hibernate.community.dialect.SQLiteDialect");
        }

        // Hibernate carga clases con su propio classloader; aseguramos uno apto.
        ClassLoader prev = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(getClass().getClassLoader());

            StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                    .applySettings(settings)
                    .build();

            this.sessionFactory = new MetadataSources(registry)
                    .addAnnotatedClass(PlayerProfile.class)
                    .addAnnotatedClass(DuelRecord.class)
                    .addAnnotatedClass(PlayerKitRankStats.class)
                    .addAnnotatedClass(DuelTransferSession.class)
                    .addAnnotatedClass(DuelTransferNode.class)
                    .buildMetadata()
                    .buildSessionFactory();
            plugin.getLogger().info("Hibernate inicializado correctamente (" + type + ").");
            if (sqlite) plugin.getLogger().info("SQLite configurado con WAL, busy_timeout=10000ms y pool de 1 conexión.");
        } finally {
            Thread.currentThread().setContextClassLoader(prev);
        }
    }

    public void shutdown() {
        if (sessionFactory != null && !sessionFactory.isClosed()) sessionFactory.close();
    }

    private void repairMysqlDuelRecordTextColumns(ConfigurationSection cfg, String url) {
        List<String> textColumns = List.of(
                "winner_uuids",
                "loser_uuids",
                "winner_names",
                "loser_names",
                "participant_uuids",
                "participant_names",
                "elo_deltas",
                "hits",
                "damage_dealt",
                "damage_taken",
                "health_remaining",
                "kills",
                "longest_combo",
                "critical_hits"
        );
        try (Connection conn = DriverManager.getConnection(
                url,
                cfg.getString("user", "root"),
                cfg.getString("password", ""));
             Statement st = conn.createStatement()) {
            if (!mysqlTableExists(st, "duel_records")) return;
            for (String column : textColumns) {
                if (mysqlColumnExists(st, "duel_records", column)) {
                    st.executeUpdate("ALTER TABLE duel_records MODIFY COLUMN `" + column + "` TEXT NULL");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo preparar duel_records para MySQL: " + e.getMessage(), e);
        }
    }

    private boolean mysqlTableExists(Statement st, String table) throws SQLException {
        try (ResultSet rs = st.executeQuery("SHOW TABLES LIKE '" + table + "'")) {
            return rs.next();
        }
    }

    private boolean mysqlColumnExists(Statement st, String table, String column) throws SQLException {
        try (ResultSet rs = st.executeQuery("SHOW COLUMNS FROM `" + table + "` LIKE '" + column + "'")) {
            return rs.next();
        }
    }

    public SessionFactory sessionFactory() { return sessionFactory; }
    public boolean isSqlite() { return "SQLITE".equals(type); }

    static String jdbcUrl(ConfigurationSection cfg, boolean mariaDb) {
        String host = cfg.getString("host", "localhost");
        int port = cfg.getInt("port", 3306);
        String database = cfg.getString("name", "duelsengine");
        if (!mariaDb) {
            return "jdbc:mysql://" + host + ":" + port + "/" + database
                    + "?sslMode=DISABLED&autoReconnect=true&characterEncoding=utf8&serverTimezone=UTC";
        }
        String sslMode = normalizeMariaDbSslMode(cfg.getString("ssl-mode", "disable"));
        String url = "jdbc:mariadb://" + host + ":" + port + "/" + database
                + "?sslMode=" + sslMode + "&timezone=UTC";
        String certificate = cfg.getString("server-ssl-cert", "");
        if (certificate != null && !certificate.isBlank()) {
            url += "&serverSslCert=" + certificate.trim().replace(" ", "%20");
        }
        return url;
    }

    private static String normalizeMariaDbSslMode(String raw) {
        if (raw == null) return "disable";
        return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "trust", "required" -> "trust";
            case "verify-ca" -> "verify-ca";
            case "verify-full" -> "verify-full";
            default -> "disable";
        };
    }

    /** Ejecuta una unidad de trabajo transaccional. */
    public void inTransaction(Consumer<org.hibernate.Session> work) {
        sessionFactory.inTransaction(work::accept);
    }

    public <R> R fromTransaction(Function<org.hibernate.Session, R> work) {
        return sessionFactory.fromTransaction(work::apply);
    }
}

