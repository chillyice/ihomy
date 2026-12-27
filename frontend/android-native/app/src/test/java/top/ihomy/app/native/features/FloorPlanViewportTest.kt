package top.ihomy.app.nativeclient.features.item

import org.junit.Assert.*
import org.junit.Test

class FloorPlanViewportTest {
    private val room = Room(geometry = polyToJson(listOf(Pt(0f, 0f), Pt(420f, 0f), Pt(420f, 310f), Pt(0f, 310f))))

    @Test fun delayedPlanReplacesTheEmptyViewport() {
        val content = FloorPlanBounds.measure(listOf(room, Room()), listOf(Furniture(x = 9000.0, y = 8000.0)))
        assertEquals(1, content.drawnRooms)
        assertEquals(BBox(0f, 0f, 420f, 310f), content.box)
        assertNull(FloorPlanViewport.fit(0, 0, content.box))
        for ((w, h) in listOf(728 to 1170, 1050 to 590)) {
            val empty = FloorPlanViewport.fit(w, h, null)!!
            assertFalse(empty.isCentered(w, h, content.box))
            val ready = FloorPlanViewport.fit(w, h, content.box)!!
            assertTrue(ready.isCentered(w, h, content.box))
            assertFalse(ready.copy(tx = ready.tx + w / 4f).isCentered(w, h, content.box))
        }
    }

    @Test fun negativeCoordinatesImageAndFurnitureAffectTheSameFit() {
        val chair = Furniture(roomId = 1, x = -300.0, y = 220.0, w = 50.0, h = 580.0)
        val content = FloorPlanBounds.measure(listOf(room), listOf(chair))
        assertEquals(BBox(-300f, 0f, 420f, 800f), content.box)
        val full = content.withImage(500, 300, ImageTransform(-160f, -300f, 2f))
        assertEquals(BBox(-300f, -300f, 840f, 800f), full)
        assertTrue(FloorPlanViewport.fit(450, 600, full)!!.isCentered(450, 600, full))
        assertFalse(FloorPlanViewport.fit(450, 600, full)!!.isCentered(600, 450, full))
        assertTrue(FloorPlanViewport.fit(600, 450, full)!!.isCentered(600, 450, full))
    }

    @Test fun floorPickerIncludesRoomsWithoutAnImage() {
        assertEquals(listOf(1, -1), floorsOf(null, listOf(1, -1), 1))
        assertEquals(1, pickDefaultFloor(null, listOf(1, -1)))
    }
}
