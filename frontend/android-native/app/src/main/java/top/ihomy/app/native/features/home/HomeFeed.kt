package top.ihomy.app.nativeclient.features.home

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import top.ihomy.app.nativeclient.core.design.PaintedPaper
import top.ihomy.app.nativeclient.core.models.FeedItem
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/** 动态共享口径,对齐 web utils/feed.js、utils/datetime.js、utils/agenda.js。 */

internal fun formatDateTime(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return value.replace("T", " ").take(16)
}

internal fun feedTypeLabel(type: String): String = when (type) {
    "blog" -> "博客"
    "diary" -> "日记"
    "photo" -> "照片"
    "video" -> "放映厅"
    "wish" -> "愿望"
    "task" -> "任务"
    "recipe" -> "菜谱"
    "book" -> "书架"
    else -> ""
}

internal fun feedIcon(type: String): String = when (type) {
    "blog" -> "📝"
    "diary" -> "📖"
    "photo" -> "📷"
    "video" -> "🎬"
    "wish" -> "🎁"
    "task" -> "🎯"
    "recipe" -> "🍳"
    "book" -> "📚"
    else -> "✨"
}

internal fun feedChip(type: String): Int = when (type) {
    "blog" -> 1
    "diary" -> 5
    "photo" -> 2
    "video" -> 2
    "wish" -> 3
    "task" -> 5
    "recipe" -> 1
    "book" -> 3
    else -> 1
}

/** web utils/feed.js feedSummary:sliceLen 手机端传 60,暖居/平板用默认 40 */
internal fun feedSummary(item: FeedItem, sliceLen: Int = 40): String = when (item.type) {
    "blog" -> item.title.orEmpty()
    "diary" -> item.content.orEmpty().take(sliceLen)
    "photo" -> "${item.count} 张照片"
    "video" -> "上传了影片:${item.title.orEmpty()}"
    "wish" -> if (item.status == "ACHIEVED") "实现了愿望:${item.title.orEmpty()}" else "许下愿望:${item.title.orEmpty()}"
    "task" -> "发布任务:${item.title.orEmpty()}"
    "recipe" -> "分享菜谱:${item.title.orEmpty()}"
    "book" -> "上架图书:《${item.title.orEmpty()}》"
    else -> ""
}

/** web utils/feed.js feedPath */
internal fun feedPath(item: FeedItem): String? = when (item.type) {
    "blog" -> if (item.id != 0L) "/blog/${item.id}" else "/blog"
    "recipe" -> if (item.id != 0L) "/kitchen/recipe/${item.id}" else "/kitchen"
    "diary" -> "/diary"
    "photo" -> "/album"
    "video" -> "/cinema"
    "wish" -> "/wish"
    "task" -> "/task"
    "book" -> "/library"
    else -> null
}

internal fun feedRouteTitle(path: String?): String = when {
    path == null -> ""
    path.startsWith("/blog") -> "博客"
    path.startsWith("/kitchen") -> "菜谱"
    path == "/diary" -> "日记本"
    path == "/album" -> "相册"
    path == "/cinema" -> "放映厅"
    path == "/wish" -> "愿望单"
    path == "/task" -> "任务悬赏"
    path == "/library" -> "书架"
    path.startsWith("/plan") -> "家庭计划"
    path == "/book" -> "记账本"
    path == "/weather" -> "天气"
    path == "/member" -> "家庭成员"
    else -> ""
}

/** web MobileHomeFeed 本地 feedCover:coverImage 优先,其次 photo 的 urls[0](不看日记 images) */
internal fun phoneFeedCover(item: FeedItem): String? =
    item.coverImage?.takeIf { it.isNotBlank() }
        ?: item.urls.firstOrNull { it.isNotBlank() }

/** web utils/feed.js feedCover / firstImage(日记 images 可能是 JSON 文本或数组) */
internal fun feedCover(item: FeedItem): String? =
    item.coverImage?.takeIf { it.isNotBlank() }
        ?: firstImage(item.images)
        ?: firstImage(stringArrayAsJson(item.urls))

