package com.pvp_utils.mixin.client;

import com.pvp_utils.Config;
import com.pvp_utils.client.gui.ConfirmationDialogScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ServerResourcePackGuardMixin {
    @Shadow @Final protected Connection connection;
    @Unique private final Deque<ClientboundResourcePackPushPacket> pvp_utils$packQueue = new ArrayDeque<>();
    @Unique private ClientboundResourcePackPushPacket pvp_utils$activePack;
    @Unique private Screen pvp_utils$packParent;
    @Unique private Screen pvp_utils$packDialog;

    @Inject(method = "handleResourcePackPush", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$confirmServerResourcePack(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread() || !Config.blockServerResourcePacks) return;
        ci.cancel();
        pvp_utils$enqueue(client, packet);
    }

    @Inject(method = "handleResourcePackPop", at = @At("HEAD"))
    private void pvp_utils$removeServerResourcePack(ClientboundResourcePackPopPacket packet, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.isSameThread()) pvp_utils$drop(client, packet);
    }

    @Inject(method = "onDisconnect", at = @At("HEAD"))
    private void pvp_utils$disconnect(DisconnectionDetails details, CallbackInfo ci) {
        pvp_utils$clear();
    }

    @Unique
    private void pvp_utils$clear() {
        pvp_utils$packQueue.clear();
        pvp_utils$activePack = null;
        pvp_utils$packParent = null;
        pvp_utils$packDialog = null;
    }

    @Unique
    private boolean pvp_utils$connected() {
        if (connection.isConnected()) return true;
        pvp_utils$clear();
        return false;
    }

    @Unique
    private void pvp_utils$drop(Minecraft client, ClientboundResourcePackPopPacket packet) {
        if (!pvp_utils$connected()) return;
        if (packet.id().isPresent()) {
            UUID id = packet.id().get();
            pvp_utils$packQueue.removeIf(queued -> queued.id().equals(id));
            if (pvp_utils$activePack == null || !pvp_utils$activePack.id().equals(id)) return;
            pvp_utils$activePack = null;
            if (pvp_utils$packDialog != null && client.screen == pvp_utils$packDialog) {
                client.setScreen(pvp_utils$packParent);
            }
            pvp_utils$packDialog = null;
            pvp_utils$showNext(client);
            return;
        }
        pvp_utils$packQueue.clear();
        if (pvp_utils$activePack == null) return;
        pvp_utils$activePack = null;
        if (pvp_utils$packDialog != null && client.screen == pvp_utils$packDialog) {
            client.setScreen(pvp_utils$packParent);
        }
        pvp_utils$packDialog = null;
        pvp_utils$showNext(client);
    }

    @Unique
    private void pvp_utils$enqueue(Minecraft client, ClientboundResourcePackPushPacket packet) {
        if (!pvp_utils$connected()) return;
        if (pvp_utils$activePack != null && pvp_utils$activePack.id().equals(packet.id())) return;
        for (ClientboundResourcePackPushPacket queued : pvp_utils$packQueue) {
            if (queued.id().equals(packet.id())) return;
        }
        if (pvp_utils$activePack != null) {
            pvp_utils$packQueue.addLast(packet);
            return;
        }
        pvp_utils$activePack = packet;
        pvp_utils$packParent = client.screen;
        pvp_utils$show(client, packet);
    }

    @Unique
    private void pvp_utils$show(Minecraft client, ClientboundResourcePackPushPacket packet) {
        if (!pvp_utils$connected()) return;
        List<String> details = new ArrayList<>();
        ServerData server = client.getCurrentServer();
        details.add((Config.isChinese ? "服务器：" : "Server: ") + (server == null ? "local" : server.ip));
        details.add((Config.isChinese ? "资源包：" : "Pack: ") + shorten(packet.url(), 96));
        if (!packet.hash().isEmpty()) details.add("SHA-1: " + shorten(packet.hash(), 64));
        if (packet.required()) {
            details.add(Config.isChinese ? "该资源包为服务器强制要求，拒绝后可能被踢出。" : "This pack is required; declining may disconnect you.");
        }
        ConfirmationDialogScreen dialog = new ConfirmationDialogScreen(pvp_utils$packParent,
                Config.isChinese ? "服务器请求资源包" : "Server Resource Pack",
                Config.isChinese
                        ? "服务器请求加载资源包，恶意字体可能触发 Minecraft2Shell 远程代码执行漏洞，请确认来源可信。"
                        : "The server wants to load a resource pack. Malicious fonts may exploit Minecraft2Shell to run remote code. Only accept trusted packs.",
                Config.isChinese ? "仅在信任该服务器时接受。" : "Accept only if you trust this server.",
                Config.isChinese ? "拒绝" : "Decline", Config.isChinese ? "接受" : "Accept", details,
                approved -> pvp_utils$resolve(client, packet, approved));
        pvp_utils$packDialog = dialog;
        client.setScreen(dialog);
    }

    @Unique
    private void pvp_utils$resolve(Minecraft client, ClientboundResourcePackPushPacket packet, boolean approved) {
        if (!pvp_utils$connected()) return;
        if (pvp_utils$activePack != packet) return;
        pvp_utils$activePack = null;
        pvp_utils$packDialog = null;
        if (approved) pvp_utils$accept(client, packet);
        else pvp_utils$decline(client, packet);
        pvp_utils$showNext(client);
    }

    @Unique
    private void pvp_utils$accept(Minecraft client, ClientboundResourcePackPushPacket packet) {
        try {
            URI uri = URI.create(packet.url());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                pvp_utils$send(packet.id(), ServerboundResourcePackPacket.Action.INVALID_URL);
                return;
            }
            client.getDownloadedPackSource().allowServerPacks();
            ServerData server = client.getCurrentServer();
            if (server != null) server.setResourcePackStatus(ServerData.ServerPackStatus.ENABLED);
            client.getDownloadedPackSource().pushPack(packet.id(), uri.toURL(), packet.hash());
        } catch (Exception error) {
            pvp_utils$send(packet.id(), ServerboundResourcePackPacket.Action.INVALID_URL);
        }
    }

    @Unique
    private void pvp_utils$decline(Minecraft client, ClientboundResourcePackPushPacket packet) {
        client.getDownloadedPackSource().rejectServerPacks();
        ServerData server = client.getCurrentServer();
        if (server != null) server.setResourcePackStatus(ServerData.ServerPackStatus.DISABLED);
        pvp_utils$send(packet.id(), ServerboundResourcePackPacket.Action.DECLINED);
    }

    @Unique
    private void pvp_utils$send(UUID id, ServerboundResourcePackPacket.Action action) {
        try {
            connection.send(new ServerboundResourcePackPacket(id, action));
        } catch (Exception ignored) {
        }
    }

    @Unique
    private void pvp_utils$showNext(Minecraft client) {
        if (!pvp_utils$connected()) return;
        ClientboundResourcePackPushPacket next = pvp_utils$packQueue.pollFirst();
        if (next == null) {
            pvp_utils$packParent = null;
            pvp_utils$packDialog = null;
            return;
        }
        pvp_utils$activePack = next;
        client.execute(() -> {
            if (pvp_utils$activePack == next) pvp_utils$show(client, next);
        });
    }

    @Unique
    private static String shorten(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
