package top.ihomy.app.nativeclient.features.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.GcButton
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PaintedPaper
import top.ihomy.app.nativeclient.core.design.WarmBlobColor
import top.ihomy.app.nativeclient.core.design.paintedPaper
import top.ihomy.app.nativeclient.core.models.FeedItem
import top.ihomy.app.nativeclient.core.models.TaskItem
import top.ihomy.app.nativeclient.core.models.WishItem
import top.ihomy.app.nativeclient.features.book.BookAccount
import top.ihomy.app.nativeclient.features.book.BookLedgerData
import top.ihomy.app.nativeclient.features.book.FinanceProduct
import top.ihomy.app.nativeclient.features.item.FloorPlanData
import top.ihomy.app.nativeclient.features.item.House
import top.ihomy.app.nativeclient.features.item.ItemRow
import top.ihomy.app.nativeclient.features.settings.LocalWindowDesk
import top.ihomy.app.nativeclient.features.settings.readFeatureGates
import top.ihomy.app.nativeclient.features.weather.WeatherDetail
import top.ihomy.app.nativeclient.features.weather.WeatherNow
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private data class WarmResizeDrag(
    val id: String,
    val baseW: Float,
    val baseH: Float,
    val startSpan: Int,
    val startRow: Int,
    val accX: Float = 0f,
    val accY: Float = 0f,
)

internal data class WarmPlacement(val widget: WarmWidget, val col: Int, val row: Int)

/** CSS grid-auto-flow: row 按 DOM 顺序向后放置，不把后面的卡片塞回前面留下的空格。 */
internal fun packWarmPlacements(widgets: List<WarmWidget>): List<WarmPlacement> {
    val bottom = IntArray(12)
    var row = 0
    var col = 0
    return widgets.map { widget ->
        val span = widget.span.coerceIn(1, 12)
        while (true) {
            if (col + span > 12) {
                row++
                col = 0
            }
            if ((col until col + span).all { bottom[it] <= row }) break
            col++
        }
        val placed = WarmPlacement(widget, col, row)
        for (i in col until col + span) bottom[i] = row + widget.row.coerceIn(1, 6)
        col += span
        placed
    }
}

private fun warmStyleName(styleKey: String): String? = when (styleKey) {
    "warm.style.feedList" -> "列表"
    "warm.style.feedCards" -> "横向卡片"
    "warm.style.photoStack" -> "卡牌切换"
    "warm.style.photoCarousel" -> "横向轮播"
    "warm.style.anniCountdown" -> "倒计时"
    "warm.style.anniCards" -> "横滑卡片"
    "warm.style.finOverview" -> "收支概览"
    "warm.style.finTrend" -> "半年趋势"
    else -> null
}

