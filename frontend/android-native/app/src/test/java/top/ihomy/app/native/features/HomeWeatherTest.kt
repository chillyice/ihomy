package top.ihomy.app.nativeclient.features

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.features.home.*
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import top.ihomy.app.nativeclient.features.weather.WeatherNow
import top.ihomy.app.nativeclient.features.weather.weatherMetricColumns
import top.ihomy.app.nativeclient.features.weather.weatherNeedsRefresh

class HomeWeatherTest {
    @Test fun gridLeavesEarlierGapsEmptyAndStacksAgainstTallPhotos() {
        fun positions(vararg entries: WarmLayoutEntry) =
            packWarmPlacements(entries.mapNotNull(::resolveWarmWidget)).map { it.col to it.row }
        assertEquals(
            listOf(0 to 0, 8 to 0, 8 to 3, 0 to 6, 4 to 6),
            positions(
                WarmLayoutEntry("photos:carousel", 8, 6), WarmLayoutEntry("reminder", 4, 3),
                WarmLayoutEntry("feed", 4, 3), WarmLayoutEntry("task"), WarmLayoutEntry("wish"),
            ),
        )
        assertEquals(
            listOf(0 to 0, 0 to 2, 8 to 2),
            positions(WarmLayoutEntry("feed", 8), WarmLayoutEntry("photos", 8), WarmLayoutEntry("task")),
        )
    }

    @Test fun invalidSizesUseDefaultsAndAccountCachesDoNotOverlap() {
        val raw = """[{"id":"photos","span":500,"row":-1},"photos","__preview__","unknown"]"""
        assertEquals(listOf(WarmLayoutEntry("photos", 4, 2)), parseWarmLayout(raw))
        assertNotEquals(HomePrefs.cacheKey("layout", 4), HomePrefs.cacheKey("layout", 5))
        assertNotEquals(HomePrefs.cacheKey("layout", 4), HomePrefs.cacheKey("layout", null))
    }

    @Test fun recentCardsRejectOtherUsersHiddenModulesExpiredRecordsAndExternalUrls() {
        val raw = """{"uid":4,"items":[
            {"kind":"BOOK","id":13,"at":90000000,"title":"书","progress":42},
            {"kind":"CINEMA","id":"14","episodeId":"77","at":90000001,"title":"剧"},
            {"kind":"GAME","id":"/games/sudoku","at":90000002,"title":"数独"},
            {"kind":"GAME","id":"https://invalid.example","at":90000002,"title":"外链"},
            {"kind":"DIARY","id":1,"at":1,"title":"旧日记"}]}"""
        assertEquals(
            listOf("/cinema/14?ep=77", "/library?book=13"),
            recentActivities(raw, 4, 91_000_000) { it != "game:sudoku" }.map { it.path },
        )
        assertTrue(recentActivities(raw, 3, 91_000_000) { true }.isEmpty())
    }

    @Test fun mergingRecentActivitiesKeepsNewerRemoteProgressAndOtherDevices() {
        val local = """{"uid":4,"items":[{"kind":"BOOK","id":"13","at":100,"title":"书"}]}"""
        val remote = """{"uid":4,"items":[{"kind":"BOOK","id":13,"at":120,"title":"书","progress":42},
            {"kind":"CINEMA","id":"14","episodeId":"77","at":105,"title":"剧"}]}"""
        val next = HomeJson.parseToJsonElement("""{"kind":"BOOK","id":"13","at":130,"title":"书"}""").jsonObject
        val merged = mergeRecentRecords(4, local, remote, next)
        val rows = recentActivities(merged, 4, 140) { true }
        assertEquals(listOf("/library?book=13", "/cinema/14?ep=77"), rows.map { it.path })
        assertEquals("在读书 · 42%", rows.first().action)
        assertEquals(130L, rows.first().at)
        val other = HomeJson.parseToJsonElement(mergeRecentRecords(5, local, remote)).jsonObject
        assertTrue(other.getValue("items").jsonArray.isEmpty())
    }

    @Test fun morningWaitsForOrdinaryUsersAndDoesNotInterruptACall() {
        val user = AuthUser(id = 7, role = "OWNER", isOps = true)
        val day = "2026-12-26"
        fun allow(
            account: AuthUser? = user,
            last: String? = "2026-12-25",
            enabled: Boolean = true,
            child: Boolean = false,
            call: Boolean = false,
        ) = shouldShowMorning(account, enabled, last, day, child, call)
        assertTrue(allow())
        assertFalse(allow(null))
        assertFalse(allow(user.copy(role = "OPS")))
        assertFalse(allow(user.copy(mustChangePassword = true)))
        assertFalse(allow(last = day))
        assertFalse(allow(enabled = false))
        assertFalse(allow(child = true))
        assertFalse(allow(call = true))
    }

    @Test fun agendaKeepsPlanProgressAndUndatedTaskCompletion() {
        val agenda = buildAgenda(TodayResponse(
            plans = listOf(TodayPlanRow(id = 1, doneCount = 1, totalCount = 3)),
            reminders = listOf(TodayReminderRow(id = 1, fromPlan = true)),
            undated = listOf(TodayUndatedRow(id = 2, kind = "PLAN_TASK", done = true, planTitle = "周计划")),
        ))
        val plan = agenda.first()
        assertFalse(plan.canToggle)
        assertEquals(1 to 3, plan.doneCount to plan.totalCount)
        val task = agenda.single { it.kind == "task" }
        assertTrue(task.undated && task.canToggle && task.done)
        assertEquals("周计划", task.planTitle)
        assertTrue(agenda.single { it.kind == "reminder" }.fromPlan)
    }

    @Test fun weatherScenesHonorIconOverridesAndFallbackToLocalAssets() {
        fun scene(icon: String) = morningScene(WeatherDetail(now = WeatherNow(iconCode = icon, condition = "RAIN")))
        assertEquals("overcast", scene("104"))
        assertEquals("thunder", scene("303"))
        assertEquals("clear", scene("150"))
        assertEquals("rain", scene("305"))
        assertEquals("file:///android_asset/clear-night.webp", sceneAsset(morningScene(null), night = true))
    }

    @Test fun weatherMetricsAndRefreshUseTheSameBreakpointsAsWeb() {
        assertEquals(2, weatherMetricColumns(400, 360f))
        assertEquals(4, weatherMetricColumns(1280, 789f))
        assertEquals(5, weatherMetricColumns(1280, 790f))
        assertTrue(weatherNeedsRefresh(100, null, false))
        assertFalse(weatherNeedsRefresh(1_800_099, 100, false))
        assertTrue(weatherNeedsRefresh(1_800_100, 100, false))
        assertTrue(weatherNeedsRefresh(101, 100, true))
        assertTrue(weatherNeedsRefresh(90, 100, false))
    }
}
