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
}
