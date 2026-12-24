package dev.triplea.addons.util

import com.mojang.blaze3d.platform.InputConstants
import dev.triplea.addons.gui.AddonsScreen
import dev.triplea.addons.gui.HudEditorScreen
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.resources.Identifier

/**
 * Keys of the mod. They are normal Minecraft key mappings (they also show in Options > Controls, TripleAddons) and can
 * be set from the mod menu, Settings > Keybinds. The ones that open something are unbound by default.
 */
object Keybinds {

    private val category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("tripleaddons", "main"))

    val menu: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.tripleaddons.menu", InputConstants.UNKNOWN.value, category),
    )
    val hudEditor: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.tripleaddons.hud_editor", InputConstants.UNKNOWN.value, category),
    )

    /** Requeues, or cancels the countdown of the automatic one. */
    val requeue: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.tripleaddons.requeue", InputConstants.UNKNOWN.value, category),
    )

    /** Held in the inventory to link slots; it only does something there. */
    val linkSlots: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.tripleaddons.link_slots", InputCompat.KEY_L, category),
    )

    val fullbright: KeyMapping = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.tripleaddons.fullbright", InputConstants.UNKNOWN.value, category),
    )

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            while (menu.consumeClick()) if (mc.gui.screen() == null) mc.gui.setScreen(AddonsScreen())
            while (hudEditor.consumeClick()) if (mc.gui.screen() == null) mc.gui.setScreen(HudEditorScreen())
            while (fullbright.consumeClick()) dev.triplea.addons.feature.Fullbright.toggle()
        }
    }

    fun keyName(mapping: KeyMapping): String = if (mapping.isUnbound) "None" else mapping.translatedKeyMessage.string

    /** Sets the key from a key press (Escape = unbind) and saves the game options. */
    fun bind(mapping: KeyMapping, event: KeyEvent?) {
        mapping.setKey(if (event == null) InputConstants.UNKNOWN else InputConstants.getKey(event))
        KeyMapping.resetMapping()
        Minecraft.getInstance().options.save()
    }
}
