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
import java.util.function.Supplier;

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
        int threads = db.isSqlite() ? 1 : plugin.getConfig().getInt("database.async-threads", 2);
        this.executor = Executors.newFixedThreadPool(Math.max(1, threads), r -> {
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
        return track(CompletableFuture.supplyAsync(() -> withRetry(() -> db.fromTransaction(s -> {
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
        })), executor), "load profile " + uuid);
    }

    public CompletableFuture<Void> save(PlayerProfile profile) {
        return track(CompletableFuture.runAsync(() ->
                withRetryVoid(() -> db.inTransaction(s -> s.merge(profile))), executor),
                "save profile " + profile.getUuid());
    }

    public CompletableFuture<Void> saveRecord(DuelRecord record) {
        return track(CompletableFuture.runAsync(() ->
                withRetryVoid(() -> db.inTransaction(s -> s.persist(record))), executor),
                "save duel record");
    }

    public CompletableFuture<List<PlayerProfile>> topByElo(int limit) {
        return track(CompletableFuture.supplyAsync(() -> withRetry(() -> db.fromTransaction(s ->
                s.createQuery("from PlayerProfile order by elo desc, rankIndex desc", PlayerProfile.class)
                        .setMaxResults(limit)
                        .list())), executor),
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
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) executor.shutdownNow();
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

    private void withRetryVoid(Runnable work) {
        withRetry(() -> {
            work.run();
            return null;
        });
    }

    private <T> T withRetry(Supplier<T> work) {
        int attempts = db.isSqlite() ? 5 : 1;
        long delay = 75L;
        RuntimeException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return work.get();
            } catch (RuntimeException e) {
                if (!isBusyLock(e) || attempt == attempts) throw e;
                last = e;
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
                delay *= 2L;
            }
        }
        throw last == null ? new IllegalStateException("DB retry failed without captured exception") : last;
    }

    private boolean isBusyLock(Throwable error) {
        Throwable current = error;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (lower.contains("sqlite_busy")
                        || lower.contains("database is locked")
                        || lower.contains("lockacquisition")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}

