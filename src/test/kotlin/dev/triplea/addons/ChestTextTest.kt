package dev.triplea.addons

import dev.triplea.addons.dungeon.ChestText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChestTextTest {

    @Test
    fun `reward header is only read when Hypixel prints it`() {
        assertEquals("Obsidian", ChestText.openedChest("  OBSIDIAN CHEST REWARDS"))
        for (c in ChestText.CHESTS) assertEquals(c, ChestText.openedChest("${c.uppercase()} CHEST REWARDS"))
        // Chat mods that stack repeated messages add a number
        assertEquals("Wood", ChestText.openedChest("  WOOD CHEST REWARDS (4)"))
        assertNull(ChestText.openedChest("REWARDS"))
        assertNull(ChestText.openedChest("PAID CHEST REWARDS"))
        assertNull(ChestText.openedChest("Party > Someone: OBSIDIAN CHEST REWARDS"))
        assertNull(ChestText.openedChest("RARE REWARD! Someone found a Recombobulator 3000 in their Bedrock Chest!"))
    }

    @Test
    fun `feather is only counted when it is used`() {
        assertTrue(ChestText.usedKismet("You used a Kismet Feather!"))
        assertTrue(ChestText.usedKismet("You used a Kismet Feather! (3)"))
        assertFalse(ChestText.usedKismet("You need a Kismet Feather to reroll this chest."))
        assertFalse(ChestText.usedKismet("You bought Kismet Feather!"))
        assertFalse(ChestText.usedKismet("[Bazaar] Bought 1x Kismet Feather for 1,369,646 coins!"))
        assertFalse(ChestText.usedKismet("Party > Someone: You used a Kismet Feather!"))
    }

    @Test
    fun `cost of a chest`() {
        val intro = listOf("Purchase this chest to receive the", "rewards above. You can only open", "one chest per Dungeons run!", "")
        val note = listOf("", "NOTE: Coins are withdrawn from your", "bank if you don't have enough in", "your purse.", "", "Click to open!")
        val paid = assertNotNull(ChestText.cost(intro + listOf("Cost", "2,000,000 Coins") + note))
        assertEquals(2_000_000L, paid.coins); assertFalse(paid.key)
        val free = assertNotNull(ChestText.cost(intro + listOf("Cost", "FREE") + note))
        assertEquals(0L, free.coins); assertFalse(free.key)
        val second = assertNotNull(ChestText.cost(intro + listOf("Cost", "500,000 Coins", "Dungeon Chest Key") + note))
        assertEquals(500_000L, second.coins); assertTrue(second.key)
        val freeWithKey = assertNotNull(ChestText.cost(intro + listOf("Cost", "FREE", "Dungeon Chest Key")))
        assertEquals(0L, freeWithKey.coins); assertTrue(freeWithKey.key)
        val missing = assertNotNull(ChestText.cost(listOf("Cost", "500,000 Coins", "", "Requires a Dungeon Chest Key")))
        assertTrue(missing.key)
        // Text about keys outside of the cost doesn't mean one is used
        val hint = assertNotNull(ChestText.cost(listOf("Use a Dungeon Chest Key to open", "a second chest.", "", "Cost", "FREE")))
        assertFalse(hint.key)
        assertNull(ChestText.cost(emptyList()))
        assertNull(ChestText.cost(listOf("Cost", "FREE", "", "Already opened!")))
    }

    @Test
    fun `essence and shards`() {
        assertEquals("ESSENCE_WITHER" to 16, ChestText.essence("Wither Essence x16"))
        assertEquals("ESSENCE_UNDEAD" to 1_250, ChestText.essence("Undead Essence x1,250"))
        assertNull(ChestText.essence("Wither Catalyst"))
        assertEquals("SHARD_APEX_DRAGON" to 1, ChestText.shard("Apex Dragon Shard"))
        assertEquals("SHARD_THORN" to 2, ChestText.shard("Thorn Shard x2"))
        assertNull(ChestText.shard("Recombobulator 3000"))
    }

    @Test
    fun `floor of a run at Croesus`() {
        assertEquals("M7", ChestText.runTitleFloor("Master Catacombs - Floor VII"))
        assertEquals("F4", ChestText.runTitleFloor("Catacombs - Floor IV"))
        assertEquals("M5", ChestText.runTitleFloor("Master Mode The Catacombs - Floor V"))
        assertNull(ChestText.runTitleFloor("Master Catacombs - Flo"))
        assertEquals("M6", ChestText.runItemFloor("Master Mode The Catacombs", listOf("Floor VI", "", "No chests opened yet!")))
        assertEquals("F7", ChestText.runItemFloor("The Catacombs", listOf("Tier: Floor VII")))
        assertNull(ChestText.runItemFloor("Kuudra's Hollow", listOf("Infernal Tier")))
        assertTrue(ChestText.isCroesus("Croesus")); assertTrue(ChestText.isCroesus("(1/3) Croesus"))
        assertFalse(ChestText.isCroesus("Croesus' Shop"))
        assertTrue(ChestText.isOpened(listOf("", "Already opened!"))); assertFalse(ChestText.isOpened(listOf("Click to open!")))
        assertTrue(ChestText.isNoRuns("No treasures!")); assertFalse(ChestText.isNoRuns("The Catacombs"))
    }

    @Test
    fun `chest titles`() {
        assertEquals("Bedrock", ChestText.chestTitle("Bedrock Chest"))
        assertEquals("Bedrock", ChestText.chestTitle("Bedrock"))
        assertNull(ChestText.chestTitle("Large Chest")); assertNull(ChestText.chestTitle("Paid Chest"))
    }

    @Test
    fun `book names`() {
        assertEquals("Legion I", ChestText.bookName("ENCHANTMENT_ULTIMATE_LEGION_1", listOf("Legion I", "Increases your stats")))
        assertEquals("Ultimate Wise II", ChestText.bookName("ENCHANTMENT_ULTIMATE_WISE_2", listOf("Combinable in Anvil", "", "Ultimate Wise II")))
        assertEquals("Infinite Quiver VI", ChestText.bookName("ENCHANTMENT_INFINITE_QUIVER_6", emptyList()))
    }
}

