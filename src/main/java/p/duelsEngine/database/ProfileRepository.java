package p.duelsEngine.database;

import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.DuelRecord;
import p.duelsEngine.database.entity.PlayerProfile;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Cache + repositorio asíncrono para PlayerProfile.
 * Mantiene en memoria los perfiles online; persiste en background.
 */
public class ProfileRepository {

    private final DuelsEngine plugin;
    private final DatabaseManager db;
    private final ConcurrentHashMap<UUID, PlayerProfile> cache = new ConcurrentHashMap<>();
    private final ExecutorService executor;
    private final ConcurrentMap<CompletableFuture<?>, Boolean> pending = new ConcurrentHashMap<>();

    public ProfileRepository(DuelsEngine plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "DuelsEngine-DB");
            t.setDaemon(true);
            return t;
        });
    }

    public PlayerProfile getCached(UUID uuid) {
        return cache.get(uuid);
    }

    public CompletableFuture<PlayerProfile> loadOrCreate(UUID uuid, String name) {
        PlayerProfile cached = cache.get(uuid);
        if (cached != null) return CompletableFuture.completedFuture(cached);
        int startElo = plugin.getConfig().getInt("elo.start", 100);
        return track(CompletableFuture.supplyAsync(() -> db.fromTransaction(s -> {
            PlayerProfile p = s.find(PlayerProfile.class, uuid.toString());
            if (p == null) {
                p = new PlayerProfile(uuid, name, startElo);
                s.persist(p);
            } else if (!name.equals(p.getName())) {
                p.setName(name);
            }
            p.setLastSeen(Instant.now());
            cache.put(uuid, p);
            return p;
        }), executor), "load profile " + uuid);
    }

    public CompletableFuture<Void> save(PlayerProfile profile) {
        return track(CompletableFuture.runAsync(() ->
                db.inTransaction(s -> s.merge(profile)), executor),
                "save profile " + profile.getUuid());
    }

    public CompletableFuture<Void> saveRecord(DuelRecord record) {
        return track(CompletableFuture.runAsync(() ->
                db.inTransaction(s -> s.persist(record)), executor),
                "save duel record");
    }

    public CompletableFuture<List<PlayerProfile>> topByElo(int limit) {
        return track(CompletableFuture.supplyAsync(() -> db.fromTransaction(s ->
                s.createQuery("from PlayerProfile order by elo desc, rankIndex desc", PlayerProfile.class)
                        .setMaxResults(limit)
                        .list()), executor),
                "load leaderboard");
    }

    public void unload(UUID uuid) {
        PlayerProfile p = cache.remove(uuid);
        if (p != null) save(p);
    }

    public void shutdown() {
        CompletableFuture<?>[] futures = pending.keySet().toArray(CompletableFuture[]::new);
        if (futures.length > 0) {
            try {
                CompletableFuture.allOf(futures).get(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                plugin.getLogger().warning("No se pudieron confirmar todos los guardados antes del apagado: "
                        + e.getMessage());
            }
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    private <T> CompletableFuture<T> track(CompletableFuture<T> future, String operation) {
        pending.put(future, Boolean.TRUE);
        return future.whenComplete((result, error) -> {
            pending.remove(future);
            if (error != null) {
                plugin.getLogger().warning("Error en DB async (" + operation + "): "
                        + error.getMessage());
            }
        });
    }
}

