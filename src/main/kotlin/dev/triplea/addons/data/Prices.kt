package dev.triplea.addons.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.triplea.addons.config.AddonsConfig
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * SkyBlock prices: Bazaar (Hypixel's public API) and lowest BIN. Downloaded in the background every 10 minutes, only
 * once something asks for them. The two downloads are independent, and the lowest BIN has a second source in case the
 * first one is down.
 */
object Prices {

    private const val BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar"

    /** Tried in order until one answers. The first one ignores single underpriced auctions. */
    private val LOWEST_BIN_URLS = listOf(
        "https://api.eliteskyblock.com/resources/auctions/neu?mode=smooth",
        "https://lb.tricked.pro/lowestbins",
    )

    /** What you pay to buy one right now, and what you get for selling one right now (0 = nobody is buying). */
    class Quote(val instantBuy: Long, val instantSell: Long)

    @Volatile private var bazaar: Map<String, Quote> = emptyMap()
    @Volatile private var lowestBin: Map<String, Long> = emptyMap()

    @Volatile
    var lastUpdate = 0L
        private set

    @Volatile
    var lastError: String? = null
        private set

    private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build() }

    private val scheduler by lazy {
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "TripleAddons-Prices").apply { isDaemon = true } }
    }

    @Volatile
    private var started = false

    /** Starts the downloads (once). */
    fun ensureStarted() {
        if (started) return
        started = true
        scheduler.scheduleWithFixedDelay({ refresh() }, 0, 10, TimeUnit.MINUTES)
    }

    /** Runs [work] on the thread of the downloads. */
    internal fun background(delaySeconds: Long = 0, work: () -> Unit) {
        scheduler.schedule({ try { work() } catch (t: Throwable) { System.err.println("[TripleAddons] $t") } }, delaySeconds, TimeUnit.SECONDS)
    }

    internal fun get(url: String): String {
        val req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("User-Agent", "TripleAddons").header("Accept-Encoding", "gzip").GET().build()
        val res = client.send(req, HttpResponse.BodyHandlers.ofByteArray())
        if (res.statusCode() != 200) throw IllegalStateException("HTTP ${res.statusCode()} from ${URI.create(url).host}")
        val packed = res.headers().firstValue("Content-Encoding").orElse("").equals("gzip", ignoreCase = true)
        return if (packed) GZIPInputStream(res.body().inputStream()).use { String(it.readAllBytes(), StandardCharsets.UTF_8) } else String(res.body(), StandardCharsets.UTF_8)
    }

    private fun refresh() {
        val errors = ArrayList<String>()
        try {
            bazaar = parseBazaar(get(BAZAAR_URL))
        } catch (t: Throwable) {
            errors.add("Bazaar: ${t.message ?: t}")
        }
        for (url in LOWEST_BIN_URLS) {
            try {
                lowestBin = parseBins(get(url)).also { check(it.isNotEmpty()) { "empty answer" } }
                break
            } catch (t: Throwable) {
                errors.add("Lowest BIN: ${t.message ?: t}")
            }
        }
        lastError = errors.joinToString("; ").ifEmpty { null }
        lastUpdate = System.currentTimeMillis()
    }

    /**
     * The API names its lists from the other side: `buy_summary` holds the sell offers (what you pay to buy now) and
     * `sell_summary` the buy orders (what you get when you sell now).
     */
    fun parseBazaar(json: String): Map<String, Quote> {
        val out = HashMap<String, Quote>()
        fun best(product: JsonObject, list: String) =
            product.getAsJsonArray(list)?.firstOrNull()?.asJsonObject?.get("pricePerUnit")?.asDouble?.toLong() ?: 0L
        for ((id, el) in JsonParser.parseString(json).asJsonObject.getAsJsonObject("products").entrySet()) {
            val product = el.asJsonObject
            out[id] = Quote(instantBuy = best(product, "buy_summary"), instantSell = best(product, "sell_summary"))
        }
        return out
    }

    fun parseBins(json: String): Map<String, Long> =
        JsonParser.parseString(json).asJsonObject.entrySet().associate { (id, el) -> id to el.asDouble.toLong() }

    /** Only for the tests: prices without downloading anything. */
    internal fun load(bazaar: Map<String, Quote>, bins: Map<String, Long>) {
        this.bazaar = bazaar
        lowestBin = bins
        lastUpdate++
    }

    /**
     * What one item is worth to you by SkyBlock id: the Bazaar price you chose in the settings, or the lowest BIN.
     * 0 = it can't be sold right now, null = no price known.
     */
    fun price(id: String): Long? {
        if (id.isEmpty()) return null
        bazaar[id]?.let { return if (AddonsConfig.data.bazaarSellOffer) it.instantBuy else it.instantSell }
        return bin(id)
    }

    /** The Bazaar sells it, whatever it's worth. */
    fun inBazaar(id: String) = bazaar.containsKey(id)

    /** What it costs you to get one now, for the things you use up (feathers, chest keys). */
    fun cost(id: String): Long? = bazaar[id]?.instantBuy?.takeIf { it > 0 } ?: bin(id)

    private fun bin(id: String): Long? = binKeys(id).firstNotNullOfOrNull { lowestBin[it] }

    private val PET = Regex("^PET-(.+)-([A-Z_]+)$")
    private val BOOK = Regex("^ENCHANTMENT_(.+)_(\\d+)$")
    private val TIERS = listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC")

    /** The names the lowest BIN sources use for one id. Pets and books are the only ones that differ. */
    fun binKeys(id: String): List<String> {
        PET.matchEntire(id)?.let { m ->
            val tier = TIERS.indexOf(m.groupValues[2])
            return if (tier < 0) listOf(id) else listOf("${m.groupValues[1]};$tier", id)
        }
        BOOK.matchEntire(id)?.let { m ->
            val (name, level) = m.destructured
            return listOf(id, "$name;$level", "ENCHANTED_BOOK-$name-$level")
        }
        return listOf(id)
    }

    /** Both downloads worked at least once. */
    val ready: Boolean get() = bazaar.isNotEmpty() && lowestBin.isNotEmpty()
}
