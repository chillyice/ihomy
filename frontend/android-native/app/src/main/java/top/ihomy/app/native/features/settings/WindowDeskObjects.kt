package top.ihomy.app.nativeclient.features.settings

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.keyedWarmDraw
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.features.album.shareId
import top.ihomy.app.nativeclient.features.home.PublicHomePhoto
import top.ihomy.app.nativeclient.features.home.TodayResponse
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

/** 素材来自 Web windowdesk。只允许当前页面可达的目标，图片必须同时属于当前家庭和站点。 */
internal data class DeskObject(
    val key: String,
    val art: String,
    val label: String,
    val path: String,
    val photoUrl: String? = null,
) {
    val kind get() = key.substringBefore(':')
}

internal fun deskPhotoUrl(photo: PublicHomePhoto, familyId: Long, now: LocalDateTime): String? {
    if (photo.familyId != familyId || photo.albumId?.let { it > 0 } != true || photo.id <= 0L) return null
    val raw = photo.createdAt?.trim() ?: return null
    val time = runCatching {
        LocalDateTime.parse(if (raw.length == 10) raw + "T00:00:00" else raw.replace(' ', 'T'))
    }.getOrNull() ?: return null
    if (time.isAfter(now) || time.toLocalDate().isBefore(now.toLocalDate().minusDays(6))) return null
    val url = AppConfig.fileUrl(photo.url)?.toHttpUrlOrNull() ?: return null
    val path = url.encodedPath
    if (!AppConfig.isSiteUrl(url.toString()) || !(path.startsWith("/files/") ||
            path.startsWith("/demo/") || path == "/api/storage/file-signed")) return null
    return url.toString()
}

private fun deskNote(today: TodayResponse, seed: Int): DeskObject? {
    val candidates = mutableListOf<DeskObject>()
    val activePlans = today.plans.map { it.id }.filter { it > 0 }.toSet()
    fun add(key: String, plan: Long?) {
        val variants = listOf("note", "note-grid", "note-sage")
        val art = variants[(keyedWarmDraw(seed, "$key:art") * variants.size).toInt()]
        val path = if (plan != null && plan > 0) "/plan?tab=plan&focus=$plan" else "/plan?tab=today"
        candidates += DeskObject("note:$key", art, "日程便签", path)
    }
    activePlans.forEach { add("plan:$it", it) }
    for (row in today.undated) {
        if (row.done || row.id <= 0L) continue
        val id = when (row.kind) {
            "PLAN" -> row.id
            "PLAN_TASK" -> row.planId
            else -> null
        }
        if (id != null && id > 0) add("${row.kind}:${row.id}", id)
    }
    for (row in today.reminders) {
        if (row.id > 0 && (row.planId == null || row.planId !in activePlans)) add("reminder:${row.id}", row.planId)
    }
    return candidates.minByOrNull { keyedWarmDraw(seed, it.key.removePrefix("note:")) }
}

