package com.example.sbadditions;

import net.minecraft.ChatFormatting;

/** Shared color-token parsing for pattern lists that support a per-entry color override (e.g.
 *  "pattern [color]" syntax) and bulk "set color" commands. */
public final class EspColor {
    private EspColor() {}

    /** Parses a color token as either a standard Minecraft chat color name (e.g. "gold", matched
     *  against {@link ChatFormatting}) or a hex RGB value ("#RRGGBB", "0xRRGGBB", or bare "RRGGBB") —
     *  null if it's neither. Named colors are checked first since they're never valid hex on their
     *  own (ChatFormatting names aren't hex digits), so there's no ambiguity between the two forms. */
    public static Integer parseColorToken(String token) {
        if (token == null || token.isBlank()) return null;
        String t = token.trim();
        ChatFormatting named = ChatFormatting.byName(t.toUpperCase().replace(' ', '_'));
        if (named != null && named.getColorValue() != null) return named.getColorValue();
        try {
            return Integer.parseInt(t.replaceFirst("^(#|0x)", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Same idea as {@link #parseColorToken}, but returns a full packed ARGB int (alpha in the high
     *  byte) instead of bare RGB, and lets a token carry its own alpha: 8 hex digits are read as
     *  {@code RRGGBBAA} (alpha in the low byte, CSS-style — the low byte is the natural "last digits
     *  typed" position, unlike Minecraft's own 0xAARRGGBB convention which would put it first). Any
     *  other form (6-digit hex, "0x"-prefixed, named {@link ChatFormatting} colors) has no alpha of its
     *  own and falls back to {@code defaultAlpha} — this is what keeps every existing 6-digit/named
     *  color entry behaving exactly as before (globally alpha'd via blockHighlightAlpha) while still
     *  letting a specific pattern or cycle-list entry opt into its own independent opacity. */
    public static Integer parseColorTokenARGB(String token, int defaultAlpha) {
        if (token == null || token.isBlank()) return null;
        String t = token.trim();
        ChatFormatting named = ChatFormatting.byName(t.toUpperCase().replace(' ', '_'));
        if (named != null && named.getColorValue() != null) {
            return (clampByte(defaultAlpha) << 24) | named.getColorValue();
        }
        String hex = t.replaceFirst("^(#|0x)", "");
        try {
            if (hex.length() > 6) {
                long full = Long.parseLong(hex, 16); // RRGGBBAA
                int rgb = (int) ((full >> 8) & 0xFFFFFF);
                int alpha = (int) (full & 0xFF);
                return (alpha << 24) | rgb;
            }
            int rgb = Integer.parseInt(hex, 16) & 0xFFFFFF;
            return (clampByte(defaultAlpha) << 24) | rgb;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /** Linearly interpolates from {@code fromColor} (t=0) to {@code toColor} (t=1), per RGB channel
     *  independently — plus alpha (high byte), so a packed ARGB pair fades opacity along with color
     *  instead of snapping. Passing plain RGB ints (no alpha bits set) still works exactly as before
     *  since an absent alpha byte just interpolates 0 -> 0. {@code t} is clamped to [0,1]. */
    public static int lerpColor(int fromColor, int toColor, double t) {
        float f = (float) Math.max(0.0, Math.min(1.0, t));
        int fa = (fromColor >>> 24) & 0xFF, fr = (fromColor >> 16) & 0xFF, fg = (fromColor >> 8) & 0xFF, fb = fromColor & 0xFF;
        int ta = (toColor   >>> 24) & 0xFF, tr = (toColor   >> 16) & 0xFF, tg = (toColor   >> 8) & 0xFF, tb = toColor   & 0xFF;
        int a = Math.round(fa + (ta - fa) * f);
        int r = Math.round(fr + (tr - fr) * f);
        int g = Math.round(fg + (tg - fg) * f);
        int b = Math.round(fb + (tb - fb) * f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
