package com.pvp_utils.client.render.world;

import com.pvp_utils.Config;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.world.phys.Vec3;

public final class WorldTransition {
    private static final long COLLAPSE_NS = 520_000_000L;
    private static final long BLACK_HOLD_NS = 80_000_000L;
    private static final long PACKET_HOLD_LIMIT_NS = 1_500_000_000L;
    private static final long EXPAND_NS = 1_320_000_000L;
    private static Phase phase = Phase.IDLE;
    private static ClientLevel level;
    private static Connection connection;
    private static ClientPacketListener heldListener;
    private static Packet<?> heldPacket;
    private static Vec3 origin = Vec3.ZERO;
    private static Vec3 previousOrigin = Vec3.ZERO;
    private static double radius = 16.0;
    private static double previousRadius = 16.0;
    private static float previousElapsed = -1.0f;
    private static long startedAt;
    private static long frameTime;
    private static long blackSince;
    private static boolean visibleTerrain;
    private static boolean bypassed;

    private WorldTransition() {
    }

    public static boolean pauseBefore(PacketListener listener, Packet<?> packet) {
        Minecraft client = Minecraft.getInstance();
        if (!Config.worldTransition || bypassed) {
            return false;
        }
        if (heldListener != null && (!heldListener.getConnection().isConnected()
                || heldListener != client.getConnection() || client.level != level)) {
            reset();
        }
        if (listener != client.getConnection() || !(listener instanceof ClientPacketListener gameListener)) {
            return false;
        }
        long now = System.nanoTime();
        if (heldPacket != null) {
            if (heldPacket != packet || heldListener != listener) {
                reset();
                return false;
            }
            if (now - startedAt < PACKET_HOLD_LIMIT_NS
                    && (blackSince == 0L || now - blackSince < BLACK_HOLD_NS)) {
                return true;
            }
            phase = Phase.HIDDEN;
            heldPacket = null;
            heldListener = null;
            visibleTerrain = false;
            return false;
        }
        if (!containsWorldSwitch(packet) || !WorldTransitionRenderer.isAvailable()
                || !gameListener.getConnection().isConnected()
                || client.level == null || !visibleTerrain
                || client.screen instanceof LevelLoadingScreen) {
            return false;
        }
        previousElapsed = -1.0f;
        if (phase == Phase.EXPANDING) {
            previousOrigin = origin;
            previousRadius = radius;
            previousElapsed = seconds(now - startedAt);
        }
        origin = client.gameRenderer.getMainCamera().position();
        radius = renderRadius(client);
        level = client.level;
        connection = gameListener.getConnection();
        startedAt = now;
        blackSince = 0L;
        heldListener = gameListener;
        heldPacket = packet;
        phase = Phase.COLLAPSING;
        KeyMapping.releaseAll();
        return true;
    }

    public static void onLevelChanged(ClientLevel nextLevel) {
        Connection previousConnection = connection;
        boolean seamless = isActive() && connection != null && connection.isConnected();
        boolean previousBypass = bypassed;
        reset();
        level = nextLevel;
        bypassed = previousBypass;
        if (!Config.worldTransition || bypassed) {
            return;
        }
        if (seamless) {
            connection = previousConnection;
            phase = Phase.HIDDEN;
        }
        if (nextLevel != null) {
            ClientPacketListener listener = Minecraft.getInstance().getConnection();
            if (listener != null) {
                connection = listener.getConnection();
            }
            phase = Phase.WAITING;
            KeyMapping.releaseAll();
        }
    }

    public static void onPlayerSpawn() {
        onLevelChanged(Minecraft.getInstance().level);
    }

    public static void onScreenChanged(Screen screen) {
        if (!Config.worldTransition) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (isLoadingScreen(screen)) {
            bypassed = false;
            if (phase == Phase.IDLE) {
                level = client.level;
                phase = Phase.WAITING;
            }
            KeyMapping.releaseAll();
        } else if (screen instanceof PauseScreen) {
            abort();
        } else if (screen instanceof DisconnectedScreen || screen instanceof DeathScreen
                || screen != null && client.level == null) {
            reset();
        }
    }

