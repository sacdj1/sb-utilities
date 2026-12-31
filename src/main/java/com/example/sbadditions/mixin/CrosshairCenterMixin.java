package com.example.sbadditions.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.crosshair.DrawContextFloatDrawTexture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@link SBAdditionsConfig#centerCrosshairEnabled} — vanilla positions the crosshair via
 * {@code (screenWidth - 15) / 2} with INTEGER math, which truncates away the fractional half-pixel
 * that would put it at the screen's true mathematical center; the error is small (sub-pixel) but
 * visible, and shifts depending on window size/GUI scale parity. Fixes it by redirecting vanilla's
 * own crosshair draw call to a float-precision equivalent instead of trying to nudge the existing
 * integer call — same technique as the standalone "Centered Crosshair" mod (JustAlittleWolf), which
 * this is adapted from. Rounds to the nearest quarter-pixel (not fully continuous) to avoid any
 * per-frame jitter from floating-point noise while still being far more precise than a whole pixel.
 */
@Mixin(InGameHud.class)
public class CrosshairCenterMixin {
    @Redirect(
        method = "renderCrosshair",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/util/Identifier;IIII)V",
            ordinal = 0
        )
    )
    private void ssb$drawCenteredCrosshair(DrawContext instance, RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {
        if (!SBAdditionsConfig.INSTANCE.centerCrosshairEnabled) {
            instance.drawGuiTexture(pipeline, sprite, x, y, width, height);
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        float scaleFactor = (float) mc.getWindow().getScaleFactor();
        float scaledCenterX = (mc.getWindow().getFramebufferWidth() / scaleFactor) / 2f;
        float scaledCenterY = (mc.getWindow().getFramebufferHeight() / scaleFactor) / 2f;
        ((DrawContextFloatDrawTexture) (Object) instance).ssb$drawGuiTextureFloat(
            pipeline,
            sprite,
            Math.round((scaledCenterX - 7.5f) * 4) / 4f,
            Math.round((scaledCenterY - 7.5f) * 4) / 4f,
            15,
            15
        );
    }
}
