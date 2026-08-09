package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Always-on progress bars for active Material Goals — the Goal screen is for managing them, this is for glancing at them. */
public class MaterialGoalHud {

    private static final int BAR_W = 180;
    private static final int BAR_H = 12;
    private static final int ROW_H = BAR_H + 4;

    private static boolean dragging    = false;
    private static double  dragOffsetX = 0;
    private static double  dragOffsetY = 0;

    @SuppressWarnings("deprecation")
    public static void init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "material_goal_hud"), MaterialGoalHud::render);
    }

    /** Common shape for a single HUD row, whichever goal category it came from — see
     *  {@link StatGoalTracker} for why Stat Goals need their own category alongside Material Goals'
     *  chain/tier-based one instead of being shoehorned into that model. */
    private record HudRow(String label, double fraction) {}

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker renderTickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.materialGoalsHudEnabled) return;
        if (cfg.materialGoals.isEmpty() && cfg.statGoals.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        List<MaterialGoalTracker.Progress> materialProgress = MaterialGoalTracker.computeAll(mc);
        List<StatGoalTracker.Progress> statProgress = StatGoalTracker.computeAll();
        if (materialProgress.isEmpty() && statProgress.isEmpty()) return;

        var tr = mc.font;
        float scale = cfg.materialGoalsHudScale <= 0 ? 1.0f : cfg.materialGoalsHudScale;
        int padX = 5, padY = 4;

        List<HudRow> rows = new java.util.ArrayList<>();
        for (var p : materialProgress) {
            String label = p.chain().id() + " (" + p.tier().id() + "): "
                + fmt(p.currentInTier()) + "/" + fmt(p.targetInTier());
            rows.add(new HudRow(label, p.fraction()));
        }
        for (var p : statProgress) {
            String label = p.goal().statKey() + ": " + fmt(p.current()) + "/" + fmt(p.goal().targetAmount());
            rows.add(new HudRow(label, p.fraction()));
        }

        int innerW = BAR_W;
        for (var row : rows) innerW = Math.max(innerW, tr.getWidth(row.label()));
        int boxW = innerW + padX * 2;
        int boxH = ROW_H * rows.size() + padY * 2 + tr.fontHeight * rows.size();
        int scaledW = (int) (boxW * scale);
        int scaledH = (int) (boxH * scale);

        if (cfg.hudEditMode && mc.screen == null) {
            long    win  = mc.getWindow().getHandle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getScaleFactor();
            int     mx   = (int) (mc.mouseHandler.getX() / sc);
            int     my   = (int) (mc.mouseHandler.getY() / sc);

            boolean over = mx >= cfg.materialGoalsHudX && mx <= cfg.materialGoalsHudX + scaledW
                        && my >= cfg.materialGoalsHudY && my <= cfg.materialGoalsHudY + scaledH;

            if (down && (over || dragging)) {
                if (!dragging) {
                    dragOffsetX = mx - cfg.materialGoalsHudX;
                    dragOffsetY = my - cfg.materialGoalsHudY;
                    dragging    = true;
                }
                int sw = mc.getWindow().getScaledWidth();
                int sh = mc.getWindow().getScaledHeight();
                cfg.materialGoalsHudX = Math.max(0, Math.min(sw - scaledW, (int) (mx - dragOffsetX)));
                cfg.materialGoalsHudY = Math.max(0, Math.min(sh - scaledH, (int) (my - dragOffsetY)));
            } else if (!down && dragging) {
                dragging = false;
                SBAdditionsConfig.save();
            }
        }

        // Render at local (0,0)-relative coordinates under a translate+scale transform, so the
        // whole box — including text — scales uniformly instead of just the pixel constants.
        ctx.pose().pushMatrix();
        ctx.pose().translate(cfg.materialGoalsHudX, cfg.materialGoalsHudY);
        ctx.pose().scale(scale);

        ctx.fill(0, 0, boxW, boxH, 0x90000000);

        int rowY = padY;
        for (var row : rows) {
            String label = row.label() + " (" + (int) (row.fraction() * 100) + "%)";
            ctx.text(tr, label, padX, rowY, 0xFFFFFFFF, true);
            rowY += tr.fontHeight + 1;

            int barX = padX;
            int barY = rowY;
            ctx.fill(barX, barY, barX + BAR_W, barY + BAR_H, 0xFF202020);
            int fillW = (int) (BAR_W * row.fraction());
            int barColor = row.fraction() >= 1.0 ? 0xFF55CC55 : 0xFF3388CC;
            if (fillW > 0) ctx.fill(barX, barY, barX + fillW, barY + BAR_H, barColor);
            rowY += BAR_H + 3;
        }

        ctx.pose().popMatrix();
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }
}
