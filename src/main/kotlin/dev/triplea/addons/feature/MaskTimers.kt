/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/visual/MaskTimers.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.feature

import com.google.common.collect.LinkedHashMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.DungeonState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.component.DataComponents
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.item.component.ResolvableProfile
import java.util.UUID
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Cooldowns of the items that save your life: Bonzo's Mask, Spirit Mask and the Phoenix pet.
 *
 * Each item is a slot with its real icon (the
 * head skin is remembered once you have had the mask in your inventory), and the cooldown is drawn as a clock sweep
 * over the icon, like the ability bars of MOBAs and MMOs. When an item saves you, its slot turns gold and drains while
 * you are invincible; when the cooldown ends the slot flashes and a sound plays.
 *
 * Only reads your chat and your own inventory. Every timer is reset when you change world (leaving the dungeon).
 */
object MaskTimers {

    enum class Saver(
        val id: String,
        val label: String,
        val short: String,
        val color: Int,
        val cooldownMs: Long,
        val invulnMs: Long,
        val proc: Regex,
        val itemIds: List<String>,
    ) {
        BONZO(
            "bonzo", "Bonzo's Mask", "Bonzo", 0xFF5B8CFF.toInt(), 180_000, 3_000,
            Regex("^Your (?:⚚ )?Bonzo's Mask saved your life!$"), listOf("BONZO_MASK", "STARRED_BONZO_MASK"),
        ),
        SPIRIT(
            "spirit", "Spirit Mask", "Spirit", 0xFFE8ECF5.toInt(), 30_000, 3_000,
            Regex("^Second Wind Activated! Your (?:⚚ )?Spirit Mask saved your life!$"), listOf("SPIRIT_MASK", "STARRED_SPIRIT_MASK"),
        ),
        PHOENIX(
            "phoenix", "Phoenix", "Phoenix", 0xFFFF6A3D.toInt(), 60_000, 4_000,
            Regex("^Your Phoenix Pet saved you from certain death!$"), emptyList(),
        );

        /** When the cooldown ends / the invincibility ends (wall clock, ms). 0 = not running. */
        var readyAt = 0L
        var invulnUntil = 0L
        var procAt = 0L
        var cooldownTotal = cooldownMs
        /** Invincibility of the last proc (the Phoenix one depends on the pet level). */
        var invulnTotal = invulnMs
        /** When it became ready (for the flash). */
        var readyFlashAt = 0L

        fun remaining(now: Long) = max(0L, readyAt - now)
        fun invulnLeft(now: Long) = max(0L, invulnUntil - now)
        fun onCooldown(now: Long) = readyAt > now
    }

    private val COOLDOWN_LORE = Regex("^Cooldown: ([\\d.]+)s$")
    private val COLOR = Regex("§.")
    private val PET_SUMMON = Regex("^You summoned your (.+?)!$")
    private val PET_DESPAWN = Regex("^You despawned your (.+?)!$")
    private val AUTOPET = Regex("^Autopet equipped your \\[Lvl (\\d+)] (.+?)! VIEW RULE$")
    private val PHOENIX_LVL = Regex("\\[Lvl (\\d+)] (?:[^\\]]*\\] )?Phoenix")
    private val REKINDLE_SECONDS = Regex("for ([\\d.]+) seconds")

    /** Pet you have out, from the summon / Autopet messages (null = unknown or none). */
    private var currentPet: String? = null

    private val icons = HashMap<Saver, ItemStack>()
    private var scanTick = 0

    fun init() {
        HudManager.register(Slots)
        HudManager.register(Invincible)
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<TickEvent> { onTick(it.mc) }
        // Leaving the dungeon (or any lobby change) starts from zero, like the cooldowns do on Hypixel's side
        Events.on<WorldChangeEvent> { reset() }
        // Heads remembered from earlier sessions
        for (s in Saver.entries) AddonsConfig.data.maskHeadTextures[s.id]?.let { tex -> headStack(tex)?.let { icons[s] = it } }
    }

    private fun enabled() = AddonsConfig.data.maskTimers && (!AddonsConfig.data.maskTimersDungeonOnly || DungeonState.inDungeon)

    // ───────────────────────── Detection ─────────────────────────

