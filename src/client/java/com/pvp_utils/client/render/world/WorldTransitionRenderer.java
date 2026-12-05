package com.pvp_utils.client.render.world;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.pvp_utils.PVPUtils;
import com.pvp_utils.client.modules.impl.Render.motionblur.ManagedUniformBuffer;
import com.pvp_utils.mixin.client.PostChainAccessor;
import com.pvp_utils.mixin.client.PostPassAccessor;
import com.pvp_utils.mixin.client.ShaderManagerAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class WorldTransitionRenderer {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath("pvp_utils", "world_transition");
    private static final String UNIFORM = "WorldTransitionUniforms";
    private static final ManagedUniformBuffer.Ring uniforms = new ManagedUniformBuffer.Ring(UNIFORM, 144, 3);
    private static final Matrix4f inverseViewProjection = new Matrix4f();
    private static Vec3 cameraPosition = Vec3.ZERO;
    private static ShaderManager.CompilationCache failedCache;
    private static boolean available;

    private WorldTransitionRenderer() {
    }

    public static void beginFrame(Camera camera, Matrix4f modelView, Matrix4f projection) {
        WorldTransition.beginFrame(camera);
        if (WorldTransition.isActive()) {
            cameraPosition = camera.position();
            inverseViewProjection.set(projection).mul(modelView).invert();
        }
    }

    public static void addToFrame(FrameGraphBuilder frameGraph, LevelTargetBundle targets) {
        if (!WorldTransition.isActive()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        ShaderManager.CompilationCache cache = ((ShaderManagerAccessor) client.getShaderManager()).getCompilationCache();
        if (cache == null || cache == failedCache) {
            WorldTransition.abort();
            return;
        }
        try {
            PostChain chain = cache.getOrLoadPostChain(EFFECT, LevelTargetBundle.MAIN_TARGETS);
            var passes = ((PostChainAccessor) chain).getPasses();
            if (passes.isEmpty()) {
                throw new IllegalStateException("World transition effect has no passes");
            }
            var buffers = ((PostPassAccessor) passes.getFirst()).getCustomUniforms();
            if (!buffers.containsKey(UNIFORM)) {
                throw new IllegalStateException("World transition uniforms are missing");
            }
            GpuBuffer buffer = uniforms.putNext(chain, buffers, UNIFORM);
            Vec3 offset = cameraPosition.subtract(WorldTransition.origin());
            Vec3 previous = WorldTransition.previousOriginOffset();
            try (GpuBuffer.MappedView view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, false, true)) {
                Std140Builder.intoBuffer(view.data())
                        .putMat4f(inverseViewProjection)
                        .putVec4(wrap(cameraPosition.x), wrap(cameraPosition.y), wrap(cameraPosition.z), 0.0f)
                        .putVec4((float) offset.x, (float) offset.y, (float) offset.z, 0.0f)
                        .putVec4(WorldTransition.elapsed(), WorldTransition.mode(), WorldTransition.radius(), 0.0f)
                        .putVec4((float) previous.x, (float) previous.y, (float) previous.z, WorldTransition.previousElapsed())
                        .putVec4(WorldTransition.previousRadius(), 0.0f, 0.0f, 0.0f);
            }
            chain.addToFrame(frameGraph, client.getMainRenderTarget().width, client.getMainRenderTarget().height, targets);
            available = true;
            failedCache = null;
            WorldTransition.onEffectScheduled();
        } catch (Exception exception) {
            available = false;
            failedCache = cache;
            uniforms.reset();
            WorldTransition.abort();
            PVPUtils.LOGGER.error("Unable to prepare world transition effect; using normal world switching", exception);
        }
    }

    public static boolean isAvailable() {
        return available;
    }

    public static void close() {
        uniforms.reset();
        available = false;
        failedCache = null;
    }

    private static float wrap(double coordinate) {
        return (float) (coordinate - Math.floor(coordinate / 1024.0) * 1024.0);
    }
}
