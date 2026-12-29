package top.ihomy.app.nativeclient.features.main

import java.net.URLDecoder
import top.ihomy.app.nativeclient.core.PublicShareTarget
import top.ihomy.app.nativeclient.core.albumPhotoKey

/**
 * 原生页面路由:手机以底部五格为根、平板以首页为根,二级页与 WebView 容器压入简单返回栈。
 * 手机根 Tab 直接渲染,不进栈;平板侧栏入口与二级页统一走栈。
 */
sealed interface NativeRoute {
    data class AlbumDetail(val albumId: Long, val name: String, val photoKey: String? = null) : NativeRoute
    data class Web(val path: String, val title: String) : NativeRoute
    data class SchedulePage(
        val code: String = "reminder",
        val tab: String? = null,
        val date: String? = null,
        val focus: Long? = null,
        val isNew: Boolean = false,
        val kind: String? = null,
        val kindId: Long? = null,
        val type: String? = null,
    ) : NativeRoute
    data class AlbumList(val openCascade: Boolean = false, val activation: Int = 0) : NativeRoute
    data class AlbumShared(val token: String, val photoKey: String? = null) : NativeRoute
    data class Share(val receivedAt: Long = 0L) : NativeRoute
    data object Messages : NativeRoute
    data object Members : NativeRoute
    data object Notifications : NativeRoute
    data class Settings(val tab: String? = null) : NativeRoute
    data object Tasks : NativeRoute
    data object MePage : NativeRoute
    data class Announcement(val hid: String? = null, val homeId: String? = null) : NativeRoute
    data object Points : NativeRoute
    data object Achievements : NativeRoute
    data object Recycle : NativeRoute
    data class Wish(val shopping: Boolean = false, val activation: Int = 0) : NativeRoute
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
    data object Tree : NativeRoute
    data class Chat(val peerId: Long? = null) : NativeRoute
    data object Kitchen : NativeRoute
    data object KitchenIngredients : NativeRoute
    data class RecipeDetail(val recipeId: Long, val fromTag: Boolean = false) : NativeRoute
    data class RecipeEdit(val recipeId: Long? = null) : NativeRoute
    data object StorageFiles : NativeRoute
    data class Health(val tab: String? = null, val metric: String? = null) : NativeRoute
    data class HealthShared(val token: String) : NativeRoute
    data class Item(val search: Boolean = false, val map: Boolean = false, val itemId: Long? = null) : NativeRoute
    data class LibraryList(val initialBookId: Long? = null) : NativeRoute
    data class LibraryEdit(val bookId: Long? = null) : NativeRoute
    data class LibraryDetail(val bookId: Long) : NativeRoute
    data class LibraryReader(val bookId: Long) : NativeRoute
    data class Book(val tab: String? = null, val intent: String? = null, val activation: Int = 0) : NativeRoute
    data object Weather : NativeRoute
    data class Games(val category: String? = null) : NativeRoute
    data object Tools : NativeRoute
    data class Tool(val code: String, val id: Long? = null) : NativeRoute
    data class AiPlayground(val anchor: String? = null) : NativeRoute
    data object Music : NativeRoute
    data object Cinema : NativeRoute
    data class CinemaDetail(val itemId: Long) : NativeRoute
    data class CinemaMediaDetail(val itemId: String, val episodeId: String? = null) : NativeRoute
}

/** 站内路径 → 原生页面;未覆盖的路径保留 WebView 兜底。 */
object NativeRoutes {
    fun isKitchenOrTouch(raw: String): Boolean {
        val path = raw.substringBefore('?').substringBefore('#')
        return path == "/kitchen" || path.startsWith("/kitchen/") ||
            path == "/touch" || path.startsWith("/n/")
    }

    private val mediaId = Regex("(?:[1-9][0-9]*|[0-9a-fA-F]{32})")

    fun forPublicShare(target: PublicShareTarget): NativeRoute = when (target) {
        is PublicShareTarget.Album -> NativeRoute.AlbumShared(target.token, target.photoKey)
        is PublicShareTarget.Health -> NativeRoute.HealthShared(target.token)
    }

    fun isStandalone(path: String): Boolean {
        val page = path.substringBefore('#').substringBefore('?').trimEnd('/')
        return page in setOf("/kada", "/bit-pouch", "/bit_pouch", "/wallpaper", "/bit-pouch/tools") ||
            page.startsWith("/bit-pouch/tools/")
    }

    /** 对齐 mobileNav.isMobileGamePath。大厅、组房和战绩页保留站内导航。 */
    fun isImmersive(path: String): Boolean {
        val page = path.substringBefore('#').substringBefore('?').trimEnd('/')
        if (isStandalone(page)) return true
        if (page in setOf("/tools/gba", "/tools/flash", "/tools/light-lab")) return true
        if (!page.startsWith("/games/")) return false
        return page.removePrefix("/games/").substringBefore('/') !in setOf("room", "match", "garden")
    }

