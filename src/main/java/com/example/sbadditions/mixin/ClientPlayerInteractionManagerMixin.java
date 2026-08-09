package com.example.sbadditions.mixin;

import com.example.sbadditions.modules.ToolSwapper;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public class ClientPlayerInteractionManagerMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"), cancellable = true)
    private void cancelForWeaponSwap(PlayerEntity player, Entity target, CallbackInfo ci) {
        if (ToolSwapper.consumeBlockNextAttack()) {
            ci.cancel();
        }
    }
}
