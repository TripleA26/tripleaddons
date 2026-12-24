/*
 * Filter of the server pings from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/ServerTickFixer.kt
 *
 * Modified by TripleA26, 2026
 */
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