internal fun firstImage(value: JsonElement?): String? = when (value) {
    null, is JsonNull -> null
    is JsonPrimitive -> {
        val raw = value.contentOrNull?.trim().orEmpty()
        if (raw.isEmpty()) null
        else if (raw.startsWith("[") || raw.startsWith("{")) {
            runCatching {
                when (val parsed = ApiEnvelopeParser.json.parseToJsonElement(raw)) {
                    is JsonArray -> strOrUrl(parsed.firstOrNull())
                    is JsonObject -> strOrUrl(parsed["url"])
                    else -> null
                }
            }.getOrNull()
        } else raw
    }
    is JsonArray -> strOrUrl(value.firstOrNull())
    is JsonObject -> strOrUrl(value["url"])
    else -> null
}

private fun strOrUrl(el: JsonElement?): String? = when (el) {
    is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }
    is JsonObject -> strOrUrl(el["url"])
    else -> null
}

private fun stringArrayAsJson(list: List<String>): JsonElement? =
    if (list.isEmpty()) null else JsonArray(list.map { JsonPrimitive(it) })

internal fun parseDateTime(value: String?): Long? {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return null
    return runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching {
            LocalDateTime.parse(raw.replace(' ', 'T')).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
        ?: runCatching {
            LocalDate.parse(raw.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
}

/** web utils/datetime.js formatRelativeTime */
internal fun formatRelativeTime(value: String?, now: Long = System.currentTimeMillis()): String {
    val time = parseDateTime(value) ?: return ""
    val diff = (now - time) / 1000.0
    return when {
        diff < 60 -> "刚才"
        diff < 3600 -> "${(diff / 60).toInt()} 分钟前"
        diff < 86400 -> "${(diff / 3600).toInt()} 小时前"
        else -> "${(diff / 86400).toInt()} 天前"
    }
}

/** web utils/datetime.js formatDate:本次只用于照片拍摄/上传日期 */
internal fun formatPhotoDate(value: String?): String {
    val time = parseDateTime(value) ?: return ""
    val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
    return "${date.year}/${date.monthValue}/${date.dayOfMonth}"
}

/** 纸张选择:web 用每次会话随机种子,原生按 key 确定性落在 plain / pressed / laid 三张纸之一 */
internal fun paperFor(key: String): PaintedPaper = when (Math.floorMod(key.hashCode(), 3)) {
    0 -> PaintedPaper.Card
    1 -> PaintedPaper.Pressed
    else -> PaintedPaper.Laid
}

// ---------- 平板暖居首页数据模型 ----------

@Serializable
data class PublicHomeFamily(
    val id: Long? = null,
    val name: String = "",
    val coverImage: String? = null,
    val description: String? = null,
)

@Serializable
data class PublicHomePhoto(
    val id: Long = 0,
    val url: String = "",
    val description: String? = null,
    val takenAt: String? = null,
    val createdAt: String? = null,
    val familyId: Long? = null,
    val albumId: Long? = null,
)

@Serializable
data class SharedFromInfo(
    val alias: String? = null,
    val familyName: String? = null,
)

@Serializable
data class UpcomingEvent(
    val id: Long = 0,
    val type: String? = null,
    val label: String = "",
    val date: String? = null,
    val days: Int = 0,
    val sharedFrom: SharedFromInfo? = null,
)

@Serializable
data class HomeStats(
    val memberCount: Int = 0,
    val upcomingEvents: List<UpcomingEvent> = emptyList(),
)

@Serializable
data class PublicHome(
    val family: PublicHomeFamily = PublicHomeFamily(),
    val modules: List<HomeModule> = emptyList(),
    val photos: List<PublicHomePhoto> = emptyList(),
    val stats: HomeStats = HomeStats(),
)

@Serializable
data class BookSummary(
    val month: String = "",
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val balance: Double = 0.0,
    val count: Int = 0,
)

@Serializable
data class FinanceHolding(
    val id: Long = 0,
    val principal: Double = 0.0,
    val status: String? = null,
)

@Serializable
data class TodayPlanRow(
    val id: Long = 0,
    val title: String = "",
    val remindTime: JsonElement? = null,
    val overdue: Boolean = false,
    val overdueDays: Int = 0,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
)

@Serializable
data class TodayReminderRow(
    val id: Long = 0,
    val title: String = "",
    val remindTime: JsonElement? = null,
    val repeatType: String? = null,
    val planId: Long? = null,
    val fromPlan: Boolean = false,
)

@Serializable
data class TodayUndatedRow(
    val id: Long = 0,
    val title: String = "",
    val kind: String? = null,
    val done: Boolean = false,
    val planTitle: String? = null,
    val planId: Long? = null,
)

@Serializable
data class TodayResponse(
    val plans: List<TodayPlanRow> = emptyList(),
    val reminders: List<TodayReminderRow> = emptyList(),
    val undated: List<TodayUndatedRow> = emptyList(),
)

/** web utils/agenda.js timeOf:String(t || '').slice(0,5),兼容 Jackson 时间数组 */
internal fun timeOf(t: JsonElement?): String = when (t) {
    null, is JsonNull -> ""
    is JsonPrimitive -> (t.contentOrNull ?: "").take(5)
    is JsonArray -> {
        val h = (t.getOrNull(0) as? JsonPrimitive)?.intOrNull
        val m = (t.getOrNull(1) as? JsonPrimitive)?.intOrNull
        if (h == null || m == null) "" else "%02d:%02d".format(h, m)
    }
    else -> ""
}

data class AgendaRow(
    val key: String,
    val id: Long,
    val kind: String,
    val title: String,
    val time: String,
    val overdueDays: Int,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val undated: Boolean = false,
    val done: Boolean = false,
    val planTitle: String = "",
    val fromPlan: Boolean = false,
) {
    val canToggle: Boolean get() = undated || kind == "reminder"
}

/** web utils/agenda.js buildAgenda */
internal fun buildAgenda(today: TodayResponse?, limit: Int = Int.MAX_VALUE): List<AgendaRow> {
    val rows = ArrayList<AgendaRow>()
    today?.plans?.forEach { p ->
        rows += AgendaRow(
            key = "p${p.id}",
            id = p.id,
            kind = "plan",
            title = p.title,
            time = timeOf(p.remindTime),
            overdueDays = if (p.overdue) p.overdueDays else 0,
            doneCount = p.doneCount,
            totalCount = p.totalCount,
        )
    }
    today?.reminders?.forEach { r ->
        rows += AgendaRow(
            key = "r${r.id}",
            id = r.id,
            kind = "reminder",
            title = r.title,
            time = timeOf(r.remindTime),
            overdueDays = 0,
            fromPlan = r.fromPlan,
        )
    }
    today?.undated?.forEach { u ->
        val task = u.kind == "PLAN_TASK"
        rows += AgendaRow(
            key = (if (task) "ut" else "up") + u.id,
            id = u.id,
            kind = if (task) "task" else "plan",
            title = u.title,
            time = "",
            overdueDays = 0,
            undated = true,
            done = u.done,
            planTitle = u.planTitle.orEmpty(),
            fromPlan = task,
        )
    }
    rows.sortWith { a, b ->
        when {
            a.time != b.time -> {
                if (a.time.isEmpty()) 1
                else if (b.time.isEmpty()) -1
                else if (a.time < b.time) -1 else 1
            }
            a.kind == "plan" && b.kind != "plan" -> -1
            a.kind != "plan" && b.kind == "plan" -> 1
            else -> a.id.compareTo(b.id)
        }
    }
    return if (limit == Int.MAX_VALUE) rows else rows.take(limit)
}
