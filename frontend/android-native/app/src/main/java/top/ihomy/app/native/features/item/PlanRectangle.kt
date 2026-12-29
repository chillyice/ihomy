package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.ihomy.app.nativeclient.core.design.*
import kotlin.math.*

internal data class PlanRectangle(
    val points: List<Pt>, val width: Float, val depth: Float, val fixedRight: Boolean, val fixedBottom: Boolean,
) {
    fun size(w: Float, h: Float, scale: Float, right: Boolean, bottom: Boolean): List<Pt> {
        if (w <= 0f || h <= 0f || scale <= 0f) return emptyList()
        val frame = polyBBox(points)
        val dx = if (w == width) 0f else w*scale - frame.w
        val dy = if (h == depth) 0f else h*scale - frame.h
        return points.map { p ->
            val x = if (right && p.x == frame.minX) p.x-dx else if (!right && p.x == frame.maxX) p.x+dx else p.x
            val y = if (bottom && p.y == frame.minY) p.y-dy else if (!bottom && p.y == frame.maxY) p.y+dy else p.y
            Pt(x,y)
        }
    }
}

internal fun roomRectangle(rooms: Map<Long,List<Pt>>, room: Long, scale: Float): PlanRectangle? {
    val poly = rooms[room] ?: return null
    if (poly.size != 4 || scale <= 0 || poly.map { it.x }.distinct().size != 2 ||
        poly.map { it.y }.distinct().size != 2 || badWall(poly,true) != null) return null
    val bbox = polyBBox(poly)
    val all = polyBBox(rooms.values.flatten())
    fun fixed(x: Boolean): Boolean {
        val frame = if (x) bbox.minX else bbox.minY
        var near = 0
        var far = 0
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i+1)%4]
            if ((if (x) a.x != b.x else a.y != b.y)) continue
            for ((id,other) in rooms) if (room != id) for (j in other.indices) {
                val p = other[j]
                val q = other[(j+1)%other.size]
                if (segOverlap(a,b,p,q) == null) continue
                val score = if ((samePt(a,p,.001f) && samePt(b,q,.001f)) ||
                                (samePt(a,q,.001f) && samePt(b,p,.001f))) 2 else 1
                if ((if (x) a.x else a.y) == frame) near += score else far += score
            }
        }
        return if (near != far) near > far else if (x) bbox.cx > all.cx else bbox.cy > all.cy
    }
    return PlanRectangle(poly,bbox.w/scale,bbox.h/scale,fixed(true),fixed(false))
}

@Composable
internal fun PlanRectangleDialog(
    plan: FloorPlanData, room: Room, frame: PlanRectangle, outlines: Map<Long, List<Pt>>,
    dismiss: () -> Unit, apply: (List<Pt>, Boolean) -> Unit,
) {
    val scale = plan.scale.toFloat()
    var cm by remember { mutableStateOf(false) }
    var right by remember { mutableStateOf(frame.fixedRight) }
    var bottom by remember { mutableStateOf(frame.fixedBottom) }
    var single by remember { mutableStateOf(false) }
    fun display(m: Float) = fmtMeters(m * if (cm) 100 else 1)
    var width by remember { mutableStateOf(display(frame.width)) }
    var depth by remember { mutableStateOf(display(frame.depth)) }
    fun metres(v: String,original: Float) = if (v == display(original)) original else planMetres(v,cm) ?: 0f
    val w = metres(width,frame.width)
    val h = metres(depth,frame.depth)
    val after = frame.size(w,h,scale,right,bottom)
    val preview = if (after.isNotEmpty()) planChange(outlines,room.id,after,single,normalOnly=true) else null
    val outside = plan.furnitures.filter { f ->
        val p = preview?.changes?.get(f.roomId)
        p != null && f.placed() && fitFurniture(f,outlines[f.roomId].orEmpty()) && !fitFurniture(f,p)
    }
    val allowed = preview?.valid == true && after != frame.points && outside.isEmpty()
    EpDialog(title = "${room.name} · 调整尺寸", width = 428.dp, onDismiss = dismiss, footer = {
        EpButton("取消", dismiss, dialog = true, modifier = Modifier.heightIn(min = 48.dp))
        EpButton("应用尺寸", { apply(after, single) }, kind = EpButtonKind.Primary, dialog = true,
            enabled = allowed, modifier = Modifier.heightIn(min = 48.dp))
    }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlanOptions(listOf("米", "厘米"), if (cm) 1 else 0) { i ->
                if (w > 0 && h > 0 && cm != (i == 1)) {
                    cm = !cm
                    width = display(w)
                    depth = display(h)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { PlanNumber("宽", width) { width = it } }
                Column(Modifier.weight(1f)) { PlanNumber("深", depth) { depth = it } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EpButton(if (right) "固定右边" else "固定左边", { right = !right },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                EpButton(if (bottom) "固定下边" else "固定上边", { bottom = !bottom },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp))
            }
            PlanOptions(listOf("联动完整共墙", "仅改本间"), if (single) 1 else 0) { single = it == 1 }
            if (preview?.valid == true) {
                val changes = preview.changes
                PlanSketch(changes.values.toList(), active = changes.keys.indexOf(room.id))
                for ((key, poly) in changes) {
                    val label = plan.rooms.firstOrNull { it.id == key }?.name.orEmpty()
                    fun area(p: List<Pt>) = fmtArea(polyArea(p) / (scale * scale))
                    PlanNote("$label   ${area(outlines.getValue(key))} → ${area(poly)} m²", key == room.id)
                }
                if (outside.isNotEmpty()) PlanNote("请先移动越界家具 · " + outside.joinToString("、") { it.name }, true)
                else if (preview.review.isNotEmpty() || preview.overlaps.isNotEmpty())
                    PlanNote("有部分共边、分离或重叠，应用前将再次确认。")
            } else PlanNote("请检查尺寸，避免轮廓自交或反向。", true)
        }
    }
}