private fun warmRouteTitle(path: String): String = when {
    path.startsWith("/blog") -> "博客"
    path.startsWith("/diary") -> "日记本"
    path.startsWith("/album") -> "相册"
    path.startsWith("/cinema") -> "放映厅"
    path.startsWith("/music") -> "音乐"
    path.startsWith("/library") -> "书架"
    path.startsWith("/item") -> "物品定位"
    path.startsWith("/kitchen") -> "厨房"
    path.startsWith("/plan") -> "家庭计划"
    path.startsWith("/points") -> "积分商城"
    path.startsWith("/achievements") -> "成就墙"
    path.startsWith("/task") -> "任务悬赏"
    path.startsWith("/wish") -> "愿望单"
    path.startsWith("/book") -> "记账本"
    path.startsWith("/tree") -> "家谱"
    path.startsWith("/tools") -> "工具箱"
    path.startsWith("/member") -> "家庭成员"
    path.startsWith("/storage") -> "文件浏览"
    path.startsWith("/chat") -> "聊天室"
    path.startsWith("/games") -> "小游戏"
    path.startsWith("/vault") -> "保险箱"
    path.startsWith("/iot") -> "智能家居"
    path.startsWith("/help") -> "帮助"
    path.startsWith("/announcement") -> "家庭公告"
    path.startsWith("/recycle") -> "回收站"
    path.startsWith("/weather") -> "天气"
    path.startsWith("/notification") -> "消息通知"
    else -> ""
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WarmHomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onOpenMembers: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val compactWidth = LocalConfiguration.current.screenWidthDp <= 880
    val userId = user?.id
    val canEdit = user?.role == "OWNER"

    val open: (String) -> Unit = { path -> onOpenWeb(path, warmRouteTitle(path)) }

    // ---------- 布局与编辑状态 ----------
    var layout by remember(userId) {
        mutableStateOf(
            parseWarmLayout(HomePrefs.read(context, HomePrefs.WARM_LOCAL, userId))
                ?: parseWarmLayout(HomePrefs.read(context, HomePrefs.WARM_LEGACY, userId))
                ?: WARM_DEFAULT_LAYOUT,
        )
    }
    var editMode by remember { mutableStateOf(false) }
    val desk = LocalWindowDesk.current
    DisposableEffect(desk, editMode) {
        desk?.editing = editMode
        onDispose { desk?.editing = false }
    }
    var touched by remember { mutableStateOf(false) }
    var styleMenuId by remember { mutableStateOf<String?>(null) }
    var resizeDrag by remember { mutableStateOf<WarmResizeDrag?>(null) }
    var gridWidthPx by remember { mutableIntStateOf(0) }
    val rowHeightPx = with(density) { 80.dp.toPx() }
    val gapPx = with(density) { 16.dp.toPx() }

    fun persistLayout(list: List<WarmLayoutEntry>) {
        layout = list
        touched = true
        HomePrefs.saveLocalAndRemote(
            context = context,
            scope = scope,
            env = env,
            localKey = HomePrefs.WARM_LOCAL,
            serverKey = HomePrefs.WARM_SERVER,
            value = HomeJson.encodeToString(list),
            userId = userId,
        )
    }

    LaunchedEffect(userId) {
        val remote = HomePrefs.syncRemote(context, env, HomePrefs.WARM_LOCAL, HomePrefs.WARM_SERVER, userId)
        if (remote != null && !touched && !editMode) parseWarmLayout(remote)?.let { layout = it }
    }

    val gateMap = remember(userId) { readFeatureGates(context, userId) }
    val displayMode = rememberHomeDisplayMode(userId)
    val canReadBook = homeCanReadBook(user, canEdit)
    val resolved = remember(layout) { layout.mapNotNull { resolveWarmWidget(it) } }
    val visibleWidgets = resolved.filter { w ->
        val code = w.module
        // web isFeatureVisibleNow:off 隐藏,adult 在未成年模式下隐藏
        val gatedOut = !code.isNullOrBlank() && !homeGateVisible(gateMap[code], displayMode)
        val guest = user == null
        (canReadBook || w.base != "finance") &&
            !(guest && w.base in WARM_GUEST_HIDDEN) &&
            !gatedOut
    }

    fun hasBase(base: String): Boolean = visibleWidgets.any { it.base == base }
    fun hasId(id: String): Boolean = visibleWidgets.any { it.id == id }

    // ---------- 头部 / 家庭 / 天气 / 通知 ----------
    var homeKey by remember { mutableIntStateOf(0) }
    var homeState by remember { mutableStateOf<HomeLoad<PublicHome>>(HomeLoad.Loading) }
    LaunchedEffect(homeKey, desk) {
        homeState = HomeLoad.Loading
        homeState = try {
            val home = env.homeGet<PublicHome>("/public/home")
            desk?.photos = home.photos.takeIf { home.family.id == user?.familyId }.orEmpty()
            HomeLoad.Ready(home)
        } catch (_: Exception) {
            HomeLoad.Error
        }
    }

    var unread by remember { mutableIntStateOf(0) }
    LaunchedEffect(userId) {
        if (user != null) {
            runCatching { env.api.get<Long>("/notification/unread-count") }.onSuccess {
                unread = it.toInt()
                desk?.notices = unread
            }
        }
    }

    var weatherKey by remember { mutableIntStateOf(0) }
    val weatherDetail = rememberHomeWeather(weatherKey, forecast = hasBase("weather"))
    val weatherNow = weatherDetail?.now

    var hour by remember { mutableIntStateOf(LocalTime.now().hour) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            hour = LocalTime.now().hour
        }
    }

    // ---------- 动态 / 今日 / 记账 / 任务 / 愿望 ----------
    var feedKey by remember { mutableIntStateOf(0) }
    var feedState by remember { mutableStateOf<HomeLoad<List<FeedItem>>>(HomeLoad.Loading) }
    LaunchedEffect(feedKey, userId, hasBase("feed")) {
        if (!hasBase("feed")) return@LaunchedEffect
        feedState = HomeLoad.Loading
        feedState = try {
            val path = if (user != null) "/home/feed" else "/public/feed"
            HomeLoad.Ready(env.homeGet<List<FeedItem>>(path, mapOf("limit" to "20")))
        } catch (_: Exception) {
            HomeLoad.Error
        }
    }

    var todayKey by remember { mutableIntStateOf(0) }
    var todayState by remember { mutableStateOf<HomeLoad<List<AgendaRow>>>(HomeLoad.Loading) }
    LaunchedEffect(todayKey, hasBase("reminder"), userId, morningAgendaRevision.intValue) {
        if (!hasBase("reminder")) return@LaunchedEffect
        todayState = HomeLoad.Loading
        todayState = try {
            val today = env.api.get<TodayResponse>("/plan/today")
            desk?.today = today
            HomeLoad.Ready(buildAgenda(today))
        } catch (_: Exception) {
            HomeLoad.Error
        }
    }

    var summaryKey by remember { mutableIntStateOf(0) }
    var summaryState by remember { mutableStateOf<HomeLoad<BookSummary>>(HomeLoad.Loading) }
    LaunchedEffect(summaryKey, hasId("finance")) {
        if (!hasId("finance")) return@LaunchedEffect
        summaryState = HomeLoad.Loading
        summaryState = try {
            HomeLoad.Ready(env.api.get<BookSummary>("/book/summary"))
        } catch (_: Exception) {
            HomeLoad.Error
        }
    }

    var holdingsKey by remember { mutableIntStateOf(0) }
    var holdings by remember { mutableStateOf<List<FinanceProduct>>(emptyList()) }
    LaunchedEffect(holdingsKey, hasId("finance")) {
        if (!hasId("finance")) return@LaunchedEffect
        holdings = runCatching { env.api.get<List<FinanceProduct>>("/finance/list") }.getOrDefault(emptyList())
    }

    var ledgerKey by remember { mutableIntStateOf(0) }
    var ledgerState by remember { mutableStateOf<HomeLoad<BookLedgerData>>(HomeLoad.Loading) }
    LaunchedEffect(ledgerKey, hasId("finance:trend")) {
        if (!hasId("finance:trend")) return@LaunchedEffect
        ledgerState = HomeLoad.Loading
        ledgerState = try {
            HomeLoad.Ready(env.api.get<BookLedgerData>("/book/ledger"))
        } catch (_: Exception) {
            HomeLoad.Error
        }
    }

    var taskKey by remember { mutableIntStateOf(0) }
    var taskState by remember { mutableStateOf<HomeLoad<List<TaskItem>>>(HomeLoad.Loading) }
    LaunchedEffect(taskKey, hasBase("task"), userId) {
        if (!hasBase("task")) return@LaunchedEffect
        taskState = HomeLoad.Loading
        taskState = try {
            val list = env.api.get<List<TaskItem>>("/task/list")
                .filter { (it.status ?: "").uppercase() != "CANCELLED" }
            HomeLoad.Ready(list)
        } catch (_: Exception) {
            HomeLoad.Error
        }
    }

    var wishKey by remember { mutableIntStateOf(0) }
    var wishState by remember { mutableStateOf<HomeLoad<List<WishItem>>>(HomeLoad.Loading) }
    LaunchedEffect(wishKey, hasBase("wish"), userId) {
        if (!hasBase("wish")) return@LaunchedEffect
        wishState = HomeLoad.Loading
        wishState = try {
            HomeLoad.Ready(env.homeGet<List<WishItem>>("/wish/list"))
        } catch (_: Exception) {
            HomeLoad.Error
        }
    }

    // ---------- 寻物 ----------
    val itemAccount = Triple(userId, user?.familyId, user?.role)
    var itemKey by remember(itemAccount) { mutableIntStateOf(0) }
    var itemState by remember(itemAccount) { mutableStateOf<HomeLoad<Unit>>(HomeLoad.Loading) }
    var itemHouse by remember(itemAccount) { mutableStateOf<House?>(null) }
    var itemFloorPlan by remember(itemAccount) { mutableStateOf<FloorPlanData?>(null) }
    var items by remember(itemAccount) { mutableStateOf<List<ItemRow>>(emptyList()) }
    var itemKeyword by remember(itemAccount) { mutableStateOf("") }
    var itemResults by remember(itemAccount) { mutableStateOf<List<ItemRow>>(emptyList()) }
    var itemSearched by remember(itemAccount) { mutableStateOf(false) }
    var itemSearching by remember(itemAccount) { mutableStateOf(false) }
    var searchAttempt by remember(itemAccount) { mutableIntStateOf(0) }

    fun clearItemSearch(next: String = "") {
        ++searchAttempt
        itemKeyword = next
        itemResults = emptyList()
        itemSearched = false
        itemSearching = false
    }

    LaunchedEffect(itemKey, hasBase("item"), itemAccount) {
        if (!hasBase("item") || userId == null) return@LaunchedEffect
        itemState = HomeLoad.Loading
        itemHouse = null
        itemFloorPlan = null
        items = emptyList()
        if (itemKey != 0) clearItemSearch()
        kotlinx.coroutines.coroutineScope {
            val recent = async { runCatching { env.api.get<List<ItemRow>>("/item/list", mapOf("limit" to "5")) } }
            val catalog = async { runCatching { env.api.get<List<House>>("/item/house/list") } }
            val list = recent.await()
            items = list.getOrDefault(emptyList())
            val houses = catalog.await()
            val house = houses.getOrNull()?.firstOrNull()
            itemHouse = house
            itemState = if (list.isSuccess || houses.isSuccess) HomeLoad.Ready(Unit) else HomeLoad.Error
            if (house != null) {
                val floor = pickDefaultFloor(house.floorPlans)
                itemFloorPlan = runCatching {
                    env.api.get<FloorPlanData>("/item/floor-plan", mapOf("houseId" to house.id.toString(), "floor" to floor.toString()))
                }.getOrNull()
            }
        }
    }

    fun runItemSearch() {
        val kw = itemKeyword.trim()
        if (kw.isEmpty()) return clearItemSearch()
        val attempt = ++searchAttempt
        itemResults = emptyList()
        itemSearched = false
        itemSearching = true
        scope.launch {
            try {
                val (hits, _) = env.homeItemSearch(kw)
                if (attempt != searchAttempt) return@launch
                itemResults = hits
                itemSearched = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (attempt == searchAttempt) Toast.makeText(context, "寻物失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                if (attempt == searchAttempt) itemSearching = false
            }
        }
    }

    // ---------- 每日内容 ----------
    val dailyPrefs = remember { readDailyPrefs(context) }
    var dailyImage by remember { mutableStateOf<HomeDailyImage?>(null) }
    var dailyKnowledge by remember { mutableStateOf<String?>(null) }
    var dailyKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(dailyKey) {
        if (!hasBase("daily")) return@LaunchedEffect
        if (dailyPrefs.imageOn) {
            dailyImage = runCatching { env.homeGet<HomeDailyImage>("/public/daily-image") }.getOrNull()
        }
        if (dailyPrefs.knowledgeOn) {
            val types = dailyPrefs.types.joinToString(",")
            dailyKnowledge = runCatching {
                env.homeGet<HomeDailyKnowledge>("/public/daily-knowledge", mapOf("types" to types)).content
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    // ---------- 卡片几何 / 操作 ----------
    val placements = remember(visibleWidgets) { packWarmPlacements(visibleWidgets) }
    val totalRows = placements.maxOfOrNull { it.row + it.widget.row } ?: 0
    val gridHeight = with(density) {
        if (totalRows <= 0) 0.dp else (totalRows * 80 + (totalRows - 1) * 16).dp
    }

    fun removeWidget(id: String) {
        persistLayout(layout.filter { it.id != id })
        if (styleMenuId == id) styleMenuId = null
    }

    fun switchStyle(w: WarmWidget, targetId: String) {
        val target = WARM_WIDGET_BY_ID[targetId] ?: return
        if (layout.any { it.id == targetId }) {
            styleMenuId = null
            Toast.makeText(context, "该样式已在首页", Toast.LENGTH_SHORT).show()
            return
        }
        val entry = WarmLayoutEntry(
            id = target.id,
            span = w.span,
            row = w.row,
            featured = w.featured,
        )
        val idx = layout.indexOfFirst { it.id == w.id }
        if (idx < 0) return
        val next = layout.toMutableList()
        next[idx] = entry
        persistLayout(next)
        styleMenuId = null
    }

    fun addWidget(def: WarmWidgetDef) {
        if (layout.any { it.id == def.id }) {
            Toast.makeText(context, "该组件已在首页", Toast.LENGTH_SHORT).show()
            return
        }
        persistLayout(layout + WarmLayoutEntry(def.id, def.span, def.row))
        Toast.makeText(context, "已添加 ${def.label} 组件", Toast.LENGTH_SHORT).show()
    }

    fun resetLayout() {
        persistLayout(WARM_DEFAULT_LAYOUT)
        Toast.makeText(context, "布局已重置", Toast.LENGTH_SHORT).show()
    }

    fun startResize(w: WarmWidget, start: Offset) {
        val colW = if (gridWidthPx > 0) (gridWidthPx - 11 * gapPx) / 12f else 0f
        if (colW <= 0f) return
        val baseW = w.span * colW + (w.span - 1) * gapPx
        val baseH = w.row * rowHeightPx + (w.row - 1) * gapPx
        resizeDrag = WarmResizeDrag(w.id, baseW, baseH, w.span, w.row)
    }

    fun updateResize(delta: Offset) {
        val d = resizeDrag ?: return
        val colW = if (gridWidthPx > 0) (gridWidthPx - 11 * gapPx) / 12f else 0f
        if (colW <= 0f) return
        val next = d.copy(accX = d.accX + delta.x, accY = d.accY + delta.y)
        resizeDrag = next
        val targetW = next.baseW + next.accX
        val targetH = next.baseH + next.accY
        val bestSpan = WARM_ALLOWED_SPANS.minByOrNull { span ->
            abs((span * colW + (span - 1) * gapPx) - targetW)
        } ?: d.startSpan
        val bestRow = WARM_ALLOWED_ROWS.minByOrNull { row ->
            abs((row * rowHeightPx + (row - 1) * gapPx) - targetH)
        } ?: d.startRow
        val current = layout.firstOrNull { it.id == d.id }
        if (current != null && (current.span != bestSpan || current.row != bestRow)) {
            layout = layout.map { if (it.id == d.id) it.copy(span = bestSpan, row = bestRow) else it }
        }
    }

    fun finishResize() {
        val drag = resizeDrag ?: return
        resizeDrag = null
        val widget = layout.firstOrNull { it.id == drag.id } ?: return
        if (widget.span != drag.startSpan || widget.row != drag.startRow) persistLayout(layout)
    }

    val openFeed: (FeedItem) -> Unit = { item ->
        if (!editMode) {
            val path = feedPath(item)
            if (path != null) onOpenWeb(path, feedRouteTitle(path).ifBlank { warmRouteTitle(path) })
        }
    }

    val openItemManage: () -> Unit = { if (!editMode) open("/item") }

    // ---------- 整体布局 ----------
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        val homeReady = (homeState as? HomeLoad.Ready<PublicHome>)?.value
        val family = homeReady?.family
        val showDoorSign = family != null && !family.coverImage.isNullOrBlank() &&
            (user == null || family.id == null || family.id != user.familyId)
        if (showDoorSign && family != null) {
            WarmDoorSign(family)
            Spacer(Modifier.height(20.dp))
        }

        val familyName = family?.name?.takeIf { it.isNotBlank() } ?: "ihomy"
        val memberCount = homeReady?.stats?.memberCount ?: 0
        val weatherTemp = weatherNow?.temp?.let { it.toString() } ?: "—"
        val weatherText = weatherNow?.text.orEmpty()

        // Web gc-head-line：宽屏问候与家人/天气/提醒同排，空间不足时整项换行。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = homeGreeting(hour),
                    color = palette.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight(650),
                    lineHeight = 24.sp,
                )
                Text(
                    text = "$familyName · $memberCount 位家人",
                    color = palette.text3,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (weatherNow?.temp != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.clickable(role = Role.Button) { open("/weather") },
                    ) {
                        Box(Modifier.width(1.dp).height(13.dp).background(palette.line))
                        Text("$weatherTemp° · $weatherText", color = palette.text2, fontSize = 12.5.sp, maxLines = 1)
                    }
                }
                if (user != null && !editMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenNotifications),
                    ) {
                        Box(Modifier.width(1.dp).height(13.dp).background(palette.line))
                        Spacer(Modifier.width(2.dp))
                        Text("🔔 提醒", color = palette.text2, fontSize = 12.5.sp)
                        if (unread > 0) {
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(palette.brand)
                                    .padding(horizontal = 4.dp).height(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (unread > 99) "99+" else unread.toString(), color = palette.brandText, fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!editMode) {
                    if (canEdit) {
                        GcButton(text = "编辑首页", onClick = { editMode = true }, ghost = true, small = true)
                    }
                    GcButton(text = "+ 发点什么", onClick = { open("/blog") }, primary = true, small = true)
                    GcButton(text = "家人", onClick = onOpenMembers, ghost = true, small = true)
                } else {
                    GcButton(text = "恢复默认", onClick = { resetLayout() }, ghost = true, small = true)
                    GcButton(
                        text = "完成",
                        onClick = {
                            editMode = false
                            styleMenuId = null
                            resizeDrag = null
                            persistLayout(layout)
                        },
                        primary = true,
                        small = true,
                    )
                }
            }
        }

        if (editMode) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "编辑模式 · 拖拽卡片排序 · 右下角调整大小 · ✕ 移除组件 · 下方托盘添加组件",
                color = palette.text3,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.leafWash.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        Spacer(Modifier.height(20.dp))

        if (compactWidth) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                visibleWidgets.forEach { w ->
                    WarmWidgetCard(
                        w = w,
                        data = WarmCardData(
                            homeState = homeState,
                            feedState = feedState,
                            todayState = todayState,
                            summaryState = summaryState,
                            holdings = holdings,
                            ledgerState = ledgerState,
                            wishState = wishState,
                            taskState = taskState,
                            itemState = itemState,
                            items = items,
                            itemHouse = itemHouse,
                            itemFloorPlan = itemFloorPlan,
                            itemKeyword = itemKeyword,
                            itemResults = itemResults,
                            itemSearched = itemSearched,
                            itemSearching = itemSearching,
                            dailyImage = dailyImage,
                            dailyKnowledge = dailyKnowledge,
                            dailyImageOn = dailyPrefs.imageOn,
                            dailyKnowledgeOn = dailyPrefs.knowledgeOn,
                            weatherNow = weatherNow,
                            weatherDetail = weatherDetail,
                        ),
                        editMode = editMode,
                        styleMenuOpen = styleMenuId == w.id,
                        onToggleStyleMenu = { styleMenuId = if (styleMenuId == w.id) null else w.id },
                        onStyle = { target -> switchStyle(w, target) },
                        onRemove = { removeWidget(w.id) },
                        onResizeStart = { start -> startResize(w, start) },
                        onResizeDelta = { d -> updateResize(d) },
                        onResizeEnd = { finishResize() },
                        onMoveCard = { dir ->
                            val idx = layout.indexOfFirst { it.id == w.id }
                            if (idx >= 0) {
                                val target = (idx + dir).coerceIn(0, layout.lastIndex)
                                if (target != idx) {
                                    val next = layout.toMutableList()
                                    val moved = next.removeAt(idx)
                                    next.add(target, moved)
                                    persistLayout(next)
                                }
                            }
                        },
                        onOpen = open,
                        onOpenWeb = onOpenWeb,
                        onOpenFeed = openFeed,
                        onOpenAlbum = onOpenAlbum,
                        onItemKeyword = { v -> clearItemSearch(v) },
                        onItemSearch = { runItemSearch() },
                        onItemVoice = { Toast.makeText(context, "麦克风不可用", Toast.LENGTH_SHORT).show() },
                        onOpenItemManage = openItemManage,
                        onRetry = { source ->
                            when (source) {
                                "feed" -> feedKey++
                                "reminder" -> todayKey++
                                "finance", "finance:trend" -> {
                                    summaryKey++
                                    holdingsKey++
                                    ledgerKey++
                                }
                                "wish" -> wishKey++
                                "task" -> taskKey++
                                "item" -> itemKey++
                                "home" -> homeKey++
                                "daily" -> dailyKey++
                                "weather" -> weatherKey++
                            }
                        },
                        onRefreshDaily = {
                            dailyKey++
                        },
                        fillHeight = false,
                    )
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(gridHeight)
                    .onSizeChanged { gridWidthPx = it.width },
            ) {
                val colWidth = (maxWidth - 16.dp * 11) / 12
                placements.forEach { p ->
                    val w = p.widget
                    val x = colWidth * p.col + 16.dp * p.col
                    val y = 80.dp * p.row + 16.dp * p.row
                    val cardW = colWidth * w.span + 16.dp * (w.span - 1)
                    val cardH = 80.dp * w.row + 16.dp * (w.row - 1)
                    Box(
                        modifier = Modifier
                            .offset(x = x, y = y)
                            .size(width = cardW, height = cardH)
                            .zIndex(if (resizeDrag?.id == w.id) 2f else 0f),
                    ) {
                        WarmWidgetCard(
                            w = w,
                            data = WarmCardData(
                                homeState = homeState,
                                feedState = feedState,
                                todayState = todayState,
                                summaryState = summaryState,
                                holdings = holdings,
                                ledgerState = ledgerState,
                                wishState = wishState,
                                taskState = taskState,
                                itemState = itemState,
                                items = items,
                                itemHouse = itemHouse,
                                itemFloorPlan = itemFloorPlan,
                                itemKeyword = itemKeyword,
                                itemResults = itemResults,
                                itemSearched = itemSearched,
                                itemSearching = itemSearching,
                                dailyImage = dailyImage,
                                dailyKnowledge = dailyKnowledge,
                                dailyImageOn = dailyPrefs.imageOn,
                                dailyKnowledgeOn = dailyPrefs.knowledgeOn,
                                weatherNow = weatherNow,
                                weatherDetail = weatherDetail,
                            ),
                            editMode = editMode,
                            styleMenuOpen = styleMenuId == w.id,
                            onToggleStyleMenu = { styleMenuId = if (styleMenuId == w.id) null else w.id },
                            onStyle = { target -> switchStyle(w, target) },
                            onRemove = { removeWidget(w.id) },
                            onResizeStart = { start -> startResize(w, start) },
                            onResizeDelta = { d -> updateResize(d) },
                            onResizeEnd = { finishResize() },
                            onMoveCard = { dir ->
                                val idx = layout.indexOfFirst { it.id == w.id }
                                if (idx >= 0) {
                                    val target = (idx + dir).coerceIn(0, layout.lastIndex)
                                    if (target != idx) {
                                        val next = layout.toMutableList()
                                        val moved = next.removeAt(idx)
                                        next.add(target, moved)
                                        persistLayout(next)
                                    }
                                }
                            },
                            onOpen = open,
                            onOpenWeb = onOpenWeb,
                            onOpenFeed = openFeed,
                            onOpenAlbum = onOpenAlbum,
                            onItemKeyword = { v -> clearItemSearch(v) },
                            onItemSearch = { runItemSearch() },
                            onItemVoice = { Toast.makeText(context, "麦克风不可用", Toast.LENGTH_SHORT).show() },
                            onOpenItemManage = openItemManage,
                            onRetry = { source ->
                                when (source) {
                                    "feed" -> feedKey++
                                    "reminder" -> todayKey++
                                    "finance", "finance:trend" -> {
                                        summaryKey++
                                        holdingsKey++
                                        ledgerKey++
                                    }
                                    "wish" -> wishKey++
                                    "task" -> taskKey++
                                    "item" -> itemKey++
                                    "home" -> homeKey++
                                    "daily" -> dailyKey++
                                    "weather" -> weatherKey++
                                }
                            },
                            onRefreshDaily = { dailyKey++ },
                            fillHeight = true,
                        )
                    }
                }
            }
        }

        if (editMode) {
            val available = WARM_WIDGETS.filter { def -> layout.none { it.id == def.id } }
            if (available.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.card.copy(alpha = 0.85f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(12.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(WarmBlobColor(1, palette)),
                        )
                        Text("添加组件", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight(650))
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        available.forEach { def ->
                            val siblings = WARM_WIDGETS.filter { it.module != null && it.module == def.module && it.id != def.id }
                            val suffix = if (siblings.isNotEmpty()) warmStyleName(def.styleKey) else null
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.card2.copy(alpha = 0.8f))
                                    .clickable { addWidget(def) }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(def.icon, fontSize = 14.sp)
                                Text(def.label, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight(550))
                                if (suffix != null) {
                                    Text("· $suffix", color = palette.text3, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun WarmDoorSign(family: PublicHomeFamily) {
    // web WarmHome.vue 直接复用 FamilyCoverBanner:16:9 圆角 14 横幅
    HomeCoverBanner(family = family)
}

private data class WarmCardData(
    val homeState: HomeLoad<PublicHome>,
    val feedState: HomeLoad<List<FeedItem>>,
    val todayState: HomeLoad<List<AgendaRow>>,
    val summaryState: HomeLoad<BookSummary>,
    val holdings: List<FinanceProduct>,
    val ledgerState: HomeLoad<BookLedgerData>,
    val wishState: HomeLoad<List<WishItem>>,
    val taskState: HomeLoad<List<TaskItem>>,
    val itemState: HomeLoad<Unit>,
    val items: List<ItemRow>,
    val itemHouse: House?,
    val itemFloorPlan: FloorPlanData?,
    val itemKeyword: String,
    val itemResults: List<ItemRow>,
    val itemSearched: Boolean,
    val itemSearching: Boolean,
    val dailyImage: HomeDailyImage?,
    val dailyKnowledge: String?,
    val dailyImageOn: Boolean,
    val dailyKnowledgeOn: Boolean,
    val weatherNow: WeatherNow?,
    val weatherDetail: WeatherDetail?,
)

@Composable
private fun WarmWidgetCard(
    w: WarmWidget,
    data: WarmCardData,
    editMode: Boolean,
    styleMenuOpen: Boolean,
    onToggleStyleMenu: () -> Unit,
    onStyle: (String) -> Unit,
    onRemove: () -> Unit,
    onResizeStart: (Offset) -> Unit,
    onResizeDelta: (Offset) -> Unit,
    onResizeEnd: () -> Unit,
    onMoveCard: (Int) -> Unit,
    onOpen: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenFeed: (FeedItem) -> Unit,
    onOpenAlbum: () -> Unit,
    onItemKeyword: (String) -> Unit,
    onItemSearch: () -> Unit,
    onItemVoice: () -> Unit,
    onOpenItemManage: () -> Unit,
    onRetry: (String) -> Unit,
    onRefreshDaily: () -> Unit,
    fillHeight: Boolean,
) {
    val palette = LocalPalette.current
    val compact = w.span <= 2
    val sourceKey = w.dataKey ?: w.base
    val cardClickable = !editMode && !compact && w.base in WARM_LINK_IDS

    val paperMod = Modifier.paintedPaper(paperFor(w.id), palette)
    val outer = Modifier
        .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
        .then(paperMod)
        .then(
            if (cardClickable) Modifier.clickable {
                val dest = when (w.base) {
                    "weather" -> "/weather"
                    "anni" -> "/plan?tab=anniversary"
                    "finance" -> "/book"
                    else -> null
                }
                if (dest != null) onOpen(dest)
            } else Modifier,
        )

    Box(modifier = outer) {
        if (editMode) {
            // 左上移除
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .zIndex(3f)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(palette.card.copy(alpha = 0.94f))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight(700))
            }
            // 右上拖拽排序
            WarmGripHandle(
                modifier = Modifier.align(Alignment.TopEnd).zIndex(3f),
                onMoveCard = onMoveCard,
            )
            // 样式
            val options = warmSiblingsOf(w.id)
            if (options.isNotEmpty()) {
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(end = 28.dp).zIndex(3f)) {
                    Text(
                        text = "样式",
                        color = palette.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight(650),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.card.copy(alpha = 0.94f))
                            .clickable(onClick = onToggleStyleMenu)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                    DropdownMenu(
                        expanded = styleMenuOpen,
                        onDismissRequest = onToggleStyleMenu,
                        modifier = Modifier.background(palette.card),
                    ) {
                        Text("切换样式", color = palette.text3, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        options.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${option.icon} ${warmStyleName(option.styleKey) ?: option.label}",
                                        color = palette.text,
                                        fontSize = 12.5.sp,
                                    )
                                },
                                onClick = { onStyle(option.id) },
                            )
                        }
                    }
                }
            }
            // 右下缩放(web 紧凑档同样可拖动放大)
            if (editMode) {
                WarmResizeHandle(
                    modifier = Modifier.align(Alignment.BottomEnd).zIndex(3f),
                    onStart = onResizeStart,
                    onDelta = onResizeDelta,
                    onEnd = onResizeEnd,
                )
            }
        }

        // 卡片正文按正常文档流排列，只有编辑控件覆盖在上方。
        val boundedPhoto = fillHeight && w.base == "photos" && !compact
        Column(
            modifier = Modifier
                .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(if (compact) 8.dp else 18.dp)
                .then(if (fillHeight && !boundedPhoto && !compact) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        ) {
            when {
                compact -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (!editMode) Modifier.clickable {
                                    val path = if (w.kind == "link") w.path else WARM_TILE_PATH[w.base]
                                    if (path != null) onOpen(path)
                                } else Modifier,
                            ),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(w.icon, fontSize = 22.sp, color = palette.text)
                        if (w.span >= 2) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = w.label,
                                color = palette.text2,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight(600),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                w.kind == "link" -> {
                    HomeCardTitle(title = w.label, chip = w.chip)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (!editMode) Modifier.clickable { onOpen(w.path.orEmpty()) } else Modifier)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(w.icon, fontSize = 20.sp)
                        Text("打开${w.label}", color = palette.text, fontSize = 13.5.sp, fontWeight = FontWeight(600), modifier = Modifier.weight(1f))
                        Text("→", color = palette.text3, fontSize = 16.sp)
                    }
                }
                else -> {
                    val loadingOrError: Pair<HomeLoad<*>?, String?>? = when (sourceKey) {
                        "feed" -> data.feedState to "feed"
                        "reminder" -> data.todayState to "reminder"
                        "finance" -> data.summaryState to "finance"
                        "ledger" -> data.ledgerState to "finance:trend"
                        "wish" -> data.wishState to "wish"
                        "task" -> data.taskState to "task"
                        "item" -> data.itemState to "item"
                        "photos", "anni" -> data.homeState to "home"
                        "daily" -> null
                        else -> null
                    }
                    val state = loadingOrError?.first
                    when {
                        sourceKey == "daily" -> WarmDailyCard(
                            w = w,
                            data = data,
                            editMode = editMode,
                            onRefresh = onRefreshDaily,
                        )
                        sourceKey == "weather" -> {
                            WarmWeatherContent(data.weatherNow, data.weatherDetail, w.span, w.row)
                        }
                        state is HomeLoad.Loading -> {
                            HomeCardTitle(title = w.label, chip = w.chip)
                            HomeLoading()
                        }
                        state is HomeLoad.Error -> {
                            HomeCardTitle(title = w.label, chip = w.chip)
                            HomeError(onRetry = { onRetry(loadingOrError.second.orEmpty()) })
                        }
                        w.base == "feed" -> {
                            val feeds = (data.feedState as? HomeLoad.Ready<List<FeedItem>>)?.value.orEmpty()
                            if (w.id == "feed:cards") {
                                WarmFeedCardsContent(feeds, editMode, onOpenFeed)
                            } else {
                                WarmFeedListContent(w, feeds, editMode, onOpenFeed)
                            }
                        }
                        w.base == "photos" -> {
                            val photos = (data.homeState as? HomeLoad.Ready<PublicHome>)?.value?.photos.orEmpty()
                            val variant = when {
                                w.id == "photos:carousel" -> "carousel"
                                w.featured -> "featured"
                                else -> "stack"
                            }
                            WarmPhotosContent(photos, variant, editMode, onOpenAlbum, w.chip, boundedPhoto)
                        }
                        w.base == "anni" -> {
                            val events = (data.homeState as? HomeLoad.Ready<PublicHome>)?.value?.stats?.upcomingEvents.orEmpty()
                            if (w.id == "anni:cards") {
                                WarmAnniCardsContent(events, editMode, w.chip) { onOpen("/plan?tab=anniversary") }
                            } else {
                                WarmAnniCountdownContent(w, events, editMode) { onOpen("/plan?tab=anniversary") }
                            }
                        }
                        w.base == "finance" -> {
                            if (w.id == "finance:trend") {
                                val ledger = (data.ledgerState as? HomeLoad.Ready<BookLedgerData>)?.value
                                WarmFinanceTrendContent(ledger, w.chip)
                            } else {
                                val summary = (data.summaryState as? HomeLoad.Ready<BookSummary>)?.value ?: BookSummary()
                                WarmFinanceOverviewContent(summary, data.holdings, w.chip) { onOpen("/book?tab=finance") }
                            }
                        }
                        w.base == "item" -> {
                            WarmItemContent(
                                w = w,
                                data = data,
                                editMode = editMode,
                                onKeyword = onItemKeyword,
                                onSearch = onItemSearch,
                                onVoice = onItemVoice,
                                onManage = onOpenItemManage,
                                onOpen = onOpen,
                            )
                        }
                        w.base == "task" -> {
                            val tasks = (data.taskState as? HomeLoad.Ready<List<TaskItem>>)?.value.orEmpty()
                            WarmTaskContent(w, tasks, editMode) { onOpen("/task") }
                        }
                        w.base == "wish" -> {
                            val wishes = (data.wishState as? HomeLoad.Ready<List<WishItem>>)?.value.orEmpty()
                            WarmWishContent(w, wishes, editMode) { onOpen("/wish") }
                        }
                        w.base == "reminder" -> {
                            val rows = (data.todayState as? HomeLoad.Ready<List<AgendaRow>>)?.value.orEmpty()
                            WarmReminderContent(w, rows, editMode) { onOpen("/plan?tab=today") }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun WarmGripHandle(modifier: Modifier = Modifier, onMoveCard: (Int) -> Unit) {
    val palette = LocalPalette.current
    val moveState = rememberUpdatedState(onMoveCard)
    var accY = 0f
    var accX = 0f
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.card.copy(alpha = 0.94f))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        accY = 0f
                        accX = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        accY += amount.y
                        accX += amount.x
                        if (accY > 46f) {
                            accY = 0f
                            accX = 0f
                            moveState.value(1)
                        } else if (accY < -46f) {
                            accY = 0f
                            accX = 0f
                            moveState.value(-1)
                        } else if (accX > 70f) {
                            accY = 0f
                            accX = 0f
                            moveState.value(1)
                        } else if (accX < -70f) {
                            accY = 0f
                            accX = 0f
                            moveState.value(-1)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("⋮⋮", color = palette.text3, fontSize = 12.sp, fontWeight = FontWeight(700))
    }
}

@Composable
private fun WarmResizeHandle(
    modifier: Modifier = Modifier,
    onStart: (Offset) -> Unit,
    onDelta: (Offset) -> Unit,
    onEnd: () -> Unit,
) {
    val palette = LocalPalette.current
    val startState = rememberUpdatedState(onStart)
    val deltaState = rememberUpdatedState(onDelta)
    val endState = rememberUpdatedState(onEnd)
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.card.copy(alpha = 0.94f))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { startState.value(it) },
                    onDrag = { change, amount ->
                        change.consume()
                        deltaState.value(amount)
                    },
                    onDragEnd = { endState.value() },
                    onDragCancel = { endState.value() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("⤡", color = palette.text3, fontSize = 12.sp)
    }
}

@Composable
private fun WarmFeedListContent(
    w: WarmWidget,
    feeds: List<FeedItem>,
    editMode: Boolean,
    onOpenFeed: (FeedItem) -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "家人动态", chip = w.chip)
    if (feeds.isEmpty()) {
        HomeEmpty("暂无动态")
        return
    }
    val limit = if (w.featured) 3 else warmNFeed(w.row)
    Column(verticalArrangement = Arrangement.spacedBy(if (w.featured) 0.dp else 6.dp)) {
        feeds.take(limit).forEachIndexed { index, f ->
            if (index > 0 && w.featured) Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !editMode) { onOpenFeed(f) }
                    .padding(vertical = if (w.featured) 7.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                HomeIconChip(icon = feedIcon(f.type), chip = feedChip(f.type), size = 26.dp)
                val author = f.authorName?.takeIf { it.isNotBlank() } ?: "家人"
                if (w.featured) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = feedSummary(f),
                            color = palette.text,
                            fontSize = 12.5.sp,
                            lineHeight = 17.5.sp,
                            fontWeight = FontWeight(600),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(author, color = palette.text2, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1)
                    }
                } else {
                    Text(
                        text = author,
                        color = palette.text,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight(550),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.35f, fill = false),
                    )
                    Text(
                        text = feedSummary(f),
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun WarmFeedCardsContent(
    feeds: List<FeedItem>,
    editMode: Boolean,
    onOpenFeed: (FeedItem) -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "家人动态", chip = 3)
    if (feeds.isEmpty()) {
        HomeEmpty("暂无动态")
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        feeds.take(12).forEach { f ->
            Column(
                modifier = Modifier
                    .width(168.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.card2.copy(alpha = 0.75f))
                    .clickable(enabled = !editMode) { onOpenFeed(f) },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                        .background(WarmBlobColor(feedChip(f.type), palette).copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val cover = feedCover(f)
                    if (cover != null) {
                        AsyncImage(
                            model = AppConfig.fileUrl(cover),
                            contentDescription = feedSummary(f),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(feedIcon(f.type), fontSize = 26.sp)
                    }
                    Text(
                        text = feedTypeLabel(f.type),
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight(600),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(WarmBlobColor(feedChip(f.type), palette))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = feedSummary(f),
                        color = palette.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight(600),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = f.authorName?.takeIf { it.isNotBlank() } ?: "家人",
                        color = palette.text3,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun WarmPhotosContent(
    photos: List<PublicHomePhoto>,
    variant: String,
    editMode: Boolean,
    onOpenAlbum: () -> Unit,
    chip: Int,
    fillHeight: Boolean,
) {
    val palette = LocalPalette.current
    val slides = remember(photos, variant) {
        if (variant == "carousel") photos.take(30) else photos
    }
    HomeCardTitle(
        title = "照片",
        chip = chip,
        trailing = "相册 →",
        onTrailing = if (editMode) null else onOpenAlbum,
    )
    if (slides.isEmpty()) {
        HomeEmpty(
            text = "去相册添加家庭照片",
            clickable = !editMode,
            onClick = onOpenAlbum,
        )
        return
    }
    var index by remember(slides.size) { mutableIntStateOf(0) }
    val current = slides[index.coerceIn(0, slides.lastIndex)]
    val count = slides.size
    fun next() {
        if (count > 1) index = (index + 1) % count
    }
    fun prev() {
        if (count > 1) index = (index - 1 + count) % count
    }

    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(count, variant, editMode, focused) {
        if (!focused || editMode || count < 2) return@LaunchedEffect
        while (true) {
            delay(if (variant == "carousel") 4000 else 5000)
            if (!editMode && count > 1) index = (index + 1) % count
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.aspectRatio(16f / 9f))
                .background(palette.line, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(editMode, count, variant) {
                    if (editMode || count < 2) return@pointerInput
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (total > 42.dp.toPx()) prev()
                            else if (total < -42.dp.toPx()) next()
                            total = 0f
                        },
                        onDragCancel = { total = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            total += dragAmount
                        },
                    )
                }
                .clickable(
                    enabled = !editMode && (variant == "carousel" || count > 1),
                    role = Role.Button,
                    onClickLabel = if (variant == "carousel") "打开相册" else "下一张照片",
                ) {
                    if (variant == "carousel") onOpenAlbum() else next()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (variant == "stack") {
                val frameSize = min(count, 4)
                for (i in frameSize - 1 downTo 0) {
                    val spread = i - (frameSize - 1) / 2f
                    val photo = slides[(index + i) % count]
                    AsyncImage(
                        model = AppConfig.fileUrl(photo.url),
                        contentDescription = photo.description.orEmpty(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .graphicsLayer {
                                translationX = spread * 12f
                                translationY = abs(spread) * 8f
                                rotationZ = spread * 5f
                                alpha = if (i == 0) 1f else 1f - i * 0.12f
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.card2),
                    )
                }
            } else {
                AsyncImage(
                    model = AppConfig.fileUrl(current.url),
                    contentDescription = current.description.orEmpty(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                )
            }

            val caption = current.description?.takeIf { it.isNotBlank() }
                ?: formatPhotoDate(current.takenAt ?: current.createdAt).takeIf { it.isNotBlank() }
                ?: "家庭照片"
            if (variant != "stack") {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
                        .padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = if (variant == "carousel" && count in 2..12) 26.dp else 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = caption,
                        color = Color.White,
                        fontSize = if (variant == "featured") 15.sp else 12.sp,
                        maxLines = if (variant == "featured") 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${index + 1} / $count", color = Color.White, fontSize = 11.sp, maxLines = 1)
                }
            }
            if (count > 1 && !editMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                        .clickable(role = Role.Button, onClickLabel = "上一张照片") { prev() },
                    contentAlignment = Alignment.Center,
                ) { Text("‹", color = Color.White, fontSize = 20.sp) }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                        .clickable(role = Role.Button, onClickLabel = "下一张照片") { next() },
                    contentAlignment = Alignment.Center,
                ) { Text("›", color = Color.White, fontSize = 20.sp) }
            }
            if (variant == "carousel" && count in 2..12 && !editMode) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x55000000))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    slides.indices.forEach { i ->
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (i == index) Color.White else Color.White.copy(alpha = 0.45f))
                                .semantics { contentDescription = "第 ${i + 1} 张" }
                                .clickable(role = Role.Button) { index = i },
                        )
                    }
                }
            }
        }

    }
}

@Composable
private fun WarmAnniCountdownContent(
    w: WarmWidget,
    events: List<UpcomingEvent>,
    editMode: Boolean,
    onOpen: () -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "纪念日", chip = w.chip)
    if (events.isEmpty()) {
        HomeEmpty("暂无纪念日")
        return
    }
    val first = events[0]
    Column(modifier = Modifier.fillMaxWidth().then(if (!editMode) Modifier.clickable(onClick = onOpen) else Modifier)) {
        Text(first.label, color = palette.text, fontSize = 20.sp, fontWeight = FontWeight(700), maxLines = 2, overflow = TextOverflow.Ellipsis)
        homeSharedFromText(first.sharedFrom)?.let { Spacer(Modifier.height(4.dp)); HomeSharedPill(it) }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "${first.date.orEmpty()} ·",
                color = palette.text3,
                fontSize = 12.sp,
            )
            Text("还有 ${first.days} 天", color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight(650))
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.line),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((first.days.coerceIn(0, 100) / 100f))
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(WarmBlobColor(w.chip, palette)),
            )
        }
        if (warmNAnni(w.row) > 1 && events.size > 1) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                events.drop(1).take(warmNAnni(w.row) - 1).forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("🎂", fontSize = 12.sp)
                        Text(
                            text = a.label,
                            color = palette.text,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight(550),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        homeSharedFromText(a.sharedFrom)?.let { HomeSharedPill(it) }
                        Spacer(Modifier.weight(1f))
                        Text("${a.days} 天", color = palette.text3, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun WarmAnniCardsContent(
    events: List<UpcomingEvent>,
    editMode: Boolean,
    chip: Int,
    onOpen: () -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "纪念日", chip = chip, trailing = "纪念日 →", onTrailing = if (editMode) null else onOpen)
    if (events.isEmpty()) {
        HomeEmpty("暂无纪念日")
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        events.take(20).forEach { a ->
            Column(
                modifier = Modifier
                    .width(150.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.card2.copy(alpha = 0.75f))
                    .clickable(enabled = !editMode, onClick = onOpen)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text("${a.days}", color = WarmBlobColor(chip, palette), fontSize = 30.sp, fontWeight = FontWeight(700))
                Text("天", color = palette.text3, fontSize = 11.sp)
                Spacer(Modifier.height(5.dp))
                Text(a.label, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight(600), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.date.orEmpty(), color = palette.text3, fontSize = 11.sp, maxLines = 1)
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.line),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((a.days.coerceIn(0, 100) / 100f))
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(WarmBlobColor(chip, palette)),
                    )
                }
            }
        }
    }
}

