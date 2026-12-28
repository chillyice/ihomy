package top.ihomy.app.nativeclient.features.home

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.intOrNull
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.features.item.FloorPlanData
import top.ihomy.app.nativeclient.features.item.ItemRow
import top.ihomy.app.nativeclient.features.item.orderItems
import top.ihomy.app.nativeclient.features.item.AiFindPayload
import top.ihomy.app.nativeclient.features.item.AiFindResponse
import top.ihomy.app.nativeclient.features.item.itemAnchor
import top.ihomy.app.nativeclient.features.item.onMap
import top.ihomy.app.nativeclient.features.settings.readFeatureGates
import java.util.Locale
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlin.math.max
import kotlin.math.min

/** 首页三套视图(暖居 / 光尘 / 手机动态)共用的数据、偏好与格式口径。 */

internal sealed interface HomeLoad<out T> {
    data object Loading : HomeLoad<Nothing>
    data object Error : HomeLoad<Nothing>
    data class Ready<T>(val value: T) : HomeLoad<T>
}

internal val HomeJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
    encodeDefaults = true
}

// ---------- 接口模型 ----------

@Serializable
internal data class HomeWishItem(
    val id: Long = 0,
    val title: String = "",
    val status: String = "PENDING",
)

@Serializable
internal data class HomeTaskRow(
    val id: Long = 0,
    val title: String = "",
    val rewardType: String? = null,
    val status: String? = null,
)

@Serializable
internal data class HomeRecipeItem(
    val id: Long = 0,
    val name: String = "",
    val coverImage: String? = null,
)

@Serializable
internal data class HomeRecipeMenu(
    val todayRecommend: List<HomeRecipeItem> = emptyList(),
)

@Serializable
internal data class HomeWeatherNow(
    val city: String? = null,
    val temp: JsonElement? = null,
    val text: String? = null,
    val iconCode: String? = null,
)

@Serializable
internal data class HomeWeatherDaily(
    val fxDate: String = "",
    val tempMax: JsonElement? = null,
    val tempMin: JsonElement? = null,
    val iconDay: String? = null,
    val textDay: String? = null,
)

@Serializable
internal data class HomeWeatherNowFull(
    val humidity: JsonElement? = null,
    val windDir: String? = null,
    val windScale: JsonElement? = null,
)

@Serializable
internal data class HomeWeatherAir(
    val pm2p5: JsonElement? = null,
)

@Serializable
internal data class HomeWeatherDetail(
    val now: HomeWeatherNow? = null,
    val daily: List<HomeWeatherDaily> = emptyList(),
    val nowFull: HomeWeatherNowFull? = null,
    val air: HomeWeatherAir? = null,
)

@Serializable
internal data class HomeMonthRow(
    val month: String = "",
    val income: Double = 0.0,
    val expense: Double = 0.0,
)

@Serializable
internal data class HomeLedger(
    val byMonth: List<HomeMonthRow> = emptyList(),
)

@Serializable
internal data class HomeAccount(
    val id: Long = 0,
    val name: String = "",
    val balance: Double = 0.0,
)

@Serializable
internal data class HomeDailyImage(
    val url: String = "",
    val copyright: String? = null,
)

@Serializable
internal data class HomeDailyKnowledge(
    val content: String = "",
)

@Serializable
internal data class HomeHealthItem(
    val date: String = "",
    val sleepMin: JsonElement? = null,
    val steps: JsonElement? = null,
    val restingHr: JsonElement? = null,
)

internal data class HomeHealthSummary(
    val hasData: Boolean,
    val items: List<HomeHealthItem>,
)

@Serializable
internal data class HomeFamilyMeta(
    val name: String = "",
    val coverImage: String? = null,
    val description: String? = null,
)

internal data class HomeTrendRow(
    val key: String,
    val label: String,
    val income: Double,
    val expense: Double,
)

internal data class HomeAssetCard(
    val fund: Double,
    val invest: Double,
    val debt: Double,
    val debtMissing: Boolean,
    val net: Double,
    val holdingCount: Int,
)

internal data class HomeItemData(
    val house: top.ihomy.app.nativeclient.features.item.House? = null,
    val floorPlan: FloorPlanData? = null,
    val floor: Int = 1,
)

// ---------- 通用格式 ----------

internal fun homeJsonText(el: JsonElement?): String? = when (el) {
    null, is JsonNull -> null
    is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }
    else -> null
}

internal fun homeJsonInt(el: JsonElement?): Int? = when (el) {
    null, is JsonNull -> null
    is JsonPrimitive -> el.intOrNull ?: el.contentOrNull?.trim()?.toIntOrNull()
    else -> null
}

internal fun homeJsonDouble(el: JsonElement?): Double? = when (el) {
    null, is JsonNull -> null
    is JsonPrimitive -> el.doubleOrNull ?: el.contentOrNull?.trim()?.toDoubleOrNull()
    else -> null
}

internal fun normalizeTemp(raw: String?): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return "—"
    val d = text.toDoubleOrNull() ?: return text
    return if (!d.isNaN() && !d.isInfinite() && d == Math.floor(d)) d.toLong().toString() else text
}

