package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Two small, independently-toggleable HUD widgets built around vanilla's item-cooldown system
 * (the same one SkyBlock items like the Artisanal/Runaan's Bow use for their ability cooldown):
 * <ul>
 *   <li><b>Held Item HUD</b> — draws the currently-held item near the crosshair with the exact
 *   same white top-down "wipe" overlay vanilla draws over a cooling-down hotbar slot, so it's
 *   readable without glancing down at the hotbar.</li>
 *   <li><b>Cooldown Timers HUD</b> — a draggable text list of EVERY item currently on cooldown
 *   (not just the held one) with its remaining time, e.g. "Runaan's Bow: 2.3s".</li>
 * </ul>
 */
public class HeldItemHud {

    private static boolean itemDragging    = false;
    private static double  itemDragOffsetX = 0;
    private static double  itemDragOffsetY = 0;

    private static boolean timersDragging    = false;
    private static double  timersDragOffsetX = 0;
    private static double  timersDragOffsetY = 0;

    // ItemCooldownManager exposes isCoolingDown()/getCooldownProgress() per-stack, but nothing to
    // enumerate everything currently active — reflection into its private entries map is the only
    // way to build a "list every active cooldown" widget without needing a user-maintained watch
    // list of item patterns. Reflected once and cached, not per-frame.
    private static Field entriesField;
    private static boolean reflectionFailed = false;

    public static void init() {
        HudRenderCallback.EVENT.register(HeldItemHud::render);
    }

    private static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        if (cfg.heldItemHudEnabled) renderHeldItem(ctx, mc, cfg, tickCounter);
        if (cfg.cooldownTimersHudEnabled) renderCooldownTimers(ctx, mc, cfg);
    }

    private static void renderHeldItem(DrawContext ctx, MinecraftClient mc, SBAdditionsConfig cfg, RenderTickCounter tickCounter) {
        ItemStack stack = mc.player.getMainHandStack();
        if (stack.isEmpty()) return;

        float scale = cfg.heldItemHudScale <= 0 ? 1.0f : cfg.heldItemHudScale;
        int size = Math.round(16 * scale);

        if (cfg.heldItemHudX < 0 || cfg.heldItemHudY < 0) {
            cfg.heldItemHudX = mc.getWindow().getScaledWidth() / 2 - size / 2;
            cfg.heldItemHudY = mc.getWindow().getScaledHeight() / 2 + 20;
            SBAdditionsConfig.save();
        }

        if (cfg.hudEditMode && mc.currentScreen == null) {
            long    win  = mc.getWindow().getHandle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getScaleFactor();
            int     mx   = (int) (mc.mouse.getX() / sc);
            int     my   = (int) (mc.mouse.getY() / sc);

            boolean over = mx >= cfg.heldItemHudX && mx <= cfg.heldItemHudX + size
                        && my >= cfg.heldItemHudY && my <= cfg.heldItemHudY + size;

            if (down && (over || itemDragging)) {
                if (!itemDragging) {
                    itemDragOffsetX = mx - cfg.heldItemHudX;
                    itemDragOffsetY = my - cfg.heldItemHudY;
                    itemDragging    = true;
                }
                int sw = mc.getWindow().getScaledWidth();
                int sh = mc.getWindow().getScaledHeight();
                cfg.heldItemHudX = Math.max(0, Math.min(sw - size, (int) (mx - itemDragOffsetX)));
                cfg.heldItemHudY = Math.max(0, Math.min(sh - size, (int) (my - itemDragOffsetY)));
            } else if (!down && itemDragging) {
                itemDragging = false;
                SBAdditionsConfig.save();
            }
        }

        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(cfg.heldItemHudX, cfg.heldItemHudY);
        ctx.getMatrices().scale(scale);
        ctx.drawItem(stack, 0, 0);

        // Same formula as vanilla's DrawContext.drawCooldownProgress (private, hence reproduced
        // here): a semi-transparent white bar that wipes away top-down as the cooldown completes.
        float progress = mc.player.getItemCooldownManager().getCooldownProgress(stack, tickCounter.getTickProgress(true));
        if (progress > 0f) {
            int y1 = (int) Math.floor(16 * (1 - progress));
            int y2 = y1 + (int) Math.ceil(16 * progress);
            ctx.fill(0, y1, 16, y2, 0x7FFFFFFF);
        }
        ctx.getMatrices().popMatrix();
    }

    private static void renderCooldownTimers(DrawContext ctx, MinecraftClient mc, SBAdditionsConfig cfg) {
        List<String> lines = activeCooldownLines(mc);
        if (lines.isEmpty()) return;

        var tr = mc.textRenderer;
        float scale = cfg.cooldownTimersHudScale <= 0 ? 1.0f : cfg.cooldownTimersHudScale;
        int lineH = tr.fontHeight;
        int padX = 5, padY = 4;
        int innerW = 0;
        for (String l : lines) innerW = Math.max(innerW, tr.getWidth(l));
        int boxW = innerW + padX * 2;
        int boxH = lineH * lines.size() + padY * 2 + (lines.size() - 1) * 2;
        int scaledW = (int) (boxW * scale);
        int scaledH = (int) (boxH * scale);

        if (cfg.cooldownTimersHudX < 0 || cfg.cooldownTimersHudY < 0) {
            cfg.cooldownTimersHudX = mc.getWindow().getScaledWidth() / 2 - scaledW / 2;
            cfg.cooldownTimersHudY = mc.getWindow().getScaledHeight() / 2 + 45;
            SBAdditionsConfig.save();
        }

        if (cfg.hudEditMode && mc.currentScreen == null) {
            long    win  = mc.getWindow().getHandle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getScaleFactor();
            int     mx   = (int) (mc.mouse.getX() / sc);
            int     my   = (int) (mc.mouse.getY() / sc);

            boolean over = mx >= cfg.cooldownTimersHudX && mx <= cfg.cooldownTimersHudX + scaledW
                        && my >= cfg.cooldownTimersHudY && my <= cfg.cooldownTimersHudY + scaledH;

            if (down && (over || timersDragging)) {
                if (!timersDragging) {
                    timersDragOffsetX = mx - cfg.cooldownTimersHudX;
                    timersDragOffsetY = my - cfg.cooldownTimersHudY;
                    timersDragging    = true;
                }
                int sw = mc.getWindow().getScaledWidth();
                int sh = mc.getWindow().getScaledHeight();
                cfg.cooldownTimersHudX = Math.max(0, Math.min(sw - scaledW, (int) (mx - timersDragOffsetX)));
                cfg.cooldownTimersHudY = Math.max(0, Math.min(sh - scaledH, (int) (my - timersDragOffsetY)));
            } else if (!down && timersDragging) {
                timersDragging = false;
                SBAdditionsConfig.save();
            }
        }

        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(cfg.cooldownTimersHudX, cfg.cooldownTimersHudY);
        ctx.getMatrices().scale(scale);
        ctx.fill(0, 0, boxW, boxH, 0x90000000);
        for (int i = 0; i < lines.size(); i++) {
            ctx.drawText(tr, lines.get(i), padX, padY + (lineH + 2) * i, 0xFFFFFFFF, true);
        }
        ctx.getMatrices().popMatrix();
    }

    /** One "Item Name: X.Xs" line per currently-active cooldown, longest-remaining first. */
    @SuppressWarnings("unchecked")
    private static List<String> activeCooldownLines(MinecraftClient mc) {
        List<String> lines = new ArrayList<>();
        if (reflectionFailed) return lines;

        ItemCooldownManager mgr = mc.player.getItemCooldownManager();
        try {
            if (entriesField == null) {
                entriesField = ItemCooldownManager.class.getDeclaredField("entries");
                entriesField.setAccessible(true);
            }
            Map<Identifier, ?> entries = (Map<Identifier, ?>) entriesField.get(mgr);
            int currentTick = tickOf(mgr);
            record Active(String name, float remainingSec) {}
            List<Active> active = new ArrayList<>();
            for (var e : entries.entrySet()) {
                Object entry = e.getValue();
                int endTick = (int) entry.getClass().getMethod("endTick").invoke(entry);
                int remainingTicks = endTick - currentTick;
                if (remainingTicks <= 0) continue;
                Item item = Registries.ITEM.get(e.getKey());
                String name = item != null ? new ItemStack(item).getName().getString() : e.getKey().getPath();
                active.add(new Active(name, remainingTicks / 20f));
            }
            active.sort((a, b) -> Float.compare(b.remainingSec(), a.remainingSec()));
            for (Active a : active) lines.add(String.format("%s: %.1fs", a.name(), a.remainingSec()));
        } catch (ReflectiveOperationException | ClassCastException e) {
            reflectionFailed = true; // give up permanently rather than re-throwing every frame
        }
        return lines;
    }

    /** ItemCooldownManager's own tick counter is private too — reflected the same way, cached
     *  reuse of the class lookup avoided since this is only called while entries is non-empty. */
    private static int tickOf(ItemCooldownManager mgr) throws ReflectiveOperationException {
        Field f = ItemCooldownManager.class.getDeclaredField("tick");
        f.setAccessible(true);
        return f.getInt(mgr);
    }
}
