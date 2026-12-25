package top.ihomy.app.nativeclient.features.home

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.GcButton
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.models.CheckinResult
import top.ihomy.app.nativeclient.core.models.FeedItem
import top.ihomy.app.nativeclient.core.models.PointsStats
import top.ihomy.app.nativeclient.core.models.TaskItem
import top.ihomy.app.nativeclient.core.models.WishItem
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.features.book.BookAccount
import top.ihomy.app.nativeclient.features.book.LoanItem
import top.ihomy.app.nativeclient.features.book.FinanceProduct
import top.ihomy.app.nativeclient.features.book.syncLoanRepays
import top.ihomy.app.nativeclient.features.item.AiFindResponse
import top.ihomy.app.nativeclient.features.item.FloorPlanData
import top.ihomy.app.nativeclient.features.item.House
import top.ihomy.app.nativeclient.features.item.ItemRow
import top.ihomy.app.nativeclient.features.item.Room
import top.ihomy.app.nativeclient.features.kitchen.RecipeMenu
import top.ihomy.app.nativeclient.features.kitchen.RecipeRecommend
import top.ihomy.app.nativeclient.features.settings.readFeatureGates
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import top.ihomy.app.nativeclient.features.weather.WeatherNow
import kotlin.math.roundToInt
import kotlin.random.Random

/** /health/summary 首页卡只需要这三项;未知字段由 HomeJson 忽略。 */
@Serializable
private data class DesktopHealthResp(
    val hasData: Boolean = false,
    val items: List<HomeHealthItem> = emptyList(),
)

/** 与 web views/Home.vue 的 widgetLabel / route title 对齐的极小工具。 */
private fun desktopNum(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return "0"
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
}

private fun desktopRouteTitle(path: String): String = when {
    path.startsWith("/blog") -> "博客"
    path.startsWith("/kitchen") -> "菜谱"
    path == "/diary" -> "日记本"
    path.startsWith("/album") -> "相册"
    path == "/cinema" -> "放映厅"
    path.startsWith("/wish") -> "愿望单"
    path.startsWith("/task") -> "任务悬赏"
    path.startsWith("/library") -> "书架"
    path.startsWith("/plan") -> "家庭计划"
    path.startsWith("/book") -> "记账本"
    path == "/weather" -> "天气"
    path.startsWith("/item") -> "物品定位"
    path.startsWith("/health") -> "健康"
    path.startsWith("/points") -> "积分商城"
    else -> ""
}

/**
 * 非暖居主题(光尘 / 流动玻璃)平板首页:1:1 移植 frontend/src/views/Home.vue。
 * 自由布局画布(0~1 比例坐标),卡片可拖动 / 缩放 / 增删,布局本地 + 账号同步。
 *
 * 适配说明:原生主壳侧栏不在本模块权限内,Web 侧栏的编辑开关与拖入来源用
 * 页面顶部「编辑首页」按钮 + 编辑态组件托盘代替;组件拖拽、缩放、删除、恢复默认与
 * 持久化语义保持一致。
 */
