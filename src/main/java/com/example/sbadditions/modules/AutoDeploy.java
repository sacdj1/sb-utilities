package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Re-uses an item shortly before its active duration runs out (e.g. Mithril Lantern,
 * Healing Wand) so the effect never lapses. A real use by the player resyncs the timer
 * to that exact moment; if enabled while a matching item is already active with no known
 * use time, the timer starts from the moment it's first observed instead of waiting
 * indefinitely for a fresh manual use.
 * <p>
 * Rules with a trailing "place" flag are treated as deployables that must be aimed at a
 * surface to place (e.g. Mithril Lantern) rather than simply right-clicked in the air —
 * these use whatever block the player is currently looking at, or the ground beneath
 * their feet as a fallback, as the placement target.
 */
public class AutoDeploy {

    private record Rule(String raw, String pattern, double durationSec, double bufferSec, boolean needsPlacement) {}

    private static KeyBinding toggleKey;

    /** Ticks (since this class loaded) each rule string was last used, real or automated. */
    private static final Map<String, Long> lastUsedTick = new HashMap<>();
    private static long tickCounter = 0;
    private static boolean useKeyHeldLastTick = false;

    // Reset-on-toggle: edge-detects autoDeployEnabled changing, regardless of source (keybind,
    // ModMenu checkbox, or /ssba cfg all just flip the same field).
    private static Boolean lastToggleState = null;

    // Reset/fire-on-server-swap: each SkyBlock island is a genuinely separate backend server, and
    // Hypixel shows Minecraft's real level-loading screen while that swap happens (portals, warps,
    // fast travel) — a same-island death respawn never uses this screen, so its closing (was
    // showing, now isn't) is a precise signal, unlike guessing from sidebar text (the SkyBlock
    // scoreboard's own unrelated churn — quest lines, party/guild changes — made that unreliable in
    // practice). Delayed rather than firing the instant the screen closes — chunks/entities/hotbar
    // state aren't necessarily settled yet right at that exact tick.
    private static boolean wasLoadingScreenLastTick = false;
    private static long serverSwapPendingAtTick = -1; // -1 = none pending
    private static final java.util.Set<String> islandChangeForceFire = new java.util.HashSet<>();

    private static boolean dragging    = false;
    private static double  dragOffsetX = 0;
    private static double  dragOffsetY = 0;

    // World detection (optional): identify actually-placed deployables in the world instead of
    // only inferring state from the hotbar timer. Minecraft doesn't expose true placer/owner
    // attribution to the client, so "yours" is approximated as a matching entity within
    // OWNERSHIP_RADIUS of where you last placed one — not a certainty. "Strongest in range" is
    // similarly approximated as closest-to-you, since there's no confirmed way to read a
    // remaining-duration value off an arbitrary placed entity (yours or someone else's).
    private static final double OWNERSHIP_RADIUS_SQ = 9.0; // ~3 blocks
    private static final Map<String, Vec3d> lastPlacementPos = new HashMap<>();
    private static final Map<String, List<net.minecraft.entity.Entity>> worldMatchesCache = new HashMap<>();
    private static final Map<String, Boolean> worldYoursPresentLastTick = new HashMap<>();

    /** A redeploy in progress: switch to the item, wait, use it, wait again, switch back — spread
     *  across a few ticks instead of all happening in the same tick (see startPendingDeploy/
     *  advancePendingDeploy). Once a rule has one of these, it takes over from the normal
     *  trigger-check entirely until it finishes. */
    private static final class PendingDeploy {
        final int prevSlot, targetSlot;
        long actAtTick;
        boolean acted = false;
        long swapBackAtTick;
        PendingDeploy(int prevSlot, int targetSlot, long actAtTick) {
            this.prevSlot = prevSlot;
            this.targetSlot = targetSlot;
            this.actAtTick = actAtTick;
        }
    }
    private static final Map<String, PendingDeploy> pending = new HashMap<>();