@Composable
private fun WarmFinanceOverviewContent(
    summary: BookSummary,
    holdings: List<FinanceProduct>,
    chip: Int,
    onOpenHolding: () -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "本月收支", chip = chip, muted = summary.month)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("¥ ${homeFixed2(summary.balance)}", color = palette.text, fontSize = 22.sp, fontWeight = FontWeight(700))
            Text("${summary.count} 笔", color = palette.text3, fontSize = 11.5.sp, modifier = Modifier.padding(bottom = 2.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("+${homeFixed2(summary.income)}", color = palette.green, fontSize = 12.5.sp, fontWeight = FontWeight(650))
            Text("-${homeFixed2(summary.expense)}", color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight(650))
        }
        val total = summary.income + summary.expense
        if (total > 0) {
            val pct = ((summary.income / total) * 100).toFloat().coerceIn(0f, 100f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
            ) {
                Box(Modifier.weight(pct.coerceAtLeast(0.001f)).fillMaxHeight().background(palette.green))
                Box(Modifier.weight((100f - pct).coerceAtLeast(0.001f)).fillMaxHeight().background(palette.accent))
            }
        } else {
            Text("本月还没有记账", color = palette.text3, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
        }
        val holding = homeSummarizeHoldings(holdings.map { FinanceHolding(it.id, it.principal, it.status) })
        if (holding.first > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card2.copy(alpha = 0.65f))
                    .clickable(onClick = onOpenHolding)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("理财 ${holding.first} 笔", color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("¥ ${homeFixed2(holding.second)}", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight(700))
            }
        }
    }
}

