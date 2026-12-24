package dev.triplea.addons.feature

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.util.Chat
import net.minecraft.client.Minecraft
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Executors

/**
 * Posts a message to a Discord webhook when somebody is added to / removed from the blacklist:
 *
 *   "{YourUsername} has added {name} to the blacklist"
 *   "{YourUsername} has removed {name} from the blacklist"
 *
 * The URL is only sent to Discord (https), never printed in chat or logs. Messages are sent one by one from a
 * background thread so the game never freezes, and they can't ping anyone (allowed_mentions is empty).
 */
object Webhook {

    private val URL_REGEX = Regex("^https://(?:(?:canary|ptb)\\.)?(?:discord|discordapp)\\.com/api/(?:v\\d+/)?webhooks/\\d+/[A-Za-z0-9_\\-]+/?$")

    private val client: HttpClient by lazy {
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    }

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "TripleAddons-Webhook").apply { isDaemon = true }
    }

    fun init() {
        // nothing to register: everything is triggered by AddonsConfig.add / remove
    }

    fun isValidUrl(url: String) = URL_REGEX.matches(url.trim())

    private fun username(): String = Minecraft.getInstance().user.name

    fun added(name: String, reason: String = "") =
        post("${username()} has added $name to the blacklist" + if (reason.isNotBlank()) " ($reason)" else "")

    /** A good dungeon chest drop (see ChestDrops). Has its own switch, not the blacklist one. */
    fun drop(message: String) {
        val url = AddonsConfig.data.webhookUrl.trim()
        if (!AddonsConfig.data.dropWebhook || !isValidUrl(url)) return
        send(url, message, reportSuccess = false)
    }

    fun removed(name: String) = post("${username()} has removed $name from the blacklist")

    /** One message for a whole list, not one for each player. */
    fun imported(players: Int) = post("${username()} has imported ${count(players)} to the blacklist")

    fun undone(players: Int) = post("${username()} has undone an import of ${count(players)} to the blacklist")

    private fun count(players: Int) = if (players == 1) "1 player" else "$players players"

    /** Used by the "Send test" button: reports the result in chat. */
    fun sendTest() {
        val url = AddonsConfig.data.webhookUrl.trim()
        if (!isValidUrl(url)) {
            Chat.error("Webhook: that is not a valid Discord webhook URL.")
            return
        }
        send(url, "${username()} is testing the blacklist webhook", reportSuccess = true)
    }

    private fun post(message: String) {
        val data = AddonsConfig.data
        if (!data.webhookEnabled) return
        val url = data.webhookUrl.trim()
        if (!isValidUrl(url)) return
        send(url, message, reportSuccess = false)
    }

    private fun send(url: String, content: String, reportSuccess: Boolean) {
        val body = JsonObject().apply {
            addProperty("content", content)
            // No @everyone / @role / @user pings, whatever the name contains
            add("allowed_mentions", JsonObject().apply { add("parse", JsonArray()) })
        }.toString()

        executor.execute {
            try {
                var attempt = 0
                while (true) {
                    val request = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build()
                    val response = client.send(request, HttpResponse.BodyHandlers.discarding())
                    val code = response.statusCode()

                    if (code == 429 && attempt == 0) {
                        // Rate limited: wait what Discord asks for (max 5 s) and try once more
                        val wait = response.headers().firstValue("retry-after").map { it.toDoubleOrNull() }.orElse(1.0) ?: 1.0
                        Thread.sleep((wait.coerceIn(0.2, 5.0) * 1000).toLong())
                        attempt++
                        continue
                    }

                    if (code in 200..299) {
                        if (reportSuccess) Chat.success("Webhook: message sent.")
                    } else {
                        Chat.error("Webhook failed (HTTP $code). Check the URL in Settings.")
                    }
                    break
                }
                // Small pause so a burst of changes stays under Discord's limit (5 requests / 2 s)
                Thread.sleep(500)
            } catch (e: Exception) {
                Chat.error("Webhook failed: ${e.javaClass.simpleName}")
            }
        }
    }
}
