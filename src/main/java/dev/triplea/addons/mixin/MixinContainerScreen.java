package dev.triplea.addons.mixin;

import dev.triplea.addons.gui.CroesusMenu;
import dev.triplea.addons.gui.FinderMenu;
import dev.triplea.addons.gui.LeapMenu;
import dev.triplea.addons.gui.TerminalMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No vanilla chest behind our own menus. */
@Mixin(ContainerScreen.class)
public class MixinContainerScreen {

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true, require = 0)
    private void tripleAddons$background(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ContainerScreen screen = (ContainerScreen) (Object) this;
        if (CroesusMenu.replaces(screen) || LeapMenu.replaces(screen) || TerminalMenu.replaces(screen) || FinderMenu.replaces(screen)) ci.cancel();
    }
}
