package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import com.example.sbadditions.mixin.RenderTypeInvoker;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Colorize: draws a block's real model (its own shape and texture) through a shader that turns the
 * texture greyscale and recolors it in the target color — like GIMP's Colorize. Shared by SSBU's
 * Block Highlight (depth-tested, hidden behind walls) and SSBUX's Block ESP (through walls or not).
 */
public final class ColorizeRenderer {
    private ColorizeRenderer() {}

    private static RenderPipeline.Builder base(String name) {
        RenderPipeline.Builder b = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("sb-utilities", "pipeline/" + name))
            .withVertexShader(Identifier.fromNamespaceAndPath("sb-utilities", "core/colorize"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("sb-utilities", "core/colorize"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(RenderPipelines.DEBUG_QUADS.getPrimitiveTopology())
            .withCull(false)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT));
        for (var layout : RenderPipelines.DEBUG_QUADS.getBindGroupLayouts()) b.withBindGroupLayout(layout);
        b.withBindGroupLayout(BindGroupLayouts.SAMPLER0);
        return b;
    }

    private static final RenderPipeline XRAY = base("colorize_xray")
        .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
        .build();
    // Depth-tested (reverse-Z) with the same bias the other hidden-behind-walls layers use, so the
    // recolored model wins against the real block it sits exactly on top of.
    private static final RenderPipeline DEPTH = base("colorize_depth")
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false, 1.0f, 10.0f))
        .build();

    private static RenderType type(String name, RenderPipeline p) {
        return RenderTypeInvoker.sb$create(name, RenderSetup.builder(p)
            .withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS)
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            .sortOnUpload()
            .createRenderSetup());
    }

    private static final RenderType XRAY_TYPE = type("sb_utilities_colorize_xray", XRAY);
    private static final RenderType DEPTH_TYPE = type("sb_utilities_colorize_depth", DEPTH);

    /** Pushes a color to its pure, fully saturated, full-brightness version (same hue). Minecraft's
     *  named colors are pastels (green = #55FF55, red = #FF5555), which Colorize turned into pale,
     *  weak-looking blocks; this is what "Vivid Colors" applies. Grey/white/black are left alone. */
    public static int vivid(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
        if (hsb[1] < 0.05f) return argb; // no real hue to strengthen
        return (argb & 0xFF000000) | (java.awt.Color.HSBtoRGB(hsb[0], 1f, 1f) & 0xFFFFFF);
    }

    public static RenderType layer(boolean throughWalls) {
        return throughWalls ? XRAY_TYPE : DEPTH_TYPE;
    }

    private static final Direction[] FACES = { null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST };

    /** Emits the colorized model of the block at {@code pos}. Faces touching another block in
     *  {@code group} (the other highlighted blocks) are skipped so a vein reads as one shape
     *  instead of stacking translucent inner faces. */
    public static void emit(VertexConsumer buf, PoseStack.Pose pose, Level level, BlockPos pos, Vec3 cam,
                            int argb, Set<BlockPos> group) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(RandomSource.create(state.getSeed(pos)), parts);
        float ox = (float) (pos.getX() - cam.x), oy = (float) (pos.getY() - cam.y), oz = (float) (pos.getZ() - cam.z);
        int a = (argb >>> 24) & 0xFF, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        for (BlockStateModelPart part : parts) {
            for (Direction dir : FACES) {
                if (dir != null && group != null && group.contains(pos.relative(dir))) continue;
                for (BakedQuad q : part.getQuads(dir)) {
                    for (int v = 0; v < 4; v++) {
                        Vector3fc p = q.position(v);
                        long uv = q.packedUV(v);
                        buf.addVertex(pose, ox + p.x(), oy + p.y(), oz + p.z())
                            .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv))
                            .setColor(r, g, b, a);
                    }
                }
            }
        }
    }
}
