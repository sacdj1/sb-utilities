package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared color animation, same math as SSBU Block Highlight's Color Cycle / RGB Mode:
 * <ul>
 *   <li>cycle — fade smoothly through a list of colors, {@code seconds} per color, looping;</li>
 *   <li>rgb — sweep around the full rainbow at {@code speed} (cycles per second).</li>
 * </ul>
 * Each target gets a stable phase offset from {@code phaseKey} (block position / entity id hash),
 * so neighbouring targets sit at different points in the animation instead of flashing in lockstep.
 * The input color's alpha is kept.
 */
public final class ColorAnim {
    private ColorAnim() {}

    public static int apply(int argb, String mode, List<String> cycleColors, double seconds, double speed, int phaseKey) {
        if (mode == null || mode.equals("off")) return argb;
        int alpha = argb & 0xFF000000;
        double now = System.nanoTime() / 1_000_000_000.0;
        double phase = (phaseKey & 0xFFFF) / 65536.0;
        if (mode.equals("rgb")) {
            float hue = (float) frac(now * speed + phase);
            return alpha | (java.awt.Color.HSBtoRGB(hue, 1f, 1f) & 0xFFFFFF);
        }
        List<Integer> colors = parse(cycleColors);
        if (colors.isEmpty()) return argb;
        int n = colors.size();
        double pos = (now / Math.max(0.05, seconds) + phase * n) % n;
        if (pos < 0) pos += n;
        int i0 = (int) Math.floor(pos) % n, i1 = (i0 + 1) % n;
        double f = pos - Math.floor(pos);
        return alpha | (EspColor.lerpColor(colors.get(i0), colors.get(i1), f) & 0xFFFFFF);
    }

    private static List<String> lastTokens;
    private static List<Integer> lastParsed = List.of();

    private static List<Integer> parse(List<String> tokens) {
        if (tokens == null) return List.of();
        if (tokens == lastTokens) return lastParsed; // same list object as last call — parse once per change
        List<Integer> out = new ArrayList<>();
        for (String t : tokens) {
            Integer c = EspColor.parseColorToken(t);
            if (c != null) out.add(c);
        }
        lastTokens = tokens;
        lastParsed = out;
        return out;
    }

    private static double frac(double v) {
        double f = v % 1.0;
        return f < 0 ? f + 1.0 : f;
    }
}