    /** 快捷操作仅在本次进入时执行。压入下一页前清除旧操作，返回时不重开编辑框。 */
    internal fun push(stack: MutableList<NativeRoute>, target: NativeRoute) {
        val current = stack.lastOrNull()
        if ((current == NativeRoute.Members && target == NativeRoute.Tree) ||
            (current == NativeRoute.Tree && target == NativeRoute.Members)
        ) {
            stack[stack.lastIndex] = target
            return
        }
        if (current is NativeRoute.Book && target is NativeRoute.Book && target.intent != null) {
            stack[stack.lastIndex] = target.copy(activation = current.activation + 1)
            return
        }
        if (current is NativeRoute.Wish && target is NativeRoute.Wish && target.shopping) {
            stack[stack.lastIndex] = target.copy(activation = current.activation + 1)
            return
        }
        if (current is NativeRoute.AlbumList && target is NativeRoute.AlbumList) {
            // 瀑布流是相册上的一次性操作。重复唤起时重开，退出后保留相册这一层。
            if (target.openCascade) {
                stack[stack.lastIndex] = target.copy(activation = current.activation + 1)
            } else if (current.openCascade) {
                stack[stack.lastIndex] = target
            }
            return
        }
        // Replace a standalone resolver rather than reopening it when the user leaves the guide.
        if (target is NativeRoute.RecipeDetail && target.fromTag && current is NativeRoute.Web &&
            current.path.startsWith("/n/")
        ) {
            stack[stack.lastIndex] = target
            return
        }
        if (current == target) return
        val back = when (current) {
            is NativeRoute.RecipeDetail -> current.copy(fromTag = false)
            is NativeRoute.Book -> if (current.intent != null) NativeRoute.Book("book") else current
            is NativeRoute.Wish -> NativeRoute.Wish()
            is NativeRoute.AlbumList -> NativeRoute.AlbumList()
            else -> current
        }
        if (back != current && back != null) stack[stack.lastIndex] = back
        if (back != target) stack.add(target)
    }

