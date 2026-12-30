package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.*
import kotlin.math.*

@Composable
internal fun PlanSceneDialog(
    plan: FloorPlanData, focusId: Long?, searching: Boolean, shared: Boolean,
    onDismiss: () -> Unit, onChanged: () -> Unit, onPosition: (Long) -> Unit,
) {
    val env = LocalEnvironment.current
    val p = LocalPalette.current
    val owner = LocalLifecycleOwner.current
    var localFocus by remember(plan, focusId) { mutableStateOf<Long?>(null) }
    var finding by remember { mutableStateOf(false) }
    val target = localFocus ?: focusId
    val allow = !shared && !searching && target == null && !finding && plan.planVersion != null
    var pins by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var room by remember(plan) { mutableStateOf<Long?>(null) }
    var selected by remember(plan) { mutableStateOf<Long?>(null) }
    val returnToMap: () -> Unit = {
        localFocus?.let { onPosition(it) }
        onDismiss()
    }
    var foreground by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    val session = remember(plan, allow, env.api) { PlanDeviceSession(env.api, plan) }
    DisposableEffect(owner, session) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) foreground = true
            if (event == Lifecycle.Event.ON_STOP) { foreground = false; session.clear() }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); session.clear() }
    }
    LaunchedEffect(session, foreground, session.reload) { if (allow && foreground) session.watch(onChanged) }
    LaunchedEffect(allow, foreground) {
        if (!allow || !foreground) {
            room = null
            selected = null
            pins = false
        }
    }
    val item = plan.items.find { it.id == target }
    val spot = item?.let { itemAnchor(it, plan.furnitures, plan.rooms) }
    val model = remember(plan) { plan.sceneGeometry() }
    var night by remember { mutableStateOf(false) }
    var broken by remember(plan) { mutableStateOf(false) }
    var large by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf(0 to "") }
    val data = remember(session.snapshot.devices, allow, spot, night, pins, selected, room, locked) {
        sceneState(if (allow) session.snapshot.devices else emptyList(), spot, night, pins, selected, room, locked)
    }
    fun pick(kind: String, id: Long) {
        if (!allow || !foreground || session.working) return
        val rows = session.snapshot.devices
        if (kind == "device") {
            val device = rows.find { it.id == id } ?: return
            room = device.roomId
            selected = id
        } else if (kind == "room" && rows.any { it.roomId == id }) {
            room = if (room == id) null else id
            selected = null
        } else return
        large = false
    }
    Dialog(onDismissRequest = { if (finding) finding = false else returnToMap() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(p.card).safeDrawingPadding().padding(10.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                EpButton("返回平面", returnToMap, modifier = Modifier.heightIn(min = 48.dp))
                Text("${plan.floor}F · 实景", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(horizontal = 3.dp),maxLines = 1)
                EpButton(if (night) "日景" else "夜景", { night = !night }, modifier = Modifier.heightIn(min = 48.dp))
                if (allow) EpButton(if (large) "设备" else "全景", { large = !large }, modifier = Modifier.heightIn(min = 48.dp))
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val wide = maxWidth > 680.dp || maxWidth > maxHeight * 1.5f
                // 寻物复用控制台的位置，避免首帧期间再弹一个窗口，导致 WebView 失焦并重排。
                val split = finding || (allow && !large)
                val sceneFraction = when {
                    finding && maxHeight < 500.dp -> .32f
                    else -> .57f
                }
                val panelWidth = minOf(350.dp, maxWidth * .46f)
                val sceneSize = if (!split) Modifier.fillMaxSize()
                    else if (wide) Modifier.fillMaxHeight().width(maxWidth - panelWidth)
                    else Modifier.fillMaxWidth().fillMaxHeight(sceneFraction)
                val previewHeight = if (wide) maxHeight else maxHeight * sceneFraction
                Column(sceneSize) {
                    Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                        if (foreground && !broken) {
                            PlanSceneCanvas(model, data, action, ::pick, onFault = { broken = true }) {
                                // WebView 第一帧前先展示本层轮廓，不让初始白屏遮住寻物反馈。
                                Column(Modifier.fillMaxSize().background(p.card).padding(10.dp),
                                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (previewHeight >= 224.dp) {
                                        PlanSketch(remember(plan) { plan.rooms.map { parsePoly(it.geometry) }.filter { it.size >= 3 } })
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Text("正在生成实景…", color = p.text,
                                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                                    }
                                }
                            }
                        } else if (foreground) {
                            PlanSceneSketch(plan, spot, if (allow) session.snapshot.devices else emptyList(),
                                night, locked, pins, room, selected, action, ::pick)
                            EpButton("简化实景 · 重试", { broken = false },
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).heightIn(min = 48.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (focusId == null && !searching) {
                            EpButton(if (finding) "关闭寻物" else "本层寻物", { finding = !finding },
                                modifier = Modifier.heightIn(min = 48.dp))
                            if (localFocus != null) EpButton("清除定位", { localFocus = null }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                        if (allow && session.snapshot.devices.isNotEmpty())
                            EpButton(if (pins) "收起标记" else "设备标记", { pins = !pins }, modifier = Modifier.heightIn(min = 48.dp))
                        EpButton(if (locked) "解锁视角" else "锁定视角", { locked = !locked }, modifier = Modifier.heightIn(min = 48.dp))
                        if (!locked) for ((key, label) in listOf("flat" to "俯视／斜视","reset" to "复位","left" to "左转",
                                "right" to "右转","in" to "放大","out" to "缩小")) {
                            EpButton(label, { action = action.first + 1 to key }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                if (split) {
                    val panelSize = if (wide) Modifier.width(panelWidth).fillMaxHeight()
                        else Modifier.fillMaxWidth().fillMaxHeight(1f - sceneFraction)
                    val panel = panelSize.align(Alignment.BottomEnd)
                    if (finding) {
                        SceneFinder(plan, panel, { finding = false }) {
                            locked = false
                            localFocus = it
                            finding = false
                        }
                    } else {
                        PlanConsole(session, plan, panel, selected, room,
                            selectDevice = { selected = it }, selectRoom = { room = it; selected = null })
                    }
                }
            }
            if (target != null) {
                val place = listOfNotNull(spot?.let { a -> plan.rooms.find { it.id == a.room }?.name },
                    spot?.furniture?.let { fid -> plan.furnitures.find { it.id == fid }?.name },
                    item?.position?.takeIf { it.isNotBlank() }).joinToString(" › ")
                val level = spot?.precision ?: "暂无可用位置"
                PlanNote(listOfNotNull(item?.name, place.takeIf { it.isNotBlank() }, level).joinToString(" · "), true)
            } else if (searching) PlanNote("请在平面图选择一件物品，寻物期间已收起设备。")
            else if (shared) PlanNote("协作房屋仅显示户型。")
        }
    }
}

@Composable
private fun SceneFinder(plan: FloorPlanData, modifier: Modifier, close: () -> Unit, choose: (Long) -> Unit) {
    var keyword by remember { mutableStateOf("") }
    val rows = remember(plan, keyword) { plan.sceneItems(keyword) }
    val palette = LocalPalette.current
    Column(modifier.padding(horizontal = 6.dp).semantics { paneTitle = "本层寻物" }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${plan.floor}F · 本层寻物", color = palette.text, fontSize = 17.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            EpButton("关闭", close, modifier = Modifier.heightIn(min = 48.dp))
        }
        Spacer(Modifier.height(6.dp))
        EpInput(value = keyword, onValueChange = { keyword = it.take(100) },
            placeholder = "名称、别名、位置、柜子或房间", clearable = true, minHeight = 48.dp,
            modifier = Modifier.fillMaxWidth())
        if (rows.isEmpty()) PlanNote("本层没有匹配物品，可返回平面搜索全部房屋。")
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(rows.size, key = { rows[it].item.id }) { index ->
                val row = rows[index]
                Column(Modifier.fillMaxWidth().heightIn(min = 58.dp)
                    .epClickable { choose(row.item.id) }.padding(vertical = 8.dp)) {
                    Text(row.item.name, color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(row.path, color = palette.text2, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun PlanConsole(
    session: PlanDeviceSession, plan: FloorPlanData, modifier: Modifier,
    selected: Long?, room: Long?, selectDevice: (Long?) -> Unit, selectRoom: (Long?) -> Unit,
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val snap = session.snapshot
    var binding by remember { mutableStateOf<PlanDevice?>(null) }
    var group by remember { mutableStateOf<PlanDeviceAction?>(null) }
    val rooms = snap.devices.distinctBy { it.roomId }
    val visible = snap.devices.filter { room == null || it.roomId == room }
    val order = snap.devices.mapIndexed { i, d -> d.id to (i + 1) }.toMap()
    val lights = visible.filter { it.available && it.domain == "light" && it.controllable }
    val scenes = snap.scenes.filter { scene -> scene.ids.all { id -> visible.any { it.id == id } } }
    LaunchedEffect(snap) {
        if (group?.valid(snap) != true) group = null
        if (room != null && rooms.none { it.roomId == room }) selectRoom(null)
        if (selected != null && visible.none { it.id == selected }) selectDevice(null)
    }
    val scroll = rememberScrollState()
    LaunchedEffect(room) { scroll.scrollTo(0) }
    Column(modifier.verticalScroll(scroll).padding(horizontal = 6.dp,vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val label = when(snap.link) {
                "live" -> "实时"
                "poll" -> "定时更新"
                "offline" -> "连接中断"
                "connecting" -> "连接中"
                else -> "未连接"
            }
            Text("家庭设备 · $label", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            EpButton("刷新", session::refresh, modifier = Modifier.heightIn(min = 48.dp))
        }
        if (snap.devices.isEmpty()) PlanNote(when(snap.link) {
            "disabled" -> "请先在智能家居中设置 Home Assistant。"
            "offline" -> "连接中断，已暂停控制。"
            "connecting" -> "正在读取设备状态…"
            else -> "本层还没有关联设备。"
        })
        if (snap.online && !snap.control && snap.devices.isNotEmpty()) PlanNote("当前账号仅可查看状态。")
        if (session.notice.isNotEmpty()) PlanNote(session.notice,true)
        if (rooms.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EpButton("全层", { selectRoom(null) }, enabled = room != null,modifier = Modifier.heightIn(min = 48.dp))
            for ((i, d) in rooms.withIndex()) EpButton("${i+1} · ${d.room.orEmpty()}", {
                selectRoom(d.roomId)
            }, enabled = room != d.roomId,modifier = Modifier.heightIn(min = 48.dp))
        }
        if (snap.control && (scenes.isNotEmpty() || lights.size > 1)) Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (lights.size > 1) for (value in listOf(true, false)) {
                val action = PlanDeviceAction(lights, turnOn = value)
                EpButton(action.title, { group = action }, enabled = snap.online && !session.working,modifier = Modifier.heightIn(min = 48.dp))
            }
            for (scene in scenes) EpButton(scene.name, {
                group = PlanDeviceAction(visible.filter { it.id in scene.ids }, scene)
            }, enabled = snap.online && !session.working,modifier = Modifier.heightIn(min = 48.dp))
        }
        for (d in visible) key(d.id, d.anchorVersion) {
            val enabled = !session.blocked(d)
            val focused = selected == d.id
            val corner = RoundedCornerShape(14.dp)
            Column(Modifier.background(if (focused) p.brand.copy(alpha=.09f) else p.card, corner)
                .border(1.dp, if (focused) p.brand else p.border, corner).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).heightIn(min = 48.dp).epClickable {
                        selectDevice(if (selected == d.id) null else d.id)
                    }) {
                        Text("${order[d.id]} · ${d.name}" + if (selected == d.id) "  ▴" else "  ▾", fontSize = 16.sp, color = p.text)
                        Text(listOfNotNull(d.room,d.caption).joinToString(" · "), fontSize = 14.sp,
                            color = if (d.lit) p.brand else p.text2)
                    }
                    if (snap.control && d.controllable) {
                        EpButton(if (d.lit) "关闭" else "开启", { scope.launch { session.command(d,d.power) } },
                            enabled = enabled, modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
                session.receipt(d.id)?.let { PlanNote(it,true) }
                if (selected == d.id) {
                    if (snap.control && d.controllable) PlanDeviceOptions(d, enabled) { method, attrs ->
                        scope.launch { session.command(d,method,attrs) }
                    }
                    if (snap.manage) EpButton("调整位置", { binding = d }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        if (snap.manage && snap.choices.isNotEmpty()) {
            PlanNote("关联设备 · 已绑定设备可重新定位",true)
            for (d in snap.choices) EpButton(d.name + when {
                d.review -> " · 需核对"
                d.roomId != null -> " · 已绑定"
                else -> ""
            }, { binding = snap.devices.find { it.id == d.id } ?: d },
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).heightIn(min = 48.dp))
        }
    }
    group?.takeIf { it.valid(snap) }?.let { g ->
        EpDialog(title = g.title, onDismiss = { group = null }, width = 392.dp) {
            PlanNote("将影响 ${g.rows.size} 台设备")
            Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                for (d in g.rows) PlanNote(listOfNotNull(d.room, d.name, d.caption).joinToString(" · "))
            }
            if (g.scene != null) PlanNote("场景执行后将逐台回读。请核对设备是否达到预期。")
            EpButton("确认执行", { group = null; scope.launch { session.run(g) } }, enabled = !session.working, modifier = Modifier.heightIn(min = 48.dp))
        }
    }
    binding?.let { d ->
        val fresh = snap.choices.find { d.id == it.id && d.anchorVersion == it.anchorVersion }
        if (snap.manage && fresh != null) PlanBindDialog(plan, d.copy(houseId = fresh.houseId), session) {
            binding = null
        }
        else LaunchedEffect(d) { binding = null }
    }
}

@Composable
private fun PlanDeviceOptions(d: PlanDevice, enabled: Boolean, run: (String,JsonObject) -> Unit) {
    @Composable fun field(label: String, current: Double, low: Double, high: Double, step: Double, send: (Double) -> Unit) {
        if (low >= high || step <= 0) return
        var value by remember(current) { mutableFloatStateOf(current.toFloat()) }
        PlanNote("$label · ${round(value * 10) / 10f}")
        Slider(value = value, onValueChange = { value = it }, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label },
            valueRange = low.toFloat()..high.toFloat(), onValueChangeFinished = {
                send((low + round((value-low)/step)*step).coerceIn(low,high))
            })
    }
    when (d.domain) {
        "light" -> if (d.number("brightness") != null || d.modes("supported_color_modes").any { it != "onoff" }) {
            field("亮度 %", (d.number("brightness") ?: 255.0) * 100 / 255,1.0,100.0,1.0) {
                run("turn_on",buildJsonObject { put("brightness",(it*2.55).roundToInt()) })
            }
        }
        "cover" -> if (((d.number("supported_features")?.toInt() ?: 0) and 4) != 0)
            d.number("current_position")?.let { v ->
                field("开合 %", v,0.0,100.0,1.0) { run("set_cover_position",buildJsonObject { put("position",it.toInt()) }) }
            }
        "climate" -> {
            val modes = d.modes("hvac_modes")
            if (enabled && modes.isNotEmpty()) PlanOptions(modes, modes.indexOf(d.state)) { i ->
                run("set_hvac_mode",buildJsonObject { put("hvac_mode", modes[i]) })
            }
            d.number("temperature")?.let { v ->
                field("设定温度",v,d.number("min_temp") ?: 5.0,d.number("max_temp") ?: 40.0,d.number("target_temp_step") ?: .5) {
                    run("set_temperature",buildJsonObject { put("temperature",it) })
                }
            }
        }
        "media_player" -> if (d.state == "paused" || d.state == "playing")
            EpButton(if (d.state == "playing") "暂停" else "播放", {
                run(if (d.state == "playing") "media_pause" else "media_play",JsonObject(emptyMap()))
            }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp))
    }
}

@Composable
private fun PlanBindDialog(plan: FloorPlanData, device: PlanDevice, session: PlanDeviceSession, close: () -> Unit) {
    val rooms = plan.rooms.filter { parsePoly(it.geometry).size >= 3 }
    if (rooms.isEmpty()) return
    var index by remember { mutableIntStateOf(rooms.indexOfFirst { it.id == device.roomId }.coerceAtLeast(0)) }
    val room = rooms[index]
    val poly = remember(room) { parsePoly(room.geometry) }
    val box = polyBBox(poly)
    var point by remember(room) { mutableStateOf(if (device.roomId == room.id && device.x != null && device.y != null)
        Pt(box.minX + box.w * device.x.toFloat(), box.minY + box.h * device.y.toFloat()) else null) }
    var height by remember { mutableStateOf((device.height ?: 2.3).toString()) }
    val scope = rememberCoroutineScope()
    val p = LocalPalette.current
    fun save(remove: Boolean) {
        if (!remove && point == null) return
        scope.launch { if (session.bind(device,room,if (remove) null else point,height.toDoubleOrNull() ?: 0.0)) close() }
    }
    EpDialog(title = device.name, onDismiss = close, width = 412.dp) {
        PlanOptions(rooms.mapIndexed { i,r -> "${i+1} · ${r.name}" }, index) { index = it }
        PlanNote(if (device.roomId != null) "保存后会替换原位置，请核对房间。" else "点选房间内的安装位置。")
        Canvas(Modifier.fillMaxWidth().height(166.dp).padding(10.dp)
            .semantics { contentDescription = "点选设备位置" }
            .pointerInput(room) {
                detectTapGestures { tap ->
                    val k = min(size.width/box.w,size.height/box.h)
                    val at = Pt(box.cx + (tap.x-size.width/2f)/k,box.cy + (tap.y-size.height/2f)/k)
                    point = at.takeIf { containsPoint(poly,it) }
                }
            }) {
            val k = min(size.width/box.w,size.height/box.h)
            fun project(q: Pt) = Offset(center.x+(q.x-box.cx)*k,center.y+(q.y-box.cy)*k)
            val path = Path().apply {
                poly.map(::project).forEachIndexed { i,o -> if (i == 0) moveTo(o.x,o.y) else lineTo(o.x,o.y) }
                close()
            }
            drawPath(path,p.brand.copy(alpha=.09f))
            drawPath(path,p.brand,style=Stroke(2.dp.toPx()))
            point?.let { drawCircle(p.brand,7.dp.toPx(),project(it)) }
        }
        EpButton("放到室内中心", { point = roomFocusPoint(poly) }, modifier = Modifier.heightIn(min = 48.dp))
        PlanNumber("安装高度（米）",height) { height = it }
        if (session.notice.isNotBlank()) PlanNote(session.notice)
        EpButton("保存位置", { save(false) },enabled = !session.saving && point != null &&
            height.toDoubleOrNull()?.let { it in 0.0..12.0 } == true, modifier = Modifier.heightIn(min = 48.dp))
        if (device.houseId == plan.houseId) EpButton("解除关联", { save(true) }, enabled = !session.saving, modifier = Modifier.heightIn(min = 48.dp))
    }
}
