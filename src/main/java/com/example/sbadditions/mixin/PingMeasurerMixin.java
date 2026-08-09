package com.example.sbadditions.mixin;

import com.example.sbadditions.PingTracker;
import net.minecraft.client.multiplayer.PingDebugMonitor;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PingDebugMonitor.class)
public class PingMeasurerMixin {

    @Inject(method = "onPingResult", at = @At("HEAD"))
    private void captureRtt(ClientboundPongResponsePacket packet, CallbackInfo ci) {
        PingTracker.set((int)(net.minecraft.util.Util.getMeasuringTimeMs() - packet.startTime()));
    }
}
