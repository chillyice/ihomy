package top.ihomy.app.nativeclient.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.features.album.shareId
import top.ihomy.app.nativeclient.features.home.PublicHomePhoto
import top.ihomy.app.nativeclient.features.home.TodayPlanRow
import top.ihomy.app.nativeclient.features.home.TodayReminderRow
import top.ihomy.app.nativeclient.features.home.TodayResponse
import top.ihomy.app.nativeclient.features.home.TodayUndatedRow
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.random.Random

class WindowDeskObjectsTest {
    private val morning = LocalDateTime.of(2026, 12, 26, 9, 0)
    private val modules = listOf("plan", "chat", "album", "kitchen", "music", "diary", "library").map { HomeModule(code = it) }
    private val gates = FeatureGates(emptyMap(), "normal")
    private val prefs = WindowDeskPrefs()
    private val photo = PublicHomePhoto(
        id = 13L, albumId = 32L, familyId = 42L, url = "/files/p.jpg", createdAt = "2026-12-20 00:00:00",
    )

    @Test
    fun onlyAllowCurrentFamilyRecentPhotosFromTrustedLocations() {
        assertEquals(AppConfig.webOrigin + photo.url, deskPhotoUrl(photo, 42L, morning))
        for (row in listOf(
            photo.copy(createdAt = "2026-12-19 23:59:59"), photo.copy(createdAt = "2026-12-26T09:00:01"),
            photo.copy(createdAt = "broken"), photo.copy(url = "https://example.invalid/files/test.png"),
            photo.copy(url = "/files/../api/private"), photo.copy(url = "/api/storage/file-signed-extra"),
            photo.copy(familyId = 1L), photo.copy(albumId = null), photo.copy(id = 0),
        )) assertNull(deskPhotoUrl(row, 42L, morning))
        val candidates = deskObjects(prefs, modules, gates, false, 1, morning, 42L,
            listOf(photo, photo, photo.copy(id = 18L), photo.copy(url = "/demo/123.jpg")))
        assertEquals("/album/32?p=" + shareId(13), candidates.single { it.kind == "photo" }.path)
    }

    @Test
    fun useAllowedDestinationOrDefaultAndHonorGatesAndChildMode() {
        val mapped = WindowDeskPrefs(destinations = mapOf("cup" to "/kitchen", "fruit" to "https://example.invalid"))
        val normal = deskObjects(mapped, modules, gates, false, 5, morning, 42L)
        assertEquals("/kitchen", normal.first { it.kind == "cup" }.path)
        assertEquals("/kitchen/ingredients", normal.first { it.kind == "fruit" }.path)
        val hidden = deskObjects(mapped, modules, gates.copy(values = mapOf("kitchen" to "off")), false, 5, morning, 42L)
        assertEquals("/weather", hidden.first { it.kind == "cup" }.path)
        assertFalse(hidden.any { it.path.startsWith("/kitchen") })
        val child = deskObjects(mapped, modules, gates, true, 5, morning, 42L, notices = 2, messages = 1L)
        assertFalse(child.any { it.kind in setOf("leaf", "fruit", "recipe", "phone", "envelope") })
        assertTrue(deskObjects(mapped.copy(enabled = false), modules, gates, false, 5, morning, 42L).isEmpty())
    }

    @Test
    fun stableArtUsesTimeAndDayWithoutLosingRoutes() {
        val a = deskObjects(prefs, modules, gates, false, 77, morning, 42L)
        val b = deskObjects(prefs, modules, gates, false, 77, morning.withMonth(7).withHour(12), 42L)
        assertEquals(a, deskObjects(prefs, modules, gates, false, 77, morning, 42L))
        fun art(items: List<DeskObject>, name: String) = items.single { it.kind == name }.art
        assertEquals("coffee", art(a, "cup"))
        assertEquals("tea", art(b, "cup"))
        assertEquals("leaf-winter", art(a, "leaf"))
        assertEquals("fruit-peach", art(b, "fruit"))
        assertEquals(art(a, "journal"), art(b, "journal"))
        assertEquals("/plan?date=2026-12-26", a.single { it.kind == "leaf" }.path)
    }