class CroesusTextTest {

    private val items = mapOf(
        "Recombobulator 3000" to "RECOMBOBULATOR_3000", "Implosion" to "IMPLOSION_SCROLL", "Wither Boots" to "WITHER_BOOTS",
        "Master Skull - Tier 4" to "MASTER_SKULL_TIER_4", "Necron's Handle" to "NECRON_HANDLE",
    )
    private val bazaar = setOf(
        "ENCHANTMENT_REJUVENATE_3", "ENCHANTMENT_ULTIMATE_WISDOM_1", "ENCHANTMENT_ULTIMATE_WISE_2", "ENCHANTMENT_ULTIMATE_NO_PAIN_NO_GAIN_1",
        "ENCHANTMENT_FEATHER_FALLING_6", "ENCHANTMENT_ULTIMATE_JERRY_3",
    )
    private fun read(line: String, color: Int = 0xFFFFFF) = ChestText.reward(line, color, items::get, bazaar::contains).let { "${it.id} ${it.count} ${it.name}" }

    @Test
    fun `rewards of the lore get their id`() {
        assertEquals("ENCHANTMENT_REJUVENATE_3 1 Rejuvenate III", read("Enchanted Book (Rejuvenate III)"))
        assertEquals("ENCHANTMENT_ULTIMATE_WISDOM_1 1 Wisdom I", read("Enchanted Book (Wisdom I)"))
        assertEquals("ENCHANTMENT_ULTIMATE_WISE_2 1 Ultimate Wise II", read("Enchanted Book (Ultimate Wise II)"))
        assertEquals("ENCHANTMENT_ULTIMATE_NO_PAIN_NO_GAIN_1 1 No Pain No Gain I", read("Enchanted Book (No Pain No Gain I)"))
        assertEquals("ENCHANTMENT_FEATHER_FALLING_6 1 Feather Falling VI", read("Enchanted Book (Feather Falling VI)"))
        assertEquals("ESSENCE_WITHER 45 Wither Essence", read("Wither Essence x45"))
        assertEquals("SHARD_APEX_DRAGON 1 Apex Dragon Shard", read("Apex Dragon Shard x1"))
        assertEquals("SHARD_WITHER 1 Wither Shard", read("Wither Shard"))
        assertEquals("PET-SPIRIT-LEGENDARY 1 [Lvl 1] Spirit", read("[Lvl 1] Spirit", 0xFFAA00))
        assertEquals("PET-SPIRIT-EPIC 1 [Lvl 1] Spirit", read("[Lvl 1] Spirit", 0xAA00AA))
        assertEquals("RECOMBOBULATOR_3000 1 Recombobulator 3000", read("Recombobulator 3000"))
        assertEquals("IMPLOSION_SCROLL 1 Implosion", read("Implosion"))
        assertEquals("WITHER_BOOTS 1 Shiny Wither Boots", read("Shiny Wither Boots"))
        assertEquals("MASTER_SKULL_TIER_4 1 Master Skull - Tier 4", read("Master Skull - Tier 4"))
        assertEquals("DYE_NECRON 1 Necron Dye", read("Necron Dye"))
        assertEquals(" 1 Something New", read("Something New"))
    }

