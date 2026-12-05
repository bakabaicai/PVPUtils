package com.pvp_utils.mixin.client;

import com.pvp_utils.client.render.world.WorldTransition;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public class WorldTransitionLocalPlayerMixin {
    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$freezeTransitionMovement(CallbackInfo ci) {
        if (WorldTransition.blocksInput()) {
            LocalPlayer player = (LocalPlayer) (Object) this;
            player.input.tick();
            player.input.keyPresses = Input.EMPTY;
            player.xxa = 0.0f;
            player.yya = 0.0f;
            player.zza = 0.0f;
            player.setJumping(false);
            player.setSprinting(false);
            player.setDeltaMovement(Vec3.ZERO);
            ci.cancel();
        }
    }
}
