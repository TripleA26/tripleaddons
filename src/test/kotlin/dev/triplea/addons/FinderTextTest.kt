package dev.triplea.addons

import dev.triplea.addons.dungeon.FinderText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FinderTextTest {

    private val lore = listOf(
        "Dungeon: Master Mode The Catacombs", "Floor: Floor VII", "", "Note: 5:30 s+ no carries", "Requires brain", "",
        "Class Level Required: 45", "Dungeon Level Required: 50", "", "Members:", " Bob: Mage (50)", " Ann_1: Tank (47)", " Empty", "", "Click to join!",
    )

    @Test
    fun `a party that can be joined`() {
        val p = assertNotNull(FinderText.party("Bob's Party", lore))
        assertEquals("Bob M7", "${p.leader} ${p.floor}")
        assertEquals("5:30 s+ no carries Requires brain", p.note)
        assertEquals(listOf("Bob Mage 50", "Ann_1 Tank 47"), p.members.map { "${it.name} ${it.clazz} ${it.level}" })
        assertEquals(50 to 45, p.cata to p.classLevel)
        assertNull(p.locked)
        assertFalse(p.carry)
        assertTrue(p.wants("Healer"))
        assertFalse(p.wants("Mage"))
        assertEquals("Ann_1", FinderText.memberName(" Ann_1: Tank (47)"))
    }

    @Test
    fun `floors, locks and carries`() {
        fun of(vararg lines: String) = FinderText.party("[MVP+] Bob's Party", lines.toList())!!
        assertEquals("F3", of("Dungeon: The Catacombs", "Floor: Floor III").floor)
        assertEquals("M4", of("Dungeon: MM The Catacombs", "Floor: Floor 4").floor)
        assertEquals("E", of("Dungeon: The Catacombs", "Floor: Entrance").floor)
        assertEquals("Requires a Class at Level 25", of("Members:", " Bob: Mage (50)", "", "Requires a Class at Level 25!").locked)
        assertTrue(of("Note: 3m comp carry").carry)
        assertFalse(of("Note: s+ comp").carry)
        assertTrue(of("Note: 25m comp all classes").carry)
        assertFalse(of("Note: 5m comp 100k secrets").carry)
        assertNull(FinderText.party("Search Settings", lore))
    }

    @Test
    fun `why you can't join`() {
        fun of(line: String, red: Boolean) = FinderText.party("Bob's Party", listOf("Note: hi", "", " Bob: Mage (50)", line), if (red) setOf(3) else emptySet())!!
        assertEquals("Needs cata 50", of("Requires Catacombs Level 50!", false).needs)
        assertEquals("Needs class 45", of("Requires a Class at Level 45!", false).needs)
        assertEquals("Your level is too low", of("Your level is too low!", true).locked)
        assertNull(of("Click to join!", false).locked)
    }

    @Test
    fun `settings, your class and Kuudra`() {
        assertEquals("Floor VII", FinderText.selected(listOf("Pick a floor", "", "Currently Selected: Floor VII")))
        assertEquals("Mage", FinderText.gateClass(listOf("View and select a dungeon class.", "", "Currently Selected: Mage")))
        assertNull(FinderText.gateClass(listOf("Currently Selected: Mage")))
        assertEquals("Tank", FinderText.chatClass("You have selected the Tank Dungeon Class!"))
        assertTrue(FinderText.isKuudra(listOf("Tier: Infernal Tier", "Kuudra")))
        assertFalse(FinderText.isKuudra(lore))
    }
}
