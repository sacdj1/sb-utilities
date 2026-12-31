package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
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
    // override from a "pattern [color]" syntax entry (see matchedColor). minX..maxZ are this
    // tick's raw bounding box, used as-is when Interpolate Position is off; entity is kept around
    // so onRender can instead recompute a smoothly-interpolated box every frame when it's on.
    private record Target(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double distSq, int color, Entity entity) {}

    /** One Patterns entry: entity pattern + its resolved color (the global Color, or a per-pattern
     *  override from a "pattern [color]" syntax line — see EspColor.parseColorTokenARGB). */
    private record EntityPattern(String pattern, Integer color) {}

    private static volatile List<Target> targets = List.of();
    private static KeyBinding toggleKey;
    private static int warnCooldownTicks = 0;
    private static final int WARN_COOLDOWN_TICKS = 200; // 10s

    public static void init() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.sb-additions.mob-hitbox",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_MULTIPLY,
            new KeyBinding.Category(Identifier.of("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(MobHitbox::onTick);
        WorldRenderEvents.AFTER_ENTITIES.register(MobHitbox::onRender);
    }

    private static void onTick(MinecraftClient mc) {
        if (warnCooldownTicks > 0) warnCooldownTicks--;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.wasPressed()) {
            cfg.mobHitboxEnabled = !cfg.mobHitboxEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendMessage(Text.literal(
                    "[Mob Hitbox] " + (cfg.mobHitboxEnabled ? "ON" : "OFF")), true);
        }

        if (mc.world == null || mc.player == null) { targets = List.of(); return; }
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
        for (Entity e : mc.world.getEntities()) {
            Text name = e.getCustomName();
            if (name != null && !name.getString().isBlank()) namedEntities.add(e);
        }
        double nearbyNameRangeSq = 2.5 * 2.5;

        for (Entity entity : mc.world.getEntities()) {
            if (entity == mc.player) continue;
            double distSq = entity.squaredDistanceTo(mc.player);
            if (distSq > rangeSq) continue;

            String typeName    = stripCodes(entity.getType().getName().getString()).toLowerCase();
            String displayName = stripCodes(entity.getDisplayName().getString()).toLowerCase();
            Text customText    = entity.getCustomName();
            String customName  = customText != null ? stripCodes(customText.getString()).toLowerCase() : "";

            String nearbyName = "";
            for (Entity ne : namedEntities) {
                if (ne == entity || ne.squaredDistanceTo(entity) > nearbyNameRangeSq) continue;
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
                    Box bb = entity.getBoundingBox();
                    int color = ep.color() != null ? ep.color() : defaultColor;
                    found.add(new Target(bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, distSq, color, entity));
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

    private static void onRender(WorldRenderContext ctx) {
        List<Target> snapshot = targets;
        if (snapshot.isEmpty()) return;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        MinecraftClient mc = MinecraftClient.getInstance();
        VertexConsumerProvider.Immediate consumers = mc.getBufferBuilders().getEntityVertexConsumers();
        Vec3d cam = ctx.gameRenderer().getCamera().getCameraPos();

        MatrixStack matrices = new MatrixStack();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer buf = consumers.getBuffer(EspRenderer.highlightLayer());

        float lw = cfg.mobHitboxLineWidth;
        boolean fill = cfg.mobHitboxFillEnabled;
        int fillA = cfg.mobHitboxFillAlpha;
        boolean interpolate = cfg.mobHitboxInterpolate;
        float tickDelta = interpolate ? mc.getRenderTickCounter().getTickProgress(false) : 0f;

        for (Target t : snapshot) {
            // Per-target color already resolved in onTick (global Color/Alpha, or a per-pattern
            // override) — the fill reuses its RGB but keeps its OWN Fill Alpha regardless, same as
            // Block Highlight keeps Border Alpha independent of the fill's own alpha.
            int color = t.color();
            int a = (color >>> 24) & 0xFF, r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;

            double minX = t.minX(), minY = t.minY(), minZ = t.minZ();
            double maxX = t.maxX(), maxY = t.maxY(), maxZ = t.maxZ();

            // Target's box is a snapshot from whichever tick last rescanned — recentering it on the
            // entity's own interpolated (lastRenderX/Y/Z -> current) position every frame keeps fast
            // movers from visibly "stepping" between ticks, same as vanilla's own model rendering.
            Entity entity = t.entity();
            if (interpolate && entity != null && !entity.isRemoved()) {
                double dx = MathHelper.lerp(tickDelta, entity.lastRenderX, entity.getX()) - entity.getX();
                double dy = MathHelper.lerp(tickDelta, entity.lastRenderY, entity.getY()) - entity.getY();
                double dz = MathHelper.lerp(tickDelta, entity.lastRenderZ, entity.getZ()) - entity.getZ();
                minX += dx; maxX += dx;
                minY += dy; maxY += dy;
                minZ += dz; maxZ += dz;
            }

            float x = (float) (minX - cam.x);
            float y = (float) (minY - cam.y);
            float z = (float) (minZ - cam.z);
            float w = (float) (maxX - minX);
            float h = (float) (maxY - minY);
            float d = (float) (maxZ - minZ);
            if (fill) EspRenderer.boxFaces(buf, entry, x, y, z, w, h, d, r, g, b, fillA);
            EspRenderer.box(buf, entry, x, y, z, w, h, d, r, g, b, a, lw);
        }

        consumers.draw(EspRenderer.highlightLayer());
    }

    private static String stripCodes(String s) {
        return s.replaceAll("§.", "");
    }
}
