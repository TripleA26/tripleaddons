package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.skyblockId
import dev.triplea.addons.dungeon.RagnarockClock
import dev.triplea.addons.dungeon.RagnarockClock.Step
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.CommandQueue
import dev.triplea.addons.util.ServerClock
import dev.triplea.addons.util.stripCodes
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.world.item.component.ItemLore
import java.util.Locale
import kotlin.math.abs

/** The Strength your Ragnarock gives, from the stats of the one in your hand, and how long it lasts. */
object Ragnarock : HudElement("ragnarock", "Ragnarock", 0.5f, 0.64f) {

    private const val HOWL_PITCH = 1.4920635f

    private val d get() = AddonsConfig.data
    private val clock = RagnarockClock()
    private var last = "nothing yet"

    fun init() {
        HudManager.register(this)
        Events.on<WorldChangeEvent> { clock.reset() }
    }

    private fun held(): RagnarockClock.Weapon? {
        val stack = Minecraft.getInstance().player?.mainHandItem ?: return null
        if (stack.isEmpty || stack.skyblockId() != "RAGNAROCK_AXE") return null
        return RagnarockClock.weapon(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().map { it.string.stripCodes() })
    }

    /** The texts of the server, before any other mod can hide or change them. */
    @JvmStatic
    fun onText(message: Component, actionBar: Boolean) {
        if (!Minecraft.getInstance().isSameThread) return
        val text = message.string.stripCodes()
        val now = ServerClock.time()
        started(if (actionBar) clock.bar(text, now, held()) else clock.chat(text.trim(), now), if (actionBar) "action bar" else "chat")
    }

    @JvmStatic
    fun onSound(p: ClientboundSoundPacket) {
        if (!Minecraft.getInstance().isSameThread || abs(p.pitch - HOWL_PITCH) > 0.0005f) return
        if ("wolf" !in p.sound.value().location.path) return
        started(clock.howl(ServerClock.time(), held()), "sound")
    }

    private fun started(step: Step?, from: String) {
        if (step == null) return
        val gained = clock.weapon?.gained ?: 0
        last = "$step by the $from, +$gained strength"
        println("[TripleAddons] ragnarock: $last")
        if (step != Step.ACTIVE || !d.ragnarock) return
        if (d.ragnarockChat) Chat.info("Ragnarock: §c+$gained Strength")
        if (d.ragnarockParty) CommandQueue.add("pc Ragnarock: +$gained Strength")
    }

    override val centerAnchored: Boolean get() = true
    override fun isEnabled() = d.ragnarock && d.ragnarockHud
    override fun shouldShow() = isEnabled() && lines(false).isNotEmpty()

    override fun lines(example: Boolean): List<String> {
        if (example) return listOf("§c+450 Strength §f8.4s")
        val now = ServerClock.time()
        val gained = clock.weapon?.gained ?: 0
        return when (clock.step(now)) {
            Step.CASTING -> listOf("§7Casting §f${secs(clock.left(now))} §c+$gained Strength")
            Step.ACTIVE -> listOf("§c+$gained Strength §f${secs(clock.left(now))}")
            Step.CANCELLED -> listOf("§cRagnarock cancelled")
            null -> if (d.ragnarockHeld) held()?.let { listOf("§7Ragnarock §c+${it.gained} Strength") } ?: emptyList() else emptyList()
        }
    }

    private fun secs(ticks: Double) = String.format(Locale.ROOT, "%.1fs", ticks / 20)

    /** `/ta rag` */
    fun debug(): List<String> {
        val stack = Minecraft.getInstance().player?.mainHandItem ?: return listOf("No world loaded.")
        val weapon = held()
        return listOf(
            "Ragnarock: on=${d.ragnarock} item=\"${stack.skyblockId()}\" strength=${weapon?.strength} x${weapon?.times} = +${weapon?.gained}",
            "now=${clock.step(ServerClock.time())} last: $last",
        )
    }
}
