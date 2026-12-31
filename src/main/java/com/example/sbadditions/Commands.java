package com.example.sbadditions;

import com.example.sbadditions.modules.MaterialChains;
import com.example.sbadditions.modules.MaterialGoalScreen;
import com.example.sbadditions.modules.MaterialGoalTracker;
import com.example.sbadditions.modules.StatGoalTracker;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public class Commands {

    private static final Logger LOGGER = LoggerFactory.getLogger("sb-additions");

    public record CE(Supplier<String> getter, Function<String, String> setter) {}

    /** Looks up a config entry by its /sbu config key (e.g. "toolswap.enabled") — exposed so
     *  TeleportGuard can force-disable/restore arbitrary features by key without this class
     *  needing to know about that feature at all. */
    public static CE get(String key) { return CFG.get(key); }

    /** Top-level command name → the ModMenu category label it corresponds to, for opening straight
     *  to that category (see openModMenu below). Only the ones with a genuine 1:1 ModMenu category;
     *  anything not listed here just opens the general screen instead. */
    private static final java.util.Map<String, String> CATEGORY_FOR_COMMAND = java.util.Map.ofEntries(
        java.util.Map.entry("group", "Block Groups"),
        java.util.Map.entry("block", "Block Highlight"),
        java.util.Map.entry("wind", "Wind HUD"),
        java.util.Map.entry("hud", "HUD"),
        java.util.Map.entry("throttle", "Menu Throttle"),
        java.util.Map.entry("teleportguard", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguardactiveisland", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguardcommand", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguarddisable", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguardfarmingisland", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguarditem", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguardminingisland", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguardnpc", "Teleport/Camera Test Guard"),
        java.util.Map.entry("teleportguardpad", "Teleport/Camera Test Guard"),
        java.util.Map.entry("nobreak", "No Break"),
        java.util.Map.entry("nobreakrule", "No Break"),
        java.util.Map.entry("nointeract", "No Interact"),
        java.util.Map.entry("nointeractrule", "No Interact"),
        java.util.Map.entry("toolswap", "Tool Swap"),
        java.util.Map.entry("stallblock", "Mining Stall Detection"),
        java.util.Map.entry("stallignore", "Mining Stall Detection"),
        java.util.Map.entry("creeperwarning", "Creeper Warning"),
        java.util.Map.entry("angrymob", "Angry Mob Warning"),
        java.util.Map.entry("toolswapweapon", "Weapon Swap"),
        java.util.Map.entry("material", "Material Goals"),
        java.util.Map.entry("deployhelper", "Deploy Helper"),
        java.util.Map.entry("optimalmining", "Optimal Mining Helper"),
        java.util.Map.entry("attackable", "Attackable Indicator"),
        java.util.Map.entry("invisplayer", "Invisible Players")
    );

    /** Opens the ModMenu config screen — scrolled straight to categoryLabel's tab if given and
     *  found, otherwise just the screen's default (first) category. cloth-config 21.11.153 has no
     *  public "open on this category" API, but AbstractConfigScreen's selectedCategoryIndex field
     *  is public and mutable, and getCategorizedEntries() preserves insertion order — so the index
     *  can be found by matching the label text after the screen is already built. */
    private static void openModMenu(String categoryLabel) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var parent = mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen ? null : mc.gui.screen();
        var screen = new ModMenuApiImpl().getModConfigScreenFactory().create(parent);
        if (categoryLabel != null && screen instanceof me.shedaniel.clothconfig2.gui.AbstractConfigScreen configScreen) {
            int index = 0;
            for (var label : configScreen.getCategorizedEntries().keySet()) {
                if (label.getString().equals(categoryLabel)) {
                    configScreen.selectedCategoryIndex = index;
                    break;
                }
                index++;
            }
        }
        DeferredScreen.openSafely(screen);
    }

    private static final LinkedHashMap<String, CE> CFG = buildCfg();

    private static LinkedHashMap<String, CE> buildCfg() {
        var m = new LinkedHashMap<String, CE>();

        b(m, "general.mute_weak_hit_sound", () -> SBAdditionsConfig.INSTANCE.muteWeakHitSound, v -> SBAdditionsConfig.INSTANCE.muteWeakHitSound = v);
        d(m, "general.status_toast_seconds", () -> SBAdditionsConfig.INSTANCE.statusToastSeconds, v -> SBAdditionsConfig.INSTANCE.statusToastSeconds = Math.max(0.1, Math.min(30.0, v)));
        b(m, "general.scrollable_tooltips", () -> SBAdditionsConfig.INSTANCE.scrollableTooltipsEnabled, v -> SBAdditionsConfig.INSTANCE.scrollableTooltipsEnabled = v);
        b(m, "general.scrollable_tooltips_remove_lines", () -> SBAdditionsConfig.INSTANCE.scrollableTooltipsRemoveLines, v -> SBAdditionsConfig.INSTANCE.scrollableTooltipsRemoveLines = v);
        b(m, "general.center_crosshair", () -> SBAdditionsConfig.INSTANCE.centerCrosshairEnabled, v -> SBAdditionsConfig.INSTANCE.centerCrosshairEnabled = v);

        // Attackable Indicator
        b(m, "attackable.enabled",   () -> SBAdditionsConfig.INSTANCE.attackableIndicatorEnabled,  v -> SBAdditionsConfig.INSTANCE.attackableIndicatorEnabled = v);
        b(m, "attackable.show_invisible", () -> SBAdditionsConfig.INSTANCE.attackableIndicatorShowInvisible, v -> SBAdditionsConfig.INSTANCE.attackableIndicatorShowInvisible = v);
        b(m, "attackable.use_text",  () -> SBAdditionsConfig.INSTANCE.attackableIndicatorUseText,  v -> SBAdditionsConfig.INSTANCE.attackableIndicatorUseText = v);
        b(m, "attackable.match_crosshair", () -> SBAdditionsConfig.INSTANCE.attackableIndicatorMatchCrosshair, v -> SBAdditionsConfig.INSTANCE.attackableIndicatorMatchCrosshair = v);
        s(m, "attackable.text",      () -> SBAdditionsConfig.INSTANCE.attackableIndicatorText,      v -> SBAdditionsConfig.INSTANCE.attackableIndicatorText = (v == null || v.isBlank()) ? "🞖" : v);
        d(m, "attackable.text_scale", () -> (double) SBAdditionsConfig.INSTANCE.attackableIndicatorTextScale, v -> SBAdditionsConfig.INSTANCE.attackableIndicatorTextScale = (float) Math.max(0.25, v));
        i(m, "attackable.size",      () -> SBAdditionsConfig.INSTANCE.attackableIndicatorSize,      v -> SBAdditionsConfig.INSTANCE.attackableIndicatorSize = v);
        i(m, "attackable.offset_y",  () -> SBAdditionsConfig.INSTANCE.attackableIndicatorOffsetY,   v -> SBAdditionsConfig.INSTANCE.attackableIndicatorOffsetY = v);
        i(m, "attackable.color_r",   () -> SBAdditionsConfig.INSTANCE.attackableIndicatorColorR,    v -> SBAdditionsConfig.INSTANCE.attackableIndicatorColorR = Math.max(0, Math.min(255, v)));
        i(m, "attackable.color_g",   () -> SBAdditionsConfig.INSTANCE.attackableIndicatorColorG,    v -> SBAdditionsConfig.INSTANCE.attackableIndicatorColorG = Math.max(0, Math.min(255, v)));
        i(m, "attackable.color_b",   () -> SBAdditionsConfig.INSTANCE.attackableIndicatorColorB,    v -> SBAdditionsConfig.INSTANCE.attackableIndicatorColorB = Math.max(0, Math.min(255, v)));
        i(m, "attackable.alpha",     () -> SBAdditionsConfig.INSTANCE.attackableIndicatorAlpha,     v -> SBAdditionsConfig.INSTANCE.attackableIndicatorAlpha = Math.max(0, Math.min(255, v)));

        // Wind HUD
        b(m, "wind.enabled",               () -> SBAdditionsConfig.INSTANCE.windEnabled,              v -> SBAdditionsConfig.INSTANCE.windEnabled = v);
        b(m, "wind.hud",                   () -> SBAdditionsConfig.INSTANCE.windHudEnabled,           v -> SBAdditionsConfig.INSTANCE.windHudEnabled = v);
        b(m, "wind.dot_use_text",          () -> SBAdditionsConfig.INSTANCE.windDotUseText,           v -> SBAdditionsConfig.INSTANCE.windDotUseText = v);
        s(m, "wind.dot_text",              () -> SBAdditionsConfig.INSTANCE.windDotText,              v -> SBAdditionsConfig.INSTANCE.windDotText = (v == null || v.isBlank()) ? "🞖" : v);
        d(m, "wind.dot_text_scale",        () -> (double) SBAdditionsConfig.INSTANCE.windDotTextScale, v -> SBAdditionsConfig.INSTANCE.windDotTextScale = (float) Math.max(0.25, v));
        i(m, "wind.dot_size",              () -> SBAdditionsConfig.INSTANCE.windDotSize,              v -> SBAdditionsConfig.INSTANCE.windDotSize = v);
        b(m, "wind.dot_match_crosshair",   () -> SBAdditionsConfig.INSTANCE.windDotMatchCrosshair,    v -> SBAdditionsConfig.INSTANCE.windDotMatchCrosshair = v);
        b(m, "wind.autoaim",               () -> SBAdditionsConfig.INSTANCE.windAutoAim,              v -> SBAdditionsConfig.INSTANCE.windAutoAim = v);
        d(m, "wind.speed",                 () -> SBAdditionsConfig.INSTANCE.windAutoSpeed,            v -> SBAdditionsConfig.INSTANCE.windAutoSpeed = v);
        b(m, "wind.invert",                () -> SBAdditionsConfig.INSTANCE.windInvert,               v -> SBAdditionsConfig.INSTANCE.windInvert = v);
        b(m, "wind.only_crouching",        () -> SBAdditionsConfig.INSTANCE.windOnlyCrouching,        v -> SBAdditionsConfig.INSTANCE.windOnlyCrouching = v);
        b(m, "wind.only_breaking",         () -> SBAdditionsConfig.INSTANCE.windOnlyBreaking,         v -> SBAdditionsConfig.INSTANCE.windOnlyBreaking = v);
        b(m, "wind.arrow_autoaim",         () -> SBAdditionsConfig.INSTANCE.windArrowAutoAim,          v -> SBAdditionsConfig.INSTANCE.windArrowAutoAim = v);
        d(m, "wind.arrow_speed",           () -> SBAdditionsConfig.INSTANCE.windArrowAutoSpeed,         v -> SBAdditionsConfig.INSTANCE.windArrowAutoSpeed = v);
        b(m, "wind.arrow_only_crouching",  () -> SBAdditionsConfig.INSTANCE.windArrowOnlyCrouching,    v -> SBAdditionsConfig.INSTANCE.windArrowOnlyCrouching = v);
        b(m, "wind.arrow_only_breaking",   () -> SBAdditionsConfig.INSTANCE.windArrowOnlyBreaking,     v -> SBAdditionsConfig.INSTANCE.windArrowOnlyBreaking = v);

        // HUD
        b(m, "hud.fps",                    () -> SBAdditionsConfig.INSTANCE.hudFpsEnabled,            v -> SBAdditionsConfig.INSTANCE.hudFpsEnabled = v);
        b(m, "hud.border",                 () -> SBAdditionsConfig.INSTANCE.hudBorderEnabled,          v -> SBAdditionsConfig.INSTANCE.hudBorderEnabled = v);
        b(m, "hud.tps",                    () -> SBAdditionsConfig.INSTANCE.hudTpsEnabled,            v -> SBAdditionsConfig.INSTANCE.hudTpsEnabled = v);
        b(m, "hud.held_item",              () -> SBAdditionsConfig.INSTANCE.heldItemHudEnabled,       v -> SBAdditionsConfig.INSTANCE.heldItemHudEnabled = v);
        d(m, "hud.held_item_scale",        () -> (double) SBAdditionsConfig.INSTANCE.heldItemHudScale, v -> SBAdditionsConfig.INSTANCE.heldItemHudScale = (float) Math.max(0.25, v));
        b(m, "hud.cooldown_timers",        () -> SBAdditionsConfig.INSTANCE.cooldownTimersHudEnabled, v -> SBAdditionsConfig.INSTANCE.cooldownTimersHudEnabled = v);
        d(m, "hud.cooldown_timers_scale",  () -> (double) SBAdditionsConfig.INSTANCE.cooldownTimersHudScale, v -> SBAdditionsConfig.INSTANCE.cooldownTimersHudScale = (float) Math.max(0.25, v));
        b(m, "hud.cooldown_icons",             () -> SBAdditionsConfig.INSTANCE.cooldownIconsHudEnabled,          v -> SBAdditionsConfig.INSTANCE.cooldownIconsHudEnabled = v);
        b(m, "hud.cooldown_icons_inventory",   () -> SBAdditionsConfig.INSTANCE.cooldownIconsHudIncludeInventory, v -> SBAdditionsConfig.INSTANCE.cooldownIconsHudIncludeInventory = v);
        b(m, "hud.cooldown_icons_show_time",   () -> SBAdditionsConfig.INSTANCE.cooldownIconsHudShowTime,         v -> SBAdditionsConfig.INSTANCE.cooldownIconsHudShowTime = v);
        d(m, "hud.cooldown_icons_scale",       () -> (double) SBAdditionsConfig.INSTANCE.cooldownIconsHudScale,   v -> SBAdditionsConfig.INSTANCE.cooldownIconsHudScale = (float) Math.max(0.25, v));
        b(m, "hud.clock",                  () -> SBAdditionsConfig.INSTANCE.hudClockEnabled,          v -> SBAdditionsConfig.INSTANCE.hudClockEnabled = v);
        b(m, "hud.clock_12hour",           () -> SBAdditionsConfig.INSTANCE.hudClock12Hour,             v -> SBAdditionsConfig.INSTANCE.hudClock12Hour = v);
        b(m, "hud.edit_mode",              () -> SBAdditionsConfig.INSTANCE.hudEditMode,              v -> SBAdditionsConfig.INSTANCE.hudEditMode = v);
        i(m, "hud.alpha",                  () -> SBAdditionsConfig.INSTANCE.hudAlpha,                 v -> SBAdditionsConfig.INSTANCE.hudAlpha = Math.max(0, Math.min(255, v)));
        i(m, "hud.ping_interval",          () -> SBAdditionsConfig.INSTANCE.hudPingIntervalTicks,     v -> SBAdditionsConfig.INSTANCE.hudPingIntervalTicks = Math.max(1, v));

        // Tool Swap
        b(m, "toolswap.enabled",           () -> SBAdditionsConfig.INSTANCE.toolSwapEnabled,          v -> SBAdditionsConfig.INSTANCE.toolSwapEnabled = v);
        b(m, "toolswap.wildcard",          () -> SBAdditionsConfig.INSTANCE.toolSwapWildcard,         v -> SBAdditionsConfig.INSTANCE.toolSwapWildcard = v);
        b(m, "toolswap.only_breaking",     () -> SBAdditionsConfig.INSTANCE.toolSwapOnlyBreaking,     v -> SBAdditionsConfig.INSTANCE.toolSwapOnlyBreaking = v);
        b(m, "toolswap.only_crouching",    () -> SBAdditionsConfig.INSTANCE.toolSwapOnlyCrouching,    v -> SBAdditionsConfig.INSTANCE.toolSwapOnlyCrouching = v);

        b(m, "toolswap.prevent_on_weapon",        () -> SBAdditionsConfig.INSTANCE.toolSwapPreventOnWeapon,        v -> SBAdditionsConfig.INSTANCE.toolSwapPreventOnWeapon = v);
        b(m, "toolswap.pause_mining",             () -> SBAdditionsConfig.INSTANCE.toolSwapPauseMining,            v -> SBAdditionsConfig.INSTANCE.toolSwapPauseMining = v);
        b(m, "toolswap.weapon_enabled",           () -> SBAdditionsConfig.INSTANCE.toolSwapWeaponEnabled,          v -> SBAdditionsConfig.INSTANCE.toolSwapWeaponEnabled = v);
        b(m, "toolswap.weapon_only_breaking",     () -> SBAdditionsConfig.INSTANCE.toolSwapWeaponOnlyBreaking,     v -> SBAdditionsConfig.INSTANCE.toolSwapWeaponOnlyBreaking = v);
        b(m, "toolswap.weapon_only_crouching",    () -> SBAdditionsConfig.INSTANCE.toolSwapWeaponOnlyCrouching,    v -> SBAdditionsConfig.INSTANCE.toolSwapWeaponOnlyCrouching = v);
        b(m, "toolswap.weapon_attack_on_swap",    () -> SBAdditionsConfig.INSTANCE.weaponSwapAttackOnSwap,          v -> SBAdditionsConfig.INSTANCE.weaponSwapAttackOnSwap = v);

        // No Break
        b(m, "nobreak.enabled",            () -> SBAdditionsConfig.INSTANCE.noBreakEnabled,           v -> SBAdditionsConfig.INSTANCE.noBreakEnabled = v);
        b(m, "nobreak.whitelist",          () -> SBAdditionsConfig.INSTANCE.noBreakWhitelist,         v -> SBAdditionsConfig.INSTANCE.noBreakWhitelist = v);
        // noBreakRules and noInteractRules are managed via /ssbu nobreakrule and /ssbu nointeractrule list commands

        // No Interact
        b(m, "nointeract.enabled",         () -> SBAdditionsConfig.INSTANCE.noInteractEnabled,        v -> SBAdditionsConfig.INSTANCE.noInteractEnabled = v);
        b(m, "nointeract.prevent_use",     () -> SBAdditionsConfig.INSTANCE.noInteractPreventUse,     v -> SBAdditionsConfig.INSTANCE.noInteractPreventUse = v);
        b(m, "nointeract.prevent_ability", () -> SBAdditionsConfig.INSTANCE.noInteractPreventAbility, v -> SBAdditionsConfig.INSTANCE.noInteractPreventAbility = v);
        b(m, "nointeract.whitelist",       () -> SBAdditionsConfig.INSTANCE.noInteractWhitelist,      v -> SBAdditionsConfig.INSTANCE.noInteractWhitelist = v);

        // Material Goals
        b(m, "goal.sack_tracking",         () -> SBAdditionsConfig.INSTANCE.materialGoalsSackTracking, v -> SBAdditionsConfig.INSTANCE.materialGoalsSackTracking = v);
        b(m, "goal.show_raw",              () -> SBAdditionsConfig.INSTANCE.materialGoalsShowRaw,      v -> SBAdditionsConfig.INSTANCE.materialGoalsShowRaw = v);
        b(m, "goal.hud",                   () -> SBAdditionsConfig.INSTANCE.materialGoalsHudEnabled,   v -> SBAdditionsConfig.INSTANCE.materialGoalsHudEnabled = v);
        d(m, "goal.hud_scale",             () -> (double) SBAdditionsConfig.INSTANCE.materialGoalsHudScale, v -> SBAdditionsConfig.INSTANCE.materialGoalsHudScale = (float) Math.max(0.25, Math.min(4.0, v)));

        // Block Highlight
        b(m, "blockhighlight.enabled",       () -> SBAdditionsConfig.INSTANCE.blockHighlightEnabled,      v -> SBAdditionsConfig.INSTANCE.blockHighlightEnabled = v);
        i(m, "blockhighlight.scan_radius",   () -> SBAdditionsConfig.INSTANCE.blockHighlightScanRadius,   v -> SBAdditionsConfig.INSTANCE.blockHighlightScanRadius = v);
        b(m, "blockhighlight.square_radius", () -> SBAdditionsConfig.INSTANCE.blockHighlightSquareRadius, v -> SBAdditionsConfig.INSTANCE.blockHighlightSquareRadius = v);
        b(m, "blockhighlight.global_mode",   () -> SBAdditionsConfig.INSTANCE.blockHighlightGlobalMode,   v -> SBAdditionsConfig.INSTANCE.blockHighlightGlobalMode = v);
        b(m, "blockhighlight.flat_color",    () -> SBAdditionsConfig.INSTANCE.blockHighlightFlatColor,    v -> SBAdditionsConfig.INSTANCE.blockHighlightFlatColor = v);
        i(m, "blockhighlight.emissive_level", () -> SBAdditionsConfig.INSTANCE.blockHighlightEmissiveLevel, v -> SBAdditionsConfig.INSTANCE.blockHighlightEmissiveLevel = Math.max(0, Math.min(15, v)));
        b(m, "blockhighlight.respect_block_shape", () -> SBAdditionsConfig.INSTANCE.blockHighlightRespectBlockShape, v -> SBAdditionsConfig.INSTANCE.blockHighlightRespectBlockShape = v);
        i(m, "blockhighlight.scan_interval", () -> SBAdditionsConfig.INSTANCE.blockHighlightScanInterval, v -> SBAdditionsConfig.INSTANCE.blockHighlightScanInterval = Math.max(1, v));
        i(m, "blockhighlight.color_r",       () -> SBAdditionsConfig.INSTANCE.blockHighlightColorR,       v -> SBAdditionsConfig.INSTANCE.blockHighlightColorR = v);
        i(m, "blockhighlight.color_g",       () -> SBAdditionsConfig.INSTANCE.blockHighlightColorG,       v -> SBAdditionsConfig.INSTANCE.blockHighlightColorG = v);
        i(m, "blockhighlight.color_b",       () -> SBAdditionsConfig.INSTANCE.blockHighlightColorB,       v -> SBAdditionsConfig.INSTANCE.blockHighlightColorB = v);
        i(m, "blockhighlight.alpha",         () -> SBAdditionsConfig.INSTANCE.blockHighlightAlpha,        v -> SBAdditionsConfig.INSTANCE.blockHighlightAlpha = v);
        b(m, "blockhighlight.remove_mined",  () -> SBAdditionsConfig.INSTANCE.blockHighlightRemoveMinedBlocks, v -> SBAdditionsConfig.INSTANCE.blockHighlightRemoveMinedBlocks = v);
        b(m, "blockhighlight.tint_mode",     () -> SBAdditionsConfig.INSTANCE.blockHighlightTintMode,          v -> SBAdditionsConfig.INSTANCE.blockHighlightTintMode = v);
        b(m, "blockhighlight.mesh_mode",     () -> SBAdditionsConfig.INSTANCE.blockHighlightMeshMode,          v -> SBAdditionsConfig.INSTANCE.blockHighlightMeshMode = v);
        b(m, "blockhighlight.exact_match",   () -> SBAdditionsConfig.INSTANCE.blockHighlightExactMatch,       v -> SBAdditionsConfig.INSTANCE.blockHighlightExactMatch = v);
        b(m, "blockhighlight.view_cone_filter", () -> SBAdditionsConfig.INSTANCE.blockHighlightViewConeFilter, v -> SBAdditionsConfig.INSTANCE.blockHighlightViewConeFilter = v);
        d(m, "blockhighlight.view_cone_margin", () -> SBAdditionsConfig.INSTANCE.blockHighlightViewConeMarginDegrees, v -> SBAdditionsConfig.INSTANCE.blockHighlightViewConeMarginDegrees = Math.max(0.0, Math.min(179.0, v)));
        b(m, "blockhighlight.border_striped",   () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStriped,  v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStriped = v);
        b(m, "blockhighlight.border_stripe_animated", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStripeAnimated, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStripeAnimated = v);
        d(m, "blockhighlight.border_stripe_segment_length", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStripeSegmentLength, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStripeSegmentLength = Math.max(0.01, v));
        d(m, "blockhighlight.border_stripe_speed", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStripeSpeed, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderStripeSpeed = v);
        i(m, "blockhighlight.border_color2_r", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2R, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2R = Math.max(0, Math.min(255, v)));
        i(m, "blockhighlight.border_color2_g", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2G, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2G = Math.max(0, Math.min(255, v)));
        i(m, "blockhighlight.border_color2_b", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2B, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2B = Math.max(0, Math.min(255, v)));
        i(m, "blockhighlight.border_color2_alpha", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2Alpha, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColor2Alpha = Math.max(0, Math.min(255, v)));
        b(m, "blockhighlight.color_cycle",   () -> SBAdditionsConfig.INSTANCE.blockHighlightColorCycleEnabled, v -> SBAdditionsConfig.INSTANCE.blockHighlightColorCycleEnabled = v);
        d(m, "blockhighlight.color_cycle_seconds", () -> SBAdditionsConfig.INSTANCE.blockHighlightColorCycleSeconds, v -> SBAdditionsConfig.INSTANCE.blockHighlightColorCycleSeconds = Math.max(0.05, v));
        b(m, "blockhighlight.rgb_mode",         () -> SBAdditionsConfig.INSTANCE.blockHighlightRgbMode,         v -> SBAdditionsConfig.INSTANCE.blockHighlightRgbMode = v);
        d(m, "blockhighlight.rgb_speed",        () -> SBAdditionsConfig.INSTANCE.blockHighlightRgbSpeed,        v -> SBAdditionsConfig.INSTANCE.blockHighlightRgbSpeed = v);
        b(m, "blockhighlight.border_rgb_mode",  () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderRgbMode,   v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderRgbMode = v);
        d(m, "blockhighlight.border_rgb_speed", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderRgbSpeed,  v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderRgbSpeed = v);
        b(m, "blockhighlight.border_color_cycle",         () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColorCycleEnabled, v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColorCycleEnabled = v);
        d(m, "blockhighlight.border_color_cycle_seconds", () -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColorCycleSeconds,  v -> SBAdditionsConfig.INSTANCE.blockHighlightBorderColorCycleSeconds = Math.max(0.05, v));

        // Deploy Helper
        b(m, "deployhelper.enabled",            () -> SBAdditionsConfig.INSTANCE.deployHelperEnabled,               v -> SBAdditionsConfig.INSTANCE.deployHelperEnabled = v);
        b(m, "deployhelper.auto",               () -> SBAdditionsConfig.INSTANCE.deployHelperAutoMode,              v -> SBAdditionsConfig.INSTANCE.deployHelperAutoMode = v);
        d(m, "deployhelper.auto_buffer",        () -> SBAdditionsConfig.INSTANCE.deployHelperAutoBufferSec,         v -> SBAdditionsConfig.INSTANCE.deployHelperAutoBufferSec = Math.max(0, v));
        b(m, "deployhelper.auto_show_ready",    () -> SBAdditionsConfig.INSTANCE.deployHelperAutoShowReady,         v -> SBAdditionsConfig.INSTANCE.deployHelperAutoShowReady = v);
        b(m, "deployhelper.hud",                () -> SBAdditionsConfig.INSTANCE.deployHelperHudEnabled,            v -> SBAdditionsConfig.INSTANCE.deployHelperHudEnabled = v);
        d(m, "deployhelper.hud_scale",           () -> (double) SBAdditionsConfig.INSTANCE.deployHelperHudScale,     v -> SBAdditionsConfig.INSTANCE.deployHelperHudScale = (float) Math.max(0.25, Math.min(4.0, v)));
        b(m, "deployhelper.alert",              () -> SBAdditionsConfig.INSTANCE.deployHelperAlert,                 v -> SBAdditionsConfig.INSTANCE.deployHelperAlert = v);
        b(m, "deployhelper.sound",              () -> SBAdditionsConfig.INSTANCE.deployHelperSound,                 v -> SBAdditionsConfig.INSTANCE.deployHelperSound = v);
        i(m, "deployhelper.sound_volume",       () -> SBAdditionsConfig.INSTANCE.deployHelperSoundVolumePercent,    v -> SBAdditionsConfig.INSTANCE.deployHelperSoundVolumePercent = v);
        b(m, "deployhelper.sound_override_volume", () -> SBAdditionsConfig.INSTANCE.deployHelperSoundOverrideVolume, v -> SBAdditionsConfig.INSTANCE.deployHelperSoundOverrideVolume = v);
        s(m, "deployhelper.sound_file",         () -> SBAdditionsConfig.INSTANCE.deployHelperSoundFile,             v -> SBAdditionsConfig.INSTANCE.deployHelperSoundFile = v);
        b(m, "deployhelper.reset_on_toggle",    () -> SBAdditionsConfig.INSTANCE.deployHelperResetTimerOnToggle,    v -> SBAdditionsConfig.INSTANCE.deployHelperResetTimerOnToggle = v);
        b(m, "deployhelper.reset_on_server_swap", () -> SBAdditionsConfig.INSTANCE.deployHelperResetTimerOnIslandChange, v -> SBAdditionsConfig.INSTANCE.deployHelperResetTimerOnIslandChange = v);
        i(m, "deployhelper.server_swap_delay",    () -> SBAdditionsConfig.INSTANCE.deployHelperServerSwapDelayTicks,     v -> SBAdditionsConfig.INSTANCE.deployHelperServerSwapDelayTicks = Math.max(0, v));

        // Optimal Mining Helper
        b(m, "optimalmining.enabled",       () -> SBAdditionsConfig.INSTANCE.optimalMiningEnabled,       v -> SBAdditionsConfig.INSTANCE.optimalMiningEnabled = v);
        d(m, "optimalmining.range",         () -> SBAdditionsConfig.INSTANCE.optimalMiningRange,         v -> SBAdditionsConfig.INSTANCE.optimalMiningRange = Math.max(1.0, v));
        d(m, "optimalmining.fov",           () -> SBAdditionsConfig.INSTANCE.optimalMiningFov,           v -> SBAdditionsConfig.INSTANCE.optimalMiningFov = Math.max(1.0, Math.min(180.0, v)));
        b(m, "optimalmining.target_all",    () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetAll,     v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetAll = v);
        b(m, "optimalmining.target_diamond",        () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetDiamond,        v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetDiamond = v);
        b(m, "optimalmining.target_emerald",        () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetEmerald,        v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetEmerald = v);
        b(m, "optimalmining.target_gold",           () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetGold,           v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetGold = v);
        b(m, "optimalmining.target_iron",           () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetIron,           v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetIron = v);
        b(m, "optimalmining.target_coal",           () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetCoal,           v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetCoal = v);
        b(m, "optimalmining.target_lapis",          () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetLapis,          v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetLapis = v);
        b(m, "optimalmining.target_redstone",       () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetRedstone,       v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetRedstone = v);
        b(m, "optimalmining.target_ancient_debris", () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetAncientDebris,  v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetAncientDebris = v);
        b(m, "optimalmining.target_obsidian",       () -> SBAdditionsConfig.INSTANCE.optimalMiningTargetObsidian,       v -> SBAdditionsConfig.INSTANCE.optimalMiningTargetObsidian = v);
        i(m, "optimalmining.priority_diamond",        () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityDiamond,        v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityDiamond = v);
        i(m, "optimalmining.priority_emerald",        () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityEmerald,        v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityEmerald = v);
        i(m, "optimalmining.priority_gold",           () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityGold,           v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityGold = v);
        i(m, "optimalmining.priority_iron",           () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityIron,           v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityIron = v);
        i(m, "optimalmining.priority_coal",           () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityCoal,           v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityCoal = v);
        i(m, "optimalmining.priority_lapis",          () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityLapis,          v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityLapis = v);
        i(m, "optimalmining.priority_redstone",       () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityRedstone,       v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityRedstone = v);
        i(m, "optimalmining.priority_ancient_debris", () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityAncientDebris,  v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityAncientDebris = v);
        i(m, "optimalmining.priority_obsidian",       () -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityObsidian,       v -> SBAdditionsConfig.INSTANCE.optimalMiningPriorityObsidian = v);
        i(m, "optimalmining.color_r", () -> SBAdditionsConfig.INSTANCE.optimalMiningColorR, v -> SBAdditionsConfig.INSTANCE.optimalMiningColorR = Math.max(0, Math.min(255, v)));
        i(m, "optimalmining.color_g", () -> SBAdditionsConfig.INSTANCE.optimalMiningColorG, v -> SBAdditionsConfig.INSTANCE.optimalMiningColorG = Math.max(0, Math.min(255, v)));
        i(m, "optimalmining.color_b", () -> SBAdditionsConfig.INSTANCE.optimalMiningColorB, v -> SBAdditionsConfig.INSTANCE.optimalMiningColorB = Math.max(0, Math.min(255, v)));
        i(m, "optimalmining.alpha",   () -> SBAdditionsConfig.INSTANCE.optimalMiningAlpha,  v -> SBAdditionsConfig.INSTANCE.optimalMiningAlpha = Math.max(0, Math.min(255, v)));
        d(m, "optimalmining.marker_size",  () -> SBAdditionsConfig.INSTANCE.optimalMiningMarkerSize, v -> SBAdditionsConfig.INSTANCE.optimalMiningMarkerSize = Math.max(0.05, Math.min(0.5, v)));
        d(m, "optimalmining.line_width",   () -> (double) SBAdditionsConfig.INSTANCE.optimalMiningLineWidth, v -> SBAdditionsConfig.INSTANCE.optimalMiningLineWidth = (float) Math.max(0.5, v));

        // Tool Swap — Pickobulus
        b(m, "toolswap.pickobulus_override", () -> SBAdditionsConfig.INSTANCE.toolSwapPickobulusOverride, v -> SBAdditionsConfig.INSTANCE.toolSwapPickobulusOverride = v);
        s(m, "toolswap.pickobulus_pattern",  () -> SBAdditionsConfig.INSTANCE.toolSwapPickobulusPattern,  v -> SBAdditionsConfig.INSTANCE.toolSwapPickobulusPattern = v);
        d(m, "toolswap.pickobulus_range",    () -> SBAdditionsConfig.INSTANCE.toolSwapPickobulusRange,    v -> SBAdditionsConfig.INSTANCE.toolSwapPickobulusRange = v);
        b(m, "toolswap.stall_detection",     () -> SBAdditionsConfig.INSTANCE.miningStallDetectionEnabled, v -> SBAdditionsConfig.INSTANCE.miningStallDetectionEnabled = v);
        i(m, "toolswap.stall_ticks",         () -> SBAdditionsConfig.INSTANCE.miningStallTicks,            v -> SBAdditionsConfig.INSTANCE.miningStallTicks = v);
        i(m, "toolswap.stall_pause_ticks",   () -> SBAdditionsConfig.INSTANCE.miningStallPauseTicks,       v -> SBAdditionsConfig.INSTANCE.miningStallPauseTicks = v);
        b(m, "toolswap.stall_sound",         () -> SBAdditionsConfig.INSTANCE.miningStallSound,            v -> SBAdditionsConfig.INSTANCE.miningStallSound = v);
        i(m, "toolswap.stall_sound_volume",  () -> SBAdditionsConfig.INSTANCE.miningStallSoundVolumePercent, v -> SBAdditionsConfig.INSTANCE.miningStallSoundVolumePercent = v);
        b(m, "toolswap.stall_sound_override_volume", () -> SBAdditionsConfig.INSTANCE.miningStallSoundOverrideVolume, v -> SBAdditionsConfig.INSTANCE.miningStallSoundOverrideVolume = v);
        s(m, "toolswap.stall_sound_file",    () -> SBAdditionsConfig.INSTANCE.miningStallSoundFile,        v -> SBAdditionsConfig.INSTANCE.miningStallSoundFile = v);
        b(m, "toolswap.stall_counter",       () -> SBAdditionsConfig.INSTANCE.miningStallCounter,          v -> SBAdditionsConfig.INSTANCE.miningStallCounter = v);
        b(m, "toolswap.stall_hud",           () -> SBAdditionsConfig.INSTANCE.miningStallHudEnabled,       v -> SBAdditionsConfig.INSTANCE.miningStallHudEnabled = v);

        // Creeper Warning
        b(m, "creeperwarning.enabled",             () -> SBAdditionsConfig.INSTANCE.creeperWarningEnabled,           v -> SBAdditionsConfig.INSTANCE.creeperWarningEnabled = v);
        d(m, "creeperwarning.range",               () -> SBAdditionsConfig.INSTANCE.creeperWarningRange,             v -> SBAdditionsConfig.INSTANCE.creeperWarningRange = Math.max(1.0, v));
        b(m, "creeperwarning.alert",               () -> SBAdditionsConfig.INSTANCE.creeperWarningAlert,             v -> SBAdditionsConfig.INSTANCE.creeperWarningAlert = v);
        b(m, "creeperwarning.sound",               () -> SBAdditionsConfig.INSTANCE.creeperWarningSound,             v -> SBAdditionsConfig.INSTANCE.creeperWarningSound = v);
        i(m, "creeperwarning.sound_volume",        () -> SBAdditionsConfig.INSTANCE.creeperWarningSoundVolumePercent, v -> SBAdditionsConfig.INSTANCE.creeperWarningSoundVolumePercent = v);
        b(m, "creeperwarning.sound_override_volume", () -> SBAdditionsConfig.INSTANCE.creeperWarningSoundOverrideVolume, v -> SBAdditionsConfig.INSTANCE.creeperWarningSoundOverrideVolume = v);
        s(m, "creeperwarning.sound_file",          () -> SBAdditionsConfig.INSTANCE.creeperWarningSoundFile,         v -> SBAdditionsConfig.INSTANCE.creeperWarningSoundFile = v);
        b(m, "creeperwarning.directional_sound",   () -> SBAdditionsConfig.INSTANCE.creeperWarningDirectionalSound,  v -> SBAdditionsConfig.INSTANCE.creeperWarningDirectionalSound = v);
        b(m, "creeperwarning.require_ignited",     () -> SBAdditionsConfig.INSTANCE.creeperWarningRequireIgnited,    v -> SBAdditionsConfig.INSTANCE.creeperWarningRequireIgnited = v);
        b(m, "creeperwarning.require_facing",      () -> SBAdditionsConfig.INSTANCE.creeperWarningRequireFacing,     v -> SBAdditionsConfig.INSTANCE.creeperWarningRequireFacing = v);
        d(m, "creeperwarning.facing_angle",        () -> SBAdditionsConfig.INSTANCE.creeperWarningFacingAngleDegrees, v -> SBAdditionsConfig.INSTANCE.creeperWarningFacingAngleDegrees = Math.max(0.0, Math.min(180.0, v)));
        i(m, "creeperwarning.facing_ticks",        () -> SBAdditionsConfig.INSTANCE.creeperWarningFacingTicks,       v -> SBAdditionsConfig.INSTANCE.creeperWarningFacingTicks = Math.max(0, v));
        b(m, "creeperwarning.arrow",               () -> SBAdditionsConfig.INSTANCE.creeperWarningArrowEnabled,      v -> SBAdditionsConfig.INSTANCE.creeperWarningArrowEnabled = v);
        i(m, "creeperwarning.arrow_radius",        () -> SBAdditionsConfig.INSTANCE.creeperWarningArrowRadius,       v -> SBAdditionsConfig.INSTANCE.creeperWarningArrowRadius = v);
        b(m, "creeperwarning.arrow_pitch_aware",   () -> SBAdditionsConfig.INSTANCE.creeperWarningArrowPitchAware,   v -> SBAdditionsConfig.INSTANCE.creeperWarningArrowPitchAware = v);

        // Angry Mob Warning
        b(m, "angrymob.enabled",             () -> SBAdditionsConfig.INSTANCE.angryMobWarningEnabled,             v -> SBAdditionsConfig.INSTANCE.angryMobWarningEnabled = v);
        d(m, "angrymob.range",               () -> SBAdditionsConfig.INSTANCE.angryMobWarningRange,               v -> SBAdditionsConfig.INSTANCE.angryMobWarningRange = Math.max(1.0, v));
        b(m, "angrymob.alert",               () -> SBAdditionsConfig.INSTANCE.angryMobWarningAlert,               v -> SBAdditionsConfig.INSTANCE.angryMobWarningAlert = v);
        b(m, "angrymob.sound",               () -> SBAdditionsConfig.INSTANCE.angryMobWarningSound,               v -> SBAdditionsConfig.INSTANCE.angryMobWarningSound = v);
        i(m, "angrymob.sound_volume",        () -> SBAdditionsConfig.INSTANCE.angryMobWarningSoundVolumePercent,  v -> SBAdditionsConfig.INSTANCE.angryMobWarningSoundVolumePercent = v);
        b(m, "angrymob.sound_override_volume", () -> SBAdditionsConfig.INSTANCE.angryMobWarningSoundOverrideVolume, v -> SBAdditionsConfig.INSTANCE.angryMobWarningSoundOverrideVolume = v);
        s(m, "angrymob.sound_file",          () -> SBAdditionsConfig.INSTANCE.angryMobWarningSoundFile,           v -> SBAdditionsConfig.INSTANCE.angryMobWarningSoundFile = v);
        b(m, "angrymob.directional_sound",   () -> SBAdditionsConfig.INSTANCE.angryMobWarningDirectionalSound,    v -> SBAdditionsConfig.INSTANCE.angryMobWarningDirectionalSound = v);
        b(m, "angrymob.arrow",               () -> SBAdditionsConfig.INSTANCE.angryMobWarningArrowEnabled,        v -> SBAdditionsConfig.INSTANCE.angryMobWarningArrowEnabled = v);
        i(m, "angrymob.arrow_radius",        () -> SBAdditionsConfig.INSTANCE.angryMobWarningArrowRadius,         v -> SBAdditionsConfig.INSTANCE.angryMobWarningArrowRadius = v);
        b(m, "angrymob.arrow_pitch_aware",   () -> SBAdditionsConfig.INSTANCE.angryMobWarningArrowPitchAware,     v -> SBAdditionsConfig.INSTANCE.angryMobWarningArrowPitchAware = v);
        d(m, "angrymob.facing_angle",        () -> SBAdditionsConfig.INSTANCE.angryMobWarningFacingAngleDegrees,  v -> SBAdditionsConfig.INSTANCE.angryMobWarningFacingAngleDegrees = Math.max(0.0, Math.min(180.0, v)));
        i(m, "angrymob.facing_ticks",        () -> SBAdditionsConfig.INSTANCE.angryMobWarningFacingTicks,         v -> SBAdditionsConfig.INSTANCE.angryMobWarningFacingTicks = Math.max(0, v));
        b(m, "angrymob.exclude_invisible",   () -> SBAdditionsConfig.INSTANCE.angryMobWarningExcludeInvisible,    v -> SBAdditionsConfig.INSTANCE.angryMobWarningExcludeInvisible = v);

        // Menu Throttle Detection
        b(m, "throttle.enabled",             () -> SBAdditionsConfig.INSTANCE.menuThrottleDetectionEnabled, v -> SBAdditionsConfig.INSTANCE.menuThrottleDetectionEnabled = v);
        b(m, "throttle.auto_close",          () -> SBAdditionsConfig.INSTANCE.menuThrottleAutoClose,        v -> SBAdditionsConfig.INSTANCE.menuThrottleAutoClose = v);
        b(m, "throttle.sound",               () -> SBAdditionsConfig.INSTANCE.menuThrottleSound,            v -> SBAdditionsConfig.INSTANCE.menuThrottleSound = v);
        i(m, "throttle.sound_volume",        () -> SBAdditionsConfig.INSTANCE.menuThrottleSoundVolumePercent, v -> SBAdditionsConfig.INSTANCE.menuThrottleSoundVolumePercent = v);
        b(m, "throttle.sound_override_volume", () -> SBAdditionsConfig.INSTANCE.menuThrottleSoundOverrideVolume, v -> SBAdditionsConfig.INSTANCE.menuThrottleSoundOverrideVolume = v);
        s(m, "throttle.sound_file",          () -> SBAdditionsConfig.INSTANCE.menuThrottleSoundFile,        v -> SBAdditionsConfig.INSTANCE.menuThrottleSoundFile = v);
        b(m, "teleportguard.enabled",        () -> SBAdditionsConfig.INSTANCE.teleportGuardEnabled,         v -> SBAdditionsConfig.INSTANCE.teleportGuardEnabled = v);
        i(m, "teleportguard.pause_ticks",    () -> SBAdditionsConfig.INSTANCE.teleportGuardPauseTicks,      v -> SBAdditionsConfig.INSTANCE.teleportGuardPauseTicks = v);
        b(m, "teleportguard.alert",          () -> SBAdditionsConfig.INSTANCE.teleportGuardAlert,           v -> SBAdditionsConfig.INSTANCE.teleportGuardAlert = v);
        b(m, "teleportguard.sound",          () -> SBAdditionsConfig.INSTANCE.teleportGuardSound,           v -> SBAdditionsConfig.INSTANCE.teleportGuardSound = v);
        i(m, "teleportguard.sound_volume",   () -> SBAdditionsConfig.INSTANCE.teleportGuardSoundVolumePercent, v -> SBAdditionsConfig.INSTANCE.teleportGuardSoundVolumePercent = v);
        b(m, "teleportguard.sound_override_volume", () -> SBAdditionsConfig.INSTANCE.teleportGuardSoundOverrideVolume, v -> SBAdditionsConfig.INSTANCE.teleportGuardSoundOverrideVolume = v);
        s(m, "teleportguard.sound_file",     () -> SBAdditionsConfig.INSTANCE.teleportGuardSoundFile,       v -> SBAdditionsConfig.INSTANCE.teleportGuardSoundFile = v);
        b(m, "teleportguard.suppress_after_action", () -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressAfterAction, v -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressAfterAction = v);
        i(m, "teleportguard.suppress_window_ticks", () -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressWindowTicks, v -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressWindowTicks = v);
        i(m, "teleportguard.respawn_suppress_window_ticks", () -> SBAdditionsConfig.INSTANCE.teleportGuardRespawnSuppressWindowTicks, v -> SBAdditionsConfig.INSTANCE.teleportGuardRespawnSuppressWindowTicks = v);
        i(m, "teleportguard.focus_suppress_window_ticks", () -> SBAdditionsConfig.INSTANCE.teleportGuardFocusSuppressWindowTicks, v -> SBAdditionsConfig.INSTANCE.teleportGuardFocusSuppressWindowTicks = v);
        b(m, "teleportguard.suppress_on_pad", () -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressOnPad, v -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressOnPad = v);
        b(m, "teleportguard.suppress_on_bedrock", () -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressOnBedrock, v -> SBAdditionsConfig.INSTANCE.teleportGuardSuppressOnBedrock = v);
        b(m, "teleportguard.warn_on_mining_island", () -> SBAdditionsConfig.INSTANCE.teleportGuardWarnOnMiningIsland, v -> SBAdditionsConfig.INSTANCE.teleportGuardWarnOnMiningIsland = v);
        b(m, "teleportguard.warn_on_farming_island", () -> SBAdditionsConfig.INSTANCE.teleportGuardWarnOnFarmingIsland, v -> SBAdditionsConfig.INSTANCE.teleportGuardWarnOnFarmingIsland = v);
        b(m, "teleportguard.only_on_certain_islands", () -> SBAdditionsConfig.INSTANCE.teleportGuardOnlyOnCertainIslands, v -> SBAdditionsConfig.INSTANCE.teleportGuardOnlyOnCertainIslands = v);
        d(m, "throttle.cooldown_sec",        () -> SBAdditionsConfig.INSTANCE.menuThrottleCooldownSec,      v -> SBAdditionsConfig.INSTANCE.menuThrottleCooldownSec = v);

        // Invisible players — SSBU only forces their name tag visible, nothing else
        b(m, "invisplayer.show_nametag",   () -> SBAdditionsConfig.INSTANCE.invisPlayerShowNameTag,    v -> SBAdditionsConfig.INSTANCE.invisPlayerShowNameTag = v);

        return m;
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static void b(LinkedHashMap<String, CE> m, String key,
            BooleanSupplier get, Consumer<Boolean> set) {
        m.put(key, new CE(
            () -> Boolean.toString(get.getAsBoolean()),
            raw -> {
                String lo = raw.trim().toLowerCase();
                Boolean val = switch (lo) {
                    case "true",  "on",  "1", "yes" -> true;
                    case "false", "off", "0", "no"  -> false;
                    case "toggle"                   -> !get.getAsBoolean();
                    default                         -> null;
                };
                if (val == null) return "Expected true/false/toggle, got: " + raw;
                set.accept(val);
                return null;
            }
        ));
    }

    private static void d(LinkedHashMap<String, CE> m, String key,
            DoubleSupplier get, DoubleConsumer set) {
        m.put(key, new CE(
            () -> String.valueOf(get.getAsDouble()),
            raw -> {
                try { set.accept(Double.parseDouble(raw.trim())); return null; }
                catch (NumberFormatException e) { return "Expected a number, got: " + raw; }
            }
        ));
    }

    private static void s(LinkedHashMap<String, CE> m, String key,
            Supplier<String> get, Consumer<String> set) {
        m.put(key, new CE(get, raw -> { set.accept(raw.trim()); return null; }));
    }

    @SuppressWarnings("unused")
    private static void i(LinkedHashMap<String, CE> m, String key,
            IntSupplier get, IntConsumer set) {
        m.put(key, new CE(
            () -> String.valueOf(get.getAsInt()),
            raw -> {
                String trimmed = raw.trim();
                try { set.accept(Integer.parseInt(trimmed)); return null; }
                catch (NumberFormatException decimalFailed) {
                    // Alpha/color-byte fields (0-255) are commonly typed in hex ("FF" for opaque) —
                    // accepted here as a fallback so that still works instead of silently failing to
                    // update the value while looking like it should have (e.g. "FF" was rejected as
                    // not a valid decimal integer, leaving the old value in place).
                    try {
                        set.accept(Integer.parseInt(trimmed.replaceFirst("^(?i)(#|0x)", ""), 16));
                        return null;
                    } catch (NumberFormatException hexFailed) {
                        return "Expected an integer (decimal or hex, e.g. 255 or FF), got: " + raw;
                    }
                }
            }
        ));
    }

    // ── command registration ──────────────────────────────────────────────────

    public static void init() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            var blockHighlightNode = blockListBranch("block", () -> SBAdditionsConfig.INSTANCE.blockHighlightBlocks, "Block Highlight block list",
                "blockPattern [color] [outlineColor] [flatFlag] — registry ID, display name, or a Block Groups name; optional trailing color (name or hex) overrides the global Color, a SECOND trailing color additionally overrides the global Border Color, and a trailing flat/notexture (or noflat/texture) flag overrides the global Flat Color toggle, all just for that pattern. Or \"blockPattern [color] [flatFlag] outlineAnimated color1 color2 ...\" for an animated outline color cycle scoped to just that pattern instead of a single static outline color",
                true)
                .then(scopedConfigBranch("blockhighlight", "blockhighlight"))
                .build();

            dispatcher.register(
                ClientCommands.literal("ssbu")
                    .executes(ctx -> {
                        openModMenu(null);
                        return 1;
                    })
                    .then(helpBranch())
                    .then(blockListBranch("nobreak",       () -> SBAdditionsConfig.INSTANCE.noBreakBlocks,    "No Break block list")
                        .then(scopedConfigBranch("nobreak", "nobreak")))
                    .then(blockListBranch("nobreakrule",   () -> SBAdditionsConfig.INSTANCE.noBreakRules,     "No Break rules (block tool)",
                        "blockPattern toolPattern — the tool you must be holding for breaking to be allowed"))
                    .then(blockListBranch("nointeract",    () -> SBAdditionsConfig.INSTANCE.noInteractBlocks, "No Interact block list")
                        .then(scopedConfigBranch("nointeract", "nointeract")))
                    .then(blockListBranch("nointeractrule",() -> SBAdditionsConfig.INSTANCE.noInteractRules,  "No Interact rules (block tool)",
                        "blockPattern toolPattern — the tool you must be holding for interacting to be allowed"))
                    .then(blockListBranch("toolswap",       () -> SBAdditionsConfig.INSTANCE.toolSwapRules,        "Tool Swap rules",
                        "blockPattern toolPattern [areaFilter] — swap to toolPattern when looking at blockPattern")
                        .then(scopedConfigBranch("toolswap", "toolswap")))
                    .then(blockListBranch("toolswapweapon", () -> SBAdditionsConfig.INSTANCE.toolSwapWeaponRules, "Tool Swap weapon rules",
                        "entityPattern weaponPattern — swap to weaponPattern when looking at entityPattern"))
                    .then(blockListBranch("deployhelper",   () -> SBAdditionsConfig.INSTANCE.deployHelperRules,   "Deploy Helper rules",
                        "itemPattern durationSeconds [bufferSeconds] — reminds you (sound + HUD) to re-use itemPattern before its effect expires")
                        .then(scopedConfigBranch("deployhelper", "deployhelper")))
                    .then(blockListBranch("optimalmining",  () -> SBAdditionsConfig.INSTANCE.optimalMiningBlocks, "Optimal Mining Helper block list",
                        "blockPattern [priority] — registry ID or display name substring; optional trailing priority number prefers this pattern over lower/no-priority matches")
                        .then(scopedConfigBranch("optimalmining", "optimalmining")))
                    .then(blockListBranch("material",       () -> SBAdditionsConfig.INSTANCE.materialChains,      "Material conversion chains",
                        "chainId tier0id:pattern:1 tier1id:pattern:ratioFromPrevTier ... — see /ssbu goal for how these are used"))
                    .then(blockListBranch("group",          () -> SBAdditionsConfig.INSTANCE.blockGroups,         "Block groups",
                        "name weight pattern1|pattern2|... — a named alias other block patterns can reference by name"))
                    .then(blockHighlightNode)
                    .then(blockListBranch("stallblock",     () -> SBAdditionsConfig.INSTANCE.miningStallBlockOverrides, "Mining Stall per-block tick overrides",
                        "blockPattern ticks — overrides the global Stall Detect Ticks for blocks matching blockPattern"))
                    .then(blockListBranch("stallignore",    () -> SBAdditionsConfig.INSTANCE.miningStallIgnoreBlocks, "Mining Stall ignored blocks",
                        "blockPattern — never watched by stall detection at all, regardless of threshold (e.g. torch, for the "
                        + "Crystal Hollows Puzzler puzzle)"))
                    .then(goalBranch().then(scopedConfigBranch("goal", "goal")))
                    .then(statGoalBranch())
                    .then(blockListBranch("teleportguarddisable", () -> SBAdditionsConfig.INSTANCE.teleportGuardForceDisableKeys, "Teleport Guard Force-Disable",
                        "featureKey — e.g. toolswap.enabled; forced off for a few seconds whenever the server forcibly "
                        + "repositions/reorients you (ordinary teleport or a staff camera test — no way to tell them "
                        + "apart), restored once the pause ends; see /sb config list for all valid keys"))
                    .then(blockListBranch("teleportguarditem", () -> SBAdditionsConfig.INSTANCE.teleportGuardActionItemPatterns, "Teleport Guard Action Items",
                        "namePattern — e.g. \"ender pearl\"; right-clicking a matching held item suppresses the next "
                        + "reposition from triggering the guard (it's an expected self-triggered ability, not a staff "
                        + "check) — deliberately NOT any right-click/attack at all, since ordinary mining/combat has "
                        + "nothing to do with teleporting"))
                    .then(blockListBranch("teleportguardpad", () -> SBAdditionsConfig.INSTANCE.teleportGuardPadBlockPatterns, "Teleport Guard Pad Blocks",
                        "blockPattern — e.g. \"gold_block\"; standing on a matching block suppresses the next "
                        + "reposition (teleport pads are walked onto, not clicked, so the action-item list can't "
                        + "catch them) — empty by default, add whatever block a specific pad uses once you hit a "
                        + "false positive from it (F3 + look at the block to find its id)"))
                    .then(blockListBranch("teleportguardcommand", () -> SBAdditionsConfig.INSTANCE.teleportGuardActionCommandPatterns, "Teleport Guard Action Commands",
                        "commandPattern — e.g. \"warp\"; sending a matching command (no leading slash) suppresses the "
                        + "next reposition, same idea as Action Items but for teleports triggered by a typed command "
                        + "instead of right-clicking a held item"))
                    .then(blockListBranch("teleportguardnpc", () -> SBAdditionsConfig.INSTANCE.teleportGuardActionNpcPatterns, "Teleport Guard Action NPCs",
                        "npcNamePattern — e.g. \"fast travel\"; right-clicking a matching NPC suppresses the next "
                        + "reposition, same idea as Action Items but for teleports triggered by an NPC instead of a "
                        + "held item — empty by default, add the specific NPC's name once you hit a false positive"))
                    .then(blockListBranch("teleportguardminingisland", () -> SBAdditionsConfig.INSTANCE.teleportGuardMiningIslandPatterns, "Teleport Guard Mining Island Patterns",
                        "sidebarTextPattern — nags once per arrival if Teleport Guard isn't live and you've just entered "
                        + "a matching island (see teleportguard.warn_on_mining_island)"))
                    .then(blockListBranch("teleportguardfarmingisland", () -> SBAdditionsConfig.INSTANCE.teleportGuardFarmingIslandPatterns, "Teleport Guard Farming Island Patterns",
                        "sidebarTextPattern — nags once per arrival if Teleport Guard isn't live and you've just entered "
                        + "a matching island (see teleportguard.warn_on_farming_island)"))
                    .then(blockListBranch("teleportguardactiveisland", () -> SBAdditionsConfig.INSTANCE.teleportGuardActiveIslandPatterns, "Teleport Guard Active Island Patterns",
                        "sidebarTextPattern — when teleportguard.only_on_certain_islands is on, the guard is only live "
                        + "while on a matching island; empty list = no restriction"))
                    .then(configOnlyBranch("wind"))
                    .then(configOnlyBranch("hud"))
                    .then(configOnlyBranch("throttle"))
                    .then(configOnlyBranch("teleportguard"))
                    .then(configOnlyBranch("invisplayer"))
                    .then(configOnlyBranch("creeperwarning"))
                    .then(configOnlyBranch("angrymob"))
                    .then(configOnlyBranch("attackable"))
                    .then(profileBranch())
                    .then(configBranch())
                    .then(debugBranch())
                    .then(ClientCommands.literal("devmode")
                        .executes(ctx -> {
                            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                            cfg.devModeEnabled = !cfg.devModeEnabled;
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal(
                                "[SSBU] Dev mode " + (cfg.devModeEnabled ? "ON" : "OFF")
                                + (cfg.devModeEnabled ? " — /ssbu debug is now available." : " — /ssbu debug is hidden again.")));
                            return 1;
                        }))
            );
        });
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> helpBranch() {
        return ClientCommands.literal("help")
            .executes(ctx -> {
                var src = ctx.getSource();
                src.sendFeedback(Component.literal("=== SSBU Commands ===").withStyle(ChatFormatting.GOLD));

                src.sendFeedback(Component.literal("Pattern/rule lists — each supports: list, add <x>, remove <x>, set <x1> <x2> ..., clear")
                    .withStyle(ChatFormatting.YELLOW));
                src.sendFeedback(Component.literal("  nobreak         blocks No Break prevents breaking"));
                src.sendFeedback(Component.literal("  nobreakrule     per-tool No Break exceptions (block tool)"));
                src.sendFeedback(Component.literal("  nointeract      blocks No Interact prevents right-clicking"));
                src.sendFeedback(Component.literal("  nointeractrule  per-tool No Interact exceptions (block tool)"));
                src.sendFeedback(Component.literal("  toolswap        block→tool swap rules (block tool [area])"));
                src.sendFeedback(Component.literal("  toolswapweapon  entity→weapon swap rules (entity weapon)"));
                src.sendFeedback(Component.literal("  material        material conversion chains (used by Goals)"));
                src.sendFeedback(Component.literal("  stallblock      Mining Stall per-block tick overrides (blockPattern ticks)"));
                src.sendFeedback(Component.literal("  stallignore     blocks never watched by stall detection at all (e.g. torch)"));
                src.sendFeedback(Component.literal("  group           shared block-name aliases other lists can reference by name"));
                src.sendFeedback(Component.literal("Run any of the above with no arguments to see its exact syntax."));

                src.sendFeedback(Component.literal("Material Goals:").withStyle(ChatFormatting.YELLOW));
                src.sendFeedback(Component.literal("  goal list                          show progress on active goals"));
                src.sendFeedback(Component.literal("  goal add <chain> <tier> <amount>   set an absolute target"));
                src.sendFeedback(Component.literal("  goal need <chain> <tier> <amount>  starts at 0/amount, ignores what you already have"));
                src.sendFeedback(Component.literal("  goal quick <material> <amount>     same as need, but for ANY material — no chain required"));
                src.sendFeedback(Component.literal("  goal sack <index> <true|false>     toggle sack tracking for one goal (default set by config goal.sack_tracking)"));
                src.sendFeedback(Component.literal("  goal remove <index>                remove one goal"));
                src.sendFeedback(Component.literal("  goal clear                         remove all goals"));
                src.sendFeedback(Component.literal("  goal open                          open the Goal screen"));

                src.sendFeedback(Component.literal("Settings:").withStyle(ChatFormatting.YELLOW));
                src.sendFeedback(Component.literal("  <feature> config list | get <key> | set <key> <value>   e.g. /ssbu toolswap config set wildcard true"));
                src.sendFeedback(Component.literal("  scalar-only features: wind, hud, throttle, invisplayer"));
                src.sendFeedback(Component.literal("  config list | get <key> | set <key> <value>   the same " + CFG.size() + " keys, but global (dotted, e.g. toolswap.wildcard)"));
                src.sendFeedback(Component.literal("  config export   copy your whole config to the clipboard, to share it"));
                src.sendFeedback(Component.literal("  config import   load a config someone pasted into your clipboard"));

                src.sendFeedback(Component.literal("Config Profiles:").withStyle(ChatFormatting.YELLOW));
                src.sendFeedback(Component.literal("  profile list                       show all profiles, active one marked"));
                src.sendFeedback(Component.literal("  profile switch <name>              swap your whole settings to that profile"));
                src.sendFeedback(Component.literal("  profile new <name>                 snapshot current settings as a new profile"));
                src.sendFeedback(Component.literal("  profile newdefault <name>          create a new profile with default settings"));
                src.sendFeedback(Component.literal("  profile copy <src> <dest>          duplicate a profile under a new name"));
                src.sendFeedback(Component.literal("  profile rename <old> <new>         rename a profile"));
                src.sendFeedback(Component.literal("  profile delete <name>              delete a profile (not the active one)"));
                src.sendFeedback(Component.literal("  profile open                       open the Profiles screen (also Right Ctrl)"));

                src.sendFeedback(Component.literal("Debug:").withStyle(ChatFormatting.YELLOW));
                src.sendFeedback(Component.literal("  debug sb   dump the sidebar scoreboard (for diagnosing broken text/icon matching)"));

                src.sendFeedback(Component.literal("Tip: Numpad 9 opens a quick clickable toggle panel for the main feature switches.")
                    .withStyle(ChatFormatting.GRAY));
                return 1;
            });
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> profileBranch() {

        return ClientCommands.literal("profile")
            .executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal(
                    "[Profiles] Usage: /ssbu profile <list|switch <name>|new <name>|newdefault <name>|copy <src> <dest>|rename <old> <new>|delete <name>|open>  "
                    + "— active: " + SBAdditionsConfig.INSTANCE.activeProfileName));
                return 1;
            })
            .then(ClientCommands.literal("list")
                .executes(ctx -> {
                    List<String> names = ConfigProfiles.list();
                    String active = SBAdditionsConfig.INSTANCE.activeProfileName;
                    ctx.getSource().sendFeedback(Component.literal("[Profiles] " + names.size() + " profile(s):"));
                    for (String n : names)
                        ctx.getSource().sendFeedback(Component.literal((n.equalsIgnoreCase(active) ? "  > " : "    ") + n));
                    return 1;
                }))
            .then(ClientCommands.literal("switch")
                .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        ConfigProfiles.list().stream().filter(n -> n.toLowerCase().startsWith(prefix)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        String err = ConfigProfiles.switchTo(name);
                        ctx.getSource().sendFeedback(Component.literal(err != null ? "[Profiles] " + err : "[Profiles] Switched to '" + name + "'."));
                        return err != null ? 0 : 1;
                    })))
            .then(ClientCommands.literal("new")
                .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        boolean ok = ConfigProfiles.createFromCurrent(name);
                        ctx.getSource().sendFeedback(Component.literal(ok
                            ? "[Profiles] Created '" + name + "' from current settings."
                            : "[Profiles] Create failed — a profile named '" + name + "' already exists."));
                        return ok ? 1 : 0;
                    })))
            .then(ClientCommands.literal("newdefault")
                .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        boolean ok = ConfigProfiles.createDefault(name);
                        ctx.getSource().sendFeedback(Component.literal(ok
                            ? "[Profiles] Created '" + name + "' with default settings."
                            : "[Profiles] Create failed — a profile named '" + name + "' already exists."));
                        return ok ? 1 : 0;
                    })))
            .then(ClientCommands.literal("copy")
                .then(ClientCommands.argument("source", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        ConfigProfiles.list().stream().filter(n -> n.toLowerCase().startsWith(prefix)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("dest", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String source = StringArgumentType.getString(ctx, "source");
                            String dest   = StringArgumentType.getString(ctx, "dest");
                            boolean ok = ConfigProfiles.copy(source, dest);
                            ctx.getSource().sendFeedback(Component.literal(ok
                                ? "[Profiles] Copied '" + source + "' -> '" + dest + "'."
                                : "[Profiles] Copy failed — check the source exists and the destination name is free."));
                            return ok ? 1 : 0;
                        }))))
            .then(ClientCommands.literal("rename")
                .then(ClientCommands.argument("old", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        ConfigProfiles.list().stream().filter(n -> n.toLowerCase().startsWith(prefix)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("new", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String oldName = StringArgumentType.getString(ctx, "old");
                            String newName = StringArgumentType.getString(ctx, "new");
                            boolean ok = ConfigProfiles.rename(oldName, newName);
                            ctx.getSource().sendFeedback(Component.literal(ok
                                ? "[Profiles] Renamed '" + oldName + "' -> '" + newName + "'."
                                : "[Profiles] Rename failed — check the source exists and the destination name is free."));
                            return ok ? 1 : 0;
                        }))))
            .then(ClientCommands.literal("delete")
                .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        ConfigProfiles.list().stream().filter(n -> n.toLowerCase().startsWith(prefix)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        boolean ok = ConfigProfiles.delete(name);
                        ctx.getSource().sendFeedback(Component.literal(ok
                            ? "[Profiles] Deleted '" + name + "'."
                            : "[Profiles] Delete failed — can't delete the active profile (switch away first)."));
                        return ok ? 1 : 0;
                    })))
            .then(ClientCommands.literal("open")
                .executes(ctx -> {
                    DeferredScreen.openSafely(new ConfigProfileScreen());
                    return 1;
                }));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> debugBranch() {
        return ClientCommands.literal("debug")
            // Hidden (no tab-complete, no execution) unless /ssbu devmode is on — these are
            // internal troubleshooting tools, not something that needs to clutter normal usage.
            .requires(source -> SBAdditionsConfig.INSTANCE.devModeEnabled)
            .then(ClientCommands.literal("sb")
                .executes(ctx -> {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                    if (mc.level == null) { ctx.getSource().sendFeedback(Component.literal("[Debug] No world.")); return 0; }
                    net.minecraft.world.scores.Scoreboard sb = mc.level.getScoreboard();
                    net.minecraft.world.scores.Objective obj =
                            sb.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
                    if (obj == null) { ctx.getSource().sendFeedback(Component.literal("[Debug] No sidebar scoreboard.")); return 0; }
                    ctx.getSource().sendFeedback(Component.literal("[Debug] Sidebar scoreboard lines (also written to the log):"));
                    LOGGER.info("[Debug] ==== Sidebar scoreboard dump ====");
                    int i = 0;
                    for (var entry : sb.listPlayerScores(obj)) {
                        if (entry.isHidden()) continue;
                        String name = entry.owner();
                        net.minecraft.world.scores.PlayerTeam team = sb.getPlayersTeam(name);
                        String prefix = team != null ? team.getPlayerPrefix().getString() : "";
                        String suffix = team != null ? team.getPlayerSuffix().getString() : "";
                        String plain  = (prefix + name + suffix).replaceAll("§.", "");
                        String raw    = (prefix + name + suffix).replace("§", "[§]");
                        String codepoints = codepointDump(plain);
                        ctx.getSource().sendFeedback(Component.literal(
                            "  [" + i + "] plain=\"" + plain + "\"  raw=\"" + raw + "\""));
                        LOGGER.info("[{}] plain=\"{}\"  raw=\"{}\"  chars={}", i, plain, raw, codepoints);
                        i++;
                    }
                    LOGGER.info("[Debug] ==== end dump ====");
                    return 1;
                }))
            // Grabs exactly what a Mob Hitbox / Mob ESP pattern would need to match whatever's
            // under the crosshair right now — type id/name, display name, custom name, and the
            // same "nearby entity's custom name" fallback those features already use (SkyBlock
            // mobs often carry their visible name on a separate invisible ArmorStand rather than
            // the mob's own name component).
            .then(ClientCommands.literal("mob")
                .executes(ctx -> {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                    if (mc.level == null || mc.player == null) { ctx.getSource().sendFeedback(Component.literal("[Debug] No world.")); return 0; }
                    net.minecraft.world.entity.Entity target = mc.crosshairPickEntity;
                    if (target == null) { ctx.getSource().sendFeedback(Component.literal("[Debug] Not looking at any entity.")); return 0; }

                    String typeId      = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString();
                    String typeName    = target.getType().getDescription().getString();
                    String displayName = target.getDisplayName().getString();
                    net.minecraft.network.chat.Component customText = target.getCustomName();
                    String customName  = customText != null ? customText.getString() : null;

                    String nearbyName = null;
                    double nearbyRangeSq = 2.5 * 2.5;
                    for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
                        if (e == target) continue;
                        net.minecraft.network.chat.Component n = e.getCustomName();
                        if (n == null || n.getString().isBlank()) continue;
                        if (e.distanceToSqr(target) > nearbyRangeSq) continue;
                        nearbyName = n.getString();
                        break;
                    }

                    ctx.getSource().sendFeedback(Component.literal("[Debug] Entity under crosshair:"));
                    ctx.getSource().sendFeedback(Component.literal("  type id: " + typeId));
                    ctx.getSource().sendFeedback(Component.literal("  type name: \"" + stripCodes(typeName) + "\""));
                    ctx.getSource().sendFeedback(Component.literal("  display name: \"" + stripCodes(displayName) + "\""));
                    ctx.getSource().sendFeedback(Component.literal("  custom name: " + (customName != null ? "\"" + stripCodes(customName) + "\"" : "(none)")));
                    ctx.getSource().sendFeedback(Component.literal("  nearby entity's custom name: " + (nearbyName != null ? "\"" + stripCodes(nearbyName) + "\"" : "(none)")));
                    LOGGER.info("[Debug] mob: typeId={} typeName=\"{}\" displayName=\"{}\" customName={} nearbyName={}",
                        typeId, stripCodes(typeName), stripCodes(displayName),
                        customName != null ? "\"" + stripCodes(customName) + "\"" : "(none)",
                        nearbyName != null ? "\"" + stripCodes(nearbyName) + "\"" : "(none)");
                    return 1;
                }));
    }

    private static String stripCodes(String s) {
        return s.replaceAll("§.", "");
    }

    /** Lists every non-ASCII character in {@code s} as 'char' (U+XXXX) — used to pin down
     *  exactly which symbol/codepoint Hypixel is sending when a scoreboard icon changes. */
    private static String codepointDump(String s) {
        StringBuilder out = new StringBuilder();
        s.codePoints().forEach(cp -> {
            if (cp > 127) {
                if (out.length() > 0) out.append(' ');
                out.append('\'').appendCodePoint(cp).append("' (U+")
                   .append(String.format("%04X", cp)).append(')');
            }
        });
        return out.length() == 0 ? "(none)" : out.toString();
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> goalBranch() {

        return ClientCommands.literal("goal")
            .executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal(
                    "[Goals] Usage: /ssbu goal <list|add <chain> <tier> <amount>|need <chain> <tier> <amount>|quick <material> <amount>|remove <index>|sack <index> <true|false>|clear|open>"));
                return 1;
            })
            .then(ClientCommands.literal("list")
                .executes(ctx -> {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                    var progress = MaterialGoalTracker.computeAll(mc);
                    if (progress.isEmpty()) {
                        ctx.getSource().sendFeedback(Component.literal("[Goals] None set. Use /ssbu goal add <chain> <tier> <amount>"));
                        return 1;
                    }
                    ctx.getSource().sendFeedback(Component.literal("[Goals] " + progress.size() + " active:"));
                    for (int i = 0; i < progress.size(); i++) {
                        var p = progress.get(i);
                        ctx.getSource().sendFeedback(Component.literal(String.format("  [%d] %s (%s): %.1f / %.1f (%d%%)%s",
                            i, p.chain().id(), p.tier().id(), p.currentInTier(), p.targetInTier(), (int) (p.fraction() * 100),
                            p.goal().sackTracking() ? "" : "  [sacks off]")));
                    }
                    return 1;
                }))
            .then(ClientCommands.literal("add")
                .then(ClientCommands.argument("chain", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains).keySet().stream()
                            .filter(k -> k.toLowerCase().startsWith(prefix))
                            .forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("tier", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            String chainId = StringArgumentType.getString(ctx, "chain");
                            var chain = MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains).get(chainId);
                            String prefix = builder.getRemaining().toLowerCase();
                            if (chain != null)
                                for (var t : chain.tiers())
                                    if (t.id().toLowerCase().startsWith(prefix)) builder.suggest(t.id());
                            return builder.buildFuture();
                        })
                        .then(ClientCommands.argument("amount", DoubleArgumentType.doubleArg(0))
                            .executes(ctx -> {
                                String chain  = StringArgumentType.getString(ctx, "chain");
                                String tier   = StringArgumentType.getString(ctx, "tier");
                                double amount = DoubleArgumentType.getDouble(ctx, "amount");
                                SBAdditionsConfig.INSTANCE.materialGoals.add(chain + " " + tier + " " + amount
                                    + " 0.0 " + SBAdditionsConfig.INSTANCE.materialGoalsSackTracking);
                                SBAdditionsConfig.save();
                                ctx.getSource().sendFeedback(Component.literal(
                                    "[Goals] Added: " + chain + " (" + tier + ") x" + amount));
                                return 1;
                            })))))
            .then(ClientCommands.literal("need")
                .then(ClientCommands.argument("chain", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains).keySet().stream()
                            .filter(k -> k.toLowerCase().startsWith(prefix))
                            .forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("tier", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            String chainId = StringArgumentType.getString(ctx, "chain");
                            var chain = MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains).get(chainId);
                            String prefix = builder.getRemaining().toLowerCase();
                            if (chain != null)
                                for (var t : chain.tiers())
                                    if (t.id().toLowerCase().startsWith(prefix)) builder.suggest(t.id());
                            return builder.buildFuture();
                        })
                        .then(ClientCommands.argument("amount", DoubleArgumentType.doubleArg(0))
                            .executes(ctx -> {
                                String chainId = StringArgumentType.getString(ctx, "chain");
                                String tierId  = StringArgumentType.getString(ctx, "tier");
                                double need     = DoubleArgumentType.getDouble(ctx, "amount");

                                var chains = MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains);
                                var chain = chains.get(chainId);
                                if (chain == null) {
                                    ctx.getSource().sendFeedback(Component.literal("[Goals] Unknown chain: " + chainId));
                                    return 0;
                                }
                                var tier = chain.tier(tierId);
                                if (tier == null) {
                                    ctx.getSource().sendFeedback(Component.literal("[Goals] Unknown tier: " + tierId));
                                    return 0;
                                }

                                boolean sackTracking = SBAdditionsConfig.INSTANCE.materialGoalsSackTracking;
                                double baseline = MaterialGoalTracker.currentBase(
                                    SBAdditionsConfig.INSTANCE, chain, tierId, sackTracking);

                                // Snapshot what you already have as the baseline, so progress starts at 0
                                // and only counts material collected from this point on — whatever's
                                // already in your bags/inventory doesn't get credited toward it.
                                SBAdditionsConfig.INSTANCE.materialGoals.add(
                                    chainId + " " + tierId + " " + need + " " + baseline
                                    + " " + SBAdditionsConfig.INSTANCE.materialGoalsSackTracking);
                                SBAdditionsConfig.save();
                                ctx.getSource().sendFeedback(Component.literal(String.format(
                                    "[Goals] Added: %s (%s) — starting at 0/%.1f, ignoring the %.1f you already have.",
                                    chainId, tierId, need, MaterialChains.fromBase(chain, tierId, baseline))));
                                return 1;
                            })))))
            .then(ClientCommands.literal("quick")
                .then(ClientCommands.argument("material", StringArgumentType.string())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
                        MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains).keySet().stream()
                            .filter(k -> k.toLowerCase().startsWith(prefix))
                            .forEach(names::add);
                        // Also suggest whatever's actually in your inventory right now, so any
                        // material works even if it isn't part of a pre-defined chain.
                        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                        if (mc.player != null) {
                            for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
                                var stack = mc.player.getInventory().getItem(i);
                                if (stack.isEmpty()) continue;
                                String norm = stack.getHoverName().getString().replaceAll("§.", "")
                                    .trim().toLowerCase().replace(' ', '_');
                                if (norm.startsWith(prefix)) names.add(norm);
                            }
                        }
                        names.forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("amount", DoubleArgumentType.doubleArg(0))
                        .executes(ctx -> {
                            String material = StringArgumentType.getString(ctx, "material").toLowerCase().replace(' ', '_');
                            double need = DoubleArgumentType.getDouble(ctx, "amount");

                            var chains = MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains);
                            if (!chains.containsKey(material)) {
                                // Not a pre-defined chain — auto-register a plain single-tier one (no
                                // ratio math, just a direct name/id match), so any SkyBlock material
                                // works for goals without hand-authoring a chain first.
                                SBAdditionsConfig.INSTANCE.materialChains.add(material + " base:" + material + ":1");
                                chains = MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains);
                            }
                            var chain = chains.get(material);

                            boolean sackTracking = SBAdditionsConfig.INSTANCE.materialGoalsSackTracking;
                            double baseline = MaterialGoalTracker.currentBase(
                                SBAdditionsConfig.INSTANCE, chain, "base", sackTracking);

                            SBAdditionsConfig.INSTANCE.materialGoals.add(material + " base " + need + " " + baseline
                                + " " + SBAdditionsConfig.INSTANCE.materialGoalsSackTracking);
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal(String.format(
                                "[Goals] Added: %s — starting at 0/%.1f, ignoring the %.1f you already have.",
                                material, need, MaterialChains.fromBase(chain, "base", baseline))));
                            return 1;
                        }))))
            .then(ClientCommands.literal("remove")
                .then(ClientCommands.argument("index", IntegerArgumentType.integer(0))
                    .suggests((ctx, builder) -> {
                        List<MaterialGoalTracker.Goal> goals = MaterialGoalTracker.parseGoals(SBAdditionsConfig.INSTANCE.materialGoals);
                        for (int i = 0; i < goals.size(); i++) {
                            var g = goals.get(i);
                            builder.suggest(i, Component.literal(g.chainId() + " (" + g.tierId() + ") x" + g.targetAmount()));
                        }
                        return builder.buildFuture();
                    })
                    .executes(ctx -> {
                        int index = IntegerArgumentType.getInteger(ctx, "index");
                        List<String> goals = SBAdditionsConfig.INSTANCE.materialGoals;
                        if (index < 0 || index >= goals.size()) {
                            ctx.getSource().sendFeedback(Component.literal("[Goals] No goal at index " + index + " (use /ssbu goal list)"));
                            return 0;
                        }
                        String removed = goals.remove(index);
                        SBAdditionsConfig.save();
                        ctx.getSource().sendFeedback(Component.literal("[Goals] Removed: " + removed));
                        return 1;
                    })))
            .then(ClientCommands.literal("clear")
                .executes(ctx -> {
                    int count = SBAdditionsConfig.INSTANCE.materialGoals.size();
                    SBAdditionsConfig.INSTANCE.materialGoals.clear();
                    SBAdditionsConfig.save();
                    ctx.getSource().sendFeedback(Component.literal("[Goals] Cleared " + count + " goal(s)."));
                    return 1;
                }))
            .then(ClientCommands.literal("sack")
                .then(ClientCommands.argument("index", IntegerArgumentType.integer(0))
                    .suggests((ctx, builder) -> {
                        List<MaterialGoalTracker.Goal> goals = MaterialGoalTracker.parseGoals(SBAdditionsConfig.INSTANCE.materialGoals);
                        for (int i = 0; i < goals.size(); i++) {
                            var g = goals.get(i);
                            builder.suggest(i, Component.literal(g.chainId() + " (" + g.tierId() + ") — sacks currently "
                                + (g.sackTracking() ? "ON" : "OFF")));
                        }
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("enabled", BoolArgumentType.bool())
                        .executes(ctx -> {
                            int index = IntegerArgumentType.getInteger(ctx, "index");
                            boolean enabled = BoolArgumentType.getBool(ctx, "enabled");
                            List<String> goals = SBAdditionsConfig.INSTANCE.materialGoals;
                            if (index < 0 || index >= goals.size()) {
                                ctx.getSource().sendFeedback(Component.literal("[Goals] No goal at index " + index + " (use /ssbu goal list)"));
                                return 0;
                            }
                            List<MaterialGoalTracker.Goal> parsed = MaterialGoalTracker.parseGoals(List.of(goals.get(index)));
                            if (parsed.isEmpty()) {
                                ctx.getSource().sendFeedback(Component.literal("[Goals] Could not parse goal at index " + index));
                                return 0;
                            }
                            var g = parsed.get(0);
                            var updated = new MaterialGoalTracker.Goal(g.chainId(), g.tierId(), g.targetAmount(), g.baselineBase(), enabled);
                            goals.set(index, updated.rawConfigLine());
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal(
                                "[Goals] " + g.chainId() + " (" + g.tierId() + ") sack tracking: " + (enabled ? "ON" : "OFF")));
                            return 1;
                        }))))
            .then(ClientCommands.literal("resetdata")
                .executes(ctx -> {
                    SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                    cfg.materialSackBase.clear();
                    cfg.materialGoalsAccumulatedNoSack.clear();
                    cfg.materialGoalsAccumulatedNoSackByTier.clear();
                    cfg.materialGoalsAccumulatedCombinedByTier.clear();
                    cfg.materialGoalsAccumulatedSeeded = false;
                    com.example.sbadditions.modules.SackScanner.forceRescan();

                    // Zero out every active goal's baseline too, so progress genuinely restarts
                    // from 0/target instead of needing to out-gain a stale baseline captured
                    // against the old (possibly corrupted) data.
                    List<MaterialGoalTracker.Goal> goals = MaterialGoalTracker.parseGoals(cfg.materialGoals);
                    List<String> rewritten = new java.util.ArrayList<>();
                    for (var g : goals) {
                        rewritten.add(new MaterialGoalTracker.Goal(
                            g.chainId(), g.tierId(), g.targetAmount(), 0.0, g.sackTracking()).rawConfigLine());
                    }
                    cfg.materialGoals = rewritten;

                    SBAdditionsConfig.save();
                    ctx.getSource().sendFeedback(Component.literal(
                        "[Goals] Reset all tracking data — sack cache, gain accumulators, and every "
                        + "active goal's progress now start from 0. Open your sacks again to rebuild live tracking."));
                    return 1;
                }))
            .then(ClientCommands.literal("open")
                .executes(ctx -> {
                    DeferredScreen.openSafely(new MaterialGoalScreen());
                    return 1;
                }));
    }

    /** "Stat Goals" — the lighter-weight goal category for progress that isn't a material chain
     *  (kill counts, and whatever gets added the same way later): just "statKey targetAmount", no
     *  tier/chain/sack concept. Shown in the same MaterialGoalHud alongside Material Goals. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> statGoalBranch() {

        return ClientCommands.literal("statgoal")
            .executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal(
                    "[Stat Goals] Usage: /ssbu statgoal <list|add <statKey> <amount>|remove <index>|clear>  "
                    + "— known stat keys: kill_<mobPattern> (e.g. kill_zombie — underscores = spaces within "
                    + "the pattern too, so kill_zombie_villager targets \"zombie villager\"; fed by KillTracker "
                    + "whenever a matching mob you attacked dies). Use + to match several mobs with one goal, "
                    + "e.g. kill_zombie+skeleton+spider counts a kill of ANY of the three toward the same goal. "
                    + "If two goals' patterns both match the same kill (e.g. kill_zombie and kill_zombie_villager), "
                    + "both get credited."));
                return 1;
            })
            .then(ClientCommands.literal("list")
                .executes(ctx -> {
                    var progress = StatGoalTracker.computeAll();
                    if (progress.isEmpty()) {
                        ctx.getSource().sendFeedback(Component.literal("[Stat Goals] None set. Use /ssbu statgoal add <statKey> <amount>"));
                        return 1;
                    }
                    ctx.getSource().sendFeedback(Component.literal("[Stat Goals] " + progress.size() + " active:"));
                    for (int i = 0; i < progress.size(); i++) {
                        var p = progress.get(i);
                        ctx.getSource().sendFeedback(Component.literal(String.format("  [%d] %s: %.0f / %.0f (%d%%)",
                            i, p.goal().statKey(), p.current(), p.goal().targetAmount(), (int) (p.fraction() * 100))));
                    }
                    return 1;
                }))
            .then(ClientCommands.literal("add")
                .then(ClientCommands.argument("statKey", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        if ("kill_".startsWith(prefix) || prefix.startsWith("kill_")) builder.suggest("kill_");
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("amount", DoubleArgumentType.doubleArg(0))
                        .executes(ctx -> {
                            String statKey = StringArgumentType.getString(ctx, "statKey").toLowerCase();
                            double amount  = DoubleArgumentType.getDouble(ctx, "amount");
                            SBAdditionsConfig.INSTANCE.statGoals.add(statKey + " " + amount);
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal("[Stat Goals] Added: " + statKey + " x" + amount));

                            return 1;
                        }))))
            .then(ClientCommands.literal("remove")
                .then(ClientCommands.argument("index", IntegerArgumentType.integer(0))
                    .executes(ctx -> {
                        int index = IntegerArgumentType.getInteger(ctx, "index");
                        List<String> goals = SBAdditionsConfig.INSTANCE.statGoals;
                        if (index < 0 || index >= goals.size()) {
                            ctx.getSource().sendFeedback(Component.literal("[Stat Goals] No goal at index " + index));
                            return 0;
                        }
                        String removed = goals.remove(index);
                        SBAdditionsConfig.save();
                        ctx.getSource().sendFeedback(Component.literal("[Stat Goals] Removed: " + removed));
                        return 1;
                    })))
            .then(ClientCommands.literal("clear")
                .executes(ctx -> {
                    SBAdditionsConfig.INSTANCE.statGoals.clear();
                    SBAdditionsConfig.save();
                    ctx.getSource().sendFeedback(Component.literal("[Stat Goals] Cleared all stat goals."));
                    return 1;
                }));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> configBranch() {

        return ClientCommands.literal("config")
            .executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal(
                    "[Config] Usage: /ssbu config <list|get <key>|set <key> <value>|export|import>  (" + CFG.size() + " keys)"));
                return 1;
            })
            .then(ClientCommands.literal("list")
                .executes(ctx -> {
                    ctx.getSource().sendFeedback(Component.literal("[Config] All settings:"));
                    CFG.forEach((k, ce) ->
                        ctx.getSource().sendFeedback(Component.literal("  " + k + " = " + ce.getter().get())));
                    return 1;
                }))
            .then(ClientCommands.literal("get")
                .then(ClientCommands.argument("key", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        CFG.keySet().stream().filter(k -> k.startsWith(prefix)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .executes(ctx -> {
                        String key = StringArgumentType.getString(ctx, "key");
                        CE ce = CFG.get(key);
                        if (ce == null) {
                            ctx.getSource().sendFeedback(Component.literal("[Config] Unknown key: " + key + "  (use /ssbu config list)"));
                            return 0;
                        }
                        ctx.getSource().sendFeedback(Component.literal("[Config] " + key + " = " + ce.getter().get()));
                        return 1;
                    })))
            .then(ClientCommands.literal("set")
                .then(ClientCommands.argument("key", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String prefix = builder.getRemaining().toLowerCase();
                        CFG.keySet().stream().filter(k -> k.startsWith(prefix)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("value", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String key = StringArgumentType.getString(ctx, "key");
                            String val = StringArgumentType.getString(ctx, "value");
                            CE ce = CFG.get(key);
                            if (ce == null) {
                                ctx.getSource().sendFeedback(Component.literal("[Config] Unknown key: " + key + "  (use /ssbu config list)"));
                                return 0;
                            }
                            String err = ce.setter().apply(val);
                            if (err != null) {
                                ctx.getSource().sendFeedback(Component.literal("[Config] Error: " + err));
                                return 0;
                            }
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal("[Config] " + key + " = " + ce.getter().get()));
                            return 1;
                        }))))
            .then(ClientCommands.literal("export")
                .executes(ctx -> {
                    String json = SBAdditionsConfig.exportJson();
                    net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(json);
                    ctx.getSource().sendFeedback(Component.literal(
                        "[Config] Copied your whole config to the clipboard (" + json.length() + " chars) — paste it anywhere to share it."));
                    return 1;
                }))
            .then(ClientCommands.literal("import")
                .executes(ctx -> {
                    String json = net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard();
                    if (json == null || json.isBlank()) {
                        ctx.getSource().sendFeedback(Component.literal("[Config] Clipboard is empty — copy a shared config first."));
                        return 0;
                    }
                    String err = SBAdditionsConfig.importJson(json);
                    if (err != null) {
                        ctx.getSource().sendFeedback(Component.literal("[Config] Import failed: " + err));
                        return 0;
                    }
                    ctx.getSource().sendFeedback(Component.literal("[Config] Imported config from clipboard. Reopen any open menu to see the new values."));
                    return 1;
                }));
    }

    /**
     * A "config" subcommand scoped to one feature's settings, so e.g. /ssbu toolswap config set stall_ticks 40
     * works with short keys instead of the global /ssbu config set toolswap.stall_ticks 40. Keys are just the
     * matching CFG entries with the "prefix." stripped — same underlying getters/setters, so either
     * form stays in sync with the other and with ModMenu.
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> scopedConfigBranch(
            String featureName, String prefix) {

        String dotPrefix = prefix + ".";
        var scoped = new LinkedHashMap<String, CE>();
        CFG.forEach((k, ce) -> { if (k.startsWith(dotPrefix)) scoped.put(k.substring(dotPrefix.length()), ce); });

        return ClientCommands.literal("config")
            .executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal(
                    "[" + featureName + "] Usage: /ssbu " + featureName + " config <list|get <key>|set <key> <value>>  ("
                        + scoped.size() + " keys)"));
                return 1;
            })
            .then(ClientCommands.literal("list")
                .executes(ctx -> {
                    ctx.getSource().sendFeedback(Component.literal("[" + featureName + "] Settings:"));
                    scoped.forEach((k, ce) ->
                        ctx.getSource().sendFeedback(Component.literal("  " + k + " = " + ce.getter().get())));
                    return 1;
                }))
            .then(ClientCommands.literal("get")
                .then(ClientCommands.argument("key", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String p = builder.getRemaining().toLowerCase();
                        scoped.keySet().stream().filter(k -> k.startsWith(p)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .executes(ctx -> {
                        String key = StringArgumentType.getString(ctx, "key");
                        CE ce = scoped.get(key);
                        if (ce == null) {
                            ctx.getSource().sendFeedback(Component.literal(
                                "[" + featureName + "] Unknown key: " + key + "  (use /ssbu " + featureName + " config list)"));
                            return 0;
                        }
                        ctx.getSource().sendFeedback(Component.literal("[" + featureName + "] " + key + " = " + ce.getter().get()));
                        return 1;
                    })))
            .then(ClientCommands.literal("set")
                .then(ClientCommands.argument("key", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        String p = builder.getRemaining().toLowerCase();
                        scoped.keySet().stream().filter(k -> k.startsWith(p)).forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .then(ClientCommands.argument("value", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String key = StringArgumentType.getString(ctx, "key");
                            String val = StringArgumentType.getString(ctx, "value");
                            CE ce = scoped.get(key);
                            if (ce == null) {
                                ctx.getSource().sendFeedback(Component.literal(
                                    "[" + featureName + "] Unknown key: " + key + "  (use /ssbu " + featureName + " config list)"));
                                return 0;
                            }
                            String err = ce.setter().apply(val);
                            if (err != null) {
                                ctx.getSource().sendFeedback(Component.literal("[" + featureName + "] Error: " + err));
                                return 0;
                            }
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal("[" + featureName + "] " + key + " = " + ce.getter().get()));
                            return 1;
                        }))));
    }

    /** A feature that only has scalar settings (no pattern/rule list) still gets its own top-level
     *  branch, e.g. /ssbu wind config set enabled true, instead of only being reachable via the
     *  global /ssbu config or ModMenu. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> configOnlyBranch(String name) {
        return ClientCommands.literal(name)
            .executes(ctx -> {
                openModMenu(CATEGORY_FOR_COMMAND.get(name));
                ctx.getSource().sendFeedback(Component.literal(
                    "[" + name + "] Usage: /ssbu " + name + " config <list|get <key>|set <key> <value>>"));
                return 1;
            })
            .then(scopedConfigBranch(name, name));
    }

    /** Matches Block Highlight's own per-pattern "flat"/"noflat"/"notexture"/"texture" keyword — see
     *  BlockHighlight's buildPatterns. Shared with the "set outlined" bulk command below so it stays
     *  in sync with the actual parser it's feeding tokens for. */
    private static boolean isFlatKeyword(String tok) {
        String l = tok.toLowerCase();
        return l.equals("flat") || l.equals("notexture") || l.equals("noflat") || l.equals("texture");
    }

    /** Matches Block Highlight's own per-pattern "exact"/"substring"/"contains" keyword — see
     *  BlockHighlight's buildPatterns. Shared with the "set outlined" bulk command below so it stays
     *  in sync with the actual parser it's feeding tokens for. */
    private static boolean isMatchModeKeyword(String tok) {
        String l = tok.toLowerCase();
        return l.equals("exact") || l.equals("substring") || l.equals("contains");
    }

    /** Matches Block Highlight's own per-pattern "glow0".."glow15" Emissive Level keyword — see
     *  BlockHighlight's buildPatterns/parseGlowKeyword. Shared with the "set outlined" bulk command
     *  below so it stays in sync with the actual parser it's feeding tokens for. */
    private static boolean isGlowKeyword(String tok) {
        String l = tok.toLowerCase();
        if (!l.startsWith("glow") || l.length() <= 4) return false;
        try {
            int level = Integer.parseInt(l.substring(4));
            return level >= 0 && level <= 15;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Matches Block Highlight's own per-pattern "nooutline"/"noborder" keyword — see
     *  BlockHighlight's buildPatterns. Shared with the "set outlined" bulk command below so it stays
     *  in sync with the actual parser it's feeding tokens for. */
    private static boolean isNoOutlineKeyword(String tok) {
        String l = tok.toLowerCase();
        return l.equals("nooutline") || l.equals("noborder");
    }

    /** Parses trailing keyword flags (flat/noflat, exact/substring, glow0-glow15, nooutline/
     *  noborder) starting at {@code fromIndex} in {@code tokens} — shared by the one-at-a-time
     *  "add color"/"add outlined" commands so they accept the same optional trailing
     *  flags the bulk "set outlined" parser and bare "add <full line>" already understand, instead
     *  of rejecting any extra token as "too many arguments." Returns the flags as a single string
     *  with a leading space per token (ready to append directly to an entry), or null (after
     *  sending an error via {@code ctx}) if any token isn't a recognized flag keyword. */
    private static String parseTrailingFlagsOrError(String[] tokens, int fromIndex,
            com.mojang.brigadier.context.CommandContext<net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> ctx, String label) {
        StringBuilder sb = new StringBuilder();
        for (int i = fromIndex; i < tokens.length; i++) {
            String t = tokens[i];
            if (t.isBlank()) continue;
            if (!(isFlatKeyword(t) || isMatchModeKeyword(t) || isGlowKeyword(t) || isNoOutlineKeyword(t))) {
                ctx.getSource().sendFeedback(Component.literal("[" + label + "] \"" + t
                    + "\" isn't a recognized flag (flat/noflat, exact/substring, glow0-glow15, nooutline/noborder)."));
                return null;
            }
            sb.append(' ').append(t);
        }
        return sb.toString();
    }

    /** The full per-pattern grammar parser — "pattern [fillColor [outlineColor]] [flatFlag]
     *  [matchFlag] [glowFlag] [nooutlineFlag]" or "pattern [fillColor] [flags...] outlineAnimated
     *  color1 color2 ..." per entry, groups consecutive tokens belonging to the SAME pattern
     *  together (so a trailing color/flag lands on the entry it modifies instead of becoming its
     *  own dangling, meaningless entry) — extracted from what was originally "set outlined"'s own
     *  parser so it can ALSO back bare "set"/"set list" for lists that opt into the full grammar
     *  (richSet, see blockListBranch), instead of leaving those on a naive whitespace split that
     *  silently destroys any multi-token entry. Used unconditionally by "set outlined" regardless
     *  of richSet, since typing that literal is already an explicit request for the full grammar. */
    private static List<String> parseSmartBulkEntries(String[] tokens) {
        List<String> list = new java.util.ArrayList<>();
        int i = 0;
        while (i < tokens.length) {
            String pattern = tokens[i];
            if (pattern.isBlank()) { i++; continue; }
            i++;
            StringBuilder entry = new StringBuilder(pattern);

            String fillTok = null;
            if (i < tokens.length && com.example.sbadditions.EspColor.parseColorTokenARGB(tokens[i], 255) != null) {
                fillTok = tokens[i]; i++;
                entry.append(' ').append(fillTok);
            }

            List<String> flagToks = new java.util.ArrayList<>();
            while (i < tokens.length && (isFlatKeyword(tokens[i]) || isMatchModeKeyword(tokens[i]) || isGlowKeyword(tokens[i]) || isNoOutlineKeyword(tokens[i]))) {
                flagToks.add(tokens[i]); i++;
            }

            if (i < tokens.length && tokens[i].equalsIgnoreCase("outlineAnimated")) {
                i++;
                for (String f : flagToks) entry.append(' ').append(f);
                entry.append(" outlineAnimated");
                while (i < tokens.length && com.example.sbadditions.EspColor.parseColorTokenARGB(tokens[i], 255) != null) {
                    entry.append(' ').append(tokens[i]); i++;
                }
            } else {
                i -= flagToks.size();
                if (fillTok != null && i < tokens.length
                        && com.example.sbadditions.EspColor.parseColorTokenARGB(tokens[i], 255) != null) {
                    entry.append(' ').append(tokens[i]); i++;
                }
                while (i < tokens.length && (isFlatKeyword(tokens[i]) || isMatchModeKeyword(tokens[i]) || isGlowKeyword(tokens[i]) || isNoOutlineKeyword(tokens[i]))) {
                    entry.append(' ').append(tokens[i]); i++;
                }
            }
            list.add(entry.toString());
        }
        return list;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> blockListBranch(
            String name, java.util.function.Supplier<List<String>> listGetter, String label) {
        return blockListBranch(name, listGetter, label, null, false);
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> blockListBranch(
            String name, java.util.function.Supplier<List<String>> listGetter, String label, String formatHint) {
        return blockListBranch(name, listGetter, label, formatHint, false);
    }

    /** @param richSet When true, bare "set <patterns>"/"set list <patterns>" use the same full
     *  per-pattern grammar parser as "set outlined" (see parseSmartBulkEntries) instead of a naive
     *  whitespace split — so a multi-token entry (pattern + color + flags) doesn't get shredded
     *  into meaningless separate list entries just because the user reached for plain "set"
     *  instead of remembering to type "set outlined". Only Block Highlight opts into this (its own
     *  entries can legitimately be multi-token); every other list reusing this shared branch keeps
     *  the naive split, since a plain multi-pattern list (e.g. "diamond_ore stone iron_ore") could
     *  otherwise get mis-grouped if any entry happened to share a name with a recognized color. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<
            net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> blockListBranch(
            String name, java.util.function.Supplier<List<String>> listGetter, String label, String formatHint, boolean richSet) {

        return ClientCommands.literal(name)
            .executes(ctx -> {
                openModMenu(CATEGORY_FOR_COMMAND.get(name));
                ctx.getSource().sendFeedback(Component.literal("[" + label + "] Usage: /ssbu " + name
                    + " <list|add <pattern>|remove <pattern>|set <patterns>|clear>  ("
                    + listGetter.get().size() + " entries currently)"));
                if (formatHint != null) ctx.getSource().sendFeedback(Component.literal("  Format: " + formatHint));
                return 1;
            })
            .then(ClientCommands.literal("list")
                .executes(ctx -> {
                    List<String> list = listGetter.get();
                    if (list.isEmpty()) {
                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] Empty."));
                    } else {
                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] " + list.size() + " entries:"));
                        for (int i = 0; i < list.size(); i++)
                            ctx.getSource().sendFeedback(Component.literal("  " + i + ": " + list.get(i)));
                    }
                    return 1;
                }))
            .then(ClientCommands.literal("add")
                // Bare "add <pattern...>" — takes the whole typed line as one raw entry, same as
                // before. Already works for "pattern color" and "pattern color outlineColor" too
                // (buildPatterns parses any list entry the same way regardless of how it was added),
                // the two explicit modes below just validate the color token(s) up front and build
                // the line for you instead of needing to type the exact syntax by hand.
                .then(ClientCommands.argument("pattern", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        String pattern = StringArgumentType.getString(ctx, "pattern").trim();
                        List<String> list = listGetter.get();
                        if (list.contains(pattern)) {
                            ctx.getSource().sendFeedback(Component.literal("[" + label + "] Already contains: " + pattern));
                            return 0;
                        }
                        list.add(pattern);
                        SBAdditionsConfig.save();
                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] Added: " + pattern));
                        return 1;
                    }))
                // "add color mithril gold [flags...]" — same as bare "add", spelled out explicitly
                // so it reads clearly alongside "add outlined" below, and validates that the color
                // token actually parses as a color before adding anything. Trailing flags (flat/
                // noflat, exact/substring, glow0-glow15, nooutline/noborder) are optional and, if
                // present, are validated and appended the same way "set outlined"'s bulk parser does.
                .then(ClientCommands.literal("color")
                    .then(ClientCommands.argument("pattern", StringArgumentType.string())
                        .then(ClientCommands.argument("colorAndFlags", StringArgumentType.greedyString())
                            .executes(ctx -> {
                                String pattern = StringArgumentType.getString(ctx, "pattern").trim();
                                String[] rest = StringArgumentType.getString(ctx, "colorAndFlags").trim().split("\\s+");
                                String colorTok = rest[0];
                                if (com.example.sbadditions.EspColor.parseColorTokenARGB(colorTok, 255) == null) {
                                    ctx.getSource().sendFeedback(Component.literal("[" + label + "] \"" + colorTok + "\" isn't a valid color (name or hex)."));
                                    return 0;
                                }
                                String flags = parseTrailingFlagsOrError(rest, 1, ctx, label);
                                if (flags == null) return 0;
                                String entry = pattern + " " + colorTok + flags;
                                List<String> list = listGetter.get();
                                if (list.contains(entry)) {
                                    ctx.getSource().sendFeedback(Component.literal("[" + label + "] Already contains: " + entry));
                                    return 0;
                                }
                                list.add(entry);
                                SBAdditionsConfig.save();
                                ctx.getSource().sendFeedback(Component.literal("[" + label + "] Added: " + entry));
                                return 1;
                            }))))
                // "add outlined mithril gold black [flags...]" — pattern + fill color + outline
                // color, one entry at a time (see "set outlined" above for the bulk version).
                // Trailing flags optional, same as "add color" above.
                .then(ClientCommands.literal("outlined")
                    .then(ClientCommands.argument("pattern", StringArgumentType.string())
                        .then(ClientCommands.argument("fillColor", StringArgumentType.string())
                            .then(ClientCommands.argument("outlineColorAndFlags", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String pattern = StringArgumentType.getString(ctx, "pattern").trim();
                                    String fillTok = StringArgumentType.getString(ctx, "fillColor").trim();
                                    String[] rest = StringArgumentType.getString(ctx, "outlineColorAndFlags").trim().split("\\s+");
                                    String outlineTok = rest[0];
                                    if (com.example.sbadditions.EspColor.parseColorTokenARGB(fillTok, 255) == null) {
                                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] \"" + fillTok + "\" isn't a valid color (name or hex)."));
                                        return 0;
                                    }
                                    if (com.example.sbadditions.EspColor.parseColorTokenARGB(outlineTok, 255) == null) {
                                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] \"" + outlineTok + "\" isn't a valid color (name or hex)."));
                                        return 0;
                                    }
                                    String flags = parseTrailingFlagsOrError(rest, 1, ctx, label);
                                    if (flags == null) return 0;
                                    String entry = pattern + " " + fillTok + " " + outlineTok + flags;
                                    List<String> list = listGetter.get();
                                    if (list.contains(entry)) {
                                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] Already contains: " + entry));
                                        return 0;
                                    }
                                    list.add(entry);
                                    SBAdditionsConfig.save();
                                    ctx.getSource().sendFeedback(Component.literal("[" + label + "] Added: " + entry));
                                    return 1;
                                }))))))
            .then(ClientCommands.literal("remove")
                .then(ClientCommands.argument("pattern", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        String pattern = StringArgumentType.getString(ctx, "pattern").trim();
                        List<String> list = listGetter.get();
                        if (list.remove(pattern)) {
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal("[" + label + "] Removed: " + pattern));
                            return 1;
                        }
                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] Not found: " + pattern));
                        return 0;
                    })))
            .then(ClientCommands.literal("set")
                // Bare "set <patterns>" — for richSet lists (Block Highlight), uses the same full
                // grammar parser as "set outlined" (see parseSmartBulkEntries), so typing plain
                // "set" instead of remembering "set outlined" doesn't shred a multi-token entry
                // (pattern + color + flags) into meaningless separate list entries. Every other
                // list keeps a plain whitespace-split (no colors, one pattern per token) — kept as
                // the catch-all fallback alongside the two explicit modes below, which only kick in
                // when the very next word is literally "list" or "color".
                .then(ClientCommands.argument("patterns", StringArgumentType.greedyString())
                    .executes(ctx -> {
                        String[] tokens = StringArgumentType.getString(ctx, "patterns").trim().split("\\s+");
                        List<String> list = listGetter.get();
                        list.clear();
                        if (richSet) {
                            list.addAll(parseSmartBulkEntries(tokens));
                        } else {
                            for (String t : tokens) if (!t.isBlank()) list.add(t);
                        }
                        SBAdditionsConfig.save();
                        ctx.getSource().sendFeedback(Component.literal("[" + label + "] Set to: " + list));
                        return 1;
                    }))
                // "set list a b c" — same behavior as bare "set" above (richSet-aware), spelled out
                // explicitly so it reads clearly alongside "set color" below.
                .then(ClientCommands.literal("list")
                    .then(ClientCommands.argument("patterns", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String[] tokens = StringArgumentType.getString(ctx, "patterns").trim().split("\\s+");
                            List<String> list = listGetter.get();
                            list.clear();
                            if (richSet) {
                                list.addAll(parseSmartBulkEntries(tokens));
                            } else {
                                for (String t : tokens) if (!t.isBlank()) list.add(t);
                            }
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal("[" + label + "] Set to: " + list));
                            return 1;
                        })))
                // "set color mithril gold prismarine 00ffff" — alternating pattern/color pairs,
                // replacing the whole list with entries in the same "pattern color" format `add`
                // already accepts on a single line — a bulk version of that. For richSet lists
                // (Block Highlight), routes through the same full grammar parser as bare "set"/
                // "set outlined" (see parseSmartBulkEntries) instead of the plain pair-matching
                // below, so a trailing flag ("noflat", "glow15", ...) lands on the pattern it
                // modifies instead of becoming its own dangling entry.
                .then(ClientCommands.literal("color")
                    .then(ClientCommands.argument("pairs", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String[] tokens = StringArgumentType.getString(ctx, "pairs").trim().split("\\s+");
                            List<String> list = listGetter.get();
                            list.clear();
                            if (richSet) {
                                list.addAll(parseSmartBulkEntries(tokens));
                            } else {
                                int i = 0;
                                while (i < tokens.length) {
                                    String pattern = tokens[i];
                                    if (pattern.isBlank()) { i++; continue; }
                                    if (i + 1 < tokens.length && com.example.sbadditions.EspColor.parseColorTokenARGB(tokens[i + 1], 255) != null) {
                                        list.add(pattern + " " + tokens[i + 1]);
                                        i += 2;
                                    } else {
                                        list.add(pattern); // dangling/unrecognized color token — keep the pattern, no color
                                        i += 1;
                                    }
                                }
                            }
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal("[" + label + "] Set to: " + list));
                            return 1;
                        })))
                // "set outlined mithril gold ff00ff prismarine 00ffff 000000" — pattern/fill/outline
                // triples, replacing the whole list with entries in the same "pattern fillColor
                // outlineColor [flatFlag]" / "pattern fillColor [flatFlag] outlineAnimated c1 c2 ..."
                // format `add` already accepts on a single line (see BlockHighlight's buildPatterns)
                // — a bulk version of that, understanding the full per-pattern grammar (flat/noflat,
                // exact/substring, glow0-glow15, outlineAnimated) so those keywords land on the SAME
                // entry as the pattern they modify instead of getting split into their own dangling
                // (and meaningless) entries.
                // Shared here (not written per-feature) so it's available on every list this same
                // "set" branch already covers — most lists' own matching logic just ignores the
                // extra trailing token(s) if that feature has no outline concept of its own.
                .then(ClientCommands.literal("outlined")
                    .then(ClientCommands.argument("triples", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String[] tokens = StringArgumentType.getString(ctx, "triples").trim().split("\\s+");
                            List<String> list = listGetter.get();
                            list.clear();
                            list.addAll(parseSmartBulkEntries(tokens));
                            SBAdditionsConfig.save();
                            ctx.getSource().sendFeedback(Component.literal("[" + label + "] Set to: " + list));
                            return 1;
                        }))))
            .then(ClientCommands.literal("clear")
                .executes(ctx -> {
                    listGetter.get().clear();
                    SBAdditionsConfig.save();
                    ctx.getSource().sendFeedback(Component.literal("[" + label + "] Cleared."));
                    return 1;
                }));
    }
}
