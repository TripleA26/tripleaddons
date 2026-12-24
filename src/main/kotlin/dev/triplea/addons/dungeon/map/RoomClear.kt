package dev.triplea.addons.dungeon.map

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.feature.DungeonQol
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.hud.HudManager
import dev.triplea.addons.util.StyledText

/**
 * Alert when a room is cleared. Hypixel puts a checkmark on the map in your hotbar when the last starred mob of a room
 * dies: that is what it looks at, so it also counts the ones you never saw.
 */
object RoomClear : HudElement("room_clear", "Room cleared", 0.5f, 0.26f) {

    /** You may be out of the room already when the mark comes. */
    private const val STILL_YOURS_MS = 5000L

    private val visited = HashMap<Int, Long>()
    private var shownAt = 0L
    private var secretsLeft = 0

    fun init() {
        HudManager.register(this)
        Events.on<WorldChangeEvent> { visited.clear(); shownAt = 0L }
    }

    /** The rooms that were open and without a mark in [before], and have one in [after]. */
    fun newlyCleared(before: Collection<DungeonMap.Room>, after: Collection<DungeonMap.Room>, types: Set<RoomType> = WITH_STARS): List<DungeonMap.Room> {
        val old = HashMap<Int, RoomState>()
        for (r in before) for (c in r.cells) old[c] = r.state
        return after.filter { r ->
            val states = r.cells.mapNotNull { old[it] }
            r.type in types && isCleared(r.state) && states.none(::isCleared) &&
                states.any { it == RoomState.DISCOVERED || it == RoomState.UNOPENED }
        }
    }

    private val WITH_STARS = setOf(RoomType.NORMAL, RoomType.RARE, RoomType.CHAMPION)
    private fun isCleared(s: RoomState) = s == RoomState.CLEARED || s == RoomState.GREEN

    fun update(before: Map<String, DungeonMap.Room>, after: Map<String, DungeonMap.Room>, yourCell: Int?, now: Long) {
        if (yourCell != null) visited[yourCell] = now
        val d = AddonsConfig.data
        if (!d.roomClear) return
        val cleared = newlyCleared(before.values, after.values)
        fun yours(r: DungeonMap.Room) = r.cells.any { now - (visited[it] ?: 0L) < STILL_YOURS_MS }
        val room = cleared.firstOrNull(::yours) ?: cleared.firstOrNull()?.takeIf { d.roomClearAll } ?: return
        show(if (yours(room) && room.foundSecrets >= 0) room.totalSecrets - room.foundSecrets else 0)
    }

    private fun show(secrets: Int) {
        val d = AddonsConfig.data
        secretsLeft = secrets
        shownAt = System.currentTimeMillis()
        if (d.roomClearSound > 0) DungeonQol.playSound(d.roomClearSound - 1, d.roomClearVolume)
    }

    fun test() = show(2)

    override val centerAnchored: Boolean get() = true
    override val background: Boolean get() = false
    override val defaultScale: Float get() = 2.5f
    override fun isEnabled() = AddonsConfig.data.roomClear
    override fun shouldShow() = System.currentTimeMillis() - shownAt < AddonsConfig.data.roomClearSeconds.coerceIn(1, 10) * 1000L

    override fun lines(example: Boolean): List<String> {
        val d = AddonsConfig.data
        val left = if (example) 2 else secretsLeft
        return listOfNotNull(
            StyledText.render(d.roomClearText.ifBlank { "&a&lRoom cleared" }),
            if (d.roomClearSecrets && left > 0) "§7$left secret${if (left == 1) "" else "s"} left" else null,
        )
    }
}
