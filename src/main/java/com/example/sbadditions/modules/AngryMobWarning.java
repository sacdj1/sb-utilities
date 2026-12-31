package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.DeltaTracker;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Warns (sound + optional chat message) whenever a mob is actually angry/targeting the player —
 * not just any hostile-type mob standing nearby (Minecraft's real AI target isn't synced to the
 * client at all, so "close enough" was the old, much noisier proxy). Two real signals instead:
 * {@link NeutralMob} mobs (Wolf, Bee, Zombified Piglin, Polar Bear, ...) expose a genuinely synced
 * anger state, used directly; everything else in the hostile/angerable candidate pool (zombies,
 * skeletons, spiders, ...) has no such synced flag, so a sustained facing-toward-the-player check
 * (held for angryMobWarningFacingTicks) approximates "actively engaging" instead. Generalizes
 * {@link CreeperWarning}'s proximity model, and draws a small directional arrow around the
 * crosshair for every currently-targeting mob (see DirectionArrow), plus an optional "⚠" icon
 * floating above each one's actual position in the world (see angryMobWarningWorldIconEnabled).
 */
public class AngryMobWarning {

    private static final Set<UUID> warned = new HashSet<>();
    private static final Map<UUID, Integer> facingStreak = new HashMap<>();
    private static volatile List<Entity> nearby = List.of();
    private static KeyMapping toggleKey;

    /** One entity's world icon spot already projected to framebuffer-pixel screen coordinates —
     *  computed in {@link #onWorldRender} (the only place a {@link LevelRenderContext} is
     *  available, which {@link WorldToScreen#project} needs) and consumed a moment later in
     *  {@link #onHudRender} (the only place a real 2D {@link GuiGraphicsExtractor} is available). */
    private record IconSpot(float x, float y, int color) {}
    private static volatile List<IconSpot> iconSpots = List.of();

