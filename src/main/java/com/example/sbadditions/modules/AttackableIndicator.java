package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.network.chat.Component;

/**
 * A small marker drawn just below the crosshair whenever whatever's currently under it
 * ({@code mc.crosshairPickEntity}, the same entity vanilla itself would swing at) is a live,
 * attackable target — purely informational, same spirit as Block Highlight or Mob Hitbox: it never
 * touches your aim or your attack, it just makes something already true (you're on a valid target)
 * easier to notice at a glance. A small triangle by default; optionally a text label instead.
 * <p>
 * Skips fully invisible entities by default — otherwise this becomes an unintended way to detect
 * invisible mobs/players that shouldn't be detectable at all, which isn't the point. Charged
 * creepers are the one exception (vanilla already shows their glow outline while invisible, so
 * they're not really "hidden" the same way). {@link SBAdditionsConfig#attackableIndicatorShowInvisible}
 * restores the old behavior for anyone who wants it back.
 */
public class AttackableIndicator {

    public static void init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "attackable_indicator"), AttackableIndicator::render);
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.attackableIndicatorEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;

        Entity target = mc.crosshairPickEntity;
        if (!(target instanceof LivingEntity living) || living.isDeadOrDying() || !target.isAttackable()) return;

        if (!cfg.attackableIndicatorShowInvisible && target.isInvisibleTo(mc.player)
                && !(target instanceof Creeper creeper && creeper.isPowered())) return;

        // NOTE: this 26.1 build doesn't yet have CrosshairCenterMixin/centerCrosshairEnabled ported
        // (Window has no public framebuffer-size accessor here to compute the same sub-pixel-precise
        // true center with), so attackableIndicatorMatchCrosshair currently has no distinct effect —
        // both branches use the same plain scaled-center math until that gets ported too.
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2 + cfg.attackableIndicatorOffsetY;
        int color = (cfg.attackableIndicatorAlpha << 24) | (cfg.attackableIndicatorColorR << 16)
            | (cfg.attackableIndicatorColorG << 8) | cfg.attackableIndicatorColorB;

        if (cfg.attackableIndicatorUseText) {
            float scale = cfg.attackableIndicatorTextScale <= 0 ? 1.0f : cfg.attackableIndicatorTextScale;
            ctx.pose().pushMatrix();
            ctx.pose().translate(cx, cy);
            ctx.pose().scale(scale);
            ctx.centeredText(mc.font, Component.literal(cfg.attackableIndicatorText), 0, 0, color);
            ctx.pose().popMatrix();
        } else {
            drawDownTriangle(ctx, cx, cy, cfg.attackableIndicatorSize, color);
        }
    }

    /** A small solid downward-pointing triangle (▼) centered on {@code cx} — same stacked-band
     *  technique as the Wind HUD's sideways chevrons, just tapering vertically to a point instead. */
    private static void drawDownTriangle(GuiGraphicsExtractor ctx, int cx, int y, int size, int color) {
        for (int row = 0; row <= size; row++) {
            int width = size - row; // full width at the top row, narrowing to a point at the bottom
            if (width <= 0) continue;
            int halfW = width / 2;
            ctx.fill(cx - halfW, y + row, cx + halfW + (width % 2), y + row + 1, color);
        }
    }
}
