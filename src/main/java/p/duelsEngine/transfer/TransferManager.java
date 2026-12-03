package p.duelsEngine.transfer;

import jakarta.persistence.LockModeType;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.database.entity.DuelTransferSession;
import p.duelsEngine.database.entity.DuelTransferNode;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.kit.Kit;
import p.duelsEngine.kit.KitType;
import p.duelsEngine.practice.PracticeDifficulty;
import p.duelsEngine.util.Messages;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Coordina handoffs entre dos servidores Paper mediante una sesión compartida en MySQL.
 * La transferencia nunca cuenta como abandono porque el duelo sólo existe en el destino.
 */
public final class TransferManager {

    public enum Role { LOBBY, DUELS }
    private enum Method { TRANSFER_PACKET, PROXY_CONNECT }

    private final DuelsEngine plugin;
    private final NamespacedKey sessionCookieKey;
    private final ExecutorService databaseExecutor;
    private final Map<UUID, UUID> outboundByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Long> outboundExpiresAt = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> inboundByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, DuelTransferSession> pendingStartSessions = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> arrivalGuardTasks = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> sessionByDuel = new ConcurrentHashMap<>();
    private final Map<UUID, List<UUID>> transferredPlayersByDuel = new ConcurrentHashMap<>();
    private final Set<UUID> returningPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> startingSessions = ConcurrentHashMap.newKeySet();
    private final ThreadLocal<StartingTransfer> startingSessionContext = new ThreadLocal<>();
    private BukkitTask maintenanceTask;

    private volatile boolean configured;
    private volatile boolean operational;
    private volatile Role role = Role.LOBBY;
    private volatile Method method = Method.TRANSFER_PACKET;
    private volatile String serverId = "duels-1";
    private volatile DuelTransferNode targetNode;
    private volatile String targetNodeError = "esperando el primer heartbeat";
    private volatile int heartbeatTimeoutSeconds = 20;
    private volatile int clockSkewToleranceSeconds = 10;
    private volatile TransferServerProperties.Acceptance localTransferAcceptance =
            TransferServerProperties.Acceptance.UNKNOWN;
    private volatile boolean stopping;
    private volatile long lastRetentionCleanup;