    @SuppressWarnings("deprecation")
    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.angry-mob-warning",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_5,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(AngryMobWarning::onTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "angry_mob_warning_hud"), AngryMobWarning::onHudRender);
        LevelRenderEvents.COLLECT_SUBMITS.register(AngryMobWarning::onWorldRender);
    }

    /** Projects each currently-targeting mob's head position to screen space — the World Icon
     *  option (see onHudRender for the actual draw) needs this run from a LevelRenderEvents hook
     *  specifically, since that's the only place the camera/projection matrices WorldToScreen relies
     *  on are actually available; HudRenderCallback doesn't get a LevelRenderContext at all. */
    private static void onWorldRender(LevelRenderContext ctx) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.angryMobWarningEnabled || !cfg.angryMobWarningWorldIconEnabled) {
            if (!iconSpots.isEmpty()) iconSpots = List.of();
            return;
        }
        List<Entity> snapshot = nearby;
        if (snapshot.isEmpty()) { iconSpots = List.of(); return; }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) { iconSpots = List.of(); return; }
        double rangeSq = cfg.angryMobWarningRange * cfg.angryMobWarningRange;

        List<IconSpot> found = new ArrayList<>(snapshot.size());
        for (Entity entity : snapshot) {
            Vec3 headPos = new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() + 0.3, entity.getZ());
            WorldToScreen.ScreenPoint pt = WorldToScreen.project(ctx, mc, headPos);
            if (!pt.visible()) continue;
            double distFraction = rangeSq > 0 ? Math.min(1.0, entity.distanceToSqr(mc.player) / rangeSq) : 0;
            int color = 0xFF000000 | EspColor.lerpColor(0xFF3333, 0xFFCC33, distFraction);
            found.add(new IconSpot(pt.x(), pt.y(), color));
        }
        iconSpots = found;
    }

    private static void onTick(Minecraft mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.consumeClick()) {
            cfg.angryMobWarningEnabled = !cfg.angryMobWarningEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendOverlayMessage(Component.literal(
                    "[Angry Mob Warning] " + (cfg.angryMobWarningEnabled ? "ON" : "OFF")));
        }
        if (!cfg.angryMobWarningEnabled) { warned.clear(); facingStreak.clear(); nearby = List.of(); return; }
        if (mc.player == null || mc.level == null) { warned.clear(); facingStreak.clear(); nearby = List.of(); return; }

        double rangeSq = cfg.angryMobWarningRange * cfg.angryMobWarningRange;
        List<Entity> found = new ArrayList<>();
        Set<UUID> stillTargeting = new HashSet<>();
        Set<UUID> stillTracked = new HashSet<>();

        for (Entity entity : mc.level.entitiesForRendering()) {
            // Broader than just Java's Monster class — also catches neutral-turned-angry
            // mobs (wolves, bees, zombified piglins, polar bears) via NeutralMob.
            if (!(entity instanceof Mob mob)) continue;
            if (!(entity instanceof Monster) && !(entity instanceof NeutralMob)) continue;
            if (entity.distanceToSqr(mc.player) > rangeSq) continue;
            // Custom SkyBlock mobs are sometimes an invisible base entity with the real visual
            // appearance handled separately — warning about something that isn't visibly there at
            // all reads as a false positive even when the underlying entity is technically real.
            if (cfg.angryMobWarningExcludeInvisible && mob.isInvisible()) continue;

            UUID id = entity.getUUID();
            boolean targeting;
            if (entity instanceof NeutralMob angerable) {
                // Real, synced anger state — no approximation needed for these.
                targeting = angerable.getPersistentAngerEndTime() > 0;
            } else {
                boolean facingNow = isFacingPlayer(entity, mc.player, cfg.angryMobWarningFacingAngleDegrees);
                int streak = facingNow ? facingStreak.getOrDefault(id, 0) + 1 : 0;
                facingStreak.put(id, streak);
                stillTracked.add(id);
                targeting = streak >= cfg.angryMobWarningFacingTicks;
            }
            if (!targeting) continue;

            found.add(entity);
            stillTargeting.add(id);
            if (warned.contains(id)) continue;

            warned.add(id);
            if (cfg.angryMobWarningSound) {
                AlertSound.playPositional(cfg.angryMobWarningSoundOverrideVolume, cfg.angryMobWarningSoundVolumePercent,
                    cfg.angryMobWarningSoundFile, SoundEvents.ZOMBIE_AMBIENT, "Angry Mob Warning",
                    cfg.angryMobWarningDirectionalSound, entity.getX(), entity.getY(), entity.getZ());
            }
            if (cfg.angryMobWarningAlert) {
                mc.player.sendSystemMessage(Component.literal(
                    "[SSBU] ⚠ Mob targeting you!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            }
        }

        // Cleared on losing the target (not just leaving range) — a mob that loses aggro and
        // re-aggros later warns again, matching "warn when it becomes angry at me" rather than
        // "warn once ever while it happens to be nearby".
        warned.retainAll(stillTargeting);
        facingStreak.keySet().retainAll(stillTracked);
        nearby = found;
    }

    /** Best-effort proxy for "actively engaging the player" on mob types with no synced anger
     *  state — most hostile-mob AI continuously reorients to face its target while pursuing it, so
     *  a sustained (not just momentary) facing angle is a reasonable stand-in for the real,
     *  unsynced AI target. */
    private static boolean isFacingPlayer(Entity entity, Player player, double thresholdDeg) {
        double dx = player.getX() - entity.getX();
        double dz = player.getZ() - entity.getZ();
        double angleToPlayer = Math.toDegrees(Math.atan2(-dx, dz));
        double relative = Mth.wrapDegrees(angleToPlayer - entity.getYRot());
        return Math.abs(relative) <= thresholdDeg;
    }

    private static void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.angryMobWarningEnabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        if (cfg.angryMobWarningWorldIconEnabled) drawWorldIcons(ctx, mc);

        if (!cfg.angryMobWarningArrowEnabled) return;
        List<Entity> snapshot = nearby;
        if (snapshot.isEmpty()) return;

        int radius = cfg.angryMobWarningArrowRadius;
        double rangeSq = cfg.angryMobWarningRange * cfg.angryMobWarningRange;

        // Layer By Distance: closest-first iteration order means closer targets' arrows are drawn
        // LAST (on top) whenever two overlap on screen, instead of an arbitrary draw order winning.
        List<Entity> drawOrder = snapshot;
        if (cfg.angryMobWarningArrowLayerByDistance) {
            drawOrder = new java.util.ArrayList<>(snapshot);
            drawOrder.sort(java.util.Comparator.comparingDouble(
                (Entity e) -> e.distanceToSqr(mc.player)).reversed());
        }

        for (Entity entity : drawOrder) {
            double distFraction = rangeSq > 0 ? Math.min(1.0, entity.distanceToSqr(mc.player) / rangeSq) : 0;
            int alpha = cfg.angryMobWarningArrowDistanceAlpha
                ? EspColor.distanceAlpha(255, cfg.angryMobWarningArrowAlphaMin, 1.0, distFraction)
                : 255;
            // lerpColor packs only RGB (no alpha) — the distance-alpha value above fills the alpha
            // byte for the fill's ARGB format.
            int color = (alpha << 24) | EspColor.lerpColor(0xFF3333, 0xFFCC33, distFraction); // red up close, yellow further out
            float size = cfg.angryMobWarningArrowSize;
            if (cfg.angryMobWarningArrowDistanceSize) {
                size *= (float) (1.0 - (1.0 - cfg.angryMobWarningArrowSizeMin) * distFraction);
            }
            DirectionArrow.draw(ctx, mc, entity, radius, color, !cfg.angryMobWarningArrowIgnorePitch, size);
        }
    }

    /** Draws the "⚠" icon at each spot onWorldRender already projected to screen space this frame.
     *  WorldToScreen returns FRAMEBUFFER pixels (matching Window.getFramebufferWidth/Height, which
     *  can differ from the logical/scaled pixels GuiGraphicsExtractor otherwise works in under content
     *  scaling) — divides by the window's scale factor to convert into the same space ctx.fill/
     *  drawText expect. */
    private static void drawWorldIcons(GuiGraphicsExtractor ctx, Minecraft mc) {
        List<IconSpot> spots = iconSpots;
        if (spots.isEmpty()) return;
        double scale = mc.getWindow().getGuiScale();
        String glyph = "⚠";
        float textScale = SBAdditionsConfig.INSTANCE.angryMobWarningWorldIconScale;
        int w = mc.font.width(glyph);
        for (IconSpot spot : spots) {
            float x = (float) (spot.x() / scale);
            float y = (float) (spot.y() / scale);
            ctx.pose().pushMatrix();
            ctx.pose().translate(x, y);
            ctx.pose().scale(textScale);
            ctx.text(mc.font, glyph, -w / 2, -mc.font.lineHeight / 2, spot.color(), true);
            ctx.pose().popMatrix();
        }
    }
}
