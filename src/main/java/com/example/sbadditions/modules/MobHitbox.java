package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Mob Hitbox — deliberately NOT called "ESP": a normal depth-tested wireframe box around matched
 * entities, hidden behind walls/terrain like anything else in the world, never drawn through solid
 * blocks (see EspRenderer#highlightLayer). Just makes a mob's actual hitbox visible at a glance
 * (aiming/range judgment), not a way to see something you couldn't otherwise.
 */
public class MobHitbox {

    // color is packed ARGB (alpha high byte) — either the global Color/Alpha, or a per-pattern
    // override from a "pattern [color]" syntax entry (see matchedColor).
    private record Target(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double distSq, int color) {}

    /** One Patterns entry: entity pattern + its resolved color (the global Color, or a per-pattern
     *  override from a "pattern [color]" syntax line — see EspColor.parseColorTokenARGB). */
    private record EntityPattern(String pattern, Integer color) {}

    private static volatile List<Target> targets = List.of();
    private static KeyMapping toggleKey;
    private static int warnCooldownTicks = 0;
    private static final int WARN_COOLDOWN_TICKS = 200; // 10s

    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.mob-hitbox",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_MULTIPLY,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(MobHitbox::onTick);
        // No literal AFTER_ENTITIES equivalent in 26.1 — AFTER_TRANSLUCENT_FEATURES is the closest
        // match since every EspRenderer layer we draw through (highlightLayer/tintLayer/linesLayer)
        // uses translucent-family blending (see EspRenderer's pipeline definitions).
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(MobHitbox::onRender);
    }

    private static void onTick(Minecraft mc) {
        if (warnCooldownTicks > 0) warnCooldownTicks--;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.consumeClick()) {
            cfg.mobHitboxEnabled = !cfg.mobHitboxEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendOverlayMessage(Component.literal(
                    "[Mob Hitbox] " + (cfg.mobHitboxEnabled ? "ON" : "OFF")));
        }

        if (mc.level == null || mc.player == null) { targets = List.of(); return; }
        if (!cfg.mobHitboxEnabled || cfg.mobHitboxPatterns.isEmpty()) { targets = List.of(); return; }

        double rangeSq = cfg.mobHitboxRange * cfg.mobHitboxRange;
        int defaultColor = (cfg.mobHitboxColorA << 24) | (cfg.mobHitboxColorR << 16) | (cfg.mobHitboxColorG << 8) | cfg.mobHitboxColorB;
        // "pattern [color]" per entry — a trailing token that parses as a color overrides the
        // global Color/Alpha just for entities matching that specific pattern, same syntax and
        // parsing as Block Highlight's Blocks list.
        List<EntityPattern> patterns = new ArrayList<>(cfg.mobHitboxPatterns.size());
        for (String raw : cfg.mobHitboxPatterns) {
            if (raw == null || raw.isBlank()) continue;
            String trimmed = raw.trim();
            String[] parts = trimmed.split("\\s+");
            String pattern = trimmed;
            Integer color = null;
            if (parts.length >= 2) {
                Integer parsed = com.example.sbadditions.EspColor.parseColorTokenARGB(parts[parts.length - 1], cfg.mobHitboxColorA);
                if (parsed != null) {
                    color = parsed;
                    pattern = trimmed.substring(0, trimmed.lastIndexOf(parts[parts.length - 1])).trim();
                }
            }
            patterns.add(new EntityPattern(pattern, color));
        }
        List<Target> found = new ArrayList<>();

        // Same nearby-nametag fallback Mob ESP uses in the SSBUX sibling project — SkyBlock mobs
        // often carry their visible name (with level/health prefix) on a separate invisible
        // ArmorStand riding above the real mob's head rather than the mob's own name component, so
        // a pattern typed exactly as shown in-game would otherwise never match anything at all.
        List<Entity> namedEntities = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            Component name = e.getCustomName();
            if (name != null && !name.getString().isBlank()) namedEntities.add(e);
        }
        double nearbyNameRangeSq = 2.5 * 2.5;

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == mc.player) continue;
            double distSq = entity.distanceToSqr(mc.player);
            if (distSq > rangeSq) continue;

            String typeName    = stripCodes(entity.getType().getDescription().getString()).toLowerCase();
            String displayName = stripCodes(entity.getDisplayName().getString()).toLowerCase();
            Component customText    = entity.getCustomName();
            String customName  = customText != null ? stripCodes(customText.getString()).toLowerCase() : "";

            String nearbyName = "";
            for (Entity ne : namedEntities) {
                if (ne == entity || ne.distanceToSqr(entity) > nearbyNameRangeSq) continue;
                nearbyName = stripCodes(ne.getCustomName().getString()).toLowerCase();
                break;
            }

            for (EntityPattern ep : patterns) {
                if (ep.pattern().isBlank()) continue;
                String p = ep.pattern().toLowerCase().replace('_', ' ');
                boolean matched = cfg.mobHitboxExactMatch
                    ? (typeName.equals(p) || displayName.equals(p) || customName.equals(p) || nearbyName.equals(p))
                    : (typeName.contains(p) || displayName.contains(p) || customName.contains(p) || nearbyName.contains(p));
                if (matched) {
                    AABB bb = entity.getBoundingBox();
                    int color = ep.color() != null ? ep.color() : defaultColor;
                    found.add(new Target(bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, distSq, color));
                    break;
                }
            }
        }

        if (cfg.mobHitboxMaxRendered > 0 && found.size() > cfg.mobHitboxMaxRendered) {
            if (warnCooldownTicks <= 0 && mc.player != null) {
                StatusToast.show("[Mob Hitbox] " + found.size() + " entities matched — only showing "
                    + "the closest " + cfg.mobHitboxMaxRendered + " (raise Max Rendered or narrow "
                    + "Patterns/Range)", 0xFFFFAA00);
                warnCooldownTicks = WARN_COOLDOWN_TICKS;
            }
            found.sort(Comparator.comparingDouble(Target::distSq));
            found = new ArrayList<>(found.subList(0, cfg.mobHitboxMaxRendered));
        }

        targets = found;
    }

    private static void onRender(LevelRenderContext ctx) {
        List<Target> snapshot = targets;
        if (snapshot.isEmpty()) return;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        MultiBufferSource.BufferSource consumers = ctx.bufferSource();
        Vec3 cam = ctx.gameRenderer().getMainCamera().getCameraPos();

        PoseStack matrices = new PoseStack();
        PoseStack.Pose entry = matrices.last();
        VertexConsumer buf = consumers.getBuffer(EspRenderer.highlightLayer());

        float lw = cfg.mobHitboxLineWidth;
        boolean fill = cfg.mobHitboxFillEnabled;
        int fillA = cfg.mobHitboxFillAlpha;

        for (Target t : snapshot) {
            // Per-target color already resolved in onTick (global Color/Alpha, or a per-pattern
            // override) — the fill reuses its RGB but keeps its OWN Fill Alpha regardless, same as
            // Block Highlight keeps Border Alpha independent of the fill's own alpha.
            int color = t.color();
            int a = (color >>> 24) & 0xFF, r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;

            float x = (float) (t.minX() - cam.x);
            float y = (float) (t.minY() - cam.y);
            float z = (float) (t.minZ() - cam.z);
            float w = (float) (t.maxX() - t.minX());
            float h = (float) (t.maxY() - t.minY());
            float d = (float) (t.maxZ() - t.minZ());
            if (fill) EspRenderer.boxFaces(buf, entry, x, y, z, w, h, d, r, g, b, fillA);
            EspRenderer.box(buf, entry, x, y, z, w, h, d, r, g, b, a, lw);
        }
    }

    private static String stripCodes(String s) {
        return s.replaceAll("§.", "");
    }
}
