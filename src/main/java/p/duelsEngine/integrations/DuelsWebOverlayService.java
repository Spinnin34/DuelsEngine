package p.duelsEngine.integrations;

import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitTask;
import p.duelsEngine.DuelsEngine;
import p.duelsEngine.api.events.DuelEndEvent;
import p.duelsEngine.api.events.DuelStartEvent;
import p.duelsEngine.database.entity.PlayerProfile;
import p.duelsEngine.duel.Duel;
import p.duelsEngine.duel.DuelMode;
import p.duelsEngine.duel.DuelState;
import p.duelsEngine.matchmaking.MatchmakingManager.QueueEntry;
import p.duelsEngine.util.Messages;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Bridges DuelsEngine live state to the Karmancos Fabric web HUD.
 * Components are created hidden after the client handshake, keeping Chromium,
 * CSS and the local player's head warm before a match starts.
 */
public final class DuelsWebOverlayService implements Listener, PluginMessageListener {
    public static final String CHANNEL = "realtime_assets:control";
    private static final String ROSTER_ID = "duels-live-roster";
    private static final String INTRO_ID = "duels-player-intro";
    private static final String RESULT_ID = "duels-match-result";
    private static final String QUEUE_ID = "duels-matchmaking-search";
    private static final String INVITE_ID = "duels-queue-invite";
    private static final String QUICK_ACTIONS_ID = "server-quick-actions";
    private static final Pattern HELLO_ACTION = Pattern.compile("\\\"action\\\"\\s*:\\s*\\\"hello\\\"");
    private static final Pattern EVENT_ACTION = Pattern.compile("\\\"action\\\"\\s*:\\s*\\\"webOverlayEvent\\\"");
    private static final Pattern EVENT_ID = Pattern.compile("\\\"id\\\"\\s*:\\s*\\\"([^\\\"]{1,64})\\\"");
    private static final Pattern EVENT_NAME = Pattern.compile("\\\"name\\\"\\s*:\\s*\\\"([^\\\"]{1,64})\\\"");
    private static final Pattern EVENT_TOKEN = Pattern.compile("\\\"token\\\"\\s*:\\s*\\\"?([0-9]{1,20})\\\"?");

    private final DuelsEngine plugin;
    private final Set<UUID> moddedPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> preloadedPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> shownPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> activeFightOverlayDuels = ConcurrentHashMap.newKeySet();
    private final Set<UUID> queueShownPlayers = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, Long> resultTokens = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, SearchInvite> notificationInvites = new ConcurrentHashMap<>();
    private final AtomicLong inviteSequence = new AtomicLong(System.currentTimeMillis());
    private long nextQueueRefreshMillis;
    private BukkitTask updateTask;