    @SuppressWarnings("deprecation")
    public static void init() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.sb-additions.auto-deploy",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_1,
            new KeyBinding.Category(Identifier.of("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(AutoDeploy::onTick);
        HudRenderCallback.EVENT.register(AutoDeploy::render);
    }

    private static Rule parseRule(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.trim().split("\\s+");
        if (parts.length < 2) return null;

        String pattern = parts[0];
        double durationSec;
        double bufferSec = 3.0;
        boolean needsPlacement = false;
        try {
            durationSec = Double.parseDouble(parts[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        for (int i = 2; i < parts.length; i++) {
            if (parts[i].equalsIgnoreCase("place")) {
                needsPlacement = true;
            } else {
                try { bufferSec = Double.parseDouble(parts[i]); } catch (NumberFormatException ignored) {}
            }
        }
        return new Rule(raw, pattern, durationSec, bufferSec, needsPlacement);
    }

    private static void onTick(MinecraftClient mc) {
        while (toggleKey.wasPressed()) {
            SBAdditionsConfig.INSTANCE.autoDeployEnabled = !SBAdditionsConfig.INSTANCE.autoDeployEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendMessage(Text.literal(
                    "[Auto Deploy] " + (SBAdditionsConfig.INSTANCE.autoDeployEnabled ? "ON" : "OFF")), true);
        }

        tickCounter++;
        if (mc.player == null || mc.world == null) return;

        // Edge-detect the use key ourselves via isPressed() (not wasPressed()) so we don't
        // consume/interfere with vanilla's own press counter for actually using items.
        boolean useKeyHeldNow = mc.options.useKey.isPressed();
        boolean usedThisTick  = useKeyHeldNow && !useKeyHeldLastTick;
        useKeyHeldLastTick    = useKeyHeldNow;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

        // Reset-on-toggle: catches the transition regardless of source, before any early return
        // below so it's never missed just because there happen to be no rules configured yet.
        if (cfg.autoDeployResetTimerOnToggle) {
            if (lastToggleState != null && lastToggleState != cfg.autoDeployEnabled) {
                for (String raw : cfg.autoDeployRules) lastUsedTick.put(raw, tickCounter);
            }
            lastToggleState = cfg.autoDeployEnabled;
        }

        // Server-swap detection.
        boolean loadingScreenNow = mc.currentScreen instanceof net.minecraft.client.gui.screen.world.LevelLoadingScreen;
        if (wasLoadingScreenLastTick && !loadingScreenNow
                && (cfg.autoDeployResetTimerOnIslandChange || cfg.autoDeployFireOnIslandChange)) {
            serverSwapPendingAtTick = tickCounter + Math.max(0, cfg.autoDeployServerSwapDelayTicks);
        }
        wasLoadingScreenLastTick = loadingScreenNow;

        if (serverSwapPendingAtTick >= 0 && tickCounter >= serverSwapPendingAtTick) {
            serverSwapPendingAtTick = -1;
            onServerSwap(mc, cfg);
        }

        if (cfg.autoDeployRules.isEmpty()) return;
        if (mc.currentScreen != null) return;

        for (String raw : cfg.autoDeployRules) {
            Rule rule = parseRule(raw);
            if (rule == null) continue;

            // A real use (by the player, or by us earlier) resyncs the timer to that moment.
            if (usedThisTick && matches(mc.player.getMainHandStack(), rule.pattern())) {
                lastUsedTick.put(raw, tickCounter);
            }

            // Update the world-detection scan/ownership state every tick a placement rule is
            // enabled, regardless of the timer, so the HUD and the early-retrigger check below
            // both see fresh data.
            boolean worldTrigger = false;
            if (cfg.autoDeployWorldDetection && rule.needsPlacement()) {
                List<net.minecraft.entity.Entity> matches = findWorldMatches(mc, rule.pattern(), cfg.autoDeployWorldRange);
                worldMatchesCache.put(raw, matches);
                Vec3d placedAt = lastPlacementPos.get(raw);
                boolean yoursPresent = false;
                if (placedAt != null) {
                    for (net.minecraft.entity.Entity e : matches) {
                        if (e.squaredDistanceTo(placedAt.x, placedAt.y, placedAt.z) < OWNERSHIP_RADIUS_SQ) {
                            yoursPresent = true;
                            break;
                        }
                    }
                }
                Boolean wasPresent = worldYoursPresentLastTick.get(raw);
                // "Yours" was confirmed present and is now gone — a stronger, more accurate
                // redeploy signal than the timer guess, so don't wait for the buffer to elapse.
                if (cfg.autoDeployEnabled && Boolean.TRUE.equals(wasPresent) && !yoursPresent) worldTrigger = true;
                worldYoursPresentLastTick.put(raw, yoursPresent);
            }

            if (!cfg.autoDeployEnabled) continue;

            // A redeploy already in progress takes over completely until it finishes — never
            // re-evaluate the trigger condition mid-sequence.
            PendingDeploy pend = pending.get(raw);
            if (pend != null) {
                advancePendingDeploy(mc, raw, rule, pend, cfg);
                continue;
            }

            boolean forceFire = islandChangeForceFire.contains(raw);

            Long last = lastUsedTick.get(raw);
            if (last == null) {
                // No real-use timestamp yet this session — the common case is enabling this for
                // an item that's already active from an earlier use. Start the timer from now
                // instead of waiting forever for a fresh manual use that will never come.
                if (findHotbarSlot(mc, rule.pattern()) >= 0) lastUsedTick.put(raw, tickCounter);
                continue;
            }

            long durationTicks = Math.round(rule.durationSec() * 20);
            long bufferTicks   = Math.round(rule.bufferSec() * 20);
            if (tickCounter - last < durationTicks - bufferTicks && !worldTrigger && !forceFire) continue;

            int slot = findHotbarSlot(mc, rule.pattern());
            if (slot < 0) continue; // don't have the item right now — try again next tick

            startPendingDeploy(mc, raw, slot, cfg);
        }
    }

    /** Switches to the deployable's slot right away (so it's visibly equipped), then schedules the
     *  actual use/place for a few ticks later instead of doing it in this same tick. */
    private static void startPendingDeploy(MinecraftClient mc, String raw, int slot, SBAdditionsConfig cfg) {
        int prevSlot = mc.player.getInventory().selectedSlot;
        if (prevSlot != slot) {
            mc.player.getInventory().selectedSlot = slot;
        }
        long delay = Math.max(0, cfg.autoDeploySwapDelayTicks);
        pending.put(raw, new PendingDeploy(prevSlot, slot, tickCounter + delay));
    }

    /** Two phases: (1) wait out the swap delay, then actually use/place the item; (2) wait out the
     *  swap-back delay, then return to whatever was selected before — unless the player has since
     *  picked something else themselves, in which case their choice wins and we just stop tracking it. */
    private static void advancePendingDeploy(MinecraftClient mc, String raw, Rule rule, PendingDeploy p, SBAdditionsConfig cfg) {
        if (!p.acted) {
            if (tickCounter < p.actAtTick) return; // still just holding the item so far

            if (rule.needsPlacement()) {
                BlockHitResult spot = findPlacementSpot(mc);
                if (spot == null) return; // no valid surface yet — keep waiting, try again next tick
                mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, spot);
                lastPlacementPos.put(raw, spot.getPos());
            } else {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            }
            mc.player.swingHand(Hand.MAIN_HAND);
            lastUsedTick.put(raw, tickCounter);
            islandChangeForceFire.remove(raw);

            p.acted = true;
            p.swapBackAtTick = tickCounter + Math.max(0, cfg.autoDeploySwapBackDelayTicks);
            return;
        }

        if (tickCounter < p.swapBackAtTick) return; // still holding it a bit longer before swapping back

        // Don't fight the player if they've since selected something else themselves.
        if (mc.player.getInventory().selectedSlot == p.targetSlot) {
            mc.player.getInventory().selectedSlot = p.prevSlot;
        }
        pending.remove(raw);
    }

    private static void onServerSwap(MinecraftClient mc, SBAdditionsConfig cfg) {
        for (String raw : cfg.autoDeployRules) {
            Rule rule = parseRule(raw);
            if (rule == null) continue;
            if (cfg.autoDeployResetTimerOnIslandChange) lastUsedTick.put(raw, tickCounter);
            if (cfg.autoDeployFireOnIslandChange) islandChangeForceFire.add(raw);
        }
        mc.player.sendMessage(Text.literal("[Auto Deploy] Server swap detected"
            + (cfg.autoDeployFireOnIslandChange ? " — redeploying" : " — timer reset")), true);
    }

    /** Matching world entities within range, by entity type name / display name / custom name. */
    private static List<net.minecraft.entity.Entity> findWorldMatches(MinecraftClient mc, String pattern, double range) {
        List<net.minecraft.entity.Entity> found = new ArrayList<>();
        double rangeSq = range * range;
        String normPat = pattern.toLowerCase().replace('_', ' ');
        for (net.minecraft.entity.Entity e : mc.world.getEntities()) {
            if (e == mc.player) continue;
            if (e.squaredDistanceTo(mc.player) > rangeSq) continue;
            String typeName = e.getType().getName().getString().replaceAll("§.", "").toLowerCase();
            String customName = "";
            if (e.getCustomName() != null) customName = e.getCustomName().getString().replaceAll("§.", "").toLowerCase();
            String displayName = e.getDisplayName().getString().replaceAll("§.", "").toLowerCase();
            if (typeName.contains(normPat) || customName.contains(normPat) || displayName.contains(normPat)) {
                found.add(e);
            }
        }
        return found;
    }

    private static int findHotbarSlot(MinecraftClient mc, String pattern) {
        for (int i = 0; i < 9; i++) {
            if (matches(mc.player.getInventory().getStack(i), pattern)) return i;
        }
        return -1;
    }

    /** Whatever block the player is currently looking at, or the ground beneath their feet as a fallback. */
    private static BlockHitResult findPlacementSpot(MinecraftClient mc) {
        if (mc.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            return bhr;
        }
        Vec3d eye  = mc.player.getEyePos();
        Vec3d down = eye.add(0, -4, 0);
        var hit = mc.world.raycast(new RaycastContext(eye, down,
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    private static boolean matches(ItemStack stack, String pattern) {
        if (stack.isEmpty()) return false;
        String displayName = stack.getName().getString().replaceAll("§.", "").toLowerCase();
        String normPat      = pattern.toLowerCase().replace('_', ' ');
        if (displayName.contains(normPat)) return true;
        String registryId = Registries.ITEM.getId(stack.getItem()).toString().toLowerCase();
        return registryId.contains(pattern.toLowerCase());
    }

    // ── HUD ──────────────────────────────────────────────────────────────────

    private static void render(DrawContext ctx, RenderTickCounter renderTickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.autoDeployEnabled || !cfg.autoDeployHudEnabled) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || cfg.autoDeployRules.isEmpty()) return;

        List<String> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (String raw : cfg.autoDeployRules) {
            Rule rule = parseRule(raw);
            if (rule == null) continue;

            Long last = lastUsedTick.get(raw);
            String status;
            int color;
            if (last == null) {
                status = "waiting for item";
                color = 0xFFAAAAAA;
            } else {
                long durationTicks  = Math.round(rule.durationSec() * 20);
                long bufferTicks    = Math.round(rule.bufferSec() * 20);
                long triggerAtTicks = durationTicks - bufferTicks;
                long remainingTicks = Math.max(0, triggerAtTicks - (tickCounter - last));
                double remainingSec = remainingTicks / 20.0;
                status = String.format("%.1fs", remainingSec);
                color = remainingSec > 10 ? 0xFF55FF55 : remainingSec > 3 ? 0xFFFFFF55 : 0xFFFF5555;
            }
            String worldSuffix = "";
            if (cfg.autoDeployWorldDetection && rule.needsPlacement()) {
                List<net.minecraft.entity.Entity> matches = worldMatchesCache.getOrDefault(raw, List.of());
                Vec3d placedAt = lastPlacementPos.get(raw);
                boolean yoursPresent = false;
                net.minecraft.entity.Entity closest = null;
                double bestDistSq = Double.MAX_VALUE;
                for (net.minecraft.entity.Entity e : matches) {
                    double d = e.squaredDistanceTo(mc.player);
                    if (d < bestDistSq) { bestDistSq = d; closest = e; }
                    if (placedAt != null && e.squaredDistanceTo(placedAt.x, placedAt.y, placedAt.z) < OWNERSHIP_RADIUS_SQ) {
                        yoursPresent = true;
                    }
                }
                if (yoursPresent) {
                    worldSuffix = " [yours ✓]";
                } else if (closest != null) {
                    worldSuffix = String.format(" [%d nearby, %.0fm]", matches.size(), Math.sqrt(bestDistSq));
                } else {
                    worldSuffix = " [none found]";
                }
            }
            lines.add(rule.pattern() + (rule.needsPlacement() ? " ⬡" : "") + ": " + status + worldSuffix);
            colors.add(color);
        }
        if (lines.isEmpty()) return;

        var tr = mc.textRenderer;
        int lineH  = tr.fontHeight;
        int padX = 5, padY = 4;
        int innerW = 0;
        for (String l : lines) innerW = Math.max(innerW, tr.getWidth(l));
        int boxW = innerW + padX * 2;
        int boxH = lineH * lines.size() + padY * 2 + (lines.size() - 1) * 2;

        if (cfg.hudEditMode && mc.currentScreen == null) {
            long    win  = mc.getWindow().getHandle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getScaleFactor();
            int     mx   = (int) (mc.mouse.getX() / sc);
            int     my   = (int) (mc.mouse.getY() / sc);

            boolean over = mx >= cfg.autoDeployHudX && mx <= cfg.autoDeployHudX + boxW
                        && my >= cfg.autoDeployHudY && my <= cfg.autoDeployHudY + boxH;

            if (down && (over || dragging)) {
                if (!dragging) {
                    dragOffsetX = mx - cfg.autoDeployHudX;
                    dragOffsetY = my - cfg.autoDeployHudY;
                    dragging    = true;
                }
                int sw = mc.getWindow().getScaledWidth();
                int sh = mc.getWindow().getScaledHeight();
                cfg.autoDeployHudX = Math.max(0, Math.min(sw - boxW, (int) (mx - dragOffsetX)));
                cfg.autoDeployHudY = Math.max(0, Math.min(sh - boxH, (int) (my - dragOffsetY)));
            } else if (!down && dragging) {
                dragging = false;
                SBAdditionsConfig.save();
            }
        }

        int x = cfg.autoDeployHudX;
        int y = cfg.autoDeployHudY;
        ctx.fill(x, y, x + boxW, y + boxH, 0x90000000);
        for (int i = 0; i < lines.size(); i++) {
            ctx.drawText(tr, lines.get(i), x + padX, y + padY + (lineH + 2) * i, colors.get(i), true);
        }
    }
}
