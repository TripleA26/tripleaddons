/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinGui.java
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.mixin;

import dev.triplea.addons.gui.TerminalMenu;
import dev.triplea.addons.hud.HudManager;
import dev.triplea.addons.util.Popup;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws our popups (I4 done) and the movable HUD elements with the rest of the HUD. */
@Mixin(Hud.class)
public class MixinHud {

    @Inject(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractSleepOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"),
        require = 0
    )
    private void tripleAddons$popups(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (((Hud) (Object) this).isHidden()) return;
        HudManager.render(graphics);
        Popup.render(graphics);
        TerminalMenu.renderResult(graphics);
    }
}
