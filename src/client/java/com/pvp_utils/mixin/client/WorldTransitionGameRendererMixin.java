package com.pvp_utils.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.pvp_utils.client.render.world.WorldTransition;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class WorldTransitionGameRendererMixin {
    @Shadow @Final private GuiRenderState guiRenderState;

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$hideHandDuringReconstruction(CallbackInfo ci) {
        if (WorldTransition.hideHand()) {
            ci.cancel();
        }
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"))
    private void pvp_utils$hideTransitionHud(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                            Operation<Void> original) {
        if (!WorldTransition.hideInterface()) {
            original.call(gui, graphics, deltaTracker);
        }
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"))
    private void pvp_utils$hideAllTransitionUi(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        if (WorldTransition.hideInterface()) {
            guiRenderState.reset();
            Minecraft client = Minecraft.getInstance();
            GuiGraphics graphics = new GuiGraphics(client, guiRenderState, 0, 0);
            if (WorldTransition.needsBlackBackground()) {
                graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xFF000000);
            }
            if (!client.options.hideGui) {
                ((WorldTransitionGuiInvoker) client.gui).pvp_utils$renderTransitionTitle(graphics, deltaTracker);
            }
        }
    }
}
