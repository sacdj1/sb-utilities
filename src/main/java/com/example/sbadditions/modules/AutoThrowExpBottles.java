package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

import java.util.concurrent.ThreadLocalRandom;

/**
 * While holding right-click on a matching Experience Bottle, re-throws it every few ticks instead
 * of needing a fresh click per throw (vanilla only throws once per click — it's not a
 * held-to-repeat item like a bow or food). Randomized interval within a configured min/max range,
 * re-rolled after every throw, so consecutive throws land at slightly different spacings instead
 * of a perfectly even one — a real person mashing right-click isn't perfectly metronomic either,
 * and it's specifically the metronomic regularity of a naive tick-fixed clicker that looks
 * unnatural, not the raw speed.
 * <p>
 * Which item counts is configurable ({@code autoThrowExpBottlesPatterns}) rather than fixed to
 * the plain vanilla Experience Bottle item type — SkyBlock has several distinct XP bottle tiers
 * (Experience, Grand, Titanic, Colossal) sharing that same item type but with very different
 * values, and someone might only want the cheap/common one rapid-fired, not their good ones.
 * Matched by EXACT display name (not substring) specifically because "Experience Bottle" is
 * itself a substring of "Grand Experience Bottle" etc. — a plain contains() match (the usual
 * convention elsewhere in this mod) would defeat the whole point of restricting this to one tier.
 */
public class AutoThrowExpBottles {

    private static int cooldownTicks = 0;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoThrowExpBottles::onTick);
    }

    private static void onTick(MinecraftClient mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.autoThrowExpBottlesEnabled) { cooldownTicks = 0; return; }
        if (mc.player == null || mc.world == null || mc.currentScreen != null) { cooldownTicks = 0; return; }
        if (!mc.options.useKey.isPressed()) { cooldownTicks = 0; return; }
        if (!matchesConfiguredBottle(mc)) { cooldownTicks = 0; return; }

        if (cooldownTicks > 0) { cooldownTicks--; return; }

        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);

        int min = Math.max(1, Math.min(cfg.autoThrowExpBottlesMinTicks, cfg.autoThrowExpBottlesMaxTicks));
        int max = Math.max(min, cfg.autoThrowExpBottlesMaxTicks);
        cooldownTicks = min == max ? min : ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    /** Whether the held item's display name EXACTLY matches (case-insensitive, underscores =
     *  spaces) one of {@code autoThrowExpBottlesPatterns} — see the class doc for why this can't
     *  be a substring match like every other pattern list in this mod. */
    private static boolean matchesConfiguredBottle(MinecraftClient mc) {
        var stack = mc.player.getMainHandStack();
        if (stack.isEmpty()) return false;
        String name = stack.getName().getString().replaceAll("§.", "").toLowerCase().trim();
        for (String pattern : SBAdditionsConfig.INSTANCE.autoThrowExpBottlesPatterns) {
            if (pattern == null || pattern.isBlank()) continue;
            if (name.equals(pattern.toLowerCase().replace('_', ' ').trim())) return true;
        }
        return false;
    }
}
