package p.duelsEngine.database;

import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.DuelRecord;
import p.duelsEngine.database.entity.PlayerKitRankStats;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.duel.MatchHistory;
import p.duelsEngine.elo.EloBonus;
import p.duelsEngine.elo.EloCalculator;
import p.duelsEngine.elo.EloSettings;

import java.time.Instant;
import java.util.List;
import java.util.Collection;
import java.util.Map;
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
            plugin.getRankManager().normalize(p);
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

    public CompletableFuture<ManualEloResult> setManualElo(UUID uuid, String name, int elo) {
        int targetElo = Math.max(0, elo);
        return updateManualElo(uuid, name, current -> targetElo, "set manual elo " + uuid);
    }

    public CompletableFuture<ManualEloResult> addManualElo(UUID uuid, String name, int delta) {
        return updateManualElo(uuid, name, current -> clampElo((long) current + delta),
                "add manual elo " + uuid);
    }

    public CompletableFuture<Void> saveRecord(DuelRecord record) {
        return track(CompletableFuture.runAsync(() ->
                withRetryVoid(() -> db.inTransaction(s -> s.persist(record))), executor),
                "save duel record");
    }

    public CompletableFuture<Void> saveKitRankResult(String mode, String kit,
                                                     List<UUID> winners, List<UUID> losers,
                                                     boolean draw, Map<UUID, Integer> winnerBonuses) {
        String normalizedMode = normalizeScope(mode, "UNKNOWN_MODE");
        String normalizedKit = normalizeScope(kit, "UNKNOWN_KIT");
        List<UUID> safeWinners = winners == null ? List.of() : List.copyOf(winners);
        List<UUID> safeLosers = losers == null ? List.of() : List.copyOf(losers);
        Map<UUID, Integer> safeBonuses = winnerBonuses == null ? Map.of() : Map.copyOf(winnerBonuses);
        return track(CompletableFuture.runAsync(() -> withRetryVoid(() -> db.inTransaction(s -> {
            int startElo = plugin.getConfig().getInt("elo.start", 100);
            List<PlayerKitRankStats> winnerStats = safeWinners.stream()
                    .map(uuid -> findOrCreateKitRankStats(s, uuid, normalizedMode, normalizedKit, startElo))
                    .toList();
            List<PlayerKitRankStats> loserStats = safeLosers.stream()
                    .map(uuid -> findOrCreateKitRankStats(s, uuid, normalizedMode, normalizedKit, startElo))
                    .toList();

            if (!draw && !winnerStats.isEmpty() && !loserStats.isEmpty()) {
                int avgWinner = winnerStats.stream().mapToInt(PlayerKitRankStats::getElo).sum() / winnerStats.size();
                int avgLoser = loserStats.stream().mapToInt(PlayerKitRankStats::getElo).sum() / loserStats.size();
                int delta = scopedEloDelta(avgWinner, avgLoser, normalizedMode, normalizedKit);
                int lossDelta = scopedEloLossDelta(delta);
                for (PlayerKitRankStats stats : winnerStats) {
                    int bonus = Math.max(0, safeBonuses.getOrDefault(stats.getPlayerUuid(), 0));
                    applyKitRankDelta(stats, delta + bonus);
                    stats.setWins(stats.getWins() + 1);
                    markKitRankPlayed(stats);
                }
                for (PlayerKitRankStats stats : loserStats) {
                    applyKitRankDelta(stats, -lossDelta);
                    stats.setLosses(stats.getLosses() + 1);
                    markKitRankPlayed(stats);
                }
            } else {
                for (PlayerKitRankStats stats : winnerStats) {
                    stats.setDraws(stats.getDraws() + 1);
                    markKitRankPlayed(stats);
                }
                for (PlayerKitRankStats stats : loserStats) {
                    stats.setDraws(stats.getDraws() + 1);
                    markKitRankPlayed(stats);
                }
            }
        })), executor), "save kit rank result " + normalizedMode + "/" + normalizedKit);
    }

    public CompletableFuture<List<PlayerProfile>> topByElo(int limit) {
        return track(CompletableFuture.supplyAsync(() -> withRetry(() -> db.fromTransaction(s ->
                s.createQuery("""
                                from PlayerProfile p
                                where (p.wins + p.losses + p.draws) > 0
                                   or exists (
                                      select 1
                                      from DuelRecord d
                                      where (d.winnerUuid = p.uuid
                                         or d.loserUuid = p.uuid
                                         or d.participantUuids like concat('%', p.uuid, '%'))
                                        and lower(d.mode) not like '%party%'
                                        and lower(d.mode) not like '%práct%'
                                        and lower(d.mode) not like '%pract%'
                                   )
                                order by p.rankIndex desc, p.elo desc
                                """, PlayerProfile.class)
                        .setMaxResults(limit)
                        .list())), executor),
                "load leaderboard");
    }

    public CompletableFuture<List<MatchHistory.Entry>> recentHistory(UUID player, int limit) {
        String needle = player.toString();
        int safeLimit = Math.max(1, Math.min(100, limit));
        return track(CompletableFuture.supplyAsync(() -> withRetry(() -> db.fromTransaction(s -> {
            List<DuelRecord> records = s.createQuery("""
                            from DuelRecord
                            where (winnerUuid = :uuid
                               or loserUuid = :uuid
                               or participantUuids like :needle)
                              and lower(mode) not like '%party%'
                              and lower(mode) not like '%práct%'
                              and lower(mode) not like '%pract%'
                            order by endedAt desc
                            """, DuelRecord.class)
                    .setParameter("uuid", needle)
                    .setParameter("needle", "%" + needle + "%")
                    .setMaxResults(safeLimit)
                    .list();
            return records.stream()
                    .map(record -> toHistoryEntry(record, player))
                    .toList();
        })), executor), "load match history " + player);
    }

    public void unload(UUID uuid) {
        PlayerProfile p = cache.remove(uuid);
        if (p != null) save(p);
    }

    /** Confirma en MySQL el estado actual antes de mover jugadores a otra instancia. */
    public CompletableFuture<Void> flush(Collection<UUID> players) {
        if (players == null || players.isEmpty()) return CompletableFuture.completedFuture(null);
        List<PlayerProfile> profiles = players.stream().distinct()
                .map(cache::get)
                .filter(java.util.Objects::nonNull)
                .toList();
        CompletableFuture<?>[] earlierWrites = pending.keySet().toArray(CompletableFuture[]::new);
        return CompletableFuture.allOf(earlierWrites)
                .handle((ignored, previousError) -> null)
                .thenCompose(ignored -> {
                    CompletableFuture<?>[] finalWrites = profiles.stream()
                            .map(this::save)
                            .toArray(CompletableFuture[]::new);
                    return CompletableFuture.allOf(finalWrites);
                });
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

    private CompletableFuture<ManualEloResult> updateManualElo(UUID uuid, String name,
                                                               java.util.function.IntUnaryOperator updater,
                                                               String operation) {
        String cleanName = name == null || name.isBlank() ? uuid.toString().substring(0, 8) : name;
        return track(CompletableFuture.supplyAsync(() -> withRetry(() -> db.fromTransaction(s -> {
            int startElo = plugin.getConfig().getInt("elo.start", 100);
            PlayerProfile p = s.find(PlayerProfile.class, uuid.toString());
            if (p == null) {
                p = new PlayerProfile(uuid, cleanName, startElo);
                s.persist(p);
            } else if (!cleanName.equals(p.getName())) {
                p.setName(cleanName);
            }
            plugin.getRankManager().normalize(p);
            int oldElo = plugin.getRankManager().totalElo(p);
            int requestedElo = Math.max(0, updater.applyAsInt(oldElo));
            plugin.getRankManager().setTotalElo(p, requestedElo);
            int newElo = plugin.getRankManager().totalElo(p);
            p.setLastSeen(Instant.now());
            cache.put(uuid, p);
            return new ManualEloResult(p.getName(), oldElo, newElo);
        })), executor), operation);
    }

    public record ManualEloResult(String name, int oldElo, int newElo) {
        public int delta() {
            return newElo - oldElo;
        }
    }

    private PlayerKitRankStats findOrCreateKitRankStats(org.hibernate.Session session, UUID uuid,
                                                        String mode, String kit, int startElo) {
        PlayerKitRankStats stats = session.createQuery("""
                        from PlayerKitRankStats
                        where playerUuid = :playerUuid and mode = :mode and kit = :kit
                        """, PlayerKitRankStats.class)
                .setParameter("playerUuid", uuid.toString())
                .setParameter("mode", mode)
                .setParameter("kit", kit)
                .uniqueResult();
        if (stats != null) return stats;
        stats = new PlayerKitRankStats(uuid, mode, kit, startElo);
        session.persist(stats);
        return stats;
    }

    private int scopedEloDelta(int avgWinner, int avgLoser, String mode, String kit) {
        int k = plugin.getConfig().getInt("duel.base-elo-change", 25);
        int delta = EloCalculator.delta(avgWinner, avgLoser, k);
        double upsetMultiplier = EloBonus.upsetMultiplier(avgWinner, avgLoser);
        double globalMultiplier = plugin.getConfig().getDouble("duel.elo-multiplier", 1.35);
        double scopedMultiplier = EloSettings.scopedMultiplier(plugin.getConfig(), mode, kit);
        int minimumDelta = plugin.getConfig().getInt("duel.min-elo-change", 3);
        return Math.max(minimumDelta, (int) Math.round(delta * upsetMultiplier * globalMultiplier * scopedMultiplier));
    }

    private int scopedEloLossDelta(int winnerDelta) {
        double lossMultiplier = plugin.getConfig().getDouble("duel.elo-loss-multiplier", 0.78);
        int maxLoss = plugin.getConfig().getInt("duel.max-elo-loss", 38);
        int profitMargin = Math.max(0, plugin.getConfig().getInt("duel.min-elo-profit-margin", 8));
        int loss = (int) Math.round(winnerDelta * Math.max(0.0, lossMultiplier));
        loss = Math.max(1, loss);
        if (maxLoss > 0) loss = Math.min(loss, maxLoss);
        int maxLossForProfit = Math.max(1, winnerDelta - profitMargin);
        return Math.min(loss, maxLossForProfit);
    }

    private void applyKitRankDelta(PlayerKitRankStats stats, int delta) {
        int newElo = stats.getElo() + delta;
        int threshold = plugin.getRankManager().threshold();
        int maxRankIndex = Math.max(0, plugin.getRankManager().ranks().size() - 1);
        int maxIterations = Math.max(1, plugin.getRankManager().ranks().size());
        while (newElo >= threshold && stats.getRankIndex() < maxRankIndex && maxIterations-- > 0) {
            stats.setRankIndex(stats.getRankIndex() + 1);
            newElo -= threshold;
        }
        stats.setElo(Math.max(0, newElo));
    }

    private void markKitRankPlayed(PlayerKitRankStats stats) {
        stats.setMatchesPlayed(stats.getMatchesPlayed() + 1);
        stats.setLastPlayed(Instant.now());
    }

    private String normalizeScope(String value, String fallback) {
        String clean = value == null || value.isBlank() ? fallback : value.trim();
        return clean.length() > 64 ? clean.substring(0, 64) : clean;
    }

    private static int clampElo(long value) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, value));
    }

    private MatchHistory.Entry toHistoryEntry(DuelRecord record, UUID player) {
        String uuid = player.toString();
        boolean draw = record.isDraw();
        boolean won = containsToken(record.getWinnerUuids(), uuid)
                || uuid.equals(record.getWinnerUuid());
        String opponent = won ? namesOrFallback(record.getLoserNames(), record.getLoserUuid())
                : namesOrFallback(record.getWinnerNames(), record.getWinnerUuid());
        if (draw || opponent == null || opponent.isBlank()) {
            opponent = opponentNamesFromParticipants(record, uuid);
        }

        return new MatchHistory.Entry(
                record.getEndedAt() == null ? System.currentTimeMillis() : record.getEndedAt().toEpochMilli(),
                record.getMode(),
                won,
                draw,
                opponent == null || opponent.isBlank() ? "?" : opponent,
                intMetric(record.getEloDeltas(), uuid, won ? record.getEloChange() : -record.getEloChange()),
                record.getDurationMs(),
                intMetric(record.getHits(), uuid, 0),
                doubleMetric(record.getDamageDealt(), uuid, 0),
                record.getArena() == null ? "?" : record.getArena(),
                record.getKit() == null ? "?" : record.getKit(),
                intMetric(record.getKills(), uuid, 0),
                intMetric(record.getLongestCombo(), uuid, 0),
                intMetric(record.getCriticalHits(), uuid, 0),
                doubleMetric(record.getDamageTaken(), uuid, 0)
        );
    }

    private boolean containsToken(String joined, String value) {
        if (joined == null || joined.isBlank()) return false;
        for (String token : joined.split(",")) {
            if (token.trim().equals(value)) return true;
        }
        return false;
    }

    private String namesOrFallback(String names, String fallbackUuid) {
        if (names != null && !names.isBlank()) return names.replace("|", ", ");
        return fallbackUuid == null ? "?" : fallbackUuid;
    }

    private String opponentNamesFromParticipants(DuelRecord record, String ownUuid) {
        String uuids = record.getParticipantUuids();
        String names = record.getParticipantNames();
        if (uuids == null || names == null) return "?";
        String[] uuidParts = uuids.split(",");
        String[] nameParts = names.split("\\|", -1);
        java.util.ArrayList<String> opponents = new java.util.ArrayList<>();
        for (int i = 0; i < uuidParts.length; i++) {
            if (uuidParts[i].trim().equals(ownUuid)) continue;
            if (i < nameParts.length && !nameParts[i].isBlank()) opponents.add(nameParts[i]);
        }
        return opponents.isEmpty() ? "?" : String.join(", ", opponents);
    }

    private int intMetric(String encoded, String uuid, int fallback) {
        String raw = metric(encoded, uuid);
        if (raw == null) return fallback;
        try {
            return (int) Math.round(Double.parseDouble(raw));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private double doubleMetric(String encoded, String uuid, double fallback) {
        String raw = metric(encoded, uuid);
        if (raw == null) return fallback;
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private String metric(String encoded, String uuid) {
        if (encoded == null || encoded.isBlank()) return null;
        for (String token : encoded.split(",")) {
            int sep = token.indexOf(':');
            if (sep <= 0) continue;
            if (token.substring(0, sep).trim().equals(uuid)) return token.substring(sep + 1).trim();
        }
        return null;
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

