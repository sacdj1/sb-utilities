package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.DeltaTracker;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class WindHud {

    private static float   windOffset = 0f;
    private static boolean windFound  = false;
    private static boolean darkGreen  = false;
    private static boolean arrowLeft  = false;
    private static boolean arrowRight = false;

    private static KeyMapping toggleKey;

    @SuppressWarnings("deprecation")
    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.wind-hud",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_7,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (toggleKey.consumeClick()) {
                SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
                cfg.windEnabled = !cfg.windEnabled;
                SBAdditionsConfig.save();
                if (mc.player != null)
                    mc.player.sendOverlayMessage(Component.literal("[Wind] " + (cfg.windEnabled ? "ON" : "OFF")));
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(WindHud::onTick);
        HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("sb-additions", "wind_hud"), WindHud::render);
    }

    private static void onTick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            windFound = arrowLeft = arrowRight = false;
            return;
        }
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

        // Always read scoreboard so arrow auto-aim works even when windAutoAim is off.
        // Confirmed via /ssbux debug sb (side-by-side off-center vs. aligned dumps, 2026-07-19)
        // that the wind compass is currently plain-text "≈" with §a (off-center) / §2 (aligned)
        // color codes — the earlier PUA-icon theory from this session was chasing a decorative
        // icon elsewhere on the scoreboard, not the actual wind marker. Try the literal ≈ first;
        // fall back to the PUA heuristic in case Hypixel does use it in some other context.
        String rawLine = findLine(mc, "≈");
        boolean viaPua = false;
        if (rawLine == null) {
            rawLine = findLinePua(mc);
            viaPua = true;
        }
        if (rawLine == null) {
            windFound = false;
        } else {
            windFound  = true;
            darkGreen  = rawLine.contains("§2");
            windOffset = viaPua ? parsePuaOffset(rawLine) : parseOffset(rawLine, "≈");
            if (cfg.windInvert) windOffset = -windOffset;
        }
        // No confirmed codepoints for a distinct "fully off" arrow state under the new icon
        // font — the offset-threshold fallback below already derives arrow-equivalent
        // direction from windOffset, so these just stay unset rather than never matching.
        arrowLeft  = false;
        arrowRight = false;

        if (mc.gui.screen() != null) return;

        // Proportional auto-aim based on ≈ position.
        if (cfg.windEnabled && cfg.windAutoAim && windFound && !darkGreen) {
            if ((!cfg.windOnlyCrouching || mc.player.isShiftKeyDown())
                    && (!cfg.windOnlyBreaking || mc.options.keyAttack.isDown())) {
                mc.player.setYRot(mc.player.getYRot() + (float)(windOffset * cfg.windAutoSpeed));
            }
        }

        // Constant-speed arrow auto-aim — direction from ‹/› symbols, falls back to ≈ offset.
        if (cfg.windEnabled && cfg.windArrowAutoAim
                && !(cfg.windArrowOnlyCrouching && !mc.player.isShiftKeyDown())
                && !(cfg.windArrowOnlyBreaking  && !mc.options.keyAttack.isDown())) {
            boolean goLeft  = arrowLeft  && !arrowRight;
            boolean goRight = arrowRight && !arrowLeft;
            if (!goLeft && !goRight && windFound && !darkGreen) {
                goLeft  = windOffset < -0.05f;
                goRight = windOffset >  0.05f;
            }
            if (goLeft)  mc.player.setYRot(mc.player.getYRot() - (float) cfg.windArrowAutoSpeed);
            if (goRight) mc.player.setYRot(mc.player.getYRot() + (float) cfg.windArrowAutoSpeed);
        }
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        if (!SBAdditionsConfig.INSTANCE.windHudEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cy = sh / 2 - 4;

        if (!windFound && !arrowLeft && !arrowRight) return;

        if (!windFound) {
            if (arrowLeft)  drawChevron(ctx, 2, cy, ARROW_SIZE, false, 0xFF55FF55);
            if (arrowRight) drawChevron(ctx, sw - 2 - ARROW_SIZE, cy, ARROW_SIZE, true, 0xFF55FF55);
            return;
        }

        if (darkGreen) {
            drawAlignedDot(ctx, mc, SBAdditionsConfig.INSTANCE, sw, sh, cy);
            return;
        }

        float abs   = Math.abs(windOffset);
        int   color = abs > 0.5f ? 0xFF55FF55 : 0xFF2D7A27;

        if (windOffset < -0.05f) {
            int x = Math.max(2, (int)(10 - abs * 8));
            drawChevron(ctx, x, cy, ARROW_SIZE, false, color);
            if (abs > 0.5f) drawChevron(ctx, x + 8, cy, ARROW_SIZE, false, color);
        } else if (windOffset > 0.05f) {
            int x = sw - 14 + (int)(abs * 8);
            drawChevron(ctx, x - 8, cy, ARROW_SIZE, true, color);
            if (abs > 0.5f) drawChevron(ctx, x, cy, ARROW_SIZE, true, color);
        }
    }

    /** The small marker shown once you're already aligned with the wind (no arrows needed) — a
     *  plain filled square by default, same options as Attackable Indicator: optional text label,
     *  size/scale, and an option to position it using the same sub-pixel-precise true screen center
     *  CrosshairCenterMixin uses instead of this HUD's own cy (which is itself just sh/2 - 4). */
    private static void drawAlignedDot(GuiGraphicsExtractor ctx, Minecraft mc, SBAdditionsConfig cfg, int sw, int sh, int cy) {
        int cx = sw / 2;
        int dotY = cy + 4;
        if (cfg.windDotMatchCrosshair) {
            float scaleFactor = (float) mc.getWindow().getGuiScale();
            cx = Math.round((mc.getWindow().getWidth() / scaleFactor) / 2f);
            dotY = Math.round((mc.getWindow().getHeight() / scaleFactor) / 2f);
        }

        if (cfg.windDotUseText) {
            float scale = cfg.windDotTextScale <= 0 ? 1.0f : cfg.windDotTextScale;
            ctx.pose().pushMatrix();
            ctx.pose().translate(cx, dotY);
            ctx.pose().scale(scale);
            ctx.centeredText(mc.font, Component.literal(cfg.windDotText), 0, 0, 0xFF2D7A27);
            ctx.pose().popMatrix();
        } else {
            int half = Math.max(1, cfg.windDotSize) / 2;
            ctx.fill(cx - half, dotY - half, cx + half, dotY + half, 0xFF2D7A27);
        }
    }

    private static final int ARROW_SIZE = 10;

    /** A solid, clean triangular chevron (▶/◀) instead of a math-symbol text glyph — reads much
     *  closer to Hypixel's own compass icon style than a monospace font character does. A slightly
     *  larger dark outline triangle drawn first gives it contrast against any background, in place
     *  of the old flat black backing box (which read more like a debug overlay than a game HUD
     *  icon). */
    private static void drawChevron(GuiGraphicsExtractor ctx, int x, int y, int size, boolean pointRight, int color) {
        drawTriangle(ctx, x - 1, y - 1, size + 2, pointRight, 0xD0000000);
        drawTriangle(ctx, x, y, size, pointRight, color);
    }

    private static void drawTriangle(GuiGraphicsExtractor ctx, int x, int y, int size, boolean pointRight, int color) {
        int half = size / 2;
        for (int row = 0; row <= size; row++) {
            int reach = half - Math.abs(row - half);
            if (reach <= 0) continue;
            if (pointRight) ctx.fill(x, y + row, x + reach, y + row + 1, color);
            else            ctx.fill(x + size - reach, y + row, x + size, y + row + 1, color);
        }
    }

    private static String findLine(Minecraft mc, String search) {
        Scoreboard sb  = mc.level.getScoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) return null;
        for (var entry : sb.listPlayerScores(obj)) {
            if (entry.isHidden()) continue;
            String name = entry.owner();
            PlayerTeam   team = sb.getPlayersTeam(name);
            String raw  = team != null
                    ? team.getPlayerPrefix().getString() + name + team.getPlayerSuffix().getString()
                    : name;
            if (stripCodes(raw).contains(search)) return raw;
        }
        return null;
    }

    private static String stripCodes(String s) {
        return s.replaceAll("§.", "");
    }

    private static float parseOffset(String rawLine, String search) {
        String plain = stripCodes(rawLine);
        int idx = plain.indexOf(search);
        if (idx < 0) return 0f;
        int len = plain.length();
        if (len <= search.length()) return 0f;
        float pos = (float) idx / (len - search.length());
        return (pos - 0.5f) * 2f;
    }

    /** True for codepoints in the Private Use Area (U+E000–U+F8FF) — where Hypixel's custom icon font lives. */
    private static boolean isPua(int codePoint) {
        return codePoint >= 0xE000 && codePoint <= 0xF8FF;
    }

    /**
     * Matches lines with a PUA icon and no actual words — the wind compass line is padding plus
     * marker glyph(s) (and, per the aligned/dark-green state, possibly non-PUA arrow-style
     * characters alongside the marker on the same line), never real text. Hypixel also uses PUA
     * glyphs as small prefix icons on lines with real text (e.g. a location-pin icon before
     * "PortalHub"), which a bare "any PUA codepoint" search wrongly matched, making the Wind HUD
     * render in the Hub and other areas with no wind compass at all. Excluding only actual
     * letters (rather than requiring the line be *nothing but* the PUA glyph) avoids also
     * rejecting the line when it legitimately carries other non-letter marker characters.
     */
    private static String findLinePua(Minecraft mc) {
        Scoreboard sb = mc.level.getScoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) return null;
        for (var entry : sb.listPlayerScores(obj)) {
            if (entry.isHidden()) continue;
            String name = entry.owner();
            PlayerTeam   team = sb.getPlayersTeam(name);
            String raw  = team != null
                    ? team.getPlayerPrefix().getString() + name + team.getPlayerSuffix().getString()
                    : name;
            String plain = stripCodes(raw);
            boolean hasPua = false;
            boolean hasLetter = false;
            for (int cp : plain.codePoints().toArray()) {
                if (isPua(cp)) hasPua = true;
                else if (Character.isLetter(cp)) hasLetter = true;
            }
            if (hasPua && !hasLetter) return raw;
        }
        return null;
    }

    /** Same position-within-padded-line math as the old ≈ search, just locating a PUA codepoint instead. */
    private static float parsePuaOffset(String rawLine) {
        String plain = stripCodes(rawLine);
        int idx = -1;
        int len = plain.codePointCount(0, plain.length());
        int i = 0;
        for (int cp : plain.codePoints().toArray()) {
            if (isPua(cp)) { idx = i; break; }
            i++;
        }
        if (idx < 0 || len <= 1) return 0f;
        float pos = (float) idx / (len - 1);
        return (pos - 0.5f) * 2f;
    }
}
