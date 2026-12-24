package dev.triplea.addons.event

import dev.triplea.addons.data.RunRecord
import dev.triplea.addons.dungeon.DungeonFloor
import dev.triplea.addons.dungeon.RewardChests

/** The run started (Mort's first line, or the sidebar timer if you joined late: then [partial] is true). */
class RunStartEvent(val floor: DungeonFloor, val partial: Boolean)

/** A split was reached. [split] is already in [dev.triplea.addons.dungeon.DungeonRun.splits]. */
class SplitEvent(val floor: DungeonFloor, val split: RunRecord.Split)

/** You entered the boss room (or the boss started talking, whichever came first). */
class BossEnterEvent(val floor: DungeonFloor)

/** A boss phase began. [index] counts from 0 (F7: 0 Maxor, 1 Storm, 2 Terminals, 3 Goldor, 4 Necron, M7: 5 Dragons). */
class PhaseEvent(val floor: DungeonFloor, val index: Int, val key: String, val label: String)

/** Somebody died ("☠ ..."). */
class DeathEvent(val floor: DungeonFloor, val death: RunRecord.Death)

/** The run is over and [record] holds everything (already saved, if run history is on). */
class RunEndEvent(val record: RunRecord)

/** You really opened (paid for) a reward chest, in the dungeon or through Croesus. */
class ChestOpenedEvent(val chest: RewardChests.Chest)

/** You used a Kismet Feather on a reward chest. [floor] is null if it couldn't be read. */
class ChestRerollEvent(val floor: String?)

/** Hypixel says you opened a chest, but its menu was never seen, so what it had and cost is unknown. */
class ChestMissedEvent(val type: String)
