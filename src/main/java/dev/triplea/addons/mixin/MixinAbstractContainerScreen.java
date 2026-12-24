package dev.triplea.addons.mixin;

import dev.triplea.addons.gui.CroesusMenu;
import dev.triplea.addons.gui.FinderMenu;
import dev.triplea.addons.gui.LeapMenu;
import dev.triplea.addons.gui.SlotLinks;
import dev.triplea.addons.gui.TerminalMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws our Croesus, reward chest, leap, terminal and Party Finder menus instead of the slots, or the profit next to the vanilla ones. */
@Mixin(AbstractContainerScreen.class)
public class MixinAbstractContainerScreen {

    @Shadow
    protected Slot hoveredSlot;

    @Shadow
    protected int leftPos;

    @Shadow
    protected int topPos;

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
    private void tripleAddons$menu(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        if (!CroesusMenu.draw(screen, graphics, mouseX, mouseY) && !LeapMenu.draw(screen, graphics, mouseX, mouseY)
            && !TerminalMenu.draw(screen, graphics, mouseX, mouseY) && !FinderMenu.draw(screen, graphics, mouseX, mouseY)) return;
        hoveredSlot = null; // the slots aren't there, so no key can act on one
        ci.cancel();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void tripleAddons$panel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        CroesusMenu.drawPanel((AbstractContainerScreen<?>) (Object) this, graphics);
    }

    // The inventory with the recipe book has its own extractRenderState, but this part is the same for all
    @Inject(method = "extractContents", at = @At("TAIL"), require = 0)
    private void tripleAddons$links(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        SlotLinks.draw((AbstractContainerScreen<?>) (Object) this, graphics, hoveredSlot, leftPos, topPos, mouseX, mouseY);
    }
}
