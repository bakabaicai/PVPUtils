package com.pvp_utils.mixin.client;

import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public interface WorldTransitionPacketAccessor {
    @Accessor("listener")
    PacketListener pvp_utils$listener();

    @Accessor("packet")
    Packet<?> pvp_utils$packet();
}
