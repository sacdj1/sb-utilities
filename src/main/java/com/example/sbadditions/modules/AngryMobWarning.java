package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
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
 * client at all, so "close enough" would be a much noisier proxy). Two real signals instead:
 * {@link NeutralMob} mobs (Wolf, Bee, Zombified Piglin, Polar Bear, ...) expose a genuinely synced
 * anger state, used directly; everything else in the hostile/angerable candidate pool (zombies,
 * skeletons, spiders, ...) has no such synced flag, so a sustained facing-toward-the-player check
 * approximates "actively engaging" instead. Generalizes {@link CreeperWarning}'s proximity model,
 * and draws a small directional arrow around the crosshair for every currently-targeting mob.
 */
public class AngryMobWarning {

    private static final Set<UUID> warned = new HashSet<>();
    private static final Map<UUID, Integer> facingStreak = new HashMap<>();
    private static volatile List<Entity> nearby = List.of();
    private static KeyMapping toggleKey;

    @SuppressWarnings("deprecation")
    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.angry-mob-warning",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_5,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(AngryMobWarning::onTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "angry_mob_warning"), AngryMobWarning::onHudRender);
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

        warned.retainAll(stillTargeting);
        facingStreak.keySet().retainAll(stillTracked);
        nearby = found;
    }

    private static boolean isFacingPlayer(Entity entity, Player player, double thresholdDeg) {
        double dx = player.getX() - entity.getX();
        double dz = player.getZ() - entity.getZ();
        double angleToPlayer = Math.toDegrees(Math.atan2(-dx, dz));
        double relative = Mth.wrapDegrees(angleToPlayer - entity.getYRot());
        return Math.abs(relative) <= thresholdDeg;
    }

    private static void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.angryMobWarningEnabled || !cfg.angryMobWarningArrowEnabled) return;
        List<Entity> snapshot = nearby;
        if (snapshot.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;

        int radius = cfg.angryMobWarningArrowRadius;
        double rangeSq = cfg.angryMobWarningRange * cfg.angryMobWarningRange;

        for (Entity entity : snapshot) {
            double distFraction = rangeSq > 0 ? Math.min(1.0, entity.distanceToSqr(mc.player) / rangeSq) : 0;
            int nr = 0xFF, ng = 0x33, nb = 0x33; // red up close
            int fr = 0xFF, fg = 0xCC, fb = 0x33; // yellow further out
            int r = (int) Math.round(nr + (fr - nr) * distFraction);
            int g = (int) Math.round(ng + (fg - ng) * distFraction);
            int b = (int) Math.round(nb + (fb - nb) * distFraction);
            int color = 0xFF000000 | (r << 16) | (g << 8) | b;
            DirectionArrow.draw(ctx, mc, entity, radius, color, cfg.angryMobWarningArrowPitchAware);
        }
    }
}
