package dev.triplea.addons.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.triplea.addons.feature.CustomName;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A line of the compact tab list of SkyHanni: what it draws has the custom names, what it looks the player up with doesn't. */
@Pseudo
@Mixin(targets = "at.hannibal2.skyhanni.features.misc.compacttablist.TabLine", remap = false)
public class MixinSkyHanniTabLine {

    /** The second text is the one that is drawn; null = the first one. */
    @SuppressWarnings("UnresolvedMixinReference")
    @ModifyVariable(
        method = "<init>(Lnet/minecraft/network/chat/Component;Lat/hannibal2/skyhanni/features/misc/compacttablist/TabStringType;Lnet/minecraft/network/chat/Component;)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 1,
        require = 0
    )
    private static Component tripleAddons$name(Component drawn, @Local(argsOnly = true, ordinal = 0) Component line) {
        Component text = drawn != null ? drawn : line;
        Component changed = CustomName.inTab(text);
        return changed != text ? changed : drawn;
    }
}
