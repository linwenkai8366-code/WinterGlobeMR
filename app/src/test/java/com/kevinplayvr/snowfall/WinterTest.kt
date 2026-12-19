package com.kevinplayvr.snowfall

import com.kevinplayvr.snowfall.content.*
import org.junit.Assert.*
import org.junit.Test

class WinterTest {
    @Test
    fun fullWonderlandThreeGiftsAndInteractions() {
        val game = Winter()
        assertFalse(game.tap(Hit.TREE, 500L))
        assertTrue(game.tap(Hit.GLOBE, 1000L))
        assertEquals(Phase.FLURRY, game.phase)

        assertTrue(game.tap(Hit.TREE, 1500L))
        assertEquals(Phase.LIGHTS, game.phase)
        assertEquals(0, game.openedCount)

        // Open all 3 gifts sequentially and stack all 3 wonders!
        assertTrue(game.tap(Hit.RUBY, 2000L))
        assertTrue(game.rubyOpened)
        assertEquals(1, game.openedCount)

        // Interact with living snowman who jumped out of the globe!
        assertTrue(game.tap(Hit.SNOWMAN, 2200L))
        assertEquals(1, game.snowmanLineIndex)

        assertTrue(game.tap(Hit.MINT, 2600L))
        assertTrue(game.mintOpened)
        assertEquals(2, game.openedCount)

        assertTrue(game.tap(Hit.AZURE, 3100L))
        assertTrue(game.azureOpened)
        assertTrue(game.skyDomeVisible)
        assertEquals(3, game.openedCount)

        // Toggle upper night-sky dome on/off
        assertFalse(game.toggleSkyDome())
        assertFalse(game.skyDomeVisible)
        assertTrue(game.toggleSkyDome())
        assertTrue(game.skyDomeVisible)

        // Cycle tree light mood & boost steam train
        assertTrue(game.tap(Hit.TREE, 3500L))
        assertEquals(LightMood.CANDY_BERRY, game.lightMood)
        assertTrue(game.tap(Hit.TRAIN, 3600L))

        // Reset back into snowglobe restores all 4 migrated wonders and sky state
        assertFalse(game.toggleSkyDome())
        assertTrue(game.tap(Hit.RESET, 4200L))
        assertEquals(Phase.VILLAGE, game.phase)
        assertEquals(0, game.openedCount)
        assertFalse(game.rubyOpened)
        assertFalse(game.mintOpened)
        assertFalse(game.azureOpened)
        assertTrue(game.skyDomeVisible)
    }

    @Test
    fun shakeWorksInBothDirections() {
        for (sign in listOf(-1, 1)) {
            val g = Winter()
            assertFalse(g.drag(60f * sign, 2000L))
            assertFalse(g.drag(-20f * sign, 2100L))
            assertTrue(g.drag(-36f * sign, 2220L))
            assertEquals(Phase.FLURRY, g.phase)
            assertEquals(0f, g.displacement, .0001f)
        }
    }

    @Test
    fun ignoresJitterAndSupportsTablePlacement() {
        val g = Winter()
        repeat(100) { assertFalse(g.drag(.2f, 1000L + it)) }
        assertFalse(g.drag(90f, 2000L))
        assertFalse(g.drag(-90f, 3000L))
        assertEquals(Phase.VILLAGE, g.phase)

        // Once opened, dragging moves tabletop offset cleanly
        assertTrue(g.tap(Hit.GLOBE, 4000L))
        g.drag(120f, 4500L, dy = 80f)
        assertTrue(g.offsetX > 0f)
        assertTrue(g.offsetY < 0f)
        g.cycleTableHeight()
        assertEquals(-0.24f, g.offsetY, 0.001f)
    }
}
