package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * Detects Hypixel's menu rate-limit ("This menu has been throttled! Please slow down") from its
 * chat message. This is a server-side limit — a client mod can't make the server send GUI updates
 * any faster, so there's no real "bypass". What this does instead: alert you clearly (so you know
 * to stop clicking rather than assume the game is lagging) and, if enabled, close the now-frozen
 * menu automatically instead of leaving it open and unresponsive.
 */
public class MenuThrottleDetector {

    private static int cooldownTicks = 0;
    private static int throttleCount = 0;

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
            if (!cfg.menuThrottleDetectionEnabled) return;
            // Require both words, not just "throttl" alone — a loose substring match could catch
            // unrelated chat/mod text that happens to mention throttling for any reason,
            // including our own UI text describing this very feature (see the re-entrancy note
            // in onThrottleDetected below).
            String text = message.getString().toLowerCase();
            if (!text.contains("menu") || !text.contains("throttl")) return;
            onThrottleDetected();
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (cooldownTicks > 0) cooldownTicks--;
        });
    }

    private static void onThrottleDetected() {
        // Re-entrancy guard: mc.player.sendMessage(...) below fires straight back through
        // ClientReceiveMessageEvents.GAME (the same event this class listens on), and it used
        // to say "Throttle" in its own text — which matched the "throttl" filter and called this
        // method again from inside itself, forever, crashing the game with a StackOverflowError.
        // Renaming the message alone isn't a durable fix (whatever text is chosen could still
        // coincidentally match, and any OTHER message containing "throttl" — including the real
        // Hypixel one repeating — would still recurse once), so also skip entirely while already
        // within the cooldown window rather than just skip-and-reset it.
        if (cooldownTicks > 0) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (mc.player == null) return;

        cooldownTicks = (int) Math.round(cfg.menuThrottleCooldownSec * 20);
        throttleCount++;

        if (cfg.menuThrottleSound) {
            AlertSound.play(cfg.menuThrottleSoundOverrideVolume, cfg.menuThrottleSoundVolumePercent,
                cfg.menuThrottleSoundFile, net.minecraft.sounds.SoundEvents.ENTITY_VILLAGER_NO, "Menu Limit");
        }
        // Not the vanilla action bar — Hypixel SkyBlock's own stat HUD already occupies that
        // slot and overwrites it every tick, making anything sent there invisible in practice.
        StatusToast.show(String.format(
            "[Menu Limit] Detected (%d) — wait ~%.0fs before clicking again.",
            throttleCount, cfg.menuThrottleCooldownSec), 0xFFFF5555);

        if (cfg.menuThrottleAutoClose && mc.currentScreen instanceof HandledScreen<?>) {
            mc.player.closeHandledScreen();
        }
    }

    /** True while within the (approximate) window Hypixel is likely still ignoring menu updates. */
    public static boolean isCoolingDown() {
        return cooldownTicks > 0;
    }
}
