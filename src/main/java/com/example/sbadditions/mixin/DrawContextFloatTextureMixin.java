package com.example.sbadditions.mixin;

import com.example.sbadditions.crosshair.DrawContextFloatDrawTexture;
import com.example.sbadditions.crosshair.SubpixelTexturedQuadRenderState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.util.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Implements {@link DrawContextFloatDrawTexture} for the real {@code DrawContext} — same technique
 *  as {@link CrosshairCenterMixin} which is the only caller. Reproduces vanilla's own
 *  drawGuiTexture->drawTexturedQuad path but keeping the position as a float the whole way through,
 *  instead of drawGuiTexture's public int-only signature. */
@Mixin(DrawContext.class)
public class DrawContextFloatTextureMixin implements DrawContextFloatDrawTexture {
    @Shadow
    @Final
    private SpriteAtlasTexture spriteAtlasTexture;
    @Shadow
    @Final
    GuiRenderState state;
    @Shadow
    @Final
    MinecraftClient client;
    @Shadow
    @Final
    private Matrix3x2fStack matrices;
    @Shadow
    @Final
    private DrawContext.ScissorStack scissorStack;

    @Unique
    public void ssb$drawGuiTextureFloat(RenderPipeline pipeline, Identifier texture, float x, float y, int width, int height) {
        if (width == 0 || height == 0) return;
        Sprite sprite = this.spriteAtlasTexture.getSprite(texture);
        this.ssb$drawTexturedQuad(
            pipeline,
            sprite.getAtlasId(),
            x,
            x + width,
            y,
            y + height,
            sprite.getMinU() + (0b1 / 32768f),
            sprite.getMaxU() + (0b1 / 32768f),
            sprite.getMinV() - (0b1 / 32768f),
            sprite.getMaxV() - (0b1 / 32768f),
            -1
        );
    }

    @Unique
    private void ssb$drawTexturedQuad(RenderPipeline pipeline, Identifier sprite, float x1, float x2, float y1, float y2, float u1, float u2, float v1, float v2, int color) {
        AbstractTexture abstractTexture = this.client.getTextureManager().getTexture(sprite);
        this.state.addSimpleElement(new SubpixelTexturedQuadRenderState(
            pipeline,
            TextureSetup.of(abstractTexture.getGlTextureView(), abstractTexture.getSampler()),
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
            this.scissorStack.peekLast()
        ));
    }
}
