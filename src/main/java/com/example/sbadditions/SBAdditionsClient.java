package com.example.sbadditions;

import com.example.sbadditions.modules.AutoThrowExpBottles;
import com.example.sbadditions.modules.MaterialGoalHud;
import com.example.sbadditions.modules.MenuThrottleDetector;
import com.example.sbadditions.modules.MaterialGoalScreen;
import com.example.sbadditions.modules.NoInteract;
import com.example.sbadditions.modules.SackScanner;
import com.example.sbadditions.modules.StatusToast;
import com.example.sbadditions.modules.TeleportGuard;
import com.example.sbadditions.modules.ToolSwapper;
import com.example.sbadditions.modules.TpsHud;
import com.example.sbadditions.modules.WindHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class SBAdditionsClient implements ClientModInitializer {

    @SuppressWarnings("deprecation")
    @Override
    public void onInitializeClient() {
        SBAdditionsConfig.load();
        ConfigProfiles.ensureBootstrapped();
        Commands.init();
        // Registered early, before any feature (NoInteract, in particular) that hooks the same
        // UseItemCallback/UseBlockCallback events and can return a non-PASS result — Fabric's
        // ActionResult-backed events stop calling further listeners the moment one returns
        // non-PASS, so a later-registered TeleportGuard would silently never see the click at all
        // whenever No Interact's "Prevent Ability" (or a block-specific No Interact rule) swallowed
        // it first. TeleportGuard's own listeners are pure observers — always return PASS, never
        // block anything — so registering first is free: it just guarantees it always gets to
        // record the click before anything else decides to short-circuit the chain.
        TeleportGuard.init();
        TpsHud.init();
        com.example.sbadditions.modules.HeldItemHud.init();
        WindHud.init();
        NoInteract.init();
        ToolSwapper.init();
        SackScanner.init();
        com.example.sbadditions.modules.MaterialGainTracker.init();
        AutoThrowExpBottles.init();
        MaterialGoalHud.init();
        MenuThrottleDetector.init();
        StatusToast.init();
        com.example.sbadditions.modules.CreeperWarning.init();
        com.example.sbadditions.modules.AngryMobWarning.init();
        com.example.sbadditions.modules.BlockHighlight.init();
        com.example.sbadditions.modules.MobHitbox.init();
        com.example.sbadditions.modules.DeployHelper.init();
        com.example.sbadditions.modules.OptimalMiningHelper.init();
        com.example.sbadditions.modules.AttackableIndicator.init();
        com.example.sbadditions.modules.KillTracker.init();
        com.example.sbadditions.modules.TooltipScroll.init();

        KeyMapping goalScreenKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.goal-screen",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_6,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (goalScreenKey.wasPressed()) {
                if (mc.screen == null) mc.setScreen(new MaterialGoalScreen());
            }
        });

        KeyMapping configKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.config-overview",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_9,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (configKey.wasPressed()) {
                if (mc.player == null) return;
                SBAdditionsConfig c = SBAdditionsConfig.INSTANCE;
                mc.player.sendMessage(Component.literal("=== SB Utilities — click to toggle ===").formatted(ChatFormatting.GOLD), false);
                mc.player.sendMessage(row("Wind HUD",     "wind.enabled",            c.windEnabled)
                    .append("  ").append(row("Tool Swap",    "toolswap.enabled",        c.toolSwapEnabled)), false);
                mc.player.sendMessage(row("Weapon Swap",  "toolswap.weapon_enabled",  c.toolSwapWeaponEnabled)
                    .append("  ").append(row("No Break",     "nobreak.enabled",         c.noBreakEnabled)), false);
                mc.player.sendMessage(row("No Interact",  "nointeract.enabled",       c.noInteractEnabled)
                    .append("  ").append(row("TPS HUD",      "hud.tps",                 c.hudTpsEnabled)), false);
                mc.player.sendMessage(row("Material Goals", "goal.hud",              c.materialGoalsHudEnabled)
                    .append("  ").append(row("Invis Nametags", "invisplayer.show_nametag", c.invisPlayerShowNameTag)), false);
                mc.player.sendMessage(row("Mining Stall Detect", "toolswap.stall_detection", c.miningStallDetectionEnabled)
                    .append("  ").append(row("Menu Limit Detect", "throttle.enabled", c.menuThrottleDetectionEnabled)), false);
                mc.player.sendMessage(row("Block Highlight", "blockhighlight.enabled", c.blockHighlightEnabled)
                    .append("  ").append(row("Deploy Helper", "deployhelper.enabled", c.deployHelperEnabled)), false);
                mc.player.sendMessage(row("Creeper Warning", "creeperwarning.enabled", c.creeperWarningEnabled)
                    .append("  ").append(row("Angry Mob Warning", "angrymob.enabled", c.angryMobWarningEnabled)), false);
                mc.player.sendMessage(row("Mob Hitbox", "mob.enabled", c.mobHitboxEnabled), false);
            }
        });

        KeyMapping profileScreenKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.profile-screen",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT_CONTROL,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (profileScreenKey.wasPressed()) {
                if (mc.screen == null) mc.setScreen(new ConfigProfileScreen());
            }
        });

        KeyMapping hudEditKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.hud-edit-mode",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_ADD,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (hudEditKey.wasPressed()) {
                SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                cfg.hudEditMode = !cfg.hudEditMode;
                SBAdditionsConfig.save();
                if (mc.screen == null && !cfg.hudEditMode) mc.mouseHandler.lockCursor();
                if (mc.player != null)
                    mc.player.sendMessage(Component.literal(
                        "[HUD Edit Mode] " + (cfg.hudEditMode ? "ON — drag any HUD element with the mouse" : "OFF")), true);
            }
            // Dragging HUD elements needs an actual free-moving cursor, not the normal in-game
            // grabbed/hidden mouse (which just rotates the camera) — vanilla re-grabs the cursor
            // every frame whenever no Screen is open, so a one-time unlockCursor() call on toggle
            // gets immediately undone; this has to keep re-asserting it every tick instead.
            if (SBAdditionsConfig.INSTANCE.hudEditMode && mc.screen == null && mc.mouseHandler.isCursorLocked()) {
                mc.mouseHandler.unlockCursor();
            }
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "hud_edit_mode_banner"), (ctx, tickCounter) -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (!SBAdditionsConfig.INSTANCE.hudEditMode || mc.screen != null) return;
            String msg = "HUD EDIT MODE — drag HUD elements with the mouse, press Numpad + to exit";
            int w = mc.font.getWidth(msg);
            int x = mc.getWindow().getScaledWidth() / 2 - w / 2;
            ctx.fill(x - 4, 2, x + w + 4, 14, 0xA0000000);
            ctx.text(mc.font, msg, x, 4, 0xFFFFFF55, true);
        });
    }

    private static MutableComponent row(String label, String key, boolean value) {
        String cmd = "/ssbu config set " + key + " toggle";
        Style style = Style.EMPTY.withClickEvent(new ClickEvent.RunCommand(cmd));
        MutableComponent status = value
            ? Component.literal("[ON]").formatted(ChatFormatting.GREEN)
            : Component.literal("[OFF]").formatted(ChatFormatting.RED);
        return Component.literal(label + ": ").formatted(ChatFormatting.WHITE).append(status.setStyle(style));
    }
}
