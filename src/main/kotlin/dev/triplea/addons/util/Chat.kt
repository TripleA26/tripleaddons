package dev.triplea.addons.util

import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/** Local chat messages (only you see them) with the mod prefix. */
object Chat {

    /** Fancy [TA] tag: light-to-dark purple bold letters between dark gray brackets. */
    private const val PREFIX = "§8[§d§lT§5§lA§8] §8» "

    /**
     * Prefix for messages that go to party chat. Players cannot send color codes there, so the
     * "fancy" part has to be plain unicode symbols.
     */
    const val PARTY_PREFIX = "✦ [TA] »"

    fun info(message: String) = send("$PREFIX§7$message")
    fun success(message: String) = send("$PREFIX§a$message")
    fun error(message: String) = send("$PREFIX§c$message")

    /** Local message with the prefix but no forced color (the text brings its own). */
    fun line(text: String) = send("$PREFIX$text")

    /** Local message without prefix. */
    fun raw(text: String) = send(text)

    private fun send(text: String) {
        val mc = Minecraft.getInstance()
        // Always on the main client thread
        mc.execute { mc.player?.sendSystemMessage(Component.literal(text)) }
    }

    /** Something to click at the end of a message. It runs [command] (with its slash). */
    class Button(val text: String, val command: String, val hover: String)

    /** Local message that ends in things to click. */
    fun clickable(message: String, vararg buttons: Button) {
        val line = Component.literal("$PREFIX§7$message")
        buttons.forEachIndexed { i, b ->
            if (i > 0) line.append(" ")
            line.append(button(b))
        }
        val mc = Minecraft.getInstance()
        mc.execute { mc.player?.sendSystemMessage(line) }
    }

    /** Several lines together, with [hover] over all of them and things to click at the end of the first. */
    fun card(lines: List<String>, hover: String, buttons: List<Button>) {
        val over = HoverEvent.ShowText(Component.literal(hover))
        val card = Component.literal("")
        lines.forEachIndexed { i, text ->
            card.append(Component.literal(if (i == 0) "$PREFIX$text" else "\n   $text").withStyle { it.withHoverEvent(over) })
            if (i == 0) buttons.forEach { card.append(" ").append(button(it)) }
        }
        val mc = Minecraft.getInstance()
        mc.execute { mc.player?.sendSystemMessage(card) }
    }

    /** Several lines together, each with what shows over it. The buttons go at the end of the first. */
    fun table(rows: List<Pair<String, String>>, buttons: List<Button>) {
        val table = Component.literal("")
        rows.forEachIndexed { i, (text, hover) ->
            table.append(Component.literal(if (i == 0) "$PREFIX$text" else "\n   $text").withStyle { s ->
                if (hover.isEmpty()) s else s.withHoverEvent(HoverEvent.ShowText(Component.literal(hover)))
            })
            if (i == 0) buttons.forEach { table.append(" ").append(button(it)) }
        }
        val mc = Minecraft.getInstance()
        mc.execute { mc.player?.sendSystemMessage(table) }
    }

    private fun button(b: Button): Component = Component.literal(b.text).withStyle {
        it.withClickEvent(ClickEvent.RunCommand(b.command)).withHoverEvent(HoverEvent.ShowText(Component.literal(b.hover)))
    }

    /** Sends a command to the server (without the leading slash). */
    fun sendCommand(command: String) {
        Minecraft.getInstance().player?.connection?.sendCommand(command)
    }
}
