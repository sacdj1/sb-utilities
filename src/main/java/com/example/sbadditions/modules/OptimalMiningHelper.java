package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Optimal Mining Helper — the target-picking half of SSBUX's Aim Assist (same priority-weighted
 * scan, same "which visible face can actually be reached" geometry), with none of the other half:
 * no camera movement, no lock-to-mine gating, no mining-pause side effects. Every tick it just picks
 * whichever matched block within range is the best one to mine next and draws a small marker on it —
 * purely advisory, the same way Block Highlight or Mob Hitbox never act on your behalf either. This
 * is the ONLY thing this class does; there is deliberately no automated/"guideOnly" split like
 * BlockAimAssist has in SSBUX, since SSBU has no automation half for it to be an alternative to.
 */
public class OptimalMiningHelper {

    private record FaceInfo(Vec3d center, Vec3d normal, Vec3d tangentA, Vec3d tangentB) {}
    private record ParsedBlocks(List<String> patterns, Map<String, Integer> priorities) {}

    private static KeyBinding toggleKey;

    private static BlockPos target      = null;
    private static FaceInfo targetFace  = null;
    private static Vec3d    targetAimPt = null;
    private static Vec3d    lastEyeForFace = null;

    // Same reasoning as BlockAimAssist.VISUALIZER_EPSILON — the marker is depth-tested on purpose
    // (hidden behind whatever's actually in front of it) so it needs real separation from the
    // block's own face, not just a token nudge, or it z-fights at typical mining range.
    private static final float MARKER_EPS = 0.015f;

    public static void init() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.sb-additions.optimal-mining-helper",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_1,
            new KeyBinding.Category(Identifier.of("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(OptimalMiningHelper::onTick);
        WorldRenderEvents.AFTER_ENTITIES.register(OptimalMiningHelper::onRender);
    }

    private static void onTick(MinecraftClient mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.wasPressed()) {
            cfg.optimalMiningEnabled = !cfg.optimalMiningEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendMessage(Text.literal(
                    "[Optimal Mining Helper] " + (cfg.optimalMiningEnabled ? "ON" : "OFF")), true);
        }

        if (!cfg.optimalMiningEnabled) { clear(); return; }
        if (mc.player == null || mc.world == null || mc.currentScreen != null) { clear(); return; }

        Vec3d eyePos = mc.player.getEyePos();

        // Drop the current pick the moment it stops actually qualifying (mined, out of range, no
        // longer visible) rather than waiting for it to happen to get picked again below — keeps a
        // stale marker from lingering on a block that's already gone.
        if (target != null && !isStillValid(mc, target, eyePos, cfg)) clear();

        if (target == null) {
            target = findBest(mc, eyePos, cfg);
            lastEyeForFace = null;
        }
        if (target == null) return;

        boolean needFace = lastEyeForFace == null || lastEyeForFace.squaredDistanceTo(eyePos) > 0.0225; // moved >= 0.15 blocks
        if (needFace) {
            FaceInfo face = computeBestVisibleFace(mc, eyePos, target);
            if (face != null) { targetFace = face; lastEyeForFace = eyePos; }
        }
        if (targetFace == null) { clear(); return; }

        targetAimPt = findVisiblePoint(mc, eyePos, targetFace, target);
        if (targetAimPt == null) {
            FaceInfo fallback = computeBestVisibleFace(mc, eyePos, target);
            if (fallback != null) {
                targetFace = fallback;
                lastEyeForFace = eyePos;
                targetAimPt = findVisiblePoint(mc, eyePos, targetFace, target);
            }
        }
        if (targetAimPt == null) clear(); // nothing on this block is actually visible right now
    }

    private static void clear() {
        target = null;
        targetFace = null;
        targetAimPt = null;
        lastEyeForFace = null;
    }

    private static boolean isStillValid(MinecraftClient mc, BlockPos pos, Vec3d eyePos, SBAdditionsConfig cfg) {
        ParsedBlocks parsed = parseBlocks(cfg);
        if (!isTargetBlock(mc.world.getBlockState(pos).getBlock(), cfg, parsed.patterns())) return false;
        if (eyePos.distanceTo(Vec3d.ofCenter(pos)) > cfg.optimalMiningRange) return false;
        return true;
    }

    // ── Rendering ────────────────────────────────────────────────────────────

