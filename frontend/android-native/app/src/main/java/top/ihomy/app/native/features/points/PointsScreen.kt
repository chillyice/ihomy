package top.ihomy.app.nativeclient.features.points

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpIconAction
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpNumberInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.CheckinResult
import top.ihomy.app.nativeclient.core.models.PointsOrder
import top.ihomy.app.nativeclient.core.models.PointsProduct
import top.ihomy.app.nativeclient.core.models.PointsProductPayload
import top.ihomy.app.nativeclient.core.models.PointsStats
import top.ihomy.app.nativeclient.core.net.ApiError

/** 积分商城原生页:1:1 移植 points/Points.vue 的签到卡 + 商品网格 + 兑换记录表。 */
@Composable
fun PointsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val session by LocalEnvironment.current.session.state.collectAsState()
    val user = (session as? SessionState.Authenticated)?.user
    // 家庭兑换记录和操作弹窗不得在切换账号、家庭或角色后保留。
    key(user?.id, user?.familyId, user?.role) {
        PointsContent(onBack, session is SessionState.Authenticated, user?.role == "OWNER")
    }
}

@Composable
private fun PointsContent(onBack: () -> Unit, loggedIn: Boolean, isOwner: Boolean) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet
    var stats by remember { mutableStateOf<PointsStats?>(null) }
    var statsError by remember { mutableStateOf<String?>(null) }
    var ordersError by remember { mutableStateOf<String?>(null) }
    var checkingIn by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadingOrders by remember { mutableStateOf(false) }
    var products by remember { mutableStateOf<List<PointsProduct>>(emptyList()) }
    var orders by remember { mutableStateOf<List<PointsOrder>>(emptyList()) }
    var activeTab by remember { mutableStateOf("shop") }
    var refreshKey by remember { mutableIntStateOf(0) }

    var editorVisible by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("") }
    var points by remember { mutableStateOf("10") }
    var stock by remember { mutableStateOf("-1") }
    var perLimit by remember { mutableStateOf("1") }
    var enabled by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }

    var redeemTarget by remember { mutableStateOf<PointsProduct?>(null) }
    var redeeming by remember { mutableStateOf(false) }
    var offTarget by remember { mutableStateOf<PointsProduct?>(null) }
    var offBusy by remember { mutableStateOf(false) }
    var takingId by remember { mutableStateOf<Long?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(loggedIn, refreshKey) {
        if (!loggedIn) return@LaunchedEffect
        statsError = null
        try {
            stats = env.api.get<PointsStats>("/points/stats")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            statsError = (e as? ApiError)?.userMessage ?: "积分概览加载失败"
        }
    }

    LaunchedEffect(loggedIn, refreshKey) {
        if (!loggedIn) {
            products = emptyList()
            loadError = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        try {
            products = env.api.get<List<PointsProduct>>("/points/products")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = (e as? ApiError)?.userMessage ?: "商品加载失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(loggedIn, refreshKey, activeTab) {
        if (!loggedIn || activeTab != "orders") {
            if (!loggedIn) orders = emptyList()
            return@LaunchedEffect
        }
        loadingOrders = true
        ordersError = null
        try {
            orders = if (isOwner) {
                env.api.get<List<PointsOrder>>("/points/orders/all")
            } else {
                env.api.get<List<PointsOrder>>("/points/orders")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ordersError = (e as? ApiError)?.userMessage ?: "兑换记录加载失败"
        } finally {
            loadingOrders = false
        }
    }

    fun doCheckin() {
        val current = stats ?: return
        if (!loggedIn || checkingIn || current.checkedToday || statsError != null) return
        checkingIn = true
        scope.launch {
            try {
                val r = env.api.post<CheckinResult>("/points/checkin")
                stats = current.copy(checkedToday = true, balance = r.balance, streak = r.streak)
                toast("签到成功，获得 ${r.points} 积分（连续 ${r.streak} 天）")
                if (r.achievements.isNotEmpty()) {
                    toast("解锁 ${r.achievements.size} 个新成就")
                }
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "签到失败")
            } finally {
                checkingIn = false
            }
        }
    }

    fun openEditor(product: PointsProduct?) {
        editId = product?.id
        name = product?.name.orEmpty()
        icon = product?.icon.orEmpty()
        points = (product?.points ?: 10).toString()
        stock = (product?.stock ?: -1).toString()
        perLimit = (product?.perLimit ?: 1).toString()
        enabled = product?.enabled != 0
        editorVisible = true
    }

    fun saveProduct() {
        if (!isOwner || saving) return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            toast("请填写商品名")
            return
        }
        val pointsValue = points.toIntOrNull()?.takeIf { it > 0 } ?: return toast("积分须为正整数")
        val stockValue = stock.toIntOrNull()?.takeIf { it >= -1 } ?: return toast("库存须为 -1 或非负整数")
        val perLimitValue = perLimit.toIntOrNull()?.takeIf { it >= 0 } ?: return toast("每人限兑须为非负整数")
        saving = true
        scope.launch {
            try {
                val payload = PointsProductPayload(
                    name = cleanName,
                    icon = icon.trim().ifBlank { null },
                    points = pointsValue,
                    stock = stockValue,
                    perLimit = perLimitValue,
                    enabled = if (enabled) 1 else 0,
                )
                if (editId != null) {
                    env.api.put<Unit, PointsProductPayload>("/points/products/${editId}", payload)
                } else {
                    env.api.post<Unit, PointsProductPayload>("/points/products", payload)
                }
                toast("保存成功")
                editorVisible = false
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun doRedeem() {
        val target = redeemTarget ?: return
        if (!loggedIn || redeeming || target.soldOut) return
        redeeming = true
        scope.launch {
            try {
                env.api.post<Unit>("/points/products/${target.id}/redeem")
                toast("兑换成功，快去使用吧")
                redeemTarget = null
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "兑换失败")
            } finally {
                redeeming = false
            }
        }
    }

    fun doOff() {
        val target = offTarget ?: return
        if (!isOwner || offBusy) return
        offBusy = true
        scope.launch {
            try {
                env.api.delete<Unit>("/points/products/${target.id}")
                toast("已下架")
                offTarget = null
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "下架失败")
            } finally {
                offBusy = false
            }
        }
    }

    fun markTaken(order: PointsOrder) {
        if (!isOwner || takingId != null || order.status != "PENDING") return
        takingId = order.id
        scope.launch {
            try {
                env.api.put<Unit>("/points/orders/${order.id}/taken")
                orders = orders.map { if (it.id == order.id) it.copy(status = "REDEEMED") else it }
                toast("已核销")
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "核销失败")
            } finally {
                takingId = null
            }
        }
    }

    EpScaffold(
        title = "积分商城",
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        if (loggedIn) {
            val current = stats
            when {
                statsError != null -> ErrorState(message = statsError.orEmpty(), onRetry = { refreshKey++ })
                current != null -> CheckinCard(
                    stats = current,
                    checkingIn = checkingIn,
                    iconOnlyButton = !isTablet,
                    onCheckin = ::doCheckin,
                )
                else -> LoadingState()
            }
        }

        EpTabs(
            tabs = listOf(
                "shop" to "积分商城",
                "orders" to if (isOwner) "家庭兑换记录" else "我的兑换",
            ),
            selected = activeTab,
            onSelect = { activeTab = it },
        )

        if (activeTab == "shop") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpTabletToolbarActions(
                    title = "积分商城",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = { refreshKey++ },
                )
                Spacer(Modifier.weight(1f))
                ToolbarRight {
                    if (isOwner) {
                        EpButton(
                            text = "上架商品",
                            onClick = { openEditor(null) },
                            kind = EpButtonKind.Primary,
                        )
                    }
                }
            }

            when {
                !loggedIn -> EmptyState("登录后即可使用积分商城")
                loading && products.isEmpty() -> LoadingState()
                loadError != null && products.isEmpty() -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ErrorState(message = loadError.orEmpty(), onRetry = { refreshKey++ })
                }
                products.isEmpty() -> EmptyState("还没有商品，家长快去上架吧")
                else -> {
                    val card: @Composable (PointsProduct) -> Unit = { product ->
                        ProductCard(
                            product = product,
                            owner = isOwner,
                            onRedeem = { redeemTarget = product },
                            onEdit = { openEditor(product) },
                            onOff = { offTarget = product },
                        )
                    }
                    EpAdaptiveGrid(
                        items = products,
                        minCellWidth = 180.dp,
                        spacing = 16.dp,
                        fixedColumns = if (LocalConfiguration.current.screenWidthDp <= 768) 2 else null,
                    ) { card(it) }
                }
            }
        } else {
            when {
                !loggedIn -> EmptyState("登录后即可使用积分商城")
                loadingOrders && orders.isEmpty() -> LoadingState()
                ordersError != null -> ErrorState(message = ordersError.orEmpty(), onRetry = { refreshKey++ })
                orders.isEmpty() -> EmptyState("还没有兑换记录")
                else -> {
                    val table: @Composable () -> Unit = {
                        EpTable(
                            headers = buildList {
                                add("商品名" to 1.6f)
                                if (isOwner) add("兑换人" to 1f)
                                add("消耗积分" to 1f)
                                add("时间" to 1.7f)
                                add("状态" to 1f)
                                if (isOwner) add("操作" to 0.8f)
                            },
                            rowCount = orders.size,
                        ) { index ->
                            val order = orders[index]
                            Text(
                                text = order.productName,
                                color = palette.text,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.6f).padding(end = 6.dp),
                            )
                            if (isOwner) {
                                Text(
                                    text = order.nickname.orEmpty(),
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                                )
                            }
                            Text(
                                text = order.pointsSpent.toString(),
                                color = palette.text,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f).padding(end = 6.dp),
                            )
                            Text(
                                text = order.createdAt?.replace('T', ' ')?.take(16).orEmpty(),
                                color = palette.text,
                                fontSize = 13.sp,
                                maxLines = 1,
                                modifier = Modifier.weight(1.7f).padding(end = 6.dp),
                            )
                            Box(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                EpTag(
                                    text = if (order.status == "REDEEMED") "已核销" else "待核销",
                                    kind = if (order.status == "REDEEMED") EpTagKind.Success else EpTagKind.Warning,
                                )
                            }
                            if (isOwner) {
                                Box(modifier = Modifier.weight(0.8f)) {
                                    if (order.status == "PENDING") {
                                        EpButton(
                                            text = "核销",
                                            onClick = { markTaken(order) },
                                            kind = EpButtonKind.Success,
                                            small = true,
                                            enabled = takingId == null,
                                            loading = takingId == order.id,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val minWidth = if (isOwner) 700.dp else 520.dp
                        if (maxWidth < minWidth) {
                            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                Box(Modifier.width(minWidth)) { table() }
                            }
                        } else {
                            table()
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (editorVisible) {
        EpDialog(
            title = if (editId != null) "编辑商品" else "上架商品",
            onDismiss = { if (!saving) editorVisible = false },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { editorVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !saving,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { saveProduct() },
                    kind = EpButtonKind.Primary,
                    enabled = !saving,
                    loading = saving,
                    dialog = true,
                )
            },
        ) {
            EpField("商品名") {
                EpInput(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "如：洗碗券、陪伴券",
                    maxLength = 50,
                    clearable = true,
                )
            }
            EpField("图标（emoji）") {
                EpInput(
                    value = icon,
                    onValueChange = { icon = it },
                    placeholder = "如 🍽️ 或留空",
                    maxLength = 4,
                    clearable = true,
                )
            }
            EpField("积分") {
                EpNumberInput(
                    value = points,
                    onValueChange = { points = it },
                    min = 1,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    EpField("库存（-1 不限量）") {
                        EpNumberInput(
                            value = stock,
                            onValueChange = { stock = it },
                            min = -1,
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    EpField("每人限兑（0 不限）") {
                        EpNumberInput(
                            value = perLimit,
                            onValueChange = { perLimit = it },
                            min = 0,
                        )
                    }
                }
            }
            EpField("上架状态") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IhomySwitch(checked = enabled, onCheckedChange = { enabled = it })
                    Text(
                        text = if (enabled) "上架" else "下架",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }

    val toRedeem = redeemTarget
    if (toRedeem != null) {
        EpConfirmDialog(
            title = "兑换确认",
            message = "确定用 ${toRedeem.points} 积分兑换「${toRedeem.name}」吗？",
            onDismiss = { if (!redeeming) redeemTarget = null },
            onConfirm = { doRedeem() },
            busy = redeeming,
        )
    }

    val toOff = offTarget
    if (toOff != null) {
        EpConfirmDialog(
            title = "下架确认",
            message = "确定下架「${toOff.name}」吗？",
            onDismiss = { if (!offBusy) offTarget = null },
            onConfirm = { doOff() },
            busy = offBusy,
        )
    }
}

@Composable
private fun CheckinCard(
    stats: PointsStats,
    checkingIn: Boolean,
    iconOnlyButton: Boolean,
    onCheckin: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val active = !stats.checkedToday && !checkingIn
    val buttonBg = if (stats.checkedToday) {
        palette.line
    } else {
        palette.brand
    }
    val buttonFg = if (stats.checkedToday) palette.text3 else palette.brandText
    EpCard(
        padding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
        radius = 12.dp,
        modifier = Modifier.padding(bottom = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(if (iconOnlyButton) 12.dp else 28.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = stats.balance.toString(),
                        color = palette.text,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 36.sp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "我的积分",
                        color = palette.text.copy(alpha = 0.9f),
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Text(
                    text = "连续签到 ${stats.streak} 天",
                    color = palette.text.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(buttonBg, RoundedCornerShape(20.dp))
                    .then(
                        if (active) {
                            Modifier.epClickable(onClick = onCheckin)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = if (iconOnlyButton) 14.dp else 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (checkingIn) {
                    Text(text = "签到中…", color = buttonFg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                } else {
                    Text(
                        text = if (stats.checkedToday) "今日已签到" else "签到 +${stats.todayPoints}",
                        color = buttonFg,
                        fontSize = if (iconOnlyButton) 13.sp else 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductCard(
    product: PointsProduct,
    owner: Boolean,
    onRedeem: () -> Unit,
    onEdit: () -> Unit,
    onOff: () -> Unit,
) {
    val palette = LocalPalette.current
    EpCard(
        padding = PaddingValues(18.dp),
        radius = 12.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = product.icon?.takeIf { it.isNotBlank() } ?: "🎁",
                fontSize = 36.sp,
                lineHeight = 42.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = product.name,
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
            Text(
                text = "${product.points} 积分",
                color = palette.warning,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (product.perLimit > 0) {
                Text(
                    text = "已兑 ${product.redeemedCount}/${product.perLimit} 次",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (product.enabled != 1) {
                Text(
                    text = "已下架",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                EpButton(
                    text = "兑换",
                    onClick = onRedeem,
                    kind = EpButtonKind.Primary,
                    small = true,
                    enabled = product.enabled == 1 && !product.soldOut,
                )
                if (owner) {
                    EpIconAction(EpGlyph.Edit, "编辑", onEdit)
                    EpButton(
                        text = "下架",
                        onClick = onOff,
                        kind = EpButtonKind.DangerText,
                        small = true,
                    )
                }
            }
        }
    }
}
