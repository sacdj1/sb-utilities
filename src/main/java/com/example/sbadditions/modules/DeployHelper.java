package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.DeltaTracker;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemLore;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deploy Helper — tracks "how long until item X's effect runs out" for items like the Mithril
 * Lantern or Healing Wand, but never touches your hotbar or uses/places anything itself. Just a
 * sound + countdown HUD reminding you it's time to redeploy it yourself. A real use (by you)
 * resyncs the timer to that moment — this class only ever watches and reminds, it never acts.
 */
public class DeployHelper {

    private record Rule(String raw, String pattern, double durationSec, double bufferSec) {}

    private static KeyMapping toggleKey;

    /** Ticks (since this class loaded) each rule string was last used, real only — this class never
     *  "uses" anything itself. */
    private static final Map<String, Long> lastUsedTick = new HashMap<>();
    private static long tickCounter = 0;
    private static boolean useKeyHeldLastTick = false;

    /** Rules already nagged-about for the current cycle — cleared the moment a real re-use resyncs
     *  the timer, so it reminds exactly once per "time's up" window instead of spamming every tick. */
    private static final Set<String> alerted = new HashSet<>();

    private static Boolean lastToggleState = null;

    // Each SkyBlock island is a genuinely separate backend server, and Hypixel shows Minecraft's
    // real level-loading screen while that swap happens (portals, warps, fast travel) — a
    // same-island death respawn never uses this screen, so its closing (was showing, now isn't) is
    // a precise signal, unlike guessing from sidebar text (the SkyBlock scoreboard's own unrelated
    // churn made that unreliable in practice). Delayed rather than firing the instant the screen
    // closes — state isn't necessarily settled yet right at that exact tick.
    private static boolean wasLoadingScreenLastTick = false;
    private static long serverSwapPendingAtTick = -1; // -1 = none pending

    // ── Auto Mode state ──
    /** Deployables currently in your inventory → duration (seconds) read from the tooltip. */
    private static final Map<String, Double> autoFound = new LinkedHashMap<>();
    /** Deployables you've actually deployed this world → tick of that use, plus its duration. */
    private static final Map<String, Long> autoLastUsed = new LinkedHashMap<>();
    private static final Map<String, Double> autoUsedDuration = new HashMap<>();
    private static final Set<String> autoAlerted = new HashSet<>();
    /** The world we were last in — a new ClientLevel means a join or a server swap, and a placed
     *  deployable stays behind in the old one, so Auto Mode's timers are cleared. */
    private static Object lastLevel = null;
    private static final Pattern DURATION = Pattern.compile("\\bfor\\s+((?:\\d+(?:\\.\\d+)?\\s*[hms]\\s*)+)\\s*buffing");
    private static final Pattern DURATION_PART = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([hms])");

