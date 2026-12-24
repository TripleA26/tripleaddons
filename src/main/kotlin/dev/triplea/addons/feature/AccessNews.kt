package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.Popup
import net.minecraft.client.Minecraft

/** Tells you when the author of the mod gives you access to something. If you weren't playing, the next time you join. */
object AccessNews {

    /** Joining a server fills the chat, so it waits a bit. */
    private const val DELAY_MS = 5_000L

    /** What you had the last time you were told. */
    class Known(var size: Boolean = false, var images: Int = 0, var gifs: Int = 0, var capes: Int = 0)

    /** [capes]: given and used before we looked, so it isn't known of which kind. */
    data class Given(val images: Int, val gifs: Int, val capes: Int, val size: Boolean) {
        val any get() = images + gifs + capes > 0 || size
    }

    /** What is new. A cape that was approved isn't: it goes from the ones you can send to the ones that are yours. */
    fun given(old: Known, new: LookServer.Access): Given {
        val images = (new.images - old.images).coerceAtLeast(0)
        val gifs = (new.gifs - old.gifs).coerceAtLeast(0)
        val all = new.images + new.gifs + new.capes.size - old.images - old.gifs - old.capes
        return Given(images, gifs, (all - images - gifs).coerceAtLeast(0), new.size && !old.size)
    }

    /** "2 GIF capes and your size" */
    fun words(g: Given): String {
        fun count(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}".takeIf { n > 0 }
        val parts = listOfNotNull(count(g.images, "image cape"), count(g.gifs, "GIF cape"), count(g.capes, "cape"), "your size".takeIf { g.size })
        return if (parts.size < 2) parts.joinToString() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }

    private var waiting: LookServer.Access? = null
    private var at = 0L

    /** The server said what you have. */
    fun update(access: LookServer.Access) {
        if (access.all) return
        // The capes that were already yours before this version aren't news
        val old = known() ?: Known(capes = access.capes.size)
        if (given(old, access).any) {
            if (waiting == null) at = System.currentTimeMillis() + DELAY_MS
            waiting = access
        } else {
            waiting = null
            save(access)
        }
    }

    /** Every second. */
    fun second(mc: Minecraft) {
        val access = waiting ?: return
        if (mc.player == null || System.currentTimeMillis() < at) return
        waiting = null
        val given = given(known() ?: Known(capes = access.capes.size), access)
        save(access)
        val words = words(given)
        val cape = given.images + given.gifs + given.capes > 0
        val message = "§dNew access: §f$words§7."
        if (cape) Chat.clickable("$message Choose the picture in Your cape. ", Chat.Button("§d[Open]", "/ta mycape", "Opens Your cape"))
        else Chat.info("$message The others can see it now.")
        // Nothing in the middle of the screen during a run
        if (!DungeonState.inDungeon) Popup.show("§d§lNew access", "§f$words", 4_000)
        DungeonQol.playSound(2, 100)
    }

    private fun me() = Minecraft.getInstance().user.profileId.toString()
    private fun known() = AddonsConfig.data.knownAccess[me()]

    private fun save(a: LookServer.Access) {
        val old = known()
        if (old != null && old.size == a.size && old.images == a.images && old.gifs == a.gifs && old.capes == a.capes.size) return
        AddonsConfig.data.knownAccess[me()] = Known(a.size, a.images, a.gifs, a.capes.size)
        AddonsConfig.save()
    }
}
