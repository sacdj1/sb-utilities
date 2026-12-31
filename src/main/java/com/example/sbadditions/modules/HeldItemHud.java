package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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

    // ItemCooldowns exposes isCoolingDown()/getCooldownProgress() per-stack, but nothing to
    // enumerate everything currently active — reflection into its private entries map is the only
    // way to build a "list every active cooldown" widget without needing a user-maintained watch
    // list of item patterns. Reflected once and cached, not per-frame.
    private static Field entriesField;
    private static boolean reflectionFailed = false;

    /** One active cooldown: the item's registry id (matched against inventory/hotbar stacks for
     *  the Icons HUD), its display name (for the Timers HUD's text lines), and remaining time. */
    private record ActiveCooldown(Identifier id, String itemName, float remainingSec) {}

    public static void init() {
        HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("sb-additions", "held_item_hud"), HeldItemHud::render);
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        if (cfg.heldItemHudEnabled) renderHeldItem(ctx, mc, cfg, tickCounter);
        if (cfg.cooldownTimersHudEnabled) renderCooldownTimers(ctx, mc, cfg);
        if (cfg.cooldownIconsHudEnabled) renderCooldownIcons(ctx, mc, cfg, tickCounter);
    }

    private static void renderHeldItem(GuiGraphicsExtractor ctx, Minecraft mc, SBAdditionsConfig cfg, DeltaTracker tickCounter) {
        ItemStack stack = mc.player.getMainHandItem();
        if (stack.isEmpty()) return;

        float scale = cfg.heldItemHudScale <= 0 ? 1.0f : cfg.heldItemHudScale;
        int size = Math.round(16 * scale);

        if (cfg.heldItemHudX < 0 || cfg.heldItemHudY < 0) {
            cfg.heldItemHudX = mc.getWindow().getGuiScaledWidth() / 2 - size / 2;
            cfg.heldItemHudY = mc.getWindow().getGuiScaledHeight() / 2 + 20;
            SBAdditionsConfig.save();
        }

        if (cfg.hudEditMode && mc.gui.screen() == null) {
            long    win  = mc.getWindow().handle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getGuiScale();
            int     mx   = (int) (mc.mouseHandler.xpos() / sc);
            int     my   = (int) (mc.mouseHandler.ypos() / sc);

            boolean over = mx >= cfg.heldItemHudX && mx <= cfg.heldItemHudX + size
                        && my >= cfg.heldItemHudY && my <= cfg.heldItemHudY + size;

            if (down && (over || itemDragging)) {
                if (!itemDragging) {
                    itemDragOffsetX = mx - cfg.heldItemHudX;
                    itemDragOffsetY = my - cfg.heldItemHudY;
                    itemDragging    = true;
                }
                int sw = mc.getWindow().getGuiScaledWidth();
                int sh = mc.getWindow().getGuiScaledHeight();
                cfg.heldItemHudX = Math.max(0, Math.min(sw - size, (int) (mx - itemDragOffsetX)));
                cfg.heldItemHudY = Math.max(0, Math.min(sh - size, (int) (my - itemDragOffsetY)));
            } else if (!down && itemDragging) {
                itemDragging = false;
                SBAdditionsConfig.save();
            }
        }

        ctx.pose().pushMatrix();
        ctx.pose().translate(cfg.heldItemHudX, cfg.heldItemHudY);
        ctx.pose().scale(scale);
        ctx.item(stack, 0, 0);

        // Same formula as vanilla's GuiGraphicsExtractor.drawCooldownProgress (private, hence reproduced
        // here): a semi-transparent white bar that wipes away top-down as the cooldown completes.
        float progress = mc.player.getCooldowns().getCooldownPercent(stack, tickCounter.getGameTimeDeltaPartialTick(true));
        if (progress > 0f) {
            int y1 = (int) Math.floor(16 * (1 - progress));
            int y2 = y1 + (int) Math.ceil(16 * progress);
            ctx.fill(0, y1, 16, y2, 0x7FFFFFFF);
        }
        ctx.pose().popMatrix();
    }

    private static void renderCooldownTimers(GuiGraphicsExtractor ctx, Minecraft mc, SBAdditionsConfig cfg) {
        List<String> lines = activeCooldownLines(mc);
        if (lines.isEmpty()) return;

        var tr = mc.font;
        float scale = cfg.cooldownTimersHudScale <= 0 ? 1.0f : cfg.cooldownTimersHudScale;
        int lineH = tr.lineHeight;
        int padX = 5, padY = 4;
        int innerW = 0;
        for (String l : lines) innerW = Math.max(innerW, tr.width(l));
        int boxW = innerW + padX * 2;
        int boxH = lineH * lines.size() + padY * 2 + (lines.size() - 1) * 2;
        int scaledW = (int) (boxW * scale);
        int scaledH = (int) (boxH * scale);

        if (cfg.cooldownTimersHudX < 0 || cfg.cooldownTimersHudY < 0) {
            cfg.cooldownTimersHudX = mc.getWindow().getGuiScaledWidth() / 2 - scaledW / 2;
            cfg.cooldownTimersHudY = mc.getWindow().getGuiScaledHeight() / 2 + 45;
            SBAdditionsConfig.save();
        }

        if (cfg.hudEditMode && mc.gui.screen() == null) {
            long    win  = mc.getWindow().handle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getGuiScale();
            int     mx   = (int) (mc.mouseHandler.xpos() / sc);
            int     my   = (int) (mc.mouseHandler.ypos() / sc);

            boolean over = mx >= cfg.cooldownTimersHudX && mx <= cfg.cooldownTimersHudX + scaledW
                        && my >= cfg.cooldownTimersHudY && my <= cfg.cooldownTimersHudY + scaledH;

            if (down && (over || timersDragging)) {
                if (!timersDragging) {
                    timersDragOffsetX = mx - cfg.cooldownTimersHudX;
                    timersDragOffsetY = my - cfg.cooldownTimersHudY;
                    timersDragging    = true;
                }
                int sw = mc.getWindow().getGuiScaledWidth();
                int sh = mc.getWindow().getGuiScaledHeight();
                cfg.cooldownTimersHudX = Math.max(0, Math.min(sw - scaledW, (int) (mx - timersDragOffsetX)));
                cfg.cooldownTimersHudY = Math.max(0, Math.min(sh - scaledH, (int) (my - timersDragOffsetY)));
            } else if (!down && timersDragging) {
                timersDragging = false;
                SBAdditionsConfig.save();
            }
        }

        ctx.pose().pushMatrix();
        ctx.pose().translate(cfg.cooldownTimersHudX, cfg.cooldownTimersHudY);
        ctx.pose().scale(scale);
        ctx.fill(0, 0, boxW, boxH, 0x90000000);
        for (int i = 0; i < lines.size(); i++) {
            ctx.text(tr, lines.get(i), padX, padY + (lineH + 2) * i, 0xFFFFFFFF, true);
        }
        ctx.pose().popMatrix();
    }

    /** One "Item Name: X.Xs" line per currently-active cooldown, longest-remaining first. */
    private static List<String> activeCooldownLines(Minecraft mc) {
        List<String> lines = new ArrayList<>();
        for (ActiveCooldown a : activeCooldowns(mc)) lines.add(String.format("%s: %.1fs", a.itemName(), a.remainingSec()));
        return lines;
    }

    /** Every currently-active cooldown (item registry id, display name, remaining seconds),
     *  longest-remaining first — shared by the Timers HUD (text) and Icons HUD (item icons). */
    @SuppressWarnings("unchecked")
    private static List<ActiveCooldown> activeCooldowns(Minecraft mc) {
        List<ActiveCooldown> active = new ArrayList<>();
        if (reflectionFailed) return active;

        ItemCooldowns mgr = mc.player.getCooldowns();
        try {
            if (entriesField == null) {
                entriesField = ItemCooldowns.class.getDeclaredField("entries");
                entriesField.setAccessible(true);
            }
            Map<Identifier, ?> entries = (Map<Identifier, ?>) entriesField.get(mgr);
            int currentTick = tickOf(mgr);
            for (var e : entries.entrySet()) {
                Object entry = e.getValue();
                int endTick = (int) entry.getClass().getMethod("endTick").invoke(entry);
                int remainingTicks = endTick - currentTick;
                if (remainingTicks <= 0) continue;
                Item item = BuiltInRegistries.ITEM.get(e.getKey()).map(net.minecraft.core.Holder.Reference::value).orElse(null);
                String name = item != null ? new ItemStack(item).getHoverName().getString() : e.getKey().getPath();
                active.add(new ActiveCooldown(e.getKey(), name, remainingTicks / 20f));
            }
            active.sort((a, b) -> Float.compare(b.remainingSec(), a.remainingSec()));
        } catch (ReflectiveOperationException | ClassCastException e) {
            reflectionFailed = true; // give up permanently rather than re-throwing every frame
        }
        return active;
    }

    private static void renderCooldownIcons(GuiGraphicsExtractor ctx, Minecraft mc, SBAdditionsConfig cfg, DeltaTracker tickCounter) {
        List<ActiveCooldown> active = activeCooldowns(mc);
        if (active.isEmpty()) return;

        var inv = mc.player.getInventory();
        var mainStacks = inv.getNonEquipmentItems();
        int scanCount = cfg.cooldownIconsHudIncludeInventory ? mainStacks.size() : Math.min(net.minecraft.world.entity.player.Inventory.getSelectionSize(), mainStacks.size());

        // Match each active cooldown (by item id) to an actual stack currently in the scanned
        // range, so we have something to draw an icon for — skips cooldowns for items that aren't
        // in the hotbar/inventory right now (e.g. Include Container off and it's not on the bar).
        List<ItemStack> icons = new ArrayList<>();
        List<Float> iconsRemaining = new ArrayList<>();
        for (ActiveCooldown a : active) {
            for (int i = 0; i < scanCount; i++) {
                ItemStack stack = mainStacks.get(i);
                if (stack.isEmpty()) continue;
                if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(a.id())) {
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
            cfg.cooldownIconsHudX = mc.getWindow().getGuiScaledWidth() / 2 - boxW / 2;
            cfg.cooldownIconsHudY = mc.getWindow().getGuiScaledHeight() / 2 + 70;
            SBAdditionsConfig.save();
        }

        if (cfg.hudEditMode && mc.gui.screen() == null) {
            long    win  = mc.getWindow().handle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getGuiScale();
            int     mx   = (int) (mc.mouseHandler.xpos() / sc);
            int     my   = (int) (mc.mouseHandler.ypos() / sc);

            boolean over = mx >= cfg.cooldownIconsHudX && mx <= cfg.cooldownIconsHudX + boxW
                        && my >= cfg.cooldownIconsHudY && my <= cfg.cooldownIconsHudY + boxH;

            if (down && (over || iconsDragging)) {
                if (!iconsDragging) {
                    iconsDragOffsetX = mx - cfg.cooldownIconsHudX;
                    iconsDragOffsetY = my - cfg.cooldownIconsHudY;
                    iconsDragging    = true;
                }
                int sw = mc.getWindow().getGuiScaledWidth();
                int sh = mc.getWindow().getGuiScaledHeight();
                cfg.cooldownIconsHudX = Math.max(0, Math.min(sw - boxW, (int) (mx - iconsDragOffsetX)));
                cfg.cooldownIconsHudY = Math.max(0, Math.min(sh - boxH, (int) (my - iconsDragOffsetY)));
            } else if (!down && iconsDragging) {
                iconsDragging = false;
                SBAdditionsConfig.save();
            }
        }

        ctx.pose().pushMatrix();
        ctx.pose().translate(cfg.cooldownIconsHudX, cfg.cooldownIconsHudY);
        for (int i = 0; i < icons.size(); i++) {
            ItemStack stack = icons.get(i);
            float remainingSec = iconsRemaining.get(i);

            ctx.pose().pushMatrix();
            ctx.pose().translate(i * cell, 0);
            ctx.pose().scale(scale);
            ctx.fill(0, 0, 16 + pad * 2, 16 + pad * 2, 0x60000000);
            ctx.item(stack, pad, pad);

            // Same wipe formula as Held Item HUD/vanilla's own GuiGraphicsExtractor.drawCooldownProgress.
            float progress = mc.player.getCooldowns().getCooldownPercent(stack, tickCounter.getGameTimeDeltaPartialTick(true));
            if (progress > 0f) {
                int y1 = pad + (int) Math.floor(16 * (1 - progress));
                int y2 = y1 + (int) Math.ceil(16 * progress);
                ctx.fill(pad, y1, pad + 16, y2, 0x7FFFFFFF);
            }
            if (cfg.cooldownIconsHudShowTime) {
                String t = String.format("%.1fs", remainingSec);
                int tw = mc.font.width(t);
                ctx.text(mc.font, t, (16 + pad * 2) / 2 - tw / 2, 16 + pad * 2, 0xFFFFFFFF, true);
            }
            ctx.pose().popMatrix();
        }
        ctx.pose().popMatrix();
    }

    /** ItemCooldowns's own tick counter is private too — reflected the same way, cached
     *  reuse of the class lookup avoided since this is only called while entries is non-empty. */
    private static int tickOf(ItemCooldowns mgr) throws ReflectiveOperationException {
        Field f = ItemCooldowns.class.getDeclaredField("tick");
        f.setAccessible(true);
        return f.getInt(mgr);
    }
}
