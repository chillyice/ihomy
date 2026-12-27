package top.ihomy.app.nativeclient.features.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameChatSlotTest {
    private fun measure(
        x: Double = 280.0, y: Double = 12.0, side: Double = 30.0, height: Double = side,
        viewport: Double = 320.0, viewWidth: Int = 960, viewHeight: Int = 1704, density: Float = 3f,
    ) = measureGameChatSlot(x, y, side, height, viewport, 36, 90, viewWidth, viewHeight, density)

    @Test fun onlyImmersiveGamesUseTheHeader() {
        for (page in listOf("/games/tetris", "/games/2048?size=4", "/games/huarong/", "/games/minesweeper")) {
            assertTrue(page, isGameChatPath(page))
        }
        for (page in listOf("/games", "/games/", "/games/room/1", "/games/match", "/games/garden?user=1",
            "/chat", "/tools/gba", "/tools/light-lab", "/bit-pouch/tools/json", "/games-old/tetris")) {
            assertFalse(page, isGameChatPath(page))
        }
    }

    @Test fun phoneUsesTheWebViewOriginAndScale() {
        assertEquals(GameChatSlot(876f, 126f, 90f), measure())
        assertEquals(GameChatSlot(906f, 1704f, 90f), measure(x = 290.0, y = 538.0))
    }

    @Test fun tabletDoesNotAssumeTheWholeWindowIsTheWebView() {
        assertEquals(GameChatSlot(1524f, 114f, 64f),
            measure(x = 744.0, side = 32.0, viewport = 800.0, viewWidth = 1600, density = 2f))
    }

    @Test fun rejectsOffscreenAndMalformedRectangles() {
        for (n in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0, 1000000.0)) {
            assertNull(measure(x = n))
            assertNull(measure(y = n))
            assertNull(measure(side = n))
            assertNull(measure(height = n))
            assertNull(measure(viewport = n))
        }
        assertNull(measure(x = 290.1))
        assertNull(measure(y = 538.1))
        assertNull(measure(side = 23.0))
        assertNull(measure(side = 45.0))
        assertNull(measure(height = 26.0))
    }

    @Test fun rejectsPreviousOrientationAndUnmeasuredViews() {
        assertNull(measure(viewport = 568.0))
        assertNull(measure(viewWidth = 0))
        assertNull(measure(viewHeight = 0))
        assertNull(measure(viewport = 0.0))
        assertNull(measure(density = 0f))
    }
}
