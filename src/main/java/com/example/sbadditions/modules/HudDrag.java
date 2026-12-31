package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.lwjgl.glfw.GLFW;

/**
 * Shared HUD Edit Mode dragging for simple single-box HUD elements (Attackable Indicator, Status
 * Toast, Teleport Guard banner, Deploy Assist indicator). One element can be dragged at a time;
 * saves on release. Positions are GUI-scaled pixels; -1 in a config X/Y means "default position".
 */
final class HudDrag {
    private HudDrag() {}

    private static String dragging = null;
    private static int offX, offY;

    /** True while HUD Edit Mode is on and no screen is open — elements should show a preview then. */
    static boolean editing() {
        return SBAdditionsConfig.INSTANCE.hudEditMode && Minecraft.getInstance().gui.screen() == null;
    }

    /** Handles dragging of the box (x,y,w,h) and draws its edit outline. Returns the new {x, y}
     *  while this element is being dragged, otherwise null. */
    static int[] handle(GuiGraphicsExtractor ctx, String id, int x, int y, int w, int h) {
        if (!editing()) { if (id.equals(dragging)) dragging = null; return null; }
        Minecraft mc = Minecraft.getInstance();
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

        double sc = mc.getWindow().getGuiScale();
        int mx = (int) (mc.mouseHandler.xpos() / sc);
        int my = (int) (mc.mouseHandler.ypos() / sc);
        boolean down = GLFW.glfwGetMouseButton(mc.getWindow().handle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean over = mx >= x && mx <= x + w && my >= y && my <= y + h;

        if (cfg.hudBorderEnabled) {
            int border = (id.equals(dragging) ? 0xFF000000 : 0x80000000) | (cfg.hudBorderColor & 0xFFFFFF);
            ctx.fill(x - 1, y - 1, x + w + 1, y, border);
            ctx.fill(x - 1, y + h, x + w + 1, y + h + 1, border);
            ctx.fill(x - 1, y, x, y + h, border);
            ctx.fill(x + w, y, x + w + 1, y + h, border);
        }

        if (dragging == null && down && over) {
            dragging = id;
            offX = mx - x;
            offY = my - y;
        }
        if (!id.equals(dragging)) return null;
        if (!down) {
            dragging = null;
            SBAdditionsConfig.save();
            return null;
        }
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        return new int[] { Math.max(0, Math.min(sw - w, mx - offX)), Math.max(0, Math.min(sh - h, my - offY)) };
    }
}