    public TransferManager(DuelsEngine plugin) {
        this.plugin = plugin;
        this.sessionCookieKey = new NamespacedKey(plugin, "transfer_session");
        this.databaseExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "DuelsEngine-Transfer-DB");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void start() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, "BungeeCord");
        reload();
        maintenanceTask = Bukkit.getScheduler().runTaskTimer(plugin, this::maintenance, 100L, 100L);
        publishNodeHeartbeat();
    }

    public void reload() {
        configured = plugin.getConfig().getBoolean("transfer.enabled", false);
        String rawRole = plugin.getConfig().getString("transfer.role", "LOBBY");
        String rawMethod = plugin.getConfig().getString("transfer.method", "TRANSFER_PACKET");
        role = parseEnum(Role.class, rawRole, Role.LOBBY);
        method = parseEnum(Method.class, rawMethod, Method.TRANSFER_PACKET);
        serverId = safeServerId(plugin.getConfig().getString("transfer.server-id", "duels-1"));
        heartbeatTimeoutSeconds = Math.max(10,
                plugin.getConfig().getInt("transfer.node-heartbeat-timeout-seconds", 20));
        clockSkewToleranceSeconds = Math.max(0, Math.min(60,
                plugin.getConfig().getInt("transfer.clock-skew-tolerance-seconds", 10)));
        targetNode = null;
        targetNodeError = "esperando el heartbeat de '" + serverId + "'";
        localTransferAcceptance = method == Method.PROXY_CONNECT
                ? TransferServerProperties.Acceptance.NOT_REQUIRED
                : TransferServerProperties.readAcceptance(plugin.getServer());
        boolean validRole = enumValueExists(Role.class, rawRole);
        boolean validMethod = enumValueExists(Method.class, rawMethod);
        boolean validTargets = validTarget(target("duels-target")) && validTarget(target("return-target"));
        operational = configured && !plugin.getDatabase().isSqlite()
                && validRole && validMethod && validTargets;
        if (configured && !operational) {
            plugin.getLogger().severe("transfer.enabled=true tiene una configuración inválida. Comprueba "
                    + "database.type=MYSQL/MARIADB, role, method y ambos destinos. Las transferencias quedan bloqueadas.");
        } else if (operational) {
            plugin.getLogger().info("Transferencias de duelos activas: role=" + role + ", method=" + method
                    + ", server-id=" + serverId);
            if (role == Role.DUELS && method == Method.TRANSFER_PACKET
                    && localTransferAcceptance != TransferServerProperties.Acceptance.ENABLED) {
                plugin.getLogger().severe("Este nodo DUELS no confirma accepts-transfers=true en server.properties "
                        + "(estado=" + localTransferAcceptance + "). Los clientes Transfer serán rechazados.");
            }
        }
        refreshTargetReadiness();
    }

    public void stop() {
        if (maintenanceTask != null) maintenanceTask.cancel();
        publishNodeOffline();
        databaseExecutor.shutdown();
        try {
            if (!databaseExecutor.awaitTermination(5, TimeUnit.SECONDS)) databaseExecutor.shutdownNow();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            databaseExecutor.shutdownNow();
        }
        outboundByPlayer.clear();
        outboundExpiresAt.clear();
        inboundByPlayer.clear();
        pendingStartSessions.clear();
        arrivalGuardTasks.values().forEach(BukkitTask::cancel);
        arrivalGuardTasks.clear();
        sessionByDuel.clear();
        transferredPlayersByDuel.clear();
        returningPlayers.clear();
        startingSessions.clear();
    }

    public void beginShutdown() { stopping = true; }

    public boolean isConfigured() { return configured; }
    public boolean isOperational() { return operational; }
    public boolean isLobby() { return role == Role.LOBBY; }
    public boolean isDuelServer() { return role == Role.DUELS; }
    public String statusLine() {
        boolean targetBlocked = configured && operational && role == Role.LOBBY
                && targetIssue(targetNode, null, null) != null;
        boolean localPacketBlocked = configured && operational && role == Role.DUELS
                && method == Method.TRANSFER_PACKET
                && localTransferAcceptance != TransferServerProperties.Acceptance.ENABLED;
        String state = !configured ? "&eDESACTIVADO"
                : operational && !targetBlocked && !localPacketBlocked ? "&aOPERATIVO" : "&cBLOQUEADO";
        String target = "";
        if (configured && operational && role == Role.LOBBY) {
            String issue = targetIssue(targetNode, null, null);
            target = issue == null ? " &7| Destino: &aREADY"
                    : " &7| Destino: &c" + safeReason(issue);
        }
        if (configured && operational && role == Role.DUELS && method == Method.TRANSFER_PACKET) {
            target = " &7| acepta Transfer: "
                    + (localTransferAcceptance == TransferServerProperties.Acceptance.ENABLED
                    ? "&aENABLED" : "&c" + localTransferAcceptance);
        }
        return "&7Transfer: " + state + " &7| Rol: &f" + role
                + " &7| Método: &f" + method + " &7| Nodo: &f" + serverId + target;
    }
    public boolean shouldDispatch(DuelMode mode) {
        return configured && role == Role.LOBBY && mode != null && !mode.isPractice();
    }
    public boolean shouldDispatchPractice() {
        return configured && role == Role.LOBBY;
    }
    public boolean isInTransit(UUID player) {
        return outboundByPlayer.containsKey(player) || inboundByPlayer.containsKey(player)
                || returningPlayers.contains(player);
    }

    public boolean ownsTransferredDuel(Duel duel) {
        return duel != null && sessionByDuel.containsKey(duel.id());
    }

    /** Se llama justo antes de publicar DuelStartEvent para cubrir abortos síncronos de otros plugins. */
    public void bindStartingDuel(Duel duel) {
        StartingTransfer transfer = startingSessionContext.get();
        if (transfer != null && duel != null && operational && role == Role.DUELS) {
            sessionByDuel.putIfAbsent(duel.id(), transfer.sessionId());
            transferredPlayersByDuel.putIfAbsent(duel.id(), transfer.players());
        }
    }

    /** Reserva la sesión, la persiste y sólo entonces envía los paquetes de transferencia. */
    public boolean dispatch(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                            KitType kitType, Kit kit) {
        if (!shouldDispatch(mode)) return false;
        return dispatchSession(mode, teamA, teamB, kitType, kit, null);
    }

    public boolean dispatchPractice(Player player, PracticeDifficulty difficulty,
                                    KitType kitType, Kit kit) {
        if (!shouldDispatchPractice() || player == null) return false;
        return dispatchSession(DuelMode.PRACTICE, List.of(player.getUniqueId()), List.of(),
                kitType, kit, difficulty);
    }

    private boolean dispatchSession(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                                    KitType kitType, Kit kit,
                                    PracticeDifficulty practiceDifficulty) {
        List<UUID> safeA = teamA == null ? List.of() : List.copyOf(teamA);
        List<UUID> safeB = teamB == null ? List.of() : List.copyOf(teamB);
        List<UUID> participants = new ArrayList<>(safeA);
        participants.addAll(safeB);
        if (!operational) {
            notifyPlayers(participants, "<red>No se puede abrir el servidor de duelos: configura MySQL compartido.");
            return false;
        }
        String targetIssue = targetIssue(targetNode, mode, kit);
        if (targetIssue != null) {
            notifyPlayers(participants, "<red>El servidor de duelos aún no está listo: <white>"
                    + safeReason(targetIssue) + "<red>.");
            refreshTargetReadiness();
            return false;
        }
        if (!validRequest(mode, safeA, safeB, participants, kitType, kit, practiceDifficulty)) return false;

        UUID sessionId = UUID.randomUUID();
        synchronized (outboundByPlayer) {
            if (participants.stream().anyMatch(this::isInTransit)) {
                notifyPlayers(participants, "<yellow>Ya hay una transferencia de duelo en curso.");
                return false;
            }
            long reservationExpiry = System.currentTimeMillis()
                    + Math.max(10, plugin.getConfig().getInt("transfer.arrival-timeout-seconds", 30)) * 1000L
                    + 5_000L;
            for (UUID uuid : participants) {
                outboundByPlayer.put(uuid, sessionId);
                outboundExpiresAt.put(uuid, reservationExpiry);
            }
        }

        String loadouts;
        try {
            loadouts = encodeEffectiveLoadouts(participants, kitType, kit);
        } catch (IOException ex) {
            releaseOutbound(sessionId, participants);
            plugin.getLogger().warning("No se pudo capturar el inventario para transferir: " + ex.getMessage());
            notifyPlayers(participants, "<red>No se pudo preparar el duelo; no se ha movido a nadie.");
            return false;
        }

        int timeoutSeconds = Math.max(10, plugin.getConfig().getInt("transfer.arrival-timeout-seconds", 30));
        Instant now = Instant.now();
        DuelTransferSession session = new DuelTransferSession(
                sessionId.toString(), mode.name(), kitType.name(), kit == null ? null : kit.id(),
                practiceDifficulty == null ? null : practiceDifficulty.name(),
                join(safeA), join(safeB), join(participants), loadouts, now, now.plusSeconds(timeoutSeconds));

        CompletableFuture.runAsync(() -> {
            ensureTargetReady(mode, kit);
            plugin.getDatabase().inTransaction(s -> s.persist(session));
        }, databaseExecutor)
                .whenComplete((ignored, error) -> runOnMain(() -> {
                    if (error != null) {
                        releaseOutbound(sessionId, participants);
                        plugin.getLogger().severe("No se pudo crear la sesión de transferencia " + sessionId
                                + ": " + rootMessage(error));
                        notifyPlayers(participants, "<red>No se pudo reservar el servidor de duelos: <white>"
                                + safeReason(rootMessage(error)) + "<red>. Nadie fue movido.");
                        return;
                    }
                    if (!allStillReservedAndOnline(sessionId, participants)) {
                        transitionState(sessionId, DuelTransferSession.CANCELLED, DuelTransferSession.WAITING);
                        releaseOutbound(sessionId, participants);
                        notifyPlayers(participants, "<yellow>Duelo cancelado porque un jugador se desconectó antes del traslado.");
                        return;
                    }
                    notifyPlayers(participants, "<#5fc8ff>Partida reservada. Conectando al servidor de duelos...");
                    plugin.getLogger().info("Sesión " + sessionId + " preparada: mode=" + mode
                            + ", jugadores=" + participants.size() + ", destino=" + targetAddress(target("duels-target")));
                    sendGroupToDuels(sessionId, participants);
                }));
        return true;
    }

    /** El destino valida la cookie y registra la llegada sin esperar a que termine de cargar el perfil. */
    public void handleJoin(Player player) {
        handleJoin(player, null);
    }

    public void handleJoin(Player player, CompletableFuture<?> profileLoad) {
        if (!operational || role != Role.DUELS || player == null) return;
        if (method == Method.TRANSFER_PACKET && !player.isTransferred()) {
            if (plugin.getConfig().getBoolean("transfer.duels-server.return-unassigned-players", true)) {
                scheduleReturn(player, "La conexión no procede de una transferencia válida.");
            }
            return;
        }
        if (profileLoad != null) {
            UUID playerId = player.getUniqueId();
            profileLoad.thenRun(() -> runOnMain(() -> {
                UUID sessionId = inboundByPlayer.get(playerId);
                DuelTransferSession pending = sessionId == null ? null : pendingStartSessions.get(sessionId);
                if (pending != null && player.isOnline()) attemptStart(pending);
            }));
        }
        int cookieTimeout = Math.max(2, plugin.getConfig().getInt("transfer.cookie-timeout-seconds", 5));
        player.retrieveCookie(sessionCookieKey)
                .orTimeout(cookieTimeout, TimeUnit.SECONDS)
                .whenComplete((session, error) -> runOnMain(() -> {
                    if (!player.isOnline()) return;
                    if (error != null) {
                        plugin.getLogger().warning("No se pudo leer la cookie de handoff de " + player.getName()
                                + ": " + rootMessage(error));
                        scheduleReturn(player, "No se pudo validar tu sesión de duelo.");
                        return;
                    }
                    UUID sessionId = TransferCookieCodec.decode(session);
                    if (sessionId == null) {
                        if (plugin.getConfig().getBoolean("transfer.duels-server.return-unassigned-players", true)) {
                            scheduleReturn(player, "No tienes una partida asignada en este servidor.");
                        }
                        return;
                    }
                    UUID playerId = player.getUniqueId();
                    markArrival(sessionId, playerId);
                }));
    }

    public void handleQuit(Player player) {
        if (player == null) return;
        UUID playerId = player.getUniqueId();
        outboundByPlayer.remove(playerId);
        outboundExpiresAt.remove(playerId);
        returningPlayers.remove(playerId);
        if (role == Role.DUELS) {
            UUID inbound = inboundByPlayer.remove(playerId);
            if (inbound != null && !sessionByDuel.containsValue(inbound)) {
                cancelSession(inbound, "un jugador se desconectó antes de iniciar el duelo");
            }
        }
    }

    /** Marca el handoff como completo y devuelve a los participantes una vez limpiado el duelo local. */
    public boolean finishAndReturn(Duel duel, boolean aborted) {
        if (!operational || role != Role.DUELS || duel == null) return false;
        UUID sessionId = sessionByDuel.remove(duel.id());
        if (sessionId == null) return false;
        List<UUID> transferredPlayers = transferredPlayersByDuel.remove(duel.id());
        if (transferredPlayers == null || transferredPlayers.isEmpty()) {
            transferredPlayers = duel.allParticipants().stream()
                    .filter(uuid -> Bukkit.getPlayer(uuid) != null)
                    .toList();
        }
        transitionState(sessionId,
                aborted ? DuelTransferSession.CANCELLED : DuelTransferSession.COMPLETED,
                DuelTransferSession.ACTIVE);
        returningPlayers.addAll(transferredPlayers);
        for (UUID uuid : transferredPlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                Messages.sendRaw(player, "<#5fc8ff>Volviendo al servidor principal...");
            }
        }
        if (stopping) {
            for (UUID uuid : transferredPlayers) {
                Player player = Bukkit.getPlayer(uuid);
                if (player != null && player.isOnline()) transferWithRetry(player, target("return-target"), 1);
            }
            return true;
        }
        // El lobby no debe recargar un perfil antiguo y sobrescribir el ELO recién calculado.
        int flushTimeout = Math.max(2, plugin.getConfig().getInt("transfer.profile-flush-timeout-seconds", 8));
        List<UUID> playersToReturn = transferredPlayers;
        plugin.getProfileRepository().flush(playersToReturn)
                .orTimeout(flushTimeout, TimeUnit.SECONDS)
                .whenComplete((ignored, error) ->
                runOnMain(() -> {
                    if (error != null) {
                        plugin.getLogger().warning("El guardado previo al retorno falló: " + rootMessage(error));
                    }
                    for (UUID uuid : playersToReturn) {
                        Player player = Bukkit.getPlayer(uuid);
                        if (player != null && player.isOnline()) {
                            transferWithRetry(player, target("return-target"), 1);
                        }
                    }
                }));
        return true;
    }

    private void markArrival(UUID sessionId, UUID playerId) {
        CompletableFuture.supplyAsync(() -> plugin.getDatabase().fromTransaction(session -> {
            DuelTransferSession entity = session.find(DuelTransferSession.class, sessionId.toString(),
                    LockModeType.PESSIMISTIC_WRITE);
            if (entity == null || !parseSet(entity.getParticipants()).contains(playerId)) return null;
            if (!DuelTransferSession.WAITING.equals(entity.getState())) return entity;
            if (sessionExpired(entity)) {
                entity.transitionTo(DuelTransferSession.CANCELLED, DuelTransferSession.WAITING);
                return entity;
            }
            Set<UUID> arrived = parseSet(entity.getArrived());
            arrived.add(playerId);
            entity.setArrived(join(arrived));
            return entity;
        }), databaseExecutor).whenComplete((session, error) -> runOnMain(() -> {
            Player player = Bukkit.getPlayer(playerId);
            if (error != null || session == null) {
                if (player != null) scheduleReturn(player, "La sesión de traslado dejó de ser válida.");
                return;
            }
            if (player == null || !player.isOnline()) return;
            UUID id = UUID.fromString(session.getId());
            if (!DuelTransferSession.WAITING.equals(session.getState())) {
                if (DuelTransferSession.ACTIVE.equals(session.getState())
                        && sessionByDuel.containsValue(id)) {
                    Messages.sendRaw(player, "<yellow>La partida está terminando; espera el retorno al lobby.");
                } else {
                    scheduleReturn(player, "La sesión ya terminó o caducó.");
                }
                return;
            }
            inboundByPlayer.put(playerId, id);
            scheduleArrivalGuard(session);
            attemptStart(session);
        }));
    }

    private void attemptStart(DuelTransferSession session) {
        UUID sessionId = UUID.fromString(session.getId());
        if (!DuelTransferSession.WAITING.equals(session.getState()) || sessionExpired(session)) return;
        List<UUID> participants = parseList(session.getParticipants());
        Set<UUID> arrived = parseSet(session.getArrived());
        if (!arrived.containsAll(participants)) return;
        if (!participants.stream().allMatch(uuid -> {
            Player player = Bukkit.getPlayer(uuid);
            return player != null && player.isOnline();
        })) return;
        pendingStartSessions.put(sessionId, session);
        if (!participants.stream().allMatch(uuid -> plugin.getProfileRepository().getCached(uuid) != null)) {
            return;
        }
        if (!startingSessions.add(sessionId)) return;
        pendingStartSessions.remove(sessionId);

        CompletableFuture.supplyAsync(() -> claim(sessionId), databaseExecutor)
                .whenComplete((claimed, error) -> runOnMain(() -> {
                    if (error != null || claimed == null) {
                        startingSessions.remove(sessionId);
                        cancelSession(sessionId, "no se pudo reclamar la sesión");
                        return;
                    }
                    startClaimedSession(claimed);
                }));
    }

    private DuelTransferSession claim(UUID sessionId) {
        return plugin.getDatabase().fromTransaction(session -> {
            DuelTransferSession entity = session.find(DuelTransferSession.class, sessionId.toString(),
                    LockModeType.PESSIMISTIC_WRITE);
            if (entity == null || !DuelTransferSession.WAITING.equals(entity.getState())
                    || sessionExpired(entity)) return null;
            if (!parseSet(entity.getArrived()).containsAll(parseList(entity.getParticipants()))) return null;
            if (!entity.transitionTo(DuelTransferSession.ACTIVE, DuelTransferSession.WAITING)) return null;
            entity.setClaimedBy(serverId);
            return entity;
        });
    }

    private void startClaimedSession(DuelTransferSession session) {
        UUID sessionId = UUID.fromString(session.getId());
        try {
            DuelMode mode = DuelMode.valueOf(session.getMode());
            KitType kitType = KitType.valueOf(session.getKitType());
            Kit kit = session.getKitId() == null ? null : plugin.getKitManager().get(session.getKitId());
            if (kitType == KitType.PREDEFINED && kit == null) {
                throw new IllegalStateException("El kit '" + session.getKitId() + "' no existe en el servidor de duelos");
            }
            Map<UUID, TransferLoadoutCodec.Loadout> loadouts = TransferLoadoutCodec.decode(session.getLoadouts());
            for (UUID uuid : parseList(session.getParticipants())) {
                Player player = Bukkit.getPlayer(uuid);
                TransferLoadoutCodec.Loadout loadout = loadouts.get(uuid);
                if (player == null || !player.isOnline() || loadout == null) {
                    throw new IllegalStateException("Falta el jugador/loadout " + uuid + " al iniciar");
                }
                loadout.apply(player);
            }
            List<UUID> participants = parseList(session.getParticipants());
            startingSessionContext.set(new StartingTransfer(sessionId, participants));
            Duel duel;
            try {
                if (mode == DuelMode.PRACTICE) {
                    if (participants.size() != 1) {
                        throw new IllegalStateException("La sesión de práctica debe contener exactamente un jugador");
                    }
                    PracticeDifficulty difficulty = PracticeDifficulty.parse(session.getPracticeDifficulty());
                    Player practicePlayer = Bukkit.getPlayer(participants.get(0));
                    if (practicePlayer == null || !practicePlayer.isOnline()) {
                        throw new IllegalStateException("El jugador de práctica ya no está conectado");
                    }
                    duel = plugin.getDuelManager().startPracticeTransferred(
                            practicePlayer, difficulty, kitType, kit, null);
                } else {
                    duel = plugin.getDuelManager().startTransferred(mode, parseList(session.getTeamA()),
                            parseList(session.getTeamB()), kitType, kit, null);
                }
            } finally {
                startingSessionContext.remove();
            }
            if (duel == null) throw new IllegalStateException("No hay arena libre o la configuración no es válida");
            for (UUID uuid : duel.allParticipants()) inboundByPlayer.remove(uuid, sessionId);
            pendingStartSessions.remove(sessionId);
            cancelArrivalGuard(sessionId);
            startingSessions.remove(sessionId);
        } catch (Exception ex) {
            plugin.getLogger().warning("No se pudo iniciar la sesión transferida " + sessionId + ": " + ex.getMessage());
            sessionByDuel.entrySet().removeIf(entry -> sessionId.equals(entry.getValue()));
            transferredPlayersByDuel.keySet().removeIf(duelId -> !sessionByDuel.containsKey(duelId));
            pendingStartSessions.remove(sessionId);
            startingSessions.remove(sessionId);
            cancelSession(sessionId, ex.getMessage());
        }
    }

    private void cancelSession(UUID sessionId, String reason) {
        cancelArrivalGuard(sessionId);
        pendingStartSessions.remove(sessionId);
        startingSessions.remove(sessionId);
        transitionState(sessionId, DuelTransferSession.CANCELLED,
                DuelTransferSession.WAITING, DuelTransferSession.ACTIVE);
        List<UUID> affected = inboundByPlayer.entrySet().stream()
                .filter(entry -> sessionId.equals(entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();
        for (UUID uuid : affected) {
            inboundByPlayer.remove(uuid, sessionId);
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) scheduleReturn(player, reason);
        }
    }

    private void scheduleReturn(Player player, String reason) {
        Messages.sendRaw(player, "<yellow>Duelo cancelado: " + safeReason(reason) + ".");
        Bukkit.getScheduler().runTask(plugin,
                () -> transferWithRetry(player, target("return-target"), 1));
    }

    private void scheduleArrivalGuard(DuelTransferSession session) {
        if (session == null) return;
        UUID sessionId = UUID.fromString(session.getId());
        arrivalGuardTasks.computeIfAbsent(sessionId, ignored -> {
            long seconds = Math.max(5L, Math.min(60L,
                    plugin.getConfig().getLong("transfer.stranded-player-timeout-seconds", 15L)));
            return Bukkit.getScheduler().runTaskLater(plugin, () -> {
                arrivalGuardTasks.remove(sessionId);
                if (sessionByDuel.containsValue(sessionId)) return;
                List<UUID> participants = parseList(session.getParticipants());
                boolean allArrivedHere = !participants.isEmpty() && participants.stream()
                        .allMatch(uuid -> sessionId.equals(inboundByPlayer.get(uuid)));
                if (!allArrivedHere) {
                    cancelSession(sessionId, "otro jugador no pudo conectarse al servidor de duelos");
                }
            }, seconds * 20L);
        });
    }

    private void cancelArrivalGuard(UUID sessionId) {
        BukkitTask task = arrivalGuardTasks.remove(sessionId);
        if (task != null) task.cancel();
    }

    private void sendGroupToDuels(UUID sessionId, List<UUID> participants) {
        if (!allStillReservedAndOnline(sessionId, participants)) {
            transitionState(sessionId, DuelTransferSession.CANCELLED, DuelTransferSession.WAITING);
            releaseOutbound(sessionId, participants);
            notifyPlayers(participants, "<yellow>La transferencia se canceló antes de mover a los jugadores.");
            return;
        }
        Target target = target("duels-target");
        boolean failed = false;
        for (UUID uuid : participants) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                failed = true;
                plugin.getLogger().warning("El jugador " + uuid + " se desconectó durante el envío a duelos.");
                continue;
            }
            try {
                player.storeCookie(sessionCookieKey, TransferCookieCodec.encode(sessionId));
                send(player, target);
                plugin.getLogger().info("Paquete Transfer enviado a " + player.getName() + " -> "
                        + targetAddress(target) + " (sesión " + sessionId + ")");
            } catch (RuntimeException ex) {
                failed = true;
                plugin.getLogger().warning("Fallo enviando a " + player.getName() + " a duelos: " + ex.getMessage());
                Messages.sendRaw(player, "<red>No se pudo transferir. La partida será cancelada.");
            }
        }
        if (failed) {
            transitionState(sessionId, DuelTransferSession.CANCELLED, DuelTransferSession.WAITING);
        }
    }

    private String encodeEffectiveLoadouts(List<UUID> participants, KitType kitType, Kit kit)
            throws IOException {
        if (kitType != KitType.PREDEFINED || kit == null) {
            return TransferLoadoutCodec.encode(participants);
        }
        Map<UUID, TransferLoadoutCodec.Loadout> loadouts = new java.util.LinkedHashMap<>();
        for (UUID uuid : participants) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                throw new IOException("El jugador " + uuid + " dejó de estar conectado");
            }
            var effective = plugin.getKitManager().loadoutFor(player, kit);
            loadouts.put(uuid, TransferLoadoutCodec.Loadout.of(
                    effective.contents(), effective.armor(), effective.offhand()));
        }
        return TransferLoadoutCodec.encode(loadouts);
    }

    private void transferWithRetry(Player player, Target target, int attempt) {
        if (player == null || !player.isOnline()) return;
        try {
            clearSessionCookie(player);
            send(player, target);
            returningPlayers.remove(player.getUniqueId());
        } catch (RuntimeException ex) {
            int max = Math.max(1, plugin.getConfig().getInt("transfer.retry-attempts", 3));
            if (attempt >= max) {
                returningPlayers.remove(player.getUniqueId());
                plugin.getLogger().severe("Transferencia agotada para " + player.getName() + ": " + ex.getMessage());
                Messages.sendRaw(player, "<red>No se pudo conectar al servidor de retorno. Prueba manualmente: <white>"
                        + returnAddress() + "<red>.");
                return;
            }
            long delay = Math.max(10L, plugin.getConfig().getLong("transfer.retry-delay-ticks", 20L));
            Bukkit.getScheduler().runTaskLater(plugin,
                    () -> transferWithRetry(player, target, attempt + 1), delay);
        }
    }

    private void send(Player player, Target target) {
        if (player == null || !player.isOnline()) throw new IllegalStateException("Jugador desconectado");
        if (method == Method.PROXY_CONNECT) {
            if (target.serverName() == null || target.serverName().isBlank()) {
                throw new IllegalStateException("Falta server-name para PROXY_CONNECT");
            }
            try {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (DataOutputStream out = new DataOutputStream(bytes)) {
                    out.writeUTF("Connect");
                    out.writeUTF(target.serverName());
                }
                player.sendPluginMessage(plugin, "BungeeCord", bytes.toByteArray());
            } catch (IOException impossible) {
                throw new IllegalStateException("No se pudo crear el mensaje del proxy", impossible);
            }
        } else {
            if (target.host() == null || target.host().isBlank() || target.port() < 1 || target.port() > 65535) {
                throw new IllegalStateException("Host/puerto de transferencia inválido");
            }
            player.transfer(target.host(), target.port());
        }
    }

    private void clearSessionCookie(Player player) {
        try {
            player.storeCookie(sessionCookieKey, new byte[0]);
        } catch (IllegalStateException ex) {
            // Limpiar una cookie antigua es best-effort y nunca debe impedir el retorno.
            plugin.getLogger().fine("No se pudo limpiar la cookie de " + player.getName() + ": " + ex.getMessage());
        }
    }

    private void maintenance() {
        if (!operational) return;
        publishNodeHeartbeat();
        refreshTargetReadiness();
        long now = System.currentTimeMillis();
        Set<UUID> expiredSessions = new HashSet<>();
        for (Map.Entry<UUID, UUID> entry : outboundByPlayer.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            boolean expired = outboundExpiresAt.getOrDefault(entry.getKey(), 0L) <= now;
            if (player == null || !player.isOnline() || expired) {
                if (expired) expiredSessions.add(entry.getValue());
                outboundByPlayer.remove(entry.getKey(), entry.getValue());
                outboundExpiresAt.remove(entry.getKey());
                if (expired && player != null && player.isOnline()) {
                    Messages.sendRaw(player, "<yellow>La conexión al servidor de duelos agotó el tiempo. Inténtalo de nuevo.");
                }
            }
        }
        for (UUID sessionId : expiredSessions) {
            transitionState(sessionId, DuelTransferSession.CANCELLED, DuelTransferSession.WAITING);
        }
        Set<UUID> pendingInboundSessions = role == Role.DUELS
                ? new HashSet<>(inboundByPlayer.values()) : Set.of();
        if (role == Role.DUELS && !pendingInboundSessions.isEmpty()) {
            CompletableFuture.supplyAsync(() -> findSessions(pendingInboundSessions), databaseExecutor)
                    .thenAccept(sessions -> runOnMain(() -> {
                        Set<UUID> found = new HashSet<>();
                        for (DuelTransferSession session : sessions) {
                            UUID sessionId = UUID.fromString(session.getId());
                            found.add(sessionId);
                            if ((!DuelTransferSession.WAITING.equals(session.getState())
                                    || sessionExpired(session))
                                    && inboundByPlayer.containsValue(sessionId)
                                    && !sessionByDuel.containsValue(sessionId)) {
                                cancelSession(sessionId, "la sesión fue cancelada en el lobby");
                            }
                        }
                        for (UUID missing : pendingInboundSessions) {
                            if (!found.contains(missing) && inboundByPlayer.containsValue(missing)
                                    && !sessionByDuel.containsValue(missing)) {
                                cancelSession(missing, "la sesión ya no existe");
                            }
                        }
                    }));
        }
        CompletableFuture.supplyAsync(this::findExpiredWaiting, databaseExecutor)
                .thenAccept(expired -> runOnMain(() -> {
                    for (DuelTransferSession session : expired) {
                        UUID sessionId = UUID.fromString(session.getId());
                        if (role == Role.DUELS && inboundByPlayer.containsValue(sessionId)) {
                            cancelSession(sessionId, "tiempo de llegada agotado");
                        } else {
                            transitionState(sessionId, DuelTransferSession.CANCELLED,
                                    DuelTransferSession.WAITING);
                        }
                    }
                }));
        if (now - lastRetentionCleanup >= TimeUnit.HOURS.toMillis(1)) {
            lastRetentionCleanup = now;
            CompletableFuture.runAsync(this::deleteOldTerminalSessions, databaseExecutor)
                    .exceptionally(error -> {
                        plugin.getLogger().warning("No se pudieron limpiar sesiones antiguas: " + rootMessage(error));
                        return null;
                    });
        }
    }

    private List<DuelTransferSession> findExpiredWaiting() {
        return plugin.getDatabase().fromTransaction(session -> session.createQuery(
                        "from DuelTransferSession where state = 'WAITING' and expiresAt < :now",
                        DuelTransferSession.class)
                .setParameter("now", Instant.now().minusSeconds(clockSkewToleranceSeconds))
                .setMaxResults(100)
                .list());
    }

    private void deleteOldTerminalSessions() {
        int retentionHours = Math.max(1, plugin.getConfig().getInt("transfer.session-retention-hours", 24));
        Instant cutoff = Instant.now().minus(retentionHours, ChronoUnit.HOURS);
        plugin.getDatabase().inTransaction(session -> session.createMutationQuery("""
                        delete from DuelTransferSession
                        where state in ('COMPLETED', 'CANCELLED') and updatedAt < :cutoff
                        """)
                .setParameter("cutoff", cutoff)
                .executeUpdate());
    }

    private void ensureTargetReady(DuelMode mode, Kit kit) {
        DuelTransferNode node = plugin.getDatabase().fromTransaction(session ->
                session.find(DuelTransferNode.class, serverId));
        String issue = targetIssue(node, mode, kit);
        if (issue != null) throw new IllegalStateException(issue);
        targetNode = node;
        targetNodeError = null;
    }

    private String targetIssue(DuelTransferNode node, DuelMode mode, Kit kit) {
        if (!operational || role != Role.LOBBY) return null;
        if (node == null) return targetNodeError == null
                ? "no existe heartbeat del nodo '" + serverId + "'"
                : targetNodeError;
        if (!node.isReadyAt(Instant.now(), Duration.ofSeconds(heartbeatTimeoutSeconds),
                Duration.ofSeconds(clockSkewToleranceSeconds))) {
            return "el nodo '" + serverId + "' no publica un heartbeat READY reciente con role=DUELS";
        }
        String localVersion = plugin.getDescription().getVersion();
        if (!localVersion.equals(node.getPluginVersion())) {
            return "versiones distintas del plugin (lobby=" + localVersion
                    + ", duels=" + node.getPluginVersion() + ")";
        }
        if (node.getArenaCount() < 1) {
            return "el nodo duels no tiene arenas completas; comprueba también el mundo";
        }
        if (method == Method.TRANSFER_PACKET
                && !TransferServerProperties.Acceptance.ENABLED.name()
                .equals(node.getTransferAcceptance())) {
            return "el nodo duels no tiene accepts-transfers=true en server.properties (estado="
                    + node.getTransferAcceptance() + ")";
        }
        if (mode == DuelMode.PRACTICE && !node.isPracticeEnabled()) {
            return "Práctica está desactivada en el nodo duels";
        }
        if (kit != null && !node.hasKit(kit.id())) {
            return "el kit '" + kit.id() + "' no existe en el nodo duels";
        }
        return null;
    }

    private void refreshTargetReadiness() {
        if (!operational || role != Role.LOBBY || databaseExecutor.isShutdown()) return;
        CompletableFuture.supplyAsync(() -> plugin.getDatabase().fromTransaction(session ->
                        session.find(DuelTransferNode.class, serverId)), databaseExecutor)
                .whenComplete((node, error) -> {
                    if (error != null) {
                        targetNode = null;
                        targetNodeError = "no se pudo consultar el heartbeat: " + rootMessage(error);
                    } else {
                        targetNode = node;
                        targetNodeError = node == null
                                ? "no existe heartbeat del nodo '" + serverId + "'"
                                : null;
                    }
                });
    }

    private void publishNodeHeartbeat() {
        if (!operational || role != Role.DUELS || stopping || databaseExecutor.isShutdown()) return;
        int arenas = (int) plugin.getArenaManager().all().stream().filter(a -> a.isComplete()).count();
        int freeArenas = (int) plugin.getArenaManager().all().stream()
                .filter(a -> a.isComplete() && !a.isInUse()).count();
        String kits = plugin.getKitManager().all().stream()
                .map(Kit::id)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .reduce((left, right) -> left + "," + right)
                .orElse("");
        String version = plugin.getDescription().getVersion();
        boolean practiceEnabled = plugin.getConfig().getBoolean("practice.enabled", true);
        CompletableFuture.runAsync(() -> plugin.getDatabase().inTransaction(session -> {
            DuelTransferNode node = session.find(DuelTransferNode.class, serverId,
                    LockModeType.PESSIMISTIC_WRITE);
            Instant now = Instant.now();
            if (node == null) {
                session.persist(new DuelTransferNode(serverId, version, arenas, freeArenas,
                        practiceEnabled, localTransferAcceptance.name(), kits, now));
            } else {
                node.updateReady(version, arenas, freeArenas, practiceEnabled,
                        localTransferAcceptance.name(), kits, now);
            }
        }), databaseExecutor).exceptionally(error -> {
            plugin.getLogger().warning("No se pudo publicar heartbeat del nodo " + serverId
                    + ": " + rootMessage(error));
            return null;
        });
    }

    private boolean sessionExpired(DuelTransferSession session) {
        return session == null || session.getExpiresAt() == null
                || session.getExpiresAt().isBefore(
                Instant.now().minusSeconds(clockSkewToleranceSeconds));
    }

    private void publishNodeOffline() {
        if (!operational || role != Role.DUELS || databaseExecutor.isShutdown()) return;
        try {
            CompletableFuture.runAsync(() -> plugin.getDatabase().inTransaction(session -> {
                DuelTransferNode node = session.find(DuelTransferNode.class, serverId,
                        LockModeType.PESSIMISTIC_WRITE);
                if (node != null) node.markOffline(Instant.now());
            }), databaseExecutor).get(3, TimeUnit.SECONDS);
        } catch (Exception error) {
            plugin.getLogger().warning("No se pudo marcar offline el nodo " + serverId
                    + ": " + rootMessage(error));
        }
    }

    private List<DuelTransferSession> findSessions(Set<UUID> sessionIds) {
        if (sessionIds.isEmpty()) return List.of();
        List<String> ids = sessionIds.stream().map(UUID::toString).toList();
        return plugin.getDatabase().fromTransaction(session -> session.createQuery(
                        "from DuelTransferSession where id in :ids", DuelTransferSession.class)
                .setParameter("ids", ids)
                .list());
    }

    private DuelTransferSession find(UUID sessionId) {
        return plugin.getDatabase().fromTransaction(session ->
                session.find(DuelTransferSession.class, sessionId.toString()));
    }

    private void transitionState(UUID sessionId, String state, String... allowedSources) {
        CompletableFuture.runAsync(() -> plugin.getDatabase().inTransaction(session -> {
            DuelTransferSession entity = session.find(DuelTransferSession.class, sessionId.toString(),
                    LockModeType.PESSIMISTIC_WRITE);
            if (entity == null) return;
            entity.transitionTo(state, allowedSources);
        }), databaseExecutor).exceptionally(error -> {
            plugin.getLogger().warning("No se pudo marcar sesión " + sessionId + " como " + state
                    + ": " + rootMessage(error));
            return null;
        });
    }

    private boolean validRequest(DuelMode mode, List<UUID> teamA, List<UUID> teamB,
                                 List<UUID> participants, KitType kitType, Kit kit,
                                 PracticeDifficulty practiceDifficulty) {
        if (mode == null || kitType == null) {
            notifyPlayers(participants, "<red>No se pudo preparar el duelo: modo o tipo de kit inválido.");
            return false;
        }
        if (mode == DuelMode.PRACTICE) {
            if (practiceDifficulty == null || participants.size() != 1 || teamA.size() != 1 || !teamB.isEmpty()) {
                notifyPlayers(participants, "<red>No se pudo preparar la práctica: sesión inválida.");
                return false;
            }
        } else if (participants.size() < 2 || participants.size() > 32) {
            notifyPlayers(participants, "<red>La cantidad de jugadores del duelo no es válida.");
            return false;
        }
        if (!mode.isPractice() && !mode.isFreeForAll() && (teamA.isEmpty() || teamB.isEmpty())) return false;
        if (!mode.isPractice() && !mode.isFreeForAll() && mode.teamSize() > 0
                && (teamA.size() != mode.teamSize() || teamB.size() != mode.teamSize())) return false;
        if (kitType == KitType.PREDEFINED && kit == null) {
            notifyPlayers(participants, "<red>El kit seleccionado no existe en este servidor.");
            return false;
        }
        Set<UUID> unique = new HashSet<>(participants);
        if (unique.size() != participants.size() || unique.contains(null)) return false;
        for (UUID uuid : participants) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline() || plugin.getDuelManager().getDuel(uuid) != null) {
                notifyPlayers(participants, "<red>Todos los jugadores deben seguir conectados y libres.");
                return false;
            }
        }
        return true;
    }

    private boolean allStillReservedAndOnline(UUID sessionId, List<UUID> participants) {
        return participants.stream().allMatch(uuid -> {
            Player player = Bukkit.getPlayer(uuid);
            return sessionId.equals(outboundByPlayer.get(uuid)) && player != null && player.isOnline();
        });
    }

    private void releaseOutbound(UUID sessionId, List<UUID> players) {
        for (UUID uuid : players) {
            if (outboundByPlayer.remove(uuid, sessionId)) outboundExpiresAt.remove(uuid);
        }
    }

    private void notifyPlayers(List<UUID> players, String message) {
        for (UUID uuid : players) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) Messages.sendRaw(player, message);
        }
    }

    private void runOnMain(Runnable action) {
        if (!plugin.isEnabled() || stopping) return;
        if (Bukkit.isPrimaryThread()) action.run();
        else Bukkit.getScheduler().runTask(plugin, action);
    }

    private Target target(String path) {
        return new Target(
                plugin.getConfig().getString("transfer." + path + ".host", ""),
                plugin.getConfig().getInt("transfer." + path + ".port", 25565),
                plugin.getConfig().getString("transfer." + path + ".server-name", ""));
    }

    private String returnAddress() {
        Target target = target("return-target");
        if (method == Method.PROXY_CONNECT) return "/server " + target.serverName();
        return target.port() == 25565 ? target.host() : target.host() + ":" + target.port();
    }

    private String targetAddress(Target target) {
        if (method == Method.PROXY_CONNECT) return target.serverName();
        return target.port() == 25565 ? target.host() : target.host() + ":" + target.port();
    }

    private boolean validTarget(Target target) {
        if (method == Method.PROXY_CONNECT) {
            return target.serverName() != null && !target.serverName().isBlank();
        }
        return target.host() != null && !target.host().isBlank()
                && target.port() > 0 && target.port() <= 65535;
    }

    private static String join(Iterable<UUID> values) {
        List<String> parts = new ArrayList<>();
        for (UUID value : values) parts.add(value.toString());
        return String.join(",", parts);
    }

    private static List<UUID> parseList(String joined) {
        if (joined == null || joined.isBlank()) return List.of();
        return Arrays.stream(joined.split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).map(UUID::fromString).toList();
    }

    private static Set<UUID> parseSet(String joined) { return new HashSet<>(parseList(joined)); }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, E fallback) {
        if (raw == null) return fallback;
        try { return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ignored) { return fallback; }
    }

    private static <E extends Enum<E>> boolean enumValueExists(Class<E> type, String raw) {
        if (raw == null) return false;
        try {
            Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
            return true;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static String safeServerId(String raw) {
        String clean = raw == null ? "duels-1" : raw.trim().replaceAll("[^A-Za-z0-9_.-]", "_");
        if (clean.isBlank()) clean = "duels-1";
        return clean.length() > 64 ? clean.substring(0, 64) : clean;
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static String safeReason(String reason) {
        String clean = reason == null ? "sesión no disponible" : reason.replace('<', ' ').replace('>', ' ').trim();
        return clean.length() > 160 ? clean.substring(0, 160) : clean;
    }

    private record Target(String host, int port, String serverName) {}
    private record StartingTransfer(UUID sessionId, List<UUID> players) {
        private StartingTransfer {
            players = players == null ? List.of() : List.copyOf(players);
        }
    }
}
