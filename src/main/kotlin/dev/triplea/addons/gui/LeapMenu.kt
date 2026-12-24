package dev.triplea.addons.gui

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.map.DungeonMap
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.feature.DungeonMapHud
import dev.triplea.addons.util.CommandQueue
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.InputCompat
import dev.triplea.addons.util.stripCodes
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.resources.DefaultPlayerSkin
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.PlayerModelType
import net.minecraft.world.entity.player.PlayerSkin
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.Items
import org.joml.Matrix3x2f
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The Spirit Leap menu: four corners cut by one diagonal, each class always in the same corner. The real menu stays
 * open underneath: one click or key press of yours is one click on that head.
 */
object LeapMenu {

    val CLASSES = listOf("Archer", "Berserk", "Healer", "Mage", "Tank")

    private class Mate(val name: String, val clazz: String?, val level: String, val slot: Int, val dead: Boolean, val place: String)

    private const val FILL_MS = 1_200L
    private const val LOCK_MS = 400L
    private const val SLANT = 0.16f
    private const val GAP = 3
    private const val WAIST = 20
    /** Around the middle, where the mouse is when the menu opens, a click does nothing. */
    private const val DEAD = 5

    private val titles = setOf("Spirit Leap", "Teleport to Player")
    private val headName = Regex("^(?:\\[[^]]+] )?(\\w{1,16})$")
    private val teleported = Regex("^You have teleported to (\\w{1,16})!$")

    private val d get() = AddonsConfig.data
    private val font get() = Minecraft.getInstance().font

    private var container = -1
    private var since = 0L
    private var lastClick = 0L
    private var mates: List<Mate?> = emptyList()
    private var failed = false

    /** Hotbar keys that were already down when the menu opened: they only count after you let them go. */
    private val held = BooleanArray(9)

