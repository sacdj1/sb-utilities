package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import com.example.sbadditions.mixin.RenderTypeInvoker;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.Identifier;

/** Shared ESP box/line rendering for sb-utilities — camera-facing quad geometry instead of
 *  GL_LINES + the per-vertex "line width" attribute, since some rendering-batching mods
 *  silently drop that attribute and collapse every configured width down to hairline. */
final class EspRenderer {
    private EspRenderer() {}

    /** Outward inflation applied to drawn box corners so they never sit exactly on the real block/
     *  entity surface's depth — avoids z-fighting flicker when the geometry is depth-tested (see
     *  Block Highlight and Mob Hitbox, both of which draw through highlightLayer()). Small enough
     *  (1.5mm) to be visually imperceptible. */
    static final float EDGE_EPS = 0.0015f;

    // POSITION_COLOR_SNIPPET doesn't exist as a public snippet in 26.2 — RenderPipelines.DEBUG_QUADS
    // is the closest public equivalent (plain position+color quads, same as vanilla's own debug
    // box/quad renderer), so its shader/vertex-format/topology config AND bind group layouts (the
    // latter carry the DynamicTransforms uniform the deferred submitCustomGeometry system needs to
    // apply the submitted PoseStack GPU-side — omitting them produces a live "Found unknown and
    // unsupported uniform DynamicTransforms" warning and nothing renders) are copied into our own
    // builder instead. Same fix already proven working on SSBUX's sibling 26.2 port.
    private static RenderPipeline.Builder fromBase(RenderPipeline base, Identifier location) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
            .withLocation(location)
            .withVertexShader(base.getVertexShader())
            .withFragmentShader(base.getFragmentShader())
            .withVertexBinding(0, base.getVertexFormatBinding(0))
            .withPrimitiveTopology(base.getPrimitiveTopology());
        for (var layout : base.getBindGroupLayouts()) {
            builder.withBindGroupLayout(layout);
        }
        return builder;
    }

    private static final RenderPipeline ESP_QUAD_PIPELINE = fromBase(RenderPipelines.DEBUG_QUADS, Identifier.fromNamespaceAndPath("sb-additions", "pipeline/esp_quads"))
        .withCull(false)
        .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false)) // ESP: visible through walls
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .build();
    private static final RenderType ESP_QUADS = RenderTypeInvoker.sb$create(
        "sb_additions_esp_quads",
        RenderSetup.builder(ESP_QUAD_PIPELINE)
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            .sortOnUpload()
            .createRenderSetup()
    );

    // Normal depth test (no override) — unlike ESP_QUAD_PIPELINE above, this stays hidden behind
    // whatever's actually in front of it. Used by Block Highlight, which is explicitly NOT meant to
    // see through walls the way ESP does.
    private static final RenderPipeline HIGHLIGHT_QUAD_PIPELINE = fromBase(RenderPipelines.DEBUG_QUADS, Identifier.fromNamespaceAndPath("sb-additions", "pipeline/highlight_quads"))
        .withCull(false)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        // An explicit depth test is REQUIRED in 26.2: a pipeline that sets none gets no depth test
        // at all (not vanilla's default), which made this "hidden behind walls" layer draw through
        // walls like ESP. 26.2 uses reverse-Z, hence GREATER_THAN_OR_EQUAL (vanilla's own default);
        // no depth write so translucent overlays don't occlude each other.
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .build();
    private static final RenderType HIGHLIGHT_QUADS = RenderTypeInvoker.sb$create(
        "sb_additions_highlight_quads",
        RenderSetup.builder(HIGHLIGHT_QUAD_PIPELINE)
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            .sortOnUpload()
            .createRenderSetup()
    );

    // Same depth-tested behavior as HIGHLIGHT_QUAD_PIPELINE above, but blended with
    // BlendFunction.OVERLAY instead of plain alpha translucency — reads more like a tint on the
    // block's actual rendered color than a flat colored fill sitting on top of it. Still just extra
    // geometry submitted through the same LevelRenderEvents hook everything else here uses — no
    // chunk-mesh integration, so this is unaffected by Sodium replacing vanilla's own chunk
    // renderer (unlike a true "baked into the block's texture" overlay would be).
    private static final RenderPipeline TINT_QUAD_PIPELINE = fromBase(RenderPipelines.DEBUG_QUADS, Identifier.fromNamespaceAndPath("sb-additions", "pipeline/tint_quads"))
        .withCull(false)
        .withColorTargetState(new ColorTargetState(BlendFunction.OVERLAY))
        // An explicit depth test is REQUIRED in 26.2: a pipeline that sets none gets no depth test
        // at all (not vanilla's default), which made this "hidden behind walls" layer draw through
        // walls like ESP. 26.2 uses reverse-Z, hence GREATER_THAN_OR_EQUAL (vanilla's own default);
        // no depth write so translucent overlays don't occlude each other.
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .build();
    private static final RenderType TINT_QUADS = RenderTypeInvoker.sb$create(
        "sb_additions_tint_quads",
        RenderSetup.builder(TINT_QUAD_PIPELINE)
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            .sortOnUpload()
            .createRenderSetup()
    );

    static RenderType linesLayer() {
        return ESP_QUADS;
    }

    /** Depth-tested layer — for highlight-style rendering that should stay hidden behind walls. */
    static RenderType highlightLayer() {
        return HIGHLIGHT_QUADS;
    }

    /** Depth-tested, same as highlightLayer(), but blended as a tint on the block's own rendered
     *  color instead of a flat fill on top of it — see TINT_QUAD_PIPELINE above. */
    static RenderType tintLayer() {
        return TINT_QUADS;
    }

    static void box(VertexConsumer buf, PoseStack.Pose entry,
                    float x, float y, float z, float w, float h, float d,
                    int r, int g, int b, int a, float lw) {
        // Inflated a hair (see EDGE_EPS) so this never sits at the exact same depth as whatever the
        // box is drawn flush against — otherwise a depth-tested pass (Block Highlight, Mob Hitbox)
        // z-fights against it and flickers.
        float x0 = x - EDGE_EPS, y0 = y - EDGE_EPS, z0 = z - EDGE_EPS;
        float x1 = x + w + EDGE_EPS, y1 = y + h + EDGE_EPS, z1 = z + d + EDGE_EPS;
        line(buf, entry, x0, y0, z0, x1, y0, z0, r,g,b,a,lw);
        line(buf, entry, x1, y0, z0, x1, y0, z1, r,g,b,a,lw);
        line(buf, entry, x1, y0, z1, x0, y0, z1, r,g,b,a,lw);
        line(buf, entry, x0, y0, z1, x0, y0, z0, r,g,b,a,lw);
        line(buf, entry, x0, y1, z0, x1, y1, z0, r,g,b,a,lw);
        line(buf, entry, x1, y1, z0, x1, y1, z1, r,g,b,a,lw);
        line(buf, entry, x1, y1, z1, x0, y1, z1, r,g,b,a,lw);
        line(buf, entry, x0, y1, z1, x0, y1, z0, r,g,b,a,lw);
        line(buf, entry, x0, y0, z0, x0, y1, z0, r,g,b,a,lw);
        line(buf, entry, x1, y0, z0, x1, y1, z0, r,g,b,a,lw);
        line(buf, entry, x1, y0, z1, x1, y1, z1, r,g,b,a,lw);
        line(buf, entry, x0, y0, z1, x0, y1, z1, r,g,b,a,lw);
    }

    /** Same box as {@link #box}, but a semi-transparent filled quad on each of the 6 faces instead
     *  of wireframe edges — meant to be drawn ALONGSIDE box(), not instead of it, typically at a much
     *  lower alpha so the wireframe still reads as the crisp edge on top of a soft fill. */
    static void boxFaces(VertexConsumer buf, PoseStack.Pose entry,
                    float x, float y, float z, float w, float h, float d,
                    int r, int g, int b, int a) {
        float x0 = x - EDGE_EPS, y0 = y - EDGE_EPS, z0 = z - EDGE_EPS;
        float x1 = x + w + EDGE_EPS, y1 = y + h + EDGE_EPS, z1 = z + d + EDGE_EPS;
        quad(buf, entry, x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1, r,g,b,a); // bottom
        quad(buf, entry, x0,y1,z0, x1,y1,z0, x1,y1,z1, x0,y1,z1, r,g,b,a); // top
        quad(buf, entry, x0,y0,z0, x1,y0,z0, x1,y1,z0, x0,y1,z0, r,g,b,a); // north
        quad(buf, entry, x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1, r,g,b,a); // south
        quad(buf, entry, x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0, r,g,b,a); // west
        quad(buf, entry, x1,y0,z0, x1,y0,z1, x1,y1,z1, x1,y1,z0, r,g,b,a); // east
    }

    static void line(VertexConsumer buf, PoseStack.Pose entry,
                     float x1, float y1, float z1,
                     float x2, float y2, float z2,
                     int r, int g, int b, int a, float lw) {
        float dx = x2-x1, dy = y2-y1, dz = z2-z1;
        float len = (float) Math.sqrt(dx*dx + dy*dy + dz*dz);
        if (len == 0) return;
        float ldx = dx/len, ldy = dy/len, ldz = dz/len;

        // Perpendicular = lineDir × viewDir, giving a direction perpendicular to the line
        // in screen space. Vertices are camera-relative so the midpoint is the view
        // direction from the camera.
        float mx = (x1+x2)*0.5f, my = (y1+y2)*0.5f, mz = (z1+z2)*0.5f;
        float vlen = (float) Math.sqrt(mx*mx + my*my + mz*mz);
        float vx, vy, vz;
        if (vlen < 1e-6f) { vx = 0; vy = 1; vz = 0; }
        else { vx = mx/vlen; vy = my/vlen; vz = mz/vlen; }
        float nx = ldy*vz - ldz*vy;
        float ny = ldz*vx - ldx*vz;
        float nz = ldx*vy - ldy*vx;
        float nlen = (float) Math.sqrt(nx*nx + ny*ny + nz*nz);
        if (nlen < 1e-6f) { nx = 1; ny = 0; nz = 0; } else { nx /= nlen; ny /= nlen; nz /= nlen; }

        float half = Math.max(0.006f, lw * 0.01f);
        float ox = nx * half, oy = ny * half, oz = nz * half;

        buf.addVertex(entry, x1 - ox, y1 - oy, z1 - oz).setColor(r, g, b, a);
        buf.addVertex(entry, x1 + ox, y1 + oy, z1 + oz).setColor(r, g, b, a);
        buf.addVertex(entry, x2 + ox, y2 + oy, z2 + oz).setColor(r, g, b, a);
        buf.addVertex(entry, x2 - ox, y2 - oy, z2 - oz).setColor(r, g, b, a);
    }

    /** A single flat filled quad (4 coplanar, consistently-wound corners) — submitted twice with
     *  opposite winding so it's visible from both sides, since getting per-face winding right for
     *  every one of the 6 cube directions isn't worth the bookkeeping when double-submitting a
     *  translucent quad is visually free. */
    static void quad(VertexConsumer buf, PoseStack.Pose entry,
                     float x1, float y1, float z1,
                     float x2, float y2, float z2,
                     float x3, float y3, float z3,
                     float x4, float y4, float z4,
                     int r, int g, int b, int a) {
        buf.addVertex(entry, x1, y1, z1).setColor(r, g, b, a);
        buf.addVertex(entry, x2, y2, z2).setColor(r, g, b, a);
        buf.addVertex(entry, x3, y3, z3).setColor(r, g, b, a);
        buf.addVertex(entry, x4, y4, z4).setColor(r, g, b, a);

        buf.addVertex(entry, x4, y4, z4).setColor(r, g, b, a);
        buf.addVertex(entry, x3, y3, z3).setColor(r, g, b, a);
        buf.addVertex(entry, x2, y2, z2).setColor(r, g, b, a);
        buf.addVertex(entry, x1, y1, z1).setColor(r, g, b, a);
    }
}
