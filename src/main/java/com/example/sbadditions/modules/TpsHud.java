package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.PingTracker;
import com.example.sbadditions.Commands;
import com.example.sbadditions.EspColor;

import com.example.sbadditions.mixin.ClientPlayNetworkHandlerAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.DeltaTracker;
import org.lwjgl.glfw.GLFW;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public class TpsHud {

    private static double measuredTps  = 20.0;
    private static int    tickCount    = 0;
    private static long   lastMeasure  = 0;
    private static int    pingTick     = 0;

    private static boolean dragging    = false;
    private static double  dragOffsetX = 0;
    private static double  dragOffsetY = 0;

    @SuppressWarnings("deprecation")
    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(TpsHud::onTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "tps_hud"), TpsHud::render);
    }

    private static void onTick(Minecraft mc) {
        if (mc.level == null) { tickCount = 0; lastMeasure = 0; pingTick = 0; PingTracker.reset(); return; }
        tickCount++;
        long now = System.currentTimeMillis();
        if (lastMeasure == 0) { lastMeasure = now; return; }
        long elapsed = now - lastMeasure;
        if (elapsed >= 1000) {
            double rawTps = tickCount * 1000.0 / elapsed;
            measuredTps = measuredTps * 0.7 + Math.min(20.0, rawTps) * 0.3;
            tickCount   = 0;
            lastMeasure = now;
        }
        // Send a ping every 2 seconds so PingMeasurerMixin can capture the real RTT.
        if (mc.getConnection() instanceof ClientPlayNetworkHandlerAccessor acc) {
            pingTick++;
            if (pingTick >= SBAdditionsConfig.INSTANCE.hudPingIntervalTicks) {
                pingTick = 0;
                acc.getPingMeasurer().tick();
            }
        }
    }

    private static int colored(int a, int rgb) { return (a << 24) | (rgb & 0xFFFFFF); }

    // Cached so a bad override string only ever gets logged/reasoned about once, not every frame.
    private static String lastZoneOverride = null;
    private static ZoneId cachedZone = ZoneId.systemDefault();

    /**
     * Which zone the clock displays in. Defaults to the JVM's own system default — which, on at
     * least PrismLauncher's bundled "java-runtime-delta" Java runtime, has been confirmed to
     * resolve to Etc/UTC regardless of the host machine's actual configured timezone (a bug in
     * that specific JRE bundle's timezone auto-detection, not in this formatting code — verified
     * by running the exact same LocalTime.now() call under the system JVM, which correctly
     * resolves the real zone, side-by-side with PrismLauncher's bundled one, which doesn't).
     * {@code hudClockTimezone} lets the clock be pinned to the correct zone regardless of whether
     * the JVM's own auto-detection can be trusted in a given launch environment.
     */
    private static ZoneId clockZone(SBAdditionsConfig cfg) {
        String override = cfg.hudClockTimezone == null ? "" : cfg.hudClockTimezone.trim();
        if (override.isEmpty()) return ZoneId.systemDefault();
        if (!override.equals(lastZoneOverride)) {
            lastZoneOverride = override;
            try {
                cachedZone = ZoneId.of(override);
            } catch (Exception e) {
                cachedZone = ZoneId.systemDefault();
            }
        }
        return cachedZone;
    }

    private static void render(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.hudTpsEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;

        // ── Ping ───────────────────────────────────────────────────────────
        int ping = PingTracker.get();

        // ── Layout ─────────────────────────────────────────────────────────
        String tpsLine   = String.format("TPS:  %.1f", measuredTps);
        String pingLine  = ping >= 0 ? String.format("Ping: %dms", ping) : "Ping: --";
        String fpsLine   = cfg.hudFpsEnabled ? String.format("FPS:  %d", mc.getFps()) : null;
        // Blocks/Aim are cheat tells (ESP match count, locked aim-assist target) — everything else
        // on this HUD (TPS/ping/FPS/clock) is ordinary utility info with nothing to hide, so only
        // these two defer to Stream-Safe Overlay instead of suppressing the whole HUD.
        String nestLine  = null; // SSBUX-only (Mite Nest ESP)
        String clockLine = cfg.hudClockEnabled
                         ? LocalTime.now(clockZone(cfg)).format(DateTimeFormatter.ofPattern(cfg.hudClock12Hour ? "hh:mm:ss a" : "HH:mm:ss")) : null;
        String aimLine   = null;
        

        int lineH  = mc.font.lineHeight;
        int padX   = 5, padY = 4;
        int innerW = Math.max(mc.font.width(tpsLine),
                              mc.font.width(pingLine));
        if (fpsLine   != null) innerW = Math.max(innerW, mc.font.width(fpsLine));
        if (nestLine  != null) innerW = Math.max(innerW, mc.font.width(nestLine));
        if (clockLine != null) innerW = Math.max(innerW, mc.font.width(clockLine));
        if (aimLine   != null) innerW = Math.max(innerW, mc.font.width(aimLine));
        int lines  = 2 + (fpsLine != null ? 1 : 0) + (nestLine != null ? 1 : 0)
                       + (clockLine != null ? 1 : 0) + (aimLine  != null ? 1 : 0);
        int boxW   = innerW + padX * 2;
        int boxH   = lineH * lines + padY * 2 + (lines - 1) * 2;
        float scale = cfg.hudTpsScale <= 0 ? 1.0f : cfg.hudTpsScale;
        int scaledW = (int) (boxW * scale);
        int scaledH = (int) (boxH * scale);

        // ── Drag ───────────────────────────────────────────────────────────
        if (cfg.hudEditMode && mc.gui.screen() == null) {
            long    win  = mc.getWindow().handle();
            boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            double  sc   = mc.getWindow().getGuiScale();
            int     mx   = (int)(mc.mouseHandler.xpos() / sc);
            int     my   = (int)(mc.mouseHandler.ypos() / sc);

            boolean over = mx >= cfg.hudTpsX && mx <= cfg.hudTpsX + scaledW
                        && my >= cfg.hudTpsY && my <= cfg.hudTpsY + scaledH;

            if (down && (over || dragging)) {
                if (!dragging) {
                    dragOffsetX = mx - cfg.hudTpsX;
                    dragOffsetY = my - cfg.hudTpsY;
                    dragging    = true;
                }
                int sw = mc.getWindow().getGuiScaledWidth();
                int sh = mc.getWindow().getGuiScaledHeight();
                cfg.hudTpsX = Math.max(0, Math.min(sw - scaledW, (int)(mx - dragOffsetX)));
                cfg.hudTpsY = Math.max(0, Math.min(sh - scaledH, (int)(my - dragOffsetY)));
            } else if (!down && dragging) {
                dragging = false;
                SBAdditionsConfig.save();
            }
        }

        // ── Draw ───────────────────────────────────────────────────────────
        ctx.pose().pushMatrix();
        ctx.pose().translate(cfg.hudTpsX, cfg.hudTpsY);
        ctx.pose().scale(scale);

        ctx.fill(0, 0, boxW, boxH, 0x90000000);

        // Border while unlocked (HUD Edit Mode) so it's obvious the HUD can be dragged — from SSBU.
        if (cfg.hudEditMode && cfg.hudBorderEnabled && mc.gui.screen() == null) {
            int rgb    = cfg.hudBorderColor & 0xFFFFFF;
            int border = dragging ? (0xFF000000 | rgb) : (0x80000000 | rgb);
            ctx.fill(0,        0,        boxW,     1,    border);
            ctx.fill(0,        boxH - 1, boxW,     boxH, border);
            ctx.fill(0,        0,        1,        boxH, border);
            ctx.fill(boxW - 1, 0,        boxW,     boxH, border);
        }

        int tpsColor  = measuredTps >= 18 ? colored(cfg.hudAlpha,cfg.hudColorGood)
                      : measuredTps >= 14 ? colored(cfg.hudAlpha,cfg.hudColorWarn)
                      : colored(cfg.hudAlpha,cfg.hudColorBad);
        int pingColor = ping < 0   ? colored(cfg.hudAlpha,cfg.hudColorUnknown)
                      : ping < 80  ? colored(cfg.hudAlpha,cfg.hudColorGood)
                      : ping < 150 ? colored(cfg.hudAlpha,cfg.hudColorWarn)
                      : colored(cfg.hudAlpha,cfg.hudColorBad);

        int row = 0;
        ctx.text(mc.font, tpsLine,  padX, padY + (lineH + 2) * row++, tpsColor,  true);
        ctx.text(mc.font, pingLine, padX, padY + (lineH + 2) * row++, pingColor, true);
        if (fpsLine != null)
            ctx.text(mc.font, fpsLine, padX, padY + (lineH + 2) * row++, colored(cfg.hudAlpha, cfg.hudColorGood), true);
        if (nestLine != null)
            ctx.text(mc.font, nestLine,  padX, padY + (lineH + 2) * row++, colored(cfg.hudAlpha,cfg.hudColorNest), true);
        
        if (clockLine != null)
            ctx.text(mc.font, clockLine, padX, padY + (lineH + 2) * row,   colored(cfg.hudAlpha,cfg.hudColorGood), true);

        ctx.pose().popMatrix();
    }
}
