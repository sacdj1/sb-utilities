package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;

import java.util.function.Predicate;

/**
 * Wraps EVERY block's baked model (registered once, globally, from BlockHighlight.init() via a
 * ModelLoadingPlugin using ModelModifier.AfterBakeBlock) so a currently-highlighted position gets
 * its actual quads baked directly into the chunk mesh with a color tint applied, instead of a flat
 * translucent quad drawn on top of them. Tinting the block's OWN existing vertex colors (via
 * QuadTransform, one multiply-toward-target-color per vertex) rather than adding a whole separate
 * quad is what makes this read as the highlight color blended INTO the block's actual rendered
 * appearance — including its existing per-vertex AO/directional shading — rather than a flat layer
 * sitting on top of it and hiding that detail. Everything happens once per chunk section rebuild
 * (baked), not per frame — this is what makes Mesh Mode feel real-time on a large scan radius: the
 * result goes through Sodium's own mesh build and occlusion/frustum culling exactly like any other
 * block face (Sodium 0.6.0+ has native Fabric Rendering API support built in, no Indium needed), so
 * there's no separate CPU-side draw cost once a section's mesh is built. The other half of this is
 * BlockHighlight#scheduleMeshRebuild: since nothing here re-fires on its own, a rebuild has to be
 * explicitly requested whenever the highlighted set actually changes for a section, or a stale mesh
 * would just keep showing whatever it last baked.
 * <p>
 * For an un-highlighted block (the overwhelming majority, always) this costs exactly one map lookup
 * beyond delegating straight through to the wrapped model — Mesh Mode being off costs the same one
 * lookup (a volatile field read), so this wrapper is safe to register unconditionally rather than
 * only while the feature is actually in use.
 */
public final class HighlightMeshModel extends WrapperBlockStateModel {

    // Pushed outward past the real face by this much (same trick EspRenderer.EDGE_EPS uses for the
    // non-mesh overlay) so a border strip quad doesn't sit at the exact same depth as the block's own
    // face underneath it. Only matters for the border below — the tinted fill isn't a separate quad
    // at all, so it has no z-fighting risk to guard against in the first place.
    private static final float EDGE_EPS = 0.0015f;