@Composable
internal fun DesktopHomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val loggedIn = user != null
    val isOwner = user?.role == "OWNER"
    val canReadBook = homeCanReadBook(user, isOwner)
    val canWriteBook = homeCanWriteBook(user, isOwner)
    val canViewLoan = homeCanViewLoan(user, isOwner)
    val open: (String) -> Unit = { path -> onOpenWeb(path, desktopRouteTitle(path)) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // ---------- 布局 ----------
    var widgets by remember {
        mutableStateOf(
            parseDesktopLayout(HomePrefs.read(context, HomePrefs.DESKTOP_LOCAL))
                ?: DESKTOP_DEFAULT_LAYOUT.map { it.copy(uid = "${it.id}_d") },
        )
    }
    var touched by remember { mutableStateOf(false) }
    var editMode by remember { mutableStateOf(false) }
    var zCounter by remember { mutableIntStateOf(20) }

    fun persistLayout(list: List<DesktopWidget>) {
        widgets = list
        touched = true
        HomePrefs.saveLocalAndRemote(
            context = context,
            scope = scope,
            env = env,
            localKey = HomePrefs.DESKTOP_LOCAL,
            serverKey = HomePrefs.DESKTOP_SERVER,
            value = desktopJson(list),
            userId = user?.id,
        )
    }

    LaunchedEffect(user?.id) {
        val remote = HomePrefs.syncRemote(
            context,
            env,
            HomePrefs.DESKTOP_LOCAL,
            HomePrefs.DESKTOP_SERVER,
            user?.id,
        )
        if (remote != null && !touched && !editMode) {
            parseDesktopLayout(remote)?.let { widgets = it }
        }
    }

    val gateMap = remember(user?.id) { readFeatureGates(context, user?.id) }
    val displayMode = rememberHomeDisplayMode(user?.id)
    // web 侧栏来源可见性:off 隐藏,adult 在未成年模式下隐藏
    fun gateOff(id: String): Boolean = when (id) {
        "feed" -> !homeGateVisible(gateMap["blog"], displayMode)
        "task" -> !homeGateVisible(gateMap["task"], displayMode)
        "today" -> !homeGateVisible(gateMap["reminder"], displayMode) || !homeGateVisible(gateMap["plan"], displayMode)
        "anni" -> !homeGateVisible(gateMap["anniversary"], displayMode) || !homeGateVisible(gateMap["plan"], displayMode)
        "recipe" -> !homeGateVisible(gateMap["kitchen"], displayMode)
        "search" -> !homeGateVisible(gateMap["item"], displayMode)
        "wish" -> !homeGateVisible(gateMap["wish"], displayMode)
        "finance", "asset" -> !homeGateVisible(gateMap["book"], displayMode)
        "health" -> !homeGateVisible(gateMap["health"], displayMode)
        "album" -> !homeGateVisible(gateMap["album"], displayMode)
        else -> false
    }

    // ---------- 数据 ----------
    var retryKey by remember { mutableIntStateOf(0) }

    var home by remember { mutableStateOf<PublicHome?>(null) }
    var feeds by remember { mutableStateOf<List<FeedItem>>(emptyList()) }
    var tasks by remember { mutableStateOf<List<TaskItem>>(emptyList()) }
    var pointsStats by remember { mutableStateOf(PointsStats()) }
    var checkingIn by remember { mutableStateOf(false) }
    var reminders by remember { mutableStateOf<List<AgendaRow>>(emptyList()) }
    var bookSummary by remember { mutableStateOf<BookSummary?>(null) }
    var financeList by remember { mutableStateOf<List<FinanceProduct>>(emptyList()) }
    var assetAccounts by remember { mutableStateOf<List<BookAccount>>(emptyList()) }
    var assetLoans by remember { mutableStateOf<List<LoanItem>?>(null) }
    var wishes by remember { mutableStateOf<List<WishItem>>(emptyList()) }
    var recipes by remember { mutableStateOf<List<RecipeRecommend>>(emptyList()) }
    var healthSummary by remember { mutableStateOf<DesktopHealthResp?>(null) }
    var weatherNow by remember { mutableStateOf<WeatherNow?>(null) }
    var weatherDetail by remember { mutableStateOf<WeatherDetail?>(null) }

    var itemKeyword by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ItemRow>>(emptyList()) }
    var searchSource by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }
    var aiSearching by remember { mutableStateOf(false) }
    var matchIdx by remember { mutableIntStateOf(0) }
    var itemHouses by remember { mutableStateOf<List<House>>(emptyList()) }
    var itemHouseId by remember { mutableStateOf<Long?>(null) }
    var itemFloor by remember { mutableIntStateOf(1) }
    var itemFloorPlan by remember { mutableStateOf<FloorPlanData?>(null) }

    val dailyPrefs = remember { readDailyPrefs(context) }
    var dailyImage by remember { mutableStateOf<HomeDailyImage?>(null) }
    var dailyKnowledge by remember { mutableStateOf<String?>(null) }
    var dailyKey by remember { mutableIntStateOf(0) }
    val hasDaily = widgets.any { it.id == "daily" }

    suspend fun loadFloorPlanPreview(houseId: Long, floor: Int) {
        val data = runCatching {
            env.api.get<FloorPlanData>(
                "/item/floor-plan",
                mapOf("houseId" to houseId.toString(), "floor" to floor.toString()),
            )
        }.getOrNull()
        itemFloorPlan = data
    }

    LaunchedEffect(retryKey, user?.id, loggedIn) {
        coroutineScope {
            launch {
                home = runCatching { env.api.get<PublicHome>("/public/home") }.getOrNull()
            }
            launch {
                val path = if (loggedIn) "/home/feed" else "/public/feed"
                feeds = runCatching {
                    env.api.get<List<FeedItem>>(path, mapOf("limit" to "20"))
                }.getOrDefault(emptyList())
            }
            launch {
                if (!loggedIn) return@launch
                tasks = runCatching { env.api.get<List<TaskItem>>("/task/list") }
                    .getOrDefault(emptyList())
                    .filter { (it.status ?: "").uppercase() != "CANCELLED" }
            }
            launch {
                if (!loggedIn) return@launch
                runCatching { env.api.get<PointsStats>("/points/stats") }.onSuccess { pointsStats = it }
            }
            launch {
                if (!loggedIn) return@launch
                reminders = runCatching {
                    buildAgenda(env.api.get<TodayResponse>("/plan/today"))
                }.getOrDefault(emptyList())
            }
            launch {
                if (!loggedIn || !canReadBook) return@launch
                val summary = runCatching { env.api.get<BookSummary>("/book/summary") }.getOrNull()
                if (summary != null) bookSummary = summary
                financeList = runCatching { env.api.get<List<FinanceProduct>>("/finance/list") }
                    .getOrDefault(emptyList())
            }
            launch {
                if (!loggedIn || !canReadBook) return@launch
                val loans = if (canViewLoan) {
                    runCatching { env.api.get<List<LoanItem>>("/loan/list") }.getOrNull()
                } else null
                val accounts = runCatching { env.api.get<List<BookAccount>>("/book/accounts") }
                    .getOrDefault(emptyList())
                assetLoans = loans
                assetAccounts = accounts
                // web loadAssets:有贷款时顺手幂等补记到期月供(只读档位不写),变化后重取账户/摘要
                if (!loans.isNullOrEmpty() && canWriteBook) {
                    val sync = runCatching { syncLoanRepays(env.api, loans) }.getOrNull()
                    if (sync != null && (sync.created > 0 || sync.moved > 0 || sync.adjusted > 0)) {
                        runCatching { env.api.get<List<BookAccount>>("/book/accounts") }
                            .getOrNull()?.let { assetAccounts = it }
                        runCatching { env.api.get<BookSummary>("/book/summary") }
                            .getOrNull()?.let { bookSummary = it }
                        runCatching { env.api.get<List<FinanceProduct>>("/finance/list") }
                            .getOrNull()?.let { financeList = it }
                    }
                }
            }
            launch {
                wishes = runCatching { env.api.get<List<WishItem>>("/wish/list") }
                    .getOrDefault(emptyList())
            }
            launch {
                recipes = runCatching { env.api.get<RecipeMenu>("/kitchen/menu") }
                    .getOrNull()?.todayRecommend.orEmpty()
            }
            launch {
                if (!loggedIn) return@launch
                val resp = runCatching {
                    env.api.get<DesktopHealthResp>("/health/summary", mapOf("days" to "7"))
                }.getOrNull()
                if (resp != null) healthSummary = resp
            }
            launch {
                runCatching { env.api.get<WeatherNow>("/public/weather") }.onSuccess { weatherNow = it }
                runCatching { env.api.get<WeatherDetail>("/public/weather/detail") }.onSuccess { weatherDetail = it }
            }
            launch {
                if (!loggedIn) return@launch
                val houses = runCatching { env.api.get<List<House>>("/item/house/list") }
                    .getOrDefault(emptyList())
                itemHouses = houses
                if (houses.isNotEmpty() && itemHouseId == null) {
                    val house = houses.first()
                    itemHouseId = house.id
                    val rooms = runCatching {
                        env.api.get<List<Room>>("/item/room/list", mapOf("houseId" to house.id.toString()))
                    }.getOrDefault(emptyList())
                    val floor = pickDefaultFloor(house.floorPlans, rooms.map { it.floor })
                    itemFloor = floor
                    loadFloorPlanPreview(house.id, floor)
                }
            }
        }
    }

    LaunchedEffect(dailyKey, hasDaily) {
        if (!hasDaily) return@LaunchedEffect
        if (dailyPrefs.imageOn) {
            dailyImage = runCatching { env.api.get<HomeDailyImage>("/public/daily-image") }.getOrNull()
        }
        if (dailyPrefs.knowledgeOn) {
            val types = dailyPrefs.types.joinToString(",")
            dailyKnowledge = runCatching {
                env.api.get<HomeDailyKnowledge>("/public/daily-knowledge", mapOf("types" to types)).content
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    // ---------- 寻物搜索 ----------
    val currentMatch = searchResults.getOrNull(matchIdx)

    fun clearItemSearch() {
        itemKeyword = ""
        searchResults = emptyList()
        matchIdx = 0
        searched = false
        searchSource = ""
        aiSearching = false
    }

    fun focusMatch(idx: Int) {
        val item = searchResults.getOrNull(idx) ?: return
        matchIdx = idx
        var switched = false
        val hid = item.houseId
        if (hid != null && hid != itemHouseId) {
            itemHouseId = hid
            switched = true
        }
        val floor = item.floor
        if (floor != null && floor != itemFloor) {
            itemFloor = floor
            switched = true
        }
        if (switched) {
            val targetHouse = itemHouseId
            if (targetHouse != null) {
                scope.launch { loadFloorPlanPreview(targetHouse, itemFloor) }
            }
        }
    }

    fun pickInitialMatch(): Int {
        val hits = searchResults
        if (hits.isEmpty()) return -1
        fun inHouse(it: ItemRow): Boolean = it.houseId != null && it.houseId == itemHouseId
        fun onFloor(it: ItemRow, f: Int): Boolean = it.floor != null && it.floor == f
        var i = hits.indexOfFirst { inHouse(it) && onFloor(it, itemFloor) }
        if (i >= 0) return i
        val houseHits = hits.filter { inHouse(it) }
        val floors = houseHits.mapNotNull { it.floor }.distinct()
        if (floors.isNotEmpty()) {
            val target = if (floors.contains(1)) 1 else floors.max()
            i = hits.indexOfFirst { inHouse(it) && onFloor(it, target) }
            if (i >= 0) return i
        }
        return 0
    }

    fun focusInitialMatch() {
        val idx = pickInitialMatch()
        if (idx >= 0) focusMatch(idx) else matchIdx = 0
    }

    fun searchItems() {
        val kw = itemKeyword.trim()
        if (kw.isEmpty()) {
            clearItemSearch()
            return
        }
        searched = true
        searchSource = "keyword"
        scope.launch {
            searchResults = runCatching {
                env.api.get<List<ItemRow>>("/item/list", mapOf("keyword" to kw))
            }.getOrDefault(emptyList())
            if (searchResults.isNotEmpty()) {
                focusInitialMatch()
                return@launch
            }
            aiSearching = true
            try {
                val r = runCatching {
                    env.api.get<AiFindResponse>("/item/ai/find", mapOf("query" to kw))
                }.getOrNull()
                if (!r?.matches.isNullOrEmpty()) {
                    searchResults = r?.matches.orEmpty()
                    searchSource = "ai"
                }
            } finally {
                aiSearching = false
            }
            if (searchResults.isNotEmpty()) focusInitialMatch() else matchIdx = 0
        }
    }

    fun prevMatch() {
        if (matchIdx > 0) focusMatch(matchIdx - 1)
    }

    fun nextMatch() {
        if (matchIdx < searchResults.lastIndex) focusMatch(matchIdx + 1)
    }

    // ---------- 可见组件 ----------
    val anniversaries = home?.stats?.upcomingEvents.orEmpty()
    val visibleWidgets = widgets.filter { w ->
        // web views/Home.vue visibleWidgets:仅按登录/账本/数据有无过滤,不再叠加设备功能开关
        when (w.id) {
            "today", "task", "search" -> loggedIn
            "finance", "asset" -> loggedIn && canReadBook
            "health" -> loggedIn
            "anni" -> anniversaries.isNotEmpty()
            "wish" -> wishes.isNotEmpty()
            "recipe" -> recipes.isNotEmpty()
            else -> true
        }
    }

    // ---------- 布局操作 ----------
    fun bringToFront(uid: String) {
        val next = (zCounter + 1).coerceAtMost(59)
        zCounter = next
        widgets = widgets.map { if (it.uid == uid) it.copy(z = next) else it }
    }

    fun moveBy(uid: String, dx: Double, dy: Double) {
        widgets = widgets.map { w ->
            if (w.uid != uid) w else w.copy(
                x = (w.x + dx).coerceIn(0.0, (1.0 - w.w).coerceAtLeast(0.0)),
                y = (w.y + dy).coerceIn(0.0, (1.0 - w.h).coerceAtLeast(0.0)),
            )
        }
    }

    fun resizeBy(uid: String, dx: Double, dy: Double, canvasW: Float, canvasH: Float, minW: Float, minH: Float) {
        val minWf = (minW / canvasW.coerceAtLeast(1f)).toDouble()
        val minHf = (minH / canvasH.coerceAtLeast(1f)).toDouble()
        widgets = widgets.map { w ->
            if (w.uid != uid) return@map w
            val maxW = (1.0 - w.x).coerceAtLeast(0.02)
            val maxH = (1.0 - w.y).coerceAtLeast(0.02)
            val lowW = minWf.coerceAtMost(maxW)
            val lowH = minHf.coerceAtMost(maxH)
            w.copy(
                w = (w.w + dx).coerceIn(lowW, maxW),
                h = (w.h + dy).coerceIn(lowH, maxH),
            )
        }
    }

    fun removeWidget(uid: String) {
        persistLayout(widgets.filter { it.uid != uid })
    }

    fun resetLayout() {
        val fresh = DESKTOP_DEFAULT_LAYOUT.mapIndexed { i, w ->
            w.copy(uid = "${w.id}_reset_${System.currentTimeMillis()}_$i", z = 0)
        }
        persistLayout(fresh)
        toast("布局已重置")
    }

    fun addWidget(id: String) {
        if (widgets.any { it.id == id }) {
            toast("该组件已在首页")
            return
        }
        val size = DESKTOP_DEFAULT_SIZE[id] ?: (3 to 3)
        val wf = size.first / 12.0
        val hf = size.second / 9.0
        val widget = DesktopWidget(
            id = id,
            x = (1.0 - wf).coerceAtLeast(0.0),
            y = (1.0 - hf).coerceAtLeast(0.0),
            w = wf,
            h = hf,
            uid = "${id}_${System.currentTimeMillis()}",
        )
        persistLayout(widgets + widget)
        val label = desktopWidgetLabel(id)
        toast("已添加 $label 组件")
    }

    fun addDaily() {
        if (hasDaily) return
        val size = DESKTOP_DEFAULT_SIZE["daily"] ?: (2 to 3)
        val wf = size.first / 12.0
        val hf = size.second / 9.0
        val widget = DesktopWidget(
            id = "daily",
            x = (1.0 - wf).coerceAtLeast(0.0),
            y = (1.0 - hf).coerceAtLeast(0.0),
            w = wf,
            h = hf,
            uid = "daily_${System.currentTimeMillis()}",
        )
        persistLayout(widgets + widget)
        toast("已添加 每日一图 组件")
    }

    // ---------- 相册数据 ----------
    val allPhotos = home?.photos.orEmpty()
    val sevenDayPhotos = remember(allPhotos) {
        val now = System.currentTimeMillis()
        allPhotos.filter { p ->
            val t = parseDateTime(p.createdAt)
            t != null && now - t < 7L * 86400000L
        }
    }
    val recentPhotos = remember(sevenDayPhotos) {
        val shuffled = sevenDayPhotos.toMutableList()
        for (i in shuffled.lastIndex downTo 1) {
            val j = Random.nextInt(i + 1)
            val tmp = shuffled[i]
            shuffled[i] = shuffled[j]
            shuffled[j] = tmp
        }
        shuffled.take(7)
    }
    val historyPhotos = remember(allPhotos) {
        val shuffled = allPhotos.toMutableList()
        for (i in shuffled.lastIndex downTo 1) {
            val j = Random.nextInt(i + 1)
            val tmp = shuffled[i]
            shuffled[i] = shuffled[j]
            shuffled[j] = tmp
        }
        shuffled
    }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    // ---------- 资产 / 健康派生 ----------
    val financeHolding = remember(financeList) {
        homeSummarizeHoldings(financeList.map { FinanceHolding(it.id, it.principal, it.status) })
    }
    val assetCard = remember(assetAccounts, financeList, assetLoans, canViewLoan) {
        homeResolveAssetCard(
            accounts = assetAccounts.map { HomeAccount(it.id, it.name, it.balance) },
            products = financeList.map { FinanceHolding(it.id, it.principal, it.status) },
            loans = assetLoans,
            canViewLoan = canViewLoan,
        )
    }
    val healthSleepRow = remember(healthSummary) {
        healthSummary?.items?.lastOrNull { homeJsonInt(it.sleepMin) != null }
    }
    val healthToday = remember(healthSummary) { healthSummary?.items?.lastOrNull() }

    val minWpx = with(density) { 150.dp.toPx() }
    val minHpx = with(density) { 110.dp.toPx() }

    val viewerIdx = viewerIndex
    if (viewerIdx != null && sevenDayPhotos.isNotEmpty()) {
        HomePhotoViewer(
            photos = sevenDayPhotos,
            startIndex = viewerIdx,
            onDismiss = { viewerIndex = null },
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        // 顶部条:Web 的编辑开关在侧栏,原生用页内按钮 + 编辑工具栏;进入编辑态显示提示/恢复默认/完成
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (editMode) {
                Text(
                    text = "编辑模式 · 拖动小条或长按卡片移动 · 右下角调整大小",
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GcButton(text = "恢复默认", onClick = { resetLayout() }, small = true)
                GcButton(text = "完成", onClick = { persistLayout(widgets); editMode = false }, primary = true, small = true)
            } else {
                Spacer(Modifier.weight(1f))
                if (loggedIn) {
                    GcButton(text = "编辑首页", onClick = { editMode = true }, ghost = true, small = true)
                }
            }
        }

        if (editMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("添加组件", color = palette.text3, fontSize = 11.5.sp)
                val tray = DESKTOP_WIDGET_LABELS.keys.filter { id ->
                    id != "daily" && widgets.none { it.id == id } &&
                        !gateOff(id) &&
                        when (id) {
                            "today", "task", "search", "health" -> loggedIn
                            "finance", "asset" -> loggedIn && canReadBook
                            else -> true
                        }
                }
                tray.forEach { id ->
                    val meta = DESKTOP_WIDGET_LABELS[id] ?: return@forEach
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.card2)
                            .border(1.dp, palette.border, RoundedCornerShape(9.dp))
                            .clickable { addWidget(id) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text("${meta.second} ${meta.first}", color = palette.text2, fontSize = 11.5.sp)
                    }
                }
            }
        }

        // web views/Home.vue:分享落地的家庭封面门脸(自己家不挂),低矮横条占位并把画布整体下移
        val doorFamily = home?.family
        val showDoorSign = doorFamily != null && !doorFamily.coverImage.isNullOrBlank() &&
            (user == null || doorFamily.id == null || doorFamily.id != user.familyId)
        if (showDoorSign && doorFamily != null) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                val bannerH = (maxWidth * 0.11f).coerceIn(96.dp, 150.dp)
                HomeCoverBanner(family = doorFamily, height = bannerH)
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            val maxW = constraints.maxWidth
            val maxH = constraints.maxHeight
            val canvasWPx = if (maxW in 1 until 100000) maxW.toFloat() else with(density) { 900.dp.toPx() }
            val canvasHPx = if (maxH in 1 until 100000) maxH.toFloat() else with(density) { 600.dp.toPx() }
            val canvasW = with(density) { canvasWPx.toDp() }
            val canvasH = with(density) { canvasHPx.toDp() }

            Box(modifier = Modifier.fillMaxSize()) {
                visibleWidgets.forEach { w ->
                    val widthDp = canvasW * w.w.toFloat()
                    val heightDp = canvasH * w.h.toFloat()
                    val tiny = heightDp < 120.dp
                    val tier = desktopTier(w)

                    DesktopCard(
                        w = w,
                        widthDp = widthDp,
                        heightDp = heightDp,
                        canvasWPx = canvasWPx,
                        canvasHPx = canvasHPx,
                        editMode = editMode,
                        tiny = tiny,
                        minWpx = minWpx,
                        minHpx = minHpx,
                        onBringFront = { bringToFront(w.uid) },
                        onMoveBy = { dx, dy -> moveBy(w.uid, dx.toDouble(), dy.toDouble()) },
                        onMoveEnd = { persistLayout(widgets) },
                        onResizeBy = { dx, dy ->
                            resizeBy(w.uid, dx.toDouble(), dy.toDouble(), canvasWPx, canvasHPx, minWpx, minHpx)
                        },
                        onResizeEnd = { persistLayout(widgets) },
                        onRemove = { removeWidget(w.uid) },
                    ) {
                        when (w.id) {
                            "feed" -> DesktopFeedContent(
                                feeds = feeds,
                                limit = desktopNFeed(w),
                                tiny = tiny,
                                editMode = editMode,
                                onOpenFeed = { f -> feedPath(f)?.let(open) },
                            )
                            "task" -> DesktopTaskContent(
                                tasks = tasks,
                                limit = desktopNTask(w),
                                tiny = tiny,
                                editMode = editMode,
                                onOpenTask = { open("/task") },
                            )
                            "today" -> DesktopTodayContent(
                                w = w,
                                stats = pointsStats,
                                reminders = reminders,
                                checkingIn = checkingIn,
                                tiny = tiny,
                                editMode = editMode,
                                onOpenPoints = { open("/points") },
                                onOpenToday = { open("/plan?tab=today") },
                                onCheckin = {
                                    if (!checkingIn && !pointsStats.checkedToday) {
                                        scope.launch {
                                            checkingIn = true
                                            try {
                                                val r = runCatching { env.api.post<CheckinResult>("/points/checkin") }.getOrNull()
                                                if (r != null) {
                                                    toast("签到成功 +${r.points} 积分，连续 ${r.streak} 天")
                                                    runCatching { env.api.get<PointsStats>("/points/stats") }
                                                        .onSuccess { pointsStats = it }
                                                }
                                            } finally {
                                                checkingIn = false
                                            }
                                        }
                                    }
                                },
                            )
                            "weather" -> DesktopWeatherCard(
                                now = weatherNow,
                                detail = weatherDetail,
                                tier = tier,
                                tiny = tiny,
                                editMode = editMode,
                                onOpenWeather = { open("/weather") },
                            )
                            "anni" -> DesktopAnniContent(
                                events = anniversaries,
                                limit = desktopNAnni(w),
                                tiny = tiny,
                                editMode = editMode,
                                onOpenAnni = { open("/plan?tab=anniversary") },
                            )
                            "recipe" -> DesktopRecipeContent(
                                recipes = recipes,
                                limit = desktopNRecipe(w),
                                tiny = tiny,
                                editMode = editMode,
                                onOpenRecipe = { r -> open("/kitchen/recipe/${r.id}") },
                                onOpenKitchen = { open("/kitchen") },
                            )
                            "search" -> DesktopSearchContent(
                                w = w,
                                tier = tier,
                                tiny = tiny,
                                editMode = editMode,
                                keyword = itemKeyword,
                                onKeyword = { itemKeyword = it },
                                onSearch = { searchItems() },
                                onClear = { clearItemSearch() },
                                onVoice = { toast("麦克风不可用") },
                                preview = buildFloorPlanPreview(
                                    itemFloorPlan,
                                    runCatching {
                                        val house = itemHouses.firstOrNull { it.id == itemHouseId }
                                        val obj = HomeJson.parseToJsonElement(house?.floorPlans.orEmpty()) as JsonObject
                                        obj[itemFloor.toString()] as? JsonObject
                                    }.getOrNull(),
                                ),
                                hasFloorPlan = itemFloorPlan?.let {
                                    it.rooms.isNotEmpty() || !it.imageUrl.isNullOrBlank() || it.items.isNotEmpty()
                                } == true,
                                hitIds = searchResults.map { it.id }.toSet(),
                                hitRoomIds = searchResults.mapNotNull { it.roomId }.toSet(),
                                searching = aiSearching,
                                searched = searched,
                                results = searchResults,
                                matchIdx = matchIdx,
                                currentMatch = currentMatch,
                                searchSource = searchSource,
                                onPrev = { prevMatch() },
                                onNext = { nextMatch() },
                                onOpenItem = { open("/item") },
                            )
                            "wish" -> DesktopWishContent(
                                wishes = wishes,
                                limit = desktopNWish(w),
                                tiny = tiny,
                                editMode = editMode,
                                onOpenWish = { open("/wish") },
                            )
                            "asset" -> DesktopAssetContent(
                                tier = tier,
                                asset = assetCard,
                                tiny = tiny,
                                editMode = editMode,
                                onOpenBook = { open("/book?tab=ledger") },
                            )
                            "health" -> DesktopHealthContent(
                                summary = healthSummary,
                                sleepRow = healthSleepRow,
                                today = healthToday,
                                tiny = tiny,
                                editMode = editMode,
                                onOpenHealth = { open("/health") },
                            )
                            "finance" -> DesktopFinanceContent(
                                summary = bookSummary,
                                holdingCount = financeHolding.first,
                                holdingPrincipal = financeHolding.second,
                                tiny = tiny,
                                editMode = editMode,
                                onOpenFinance = { open("/book?tab=finance") },
                                onOpenBook = { open("/book") },
                            )
                            "daily" -> DesktopDailyContent(
                                image = dailyImage,
                                knowledge = dailyKnowledge,
                                prefs = dailyPrefs,
                                tiny = tiny,
                                editMode = editMode,
                                onRefresh = { dailyKey++ },
                            )
                            "album" -> DesktopAlbumContent(
                                w = w,
                                recentPhotos = recentPhotos,
                                historyPhotos = historyPhotos,
                                tiny = tiny,
                                editMode = editMode,
                                onOpenAlbum = { open("/album") },
                                onOpenViewer = { photo ->
                                    val idx = sevenDayPhotos.indexOfFirst { it.id == photo.id }
                                    viewerIndex = if (idx < 0) 0 else idx
                                },
                            )
                        }
                    }
                }

                if (!hasDaily && !editMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .size(44.dp)
                            .zIndex(70f)
                            .shadow(8.dp, CircleShape, clip = false)
                            .clip(CircleShape)
                            .background(palette.brand)
                            .clickable { addDaily() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", color = palette.brandText, fontSize = 24.sp, fontWeight = FontWeight(600))
                    }
                }
            }
        }
    }
}

