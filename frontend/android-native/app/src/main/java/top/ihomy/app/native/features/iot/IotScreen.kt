package top.ihomy.app.nativeclient.features.iot

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.IotConfig
import top.ihomy.app.nativeclient.core.models.IotConfigPayload
import top.ihomy.app.nativeclient.core.models.IotControlPayload
import top.ihomy.app.nativeclient.core.models.IotDevice
import top.ihomy.app.nativeclient.core.models.IotDevicePayload
import top.ihomy.app.nativeclient.core.models.IotHistoryPoint
import top.ihomy.app.nativeclient.core.models.IotTestResult
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.home.formatDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private val SWITCHABLE = setOf("switch", "light", "fan", "humidifier", "input_boolean")

private fun iotDomainLabel(domain: String): String = when (domain) {
    "sensor" -> "传感器"
    "binary_sensor" -> "状态"
    "switch" -> "开关"
    "light" -> "灯"
    "climate" -> "空调"
    "cover" -> "窗帘"
    "fan" -> "风扇"
    "lock" -> "门锁"
    "humidifier" -> "加湿器"
    "number" -> "数值"
    "input_boolean" -> "开关"
    "input_number" -> "数值"
    "media_player" -> "播放器"
    else -> domain
}

private val IOT_STATE_LABELS = mapOf(
    "on" to "开",
    "off" to "关",
    "locked" to "已锁",
    "unlocked" to "已解锁",
    "open" to "已打开",
    "closed" to "已关闭",
    "opening" to "打开中",
    "closing" to "关闭中",
    "playing" to "播放中",
    "paused" to "已暂停",
    "idle" to "待机",
)

private val IOT_CLIMATE_LABELS = mapOf(
    "cool" to "制冷",
    "heat" to "制热",
    "heat_cool" to "冷暖",
    "dry" to "除湿",
    "fan_only" to "送风",
    "auto" to "自动",
    "off" to "关闭",
    "idle" to "待机",
)

private fun iotStateText(d: IotDevice): String {
    val state = d.state ?: return ""
    val order = if (d.domain == "climate") {
        listOf(IOT_CLIMATE_LABELS, IOT_STATE_LABELS)
    } else {
        listOf(IOT_STATE_LABELS, IOT_CLIMATE_LABELS)
    }
    for (map in order) {
        map[state]?.let { return it }
    }
    return state
}

