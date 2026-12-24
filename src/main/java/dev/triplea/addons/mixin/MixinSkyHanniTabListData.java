package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.triplea.addons.feature.CustomName;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import java.util.List;

/**
 * SkyHanni turns the lines of the tab list into text to sort them, and a color that isn't one of the 16 of the game ends
 * up written in the name. It reads the real names, and {@link MixinSkyHanniTabLine} changes the ones it draws.
 */
@Pseudo
@Mixin(targets = "at.hannibal2.skyhanni.utils.TabListData", remap = false)
public class MixinSkyHanniTabListData {

    @SuppressWarnings("UnresolvedMixinReference")
    @WrapMethod(method = "readTabList()Ljava/util/List;", require = 0)
    private List<?> tripleAddons$realNames(Operation<List<?>> original) {
        boolean before = CustomName.getReadingTab();
        CustomName.setReadingTab(true);
        try {
            return original.call();
        } finally {
            CustomName.setReadingTab(before);
        }
    }
}
