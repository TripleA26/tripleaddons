package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.SectionGates
import dev.triplea.addons.dungeon.SimonSays
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.render.BossMarks
import dev.triplea.addons.render.WorldShapes
import dev.triplea.addons.util.ColorUtil
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.Popup
import dev.triplea.addons.util.ServerClock
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.fabricmc.fabric.api.event.player.AttackBlockCallback
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** F7 / M7 terminals, Simon Says: marks the buttons in order. It only shows them, the clicks are all yours. */
object SimonSaysSolver {

    private const val WALL_X = 111
    private const val BUTTON_X = 110
    private const val LOW_Y = 120
    private const val LOW_Z = 92
    private val START = BlockPos(BUTTON_X, 121, 91)
    private val CENTER = Vec3(110.5, 122.0, 94.0)
    private const val SEEN_FROM = 40.0
    private const val PLAYING_FROM = 6.0

    private val d get() = AddonsConfig.data
    private val game = SimonSays()
    private var broken = false

    fun init() {
        Events.on<WorldChangeEvent> { game.reset() }
        Events.on<RunEndEvent> { game.reset() }
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<TickEvent> {
            if (!game.broke(ServerClock.time())) return@on
            log("broke")
            if (d.simonSays && d.simonBroke && here()) Popup.show("§c§lSS BROKE", "§7Start it again", 1500)
        }
        UseBlockCallback.EVENT.register { _, level, _, hit -> onClick(level, hit.blockPos); InteractionResult.PASS }
        AttackBlockCallback.EVENT.register { _, level, _, pos, _ -> onClick(level, pos); InteractionResult.PASS }
        BossMarks.labels(::numbers)
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (!broken) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] Simon Says solver disabled because drawing it failed: $t")
            }
        }
    }

    private fun here() = DungeonState.inDungeon && DungeonState.floor == 7 && DungeonState.inBoss

    private fun place(pos: BlockPos): Int? {
        val y = pos.y - LOW_Y
        val z = pos.z - LOW_Z
        return if (y in 0..3 && z in 0..3) y * 4 + z else null
    }

    private fun button(place: Int) = BlockPos(BUTTON_X, LOW_Y + place / 4, LOW_Z + place % 4)

    private fun onChat(line: String) {
        if (line == SectionGates.START || line == SectionGates.END) return game.reset()
        // The server doesn't say which device it was: it's this one if the player is next to it
        val name = I4Alert.finisher(line) ?: return
        val player = Minecraft.getInstance().level?.players()?.firstOrNull { it.name.string.equals(name, ignoreCase = true) } ?: return
        if (here() && player.position().distanceTo(CENTER) < PLAYING_FROM) game.reset()
    }

    private fun onClick(level: Level, pos: BlockPos) {
        if (!level.isClientSide || pos.x != BUTTON_X || !here()) return
        if (pos == START) {
            log("start, you")
            return game.start(ServerClock.time())
        }
        val place = place(pos) ?: return
        if (level.getBlockState(pos).block !is ButtonBlock) return
        log("you pressed $place")
        game.clicked(place)
    }

    /** Called from MixinClientLevel, before the block changes. */
    @JvmStatic
    fun onBlockUpdate(pos: BlockPos, state: BlockState) {
        if (pos.x != WALL_X && pos.x != BUTTON_X || !Minecraft.getInstance().isSameThread || !here()) return
        if (pos == START && state.block is ButtonBlock && state.getValue(ButtonBlock.POWERED)) {
            log("start, server")
            return game.start(ServerClock.time())
        }
        val place = place(pos) ?: return
        if (pos.x == WALL_X) {
            if (state.block !== Blocks.SEA_LANTERN) return
            game.lantern(place, d.simonSkip)
            log("lantern $place")
            return
        }
        if (state.block is ButtonBlock) {
            val before = game.ready
            game.buttons(true, ServerClock.time())
            if (game.ready && !before) log("buttons, order ${game.order}${if (game.skippedStart) ", skipped start" else ""}")
            if (state.getValue(ButtonBlock.POWERED)) {
                log("$place went in")
                game.wentIn(place)
            }
        } else if (state.isAir) game.buttons(false, ServerClock.time())
    }

    /** Written to the game log, to check the order of things in a real run. */
    private fun log(line: String) = println("[TripleAddons] simon says: tick ${ServerClock.time().toInt()}: $line")

    private fun left(): List<Int> {
        if (!d.simonSays || !here()) return emptyList()
        val me = Minecraft.getInstance().player ?: return emptyList()
        return if (me.position().distanceTo(CENTER) < SEEN_FROM) game.left else emptyList()
    }

    /** The first one has the color you chose, the second is paler and the rest are almost white. */
    private fun color(i: Int) = ColorUtil.mix(d.simonColor and 0xFFFFFF, 0xFFFFFF, when (i) { 0 -> 0.0; 1 -> 0.5; else -> 0.82 })

    private fun numbers(): List<BossMarks.Label> {
        if (!d.simonNumbers) return emptyList()
        return left().mapIndexed { i, place ->
            val at = button(place)
            BossMarks.Label(Vec3(at.x + 0.8, at.y + 0.68, at.z + 0.5), "${game.pressed + i + 1}", color(i), d.simonNumberSize)
        }
    }

    private fun render(ctx: LevelRenderContext) {
        val left = left()
        if (left.isEmpty()) return
        val shapes = WorldShapes(ctx)
        val fill = d.simonOpacity.coerceIn(0, 100) / 100.0
        left.forEachIndexed { i, place ->
            val p = button(place)
            // A bit bigger than the button, against the wall
            val b = AABB(p.x + 0.86, p.y + 0.35, p.z + 0.28, p.x + 0.995, p.y + 0.65, p.z + 0.72)
            if (fill > 0) shapes.faces(b, color(i), if (i == 0) fill else fill * 0.7)
            shapes.edges(b, color(i))
        }
        shapes.submit(3f, false)
    }

    /** `/ta ss` */
    fun debug(): List<String> = listOf(
        "Simon Says: on=${d.simonSays} F7 boss=${here()} order=${game.order} pressed=${game.pressed} buttons=${game.ready} drawing failed=$broken",
    )
}
