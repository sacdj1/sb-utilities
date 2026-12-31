package com.example.sbadditions.mixin;

import com.example.sbadditions.SBAdditionsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** HUD Edit Mode needs a free cursor to drag HUD elements, but vanilla re-grabs the mouse on any
 *  click while no screen is open — and grabbing recenters the cursor, so every click snapped the
 *  dragged element to the middle of the screen. Block that re-grab while HUD Edit Mode is on. */
@Mixin(MouseHandler.class)
public abstract class HudEditMouseMixin {

    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void ssbu$keepCursorFreeInHudEdit(CallbackInfo ci) {
        if (SBAdditionsConfig.INSTANCE.hudEditMode && Minecraft.getInstance().gui.screen() == null) ci.cancel();
    }
}
