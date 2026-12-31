package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import java.util.ArrayList;
import java.util.List;

/**
 * Named groups of mob patterns — the mob equivalent of {@link BlockGroups}. Define e.g.
 * "undead zombie|skeleton|wither_skeleton" once on the Mob Groups page, then use just "undead"
 * anywhere a mob pattern is accepted (Mob ESP, Mob Hitbox, kill goals like kill_undead). A pattern
 * that isn't a group name is used as-is, so existing lists keep working unchanged.
 */
public final class MobGroups {
    private MobGroups() {}

    /** The member patterns of the group named {@code pattern} (case-insensitive), or just
     *  {@code [pattern]} if it isn't a group name. Underscores in a group name match spaces too,
     *  same as kill goal keys (kill_undead_mobs -> "undead mobs"). */
    public static List<String> expand(String pattern) {
        if (pattern == null) return List.of();
        String want = pattern.trim().toLowerCase();
        String wantSpaced = want.replace('_', ' ');
        List<String> groups = SBAdditionsConfig.INSTANCE.mobGroups;
        if (groups != null) {
            for (String line : groups) {
                if (line == null || line.isBlank()) continue;
                String trimmed = line.trim();
                int space = trimmed.indexOf(' ');
                if (space <= 0) continue;
                String name = trimmed.substring(0, space).toLowerCase();
                if (!name.equals(want) && !name.replace('_', ' ').equals(wantSpaced)) continue;
                List<String> out = new ArrayList<>();
                for (String p : trimmed.substring(space + 1).split("\\|")) {
                    if (!p.isBlank()) out.add(p.trim());
                }
                if (!out.isEmpty()) return out;
            }
        }
        return List.of(pattern);
    }
}