    public static void update() {
        Minecraft client = Minecraft.getInstance();
        if (!Config.worldTransition || connection != null && !connection.isConnected()) {
            reset();
            level = client.level;
            return;
        }
        if (phase == Phase.EXPANDING && System.nanoTime() - startedAt >= EXPAND_NS) {
            phase = Phase.IDLE;
            previousElapsed = -1.0f;
        }
        if (blocksInput()) {
            KeyMapping.releaseAll();
        }
    }

    public static void beginFrame(Camera camera) {
        update();
        Minecraft client = Minecraft.getInstance();
        if (client.level != level) {
            onLevelChanged(client.level);
        }
        frameTime = System.nanoTime();
        if (phase == Phase.WAITING && !isLoadingScreen(client.screen)
                && client.player != null) {
            origin = camera.position();
            radius = renderRadius(client);
            startedAt = frameTime;
            previousElapsed = -1.0f;
            phase = Phase.EXPANDING;
        }
    }

    public static void markTerrainVisible() {
        if (phase == Phase.IDLE || phase == Phase.EXPANDING && elapsed() > 0.1f) {
            visibleTerrain = true;
        }
    }

    public static void onEffectScheduled() {
        if (phase == Phase.COLLAPSING && frameTime - startedAt >= COLLAPSE_NS && blackSince == 0L) {
            blackSince = frameTime;
        }
    }

    public static boolean isActive() {
        return Config.worldTransition && !bypassed && phase != Phase.IDLE;
    }

    public static boolean hideInterface() {
        return isActive() || hideLoadingScreen();
    }

    public static boolean blocksInput() {
        return hideInterface();
    }

    public static boolean hideHand() {
        return hideInterface();
    }

    public static boolean hideLoadingScreen() {
        return Config.worldTransition && !bypassed && isLoadingScreen(Minecraft.getInstance().screen);
    }

    public static boolean needsBlackBackground() {
        return hideInterface() && (hideLoadingScreen() || phase == Phase.WAITING || phase == Phase.HIDDEN
                || Minecraft.getInstance().level == null);
    }

    private static boolean isLoadingScreen(Screen screen) {
        return screen instanceof LevelLoadingScreen || screen instanceof ServerReconfigScreen;
    }

    public static float elapsed() {
        return seconds(Math.max(0L, frameTime - startedAt));
    }

    public static float mode() {
        return switch (phase) {
            case COLLAPSING -> 1.0f;
            case EXPANDING -> 2.0f;
            default -> 0.0f;
        };
    }

    public static Vec3 origin() {
        return origin;
    }

    public static Vec3 previousOriginOffset() {
        return origin.subtract(previousOrigin);
    }

    public static float radius() {
        return (float) radius;
    }

    public static float previousRadius() {
        return (float) previousRadius;
    }

    public static float previousElapsed() {
        return previousElapsed;
    }

    public static void abort() {
        reset();
        bypassed = true;
        level = Minecraft.getInstance().level;
    }

    private static float seconds(long nanos) {
        return nanos / 1_000_000_000.0f;
    }

    private static boolean containsWorldSwitch(Packet<?> packet) {
        if (packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundLoginPacket
                || packet instanceof ClientboundStartConfigurationPacket) {
            return true;
        }
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> child : bundle.subPackets()) {
                if (containsWorldSwitch(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static double renderRadius(Minecraft client) {
        return Math.max(16.0, client.options.getEffectiveRenderDistance() * 16.0);
    }

    private static void reset() {
        phase = Phase.IDLE;
        level = null;
        connection = null;
        heldListener = null;
        heldPacket = null;
        visibleTerrain = false;
        previousElapsed = -1.0f;
        blackSince = 0L;
        bypassed = false;
    }

    private enum Phase {
        IDLE,
        WAITING,
        COLLAPSING,
        HIDDEN,
        EXPANDING
    }
}
