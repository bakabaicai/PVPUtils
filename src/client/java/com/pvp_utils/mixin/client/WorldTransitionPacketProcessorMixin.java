package com.pvp_utils.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.pvp_utils.client.render.world.WorldTransition;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Queue;

@Mixin(PacketProcessor.class)
public class WorldTransitionPacketProcessorMixin {
    @WrapOperation(method = "processQueuedPackets", at = @At(value = "INVOKE", target = "Ljava/util/Queue;isEmpty()Z"))
    private boolean pvp_utils$pauseWorldSwitch(Queue<?> queue, Operation<Boolean> original) {
        if (original.call(queue)) {
            return true;
        }
        if ((Object) this != Minecraft.getInstance().packetProcessor()) {
            return false;
        }
        return queue.peek() instanceof WorldTransitionPacketAccessor next
                && WorldTransition.pauseBefore(next.pvp_utils$listener(), next.pvp_utils$packet());
    }
}
