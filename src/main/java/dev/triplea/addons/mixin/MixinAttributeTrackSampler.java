/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinAttributeTrackSampler.java
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.SkyChanger;
import net.minecraft.client.ClientClockManager;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.timeline.AttributeTrackSampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Where the sky reads the world time from: while SkyChanger.extractingSky is set, it gets the configured time instead. */
@Mixin(AttributeTrackSampler.class)
public class MixinAttributeTrackSampler {

    @Shadow @Final private Holder<WorldClock> clock;
    @Shadow @Final private ClockManager clockManager;

    @ModifyArg(
        method = "applyTimeBased",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/KeyframeTrackSampler;sample(J)Ljava/lang/Object;"),
        index = 0,
        require = 0
    )
    private long tripleAddons$time(long ticks) {
        return clockManager instanceof ClientClockManager && clock.is(WorldClocks.OVERWORLD) && SkyChanger.extractingSky
            ? SkyChanger.time()
            : ticks;
    }
}
