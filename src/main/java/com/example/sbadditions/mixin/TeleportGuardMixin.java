package com.example.sbadditions.mixin;

import com.example.sbadditions.modules.TeleportGuard;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires whenever the server forcibly sets the client's position/look — the same packet whether
 * it's an ordinary teleport/respawn or a staff "camera test" snap used to check a suspected
 * macro/killaura user's reaction. There's no separate packet type for the latter, so this catches
 * both; TeleportGuard itself decides what to do about it.
 * <p>
 * Also separately hooks the actual respawn packet directly (not inferred by polling health once
 * per tick — that raced against this same reposition on a low-latency connection: the respawn's
 * position packet could arrive and fire the method above before that tick's own health poll had
 * noticed the respawn happened, so the "just respawned" state wasn't recorded in time to suppress it).
 * <p>
 * ALSO hooks health updates directly: Hypixel SkyBlock runs its own custom combat system (damage
 * shown via action bar text, not vanilla hearts) — a real {@code ClientboundRespawnPacket} isn't
 * guaranteed to be sent on the same timeline as the actual death, since a "death" here is really
 * just the server driving vanilla health down to 0 (still real HP under the hood — that's what
 * makes {@code LivingEntity.isDead()} correctly flip). Watching health hit 0 directly, over the
 * actual packet rather than a tick-polled read of it, catches the death moment itself regardless
 * of whether/when a respawn packet follows.
 */
@Mixin(ClientPacketListener.class)
public class TeleportGuardMixin {

    @Inject(method = "onPlayerPositionLook", at = @At("HEAD"))
    private void ssbu$onServerReposition(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        TeleportGuard.onServerReposition();
    }

    @Inject(method = "onPlayerRespawn", at = @At("HEAD"))
    private void ssbu$onServerRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        TeleportGuard.onRespawnPacket();
    }

    @Inject(method = "onHealthUpdate", at = @At("HEAD"))
    private void ssbu$onHealthUpdate(ClientboundSetHealthPacket packet, CallbackInfo ci) {
        if (packet.getHealth() <= 0f) TeleportGuard.onRespawnPacket();
    }
}
