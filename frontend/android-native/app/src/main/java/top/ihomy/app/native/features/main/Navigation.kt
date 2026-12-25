package top.ihomy.app.nativeclient.features.main

import java.net.URLDecoder

/**
 * 原生页面路由:手机以底部五格为根、平板以首页为根,二级页与 WebView 容器压入简单返回栈。
 * 手机根 Tab 直接渲染,不进栈;平板侧栏入口与二级页统一走栈。
 */
sealed interface NativeRoute {
    data class AlbumDetail(val albumId: Long, val name: String) : NativeRoute
    data class Web(val path: String, val title: String) : NativeRoute
    data class SchedulePage(val code: String = "reminder") : NativeRoute
    data object AlbumList : NativeRoute
    data object Messages : NativeRoute
    data object Members : NativeRoute
    data object Notifications : NativeRoute
    data object Settings : NativeRoute
    data object Tasks : NativeRoute
    data object MePage : NativeRoute
    data object Announcement : NativeRoute
    data object Points : NativeRoute
    data object Achievements : NativeRoute
    data object Recycle : NativeRoute
    data object Wish : NativeRoute
    data object BlogList : NativeRoute
    data class BlogDetail(val blogId: Long, val title: String = "博客详情") : NativeRoute
    data class BlogEdit(val blogId: Long? = null) : NativeRoute
    data object DiaryList : NativeRoute
    data class DiaryBook(val authorId: Long, val entryId: Long? = null) : NativeRoute
    data class DiaryEdit(val diaryId: Long? = null) : NativeRoute
    data object Iot : NativeRoute
    data class Vault(
        val initialCreate: Boolean = false,
        val initialName: String? = null,
        val initialUrl: String? = null,
        val initialCategory: String? = null,
    ) : NativeRoute
    data object Shared : NativeRoute
    data class Help(val anchor: String? = null) : NativeRoute
}

/** 站内路径 → 原生页面;未覆盖的路径保留 WebView 兜底。 */
object NativeRoutes {
    fun routeFor(path: String, title: String): NativeRoute {
        val hash = path.substringAfter('#', "").ifBlank { null }
        val withoutHash = path.substringBefore('#')
        val clean = withoutHash.substringBefore('?').trimEnd('/').ifEmpty { "/" }
        val query = withoutHash.substringAfter('?', "")
        fun queryParam(name: String): String? {
            val raw = query.split('&')
                .firstOrNull { it.substringBefore('=') == name }
                ?.substringAfter('=', "")
                ?: return null
            return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        }

        // 博客:/blog、/blog/edit/{id?}、/blog/{id}
        if (clean == "/blog") return NativeRoute.BlogList
        if (clean == "/blog/edit") return NativeRoute.BlogEdit(null)
        if (clean.startsWith("/blog/edit/")) {
            clean.removePrefix("/blog/edit/").toLongOrNull()?.let { return NativeRoute.BlogEdit(it) }
        }
        if (clean.startsWith("/blog/")) {
            clean.removePrefix("/blog/").toLongOrNull()?.let {
                return NativeRoute.BlogDetail(it, title.ifBlank { "博客详情" })
            }
        }
        // 日记:/diary、/diary/book/{authorId}?entry=、/diary/edit/{id?}
        if (clean == "/diary") return NativeRoute.DiaryList
        if (clean == "/diary/edit") return NativeRoute.DiaryEdit(null)
        if (clean.startsWith("/diary/edit/")) {
            clean.removePrefix("/diary/edit/").toLongOrNull()?.let { return NativeRoute.DiaryEdit(it) }
        }
        if (clean.startsWith("/diary/book/")) {
            clean.removePrefix("/diary/book/").toLongOrNull()?.let {
                return NativeRoute.DiaryBook(it, queryParam("entry")?.toLongOrNull())
            }
        }
        return when (clean) {
            "/announcement" -> NativeRoute.Announcement
            "/points" -> NativeRoute.Points
            "/achievements" -> NativeRoute.Achievements
            "/recycle" -> NativeRoute.Recycle
            "/wish" -> NativeRoute.Wish
            "/iot" -> NativeRoute.Iot
            "/vault" -> NativeRoute.Vault(
                initialCreate = queryParam("create") == "1",
                initialName = queryParam("name")?.takeIf { it.isNotBlank() },
                initialUrl = queryParam("url")?.takeIf { it.isNotBlank() },
                initialCategory = queryParam("category")?.takeIf { it.isNotBlank() },
            )
            "/shared" -> NativeRoute.Shared
            "/help" -> NativeRoute.Help(anchor = hash)
            else -> NativeRoute.Web(path, title)
        }
    }
}
