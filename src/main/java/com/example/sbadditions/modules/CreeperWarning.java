package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Warns (sound + optional chat message) whenever a Creeper is within range and hasn't already been
 * warned about — mining areas with Creeper spawns (e.g. the gunpowder-heavy mines) mean one can
 * silently appear right next to you while you're focused on a block, with no vanilla warning
 * besides the hiss just before it detonates. Reskinned SkyBlock creepers still use the real vanilla
 * {@code CreeperEntity} type under the hood, so this catches them regardless of custom name/skin.
 * <p>
 * Two optional extra filters, both off by default (plain proximity, the original behavior):
 * Require Ignited only counts a creeper once its fuse has actually started (a real, client-synced
 * flag — not a heuristic). Require Facing approximates "is it actually engaging me" for the
 * non-ignited case, the same way {@link AngryMobWarning} does — Creepers don't expose a synced
 * AI-target flag, so a sustained facing-toward-the-player angle is the best available proxy.
 */
public class CreeperWarning {

    private static final Set<UUID> warned = new HashSet<>();
    private static final Map<UUID, Integer> facingStreak = new HashMap<>();
    private static volatile List<Entity> nearby = List.of();
    private static KeyBinding toggleKey;

    @SuppressWarnings("deprecation")
    public static void init() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.sb-additions.creeper-warning",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_4,
            new KeyBinding.Category(Identifier.of("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(CreeperWarning::onTick);
        HudRenderCallback.EVENT.register(CreeperWarning::onHudRender);
    }

    private static void onTick(MinecraftClient mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.wasPressed()) {
            cfg.creeperWarningEnabled = !cfg.creeperWarningEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendMessage(Text.literal(
                    "[Creeper Warning] " + (cfg.creeperWarningEnabled ? "ON" : "OFF")), true);
        }
        if (!cfg.creeperWarningEnabled) { warned.clear(); facingStreak.clear(); nearby = List.of(); return; }
        if (mc.player == null || mc.world == null) { warned.clear(); facingStreak.clear(); nearby = List.of(); return; }

        double rangeSq = cfg.creeperWarningRange * cfg.creeperWarningRange;
        List<Entity> found = new ArrayList<>();
        Set<UUID> stillMatching = new HashSet<>();
        Set<UUID> stillTracked = new HashSet<>();

        for (Entity entity : mc.world.getEntities()) {
            if (!(entity instanceof CreeperEntity creeper)) continue;
            if (entity.squaredDistanceTo(mc.player) > rangeSq) continue;
            // SkyBlock creepers are frequently invisible-base entities with the real visual handled
            // separately — warning about something not visibly there reads as a false positive, so
            // only actually-visible creepers warn.
            if (creeper.isInvisible()) continue;

            UUID id = entity.getUuid();

            // isIgnited() alone only reflects an EXTERNALLY lit creeper (flint and steel/campfire)
            // — a creeper's natural proximity-triggered fuse (the hissing/pulsing countdown most
            // players actually mean by "igniting") is a completely different, unflagged mechanism,
            // only otherwise readable via its lerped visual fuse progress. Checking both catches
            // either trigger.
            boolean actuallyIgnited = creeper.isIgnited() || creeper.getLerpedFuseTime(1.0f) > 0f;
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
                    cfg.creeperWarningSoundFile, SoundEvents.ENTITY_CREEPER_PRIMED, "Creeper Warning",
                    cfg.creeperWarningDirectionalSound, entity.getX(), entity.getY(), entity.getZ());
            }
            if (cfg.creeperWarningAlert) {
                mc.player.sendMessage(Text.literal(
                    "[SSBU] ⚠ Creeper nearby!").formatted(Formatting.RED, Formatting.BOLD), false);
            }
        }

        warned.retainAll(stillMatching);
        facingStreak.keySet().retainAll(stillTracked);
        nearby = found;
    }

    private static boolean isFacingPlayer(Entity entity, PlayerEntity player, double thresholdDeg) {
        double dx = player.getX() - entity.getX();
        double dz = player.getZ() - entity.getZ();
        double angleToPlayer = Math.toDegrees(Math.atan2(-dx, dz));
        double relative = MathHelper.wrapDegrees(angleToPlayer - entity.getYaw());
        return Math.abs(relative) <= thresholdDeg;
    }

    private static void onHudRender(DrawContext ctx, RenderTickCounter tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.creeperWarningEnabled || !cfg.creeperWarningArrowEnabled) return;
        List<Entity> snapshot = nearby;
        if (snapshot.isEmpty()) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) return;

        int radius = cfg.creeperWarningArrowRadius;
        for (Entity entity : snapshot) {
            DirectionArrow.draw(ctx, mc, entity, radius, 0xFF33FF33, cfg.creeperWarningArrowPitchAware); // green
        }
    }
}
