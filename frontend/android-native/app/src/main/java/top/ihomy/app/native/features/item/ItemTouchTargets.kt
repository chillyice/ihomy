package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.*
import kotlin.math.hypot
import kotlin.math.min

internal data class PlanTouchTarget(
    val roomId: Long,
    val index: Int,
    val point: Pt,
    val vertex: Boolean,
    val label: String,
    val distance: Float,
)

/** 同一个共墙端点在绘制时只吸附一次。选择墙边或端点时保留两个房间以便指定修改对象。 */
internal fun nearPlanTargets(
    origin: Pt,
    rooms: List<Room>,
    polys: Map<Long, List<Pt>>,
    radius: Float,
    selecting: Boolean,
): List<PlanTouchTarget> {
    val corners = mutableListOf<PlanTouchTarget>()
    val edges = mutableListOf<PlanTouchTarget>()
    for (r in rooms) {
        val shape = polys[r.id] ?: continue
        if (shape.size < 3) continue
        for (i in shape.indices) {
            val a = shape[i]
            val distance = hypot(origin.x - a.x, origin.y - a.y)
            if (distance < radius) {
                corners.add(PlanTouchTarget(r.id, i, a, true, "${r.name} · 拐角 ${i+1}", distance))
            }
            if (corners.isNotEmpty()) continue
            val hit = projectToSegment(origin, a, shape[(i+1)%shape.size])
            if (hit.dist < radius) {
                edges.add(PlanTouchTarget(r.id, i, hit.point, false, "${r.name} · 墙边 ${i+1}", hit.dist))
            }
        }
    }
    val ordered = corners.ifEmpty { edges }.sortedBy { it.distance }
    if (selecting) return ordered
    val unique = mutableListOf<PlanTouchTarget>()
    for (option in ordered) if (unique.none { samePt(it.point, option.point, .001f) }) unique.add(option)
    return unique
}

internal data class PlanTouchRequest(
    val origin: Pt, val radius: Float, val targets: List<PlanTouchTarget>,
    val drawing: Boolean, val accept: (PlanTouchTarget?) -> Unit,
)

@Composable
internal fun PlanTouchPicker(
    request: PlanTouchRequest, polys: Map<Long, List<Pt>>, dismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    fun choose(target: PlanTouchTarget?) {
        dismiss()
        request.accept(target)
    }
    val points = request.targets.map { it.point }.distinct()
    EpDialog(title = if (request.drawing) "选择吸附点" else "选择要编辑的墙边或拐角",
        width = 400.dp, onDismiss = dismiss) {
        Canvas(Modifier.fillMaxWidth().height(152.dp).clip(RoundedCornerShape(12.dp)).background(palette.card2)) {
            val scale = min(size.width,size.height) * .36f / request.radius
            fun projected(p: Pt) = Offset(
                center.x + (p.x-request.origin.x) * scale,
                center.y + (p.y-request.origin.y) * scale,
            )
            for (poly in polys.values) for (i in poly.indices) {
                drawLine(palette.text2, projected(poly[i]), projected(poly[(i+1)%poly.size]), 1.5.dp.toPx())
            }
            val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.brandText.toArgb()
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = 11.sp.toPx()
                isFakeBoldText = true
            }
            drawCircle(palette.text, radius = 3.dp.toPx(), center = center)
            points.forEachIndexed { index, p ->
                val at = projected(p)
                drawCircle(palette.card, 12.dp.toPx(), at)
                drawCircle(palette.brand, 10.dp.toPx(), at)
                drawContext.canvas.nativeCanvas.drawText((index+1).toString(), at.x,
                    at.y-(ink.ascent()+ink.descent())/2, ink)
            }
        }
        PlanNote(if (request.drawing) "放大查看附近墙边，选择后继续画。" else "同一处可能属于两个房间，请按名称选择。")
        for (target in request.targets) {
            EpButton("${points.indexOf(target.point)+1} · ${target.label}", { choose(target) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 3.dp))
        }
        if (request.drawing) EpButton("保留点按位置，不吸附", { choose(null) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
    }
}
