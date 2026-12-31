package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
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

    // TEMPORARY diagnostic counter for tracking down the "swirling/tiling overlay" corruption
    // report — capped so it can't flood the log across a whole session, remove once root-caused.
    private static final java.util.concurrent.atomic.AtomicInteger DIAG_GLOW_COUNT = new java.util.concurrent.atomic.AtomicInteger(0);

    public HighlightMeshModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    // A bundled solid-white 16x16 texture, stitched into the block atlas automatically (vanilla's
    // own atlases/blocks.json has a "directory" source for textures/block/ that scans EVERY
    // namespace, ours included — no registration code needed). Two uses: Flat Color's fill remaps
    // onto this before tinting (see its own comment in emitQuads for why that's necessary rather
    // than just tinting the block's own texture), and every border quad bakes onto it too (see
    // emitBorderSquare) since 26.1 needs a real assigned sprite for its own per-quad chunk-layer
    // auto-detection to work at all. Resolved lazily (not from a static initializer) since the atlas
    // isn't stitched yet at class-load time; cached after first use since the atlas is only ever
    // rebuilt on a resource reload, which happens far less often than chunk meshing.
    private static Material.Baked flatWhiteMaterial;

    private static Material.Baked flatWhiteMaterial() {
        Material.Baked mat = flatWhiteMaterial;
        if (mat == null) {
            TextureAtlas atlas = (TextureAtlas) Minecraft.getInstance()
                .getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
            TextureAtlasSprite sprite = atlas.getSprite(Identifier.fromNamespaceAndPath("sb-additions", "block/flat_white"));
            mat = new Material.Baked(sprite, false);
            flatWhiteMaterial = mat;
        }
        return mat;
    }

    /** The atlas gets fully re-stitched (new backing texture, new UV bounds for every sprite,
     *  including this one) on every resource reload — called from BlockHighlight's own
     *  ModelLoadingPlugin registration callback, which already re-fires on the exact same reloads,
     *  so a stale cached Material here can't outlive the atlas it was resolved from. */
    static void invalidateFlatWhiteSprite() {
        flatWhiteMaterial = null;
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter blockView, BlockPos pos, BlockState state,
                           RandomSource random, Predicate<Direction> cullTest) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

        if (cfg.blockHighlightGlobalMode) {
            BlockHighlight.MatchResult globalMatch = BlockHighlight.globalMatchFor(state.getBlock());
            if (globalMatch == null) {
                wrapped.emitQuads(emitter, blockView, pos, state, random, cullTest);
                return;
            }
            emitGlobalTint(emitter, blockView, pos, state, random, cullTest, cfg, globalMatch);
            return;
        }

        // Mesh Mode is always on in this 26.1 build (see BlockHighlight.syncMeshIfChanged) — no
        // blockHighlightMeshMode gate needed here.
        BlockHighlight.Target target = BlockHighlight.meshTargetFor(pos);
        if (target == null) {
            wrapped.emitQuads(emitter, blockView, pos, state, random, cullTest);
            return;
        }

        int argb = target.color();
        // A pattern's own "flat"/"noflat" override (see buildPatterns) takes precedence over the
        // global Flat Color toggle for just that pattern's blocks — null means "use the toggle."
        boolean flatColor = target.flatColor() != null ? target.flatColor() : cfg.blockHighlightFlatColor;
        // Same idea for Emissive Level — a pattern's own "glowN" override wins over the global slider.
        int emissiveLevel = target.emissiveLevel() != null ? target.emissiveLevel() : cfg.blockHighlightEmissiveLevel;
        int packedLight = emissiveLevel > 0 ? packLight(emissiveLevel) : 0;
        // Alpha, repurposed here as tint blend strength — 0 = pure original texture, 1 = fully flat
        // color. Flat Color forces full strength regardless of the configured Alpha (see its own
        // config comment for why): it's specifically "replace the texture," not "blend toward it."
        float strength = flatColor ? 1f : ((argb >>> 24) & 0xFF) / 255f;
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
            // Gated on the ACTUAL blend strength reaching 1, not on the flatColor flag itself — a
            // pattern's own color token can carry its own alpha (RRGGBBAA), and a fully-opaque one
            // (alpha FF) drives strength to 1 through the normal per-pixel-alpha path below even with
            // Flat Color off entirely, hitting the exact same bug this remap exists to fix. Checking
            // flatColor alone missed that case — the remap needs to run whenever strength really is
            // 1, regardless of which of the two ways it got there.
            if (strength >= 1f) {
                // The GPU still multiplies whatever vertex color we set below against the block's
                // OWN sampled texture pixel — that's how Minecraft's block shader always works, tint
                // included. At strength 1 that means the result was actually
                // (block's real texture pixel) * (target color), not the target color outright: a
                // black target multiplied every pixel to black (texture pattern gone, but so was any
                // hint it was ever "flat" rather than just erased) and a white target multiplied by
                // 1 and passed the ORIGINAL texture straight through completely unchanged — exactly
                // the "black hides the texture, white does nothing" symptom this was reported as.
                // Remapping onto a bundled solid-white sprite first neutralizes that multiply
                // (anything * white = itself), so the vertex color set below is finally the ONLY
                // input to the result, for any target color, not just black/white.
                for (int i = 0; i < 4; i++) quad.uv(i, 8f, 8f); // dead-center, same texel every vertex
                quad.materialBake(flatWhiteMaterial(), 0);
                // Combined with the flat remap above, the manually-packed quad.lightmap() write
                // corrupted rendering (swirling "end portal" look) two separate times (both plain
                // and reordered-after-materialBake) — but the FIRST Emissive implementation ever
                // shipped this session used exactly this quad.emissive(true) call alongside this
                // same materialBake remap, and never once corrupted. So the remap itself isn't the
                // problem; the manual lightmap() write is. Falls back to full-bright-only (not
                // graduated) specifically for this combination — losing per-level nuance only when
                // Flat Color is also active, in exchange for it actually working instead of
                // corrupting.
                if (packedLight != 0) quad.emissive(true);
            } else if (packedLight != 0 && strength > 0f) {
                // Manual lightmap floor (see packLight's own comment) — graduated 0-15 control,
                // confirmed safe here since materialBake isn't also touching this quad.
                for (int i = 0; i < 4; i++) quad.lightmap(i, packedLight);
            }
            if (packedLight != 0 && DIAG_GLOW_COUNT.get() < 40) {
                DIAG_GLOW_COUNT.incrementAndGet();
                System.out.println("[SSBU-DIAG-GLOW] emitQuads pos=" + pos + " face=" + face
                    + " strength=" + strength + " packedLight=" + Integer.toHexString(packedLight)
                    + " path=" + (strength >= 1f ? "flat+emissive" : "lightmap")
                    + " tint(r,g,b)=" + tr + "," + tg + "," + tb
                    + " colorsBeforeTint=" + Integer.toHexString(quad.color(0)) + "," + Integer.toHexString(quad.color(1))
                    + "," + Integer.toHexString(quad.color(2)) + "," + Integer.toHexString(quad.color(3)));
            }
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

        // Border geometry below is hardcoded to a full unit-cube face — correct for the common case,
        // but for a slab/stair/fence/anything whose real shape isn't a full cube, that draws a
        // border framing the WHOLE block space regardless of the model's actual (smaller/irregular)
        // footprint, floating detached from the block's real geometry. The tint above already
        // follows the model's real shape correctly (it recolors whatever quads the model itself
        // emits), so skipping just the border here for non-full-cube blocks is enough to fix the
        // visibly-wrong case without needing real per-shape border geometry.
        // A pattern's own "Outlined" set-mode color is itself a per-pattern request for a border,
        // independent of the global Border toggle — see emitBorder's outlineColor param.
        boolean hasOutline = target.outlineColor() != null || (target.outlineCycle() != null && !target.outlineCycle().isEmpty());
        // A pattern's own "nooutline" wins outright — opts a specific pattern back out even while the
        // global Border toggle is on for everyone else (see BlockHighlight's own comment on this).
        if (target.noOutline() || (!cfg.blockHighlightBorderEnabled && !hasOutline) || !isFullCubeShape(state, blockView, pos)) return;
        emitBorder(emitter, pos, dir -> isExposed(target, dir), target.outlineColor(), target.outlineCycle(), cfg);
    }

    /** Shared border-geometry emission for both the per-position scan path (real exposure data,
     *  per-pattern outline color from a {@code Target}) and Global Mode (live neighbour-opacity
     *  exposure check, per-pattern outline color from a {@code MatchResult}) — everything past
     *  "does this face need a border and in what color" is identical between the two. */
    private void emitBorder(QuadEmitter emitter, BlockPos pos, Predicate<Direction> exposed,
                             Integer outlineColor, java.util.List<Integer> outlineCycle, SBAdditionsConfig cfg) {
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
        } else if (outlineCycle != null && !outlineCycle.isEmpty()) {
            // A pattern's own "outlineAnimated" list — same static (position-only) pick as the global
            // Border Color Cycle branch above, same reason: baked once per chunk rebuild, so this
            // can't actually animate here the way the non-mesh overlay's own version of this does.
            int idx = (int) (((pos.hashCode() & 0xFFFF) / 65536f) * outlineCycle.size());
            borderPacked = outlineCycle.get(Math.min(idx, outlineCycle.size() - 1));
        } else if (outlineColor != null) {
            // "Outlined" set mode — a pattern's own second color overrides the global Border Color
            // (and its own alpha, if given) just for blocks matching that pattern.
            borderPacked = outlineColor;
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
        // the non-mesh overlay does for its own border. Each one is explicitly baked onto the same
        // bundled solid-white sprite Flat Color's fill uses (see flatWhiteMaterial's own comment) —
        // 26.1 auto-derives a quad's actual chunk render layer from its ASSIGNED SPRITE's own
        // properties, not just from the chunkLayer(...) call below on its own; a border quad that
        // never gets a sprite/material assigned at all has nothing for that auto-detection to read,
        // which was silently defeating the explicit TRANSLUCENT request (confirmed live: exposure,
        // color, and emission were all already correct — this was the one remaining missing piece).
        for (Direction dir : Direction.values()) {
            if (!exposed.test(dir)) continue;
            if (!stripes) {
                emitBorderSquare(emitter, dir, 0f, 0f, 1f, w, borderPacked);
                emitBorderSquare(emitter, dir, 0f, 1f - w, 1f, 1f, borderPacked);
                emitBorderSquare(emitter, dir, 0f, w, w, 1f - w, borderPacked);
                emitBorderSquare(emitter, dir, 1f - w, w, 1f, 1f - w, borderPacked);
                continue;
            }
            emitStripedStrip(emitter, dir, 0f, 0f, 1f, w, true, segLen, borderPacked, border2Packed);
            emitStripedStrip(emitter, dir, 0f, 1f - w, 1f, 1f, true, segLen, borderPacked, border2Packed);
            emitStripedStrip(emitter, dir, 0f, w, w, 1f - w, false, segLen, borderPacked, border2Packed);
            emitStripedStrip(emitter, dir, 1f - w, w, 1f, 1f - w, false, segLen, borderPacked, border2Packed);
        }
    }

    /** One border quad, baked onto the bundled flat-white sprite so it actually has a real
     *  material/sprite for 26.1's per-quad auto layer detection to read — see emitBorder's own
     *  comment on this same call for why plain chunkLayer(TRANSLUCENT) alone wasn't enough.
     *  square() never sets UV on its own (defaults to the sprite's raw corner, 0,0) — sampling
     *  exactly at a sprite's edge risks texture filtering bleeding in whatever atlas content sits
     *  next to it, which is exactly what showed up as the border's color visibly mixing with the
     *  fill's — dead-centering the UV first (same trick the fill remap already uses) keeps every
     *  sample well inside our own solid-white sprite, away from its edges. */
    private static void emitBorderSquare(QuadEmitter emitter, Direction dir, float left, float bottom,
                                          float right, float top, int colorPacked) {
        QuadEmitter q = emitter.square(dir, left, bottom, right, top, -EDGE_EPS);
        for (int i = 0; i < 4; i++) q.uv(i, 8f, 8f);
        q.materialBake(flatWhiteMaterial(), 0);
        q.color(colorPacked, colorPacked, colorPacked, colorPacked).chunkLayer(ChunkSectionLayer.TRANSLUCENT).emit();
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
            emitBorderSquare(emitter, dir, sl0, sb0, sl1, sb1, c);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Packs a 0-15 block-light level into a vanilla lightmap coordinate, block-light and sky-light
     *  both set to the same level so the result reads as a constant minimum brightness regardless of
     *  time of day or being underground (rather than only the block-light half, which the real sky
     *  term could still drag down at night/underground when the actual sky light there is low — sky
     *  light is a SEPARATE additive term in the packed coordinate, not implied by block light). Bit
     *  layout confirmed via javap -c disassembly of vanilla's own (Yarn-mapped)
     *  LightmapTextureManager.pack(int, int): {@code (blockLight << 4) | (skyLight << 20)} — this
     *  exact shift arithmetic is what vanilla's own block luminance property (glowstone, sea
     *  lanterns, ...) relies on, and has been unchanged since lightmaps were introduced, so it's
     *  inlined directly here rather than depending on a renamed vanilla utility method that would
     *  need re-verifying per Minecraft version/mapping. */
    private static int packLight(int level) {
        return (level << 4) | (level << 20);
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

    /** True only for a block whose outline shape is exactly the full 0,0,0-1,1,1 cube — used to
     *  gate border drawing, since the border geometry below assumes a full-cube face. A slab, stair,
     *  fence, etc. all have a real shape smaller/different than that, and would otherwise get a
     *  border framing the whole block space regardless of their actual (much smaller) footprint. */
    private static boolean isFullCubeShape(BlockState state, BlockAndTintGetter blockView, BlockPos pos) {
        var shape = state.getShape(blockView, pos);
        if (shape.isEmpty()) return false;
        var boxes = shape.toAabbs();
        if (boxes.size() != 1) return false;
        var box = boxes.get(0);
        return box.minX <= 0.0001 && box.minY <= 0.0001 && box.minZ <= 0.0001
            && box.maxX >= 0.9999 && box.maxY >= 0.9999 && box.maxZ >= 0.9999;
    }

    /** Global Mode's tint path — same vertex-multiply technique as the per-position path above, but
     *  with no precomputed exposure data (there's no scanned Target for a position-agnostic type
     *  match) so every quad the wrapped model emits gets tinted, relying on the model's own
     *  interior-face culling (standard for any block against a solid neighbour) to have already left
     *  out whatever wasn't going to be visible anyway. The border (if enabled) reuses the same
     *  opaque-neighbour exposure check the scan path's own isExposedThrough uses, just computed live
     *  per position here instead of once by the scan thread — Global Mode has no scan to precompute
     *  it, but the check itself is cheap (6 getBlockState calls) and only runs for full-cube shapes. */
    private void emitGlobalTint(QuadEmitter emitter, BlockAndTintGetter blockView, BlockPos pos, BlockState state,
                                 RandomSource random, Predicate<Direction> cullTest,
                                 SBAdditionsConfig cfg, BlockHighlight.MatchResult match) {
        int argb = match.color();
        boolean flatColor = match.flatColor() != null ? match.flatColor() : cfg.blockHighlightFlatColor;
        int emissiveLevel = match.emissiveLevel() != null ? match.emissiveLevel() : cfg.blockHighlightEmissiveLevel;
        int packedLight = emissiveLevel > 0 ? packLight(emissiveLevel) : 0;
        float strength = flatColor ? 1f : ((argb >>> 24) & 0xFF) / 255f;
        float tr, tg, tb;
        if (cfg.blockHighlightRgbMode) {
            float hue = ((pos.hashCode() & 0xFFFF) / 65536f);
            int rgb = java.awt.Color.HSBtoRGB(hue, 1f, 1f);
            tr = ((rgb >> 16) & 0xFF) / 255f; tg = ((rgb >> 8) & 0xFF) / 255f; tb = (rgb & 0xFF) / 255f;
        } else {
            tr = ((argb >> 16) & 0xFF) / 255f; tg = ((argb >> 8) & 0xFF) / 255f; tb = (argb & 0xFF) / 255f;
        }

        emitter.pushTransform(quad -> {
            // Gated on actual strength, not the flatColor flag — see the per-position path's own
            // comment on this same check for why (a pattern's own fully-opaque color token alone can
            // drive strength to 1 even with Flat Color off).
            if (strength >= 1f) {
                // See the per-position path's own comment on this same remap for why it's needed —
                // without it this would still be (block's real texture) * (target color), not the
                // target color outright.
                for (int i = 0; i < 4; i++) quad.uv(i, 8f, 8f);
                quad.materialBake(flatWhiteMaterial(), 0);
                // See the per-position path's own comment on this same fallback — full-bright-only
                // (not graduated) specifically for this combination, since it's the mechanism the
                // FIRST Emissive implementation used alongside this same remap without corrupting.
                if (packedLight != 0) quad.emissive(true);
            } else if (packedLight != 0 && strength > 0f) {
                for (int i = 0; i < 4; i++) quad.lightmap(i, packedLight);
            }
            if (packedLight != 0 && DIAG_GLOW_COUNT.get() < 40) {
                DIAG_GLOW_COUNT.incrementAndGet();
                System.out.println("[SSBU-DIAG-GLOW] emitGlobalTint pos=" + pos + " face=" + quad.nominalFace()
                    + " strength=" + strength + " packedLight=" + Integer.toHexString(packedLight)
                    + " path=" + (strength >= 1f ? "flat+emissive" : "lightmap")
                    + " tint(r,g,b)=" + tr + "," + tg + "," + tb
                    + " colorsBeforeTint=" + Integer.toHexString(quad.color(0)) + "," + Integer.toHexString(quad.color(1))
                    + "," + Integer.toHexString(quad.color(2)) + "," + Integer.toHexString(quad.color(3)));
            }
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

        // Border geometry (see emitBorder) assumes a full-cube face, same reason as the per-position
        // path above — skip it for slabs/stairs/etc. Same "outline color implies border" rule too.
        boolean hasOutline = match.outlineColor() != null || (match.outlineCycle() != null && !match.outlineCycle().isEmpty());
        if (match.noOutline() || (!cfg.blockHighlightBorderEnabled && !hasOutline) || !isFullCubeShape(state, blockView, pos)) return;
        emitBorder(emitter, pos,
            dir -> net.minecraft.world.level.block.Block.shouldRenderFace(state, blockView.getBlockState(pos.relative(dir)), dir),
            match.outlineColor(), match.outlineCycle(), cfg);
    }
}
