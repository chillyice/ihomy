package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.core.design.*
import top.ihomy.app.nativeclient.core.net.ApiError
import kotlin.math.*

@Serializable
internal data class PlanOpening(
    val edge: Int, val type: String, val offset: Double, val width: Double,
    val sill: Double, val height: Double, val swing: Int,
)

@Serializable
internal data class PlanRoomFinish(
    val floor: String, val height: Double?, val openings: List<PlanOpening>, val review: Boolean? = null,
) {
    val tone get() = when (floor) {
        "tile" -> Color(0xFFE6D9C6)
        "stone" -> Color(0xFFCECFCA)
        "linen" -> Color(0xFFD7D1B3)
        "walnut" -> Color(0xFFBD906E)
        else -> Color(0xFFE2BC94)
    }

    // 房名与尺寸不能盖住门扇。使用与 planOpenings 相同的起点和有向法线。
    fun doorBlocks(poly: List<Pt>, scale: Float): List<Furniture> {
        if (review == true || poly.size < 3 || !(scale > 0) || openings.isEmpty()) return emptyList()
        return openings.mapNotNull { o ->
            if (o.type != "door" || o.edge !in poly.indices) return@mapNotNull null
            val a = poly[o.edge]
            val b = poly[(o.edge + 1) % poly.size]
            val length = hypot(b.x - a.x, b.y - a.y)
            if (length <= 0f || o.width <= 0 || o.offset < 0 || (o.offset + o.width) * scale > length + .02f)
                return@mapNotNull null
            val ux = (b.x - a.x) / length
            val uy = (b.y - a.y) / length
            val x = a.x + ux * o.offset * scale
            val y = a.y + uy * o.offset * scale
            val along = o.width * scale
            val turn = along * o.swing
            Furniture(
                x = x + min(0.0, ux * along) + min(0.0, -uy * turn),
                y = y + min(0.0, uy * along) + min(0.0, ux * turn),
                w = (abs(ux) + abs(uy)) * along,
                h = (abs(uy) + abs(ux)) * along,
            )
        }
    }

    fun valid(poly: List<Pt>, scale: Double): Boolean {
        val top = height ?: 2.7
        if (top !in 1.0..12.0 || openings.size > 64 || scale <= 0.0) return false
        for ((i,o) in openings.withIndex()) {
            if (o.edge !in poly.indices || o.type !in listOf("door","window","open") ||
                o.width !in .1..50.0 || o.offset !in 0.0..1000.0 || o.sill !in 0.0..10.0 ||
                o.height !in .1..12.0 || o.height + o.sill > top + 1e-6 ||
                (o.type != "window" && o.sill != 0.0) || abs(o.swing) != 1) return false
            val a = poly[o.edge]
            val b = poly[(o.edge+1)%poly.size]
            if (o.offset + o.width > hypot((a.x-b.x).toDouble(),(a.y-b.y).toDouble()) / scale + 1e-6) return false
            if ((0 until i).any { j ->
                val t = openings[j]
                t.edge == o.edge && o.offset < t.offset+t.width-1e-6 && t.offset < o.offset+o.width-1e-6
            }) return false
        }
        return true
    }
}

internal fun Room.finish(): PlanRoomFinish {
    if (!design.isNullOrBlank()) try { return itemJson.decodeFromString<PlanRoomFinish>(design) }
    catch (_: IllegalArgumentException) { /* 历史残缺数据不画门窗 */ }
    return PlanRoomFinish("wood",null, emptyList())
}

private val finishNames = listOf("原木","瓷砖","胡桃木","石材","亚麻")
private val finishKeys = listOf("wood","tile","walnut","stone","linen")
private val openingNames = listOf("门","窗","通道")
private val openingKeys = listOf("door","window","open")

