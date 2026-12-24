package dev.triplea.addons

import dev.triplea.addons.feature.astralAllowed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AstralSkyTest {

    @Test
    fun `in dungeons only the F7 boss has it`() {
        for (option in 0..2) assertFalse(astralAllowed(true, null, option))
        assertEquals(listOf(2), (1..5).filter { astralAllowed(true, it, 1) })
        assertTrue((1..5).none { astralAllowed(true, it, 0) })
        assertTrue(astralAllowed(false, null, 1))
    }
}