internal fun homeFixed2(value: Double): String {
    val n = if (value.isNaN() || value.isInfinite()) 0.0 else value
    return String.format(Locale.US, "%.2f", n)
}

internal fun homeFormatYuan(value: Double, digits: Int = 2): String {
    val n = if (value.isNaN() || value.isInfinite()) 0.0 else value
    return String.format(Locale.US, "%,.${digits}f", n)
}

internal fun homeSharedFromText(shared: SharedFromInfo?): String? {
    if (shared == null) return null
    val name = shared.alias?.takeIf { it.isNotBlank() } ?: shared.familyName.orEmpty()
    return if (name.isBlank()) null else "来自 $name"
}

internal fun homeGreeting(hour: Int): String = when {
    hour < 6 -> "凌晨 · 好梦"
    hour < 12 -> "早安"
    hour < 18 -> "午后"
    else -> "晚上好 · 家人都在"
}

internal fun homeTaskStatusLabel(status: String?): String = when (status?.uppercase(Locale.US)) {
    "OPEN" -> "待领取"
    "IN_PROGRESS" -> "进行中"
    "REVIEW" -> "待确认"
    "DONE" -> "已完成"
    "CANCELLED" -> "已取消"
    else -> ""
}

internal fun homeTaskRewardIcon(type: String?): String = when (type?.uppercase(Locale.US)) {
    "POINTS" -> "🎁"
    "ITEM" -> "📦"
    "NONE" -> "⭕"
    else -> "⭕"
}

internal fun homeSleepText(min: Number?): String {
    if (min == null) return "—"
    val total = max(0L, Math.round(min.toDouble()))
    var h = total / 60
    var m = total % 60L
    if (m == 60L) {
        h += 1
        m = 0L
    }
    return if (h > 0) "$h 小时 $m 分" else "$m 分钟"
}

internal fun homeFormatMetric(code: String, value: Number?): String {
    if (value == null) return "—"
    val digits = when (code) {
        "STEPS", "RESTING_HR" -> 0
        else -> 0
    }
    return String.format(Locale.US, "%.${digits}f", value.toDouble())
}

internal fun homeDateLabel(value: String?): String {
    val raw = value?.trim().orEmpty()
    if (raw.length >= 10) {
        val m = raw.substring(5, 7).toIntOrNull()
        val d = raw.substring(8, 10).toIntOrNull()
        if (m != null && d != null) return "${m}月${d}日"
    }
    return raw
}

internal fun homeRelativeTime(value: String?, now: Long = System.currentTimeMillis()): String {
    val time = parseDateTime(value) ?: return ""
    val diff = (now - time) / 1000.0
    return when {
        diff < 60 -> "刚才"
        diff < 3600 -> "${(diff / 60).toInt()} 分钟前"
        diff < 86400 -> "${(diff / 3600).toInt()} 小时前"
        else -> "${(diff / 86400).toInt()} 天前"
    }
}

/** web utils/finance.js summarizePortfolio 的首页口径(持仓 + 已到期未赎回,排除已赎回/已取消) */
internal fun homeSummarizeHoldings(list: List<FinanceHolding>): Pair<Int, Double> {
    var count = 0
    var principal = 0.0
    list.forEach { p ->
        val status = (p.status ?: "").uppercase(Locale.US)
        if (status == "REDEEMED" || status == "CANCELLED") return@forEach
        count++
        principal += p.principal
    }
    return count to principal
}

internal fun homeResolveAssetCard(
    accounts: List<HomeAccount>,
    products: List<FinanceHolding>,
    loans: List<top.ihomy.app.nativeclient.features.book.LoanItem>?,
    canViewLoan: Boolean,
): HomeAssetCard {
    val fund = accounts.sumOf { it.balance }
    val (holdingCount, invest) = homeSummarizeHoldings(products)
    val debtMissing = !canViewLoan || loans == null
    val debt = if (debtMissing) 0.0 else {
        runCatching {
            top.ihomy.app.nativeclient.features.book.loanCardViews(loans!!).sumOf { view ->
                if (view.snapshot.settled) 0.0 else view.snapshot.balance
            }
        }.getOrDefault(0.0)
    }
    return HomeAssetCard(
        fund = fund,
        invest = invest,
        debt = debt,
        debtMissing = debtMissing,
        net = fund + invest - debt,
        holdingCount = holdingCount,
    )
}

/** web utils/bookTrend.js recentMonthRows:按近 6 个自然月补零 */
internal fun homeRecentMonthRows(byMonth: List<HomeMonthRow>, months: Int = 6, today: LocalDate = LocalDate.now()): List<HomeTrendRow> {
    val map = HashMap<String, Pair<Double, Double>>()
    byMonth.forEach { row ->
        val raw = row.month
        if (raw.length >= 7) {
            val key = runCatching { "${raw.substring(0, 4)}-${raw.substring(5, 7).toInt().toString().padStart(2, '0')}" }.getOrNull()
            if (key != null) {
                val old = map[key]
                map[key] = if (old == null) row.income to row.expense else (old.first + row.income) to (old.second + row.expense)
            }
        }
    }
    val out = ArrayList<HomeTrendRow>()
    val current = YearMonth.from(today)
    for (i in months - 1 downTo 0) {
        val ym = current.minusMonths(i.toLong())
        val key = "%04d-%02d".format(ym.year, ym.monthValue)
        val value = map[key] ?: (0.0 to 0.0)
        out += HomeTrendRow(key = key, label = ym.monthValue.toString(), income = value.first, expense = value.second)
    }
    return out
}

