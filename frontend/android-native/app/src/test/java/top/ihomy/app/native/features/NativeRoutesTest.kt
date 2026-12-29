package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import top.ihomy.app.nativeclient.core.config.AppConfig
import org.junit.Test
import top.ihomy.app.nativeclient.core.parsePublicShareLink
import top.ihomy.app.nativeclient.features.main.NativeRoute
import top.ihomy.app.nativeclient.features.main.NativeRoutes

class NativeRoutesTest {
    @Test
    fun publicLinksKeepMemberNavigationWithoutUpgradingToPrivateRoutes() {
        for ((url, path) in listOf(
            "ihomy://album/shared/qa_token?p=sk3" to "/album/shared/qa_token?p=sk3",
            "ihomy-app:///health/shared/test_1" to "/health/shared/test_1",
            "${AppConfig.webOrigin}/album/shared/qa_token" to "/album/shared/qa_token",
        )) {
            assertEquals(route(path), NativeRoutes.forPublicShare(requireNotNull(parsePublicShareLink(url))))
        }
        assertNull(parsePublicShareLink("https://foreign.invalid/album/shared/qa_token"))
        if (AppConfig.webOrigin != "https://ihomy.top") {
            assertNull(parsePublicShareLink("https://ihomy.top/album/shared/qa_token"))
        }
        val callback = "/storage/baidu/callback?error=access_denied"
        assertEquals(NativeRoute.Web(callback, "百度网盘授权"), route(callback))
    }

    @Test
    fun avoidsFloatingControlsOnlyOnKitchenAndTagPages() {
        for (path in listOf("/kitchen", "/kitchen/recipe/7/edit", "/kitchen/meal?day=2026-12-29", "/touch?new=1", "/n/Qwerty1234567890_ab-CD")) {
            assertEquals(path, true, NativeRoutes.isKitchenOrTouch(path))
        }
        for (path in listOf("/kitchens", "/touchscreen", "/notification", "/tools?path=/kitchen", "/album")) {
            assertEquals(path, false, NativeRoutes.isKitchenOrTouch(path))
        }
    }

    @Test
    fun touchLinksUseAuthenticatedSiteNotThePublicShareRoute() {
        val path = "/n/Qwerty1234567890_ab-CD"
        assertNull(parsePublicShareLink("${AppConfig.webOrigin}$path"))
        assertEquals(NativeRoute.Web(path, ""), route(path))
        val stack = mutableListOf<NativeRoute>(route(path))
        NativeRoutes.push(stack, NativeRoute.RecipeDetail(73001, fromTag = true))
        assertEquals(listOf(NativeRoute.RecipeDetail(73001, fromTag = true)), stack)
        NativeRoutes.push(stack, route("/kitchen/recipe/73001/edit"))
        assertEquals(NativeRoute.RecipeDetail(73001), stack.first())
        assertEquals(NativeRoute.Web("/touch?kind=BOOK&id=5", ""), route("/touch?kind=BOOK&id=5"))
    }

    @Test
    fun shortcutsUseWebPrecedenceAndDoNotReplayOnBack() {
        assertEquals(NativeRoute.Book("loan", "new"), route("/book?tab=loan&voice=1&new=1"))
        assertEquals(NativeRoute.Book(null, "voice"), route("/book?voice=1"))
        assertEquals(NativeRoute.Book(), route("/book?new=0&voice=true"))
        assertEquals(NativeRoute.Wish(true), route("/wish?shopping=1"))
        assertEquals("TASK", (route("/plan?tab=plan&type=TASK") as NativeRoute.SchedulePage).type)
        val stack = mutableListOf<NativeRoute>(NativeRoute.Book())
        NativeRoutes.push(stack, route("/book?voice=1"))
        NativeRoutes.push(stack, route("/book?voice=1"))
        assertEquals(listOf(NativeRoute.Book(null, "voice", 2)), stack)
        NativeRoutes.push(stack, route("/wish?shopping=1"))
        NativeRoutes.push(stack, route("/wish?shopping=1"))
        NativeRoutes.push(stack, route("/settings"))
        assertEquals(listOf(NativeRoute.Book("book"), NativeRoute.Wish(), NativeRoute.Settings()), stack)
    }

