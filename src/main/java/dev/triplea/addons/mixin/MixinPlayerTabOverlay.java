package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.triplea.addons.feature.CustomName;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The custom names in the tab list. The list makes room for it because this is also what it measures.
 * After the other mods that change the line: some rebuild it from plain text, where a color per letter would be written out.
 */
@Mixin(PlayerTabOverlay.class)
public class MixinPlayerTabOverlay {

    @ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"), order = 1500, require = 0)
    private Component tripleAddons$name(Component name) {
        return CustomName.getReadingTab() ? name : CustomName.inTab(name);
    }
}