internal fun pickDefaultFloor(floorPlans: String?, extraFloors: List<Int> = emptyList()): Int {
    val set = HashSet<Int>()
    if (!floorPlans.isNullOrBlank()) {
        runCatching {
            val obj = HomeJson.parseToJsonElement(floorPlans).jsonObject
            obj.keys.forEach { key ->
                if (key != "floorOrder") key.toIntOrNull()?.let { set.add(it) }
            }
        }
    }
    extraFloors.forEach { set.add(it) }
    if (set.contains(1)) return 1
    if (set.isNotEmpty()) return set.max()
    return 1
}

internal fun homeCanReadBook(user: AuthUser?, isOwner: Boolean): Boolean {
    if (isOwner) return true
    val level = user?.bookLevel?.trim()?.uppercase(Locale.US)
    return level != "NONE"
}

internal fun homeCanWriteBook(user: AuthUser?, isOwner: Boolean): Boolean {
    if (isOwner) return true
    val level = user?.bookLevel?.trim()?.uppercase(Locale.US)
    return level.isNullOrBlank() || level == "WRITE" || level == "MANAGE"
}

internal fun homeCanViewLoan(user: AuthUser?, isOwner: Boolean): Boolean =
    isOwner || user?.permissions?.contains("loan:view") == true

internal fun homeFeatureVisible(context: Context, user: AuthUser?, code: String): Boolean {
    val gates = readFeatureGates(context, user?.id)
    return when (gates[code]) {
        "off" -> false
        else -> true
    }
}

// ---------- 户型图预览几何 ----------

