package p.duelsEngine.party;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

public class Party {
    private UUID leader;
    private final Set<UUID> members = new LinkedHashSet<>();
    private final long createdAt = System.currentTimeMillis();

    public Party(UUID leader) {
        this.leader = leader;
        this.members.add(leader);
    }

    public UUID leader() { return leader; }
    public void setLeader(UUID leader) { this.leader = leader; }
    public Set<UUID> members() { return members; }
    public long createdAt() { return createdAt; }
    public int size() { return members.size(); }
    public boolean isMember(UUID uuid) { return members.contains(uuid); }
}

