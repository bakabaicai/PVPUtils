package com.pvp_utils.mixin.client;

import com.pvp_utils.client.render.world.WorldTransition;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class WorldTransitionSpawnMixin {
    @Inject(method = {"handleLogin", "handleRespawn"}, at = @At("RETURN"))
    private void pvp_utils$expandAfterSpawn(CallbackInfo ci) {
        WorldTransition.onPlayerSpawn();
    }
}
