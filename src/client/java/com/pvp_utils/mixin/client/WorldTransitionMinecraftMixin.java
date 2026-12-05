package com.pvp_utils.mixin.client;

import com.pvp_utils.client.render.world.WorldTransition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class WorldTransitionMinecraftMixin {
    @Inject(method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V", at = @At("HEAD"))
    private void pvp_utils$prepareWorldEntry(ClientLevel level, boolean stopSounds, CallbackInfo ci) {
        WorldTransition.onLevelChanged(level);
    }

    @Inject(method = "setScreen", at = @At("TAIL"))
    private void pvp_utils$trackTransitionScreen(Screen screen, CallbackInfo ci) {
        WorldTransition.onScreenChanged(Minecraft.getInstance().screen);
    }

    @Inject(method = "runTick", at = @At("HEAD"))
    private void pvp_utils$updateTransition(boolean advanceGameTime, CallbackInfo ci) {
        WorldTransition.update();
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$lockTransitionActions(CallbackInfo ci) {
        if (WorldTransition.blocksInput()) {
            KeyMapping.releaseAll();
            ci.cancel();
        }
    }
}
