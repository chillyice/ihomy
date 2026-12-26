package top.ihomy.app.nativeclient.features.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMapViewportTest {
    private fun layout(width: Float, height: Float) =
        MmLayoutResult(emptyList(), emptyMap(), "root", -30f, -15f, width - 30f, height - 15f)

    @Test fun moveClippedBranchIntoTheViewportWithoutChangingFontSize() {
        val tree = layout(230f, 30f)
        assertEquals(MmViewport(85f, 0f, 1f), tree.initialViewport(369f, 549f, 0f, 0f))
        assertEquals(MmViewport(0f, 0f, 1f), tree.initialViewport(740f, 549f, 0f, 0f))
    }

    @Test fun fitSmallOverflowButKeepLargeDocumentsReadable() {
        val frame = layout(400f, 30f).initialViewport(369f, 549f, 0f, 0f)
        assertEquals(337f / 400f, frame.zoom, 0.001f)
        val tall = layout(30f, 300f).initialViewport(369f, 295f, 0f, 0f)
        assertEquals(263f / 300f, tall.zoom, 0.001f)
        val huge = layout(2000f, 1200f).initialViewport(369f, 549f, 0f, 0f)
        assertEquals(MmViewport(0f, 0f, 1f), huge)
        assertFalse(layout(40f, 30f).allNodesVisible(369, 549, 1f, 180f, 250f))
        assertTrue(frame.centerX > 0f)
    }
}
