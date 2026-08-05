package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A shared, user-editable registry of named block groups (e.g. "mithril" → the set of reskinned
 * blocks Hypixel actually sends for it, plus a default weight) — the single source of truth every
 * feature's block matching (No Break, No Interact, Tool Swap) resolves aliases and default
 * weights through, instead of each feature hardcoding (and drifting from) its own copy.
 */
public final class BlockGroups {
    private BlockGroups() {}

    public record Group(String name, int weight, List<String> patterns) {
        /** The OR-joined pattern string, in the format {@code matchesBlock} already understands. */
        String asOrPattern() { return String.join("|", patterns); }
    }

    private static Map<String, Group> parseAll(List<String> raw) {
        Map<String, Group> out = new LinkedHashMap<>();
        for (String line : raw) {
            if (line == null || line.isBlank()) continue;
            String[] parts = line.trim().split("\\s+", 3);
            if (parts.length < 3) continue;
            String name = parts[0];
            int weight;
            try {
                weight = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            List<String> patterns = List.of(parts[2].split("\\|"));
            out.put(name.toLowerCase(), new Group(name, weight, patterns));
        }
        return out;
    }

    private static Group lookup(String pattern) {
        String key = pattern.contains(":") ? pattern.substring(pattern.indexOf(':') + 1) : pattern;
        return parseAll(SBAdditionsConfig.INSTANCE.blockGroups).get(key.toLowerCase());
    }

    /** Expands a group name to its OR-joined pattern set; returns the input unchanged if it isn't a known group. */
    public static String resolve(String pattern) {
        Group g = lookup(pattern);
        return g != null ? g.asOrPattern() : pattern;
    }

    /** The group's configured default weight, or 0 if the pattern isn't a known group name. */
    public static int weightOf(String pattern) {
        Group g = lookup(pattern);
        return g != null ? g.weight() : 0;
    }
}
