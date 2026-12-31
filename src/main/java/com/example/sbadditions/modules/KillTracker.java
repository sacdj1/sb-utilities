package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;


import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Feeds {@link SBAdditionsConfig#statCounters}' {@code "kill_<mobPattern>"} entries (underscores =
 * spaces in the pattern, same convention as every other pattern list here) — lets a Stat Goal
 * target e.g. "kill 500 zombies" the same way it already targets a fairy-soul-style counter, just
 * fed by combat instead of chat. Only ever watches for mobs matching a pattern that's actually part
 * of an active kill goal (parsed fresh from {@code cfg.statGoals} on every attack) — it doesn't
 * track kills of anything you haven't set a goal for.
 * <p>
 * A pattern may itself be a {@code +}-separated OR-list (e.g. {@code kill_zombie+skeleton}) — Brigadier's
 * word-argument parser only allows letters/digits/{@code _-.+}, so {@code +} stands in for "or" the
 * same way {@code _} stands in for a space. One kill can credit MULTIPLE active goals at once if it
 * matches more than one of them (e.g. a zombie villager death credits both a {@code kill_zombie}
 * goal and a separate {@code kill_zombie_villager} goal, since "zombie villager" contains "zombie").
 * <p>
 * Kill attribution is a heuristic, not a guarantee: SkyBlock's combat is server-authoritative and
 * doesn't expose a clean "you got the credited kill" signal to the client. An entity counts as
 * killed by you if it goes fully dead ({@link LivingEntity#isDead()}) within {@link
 * #KILL_WINDOW_TICKS} of the last time you attacked it. Good enough for casual kill-counting
 * toward a goal; not meant to be exact under heavy multiplayer/mob-farm crossfire where someone
 * else might land the actual finishing hit after yours.
 */
public class KillTracker {

    private static final int KILL_WINDOW_TICKS = 100; // 5s — how long a hit "counts" toward a death after landing
    private static final String KEY_PREFIX = "kill_";
    private static final double NEARBY_NAME_RANGE_SQ = 2.5 * 2.5;

    // UUID -> tick last attacked by the local player — only entities matching an active kill goal
    // ever get added here, so this stays tiny (0-few entries) in normal play.
    private static final Map<UUID, Long> recentlyAttacked = new HashMap<>();
    private static long tickCounter = 0;

    public static void init() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!(world instanceof net.minecraft.client.multiplayer.ClientLevel clientWorld)) return InteractionResult.PASS;
            if (!matchingKeys(entity, clientWorld).isEmpty()) recentlyAttacked.put(entity.getUUID(), tickCounter);
            return InteractionResult.PASS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            tickCounter++;
            if (mc.level == null || recentlyAttacked.isEmpty()) return;

            var it = recentlyAttacked.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                if (tickCounter - e.getValue() > KILL_WINDOW_TICKS) { it.remove(); continue; }

                Entity entity = null;
                for (Entity candidate : mc.level.entitiesForRendering()) {
                    if (candidate.getUUID().equals(e.getKey())) { entity = candidate; break; }
                }
                if (entity == null) continue; // not found this tick (chunk edge, etc.) — still within window, keep waiting
                if (!(entity instanceof LivingEntity living)) { it.remove(); continue; }
                if (!living.isAlive() || living.getHealth() <= 0f) {
                    for (String key : matchingKeys(entity, mc.level)) recordKill(key);
                    it.remove();
                }
            }
        });
    }

    /** Every active "kill_" stat goal this entity matches — its type name, display name, custom
     *  name, or a nearby entity's custom name (same fallback Mob Hitbox uses — SkyBlock mobs often
     *  carry their visible name on a separate invisible ArmorStand) containing at least one of the
     *  goal's {@code +}-separated mob patterns. Returns full stat keys (e.g. "kill_zombie"), not
     *  just the pattern, since that's what statCounters is actually keyed by — one kill can appear
     *  in more than one goal's list if it matches several at once. */
    private static List<String> matchingKeys(Entity entity, net.minecraft.client.multiplayer.ClientLevel world) {
        List<String> keys = new java.util.ArrayList<>();
        for (String raw : SBAdditionsConfig.INSTANCE.statGoals) {
            if (raw == null || raw.isBlank()) continue;
            String key = raw.trim().split("\\s+")[0].toLowerCase();
            if (key.startsWith(KEY_PREFIX) && key.length() > KEY_PREFIX.length()) keys.add(key);
        }
        if (keys.isEmpty()) return List.of();

        String typeName    = stripCodes(entity.getType().getDescription().getString()).toLowerCase();
        String displayName = stripCodes(entity.getDisplayName().getString()).toLowerCase();
        Component customText    = entity.getCustomName();
        String customName  = customText != null ? stripCodes(customText.getString()).toLowerCase() : "";

        String nearbyName = "";
        for (Entity ne : world.entitiesForRendering()) {
            if (ne == entity) continue;
            Component n = ne.getCustomName();
            if (n == null || n.getString().isBlank()) continue;
            if (ne.distanceToSqr(entity) > NEARBY_NAME_RANGE_SQ) continue;
            nearbyName = stripCodes(n.getString()).toLowerCase();
            break;
        }

        List<String> matched = new java.util.ArrayList<>();
        for (String key : keys) {
            List<String> alts = new java.util.ArrayList<>();
            for (String alt : key.substring(KEY_PREFIX.length()).split("\\+")) alts.addAll(MobGroups.expand(alt)); // group names -> members
            for (String alt : alts) {
                // kill_ keys use underscores for spaces; type: ids keep theirs (MobPattern re-joins them)
                String pattern = alt.toLowerCase();
                if (pattern.isBlank()) continue;
                if (MobPattern.matches(MobPattern.parse(pattern.replace('_', ' ').replaceAll("type:(\\S+) (\\S+)", "type:$1_$2")),
                        entity, typeName, displayName, customName, nearbyName, false)) {
                    matched.add(key);
                    break;
                }
            }
        }
        return matched;
    }

    private static void recordKill(String statKey) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        cfg.statCounters.put(statKey, cfg.statCounters.getOrDefault(statKey, 0.0) + 1);
        SBAdditionsConfig.save();
    }

    private static String stripCodes(String s) {
        return s.replaceAll("§.", "");
    }
}
