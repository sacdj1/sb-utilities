package com.example.sbadditions.modules;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;

/**
 * Shared "nearby threat direction" arrow indicator — a small, smoothly-rotated triangle drawn
 * around the crosshair pointing toward a target. Accounts for both yaw AND pitch (relative to
 * where you're actually looking, not just a flat compass), so tilting your view up/down changes
 * the arrow the same way turning left/right does — a target above your current view point tilts
 * the arrow upward even if it's directly ahead of you horizontally. Used by CreeperWarning and
 * AngryMobWarning so the two features don't duplicate the same math.
 */
final class DirectionArrow {
    private DirectionArrow() {}

    static void draw(DrawContext ctx, MinecraftClient mc, Entity target, int radius, int color) {
        double dx = target.getX() - mc.player.getX();
        double dy = (target.getY() + target.getHeight() / 2.0) - mc.player.getEyeY();
        double dz = target.getZ() - mc.player.getZ();
        double horizDist = Math.sqrt(dx * dx + dz * dz);

        double yawToTarget = Math.toDegrees(Math.atan2(-dx, dz));
        double relativeYaw = MathHelper.wrapDegrees(yawToTarget - mc.player.getYaw());

        // Same sign convention as vanilla pitch (down = positive): a target below eye level needs
        // a positive pitch to look directly at it.
        double pitchToTarget = Math.toDegrees(Math.atan2(-dy, horizDist));
        double relativePitch = MathHelper.wrapDegrees(pitchToTarget - mc.player.getPitch());

        // Treat (relativeYaw, relativePitch) as a flat 2D offset from screen center — not a
        // mathematically perfect projection at extreme angles, but a good, simple approximation
        // for a rough "which way to turn/tilt" indicator.
        double angleRad = Math.atan2(relativeYaw, -relativePitch);

        int cx = mc.getWindow().getScaledWidth() / 2;
        int cy = mc.getWindow().getScaledHeight() / 2;
        int px = cx + (int) Math.round(Math.sin(angleRad) * radius);
        int py = cy - (int) Math.round(Math.cos(angleRad) * radius);

        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(px, py);
        ctx.getMatrices().rotate((float) angleRad);
        drawTriangle(ctx, color);
        ctx.getMatrices().popMatrix();
    }

    /** A small upward-pointing (before rotation) triangle approximated by stacked horizontal
     *  strips — real triangle geometry would need a custom VertexConsumer in GUI space, this gets
     *  a smoothly-rotatable arrow shape out of DrawContext's plain fill() instead. */
    private static void drawTriangle(DrawContext ctx, int color) {
        int halfBase = 5;
        int height = 9;
        int strips = 6;
        for (int i = 0; i < strips; i++) {
            float t = i / (float) (strips - 1); // 0 at tip, 1 at base
            int y = (int) Math.round(-height / 2.0 + t * height);
            int w = Math.max(1, (int) Math.round(1 + t * (halfBase * 2 - 1)));
            ctx.fill(-w / 2, y, w - w / 2, y + 2, color);
        }
    }
}