@Composable
internal fun RoomFinishDialog(room: Room, scale: Double, close: () -> Unit, saved: () -> Unit) {
    val commands = LocalItemCommands.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val initial = remember(room) { room.finish() }
    val expected = remember(room) { commands.snapshot() }
    val poly = remember(room) { parsePoly(room.geometry) }
    var material by remember { mutableStateOf(initial.floor) }
    var wallHeight by remember { mutableStateOf((initial.height ?: 2.7).toString()) }
    var openings by remember { mutableStateOf(initial.openings) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(-1) }
    var edge by remember { mutableIntStateOf(0) }
    var type by remember { mutableIntStateOf(0) }
    var offset by remember { mutableStateOf("0.3") }
    var width by remember { mutableStateOf("0.9") }
    var height by remember { mutableStateOf("2.1") }
    var sill by remember { mutableStateOf("0.9") }
    var reverse by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    fun number(value: String) = value.trim().replace(',','.').toDoubleOrNull() ?: Double.NaN
    fun select(i: Int) {
        selected = i
        val row = openings.getOrNull(i)
        edge = row?.edge?.takeIf { it in poly.indices } ?: 0
        type = openingKeys.indexOf(row?.type).coerceAtLeast(0)
        offset = (row?.offset ?: .3).toString()
        width = (row?.width ?: .9).toString()
        height = (row?.height ?: 2.1).toString()
        sill = (row?.sill?.takeIf { row.type == "window" } ?: .9).toString()
        reverse = row?.swing == -1
        adding = true
    }
    val next = PlanOpening(edge, openingKeys[type], number(offset), number(width),
        if (type == 1) number(sill) else 0.0, number(height), if (reverse) -1 else 1)
    val rows = if (!adding) openings else if (selected < 0) openings + next
        else openings.toMutableList().apply { set(selected,next) }
    val finish = PlanRoomFinish(material,number(wallHeight),rows,false)
    val valid = finish.valid(poly,scale)
    fun save() {
        if (busy || !valid) return
        busy = true
        scope.launch {
            try {
                commands.write("/item/room/${room.id}",buildJsonObject {
                    put("design",itemJson.encodeToString(finish))
                },room.houseId,expected = expected)
                saved()
            } catch (e: ApiError) { context.itemToast(e.userMessage) }
            finally { busy = false }
        }
    }
    EpDialog(title = "${room.name} · 门窗与材质", width = 428.dp, onDismiss = { if (!busy) close() }, footer = {
        EpButton("取消",close,enabled = !busy,dialog = true)
        EpButton(if (initial.review == true) "核对并保存" else "保存",::save,kind = EpButtonKind.Primary,dialog = true,
            enabled = valid && !busy,loading = busy)
    }) {
        PlanSketch(listOf(poly), edge = if (adding) edge else null)
        if (initial.review == true) PlanNote("轮廓或比例已变化，请逐项核对原来的墙边。", true)
        if (!adding) {
            PlanOptions(finishNames,finishKeys.indexOf(material)) { material = finishKeys[it] }
            PlanNumber("墙高（米）",wallHeight) { wallHeight = it }
            for ((i,o) in openings.withIndex()) {
                Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val name = openingNames.getOrNull(openingKeys.indexOf(o.type)) ?: "开口"
                    EpButton("墙边 ${o.edge+1} · $name · ${o.width} m",{ select(i) },modifier = Modifier.weight(1f))
                    EpButton("移除",{ openings = openings.filterIndexed { idx,_ -> idx != i } })
                }
            }
            EpButton("添加门窗或通道",{ select(-1) },enabled = openings.size < 64)
        } else {
            PlanOptions(poly.indices.map { "墙边 ${it+1}" },edge) { edge = it }
            PlanOptions(openingNames,type) {
                type = it
                height = if (type == 1) "1.45" else "2.1"
            }
            PlanNumber("距墙边起点（米）",offset) { offset = it }
            PlanNumber("宽度（米）",width) { width = it }
            PlanNumber("高度（米）",height) { height = it }
            if (type == 1) PlanNumber("窗台高（米）",sill) { sill = it }
            if (type == 0) PlanOptions(listOf("正向开门","反向开门"),if (reverse) 1 else 0) { reverse = it == 1 }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpButton("放弃本项",{ adding = false })
                EpButton("保留并继续",{ openings = rows; adding = false },
                    enabled = PlanRoomFinish(material, number(wallHeight), listOf(next)).valid(poly,scale))
            }
        }
        if (!valid) PlanNote("请检查墙高和门窗尺寸，开口应在墙内且互不重叠。",true)
    }
}

internal fun DrawScope.planOpenings(finish: PlanRoomFinish, poly: List<Offset>, ppm: Float, color: Color, paper: Color) {
    for (o in finish.openings) {
        if (o.edge !in poly.indices) continue
        val a = poly[o.edge]
        val vector = poly[(o.edge+1)%poly.size] - a
        val len = vector.getDistance()
        if (len <= 0 || o.offset < 0 || (o.offset+o.width)*ppm > len+.02f) continue
        val unit = vector/len
        val normal = Offset(-unit.y,unit.x)
        val start = a + unit*(o.offset.toFloat()*ppm)
        val width = o.width.toFloat()*ppm
        val end = start + unit*width
        drawLine(paper,start,end,4.dp.toPx())
        val s = 1.3.dp.toPx()
        for (pt in listOf(start,end)) drawLine(color,pt-normal*(2*s),pt+normal*(2*s),s)
        when(o.type) {
            "window" -> for (k in listOf(-s,s)) drawLine(color,start+normal*k,end+normal*k,s)
            "door" -> {
                drawLine(color,start,start+normal*(width*o.swing),s)
                drawArc(color,atan2(unit.y,unit.x)*180f/PI.toFloat(),90f*o.swing,false,
                    topLeft = start-Offset(width,width),size = Size(width*2,width*2),style=Stroke(s*.75f))
            }
        }
    }
}
