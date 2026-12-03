package p.duelsEngine.practice;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import p.duelsEngine.DuelsEngine;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

final class NmsPracticePlayerFactory {

    private NmsPracticePlayerFactory() {}

    static LivingEntity spawn(DuelsEngine plugin, UUID uuid, String name, Location location) {
        try {
            Object minecraftServer = Bukkit.getServer().getClass()
                    .getMethod("getServer")
                    .invoke(Bukkit.getServer());
            Object serverLevel = location.getWorld().getClass()
                    .getMethod("getHandle")
                    .invoke(location.getWorld());

            Class<?> gameProfileClass = Class.forName("com.mojang.authlib.GameProfile");
            Object gameProfile = gameProfileClass
                    .getConstructor(UUID.class, String.class)
                    .newInstance(uuid, nmsName(name));

            Class<?> clientInformationClass = Class.forName("net.minecraft.server.level.ClientInformation");
            Object clientInformation = clientInformationClass
                    .getMethod("createDefault")
                    .invoke(null);

            Class<?> serverPlayerClass = Class.forName("net.minecraft.server.level.ServerPlayer");
            Constructor<?> constructor = serverPlayerClass.getConstructor(
                    Class.forName("net.minecraft.server.MinecraftServer"),
                    Class.forName("net.minecraft.server.level.ServerLevel"),
                    gameProfileClass,
                    clientInformationClass);
            Object serverPlayer = constructor.newInstance(minecraftServer, serverLevel, gameProfile, clientInformation);
            trySetField(serverPlayer, "isRealPlayer", false);
            attachDummyConnection(minecraftServer, serverPlayer, gameProfile, clientInformation);

            serverPlayerClass.getMethod("moveTo", double.class, double.class, double.class, float.class, float.class)
                    .invoke(serverPlayer, location.getX(), location.getY(), location.getZ(),
                            location.getYaw(), location.getPitch());

            Method addNewPlayer = serverLevel.getClass().getMethod("addNewPlayer", serverPlayerClass);
            addNewPlayer.invoke(serverLevel, serverPlayer);

            Object bukkitEntity = serverPlayerClass.getMethod("getBukkitEntity").invoke(serverPlayer);
            if (!(bukkitEntity instanceof LivingEntity living)) {
                throw new IllegalStateException("NMS ServerPlayer no devolvió LivingEntity Bukkit");
            }
            living.customName(net.kyori.adventure.text.Component.text(name));
            living.setCustomNameVisible(true);
            return living;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().severe("No se pudo crear el bot NMS player: " + ex.getMessage());
            throw new IllegalStateException("No se pudo crear el bot NMS player", ex);
        }
    }

    static void move(LivingEntity entity, Location location) {
        if (entity == null || location == null || location.getWorld() == null) return;
        try {
            Object handle = entity.getClass().getMethod("getHandle").invoke(entity);
            handle.getClass().getMethod("moveTo", double.class, double.class, double.class, float.class, float.class)
                    .invoke(handle, location.getX(), location.getY(), location.getZ(),
                            location.getYaw(), location.getPitch());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            entity.teleport(location);
        }
    }

