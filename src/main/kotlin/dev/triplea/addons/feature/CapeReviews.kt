package dev.triplea.addons.feature

import dev.triplea.addons.data.LookServer
import dev.triplea.addons.util.Chat
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier

/**
 * The capes the players want to share, for the two people who approve them. Being in this list only shows the menu: the
 * server checks the Minecraft account of who approves with its own list.
 */
object CapeReviews {

    private val REVIEWERS = setOf("7b49e5f2bf85cbbfff8d8c77804ed2be", "32fcf66a14dd4b189fe95fe17e77408b")
    private const val REFRESH_MS = 120_000L

    /** You are one of them. */
    val mine: Boolean by lazy { LookServer.available && LookServer.playerId(Minecraft.getInstance().user.profileId) in REVIEWERS }

    var list: List<LookServer.Review> = emptyList()
        private set
    var problem = ""
        private set

    private val pictures = HashMap<String, LookServer.CapePicture>()
    private val asked = HashMap<String, Long>()
    private val announced = HashSet<String>()
    private var nextRefresh = 0L
    private var busy = false

    /** Every second. */
    fun second(mc: Minecraft) {
        if (mine && mc.level != null && !busy && System.currentTimeMillis() >= nextRefresh) refresh()
    }

    fun refresh() {
        busy = true
        nextRefresh = System.currentTimeMillis() + REFRESH_MS
        SharedLooks.signed({ LookServer.reviews(it) }) { result ->
            busy = false
            problem = if (result.isSuccess) "" else "No connection"
            list = result.getOrNull() ?: return@signed
            pictures.keys.retainAll(list.flatMap { listOfNotNull(it.hash, it.replaces) }.toSet())
            val new = list.count { !it.approved && announced.add(it.hash + it.replaces.orEmpty()) }
            if (new > 0) Chat.clickable("$new new cape${if (new == 1) "" else "s"} to review. ", Chat.Button("§d[Open]", "/ta capes", "Opens the list of capes"))
        }
    }

    /** The texture of a cape of the list, or null while it arrives. */
    fun picture(hash: String): Pair<Identifier, CapeFile.Baked>? {
        if (CustomCape.has(hash)) return CustomCape.picture(hash)
        val now = System.currentTimeMillis()
        if (now < (asked[hash] ?: 0)) return null
        asked[hash] = now + 10_000
        val known = pictures[hash]
        SharedLooks.signed({ who -> (known ?: LookServer.reviewPicture(who, hash)).also { CustomCape.show(hash, it) } }) { result ->
            result.onSuccess { pictures[hash] = it; asked.remove(hash) }
        }
        return null
    }

    fun decide(review: LookServer.Review, approve: Boolean) {
        busy = true
        SharedLooks.signed({ LookServer.decide(it, review, approve) }) { result ->
            result.onSuccess { refresh() }.onFailure { busy = false; problem = "It wasn't saved, try again" }
        }
    }

    /** The name of the owner, if they are in your server. */
    fun nameOf(review: LookServer.Review): String =
        if (review.owner == SharedLooks.idOf(Minecraft.getInstance().user.profileId)) "You" else Minecraft.getInstance().connection?.onlinePlayers?.firstOrNull { SharedLooks.idOf(it.profile.id()) == review.owner }?.profile?.name()
            ?: "Player ${review.owner.take(6)}"
}
