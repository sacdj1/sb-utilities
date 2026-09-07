package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;

/**
 * A small triangular marker drawn just below the crosshair whenever whatever's currently under it
 * ({@code mc.targetedEntity}, the same entity vanilla itself would swing at) is a live, attackable
 * target — purely informational, same spirit as Block Highlight or Mob Hitbox: it never touches
 * your aim or your attack, it just makes something already true (you're on a valid target) easier
 * to notice at a glance.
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

        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2 + cfg.attackableIndicatorOffsetY;
        int size = cfg.attackableIndicatorSize;
        int color = (cfg.attackableIndicatorAlpha << 24) | (cfg.attackableIndicatorColorR << 16)
            | (cfg.attackableIndicatorColorG << 8) | cfg.attackableIndicatorColorB;

        drawDownTriangle(ctx, cx, cy, size, color);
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
