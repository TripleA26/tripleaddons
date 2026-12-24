package dev.triplea.addons

import dev.triplea.addons.feature.SecretLedger
import dev.triplea.addons.feature.SecretSound
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecretLedgerTest {

    private fun inRoom() = SecretLedger().also { it.counter(1, 5, 0) }

    @Test
    fun `a chest sounds once, at the click`() {
        val l = inRoom()
        assertTrue(l.click(1, 100, true))
        assertFalse(l.click(1, 150, true))
        assertFalse(l.counter(2, 5, 1_100))
    }

    @Test
    fun `someone else's secret isn't paid by yours`() {
        val l = inRoom()
        l.click(1, 100, true)
        assertTrue(l.counter(3, 5, 1_100))
        assertTrue(l.counter(4, 5, 2_100))
        assertFalse(l.counter(4, 5, 2_200))
    }

    @Test
    fun `a locked chest can sound again`() {
        val l = inRoom()
        l.click(1, 100, true)
        l.locked(300)
        assertTrue(l.counter(2, 5, 400))
        assertTrue(l.click(1, 9_000, true))
    }

    @Test
    fun `levers aren't in the counter, and a new room isn't a secret`() {
        val l = inRoom()
        assertTrue(l.click(2, 100, false))
        assertTrue(l.counter(2, 5, 500))
        assertFalse(l.counter(4, 7, 600))
    }

    @Test
    fun `item names`() {
        for (n in listOf("§9Spirit Leap", "Healing VIII Splash Potion", "Decoy", "Architect's First Draft")) assertTrue(SecretSound.isSecretItem(n), n)
        for (n in listOf("Wither Skeleton Skull", "Trapper Chestplate", "")) assertFalse(SecretSound.isSecretItem(n), n)
    }
}
