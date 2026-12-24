package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.SectionGates
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.RunEndEvent
import dev.triplea.addons.event.TickEvent
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.render.WorldShapes
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.ServerClock
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import java.util.BitSet

/**
 * F7 / M7 terminals: marks the gate of the section on the gate itself while nobody has destroyed it.
 *
 * The exact blocks of each gate are learned when one is destroyed in front of you, and kept in the config. Until then
 * the size is the usual one.
 */
object GateMarker {

    /** Where to look for the blocks of each gate, and its box (x1, y1, z1, x2, y2, z2) until they are known. */
    private class Area(val x: IntRange, val z: IntRange, val usual: List<Int>) {
        val sizeX = x.last - x.first + 1
        val sizeZ = z.last - z.first + 1
    }

    private val Y = 104..150
    private val AREAS = listOf(
        Area(86..114, 112..130, listOf(95, 114, 122, 105, 134, 123)),
        Area(10..28, 118..146, listOf(17, 114, 127, 18, 134, 137)),
        Area(-8..22, 42..60, listOf(1, 114, 49, 13, 134, 50)),
    )

    /** How long the server gets to take the blocks away after the message. */
    private const val LEARN_TICKS = 20

    private val d get() = AddonsConfig.data
    private val gates = SectionGates()

    private var before: BitSet? = null
    private var beforeGate = 0
    private var learnIn = -1
    private var broken = false

    fun init() {
        Events.on<WorldChangeEvent> { reset() }
        Events.on<RunEndEvent> { reset() }
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<TickEvent> { onTick(it.mc.level) }
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            if (!broken) try {
                render(ctx)
            } catch (t: Throwable) {
                broken = true
                System.err.println("[TripleAddons] Gate marker disabled because drawing it failed: $t")
            }
        }
    }

    private fun reset() {
        gates.reset()
        forget()
    }

    private fun forget() {
        before = null
        beforeGate = 0
        learnIn = -1
    }

    private fun here() = DungeonState.inDungeon && DungeonState.floor == 7 && DungeonState.inBoss

    private fun onChat(line: String) {
        if (!DungeonState.inDungeon || DungeonState.floor != 7) return
        val gate = gates.chat(line, ServerClock.time())
        if (gate > 0 && gate == beforeGate && before != null) learnIn = LEARN_TICKS
    }

    private fun onTick(level: ClientLevel?) {
        gates.tick(ServerClock.time())
        if (level == null || !d.gateMarker || !here()) return forget()
        if (learnIn >= 0) {
            if (learnIn-- == 0) learn(level)
            return
        }
        val gate = gates.standing
        // The blocks as they are while the gate is up, once its chunks are here
        if (gate > 0 && gate != beforeGate) read(level, AREAS[gate - 1])?.let {
            before = it
            beforeGate = gate
        }
    }

    /** Which blocks of the area aren't air, or null when part of it isn't loaded. */
    private fun read(level: ClientLevel, a: Area): BitSet? {
        for (cx in (a.x.first shr 4)..(a.x.last shr 4)) for (cz in (a.z.first shr 4)..(a.z.last shr 4)) {
            if (!level.chunkSource.hasChunk(cx, cz)) return null
        }
        val out = BitSet()
        val pos = BlockPos.MutableBlockPos()
        var i = 0
        for (y in Y) for (z in a.z) for (x in a.x) {
            if (!level.getBlockState(pos.set(x, y, z)).isAir) out.set(i)
            i++
        }
        return out
    }

    private fun learn(level: ClientLevel) {
        val gate = beforeGate
        val gone = before ?: return
        val a = AREAS[gate - 1]
        val now = read(level, a)
        forget()
        gone.andNot(now ?: return)
        val blocks = gone.stream().toArray().map { i ->
            Triple(a.x.first + i % a.sizeX, Y.first + i / (a.sizeX * a.sizeZ), a.z.first + i / a.sizeX % a.sizeZ)
        }
        val box = SectionGates.box(blocks)
        println("[TripleAddons] gate $gate: ${blocks.size} blocks went away, box ${box ?: "not found"}")
        // Much smaller than a gate: only a hole in it, or something else
        if (box == null || volume(box) * 2 < volume(a.usual) || d.gateBoxes[gate.toString()] == box) return
        d.gateBoxes[gate.toString()] = box
        AddonsConfig.save()
    }

    private fun volume(b: List<Int>) = (b[3] - b[0] + 1) * (b[4] - b[1] + 1) * (b[5] - b[2] + 1)

    private fun box(gate: Int): AABB {
        val b = d.gateBoxes[gate.toString()]?.takeIf { it.size == 6 } ?: AREAS[gate - 1].usual
        return AABB(b[0].toDouble(), b[1].toDouble(), b[2].toDouble(), b[3] + 1.0, b[4] + 1.0, b[5] + 1.0)
    }

    private fun shown(): Int = if (d.gateMarker && here()) gates.standing else 0

    private fun render(ctx: LevelRenderContext) {
        val gate = shown()
        if (gate == 0) return
        val b = box(gate).inflate(0.03)
        val shapes = WorldShapes(ctx)
        val rgb = d.gateColor and 0xFFFFFF
        if (d.gateOpacity > 0) shapes.faces(b, rgb, d.gateOpacity.coerceIn(0, 100) / 100.0)
        shapes.edges(b, rgb)
        shapes.submit(3f, true)
    }

    /** `/ta gate` */
    fun debug(): List<String> = listOf(
        "Gate: on=${d.gateMarker} F7 boss=${here()} section=${gates.section} standing=${gates.standing} gone=${gates.gone} blocks read for=$beforeGate drawing failed=$broken",
        "known: " + d.gateBoxes.entries.joinToString { "${it.key} ${it.value}" }.ifEmpty { "none" },
    )
}