    @Test
    fun dynamicLinksRequireFamilyAndOnlyUseActionableItems() {
        val today = TodayResponse(
            plans = listOf(TodayPlanRow(7)),
            reminders = listOf(TodayReminderRow(id = 11L, planId = 7L)),
            undated = listOf(TodayUndatedRow(id = 12L, done = true, kind = "PLAN")),
        )
        val list = deskObjects(prefs, modules, gates, false, 5, morning, 42L, listOf(photo), today, 1, 2)
        assertEquals("/plan?tab=plan&focus=7", list.single { it.kind == "note" }.path)
        assertEquals("/notification", list.single { it.kind == "envelope" }.path)
        assertEquals("/chat", list.single { it.kind == "phone" }.path)
        val none = deskObjects(prefs, modules, gates, false, 5, morning, null, listOf(photo), today, 1, 2)
        assertFalse(none.any { it.kind in listOf("photo", "note", "phone", "envelope") })
    }

    @Test
    fun portraitWorkPagesLeaveAllContentAndPhotoTitlesClear() {
        val items = deskObjects(prefs, modules, gates, false, 5, morning, 42L)
        for (seed in 0..50) {
            val plan = sampleDeskSlots(Random(seed), minimumCount = 1)
            val seats = deskSeats(items, plan, 820f, 980f, 0f, 48f, withinMargin = true)
            assertTrue(seats.isNotEmpty())
            for (seat in seats) {
                assertTrue(seat.hitWidth >= 48f)
                assertTrue(seat.centerX + seat.hitWidth / 2 <= 48f || seat.centerX - seat.hitWidth / 2 >= 772f)
            }
            assertTrue(deskSeats(items, plan, 820f, 980f, 0f, 20f, withinMargin = true).isEmpty())
        }
    }

    @Test
    fun phoneOnlyPeeksFromTheEdgeOnBrowsingPages() {
        val items = deskObjects(prefs, modules, gates, false, 5, morning, 42L)
        val plan = sampleDeskSlots(Random(42), minimumCount = 1)
        assertTrue(phoneDeskAllowed("/home"))
        assertTrue(phoneDeskAllowed("/plan?date=2026-12-20"))
        for (path in listOf("/album/3", "/blog/edit/12", "/chat", "/games/play/1", "/vault", "/item", "/ops")) {
            assertTrue(!phoneDeskAllowed(path))
        }
        assertTrue(phoneDeskSeats(items, plan, 750f, 320f).isEmpty())
        for (width in listOf(320f, 393f, 440f)) {
            val seats = phoneDeskSeats(items, plan, width, 560f)
            assertTrue(seats.isNotEmpty())
            for (seat in seats) {
                assertEquals(28f, seat.hitWidth, .01f)
                assertTrue(seat.centerX == 14f || seat.centerX == width - 14)
                val moved = seat.moved(if (seat.leftEdge) width else 0f, 290f, 0f, width, 560f)
                assertNotEquals(seat.leftEdge, moved.leftEdge)
                assertTrue(moved.shift().isFinite())
            }
        }
    }

    @Test
    fun tabletSlotsStayInsideRailsAndKeepVisibleDragTargets() {
        val items = deskObjects(prefs, modules, gates, false, 5, morning, 42L)
        assertTrue(deskSeats(items, sampleDeskSlots(minimumCount = 1), 289f, 600f, 0f, 20f).isEmpty())
        for ((width, height) in listOf(768f to 920f, 1280f to 640f, 1800f to 760f)) {
            for (seed in 0..50) {
                val plan = sampleDeskSlots(Random(seed), minimumCount = 1)
                val seats = deskSeats(items, plan, width, height, 0f, maxOf(20f, (width - 1140f) / 2))
                assertTrue(seats.size in 1..plan.size)
                for ((i, seat) in seats.withIndex()) {
                    assertTrue(seat.centerX - seat.hitWidth / 2 >= 0)
                    assertTrue(seat.centerX + seat.hitWidth / 2 <= width)
                    assertTrue(seat.centerY - seat.size / 2 >= 0)
                    assertTrue(seat.centerY + seat.size / 2 <= height)
                    assertTrue(seat.hitWidth >= 44)
                    assertTrue(seat.shift().isFinite())
                    assertTrue(seats.take(i).none {
                        abs(it.centerX - seat.centerX) < (it.hitWidth + seat.hitWidth) / 2 &&
                            abs(it.centerY - seat.centerY) < (it.size + seat.size) / 2
                    })
                    val moved = seat.moved(if (seat.leftEdge) width + 10 else -10f, -100f, 0f, width, height)
                    assertNotEquals(seat.leftEdge, moved.leftEdge)
                    assertEquals(seat.size / 2, moved.centerY, .01f)
                    assertEquals(seat.item, moved.item)
                }
            }
        }
    }
}
