package p.duelsEngine.database;

import org.bukkit.configuration.ConfigurationSection;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.DuelRecord;
import p.duelsEngine.database.entity.PlayerProfile;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Gestiona Hibernate ORM con HikariCP como pool de conexiones.
 * Soporta SQLite (por defecto, embebido) y MySQL.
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

        if ("MYSQL".equals(type)) {
            String url = "jdbc:mysql://" + cfg.getString("host", "localhost")
                    + ":" + cfg.getInt("port", 3306) + "/" + cfg.getString("name", "duelsengine")
                    + "?useSSL=false&autoReconnect=true&characterEncoding=utf8";
            settings.put(AvailableSettings.JAKARTA_JDBC_DRIVER, "com.mysql.cj.jdbc.Driver");
            settings.put(AvailableSettings.JAKARTA_JDBC_URL, url);
            settings.put(AvailableSettings.JAKARTA_JDBC_USER, cfg.getString("user", "root"));
            settings.put(AvailableSettings.JAKARTA_JDBC_PASSWORD, cfg.getString("password", ""));
            settings.put(AvailableSettings.DIALECT, "org.hibernate.dialect.MySQLDialect");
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

    public SessionFactory sessionFactory() { return sessionFactory; }
    public boolean isSqlite() { return "SQLITE".equals(type); }

    /** Ejecuta una unidad de trabajo transaccional. */
    public void inTransaction(Consumer<org.hibernate.Session> work) {
        sessionFactory.inTransaction(work::accept);
    }

    public <R> R fromTransaction(Function<org.hibernate.Session, R> work) {
        return sessionFactory.fromTransaction(work::apply);
    }
}