    public DuelsWebOverlayService(DuelsEngine plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!enabled()) return;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        int updateTicks = Math.max(2, plugin.getConfig().getInt(
                "integrations.duels-web-overlays.update-ticks", 4));
        updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshActiveDuels,
                updateTicks, updateTicks);
        plugin.getLogger().info("Duels web overlays ready on " + CHANNEL + ".");
    }

    public void stop() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
        HandlerList.unregisterAll(this);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL, this);
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
        moddedPlayers.clear();
        preloadedPlayers.clear();
        shownPlayers.clear();
        activeFightOverlayDuels.clear();
        queueShownPlayers.clear();
        resultTokens.clear();
        notificationInvites.clear();
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel) || !enabled()) return;
        String payload = decodePayload(message);
        if (EVENT_ACTION.matcher(payload).find()) {
            String id = extract(EVENT_ID, payload);
            String name = extract(EVENT_NAME, payload);
            long token = extractLong(EVENT_TOKEN, payload);
            Bukkit.getScheduler().runTask(plugin, () -> handleWebEvent(player, id, name, token));
            return;
        }
        if (!HELLO_ACTION.matcher(payload).find()) return;
        moddedPlayers.add(player.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            preload(player);
            Duel duel = plugin.getDuelManager().getDuel(player.getUniqueId());
            if (isSupported(duel)) {
                setQuickActionsVisible(player, false);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Duel current = plugin.getDuelManager().getDuel(player.getUniqueId());
                    if (player.isOnline() && isSupported(current)) setQuickActionsVisible(player, false);
                }, 6L);
                if (duel.state() == DuelState.FIGHTING
                        && activeFightOverlayDuels.contains(duel.id())) show(player, duel);
            } else {
                refreshQueueOverlay(player, System.currentTimeMillis());
            }
        }, 8L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDuelStart(DuelStartEvent event) {
        Duel duel = event.getDuel();
        if (!isSupported(duel)) return;
        activeFightOverlayDuels.remove(duel.id());
        for (UUID participant : duel.allParticipants()) {
            Player viewer = Bukkit.getPlayer(participant);
            shownPlayers.remove(participant);
            if (viewer == null || !moddedPlayers.contains(participant)) continue;
            preload(viewer);
            sendState(viewer, ROSTER_ID, object(field("active", false)));
            sendState(viewer, INTRO_ID, object(field("active", false)));
            sendState(viewer, RESULT_ID, object(field("active", false)));
            sendState(viewer, QUEUE_ID, object(field("active", false)));
            sendState(viewer, INVITE_ID, object(field("active", false)));
            setQuickActionsVisible(viewer, false);
        }
    }

    public void onFightStarted(Duel duel) {
        if (!isSupported(duel)) return;
        int delayTicks = Math.max(0, plugin.getConfig().getInt(
                "integrations.duels-web-overlays.game-overlay-delay-ticks", 20));
        Bukkit.getScheduler().runTaskLater(plugin, () -> activateFightOverlay(duel), delayTicks);
    }

    private void activateFightOverlay(Duel duel) {
        if (!isSupported(duel) || duel.state() != DuelState.FIGHTING) return;
        activeFightOverlayDuels.add(duel.id());
        for (UUID participant : duel.allParticipants()) {
            Player viewer = Bukkit.getPlayer(participant);
            if (viewer == null || !moddedPlayers.contains(participant)) continue;
            show(viewer, duel);
            if (usesCustomSounds(viewer)) {
                sendSound(viewer, "default:duels_game_overlay", soundVolume("game-overlay-volume", 0.86));
            }
        }
        int visibleTicks = Math.max(40, plugin.getConfig().getInt(
                "integrations.duels-web-overlays.intro-visible-ticks", 220));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!activeFightOverlayDuels.contains(duel.id())) return;
            for (UUID participant : duel.allParticipants()) {
                Player viewer = Bukkit.getPlayer(participant);
                if (viewer != null && shownPlayers.contains(participant)) {
                    sendState(viewer, INTRO_ID, object(field("active", false)));
                }
            }
        }, visibleTicks);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDuelEnd(DuelEndEvent event) {
        showResult(event);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        moddedPlayers.remove(id);
        preloadedPlayers.remove(id);
        shownPlayers.remove(id);
        queueShownPlayers.remove(id);
        resultTokens.remove(id);
        notificationInvites.remove(id);
    }

    private void preload(Player player) {
        if (!preloadedPlayers.add(player.getUniqueId())) return;
        String avatar = avatar(player.getName());
        String warmEntry = object(
                field("id", player.getUniqueId().toString()),
                field("name", player.getName()),
                field("role", "PRECARGADO"),
                field("side", "ally"),
                field("avatar", avatar),
                field("health", 100),
                field("damage", 0.0),
                field("damageProgress", 0),
                field("alive", true)
        );
        String rosterState = object(
                field("active", false),
                field("title", "ENFRENTAMIENTO"),
                field("mode", "PREPARADO"),
                rawField("entries", array(List.of(warmEntry)))
        );
        sendCreate(player, ROSTER_ID, "duels-roster-v2", "CENTER_LEFT",
                22, 0, 342, 420, 220, rosterState);
        sendCreate(player, INTRO_ID, "duels-intro-v2", "TOP_CENTER",
                0, 28, 760, 170, 230, introState(player, null, false));
        sendCreate(player, RESULT_ID, "duels-result", "CENTER",
                0, 0, 640, 320, 250, resultState(player, null, "win", false));
        sendCreate(player, QUEUE_ID, "duels-queue-search", "TOP_CENTER",
                0, 34, 540, 150, 240, queueState(null, System.currentTimeMillis(), false), true);
        sendCreate(player, INVITE_ID, "duels-queue-invite", "BOTTOM_RIGHT",
                22, 22, 380, 108, 245, inviteState(player, null, 0L, false), true);
    }

    private void show(Player viewer, Duel duel) {
        preload(viewer);
        shownPlayers.add(viewer.getUniqueId());
        queueShownPlayers.remove(viewer.getUniqueId());
        resultTokens.remove(viewer.getUniqueId());
        sendState(viewer, QUEUE_ID, object(field("active", false)));
        sendState(viewer, INVITE_ID, object(field("active", false)));
        sendState(viewer, RESULT_ID, object(field("active", false)));
        setQuickActionsVisible(viewer, false);
        sendState(viewer, ROSTER_ID, rosterState(viewer, duel, true));
        sendState(viewer, INTRO_ID, introState(viewer, duel, true));
    }

    private void showResult(DuelEndEvent event) {
        Duel duel = event.getDuel();
        if (duel == null) return;
        activeFightOverlayDuels.remove(duel.id());
        for (UUID participant : duel.allParticipants()) {
            Player player = Bukkit.getPlayer(participant);
            shownPlayers.remove(participant);
            if (player == null || !moddedPlayers.contains(participant)) continue;
            player.clearTitle();
            sendState(player, ROSTER_ID, object(field("active", false)));
            sendState(player, INTRO_ID, object(field("active", false)));
            String outcome = event.isDraw() ? "draw"
                    : event.getWinners() != null && event.getWinners().contains(participant) ? "win" : "loss";
            long token = System.nanoTime();
            resultTokens.put(participant, token);
            if (usesCustomSounds(player)) {
                sendSound(player, "default:duels_result", soundVolume("result-volume", 0.90));
            }
            sendState(player, RESULT_ID, resultState(player, duel, outcome, event.getEloDelta(participant), true));
            int visibleTicks = Math.max(60, plugin.getConfig().getInt(
                    "integrations.duels-web-overlays.result-visible-ticks", 180));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!Long.valueOf(token).equals(resultTokens.get(participant))) return;
                resultTokens.remove(participant);
                Player current = Bukkit.getPlayer(participant);
                if (current != null && moddedPlayers.contains(participant)) {
                    sendState(current, RESULT_ID, object(field("active", false)));
                    setQuickActionsVisible(current, true);
                }
            }, visibleTicks);
        }
    }

    private void refreshActiveDuels() {
        Set<UUID> activeNow = new HashSet<>();
        for (Duel duel : plugin.getDuelManager().activeDuels()) {
            if (!isSupported(duel)) continue;
            if (duel.state() != DuelState.FIGHTING || !activeFightOverlayDuels.contains(duel.id())) continue;
            for (UUID participant : duel.allParticipants()) {
                if (!moddedPlayers.contains(participant)) continue;
                Player viewer = Bukkit.getPlayer(participant);
                if (viewer == null) continue;
                activeNow.add(participant);
                if (!shownPlayers.contains(participant)) show(viewer, duel);
                else sendState(viewer, ROSTER_ID, rosterState(viewer, duel, true));
            }
        }
        for (UUID stale : new HashSet<>(shownPlayers)) {
            if (activeNow.contains(stale)) continue;
            shownPlayers.remove(stale);
            Player player = Bukkit.getPlayer(stale);
            if (player != null) {
                sendState(player, ROSTER_ID, object(field("active", false)));
                sendState(player, INTRO_ID, object(field("active", false)));
                setQuickActionsVisible(player, true);
            }
        }
        long now = System.currentTimeMillis();
        if (now >= nextQueueRefreshMillis) {
            nextQueueRefreshMillis = now + 1000L;
            for (UUID id : new HashSet<>(moddedPlayers)) {
                Player player = Bukkit.getPlayer(id);
                if (player != null) refreshQueueOverlay(player, now);
            }
        }
    }

    private void refreshQueueOverlay(Player player, long now) {
        QueueEntry entry = plugin.getMatchmakingManager().entry(player.getUniqueId());
        if (entry != null && !plugin.getDuelManager().isInDuel(player.getUniqueId())) {
            queueShownPlayers.add(player.getUniqueId());
            sendState(player, QUEUE_ID, queueState(entry, now, true));
        } else if (queueShownPlayers.remove(player.getUniqueId())) {
            sendState(player, QUEUE_ID, object(field("active", false)));
        }
    }

    public void onQueueChanged(Player player) {
        if (player == null || !moddedPlayers.contains(player.getUniqueId())) return;
        refreshQueueOverlay(player, System.currentTimeMillis());
    }

    public boolean usesCustomSounds(Player player) {
        return player != null && moddedPlayers.contains(player.getUniqueId())
                && plugin.getConfig().getBoolean("integrations.duels-web-overlays.custom-sounds.enabled", true);
    }

    public boolean usesWebOverlay(Player player) {
        return player != null && moddedPlayers.contains(player.getUniqueId()) && enabled();
    }

    public boolean playCountdownSound(Player player, int remaining) {
        if (!usesCustomSounds(player)) return false;
        if (remaining >= 1 && remaining <= 5) {
            sendSound(player, "default:duels_countdown", soundVolume("countdown-volume", 0.82));
        }
        return true;
    }

    public void onPlayerEliminated(Duel duel, UUID eliminated) {
        if (duel == null || eliminated == null || duel.mode() != DuelMode.TWO_V_TWO) return;
        List<UUID> team = duel.teamOf(eliminated);
        if (team == null) return;
        for (UUID teammateId : team) {
            if (teammateId.equals(eliminated)) continue;
            Player teammate = Bukkit.getPlayer(teammateId);
            if (usesCustomSounds(teammate)) {
                sendSound(teammate, "default:duels_teammate_death", soundVolume("teammate-death-volume", 0.88));
            }
        }
    }

    private String queueState(QueueEntry entry, long now, boolean active) {
        String cancelHit = array(List.of(object(
                field("action", "queue_cancel"), field("x", 398), field("y", 60),
                field("width", 122), field("height", 58))));
        String commandActions = object(field("queue_cancel", "/duel leave"));
        if (entry == null) {
            return object(field("active", active), field("mode", "1 VS 1"), field("range", 100),
                    field("progress", "1 / 2"), field("time", "00:00"),
                    field("allowCommands", true), rawField("commandActions", commandActions),
                    rawField("clickActions", cancelHit), rawField("lastAction", "null"));
        }
        int waited = (int) Math.max(0L, (now - entry.joinedAt) / 1000L);
        int initialRange = plugin.getConfig().getInt("matchmaking.initial-range", 100);
        int step = plugin.getConfig().getInt("matchmaking.range-step", 50);
        int stepSeconds = Math.max(1, plugin.getConfig().getInt("matchmaking.range-step-seconds", 5));
        int maxRange = plugin.getConfig().getInt("matchmaking.max-range", 1000);
        int range = Math.min(maxRange, initialRange + (waited / stepSeconds) * step);
        int needed = Math.max(2, entry.mode.teamSize() * 2);
        int queued = Math.min(needed, plugin.getMatchmakingManager().compatibleQueued(entry));
        return object(
                field("active", active),
                field("mode", entry.mode == DuelMode.TWO_V_TWO ? "2 VS 2" : "1 VS 1"),
                field("range", range),
                field("progress", queued + " / " + needed),
                field("time", String.format(Locale.ROOT, "%02d:%02d", waited / 60, waited % 60)),
                field("allowCommands", true),
                rawField("commandActions", commandActions),
                rawField("clickActions", cancelHit),
                rawField("lastAction", "null")
        );
    }

    public void announceQueueSearch(Player searcher, QueueEntry entry) {
        if (!enabled() || searcher == null || entry == null) return;
        long token = inviteSequence.incrementAndGet();
        int visibleTicks = Math.max(20, plugin.getConfig().getInt(
                "integrations.duels-web-overlays.queue-notification-ticks", 60));
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            UUID viewerId = viewer.getUniqueId();
            if (viewer.equals(searcher) || !moddedPlayers.contains(viewerId)
                    || plugin.getDuelManager().isInDuel(viewerId)
                    || plugin.getMatchmakingManager().isQueued(viewerId)) continue;
            SearchInvite invite = new SearchInvite(entry, token);
            notificationInvites.put(viewerId, invite);
            if (usesCustomSounds(viewer)) {
                sendSound(viewer, "default:duels_notification", soundVolume("notification-volume", 0.78));
            }
            sendState(viewer, INVITE_ID, inviteState(searcher, entry, token, true));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                SearchInvite current = notificationInvites.get(viewerId);
                if (current == null || current.token != token) return;
                Player online = Bukkit.getPlayer(viewerId);
                if (online != null) sendState(online, INVITE_ID, object(field("active", false)));
            }, visibleTicks);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                SearchInvite current = notificationInvites.get(viewerId);
                if (current != null && current.token == token) notificationInvites.remove(viewerId);
            }, visibleTicks + 100L);
        }
    }

    private String inviteState(Player searcher, QueueEntry entry, long token, boolean active) {
        String mode = entry != null && entry.mode == DuelMode.TWO_V_TWO ? "2 VS 2" : "1 VS 1";
        String kit = entry == null ? "KIT RANKED"
                : entry.kit == null ? entry.kitType.name()
                : cleanText(entry.kit.promoDisplayName()).toUpperCase(Locale.ROOT);
        String name = searcher == null ? "Un jugador" : searcher.getName();
        String commandActions = entry == null ? object()
                : object(field("queue_join", queueJoinCommand(entry)));
        String clickActions = array(List.of(
                object(field("action", "queue_join"), field("x", 270), field("y", 22),
                        field("width", 70), field("height", 66)),
                object(field("action", "queue_dismiss"), field("x", 338), field("y", 22),
                        field("width", 40), field("height", 66))
        ));
        return object(
                field("active", active),
                field("token", token),
                field("searcher", name),
                field("avatar", avatar(name)),
                field("mode", mode),
                field("kit", kit),
                field("allowCommands", true),
                rawField("commandActions", commandActions),
                rawField("clickActions", clickActions),
                rawField("lastAction", "null")
        );
    }

    private String queueJoinCommand(QueueEntry entry) {
        String mode = entry.mode == DuelMode.TWO_V_TWO ? "2v2" : "1v1";
        String kit = entry.kit == null ? "-" : entry.kit.id();
        String group = entry.groupId == null || entry.groupId.isBlank() ? "-" : entry.groupId;
        return "/duel joinqueue " + mode + " " + entry.kitType.name() + " " + kit + " " + group;
    }

    private void handleWebEvent(Player player, String id, String name, long eventToken) {
        if (player == null || !player.isOnline() || !moddedPlayers.contains(player.getUniqueId())) return;
        UUID playerId = player.getUniqueId();
        if (QUEUE_ID.equals(id) && "queue_cancel".equals(name)) {
            boolean left = plugin.getMatchmakingManager().leave(playerId);
            queueShownPlayers.remove(playerId);
            sendState(player, QUEUE_ID, object(field("active", false)));
            if (left) Messages.sendRaw(player, "<#ff6688>Has cancelado la búsqueda de partida.");
            return;
        }
        if (!INVITE_ID.equals(id)) return;
        SearchInvite invite = notificationInvites.get(playerId);
        if (invite == null || (eventToken != 0L && invite.token != eventToken)) {
            sendState(player, INVITE_ID, object(field("active", false), rawField("lastAction", "null")));
            return;
        }
        if ("queue_dismiss".equals(name)) {
            notificationInvites.remove(playerId, invite);
            sendState(player, INVITE_ID, object(field("active", false), rawField("lastAction", "null")));
            return;
        }
        if (!"queue_join".equals(name)) return;
        QueueEntry entry = invite.entry;
        boolean queued = plugin.getMatchmakingManager().enqueueFromChat(
                player, entry.mode, entry.kitType, entry.kit, entry.groupId);
        if (queued) {
            notificationInvites.remove(playerId, invite);
            sendState(player, INVITE_ID, object(field("active", false), rawField("lastAction", "null")));
            Messages.sendRaw(player, "<#67efff>Te has unido a la búsqueda de <white>"
                    + entry.mode.displayName() + "<#67efff>.");
            refreshQueueOverlay(player, System.currentTimeMillis());
        } else if (plugin.getMatchmakingManager().isQueued(playerId)) {
            notificationInvites.remove(playerId, invite);
            sendState(player, INVITE_ID, object(field("active", false), rawField("lastAction", "null")));
            refreshQueueOverlay(player, System.currentTimeMillis());
        } else {
            sendState(player, INVITE_ID, object(field("active", true), rawField("lastAction", "null")));
        }
    }

    private String rosterState(Player viewer, Duel duel, boolean active) {
        List<String> entries = new ArrayList<>();
        List<UUID> team = duel.teamOf(viewer.getUniqueId());
        if (team != null) {
            for (UUID teammate : team) {
                if (!teammate.equals(viewer.getUniqueId())) {
                    entries.add(fighterState(duel, teammate, "COMPAÑERO", "ally"));
                }
            }
        }
        List<UUID> opponents = duel.oppositeTeam(viewer.getUniqueId());
        if (opponents != null) {
            int index = 1;
            for (UUID opponent : opponents) {
                String role = duel.mode() == DuelMode.TWO_V_TWO ? "RIVAL 0" + index++ : "RIVAL";
                entries.add(fighterState(duel, opponent, role, "enemy"));
            }
        }
        return object(
                field("active", active),
                field("title", "ENFRENTAMIENTO"),
                field("mode", duel.mode() == DuelMode.TWO_V_TWO ? "2 VS 2" : "1 VS 1"),
                rawField("entries", array(entries))
        );
    }

    private String fighterState(Duel duel, UUID id, String role, String side) {
        Player player = Bukkit.getPlayer(id);
        String name = duel.participantName(id);
        boolean alive = duel.alive().contains(id);
        double health = player == null || !alive ? 0.0 : player.getHealth();
        double maximum = 20.0;
        if (player != null && player.getAttribute(Attribute.MAX_HEALTH) != null) {
            maximum = Math.max(1.0, player.getAttribute(Attribute.MAX_HEALTH).getValue());
        }
        int healthPercent = clamp((int) Math.round(health * 100.0 / maximum));
        double damage = duel.stats().of(id).damageTaken.sum();
        double damageMax = Math.max(1.0, plugin.getConfig().getDouble(
                "integrations.duels-web-overlays.damage-bar-max", 40.0));
        int damageProgress = clamp((int) Math.round(damage * 100.0 / damageMax));
        return object(
                field("id", id.toString()),
                field("name", name),
                field("role", role),
                field("side", side),
                field("avatar", avatar(name)),
                field("health", healthPercent),
                field("damage", Math.round(damage * 10.0) / 10.0),
                field("damageProgress", damageProgress),
                field("alive", alive)
        );
    }

    private String introState(Player player, Duel duel, boolean active) {
        PlayerProfile profile = plugin.getProfileRepository().getCached(player.getUniqueId());
        int elo = profile == null ? plugin.getConfig().getInt("elo.start", 100)
                : plugin.getRankManager().totalElo(profile);
        int wins = profile == null ? 0 : profile.getWins();
        int losses = profile == null ? 0 : profile.getLosses();
        double winRate = wins + losses == 0 ? 0.0 : wins * 100.0 / (wins + losses);
        String rank = profile == null ? "SIN RANGO"
                : cleanText(plugin.getRankManager().rankOf(profile).displayName());
        String subtitle = duel == null ? "SISTEMA DE DUELOS"
                : duel.mode().displayName().toUpperCase(Locale.ROOT) + " · " + kitName(duel);
        return object(
                field("active", active),
                field("playerName", player.getName()),
                field("avatar", avatar(player.getName())),
                field("elo", elo),
                field("rank", rank),
                field("wins", wins),
                field("winRate", Math.round(winRate * 10.0) / 10.0),
                field("subtitle", subtitle)
        );
    }

    private String resultState(Player player, Duel duel, String outcome, boolean active) {
        int previewDelta = "win".equals(outcome) ? 22 : "loss".equals(outcome) ? -18 : 0;
        return resultState(player, duel, outcome, previewDelta, active);
    }

    private String resultState(Player player, Duel duel, String outcome, int eloDelta, boolean active) {
        PlayerProfile profile = plugin.getProfileRepository().getCached(player.getUniqueId());
        int elo = profile == null ? plugin.getConfig().getInt("elo.start", 100)
                : plugin.getRankManager().totalElo(profile);
        double damage = duel == null ? 0.0 : duel.stats().of(player.getUniqueId()).damageDealt.sum();
        int kills = duel == null ? 0 : duel.stats().of(player.getUniqueId()).kills.get();
        long elapsedSeconds = duel == null ? 0L
                : Math.max(0L, (System.currentTimeMillis() - duel.startTime()) / 1000L);
        String duration = String.format(Locale.ROOT, "%02d:%02d", elapsedSeconds / 60L, elapsedSeconds % 60L);
        String mode = duel == null ? "RANKED" : duel.mode().displayName().toUpperCase(Locale.ROOT);
        String kit = duel == null ? "DUELS" : kitName(duel);
        return object(
                field("active", active),
                field("outcome", outcome),
                field("playerName", player.getName()),
                field("avatar", avatar(player.getName())),
                field("elo", elo),
                field("eloDelta", eloDelta),
                field("damage", Math.round(damage * 10.0) / 10.0),
                field("kills", kills),
                field("duration", duration),
                field("kicker", "DUELS // " + mode + " · " + kit)
        );
    }

    private String kitName(Duel duel) {
        if (duel.predefinedKit() != null) return cleanText(duel.predefinedKit().displayName()).toUpperCase(Locale.ROOT);
        return duel.kitType().name();
    }

    private void sendCreate(Player player, String id, String template, String anchor,
                            int x, int y, int width, int height, int z, String state) {
        sendCreate(player, id, template, anchor, x, y, width, height, z, state, false);
    }

    private void sendCreate(Player player, String id, String template, String anchor,
                            int x, int y, int width, int height, int z, String state, boolean interactive) {
        send(player, object(
                field("action", "webOverlay"),
                field("id", id),
                field("template", template),
                field("x", x), field("y", y),
                field("width", width), field("height", height),
                field("anchor", anchor),
                field("opacity", 1.0),
                field("z", z),
                field("interactive", interactive),
                rawField("state", state)
        ));
    }

    private void sendState(Player player, String id, String patch) {
        send(player, object(
                field("action", "webOverlayState"),
                field("id", id),
                field("revision", System.currentTimeMillis()),
                rawField("patch", patch)
        ));
    }

    private void setQuickActionsVisible(Player player, boolean visible) {
        sendState(player, QUICK_ACTIONS_ID, object(field("active", visible)));
    }

    private void sendSound(Player player, String url, double volume) {
        send(player, object(
                field("action", "sound"),
                field("url", url),
                field("volume", Math.max(0.0, Math.min(1.0, volume)))
        ));
    }

    private double soundVolume(String key, double fallback) {
        return plugin.getConfig().getDouble(
                "integrations.duels-web-overlays.custom-sounds." + key, fallback);
    }

    private void send(Player player, String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 32766) {
            plugin.getLogger().warning("Duels web payload too large for " + player.getName());
            return;
        }
        player.sendPluginMessage(plugin, CHANNEL, bytes);
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("integrations.duels-web-overlays.enabled", true);
    }

    private static boolean isSupported(Duel duel) {
        return duel != null && (duel.mode() == DuelMode.ONE_V_ONE || duel.mode() == DuelMode.TWO_V_TWO);
    }

    private static String avatar(String name) {
        String safe = name == null || !name.matches("[A-Za-z0-9_]{1,32}") ? "Steve" : name;
        return "https://render.crafty.gg/2d/head/" + safe;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }

    private static String cleanText(String value) {
        if (value == null) return "";
        return value.replaceAll("(?i)&#[0-9a-f]{6}|&[0-9a-fk-or]", "")
                .replaceAll("<[^>]+>", "").trim();
    }

    private static String decodePayload(byte[] message) {
        if (message.length == 0 || message[0] == '{') return new String(message, StandardCharsets.UTF_8);
        try {
            int value = 0, position = 0, index = 0;
            byte current;
            do {
                if (index >= message.length || position >= 35) throw new IllegalArgumentException();
                current = message[index++];
                value |= (current & 0x7F) << position;
                position += 7;
            } while ((current & 0x80) == 0x80);
            if (value >= 0 && index + value <= message.length) {
                return new String(message, index, value, StandardCharsets.UTF_8);
            }
        } catch (IllegalArgumentException ignored) {
        }
        return new String(message, StandardCharsets.UTF_8);
    }

    private static String extract(Pattern pattern, String payload) {
        java.util.regex.Matcher matcher = pattern.matcher(payload);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static long extractLong(Pattern pattern, String payload) {
        String value = extract(pattern, payload);
        if (value.isBlank()) return 0L;
        try {
            return Long.parseUnsignedLong(value);
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static String object(Field... fields) {
        return java.util.Arrays.stream(fields).map(Field::json)
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String array(List<String> encodedValues) {
        return encodedValues.stream().collect(Collectors.joining(",", "[", "]"));
    }

    private static Field field(String key, String value) { return new Field(key, quote(value)); }
    private static Field field(String key, boolean value) { return new Field(key, Boolean.toString(value)); }
    private static Field field(String key, int value) { return new Field(key, Integer.toString(value)); }
    private static Field field(String key, long value) { return new Field(key, Long.toString(value)); }
    private static Field field(String key, double value) { return new Field(key, Double.toString(value)); }
    private static Field rawField(String key, String value) { return new Field(key, value); }

    private static String quote(String value) {
        StringBuilder out = new StringBuilder(value == null ? 4 : value.length() + 2).append('"');
        String input = value == null ? "" : value;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }

    private record Field(String key, String encodedValue) {
        String json() { return quote(key) + ":" + encodedValue; }
    }

    private record SearchInvite(QueueEntry entry, long token) {
    }
}