private fun desktopWidgetLabel(id: String): String =
    if (id == "daily") "每日一图" else DESKTOP_WIDGET_LABELS[id]?.first ?: id

/** 自由布局卡片外壳:drag-bar 拖动、右下角缩放、编辑态 ✕ 删除。 */
@Composable
private fun DesktopCard(
    w: DesktopWidget,
    widthDp: Dp,
    heightDp: Dp,
    canvasWPx: Float,
    canvasHPx: Float,
    editMode: Boolean,
    tiny: Boolean,
    minWpx: Float,
    minHpx: Float,
    onBringFront: () -> Unit,
    onMoveBy: (Float, Float) -> Unit,
    onMoveEnd: () -> Unit,
    onResizeBy: (Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
    onRemove: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bringState = rememberUpdatedState(onBringFront)
    val moveState = rememberUpdatedState(onMoveBy)
    val moveEndState = rememberUpdatedState(onMoveEnd)
    val resizeState = rememberUpdatedState(onResizeBy)
    val resizeEndState = rememberUpdatedState(onResizeEnd)
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .offset { IntOffset((w.x * canvasWPx).roundToInt(), (w.y * canvasHPx).roundToInt()) }
            .size(widthDp, heightDp)
            .zIndex(w.z.toFloat())
            .shadow(4.dp, shape, clip = false)
            .clip(shape)
            .background(palette.card)
            .border(
                width = if (editMode) 1.5.dp else 1.dp,
                color = if (editMode) palette.primary else palette.border,
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null) { bringState.value() },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .pointerInput(w.uid, canvasWPx, canvasHPx) {
                        if (canvasWPx <= 0f || canvasHPx <= 0f) return@pointerInput
                        detectDragGestures(
                            onDragStart = { bringState.value() },
                            onDragEnd = { moveEndState.value() },
                            onDragCancel = { moveEndState.value() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                moveState.value.invoke(dragAmount.x / canvasWPx, dragAmount.y / canvasHPx)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.text3.copy(alpha = 0.45f)),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp)
                    .padding(bottom = 6.dp),
            ) {
                content()
            }
        }

        if (editMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = 7.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(palette.danger)
                    .clickable { onRemove() },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight(700))
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(22.dp)
                .pointerInput(w.uid, canvasWPx, canvasHPx, minWpx, minHpx) {
                    if (canvasWPx <= 0f || canvasHPx <= 0f) return@pointerInput
                    detectDragGestures(
                        onDragStart = { bringState.value() },
                        onDragEnd = { resizeEndState.value() },
                        onDragCancel = { resizeEndState.value() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            resizeState.value.invoke(dragAmount.x / canvasWPx, dragAmount.y / canvasHPx)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("◢", color = palette.text3.copy(alpha = 0.65f), fontSize = 10.sp)
        }
    }
}

@Composable
private fun DesktopTextHead(title: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = title,
        color = palette.text,
        fontSize = 13.sp,
        fontWeight = FontWeight(650),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun DesktopMoreLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.primary,
        fontSize = 11.5.sp,
        maxLines = 1,
        modifier = modifier.padding(top = 4.dp).clickable(onClick = onClick),
    )
}

