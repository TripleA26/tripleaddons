package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.PaintedName;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The colors of a custom name give the color of this moment, so lines that are already in the chat move too. */
@Mixin(TextColor.class)
public class MixinTextColor implements PaintedName.Letter {

    /** The name this color belongs to; null = a normal color. */
    @Unique
    private PaintedName tripleAddons$name;

    @Unique
    private int tripleAddons$letter;

    @Override
    public void tripleAddons$paint(PaintedName name, int letter) {
        tripleAddons$name = name;
        tripleAddons$letter = letter;
    }

    @Override
    public boolean tripleAddons$scrambled() {
        return tripleAddons$name != null && tripleAddons$name.scrambled(tripleAddons$letter);
    }

    @Inject(method = "getValue", at = @At("HEAD"), cancellable = true, require = 0)
    private void tripleAddons$live(CallbackInfoReturnable<Integer> cir) {
        if (tripleAddons$name == null) return;
        int color = tripleAddons$name.colorOf(tripleAddons$letter);
        if (color >= 0) cir.setReturnValue(color);
    }
}
