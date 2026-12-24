package dev.triplea.addons.data

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.mojang.serialization.JsonOps
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/**
 * What each drop looks like, learnt from the chests you open and kept in `config/tripleaddons/profit-icons.json`, so
 * the profit tracker can draw them after a restart. Only the look is saved (and the id, for resource packs).
 */
object DropIcons {

    private val file = FabricLoader.getInstance().configDir.resolve("tripleaddons").resolve("profit-icons.json")
    private val gson = Gson()

    private val saved: JsonObject by lazy {
        try {
            if (Files.exists(file)) gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject::class.java) ?: JsonObject() else JsonObject()
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not read $file: $e")
            JsonObject()
        }
    }
    private val icons = HashMap<String, ItemStack>()
    private val unreadable = HashSet<String>()

    private val LOOK: List<DataComponentType<*>> = listOf(
        DataComponents.ITEM_MODEL, DataComponents.CUSTOM_MODEL_DATA, DataComponents.PROFILE,
        DataComponents.DYED_COLOR, DataComponents.ENCHANTMENT_GLINT_OVERRIDE,
    )

    private fun <T : Any> copy(type: DataComponentType<T>, from: ItemStack, to: ItemStack) {
        from.get(type)?.let { to.set(type, it) }
    }

    /** The same item with nothing but its look. */
    private fun plain(stack: ItemStack): ItemStack {
        val out = ItemStack(stack.item)
        for (type in LOOK) copy(type, stack, out)
        val id = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("id", "")
        if (id.isNotEmpty()) out.set(DataComponents.CUSTOM_DATA, CustomData.of(CompoundTag().also { it.putString("id", id) }))
        return out
    }

    private fun ops() = Minecraft.getInstance().level?.registryAccess()?.createSerializationContext(JsonOps.INSTANCE)

    fun remember(items: List<Pair<String, ItemStack>>) {
        var changed = false
        for ((id, stack) in items) {
            if (stack.isEmpty || icons.containsKey(id) && saved.has(id)) continue
            val icon = plain(stack)
            icons[id] = icon
            val json: JsonElement = try { ItemStack.CODEC.encodeStart(ops() ?: continue, icon).result().orElse(null) } catch (_: Exception) { null } ?: continue
            if (saved.get(id) == json) continue
            saved.add(id, json)
            changed = true
        }
        if (!changed) return
        try {
            Files.createDirectories(file.parent)
            Files.writeString(file, gson.toJson(saved), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not save the drop icons: $e")
        }
    }

    fun get(id: String): ItemStack {
        icons[id]?.let { return it }
        val json = saved.get(id)
        if (json != null && id !in unreadable) {
            val ops = ops() ?: return UNKNOWN
            val stack = try { ItemStack.CODEC.parse(ops, json).result().orElse(null) } catch (_: Exception) { null }
            if (stack != null) return stack.also { icons[id] = it }
            unreadable.add(id)
        }
        known[id]?.let { return it }
        SkyblockItems.icon(id)?.let { icon -> return icon.also { known[id] = it } }
        return fallback(id)
    }

    /** From the item list, until the real one is seen in a chest. */
    private val known = HashMap<String, ItemStack>()

    private fun glint(stack: ItemStack) = stack.also { it.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true) }

    private val FEATHER by lazy { glint(ItemStack(Items.FEATHER)) }
    private val KEY by lazy { glint(ItemStack(Items.TRIPWIRE_HOOK)) }
    private val BOOK by lazy { ItemStack(Items.ENCHANTED_BOOK) }
    private val POTATO_BOOK by lazy { glint(ItemStack(Items.BOOK)) }
    private val HANDLE by lazy { ItemStack(Items.STICK) }
    private val ESSENCE by lazy { ItemStack(Items.NETHER_STAR) }
    private val SHARD by lazy { ItemStack(Items.PRISMARINE_SHARD) }
    private val UNKNOWN by lazy { ItemStack(Items.PAPER) }
    val CHEST: ItemStack by lazy { ItemStack(Items.CHEST) }

    /** For drops that haven't been seen in a chest yet. */
    private fun fallback(id: String): ItemStack = when {
        id == ProfitTotals.KISMET -> FEATHER
        id == ProfitTotals.KEY -> KEY
        id == "NECRON_HANDLE" -> HANDLE
        id.endsWith("_POTATO_BOOK") -> POTATO_BOOK
        id.startsWith("ENCHANTMENT_") -> BOOK
        id.startsWith("ESSENCE_") -> ESSENCE
        id.startsWith("SHARD_") -> SHARD
        else -> UNKNOWN
    }
}
