package p.duelsEngine.database.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "players")
public class PlayerProfile {

    @Id
    @Column(name = "uuid", length = 36, nullable = false)
    private String uuid;

    @Column(name = "name", length = 32, nullable = false)
    private String name;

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

    @Column(name = "kill_effect", length = 64)
    private String killEffect;

    @Column(name = "win_effect", length = 64)
    private String winEffect;

    @Column(name = "trail", length = 64)
    private String trail;

    @Column(name = "last_seen")
    private Instant lastSeen;

    public PlayerProfile() {}

    public PlayerProfile(UUID uuid, String name, int startElo) {
        this.uuid = uuid.toString();
        this.name = name;
        this.elo = startElo;
        this.rankIndex = 0;
        this.wins = 0;
        this.losses = 0;
        this.draws = 0;
        this.lastSeen = Instant.now();
    }

    public UUID getUuid() { return UUID.fromString(uuid); }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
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
    public String getKillEffect() { return killEffect; }
    public void setKillEffect(String killEffect) { this.killEffect = killEffect; }
    public String getWinEffect() { return winEffect; }
    public void setWinEffect(String winEffect) { this.winEffect = winEffect; }
    public String getTrail() { return trail; }
    public void setTrail(String trail) { this.trail = trail; }
    public Instant getLastSeen() { return lastSeen; }
    public void setLastSeen(Instant lastSeen) { this.lastSeen = lastSeen; }
}

