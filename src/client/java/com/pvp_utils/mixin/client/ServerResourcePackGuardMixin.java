package com.pvp_utils.mixin.client;

import com.pvp_utils.Config;
import com.pvp_utils.client.gui.ConfirmationDialogScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ServerResourcePackGuardMixin {
    @Shadow @Final protected Connection connection;
    @Unique private static UUID pvp_utils$pending;

    @Inject(method = "handleResourcePackPush", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$confirmServerResourcePack(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        if (!Config.blockServerResourcePacks) return;
        if (packet.id().equals(pvp_utils$pending)) {
            ci.cancel();
            return;
        }
        ci.cancel();
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            pvp_utils$pending = packet.id();
            List<String> details = new ArrayList<>();
            ServerData server = client.getCurrentServer();
            details.add((Config.isChinese ? "服务器：" : "Server: ") + (server == null ? "local" : server.ip));
            details.add((Config.isChinese ? "资源包：" : "Pack: ") + shorten(packet.url(), 96));
            if (!packet.hash().isEmpty()) details.add("SHA-1: " + shorten(packet.hash(), 64));
            if (packet.required()) {
                details.add(Config.isChinese ? "该资源包为服务器强制要求，拒绝后可能被踢出。" : "This pack is required; declining may disconnect you.");
            }
            client.setScreen(new ConfirmationDialogScreen(client.screen,
                    Config.isChinese ? "服务器请求资源包" : "Server Resource Pack",
                    Config.isChinese
                            ? "服务器请求加载资源包，恶意字体可能触发 Minecraft2Shell 远程代码执行漏洞，请确认来源可信。"
                            : "The server wants to load a resource pack. Malicious fonts may exploit Minecraft2Shell to run remote code. Only accept trusted packs.",
                    Config.isChinese ? "仅在信任该服务器时接受。" : "Accept only if you trust this server.",
                    Config.isChinese ? "拒绝" : "Decline", Config.isChinese ? "接受" : "Accept", details,
                    approved -> {
                        pvp_utils$pending = null;
                        if (!approved) {
                            connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.DECLINED));
                            return;
                        }
                        try {
                            client.getDownloadedPackSource().pushPack(packet.id(), URI.create(packet.url()).toURL(), packet.hash());
                        } catch (Exception error) {
                            connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.INVALID_URL));
                        }
                    }));
        });
    }

    @Unique
    private static String shorten(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