@Composable
private fun WarmFinanceTrendContent(ledger: BookLedgerData?, chip: Int) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "本月收支", chip = chip, muted = "半年趋势")
    val rows = remember(ledger) {
        homeRecentMonthRows(ledger?.byMonth?.map { HomeMonthRow(it.month, it.income, it.expense) }.orEmpty())
    }
    val income = rows.sumOf { it.income }
    val expense = rows.sumOf { it.expense }
    HomeTrendChart(rows)
    Spacer(Modifier.height(6.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Text("+${homeFormatYuan(income)}", color = palette.green, fontSize = 12.sp, fontWeight = FontWeight(650))
        Spacer(Modifier.width(12.dp))
        Text("-${homeFormatYuan(expense)}", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight(650))
    }
}

@Composable
private fun WarmTaskContent(
    w: WarmWidget,
    tasks: List<TaskItem>,
    editMode: Boolean,
    onOpen: () -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "悬赏任务", chip = w.chip)
    if (tasks.isEmpty()) {
        HomeEmpty("暂无任务")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tasks.take(warmNTask(w.row)).forEach { t ->
            val status = (t.status ?: "OPEN").uppercase()
            val (tagColor, tagBg) = when (status) {
                "IN_PROGRESS" -> palette.primary to palette.primary.copy(alpha = 0.12f)
                "REVIEW" -> palette.accent to palette.accent.copy(alpha = 0.12f)
                "DONE" -> palette.green to palette.green.copy(alpha = 0.14f)
                else -> palette.text3 to palette.text3.copy(alpha = 0.10f)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !editMode, onClick = onOpen)
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                HomeIconChip(icon = homeTaskRewardIcon(t.rewardType), chip = w.chip, size = 24.dp)
                Text(
                    text = t.title,
                    color = palette.text,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight(550),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                HomeTag(text = homeTaskStatusLabel(status), color = tagColor, background = tagBg)
            }
        }
    }
}

