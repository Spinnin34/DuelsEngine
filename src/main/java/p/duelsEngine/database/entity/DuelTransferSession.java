package p.duelsEngine.database.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/**
 * Handoff persistente entre el lobby y el servidor dedicado de duelos.
 * MySQL es la autoridad para que una desconexión/reinicio no pierda la partida pendiente.
 */
@Entity
@Table(name = "duel_transfer_sessions", indexes = {
        @Index(name = "idx_transfer_state_expires", columnList = "state, expires_at"),
        @Index(name = "idx_transfer_updated", columnList = "updated_at")
})
public class DuelTransferSession {

    public static final String WAITING = "WAITING";
    public static final String ACTIVE = "ACTIVE";
    public static final String COMPLETED = "COMPLETED";
    public static final String CANCELLED = "CANCELLED";

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "state", length = 16, nullable = false)
    private String state;

    @Column(name = "mode", length = 32, nullable = false)
    private String mode;

    @Column(name = "kit_type", length = 24, nullable = false)
    private String kitType;

    @Column(name = "kit_id", length = 64)
    private String kitId;

    @Column(name = "practice_difficulty", length = 16)
    private String practiceDifficulty;

    @Column(name = "team_a", columnDefinition = "TEXT", nullable = false)
    private String teamA;

    @Column(name = "team_b", columnDefinition = "TEXT", nullable = false)
    private String teamB;

    @Column(name = "participants", columnDefinition = "TEXT", nullable = false)
    private String participants;

    @Column(name = "arrived", columnDefinition = "TEXT", nullable = false)
    private String arrived;

    @Column(name = "loadouts", columnDefinition = "LONGTEXT")
    private String loadouts;

    @Column(name = "claimed_by", length = 64)
    private String claimedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DuelTransferSession() {}

    public DuelTransferSession(String id, String mode, String kitType, String kitId,
                               String teamA, String teamB, String participants,
                               String loadouts, Instant createdAt, Instant expiresAt) {
        this(id, mode, kitType, kitId, null, teamA, teamB, participants,
                loadouts, createdAt, expiresAt);
    }

    public DuelTransferSession(String id, String mode, String kitType, String kitId,
                               String practiceDifficulty, String teamA, String teamB,
                               String participants, String loadouts,
                               Instant createdAt, Instant expiresAt) {
        this.id = id;
        this.state = WAITING;
        this.mode = mode;
        this.kitType = kitType;
        this.kitId = kitId;
        this.practiceDifficulty = practiceDifficulty;
        this.teamA = teamA;
        this.teamB = teamB;
        this.participants = participants;
        this.arrived = "";
        this.loadouts = loadouts;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.updatedAt = createdAt;
    }

    public String getId() { return id; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; touch(); }
    public boolean transitionTo(String target, String... allowedSources) {
        if (target == null || allowedSources == null) return false;
        for (String allowed : allowedSources) {
            if (state.equals(allowed)) {
                setState(target);
                return true;
            }
        }
        return false;
    }
    public String getMode() { return mode; }
    public String getKitType() { return kitType; }
    public String getKitId() { return kitId; }
    public String getPracticeDifficulty() { return practiceDifficulty; }
    public String getTeamA() { return teamA; }
    public String getTeamB() { return teamB; }
    public String getParticipants() { return participants; }
    public String getArrived() { return arrived; }
    public void setArrived(String arrived) { this.arrived = arrived == null ? "" : arrived; touch(); }
    public String getLoadouts() { return loadouts; }
    public String getClaimedBy() { return claimedBy; }
    public void setClaimedBy(String claimedBy) { this.claimedBy = claimedBy; touch(); }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    private void touch() { this.updatedAt = Instant.now(); }
}
