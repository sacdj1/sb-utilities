package com.example.sbadditions.crosshair;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.render.TextureSetup;
import org.joml.Matrix3x2f;

/** A textured quad GUI render state whose position is a float instead of vanilla's usual rounded
 *  int corners — the actual mechanism {@link CrosshairCenterMixin} uses to draw the crosshair at
 *  its true sub-pixel center instead of wherever integer rounding happens to land it. */
public record SubpixelTexturedQuadRenderState(
    RenderPipeline pipeline,
    TextureSetup textureSetup,
    Matrix3x2f pose,
    float x1,
    float y1,
    float x2,
    float y2,
    float u1,
    float u2,
    float v1,
    float v2,
    int color,
    ScreenRectangle scissorArea,
    ScreenRectangle bounds
) implements GuiElementRenderState {
    public SubpixelTexturedQuadRenderState(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        Matrix3x2f pose,
        float x1,
        float y1,
        float x2,
        float y2,
        float u1,
        float u2,
        float v1,
        float v2,
        int color,
        ScreenRectangle scissorArea
    ) {
        this(pipeline, textureSetup, pose, x1, y1, x2, y2, u1, u2, v1, v2, color, scissorArea, createBounds(x1, y1, x2, y2, pose, scissorArea));
    }

    @Override
    public void buildVertices(VertexConsumer vertices) {
        vertices.addVertexWith2DPose(this.pose(), this.x1(), this.y1()).setUv(this.u1(), this.v1()).setColor(this.color());
        vertices.addVertexWith2DPose(this.pose(), this.x1(), this.y2()).setUv(this.u1(), this.v2()).setColor(this.color());
        vertices.addVertexWith2DPose(this.pose(), this.x2(), this.y2()).setUv(this.u2(), this.v2()).setColor(this.color());
        vertices.addVertexWith2DPose(this.pose(), this.x2(), this.y1()).setUv(this.u2(), this.v1()).setColor(this.color());
    }

    private static ScreenRectangle createBounds(float x1, float y1, float x2, float y2, Matrix3x2f pose, ScreenRectangle scissorArea) {
        ScreenRectangle screenRect = new ScreenRectangle(Math.round(x1), Math.round(y1), Math.round(x2 - x1), Math.round(y2 - y1)).transformAxisAligned(pose);
        return scissorArea != null ? scissorArea.intersection(screenRect) : screenRect;
    }
}
