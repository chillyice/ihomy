package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Test
import top.ihomy.app.nativeclient.features.main.NativeRoute
import top.ihomy.app.nativeclient.features.main.NativeRoutes

class NativeRoutesTest {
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
    fun existingNativePagesStayMapped() {
        assertEquals(NativeRoute.Announcement, route("/announcement"))
        assertEquals(NativeRoute.Points, route("/points"))
        assertEquals(NativeRoute.Achievements, route("/achievements"))
        assertEquals(NativeRoute.Recycle, route("/recycle"))
        assertEquals(NativeRoute.Wish, route("/wish"))
        assertEquals(NativeRoute.Web("/weather", "天气"), route("/weather", "天气"))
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
}
