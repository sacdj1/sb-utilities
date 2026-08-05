package com.example.sbadditions.modules;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.OutputTarget;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/** Shared ESP box/line rendering for sb-utilities — camera-facing quad geometry instead of
 *  GL_LINES + the per-vertex "line width" attribute, since some rendering-batching mods
 *  silently drop that attribute and collapse every configured width down to hairline. */
final class EspRenderer {
    private EspRenderer() {}

    private static final RenderPipeline ESP_QUAD_PIPELINE = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
        .withLocation(Identifier.of("sb-additions", "pipeline/esp_quads"))
        .withCull(false)
        .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST) // ESP: visible through walls
        .build();
    private static final RenderLayer ESP_QUADS = RenderLayer.of(
        "sb_additions_esp_quads",
        RenderSetup.builder(ESP_QUAD_PIPELINE)
            .outputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            .translucent()
            .build()
    );

    // Normal depth test (no override) — unlike ESP_QUAD_PIPELINE above, this stays hidden behind
    // whatever's actually in front of it. Used by Block Highlight, which is explicitly NOT meant to
    // see through walls the way ESP does.
    private static final RenderPipeline HIGHLIGHT_QUAD_PIPELINE = RenderPipeline.builder(RenderPipelines.POSITION_COLOR_SNIPPET)
        .withLocation(Identifier.of("sb-additions", "pipeline/highlight_quads"))
        .withCull(false)
        .build();
    private static final RenderLayer HIGHLIGHT_QUADS = RenderLayer.of(
        "sb_additions_highlight_quads",
        RenderSetup.builder(HIGHLIGHT_QUAD_PIPELINE)
            .outputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            .translucent()
            .build()
    );

    static RenderLayer linesLayer() {
        return ESP_QUADS;
    }

    /** Depth-tested layer — for highlight-style rendering that should stay hidden behind walls. */
    static RenderLayer highlightLayer() {
        return HIGHLIGHT_QUADS;
    }

    static void box(VertexConsumer buf, MatrixStack.Entry entry,
                    float x, float y, float z, float w, float h, float d,
                    int r, int g, int b, int a, float lw) {
        line(buf, entry, x,   y,   z,   x+w, y,   z,   r,g,b,a,lw);
        line(buf, entry, x+w, y,   z,   x+w, y,   z+d, r,g,b,a,lw);
        line(buf, entry, x+w, y,   z+d, x,   y,   z+d, r,g,b,a,lw);
        line(buf, entry, x,   y,   z+d, x,   y,   z,   r,g,b,a,lw);
        line(buf, entry, x,   y+h, z,   x+w, y+h, z,   r,g,b,a,lw);
        line(buf, entry, x+w, y+h, z,   x+w, y+h, z+d, r,g,b,a,lw);
        line(buf, entry, x+w, y+h, z+d, x,   y+h, z+d, r,g,b,a,lw);
        line(buf, entry, x,   y+h, z+d, x,   y+h, z,   r,g,b,a,lw);
        line(buf, entry, x,   y,   z,   x,   y+h, z,   r,g,b,a,lw);
        line(buf, entry, x+w, y,   z,   x+w, y+h, z,   r,g,b,a,lw);
        line(buf, entry, x+w, y,   z+d, x+w, y+h, z+d, r,g,b,a,lw);
        line(buf, entry, x,   y,   z+d, x,   y+h, z+d, r,g,b,a,lw);
    }

    static void line(VertexConsumer buf, MatrixStack.Entry entry,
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

        buf.vertex(entry, x1 - ox, y1 - oy, z1 - oz).color(r, g, b, a);
        buf.vertex(entry, x1 + ox, y1 + oy, z1 + oz).color(r, g, b, a);
        buf.vertex(entry, x2 + ox, y2 + oy, z2 + oz).color(r, g, b, a);
        buf.vertex(entry, x2 - ox, y2 - oy, z2 - oz).color(r, g, b, a);
    }

    /** A single flat filled quad (4 coplanar, consistently-wound corners) — submitted twice with
     *  opposite winding so it's visible from both sides, since getting per-face winding right for
     *  every one of the 6 cube directions isn't worth the bookkeeping when double-submitting a
     *  translucent quad is visually free. */
    static void quad(VertexConsumer buf, MatrixStack.Entry entry,
                     float x1, float y1, float z1,
                     float x2, float y2, float z2,
                     float x3, float y3, float z3,
                     float x4, float y4, float z4,
                     int r, int g, int b, int a) {
        buf.vertex(entry, x1, y1, z1).color(r, g, b, a);
        buf.vertex(entry, x2, y2, z2).color(r, g, b, a);
        buf.vertex(entry, x3, y3, z3).color(r, g, b, a);
        buf.vertex(entry, x4, y4, z4).color(r, g, b, a);

        buf.vertex(entry, x4, y4, z4).color(r, g, b, a);
        buf.vertex(entry, x3, y3, z3).color(r, g, b, a);
        buf.vertex(entry, x2, y2, z2).color(r, g, b, a);
        buf.vertex(entry, x1, y1, z1).color(r, g, b, a);
    }
}
