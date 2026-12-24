package dev.triplea.addons

import dev.triplea.addons.config.AddonsConfig
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/** What only the cheater jar can do. Its class is in `src/cheater`, so the legit jar has nothing to turn on. */
interface Extras {

    enum class Mob { STARRED, BAT, BOSS }

    /** Where in the menu an option goes. */
    enum class Place { STARRED, BATS, BOSSES, MAP, TERMINALS }

    class Option(val id: String, val label: String, val desc: String, val read: () -> Boolean, val write: (Boolean) -> Unit)

    fun throughWalls(kind: Mob): Boolean

    /** The map has the rooms nobody has found yet. */
    fun fullMap(): Boolean

    /** Wrong clicks in a terminal stay in your game. */
    fun stopsWrongClicks(): Boolean

    fun options(place: Place): List<Option>
}

/** Which of the two jars this is, and what each one is allowed to show. */
object Edition {

    private const val ENTRYPOINT = "tripleaddons:extras"

    /** null in the legit jar. */
    var extras: Extras? = null
        private set

    val cheater: Boolean get() = extras != null

    fun init() {
        extras = FabricLoader.getInstance().getEntrypoints(ENTRYPOINT, Extras::class.java).firstOrNull()
    }

    val fullMap: Boolean get() = extras?.fullMap() == true
    val stopsWrongClicks: Boolean get() = extras?.stopsWrongClicks() == true

    fun options(place: Extras.Place): List<Extras.Option> = extras?.options(place).orEmpty()

    /** Can [e] be marked? In the legit jar, only with no walls in between. */
    fun shows(e: Entity, kind: Extras.Mob): Boolean {
        // Shadow Assassins, and Fels that are still asleep
        if (kind == Extras.Mob.STARRED && e.isInvisible && !AddonsConfig.data.starMobsInvisible) return false
        return extras?.throughWalls(kind) == true || inSight(e)
    }

    /** No blocks between your eyes and some part of [e]. One ray to its eyes isn't enough for the big ones. */
    fun inSight(e: Entity): Boolean {
        val player = Minecraft.getInstance().player ?: return false
        val from = player.eyePosition
        val box = e.boundingBox
        val middle = box.center
        fun clear(to: Vec3) =
            e.level().clip(ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).type == HitResult.Type.MISS
        return clear(e.eyePosition) || clear(middle) ||
            clear(Vec3(middle.x, box.minY + 0.1, middle.z)) || clear(Vec3(middle.x, box.maxY - 0.1, middle.z))
    }
}