internal data class FpRoom(
    val id: Long,
    val name: String,
    val poly: List<Pair<Float, Float>>,
    val cx: Float,
    val cy: Float,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

internal data class FpFurniture(val id: Long, val name: String, val x: Float, val y: Float, val w: Float, val h: Float)
internal data class FpItem(val id: Long, val name: String, val ax: Float, val ay: Float)

internal data class FloorPlanPreview(
    val rooms: List<FpRoom>,
    val furnitures: List<FpFurniture>,
    val items: List<FpItem>,
    val imageUrl: String?,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val imgTransform: Triple<Float, Float, Float>?,
) {
    val hasContent: Boolean
        get() = rooms.isNotEmpty() || furnitures.isNotEmpty() || items.isNotEmpty() || !imageUrl.isNullOrBlank()
}

private fun parseRoomPoly(geometry: String?): List<Pair<Float, Float>> {
    if (geometry.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = HomeJson.parseToJsonElement(geometry).jsonArray
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val x = (obj["x"] as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return@mapNotNull null
            val y = (obj["y"] as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return@mapNotNull null
            x to y
        }
    }.getOrDefault(emptyList())
}

internal fun buildFloorPlanPreview(data: FloorPlanData?, cfg: JsonObject? = null): FloorPlanPreview? {
    if (data == null) return null
    val rooms = data.rooms.mapNotNull { r ->
        val poly = parseRoomPoly(r.geometry)
        if (poly.size < 3) return@mapNotNull null
        val xs = poly.map { it.first }
        val ys = poly.map { it.second }
        FpRoom(
            id = r.id,
            name = r.name,
            poly = poly,
            cx = (xs.min() + xs.max()) / 2f,
            cy = (ys.min() + ys.max()) / 2f,
            minX = xs.min(),
            minY = ys.min(),
            maxX = xs.max(),
            maxY = ys.max(),
        )
    }
    val furnitures = data.furnitures.mapNotNull { f ->
        val x = f.x?.toFloat() ?: return@mapNotNull null
        val y = f.y?.toFloat() ?: return@mapNotNull null
        val w = f.w?.toFloat() ?: return@mapNotNull null
        val h = f.h?.toFloat() ?: return@mapNotNull null
        FpFurniture(f.id, f.name, x, y, w, h)
    }
    // 房间/家具只能高亮范围。缩略图与编辑器共用标点可信度与轮廓校验。
    val roomIndex = data.rooms.associateBy { it.id }
    val cabinetIndex = data.furnitures.associateBy { it.id }
    val outlines = data.rooms.associate { it.id to top.ihomy.app.nativeclient.features.item.parsePoly(it.geometry) }
    val items = data.items.mapNotNull { item ->
        if (item.markSource != "MANUAL") return@mapNotNull null
        val cabinet = item.furnitureId?.let { cabinetIndex[it] ?: return@mapNotNull null }
        val room = roomIndex[if (cabinet != null) cabinet.roomId else item.roomId] ?: return@mapNotNull null
        val point = itemAnchor(item, cabinet, room, outlines[room.id].orEmpty())
            ?.takeIf { it.level == "point" }?.point ?: return@mapNotNull null
        FpItem(item.id, item.name, point.x, point.y)
    }
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    fun collect(x: Float, y: Float) {
        if (x < minX) minX = x
        if (x > maxX) maxX = x
        if (y < minY) minY = y
        if (y > maxY) maxY = y
    }
    rooms.forEach { r -> r.poly.forEach { collect(it.first, it.second) } }
    furnitures.forEach { f ->
        collect(f.x, f.y)
        collect(f.x + f.w, f.y + f.h)
    }
    items.forEach { collect(it.ax, it.ay) }
    if (rooms.isEmpty() && furnitures.isEmpty() && items.isEmpty() && data.imageUrl.isNullOrBlank()) return null
    if (!minX.isFinite() || !minY.isFinite() || !maxX.isFinite() || !maxY.isFinite()) {
        minX = 0f
        minY = 0f
        maxX = 100f
        maxY = 100f
    }
    val pad = 26f
    return FloorPlanPreview(
        rooms = rooms,
        furnitures = furnitures,
        items = items,
        imageUrl = data.imageUrl,
        minX = minX - pad,
        minY = minY - pad,
        maxX = maxX + pad,
        maxY = maxY + pad,
        imgTransform = null,
    )
}

// ---------- 本地偏好 / 账号同步 ----------

internal object HomePrefs {
    private const val PREFS = "ihomy_home"
    const val WARM_LOCAL = "ihomy:guangchen:home:v3"
    const val WARM_LEGACY = "ihomy:guangchen:home:v1"
    const val WARM_SERVER = "home.warm.v3"
    const val DESKTOP_LOCAL = "ihomy:dashboard:layout:v3"
    const val DESKTOP_SERVER = "home.layout.v3"

    // 旧版无账号后缀的值没有可靠的归属，只允许游客读取，不能上传给下一个登录账号。
    internal fun cacheKey(key: String, userId: Long?): String = if (userId == null) key else "$key:$userId"

    private val writes = Mutex()
    private val reads = Mutex()
    private data class AccountPrefs(
        val storeId: Int,
        val userId: Long,
        val generation: Long,
        val fetchedAt: Long,
        val values: Map<String, String>,
    )
    @Volatile private var cached: AccountPrefs? = null

    fun invalidateAccountValues() { cached = null }

    /** 合并首页同一轮布局和续做读取，换账号/家庭或重新登录不复用。 */
    internal suspend fun accountValues(env: AppEnvironment, userId: Long): Map<String, String>? {
        val generation = env.session.sessionGeneration
        val storeId = System.identityHashCode(env.session)
        fun current() = env.session.sessionGeneration == generation && env.session.currentUserSnapshot()?.id == userId
        return reads.withLock {
            if (!current()) return@withLock null
            cached?.takeIf {
                it.storeId == storeId && it.userId == userId && it.generation == generation &&
                    System.nanoTime() - it.fetchedAt in 0L..2_000_000_000L
            }?.let { return@withLock it.values }
            val values = try {
                env.api.get<Map<String, String>>("/user-pref")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@withLock null
            }
            if (!current()) return@withLock null
            cached = AccountPrefs(storeId, userId, generation, System.nanoTime(), values)
            values
        }
    }

    fun read(context: Context, key: String, userId: Long?): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(cacheKey(key, userId), null)

    /** 与 Web userPref.js 一致，获取失败不能视作账号无存档。离线编辑优先在下次进入时补传。 */
    suspend fun syncRemote(
        context: Context,
        env: AppEnvironment,
        localKey: String,
        serverKey: String,
        userId: Long?,
        validate: ((String) -> Boolean)? = null,
    ): String? {
        if (userId == null) return null
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = cacheKey(localKey, userId)
        val before = sp.getString(key, null)
        val generation = env.session.sessionGeneration
        val values = accountValues(env, userId) ?: return null
        val remote = values[serverKey]?.takeIf { it.isNotBlank() }
        if (env.session.sessionGeneration != generation || env.session.currentUserSnapshot()?.id != userId) return null
        if (sp.getString(key, null) != before) return null
        if (!before.isNullOrBlank() && (remote == null || sp.getBoolean("$key:pending", false))) {
            if (remote != before) {
                sp.edit().putBoolean("$key:pending", true).apply()
                upload(context, env, key, serverKey, before, userId, generation)
            } else {
                sp.edit().remove("$key:pending").apply()
            }
            return null
        }
        if (remote == null || remote == before) return null
        val valid = when (serverKey) {
            WARM_SERVER -> parseWarmLayout(remote) != null
            DESKTOP_SERVER -> parseDesktopLayout(remote) != null
            else -> validate?.invoke(remote) == true
        }
        if (!valid) return null
        sp.edit().putString(key, remote).apply()
        return remote
    }

    fun saveLocalAndRemote(
        context: Context,
        scope: CoroutineScope,
        env: AppEnvironment,
        localKey: String,
        serverKey: String,
        value: String,
        userId: Long?,
        debounceMillis: Long = 0,
    ) {
        if (env.session.currentUserSnapshot()?.id != userId) return
        val key = cacheKey(localKey, userId)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key, value)
            .putBoolean("$key:pending", userId != null)
            .apply()
        if (userId != null) {
            val generation = env.session.sessionGeneration
            scope.launch(Dispatchers.IO) {
                if (debounceMillis > 0) kotlinx.coroutines.delay(debounceMillis)
                upload(context, env, key, serverKey, value, userId, generation)
            }
        }
    }

    private suspend fun upload(
        context: Context,
        env: AppEnvironment,
        key: String,
        serverKey: String,
        value: String,
        userId: Long,
        generation: Long,
    ) = writes.withLock {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // 账号切换或连续拖拽时，排队中的旧版本不再提交。
        if (env.session.sessionGeneration != generation || env.session.currentUserSnapshot()?.id != userId ||
            value != sp.getString(key, null) || !sp.getBoolean("$key:pending", false)
        ) return@withLock
        try {
            env.api.put<Unit, Map<String, String>>("/user-pref", mapOf("key" to serverKey, "value" to value))
            cached = null
            if (value == sp.getString(key, null)) sp.edit().remove("$key:pending").apply()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 保留 pending，下次拉取成功时重试。
        }
    }
}

// ---------- 每日内容偏好 ----------

internal data class DailyPrefs(
    val imageOn: Boolean = true,
    val knowledgeOn: Boolean = true,
    val types: List<String> = listOf("history", "life"),
)

internal fun readDailyPrefs(context: Context): DailyPrefs {
    val raw = context.getSharedPreferences("ihomy-daily", Context.MODE_PRIVATE).getString("prefs", null)
        ?: context.getSharedPreferences("ihomy_home", Context.MODE_PRIVATE).getString("ihomy-daily", null)
    if (raw.isNullOrBlank()) return DailyPrefs()
    return runCatching {
        val obj = HomeJson.parseToJsonElement(raw) as? JsonObject ?: return DailyPrefs()
        val imageOn = (obj["imageOn"] as? JsonPrimitive)?.booleanOrNull ?: true
        val knowledgeOn = (obj["knowledgeOn"] as? JsonPrimitive)?.booleanOrNull ?: true
        val types = (obj["types"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.takeIf { it.isNotEmpty() }
            ?: listOf("history", "life")
        DailyPrefs(imageOn = imageOn, knowledgeOn = knowledgeOn, types = types)
    }.getOrDefault(DailyPrefs())
}

// ---------- 暖居组件注册表(对齐 components/warm/widgets/registry.js) ----------

internal data class WarmWidgetDef(
    val id: String,
    val module: String? = null,
    val style: String,
    val label: String,
    val styleKey: String,
    val icon: String,
    val span: Int,
    val row: Int,
    val chip: Int,
    val dataKey: String? = null,
)

internal val WARM_WIDGETS: List<WarmWidgetDef> = listOf(
    WarmWidgetDef("weather", "weather", "window", "天气活窗", "warm.style.weatherWindow", "🌤", 8, 4, 1),
    WarmWidgetDef("feed", "blog", "list", "家人动态", "warm.style.feedList", "👥", 4, 4, 3),
    WarmWidgetDef("feed:cards", "blog", "cards", "家人动态", "warm.style.feedCards", "👥", 8, 3, 3),
    WarmWidgetDef("photos", "album", "stack", "照片", "warm.style.photoStack", "📷", 4, 2, 2),
    WarmWidgetDef("photos:carousel", "album", "carousel", "照片", "warm.style.photoCarousel", "📷", 8, 3, 2),
    WarmWidgetDef("anni", "anniversary", "countdown", "纪念日", "warm.style.anniCountdown", "🎂", 4, 2, 1),
    WarmWidgetDef("anni:cards", "anniversary", "cards", "纪念日", "warm.style.anniCards", "🎂", 6, 3, 1),
    WarmWidgetDef("finance", "book", "overview", "本月收支", "warm.style.finOverview", "💰", 4, 2, 3),
    WarmWidgetDef("finance:trend", "book", "trend", "本月收支", "warm.style.finTrend", "💰", 6, 3, 3, dataKey = "ledger"),
    WarmWidgetDef("item", "item", "floorplan", "寻物", "warm.style.itemFloorplan", "📦", 4, 2, 5),
    WarmWidgetDef("task", "task", "list", "悬赏任务", "warm.style.taskList", "🎯", 4, 2, 5),
    WarmWidgetDef("wish", "wish", "list", "愿望单", "warm.style.wishList", "⭐", 4, 2, 3),
    WarmWidgetDef("reminder", "reminder", "list", "今日", "warm.style.reminderList", "🔔", 4, 2, 1),
    WarmWidgetDef("daily", null, "daily", "每日一图", "warm.style.daily", "🌅", 4, 3, 2),
)

internal val WARM_WIDGET_BY_ID: Map<String, WarmWidgetDef> = WARM_WIDGETS.associateBy { it.id }

internal val WARM_MODULE_DEFAULT: Map<String, String> = buildMap {
    WARM_WIDGETS.forEach { w ->
        val module = w.module
        if (module != null && !containsKey(module)) put(module, w.id)
    }
}

internal data class WarmModuleMeta(val title: String, val path: String, val icon: String)

internal val WARM_MODULE_META: Map<String, WarmModuleMeta> = mapOf(
    "blog" to WarmModuleMeta("博客", "/blog", "📝"),
    "diary" to WarmModuleMeta("日记本", "/diary", "📖"),
    "album" to WarmModuleMeta("相册", "/album", "📷"),
    "cinema" to WarmModuleMeta("放映厅", "/cinema", "🎬"),
    "music" to WarmModuleMeta("音乐", "/music", "🎵"),
    "library" to WarmModuleMeta("书架", "/library", "📚"),
    "item" to WarmModuleMeta("物品定位", "/item", "📦"),
    "kitchen" to WarmModuleMeta("厨房", "/kitchen", "🍳"),
    "anniversary" to WarmModuleMeta("纪念日", "/plan?tab=anniversary", "🎂"),
    "points" to WarmModuleMeta("积分商城", "/points", "🏆"),
    "achievement" to WarmModuleMeta("成就墙", "/achievements", "🥇"),
    "task" to WarmModuleMeta("任务悬赏", "/task", "🎯"),
    "reminder" to WarmModuleMeta("今日", "/plan?tab=today", "🔔"),
    "plan" to WarmModuleMeta("家庭计划", "/plan", "📋"),
    "wish" to WarmModuleMeta("愿望单", "/wish", "⭐"),
    "book" to WarmModuleMeta("记账本", "/book", "💰"),
    "tree" to WarmModuleMeta("家谱", "/tree", "🌳"),
    "tools" to WarmModuleMeta("工具箱", "/tools", "🧰"),
    "member" to WarmModuleMeta("家庭成员", "/member", "👨‍👩‍👧"),
    "storage" to WarmModuleMeta("文件浏览", "/storage/files", "🗂"),
    "chat" to WarmModuleMeta("聊天室", "/chat", "💬"),
    "games" to WarmModuleMeta("小游戏", "/games", "🎮"),
    "vault" to WarmModuleMeta("保险箱", "/vault", "🔐"),
    "iot" to WarmModuleMeta("智能家居", "/iot", "🏠"),
    "help" to WarmModuleMeta("帮助", "/help", "❓"),
    "announcement" to WarmModuleMeta("家庭公告", "/announcement", "📢"),
    "recycle" to WarmModuleMeta("回收站", "/recycle", "🗑"),
)

internal fun warmSiblingsOf(id: String): List<WarmWidgetDef> {
    val def = WARM_WIDGET_BY_ID[id] ?: return emptyList()
    val module = def.module ?: return emptyList()
    return WARM_WIDGETS.filter { it.module == module && it.id != id }
}

/** 暖居布局项(对应 web utils/warmHomeLayout 的 { id, span, row, featured }) */
@Serializable
internal data class WarmLayoutEntry(
    val id: String,
    val span: Int = 4,
    val row: Int = 2,
    val featured: Boolean = false,
)

internal data class WarmWidget(
    val id: String,
    val base: String,
    val module: String?,
    val kind: String,
    val label: String,
    val icon: String,
    val path: String?,
    val span: Int,
    val row: Int,
    val featured: Boolean,
    val chip: Int,
    val styleKey: String,
    val dataKey: String?,
    val component: String?,
)

internal val WARM_DEFAULT_LAYOUT: List<WarmLayoutEntry> = listOf(
    WarmLayoutEntry("photos", 8, 6, true),
    WarmLayoutEntry("reminder", 4, 3, true),
    WarmLayoutEntry("feed", 4, 3, true),
    WarmLayoutEntry("anni", 4, 3),
    WarmLayoutEntry("finance", 8, 3),
)

internal val WARM_ALLOWED_SPANS = listOf(1, 2, 4, 6, 8, 12)
internal val WARM_ALLOWED_ROWS = listOf(1, 2, 3, 4, 6)

internal fun resolveWarmWidget(entry: WarmLayoutEntry): WarmWidget? {
    val id = entry.id
    if (id == "__slot__" || id == "__preview__") return null
    if (id.startsWith("link:")) {
        val code = id.removePrefix("link:")
        val meta = WARM_MODULE_META[code] ?: return null
        return WarmWidget(
            id = id,
            base = id,
            module = code,
            kind = "link",
            label = meta.title,
            icon = meta.icon,
            path = meta.path,
            span = entry.span,
            row = entry.row,
            featured = entry.featured,
            chip = 3,
            styleKey = "",
            dataKey = null,
            component = null,
        )
    }
    val def = WARM_WIDGET_BY_ID[id] ?: return null
    val base = if (def.module != null) WARM_MODULE_DEFAULT[def.module] ?: def.id else def.id
    return WarmWidget(
        id = def.id,
        base = base,
        module = def.module,
        kind = "widget",
        label = def.label,
        icon = def.icon,
        path = WARM_MODULE_META[def.module]?.path,
        span = entry.span,
        row = entry.row,
        featured = entry.featured,
        chip = def.chip,
        styleKey = def.styleKey,
        dataKey = def.dataKey,
        component = when (def.id) {
            "feed:cards", "photos", "photos:carousel", "anni:cards", "finance:trend" -> def.id
            else -> null
        },
    )
}

internal fun parseWarmLayout(raw: String?): List<WarmLayoutEntry>? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val arr = HomeJson.parseToJsonElement(raw).jsonArray
        val out = ArrayList<WarmLayoutEntry>()
        arr.forEach { el ->
            when (el) {
                is JsonPrimitive -> {
                    val id = el.contentOrNull ?: return@forEach
                    val def = WARM_WIDGET_BY_ID[id]
                    val span = def?.span ?: 4
                    val row = def?.row ?: 2
                    val entry = WarmLayoutEntry(id, span, row)
                    if (resolveWarmWidget(entry) != null) out += entry
                }
                is JsonObject -> {
                    val id = (el["id"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                    val def = WARM_WIDGET_BY_ID[id]
                    val span = (el["span"] as? JsonPrimitive)?.intOrNull?.takeIf { it in WARM_ALLOWED_SPANS } ?: def?.span ?: 4
                    val row = (el["row"] as? JsonPrimitive)?.intOrNull?.takeIf { it in WARM_ALLOWED_ROWS } ?: def?.row ?: 2
                    val featured = (el["featured"] as? JsonPrimitive)?.booleanOrNull ?: false
                    val entry = WarmLayoutEntry(id, span, row, featured)
                    if (resolveWarmWidget(entry) != null) out += entry
                }
                else -> Unit
            }
        }
        out.distinctBy { it.id }.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

internal fun warmVTier(row: Int): String = when (row) {
    2 -> "S"
    3 -> "M"
    4 -> "L"
    6 -> "XL"
    else -> "M"
}

internal fun warmNFeed(row: Int): Int = when (warmVTier(row)) { "S" -> 2; "M" -> 4; "L" -> 6; "XL" -> 9; else -> 3 }
internal fun warmNTask(row: Int): Int = when (warmVTier(row)) { "S" -> 2; "M" -> 3; "L" -> 5; "XL" -> 8; else -> 3 }
internal fun warmNWish(row: Int): Int = when (warmVTier(row)) { "S" -> 2; "M" -> 4; "L" -> 6; "XL" -> 10; else -> 3 }
internal fun warmNReminder(row: Int): Int = when (warmVTier(row)) { "S" -> 2; "M" -> 4; "L" -> 6; "XL" -> 10; else -> 3 }
internal fun warmNItem(row: Int): Int = when (warmVTier(row)) { "S" -> 1; "M" -> 2; "L" -> 3; "XL" -> 5; else -> 2 }
internal fun warmNAnni(row: Int): Int = when (warmVTier(row)) { "S" -> 1; "M" -> 3; "L" -> 4; "XL" -> 6; else -> 1 }

internal val WARM_TILE_PATH: Map<String, String> = mapOf(
    "weather" to "/weather",
    "feed" to "/blog",
    "photos" to "/album",
    "anni" to "/plan?tab=anniversary",
    "finance" to "/book",
    "item" to "/item",
    "task" to "/task",
    "wish" to "/wish",
    "reminder" to "/plan?tab=today",
)

internal val WARM_LINK_IDS = setOf("weather", "anni", "finance")
internal val WARM_GUEST_HIDDEN = setOf("finance", "item", "task", "reminder")

/** 桌面自由布局组件(对应 views/Home.vue) */
@Serializable
internal data class DesktopWidget(
    val id: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val uid: String = id,
    val z: Int = 0,
)

internal val DESKTOP_DEFAULT_LAYOUT: List<DesktopWidget> = listOf(
    DesktopWidget("feed", 0.0, 0.0, 4.0 / 12.0, 5.0 / 9.0),
    DesktopWidget("weather", 4.0 / 12.0, 0.0, 3.0 / 12.0, 3.0 / 9.0),
    DesktopWidget("anni", 7.0 / 12.0, 0.0, 3.0 / 12.0, 3.0 / 9.0),
    DesktopWidget("today", 4.0 / 12.0, 3.0 / 9.0, 3.0 / 12.0, 2.0 / 9.0),
    DesktopWidget("album", 0.0, 5.0 / 9.0, 4.0 / 12.0, 4.0 / 9.0),
    DesktopWidget("search", 4.0 / 12.0, 5.0 / 9.0, 4.0 / 12.0, 5.0 / 9.0),
    DesktopWidget("recipe", 8.0 / 12.0, 3.0 / 9.0, 2.0 / 12.0, 2.0 / 9.0),
    DesktopWidget("wish", 10.0 / 12.0, 3.0 / 9.0, 2.0 / 12.0, 2.0 / 9.0),
    DesktopWidget("finance", 8.0 / 12.0, 5.0 / 9.0, 2.0 / 12.0, 2.0 / 9.0),
    DesktopWidget("asset", 10.0 / 12.0, 5.0 / 9.0, 2.0 / 12.0, 2.0 / 9.0),
    DesktopWidget("health", 10.0 / 12.0, 7.0 / 9.0, 2.0 / 12.0, 2.0 / 9.0),
)

internal val DESKTOP_DEFAULT_SIZE: Map<String, Pair<Int, Int>> = mapOf(
    "feed" to (4 to 5),
    "album" to (5 to 4),
    "search" to (4 to 5),
    "weather" to (3 to 3),
    "today" to (3 to 3),
    "anni" to (3 to 3),
    "recipe" to (2 to 2),
    "wish" to (2 to 2),
    "finance" to (2 to 2),
    "asset" to (2 to 2),
    "health" to (2 to 2),
    "task" to (3 to 3),
    "daily" to (2 to 3),
)

internal val DESKTOP_WIDGET_LABELS: Map<String, Pair<String, String>> = mapOf(
    "feed" to ("家人动态" to "👥"),
    "task" to ("悬赏任务" to "🎯"),
    "today" to ("今日" to "📌"),
    "weather" to ("天气" to "🌤"),
    "anni" to ("近期纪念日" to "🎂"),
    "recipe" to ("今日推荐" to "🍳"),
    "search" to ("寻物" to "📦"),
    "wish" to ("愿望单" to "⭐"),
    "finance" to ("本月收支" to "💰"),
    "asset" to ("资产" to "🏦"),
    "health" to ("健康" to "❤️"),
    "album" to ("家庭相册" to "📷"),
    "daily" to ("每日一图" to "🌅"),
)

internal fun desktopTier(w: DesktopWidget): String {
    val area = w.w * 12.0 * (w.h * 9.0)
    return when {
        area <= 4.0 -> "S"
        area <= 9.0 -> "M"
        area <= 20.0 -> "L"
        else -> "XL"
    }
}

internal fun desktopNFeed(w: DesktopWidget): Int = when (desktopTier(w)) { "S" -> 2; "M" -> 4; "L" -> 6; "XL" -> 8; else -> 4 }
internal fun desktopNTask(w: DesktopWidget): Int = when (desktopTier(w)) { "S" -> 2; "M" -> 3; "L" -> 5; "XL" -> 50; else -> 3 }
internal fun desktopNReminder(w: DesktopWidget): Int = when (desktopTier(w)) { "S" -> 0; "M" -> 3; "L" -> 6; "XL" -> 50; else -> 3 }
internal fun desktopNAnni(w: DesktopWidget): Int = when (desktopTier(w)) { "S" -> 1; "M" -> 3; "L" -> 5; "XL" -> 50; else -> 3 }
internal fun desktopNRecipe(w: DesktopWidget): Int = when (desktopTier(w)) { "S" -> 1; "M" -> 2; "L" -> 4; "XL" -> 6; else -> 2 }
internal fun desktopNWish(w: DesktopWidget): Int = when (desktopTier(w)) { "S" -> 2; "M" -> 5; "L" -> 8; "XL" -> 50; else -> 5 }

internal fun parseDesktopLayout(raw: String?): List<DesktopWidget>? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val arr = HomeJson.parseToJsonElement(raw).jsonArray
        val out = ArrayList<DesktopWidget>()
        arr.forEachIndexed { index, el ->
            val obj = el as? JsonObject ?: return@forEachIndexed
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return@forEachIndexed
            if (!DESKTOP_WIDGET_LABELS.containsKey(id) && id != "daily") return@forEachIndexed
            val x = (obj["x"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
            val y = (obj["y"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
            val w = (obj["w"] as? JsonPrimitive)?.doubleOrNull ?: 0.25
            val h = (obj["h"] as? JsonPrimitive)?.doubleOrNull ?: 0.25
            out += DesktopWidget(
                id = id,
                x = x.coerceIn(0.0, 1.0),
                y = y.coerceIn(0.0, 1.0),
                w = w.coerceIn(0.05, 1.0),
                h = h.coerceIn(0.05, 1.0),
                uid = "${id}_$index",
            )
        }
        out.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

internal fun desktopJson(widgets: List<DesktopWidget>): String {
    val arr = kotlinx.serialization.json.buildJsonArray {
        widgets.forEach { w ->
            add(kotlinx.serialization.json.buildJsonObject {
                put("id", JsonPrimitive(w.id))
                put("x", JsonPrimitive(w.x))
                put("y", JsonPrimitive(w.y))
                put("w", JsonPrimitive(w.w))
                put("h", JsonPrimitive(w.h))
            })
        }
    }
    return arr.toString()
}

internal fun homeHourNow(): Int = LocalTime.now().hour

internal fun ItemRow.homeItemLink(): String = "/item?focus=search&itemId=$id" + if (onMap()) "&view=map" else ""

/** 先返回文字直查，仅在确实没有命中时询问语义服务。 */
internal suspend fun AppEnvironment.homeItemSearch(keyword: String): Pair<List<ItemRow>, Boolean> {
    val direct = api.get<List<ItemRow>>("/item/list", mapOf("keyword" to keyword))
    if (direct.isNotEmpty()) return direct.orderItems(keyword) to false
    val fallback = api.post<AiFindResponse, AiFindPayload>("/item/ai/find", AiFindPayload(keyword))
    return fallback.matches.orderItems(keyword) to true
}
