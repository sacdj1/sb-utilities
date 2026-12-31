package com.example.sbadditions.modules;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;

/**
 * Shared "nearby threat direction" arrow indicator — a small, smoothly-rotated triangle drawn
 * around the crosshair pointing toward a target. Optionally accounts for both yaw AND pitch
 * (relative to where you're actually looking, not just a flat compass) — see draw()'s own
 * pitchAware parameter. Used by CreeperWarning and AngryMobWarning so the two features don't
 * duplicate the same math.
 */
final class DirectionArrow {
    private DirectionArrow() {}

    /** @param pitchAware  true (the default, matches the original behavior): the arrow accounts
     *  for both yaw AND pitch, so tilting your view up/down changes the arrow the same way turning
     *  left/right does — a target above your current view point tilts the arrow upward even if
     *  it's directly ahead of you horizontally. false: a "flat compass" instead — the arrow's
     *  rotation is driven purely by how far you'd need to turn left/right (yaw only), completely
     *  ignoring the target's actual height relative to you. Some players find the pitch-aware
     *  version harder to read at a glance (the arrow can point "up"/"down" for a target that's
     *  really just slightly above/below eye level but far away); the flat version trades that
     *  precision for a simpler, more predictable left/right-only indicator. */
    static void draw(DrawContext ctx, MinecraftClient mc, Entity target, int radius, int color, boolean pitchAware) {
        double dx = target.getX() - mc.player.getX();
        double dz = target.getZ() - mc.player.getZ();

        double yawToTarget = Math.toDegrees(Math.atan2(-dx, dz));
        double relativeYaw = MathHelper.wrapDegrees(yawToTarget - mc.player.getYaw());

        double angleRad;
        if (pitchAware) {
            double dy = (target.getY() + target.getHeight() / 2.0) - mc.player.getEyeY();
            double horizDist = Math.sqrt(dx * dx + dz * dz);
            // Same sign convention as vanilla pitch (down = positive): a target below eye level
            // needs a positive pitch to look directly at it.
            double pitchToTarget = Math.toDegrees(Math.atan2(-dy, horizDist));
            double relativePitch = MathHelper.wrapDegrees(pitchToTarget - mc.player.getPitch());
            // Treat (relativeYaw, relativePitch) as a flat 2D offset from screen center — not a
            // mathematically perfect projection at extreme angles, but a good, simple
            // approximation for a rough "which way to turn/tilt" indicator.
            angleRad = Math.atan2(relativeYaw, -relativePitch);
        } else {
            // Flat compass: rotation is a direct function of yaw delta alone, target height never
            // enters into it at all — 0 = dead ahead (arrow points up), positive = target's to the
            // right (arrow rotates clockwise), matching the same rotation convention as the
            // pitch-aware branch above so drawTriangle's own "points up before rotation" shape
            // behaves identically either way.
            angleRad = Math.toRadians(relativeYaw);
        }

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