@Composable
private fun DesktopFeedContent(
    feeds: List<FeedItem>,
    limit: Int,
    tiny: Boolean,
    editMode: Boolean,
    onOpenFeed: (FeedItem) -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("家人动态")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (feeds.isEmpty()) {
                HomeEmpty("暂无动态")
            } else {
                feeds.take(limit).forEach { f ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !editMode) { onOpenFeed(f) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).clip(CircleShape).background(palette.card2),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!f.authorAvatar.isNullOrBlank()) {
                                AsyncImage(
                                    model = AppConfig.fileUrl(f.authorAvatar),
                                    contentDescription = f.authorName.orEmpty(),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    text = (f.authorName ?: "U").take(1),
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight(650),
                                )
                            }
                        }
                        Column(modifier = Modifier.padding(start = 8.dp).weight(1f)) {
                            Text(
                                text = f.authorName ?: "家人",
                                color = palette.text,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight(600),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.card2.copy(alpha = 0.65f))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Column {
                                    Text(
                                        text = feedTypeLabel(f.type),
                                        color = palette.text3,
                                        fontSize = 10.5.sp,
                                    )
                                    Text(
                                        text = feedSummary(f),
                                        color = palette.text,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = formatRelativeTime(f.createdAt),
                                        color = palette.text3,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopTaskContent(
    tasks: List<TaskItem>,
    limit: Int,
    tiny: Boolean,
    editMode: Boolean,
    onOpenTask: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("悬赏任务")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (tasks.isEmpty()) {
                HomeEmpty("暂无任务")
            } else {
                tasks.take(limit).forEach { t ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !editMode) { onOpenTask() }
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = homeTaskRewardIcon(t.rewardType),
                            fontSize = 15.sp,
                            modifier = Modifier.width(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = t.title,
                                color = palette.text,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight(550),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(top = 2.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(taskStatusColor(t.status, palette)),
                                )
                                Text(
                                    text = homeTaskStatusLabel(t.status),
                                    color = palette.text3,
                                    fontSize = 10.5.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun taskStatusColor(status: String?, palette: Palette): Color = when (status?.uppercase()) {
    "DONE" -> palette.green
    "REVIEW" -> palette.warning
    "IN_PROGRESS" -> palette.primary
    "OPEN" -> palette.text3
    else -> palette.text3
}

@Composable
private fun DesktopTodayContent(
    w: DesktopWidget,
    stats: PointsStats,
    reminders: List<AgendaRow>,
    checkingIn: Boolean,
    tiny: Boolean,
    editMode: Boolean,
    onOpenPoints: () -> Unit,
    onOpenToday: () -> Unit,
    onCheckin: () -> Unit,
) {
    val palette = LocalPalette.current
    val nReminder = desktopNReminder(w)
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("今日")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.clickable(enabled = !editMode) { onOpenPoints() },
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stats.balance.toString(),
                            color = palette.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight(700),
                        )
                        Text("积分", color = palette.text3, fontSize = 10.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stats.streak.toString(),
                            color = palette.text,
                            fontSize = 17.sp,
                            fontWeight = FontWeight(700),
                        )
                        Text("连续天数", color = palette.text3, fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                GcButton(
                    text = if (stats.checkedToday) "已签到" else "签到 +${if (stats.todayPoints > 0) stats.todayPoints else 5}",
                    onClick = onCheckin,
                    primary = true,
                    small = true,
                    enabled = !stats.checkedToday && !checkingIn,
                )
            }
            if (nReminder > 0) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    if (reminders.isEmpty()) {
                        HomeEmpty("今日没有安排")
                    } else {
                        reminders.take(nReminder).forEach { r ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !editMode) { onOpenToday() }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(agendaKindColor(r.kind, palette)),
                                )
                                Text(
                                    text = r.title,
                                    color = palette.text,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (r.overdueDays > 0) {
                                    Text(
                                        text = "已逾期 ${r.overdueDays} 天",
                                        color = palette.danger,
                                        fontSize = 10.sp,
                                    )
                                }
                                Text(
                                    text = when (r.kind) {
                                        "plan" -> "计划"
                                        "task" -> "待办"
                                        else -> "提醒"
                                    },
                                    color = agendaKindColor(r.kind, palette),
                                    fontSize = 10.sp,
                                )
                                Spacer(Modifier.weight(1f))
                                if (r.time.isNotBlank()) {
                                    Text(r.time, color = palette.text3, fontSize = 10.5.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun agendaKindColor(kind: String, palette: Palette): Color = when (kind) {
    "plan" -> palette.primary
    "task" -> palette.accent
    else -> palette.leaf
}

@Composable
private fun DesktopWeatherCard(
    now: WeatherNow?,
    detail: WeatherDetail?,
    tier: String,
    tiny: Boolean,
    editMode: Boolean,
    onOpenWeather: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("天气")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(shape)
                .then(
                    if (tier == "XL") {
                        Modifier.background(
                            Brush.linearGradient(
                                listOf(
                                    palette.primary.copy(alpha = 0.22f),
                                    palette.accent.copy(alpha = 0.16f),
                                    palette.card2,
                                ),
                            ),
                        )
                    } else Modifier,
                )
                .clickable(enabled = !editMode) { onOpenWeather() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(2.dp),
            ) {
                DesktopWeatherContent(now = now, detail = detail, tier = tier)
            }
        }
    }
}

@Composable
private fun DesktopAnniContent(
    events: List<UpcomingEvent>,
    limit: Int,
    tiny: Boolean,
    editMode: Boolean,
    onOpenAnni: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("近期纪念日")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            events.take(limit).forEach { a ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !editMode) { onOpenAnni() }
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = a.label,
                                color = palette.text,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight(600),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            homeSharedFromText(a.sharedFrom)?.let { badge ->
                                Text(
                                    text = badge,
                                    color = palette.text3,
                                    fontSize = 9.5.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.card2)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            text = a.date.orEmpty(),
                            color = palette.text3,
                            fontSize = 10.5.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = a.days.toString(),
                            color = palette.primary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight(700),
                        )
                        Text(
                            text = "天",
                            color = palette.text3,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(start = 1.dp, bottom = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopRecipeContent(
    recipes: List<RecipeRecommend>,
    limit: Int,
    tiny: Boolean,
    editMode: Boolean,
    onOpenRecipe: (RecipeRecommend) -> Unit,
    onOpenKitchen: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("今日推荐")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (recipes.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("暂无推荐", color = palette.text3, fontSize = 12.sp)
                    Text("去厨房添加菜谱", color = palette.text3, fontSize = 10.5.sp, modifier = Modifier.padding(top = 3.dp))
                }
            } else {
                recipes.take(limit).forEach { r ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !editMode) { onOpenRecipe(r) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(palette.card2),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!r.coverImage.isNullOrBlank()) {
                                AsyncImage(
                                    model = AppConfig.fileUrl(r.coverImage),
                                    contentDescription = r.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text("🍳", fontSize = 17.sp)
                            }
                        }
                        Text(
                            text = r.name,
                            color = palette.text,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight(550),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        DesktopMoreLink("查看菜谱 →", onClick = onOpenKitchen)
    }
}

@Composable
private fun DesktopSearchContent(
    w: DesktopWidget,
    tier: String,
    tiny: Boolean,
    editMode: Boolean,
    keyword: String,
    onKeyword: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onVoice: () -> Unit,
    preview: FloorPlanPreview?,
    hasFloorPlan: Boolean,
    hitIds: Set<Long>,
    hitRoomIds: Set<Long>,
    searching: Boolean,
    searched: Boolean,
    results: List<ItemRow>,
    matchIdx: Int,
    currentMatch: ItemRow?,
    searchSource: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpenItem: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("寻物")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.card2.copy(alpha = 0.75f))
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("🔍", fontSize = 12.sp)
                    Box(modifier = Modifier.weight(1f)) {
                        if (keyword.isEmpty()) {
                            Text(
                                text = "搜物品名/别名/位置/家具/房间",
                                color = palette.text3,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = keyword,
                            onValueChange = onKeyword,
                            singleLine = true,
                            enabled = !editMode,
                            textStyle = TextStyle(color = palette.text, fontSize = 12.sp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (keyword.isNotEmpty()) {
                        Text(
                            text = "✕",
                            color = palette.text3,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { onClear() },
                        )
                    }
                }
                if (tier == "L" || tier == "XL") {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.card2.copy(alpha = 0.75f))
                            .clickable { onVoice() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("🎤", fontSize = 14.sp)
                    }
                }
            }
            Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                if (hasFloorPlan) {
                    HomeFloorPlanCanvas(
                        preview = preview,
                        hitIds = hitIds,
                        hitRoomIds = hitRoomIds,
                        height = if (tier == "S") 110.dp else 150.dp,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (tier == "S") 110.dp else 150.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.card2.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "暂无户型图 · 到「寻物」管理页绘制",
                            color = palette.text3,
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            }
            if (currentMatch != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.card2.copy(alpha = 0.8f))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = currentMatch.name,
                                color = palette.text,
                                fontSize = 12.sp,
                                fontWeight = FontWeight(650),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (searchSource == "ai") {
                                Text("✨ AI", color = palette.primary, fontSize = 10.sp)
                            }
                        }
                        val loc = listOfNotNull(
                            currentMatch.houseName,
                            currentMatch.roomName,
                            currentMatch.furnitureName,
                        ).filter { it.isNotBlank() }.joinToString(" · ")
                        if (loc.isNotBlank()) {
                            Text(
                                text = loc,
                                color = palette.text3,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (searching && hasFloorPlan) {
                Text(
                    text = "✨ AI 找物中…",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else if (searched && results.isEmpty() && hasFloorPlan) {
                Text(
                    text = "未找到相关物品，换个说法试试",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (results.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.card2)
                            .clickable(enabled = matchIdx > 0) { onPrev() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("‹", color = if (matchIdx > 0) palette.text else palette.text3, fontSize = 16.sp)
                    }
                    Text(
                        text = "${matchIdx + 1} / ${results.size}",
                        color = palette.text2,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.card2)
                            .clickable(enabled = matchIdx < results.lastIndex) { onNext() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("›", color = if (matchIdx < results.lastIndex) palette.text else palette.text3, fontSize = 16.sp)
                    }
                }
            }
        }
        DesktopMoreLink("物品管理 →", onClick = onOpenItem)
    }
}

@Composable
private fun DesktopWishContent(
    wishes: List<WishItem>,
    limit: Int,
    tiny: Boolean,
    editMode: Boolean,
    onOpenWish: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("愿望单")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (wishes.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("暂无愿望", color = palette.text3, fontSize = 12.sp)
                    Text("去愿望单记录家庭心愿", color = palette.text3, fontSize = 10.5.sp, modifier = Modifier.padding(top = 3.dp))
                }
            } else {
                wishes.take(limit).forEach { w ->
                    val done = w.status == "ACHIEVED"
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (done) palette.green else palette.text3),
                        )
                        Text(
                            text = w.title,
                            color = if (done) palette.text3 else palette.text,
                            fontSize = 12.5.sp,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        DesktopMoreLink("查看全部 →", onClick = onOpenWish)
    }
}

@Composable
private fun DesktopAssetContent(
    tier: String,
    asset: HomeAssetCard,
    tiny: Boolean,
    editMode: Boolean,
    onOpenBook: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("资产")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                Text("净资产", color = palette.text3, fontSize = 11.sp)
                Text(
                    text = "¥${homeFormatYuan(asset.net)}",
                    color = palette.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight(700),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tier != "S") {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    DesktopAssetRow("账户资金", "¥${homeFormatYuan(asset.fund)}")
                    DesktopAssetRow("理财持仓", "¥${homeFormatYuan(asset.invest)}")
                    DesktopAssetRow(
                        "贷款剩余",
                        if (asset.debtMissing) "—" else "−¥${homeFormatYuan(asset.debt)}",
                        muted = asset.debtMissing,
                    )
                }
            }
            if (asset.debtMissing) {
                Text(
                    text = "未含贷款剩余（无查看权限或取数失败）",
                    color = palette.text3,
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        DesktopMoreLink("查看总账 →", onClick = onOpenBook)
    }
}

@Composable
private fun DesktopAssetRow(label: String, value: String, muted: Boolean = false) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = if (muted) palette.text3 else palette.text2, fontSize = 11.sp)
        Text(
            text = value,
            color = if (muted) palette.text3 else palette.text,
            fontSize = 11.sp,
            fontWeight = FontWeight(600),
            maxLines = 1,
        )
    }
}

@Composable
private fun DesktopHealthContent(
    summary: DesktopHealthResp?,
    sleepRow: HomeHealthItem?,
    today: HomeHealthItem?,
    tiny: Boolean,
    editMode: Boolean,
    onOpenHealth: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("健康")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (summary?.hasData == true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = homeSleepText(homeJsonInt(sleepRow?.sleepMin)),
                            color = palette.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight(700),
                        )
                        Text("睡眠", color = palette.text3, fontSize = 10.5.sp)
                    }
                    val items = summary.items
                    val maxVal = items.maxOfOrNull { homeJsonInt(it.sleepMin) ?: 0 }?.coerceAtLeast(1) ?: 1
                    Row(
                        modifier = Modifier.height(28.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items.takeLast(7).forEach { d ->
                            val h = homeSleepBarHeight(homeJsonInt(d.sleepMin), maxVal)
                            Box(
                                modifier = Modifier
                                    .width(8.dp)
                                    .height((26.dp * (h / 28f)).coerceAtLeast(2.dp))
                                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                                    .background(palette.primary.copy(alpha = 0.75f)),
                            )
                        }
                    }
                }
                DesktopAssetRow("步数", homeFormatMetric("STEPS", homeJsonInt(today?.steps)))
                DesktopAssetRow("静息心率", homeFormatMetric("RESTING_HR", homeJsonInt(today?.restingHr)))
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("还没有同步过健康数据", color = palette.text3, fontSize = 12.sp)
                    Text(
                        text = "在手机上配置同步后,这里会显示睡眠与活动",
                        color = palette.text3,
                        fontSize = 10.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
        DesktopMoreLink("查看健康 →", onClick = onOpenHealth)
    }
}

@Composable
private fun DesktopFinanceContent(
    summary: BookSummary?,
    holdingCount: Int,
    holdingPrincipal: Double,
    tiny: Boolean,
    editMode: Boolean,
    onOpenFinance: () -> Unit,
    onOpenBook: () -> Unit,
) {
    val palette = LocalPalette.current
    val income = summary?.income ?: 0.0
    val expense = summary?.expense ?: 0.0
    val balance = summary?.balance ?: 0.0
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) DesktopTextHead("本月收支")
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            DesktopFinRow("收入", "+${desktopNum(income)}", palette.green)
            DesktopFinRow("支出", "-${desktopNum(expense)}", palette.danger)
            DesktopFinRow("结余", desktopNum(balance), if (balance >= 0) palette.green else palette.danger)
            if (holdingCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.card2.copy(alpha = 0.7f))
                        .clickable(enabled = !editMode) { onOpenFinance() }
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("理财持仓", color = palette.text2, fontSize = 10.5.sp)
                    Text(
                        text = "¥${homeFormatYuan(holdingPrincipal, 0)}",
                        color = palette.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight(650),
                        modifier = Modifier.weight(1f),
                    )
                    Text("${holdingCount} 笔持有中", color = palette.text3, fontSize = 9.5.sp)
                }
            }
        }
        DesktopMoreLink("查看明细 →", onClick = onOpenBook)
    }
}

@Composable
private fun DesktopFinRow(label: String, value: String, color: Color) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = palette.text2, fontSize = 11.5.sp)
        Text(value, color = color, fontSize = 12.5.sp, fontWeight = FontWeight(650), maxLines = 1)
    }
}