private val NUMBER_PREFIX = Regex("^\\s*[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

/** 曲线取值:开关/门窗/播放状态映射成 0/1,能解析成数的直接用,解析不了的丢掉 */
internal fun iotNumOf(v: String?): Double? {
    if (v.isNullOrEmpty()) return null
    when (v) {
        "on", "open", "unlocked", "playing" -> return 1.0
        "off", "closed", "locked", "paused", "idle" -> return 0.0
    }
    return NUMBER_PREFIX.find(v)?.value?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
}

internal fun iotCanControl(device: IotDevice, authorized: Boolean): Boolean =
    authorized && device.enabled && device.controllable && device.entityId.isNotBlank()

internal fun iotVisibleDevices(devices: List<IotDevice>, keyword: String): List<IotDevice> {
    val k = keyword.trim()
    return devices.filter { d ->
        d.enabled && (k.isEmpty() || d.name.contains(k, ignoreCase = true) ||
            d.room.orEmpty().contains(k, ignoreCase = true))
    }
}

private fun iotFmtNum(n: Double): String {
    if (n.isFinite() && n == floor(n)) return n.toLong().toString()
    return String.format(Locale.US, "%.1f", n)
}

private fun iotIsEditable(d: IotDevice): Boolean =
    (d.domain == "number" || d.domain == "input_number") && iotNumOf(d.state) != null

private fun iotIsSwitchable(d: IotDevice): Boolean = d.domain in SWITCHABLE

private data class IotRoomGroup(val room: String, val items: List<IotDevice>)

private data class IotChartShape(
    val points: List<Pair<Float, Float>>,
    val lo: String,
    val hi: String,
    val from: String,
    val to: String,
)

/** 曲线几何与 Web 的 computed shape 完全一致(W=600,H=200,PAD=24) */
private fun buildIotShape(points: List<IotHistoryPoint>): IotChartShape? {
    val valid = mutableListOf<Pair<Int, Double>>()
    points.forEachIndexed { index, p ->
        val n = iotNumOf(p.v)
        if (n != null) valid.add(index to n)
    }
    if (valid.isEmpty()) return null
    val w = 600.0
    val h = 200.0
    val pad = 24.0
    val nums = valid.map { it.second }
    val lo = nums.min()
    val hi = nums.max()
    var minV = lo
    var maxV = hi
    if (minV == maxV) {
        minV -= 1
        maxV += 1
    }
    val span = max(points.size - 1, 1)
    fun x(i: Int) = pad + (i.toDouble() / span) * (w - 2 * pad)
    fun y(n: Double) = h - pad - ((n - minV) / (maxV - minV)) * (h - 2 * pad)
    return IotChartShape(
        points = valid.map { (i, n) -> x(i).toFloat() to y(n).toFloat() },
        lo = iotFmtNum(lo),
        hi = iotFmtNum(hi),
        from = formatDateTime(points.first().t.toString()),
        to = formatDateTime(points.last().t.toString()),
    )
}

/** 智能家居原生页:1:1 移植 iot/Iot.vue。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IotScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.permissions, session.isOwner) {
        IotContent(onBack)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IotContent(onBack: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet

    val authUser = env.session.currentUserSnapshot()
    val canManage = env.session.isOwner || "storage:manage" in authUser?.permissions.orEmpty()
    val canControl = env.session.isOwner || "iot:control" in authUser?.permissions.orEmpty()

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var busyIds by remember { mutableStateOf(emptySet<Long>()) }
    var keyword by remember { mutableStateOf("") }
    var devices by remember { mutableStateOf<List<IotDevice>>(emptyList()) }
    var cfg by remember { mutableStateOf(IotConfig()) }
    val metadataWrites = remember { Mutex() }
    var metadataPending by remember { mutableStateOf(0) }
    var manageVisible by remember { mutableStateOf(false) }
    var configLoading by remember { mutableStateOf(false) }

    var cfgDlgVisible by remember { mutableStateOf(false) }
    var cfgFormBaseUrl by remember { mutableStateOf("") }
    var cfgFormToken by remember { mutableStateOf("") }
    var cfgFormEnabled by remember { mutableStateOf(true) }
    var removeConfirm by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    var histVisible by remember { mutableStateOf(false) }
    var histDevice by remember { mutableStateOf<IotDevice?>(null) }
    var histHours by remember { mutableStateOf(24) }
    var histPoints by remember { mutableStateOf<List<IotHistoryPoint>>(emptyList()) }
    var histLoading by remember { mutableStateOf(false) }
    var histError by remember { mutableStateOf(false) }
    var histRefresh by remember { mutableStateOf(0) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun replaceDevice(fresh: IotDevice) {
        val idx = devices.indexOfFirst { it.id == fresh.id }
        devices = if (idx >= 0) {
            devices.toMutableList().also { it[idx] = fresh }
        } else {
            devices + fresh
        }
    }

    fun load() {
        loading = true
        loadError = false
        scope.launch {
            try {
                devices = env.api.get<List<IotDevice>>("/iot/devices")
                if (canManage) {
                    try {
                        cfg = env.api.get<IotConfig>("/iot/config")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        /* 配置读不到就按现状渲染,不打断设备列表 */
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                devices = emptyList()
                loadError = true
            } finally {
                loading = false
            }
        }
    }

    fun control(d: IotDevice, service: String, data: Map<String, JsonElement>? = null) {
        if (d.id in busyIds || loading || !iotCanControl(d, canControl)) return
        busyIds = busyIds + d.id
        scope.launch {
            try {
                val fresh = env.api.post<IotDevice, IotControlPayload>(
                    "/iot/control",
                    IotControlPayload(entityId = d.entityId, service = service, data = data),
                )
                replaceDevice(fresh)
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作没成功,再试一次")
            } finally {
                busyIds = busyIds - d.id
            }
        }
    }

    fun saveDevice(row: IotDevice, visibility: String? = null, enabled: Boolean? = null) {
        if (!canManage) return
        metadataPending++
        scope.launch {
            try {
                metadataWrites.withLock {
                    val original = devices.find { it.id == row.id } ?: return@withLock
                    if (original.name == row.name && original.room == row.room &&
                        (visibility == null || original.visibility == visibility) &&
                        (enabled == null || original.enabled == enabled)
                    ) return@withLock
                    val fresh = env.api.put<IotDevice, IotDevicePayload>(
                        "/iot/devices/${row.id}",
                        IotDevicePayload(name = row.name, room = row.room, enabled = enabled, visibility = visibility),
                    )
                    replaceDevice(fresh)
                    toast("已保存")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                metadataPending--
            }
        }
    }

    LaunchedEffect(histVisible, histDevice?.id, histHours, histRefresh) {
        if (!histVisible) return@LaunchedEffect
        val d = histDevice ?: return@LaunchedEffect
        histPoints = emptyList()
        histError = false
        histLoading = true
        try {
            histPoints = env.api.get<List<IotHistoryPoint>>(
                "/iot/history",
                mapOf("deviceId" to d.id.toString(), "hours" to histHours.toString()),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            histError = true
        }
        histLoading = false
    }

    fun openHistory(d: IotDevice) {
        histDevice = d
        histHours = 24
        histPoints = emptyList()
        histLoading = true
        histVisible = true
    }

    fun openConfig() {
        if (!canManage || configLoading || loading) return
        configLoading = true
        cfgFormToken = ""
        scope.launch {
            try {
                val v = env.api.get<IotConfig>("/iot/config")
                cfg = v
                cfgFormBaseUrl = v.baseUrl ?: ""
                cfgFormEnabled = v.enabled
                cfgDlgVisible = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast("读取接入配置失败，请重试")
            } finally {
                configLoading = false
            }
        }
    }

    val configBusy = saving || testing || removing
    fun closeConfig() {
        cfgDlgVisible = false
        cfgFormToken = ""
        cfgFormBaseUrl = ""
        removeConfirm = false
    }

    fun onSaveCfg() {
        if (configBusy || !canManage) return
        saving = true
        scope.launch {
            try {
                val updated = env.api.put<IotConfig, IotConfigPayload>(
                    "/iot/config",
                    IotConfigPayload(baseUrl = cfgFormBaseUrl, token = cfgFormToken, enabled = cfgFormEnabled),
                )
                cfg = updated
                closeConfig()
                toast("保存成功")
                load()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun onTest() {
        if (configBusy || !canManage) return
        testing = true
        scope.launch {
            try {
                val r = env.api.post<IotTestResult, IotConfigPayload>(
                    "/iot/test",
                    IotConfigPayload(baseUrl = cfgFormBaseUrl, token = cfgFormToken, enabled = cfgFormEnabled),
                )
                if (r.ok) {
                    val msg = buildString {
                        append("连接成功")
                        r.locationName?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
                        r.version?.takeIf { it.isNotBlank() }?.let { append(" (").append(it).append(")") }
                    }
                    toast(msg)
                } else {
                    toast(r.message?.takeIf { it.isNotBlank() } ?: "连接不上,再核对一下地址和令牌")
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "连接不上,再核对一下地址和令牌")
            } finally {
                testing = false
            }
        }
    }

    fun onRemoveCfg() {
        if (configBusy || !canManage) return
        removing = true
        scope.launch {
            try {
                env.api.delete<Unit>("/iot/config")
                cfg = IotConfig()
                closeConfig()
                toast("已删除")
                load()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                removing = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    val filtered = remember(devices, keyword) { iotVisibleDevices(devices, keyword) }
    val groups = remember(filtered) {
        val map = linkedMapOf<String, MutableList<IotDevice>>()
        for (d in filtered) {
            val key = d.room ?: ""
            map.getOrPut(key) { mutableListOf() }.add(d)
        }
        map.map { (room, items) -> IotRoomGroup(room, items) }
    }
    val shape = remember(histPoints) { buildIotShape(histPoints) }

    EpScaffold(
        title = "智能家居",
        onBack = onBack,
    ) {
        WebToolbar {
            ToolbarLeft {
                EpInput(
                    value = keyword,
                    onValueChange = { keyword = it },
                    modifier = if (isTablet) Modifier.width(220.dp) else Modifier.fillMaxWidth(),
                    placeholder = "搜索设备或房间",
                    minHeight = 28.dp,
                    clearable = true,
                    leading = { EpGlyphIcon(EpGlyph.Search, palette.text3, size = 14.dp) },
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = if (isTablet) Modifier else Modifier.fillMaxWidth(),
            ) {
                val idle = !loading && busyIds.isEmpty() && !configLoading && metadataPending == 0
                EpButton("刷新", onClick = { load() }, small = true, enabled = idle, loading = loading)
                if (canManage) {
                    EpButton("管理设备", onClick = { manageVisible = true }, small = true, enabled = idle && devices.isNotEmpty())
                    EpButton("接入配置", onClick = { openConfig() }, small = true, kind = EpButtonKind.Primary, enabled = idle, loading = configLoading)
                }
            }
        }

        if (loading && devices.isEmpty()) {
            LoadingState()
        } else if (loadError) {
            ErrorState("设备列表加载失败", onRetry = { load() })
        } else if (groups.isEmpty() && keyword.isBlank()) {
            val hasDevices = devices.isNotEmpty() || cfg.configured
            EpCard(
                modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
                padding = PaddingValues(horizontal = 24.dp, vertical = 56.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (hasDevices) "还没有设备" else "还没接入家里的设备",
                        color = palette.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (hasDevices) {
                            if (devices.isNotEmpty() && canManage) "可在「管理设备」中开启展示。"
                            else "接入成功后设备会陆续同步过来，稍等片刻刷新看看。"
                        } else if (canManage) {
                            "请家长在「接入配置」里填上家里的 Home Assistant 地址和令牌,设备就会自动同步过来。"
                        } else {
                            "接入配置由家长负责,可以先问问家长。"
                        },
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp, bottom = 18.dp).widthIn(max = 460.dp),
                    )
                    if (canManage) {
                        EpButton("接入配置", onClick = { openConfig() }, kind = EpButtonKind.Primary, loading = configLoading, enabled = !loading)
                    }
                }
            }
        } else if (groups.isEmpty()) {
            EmptyState("没有匹配的设备或房间")
        } else {
            if (canManage && !cfg.lastError.isNullOrBlank()) {
                val bannerShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(bannerShape)
                        .background(palette.card, bannerShape)
                        .border(1.dp, palette.border, bannerShape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "最近一次同步出了点问题:${cfg.lastError}",
                        color = palette.warning,
                        fontSize = 13.sp,
                    )
                }
            }
            groups.forEach { group ->
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        SectionLabel(group.room.ifBlank { "未分组" })
                        Text(
                            text = group.items.size.toString(),
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    EpAdaptiveGrid(
                        items = group.items,
                        minCellWidth = if (isTablet) 210.dp else 150.dp,
                        spacing = 12.dp,
                    ) { d ->
                        IotDeviceCard(
                            device = d,
                            busy = d.id in busyIds || loading,
                            canControl = iotCanControl(d, canControl),
                            onOpen = { openHistory(d) },
                            onControl = { service, data -> control(d, service, data) },
                        )
                    }
                }
            }
        }
    }

    if (histVisible) {
        val d = histDevice
        EpDialog(
            title = d?.name ?: "",
            onDismiss = { histVisible = false },
            width = 640.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip(
                        text = "24 小时",
                        selected = histHours == 24,
                        onClick = {
                            if (histHours != 24) {
                                histHours = 24
                            }
                        },
                    )
                    ChoiceChip(
                        text = "7 天",
                        selected = histHours == 168,
                        onClick = {
                            if (histHours != 168) {
                                histHours = 168
                            }
                        },
                    )
                }
                if (d != null) {
                    val unit = d.unit?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
                    Text(
                        text = iotStateText(d) + unit,
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (histLoading && shape == null) {
                    LoadingState()
                } else if (histError) {
                    ErrorState("历史记录加载失败", onRetry = { histRefresh++ })
                } else if (shape != null) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(shape.hi, color = palette.text2, fontSize = 12.sp)
                            Text(shape.lo, color = palette.text2, fontSize = 12.sp)
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .padding(vertical = 4.dp),
                        ) {
                            val pts = shape.points
                            if (pts.size > 1) {
                                val path = Path()
                                val sx = size.width / 600f
                                val sy = size.height / 200f
                                pts.forEachIndexed { index, (px, py) ->
                                    val cx = px * sx
                                    val cy = py * sy
                                    if (index == 0) path.moveTo(cx, cy) else path.lineTo(cx, cy)
                                }
                                drawPath(
                                    path = path,
                                    color = palette.primary,
                                    style = Stroke(
                                        width = 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                )
                            } else if (pts.size == 1) {
                                val sx = size.width / 600f
                                val sy = size.height / 200f
                                drawCircle(
                                    color = palette.primary,
                                    radius = 3.dp.toPx(),
                                    center = Offset(pts[0].first * sx, pts[0].second * sy),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(shape.from, color = palette.text2, fontSize = 12.sp)
                            Text(shape.to, color = palette.text2, fontSize = 12.sp)
                        }
                    }
                } else {
                    EmptyState("这段时间还没有记录")
                }
            }
        }
    }

    if (manageVisible) {
        val drafts = remember { mutableStateMapOf<Long, IotDevice>() }
        EpDialog(
            title = "管理设备",
            onDismiss = {
                if (metadataPending == 0) {
                    drafts.values.forEach { saveDevice(it) }
                    manageVisible = false
                }
            },
            width = 680.dp,
        ) {
            Text(
                text = "改名和分组只影响这里怎么显示,不影响设备本身;「仅家长」的设备只有家长能看到。",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 570.dp
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    devices.forEach { original ->
                        key(original.id) {
                            val row = drafts[original.id] ?: original
                            EpCard(Modifier.fillMaxWidth(), padding = PaddingValues(10.dp)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = if (compact) Modifier.fillMaxWidth() else Modifier.width(270.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text("显示名", color = palette.text2, fontSize = 12.sp)
                                            EpInput(
                                                value = row.name,
                                                onValueChange = { drafts[row.id] = row.copy(name = it) },
                                                minHeight = 34.dp,
                                                onSubmit = { saveDevice(row) },
                                                onBlur = { saveDevice(row) },
                                            )
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text("所属房间", color = palette.text2, fontSize = 12.sp)
                                            EpInput(
                                                value = row.room.orEmpty(),
                                                onValueChange = { drafts[row.id] = row.copy(room = it) },
                                                placeholder = "如 客厅",
                                                minHeight = 34.dp,
                                                clearable = true,
                                                onSubmit = { saveDevice(row) },
                                                onBlur = { saveDevice(row) },
                                            )
                                        }
                                    }
                                    Column {
                                        Text("谁能看到", color = palette.text2, fontSize = 12.sp)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            ChoiceChip("家庭成员", selected = original.visibility != "PRIVATE", onClick = {
                                                if (original.visibility == "PRIVATE") saveDevice(row, visibility = "FAMILY")
                                            })
                                            ChoiceChip("仅家长", selected = original.visibility == "PRIVATE", onClick = {
                                                if (original.visibility != "PRIVATE") saveDevice(row, visibility = "PRIVATE")
                                            })
                                        }
                                    }
                                    Column {
                                        Text("展示", color = palette.text2, fontSize = 12.sp)
                                        IhomySwitch(
                                            checked = original.enabled,
                                            onCheckedChange = { v -> saveDevice(row, enabled = v) },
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

    if (cfgDlgVisible) {
        EpDialog(
            title = "接入 Home Assistant",
            onDismiss = { if (!configBusy) closeConfig() },
            width = 520.dp,
            footer = {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    if (cfg.configured) {
                        EpButton(
                            text = "移除接入",
                            onClick = { removeConfirm = true },
                            enabled = !configBusy,
                            kind = EpButtonKind.DangerText,
                            dialog = true,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        EpButton(
                            text = "取消",
                            onClick = { closeConfig() },
                            enabled = !configBusy,
                            dialog = true,
                        )
                        EpButton(
                            text = "测试连接",
                            onClick = { onTest() },
                            enabled = !configBusy,
                            dialog = true,
                            loading = testing,
                        )
                        EpButton(
                            text = "保存",
                            onClick = { onSaveCfg() },
                            enabled = !configBusy,
                            kind = EpButtonKind.Primary,
                            dialog = true,
                            loading = saving,
                        )
                    }
                }
            },
        ) {
            EpField("服务地址") {
                EpInput(
                    value = cfgFormBaseUrl,
                    enabled = !configBusy,
                    onValueChange = { cfgFormBaseUrl = it },
                    placeholder = "http://homeassistant.local:8123",
                    clearable = true,
                )
            }
            EpField("长期访问令牌") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    EpInput(
                        value = cfgFormToken,
                        enabled = !configBusy,
                        onValueChange = { cfgFormToken = it },
                        placeholder = "在 Home Assistant 个人资料页最下方创建",
                        clearable = true,
                        password = true,
                    )
                    if (cfg.hasToken) {
                        Text(
                            text = "留空会沿用已保存的令牌。",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("开始自动采集", color = palette.text, fontSize = 14.sp)
                IhomySwitch(checked = cfgFormEnabled, enabled = !configBusy, onCheckedChange = { cfgFormEnabled = it })
            }
            if (cfg.configured) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "上次同步:${cfg.lastSyncAt?.takeIf { it.isNotBlank() }?.let { formatDateTime(it) } ?: "还没同步过"}",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "已接入 ${cfg.deviceCount} 个设备",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }
            }
            if (!cfg.lastError.isNullOrBlank()) {
                Text(
                    text = "最近一次同步出了点问题:${cfg.lastError}",
                    color = palette.warning,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    if (removeConfirm) {
        EpConfirmDialog(
            title = "移除接入",
            message = "移除后同步来的设备和历史记录都会清掉,确定吗?",
            onDismiss = { if (!removing) removeConfirm = false },
            onConfirm = { onRemoveCfg() },
            busy = removing,
        )
    }
}

@Composable
private fun IotNumberField(
    value: String?,
    enabled: Boolean,
    onCommit: (Double) -> Unit,
) {
    val palette = LocalPalette.current
    var text by remember(value, enabled) { mutableStateOf(value ?: "") }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    val bg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    fun commit() {
        val n = text.trim().toDoubleOrNull()
        if (enabled && n != null && n.isFinite() && n != iotNumOf(value)) onCommit(n)
        else text = value.orEmpty()
    }
    BasicTextField(
        value = text,
        onValueChange = { next ->
            text = next.filter { it.isDigit() || it == '.' || it == '-' }
        },
        enabled = enabled,
        singleLine = true,
        modifier = Modifier
            .width(96.dp)
            .height(28.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .onFocusChanged { state ->
                val was = focused
                focused = state.isFocused
                if (was && !state.isFocused) commit()
            },
        textStyle = TextStyle(
            color = if (enabled) palette.text else palette.text3,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        ),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
        decorationBox = { inner ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                inner()
            }
        },
    )
}

@Composable
private fun IotDeviceCard(
    device: IotDevice,
    busy: Boolean,
    canControl: Boolean,
    onOpen: () -> Unit,
    onControl: (String, Map<String, JsonElement>?) -> Unit,
) {
    val palette = LocalPalette.current
    val valueOnColor = palette.primary
    val stateText = iotStateText(device)
    fun setValue(value: Double) {
        val number: JsonElement = if (value == floor(value)) {
            JsonPrimitive(value.toLong())
        } else {
            JsonPrimitive(value)
        }
        onControl("set_value", mapOf("value" to number))
    }

    EpCard(
        modifier = Modifier.fillMaxWidth().epClickable(onClick = onOpen),
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = device.name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (device.visibility == "PRIVATE") {
                EpTag(text = "仅家长", kind = EpTagKind.Warning, plain = true)
            }
            EpTag(text = iotDomainLabel(device.domain), plain = true)
        }

        Spacer(modifier = Modifier.height(8.dp))

        when {
            canControl && iotIsEditable(device) -> {
                Row(
                    modifier = Modifier.heightIn(min = 34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IotNumberField(
                        value = device.state,
                        enabled = !busy,
                        onCommit = { value -> setValue(value) },
                    )
                    if (!device.unit.isNullOrBlank()) {
                        Text(device.unit, color = palette.text2, fontSize = 12.sp)
                    }
                }
            }
            canControl && iotIsSwitchable(device) -> {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stateText,
                        color = if (device.state == "on") valueOnColor else palette.text,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 29.sp,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    IhomySwitch(
                        checked = device.state == "on",
                        onCheckedChange = { v -> onControl(if (v) "turn_on" else "turn_off", null) },
                        enabled = !busy,
                    )
                }
            }
            canControl && device.domain == "cover" -> {
                Column(
                    modifier = Modifier.heightIn(min = 34.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stateText,
                        color = palette.text,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 29.sp,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EpButton(
                            text = "打开",
                            onClick = { onControl("open_cover", null) },
                            small = true,
                            loading = busy,
                        )
                        EpButton(
                            text = "关闭",
                            onClick = { onControl("close_cover", null) },
                            small = true,
                            loading = busy,
                        )
                        if (device.state == "opening" || device.state == "closing") {
                            EpButton(
                                text = "停止",
                                onClick = { onControl("stop_cover", null) },
                                small = true,
                            )
                        }
                    }
                }
            }
            canControl && device.domain == "lock" -> {
                Column(
                    modifier = Modifier.heightIn(min = 34.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stateText,
                        color = if (device.state == "unlocked") valueOnColor else palette.text,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 29.sp,
                    )
                    Row {
                        val locked = device.state == "locked"
                        EpButton(
                            text = if (locked) "解锁" else "锁定",
                            onClick = { onControl(if (locked) "unlock" else "lock", null) },
                            small = true,
                            loading = busy,
                        )
                    }
                }
            }
            canControl && device.domain == "media_player" -> {
                Column(
                    modifier = Modifier.heightIn(min = 34.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stateText,
                        color = if (device.state == "playing") valueOnColor else palette.text,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 29.sp,
                    )
                    Row {
                        val playing = device.state == "playing"
                        EpButton(
                            text = if (playing) "暂停" else "播放",
                            onClick = { onControl(if (playing) "media_pause" else "media_play", null) },
                            small = true,
                            loading = busy,
                        )
                    }
                }
            }
            else -> {
                Row(
                    modifier = Modifier.heightIn(min = 34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stateText,
                        color = if (device.domain == "binary_sensor" && device.state == "on") valueOnColor else palette.text,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 29.sp,
                    )
                    if (!device.unit.isNullOrBlank()) {
                        Text(device.unit, color = palette.text2, fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (device.lastSeenAt.isNullOrBlank()) "" else formatDateTime(device.lastSeenAt),
            color = palette.text2,
            fontSize = 12.sp,
        )
    }
}
