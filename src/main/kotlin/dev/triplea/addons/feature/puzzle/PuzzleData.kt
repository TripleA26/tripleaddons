package dev.triplea.addons.feature.puzzle

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.triplea.addons.dungeon.puzzle.Boulder
import dev.triplea.addons.dungeon.puzzle.WaterBoard.Lever
import java.io.InputStreamReader

/** The answers that come with the mod, from puzzles.json and quiz.json. */
object PuzzleData {

    /** [button] is the block you click. */
    class KnownPush(val push: Boulder.Push, val buttonX: Int, val buttonZ: Int)

    /** Board, then the closed doors ("024"). */
    val water: Map<Int, Map<String, List<Map<Lever, List<Int>>>>>
    val boulder: Map<String, List<KnownPush>>
    /** Two blocks of a beam: x, y, z, x, y, z. */
    val beams: List<IntArray>
    /** Question to answers. A "!" means any option but this. */
    val quiz: Map<String, List<String>>

    init {
        fun read(name: String) = PuzzleData::class.java.getResourceAsStream("/assets/tripleaddons/dungeon/$name.json")!!
            .let { s -> InputStreamReader(s, Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject } }
        val json = read("puzzles")
        fun JsonArray.ints() = IntArray(size()) { get(it).asInt }
        fun JsonObject.each() = entrySet().associate { it.key to it.value }
        val levers = Lever.entries.associateBy { it.key }
        water = json.getAsJsonObject("water").each().map { (board, doors) ->
            board.toInt() to doors.asJsonObject.each().mapValues { (_, answers) ->
                answers.asJsonArray.map { a -> a.asJsonObject.each().map { (k, t) -> levers.getValue(k) to t.asJsonArray.ints().toList() }.toMap() }
            }
        }.toMap()
        boulder = json.getAsJsonObject("boulder").each().mapValues { (_, list) ->
            list.asJsonArray.map { e -> e.asJsonArray.ints().let { KnownPush(Boulder.Push(it[0], it[1], it[2], it[3]), it[4], it[5]) } }
        }
        beams = json.getAsJsonArray("beams").map { it.asJsonArray.ints() }
        quiz = read("quiz").each().mapValues { (_, a) -> a.asJsonArray.map { it.asString } }
    }
}
