package p.duelsEngine.database.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Registro histórico de duelos para estadísticas y la API.
 */
@Entity
@Table(name = "duel_records")
public class DuelRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "winner_uuid", length = 36)
    private String winnerUuid;

    @Column(name = "loser_uuid", length = 36)
    private String loserUuid;

    @Column(name = "mode", length = 32, nullable = false)
    private String mode;

    @Column(name = "kit", length = 64)
    private String kit;

    @Column(name = "arena", length = 64)
    private String arena;

    @Column(name = "elo_change")
    private int eloChange;

    @Column(name = "duration_ms")
    private long durationMs;

    @Column(name = "ended_at", nullable = false)
    private Instant endedAt;

    @Column(name = "draw")
    private boolean draw;

    @Column(name = "winner_uuids", columnDefinition = "TEXT")
    private String winnerUuids;

    @Column(name = "loser_uuids", columnDefinition = "TEXT")
    private String loserUuids;

    @Column(name = "winner_names", columnDefinition = "TEXT")
    private String winnerNames;

    @Column(name = "loser_names", columnDefinition = "TEXT")
    private String loserNames;

    @Column(name = "participant_uuids", columnDefinition = "TEXT")
    private String participantUuids;

    @Column(name = "participant_names", columnDefinition = "TEXT")
    private String participantNames;

    @Column(name = "elo_deltas", columnDefinition = "TEXT")
    private String eloDeltas;

    @Column(name = "hits", columnDefinition = "TEXT")
    private String hits;

    @Column(name = "damage_dealt", columnDefinition = "TEXT")
    private String damageDealt;

    @Column(name = "damage_taken", columnDefinition = "TEXT")
    private String damageTaken;

    @Column(name = "health_remaining", columnDefinition = "TEXT")
    private String healthRemaining;

    @Column(name = "kills", columnDefinition = "TEXT")
    private String kills;

    @Column(name = "longest_combo", columnDefinition = "TEXT")
    private String longestCombo;

    @Column(name = "critical_hits", columnDefinition = "TEXT")
    private String criticalHits;

    public DuelRecord() {}

    public DuelRecord(UUID winner, UUID loser, String mode, String kit, String arena,
                      int eloChange, long durationMs) {
        this.winnerUuid = winner == null ? null : winner.toString();
        this.loserUuid = loser == null ? null : loser.toString();
        this.mode = mode;
        this.kit = kit;
        this.arena = arena;
        this.eloChange = eloChange;
        this.durationMs = durationMs;
        this.endedAt = Instant.now();
    }

    public void setDraw(boolean draw) { this.draw = draw; }
    public void setWinnerUuids(String winnerUuids) { this.winnerUuids = winnerUuids; }
    public void setLoserUuids(String loserUuids) { this.loserUuids = loserUuids; }
    public void setWinnerNames(String winnerNames) { this.winnerNames = winnerNames; }
    public void setLoserNames(String loserNames) { this.loserNames = loserNames; }
    public void setParticipantUuids(String participantUuids) { this.participantUuids = participantUuids; }
    public void setParticipantNames(String participantNames) { this.participantNames = participantNames; }
    public void setEloDeltas(String eloDeltas) { this.eloDeltas = eloDeltas; }
    public void setHits(String hits) { this.hits = hits; }
    public void setDamageDealt(String damageDealt) { this.damageDealt = damageDealt; }
    public void setDamageTaken(String damageTaken) { this.damageTaken = damageTaken; }
    public void setHealthRemaining(String healthRemaining) { this.healthRemaining = healthRemaining; }
    public void setKills(String kills) { this.kills = kills; }
    public void setLongestCombo(String longestCombo) { this.longestCombo = longestCombo; }
    public void setCriticalHits(String criticalHits) { this.criticalHits = criticalHits; }

    public Long getId() { return id; }
    public String getWinnerUuid() { return winnerUuid; }
    public String getLoserUuid() { return loserUuid; }
    public String getMode() { return mode; }
    public String getKit() { return kit; }
    public String getArena() { return arena; }
    public int getEloChange() { return eloChange; }
    public long getDurationMs() { return durationMs; }
    public Instant getEndedAt() { return endedAt; }
    public boolean isDraw() { return draw; }
    public String getWinnerUuids() { return winnerUuids; }
    public String getLoserUuids() { return loserUuids; }
    public String getWinnerNames() { return winnerNames; }
    public String getLoserNames() { return loserNames; }
    public String getParticipantUuids() { return participantUuids; }
    public String getParticipantNames() { return participantNames; }
    public String getEloDeltas() { return eloDeltas; }
    public String getHits() { return hits; }
    public String getDamageDealt() { return damageDealt; }
    public String getDamageTaken() { return damageTaken; }
    public String getHealthRemaining() { return healthRemaining; }
    public String getKills() { return kills; }
    public String getLongestCombo() { return longestCombo; }
    public String getCriticalHits() { return criticalHits; }
}