internal fun deskObjects(
    prefs: WindowDeskPrefs,
    modules: List<HomeModule>,
    gates: FeatureGates,
    child: Boolean,
    seed: Int,
    now: LocalDateTime,
    familyId: Long?,
    photos: List<PublicHomePhoto> = emptyList(),
    today: TodayResponse? = null,
    notices: Int = 0,
    messages: Long = 0L,
): List<DeskObject> {
    if (!prefs.enabled) return emptyList()
    fun allowed(path: String) = deskPathAllowed(path, modules, child) && isPathEnabled(gates, path)
    val season = listOf("winter", "spring", "summer", "autumn")[(now.monthValue % 12) / 3]
    val candidates = mutableListOf<DeskObject>()
    for ((kind, fallback) in DESK_DEFAULT_PATHS) {
        val preferred = prefs.destinations[kind]
        val destination = DESK_DESTINATIONS.firstOrNull { it.path == preferred && allowed(it.path) }
            ?: DESK_DESTINATIONS.firstOrNull { it.path == fallback && allowed(it.path) } ?: continue
        val art = when (kind) {
            "cup" -> if (now.hour < 12) "coffee" else "tea"
            "fruit" -> when (season) {
                "spring" -> "fruit-pear"
                "summer" -> "fruit-peach"
                else -> "fruit"
            }
            "leaf" -> "leaf-$season"
            "journal" -> listOf("journal", "journal-linen", "journal-floral")[(keyedWarmDraw(seed, "journal:desk") * 3).toInt()]
            else -> kind
        }
        val path = if (kind == "leaf" && destination.path == "/plan") "/plan?date=${now.toLocalDate()}" else destination.path
        val label = DESK_OBJECT_OPTIONS.first { it.first == kind }.second + "，打开" + destination.label
        candidates += DeskObject(kind, art, label, path)
    }
    if (familyId != null) {
        if (allowed("/album")) {
            candidates += photos.mapNotNull { photo ->
                val url = deskPhotoUrl(photo, familyId, now) ?: return@mapNotNull null
                DeskObject("photo:${photo.id}", "photo", "查看家庭照片", "/album/${photo.albumId}?p=${shareId(photo.id)}", url)
            }.distinctBy { it.key }.distinctBy { it.photoUrl }.sortedBy { keyedWarmDraw(seed, it.key) }.take(3)
        }
        if (allowed("/plan") && today != null) deskNote(today, seed)?.let { candidates += it }
        if (notices > 0 && allowed("/notification")) candidates += DeskObject("envelope", "envelope", "$notices 条未读通知", "/notification")
        if (messages > 0 && allowed("/chat")) candidates += DeskObject("phone", "phone", "$messages 条未读消息", "/chat")
    }
    return candidates.sortedBy { item ->
        val weight = when (item.kind) {
            "cup" -> 1.8
            "journal" -> if (now.hour >= 18) 2.0 else 1.0
            "recipe" -> if (now.hour in setOf(11, 12, 17, 18)) 2.0 else 1.0
            "note", "envelope", "phone" -> 2.5
            else -> 1.0
        }
        -ln(1 - keyedWarmDraw(seed, if (item.kind == "note") "note" else item.key)) / weight
    }
}

internal data class DeskSeat(
    val item: DeskObject,
    val centerX: Float,
    val centerY: Float,
    val size: Float,
    val hitWidth: Float,
    val angle: Int,
    val leftEdge: Boolean,
) {
    val cropped get() = hitWidth < size

    // 对齐 WindowDesk.vue 的透明画幅补偿，裁掉的是画幅外侧，桌面内仍露出主体。
    fun shift(): Float {
        if (!cropped) return 0f
        val (upright, tilted) = when (item.art) {
            "bookmark" -> 12 to 30
            "coffee" -> 41 to 41
            "tea" -> 37 to 37
            "envelope" -> 40 to 46
            "fruit" -> 34 to 36
            "fruit-peach" -> 36 to 41
            "fruit-pear" -> 32 to 33
            "journal", "journal-linen" -> 27 to 43
            "journal-floral" -> 28 to 43
            "leaf-autumn" -> 42 to 44
            "leaf-spring" -> 23 to 31
            "leaf-summer" -> 37 to 39
            "leaf-winter" -> 28 to 35
            "note" -> 37 to 51
            "note-grid" -> 34 to 46
            "note-sage" -> 36 to 50
            "phone" -> 21 to 35
            "photo" -> 42 to 61
            "recipe" -> 38 to 46
            "record" -> 36 to 51
            else -> 40 to 50
        }
        val ink = (upright + (tilted - upright) * (abs(angle) / 30f).coerceAtMost(1f)) * size / 100f
        return (hitWidth / 2 - ink) * (if (leftEdge) 1 else -1)
    }

    fun moved(x: Float, y: Float, navRight: Float, width: Float, height: Float): DeskSeat {
        val left = x < (navRight + width) / 2
        val half = hitWidth / 2
        val center = if (cropped) {
            if (left) navRight + half else width - half
        } else x.coerceIn(navRight + half, width - half)
        return copy(centerX = center, centerY = y.coerceIn(size / 2, height - size / 2), leftEdge = left)
    }
}

