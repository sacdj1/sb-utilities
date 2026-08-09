package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import org.lwjgl.glfw.GLFW;

public class ToolSwapper {

    // State machine for inventory-based swaps:
    // 0 = idle, 1 = inventory opened (wait 1 tick), 2 = perform click + close
    private static int swapPhase      = 0;
    private static int pendingInvSlot = -1; // handler slot index (9-35)
    private static int pendingHotbar  = -1; // hotbar slot to swap into (0-8)

    private static int pauseMiningTicks = 0; // ticks remaining where block-break is suppressed after a swap

    private static boolean blockNextAttack = false;
    private static net.minecraft.world.entity.Entity pendingAttackTarget = null;

    // Mining stall detection: tracks vanilla's own local break-stage (0-9) while attack is
    // continuously held on the same block. Resets the moment attack is released or the target
    // changes, so a fresh press never inherits a stale "stuck" state.
    private static net.minecraft.core.BlockPos stallBlockPos       = null;
    private static int     stallTicksSinceChange     = 0;
    private static int     stallPauseTicks           = 0;
    private static int     miningStallCount          = 0;

    private static boolean stallHudDragging    = false;
    private static double  stallHudDragOffsetX = 0;
    private static double  stallHudDragOffsetY = 0;

    public static boolean consumeBlockNextAttack() {
        if (blockNextAttack) { blockNextAttack = false; return true; }
        return false;
    }

    private static KeyMapping toggleKey;
    private static KeyMapping weaponSwapKey;