    private static void onRender(WorldRenderContext ctx) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.optimalMiningEnabled) return;
        if (targetFace == null || targetAimPt == null) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        VertexConsumerProvider.Immediate consumers = mc.getBufferBuilders().getEntityVertexConsumers();
        Vec3d cam = ctx.gameRenderer().getCamera().getCameraPos();

        MatrixStack matrices = new MatrixStack();
        MatrixStack.Entry entry = matrices.peek();
        var layer = EspRenderer.highlightLayer(); // depth-tested — stays hidden behind whatever's actually in front of it
        VertexConsumer buf = consumers.getBuffer(layer);

        double m = cfg.optimalMiningMarkerSize;
        Vec3d c = targetAimPt.add(targetFace.normal.multiply(MARKER_EPS));
        Vec3d a = targetFace.tangentA.multiply(m);
        Vec3d b = targetFace.tangentB.multiply(m);

        float[] c1 = rel(c.add(a).add(b),           cam);
        float[] c2 = rel(c.add(a).subtract(b),      cam);
        float[] c3 = rel(c.subtract(a).subtract(b), cam);
        float[] c4 = rel(c.subtract(a).add(b),      cam);

        int r = cfg.optimalMiningColorR, g = cfg.optimalMiningColorG, b_ = cfg.optimalMiningColorB, a_ = cfg.optimalMiningAlpha;
        float lw = cfg.optimalMiningLineWidth;
        EspRenderer.line(buf, entry, c1[0],c1[1],c1[2], c2[0],c2[1],c2[2], r,g,b_,a_,lw);
        EspRenderer.line(buf, entry, c2[0],c2[1],c2[2], c3[0],c3[1],c3[2], r,g,b_,a_,lw);
        EspRenderer.line(buf, entry, c3[0],c3[1],c3[2], c4[0],c4[1],c4[2], r,g,b_,a_,lw);
        EspRenderer.line(buf, entry, c4[0],c4[1],c4[2], c1[0],c1[1],c1[2], r,g,b_,a_,lw);

        consumers.draw(layer);
    }

    private static float[] rel(Vec3d v, Vec3d cam) {
        return new float[]{(float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)};
    }

    // ── Target selection (ported from BlockAimAssist's scanBlocks/priority system) ─────────────

    private static ParsedBlocks parseBlocks(SBAdditionsConfig cfg) {
        List<String> patterns = new ArrayList<>();
        Map<String, Integer> priorities = new HashMap<>();
        for (String raw : cfg.optimalMiningBlocks) {
            if (raw == null || raw.isBlank()) continue;
            String trimmed = raw.trim();
            String[] parts = trimmed.split("\\s+");
            String pat = trimmed;
            if (parts.length >= 2) {
                try {
                    int priority = Integer.parseInt(parts[parts.length - 1]);
                    pat = trimmed.substring(0, trimmed.lastIndexOf(parts[parts.length - 1])).trim();
                    if (priority > 0) priorities.put(pat, priority);
                } catch (NumberFormatException ignored) {}
            }
            patterns.add(pat);
        }
        return new ParsedBlocks(patterns, priorities);
    }

    private static boolean isTargetBlock(Block block, SBAdditionsConfig cfg, List<String> customPatterns) {
        if (block instanceof FluidBlock || block instanceof AirBlock) return false;
        if (cfg.optimalMiningTargetAll) return true;
        if (cfg.optimalMiningTargetDiamond      && (block == Blocks.DIAMOND_ORE      || block == Blocks.DEEPSLATE_DIAMOND_ORE))  return true;
        if (cfg.optimalMiningTargetEmerald      && (block == Blocks.EMERALD_ORE      || block == Blocks.DEEPSLATE_EMERALD_ORE))  return true;
        if (cfg.optimalMiningTargetGold         && (block == Blocks.GOLD_ORE         || block == Blocks.DEEPSLATE_GOLD_ORE))     return true;
        if (cfg.optimalMiningTargetIron         && (block == Blocks.IRON_ORE         || block == Blocks.DEEPSLATE_IRON_ORE))     return true;
        if (cfg.optimalMiningTargetCoal         && (block == Blocks.COAL_ORE         || block == Blocks.DEEPSLATE_COAL_ORE))     return true;
        if (cfg.optimalMiningTargetLapis        && (block == Blocks.LAPIS_ORE        || block == Blocks.DEEPSLATE_LAPIS_ORE))    return true;
        if (cfg.optimalMiningTargetRedstone     && (block == Blocks.REDSTONE_ORE     || block == Blocks.DEEPSLATE_REDSTONE_ORE)) return true;
        if (cfg.optimalMiningTargetAncientDebris&& block == Blocks.ANCIENT_DEBRIS)                                               return true;
        if (cfg.optimalMiningTargetObsidian     && (block == Blocks.OBSIDIAN         || block == Blocks.CRYING_OBSIDIAN))        return true;
        if (!customPatterns.isEmpty()) {
            String id   = net.minecraft.registry.Registries.BLOCK.getId(block).toString();
            String name = block.getName().getString().toLowerCase();
            for (String pat : customPatterns) if (SBAdditionsConfig.matchesBlock(id, name, pat)) return true;
        }
        return false;
    }

    private static int getPriority(Block block, SBAdditionsConfig cfg, Map<String, Integer> customPriorities) {
        if (cfg.optimalMiningTargetDiamond      && (block == Blocks.DIAMOND_ORE      || block == Blocks.DEEPSLATE_DIAMOND_ORE))  return cfg.optimalMiningPriorityDiamond;
        if (cfg.optimalMiningTargetEmerald      && (block == Blocks.EMERALD_ORE      || block == Blocks.DEEPSLATE_EMERALD_ORE))  return cfg.optimalMiningPriorityEmerald;
        if (cfg.optimalMiningTargetGold         && (block == Blocks.GOLD_ORE         || block == Blocks.DEEPSLATE_GOLD_ORE))     return cfg.optimalMiningPriorityGold;
        if (cfg.optimalMiningTargetIron         && (block == Blocks.IRON_ORE         || block == Blocks.DEEPSLATE_IRON_ORE))     return cfg.optimalMiningPriorityIron;
        if (cfg.optimalMiningTargetCoal         && (block == Blocks.COAL_ORE         || block == Blocks.DEEPSLATE_COAL_ORE))     return cfg.optimalMiningPriorityCoal;
        if (cfg.optimalMiningTargetLapis        && (block == Blocks.LAPIS_ORE        || block == Blocks.DEEPSLATE_LAPIS_ORE))    return cfg.optimalMiningPriorityLapis;
        if (cfg.optimalMiningTargetRedstone     && (block == Blocks.REDSTONE_ORE     || block == Blocks.DEEPSLATE_REDSTONE_ORE)) return cfg.optimalMiningPriorityRedstone;
        if (cfg.optimalMiningTargetAncientDebris&& block == Blocks.ANCIENT_DEBRIS)                                               return cfg.optimalMiningPriorityAncientDebris;
        if (cfg.optimalMiningTargetObsidian     && (block == Blocks.OBSIDIAN         || block == Blocks.CRYING_OBSIDIAN))        return cfg.optimalMiningPriorityObsidian;
        String id   = net.minecraft.registry.Registries.BLOCK.getId(block).toString();
        String name = block.getName().getString().toLowerCase();
        for (Map.Entry<String, Integer> e : customPriorities.entrySet())
            if (SBAdditionsConfig.matchesBlock(id, name, e.getKey())) return e.getValue();
        return 0;
    }

    private static BlockPos findBest(MinecraftClient mc, Vec3d eyePos, SBAdditionsConfig cfg) {
        float yaw = mc.player.getYaw(), pitch = mc.player.getPitch();
        int r = (int) Math.ceil(cfg.optimalMiningRange);
        BlockPos playerBlock = mc.player.getBlockPos();
        Vec3d lookDir = lookVector(yaw, pitch);
        double range = cfg.optimalMiningRange;
        double angleScale = range * (30.0 / Math.max(1.0, cfg.optimalMiningFov));

        ParsedBlocks parsed = parseBlocks(cfg);
        List<String> patterns = parsed.patterns();
        Map<String, Integer> priorities = parsed.priorities();

        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos pos = playerBlock.add(dx, dy, dz);
                    var state = mc.world.getBlockState(pos);
                    if (!isTargetBlock(state.getBlock(), cfg, patterns)) continue;
                    if (state.getHardness(mc.world, pos) < 0) continue;

                    Vec3d center = Vec3d.ofCenter(pos);
                    double dist = eyePos.distanceTo(center);
                    if (dist > range) continue;

                    Vec3d dir = center.subtract(eyePos).normalize();
                    double dot = lookDir.dotProduct(dir);
                    double angleDeg = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
                    if (angleDeg > cfg.optimalMiningFov) continue;

                    FaceInfo face = computeBestVisibleFace(mc, eyePos, pos);
                    if (face == null) continue;
                    Vec3d aimPoint = findVisiblePoint(mc, eyePos, face, pos);
                    if (aimPoint == null) continue;

                    var cr = mc.world.raycast(new RaycastContext(eyePos, faceAimPoint(face),
                        RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mc.player));
                    if (cr.getType() == HitResult.Type.BLOCK && !cr.getBlockPos().equals(pos)) continue;

                    double anglePenalty = (1.0 - dot) * angleScale;
                    double priorityBonus = getPriority(state.getBlock(), cfg, priorities) * (range / 10.0);
                    double score = dist + anglePenalty - priorityBonus;

                    if (score < bestScore) { bestScore = score; best = pos; }
                }
            }
        }
        return best;
    }

    private static Vec3d findVisiblePoint(MinecraftClient mc, Vec3d eye, FaceInfo face, BlockPos targetPos) {
        Vec3d n = face.normal;
        Vec3d ta = face.tangentA, tb = face.tangentB;
        Vec3d c = face.center.add(n.multiply(-0.01));
        double me = 0.35, mc_ = 0.28;
        Vec3d[] candidates = {
            c,
            c.add(ta.multiply(me)), c.subtract(ta.multiply(me)),
            c.add(tb.multiply(me)), c.subtract(tb.multiply(me)),
            c.add(ta.multiply(mc_)).add(tb.multiply(mc_)), c.add(ta.multiply(mc_)).subtract(tb.multiply(mc_)),
            c.subtract(ta.multiply(mc_)).add(tb.multiply(mc_)), c.subtract(ta.multiply(mc_)).subtract(tb.multiply(mc_)),
        };
        net.minecraft.util.math.Direction expectedSide = normalToDirection(n);
        for (Vec3d pt : candidates) {
            var hit = mc.world.raycast(new RaycastContext(eye, pt,
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mc.player));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            if (!hit.getBlockPos().equals(targetPos)) continue;
            if (expectedSide != null && ((net.minecraft.util.hit.BlockHitResult) hit).getSide() != expectedSide) continue;
            return pt;
        }
        return null;
    }

    private static Vec3d faceAimPoint(FaceInfo face) {
        return face.center.add(face.normal.multiply(-0.01));
    }

    private static net.minecraft.util.math.Direction normalToDirection(Vec3d n) {
        if (n.x > 0.5)  return net.minecraft.util.math.Direction.EAST;
        if (n.x < -0.5) return net.minecraft.util.math.Direction.WEST;
        if (n.y > 0.5)  return net.minecraft.util.math.Direction.UP;
        if (n.y < -0.5) return net.minecraft.util.math.Direction.DOWN;
        if (n.z > 0.5)  return net.minecraft.util.math.Direction.SOUTH;
        if (n.z < -0.5) return net.minecraft.util.math.Direction.NORTH;
        return null;
    }

    private static FaceInfo computeBestVisibleFace(MinecraftClient mc, Vec3d eye, BlockPos pos) {
        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
        double bx0 = pos.getX(), bx1 = bx0 + 1;
        double by0 = pos.getY(), by1 = by0 + 1;
        double bz0 = pos.getZ(), bz1 = bz0 + 1;
        Vec3d eyeDir = eye.subtract(cx, cy, cz).normalize();

        FaceInfo bestVisible = null;
        double bestVisDot = -2;
        FaceInfo bestFallback = null;
        double bestFbDot = -2;

        for (int axis = 0; axis < 3; axis++) {
            for (int side : new int[]{-1, 1}) {
                double dot = (axis == 0 ? side * eyeDir.x : axis == 1 ? side * eyeDir.y : side * eyeDir.z);
                if (dot <= 0) continue;

                int ax = axis == 0 ? side : 0, ay = axis == 1 ? side : 0, az = axis == 2 ? side : 0;
                if (mc.world.getBlockState(pos.add(ax, ay, az)).isSolidBlock(mc.world, pos.add(ax, ay, az))) continue;

                FaceInfo face = makeFaceInfo(axis, side, cx, cy, cz, bx0, bx1, by0, by1, bz0, bz1);
                if (dot > bestFbDot) { bestFbDot = dot; bestFallback = face; }
                if (findVisiblePoint(mc, eye, face, pos) != null && dot > bestVisDot) { bestVisDot = dot; bestVisible = face; }
            }
        }
        return bestVisible != null ? bestVisible : bestFallback;
    }

    private static FaceInfo makeFaceInfo(int axis, int side,
            double cx, double cy, double cz, double bx0, double bx1, double by0, double by1, double bz0, double bz1) {
        return switch (axis) {
            case 0 -> new FaceInfo(new Vec3d(side > 0 ? bx1 : bx0, cy, cz), new Vec3d(side, 0, 0), new Vec3d(0, 1, 0), new Vec3d(0, 0, 1));
            case 2 -> new FaceInfo(new Vec3d(cx, cy, side > 0 ? bz1 : bz0), new Vec3d(0, 0, side), new Vec3d(1, 0, 0), new Vec3d(0, 1, 0));
            default -> new FaceInfo(new Vec3d(cx, side > 0 ? by1 : by0, cz), new Vec3d(0, side, 0), new Vec3d(1, 0, 0), new Vec3d(0, 0, 1));
        };
    }

    private static Vec3d lookVector(float yaw, float pitch) {
        float yr = (float) Math.toRadians(yaw);
        float pr = (float) Math.toRadians(pitch);
        float cosP = MathHelper.cos(-pr);
        return new Vec3d(-MathHelper.sin(yr) * cosP, -MathHelper.sin(pr), MathHelper.cos(yr) * cosP);
    }
}
