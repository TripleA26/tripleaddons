/*
 * Platform check from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/devices/I4Helper.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.ChatEvents
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.Popup
import net.minecraft.client.Minecraft
import kotlin.math.abs

/**
 * Popup on screen + a line in your own chat (nothing goes to the party) when somebody completes the I4 device.
 *
 * The popup texts are yours: i4AlertTitle / i4AlertSubtitle in the config (or the GUI, Dungeon tab).
 * `{name}` is replaced by who finished it and `&a`, `&l`... work as color / style codes.
 * Where it appears and how big it is: /ta hud.
 *
 * Hypixel only says "Name completed a device! (1/2)" without naming the device, so the I4 is recognised by where the player is standing: the I4 platform (around x 63.5, y 127, z 35.5).
 * The player has to be loaded on your client at that moment (they are in the same room, so normally yes).
 */
object I4Alert {

    private val deviceDone = Regex("^(.+) completed a device! \\((\\d+)/(\\d+)\\)$")

    fun init() {
        ChatEvents.onLine { onChat(it) }
    }

    /** Title text with `{name}` and `&` codes resolved. */
    fun title(name: String) = format(AddonsConfig.data.i4AlertTitle, name)

    fun subtitle(name: String) = format(AddonsConfig.data.i4AlertSubtitle, name)

    private fun format(text: String, name: String) =
        text.replace("{name}", name, ignoreCase = true).replace('&', '§')

    /** Who finished a device, if that is what the line says. */
    fun finisher(line: String): String? = deviceDone.matchEntire(line)?.groupValues?.get(1)?.substringAfterLast(' ')

    private fun onChat(plain: String) {
        if (!AddonsConfig.data.i4Alert || !DungeonState.inDungeon) return
        val name = finisher(plain) ?: return

        val level = Minecraft.getInstance().level ?: return
        val player = level.players().firstOrNull { it.name.string.equals(name, ignoreCase = true) } ?: return
        if (!onI4Platform(player.x, player.y, player.z)) return

        announce(name)
    }

    // The platform is x 62..65, z 34..37, y 127; a bit wider here so a step doesn't break it
    fun onI4Platform(x: Double, y: Double, z: Double) =
        abs(y - 127.0) < 1.5 && x in 61.0..66.0 && z in 33.0..38.0

    private fun announce(name: String) {
        Popup.show(title(name), subtitle(name))
        Chat.success("I4 completed by §f$name§a!")
    }

    /** /ta i4 */
    fun test() = announce("Steve")
}
