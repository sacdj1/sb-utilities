package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;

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

    static void draw(GuiGraphicsExtractor ctx, Minecraft mc, Entity target, int radius, int color) {
        draw(ctx, mc, target, radius, color, true, 1.0f);
    }

    /** @param usePitch when false, reverts to the original yaw-only behavior (arrow rotates purely
     *                  around left/right direction, never tilting for a target above/below your
     *                  view) — an explicit opt-out for anyone who preferred that over the current
     *                  default of also accounting for pitch.
     *  @param sizeScale multiplier on the drawn triangle's dimensions — 1.0 = original size. Callers
     *                    that want a distance-dependent size just compute this themselves per call
     *                    (see AngryMobWarning) rather than this method knowing about distance at all. */
    static void draw(GuiGraphicsExtractor ctx, Minecraft mc, Entity target, int radius, int color, boolean usePitch, float sizeScale) {
        double dx = target.getX() - mc.player.getX();
        double dz = target.getZ() - mc.player.getZ();

        double yawToTarget = Math.toDegrees(Math.atan2(-dx, dz));
        double relativeYaw = Mth.wrapDegrees(yawToTarget - mc.player.getYRot());

        double angleRad;
        if (usePitch) {
            double dy = (target.getY() + target.getBbHeight() / 2.0) - mc.player.getEyeY();
            double horizDist = Math.sqrt(dx * dx + dz * dz);
            // Same sign convention as vanilla pitch (down = positive): a target below eye level
            // needs a positive pitch to look directly at it.
            double pitchToTarget = Math.toDegrees(Math.atan2(-dy, horizDist));
            double relativePitch = Mth.wrapDegrees(pitchToTarget - mc.player.getXRot());
            // Treat (relativeYaw, relativePitch) as a flat 2D offset from screen center — not a
            // mathematically perfect projection at extreme angles, but a good, simple approximation
            // for a rough "which way to turn/tilt" indicator.
            angleRad = Math.atan2(relativeYaw, -relativePitch);
        } else {
            angleRad = Math.toRadians(relativeYaw);
        }

        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        int px = cx + (int) Math.round(Math.sin(angleRad) * radius);
        int py = cy - (int) Math.round(Math.cos(angleRad) * radius);

        ctx.pose().pushMatrix();
        ctx.pose().translate(px, py);
        ctx.pose().rotate((float) angleRad);
        drawTriangle(ctx, color, sizeScale);
        ctx.pose().popMatrix();
    }

    /** A small upward-pointing (before rotation) triangle approximated by stacked horizontal
     *  strips — real triangle geometry would need a custom VertexConsumer in GUI space, this gets
     *  a smoothly-rotatable arrow shape out of GuiGraphicsExtractor's plain fill() instead. */
    private static void drawTriangle(GuiGraphicsExtractor ctx, int color, float sizeScale) {
        int halfBase = Math.max(1, Math.round(5 * sizeScale));
        int height = Math.max(2, Math.round(9 * sizeScale));
        int strips = 6;
        for (int i = 0; i < strips; i++) {
            float t = i / (float) (strips - 1); // 0 at tip, 1 at base
            int y = (int) Math.round(-height / 2.0 + t * height);
            int w = Math.max(1, (int) Math.round(1 + t * (halfBase * 2 - 1)));
            ctx.fill(-w / 2, y, w - w / 2, y + 2, color);
        }
    }
}