@Composable
private fun WarmWishContent(
    w: WarmWidget,
    wishes: List<WishItem>,
    editMode: Boolean,
    onOpen: () -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "愿望单", chip = w.chip)
    if (wishes.isEmpty()) {
        HomeEmpty("暂无愿望")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        wishes.take(warmNWish(w.row)).forEach { wi ->
            val done = wi.status == "ACHIEVED"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !editMode, onClick = onOpen)
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text("⭐", fontSize = 14.sp)
                Text(
                    text = wi.title,
                    color = if (done) palette.text3 else palette.text,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight(550),
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (done) HomeTag(text = "已实现", color = palette.green, background = palette.green.copy(alpha = 0.14f))
            }
        }
    }
}

@Composable
private fun WarmReminderContent(
    w: WarmWidget,
    rows: List<AgendaRow>,
    editMode: Boolean,
    onOpen: () -> Unit,
) {
    val palette = LocalPalette.current
    HomeCardTitle(title = "今日", chip = w.chip)
    if (rows.isEmpty()) {
        HomeEmpty("今日没有安排")
        return
    }
    val limit = if (w.featured) 3 else warmNReminder(w.row)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.take(limit).forEach { r ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !editMode, onClick = onOpen)
                    .padding(vertical = if (w.featured) 7.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                HomeIconChip(icon = if (r.kind == "reminder") "🔔" else "📋", chip = w.chip, size = 26.dp)
                Text(
                    text = r.title,
                    color = palette.text,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight(550),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val trailing = r.time.ifBlank { if (r.overdueDays > 0) "已逾期 ${r.overdueDays} 天" else "" }
                if (trailing.isNotBlank()) {
                    Text(trailing, color = palette.text3, fontSize = 11.5.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun WarmDailyCard(
    w: WarmWidget,
    data: WarmCardData,
    editMode: Boolean,
    onRefresh: () -> Unit,
) {
    val palette = LocalPalette.current
    val title = if (data.dailyImageOn) "每日一图" else "每日知识"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        HomeCardTitle(
            title = title,
            chip = w.chip,
            modifier = Modifier.weight(1f),
            trailing = if (data.dailyKnowledgeOn && !editMode) "↻" else null,
            onTrailing = if (!editMode) onRefresh else null,
        )
    }
    val emptyHint = if (data.dailyImageOn || data.dailyKnowledgeOn) "加载中…" else "去设置开启每日内容"
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (data.dailyImage != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card2),
            ) {
                AsyncImage(
                    model = AppConfig.fileUrl(data.dailyImage.url),
                    contentDescription = data.dailyImage.copyright.orEmpty(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!data.dailyImage.copyright.isNullOrBlank()) {
                    Text(
                        text = data.dailyImage.copyright,
                        color = Color.White,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (!data.dailyKnowledge.isNullOrBlank()) {
            Text(data.dailyKnowledge, color = palette.text, fontSize = 12.5.sp, lineHeight = 18.sp)
        }
        if (data.dailyImage == null && data.dailyKnowledge.isNullOrBlank()) {
            HomeEmpty(emptyHint)
        }
    }
}

@Composable
private fun WarmItemContent(
    w: WarmWidget,
    data: WarmCardData,
    editMode: Boolean,
    onKeyword: (String) -> Unit,
    onSearch: () -> Unit,
    onVoice: () -> Unit,
    onManage: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val chosen = data.itemResults.firstOrNull()
    val showPlan = w.row >= 3 && (chosen == null ||
        chosen.canMap == 1 && data.itemFloorPlan?.items?.any { it.id == chosen.id } == true)
    HomeCardTitle(
        title = "寻物",
        chip = w.chip,
        muted = data.itemHouse?.name,
        trailing = "管理 →",
        onTrailing = if (!editMode) onManage else null,
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2.copy(alpha = 0.75f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            if (data.itemKeyword.isEmpty()) {
                Text(
                    text = if (data.itemSearching) "✨ AI 语义找物中…" else "搜索物品 / 位置 / 俗称…",
                    color = palette.text3,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = data.itemKeyword,
                onValueChange = onKeyword,
                singleLine = true,
                textStyle = TextStyle(color = palette.text, fontSize = 12.5.sp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(palette.card2.copy(alpha = 0.75f))
                .clickable(onClick = onVoice),
            contentAlignment = Alignment.Center,
        ) {
            Text("🎤", fontSize = 14.sp)
        }
    }

    val hitIds = setOfNotNull(chosen?.id)
    val hitRoomIds = setOfNotNull(chosen?.roomId)

    if (showPlan) {
        val preview = remember(data.itemFloorPlan) { buildFloorPlanPreview(data.itemFloorPlan) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (!editMode) Modifier.clickable(onClick = onManage) else Modifier),
        ) {
            HomeFloorPlanCanvas(preview = preview, hitIds = hitIds, hitRoomIds = hitRoomIds)
            if (data.itemResults.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card.copy(alpha = 0.94f))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    data.itemResults.take(5).forEach { it ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !editMode) { onOpen(it.homeItemLink()) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("📦", fontSize = 12.sp)
                            Text(it.name, color = palette.text, fontSize = 12.sp, fontWeight = FontWeight(550), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.45f, fill = false))
                            Text(homeItemPath(it), color = palette.text3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else if (data.itemSearched && !data.itemSearching) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.card.copy(alpha = 0.92f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("没找到，换个说法试试", color = palette.text3, fontSize = 11.5.sp)
                }
            }
        }
    } else {
        when {
            data.itemResults.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                data.itemResults.take(warmNItem(w.row)).forEach { it ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !editMode) { onOpen(it.homeItemLink()) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("📦", fontSize = 13.sp)
                        Text(it.name, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight(550), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.45f, fill = false))
                        Text(homeItemPath(it), color = palette.text3, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
            }
            data.itemSearched && !data.itemSearching -> HomeEmpty("未找到相关物品")
            data.items.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                data.items.take(warmNItem(w.row)).forEach { it ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !editMode) { onOpen(it.homeItemLink()) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("📦", fontSize = 13.sp)
                        Text(it.name, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight(550), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        HomeTag(
                            text = it.roomName?.takeIf { s -> s.isNotBlank() } ?: it.houseName?.takeIf { s -> s.isNotBlank() } ?: "—",
                            color = palette.text3,
                            background = palette.card2.copy(alpha = 0.7f),
                        )
                    }
                }
            }
            else -> HomeEmpty(
                text = "尚未登记物品 · 去添加",
                clickable = !editMode,
                onClick = onManage,
            )
        }
    }
}
