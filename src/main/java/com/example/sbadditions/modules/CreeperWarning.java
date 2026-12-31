package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.DeltaTracker;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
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
 * Warns (sound + optional chat/title) whenever a Creeper is within range and hasn't already been
 * warned about — mining areas with Creeper spawns (e.g. the gunpowder-heavy mines) mean one can
 * silently appear right next to you while you're focused on a block, with no vanilla warning
 * besides the hiss just before it detonates. Reskinned SkyBlock creepers still use the real vanilla
 * {@code Creeper} type under the hood, so this catches them regardless of custom name/skin.
 * <p>
 * Two optional extra filters, both off by default (plain proximity, the original behavior):
 * Require Ignited only counts a creeper once its fuse has actually started (a real, client-synced
 * flag — not a heuristic) — i.e. it's already close enough and has already noticed you, seconds
 * from exploding. Require Facing approximates "is it actually engaging me" for the (much more
 * common) non-ignited case, the same way {@link AngryMobWarning} does — Creepers don't expose a
 * synced AI-target flag the way NeutralMob mobs do, so a sustained facing-toward-the-player angle is
 * the best available client-side proxy.
 * <p>
 * Only warns ONCE per creeper (tracked by UUID) rather than every tick it stays in range/matching —
 * repeating every tick would make the alert meaningless noise instead of a "new threat" signal. The
 * tracked set clears once a creeper stops matching (leaves range, un-ignites, stops facing you, or
 * despawns/dies), so it can warn again later if the same or a different creeper starts matching.
 */
public class CreeperWarning {

    private static final Set<UUID> warned = new HashSet<>();
    private static final Map<UUID, Integer> facingStreak = new HashMap<>();
    private static volatile List<Entity> nearby = List.of();
    private static KeyMapping toggleKey;

    @SuppressWarnings("deprecation")
    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.creeper-warning",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_4,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(CreeperWarning::onTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "creeper_warning_hud"), CreeperWarning::onHudRender);
    }

    private static void onTick(Minecraft mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.consumeClick()) {
            cfg.creeperWarningEnabled = !cfg.creeperWarningEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendOverlayMessage(Component.literal(
                    "[Creeper Warning] " + (cfg.creeperWarningEnabled ? "ON" : "OFF")));
        }
        if (!cfg.creeperWarningEnabled) { warned.clear(); facingStreak.clear(); nearby = List.of(); return; }
        if (mc.player == null || mc.level == null) { warned.clear(); facingStreak.clear(); nearby = List.of(); return; }

        double rangeSq = cfg.creeperWarningRange * cfg.creeperWarningRange;
        List<Entity> found = new ArrayList<>();
        Set<UUID> stillMatching = new HashSet<>();
        Set<UUID> stillTracked = new HashSet<>();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof Creeper creeper)) continue;
            if (entity.distanceToSqr(mc.player) > rangeSq) continue;
            if (creeper.isInvisible() && !cfg.creeperWarningIncludeInvisible) continue;

            UUID id = entity.getUUID();

            // isIgnited() alone only reflects an EXTERNALLY lit creeper (flint and steel/campfire)
            // — a creeper's natural proximity-triggered fuse (the hissing/pulsing countdown most
            // players actually mean by "igniting") is a completely different, unflagged mechanism,
            // only otherwise readable via its lerped visual fuse progress. Checking both catches
            // either trigger.
            boolean actuallyIgnited = creeper.isIgnited() || creeper.getSwelling(1.0f) > 0f;
            if (cfg.creeperWarningRequireIgnited && !actuallyIgnited) {
                facingStreak.remove(id);
                continue;
            }

            if (cfg.creeperWarningRequireFacing) {
                boolean facingNow = isFacingPlayer(entity, mc.player, cfg.creeperWarningFacingAngleDegrees);
                int streak = facingNow ? facingStreak.getOrDefault(id, 0) + 1 : 0;
                facingStreak.put(id, streak);
                stillTracked.add(id);
                if (streak < cfg.creeperWarningFacingTicks) continue;
            }

            found.add(entity);
            stillMatching.add(id);
            if (warned.contains(id)) continue;

            warned.add(id);
            if (cfg.creeperWarningSound) {
                AlertSound.playPositional(cfg.creeperWarningSoundOverrideVolume, cfg.creeperWarningSoundVolumePercent,
                    cfg.creeperWarningSoundFile, SoundEvents.CREEPER_PRIMED, "Creeper Warning",
                    cfg.creeperWarningDirectionalSound, entity.getX(), entity.getY(), entity.getZ());
            }
            if (cfg.creeperWarningAlert) {
                mc.player.sendSystemMessage(Component.literal(
                    "[SSBU] ⚠ Creeper nearby!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            }
        }

        // Stop tracking anything that's no longer matching (left range, un-ignited, stopped
        // facing, died/despawned) so it — or a new creeper later — can warn again.
        warned.retainAll(stillMatching);
        facingStreak.keySet().retainAll(stillTracked);
        nearby = found;
    }

    /** Same best-effort "actively engaging" proxy AngryMobWarning uses — Creepers have no synced
     *  AI-target flag, so a sustained facing-toward-the-player angle stands in for it. */
    private static boolean isFacingPlayer(Entity entity, Player player, double thresholdDeg) {
        double dx = player.getX() - entity.getX();
        double dz = player.getZ() - entity.getZ();
        double angleToPlayer = Math.toDegrees(Math.atan2(-dx, dz));
        double relative = Mth.wrapDegrees(angleToPlayer - entity.getYRot());
        return Math.abs(relative) <= thresholdDeg;
    }

    private static void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.creeperWarningEnabled || !cfg.creeperWarningArrowEnabled) return;
        List<Entity> snapshot = nearby;
        if (snapshot.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;

        int radius = cfg.creeperWarningArrowRadius;
        for (Entity entity : snapshot) {
            DirectionArrow.draw(ctx, mc, entity, radius, 0xFF33FF33, cfg.creeperWarningArrowPitchAware, 1.0f); // green
        }
    }
}
