package com.example.sbadditions.mixin;

import com.example.sbadditions.crosshair.DrawContextFloatDrawTexture;
import com.example.sbadditions.crosshair.SubpixelTexturedQuadRenderState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Implements {@link DrawContextFloatDrawTexture} for the real {@code GuiGraphicsExtractor} — same technique
 *  as {@link CrosshairCenterMixin} which is the only caller. Reproduces vanilla's own
 *  drawGuiTexture->drawTexturedQuad path but keeping the position as a float the whole way through,
 *  instead of drawGuiTexture's public int-only signature. */
@Mixin(GuiGraphicsExtractor.class)
public class DrawContextFloatTextureMixin implements DrawContextFloatDrawTexture {
    @Shadow
    @Final
    private TextureAtlas spriteAtlasTexture;
    @Shadow
    @Final
    GuiRenderState state;
    @Shadow
    @Final
    Minecraft client;
    @Shadow
    @Final
    private Matrix3x2fStack matrices;
    @Shadow
    @Final
    private GuiGraphicsExtractor.ScissorStack scissorStack;

    @Unique
    public void ssb$drawGuiTextureFloat(RenderPipeline pipeline, Identifier texture, float x, float y, int width, int height) {
        if (width == 0 || height == 0) return;
        TextureAtlasSprite sprite = this.spriteAtlasTexture.getSprite(texture);
        this.ssb$drawTexturedQuad(
            pipeline,
            sprite.atlasLocation(),
            x,
            x + width,
            y,
            y + height,
            sprite.getU0() + (0b1 / 32768f),
            sprite.getU1() + (0b1 / 32768f),
            sprite.getV0() - (0b1 / 32768f),
            sprite.getV1() - (0b1 / 32768f),
            -1
        );
    }

    @Unique
    private void ssb$drawTexturedQuad(RenderPipeline pipeline, Identifier sprite, float x1, float x2, float y1, float y2, float u1, float u2, float v1, float v2, int color) {
        AbstractTexture abstractTexture = this.client.getTextureManager().getTexture(sprite);
        this.state.addGuiElement(new SubpixelTexturedQuadRenderState(
            pipeline,
            TextureSetup.singleTexture(abstractTexture.getTextureView(), abstractTexture.getSampler()),
            new Matrix3x2f(this.matrices),
            x1,
            y1,
            x2,
            y2,
            u1,
            u2,
            v1,
            v2,
            color,
            this.scissorStack.peek()
        ));
    }
}
