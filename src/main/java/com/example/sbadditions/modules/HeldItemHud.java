package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.player.ItemCooldownManager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Three small, independently-toggleable HUD widgets built around vanilla's item-cooldown system
 * (the same one SkyBlock items like the Artisanal/Runaan's Bow use for their ability cooldown):
 * <ul>
 *   <li><b>Held Item HUD</b> — draws the currently-held item near the crosshair with the exact
 *   same white top-down "wipe" overlay vanilla draws over a cooling-down hotbar slot, so it's
 *   readable without glancing down at the hotbar.</li>
 *   <li><b>Cooldown Timers HUD</b> — a draggable text list of EVERY item currently on cooldown
 *   (not just the held one) with its remaining time, e.g. "Runaan's Bow: 2.3s".</li>
 *   <li><b>Cooldown Icons HUD</b> — same idea as Held Item HUD's wipe overlay, but as a row of
 *   icons for every on-cooldown item across the whole hotbar (and optionally the rest of the
 *   inventory too), not just whatever's currently held.</li>
 * </ul>
 */
public class HeldItemHud {

    private static boolean itemDragging    = false;
    private static double  itemDragOffsetX = 0;
    private static double  itemDragOffsetY = 0;

    private static boolean timersDragging    = false;
    private static double  timersDragOffsetX = 0;
    private static double  timersDragOffsetY = 0;

    private static boolean iconsDragging    = false;
    private static double  iconsDragOffsetX = 0;
    private static double  iconsDragOffsetY = 0;

    // ItemCooldownManager exposes isCoolingDown()/getCooldownProgress() per-stack, but nothing to
    // enumerate everything currently active — reflection into its private entries map is the only
    // way to build a "list every active cooldown" widget without needing a user-maintained watch
    // list of item patterns. Reflected once and cached, not per-frame.
    private static Field entriesField;
    private static boolean reflectionFailed = false;

    /** One active cooldown: the item's registry id (matched against inventory/hotbar stacks for
     *  the Icons HUD), its display name (for the Timers HUD's text lines), and remaining time. */
    private record ActiveCooldown(Identifier id, String itemName, float remainingSec) {}

    public static void init() {
        HudRenderCallback.EVENT.register(HeldItemHud::render);
    }

    private static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        if (cfg.heldItemHudEnabled) renderHeldItem(ctx, mc, cfg, tickCounter);
        if (cfg.cooldownTimersHudEnabled) renderCooldownTimers(ctx, mc, cfg);
        if (cfg.cooldownIconsHudEnabled) renderCooldownIcons(ctx, mc, cfg, tickCounter);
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
    private static List<String> activeCooldownLines(MinecraftClient mc) {
        List<String> lines = new ArrayList<>();
        for (ActiveCooldown a : activeCooldowns(mc)) lines.add(String.format("%s: %.1fs", a.itemName(), a.remainingSec()));
        return lines;
    }

    /** Every currently-active cooldown (item registry id, display name, remaining seconds),
     *  longest-remaining first — shared by the Timers HUD (text) and Icons HUD (item icons). */
    @SuppressWarnings("unchecked")
    private static List<ActiveCooldown> activeCooldowns(MinecraftClient mc) {
        List<ActiveCooldown> active = new ArrayList<>();
        if (reflectionFailed) return active;

        ItemCooldownManager mgr = mc.player.getItemCooldownManager();
        try {
            if (entriesField == null) {
                entriesField = ItemCooldownManager.class.getDeclaredField("entries");
                entriesField.setAccessible(true);
            }
            Map<Identifier, ?> entries = (Map<Identifier, ?>) entriesField.get(mgr);
            int currentTick = tickOf(mgr);
            for (var e : entries.entrySet()) {
                Object entry = e.getValue();
                int endTick = (int) entry.getClass().getMethod("endTick").invoke(entry);
                int remainingTicks = endTick - currentTick;
                if (remainingTicks <= 0) continue;
                Item item = Registries.ITEM.get(e.getKey());
                String name = item != null ? new ItemStack(item).getName().getString() : e.getKey().getPath();
                active.add(new ActiveCooldown(e.getKey(), name, remainingTicks / 20f));
            }
            active.sort((a, b) -> Float.compare(b.remainingSec(), a.remainingSec()));
        } catch (ReflectiveOperationException | ClassCastException e) {
            reflectionFailed = true; // give up permanently rather than re-throwing every frame
        }
        return active;
    }

    private static void renderCooldownIcons(DrawContext ctx, MinecraftClient mc, SBAdditionsConfig cfg, RenderTickCounter tickCounter) {
        List<ActiveCooldown> active = activeCooldowns(mc);
        if (active.isEmpty()) return;

        var inv = mc.player.getInventory();
        var mainStacks = inv.getMainStacks();
        int scanCount = cfg.cooldownIconsHudIncludeInventory ? mainStacks.size() : Math.min(inv.getHotbarSize(), mainStacks.size());

        // Match each active cooldown (by item id) to an actual stack currently in the scanned
        // range, so we have something to draw an icon for — skips cooldowns for items that aren't
        // in the hotbar/inventory right now (e.g. Include Inventory off and it's not on the bar).
        List<ItemStack> icons = new ArrayList<>();
        List<Float> iconsRemaining = new ArrayList<>();
        for (ActiveCooldown a : active) {
            for (int i = 0; i < scanCount; i++) {
                ItemStack stack = mainStacks.get(i);
                if (stack.isEmpty()) continue;
                if (net.minecraft.registry.Registries.ITEM.getId(stack.getItem()).equals(a.id())) {
                    icons.add(stack);
                    iconsRemaining.add(a.remainingSec());
                    break;
                }
            }
        }
        if (icons.isEmpty()) return;

        float scale = cfg.cooldownIconsHudScale <= 0 ? 1.0f : cfg.cooldownIconsHudScale;
        int pad = 2;
        int cell = Math.round((16 + pad * 2) * scale);
        int boxW = cell * icons.size();
        int boxH = cell + (cfg.cooldownIconsHudShowTime ? Math.round(9 * scale) : 0);

        if (cfg.cooldownIconsHudX < 0 || cfg.cooldownIconsHudY < 0) {
            cfg.cooldownIconsHudX = mc.getWindow().getScaledWidth() / 2 - boxW / 2;
            cfg.cooldownIconsHudY = mc.getWindow().getScaledHeight() / 2 + 70;
            SBAdditionsConfig.save();
        }

        if (cfg.hudEditMode && mc.currentScreen == null) {
            long    win  = mc.getWindow().getHandle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getScaleFactor();
            int     mx   = (int) (mc.mouse.getX() / sc);
            int     my   = (int) (mc.mouse.getY() / sc);

            boolean over = mx >= cfg.cooldownIconsHudX && mx <= cfg.cooldownIconsHudX + boxW
                        && my >= cfg.cooldownIconsHudY && my <= cfg.cooldownIconsHudY + boxH;

            if (down && (over || iconsDragging)) {
                if (!iconsDragging) {
                    iconsDragOffsetX = mx - cfg.cooldownIconsHudX;
                    iconsDragOffsetY = my - cfg.cooldownIconsHudY;
                    iconsDragging    = true;
                }
                int sw = mc.getWindow().getScaledWidth();
                int sh = mc.getWindow().getScaledHeight();
                cfg.cooldownIconsHudX = Math.max(0, Math.min(sw - boxW, (int) (mx - iconsDragOffsetX)));
                cfg.cooldownIconsHudY = Math.max(0, Math.min(sh - boxH, (int) (my - iconsDragOffsetY)));
            } else if (!down && iconsDragging) {
                iconsDragging = false;
                SBAdditionsConfig.save();
            }
        }

        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(cfg.cooldownIconsHudX, cfg.cooldownIconsHudY);
        for (int i = 0; i < icons.size(); i++) {
            ItemStack stack = icons.get(i);
            float remainingSec = iconsRemaining.get(i);

            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(i * cell, 0);
            ctx.getMatrices().scale(scale);
            ctx.fill(0, 0, 16 + pad * 2, 16 + pad * 2, 0x60000000);
            ctx.drawItem(stack, pad, pad);

            // Same wipe formula as Held Item HUD/vanilla's own DrawContext.drawCooldownProgress.
            float progress = mc.player.getItemCooldownManager().getCooldownProgress(stack, tickCounter.getTickProgress(true));
            if (progress > 0f) {
                int y1 = pad + (int) Math.floor(16 * (1 - progress));
                int y2 = y1 + (int) Math.ceil(16 * progress);
                ctx.fill(pad, y1, pad + 16, y2, 0x7FFFFFFF);
            }
            if (cfg.cooldownIconsHudShowTime) {
                String t = String.format("%.1fs", remainingSec);
                int tw = mc.textRenderer.getWidth(t);
                ctx.drawText(mc.textRenderer, t, (16 + pad * 2) / 2 - tw / 2, 16 + pad * 2, 0xFFFFFFFF, true);
            }
            ctx.getMatrices().popMatrix();
        }
        ctx.getMatrices().popMatrix();
    }

    /** ItemCooldownManager's own tick counter is private too — reflected the same way, cached
     *  reuse of the class lookup avoided since this is only called while entries is non-empty. */
    private static int tickOf(ItemCooldownManager mgr) throws ReflectiveOperationException {
        Field f = ItemCooldownManager.class.getDeclaredField("tick");
        f.setAccessible(true);
        return f.getInt(mgr);
    }
}