    @Test
    fun cascadeIsReopenedOnNewLinkButNotOnBack() {
        val stack = mutableListOf(route("/album"))
        NativeRoutes.push(stack, route("/cascade"))
        NativeRoutes.push(stack, route("/album?cascade=1"))
        assertEquals(listOf(NativeRoute.AlbumList(openCascade = true, activation = 2)), stack)
        NativeRoutes.push(stack, route("/settings"))
        assertEquals(listOf(route("/album"), route("/settings")), stack)
        stack.removeAt(stack.lastIndex)
        NativeRoutes.push(stack, route("/cascade"))
        NativeRoutes.push(stack, route("/album"))
        assertEquals(listOf(route("/album")), stack)
    }

    @Test
    fun memberTabsShareOneBackStackEntry() {
        val stack = mutableListOf<NativeRoute>(NativeRoute.Members)
        NativeRoutes.push(stack, route("/tree"))
        assertEquals(listOf(NativeRoute.Tree), stack)
        NativeRoutes.push(stack, route("/member"))
        assertEquals(listOf(NativeRoute.Members), stack)
    }

    @Test
    fun privacyLinksResolveToAccountAppropriatePanel() {
        assertEquals(NativeRoute.Settings("privacy"), route("/privacy?review=1"))
        assertEquals("/ops?tab=review", (NativeRoutes.routeFor("/privacy?review=1", "", isOps = true) as NativeRoute.Web).path)
        assertEquals("/ops?tab=privacy", (NativeRoutes.routeFor("/privacy", "", pureOps = true) as NativeRoute.Web).path)
    }

    @Test
    fun standaloneProductsRetainTheirOwnShell() {
        for (page in listOf("/kada", "/bit_pouch", "/wallpaper#faq", "/bit-pouch/tools", "/bit-pouch/tools/time?q=1")) {
            assertEquals(page, true, NativeRoutes.isStandalone(page))
            assertEquals(page, true, NativeRoutes.isImmersive(page))
        }
        for (page in listOf("/app", "/games", "/bit-pouch/tools-extra", "/settings")) {
            assertEquals(page, false, NativeRoutes.isStandalone(page))
        }
    }

    @Test
    fun hidesNavigationOnlyForGameStagesAndImmersiveTools() {
        for (path in listOf("/games", "/games/room/15", "/games/match/4", "/tools", "/tools/gba-manual")) {
            assertEquals(path, false, NativeRoutes.isImmersive(path))
        }
        for (path in listOf("/games/play/72", "/games/cards/spider", "/games/mahjong3d", "/tools/gba?game=2", "/tools/flash#player", "/tools/light-lab")) {
            assertEquals(path, true, NativeRoutes.isImmersive(path))
        }
    }

    private fun route(path: String, title: String = "") = NativeRoutes.routeFor(path, title)

    @Test
    fun blogPathsMapToNativeRoutes() {
        assertEquals(NativeRoute.BlogList, route("/blog"))
        assertEquals(NativeRoute.BlogEdit(null), route("/blog/edit"))
        assertEquals(NativeRoute.BlogEdit(12L), route("/blog/edit/12"))
        assertEquals(NativeRoute.BlogDetail(34L, "小窝"), route("/blog/34", "小窝"))
        // 非法/无关路径回落 WebView
        assertEquals(NativeRoute.Web("/blog/abc", "小窝"), route("/blog/abc", "小窝"))
        assertEquals(NativeRoute.Web("/blog/34/extra", "小窝"), route("/blog/34/extra", "小窝"))
    }

    @Test
    fun diaryPathsMapToNativeRoutesAndReadEntryQuery() {
        assertEquals(NativeRoute.DiaryList, route("/diary"))
        assertEquals(NativeRoute.DiaryEdit(null), route("/diary/edit"))
        assertEquals(NativeRoute.DiaryEdit(7L), route("/diary/edit/7"))
        assertEquals(NativeRoute.DiaryBook(5L, null), route("/diary/book/5"))
        assertEquals(NativeRoute.DiaryBook(5L, 7L), route("/diary/book/5?entry=7"))
        assertEquals(NativeRoute.BlogEdit(9L), route("/blog/edit/9?from=list"))
        assertEquals(NativeRoute.Web("/diary/book/xyz", "日记本"), route("/diary/book/xyz", "日记本"))
    }