    @Test
    fun `lore of a chest in a run`() {
        val lore = listOf("Contents", "Recombobulator 3000", "Wither Essence x45", "", "Cost", "2,000,000 Coins", "Dungeon Chest Key", "", "Click to open!")
        assertEquals(listOf("Recombobulator 3000", "Wither Essence x45"), ChestText.contents(lore))
        assertEquals(2_000_000L, ChestText.cost(lore)!!.coins)
        assertEquals(true, ChestText.cost(lore)!!.key)
        assertEquals(false, ChestText.isOpened(lore))
        assertEquals(true, ChestText.isOpened(lore + "Already opened!"))
        assertEquals(emptyList(), ChestText.contents(listOf("Something else")))
    }

    @Test
    fun `run menus and states`() {
        for (t in listOf("Master Catacombs - Floor VII", "Catacombs - Floor V", "Master Catacombs - Flo", "Catacombs - Entrance")) assertEquals(true, ChestText.isRunMenu(t), t)
        for (t in listOf("Croesus", "Obsidian Chest", "Kuudra - Infernal", "Catacombs Gate")) assertEquals(false, ChestText.isRunMenu(t), t)
        assertEquals(ChestText.RunState.NEW, ChestText.runState(listOf("Floor VII", "", "No chests opened yet!")))
        assertEquals(ChestText.RunState.OPENED, ChestText.runState(listOf("Opened Chest: Wood")))
        assertEquals("Wood", ChestText.openedType(listOf("Floor VII", "Opened Chest: Wood")))
        assertEquals(ChestText.RunState.DONE, ChestText.runState(listOf("Opened Chest: Wood", "No more chests to open!")))
        assertEquals(null, ChestText.runState(listOf("Next page")))
    }

    @Test
    fun `item list of Hypixel`() {
        val skin = java.util.Base64.getEncoder().encodeToString("""{ "textures" : { "SKIN" : { "url" : "http://textures.minecraft.net/texture/57ccd36d" } } }""".toByteArray())
        val list = dev.triplea.addons.data.SkyblockItems.parse(
            """{"success":true,"items":[{"material":"SKULL_ITEM","durability":3,"skin":{"value":"$skin","signature":"x"},"name":"Recombobulator 3000","id":"RECOMBOBULATOR_3000"},
            {"material":"LEATHER_BOOTS","color":"0,0,0","name":"§fShadow Assassin Boots","id":"SHADOW_ASSASSIN_BOOTS"},{"material":"LEATHER_BOOTS","name":"Shadow Assassin Boots","id":"STARRED_SHADOW_ASSASSIN_BOOTS"},
            {"material":"STICK","glowing":true,"name":"Necron's Handle","id":"NECRON_HANDLE"},{"material":"STICK","id":"NO_NAME"}]}"""
        )
        assertEquals(listOf("RECOMBOBULATOR_3000", "SHADOW_ASSASSIN_BOOTS", "NECRON_HANDLE"), list.map { it.id })
        assertEquals("57ccd36d", list[0].skin)
        assertEquals("Shadow Assassin Boots", list[1].name)
        assertEquals(true, list[2].glow)
    }
}
