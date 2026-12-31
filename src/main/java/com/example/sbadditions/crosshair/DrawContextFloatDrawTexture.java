package com.example.sbadditions.crosshair;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.resources.Identifier;

/** Lets {@link CrosshairCenterMixin} draw a GUI texture at a sub-pixel (float) position instead of
 *  vanilla's integer-only {@code GuiGraphicsExtractor.drawGuiTexture} — see that mixin for why. */
public interface DrawContextFloatDrawTexture {
    default void ssb$drawGuiTextureFloat(RenderPipeline pipeline, Identifier texture, float x, float y, int width, int height) {}
}
