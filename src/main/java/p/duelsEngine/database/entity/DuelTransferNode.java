package p.duelsEngine.database.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

/** Estado de preparación publicado por cada nodo dedicado de duelos. */
@Entity
@Table(name = "duel_transfer_nodes")
public class DuelTransferNode {

    @Id
    @Column(name = "server_id", length = 64, nullable = false)
    private String serverId;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "status", length = 16, nullable = false)
    private String status;

    @Column(name = "plugin_version", length = 32, nullable = false)
    private String pluginVersion;

    @Column(name = "arena_count", nullable = false)
    private int arenaCount;

    @Column(name = "free_arena_count", nullable = false)
    private int freeArenaCount;

    @Column(name = "practice_enabled", nullable = false)
    private boolean practiceEnabled;

    @Column(name = "transfer_acceptance", length = 16, nullable = false)
    private String transferAcceptance;

    @Column(name = "kit_ids", columnDefinition = "TEXT", nullable = false)
    private String kitIds;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DuelTransferNode() {}

    public DuelTransferNode(String serverId, String pluginVersion, int arenaCount,
                            int freeArenaCount, boolean practiceEnabled,
                            String transferAcceptance, String kitIds, Instant updatedAt) {
        this.serverId = serverId;
        updateReady(pluginVersion, arenaCount, freeArenaCount, practiceEnabled,
                transferAcceptance, kitIds, updatedAt);
    }

    public void updateReady(String pluginVersion, int arenaCount, int freeArenaCount,
                            boolean practiceEnabled, String transferAcceptance,
                            String kitIds, Instant now) {
        this.status = "READY";
        this.pluginVersion = pluginVersion == null ? "unknown" : pluginVersion;
        this.arenaCount = Math.max(0, arenaCount);
        this.freeArenaCount = Math.max(0, Math.min(this.arenaCount, freeArenaCount));
        this.practiceEnabled = practiceEnabled;
        this.transferAcceptance = transferAcceptance == null ? "UNKNOWN" : transferAcceptance;
        this.kitIds = kitIds == null ? "" : kitIds;
        this.updatedAt = now == null ? Instant.now() : now;
    }

    public void markOffline(Instant now) {
        this.status = "OFFLINE";
        this.updatedAt = now == null ? Instant.now() : now;
    }

    public boolean isReadyAt(Instant now, Duration maxAge) {
        return isReadyAt(now, maxAge, Duration.ofSeconds(5));
    }

    public boolean isReadyAt(Instant now, Duration maxAge, Duration clockSkew) {
        if (!"READY".equals(status) || updatedAt == null || now == null || maxAge == null) return false;
        Duration tolerance = clockSkew == null || clockSkew.isNegative() ? Duration.ZERO : clockSkew;
        return !updatedAt.isAfter(now.plus(tolerance))
                && !updatedAt.isBefore(now.minus(maxAge).minus(tolerance));
    }

    public boolean hasKit(String kitId) {
        if (kitId == null || kitId.isBlank()) return true;
        return Arrays.stream(kitIds.split(","))
                .map(String::trim)
                .anyMatch(value -> value.equalsIgnoreCase(kitId));
    }

    public String getServerId() { return serverId; }
    public String getStatus() { return status; }
    public String getPluginVersion() { return pluginVersion; }
    public int getArenaCount() { return arenaCount; }
    public int getFreeArenaCount() { return freeArenaCount; }
    public boolean isPracticeEnabled() { return practiceEnabled; }
    public String getTransferAcceptance() { return transferAcceptance; }
    public String getKitIds() { return kitIds; }
    public Instant getUpdatedAt() { return updatedAt; }
}