@Composable
private fun DesktopDailyContent(
    image: HomeDailyImage?,
    knowledge: String?,
    prefs: DailyPrefs,
    tiny: Boolean,
    editMode: Boolean,
    onRefresh: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (!tiny) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (prefs.imageOn) "每日一图" else "每日知识",
                    color = palette.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight(650),
                    modifier = Modifier.weight(1f),
                )
                if (prefs.knowledgeOn) {
                    Text(
                        text = "↻",
                        color = palette.text2,
                        fontSize = 15.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = !editMode) { onRefresh() }
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (image != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (tiny) 70.dp else 120.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card2),
                ) {
                    AsyncImage(
                        model = AppConfig.fileUrl(image.url),
                        contentDescription = image.copyright.orEmpty(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!image.copyright.isNullOrBlank()) {
                        Text(
                            text = image.copyright,
                            color = Color.White,
                            fontSize = 9.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            if (!knowledge.isNullOrBlank()) {
                Text(
                    text = knowledge,
                    color = palette.text,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = if (image != null) 6.dp else 0.dp),
                )
            }
            if (image == null && knowledge.isNullOrBlank()) {
                HomeEmpty(if (!prefs.imageOn && !prefs.knowledgeOn) "去设置开启每日内容" else "加载中…")
            }
        }
    }
}

