package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.triplea.addons.feature.CustomName;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** The compact tab list of SkyblockAddons keeps its lines as text, without our colors: it reads the real names, and {@link MixinSkyblockAddonsTabListRenderer} changes them when it draws. */
@Pseudo
@Mixin(targets = "com.fix3dll.skyblockaddons.features.tablist.TabListParser", remap = false)
public class MixinSkyblockAddonsTabListParser {

    @SuppressWarnings("UnresolvedMixinReference")
    @WrapMethod(method = "parse()V", require = 0)
    private static void tripleAddons$realNames(Operation<Void> original) {
        boolean before = CustomName.getReadingTab();
        CustomName.setReadingTab(true);
        try {
            original.call();
        } finally {
            CustomName.setReadingTab(before);
        }
    }
}