    private static boolean dragging    = false;
    private static double  dragOffsetX = 0;
    private static double  dragOffsetY = 0;

    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.deploy-helper",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_3,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(DeployHelper::onTick);
        HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("sb-additions", "deploy_helper"), DeployHelper::render);
    }

    private static Rule parseRule(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.trim().split("\\s+");
        if (parts.length < 2) return null;
        String pattern = parts[0];
        double durationSec;
        double bufferSec = 3.0;
        try {
            durationSec = Double.parseDouble(parts[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (parts.length >= 3) {
            String buf = parts[2];
            if (buf.length() > 1 && (buf.endsWith("t") || buf.endsWith("T"))) {
                // "Nt" form — buffer given directly in ticks (20/sec) instead of seconds, for
                // anyone who'd rather reason in ticks. Same feature/syntax as Auto Deploy's buffer
                // field in SSBUX — ported over since it's a pure convenience with nothing
                // automation-related about it. Stored as bufferSec either way once converted, so
                // everything downstream (countdown display, trigger timing) is unaffected.
                try { bufferSec = Double.parseDouble(buf.substring(0, buf.length() - 1)) / 20.0; } catch (NumberFormatException ignored) {}
            } else {
                try { bufferSec = Double.parseDouble(buf); } catch (NumberFormatException ignored) {}
            }
        }
        return new Rule(raw, pattern, durationSec, bufferSec);
    }

    private static void onTick(Minecraft mc) {
        while (toggleKey.consumeClick()) {
            SBAdditionsConfig.INSTANCE.deployHelperEnabled = !SBAdditionsConfig.INSTANCE.deployHelperEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendOverlayMessage(Component.literal(
                    "[Deploy Helper] " + (SBAdditionsConfig.INSTANCE.deployHelperEnabled ? "ON" : "OFF")));
        }

        tickCounter++;
        if (mc.player == null || mc.level == null) return;

        // Edge-detect the use key ourselves via isPressed() (not wasPressed()) so we don't
        // consume/interfere with vanilla's own press counter for actually using items.
        boolean useKeyHeldNow = mc.options.keyUse.isDown();
        boolean usedThisTick  = useKeyHeldNow && !useKeyHeldLastTick;
        useKeyHeldLastTick    = useKeyHeldNow;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

        // Reset-on-toggle: catches the transition regardless of source (keybind, ModMenu, or
        // /ssbu cfg), before any early return below so it's never missed.
        if (cfg.deployHelperResetTimerOnToggle) {
            if (lastToggleState != null && lastToggleState != cfg.deployHelperEnabled) {
                for (String raw : cfg.deployHelperRules) { lastUsedTick.put(raw, tickCounter); alerted.remove(raw); }
            }
            lastToggleState = cfg.deployHelperEnabled;
        }

        // Server-swap detection via a real signal (Minecraft's own level-loading screen closing,
        // not a heuristic) — a timer tracked on the island you just left is stale the moment you
        // arrive somewhere new, since each island is a genuinely separate backend server.
        boolean loadingScreenNow = mc.gui.screen() instanceof net.minecraft.client.gui.screens.LevelLoadingScreen;
        if (wasLoadingScreenLastTick && !loadingScreenNow && cfg.deployHelperResetTimerOnIslandChange) {
            serverSwapPendingAtTick = tickCounter + Math.max(0, cfg.deployHelperServerSwapDelayTicks);
        }
        wasLoadingScreenLastTick = loadingScreenNow;

        if (serverSwapPendingAtTick >= 0 && tickCounter >= serverSwapPendingAtTick) {
            serverSwapPendingAtTick = -1;
            for (String raw : cfg.deployHelperRules) { lastUsedTick.put(raw, tickCounter); alerted.remove(raw); }
        }

        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            autoLastUsed.clear(); autoUsedDuration.clear(); autoAlerted.clear(); autoFound.clear();
        }

        if (!cfg.deployHelperEnabled) return;

        if (cfg.deployHelperAutoMode) autoTick(mc, cfg, usedThisTick);

        for (String raw : cfg.deployHelperRules) {
            Rule rule = parseRule(raw);
            if (rule == null) continue;

            // A real use resyncs the timer to that moment and clears any pending nag.
            if (usedThisTick && matches(mc.player.getMainHandItem(), rule.pattern())) {
                lastUsedTick.put(raw, tickCounter);
                alerted.remove(raw);
            }

            Long last = lastUsedTick.get(raw);
            if (last == null) {
                // No real-use timestamp yet this session — the common case is enabling this for
                // an item that's already active from an earlier use. Start the timer from now
                // instead of waiting forever for a fresh manual use that will never come.
                if (findHotbarSlot(mc, rule.pattern()) >= 0) lastUsedTick.put(raw, tickCounter);
                continue;
            }

            long durationTicks  = Math.round(rule.durationSec() * 20);
            long bufferTicks    = Math.round(rule.bufferSec() * 20);
            long triggerAtTicks = durationTicks - bufferTicks;
            if (tickCounter - last < triggerAtTicks) continue;

            if (alerted.contains(raw)) continue; // already nagged this cycle — wait for a real re-use
            alerted.add(raw);

            if (cfg.deployHelperSound) {
                AlertSound.play(cfg.deployHelperSoundOverrideVolume, cfg.deployHelperSoundVolumePercent,
                    cfg.deployHelperSoundFile, SoundEvents.NOTE_BLOCK_PLING.value(), "Deploy Helper");
            }
            if (cfg.deployHelperAlert) {
                StatusToast.show("[Deploy Helper] Time to redeploy: " + rule.pattern(), 0xFF55FFFF);
            }
        }
    }

    // ── Auto Mode ────────────────────────────────────────────────────────────

    private static void autoTick(Minecraft mc, SBAdditionsConfig cfg, boolean usedThisTick) {
        if (tickCounter % 10 == 0) {
            autoFound.clear();
            var inv = mc.player.getInventory();
            for (int i = 0; i < 36; i++) {
                ItemStack st = inv.getItem(i);
                Double d = deployDuration(st);
                if (d != null) autoFound.putIfAbsent(cleanName(st), d);
            }
        }

        if (usedThisTick) {
            ItemStack held = mc.player.getMainHandItem();
            Double d = deployDuration(held);
            if (d != null && !coveredByRule(cfg, held)) {
                String name = cleanName(held);
                autoLastUsed.put(name, tickCounter);
                autoUsedDuration.put(name, d);
                autoAlerted.remove(name);
            }
        }

        for (var e : autoLastUsed.entrySet()) {
            String name = e.getKey();
            if (autoAlerted.contains(name)) continue;
            if (autoRemainingTicks(cfg, name) > 0) continue;
            autoAlerted.add(name);
            if (cfg.deployHelperSound) {
                AlertSound.play(cfg.deployHelperSoundOverrideVolume, cfg.deployHelperSoundVolumePercent,
                    cfg.deployHelperSoundFile, SoundEvents.NOTE_BLOCK_PLING.value(), "Deploy Helper");
            }
            if (cfg.deployHelperAlert) {
                StatusToast.show("[Deploy Helper] Time to redeploy: " + name, 0xFF55FFFF);
            }
        }
    }

    /** Ticks left before the reminder (effect end minus buffer); 0 = redeploy now. */
    private static long autoRemainingTicks(SBAdditionsConfig cfg, String name) {
        Long last = autoLastUsed.get(name);
        Double dur = autoUsedDuration.get(name);
        if (last == null || dur == null) return -1;
        long trigger = Math.round(dur * 20) - Math.round(Math.max(0, cfg.deployHelperAutoBufferSec) * 20);
        return Math.max(0, trigger - (tickCounter - last));
    }

    /** Duration in seconds if this stack is a SkyBlock deployable, else null. */
    static Double deployDuration(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return null;
        StringBuilder all = new StringBuilder();
        boolean deployable = false;
        for (Component line : lore.lines()) {
            String t = line.getString().replaceAll("§.", "").trim();
            String lower = t.toLowerCase();
            if (lower.startsWith("ability: deploy") || lower.endsWith("deployable")) deployable = true;
            all.append(t).append(' ');
        }
        if (!deployable) return null;
        Matcher m = DURATION.matcher(all.toString().replaceAll("\\s+", " "));
        if (!m.find()) return null;
        double sec = 0;
        Matcher p = DURATION_PART.matcher(m.group(1));
        while (p.find()) {
            double v = Double.parseDouble(p.group(1));
            sec += switch (p.group(2)) { case "h" -> v * 3600; case "m" -> v * 60; default -> v; };
        }
        return sec > 0 ? sec : null;
    }

    private static String cleanName(ItemStack stack) {
        return stack.getHoverName().getString().replaceAll("§.", "").trim();
    }

    /** A manual rule already tracks this item — leave it to the rule so it isn't listed twice. */
    private static boolean coveredByRule(SBAdditionsConfig cfg, ItemStack stack) {
        for (String raw : cfg.deployHelperRules) {
            Rule r = parseRule(raw);
            if (r != null && matches(stack, r.pattern())) return true;
        }
        return false;
    }

    private static boolean coveredByRule(SBAdditionsConfig cfg, String name) {
        String lower = name.toLowerCase();
        for (String raw : cfg.deployHelperRules) {
            Rule r = parseRule(raw);
            if (r != null && lower.contains(r.pattern().toLowerCase().replace('_', ' '))) return true;
        }
        return false;
    }

    private static String fmt(double sec) {
        if (sec >= 60) return String.format("%dm %02ds", (int) sec / 60, (int) sec % 60);
        return String.format("%.1fs", sec);
    }

    private static int findHotbarSlot(Minecraft mc, String pattern) {
        for (int i = 0; i < 9; i++) {
            if (matches(mc.player.getInventory().getItem(i), pattern)) return i;
        }
        return -1;
    }

    private static boolean matches(ItemStack stack, String pattern) {
        if (stack.isEmpty()) return false;
        String displayName = stack.getHoverName().getString().replaceAll("§.", "").toLowerCase();
        String normPat      = pattern.toLowerCase().replace('_', ' ');
        if (displayName.contains(normPat)) return true;
        String registryId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase();
        return registryId.contains(pattern.toLowerCase());
    }

    // ── HUD ──────────────────────────────────────────────────────────────────

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker renderTickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.deployHelperEnabled || !cfg.deployHelperHudEnabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        List<String> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (String raw : cfg.deployHelperRules) {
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
                status = remainingTicks == 0 ? "redeploy now!" : String.format("%.1fs", remainingSec);
                color = remainingSec > 10 ? 0xFF55FF55 : remainingSec > 3 ? 0xFFFFFF55 : 0xFFFF5555;
            }
            lines.add(rule.pattern() + ": " + status);
            colors.add(color);
        }
        if (cfg.deployHelperAutoMode) {
            Set<String> shown = new HashSet<>();
            for (String name : autoLastUsed.keySet()) {
                long rem = autoRemainingTicks(cfg, name);
                double sec = rem / 20.0;
                lines.add(name + ": " + (rem == 0 ? "redeploy now!" : fmt(sec)));
                colors.add(sec > 10 ? 0xFF55FF55 : sec > 3 ? 0xFFFFFF55 : 0xFFFF5555);
                shown.add(name);
            }
            if (cfg.deployHelperAutoShowReady) {
                for (var e : autoFound.entrySet()) {
                    if (shown.contains(e.getKey()) || coveredByRule(cfg, e.getKey())) continue;
                    lines.add(e.getKey() + ": ready (" + fmt(e.getValue()) + ")");
                    colors.add(0xFFAAAAAA);
                }
            }
        }
        if (lines.isEmpty()) return;

        var tr = mc.font;
        float scale = cfg.deployHelperHudScale <= 0 ? 1.0f : cfg.deployHelperHudScale;
        int lineH  = tr.lineHeight;
        int padX = 5, padY = 4;
        int innerW = 0;
        for (String l : lines) innerW = Math.max(innerW, tr.width(l));
        int boxW = innerW + padX * 2;
        int boxH = lineH * lines.size() + padY * 2 + (lines.size() - 1) * 2;
        int scaledW = (int) (boxW * scale);
        int scaledH = (int) (boxH * scale);

        if (cfg.hudEditMode && mc.gui.screen() == null) {
            long    win  = mc.getWindow().handle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getGuiScale();
            int     mx   = (int) (mc.mouseHandler.xpos() / sc);
            int     my   = (int) (mc.mouseHandler.ypos() / sc);

            boolean over = mx >= cfg.deployHelperHudX && mx <= cfg.deployHelperHudX + scaledW
                        && my >= cfg.deployHelperHudY && my <= cfg.deployHelperHudY + scaledH;

            if (down && (over || dragging)) {
                if (!dragging) {
                    dragOffsetX = mx - cfg.deployHelperHudX;
                    dragOffsetY = my - cfg.deployHelperHudY;
                    dragging    = true;
                }
                int sw = mc.getWindow().getGuiScaledWidth();
                int sh = mc.getWindow().getGuiScaledHeight();
                cfg.deployHelperHudX = Math.max(0, Math.min(sw - scaledW, (int) (mx - dragOffsetX)));
                cfg.deployHelperHudY = Math.max(0, Math.min(sh - scaledH, (int) (my - dragOffsetY)));
            } else if (!down && dragging) {
                dragging = false;
                SBAdditionsConfig.save();
            }
        }

        int x = cfg.deployHelperHudX;
        int y = cfg.deployHelperHudY;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, y);
        ctx.pose().scale(scale);
        ctx.fill(0, 0, boxW, boxH, 0x90000000);
        for (int i = 0; i < lines.size(); i++) {
            ctx.text(tr, lines.get(i), padX, padY + (lineH + 2) * i, colors.get(i), true);
        }
        ctx.pose().popMatrix();
    }
}
