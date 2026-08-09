package com.example.sbadditions.mixin;

import com.example.sbadditions.SBAdditionsConfig;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Forces the nametag to render for invisible players when {@code invisPlayerShowNameTag} is on —
 * mirrors the exact code path vanilla already uses to show nametags of invisible teammates
 * (scoreboard team "show friendly invisibles"), just without requiring team membership.
 */
@Mixin(LivingEntityRenderer.class)
public class InvisiblePlayerLabelMixin {

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("HEAD"), cancellable = true)
    private void sbux$forceInvisiblePlayerLabel(LivingEntity entity, double squaredDistance,
                                                 CallbackInfoReturnable<Boolean> cir) {
        if (SBAdditionsConfig.INSTANCE.invisPlayerShowNameTag
                && entity instanceof Player
                && entity.isInvisible()) {
            cir.setReturnValue(true);
        }
    }
}
