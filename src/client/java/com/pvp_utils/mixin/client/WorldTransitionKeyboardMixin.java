package com.pvp_utils.mixin.client;

import com.pvp_utils.client.render.world.WorldTransition;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class WorldTransitionKeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$lockTransitionKeyboard(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (WorldTransition.blocksInput()) {
            if (event.key() == GLFW.GLFW_KEY_ESCAPE && action == GLFW.GLFW_PRESS) {
                WorldTransition.abort();
            } else {
                ci.cancel();
            }
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$lockTransitionText(long window, CharacterEvent event, CallbackInfo ci) {
        if (WorldTransition.blocksInput()) {
            ci.cancel();
        }
    }
}