    static void showToViewers(DuelsEngine plugin, LivingEntity entity) {
        if (entity == null || entity.getWorld() == null) return;
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(entity.getUniqueId())) continue;
            if (!viewer.getWorld().equals(entity.getWorld())) continue;
            if (viewer.getLocation().distanceSquared(entity.getLocation()) > 160 * 160) continue;
            try {
                showToViewer(viewer, entity);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                plugin.getLogger().warning("No se pudo mostrar el bot NMS a " + viewer.getName()
                        + ": " + ex.getMessage());
            }
        }
    }

    static void showToViewer(Player viewer, LivingEntity entity) throws ReflectiveOperationException {
        if (viewer == null || entity == null || viewer.getUniqueId().equals(entity.getUniqueId())) return;
        if (entity.getWorld() == null || !viewer.getWorld().equals(entity.getWorld())) return;
        sendSpawnPackets(viewer, entity);
    }

    static void hideFromTab(DuelsEngine plugin, LivingEntity entity) {
        if (entity == null || entity.getWorld() == null) return;
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(entity.getUniqueId())) continue;
            try {
                hideFromTab(viewer, entity);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                plugin.getLogger().warning("No se pudo ocultar el bot NMS de la tablist de "
                        + viewer.getName() + ": " + ex.getMessage());
            }
        }
    }

    static void hideFromTab(Player viewer, LivingEntity entity) throws ReflectiveOperationException {
        if (viewer == null || entity == null || viewer.getUniqueId().equals(entity.getUniqueId())) return;
        sendPlayerInfoRemove(viewer, entity.getUniqueId());
    }

    static void remove(LivingEntity entity) {
        try {
            Object handle = entity.getClass().getMethod("getHandle").invoke(entity);
            handle.getClass().getMethod("discard").invoke(handle);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            entity.remove();
        }
    }

    private static void sendPlayerInfoRemove(Player viewer, UUID uuid) throws ReflectiveOperationException {
        Object viewerHandle = viewer.getClass().getMethod("getHandle").invoke(viewer);
        Object viewerConnection = viewerHandle.getClass().getField("connection").get(viewerHandle);

        Class<?> packetClass = Class.forName("net.minecraft.network.protocol.Packet");
        Method send = viewerConnection.getClass().getMethod("send", packetClass);

        Class<?> removeClass = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket");
        Object packet = removeClass.getConstructor(List.class).newInstance(List.of(uuid));
        send.invoke(viewerConnection, packet);
    }

    private static void trySetField(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getField(fieldName);
            field.set(target, value);
        } catch (ReflectiveOperationException ignored) {
            // Field exists on Paper 1.21.4; ignoring keeps compatibility with nearby builds.
        }
    }

    private static void attachDummyConnection(Object minecraftServer, Object serverPlayer,
                                              Object gameProfile, Object clientInformation)
            throws ReflectiveOperationException {
        Class<?> packetFlowClass = Class.forName("net.minecraft.network.protocol.PacketFlow");
        Object serverbound = Enum.valueOf((Class<? extends Enum>) packetFlowClass.asSubclass(Enum.class), "SERVERBOUND");

        Class<?> connectionClass = Class.forName("net.minecraft.network.Connection");
        Object connection = connectionClass.getConstructor(packetFlowClass).newInstance(serverbound);
        trySetField(connection, "address", new InetSocketAddress("127.0.0.1", 0));
        trySetField(connection, "hostname", "practice-bot");
        trySetField(connection, "preparing", true);

        Class<?> commonListenerCookieClass = Class.forName("net.minecraft.server.network.CommonListenerCookie");
        Object cookie = commonListenerCookieClass
                .getConstructor(Class.forName("com.mojang.authlib.GameProfile"), int.class,
                        Class.forName("net.minecraft.server.level.ClientInformation"), boolean.class)
                .newInstance(gameProfile, 0, clientInformation, false);

        Class<?> listenerClass = Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl");
        Object listener = listenerClass
                .getConstructor(Class.forName("net.minecraft.server.MinecraftServer"),
                        connectionClass,
                        Class.forName("net.minecraft.server.level.ServerPlayer"),
                        commonListenerCookieClass)
                .newInstance(minecraftServer, connection, serverPlayer, cookie);
        serverPlayer.getClass().getField("connection").set(serverPlayer, listener);
    }

    private static void sendSpawnPackets(Player viewer, LivingEntity entity) throws ReflectiveOperationException {
        Object viewerHandle = viewer.getClass().getMethod("getHandle").invoke(viewer);
        Object botHandle = entity.getClass().getMethod("getHandle").invoke(entity);
        Object viewerConnection = viewerHandle.getClass().getField("connection").get(viewerHandle);

        Class<?> packetClass = Class.forName("net.minecraft.network.protocol.Packet");
        Method send = viewerConnection.getClass().getMethod("send", packetClass);

        Class<?> playerInfoClass = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket");
        Object playerInfo = playerInfoClass
                .getMethod("createSinglePlayerInitializing",
                        Class.forName("net.minecraft.server.level.ServerPlayer"), boolean.class)
                .invoke(null, botHandle, true);
        send.invoke(viewerConnection, playerInfo);

        Class<?> serverEntityClass = Class.forName("net.minecraft.server.level.ServerEntity");
        Object serverLevel = entity.getWorld().getClass().getMethod("getHandle").invoke(entity.getWorld());
        Object serverEntity = serverEntityClass
                .getConstructor(Class.forName("net.minecraft.server.level.ServerLevel"),
                        Class.forName("net.minecraft.world.entity.Entity"),
                        int.class,
                        boolean.class,
                        Consumer.class,
                        java.util.Set.class)
                .newInstance(serverLevel, botHandle, 2, true, (Consumer<Object>) packet -> {}, Collections.emptySet());

        Consumer<Object> packetConsumer = packet -> {
            try {
                send.invoke(viewerConnection, packet);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        };
        serverEntityClass
                .getMethod("sendPairingData",
                        Class.forName("net.minecraft.server.level.ServerPlayer"),
                        Consumer.class)
                .invoke(serverEntity, viewerHandle, packetConsumer);
    }

    private static String nmsName(String name) {
        String clean = name == null ? "PracticeBot" : name.replaceAll("[^A-Za-z0-9_]", "");
        if (clean.isBlank()) clean = "PracticeBot";
        return clean.length() > 16 ? clean.substring(0, 16) : clean;
    }
}
