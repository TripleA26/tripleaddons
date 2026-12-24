package dev.triplea.addons

import dev.triplea.addons.feature.BlockOverlay
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BlockOverlayTest {

    @Test
    fun startsAtTheBlockItComesFrom() {
        assertEquals(Vec3(-1.0, 0.0, 0.0), BlockOverlay.jump(BlockPos(4, 60, 4), BlockPos(5, 60, 4), Vec3.ZERO))
        // Halfway through another slide it goes on from where it was
        assertEquals(Vec3(-1.5, 0.0, 0.0), BlockOverlay.jump(BlockPos(4, 60, 4), BlockPos(5, 60, 4), Vec3(-0.5, 0.0, 0.0)))
    }

    @Test
    fun doesNotSlideFromFarAwayOrFromNothing() {
        assertEquals(Vec3.ZERO, BlockOverlay.jump(BlockPos(0, 60, 0), BlockPos(5, 60, 0), Vec3.ZERO))
        assertEquals(Vec3.ZERO, BlockOverlay.jump(null, BlockPos(5, 60, 0), Vec3.ZERO))
    }

    @Test
    fun getsToTheBlockWhateverTheFrameRate() {
        val start = Vec3(-1.0, 0.0, 0.0)
        var fast = start
        repeat(10) { fast = BlockOverlay.slide(fast, 0.005) }
        val slow = BlockOverlay.slide(start, 0.05)
        assertEquals(slow.x, fast.x, 1e-6)
        assertTrue(slow.x > -0.3)
        assertEquals(Vec3.ZERO, BlockOverlay.slide(start, 0.5))
    }
}
