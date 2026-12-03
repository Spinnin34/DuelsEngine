package p.duelsEngine.database.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Ranking oculto por jugador, modo ranked y kit para analiticas futuras.
 */
@Entity
@Table(name = "player_kit_rank_stats",
        uniqueConstraints = @UniqueConstraint(name = "uk_player_kit_rank_scope",
                columnNames = {"player_uuid", "mode", "kit"}))
public class PlayerKitRankStats {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "player_uuid", length = 36, nullable = false)
    private String playerUuid;

    @Column(name = "mode", length = 24, nullable = false)
    private String mode;

    @Column(name = "kit", length = 64, nullable = false)
    private String kit;

    @Column(name = "elo", nullable = false)
    private int elo;

    @Column(name = "rank_index", nullable = false)
    private int rankIndex;

    @Column(name = "wins", nullable = false)
    private int wins;

    @Column(name = "losses", nullable = false)
    private int losses;

    @Column(name = "draws", nullable = false)
    private int draws;

    @Column(name = "matches_played", nullable = false)
    private int matchesPlayed;

    @Column(name = "last_played")
    private Instant lastPlayed;

    public PlayerKitRankStats() {}

    public PlayerKitRankStats(UUID playerUuid, String mode, String kit, int startElo) {
        this.playerUuid = playerUuid.toString();
        this.mode = mode;
        this.kit = kit;
        this.elo = startElo;
        this.rankIndex = 0;
        this.lastPlayed = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getPlayerUuid() { return UUID.fromString(playerUuid); }
    public String getMode() { return mode; }
    public String getKit() { return kit; }
    public int getElo() { return elo; }
    public void setElo(int elo) { this.elo = elo; }
    public int getRankIndex() { return rankIndex; }
    public void setRankIndex(int rankIndex) { this.rankIndex = rankIndex; }
    public int getWins() { return wins; }
    public void setWins(int wins) { this.wins = wins; }
    public int getLosses() { return losses; }
    public void setLosses(int losses) { this.losses = losses; }
    public int getDraws() { return draws; }
    public void setDraws(int draws) { this.draws = draws; }
    public int getMatchesPlayed() { return matchesPlayed; }
    public void setMatchesPlayed(int matchesPlayed) { this.matchesPlayed = matchesPlayed; }
    public Instant getLastPlayed() { return lastPlayed; }
    public void setLastPlayed(Instant lastPlayed) { this.lastPlayed = lastPlayed; }
}
