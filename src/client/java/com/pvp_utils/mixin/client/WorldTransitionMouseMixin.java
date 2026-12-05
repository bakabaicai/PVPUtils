package com.pvp_utils.mixin.client;

import com.pvp_utils.client.render.world.WorldTransition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.util.SmoothDouble;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class WorldTransitionMouseMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Shadow private boolean isLeftPressed;
    @Shadow private boolean isMiddlePressed;
    @Shadow private boolean isRightPressed;
    @Shadow private MouseButtonInfo activeButton;
    @Shadow @Final private SmoothDouble smoothTurnX;
    @Shadow @Final private SmoothDouble smoothTurnY;
    @Unique private boolean pvp_utils$cursorHidden;
    @Unique private int pvp_utils$previousCursorMode;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$lockTransitionButtons(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
        if (WorldTransition.blocksInput()) {
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$lockTransitionScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (WorldTransition.blocksInput()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
    private void pvp_utils$discardTransitionMouseMotion(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        boolean blocked = WorldTransition.blocksInput();
        long window = client.getWindow().handle();
        if (blocked && !client.mouseHandler.isMouseGrabbed()) {
            if (!pvp_utils$cursorHidden) {
                pvp_utils$previousCursorMode = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
                pvp_utils$cursorHidden = true;
            }
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
        } else if (pvp_utils$cursorHidden) {
            if (GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR) == GLFW.GLFW_CURSOR_HIDDEN) {
                GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR,
                        client.mouseHandler.isMouseGrabbed() ? GLFW.GLFW_CURSOR_DISABLED : pvp_utils$previousCursorMode);
            }
            pvp_utils$cursorHidden = false;
        }
        if (blocked) {
            accumulatedDX = 0.0;
            accumulatedDY = 0.0;
            isLeftPressed = false;
            isMiddlePressed = false;
            isRightPressed = false;
            activeButton = null;
            smoothTurnX.reset();
            smoothTurnY.reset();
        }
    }
}
