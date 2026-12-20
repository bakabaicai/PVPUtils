package com.pvp_utils.client.render.world;

import com.pvp_utils.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoPrimitives;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class TargetEspRenderer {
    private static final long TARGET_LIFETIME_MILLIS = 3000L;
    private static final float HALO_RADIUS = 0.55f;
    private static final int HALO_SEGMENTS = 64;
    private static final int HALO_GRADIENT_STEPS = 16;
    private static final float HALO_TOP_ALPHA = 0.75f;
    private static final double HALO_PHASE_DIVISOR = 200.0;
    private static Player target;
    private static long lastAttackMillis;

    private TargetEspRenderer() {
    }

    public static void onAttack(Entity entity) {
        if (!Config.targetEsp || !(entity instanceof Player player)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (player == minecraft.player) {
            return;
        }
        target = player;
        lastAttackMillis = System.currentTimeMillis();
    }

    public static void render(float partialTick) {
        if (!Config.targetEsp) {
            target = null;
            return;
        }
        Player value = activeTarget();
        if (value == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || value.level() != minecraft.level || value.isRemoved()) {
            target = null;
            return;
        }
        long now = System.currentTimeMillis();
        double centerX = value.xOld + (value.getX() - value.xOld) * partialTick;
        double centerY = value.yOld + (value.getY() - value.yOld) * partialTick
                + Math.sin(now / HALO_PHASE_DIVISOR) + 1.0;
        double centerZ = value.zOld + (value.getZ() - value.zOld) * partialTick;
        double bottomY = centerY - Math.cos(now / HALO_PHASE_DIVISOR) / 2.0;
        int red = Config.targetEspRed & 0xFF;
        int green = Config.targetEspGreen & 0xFF;
        int blue = Config.targetEspBlue & 0xFF;
        float topAlpha = HALO_TOP_ALPHA * (Config.targetEspAlpha & 0xFF);
        Gizmos.addGizmo((primitives, tickDelta) -> emitHalo(primitives, centerX, centerY, bottomY, centerZ, red, green, blue, topAlpha));
    }

    private static void emitHalo(GizmoPrimitives primitives, double centerX, double centerY, double bottomY,
                                 double centerZ, int red, int green, int blue, float topAlpha) {
        for (int segment = 0; segment < HALO_SEGMENTS; segment++) {
            double angle0 = Math.PI * 2.0 * segment / HALO_SEGMENTS;
            double angle1 = Math.PI * 2.0 * (segment + 1) / HALO_SEGMENTS;
            double x0 = centerX + HALO_RADIUS * Math.cos(angle0);
            double z0 = centerZ + HALO_RADIUS * Math.sin(angle0);
            double x1 = centerX + HALO_RADIUS * Math.cos(angle1);
            double z1 = centerZ + HALO_RADIUS * Math.sin(angle1);
            for (int step = 0; step < HALO_GRADIENT_STEPS; step++) {
                float t0 = step / (float) HALO_GRADIENT_STEPS;
                float t1 = (step + 1) / (float) HALO_GRADIENT_STEPS;
                double y0 = bottomY + (centerY - bottomY) * t0;
                double y1 = bottomY + (centerY - bottomY) * t1;
                float middle = (t0 + t1) * 0.5f;
                int alpha = Math.round(topAlpha * middle);
                int color = (alpha << 24) | (red << 16) | (green << 8) | blue;
                Vec3 bottom0 = new Vec3(x0, y0, z0);
                Vec3 bottom1 = new Vec3(x1, y0, z1);
                Vec3 top1 = new Vec3(x1, y1, z1);
                Vec3 top0 = new Vec3(x0, y1, z0);
                primitives.addQuad(bottom0, bottom1, top1, top0, color);
                primitives.addQuad(top0, top1, bottom1, bottom0, color);
            }
        }
    }

    private static Player activeTarget() {
        Player value = target;
        if (value == null) {
            return null;
        }
        if (!value.isAlive() || System.currentTimeMillis() - lastAttackMillis > TARGET_LIFETIME_MILLIS) {
            target = null;
            return null;
        }
        return value;
    }
}
