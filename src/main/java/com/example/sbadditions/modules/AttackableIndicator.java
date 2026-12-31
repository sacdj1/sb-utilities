package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;

/**
 * A small marker drawn just below the crosshair whenever whatever's currently under it
 * ({@code mc.crosshairPickEntity}, the same entity vanilla itself would swing at) is a live,
 * attackable target — purely informational, same spirit as Block ESP or Mob ESP: it never touches
 * your aim or your attack, it just makes something already true (you're on a valid target) easier
 * to notice at a glance. A small triangle by default; optionally a text label instead.
 * <p>
 * Invisible targets are skipped unless something vanilla itself still shows gives them away —
 * see {@link #countsAsVisible} and the Attackable Indicator (X) settings page.
 */
public class AttackableIndicator {

    public static void init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "attackable_indicator"),
            AttackableIndicator::render);
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.attackableIndicatorEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        boolean preview = HudDrag.editing(); // HUD Edit Mode: always show so it can be moved
        Entity target = mc.crosshairPickEntity;
        boolean show = target instanceof LivingEntity living && !living.isDeadOrDying() && target.isAttackable()
            && (!target.isInvisibleTo(mc.player) || countsAsVisible(target, living, cfg));
        if (!show && !preview) return;

        int cx, cy;
        if (cfg.attackableIndicatorMatchCrosshair) {
            // True (unrounded) screen center — getGuiScaledWidth()/2 is an already-rounded int,
            // which can land a pixel off from where the crosshair itself actually sits. Center
            // Crosshair isn't ported to 26.2 yet, so this only matches vanilla's own crosshair
            // position when that happens to be the true center.
            float scaleFactor = (float) mc.getWindow().getGuiScale();
            float trueCenterX = (mc.getWindow().getWidth() / scaleFactor) / 2f;
            float trueCenterY = (mc.getWindow().getHeight() / scaleFactor) / 2f;
            cx = Math.round(trueCenterX);
            cy = Math.round(trueCenterY) + cfg.attackableIndicatorOffsetY;
        } else {
            cx = mc.getWindow().getGuiScaledWidth() / 2;
            cy = mc.getWindow().getGuiScaledHeight() / 2 + cfg.attackableIndicatorOffsetY;
        }
        int color = (cfg.attackableIndicatorAlpha << 24) | (cfg.attackableIndicatorColorR << 16)
            | (cfg.attackableIndicatorColorG << 8) | cfg.attackableIndicatorColorB;

        // Dragged position (HUD Edit Mode) overrides the crosshair-relative default; -1 = follow crosshair.
        float textScale = cfg.attackableIndicatorTextScale <= 0 ? 1.0f : cfg.attackableIndicatorTextScale;
        int boxW = cfg.attackableIndicatorUseText
            ? Math.max(2, Math.round(mc.font.width(cfg.attackableIndicatorText) * textScale))
            : Math.max(2, cfg.attackableIndicatorSize);
        int boxH = cfg.attackableIndicatorUseText ? Math.max(2, Math.round(mc.font.lineHeight * textScale)) : Math.max(2, cfg.attackableIndicatorSize);
        if (cfg.attackableIndicatorX >= 0) {
            cx = cfg.attackableIndicatorX + boxW / 2;
            cy = cfg.attackableIndicatorY;
        }
        int[] moved = HudDrag.handle(ctx, "attackable_indicator", cx - boxW / 2, cy, boxW, boxH);
        if (moved != null) {
            cfg.attackableIndicatorX = moved[0];
            cfg.attackableIndicatorY = moved[1];
            cx = moved[0] + boxW / 2;
            cy = moved[1];
        }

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

    /** Whether an invisible target still counts as visible, per the Attackable Indicator (X) page:
     *  show every invisible mob, or only ones vanilla still gives away — visible gear (armor or held
     *  items render even on invisible mobs), a charged creeper's glowing aura, or a glowing outline. */
    private static boolean countsAsVisible(Entity target, LivingEntity living, SBAdditionsConfig cfg) {
        if (cfg.attackableIndicatorShowInvisible) return true;
        if (cfg.attackableIndicatorChargedCreeperVisible && target instanceof Creeper creeper && creeper.isPowered()) return true;
        if (cfg.attackableIndicatorGlowingVisible && target.isCurrentlyGlowing()) return true;
        if (cfg.attackableIndicatorGearVisible) {
            for (EquipmentSlot slot : EquipmentSlot.VALUES) {
                if (!living.getItemBySlot(slot).isEmpty()) return true;
            }
        }
        return false;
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
