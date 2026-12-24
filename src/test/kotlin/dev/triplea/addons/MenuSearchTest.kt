package dev.triplea.addons

import dev.triplea.addons.gui.MenuSearch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MenuSearchTest {
    private fun score(q: String, label: String, place: String = "", desc: String = "") = MenuSearch.score(MenuSearch.words(q), label, place, desc)

    @Test
    fun wordsInAnyOrderAndPlace() {
        assertTrue(score("leap color", "Healer color", "Items Spirit Leap") > 0)
        assertTrue(score("size dragon", "Health size", "Bosses Dragon highlight") > 0)
        assertEquals(0, score("leap colr", "Healer color", "Items Spirit Leap"))
    }

    @Test
    fun shortNames() {
        assertTrue(score("ss", "Simon Says solver") > 0)
        assertTrue(score("ss", "SS broke alert") > 0)
        assertEquals(0, score("ss", "Message before the kick", "Party Auto-kick", "Blessings"))
        assertTrue(score("dragon hp", "Dragon health") > 0)
    }

    @Test
    fun theNameGoesFirst() {
        assertTrue(score("terminal", "Terminal color") > score("terminal", "Practice", "Bosses Terminals"))
        assertTrue(score("terminal", "Practice", "Bosses Terminals") > score("terminal", "P3 stats", "Bosses", "Terminals done"))
    }

    @Test
    fun nothingTyped() = assertTrue(MenuSearch.words("   ").isEmpty())
}