    @SuppressWarnings("deprecation")
    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.tool-swap",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_WORLD_1,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        weaponSwapKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.weapon-swap",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_0,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (toggleKey.consumeClick()) {
                SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                cfg.toolSwapEnabled = !cfg.toolSwapEnabled;
                SBAdditionsConfig.save();
                if (mc.player != null)
                    mc.player.sendOverlayMessage(
                        Component.literal("[Tool Swap] " + (cfg.toolSwapEnabled ? "ON" : "OFF")));
            }
            while (weaponSwapKey.consumeClick()) {
                SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                cfg.toolSwapWeaponEnabled = !cfg.toolSwapWeaponEnabled;
                SBAdditionsConfig.save();
                if (mc.player != null)
                    mc.player.sendOverlayMessage(
                        Component.literal("[Weapon Swap] " + (cfg.toolSwapWeaponEnabled ? "ON" : "OFF")));
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(ToolSwapper::onTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "tool_swapper_stall_hud"), ToolSwapper::renderStallHud);
    }

    private static void renderStallHud(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.miningStallHudEnabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        var tr = mc.font;
        String label = "Mining Stalls: " + miningStallCount;
        int padX = 5, padY = 4;
        int boxW = tr.width(label) + padX * 2;
        int boxH = tr.lineHeight + padY * 2;

        if (cfg.hudEditMode && mc.screen == null) {
            long    win  = mc.getWindow().handle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getGuiScale();
            int     mx   = (int) (mc.mouseHandler.xpos() / sc);
            int     my   = (int) (mc.mouseHandler.ypos() / sc);

            boolean over = mx >= cfg.miningStallHudX && mx <= cfg.miningStallHudX + boxW
                        && my >= cfg.miningStallHudY && my <= cfg.miningStallHudY + boxH;

            if (down && (over || stallHudDragging)) {
                if (!stallHudDragging) {
                    stallHudDragOffsetX = mx - cfg.miningStallHudX;
                    stallHudDragOffsetY = my - cfg.miningStallHudY;
                    stallHudDragging    = true;
                }
                int sw = mc.getWindow().getGuiScaledWidth();
                int sh = mc.getWindow().getGuiScaledHeight();
                cfg.miningStallHudX = Math.max(0, Math.min(sw - boxW, (int) (mx - stallHudDragOffsetX)));
                cfg.miningStallHudY = Math.max(0, Math.min(sh - boxH, (int) (my - stallHudDragOffsetY)));
            } else if (!down && stallHudDragging) {
                stallHudDragging = false;
                SBAdditionsConfig.save();
            }
        }

        int x = cfg.miningStallHudX;
        int y = cfg.miningStallHudY;
        ctx.fill(x, y, x + boxW, y + boxH, 0x90000000);
        ctx.text(tr, label, x + padX, y + padY, 0xFFFFFFFF, true);
    }

    private static void onTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

        if (pendingAttackTarget != null) {
            net.minecraft.world.entity.Entity target = pendingAttackTarget;
            pendingAttackTarget = null;
            if (!target.isRemoved()) mc.gameMode.attackEntity(mc.player, target);
        }

        if (pauseMiningTicks > 0) {
            pauseMiningTicks--;
            abortMining(mc);
        }

        if (stallPauseTicks > 0) {
            stallPauseTicks--;
            abortMining(mc);
        }
        if (cfg.miningStallDetectionEnabled) tickStallDetection(mc, cfg);

        if (swapPhase > 0) {
            tickSwap(mc);
            return;
        }

        if (!cfg.toolSwapEnabled) return;
        if (mc.screen != null) return;

        // Pickobulus is a ranged AOE ability, not a touch-mining tool — a rule that swaps TO
        // Pickobulus specifically (tool token matches toolSwapPickobulusPattern) ignores the
        // breaking/crouching gates and looks further than normal reach while it's off cooldown,
        // scoped per-rule below so it doesn't loosen gating for unrelated rules.
        boolean pickobulusReady = cfg.toolSwapPickobulusOverride && isPickobulusReady(mc, cfg);
        boolean normalGateOk = (!cfg.toolSwapOnlyBreaking  || mc.options.keyAttack.isPressed())
                             && (!cfg.toolSwapOnlyCrouching || mc.player.isShiftKeyDown());
        if (!pickobulusReady && !normalGateOk) return;
        if (cfg.toolSwapPreventOnWeapon && isWeapon(mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()))) return;

        // Weapon swap: only skip block rules if a weapon rule actually matched.
        if (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult ehr
                && cfg.toolSwapWeaponEnabled
                && (!cfg.toolSwapWeaponOnlyBreaking  || mc.options.keyAttack.isPressed())
                && (!cfg.toolSwapWeaponOnlyCrouching || mc.player.isShiftKeyDown())) {
            net.minecraft.world.entity.Entity entity = ehr.getEntity();
            for (String ruleStr : cfg.toolSwapWeaponRules) {
                if (ruleStr == null || ruleStr.isBlank()) continue;
                String[] parts = ruleStr.trim().split("\\s+", 2);
                if (parts.length < 2) continue;
                String entityPat = parts[0].toLowerCase().replace('_', ' ');
                String weaponPat = parts[1].trim();
                if (!matchesEntityPat(entity, entityPat, mc)) continue;
                int curSlot = mc.player.getInventory().getSelectedSlot();
                if (!matchesItem(mc.player.getInventory().getItem(curSlot), weaponPat, cfg.toolSwapWildcard)) {
                    for (int i = 0; i < 9; i++) {
                        if (matchesItem(mc.player.getInventory().getItem(i), weaponPat, cfg.toolSwapWildcard)) {
                            mc.player.getInventory().setSelectedSlot(i);
                            if (cfg.toolSwapPauseMining) { abortMining(mc); pauseMiningTicks = 1; }
                            if (cfg.weaponSwapAttackOnSwap) { blockNextAttack = true; pendingAttackTarget = entity; }
                            break;
                        }
                    }
                }
                return; // rule matched — skip block rules
            }
            // no weapon rule matched — fall through to block rules
        }

        BlockHitResult normalBhr = null;
        if (mc.hitResult instanceof BlockHitResult nb && nb.getType() == HitResult.Type.BLOCK) normalBhr = nb;
        BlockHitResult pickobulusBhr = pickobulusReady ? extendedBlockRaycast(mc, cfg.toolSwapPickobulusRange) : null;
        if (normalBhr == null && pickobulusBhr == null) return;

        String currentArea = getCurrentArea(mc);

        for (String ruleStr : cfg.toolSwapRules) {
            if (ruleStr == null || ruleStr.isBlank()) continue;
            String[] parts = ruleStr.trim().split("\\s+", 3);
            if (parts.length < 2) continue;
            String blockPat = parts[0];
            String toolPat  = parts[1].trim();

            boolean isPickobulusRule = pickobulusReady && toolPat.equalsIgnoreCase(cfg.toolSwapPickobulusPattern.trim());
            if (!isPickobulusRule && !normalGateOk) continue;
            BlockHitResult bhr = isPickobulusRule ? pickobulusBhr : normalBhr;
            if (bhr == null) continue;

            if (parts.length >= 3) {
                String areaPat = parts[2].trim().toLowerCase().replace('_', ' ');
                if (!currentArea.contains(areaPat)) continue;
            }

            net.minecraft.world.level.block.Block blk = mc.level.getBlockState(bhr.getBlockPos()).getBlock();
            String blockId   = BuiltInRegistries.BLOCK.getKey(blk).toString();
            String blockName = blk.getName().getString().toLowerCase();
            if (!matchesBlock(blockId, blockName, blockPat, cfg.toolSwapWildcard)) continue;

            int curSlot = mc.player.getInventory().getSelectedSlot();
            if (matchesItem(mc.player.getInventory().getItem(curSlot), toolPat, cfg.toolSwapWildcard)) break;

            boolean found = false;
            for (int i = 0; i < 9; i++) {
                if (matchesItem(mc.player.getInventory().getItem(i), toolPat, cfg.toolSwapWildcard)) {
                    mc.player.getInventory().setSelectedSlot(i);
                    if (cfg.toolSwapPauseMining) { abortMining(mc); pauseMiningTicks = 1; }
                    found = true;
                    break;
                }
            }

            if (!found && cfg.toolSwapSearchInventory) {
                for (int i = 9; i < 36; i++) {
                    if (matchesItem(mc.player.getInventory().getItem(i), toolPat, cfg.toolSwapWildcard)) {
                        pendingInvSlot = i;
                        pendingHotbar  = curSlot;
                        mc.setScreen(new InventoryScreen(mc.player));
                        swapPhase = 1;
                        break;
                    }
                }
            }
            break;
        }
    }

    private static void tickSwap(Minecraft mc) {
        if (swapPhase == 1) {
            swapPhase = 2;
        } else if (swapPhase == 2) {
            mc.gameMode.handleContainerInput(
                mc.player.inventoryMenu.containerId,
                pendingInvSlot,
                pendingHotbar,
                ContainerInput.SWAP,
                mc.player
            );
            mc.player.closeContainer();
            swapPhase      = 0;
            pendingInvSlot = -1;
            pendingHotbar  = -1;
        }
    }

    /**
     * Detects when you've been continuously holding attack on the same block for a while without
     * actually breaking it, and briefly aborts mining so it doesn't grind indefinitely. Ground
     * truth (the block itself, whether it's still there) rather than vanilla's local break-stage
     * animation ({@code ClientPlayerInteractionManager.getBlockBreakingProgress()}) — that's
     * calculated purely client-side from vanilla mining-speed math, but Hypixel SkyBlock's actual
     * mining speed is server-authoritative and custom, so the client-side crack overlay can cycle
     * or advance independently of real progress and rarely reads as "stuck" even when you
     * genuinely are. Releasing attack or switching targets resets tracking immediately, so a
     * fresh press never inherits stale state.
     */
    private static void tickStallDetection(Minecraft mc, SBAdditionsConfig cfg) {
        boolean holding = mc.options.keyAttack.isPressed() && mc.gameMode.isBreakingBlock();
        if (!holding) {
            stallBlockPos = null;
            stallTicksSinceChange = 0;
            return;
        }

        net.minecraft.core.BlockPos pos =
            mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK
                ? bhr.getBlockPos() : null;
        if (pos != null && mc.level != null && isStallIgnoredBlock(mc, cfg, pos)) {
            // Never tracked at all — holding attack on one of these (e.g. a Puzzler puzzle torch)
            // for a long time is normal, intentional behavior, not a real stall.
            stallBlockPos = null;
            stallTicksSinceChange = 0;
            return;
        }
        if (pos == null || !pos.equals(stallBlockPos)) {
            stallBlockPos = pos;
            stallTicksSinceChange = 0;
            return;
        }

        stallTicksSinceChange++;
        if (stallTicksSinceChange < resolveStallTicks(mc, cfg, pos)) return;
        stallTicksSinceChange = 0;
        stallPauseTicks = cfg.miningStallPauseTicks;
        abortMining(mc);
        if (cfg.miningStallSound) {
            AlertSound.play(cfg.miningStallSoundOverrideVolume, cfg.miningStallSoundVolumePercent,
                cfg.miningStallSoundFile, net.minecraft.sounds.SoundEvents.VILLAGER_NO, "Mining Stall");
        }
        if (cfg.miningStallCounter) {
            miningStallCount++;
            // Not the vanilla action bar — Hypixel SkyBlock's own stat HUD already occupies that
            // slot and overwrites it every tick, making anything sent there invisible in practice.
            StatusToast.show("[Mining Stall] Detected (" + miningStallCount + ")", 0xFFFF5555);
        }
    }

    /**
     * Some blocks legitimately take longer to actually break than others (harder blocks, or a
     * deliberately-slower tool) — a single flat threshold was triggering too early on those.
     * Checks {@code miningStallBlockOverrides} ("blockPattern ticks", first match wins, same
     * pattern syntax as Tool Swap Rules) before falling back to the global
     * {@code miningStallTicks}.
     */
    private static int resolveStallTicks(Minecraft mc, SBAdditionsConfig cfg, net.minecraft.core.BlockPos pos) {
        net.minecraft.world.level.block.Block blk = mc.level.getBlockState(pos).getBlock();
        String blockId   = BuiltInRegistries.BLOCK.getKey(blk).toString();
        String blockName = blk.getName().getString().toLowerCase();
        for (String line : cfg.miningStallBlockOverrides) {
            if (line == null || line.isBlank()) continue;
            String[] parts = line.trim().split("\\s+", 2);
            if (parts.length < 2) continue;
            if (!matchesBlock(blockId, blockName, parts[0], cfg.toolSwapWildcard)) continue;
            try { return Integer.parseInt(parts[1].trim()); } catch (NumberFormatException ignored) {}
        }
        return cfg.miningStallTicks;
    }

    /** Whether {@code pos} matches one of {@code miningStallIgnoreBlocks} — see that field's doc for
     *  why some blocks (e.g. torches during the Crystal Hollows Puzzler puzzle) need to be exempted
     *  from stall detection entirely rather than just given a longer threshold. */
    private static boolean isStallIgnoredBlock(Minecraft mc, SBAdditionsConfig cfg, net.minecraft.core.BlockPos pos) {
        net.minecraft.world.level.block.Block blk = mc.level.getBlockState(pos).getBlock();
        String blockId   = BuiltInRegistries.BLOCK.getKey(blk).toString();
        String blockName = blk.getName().getString().toLowerCase();
        for (String pattern : cfg.miningStallIgnoreBlocks) {
            if (pattern == null || pattern.isBlank()) continue;
            if (matchesBlock(blockId, blockName, pattern, cfg.toolSwapWildcard)) return true;
        }
        return false;
    }

    /**
     * True when a Pickobulus is somewhere in the hotbar and off cooldown. Uses vanilla's own
     * item-cooldown tracking (the diagonal wedge that sweeps over a hotbar slot after using an
     * item) — this only reflects reality if Pickobulus's ability actually uses that system rather
     * than a custom lore-based countdown; if it doesn't, this will always read "ready".
     */
    private static boolean isPickobulusReady(Minecraft mc, SBAdditionsConfig cfg) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (matchesItem(stack, cfg.toolSwapPickobulusPattern, cfg.toolSwapWildcard)) {
                return !mc.player.getCooldowns().isCoolingDown(stack);
            }
        }
        return false; // no Pickobulus in hotbar at all
    }

    /** Raycasts along the player's look direction out to {@code range} blocks, ignoring normal interaction reach. */
    private static BlockHitResult extendedBlockRaycast(Minecraft mc, double range) {
        Vec3 eye = mc.player.getCameraPosVec(1.0f);
        Vec3 look = mc.player.getRotationVec(1.0f);
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    /**
     * Resets the client's own break-progress state (not just a server-side abort packet) so a
     * hit landed with the wrong tool right before a swap doesn't count, and so a stall-pause
     * actually freezes visible mining progress instead of a one-off packet the client-side
     * ClientPlayerInteractionManager never learns about and keeps advancing past regardless.
     * Called immediately at swap time (not just on a deferred following tick) — END_CLIENT_TICK
     * runs after vanilla's own mining-progress processing for the tick, so waiting until the
     * next tick's check left a 1-tick window where a swap-triggering hit could still register
     * with the old tool.
     */
    private static void abortMining(Minecraft mc) {
        mc.gameMode.cancelBlockBreaking();
    }

    private static String getCurrentArea(Minecraft mc) {
        if (mc.level == null) return "";
        Scoreboard sb = mc.level.getScoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) return "";
        StringBuilder result = new StringBuilder();
        for (var entry : sb.listPlayerScores(obj)) {
            if (entry.isHidden()) continue;
            String name = entry.owner();
            PlayerTeam team = sb.getPlayersTeam(name);
            String raw = team != null
                ? team.getPlayerPrefix().getString() + name + team.getPlayerSuffix().getString()
                : name;
            result.append(stripCodes(raw).toLowerCase()).append(' ');
        }
        return result.toString();
    }

    private static boolean isWeapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof BowItem
                || stack.getItem() instanceof CrossbowItem
                || stack.getItem() instanceof TridentItem) return true;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (path.contains("sword")) return true;
        // Axes and prismarine shards can be weapons or mining tools — check lore for damage stats
        if (path.endsWith("_axe") || path.equals("prismarine_shard")) return loreMentionsDamage(stack);
        return false;
    }

    private static boolean loreMentionsDamage(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return false;
        boolean hasDamage = false;
        for (Component line : lore.lines()) {
            String lower = stripCodes(line.getString()).toLowerCase();
            if (lower.contains("mining speed") || lower.contains("breaking power") || lower.contains("mining fortune")) return false;
            if (lower.contains("damage")) hasDamage = true;
        }
        return hasDamage;
    }

    private static String stripCodes(String s) {
        return s.replaceAll("§.", "");
    }

    private static boolean matchesEntityPat(net.minecraft.world.entity.Entity entity, String pat, Minecraft mc) {
        return switch (pat) {
            case "monsters", "hostile", "hostiles" ->
                entity instanceof net.minecraft.world.entity.monster.Monster;
            case "angry", "targeting me", "targeting_me", "all angry" -> {
                // mob.getTarget() is not synced to the client on Hypixel; use head yaw instead.
                // Also works for player-entity NPCs that Hypixel renders as players.
                if (entity == mc.player) yield false;
                boolean isMobOrPlayerNpc = entity instanceof net.minecraft.world.entity.Mob
                        || entity instanceof net.minecraft.world.entity.player.Player;
                if (!isMobOrPlayerNpc) yield false;
                if (mc.player == null) yield false;
                double dx = mc.player.getX() - entity.getX();
                double dz = mc.player.getZ() - entity.getZ();
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist < 0.5) yield true;
                double toPlayer = Math.toDegrees(Math.atan2(-dx, dz));
                double diff = Math.abs(((toPlayer - entity.getHeadYaw()) % 360 + 540) % 360 - 180);
                yield diff < 60;
            }
            case "mobs", "all mobs", "all" ->
                entity instanceof net.minecraft.world.entity.Mob;
            case "players", "player", "player mobs" ->
                entity instanceof net.minecraft.world.entity.player.Player && entity != mc.player;
            default -> {
                String tn = stripCodes(entity.getType().getDescription().getString()).toLowerCase();
                String dn = stripCodes(entity.getDisplayName().getString()).toLowerCase();
                yield tn.contains(pat) || dn.contains(pat);
            }
        };
    }

    private static boolean matchesBlock(String blockId, String blockName, String pattern, boolean wildcard) {
        String resolved = BlockGroups.resolve(pattern);
        if (resolved.contains("|")) {
            for (String sub : resolved.split("\\|"))
                if (matchesBlockSingle(blockId, blockName, sub.trim(), wildcard)) return true;
            return false;
        }
        return matchesBlockSingle(blockId, blockName, resolved, wildcard);
    }

    private static boolean matchesBlockSingle(String blockId, String blockName, String pattern, boolean wildcard) {
        String lowerPat  = pattern.toLowerCase();
        String lowerName = lowerPat.replace('_', ' ');
        if (wildcard) return blockId.toLowerCase().contains(lowerPat) || blockName.contains(lowerName);
        String fullPat = lowerPat.contains(":") ? lowerPat : "minecraft:" + lowerPat;
        return blockId.toLowerCase().equals(fullPat) || blockName.equals(lowerName);
    }

    private static boolean matchesItem(ItemStack stack, String pattern, boolean wildcard) {
        if (stack.isEmpty()) return false;
        String displayName = stripCodes(stack.getHoverName().getString()).toLowerCase();
        String normPat     = pattern.toLowerCase().replace('_', ' ');
        String registryId  = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase();

        // Always use contains for display names — Hypixel items often have decorative
        // prefix characters (e.g. "✦ Mithril Pickaxe") that would break an equals check.
        if (displayName.contains(normPat)) return true;
        if (wildcard) return registryId.contains(pattern.toLowerCase());
        String fullPat = pattern.toLowerCase().contains(":")
                ? pattern.toLowerCase()
                : "minecraft:" + pattern.toLowerCase();
        return registryId.equals(fullPat);
    }
}
