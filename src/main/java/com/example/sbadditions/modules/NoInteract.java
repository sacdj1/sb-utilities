package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import org.lwjgl.glfw.GLFW;

public class NoInteract {

    private static KeyMapping breakToggleKey;
    private static KeyMapping interactToggleKey;

    @SuppressWarnings("deprecation")
    public static void init() {
        breakToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.no-break",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_WORLD_2,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));

        interactToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.no-interact",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_8,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (breakToggleKey.consumeClick()) {
                SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                cfg.noBreakEnabled = !cfg.noBreakEnabled;
                SBAdditionsConfig.save();
                if (mc.player != null) // Stream Mode: even the toggle confirmation is a cheat tell
                    mc.player.sendOverlayMessage(Component.literal("[No Break] " + (cfg.noBreakEnabled ? "ON" : "OFF")));
            }
            while (interactToggleKey.consumeClick()) {
                SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                cfg.noInteractEnabled = !cfg.noInteractEnabled;
                SBAdditionsConfig.save();
                if (mc.player != null) // Stream Mode: even the toggle confirmation is a cheat tell
                    mc.player.sendOverlayMessage(Component.literal("[No Interact] " + (cfg.noInteractEnabled ? "ON" : "OFF")));
            }
        });

        // ── No Break — left-click mining ──────────────────────────────────────
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!world.isClientSide()) return InteractionResult.PASS;
            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
            if (!cfg.noBreakEnabled) return InteractionResult.PASS;
            net.minecraft.world.level.block.Block blk = world.getBlockState(pos).getBlock();
            String blockId   = BuiltInRegistries.BLOCK.getKey(blk).toString();
            String blockName = blk.getName().getString().toLowerCase();
            // Rules fully govern any block they cover — allowed with the right tool, blocked
            // without it — completely independent of the general list's whitelist/blacklist mode.
            // Only a block no rule mentions at all falls through to that general list.
            RuleOutcome ruleOutcome = evaluateRules(blockId, blockName, player.getMainHandItem(), cfg.noBreakRules);
            if (ruleOutcome == RuleOutcome.ALLOWED) return InteractionResult.PASS;
            if (ruleOutcome == RuleOutcome.BLOCKED) return InteractionResult.FAIL;
            if (isBreakActive(Minecraft.getInstance(), cfg) && shouldBreakBlock(blockId, blockName, cfg))
                return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
            if (!cfg.noBreakEnabled) return;
            if (mc.player == null || mc.level == null || !mc.options.keyAttack.isDown()) return;
            if (mc.hitResult instanceof BlockHitResult bhr) {
                net.minecraft.world.level.block.Block blk = mc.level.getBlockState(bhr.getBlockPos()).getBlock();
                String blockId   = BuiltInRegistries.BLOCK.getKey(blk).toString();
                String blockName = blk.getName().getString().toLowerCase();
                RuleOutcome ruleOutcome = evaluateRules(blockId, blockName, mc.player.getMainHandItem(), cfg.noBreakRules);
                boolean block = ruleOutcome == RuleOutcome.BLOCKED
                    || (ruleOutcome == RuleOutcome.NOT_COVERED && isBreakActive(mc, cfg) && shouldBreakBlock(blockId, blockName, cfg));
                if (block) mc.gameMode.stopDestroyBlock();
            }
        });

        // ── No Interact — right-click interactions ────────────────────────────
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!world.isClientSide()) return InteractionResult.PASS;
            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
            if (!cfg.noInteractEnabled) return InteractionResult.PASS;
            net.minecraft.world.level.block.Block blk = world.getBlockState(hitResult.getBlockPos()).getBlock();
            String blockId   = BuiltInRegistries.BLOCK.getKey(blk).toString();
            String blockName = blk.getName().getString().toLowerCase();
            // Rules fully govern any block they cover — allowed with the right tool, blocked
            // without it — completely independent of the general list's whitelist/blacklist mode.
            // Only a block no rule mentions at all falls through to that general list.
            RuleOutcome ruleOutcome = evaluateRules(blockId, blockName, player.getMainHandItem(), cfg.noInteractRules);
            if (ruleOutcome == RuleOutcome.ALLOWED) return InteractionResult.PASS;
            if (ruleOutcome == RuleOutcome.BLOCKED) return InteractionResult.FAIL;
            // Global always-block list (respects tool filter + preventUse flag).
            if (!isInteractActive(Minecraft.getInstance(), cfg)) return InteractionResult.PASS;
            if (cfg.noInteractPreventAbility) return InteractionResult.FAIL;
            if (!cfg.noInteractPreventUse) return InteractionResult.PASS;
            return shouldInteractBlock(blockId, blockName, cfg) ? InteractionResult.FAIL : InteractionResult.PASS;
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!world.isClientSide()) return InteractionResult.PASS;
            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
            if (!isInteractActive(Minecraft.getInstance(), cfg) || !cfg.noInteractPreventAbility)
                return InteractionResult.PASS;
            return InteractionResult.FAIL;
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!world.isClientSide()) return InteractionResult.PASS;
            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
            if (!isInteractActive(Minecraft.getInstance(), cfg) || !cfg.noInteractPreventAbility)
                return InteractionResult.PASS;
            return InteractionResult.FAIL;
        });
    }

    private static boolean isBreakActive(Minecraft mc, SBAdditionsConfig cfg) {
        return cfg.noBreakEnabled && mc.player != null;
    }

    private static boolean isInteractActive(Minecraft mc, SBAdditionsConfig cfg) {
        return cfg.noInteractEnabled && mc.player != null;
    }

    private static boolean shouldBreakBlock(String blockId, String blockName, SBAdditionsConfig cfg) {
        boolean inList = matchesAny(blockId, blockName, cfg.noBreakBlocks);
        return cfg.noBreakWhitelist ? !inList : inList;
    }

    private static boolean shouldInteractBlock(String blockId, String blockName, SBAdditionsConfig cfg) {
        boolean inList = matchesAny(blockId, blockName, cfg.noInteractBlocks);
        return cfg.noInteractWhitelist ? !inList : inList;
    }

    /** A block a rules list has something to say about is either explicitly ALLOWED (right tool
     *  held) or explicitly BLOCKED (a rule covers this block, but not with the currently held
     *  tool) — both take priority over the general block list, completely independent of its own
     *  whitelist/blacklist mode. NOT_COVERED means no rule mentions this block at all, so the
     *  general list gets the final say. */
    private enum RuleOutcome { NOT_COVERED, ALLOWED, BLOCKED }

    /**
     * Entry formats:
     *  - Legacy: "blockPattern toolPattern" — covers blockPattern, requires toolPattern.
     *  - New: "toolPattern W|B block1,block2,..." — covers the listed blocks (W) or everything
     *    except them (B), requires toolPattern. Each rule carries its own W/B mode, independent of
     *    the feature's global whitelist/blacklist toggle.
     */
    private static RuleOutcome evaluateRules(String blockId, String blockName,
                                              ItemStack held, java.util.List<String> rules) {
        if (rules == null || rules.isEmpty()) return RuleOutcome.NOT_COVERED;
        boolean covered = false;
        for (String rule : rules) {
            if (rule == null || rule.isBlank()) continue;
            String[] parts = rule.trim().split("\\s+", 3);
            if (parts.length < 2) continue;

            // New format: toolPat W|B block1, block2, ...
            if (parts.length >= 3 && (parts[1].equalsIgnoreCase("W") || parts[1].equalsIgnoreCase("B"))) {
                boolean whitelist = parts[1].equalsIgnoreCase("W");
                boolean inList = false;
                for (String bp : parts[2].split(",")) {
                    if (SBAdditionsConfig.matchesBlock(blockId, blockName, bp.trim())) { inList = true; break; }
                }
                if (!(whitelist ? inList : !inList)) continue; // this rule doesn't concern this block at all
                covered = true;
                if (matchesToolName(held, java.util.List.of(parts[0]))) return RuleOutcome.ALLOWED;
                continue;
            }

            // Legacy format: blockPat toolPat
            if (!SBAdditionsConfig.matchesBlock(blockId, blockName, parts[0])) continue;
            covered = true;
            if (matchesToolName(held, java.util.List.of(parts[1]))) return RuleOutcome.ALLOWED;
        }
        return covered ? RuleOutcome.BLOCKED : RuleOutcome.NOT_COVERED;
    }

    private static boolean matchesToolName(ItemStack stack, java.util.List<String> patterns) {
        if (stack.isEmpty()) return false;
        String displayName = stack.getHoverName().getString().toLowerCase();
        for (String p : patterns) {
            if (p != null && !p.isBlank() && displayName.contains(p.toLowerCase().replace('_', ' ')))
                return true;
        }
        return false;
    }

    static boolean matchesAny(String blockId, String blockName, java.util.List<String> patterns) {
        if (patterns == null) return false;
        for (String p : patterns) {
            if (p == null || p.isBlank()) continue;
            if (SBAdditionsConfig.matchesBlock(blockId, blockName, p)) return true;
        }
        return false;
    }
}
