package p.duelsEngine.database;

import org.bukkit.configuration.ConfigurationSection;
import p.duelsEngine.DuelsEngine;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * One-shot copier from the plugin's local SQLite file to the configured MySQL
 * database. It only writes to MySQL; the SQLite file is left untouched.
 */
public class SqliteToMysqlMigrator {

    private final DuelsEngine plugin;

    public SqliteToMysqlMigrator(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public MigrationResult migrate() throws SQLException {
        File sqliteFile = new File(plugin.getDataFolder(), "duelsengine.db");
        if (!sqliteFile.isFile()) {
            throw new SQLException("No existe SQLite: " + sqliteFile.getAbsolutePath());
        }

        ConfigurationSection cfg = plugin.getConfig().getConfigurationSection("database");
        if (cfg == null) throw new SQLException("Falta la sección database en config.yml");

        boolean mariaDb = "MARIADB".equalsIgnoreCase(cfg.getString("type", "MYSQL"));
        String mysqlUrl = DatabaseManager.jdbcUrl(cfg, mariaDb);

        String sqliteUrl = "jdbc:sqlite:" + sqliteFile.getAbsolutePath().replace("\\", "/")
                + "?journal_mode=WAL&busy_timeout=10000";

        try (Connection sqlite = DriverManager.getConnection(sqliteUrl);
             Connection mysql = DriverManager.getConnection(
                     mysqlUrl,
                     cfg.getString("user", "root"),
                     cfg.getString("password", "")
             )) {
            mysql.setAutoCommit(false);
            try {
                createMysqlTables(mysql);
                int players = copyPlayers(sqlite, mysql);
                int kitStats = copyKitStats(sqlite, mysql);
                int duelRecords = copyDuelRecords(sqlite, mysql);
                mysql.commit();
                return new MigrationResult(players, kitStats, duelRecords);
            } catch (SQLException e) {
                mysql.rollback();
                throw e;
            }
        }
    }

    private void createMysqlTables(Connection mysql) throws SQLException {
        try (Statement st = mysql.createStatement()) {
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS players (
                      uuid varchar(36) NOT NULL,
                      name varchar(32) NOT NULL,
                      elo int NOT NULL,
                      rank_index int NOT NULL,
                      wins int NOT NULL,
                      losses int NOT NULL,
                      draws int NOT NULL,
                      kill_effect varchar(64) NULL,
                      win_effect varchar(64) NULL,
                      trail varchar(64) NULL,
                      last_seen datetime(6) NULL,
                      PRIMARY KEY (uuid)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """);
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS player_kit_rank_stats (
                      id bigint NOT NULL AUTO_INCREMENT,
                      player_uuid varchar(36) NOT NULL,
                      mode varchar(24) NOT NULL,
                      kit varchar(64) NOT NULL,
                      elo int NOT NULL,
                      rank_index int NOT NULL,
                      wins int NOT NULL,
                      losses int NOT NULL,
                      draws int NOT NULL,
                      matches_played int NOT NULL,
                      last_played datetime(6) NULL,
                      PRIMARY KEY (id),
                      UNIQUE KEY uk_player_kit_rank_scope (player_uuid, mode, kit)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """);
            st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS duel_records (
                      id bigint NOT NULL AUTO_INCREMENT,
                      winner_uuid varchar(36) NULL,
                      loser_uuid varchar(36) NULL,
                      mode varchar(16) NOT NULL,
                      kit varchar(64) NULL,
                      arena varchar(64) NULL,
                      elo_change int NOT NULL,
                      duration_ms bigint NOT NULL,
                      ended_at datetime(6) NOT NULL,
                      draw boolean NOT NULL DEFAULT false,
                      winner_uuids text NULL,
                      loser_uuids text NULL,
                      winner_names text NULL,
                      loser_names text NULL,
                      participant_uuids text NULL,
                      participant_names text NULL,
                      elo_deltas text NULL,
                      hits text NULL,
                      damage_dealt text NULL,
                      damage_taken text NULL,
                      health_remaining text NULL,
                      kills text NULL,
                      longest_combo text NULL,
                      critical_hits text NULL,
                      PRIMARY KEY (id)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """);
        }
    }

    private int copyPlayers(Connection sqlite, Connection mysql) throws SQLException {
        if (!sqliteTableExists(sqlite, "players")) return 0;
        String select = """
                SELECT uuid, name, elo, rank_index, wins, losses, draws,
                       kill_effect, win_effect, trail, last_seen
                FROM players
                """;
        String upsert = """
                INSERT INTO players
                  (uuid, name, elo, rank_index, wins, losses, draws, kill_effect, win_effect, trail, last_seen)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                  name = VALUES(name),
                  elo = VALUES(elo),
                  rank_index = VALUES(rank_index),
                  wins = VALUES(wins),
                  losses = VALUES(losses),
                  draws = VALUES(draws),
                  kill_effect = VALUES(kill_effect),
                  win_effect = VALUES(win_effect),
                  trail = VALUES(trail),
                  last_seen = VALUES(last_seen)
                """;
        try (Statement st = sqlite.createStatement();
             ResultSet rs = st.executeQuery(select);
             PreparedStatement ps = mysql.prepareStatement(upsert)) {
            int count = 0;
            while (rs.next()) {
                ps.setString(1, rs.getString("uuid"));
                ps.setString(2, rs.getString("name"));
                ps.setInt(3, rs.getInt("elo"));
                ps.setInt(4, rs.getInt("rank_index"));
                ps.setInt(5, rs.getInt("wins"));
                ps.setInt(6, rs.getInt("losses"));
                ps.setInt(7, rs.getInt("draws"));
                setNullableString(ps, 8, rs.getString("kill_effect"));
                setNullableString(ps, 9, rs.getString("win_effect"));
                setNullableString(ps, 10, rs.getString("trail"));
                setNullableInstant(ps, 11, rs.getObject("last_seen"));
                ps.addBatch();
                count++;
            }
            ps.executeBatch();
            return count;
        }
    }

    private int copyKitStats(Connection sqlite, Connection mysql) throws SQLException {
        if (!sqliteTableExists(sqlite, "player_kit_rank_stats")) return 0;
        String select = """
                SELECT id, player_uuid, mode, kit, elo, rank_index, wins, losses,
                       draws, matches_played, last_played
                FROM player_kit_rank_stats
                """;
        String upsert = """
                INSERT INTO player_kit_rank_stats
                  (id, player_uuid, mode, kit, elo, rank_index, wins, losses, draws, matches_played, last_played)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                  player_uuid = VALUES(player_uuid),
                  mode = VALUES(mode),
                  kit = VALUES(kit),
                  elo = VALUES(elo),
                  rank_index = VALUES(rank_index),
                  wins = VALUES(wins),
                  losses = VALUES(losses),
                  draws = VALUES(draws),
                  matches_played = VALUES(matches_played),
                  last_played = VALUES(last_played)
                """;
        try (Statement st = sqlite.createStatement();
             ResultSet rs = st.executeQuery(select);
             PreparedStatement ps = mysql.prepareStatement(upsert)) {
            int count = 0;
            while (rs.next()) {
                ps.setLong(1, rs.getLong("id"));
                ps.setString(2, rs.getString("player_uuid"));
                ps.setString(3, rs.getString("mode"));
                ps.setString(4, rs.getString("kit"));
                ps.setInt(5, rs.getInt("elo"));
                ps.setInt(6, rs.getInt("rank_index"));
                ps.setInt(7, rs.getInt("wins"));
                ps.setInt(8, rs.getInt("losses"));
                ps.setInt(9, rs.getInt("draws"));
                ps.setInt(10, rs.getInt("matches_played"));
                setNullableInstant(ps, 11, rs.getObject("last_played"));
                ps.addBatch();
                count++;
            }
            ps.executeBatch();
            return count;
        }
    }

    private int copyDuelRecords(Connection sqlite, Connection mysql) throws SQLException {
        if (!sqliteTableExists(sqlite, "duel_records")) return 0;
        String select = """
                SELECT id, winner_uuid, loser_uuid, mode, kit, arena,
                       elo_change, duration_ms, ended_at
                FROM duel_records
                """;
        String upsert = """
                INSERT INTO duel_records
                  (id, winner_uuid, loser_uuid, mode, kit, arena, elo_change, duration_ms, ended_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                  winner_uuid = VALUES(winner_uuid),
                  loser_uuid = VALUES(loser_uuid),
                  mode = VALUES(mode),
                  kit = VALUES(kit),
                  arena = VALUES(arena),
                  elo_change = VALUES(elo_change),
                  duration_ms = VALUES(duration_ms),
                  ended_at = VALUES(ended_at)
                """;
        try (Statement st = sqlite.createStatement();
             ResultSet rs = st.executeQuery(select);
             PreparedStatement ps = mysql.prepareStatement(upsert)) {
            int count = 0;
            while (rs.next()) {
                ps.setLong(1, rs.getLong("id"));
                setNullableString(ps, 2, rs.getString("winner_uuid"));
                setNullableString(ps, 3, rs.getString("loser_uuid"));
                ps.setString(4, rs.getString("mode"));
                setNullableString(ps, 5, rs.getString("kit"));
                setNullableString(ps, 6, rs.getString("arena"));
                ps.setInt(7, rs.getInt("elo_change"));
                ps.setLong(8, rs.getLong("duration_ms"));
                setRequiredInstant(ps, 9, rs.getObject("ended_at"));
                ps.addBatch();
                count++;
            }
            ps.executeBatch();
            return count;
        }
    }

    private boolean sqliteTableExists(Connection sqlite, String tableName) throws SQLException {
        try (PreparedStatement ps = sqlite.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
            ps.setString(1, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private void setNullableString(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null || value.isBlank()) ps.setNull(index, java.sql.Types.VARCHAR);
        else ps.setString(index, value);
    }

    private void setRequiredInstant(PreparedStatement ps, int index, Object value) throws SQLException {
        Timestamp ts = toTimestamp(value);
        if (ts == null) ts = Timestamp.from(Instant.EPOCH);
        ps.setTimestamp(index, ts);
    }

    private void setNullableInstant(PreparedStatement ps, int index, Object value) throws SQLException {
        Timestamp ts = toTimestamp(value);
        if (ts == null) ps.setNull(index, java.sql.Types.TIMESTAMP);
        else ps.setTimestamp(index, ts);
    }

    private Timestamp toTimestamp(Object value) {
        if (value == null) return null;
        if (value instanceof Timestamp ts) return ts;
        if (value instanceof java.util.Date date) return new Timestamp(date.getTime());
        if (value instanceof Number number) {
            long raw = number.longValue();
            long millis = raw < 10_000_000_000L ? raw * 1000L : raw;
            return new Timestamp(millis);
        }

        String text = String.valueOf(value).trim();
        if (text.isEmpty()) return null;

        try {
            return Timestamp.from(Instant.parse(text));
        } catch (DateTimeParseException ignored) {
            // Try common SQLite/Hibernate timestamp shapes below.
        }

        for (String pattern : new String[]{
                "yyyy-MM-dd HH:mm:ss.SSSSSS",
                "yyyy-MM-dd HH:mm:ss.SSS",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm:ss.SSSSSS",
                "yyyy-MM-dd'T'HH:mm:ss.SSS",
                "yyyy-MM-dd'T'HH:mm:ss"
        }) {
            try {
                LocalDateTime local = LocalDateTime.parse(
                        text,
                        DateTimeFormatter.ofPattern(pattern, Locale.ROOT)
                );
                return Timestamp.from(local.toInstant(ZoneOffset.UTC));
            } catch (DateTimeParseException ignored) {
                // Try next pattern.
            }
        }

        return null;
    }

    public record MigrationResult(int players, int kitStats, int duelRecords) {
        public int total() {
            return players + kitStats + duelRecords;
        }
    }
}