    public HighlightMeshModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter blockView, BlockPos pos, BlockState state,
                           RandomSource random, Predicate<Direction> cullTest) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        BlockHighlight.Target target = cfg.blockHighlightMeshMode ? BlockHighlight.meshTargetFor(pos) : null;
        if (target == null) {
            wrapped.emitQuads(emitter, blockView, pos, state, random, cullTest);
            return;
        }

        int argb = target.color();
        float strength = ((argb >>> 24) & 0xFF) / 255f; // Alpha, repurposed here as tint blend strength
        float tr, tg, tb;
        if (cfg.blockHighlightRgbMode) {
            // Static (position-only, no time term) hue — baked once per chunk rebuild same as
            // everything else here, so each highlighted block gets its own fixed point on the
            // rainbow instead of an animated sweep. See the class doc for why Mesh Mode can't animate.
            float hue = ((pos.hashCode() & 0xFFFF) / 65536f);
            int rgb = java.awt.Color.HSBtoRGB(hue, 1f, 1f);
            tr = ((rgb >> 16) & 0xFF) / 255f; tg = ((rgb >> 8) & 0xFF) / 255f; tb = (rgb & 0xFF) / 255f;
        } else {
            tr = ((argb >> 16) & 0xFF) / 255f; tg = ((argb >> 8) & 0xFF) / 255f; tb = (argb & 0xFF) / 255f;
        }

        // Multiplies every vertex of every quad the wrapped model emits — but only actually blends
        // toward the tint on faces our own scan already marked exposed; every other quad (an
        // unexposed face, or a non-axis-aligned quad with no nominal face at all) passes through
        // completely untouched. Lerping each channel toward the tint by `strength` preserves that
        // vertex's own existing color (AO shading, biome tint, block light, ...) instead of replacing
        // it outright — that's the actual difference between "combined with the texture" and
        // "overwriting" it.
        emitter.pushTransform(quad -> {
            Direction face = quad.nominalFace();
            if (face == null || !isExposed(target, face)) return true;
            for (int i = 0; i < 4; i++) {
                int c = quad.color(i);
                int a = (c >>> 24) & 0xFF;
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                int nr = Math.round(r * (1f - strength) + (tr * 255f) * strength);
                int ng = Math.round(g * (1f - strength) + (tg * 255f) * strength);
                int nb = Math.round(b * (1f - strength) + (tb * 255f) * strength);
                quad.color(i, (a << 24) | (nr << 16) | (ng << 8) | nb);
            }
            return true;
        });
        wrapped.emitQuads(emitter, blockView, pos, state, random, cullTest);
        emitter.popTransform();

        if (!cfg.blockHighlightBorderEnabled) return;
        int borderPacked;
        if (cfg.blockHighlightBorderRgbMode) {
            // RGB Mode is a blanket "everything rainbow" effect — takes precedence over everything
            // else below, same as the non-mesh overlay.
            float hue = ((pos.hashCode() & 0xFFFF) / 65536f + 0.5f) % 1f; // offset from the fill's own hue
            int rgb = java.awt.Color.HSBtoRGB(hue, 1f, 1f);
            borderPacked = (cfg.blockHighlightBorderAlpha << 24) | (rgb & 0xFFFFFF);
        } else if (cfg.blockHighlightBorderColorCycleEnabled && !cfg.blockHighlightBorderColorCycleColors.isEmpty()) {
            // Static (position-only) pick from the cycle list — no time term, same reasoning as RGB
            // Mode's static hue: this is baked once per chunk rebuild, so an animated cycle isn't
            // possible here without rebuilding continuously just for the cosmetic shift.
            java.util.List<String> colors = cfg.blockHighlightBorderColorCycleColors;
            int idx = (int) (((pos.hashCode() & 0xFFFF) / 65536f) * colors.size());
            Integer picked = com.example.sbadditions.EspColor.parseColorTokenARGB(
                colors.get(Math.min(idx, colors.size() - 1)), cfg.blockHighlightBorderAlpha);
            borderPacked = picked != null ? picked
                : (cfg.blockHighlightBorderAlpha << 24) | (cfg.blockHighlightBorderColorR << 16)
                    | (cfg.blockHighlightBorderColorG << 8) | cfg.blockHighlightBorderColorB;
        } else if (target.outlineColor() != null) {
            // "Outlined" set mode — a pattern's own second color overrides the global Border Color
            // (and its own alpha, if given) just for blocks matching that pattern.
            borderPacked = target.outlineColor();
        } else {
            borderPacked = (cfg.blockHighlightBorderAlpha << 24) | (cfg.blockHighlightBorderColorR << 16)
                | (cfg.blockHighlightBorderColorG << 8) | cfg.blockHighlightBorderColorB;
        }
        float w = (float) Math.max(0.0, Math.min(0.49, cfg.blockHighlightBorderWidth));
        // RGB Mode or Border Color Cycle take precedence over Striped when either is also on — see
        // the non-mesh overlay's own comment on this same tradeoff.
        boolean stripes = cfg.blockHighlightBorderStriped && !cfg.blockHighlightBorderRgbMode
            && !(cfg.blockHighlightBorderColorCycleEnabled && !cfg.blockHighlightBorderColorCycleColors.isEmpty());
        int border2Packed = (cfg.blockHighlightBorderColor2Alpha << 24) | (cfg.blockHighlightBorderColor2R << 16)
            | (cfg.blockHighlightBorderColor2G << 8) | cfg.blockHighlightBorderColor2B;
        // Face-local units are already 0-1 == 1 block, so a world-space segment length is used as-is.
        // Always static here (phase 0) — see the class doc and blockHighlightBorderStripeAnimated's
        // own comment for why Mesh Mode's stripes never animate.
        float segLen = (float) Math.max(0.01, cfg.blockHighlightBorderStripeSegmentLength);

        // The border is real edge geometry (a frame, not a color) — there's no way to express that
        // as a tint of existing quads, so it's still emitted as extra thin translucent quads, same as
        // the non-mesh overlay does for its own border.
        for (Direction dir : Direction.values()) {
            if (!isExposed(target, dir)) continue;
            if (!stripes) {
                emitter.square(dir, 0f, 0f, 1f, w, -EDGE_EPS)
                    .color(borderPacked, borderPacked, borderPacked, borderPacked).chunkLayer(ChunkSectionLayer.TRANSLUCENT).emit();
                emitter.square(dir, 0f, 1f - w, 1f, 1f, -EDGE_EPS)
                    .color(borderPacked, borderPacked, borderPacked, borderPacked).chunkLayer(ChunkSectionLayer.TRANSLUCENT).emit();
                emitter.square(dir, 0f, w, w, 1f - w, -EDGE_EPS)
                    .color(borderPacked, borderPacked, borderPacked, borderPacked).chunkLayer(ChunkSectionLayer.TRANSLUCENT).emit();
                emitter.square(dir, 1f - w, w, 1f, 1f - w, -EDGE_EPS)
                    .color(borderPacked, borderPacked, borderPacked, borderPacked).chunkLayer(ChunkSectionLayer.TRANSLUCENT).emit();
                continue;
            }
            emitStripedStrip(emitter, dir, 0f, 0f, 1f, w, true, segLen, borderPacked, border2Packed);
            emitStripedStrip(emitter, dir, 0f, 1f - w, 1f, 1f, true, segLen, borderPacked, border2Packed);
            emitStripedStrip(emitter, dir, 0f, w, w, 1f - w, false, segLen, borderPacked, border2Packed);
            emitStripedStrip(emitter, dir, 1f - w, w, 1f, 1f - w, false, segLen, borderPacked, border2Packed);
        }
    }

    /** One border strip subdivided into alternating-color segments (static — see the class doc for
     *  why Mesh Mode's stripes never animate). {@code left0,bottom0,left1,bottom1} is the strip's
     *  face-local rectangle; {@code lengthIsHorizontal} says which axis to subdivide along (true for
     *  the top/bottom strips, false for the left/right ones). */
    private static void emitStripedStrip(QuadEmitter emitter, Direction dir,
            float left0, float bottom0, float left1, float bottom1,
            boolean lengthIsHorizontal, float segLen, int color1, int color2) {
        float length = lengthIsHorizontal ? (left1 - left0) : (bottom1 - bottom0);
        int segments = Math.max(1, Math.round(length / segLen));
        for (int i = 0; i < segments; i++) {
            float t0 = (float) i / segments, t1 = (float) (i + 1) / segments;
            float sl0, sb0, sl1, sb1;
            if (lengthIsHorizontal) {
                sl0 = lerp(left0, left1, t0); sl1 = lerp(left0, left1, t1);
                sb0 = bottom0; sb1 = bottom1;
            } else {
                sb0 = lerp(bottom0, bottom1, t0); sb1 = lerp(bottom0, bottom1, t1);
                sl0 = left0; sl1 = left1;
            }
            int c = (i % 2 == 0) ? color1 : color2;
            emitter.square(dir, sl0, sb0, sl1, sb1, -EDGE_EPS).color(c, c, c, c).chunkLayer(ChunkSectionLayer.TRANSLUCENT).emit();
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static boolean isExposed(BlockHighlight.Target t, Direction dir) {
        return switch (dir) {
            case DOWN -> t.ny();
            case UP -> t.py();
            case NORTH -> t.nz();
            case SOUTH -> t.pz();
            case WEST -> t.nx();
            case EAST -> t.px();
        };
    }
}