    fun routeFor(path: String, title: String, isOps: Boolean = false, pureOps: Boolean = false): NativeRoute {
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
        // 厨房:/kitchen、/kitchen/ingredients、/kitchen/recipe/new、/kitchen/recipe/{id}[/edit]
        if (clean == "/kitchen/recipe/new") return NativeRoute.RecipeEdit(null)
        if (clean.startsWith("/kitchen/recipe/")) {
            val rest = clean.removePrefix("/kitchen/recipe/")
            if (rest.endsWith("/edit")) {
                rest.removeSuffix("/edit").toLongOrNull()?.let { return NativeRoute.RecipeEdit(it) }
            } else {
                rest.toLongOrNull()?.let { return NativeRoute.RecipeDetail(it) }
            }
        }
        // 图书:/library/edit/{id?};其余图书路径由页面内处理或回落 WebView
        if (clean == "/library/edit") return NativeRoute.LibraryEdit(null)
        if (clean.startsWith("/library/edit/")) {
            clean.removePrefix("/library/edit/").toLongOrNull()?.let { return NativeRoute.LibraryEdit(it) }
        }
        // 放映厅详情:/cinema/{itemId}
        if (clean.startsWith("/cinema/")) {
            val id = clean.removePrefix("/cinema/")
            if (mediaId.matches(id)) {
                val ep = queryParam("ep")?.takeIf(mediaId::matches)
                // 无选集的旧数字书签仍由兼容页探测媒体库和本地视频。
                if (ep == null && id.length < 32) id.toLongOrNull()?.let { return NativeRoute.CinemaDetail(it) }
                return NativeRoute.CinemaMediaDetail(id, ep)
            }
        }
        // 工具箱原生子页:/tools/{code}、/tools/mindmap/{id}
        if (clean == "/tools/mindmap") return NativeRoute.Tool("mindmap")
        if (clean.startsWith("/tools/mindmap/")) {
            clean.removePrefix("/tools/mindmap/").toLongOrNull()?.let { return NativeRoute.Tool("mindmap", it) }
        }
        when (clean) {
            "/tools/pdf" -> return NativeRoute.Tool("pdf")
            "/tools/image" -> return NativeRoute.Tool("image")
            "/tools/file" -> return NativeRoute.Tool("file")
            "/tools/color" -> return NativeRoute.Tool("color")
            "/tools/unit" -> return NativeRoute.Tool("unit")
            "/tools/world-time" -> return NativeRoute.Tool("world-time")
            "/tools/almanac" -> return NativeRoute.Tool("almanac")
            "/tools/markdown" -> return NativeRoute.Tool("markdown")
            "/tools/loan" -> return NativeRoute.Tool("loan")
        }
        // 健康报表公开快照:/health/shared/{token}
        if (clean.startsWith("/health/shared/")) {
            val token = clean.removePrefix("/health/shared/").trim('/')
            if (token.isNotEmpty() && !token.contains('/')) return NativeRoute.HealthShared(token)
        }
        // 相册:/cascade、/album?cascade=1、/album/shared/{token}、/album/{id}
        if (clean == "/cascade") return NativeRoute.AlbumList(openCascade = true)
        if (clean == "/album") return NativeRoute.AlbumList(openCascade = queryParam("cascade") == "1")
        if (clean.startsWith("/album/shared/")) {
            val token = clean.removePrefix("/album/shared/").trim('/')
            if (token.isNotEmpty() && !token.contains('/')) return NativeRoute.AlbumShared(token, albumPhotoKey(queryParam("p")))
        }
        if (clean.startsWith("/album/")) {
            clean.removePrefix("/album/").toLongOrNull()?.let {
                return NativeRoute.AlbumDetail(it, title.ifBlank { "相册" }, albumPhotoKey(queryParam("p")))
            }
        }
        // 计划与提醒:/plan(?date=&tab=&focus=&new=&kind=&id=)、/anniversary、/reminder
        if (clean == "/plan" || clean == "/anniversary" || clean == "/reminder") {
            val code = when (clean) {
                "/anniversary" -> "anniversary"
                "/reminder" -> "reminder"
                else -> "plan"
            }
            val tab = queryParam("tab")?.takeIf { it.isNotBlank() }
                ?: when (clean) {
                    "/anniversary" -> "anniversary"
                    "/reminder" -> "today"
                    else -> null
                }
            return NativeRoute.SchedulePage(
                code = code,
                tab = tab,
                date = queryParam("date")?.takeIf { it.isNotBlank() },
                focus = queryParam("focus")?.toLongOrNull(),
                isNew = queryParam("new") == "1",
                kind = queryParam("kind")?.takeIf { it.isNotBlank() },
                kindId = queryParam("id")?.toLongOrNull(),
                type = queryParam("type")?.takeIf { it.isNotBlank() },
            )
        }
        return when (clean) {
            "/announcement" -> NativeRoute.Announcement(
                hid = queryParam("hid")?.takeIf { it.isNotBlank() },
                homeId = queryParam("home_id")?.takeIf { it.isNotBlank() },
            )
            "/me" -> NativeRoute.MePage
            "/share" -> NativeRoute.Share()
            "/points" -> NativeRoute.Points
            "/achievements" -> NativeRoute.Achievements
            "/recycle" -> NativeRoute.Recycle
            "/wish" -> NativeRoute.Wish(shopping = queryParam("shopping") == "1")
            "/iot" -> NativeRoute.Iot
            "/vault" -> NativeRoute.Vault(
                initialCreate = queryParam("create") == "1",
                initialName = queryParam("name")?.takeIf { it.isNotBlank() },
                initialUrl = queryParam("url")?.takeIf { it.isNotBlank() },
                initialCategory = queryParam("category")?.takeIf { it.isNotBlank() },
            )
            "/shared" -> NativeRoute.Shared
            "/help" -> NativeRoute.Help(anchor = hash)
            "/tree" -> NativeRoute.Tree
            "/chat" -> NativeRoute.Chat(
                peerId = (queryParam("peerId") ?: queryParam("userId") ?: queryParam("peer"))?.toLongOrNull(),
            )
            "/kitchen" -> NativeRoute.Kitchen
            "/kitchen/ingredients" -> NativeRoute.KitchenIngredients
            "/storage/files" -> NativeRoute.StorageFiles
            "/storage/baidu/callback" -> NativeRoute.Web(path, "百度网盘授权")
            "/health" -> NativeRoute.Health(
                tab = queryParam("tab")?.takeIf { it.isNotBlank() },
                metric = queryParam("metric")?.takeIf { it.isNotBlank() },
            )
            "/item" -> NativeRoute.Item(
                search = queryParam("focus") == "search",
                map = queryParam("view") == "map",
                itemId = queryParam("itemId")?.toLongOrNull()?.takeIf { it > 0 },
            )
            "/library" -> NativeRoute.LibraryList(queryParam("book")?.toLongOrNull())
            "/book" -> NativeRoute.Book(
                tab = queryParam("tab")?.takeIf { it.isNotBlank() },
                intent = when {
                    queryParam("new") == "1" -> "new"
                    queryParam("voice") == "1" -> "voice"
                    else -> null
                },
            )
            "/privacy" -> when {
                (isOps || pureOps) && queryParam("review") == "1" -> NativeRoute.Web("/ops?tab=review", "注销审核")
                pureOps -> NativeRoute.Web("/ops?tab=privacy", "隐私协议与注销进度")
                else -> NativeRoute.Settings("privacy")
            }
            "/settings" -> NativeRoute.Settings(queryParam("tab")?.takeIf { it.isNotBlank() })
            "/member" -> if (queryParam("tab") == "tree") NativeRoute.Tree else NativeRoute.Members
            "/task" -> NativeRoute.Tasks
            "/notification" -> NativeRoute.Notifications
            "/weather" -> NativeRoute.Weather
            "/games" -> when {
                pureOps -> NativeRoute.Web("/ops", "运维管理")
                queryParam("manage") == "1" -> NativeRoute.Web(path, title)
                else -> NativeRoute.Games(queryParam("category"))
            }
            "/tools" -> NativeRoute.Tools
            "/tools/ai-playground" -> NativeRoute.AiPlayground(hash)
            "/music" -> NativeRoute.Music
            "/cinema" -> NativeRoute.Cinema
            else -> NativeRoute.Web(path, title)
        }
    }
}
