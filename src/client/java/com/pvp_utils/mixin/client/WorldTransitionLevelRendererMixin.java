package com.pvp_utils.mixin.client;

import com.pvp_utils.client.render.world.WorldTransition;
import com.pvp_utils.client.render.world.WorldTransitionRenderer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
public class WorldTransitionLevelRendererMixin {
    @Shadow @Final private LevelTargetBundle targets;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void pvp_utils$beginTransitionFrame(GraphicsResourceAllocator allocator, DeltaTracker deltaTracker,
                                               boolean outline, Camera camera, Matrix4f modelView, Matrix4f projection,
                                               Matrix4f frustum, GpuBufferSlice fog, Vector4f fogColor,
                                               boolean sky, CallbackInfo ci) {
        WorldTransitionRenderer.beginFrame(camera, modelView, projection);
    }

    @Inject(method = "addLateDebugPass", at = @At("HEAD"))
    private void pvp_utils$addTransitionPass(FrameGraphBuilder frameGraph, CameraRenderState camera,
                                            GpuBufferSlice fog, Matrix4f modelView, CallbackInfo ci) {
        WorldTransitionRenderer.addToFrame(frameGraph, targets);
    }

    @Inject(method = "prepareChunkRenders", at = @At("RETURN"))
    private void pvp_utils$observeTerrain(CallbackInfoReturnable<ChunkSectionsToRender> cir) {
        for (var draws : cir.getReturnValue().drawsPerLayer().values()) {
            if (!draws.isEmpty()) {
                WorldTransition.markTerrainVisible();
                return;
            }
        }
    }
}