@Composable
private fun DesktopAlbumContent(
    w: DesktopWidget,
    recentPhotos: List<PublicHomePhoto>,
    historyPhotos: List<PublicHomePhoto>,
    tiny: Boolean,
    editMode: Boolean,
    onOpenAlbum: () -> Unit,
    onOpenViewer: (PublicHomePhoto) -> Unit,
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val polaroidLayout = remember(recentPhotos) {
        recentPhotos.map {
            Triple(
                (Random.nextDouble() - 0.5).toFloat() * 50f,
                (Random.nextDouble() - 0.5).toFloat() * 0.7f,
                (Random.nextDouble() - 0.5).toFloat() * 0.45f,
            )
        }
    }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(top = if (tiny) 0.dp else 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        val deskBoxW = maxWidth
        val deskBoxH = maxHeight
        if (recentPhotos.isNotEmpty()) {
            val polaroidW = maxOf(64.dp, minOf(deskBoxW * 0.42f, (deskBoxH * 0.55f - 22.dp) * (1f / 0.75f), 170.dp))
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                recentPhotos.forEachIndexed { i, photo ->
                    val layout = polaroidLayout.getOrNull(i)
                    val rotate = layout?.first ?: 0f
                    val dx = with(density) { (deskBoxW * (layout?.second ?: 0f)).toPx() }
                    val dy = with(density) { (deskBoxH * (layout?.third ?: 0f)).toPx() }
                    Column(
                        modifier = Modifier
                            .width(polaroidW)
                            .zIndex((i + 1).toFloat())
                            .graphicsLayer {
                                rotationZ = rotate
                                translationX = dx
                                translationY = dy
                            }
                            .shadow(3.dp, RoundedCornerShape(4.dp), clip = false)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFFDFBF7))
                            .clickable(enabled = !editMode) { onOpenViewer(photo) }
                            .padding(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                    ) {
                        AsyncImage(
                            model = AppConfig.fileUrl(photo.url),
                            contentDescription = photo.description.orEmpty(),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(2.dp)),
                        )
                        if (!photo.description.isNullOrBlank()) {
                            Text(
                                text = photo.description,
                                color = Color(0xFF5C5147),
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        } else {
            val coverW = maxOf(70.dp, minOf(maxWidth * 0.7f, maxHeight * 0.95f, 220.dp))
            Box(
                modifier = Modifier
                    .width(coverW)
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card2)
                    .clickable(enabled = !editMode) { onOpenAlbum() },
                contentAlignment = Alignment.Center,
            ) {
                val coverPhoto = historyPhotos.firstOrNull()
                if (coverPhoto != null) {
                    AsyncImage(
                        model = AppConfig.fileUrl(coverPhoto.url),
                        contentDescription = coverPhoto.description.orEmpty(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Text(
                        text = "家庭相册",
                        color = Color.White,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("📷", fontSize = 26.sp)
                        Text("去添加家庭照片", color = palette.text3, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
