package com.example.sbadditions.mixin;

import com.example.sbadditions.SBAdditionsConfig;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hypixel SkyBlock's combat is a custom RPG system, not vanilla's attack-cooldown/attack-strength
 * mechanic — but the client still runs vanilla's own attack-strength calculation locally and plays
 * {@code entity.player.attack.weak} whenever it thinks your swing wasn't fully "charged", purely
 * from client-side timing that has nothing to do with SkyBlock's real damage. Fast-clicking (manual
 * or via any of this mod's own click-simulating features) triggers it constantly, so it's just
 * noise here — mutable independently of the in-game sound sliders since it isn't a normal
 * "combat sound" a slider category cleanly covers.
 */
@Mixin(SoundManager.class)
public class WeakHitSoundMixin {

    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
            at = @At("HEAD"), cancellable = true)
    private void onPlay(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (SBAdditionsConfig.INSTANCE.muteWeakHitSound
                && sound.getIdentifier().equals(SoundEvents.PLAYER_ATTACK_WEAK.location())) {
            cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
        }
    }
}
