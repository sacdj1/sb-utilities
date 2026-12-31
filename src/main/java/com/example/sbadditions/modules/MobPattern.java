package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mob pattern matching shared by Mob ESP, Mob Hitbox and kill goals, with per-pattern modifiers:
 * <ul>
 *   <li>{@code type:spider} — match the mob's actual type id ({@code minecraft:spider}), never its
 *       name, so it can't catch {@code minecraft:cave_spider} or be thrown off by SkyBlock
 *       nametags like "[Lv5] Spider 100/100❤".</li>
 *   <li>{@code =spider} — exact name match for just this pattern (the global Exact Match setting
 *       still applies to every pattern).</li>
 *   <li>{@code !cave} — exclude: no match if any of the mob's names contain this. Chainable:
 *       {@code zombie !villager !pigman}.</li>
 * </ul>
 * Plain words match as before (contains, underscores = spaces). Modifiers combine:
 * {@code type:zombie !boss}, {@code spider !cave red}.
 */
public final class MobPattern {
    private MobPattern() {}

    public record Parsed(String typeId, String text, boolean exact, List<String> excludes) {}

    public static Parsed parse(String raw) {
        String typeId = null;
        boolean exact = false;
        List<String> words = new ArrayList<>();
        List<String> excludes = new ArrayList<>();
        for (String tok : raw.trim().split("\\s+")) {
            if (tok.isEmpty()) continue;
            String t = tok.toLowerCase(Locale.ROOT);
            if (t.startsWith("type:") && t.length() > 5) {
                String id = t.substring(5).replace(' ', '_');
                typeId = id.contains(":") ? id : "minecraft:" + id;
            } else if (t.startsWith("!") && t.length() > 1) {
                excludes.add(t.substring(1).replace('_', ' '));
            } else if (t.startsWith("=") && t.length() > 1) {
                exact = true;
                words.add(t.substring(1).replace('_', ' '));
            } else {
                words.add(t.replace('_', ' '));
            }
        }
        String text = words.isEmpty() ? null : String.join(" ", words);
        return new Parsed(typeId, text, exact, excludes);
    }

    /** Names must already be lower-cased with formatting codes stripped. */
    public static boolean matches(Parsed p, Entity entity, String typeName, String displayName,
                                  String customName, String nearbyName, boolean globalExact) {
        if (p.typeId() == null && p.text() == null) return false; // only exclusions — matches nothing on its own
        if (p.typeId() != null
                && !BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(p.typeId())) return false;
        if (p.text() != null) {
            String t = p.text();
            boolean ok = (p.exact() || globalExact)
                ? (typeName.equals(t) || displayName.equals(t) || customName.equals(t) || nearbyName.equals(t))
                : (typeName.contains(t) || displayName.contains(t) || customName.contains(t) || nearbyName.contains(t));
            if (!ok) return false;
        }
        for (String ex : p.excludes()) {
            if (typeName.contains(ex) || displayName.contains(ex) || customName.contains(ex) || nearbyName.contains(ex)) return false;
        }
        return true;
    }
}
