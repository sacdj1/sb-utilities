package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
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
            if (matchingKey(entity, clientWorld) != null) recentlyAttacked.put(entity.getUUID(), tickCounter);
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
                if (living.isDeadOrDying() || living.getHealth() <= 0f) {
                    String key = matchingKey(entity, mc.level);
                    if (key != null) recordKill(key);
                    it.remove();
                }
            }
        });
    }

    /** Which active "kill_" stat goal (if any) this entity matches — its type name, display name,
     *  custom name, or a nearby entity's custom name (same fallback Mob Hitbox uses — SkyBlock mobs
     *  often carry their visible name on a separate invisible ArmorStand) containing the goal's mob
     *  pattern. Returns the full stat key (e.g. "kill_zombie"), not just the pattern, since that's
     *  what statCounters is actually keyed by. */
    private static String matchingKey(Entity entity, net.minecraft.client.multiplayer.ClientLevel world) {
        List<String> keys = new java.util.ArrayList<>();
        for (String raw : SBAdditionsConfig.INSTANCE.statGoals) {
            if (raw == null || raw.isBlank()) continue;
            String key = raw.trim().split("\\s+")[0].toLowerCase();
            if (key.startsWith(KEY_PREFIX) && key.length() > KEY_PREFIX.length()) keys.add(key);
        }
        if (keys.isEmpty()) return null;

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

        for (String key : keys) {
            String pattern = key.substring(KEY_PREFIX.length()).replace('_', ' ');
            if (typeName.contains(pattern) || displayName.contains(pattern)
                    || customName.contains(pattern) || nearbyName.contains(pattern)) return key;
        }
        return null;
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
