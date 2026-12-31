package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.text.Text;

/**
 * A small marker drawn just below the crosshair whenever whatever's currently under it
 * ({@code mc.targetedEntity}, the same entity vanilla itself would swing at) is a live, attackable
 * target — purely informational, same spirit as Block Highlight or Mob Hitbox: it never touches
 * your aim or your attack, it just makes something already true (you're on a valid target) easier
 * to notice at a glance. A small triangle by default; optionally a text label instead.
 * <p>
 * Skips fully invisible entities by default — otherwise this becomes an unintended way to detect
 * invisible mobs/players that shouldn't be detectable at all, which isn't the point. Charged
 * creepers are the one exception (vanilla already shows their glow outline while invisible, so
 * they're not really "hidden" the same way). {@link SBAdditionsConfig#attackableIndicatorShowInvisible}
 * restores the old behavior for anyone who wants it back.
 */
public class AttackableIndicator {

    public static void init() {
        HudRenderCallback.EVENT.register(AttackableIndicator::render);
    }

    private static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.attackableIndicatorEnabled) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        Entity target = mc.targetedEntity;
        if (!(target instanceof LivingEntity living) || living.isDead() || !target.isAttackable()) return;

        if (!cfg.attackableIndicatorShowInvisible && target.isInvisibleTo(mc.player)
                && !(target instanceof CreeperEntity creeper && creeper.isCharged())) return;

        int cx, cy;
        if (cfg.attackableIndicatorMatchCrosshair) {
            // Same true-center math as CrosshairCenterMixin — mc.getWindow().getScaledWidth()/2 is
            // an already-rounded int, which can land a pixel off from where the crosshair itself
            // (or CrosshairCenterMixin's fixed version of it) actually sits.
            float scaleFactor = (float) mc.getWindow().getScaleFactor();
            float trueCenterX = (mc.getWindow().getFramebufferWidth() / scaleFactor) / 2f;
            float trueCenterY = (mc.getWindow().getFramebufferHeight() / scaleFactor) / 2f;
            cx = Math.round(trueCenterX);
            cy = Math.round(trueCenterY) + cfg.attackableIndicatorOffsetY;
        } else {
            cx = mc.getWindow().getScaledWidth() / 2;
            cy = mc.getWindow().getScaledHeight() / 2 + cfg.attackableIndicatorOffsetY;
        }
        int color = (cfg.attackableIndicatorAlpha << 24) | (cfg.attackableIndicatorColorR << 16)
            | (cfg.attackableIndicatorColorG << 8) | cfg.attackableIndicatorColorB;

        if (cfg.attackableIndicatorUseText) {
            float scale = cfg.attackableIndicatorTextScale <= 0 ? 1.0f : cfg.attackableIndicatorTextScale;
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(cx, cy);
            ctx.getMatrices().scale(scale);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal(cfg.attackableIndicatorText), 0, 0, color);
            ctx.getMatrices().popMatrix();
        } else {
            drawDownTriangle(ctx, cx, cy, cfg.attackableIndicatorSize, color);
        }
    }

    /** A small solid downward-pointing triangle (▼) centered on {@code cx} — same stacked-band
     *  technique as the Wind HUD's sideways chevrons, just tapering vertically to a point instead. */
    private static void drawDownTriangle(DrawContext ctx, int cx, int y, int size, int color) {
        for (int row = 0; row <= size; row++) {
            int width = size - row; // full width at the top row, narrowing to a point at the bottom
            if (width <= 0) continue;
            int halfW = width / 2;
            ctx.fill(cx - halfW, y + row, cx + halfW + (width % 2), y + row + 1, color);
        }
    }
}
