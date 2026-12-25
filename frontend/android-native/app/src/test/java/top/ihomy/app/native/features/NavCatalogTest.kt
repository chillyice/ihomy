package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.features.main.ModuleDestination
import top.ihomy.app.nativeclient.features.main.ModuleEntry
import top.ihomy.app.nativeclient.features.main.NativeTabTarget
import top.ihomy.app.nativeclient.features.main.NavCatalog

class NavCatalogTest {
    @Test
    fun normalizeCategoryMapsLegacyValues() {
        assertEquals("content", NavCatalog.normalizeCategory("album"))
        assertEquals("family", NavCatalog.normalizeCategory("social"))
        assertEquals("life", NavCatalog.normalizeCategory(null))
        assertEquals("life", NavCatalog.normalizeCategory(""))
        assertEquals("system", NavCatalog.normalizeCategory("system"))
    }

    @Test
    fun entriesFiltersUnknownDisabledAndOpsThenAppendsVirtualEntries() {
        val modules = listOf(
            HomeModule(id = 1, code = "blog", title = "小窝", category = "content", sortOrder = 10, enabled = 1),
            HomeModule(id = 2, code = "album", title = "相册", category = "album", sortOrder = 20, enabled = 1),
            HomeModule(id = 3, code = "ops", title = "运维", category = "system", sortOrder = 1, enabled = 1),
            HomeModule(id = 4, code = "unknown", title = "外星", category = "life", sortOrder = 2, enabled = 1),
            HomeModule(id = 5, code = "chat", title = "聊天室", category = "social", sortOrder = 30, enabled = 0),
            HomeModule(id = 6, code = "reminder", title = "", category = "life", sortOrder = 40, enabled = 1),
            HomeModule(id = 7, code = "games", title = "游戏", category = "", sortOrder = 50, enabled = 1),
        )
        val entries = NavCatalog.entries(modules)
        val codes = entries.map { it.code }

        assertEquals(listOf("blog", "weather", "album", "reminder", "games", "settings", "help"), codes)
        assertFalse(codes.contains("ops"))
        assertFalse(codes.contains("unknown"))
        assertFalse(codes.contains("chat"))

        val reminder = entries.first { it.code == "reminder" }
        assertEquals("提醒", reminder.title)
        assertEquals("/reminder", reminder.path)
        val album = entries.first { it.code == "album" }
        assertEquals("content", album.category)
        val games = entries.first { it.code == "games" }
        assertEquals("life", games.category)
        assertEquals("游戏", games.title)
    }

    @Test
    fun entriesDoesNotDuplicateExistingWeatherOrHelp() {
        val modules = listOf(
            HomeModule(id = 1, code = "weather", title = "天气", category = "life", sortOrder = 5, enabled = 1),
            HomeModule(id = 2, code = "help", title = "帮助", category = "system", sortOrder = 6, enabled = 1),
        )
        val entries = NavCatalog.entries(modules)
        assertEquals(listOf("weather", "help", "settings"), entries.map { it.code })
    }

    @Test
    fun groupsFollowGroupOrderAndDropEmpty() {
        val entries = listOf(
            ModuleEntry("blog", "小窝", "/blog", "content", 10),
            ModuleEntry("weather", "天气", "/weather", "life", 15),
            ModuleEntry("task", "任务", "/task", "life", 20),
            ModuleEntry("help", "帮助", "/help", "system", 92),
        )
        val groups = NavCatalog.groups(entries)
        assertEquals(listOf("content", "life", "system"), groups.map { it.first })
        assertEquals(listOf("weather", "task"), groups[1].second.map { it.code })
    }

    @Test
    fun destinationForMapsNativeTabs() {
        fun dest(code: String, path: String) =
            NavCatalog.destinationFor(ModuleEntry(code, code, path, "life", 1))

        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.ALBUM),
            dest("album", "/album"),
        )
        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.SCHEDULE),
            dest("reminder", "/reminder"),
        )
        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.SCHEDULE),
            dest("plan", "/plan"),
        )
        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.SCHEDULE),
            dest("anniversary", "/anniversary"),
        )
        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.TASKS),
            dest("task", "/task"),
        )
        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.MEMBERS),
            dest("member", "/member"),
        )
        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.MEMBERS),
            dest("tree", "/tree"),
        )
        assertEquals(
            ModuleDestination.NativeTarget(NativeTabTarget.SETTINGS),
            dest("settings", "/settings"),
        )
        assertEquals(
            ModuleDestination.WebTarget("/blog", "小窝"),
            NavCatalog.destinationFor(ModuleEntry("blog", "小窝", "/blog", "content", 10)),
        )
        assertEquals(
            ModuleDestination.WebTarget("/games", "游戏"),
            NavCatalog.destinationFor(ModuleEntry("games", "游戏", "/games", "life", 1)),
        )
    }

    @Test
    fun everyNavPathHasFallbackTitleOrServerTitle() {
        // 已知模块都应有兜底标题,新增路由时提醒同步
        val missing = NavCatalog.NAV_PATHS.keys
            .filter { it != "ops" && !NavCatalog.FALLBACK_TITLES.containsKey(it) }
        assertTrue("缺少兜底标题: $missing", missing.isEmpty())
    }
}
