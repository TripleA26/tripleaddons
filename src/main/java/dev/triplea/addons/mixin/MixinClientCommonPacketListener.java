package dev.triplea.addons.mixin;

import dev.triplea.addons.util.ServerClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hypixel sends a ping packet on every server tick: used to count server ticks (only read, never changed). */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class MixinClientCommonPacketListener {

    @Inject(method = "handlePing", at = @At("HEAD"), require = 0)
    private void tripleAddons$serverTick(ClientboundPingPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isSameThread()) return;
        // Pings with id 0 are not server ticks
        if (packet.getId() == 0) return;
        ServerClock.onPing(packet.getId());
    }
}