    @Test
    fun toolPagesMapToNativeRoutes() {
        assertEquals(NativeRoute.Tool("mindmap"), route("/tools/mindmap"))
        assertEquals(NativeRoute.Tool("mindmap", 12L), route("/tools/mindmap/12"))
        assertEquals(NativeRoute.Tool("pdf"), route("/tools/pdf"))
        assertEquals(NativeRoute.Tool("image"), route("/tools/image"))
        assertEquals(NativeRoute.Tool("file"), route("/tools/file"))
        assertEquals(NativeRoute.Tool("color"), route("/tools/color"))
        assertEquals(NativeRoute.Tool("unit"), route("/tools/unit"))
        assertEquals(NativeRoute.Tool("world-time"), route("/tools/world-time"))
        assertEquals(NativeRoute.Tool("almanac"), route("/tools/almanac"))
        assertEquals(NativeRoute.Tool("markdown"), route("/tools/markdown"))
        assertEquals(NativeRoute.Tool("loan"), route("/tools/loan"))
        assertEquals(NativeRoute.Web("/tools/mindmap/abc", "脑图"), route("/tools/mindmap/abc", "脑图"))
        assertEquals(NativeRoute.Web("/tools/light-lab", "光影实验台"), route("/tools/light-lab", "光影实验台"))
    }

    @Test
    fun existingNativePagesStayMapped() {
        assertEquals(NativeRoute.Announcement(), route("/announcement"))
        assertEquals(NativeRoute.Announcement("3", "7"), route("/announcement?hid=3&home_id=7"))
        assertEquals(NativeRoute.MePage, route("/me"))
        assertEquals(NativeRoute.Points, route("/points"))
        assertEquals(NativeRoute.Achievements, route("/achievements"))
        assertEquals(NativeRoute.Recycle, route("/recycle"))
        assertEquals(NativeRoute.Wish(), route("/wish"))
    }

    @Test
    fun iotVaultSharedHelpPathsMapToNativeRoutes() {
        assertEquals(NativeRoute.Iot, route("/iot"))
        assertEquals(NativeRoute.Shared, route("/shared"))
        assertEquals(NativeRoute.Vault(), route("/vault"))
        assertEquals(
            NativeRoute.Vault(
                initialCreate = true,
                initialName = "家/宽带",
                initialUrl = "https://a.b/login?a=1",
                initialCategory = "SITE",
            ),
            route("/vault?create=1&name=%E5%AE%B6%2F%E5%AE%BD%E5%B8%A6&url=https%3A%2F%2Fa.b%2Flogin%3Fa%3D1&category=SITE"),
        )
        // 帮助页 #health 锚点(可能带 query)
        assertEquals(NativeRoute.Help("health"), route("/help#health"))
        assertEquals(NativeRoute.Help("health"), route("/help?from=settings#health"))
        assertEquals(NativeRoute.Help(null), route("/help"))
        // 非精确路径仍回落 WebView
        assertEquals(NativeRoute.Web("/iot/extra", "智能家居"), route("/iot/extra", "智能家居"))
        assertEquals(NativeRoute.Web("/shared/extra", "分享"), route("/shared/extra", "分享"))
    }

