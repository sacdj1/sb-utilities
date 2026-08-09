package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.resources.Identifier;

/**
 * Lightweight on-screen alert for brief status messages that would otherwise use the vanilla
 * action bar — Hypixel SkyBlock's own stat HUD (health/defense/etc.) already occupies that slot
 * and continuously overwrites it, so anything sent there via {@code player.sendMessage(text,
 * true)} is invisible in practice. Renders as a short-lived banner near the top of the screen
 * instead, entirely independent of the action bar.
 */
public class StatusToast {

    private static String message = null;
    private static int color = 0xFFFFFFFF;
    private static int ticksRemaining = 0;

    @SuppressWarnings("deprecation")
    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (ticksRemaining > 0) ticksRemaining--;
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "status_toast"), StatusToast::render);
    }

    /** Shows a short-lived on-screen message near the top of the screen for
     *  {@code SBAdditionsConfig.statusToastSeconds} (default ~3 seconds). */
    public static void show(String text, int argbColor) {
        message = text;
        color = argbColor;
        ticksRemaining = (int) Math.round(Math.max(0.05, SBAdditionsConfig.INSTANCE.statusToastSeconds) * 20);
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        if (message == null || ticksRemaining <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;

        var tr = mc.font;
        int padX = 6, padY = 4;
        int boxW = tr.width(message) + padX * 2;
        int x = mc.getWindow().getGuiScaledWidth() / 2 - boxW / 2;
        int y = 30;

        ctx.fill(x, y, x + boxW, y + tr.lineHeight + padY * 2, 0x90000000);
        ctx.text(tr, message, x + padX, y + padY, color, true);
    }
}
