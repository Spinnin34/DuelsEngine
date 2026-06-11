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

    @Column(name = "mode", length = 16, nullable = false)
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

    public Long getId() { return id; }
    public String getWinnerUuid() { return winnerUuid; }
    public String getLoserUuid() { return loserUuid; }
    public String getMode() { return mode; }
    public String getKit() { return kit; }
    public String getArena() { return arena; }
    public int getEloChange() { return eloChange; }
    public long getDurationMs() { return durationMs; }
    public Instant getEndedAt() { return endedAt; }
}