    fun init() {
        Events.on<TickEvent> { e ->
            if (e.mc.gui.screen() == null) e.mc.options.keyHotbarSlots.forEachIndexed { i, k -> held[i] = k.isDown }
        }
        Events.on<ChatEvent> { e ->
            if (!d.leapMessage || !DungeonState.inDungeon) return@on
            val name = teleported.matchEntire(e.text)?.groupValues?.get(1) ?: return@on
            val text = d.leapMessageText.trim()
            if (text.isNotEmpty()) CommandQueue.add("pc " + text.replace("{name}", name).replace("{class}", DungeonRun.classOf(name) ?: "?"))
        }
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is ContainerScreen || !isLeap(screen)) return@register
            ScreenMouseEvents.allowMouseClick(screen).register { s, click ->
                if (!replaces(s)) return@register true
                val key = Minecraft.getInstance().options.keyHotbarSlots.indexOfFirst { it.matchesMouse(click) }
                when {
                    click.button() == InputCompat.MOUSE_BUTTON_LEFT -> leap(cornerAt(s, click.x, click.y))
                    key in 0..3 && d.leapKeys -> leap(key)
                }
                false
            }
            ScreenMouseEvents.allowMouseRelease(screen).register { s, _ -> !replaces(s) }
            ScreenMouseEvents.allowMouseDrag(screen).register { s, _, _, _ -> !replaces(s) }
            ScreenKeyboardEvents.allowKeyPress(screen).register { s, event ->
                val key = Minecraft.getInstance().options.keyHotbarSlots.indexOfFirst { it.matches(event) }
                if (key < 0 || !replaces(s)) return@register true
                if (!held[key] && d.leapKeys) { held[key] = true; leap(key) }
                false
            }
            ScreenKeyboardEvents.allowKeyRelease(screen).register { _, event ->
                Minecraft.getInstance().options.keyHotbarSlots.forEachIndexed { i, k -> if (k.matches(event)) held[i] = false }
                true
            }
        }
    }

    private fun isLeap(screen: Screen) = screen.title.string.stripCodes().trim() in titles

    // ───────────────────────── Teammates ─────────────────────────

    /** Our menu is drawn for this screen. Without heads after a moment, the vanilla one stays. */
    @JvmStatic
    fun replaces(screen: Screen): Boolean {
        if (!d.leapMenu || failed || screen !is ContainerScreen || !isLeap(screen)) return false
        return try {
            val now = System.currentTimeMillis()
            if (screen.menu.containerId != container) {
                container = screen.menu.containerId
                since = now
                lastClick = 0L
            }
            mates = read(screen)
            mates.any { it != null && it.slot >= 0 } || now - since < FILL_MS
        } catch (t: Throwable) {
            fail(t)
            false
        }
    }

    private fun fail(t: Throwable) {
        failed = true
        System.err.println("[TripleAddons] Leap menu turned off because it failed: $t")
    }

    private fun read(screen: ContainerScreen): List<Mate?> {
        val slots = LinkedHashMap<String, Int>()
        for (slot in screen.menu.slots) {
            if (slot.container is Inventory || !slot.item.`is`(Items.PLAYER_HEAD)) continue
            val name = headName.matchEntire(slot.item.hoverName.string.stripCodes().trim())?.groupValues?.get(1) ?: continue
            slots.putIfAbsent(name, slot.index)
        }
        // Teammates without a head (dead, or not sent yet) keep their corner, so nobody else moves
        val tab = DungeonRun.tabTeammates()
        return arrange((slots.keys + tab.keys).map { name ->
            val dead = tab[name] == false
            Mate(name, DungeonRun.classOf(name), DungeonRun.levelOf(name), if (dead) -1 else slots[name] ?: -1, dead, if (dead) "" else placeOf(name))
        })
    }

    private fun arrange(list: List<Mate>): List<Mate?> {
        val sorted = list.sortedBy { it.name.lowercase() }
        return corners(sorted.map { it.clazz }, d.leapCorners).map { i -> i?.let { sorted[it] } }
    }

    /**
     * Who goes in each corner (top left, top right, bottom left, bottom right), as a position in [classes]. Everyone
     * goes to the corner of their class; whoever is left (the fifth class, or a repeated one) takes the free corners.
     */
    internal fun corners(classes: List<String?>, order: List<String>): List<Int?> {
        val out = arrayOfNulls<Int>(4)
        val left = ArrayList<Int>()
        for (i in classes.indices.sortedBy { order.indexOf(classes[it]).let { n -> if (n < 0) 9 else n } }) {
            val corner = order.indexOf(classes[i])
            if (corner in 0..3 && out[corner] == null) out[corner] = i else left.add(i)
        }
        for (c in out.indices) if (out[c] == null) out[c] = left.removeFirstOrNull()
        return out.toList()
    }

    /** The room they are in, from the dungeon map. In the boss, how far they are. */
    private fun placeOf(name: String): String {
        val mc = Minecraft.getInstance()
        val me = mc.player ?: return ""
        val loaded = mc.level?.players()?.firstOrNull { it.name.string == name }
        if (DungeonState.inBoss) {
            if (loaded == null) return ""
            val dx = loaded.x - me.x; val dy = loaded.y - me.y; val dz = loaded.z - me.z
            return "${sqrt(dx * dx + dy * dy + dz * dz).roundToInt()} blocks away"
        }
        val marker = DungeonMap.mapMarkers.firstOrNull { it.name == name }
        val x = loaded?.x ?: marker?.x ?: return ""
        val z = loaded?.z ?: marker?.z ?: return ""
        val room = DungeonMap.roomKeyAt(x, z)?.let { DungeonMap.rooms[it] } ?: return ""
        return room.data?.name ?: ""
    }

    private fun leap(index: Int) {
        val mate = mates.getOrNull(index) ?: return
        val mc = Minecraft.getInstance()
        val screen = mc.gui.screen() as? ContainerScreen ?: return
        val player = mc.player ?: return
        val now = System.currentTimeMillis()
        if (mate.slot < 0 || now - lastClick < LOCK_MS) return
        lastClick = now
        mc.gameMode?.handleContainerInput(screen.menu.containerId, mate.slot, 0, ContainerInput.PICKUP, player)
    }

    // ───────────────────────── Drawing ─────────────────────────

    private var k = 1f
    /** The middle of the menu. */
    private var bx = 0
    private var by = 0
    private var cw = 0
    private var ch = 0

    private fun layout(screenW: Int, screenH: Int) {
        val game = Minecraft.getInstance().window.guiScale.toFloat()
        k = if (d.guiSize <= 0 || game <= 0f) 1f else d.guiSize / game
        k *= d.leapSize.coerceIn(60, 160) / 100f
        val vw = (screenW / k).toInt()
        val vh = (screenH / k).toInt()
        ch = min(100, (vh - 12 - GAP) / 2)
        cw = min(204, (vw - 12 - GAP - ((ch * 2 + GAP) * SLANT).toInt()) / 2)
        bx = vw / 2
        by = vh / 2
    }

    /** The corner at this point. They reach the edges of the screen, so a fast flick always counts. -1 = the middle. */
    private fun cornerAt(screen: Screen, x: Double, y: Double): Int {
        layout(screen.width, screen.height)
        val my = y / k - by
        val mx = x / k - bx + my * SLANT
        if (abs(mx) < DEAD && abs(my) < DEAD) return -1
        return (if (my < 0) 0 else 2) + (if (mx < 0) 0 else 1)
    }

    @JvmStatic
    fun draw(screen: Screen, ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int): Boolean {
        if (!replaces(screen)) return false
        try {
            paint(ctx, mates, screen, mouseX, mouseY, System.currentTimeMillis() - lastClick < LOCK_MS)
        } catch (t: Throwable) {
            fail(t)
        }
        return true
    }

    private fun paint(ctx: GuiGraphicsExtractor, list: List<Mate?>, screen: Screen, mouseX: Int, mouseY: Int, clicked: Boolean) {
        val over = cornerAt(screen, mouseX.toDouble(), mouseY.toDouble())
        ctx.pose().pushMatrix()
        try {
            ctx.pose().scale(k, k)
            list.forEachIndexed { i, m -> if (m != null) corner(ctx, m, i, i == over && m.slot >= 0 && !clicked) }
        } finally {
            ctx.pose().popMatrix()
        }
    }

    private fun corner(ctx: GuiGraphicsExtractor, m: Mate, index: Int, lit: Boolean) {
        val right = index % 2 == 1
        val x = if (right) bx + (GAP + 1) / 2 else bx - GAP / 2 - cw
        val y = if (index > 1) by + (GAP + 1) / 2 else by - GAP / 2 - ch
        val bottom = y + ch
        val band = bottom - 40
        val color = if (m.dead) 0x6A6D75 else DungeonMapHud.classColor(m.clazz) and 0xFFFFFF

        // Slanted shapes: x moves with the height
        ctx.pose().pushMatrix()
        ctx.pose().mul(slant())
        ctx.fill(x, y, x + cw, band, 0xEE000000.toInt() or mix(0x101116, color, if (lit) 0.42f else if (m.dead) 0.04f else 0.15f))
        ctx.fill(x, band, x + cw, bottom, (if (m.dead) 0xEE000000.toInt() else 0xFF000000.toInt()) or if (m.dead) 0x26282E else if (lit) mix(color, 0xFFFFFF, 0.18f) else color)
        ctx.pose().popMatrix()

        // From the waist up, on the outer side
        val px = ((ch - 8) / WAIST).coerceIn(1, 5)
        val bodyX = (if (right) x + cw - 16 * px - 16 else x + 16) + lean(bottom - ch / 2)
        body(ctx, skinOf(m.name), bodyX, bottom - WAIST * px, px)
        if (m.dead) {
            ctx.pose().pushMatrix()
            ctx.pose().mul(slant())
            ctx.fill(x, y, x + cw, bottom, 0xA4181A1F.toInt())
            ctx.pose().popMatrix()
        }

        // Next to the body, dark or light so it can be read on the class color
        val luma = ((color shr 16 and 0xFF) * 299 + (color shr 8 and 0xFF) * 587 + (color and 0xFF) * 114) / 1000
        val ink = if (m.dead) 0xFF9A9DA6.toInt() else if (luma < 95) 0xFFF4F4F6.toInt() else 0xFF111216.toInt()
        val room = cw - 16 * px - 38
        fun line(t: String, at: Int, c: Int, zoom: Float) {
            val from = if (right) bodyX - 8 - (font.width(t) * zoom).toInt() else bodyX + 16 * px + 8
            text(ctx, t, from, at, c, zoom)
        }
        val zoom = if (font.width(m.name) * 1.5f <= room) 1.5f else min(1f, room / font.width(m.name).toFloat())
        line(m.name, band + (if (zoom > 1f) 5 else 8), ink, zoom)
        line(if (m.dead) "Dead" else listOfNotNull(m.clazz ?: "?", number(m.level)).joinToString(" "), band + 19, ink, 1f)
        if (m.place.isNotEmpty()) line(ProfitArt.fit(m.place, room), band + 29, 0xC0000000.toInt() or (ink and 0xFFFFFF), 1f)

        if (d.leapKeys && !m.dead) {
            val key = Minecraft.getInstance().options.keyHotbarSlots[index].translatedKeyMessage.string.take(3).uppercase()
            val at = (if (right) x + 8 else x + cw - 8 - font.width(key)) + lean(y + 11)
            text(ctx, key, at, y + 7, 0xFF000000.toInt() or if (lit) 0xFFFFFF else mix(color, 0xFFFFFF, 0.35f), 1f)
        }
    }

    private fun slant() = Matrix3x2f(1f, 0f, -SLANT, 1f, SLANT * by, 0f)

    /** How far the slant moves things at this height. */
    private fun lean(y: Int) = ((by - y) * SLANT).roundToInt()

    private fun text(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int, zoom: Float) {
        ctx.pose().pushMatrix()
        ctx.pose().translate(x.toFloat(), y.toFloat())
        ctx.pose().scale(zoom, zoom)
        ctx.text(font, t, 0, 0, color, false)
        ctx.pose().popMatrix()
    }

    private fun skinOf(name: String): PlayerSkin =
        Minecraft.getInstance().connection?.getPlayerInfo(name)?.skin
            ?: DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(name.toByteArray()))

    /** The front of a player skin down to the waist, 16x20 pixels of [s] size. */
    private fun body(ctx: GuiGraphicsExtractor, skin: PlayerSkin, x: Int, y: Int, s: Int) {
        val tex = skin.body().texturePath()
        val arm = if (skin.model() == PlayerModelType.SLIM) 3 else 4
        fun part(u: Int, v: Int, w: Int, h: Int, dx: Int, dy: Int) =
            ctx.blit(tex, x + dx * s, y + dy * s, x + (dx + w) * s, y + (dy + h) * s, u / 64f, (u + w) / 64f, v / 64f, (v + h) / 64f)
        // Skin first, then the second layer (hat, jacket, sleeves)
        for (over in 0..1) {
            part(20, if (over == 0) 20 else 36, 8, 12, 4, 8)
            part(44, if (over == 0) 20 else 36, arm, 12, 4 - arm, 8)
            part(if (over == 0) 36 else 52, 52, arm, 12, 12, 8)
            part(if (over == 0) 8 else 40, 8, 8, 8, 4, 0)
        }
    }

    private val roman = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50)

    /** "XLII" -> "42". */
    internal fun number(level: String): String? {
        if (level.isEmpty() || level.any { it !in roman }) return level.ifEmpty { null }
        val n = level.map { roman.getValue(it) }
        return n.indices.sumOf { i -> if (i + 1 < n.size && n[i] < n[i + 1]) -n[i] else n[i] }.toString()
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 0xFF) + (((b shr s) and 0xFF) - ((a shr s) and 0xFF)) * t).roundToInt().coerceIn(0, 255) shl s
        return ch(16) or ch(8) or ch(0)
    }

    // ───────────────────────── Preview ─────────────────────────

    /** Changes the class of a corner (4 = the one that takes yours), swapping it with the other one. */
    fun step(index: Int, dir: Int) {
        val order = d.leapCorners
        val now = CLASSES.indexOf(order[index])
        val next = CLASSES[(now + dir + CLASSES.size) % CLASSES.size]
        val other = order.indexOf(next)
        order[other] = order[index]
        order[index] = next
    }

    /** The menu with a made-up party, from /ta. */
    class Preview(private val back: Screen?) : Screen(Component.literal("Leap menu")) {
        private val party = listOf(
            Mate("Healer", "Healer", "L", 0, false, "Blood"),
            Mate("Mage", "Mage", "XLII", 0, false, "Trap"),
            Mate("Berserk", "Berserk", "XXXVIII", 0, false, ""),
            Mate("Archer", "Archer", "L", -1, true, ""),
        )

        override fun isPauseScreen() = false
        override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float) {}
        override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) =
            paint(context, arrange(party), this, mouseX, mouseY, false)

        override fun onClose() = Minecraft.getInstance().gui.setScreen(back)
    }
}
