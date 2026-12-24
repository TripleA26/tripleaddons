package dev.triplea.addons.data

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import dev.triplea.addons.feature.MaskTimers
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.DyedItemColor
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.Locale

/**
 * Every SkyBlock item from Hypixel's public item list: its id by name (menus like Croesus only write the names) and
 * what it looks like. Kept in `config/tripleaddons/items.json` and downloaded again every few days.
 */
object SkyblockItems {

    private const val URL = "https://api.hypixel.net/v2/resources/skyblock/items"
    private const val MAX_AGE_MS = 3 * 24 * 60 * 60_000L

    class Entry(
        val id: String = "",
        val name: String = "",
        val material: String = "",
        val data: Int = 0,
        val model: String? = null,
        /** Texture of a head: the last part of its address. */
        val skin: String? = null,
        val color: String? = null,
        val glow: Boolean = false,
    )

    private val file by lazy { FabricLoader.getInstance().configDir.resolve("tripleaddons").resolve("items.json") }

    @Volatile private var byName: Map<String, Entry> = emptyMap()
    @Volatile private var byId: Map<String, Entry> = emptyMap()

    /** Goes up when the list changes. */
    @Volatile
    var revision = 0
        private set

    @Volatile private var started = false

    fun ensureStarted() {
        if (started) return
        started = true
        Prices.background { start() }
    }

    private fun start() {
        var fresh = false
        try {
            if (Files.exists(file)) {
                val saved: List<Entry>? = Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), object : TypeToken<List<Entry>>() {}.type)
                if (!saved.isNullOrEmpty()) {
                    load(saved)
                    fresh = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() < MAX_AGE_MS
                }
            }
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not read $file: $e")
        }
        if (fresh) return
        try {
            val list = parse(Prices.get(URL))
            check(list.isNotEmpty()) { "empty answer" }
            load(list)
            Files.createDirectories(file.parent)
            Files.writeString(file, Gson().toJson(list), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not download the item list: $e")
            // Without a list there are no names: try again in a while
            if (byId.isEmpty()) Prices.background(60) { start() }
        }
    }

    internal fun load(list: List<Entry>) {
        byId = list.associateBy { it.id }
        byName = list.associateBy { it.name }
        revision++
    }

    private val COLOR = Regex("§.|%%[a-z_]+%%")
    private val TEXTURE = Regex("textures\\.minecraft\\.net/texture/([0-9a-fA-F]+)")

    fun parse(json: String): List<Entry> {
        val out = ArrayList<Entry>()
        for (el in JsonParser.parseString(json).asJsonObject.getAsJsonArray("items")) {
            val o = el.asJsonObject
            val id = str(o, "id") ?: continue
            // Same name as the normal one, which is the one that has a price
            if (id.startsWith("STARRED_")) continue
            out.add(
                Entry(
                    id, COLOR.replace(str(o, "name") ?: continue, "").trim(), str(o, "material") ?: "",
                    o.get("durability")?.asInt ?: 0, str(o, "item_model"), skin(o), str(o, "color"), o.get("glowing")?.asBoolean ?: false,
                )
            )
        }
        return out
    }

    private fun str(o: JsonObject, key: String) = o.get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun skin(o: JsonObject): String? {
        val value = o.get("skin")?.takeIf { it.isJsonObject }?.asJsonObject?.let { str(it, "value") } ?: return null
        return try {
            TEXTURE.find(String(Base64.getMimeDecoder().decode(value), StandardCharsets.UTF_8))?.groupValues?.get(1)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun idOf(name: String): String? = byName[name]?.id

    // ───────────────────────── Look ─────────────────────────

    /** The old names of the API that aren't the ones of today in lower case. */
    private val RENAMED = mapOf(
        "LEASH" to "lead", "EMPTY_MAP" to "map", "INK_SACK" to "ink_sac", "RED_ROSE" to "poppy", "ENDER_STONE" to "end_stone",
        "NETHER_BRICK_ITEM" to "nether_brick", "REDSTONE_LAMP_OFF" to "redstone_lamp", "REDSTONE_COMPARATOR" to "comparator",
        "REDSTONE_TORCH_ON" to "redstone_torch", "IRON_PLATE" to "heavy_weighted_pressure_plate", "STONE_PLATE" to "stone_pressure_plate",
        "GOLD_INGOT" to "gold_ingot", "GOLD_NUGGET" to "gold_nugget", "GOLD_BLOCK" to "gold_block", "WATCH" to "clock",
        "MONSTER_EGG" to "pig_spawn_egg", "SULPHUR" to "gunpowder", "NETHER_STALK" to "nether_wart", "RAW_FISH" to "cod",
        "BOOK_AND_QUILL" to "writable_book", "DOUBLE_PLANT" to "sunflower", "FIREWORK" to "firework_rocket", "WOOL" to "white_wool",
    )
    private val SKULLS = listOf("skeleton_skull", "wither_skeleton_skull", "zombie_head", "player_head", "creeper_head")

    private fun itemName(e: Entry): String = when {
        e.material == "SKULL_ITEM" -> SKULLS.getOrElse(e.data) { "player_head" }
        e.material in RENAMED -> RENAMED.getValue(e.material)
        e.material.startsWith("GOLD_") -> "golden_" + e.material.removePrefix("GOLD_").replace("SPADE", "SHOVEL").lowercase(Locale.ROOT)
        else -> e.material.replace("SPADE", "SHOVEL").lowercase(Locale.ROOT)
    }

    fun icon(id: String): ItemStack? {
        val e = byId[id] ?: return null
        if (e.skin != null) {
            val json = """{"textures":{"SKIN":{"url":"http://textures.minecraft.net/texture/${e.skin}"}}}"""
            MaskTimers.headStack(Base64.getEncoder().encodeToString(json.toByteArray(StandardCharsets.UTF_8)))?.let { return it }
        }
        val item = Identifier.tryParse(itemName(e))?.let { BuiltInRegistries.ITEM.getOptional(it).orElse(null) } ?: Items.PAPER
        val stack = ItemStack(item)
        e.model?.let { Identifier.tryParse(it) }?.let { stack.set(DataComponents.ITEM_MODEL, it) }
        e.color?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 3 }?.let { (r, g, b) ->
            stack.set(DataComponents.DYED_COLOR, DyedItemColor((r shl 16) or (g shl 8) or b))
        }
        if (e.glow) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
        return stack
    }
}