    private fun onChat(text: String) {
        PET_SUMMON.matchEntire(text)?.let { currentPet = it.groupValues[1] }
        AUTOPET.matchEntire(text)?.let {
            currentPet = it.groupValues[2]
            if ("Phoenix" in it.groupValues[2]) it.groupValues[1].toIntOrNull()?.let { lvl -> learnPhoenixLevel(lvl) }
        }
        if (PET_DESPAWN.matches(text)) currentPet = null
        if (!AddonsConfig.data.maskTimers) return
        val s = Saver.entries.firstOrNull { it.proc.matches(text) } ?: return
        val now = System.currentTimeMillis()
        val cd = if (s.itemIds.isNotEmpty()) cooldownFromLore(head(), s) ?: s.cooldownMs else s.cooldownMs
        s.cooldownTotal = cd
        s.procAt = now
        s.readyAt = now + cd
        s.invulnTotal = invulnFor(s)
        s.invulnUntil = now + s.invulnTotal
        s.readyFlashAt = 0L
        if (AddonsConfig.data.maskProcSound && enabled()) {
            // Two layers: a deep "saved" hit and a bright tone on top, different for each so you know which one went
            val pitch = when (s) { Saver.BONZO -> 1.0f; Saver.SPIRIT -> 1.25f; Saver.PHOENIX -> 0.8f }
            val sm = Minecraft.getInstance().soundManager
            sm.play(SimpleSoundInstance.forUI(SoundEvents.TOTEM_USE, pitch, 0.55f))
            sm.play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_RESONATE, pitch * 1.4f, 0.9f))
        }
    }

    private fun onTick(mc: Minecraft) {
        val now = System.currentTimeMillis()
        for (s in Saver.entries) {
            if (s.readyAt != 0L && now >= s.readyAt) {
                s.readyAt = 0L
                s.readyFlashAt = now
                if (enabled() && AddonsConfig.data.maskReadySound) {
                    mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 1f))
                }
            }
        }
        if (++scanTick % 20 != 0) return
        val player = mc.player ?: return
        // Learn the icons: your own inventory, armor, and any open menu (wardrobe, /pets...)
        val stacks = ArrayList<ItemStack>()
        for (i in 0 until player.inventory.containerSize) stacks.add(player.inventory.getItem(i))
        stacks.add(player.getItemBySlot(EquipmentSlot.HEAD))
        (mc.gui.screen() as? AbstractContainerScreen<*>)?.menu?.slots?.forEach { stacks.add(it.item) }
        readPhoenixFromTab(mc)
        readPhoenixFromMenu(mc)
        for (stack in stacks) {
            if (stack.isEmpty) continue
            val saver = saverOf(stack) ?: continue
            if (icons.containsKey(saver) && AddonsConfig.data.maskHeadTextures.containsKey(saver.id)) continue
            icons[saver] = stack.copy()
            texture(stack)?.let {
                AddonsConfig.data.maskHeadTextures[saver.id] = it
                AddonsConfig.save()
            }
        }
    }

    // ───────────────────────── Phoenix level ─────────────────────────

    /**
     * Rekindle (Phoenix pet): immune for 2 s at level 1 up to 4 s at level 100, in a straight line. The exact value is read from the pet's lore in /pets when possible.
     */
    fun invulnFor(s: Saver): Long {
        if (s != Saver.PHOENIX) return s.invulnMs
        val learned = AddonsConfig.data.phoenixInvulnMs
        return if (learned in 1000..6000) learned.toLong() else s.invulnMs
    }

    private fun phoenixMsForLevel(level: Int): Int {
        val l = level.coerceIn(1, 100)
        return (2000 + 2000.0 * (l - 1) / 99.0).toInt()
    }

    private fun learnPhoenixLevel(level: Int) {
        if (level == AddonsConfig.data.phoenixLevel && AddonsConfig.data.phoenixInvulnMs > 0) return
        AddonsConfig.data.phoenixLevel = level
        AddonsConfig.data.phoenixInvulnMs = phoenixMsForLevel(level)
        AddonsConfig.save()
    }

    private fun learnPhoenixSeconds(seconds: Double, level: Int?) {
        val ms = (seconds * 1000).toInt()
        if (ms !in 1000..6000) return
        if (ms == AddonsConfig.data.phoenixInvulnMs && (level == null || level == AddonsConfig.data.phoenixLevel)) return
        AddonsConfig.data.phoenixInvulnMs = ms
        level?.let { AddonsConfig.data.phoenixLevel = it }
        AddonsConfig.save()
    }

    /** SkyBlock's tab list has a "Pet" widget: "[Lvl 87] Phoenix" while it is out. */
    private fun readPhoenixFromTab(mc: Minecraft) {
        val conn = mc.connection ?: return
        try {
            for (info in conn.onlinePlayers) {
                val t = info.tabListDisplayName?.string?.let { COLOR.replace(it, "") } ?: continue
                val m = PHOENIX_LVL.find(t) ?: continue
                m.groupValues[1].toIntOrNull()?.let { learnPhoenixLevel(it) }
                currentPet = "Phoenix"
                return
            }
        } catch (_: Exception) {
            // tab list changed while reading
        }
    }

    /** In /pets: the Phoenix you have out ("Click to despawn") says exactly how many seconds Rekindle lasts. */
    private fun readPhoenixFromMenu(mc: Minecraft) {
        val menu = (mc.gui.screen() as? AbstractContainerScreen<*>)?.menu ?: return
        val phoenixes = menu.slots.map { it.item }.filter { !it.isEmpty && saverOf(it) == Saver.PHOENIX && it.`is`(Items.PLAYER_HEAD) }
        if (phoenixes.isEmpty()) return
        fun lore(st: ItemStack) = st.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().map { COLOR.replace(it.string, "") }
        val active = phoenixes.firstOrNull { st -> lore(st).any { "despawn" in it.lowercase() } } ?: phoenixes.singleOrNull() ?: return
        val lines = lore(active)
        val start = lines.indexOfFirst { it.trim() == "Rekindle" }
        if (start < 0) return
        val secs = lines.drop(start).take(4).firstNotNullOfOrNull { REKINDLE_SECONDS.find(it)?.groupValues?.get(1)?.toDoubleOrNull() } ?: return
        val level = PHOENIX_LVL.find(COLOR.replace(active.hoverName.string, ""))?.groupValues?.get(1)?.toIntOrNull()
        learnPhoenixSeconds(secs, level)
    }

    private fun saverOf(stack: ItemStack): Saver? {
        val id = dev.triplea.addons.dungeon.RewardChests.skyblockId(stack)
        Saver.entries.firstOrNull { s -> s.itemIds.any { it == id } }?.let { return it }
        // Pets in the /pets menu are heads called "[Lvl 100] Phoenix"
        if (stack.`is`(Items.PLAYER_HEAD) && COLOR.replace(stack.hoverName.string, "").contains("] Phoenix")) return Saver.PHOENIX
        return null
    }

    private fun head(): ItemStack = Minecraft.getInstance().player?.getItemBySlot(EquipmentSlot.HEAD) ?: ItemStack.EMPTY

    private fun cooldownFromLore(stack: ItemStack, s: Saver): Long? {
        if (saverOf(stack) != s) return null
        return stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().firstNotNullOfOrNull { line ->
            COOLDOWN_LORE.matchEntire(COLOR.replace(line.string, "").trim())?.groupValues?.get(1)?.toDoubleOrNull()
        }?.let { (it * 1000).toLong() }
    }

    private fun worn(s: Saver): Boolean = when (s) {
        Saver.PHOENIX -> currentPet?.contains("Phoenix") == true
        else -> saverOf(head()) == s
    }

    // ───────────────────────── Head icons ─────────────────────────

    private fun texture(stack: ItemStack): String? = try {
        stack.get(DataComponents.PROFILE)?.partialProfile()?.properties()?.get("textures")?.firstOrNull()?.value()
    } catch (_: Throwable) { null }

    internal fun headStack(texture: String): ItemStack? = try {
        val props = LinkedHashMultimap.create<String, Property>()
        props.put("textures", Property("textures", texture))
        val profile = GameProfile(UUID.nameUUIDFromBytes(texture.toByteArray()), "tripleaddons", PropertyMap(props))
        ItemStack(Items.PLAYER_HEAD).also { it.set(DataComponents.PROFILE, ResolvableProfile.createResolved(profile)) }
    } catch (_: Throwable) { null }

    private fun icon(s: Saver): ItemStack = icons[s] ?: when (s) {
        Saver.BONZO -> ItemStack(Items.PLAYER_HEAD)
        Saver.SPIRIT -> ItemStack(Items.SKELETON_SKULL)
        Saver.PHOENIX -> ItemStack(Items.BLAZE_POWDER)
    }

    fun test() {
        val now = System.currentTimeMillis()
        Saver.entries.forEachIndexed { i, s ->
            s.cooldownTotal = if (i == 1) 8_000 else s.cooldownMs
            s.procAt = now
            s.readyAt = now + s.cooldownTotal
            s.invulnTotal = invulnFor(s)
            s.invulnUntil = if (i == 0) now + s.invulnTotal else 0L
        }
    }

    fun reset() = Saver.entries.forEach { it.readyAt = 0L; it.invulnUntil = 0L; it.readyFlashAt = 0L }

    // ───────────────────────── Drawing helpers ─────────────────────────

    private fun alpha(c: Int, a: Float) = ((((c ushr 24) and 0xFF) * a.coerceIn(0f, 1f)).toInt() shl 24) or (c and 0xFFFFFF)

    private fun timeText(ms: Long): String = when {
        ms >= 60_000 -> "${ms / 60_000}:${"%02d".format((ms / 1000) % 60)}"
        ms >= 10_000 -> "${ceil(ms / 1000.0).toInt()}"
        else -> "%.1f".format(ms / 1000.0)
    }

    /** 1px frame. */
    private fun frame(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, c: Int) {
        ctx.fill(x, y, x + w, y + 1, c)
        ctx.fill(x, y + h - 1, x + w, y + h, c)
        ctx.fill(x, y + 1, x + 1, y + h - 1, c)
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, c)
    }

    /**
     * Clock sweep: darkens the part of the square that is still on cooldown, going clockwise from 12 o'clock.
     * Drawn on a half-pixel grid (one row of runs at a time), so it looks smooth even at scale 1.
     */
    private fun sweep(ctx: GuiGraphicsExtractor, x: Int, y: Int, size: Int, done: Float, color: Int) {
        if (done >= 1f) return
        val n = size * 2
        val c = (n - 1) / 2f
        val doneAngle = done * 2f * PI.toFloat()
        ctx.pose().pushMatrix()
        ctx.pose().translate(x.toFloat(), y.toFloat())
        ctx.pose().scale(0.5f, 0.5f)
        for (row in 0 until n) {
            var start = -1
            for (col in 0..n) {
                val dark = col < n && run {
                    // angle from 12 o'clock, clockwise, 0..2π
                    var a = atan2((col - c), -(row - c))
                    if (a < 0) a += 2f * PI.toFloat()
                    a >= doneAngle
                }
                if (dark && start < 0) start = col
                if (!dark && start >= 0) {
                    ctx.fill(start, row, col, row + 1, color)
                    start = -1
                }
            }
        }
        ctx.pose().popMatrix()
    }

    // ───────────────────────── HUD: the slots ─────────────────────────

    private const val SLOT = 22
    private const val GAP = 3
    private const val FLASH_MS = 700L

    object Slots : HudElement("mask_timers", "Mask & pet timers", 0.36f, 0.86f) {

        private fun shown(example: Boolean): List<Saver> {
            if (example) return Saver.entries
            val now = System.currentTimeMillis()
            val d = AddonsConfig.data
            return Saver.entries.filter { s ->
                s.onCooldown(now) || s.invulnLeft(now) > 0 || now - s.readyFlashAt < FLASH_MS ||
                    (d.maskTimersAlways && (!d.maskTimersAlwaysBossOnly || DungeonState.inBoss) && (icons.containsKey(s) || worn(s)))
            }
        }

        override fun isEnabled() = AddonsConfig.data.maskTimers

        override fun shouldShow() = enabled() && shown(false).isNotEmpty()

        // The slots are drawn by hand; "lines" only says whether there is something and if it is the editor preview.
        override fun lines(example: Boolean): List<String> =
            if (example) listOf("example") else if (shown(false).isNotEmpty()) listOf("live") else emptyList()

        private fun size(count: Int): Pair<Int, Int> {
            val names = AddonsConfig.data.maskTimersNames
            val vertical = AddonsConfig.data.maskTimersVertical
            val cellW = if (names && vertical) SLOT + 4 + 42 else SLOT
            val cellH = if (names && !vertical) SLOT + 10 else SLOT
            return if (vertical) cellW to (count * cellH + (count - 1).coerceAtLeast(0) * GAP)
            else (count * cellW + (count - 1).coerceAtLeast(0) * GAP) to cellH
        }

        override fun bounds(lines: List<String>, screenW: Int, screenH: Int): FloatArray {
            val count = if (lines.firstOrNull() == "example") Saver.entries.size else max(1, shown(false).size)
            val (w, h) = size(count)
            val p = pos
            val left = p.px(screenW)
            val top = p.py(screenH)
            return floatArrayOf(left, top, left + w * p.scale, top + h * p.scale)
        }

        override fun draw(ctx: GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
            if (lines.isEmpty()) return
            val example = lines.first() == "example"
            val list = shown(example)
            if (list.isEmpty()) return
            val now = System.currentTimeMillis()
            val p = pos
            val b = bounds(lines, screenW, screenH)
            val d = AddonsConfig.data
            val vertical = d.maskTimersVertical
            val names = d.maskTimersNames
            val font = Minecraft.getInstance().font
            ctx.pose().pushMatrix()
            ctx.pose().translate(b[0], b[1])
            ctx.pose().scale(p.scale, p.scale)
            val cellW = if (names && vertical) SLOT + 4 + 42 else SLOT
            val cellH = if (names && !vertical) SLOT + 10 else SLOT

            data class Slot(val s: Saver, val x: Int, val y: Int, val rem: Long, val done: Float, val inv: Long, val invFrac: Float, val flash: Float)
            val slots = list.mapIndexed { i, s ->
                val x = if (vertical) 0 else i * (cellW + GAP)
                val y = if (vertical) i * (cellH + GAP) else 0
                if (example) {
                    when (s) {
                        Saver.BONZO -> Slot(s, x, y, 132_000, 0.27f, 1_900, 0.63f, 0f)
                        Saver.SPIRIT -> Slot(s, x, y, 7_400, 0.75f, 0, 0f, 0f)
                        Saver.PHOENIX -> Slot(s, x, y, 0, 1f, 0, 0f, 0f)
                    }
                } else {
                    val rem = s.remaining(now)
                    val done = if (rem <= 0) 1f else 1f - rem.toFloat() / s.cooldownTotal.coerceAtLeast(1)
                    val inv = s.invulnLeft(now)
                    val flashAge = now - s.readyFlashAt
                    val flash = if (s.readyFlashAt > 0 && flashAge < FLASH_MS) 1f - flashAge.toFloat() / FLASH_MS else 0f
                    Slot(s, x, y, rem, done, inv, inv.toFloat() / s.invulnTotal, flash)
                }
            }

            // 1) Plates and icons
            for (sl in slots) {
                ctx.fill(sl.x, sl.y, sl.x + SLOT, sl.y + SLOT, 0xC0101116.toInt())
                ctx.item(icon(sl.s), sl.x + 3, sl.y + 3)
            }
            // Items are drawn in their own layer; everything after this goes on top of them
            ctx.nextStratum()

            for (sl in slots) {
                val s = sl.s
                val x = sl.x
                val y = sl.y
                val ready = sl.rem <= 0
                // Cooldown sweep over the icon
                if (!ready) sweep(ctx, x + 2, y + 2, SLOT - 4, sl.done, 0xB4000000.toInt())
                // Frame: gold while invincible (pulsing), item color when worn, faint otherwise
                val isWorn = example && s == Saver.BONZO || !example && worn(s)
                val frameColor = when {
                    sl.inv > 0 -> {
                        val pulse = 0.65f + 0.35f * sin(now / 90.0).toFloat()
                        alpha(0xFFFFC23D.toInt(), pulse)
                    }
                    isWorn -> s.color
                    ready -> 0x60FFFFFF
                    else -> 0x38FFFFFF
                }
                frame(ctx, x, y, SLOT, SLOT, frameColor)
                // Thin progress line in the item's color along the bottom
                if (!ready) {
                    val barW = ((SLOT - 2) * sl.done).toInt()
                    ctx.fill(x + 1, y + SLOT - 2, x + 1 + barW, y + SLOT - 1, alpha(s.color, 0.9f))
                }
                // Invincibility: a gold bar that drains along the top
                if (sl.inv > 0) {
                    val w = ((SLOT - 2) * sl.invFrac.coerceIn(0f, 1f)).toInt()
                    ctx.fill(x + 1, y + 1, x + 1 + w, y + 3, 0xFFFFC23D.toInt())
                }
                // Ready flash: the slot lights up and a ring opens around it
                if (sl.flash > 0f) {
                    ctx.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, alpha(0xFFFFFFFF.toInt(), sl.flash * 0.45f))
                    val grow = ((1f - sl.flash) * 5f).toInt()
                    frame(ctx, x - grow, y - grow, SLOT + grow * 2, SLOT + grow * 2, alpha(s.color, sl.flash))
                }
                // Time in the middle of the icon
                if (!ready || sl.inv > 0) {
                    val t = if (sl.inv > 0) timeText(sl.inv) else timeText(sl.rem)
                    val col = when {
                        sl.inv > 0 -> 0xFFFFC23D.toInt()
                        sl.rem < 5_000 -> 0xFFFFE066.toInt()
                        else -> 0xFFFFFFFF.toInt()
                    }
                    ctx.text(font, t, x + (SLOT - font.width(t)) / 2 + 1, y + (SLOT - 8) / 2 + 1, col, true)
                }
                // Names
                if (names) {
                    val label = s.short
                    val col = if (ready) 0xFF9AA0AC.toInt() else s.color
                    if (vertical) {
                        ctx.text(font, label, x + SLOT + 4, y + 3, col, true)
                        val sub = when {
                            sl.inv > 0 -> "invincible"
                            ready -> "ready"
                            else -> timeText(sl.rem) + "s"
                        }
                        ctx.text(font, sub, x + SLOT + 4, y + 12, 0xFF6E7380.toInt(), true)
                    } else {
                        ctx.pose().pushMatrix()
                        ctx.pose().translate(x + SLOT / 2f, y + SLOT + 2f)
                        ctx.pose().scale(0.75f, 0.75f)
                        ctx.text(font, label, -font.width(label) / 2, 0, col, true)
                        ctx.pose().popMatrix()
                    }
                }
            }
            ctx.pose().popMatrix()
        }
    }

    // ───────────────────────── HUD: invincibility ─────────────────────────

    /** Big centered line while an item keeps you alive: "Bonzo's Mask 2.4s" with a bar that drains. */
    object Invincible : HudElement("mask_invincible", "Invincibility timer", 0.5f, 0.56f) {

        private fun active(now: Long) = Saver.entries.filter { it.invulnLeft(now) > 0 }.maxByOrNull { it.invulnLeft(now) }

        override fun isEnabled() = AddonsConfig.data.maskTimers && AddonsConfig.data.maskInvulnHud

        override fun shouldShow() = enabled() && AddonsConfig.data.maskInvulnHud && active(System.currentTimeMillis()) != null

        override fun lines(example: Boolean): List<String> =
            if (example) listOf("example") else if (active(System.currentTimeMillis()) != null) listOf("live") else emptyList()

        private const val W = 92
        private const val H = 15

        override fun bounds(lines: List<String>, screenW: Int, screenH: Int): FloatArray {
            val p = pos
            // x is the center, like the vanilla titles
            val cx = p.px(screenW)
            val top = p.py(screenH)
            return floatArrayOf(cx - W * p.scale / 2f, top, cx + W * p.scale / 2f, top + H * p.scale)
        }

        // The saved point is the center, so the editor's top-left corner is moved by half the width
        override fun moveTo(left: Float, top: Float, screenW: Int, screenH: Int) =
            pos.place(left + W * pos.scale / 2f, top, screenW, screenH)

        override fun draw(ctx: GuiGraphicsExtractor, lines: List<String>, screenW: Int, screenH: Int) {
            if (lines.isEmpty()) return
            val now = System.currentTimeMillis()
            val example = lines.first() == "example"
            val s = if (example) Saver.BONZO else active(now) ?: return
            val left = if (example) 1_900L else s.invulnLeft(now)
            val frac = (left.toFloat() / s.invulnTotal).coerceIn(0f, 1f)
            val font = Minecraft.getInstance().font
            val b = bounds(lines, screenW, screenH)
            val p = pos
            // Pops in a little when it starts
            val age = if (example) 1000L else now - s.procAt
            val pop = if (age < 160) 1f + 0.25f * (1f - age / 160f) else 1f
            ctx.pose().pushMatrix()
            ctx.pose().translate((b[0] + b[2]) / 2f, b[1])
            ctx.pose().scale(p.scale * pop, p.scale * pop)
            val name = s.label
            val time = "%.1fs".format(left / 1000.0)
            val tw = font.width(name) + 5 + font.width(time)
            ctx.text(font, name, -tw / 2, 0, s.color, true)
            ctx.text(font, time, -tw / 2 + font.width(name) + 5, 0, if (left < 1000) 0xFFFF6A5C.toInt() else 0xFFFFC23D.toInt(), true)
            // Bar
            val bw = W - 12
            val bx = -bw / 2
            ctx.fill(bx, 11, bx + bw, 13, 0x90000000.toInt())
            ctx.fill(bx, 11, bx + (bw * frac).toInt(), 13, 0xFFFFC23D.toInt())
            ctx.pose().popMatrix()
        }
    }
}