// 只在有固定页边的浏览页摆放。地图、输入、编辑、播放和私密页面不占用触控区。
internal fun phoneDeskAllowed(path: String): Boolean {
    val page = path.substringBefore('#').substringBefore('?').trimEnd('/')
    return page in setOf(
        "/home", "/more", "/me", "/plan", "/task", "/wish", "/points", "/achievements",
        "/weather", "/announcement", "/member", "/shared", "/notification", "/recycle",
        "/health", "/book", "/iot", "/kitchen", "/kitchen/ingredients", "/album", "/blog",
        "/diary", "/library", "/music", "/cinema", "/tools", "/help",
    )
}

/** 手机用 Web edgePeek 的边缘露出宽度，防止平板的整块点击区域遮住列表操作。 */
internal fun phoneDeskSeats(items: List<DeskObject>, plan: List<DeskSlot>, width: Float, height: Float): List<DeskSeat> {
    if (width > height || height < 360f) return emptyList()
    val edge = (width * .045f).roundToInt().coerceIn(28, 44).toFloat()
    return deskSeats(items, plan, width, height, 0f, 0f).map { seat ->
        seat.copy(hitWidth = edge, centerX = if (seat.leftEdge) edge / 2 else width - edge / 2)
    }
}

private fun deskScale(kind: String): Float = when (kind) {
    "journal" -> 1f
    "record" -> .98f
    "recipe" -> .94f
    "photo" -> .88f
    "cup" -> .83f
    "envelope" -> .80f
    "note" -> .75f
    "phone" -> .72f
    "fruit" -> .70f
    "bookmark" -> .65f
    "leaf" -> .58f
    else -> .85f
}

/** 桌沿上只放能保留触控区域的物件。避开顶部导航、左侧菜单、右下角聊天和播放器。 */
internal fun deskSeats(
    items: List<DeskObject>, plan: List<DeskSlot>, width: Float, height: Float, navRight: Float, margin: Float,
    withinMargin: Boolean = false,
): List<DeskSeat> {
    if (width - navRight < 320f || height < 220f) return emptyList()
    val result = mutableListOf<DeskSeat>()
    val peek = if (withinMargin) 0f else (width * .045f).coerceIn(28f, 44f)
    for (item in items) {
        val slot = plan.getOrNull(result.size) ?: break
        val preferred = (height * (381f / 914f)).coerceIn(180f, 480f) * deskScale(item.kind)
        val rad = Math.toRadians(slot.angle.toDouble())
        val spread = (abs(sin(rad)) + abs(cos(rad))).toFloat()
        val near = .14f + slot.u * .10f
        val upper = slot.v < .5f
        trySide@ for (side in listOf(slot.side, 1 - slot.side)) {
            val left = side == 0
            val gutter = (margin - if (left) navRight else 0f).coerceAtLeast(0f)
            if (withinMargin && gutter.roundToInt() < 48) continue
            val room = (gutter + peek).coerceIn(48f, (width - navRight) / 2)
            val size = minOf(preferred, maxOf(preferred * .7f, (room - 12) / spread)).roundToInt().toFloat()
            val radius = ceil(size / 2 * spread) + 5
            val cropped = room < 2 * radius
            val hitWidth = if (cropped) minOf(room, size) else size
            if (hitWidth < 48) continue
            val inset = if (cropped) hitWidth / 2 else radius
            val x = if (left) navRight + inset else width - inset
            for (band in listOf(near, 1 - near, .32f, .68f, .08f, .92f, .5f)) {
                val y = height * (if (upper) band else 1 - band)
                if (y - radius < 6 || y + radius > height - (if (left) 12 else 86)) continue
                if (result.any { abs(it.centerX - x) < (it.hitWidth + hitWidth) / 2 + 8 &&
                        abs(it.centerY - y) < (it.size + size) * .68f + 12 }) continue
                result += DeskSeat(item, x, y, size, hitWidth, slot.angle, left)
                break@trySide
            }
        }
    }
    return result
}