    @Test
    fun remainingModulePathsMapToNativeRoutes() {
        assertEquals(NativeRoute.Tree, route("/tree"))
        assertEquals(NativeRoute.Chat(null), route("/chat"))
        assertEquals(NativeRoute.Chat(42L), route("/chat?peerId=42"))
        assertEquals(NativeRoute.Kitchen, route("/kitchen"))
        assertEquals(NativeRoute.KitchenIngredients, route("/kitchen/ingredients"))
        assertEquals(NativeRoute.RecipeDetail(7L), route("/kitchen/recipe/7"))
        assertEquals(NativeRoute.RecipeEdit(null), route("/kitchen/recipe/new"))
        assertEquals(NativeRoute.RecipeEdit(7L), route("/kitchen/recipe/7/edit"))
        assertEquals(NativeRoute.StorageFiles, route("/storage/files"))
        assertEquals(NativeRoute.Health(), route("/health"))
        assertEquals(NativeRoute.Health("sleep", "HEART_RATE"), route("/health?tab=sleep&metric=HEART_RATE"))
        assertEquals(NativeRoute.HealthShared("tok_123"), route("/health/shared/tok_123"))
        assertEquals(NativeRoute.Web("/health/shared/a/b", "健康报表"), route("/health/shared/a/b", "健康报表"))
        assertEquals(NativeRoute.Item(), route("/item"))
        assertEquals(NativeRoute.Item(search = true, map = true), route("/item?focus=search&view=map"))
        assertEquals(NativeRoute.LibraryList(null), route("/library"))
        assertEquals(NativeRoute.LibraryList(12L), route("/library?book=12"))
        assertEquals(NativeRoute.LibraryEdit(null), route("/library/edit"))
        assertEquals(NativeRoute.LibraryEdit(5L), route("/library/edit/5"))
        assertEquals(NativeRoute.Book(null), route("/book"))
        assertEquals(NativeRoute.Book("loan"), route("/book?tab=loan"))
        assertEquals(NativeRoute.Settings(null), route("/settings"))
        assertEquals(NativeRoute.Settings("health"), route("/settings?tab=health"))
        assertEquals(NativeRoute.AlbumList(), route("/album"))
        assertEquals(NativeRoute.AlbumList(openCascade = true), route("/album?cascade=1"))
        assertEquals(NativeRoute.AlbumList(openCascade = true), route("/cascade"))
        assertEquals(NativeRoute.AlbumShared("share_tok"), route("/album/shared/share_tok"))
        assertEquals(NativeRoute.AlbumShared("a", "sk3"), route("/album/shared/a?p=sk3"))
        assertEquals(NativeRoute.AlbumDetail(1L, "相册", "sk3"), route("/album/1?p=sk3", "相册"))
        assertEquals(NativeRoute.AlbumShared("a"), route("/album/shared/a?p=%2F"))
        assertEquals(NativeRoute.Web("/album/shared/a/b", "相册分享"), route("/album/shared/a/b", "相册分享"))
        assertEquals(NativeRoute.AlbumDetail(5L, "相册"), route("/album/5"))
        assertEquals(NativeRoute.Tasks, route("/task"))
        assertEquals(NativeRoute.Members, route("/member"))
        assertEquals(NativeRoute.Tree, route("/member?tab=tree"))
        assertEquals(NativeRoute.Notifications, route("/notification"))
        assertEquals(
            NativeRoute.SchedulePage("plan", tab = "anniversary", date = "2026-12-26", focus = 3L, isNew = true, kind = "ANNIVERSARY", kindId = 9L),
            route("/plan?tab=anniversary&date=2026-12-26&focus=3&new=1&kind=ANNIVERSARY&id=9"),
        )
        assertEquals(NativeRoute.SchedulePage("anniversary", tab = "anniversary"), route("/anniversary"))
        assertEquals(NativeRoute.SchedulePage("reminder", tab = "today"), route("/reminder"))
        assertEquals(NativeRoute.Weather, route("/weather"))
        assertEquals(NativeRoute.Tools, route("/tools"))
        assertEquals(NativeRoute.AiPlayground(null), route("/tools/ai-playground"))
        assertEquals(
            NativeRoute.AiPlayground("weather-background"),
            route("/tools/ai-playground#weather-background"),
        )
        assertEquals(NativeRoute.Music, route("/music"))
        assertEquals(NativeRoute.Cinema, route("/cinema"))
        assertEquals(NativeRoute.CinemaDetail(9L), route("/cinema/9"))
        val work = "8bbcf103abcd0101b2b2b2b28bbcf103"
        assertEquals(NativeRoute.CinemaMediaDetail(work), route("/cinema/$work"))
        assertEquals(NativeRoute.CinemaMediaDetail("9", work), route("/cinema/9?ep=$work"))
        assertEquals(NativeRoute.CinemaMediaDetail(work, "13"), route("/cinema/$work?ep=13"))
        assertEquals(NativeRoute.CinemaMediaDetail(work), route("/cinema/$work?ep=wrong"))
        // 长尾子路径仍回落 WebView
        assertEquals(NativeRoute.Web("/kitchen/recipe/abc", "厨房"), route("/kitchen/recipe/abc", "厨房"))
        assertEquals(NativeRoute.Web("/tools/flash", "Flash"), route("/tools/flash", "Flash"))
        assertEquals(NativeRoute.Web("/games/mahjong", "麻将"), route("/games/mahjong", "麻将"))
    }
}
