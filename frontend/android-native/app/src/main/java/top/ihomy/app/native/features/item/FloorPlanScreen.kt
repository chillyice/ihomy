package top.ihomy.app.nativeclient.features.item

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpHeaderIconAction
import top.ihomy.app.nativeclient.core.design.EpHeaderTextAction
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private enum class FpTool(val label: String) {
    Select("选择"),
    DrawRect("绘制矩形"),
    DrawPoly("逐点描绘"),
    Cut("裁剪"),
    Glue("粘合"),
    Calibrate("标定"),
    Ruler("尺子"),
    Image("调整底图"),
}

private data class FpPlacement(val type: String? = null, val furniture: Furniture? = null)

private data class FpRoomSeed(
    val presetName: String = "",
    val presetFloor: Int = 1,
    val presetNote: String = "",
    val presetGeometry: String? = null,
    val houseId: Long? = null,
)

private data class SavedRuler(
    val id: String,
    val houseId: Long,
    val houseName: String,
    val floor: Int,
    val meters: String,
)

private data class FpPrompt(
    val title: String,
    val message: String,
    val initial: String = "",
    val keyboardType: KeyboardType = KeyboardType.Text,
    val onConfirm: (String) -> Unit,
)

private data class FpConfirm(
    val title: String = "提示",
    val message: String,
    val onConfirm: () -> Unit,
)

private data class AbsItem(val item: FloorItem, val ax: Float, val ay: Float)

private data class GlueStart(
    val roomAId: Long,
    val roomBId: Long,
    val from: Pt,
    val s: Pt,
    val t: Pt,
)

private data class FpRoomSnap(val id: Long, val geometry: String)

private data class FpFurnSnap(
    val id: Long,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val roomId: Long?,
)

/** 一次可撤销的编辑操作:房间几何与家具几何可同时记录(拖房间时家具级联平移合为一步)。 */
private data class FpHistoryEntry(
    val beforeRooms: List<FpRoomSnap> = emptyList(),
    val afterRooms: List<FpRoomSnap> = emptyList(),
    val beforeFurn: List<FpFurnSnap> = emptyList(),
    val afterFurn: List<FpFurnSnap> = emptyList(),
)

private data class FpSnapLine(val a: Pt, val b: Pt)

private data class FpPointSnapResult(
    val point: Pt,
    val label: String? = null,
    val line: FpSnapLine? = null,
)

private data class FpFurnSnapResult(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val line: FpSnapLine? = null,
    val label: String? = null,
)

private data class FpFurnResizeSnap(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val line: FpSnapLine? = null,
    val label: String? = null,
)

private data class FpAxisEdge(val value: Float, val lo: Float, val hi: Float)

private data class FpAxisSnap(val value: Float, val label: String)

private data class FpSnapTargets(
    val roomCorners: List<Pt>,
    val roomVEdges: List<FpAxisEdge>,
    val roomHEdges: List<FpAxisEdge>,
    val furnCorners: List<Pt>,
    val furnVEdges: List<FpAxisEdge>,
    val furnHEdges: List<FpAxisEdge>,
)

private class FpCanvasCallbacks(
    val onSaveRoom: (Long, List<Pt>) -> Unit,
    val onSaveRooms: (List<Pair<Long, List<Pt>>>) -> Unit,
    val onSaveRoomMove: (Long, List<Pt>, List<Furniture>) -> Unit,
    val onSaveFurniture: (Long, Float, Float, Float, Float, Long?) -> Unit,
    val onSaveImageTransform: (ImageTransform) -> Unit,
    val onSaveRulers: (List<PlanRuler>) -> Unit,
    val onDeleteRuler: (PlanRuler) -> Unit,
    val onCreateRoom: (List<Pt>) -> Unit,
    val onCutRoom: (Long, BoundaryHit, BoundaryHit) -> Unit,
    val onGlueRooms: (Long, Long) -> Unit,
    val onCalibrate: (Float) -> Unit,
    val onEditEdge: (Long, Int) -> Unit,
    val onRenameRoom: (Long) -> Unit,
    val onRenameFurniture: (Long) -> Unit,
    val onSelectFurniture: (Long?) -> Unit,
    val onEditFurnitureItems: (Long) -> Unit,
    val onPlace: (Pt, Long?) -> Unit,
    val onToast: (String) -> Unit,
)

private data class FpCanvasData(
    val edit: Boolean,
    val tool: FpTool,
    val rooms: List<Room>,
    val furnitures: List<Furniture>,
    val items: List<FloorItem>,
    val imageUrl: String?,
    val scale: Double,
    val imgSize: IntSize?,
    val imgLocal: ImageTransform,
    val rulers: List<PlanRuler>,
    val highlightIds: Set<Long>,
    val selectedFurnitureId: Long?,
    val placement: FpPlacement?,
    val floorDesigned: Boolean,
)

private fun fpErrorText(e: Exception, fallback: String): String =
    (e as? ApiError)?.userMessage?.takeIf { it.isNotBlank() } ?: fallback

private fun houseDisplayName(h: House): String =
    if (h.shared) "${h.name} · 共享自 ${h.ownerFamilyName ?: "-"}" else h.name

private fun toolHintOf(tool: FpTool): String = when (tool) {
    FpTool.DrawRect, FpTool.DrawPoly -> "拖拽拉矩形，或逐点描绘（双击闭合）"
    FpTool.Cut -> "在房间边或顶点上下刀,再点击另一条边或顶点(自动吸附),沿连线把房间拆成两个(连线不能穿过顶点或跨出房间)"
    FpTool.Glue -> "两个房间的边贴合后,点贴合边或其端点,再点共享段上任意处,把两个房间合并成一个"
    FpTool.Calibrate -> "在底图上点两个点(如已知长度的墙),输入两点间真实距离(米),自动换算画布比例尺,面积与边长更准确"
    FpTool.Ruler -> "点两点测量距离（自动吸附房间边角与家具），可连续测多次，结果以米显示"
    FpTool.Image -> "拖动底图移动位置，拖四角等比缩放，把底图尺寸与画好的房间对齐（底图分辨率和画布比例尺往往不一致）"
    FpTool.Select -> "拖动房间/家具移动，拖房间顶点或边中点改形状，点选家具后拖四角/边中点缩放；双击家具管理物品"
}

private fun fmtRulerM(px: Float, scale: Double): String {
    val m = px / (if (scale != 0.0) scale.toFloat() else 100f)
    return if (m >= 100f) String.format(Locale.US, "%.0f", m) else String.format(Locale.US, "%.2f", m)
}

private fun edgeLenM(scale: Double, a: Pt, b: Pt): String {
    val px = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
    return fmtRulerM(px, scale)
}

private fun relOrHalf(v: Double?): Float = ((v ?: 0.0).takeIf { it != 0.0 } ?: 0.5).toFloat()

private fun absoluteItem(it: FloorItem, furnitures: List<Furniture>, rooms: List<Room>): AbsItem {
    val f = it.furnitureId?.let { fid -> furnitures.firstOrNull { it.id == fid } }
    if (f != null && f.placed()) {
        return AbsItem(it, f.fx() + relOrHalf(it.relX) * f.fw(), f.fy() + relOrHalf(it.relY) * f.fh())
    }
    val rid = it.roomId
    if (rid != null) {
        val room = rooms.firstOrNull { it.id == rid }
        if (room != null) {
            val poly = parsePoly(room.geometry)
            if (poly.size >= 3) {
                val bb = polyBBox(poly)
                return AbsItem(it, bb.minX + relOrHalf(it.relX) * bb.w, bb.minY + relOrHalf(it.relY) * bb.h)
            }
        }
    }
    return AbsItem(it, 0f, 0f)
}

private fun posInPoly(p: Pt, poly: List<Pt>): Boolean =
    if (poly.size < 3) false else pointInPoly(p, poly)

private fun roomIdAt(p: Pt, rooms: List<Room>, polys: Map<Long, List<Pt>>): Long? {
    for (room in rooms.asReversed()) {
        val poly = polys[room.id] ?: parsePoly(room.geometry)
        if (poly.size >= 3 && pointInPoly(p, poly)) return room.id
    }
    return null
}

private fun furnitureAtPoint(p: Pt, furnitures: List<Furniture>): Furniture? {
    for (f in furnitures.asReversed()) {
        if (!f.placed()) continue
        if (p.x >= f.fx() && p.x <= f.fx() + f.fw() && p.y >= f.fy() && p.y <= f.fy() + f.fh()) return f
    }
    return null
}

private fun findGlueStart(hit: BoundaryHit, rooms: List<Room>, polys: Map<Long, List<Pt>>): GlueStart? {
    val roomA = rooms.firstOrNull { it.id == hit.roomId } ?: return null
    val polyA = polys[roomA.id] ?: return null
    if (polyA.size < 3) return null
    val n = polyA.size
    val edges = if (hit.kind == "vertex") listOf((hit.index - 1 + n) % n, hit.index) else listOf(hit.index)
    for (i in edges) {
        val a1 = polyA[i]
        val a2 = polyA[(i + 1) % n]
        for (roomB in rooms) {
            if (roomB.id == roomA.id) continue
            val polyB = polys[roomB.id] ?: continue
            if (polyB.size < 3) continue
            for (j in polyB.indices) {
                val b1 = polyB[j]
                val b2 = polyB[(j + 1) % polyB.size]
                val ov = segOverlap(a1, a2, b1, b2) ?: continue
                return GlueStart(roomA.id, roomB.id, hit.point, ov.s, ov.t)
            }
        }
    }
    return null
}

private fun fpSnapMeasureInfo(
    p: Pt,
    rooms: List<Room>,
    furnitures: List<Furniture>,
    polys: Map<Long, List<Pt>>,
    th: Float,
): FpPointSnapResult {
    detectBoundary(rooms, p, th, polys = polys)?.let { hit ->
        val label = if (hit.kind == "vertex") "房间顶点" else "房间边线"
        return FpPointSnapResult(hit.point, label, FpSnapLine(p, hit.point))
    }
    var best: Pt? = null
    var bd = th
    for (f in furnitures) {
        if (!f.placed()) continue
        for (c in rectCorners(f)) {
            val d = hypot((p.x - c.x).toDouble(), (p.y - c.y).toDouble()).toFloat()
            if (d <= bd) {
                bd = d
                best = c
            }
        }
    }
    if (best != null) return FpPointSnapResult(best, "家具角点", FpSnapLine(p, best))
    return FpPointSnapResult(p)
}

private fun fpNearestVertex(
    p: Pt,
    rooms: List<Room>,
    polys: Map<Long, List<Pt>>,
    excludeRoomIds: Set<Long>,
    excludeVerts: Set<Pair<Long, Int>>,
    th: Float,
): Pt? {
    var best: Pt? = null
    var bd = th
    for (r in rooms) {
        if (r.id in excludeRoomIds) continue
        val poly = polys[r.id] ?: continue
        for ((i, v) in poly.withIndex()) {
            if ((r.id to i) in excludeVerts) continue
            val d = hypot((p.x - v.x).toDouble(), (p.y - v.y).toDouble()).toFloat()
            if (d < bd) {
                bd = d
                best = v
            }
        }
    }
    return best
}

/** 顶点邻边轴对齐吸附:贴近 prev/next 的 x/y 时对齐,辅助调成直角。 */
private fun fpSnapVertexAxis(prev: Pt?, next: Pt?, p: Pt, th: Float): Pair<Pt, Boolean> {
    var sx = p.x
    var sy = p.y
    var snapped = false
    if (prev != null) {
        if (abs(p.x - prev.x) < th) {
            sx = prev.x
            snapped = true
        }
        if (abs(p.y - prev.y) < th) {
            sy = prev.y
            snapped = true
        }
    }
    if (next != null) {
        if (abs(p.x - next.x) < th) {
            sx = next.x
            snapped = true
        }
        if (abs(p.y - next.y) < th) {
            sy = next.y
            snapped = true
        }
    }
    return Pt(sx, sy) to snapped
}

/** 新增房间/落点吸附:房间顶点优先,其次房间边投影,再家具角点。 */
private fun fpSnapAddPoint(
    p: Pt,
    rooms: List<Room>,
    furnitures: List<Furniture>,
    polys: Map<Long, List<Pt>>,
    th: Float,
): FpPointSnapResult {
    fpNearestVertex(p, rooms, polys, emptySet(), emptySet(), th)?.let { v ->
        return FpPointSnapResult(v, "房间顶点", FpSnapLine(p, v))
    }
    detectBoundary(rooms, p, th, polys = polys)?.let { hit ->
        val label = if (hit.kind == "vertex") "房间顶点" else "房间边线"
        return FpPointSnapResult(hit.point, label, FpSnapLine(p, hit.point))
    }
    var best: Pt? = null
    var bd = th
    for (f in furnitures) {
        if (!f.placed()) continue
        for (c in rectCorners(f)) {
            val d = hypot((p.x - c.x).toDouble(), (p.y - c.y).toDouble()).toFloat()
            if (d < bd) {
                bd = d
                best = c
            }
        }
    }
    if (best != null) return FpPointSnapResult(best, "家具角点", FpSnapLine(p, best))
    return FpPointSnapResult(p)
}

private fun fpFindAlignLine(
    rooms: List<Room>,
    polys: Map<Long, List<Pt>>,
    excludeIds: Set<Long>,
    value: Float,
    axis: String,
    th: Float,
): Float? {
    for (r in rooms) {
        if (r.id in excludeIds) continue
        val poly = polys[r.id] ?: continue
        if (poly.size < 2) continue
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            if (axis == "y" && abs(a.y - b.y) < 0.5f && abs(value - a.y) < th) return a.y
            if (axis == "x" && abs(a.x - b.x) < 0.5f && abs(value - a.x) < th) return a.x
        }
    }
    return null
}

private fun fpCollectSnapTargets(
    rooms: List<Room>,
    polys: Map<Long, List<Pt>>,
    furnitures: List<Furniture>,
    excludeFurnId: Long?,
): FpSnapTargets {
    val roomCorners = mutableListOf<Pt>()
    val roomVEdges = mutableListOf<FpAxisEdge>()
    val roomHEdges = mutableListOf<FpAxisEdge>()
    val furnCorners = mutableListOf<Pt>()
    val furnVEdges = mutableListOf<FpAxisEdge>()
    val furnHEdges = mutableListOf<FpAxisEdge>()
    for (r in rooms) {
        val poly = polys[r.id] ?: continue
        if (poly.size < 2) continue
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            roomCorners.add(a)
            if (abs(a.x - b.x) < 0.5f) {
                roomVEdges.add(FpAxisEdge(a.x, min(a.y, b.y), max(a.y, b.y)))
            } else if (abs(a.y - b.y) < 0.5f) {
                roomHEdges.add(FpAxisEdge(a.y, min(a.x, b.x), max(a.x, b.x)))
            }
        }
    }
    for (f in furnitures) {
        if (!f.placed() || f.id == excludeFurnId) continue
        val x = f.fx()
        val y = f.fy()
        val w = f.fw()
        val h = f.fh()
        furnCorners.add(Pt(x, y))
        furnCorners.add(Pt(x + w, y))
        furnCorners.add(Pt(x + w, y + h))
        furnCorners.add(Pt(x, y + h))
        furnVEdges.add(FpAxisEdge(x, y, y + h))
        furnVEdges.add(FpAxisEdge(x + w, y, y + h))
        furnHEdges.add(FpAxisEdge(y, x, x + w))
        furnHEdges.add(FpAxisEdge(y + h, x, x + w))
    }
    return FpSnapTargets(roomCorners, roomVEdges, roomHEdges, furnCorners, furnVEdges, furnHEdges)
}

private fun fpSnapRectCorner(
    corners: List<Pt>,
    targets: List<Pt>,
    th: Float,
): FpFurnSnapResult? {
    var best: FpFurnSnapResult? = null
    var bestDist = th
    for (fc in corners) {
        for (c in targets) {
            val dx = c.x - fc.x
            val dy = c.y - fc.y
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist < bestDist) {
                bestDist = dist
                best = FpFurnSnapResult(dx, dy, FpSnapLine(fc, c))
            }
        }
    }
    return best
}

private fun fpSnapRectEdges(
    fV: List<FpAxisEdge>,
    fH: List<FpAxisEdge>,
    vEdges: List<FpAxisEdge>,
    hEdges: List<FpAxisEdge>,
    th: Float,
): FpFurnSnapResult? {
    var best: FpFurnSnapResult? = null
    var bestDist = th
    for (fe in fV) {
        for (re in vEdges) {
            val diff = re.value - fe.value
            if (abs(diff) >= bestDist) continue
            if (fe.hi < re.lo || fe.lo > re.hi) continue
            bestDist = abs(diff)
            best = FpFurnSnapResult(diff, 0f, FpSnapLine(Pt(fe.value, fe.lo), Pt(re.value, fe.lo)))
        }
    }
    for (fe in fH) {
        for (re in hEdges) {
            val diff = re.value - fe.value
            if (abs(diff) >= bestDist) continue
            if (fe.hi < re.lo || fe.lo > re.hi) continue
            bestDist = abs(diff)
            best = FpFurnSnapResult(0f, diff, FpSnapLine(Pt(fe.lo, fe.value), Pt(fe.lo, re.value)))
        }
    }
    return best
}

/** 家具移动吸附:家具角→家具边→房间角→房间边(优先贴靠家具,同组内角对点优先)。 */
private fun fpSnapFurnitureMove(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    targets: FpSnapTargets,
    th: Float,
): FpFurnSnapResult {
    val corners = listOf(Pt(x, y), Pt(x + w, y), Pt(x + w, y + h), Pt(x, y + h))
    val fV = listOf(FpAxisEdge(x, y, y + h), FpAxisEdge(x + w, y, y + h))
    val fH = listOf(FpAxisEdge(y, x, x + w), FpAxisEdge(y + h, x, x + w))
    fpSnapRectCorner(corners, targets.furnCorners, th)?.let { return it.copy(label = "家具角点") }
    fpSnapRectEdges(fV, fH, targets.furnVEdges, targets.furnHEdges, th)?.let { return it.copy(label = "家具边线") }
    fpSnapRectCorner(corners, targets.roomCorners, th)?.let { return it.copy(label = "房间角点") }
    fpSnapRectEdges(fV, fH, targets.roomVEdges, targets.roomHEdges, th)?.let { return it.copy(label = "房间边线") }
    return FpFurnSnapResult()
}

private fun fpSnapAxisGroup(
    axisX: Boolean,
    value: Float,
    lo: Float,
    hi: Float,
    edges: List<FpAxisEdge>,
    corners: List<Pt>,
    edgeLabel: String,
    cornerLabel: String,
    th: Float,
): FpAxisSnap? {
    var bestVal: Float? = null
    var bestLabel: String? = null
    var bestDist = th
    for (e in edges) {
        val diff = e.value - value
        if (abs(diff) >= bestDist) continue
        if (hi < e.lo || lo > e.hi) continue
        bestDist = abs(diff)
        bestVal = e.value
        bestLabel = edgeLabel
    }
    for (c in corners) {
        val cv = if (axisX) c.x else c.y
        val diff = cv - value
        if (abs(diff) >= bestDist) continue
        val cross = if (axisX) c.y else c.x
        if (cross < lo || cross > hi) continue
        bestDist = abs(diff)
        bestVal = cv
        bestLabel = cornerLabel
    }
    if (bestVal == null) return null
    return FpAxisSnap(bestVal, bestLabel ?: edgeLabel)
}

private fun fpSnapAxis(
    axisX: Boolean,
    value: Float,
    lo: Float,
    hi: Float,
    targets: FpSnapTargets,
    th: Float,
): FpAxisSnap? = fpSnapAxisGroup(
    axisX,
    value,
    lo,
    hi,
    if (axisX) targets.furnVEdges else targets.furnHEdges,
    targets.furnCorners,
    "家具边线",
    "家具角点",
    th,
) ?: fpSnapAxisGroup(
    axisX,
    value,
    lo,
    hi,
    if (axisX) targets.roomVEdges else targets.roomHEdges,
    targets.roomCorners,
    "房间边线",
    "房间角点",
    th,
)

/** 家具缩放吸附:自由边各自贴靠目标边/角点,保持 ≥20,不越过锚点对边。 */
private fun fpSnapFurnitureResize(
    x0: Float,
    y0: Float,
    w0: Float,
    h0: Float,
    handle: String,
    targets: FpSnapTargets,
    th: Float,
): FpFurnResizeSnap {
    var x = x0
    var y = y0
    var w = w0
    var h = h0
    val right = x0 + w0
    val bottom = y0 + h0
    var line: FpSnapLine? = null
    var label: String? = null
    if (handle.contains("e")) {
        val s = fpSnapAxis(true, x + w, y, y + h, targets, th)
        if (s != null) {
            w = max(20f, s.value - x)
            line = FpSnapLine(Pt(x0 + w0, y), Pt(x + w, y))
            label = s.label
        }
    }
    if (handle.contains("w")) {
        val s = fpSnapAxis(true, x, y, y + h, targets, th)
        if (s != null) {
            x = min(s.value, right - 20f)
            w = right - x
            line = FpSnapLine(Pt(x0, y), Pt(x, y))
            label = s.label
        }
    }
    if (handle.contains("s")) {
        val s = fpSnapAxis(false, y + h, x, x + w, targets, th)
        if (s != null) {
            h = max(20f, s.value - y)
            line = FpSnapLine(Pt(x, y0 + h0), Pt(x, y + h))
            label = s.label
        }
    }
    if (handle.contains("n")) {
        val s = fpSnapAxis(false, y, x, x + w, targets, th)
        if (s != null) {
            y = min(s.value, bottom - 20f)
            h = bottom - y
            line = FpSnapLine(Pt(x, y0), Pt(x, y))
            label = s.label
        }
    }
    return FpFurnResizeSnap(x, y, w, h, line, label)
}

@Suppress("DEPRECATION")
private fun manifestDeclaresRecordAudio(context: Context): Boolean = try {
    val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    info.requestedPermissions?.contains(Manifest.permission.RECORD_AUDIO) == true
} catch (_: Exception) {
    false
}

private fun voiceIntentOf(text: String): String {
    val t = text.trim()
    if (Regex("[找哪]").containsMatchIn(t)) return "find"
    if (Regex("[放摆搁塞挂]").containsMatchIn(t)) return "put"
    return "find"
}

/** 把 PDF 首页渲染为 PNG 临时文件(Web: scale 2,宽度上限 4000,高度等比,白底)。 */
private fun renderPdfFirstPageToPng(pdfFile: File, outFile: File): File {
    var fd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    var page: PdfRenderer.Page? = null
    var bitmap: Bitmap? = null
    try {
        val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        fd = pfd
        val r = PdfRenderer(pfd)
        renderer = r
        if (r.pageCount <= 0) error("PDF 没有页面")
        val p = r.openPage(0)
        page = p
        val pageW = max(p.width, 1)
        val pageH = max(p.height, 1)
        val targetW = min(pageW * 2, 4000).coerceAtLeast(1)
        val targetH = max((pageH.toLong() * targetW / pageW).toInt(), 1)
        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        bitmap = bmp
        bmp.eraseColor(AndroidColor.WHITE)
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        outFile.outputStream().use { out ->
            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) error("PDF 渲染失败")
        }
        return outFile
    } finally {
        runCatching { page?.close() }
        runCatching { renderer?.close() }
        runCatching { fd?.close() }
        bitmap?.recycle()
    }
}

private fun movedItemRel(it: FloorItem, fromBBox: BBox, newPoly: List<Pt>): Pair<Double, Double> {
    val ax = fromBBox.minX + relOrHalf(it.relX) * fromBBox.w
    val ay = fromBBox.minY + relOrHalf(it.relY) * fromBBox.h
    val tb = polyBBox(newPoly)
    val rx = clamp((ax - tb.minX) / (if (tb.w != 0f) tb.w else 1f), 0f, 1f).toDouble()
    val ry = clamp((ay - tb.minY) / (if (tb.h != 0f) tb.h else 1f), 0f, 1f).toDouble()
    return rx to ry
}

private fun buildItemMovePayload(it: FloorItem, roomId: Long, relX: Double, relY: Double): ItemPayload = ItemPayload(
    furnitureId = it.furnitureId,
    roomId = roomId,
    name = it.name,
    aliases = it.aliases,
    position = it.position,
    imageUrl = it.imageUrl,
    type = it.type,
    visibility = it.visibility,
    quantity = it.quantity,
    unit = it.unit,
    note = it.note,
    storedAt = it.storedAt,
    shelfLife = it.shelfLife,
    shelfLifeUnit = it.shelfLifeUnit,
    relX = relX,
    relY = relY,
)

private fun imageRectWorldOf(imgSize: IntSize?, img: ImageTransform): BBox? {
    val sz = imgSize ?: return null
    val k = img.k
    return BBox(img.x, img.y, img.x + sz.width * k, img.y + sz.height * k)
}

private fun newRulerId(): String = "r" + System.currentTimeMillis().toString(36) + UUID_SUFFIX.randomHex(4)

private object UUID_SUFFIX {
    fun randomHex(n: Int): String = java.util.UUID.randomUUID().toString().replace("-", "").take(n)
}

@Composable
fun FloorPlanScreen(
    onBack: () -> Unit,
    onOpenList: () -> Unit,
    focusedSearch: Boolean = false,
    initialMap: Boolean = false,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn
    val isTablet = device.isTablet

    var houses by remember { mutableStateOf<List<House>>(emptyList()) }
    var allRooms by remember { mutableStateOf<List<Room>>(emptyList()) }
    var allFurnitures by remember { mutableStateOf<List<Furniture>>(emptyList()) }
    var currentHouseId by remember { mutableStateOf<Long?>(null) }
    var currentFloor by remember { mutableIntStateOf(1) }
    var floorPlan by remember { mutableStateOf(FloorPlanData()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var floorTouched by remember { mutableStateOf(false) }
    var planSeq by remember { mutableIntStateOf(0) }
    var editMode by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(FpTool.Select) }
    var finishPolyKey by remember { mutableIntStateOf(0) }
    var sidebarTab by remember { mutableStateOf("rooms") }
    var opacity by remember { mutableFloatStateOf(1f) }
    var imageTransform by remember { mutableStateOf(ImageTransform()) }
    var fitKey by remember { mutableIntStateOf(0) }
    var pendingFitAfterLoad by remember { mutableStateOf(false) }
    var focusItemId by remember { mutableStateOf<Long?>(null) }
    var focusRulerId by remember { mutableStateOf<String?>(null) }
    var focusSeq by remember { mutableIntStateOf(0) }
    var selectedFurnitureId by remember { mutableStateOf<Long?>(null) }
    var placement by remember { mutableStateOf<FpPlacement?>(null) }
    var selectedRoomIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var roomSelectMode by remember { mutableStateOf(false) }
    var showHousePick by remember { mutableStateOf(false) }
    var showHouseDialog by remember { mutableStateOf(false) }
    var roomSeed by remember { mutableStateOf<FpRoomSeed?>(null) }
    var showFurnDialog by remember { mutableStateOf(false) }
    var editingFurniture by remember { mutableStateOf<Furniture?>(null) }
    var furnPresetRoomId by remember { mutableStateOf<Long?>(null) }
    var furnItemsId by remember { mutableStateOf<Long?>(null) }
    var prompt by remember { mutableStateOf<FpPrompt?>(null) }
    var confirm by remember { mutableStateOf<FpConfirm?>(null) }
    var uploading by remember { mutableStateOf(false) }

    var undoStack by remember { mutableStateOf<List<FpHistoryEntry>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<FpHistoryEntry>>(emptyList()) }
    var historyBusy by remember { mutableStateOf(false) }

    var aiDlg by remember { mutableStateOf(false) }
    var aiText by remember { mutableStateOf("") }
    var aiReply by remember { mutableStateOf("") }
    var aiPutting by remember { mutableStateOf(false) }

    var voiceListening by remember { mutableStateOf(false) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var voiceTimeoutJob by remember { mutableStateOf<Job?>(null) }

    var searchKeyword by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ItemRow>>(emptyList()) }
    var searchSource by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }
    var searchBusy by remember { mutableStateOf(false) }
    var aiSearching by remember { mutableStateOf(false) }
    var searchFailure by remember { mutableStateOf(false) }
    var searchSeq by remember { mutableIntStateOf(0) }
    var mapOpen by remember(focusedSearch, initialMap) { mutableStateOf(focusedSearch && initialMap) }
    val showResults = focusedSearch && !mapOpen
    val goBack: () -> Unit = { if (mapOpen) mapOpen = false else onBack() }
    BackHandler(enabled = mapOpen) { mapOpen = false }

    val currentHouse = houses.firstOrNull { it.id == currentHouseId }
    val floorRoot = parseFloorPlans(currentHouse?.floorPlans)
    val floors = floorsOf(currentHouse?.floorPlans, allRooms.filter { it.houseId == currentHouseId }.map { it.floor }, currentFloor)
    val currentRulers = floorLevelRulers(floorRoot, currentFloor)
    val savedRulers = remember(houses) {
        val list = mutableListOf<SavedRuler>()
        houses.forEach { h ->
            val root = parseFloorPlans(h.floorPlans)
            root.keys.filter { it != "floorOrder" }.forEach { key ->
                val fl = key.toIntOrNull() ?: return@forEach
                val sc = floorLevelScale(root, fl).takeIf { it > 0.0 } ?: 100.0
                floorLevelRulers(root, fl).forEach { r ->
                    val px = hypot((r.b.x - r.a.x).toDouble(), (r.b.y - r.a.y).toDouble()).toFloat()
                    list.add(SavedRuler(r.id, h.id, h.name, fl, String.format(Locale.US, "%.2f", px / sc)))
                }
            }
        }
        list
    }
    val floorDesigned = !floorPlan.imageUrl.isNullOrBlank() || floorPlan.rooms.any { parsePoly(it.geometry).size >= 3 }

    suspend fun loadPlanFor(houseId: Long, floor: Int, syncMeta: Boolean = true): Boolean {
        val seq = ++planSeq
        val house = houses.firstOrNull { it.id == houseId } ?: return false
        return try {
            val fp = env.api.get<FloorPlanData>(
                "/item/floor-plan",
                mapOf("houseId" to houseId.toString(), "floor" to floor.toString()),
            )
            if (seq != planSeq) return false
            floorPlan = fp
            if (syncMeta) {
                val root = parseFloorPlans(house.floorPlans)
                opacity = floorLevelOpacity(root, floor)
                imageTransform = floorLevelImageTransform(root, floor)
            }
            true
        } catch (e: Exception) {
            if (seq == planSeq) context.itemToast(fpErrorText(e, "加载失败"))
            false
        }
    }

    suspend fun reloadData(
        housesToo: Boolean = false,
        roomsToo: Boolean = false,
        furnituresToo: Boolean = false,
        plan: Boolean = true,
    ) {
        try {
            if (housesToo) houses = env.api.get("/item/house/list")
            if (roomsToo) allRooms = env.api.get("/item/room/list")
            if (furnituresToo) allFurnitures = env.api.get("/item/furniture/list")
            val hid = currentHouseId
            if (plan && hid != null) {
                val floorNow = currentFloor
                val seq = ++planSeq
                val house = houses.firstOrNull { it.id == hid }
                val fp = env.api.get<FloorPlanData>(
                    "/item/floor-plan",
                    mapOf("houseId" to hid.toString(), "floor" to floorNow.toString()),
                )
                if (seq == planSeq) {
                    floorPlan = fp
                    if (house != null) {
                        val root = parseFloorPlans(house.floorPlans)
                        opacity = floorLevelOpacity(root, floorNow)
                        imageTransform = floorLevelImageTransform(root, floorNow)
                    }
                }
            }
        } catch (e: Exception) {
            context.itemToast(fpErrorText(e, "加载失败"))
        }
    }

    suspend fun putFloorPlans(houseId: Long, raw: String): Boolean {
        val prev = houses.firstOrNull { it.id == houseId }?.floorPlans
        houses = houses.map { if (it.id == houseId) it.copy(floorPlans = raw) else it }
        return try {
            env.api.put<Unit, FloorPlansPayload>("/item/house/$houseId/floor-plans", FloorPlansPayload(raw))
            true
        } catch (e: Exception) {
            houses = houses.map { if (it.id == houseId) it.copy(floorPlans = prev) else it }
            context.itemToast(fpErrorText(e, "保存失败"))
            false
        }
    }

    fun roomSnapOf(id: Long): FpRoomSnap? {
        val room = floorPlan.rooms.firstOrNull { it.id == id } ?: allRooms.firstOrNull { it.id == id } ?: return null
        return FpRoomSnap(id, room.geometry.orEmpty())
    }

    fun currentFurnOf(id: Long): Furniture? =
        floorPlan.furnitures.firstOrNull { it.id == id } ?: allFurnitures.firstOrNull { it.id == id }

    fun furnSnapOf(f: Furniture): FpFurnSnap = FpFurnSnap(
        id = f.id,
        x = f.x ?: 0.0,
        y = f.y ?: 0.0,
        w = f.w ?: 0.0,
        h = f.h ?: 0.0,
        roomId = f.roomId,
    )

    fun pushHistory(entry: FpHistoryEntry) {
        if (entry.beforeRooms.isEmpty() && entry.beforeFurn.isEmpty()) return
        undoStack = (undoStack + entry).takeLast(50)
        redoStack = emptyList()
    }

    fun clearHistory() {
        undoStack = emptyList()
        redoStack = emptyList()
    }

    fun applyRoomSnaps(snaps: List<FpRoomSnap>) {
        if (snaps.isEmpty()) return
        val map = snaps.associate { it.id to it.geometry }
        floorPlan = floorPlan.copy(rooms = floorPlan.rooms.map { r -> map[r.id]?.let { r.copy(geometry = it) } ?: r })
        allRooms = allRooms.map { r -> map[r.id]?.let { r.copy(geometry = it) } ?: r }
    }

    fun applyFurnSnaps(snaps: List<FpFurnSnap>) {
        if (snaps.isEmpty()) return
        val map = snaps.associateBy { it.id }
        floorPlan = floorPlan.copy(
            furnitures = floorPlan.furnitures.map { f ->
                map[f.id]?.let { s -> f.copy(x = s.x, y = s.y, w = s.w, h = s.h, roomId = s.roomId) } ?: f
            },
        )
        allFurnitures = allFurnitures.map { f ->
            map[f.id]?.let { s -> f.copy(x = s.x, y = s.y, w = s.w, h = s.h, roomId = s.roomId) } ?: f
        }
    }

    fun runHistory(redo: Boolean) {
        if (historyBusy) return
        val source = if (redo) redoStack else undoStack
        if (source.isEmpty()) {
            context.itemToast(if (redo) "没有可重做的操作" else "没有可撤销的操作")
            return
        }
        val entry = source.last()
        if (redo) {
            redoStack = redoStack.dropLast(1)
            undoStack = (undoStack + entry).takeLast(50)
        } else {
            undoStack = undoStack.dropLast(1)
            redoStack = (redoStack + entry).takeLast(50)
        }
        val rooms = if (redo) entry.afterRooms else entry.beforeRooms
        val furns = if (redo) entry.afterFurn else entry.beforeFurn
        applyRoomSnaps(rooms)
        applyFurnSnaps(furns)
        historyBusy = true
        scope.launch {
            try {
                rooms.forEach { snap ->
                    env.api.put<Unit, RoomGeometryPayload>(
                        "/item/room/${snap.id}/geometry",
                        RoomGeometryPayload(snap.geometry),
                    )
                }
                furns.forEach { snap ->
                    env.api.put<Unit, FurniturePayload>(
                        "/item/furniture/${snap.id}/geometry",
                        FurniturePayload(roomId = snap.roomId, x = snap.x, y = snap.y, w = snap.w, h = snap.h),
                    )
                }
            } catch (e: Exception) {
                context.itemToast(fpErrorText(e, "保存失败"))
                undoStack = emptyList()
                redoStack = emptyList()
                reloadData(roomsToo = true, furnituresToo = true, plan = true)
            } finally {
                historyBusy = false
            }
        }
    }

    fun applyRoomGeometry(id: Long, poly: List<Pt>) {
        val geo = polyToJson(poly)
        val before = roomSnapOf(id)
        if (before != null && before.geometry != geo) {
            pushHistory(FpHistoryEntry(beforeRooms = listOf(before), afterRooms = listOf(FpRoomSnap(id, geo))))
        }
        floorPlan = floorPlan.copy(rooms = floorPlan.rooms.map { if (it.id == id) it.copy(geometry = geo) else it })
        allRooms = allRooms.map { if (it.id == id) it.copy(geometry = geo) else it }
        scope.launch {
            try {
                env.api.put<Unit, RoomGeometryPayload>("/item/room/$id/geometry", RoomGeometryPayload(geo))
            } catch (e: Exception) {
                context.itemToast(fpErrorText(e, "保存失败"))
                reloadData(roomsToo = true, plan = true)
            }
        }
    }

    fun applyRoomGeometries(list: List<Pair<Long, List<Pt>>>) {
        if (list.isEmpty()) return
        val map = list.associate { (id, poly) -> id to polyToJson(poly) }
        val changedBefore = mutableListOf<FpRoomSnap>()
        val changedAfter = mutableListOf<FpRoomSnap>()
        list.forEach { (id, _) ->
            val geo = map[id] ?: return@forEach
            val b = roomSnapOf(id) ?: return@forEach
            if (b.geometry != geo) {
                changedBefore.add(b)
                changedAfter.add(FpRoomSnap(id, geo))
            }
        }
        if (changedBefore.isNotEmpty()) {
            pushHistory(FpHistoryEntry(beforeRooms = changedBefore, afterRooms = changedAfter))
        }
        floorPlan = floorPlan.copy(rooms = floorPlan.rooms.map { r -> map[r.id]?.let { r.copy(geometry = it) } ?: r })
        allRooms = allRooms.map { r -> map[r.id]?.let { r.copy(geometry = it) } ?: r }
        scope.launch {
            try {
                list.forEach { (id, poly) ->
                    env.api.put<Unit, RoomGeometryPayload>("/item/room/$id/geometry", RoomGeometryPayload(polyToJson(poly)))
                }
            } catch (e: Exception) {
                context.itemToast(fpErrorText(e, "保存失败"))
                reloadData(roomsToo = true, plan = true)
            }
        }
    }

    fun applyFurnitureGeometry(id: Long, x: Float, y: Float, w: Float, h: Float, roomIdOpt: Long?) {
        val existing = currentFurnOf(id) ?: return
        val rid = roomIdOpt ?: existing.roomId
        val updated = existing.copy(x = x.toDouble(), y = y.toDouble(), w = w.toDouble(), h = h.toDouble(), roomId = rid)
        val before = furnSnapOf(existing)
        val after = furnSnapOf(updated)
        if (before != after) {
            pushHistory(FpHistoryEntry(beforeFurn = listOf(before), afterFurn = listOf(after)))
        }
        floorPlan = floorPlan.copy(
            furnitures = floorPlan.furnitures.map { if (it.id == id) updated else it },
        )
        allFurnitures = allFurnitures.map { if (it.id == id) updated else it }
        scope.launch {
            try {
                env.api.put<Unit, FurniturePayload>(
                    "/item/furniture/$id/geometry",
                    FurniturePayload(roomId = rid, x = x.toDouble(), y = y.toDouble(), w = w.toDouble(), h = h.toDouble()),
                )
            } catch (e: Exception) {
                context.itemToast(fpErrorText(e, "保存失败"))
                reloadData(furnituresToo = true, plan = true)
            }
        }
    }

    fun applyRoomMoveWithFurniture(roomId: Long, poly: List<Pt>, movedFurn: List<Furniture>) {
        val geo = polyToJson(poly)
        val beforeRoom = roomSnapOf(roomId)
        val afterRoom = FpRoomSnap(roomId, geo)
        val roomChanged = beforeRoom == null || beforeRoom.geometry != geo
        val beforeFurn = movedFurn.mapNotNull { u -> currentFurnOf(u.id)?.let { furnSnapOf(it) } }
        val afterFurn = movedFurn.mapNotNull { u ->
            val orig = currentFurnOf(u.id) ?: return@mapNotNull null
            furnSnapOf(
                orig.copy(
                    x = u.x ?: orig.x,
                    y = u.y ?: orig.y,
                    w = u.w ?: orig.w,
                    h = u.h ?: orig.h,
                    roomId = u.roomId ?: orig.roomId,
                ),
            )
        }
        val furnChanged = beforeFurn.isNotEmpty() && beforeFurn != afterFurn
        if (roomChanged || furnChanged) {
            pushHistory(
                FpHistoryEntry(
                    beforeRooms = if (beforeRoom != null && roomChanged) listOf(beforeRoom) else emptyList(),
                    afterRooms = if (roomChanged) listOf(afterRoom) else emptyList(),
                    beforeFurn = if (furnChanged) beforeFurn else emptyList(),
                    afterFurn = if (furnChanged) afterFurn else emptyList(),
                ),
            )
        }
        if (roomChanged) {
            floorPlan = floorPlan.copy(rooms = floorPlan.rooms.map { if (it.id == roomId) it.copy(geometry = geo) else it })
            allRooms = allRooms.map { if (it.id == roomId) it.copy(geometry = geo) else it }
        }
        if (beforeFurn.isNotEmpty()) {
            val byId = afterFurn.associateBy { it.id }
            floorPlan = floorPlan.copy(
                furnitures = floorPlan.furnitures.map { f ->
                    byId[f.id]?.let { s -> f.copy(x = s.x, y = s.y, w = s.w, h = s.h, roomId = s.roomId) } ?: f
                },
            )
            allFurnitures = allFurnitures.map { f ->
                byId[f.id]?.let { s -> f.copy(x = s.x, y = s.y, w = s.w, h = s.h, roomId = s.roomId) } ?: f
            }
        }
        scope.launch {
            try {
                if (roomChanged) {
                    env.api.put<Unit, RoomGeometryPayload>("/item/room/$roomId/geometry", RoomGeometryPayload(geo))
                }
                afterFurn.forEach { s ->
                    env.api.put<Unit, FurniturePayload>(
                        "/item/furniture/${s.id}/geometry",
                        FurniturePayload(roomId = s.roomId, x = s.x, y = s.y, w = s.w, h = s.h),
                    )
                }
            } catch (e: Exception) {
                context.itemToast(fpErrorText(e, "保存失败"))
                reloadData(roomsToo = true, furnituresToo = true, plan = true)
            }
        }
    }

    fun applyImageTransform(img: ImageTransform) {
        val hid = currentHouseId ?: return
        imageTransform = img
        val raw = floorPlansWithImageTransform(houses.firstOrNull { it.id == hid }?.floorPlans, currentFloor, img)
        scope.launch { putFloorPlans(hid, raw) }
    }

    fun applyRulers(list: List<PlanRuler>) {
        val hid = currentHouseId ?: return
        val raw = floorPlansWithRulers(houses.firstOrNull { it.id == hid }?.floorPlans, currentFloor, list)
        scope.launch { putFloorPlans(hid, raw) }
    }

    fun toggleEdit() {
        editMode = !editMode
        if (editMode) {
            tool = FpTool.Select
            placement = null
            selectedFurnitureId = null
        } else {
            tool = FpTool.Select
            placement = null
            selectedFurnitureId = null
            roomSelectMode = false
            selectedRoomIds = emptySet()
        }
    }

    fun pickTool(next: FpTool) {
        placement = null
        val wasPoly = tool == FpTool.DrawPoly
        tool = if (tool == next) FpTool.Select else next
        if (wasPoly && tool != FpTool.DrawPoly) finishPolyKey++
    }

    fun clearSearch(keepKeyword: Boolean = false) {
        searchSeq++
        if (!keepKeyword) searchKeyword = ""
        searchResults = emptyList()
        searched = false
        searchSource = ""
        searchBusy = false
        aiSearching = false
        searchFailure = false
    }

    fun requestFocusItem(id: Long) {
        focusRulerId = null
        focusItemId = id
        focusSeq++
    }

    fun requestFocusRuler(id: String) {
        focusItemId = null
        focusRulerId = id
        focusSeq++
    }

    suspend fun autoSwitchToHits(rows: List<ItemRow>) {
        val hits = rows.filter { it.houseId != null && it.floor != null }
        if (hits.isEmpty()) return
        floorTouched = true
        val targetHouse = hits.first().houseId ?: return
        val floorsWithHits = hits.filter { it.houseId == targetHouse }.mapNotNull { it.floor }.toSet()
        val targetFloor = if (1 in floorsWithHits) 1 else (floorsWithHits.maxOrNull() ?: currentFloor)
        if (currentHouseId == targetHouse && currentFloor == targetFloor) return
        currentHouseId = targetHouse
        currentFloor = targetFloor
        selectedFurnitureId = null
        loadPlanFor(targetHouse, targetFloor, syncMeta = true)
    }

    fun focusFirstHit(rows: List<ItemRow>) {
        val hit = rows.firstOrNull { it.houseId == currentHouseId && it.floor == currentFloor } ?: return
        requestFocusItem(hit.id)
    }

    fun startSearch() {
        if (!loggedIn) return
        val query = searchKeyword.trim()
        if (query.isEmpty()) {
            clearSearch()
            return
        }
        if (focusedSearch) mapOpen = false
        val seq = ++searchSeq
        searchResults = emptyList()
        searched = false
        searchSource = ""
        searchBusy = true
        searchFailure = false
        aiSearching = false
        scope.launch {
            try {
                var rows = env.api.get<List<ItemRow>>("/item/list", mapOf("keyword" to query))
                if (seq != searchSeq) return@launch
                searchSource = "keyword"
                if (rows.isEmpty()) {
                    aiSearching = true
                    val ai = runCatching {
                        env.api.post<AiFindResponse, AiFindPayload>("/item/ai/find", AiFindPayload(query))
                    }.getOrNull()
                    if (seq != searchSeq) return@launch
                    rows = ai?.matches ?: emptyList()
                    if (rows.isNotEmpty()) searchSource = "ai"
                }
                searchResults = rows
                searched = true
                if (rows.isNotEmpty() && !focusedSearch) {
                    autoSwitchToHits(rows)
                    if (seq != searchSeq) return@launch
                    focusFirstHit(rows)
                }
            } catch (e: Exception) {
                if (seq == searchSeq) searchFailure = true
            } finally {
                if (seq == searchSeq) {
                    aiSearching = false
                    searchBusy = false
                }
            }
        }
    }

    fun locateItem(row: ItemRow) {
        val hid = row.houseId ?: return
        if (houses.none { it.id == hid }) return
        if (focusedSearch) mapOpen = true
        val fl = row.floor ?: currentFloor
        floorTouched = true
        currentHouseId = hid
        currentFloor = fl
        selectedFurnitureId = row.furnitureId
        scope.launch {
            if (loadPlanFor(hid, fl, syncMeta = true)) requestFocusItem(row.id)
        }
    }

    fun promptCalibrate(pxDist: Float) {
        prompt = FpPrompt(
            title = "标定",
            message = "输入两点之间的实际距离（米）",
            initial = "1.0",
            keyboardType = KeyboardType.Decimal,
            onConfirm = { value ->
                val meters = value.trim().toDoubleOrNull()
                if (meters != null && meters > 0.0) {
                    val hid = currentHouseId
                    if (hid != null) {
                        val raw = floorPlansWithScale(
                            houses.firstOrNull { it.id == hid }?.floorPlans,
                            currentFloor,
                            pxDist.toDouble() / meters,
                        )
                        tool = FpTool.Select
                        scope.launch {
                            if (putFloorPlans(hid, raw)) {
                                context.itemToast("操作成功")
                                reloadData(housesToo = true, plan = true)
                            }
                        }
                    }
                }
            },
        )
    }

    fun promptEditEdge(roomId: Long, edgeIdx: Int) {
        val room = floorPlan.rooms.firstOrNull { it.id == roomId } ?: return
        val poly = parsePoly(room.geometry)
        if (poly.size < 2) return
        val i = ((edgeIdx % poly.size) + poly.size) % poly.size
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        val len = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
        if (len < 0.001f) return
        val sc = if (floorPlan.scale > 0.0) floorPlan.scale else 100.0
        prompt = FpPrompt(
            title = "调整边长",
            message = "输入边长（米，保持边方向）",
            initial = String.format(Locale.US, "%.2f", len / sc),
            keyboardType = KeyboardType.Decimal,
            onConfirm = { value ->
                val meters = value.trim().toDoubleOrNull()
                if (meters != null && meters > 0.0) {
                    val targetLen = meters.toFloat() * sc.toFloat()
                    val nx = (b.x - a.x) / len
                    val ny = (b.y - a.y) / len
                    val newB = Pt(a.x + nx * targetLen, a.y + ny * targetLen)
                    val delta = Pt(newB.x - b.x, newB.y - b.y)
                    val changes = mutableListOf<Pair<Long, List<Pt>>>()
                    floorPlan.rooms.forEach { r ->
                        val rp = parsePoly(r.geometry)
                        if (rp.isEmpty()) return@forEach
                        var changed = false
                        val out = rp.mapIndexed { idx, p ->
                            if (r.id == roomId && idx == (i + 1) % rp.size) {
                                changed = true
                                newB
                            } else if (r.id != roomId && samePt(p, b)) {
                                changed = true
                                Pt(p.x + delta.x, p.y + delta.y)
                            } else {
                                p
                            }
                        }
                        if (changed) changes.add(r.id to out)
                    }
                    if (changes.isNotEmpty()) {
                        applyRoomGeometries(changes)
                        context.itemToast("操作成功")
                    }
                }
            },
        )
    }

    fun promptRenameRoom(roomId: Long) {
        val room = floorPlan.rooms.firstOrNull { it.id == roomId } ?: return
        prompt = FpPrompt(
            title = "编辑房间",
            message = "输入新名称",
            initial = room.name,
            onConfirm = { value ->
                val name = value.trim()
                if (name.isNotEmpty() && name != room.name) {
                    scope.launch {
                        try {
                            env.api.put<Unit, RoomPayload>(
                                "/item/room/${room.id}",
                                RoomPayload(name = name, floor = room.floor, note = room.note),
                            )
                            context.itemToast("操作成功")
                            reloadData(roomsToo = true, plan = true)
                        } catch (e: Exception) {
                            context.itemToast(fpErrorText(e, "保存失败"))
                        }
                    }
                }
            },
        )
    }

    fun promptRenameFurniture(furnitureId: Long) {
        val f = floorPlan.furnitures.firstOrNull { it.id == furnitureId } ?: allFurnitures.firstOrNull { it.id == furnitureId } ?: return
        prompt = FpPrompt(
            title = "编辑家具",
            message = "输入新名称",
            initial = f.name,
            onConfirm = { value ->
                val name = value.trim()
                if (name.isNotEmpty() && name != f.name) {
                    scope.launch {
                        try {
                            env.api.put<Unit, FurniturePayload>(
                                "/item/furniture/${f.id}",
                                FurniturePayload(
                                    roomId = f.roomId,
                                    name = name,
                                    type = f.type,
                                    note = f.note,
                                    x = f.x,
                                    y = f.y,
                                    w = f.w,
                                    h = f.h,
                                ),
                            )
                            context.itemToast("操作成功")
                            reloadData(furnituresToo = true, plan = true)
                        } catch (e: Exception) {
                            context.itemToast(fpErrorText(e, "保存失败"))
                        }
                    }
                }
            },
        )
    }

    fun cutRoom(roomId: Long, a: BoundaryHit, b: BoundaryHit) {
        val room = floorPlan.rooms.firstOrNull { it.id == roomId } ?: return
        val poly = parsePoly(room.geometry)
        if (poly.size < 3) return
        if (a.roomId != roomId || b.roomId != roomId) return
        if (!cutPlanValid(poly, a.index, a.point, b.index, b.point)) return
        val (poly1, poly2) = splitPoly(poly, a.index, a.point, b.index, b.point)
        val base = room.name
        fun nextName(seq: Int): String {
            var n = seq
            while (allRooms.any { it.name == "$base$n" } || floorPlan.rooms.any { it.name == "$base$n" }) n++
            return "$base$n"
        }
        val name1 = nextName(1)
        val name2 = nextName(2)
        val bbox = polyBBox(poly)
        val oldFurn = floorPlan.furnitures.filter { it.roomId == roomId && it.x != null && it.w != null && it.h != null && it.y != null }
        val oldItems = floorPlan.items.filter { it.roomId == roomId && it.furnitureId == null }
        val houseId = room.houseId ?: currentHouseId ?: return
        scope.launch {
            try {
                val r1 = env.api.post<Room, RoomPayload>(
                    "/item/room",
                    RoomPayload(houseId = houseId, name = name1, floor = room.floor, note = room.note),
                )
                val r2 = env.api.post<Room, RoomPayload>(
                    "/item/room",
                    RoomPayload(houseId = houseId, name = name2, floor = room.floor, note = room.note),
                )
                env.api.put<Unit, RoomGeometryPayload>("/item/room/${r1.id}/geometry", RoomGeometryPayload(polyToJson(poly1)))
                env.api.put<Unit, RoomGeometryPayload>("/item/room/${r2.id}/geometry", RoomGeometryPayload(polyToJson(poly2)))
                oldFurn.forEach { f ->
                    val center = Pt(f.fx() + f.fw() / 2f, f.fy() + f.fh() / 2f)
                    val targetRoom = if (pointInPoly(center, poly1)) r1.id else r2.id
                    env.api.put<Unit, FurniturePayload>(
                        "/item/furniture/${f.id}",
                        FurniturePayload(roomId = targetRoom, name = f.name, type = f.type, note = f.note, x = f.x, y = f.y, w = f.w, h = f.h),
                    )
                }
                oldItems.forEach { it ->
                    val ax = bbox.minX + relOrHalf(it.relX) * bbox.w
                    val ay = bbox.minY + relOrHalf(it.relY) * bbox.h
                    val targetPoly = if (pointInPoly(Pt(ax, ay), poly1)) poly1 else poly2
                    val targetRoom = if (targetPoly === poly1) r1.id else r2.id
                    val (rx, ry) = movedItemRel(it, bbox, targetPoly)
                    env.api.put<Unit, ItemPayload>("/item/${it.id}", buildItemMovePayload(it, targetRoom, rx, ry))
                }
                env.api.delete<Unit>("/item/room/${room.id}")
                context.itemToast("操作成功")
                tool = FpTool.Select
                clearHistory()
                reloadData(roomsToo = true, furnituresToo = true, plan = true)
            } catch (e: Exception) {
                context.itemToast(fpErrorText(e, "保存失败"))
                reloadData(roomsToo = true, furnituresToo = true, plan = true)
            }
        }
    }

    fun glueRooms(roomAId: Long, roomBId: Long) {
        val A = floorPlan.rooms.firstOrNull { it.id == roomAId } ?: return
        val B = floorPlan.rooms.firstOrNull { it.id == roomBId } ?: return
        val polyA = parsePoly(A.geometry)
        val polyB = parsePoly(B.geometry)
        val merged = mergePolys(polyA, polyB)
        if (merged == null) {
            context.itemToast("这两个房间没有贴合的边,无法粘合")
            return
        }
        val bboxB = polyBBox(polyB)
        val oldFurn = floorPlan.furnitures.filter { it.roomId == roomBId && it.x != null && it.y != null && it.w != null && it.h != null }
        val oldItems = floorPlan.items.filter { it.roomId == roomBId && it.furnitureId == null }
        scope.launch {
            try {
                oldFurn.forEach { f ->
                    env.api.put<Unit, FurniturePayload>(
                        "/item/furniture/${f.id}",
                        FurniturePayload(roomId = roomAId, name = f.name, type = f.type, note = f.note, x = f.x, y = f.y, w = f.w, h = f.h),
                    )
                }
                oldItems.forEach { it ->
                    val (rx, ry) = movedItemRel(it, bboxB, merged)
                    env.api.put<Unit, ItemPayload>("/item/${it.id}", buildItemMovePayload(it, roomAId, rx, ry))
                }
                env.api.put<Unit, RoomPayload>(
                    "/item/room/${A.id}",
                    RoomPayload(name = "${A.name}-${B.name}", floor = A.floor, note = A.note),
                )
                env.api.put<Unit, RoomGeometryPayload>("/item/room/${A.id}/geometry", RoomGeometryPayload(polyToJson(merged)))
                env.api.delete<Unit>("/item/room/${B.id}")
                context.itemToast("操作成功")
                tool = FpTool.Select
                clearHistory()
                reloadData(roomsToo = true, furnituresToo = true, plan = true)
            } catch (e: Exception) {
                context.itemToast(fpErrorText(e, "保存失败"))
                reloadData(roomsToo = true, furnituresToo = true, plan = true)
            }
        }
    }

    fun handlePlace(world: Pt, roomId: Long?) {
        val pl = placement ?: return
        val f = pl.furniture
        if (f != null) {
            if (!floorDesigned) {
                context.itemToast("当前楼层还没有设计户型图,请先编辑绘制房间")
                return
            }
            val rid = roomId ?: floorPlan.rooms.firstOrNull()?.id
            if (rid == null) {
                context.itemToast("请先画一个房间再摆放家具")
                return
            }
            scope.launch {
                try {
                    env.api.put<Unit, FurniturePayload>(
                        "/item/furniture/${f.id}",
                        FurniturePayload(
                            roomId = rid,
                            name = f.name,
                            type = f.type,
                            note = f.note,
                            x = (world.x - 100f).toDouble(),
                            y = (world.y - 50f).toDouble(),
                            w = 200.0,
                            h = 100.0,
                        ),
                    )
                    context.itemToast("操作成功")
                    placement = null
                    reloadData(furnituresToo = true, plan = true)
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "保存失败"))
                }
            }
        } else {
            val type = pl.type ?: return
            if (roomId == null) {
                context.itemToast("请拖到房间里")
                return
            }
            val preset = FURN_PRESETS.firstOrNull { it.type == type }
            val w = preset?.w ?: 100f
            val h = preset?.h ?: 100f
            val seq = allFurnitures.count { it.type == type } + 1
            scope.launch {
                try {
                    env.api.post<Furniture, FurniturePayload>(
                        "/item/furniture",
                        FurniturePayload(
                            roomId = roomId,
                            name = "$type$seq",
                            type = type,
                            x = (world.x - w / 2f).toDouble(),
                            y = (world.y - h / 2f).toDouble(),
                            w = w.toDouble(),
                            h = h.toDouble(),
                        ),
                    )
                    context.itemToast("操作成功")
                    placement = null
                    reloadData(furnituresToo = true, plan = true)
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "保存失败"))
                }
            }
        }
    }

    fun openRenameFloor(old: Int) {
        prompt = FpPrompt(
            title = "改楼层号",
            message = "输入新的楼层号（整数，可为负数，如 -1 表示地下层）",
            initial = old.toString(),
            onConfirm = { value ->
                val nf = value.trim().toIntOrNull()
                if (nf != null && nf != old) {
                    if (floors.contains(nf)) {
                        context.itemToast("该楼层号已存在")
                    } else {
                        val house = currentHouse
                        if (house != null) {
                            scope.launch {
                                try {
                                    val raw = floorPlansRenameFloor(house.floorPlans, old, nf)
                                    if (!putFloorPlans(house.id, raw)) return@launch
                                    val hr = env.api.get<List<Room>>("/item/room/list", mapOf("houseId" to house.id.toString()))
                                    val moved = hr.filter { it.floor == old }
                                    moved.forEach { r ->
                                        env.api.put<Unit, RoomPayload>(
                                            "/item/room/${r.id}",
                                            RoomPayload(name = r.name, floor = nf, note = r.note),
                                        )
                                    }
                                    floorTouched = true
                                    if (currentFloor == old) currentFloor = nf
                                    allRooms = env.api.get("/item/room/list")
                                    clearHistory()
                                    loadPlanFor(house.id, currentFloor, syncMeta = true)
                                    context.itemToast("楼层号已更新，已迁移 ${moved.size} 个房间")
                                } catch (e: Exception) {
                                    context.itemToast(fpErrorText(e, "保存失败"))
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    fun requestDeleteFloor(f: Int) {
        if (floors.size <= 1) return
        val house = currentHouse ?: return
        val floorRooms = allRooms.filter { it.houseId == house.id && it.floor == f }
        val msg = if (floorRooms.isEmpty()) {
            "确定删除 ${f} 楼？"
        } else {
            "确定删除 ${f} 楼？该层的 ${floorRooms.size} 个房间将一并删除，房间内家具移入家具库（物品保留）"
        }
        confirm = FpConfirm(message = msg) {
            scope.launch {
                try {
                    val hr = env.api.get<List<Room>>("/item/room/list", mapOf("houseId" to house.id.toString()))
                    val toDelete = hr.filter { it.floor == f }
                    toDelete.forEach { env.api.delete<Unit>("/item/room/${it.id}") }
                    val houseNow = houses.firstOrNull { it.id == house.id } ?: house
                    val raw = floorPlansDeleteFloor(houseNow.floorPlans, f)
                    if (!putFloorPlans(house.id, raw)) return@launch
                    allRooms = allRooms.filter { !(it.houseId == house.id && it.floor == f) }
                    runCatching { allFurnitures = env.api.get("/item/furniture/list") }
                    clearHistory()
                    context.itemToast("楼层已删除")
                    if (currentFloor == f) {
                        val remaining = allRooms.filter { it.houseId == house.id }
                        val nextFloor = pickDefaultFloor(raw, remaining.map { it.floor })
                        currentFloor = nextFloor
                        floorTouched = true
                        loadPlanFor(house.id, nextFloor, syncMeta = true)
                        fitKey++
                    } else {
                        loadPlanFor(house.id, currentFloor, syncMeta = true)
                    }
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "保存失败"))
                    reloadData(roomsToo = true, furnituresToo = true, plan = true)
                }
            }
        }
    }

    fun requestDeleteRoom(room: Room) {
        confirm = FpConfirm(message = "删除该房间？房间里的家具会移入家具库") {
            scope.launch {
                try {
                    env.api.delete<Unit>("/item/room/${room.id}")
                    context.itemToast("操作成功")
                    clearHistory()
                    reloadData(roomsToo = true, furnituresToo = true, plan = true)
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "保存失败"))
                }
            }
        }
    }

    fun requestBatchDeleteRooms() {
        val ids = selectedRoomIds.toList()
        if (ids.isEmpty()) return
        confirm = FpConfirm(message = "删除该房间？房间里的家具会移入家具库") {
            scope.launch {
                try {
                    ids.forEach { id -> env.api.delete<Unit>("/item/room/$id") }
                    context.itemToast("操作成功")
                    roomSelectMode = false
                    selectedRoomIds = emptySet()
                    clearHistory()
                    reloadData(roomsToo = true, furnituresToo = true, plan = true)
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "保存失败"))
                    reloadData(roomsToo = true, furnituresToo = true, plan = true)
                }
            }
        }
    }

    fun duplicateRoom(room: Room) {
        val poly = parsePoly(room.geometry)
        if (poly.size < 3) return
        val shifted = poly.map { Pt(it.x + 40f, it.y + 40f) }
        roomSeed = FpRoomSeed(
            presetName = room.name + " 副本",
            presetFloor = currentFloor,
            presetNote = room.note.orEmpty(),
            presetGeometry = polyToJson(shifted),
            houseId = room.houseId ?: currentHouseId,
        )
    }

    fun requestUnplaceFurniture(f: Furniture) {
        confirm = FpConfirm(message = "将该家具移回库？画板中移除，物品仍归属该家具") {
            scope.launch {
                try {
                    env.api.put<Unit>("/item/furniture/${f.id}/unplace")
                    context.itemToast("操作成功")
                    if (selectedFurnitureId == f.id) selectedFurnitureId = null
                    clearHistory()
                    reloadData(furnituresToo = true, plan = true)
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "保存失败"))
                }
            }
        }
    }

    fun requestDeleteFurniture(f: Furniture) {
        confirm = FpConfirm(message = "确定删除该家具吗？家具上的物品会解除归属（物品不会被删除）") {
            scope.launch {
                try {
                    env.api.delete<Unit>("/item/furniture/${f.id}")
                    context.itemToast("操作成功")
                    if (selectedFurnitureId == f.id) selectedFurnitureId = null
                    clearHistory()
                    reloadData(furnituresToo = true, plan = true)
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "保存失败"))
                }
            }
        }
    }

    fun jumpToRuler(r: SavedRuler) {
        floorTouched = true
        currentHouseId = r.houseId
        currentFloor = r.floor
        selectedFurnitureId = null
        scope.launch {
            if (loadPlanFor(r.houseId, r.floor, syncMeta = true)) requestFocusRuler(r.id)
        }
    }

    fun requestDeleteRuler(r: SavedRuler) {
        confirm = FpConfirm(message = "确定删除这条尺子吗？") {
            val h = houses.firstOrNull { it.id == r.houseId }
            if (h != null) {
                val existing = floorLevelRulers(parseFloorPlans(h.floorPlans), r.floor)
                val raw = floorPlansWithRulers(h.floorPlans, r.floor, existing.filter { it.id != r.id })
                scope.launch { putFloorPlans(h.id, raw) }
            }
        }
    }

    fun openAddFurniture() {
        editingFurniture = null
        furnPresetRoomId = floorPlan.rooms.firstOrNull()?.id
        showFurnDialog = true
    }

    fun openEditFurniture(f: Furniture) {
        editingFurniture = f
        furnPresetRoomId = f.roomId
        showFurnDialog = true
    }

    fun handleVoiceInput(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) {
            context.itemToast("没听清，请再说一次")
            return
        }
        if (voiceIntentOf(text) == "put") {
            aiText = text
            aiReply = ""
            aiDlg = true
            return
        }
        searchKeyword = text
        startSearch()
    }

    val speechFallbackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (text.isBlank()) context.itemToast("没听清，请再说一次") else handleVoiceInput(text)
        }
    }

    fun launchSystemVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出要找或要放的物品")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { speechFallbackLauncher.launch(intent) }.onFailure {
            context.itemToast("无法使用麦克风，请检查权限")
        }
    }

    fun releaseSpeech(cancelFirst: Boolean) {
        voiceTimeoutJob?.cancel()
        voiceTimeoutJob = null
        speechRecognizer?.let { r ->
            if (cancelFirst) runCatching { r.cancel() }
            runCatching { r.destroy() }
        }
        speechRecognizer = null
        voiceListening = false
    }

    fun stopNativeVoice() {
        if (!voiceListening) return
        voiceTimeoutJob?.cancel()
        voiceTimeoutJob = null
        val r = speechRecognizer
        if (r == null) {
            voiceListening = false
            return
        }
        if (!runCatching { r.stopListening() }.isSuccess) {
            releaseSpeech(true)
            context.itemToast("没听清，请再说一次")
        } else {
            voiceTimeoutJob = scope.launch {
                delay(3_000)
                if (voiceListening) {
                    releaseSpeech(true)
                    context.itemToast("没听清，请再说一次")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun beginNativeVoice() {
        releaseSpeech(true)
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        if (r == null) {
            launchSystemVoice()
            return
        }
        speechRecognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { voiceListening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                releaseSpeech(false)
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没听清，请再说一次"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "无法使用麦克风，请检查权限"
                    else -> "没听清，请再说一次"
                }
                context.itemToast(msg)
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                releaseSpeech(false)
                if (text.isBlank()) context.itemToast("没听清，请再说一次") else handleVoiceInput(text)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        voiceListening = true
        val started = runCatching { r.startListening(intent) }.isSuccess
        if (!started) {
            releaseSpeech(true)
            launchSystemVoice()
            return
        }
        voiceTimeoutJob = scope.launch {
            delay(10_000)
            if (!voiceListening) return@launch
            val current = speechRecognizer
            voiceTimeoutJob = null
            if (current != null) {
                runCatching { current.stopListening() }
                delay(2_000)
                if (voiceListening) {
                    releaseSpeech(true)
                    context.itemToast("没听清，请再说一次")
                }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            beginNativeVoice()
        } else {
            context.itemToast("无法使用麦克风，请检查权限")
        }
    }

    fun toggleVoiceSearch() {
        if (voiceListening) {
            stopNativeVoice()
            return
        }
        if (!loggedIn) return
        if (!manifestDeclaresRecordAudio(context)) {
            // 共享 Manifest 尚未声明 RECORD_AUDIO 时,退回系统语音识别界面(由系统应用录音)
            launchSystemVoice()
            return
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            beginNativeVoice()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceTimeoutJob?.cancel()
            voiceTimeoutJob = null
            speechRecognizer?.let { r ->
                runCatching { r.cancel() }
                runCatching { r.destroy() }
            }
            speechRecognizer = null
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !uploading) {
            uploading = true
            scope.launch {
                val stamp = System.currentTimeMillis()
                val tmp = File(context.cacheDir, "fp_upload_$stamp")
                val rendered = File(context.cacheDir, "fp_upload_${stamp}.png")
                try {
                    val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
                    val input = context.contentResolver.openInputStream(uri) ?: error("无法读取文件")
                    input.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                    val head = withContext(Dispatchers.IO) {
                        runCatching {
                            tmp.inputStream().use { s ->
                                val buf = ByteArray(5)
                                val n = s.read(buf)
                                if (n > 0) String(buf, 0, n, Charsets.US_ASCII) else ""
                            }
                        }.getOrDefault("")
                    }
                    val isPdf = mime == "application/pdf" ||
                        uri.lastPathSegment?.lowercase()?.endsWith(".pdf") == true ||
                        head.startsWith("%PDF")
                    val uploadFile: File
                    val uploadName: String
                    val uploadMime: String
                    if (isPdf) {
                        withContext(Dispatchers.IO) { renderPdfFirstPageToPng(tmp, rendered) }
                        uploadFile = rendered
                        uploadName = "floor-plan.png"
                        uploadMime = "image/png"
                    } else {
                        uploadFile = tmp
                        uploadName = "floorplan.jpg"
                        uploadMime = "image/*"
                    }
                    val part = MultipartBody.Part.createFormData(
                        "file",
                        uploadName,
                        uploadFile.asRequestBody(uploadMime.toMediaTypeOrNull()),
                    )
                    val uploaded = env.api.postMultipart<UploadResult>("/file/upload", listOf(part))
                    val hid = currentHouseId
                    if (hid != null) {
                        val raw = floorPlansWithLevelImage(
                            houses.firstOrNull { it.id == hid }?.floorPlans,
                            currentFloor,
                            uploaded.url,
                        )
                        if (putFloorPlans(hid, raw)) {
                            floorPlan = floorPlan.copy(imageUrl = uploaded.url)
                            context.itemToast("操作成功")
                            tool = FpTool.Select
                            clearHistory()
                            reloadData(housesToo = true, plan = true)
                            fitKey++
                        }
                    }
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "上传失败"))
                } finally {
                    withContext(Dispatchers.IO) {
                        runCatching { tmp.delete() }
                        runCatching { rendered.delete() }
                    }
                    uploading = false
                }
            }
        }
    }

    LaunchedEffect(refreshKey, loggedIn) {
        if (!loggedIn) {
            loading = false
            houses = emptyList()
            floorPlan = FloorPlanData()
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        try {
            val hList = env.api.get<List<House>>("/item/house/list")
            val rList = env.api.get<List<Room>>("/item/room/list")
            val fList = env.api.get<List<Furniture>>("/item/furniture/list")
            houses = hList
            allRooms = rList
            allFurnitures = fList
            var hid = currentHouseId
            if (hid == null || hList.none { it.id == hid }) hid = hList.firstOrNull()?.id
            currentHouseId = hid
            if (hid != null) {
                val house = hList.firstOrNull { it.id == hid }
                if (house != null) {
                    val roomsOfHouse = rList.filter { it.houseId == hid }
                    val nf = if (!floorTouched) pickDefaultFloor(house.floorPlans, roomsOfHouse.map { it.floor }) else currentFloor
                    currentFloor = nf
                    val seq = ++planSeq
                    val fp = env.api.get<FloorPlanData>(
                        "/item/floor-plan",
                        mapOf("houseId" to hid.toString(), "floor" to nf.toString()),
                    )
                    if (seq == planSeq) {
                        floorPlan = fp
                        val root = parseFloorPlans(house.floorPlans)
                        opacity = floorLevelOpacity(root, nf)
                        imageTransform = floorLevelImageTransform(root, nf)
                    }
                } else {
                    floorPlan = FloorPlanData()
                }
            } else {
                floorPlan = FloorPlanData()
                opacity = 1f
                imageTransform = ImageTransform()
            }
            if (pendingFitAfterLoad) {
                pendingFitAfterLoad = false
                fitKey++
            }
        } catch (e: Exception) {
            loadError = fpErrorText(e, "加载失败")
        } finally {
            loading = false
        }
    }

    LaunchedEffect(currentHouseId, currentFloor) {
        // 选中的家具随楼层/房子切换清空;搜索结果保留用于再次定位
        selectedFurnitureId = null
        selectedRoomIds = emptySet()
        roomSelectMode = false
        placement = null
        clearHistory()
    }

    Column(modifier = if (isTablet) Modifier.fillMaxSize() else Modifier.fillMaxSize().paperGround(palette)) {
        if (!isTablet) {
            PageHeader(
                title = if (showResults) "找物品" else "物品定位",
                onBack = goBack,
                actions = {
                    if (loggedIn && !editMode) {
                        if (focusedSearch) {
                            EpHeaderTextAction(if (mapOpen) "返回结果" else "看户型图", palette.brand) { mapOpen = !mapOpen }
                        } else {
                            EpHeaderTextAction("列表", palette.brand) { onOpenList() }
                        }
                    }
                    if (loggedIn && houses.isNotEmpty() && editMode) {
                        EpHeaderTextAction(
                            "撤销",
                            if (undoStack.isNotEmpty() && !historyBusy) palette.brand else palette.text3,
                        ) { if (undoStack.isNotEmpty() && !historyBusy) runHistory(false) }
                        EpHeaderTextAction(
                            "重做",
                            if (redoStack.isNotEmpty() && !historyBusy) palette.brand else palette.text3,
                        ) { if (redoStack.isNotEmpty() && !historyBusy) runHistory(true) }
                    }
                    if (loggedIn && houses.isNotEmpty() && !focusedSearch) {
                        EpHeaderTextAction(if (editMode) "完成" else "编辑", palette.brand) { toggleEdit() }
                    }
                    EpHeaderIconAction { refreshKey++ }
                },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isTablet) {
                            Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
                        } else {
                            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                        },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .then(if (isTablet) Modifier.widthIn(max = 1100.dp).fillMaxWidth() else Modifier.fillMaxWidth())
                        .fillMaxHeight(),
                ) {
                    if (isTablet) {
                        PageHeader(
                            title = if (showResults) "找物品" else "物品定位",
                            onBack = goBack,
                            actions = {
                                if (loggedIn && !editMode) {
                                    if (focusedSearch) {
                                        EpHeaderTextAction(if (mapOpen) "返回结果" else "看户型图", palette.brand) { mapOpen = !mapOpen }
                                    } else {
                                        EpHeaderTextAction("列表", palette.brand) { onOpenList() }
                                    }
                                }
                                if (loggedIn && houses.isNotEmpty() && editMode) {
                                    EpHeaderTextAction(
                                        "撤销",
                                        if (undoStack.isNotEmpty() && !historyBusy) palette.brand else palette.text3,
                                    ) { if (undoStack.isNotEmpty() && !historyBusy) runHistory(false) }
                                    EpHeaderTextAction(
                                        "重做",
                                        if (redoStack.isNotEmpty() && !historyBusy) palette.brand else palette.text3,
                                    ) { if (redoStack.isNotEmpty() && !historyBusy) runHistory(true) }
                                }
                                if (loggedIn && houses.isNotEmpty() && !focusedSearch) {
                                    EpHeaderTextAction(if (editMode) "完成" else "编辑", palette.brand) { toggleEdit() }
                                }
                                EpHeaderIconAction { refreshKey++ }
                            },
                        )
                    }

                    if (!loggedIn) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("登录后即可登记与查找物品", color = palette.text2, fontSize = 14.sp)
                        }
                    } else {
                        if (houses.isNotEmpty()) {
                            WebToolbar {
                                if (!showResults) Box(modifier = Modifier.width(if (isTablet) 180.dp else 150.dp)) {
                                    PickerField(
                                        value = currentHouse?.let { houseDisplayName(it) }.orEmpty(),
                                        placeholder = "请选择房子",
                                        onClick = { if (houses.isNotEmpty()) showHousePick = true },
                                    )
                                }
                                EpInput(
                                    value = searchKeyword,
                                    onValueChange = { v ->
                                        searchKeyword = v.take(100)
                                        clearSearch(keepKeyword = true)
                                    },
                                    modifier = Modifier.width(if (isTablet) 320.dp else 170.dp),
                                    placeholder = "搜物品名/别名/位置/家具/房间",
                                    clearable = true,
                                    leading = { EpGlyphIcon(EpGlyph.Search, palette.text3, size = 16.dp) },
                                    imeAction = ImeAction.Search,
                                    onSubmit = { startSearch() },
                                )
                                EpButton(
                                    text = "搜索",
                                    onClick = { startSearch() },
                                    small = true,
                                    kind = EpButtonKind.Primary,
                                    enabled = searchKeyword.isNotBlank() && !searchBusy,
                                    loading = searchBusy,
                                )
                                FpMicButton(
                                    recording = voiceListening,
                                    enabled = loggedIn,
                                    onClick = { toggleVoiceSearch() },
                                )
                            }
                        }

                        when {
                            loading && houses.isEmpty() -> {
                                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                    LoadingState()
                                }
                            }
                            loadError != null && houses.isEmpty() -> {
                                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                    ErrorState(message = loadError.orEmpty(), onRetry = { refreshKey++ })
                                }
                            }
                            houses.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .epClickable { showHouseDialog = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            modifier = Modifier
                                                .size(96.dp)
                                                .clip(CircleShape)
                                                .background(palette.card.copy(alpha = 0.75f))
                                                .border(1.5.dp, palette.brand.copy(alpha = 0.55f), CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            EpGlyphIcon(EpGlyph.Plus, palette.brand, size = 40.dp)
                                        }
                                        Spacer(Modifier.height(14.dp))
                                        Text("还没有房子，点击中间加号添加一个吧", color = palette.text2, fontSize = 14.sp)
                                    }
                                }
                            }
                            showResults -> {
                                Column(
                                    Modifier.fillMaxWidth().weight(1f)
                                        .verticalScroll(rememberScrollState()).padding(14.dp),
                                ) {
                                    when {
                                        !searched && !searchFailure && !searchBusy -> Text(
                                            "输入物品名称、别名或位置，查找后点结果在户型图中定位",
                                            color = palette.text2, fontSize = 14.sp,
                                        )
                                        searchBusy && !aiSearching -> LoadingState()
                                        else -> ItemSearchResults(
                                            searchResults, searchSource, searchFailure, aiSearching,
                                            searched, ::startSearch, ::locateItem,
                                        )
                                    }
                                }
                            }
                            else -> {
                                val displayFurnitures = if (floorDesigned) floorPlan.furnitures else emptyList()
                                val displayItems = if (floorDesigned) floorPlan.items else emptyList()
                                val highlightIds = searchResults.map { it.id }.toSet()
                                val callbacks = FpCanvasCallbacks(
                                    onSaveRoom = { id, poly -> applyRoomGeometry(id, poly) },
                                    onSaveRooms = { list -> applyRoomGeometries(list) },
                                    onSaveRoomMove = { id, poly, moved -> applyRoomMoveWithFurniture(id, poly, moved) },
                                    onSaveFurniture = { id, x, y, w, h, rid -> applyFurnitureGeometry(id, x, y, w, h, rid) },
                                    onSaveImageTransform = { img -> applyImageTransform(img) },
                                    onSaveRulers = { list -> applyRulers(list) },
                                    onDeleteRuler = { r ->
                                        val remaining = currentRulers.filter { it.id != r.id }
                                        if (remaining.size != currentRulers.size) applyRulers(remaining)
                                    },
                                    onCreateRoom = { poly ->
                                        tool = FpTool.Select
                                        placement = null
                                        roomSeed = FpRoomSeed(
                                            presetFloor = currentFloor,
                                            presetGeometry = polyToJson(poly),
                                            houseId = currentHouseId,
                                        )
                                    },
                                    onCutRoom = { roomId, a, b -> cutRoom(roomId, a, b) },
                                    onGlueRooms = { a, b -> glueRooms(a, b) },
                                    onCalibrate = { px -> promptCalibrate(px) },
                                    onEditEdge = { roomId, edge -> promptEditEdge(roomId, edge) },
                                    onRenameRoom = { roomId -> promptRenameRoom(roomId) },
                                    onRenameFurniture = { id -> promptRenameFurniture(id) },
                                    onSelectFurniture = { id -> selectedFurnitureId = id },
                                    onEditFurnitureItems = { id -> furnItemsId = id },
                                    onPlace = { world, rid -> handlePlace(world, rid) },
                                    onToast = { msg -> context.itemToast(msg) },
                                )
                                val canvasBlock: @Composable () -> Unit = {
                                    FpCanvas(
                                        edit = editMode,
                                        tool = tool,
                                        rooms = floorPlan.rooms,
                                        furnitures = displayFurnitures,
                                        items = displayItems,
                                        imageUrl = floorPlan.imageUrl,
                                        opacity = opacity,
                                        scale = if (floorPlan.scale > 0.0) floorPlan.scale else 100.0,
                                        imageTransform = imageTransform,
                                        rulers = currentRulers,
                                        highlightIds = highlightIds,
                                        selectedFurnitureId = selectedFurnitureId,
                                        placement = placement,
                                        fitKey = fitKey,
                                        focusItemId = focusItemId,
                                        focusRulerId = focusRulerId,
                                        focusSeq = focusSeq,
                                        floorKey = "$currentHouseId:$currentFloor",
                                        finishPolyKey = finishPolyKey,
                                        floors = floors,
                                        currentFloor = currentFloor,
                                        searchResults = if (focusedSearch) emptyList() else searchResults,
                                        searchSource = searchSource,
                                        searched = !focusedSearch && searched,
                                        aiSearching = !focusedSearch && aiSearching,
                                        searchFailure = !focusedSearch && searchFailure,
                                        onRetrySearch = { startSearch() },
                                        onLocateItem = { row -> locateItem(row) },
                                        onToggleEdit = { toggleEdit() },
                                        onSwitchFloor = { f ->
                                            floorTouched = true
                                            if (f != currentFloor) {
                                                currentFloor = f
                                                scope.launch { currentHouseId?.let { loadPlanFor(it, f, syncMeta = true) } }
                                            }
                                        },
                                        onAddFloor = {
                                            val h = currentHouse
                                            if (h != null) {
                                                val nf = (floors.maxOrNull() ?: 0) + 1
                                                val raw = floorPlansAddEmptyFloor(h.floorPlans, nf)
                                                scope.launch {
                                                    if (putFloorPlans(h.id, raw)) {
                                                        currentFloor = nf
                                                        floorTouched = true
                                                        loadPlanFor(h.id, nf, syncMeta = true)
                                                        fitKey++
                                                    }
                                                }
                                            }
                                        },
                                        onSwapFloor = { a, b ->
                                            val h = currentHouse
                                            if (h != null) {
                                                val all = floors.toList()
                                                val parsed = parseFloorPlans(h.floorPlans)
                                                val base = floorOrder(parsed).filter { it in all }.toMutableList()
                                                all.forEach { if (it !in base) base.add(it) }
                                                val ia = base.indexOf(a)
                                                val ib = base.indexOf(b)
                                                if (ia >= 0 && ib >= 0) {
                                                    val tmp = base[ia]
                                                    base[ia] = base[ib]
                                                    base[ib] = tmp
                                                    val raw = withFloorOrder(h.floorPlans, base)
                                                    scope.launch { putFloorPlans(h.id, raw) }
                                                }
                                            }
                                        },
                                        onRenameFloor = { f -> openRenameFloor(f) },
                                        onDeleteFloor = { f -> requestDeleteFloor(f) },
                                        onCancelPlacement = { placement = null },
                                        callbacks = callbacks,
                                    )
                                }
                                val sidebarBlock: @Composable (Modifier) -> Unit = { modifier ->
                                    FpSidebar(
                                        tool = tool,
                                        toolHint = toolHintOf(tool),
                                        floorPlan = floorPlan,
                                        allFurnitures = allFurnitures,
                                        opacity = opacity,
                                        onOpacityChange = { opacity = it },
                                        onOpacityCommit = {
                                            val hid = currentHouseId
                                            if (hid != null) {
                                                val raw = floorPlansWithOpacity(
                                                    houses.firstOrNull { it.id == hid }?.floorPlans,
                                                    currentFloor,
                                                    opacity,
                                                )
                                                scope.launch { putFloorPlans(hid, raw) }
                                            }
                                        },
                                        sidebarTab = sidebarTab,
                                        onTabChange = { sidebarTab = it },
                                        selectedRoomIds = selectedRoomIds,
                                        roomSelectMode = roomSelectMode,
                                        onToggleRoomSelect = { id ->
                                            selectedRoomIds = if (id in selectedRoomIds) selectedRoomIds - id else selectedRoomIds + id
                                        },
                                        onRoomSelectMode = { on ->
                                            roomSelectMode = on
                                            if (!on) selectedRoomIds = emptySet()
                                        },
                                        placement = placement,
                                        uploading = uploading,
                                        onToolPick = { t ->
                                            if (t == FpTool.Calibrate && tool != FpTool.Calibrate) placement = null
                                            if (t == FpTool.Ruler && tool != FpTool.Ruler) placement = null
                                            pickTool(t)
                                        },
                                        onUpload = { if (!uploading) uploadLauncher.launch(arrayOf("image/*", "application/pdf")) },
                                        onArmPreset = { p ->
                                            placement = if (placement?.type == p.type) null else FpPlacement(type = p.type)
                                            tool = FpTool.Select
                                        },
                                        onArmLibrary = { f ->
                                            placement = if (placement?.furniture?.id == f.id) null else FpPlacement(furniture = f)
                                            tool = FpTool.Select
                                        },
                                        onCancelPlacement = { placement = null },
                                        onOpenAddFurniture = { openAddFurniture() },
                                        onEditFurniture = { f -> openEditFurniture(f) },
                                        onRenameFurniture = { f -> promptRenameFurniture(f.id) },
                                        onUnplaceFurniture = { f -> requestUnplaceFurniture(f) },
                                        onDeleteFurniture = { f -> requestDeleteFurniture(f) },
                                        onDuplicateRoom = { r -> duplicateRoom(r) },
                                        onDeleteRoom = { r -> requestDeleteRoom(r) },
                                        onBatchDeleteRooms = { requestBatchDeleteRooms() },
                                        savedRulers = savedRulers,
                                        onJumpRuler = { r -> jumpToRuler(r) },
                                        onDeleteRuler = { r -> requestDeleteRuler(r) },
                                        modifier = modifier,
                                    )
                                }

                                if (isTablet) {
                                    Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                        if (editMode) {
                                            sidebarBlock(Modifier.width(220.dp).fillMaxHeight())
                                            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border))
                                        }
                                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                            canvasBlock()
                                        }
                                    }
                                } else {
                                    Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                            canvasBlock()
                                        }
                                        if (editMode) {
                                            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                                            sidebarBlock(Modifier.fillMaxWidth().heightIn(max = 280.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHousePick) {
        ChoiceDialog(
            title = "请选择房子",
            options = houses.map { it.id as Long? to houseDisplayName(it) },
            selected = currentHouseId,
            onDismiss = { showHousePick = false },
            onSelect = { picked ->
                if (picked != null && picked != currentHouseId) {
                    val h = houses.firstOrNull { it.id == picked }
                    if (h != null) {
                        val roomsOfHouse = allRooms.filter { it.houseId == picked }
                        val nf = pickDefaultFloor(h.floorPlans, roomsOfHouse.map { it.floor })
                        currentHouseId = picked
                        currentFloor = nf
                        selectedFurnitureId = null
                        scope.launch { loadPlanFor(picked, nf, syncMeta = true) }
                        fitKey++
                    }
                }
            },
        )
    }

    if (showHouseDialog) {
        HouseEditDialog(
            house = null,
            onDismiss = { showHouseDialog = false },
            onSaved = {
                pendingFitAfterLoad = true
                refreshKey++
            },
        )
    }

    roomSeed?.let { seed ->
        RoomEditDialog(
            room = null,
            houses = houses,
            presetHouseId = seed.houseId ?: currentHouseId,
            presetName = seed.presetName,
            presetFloor = seed.presetFloor,
            presetNote = seed.presetNote,
            presetGeometry = seed.presetGeometry,
            onDismiss = { roomSeed = null },
            onSaved = { savedFloor ->
                currentFloor = savedFloor
                floorTouched = true
                clearHistory()
                scope.launch { reloadData(roomsToo = true, plan = true) }
            },
        )
    }

    if (showFurnDialog) {
        FurnitureEditDialog(
            furniture = editingFurniture,
            rooms = allRooms,
            presetRoomId = furnPresetRoomId,
            onDismiss = {
                showFurnDialog = false
                editingFurniture = null
            },
            onSaved = {
                clearHistory()
                scope.launch { reloadData(furnituresToo = true, plan = true) }
            },
        )
    }

    furnItemsId?.let { fid ->
        FurnItemsDialog(
            furnitureId = fid,
            floorPlan = floorPlan,
            onDismiss = { furnItemsId = null },
            onSaved = { scope.launch { reloadData(furnituresToo = true, plan = true) } },
        )
    }

    if (aiDlg) {
        AiRegisterDialog(
            text = aiText,
            onTextChange = { aiText = it },
            reply = aiReply.ifBlank { null },
            putting = aiPutting,
            onDismiss = { if (!aiPutting) aiDlg = false },
            onConfirm = {
                val text = aiText.trim()
                if (text.isBlank() || aiPutting) return@AiRegisterDialog
                aiPutting = true
                scope.launch {
                    try {
                        val res = env.api.post<AiPutResponse, AiPutPayload>("/item/ai/put", AiPutPayload(text))
                        val reply = res.reply.orEmpty().ifBlank { "操作成功" }
                        aiReply = reply
                        context.itemToast(reply)
                        reloadData(housesToo = true, roomsToo = true, furnituresToo = true, plan = true)
                    } catch (e: Exception) {
                        context.itemToast((e as? ApiError)?.userMessage ?: "识别失败")
                    } finally {
                        aiPutting = false
                    }
                }
            },
        )
    }

    prompt?.let { p ->
        FpPromptDialog(prompt = p, onDismiss = { prompt = null })
    }

    confirm?.let { c ->
        EpConfirmDialog(
            title = c.title,
            message = c.message,
            onDismiss = { confirm = null },
            onConfirm = {
                confirm = null
                c.onConfirm()
            },
        )
    }
}

@Composable
private fun FpMicButton(recording: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val desc = if (recording) "录音中，点击结束" else "语音找物"
    val bg = if (recording) palette.danger.copy(alpha = 0.12f) else palette.card
    val fg = when {
        !enabled -> palette.text3.copy(alpha = 0.5f)
        recording -> palette.danger
        else -> palette.text2
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(
                1.dp,
                if (recording) palette.danger.copy(alpha = 0.45f) else palette.border,
                RoundedCornerShape(8.dp),
            )
            .semantics { contentDescription = desc }
            .epClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val sw = 1.6.dp.toPx()
            drawRoundRect(
                color = fg,
                topLeft = Offset(cx - w * 0.16f, h * 0.06f),
                size = Size(w * 0.32f, h * 0.48f),
                cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
                style = Stroke(width = sw),
            )
            drawArc(
                color = fg,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(cx - w * 0.32f, h * 0.3f),
                size = Size(w * 0.64f, h * 0.52f),
                style = Stroke(width = sw, cap = StrokeCap.Round),
            )
            drawLine(fg, Offset(cx, h * 0.82f), Offset(cx, h * 0.94f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(fg, Offset(cx - w * 0.2f, h * 0.94f), Offset(cx + w * 0.2f, h * 0.94f), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun FpPromptDialog(prompt: FpPrompt, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    var input by remember(prompt) { mutableStateOf(prompt.initial) }
    fun submit() {
        val value = input.trim()
        if (value.isEmpty()) return
        prompt.onConfirm(value)
        onDismiss()
    }
    EpDialog(
        title = prompt.title,
        onDismiss = onDismiss,
        width = 380.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "确定",
                onClick = { submit() },
                enabled = input.isNotBlank(),
                dialog = true,
                kind = EpButtonKind.Primary,
            )
        },
    ) {
        Text(text = prompt.message, color = palette.text2, fontSize = 13.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(10.dp))
        EpInput(
            value = input,
            onValueChange = { input = it },
            placeholder = prompt.initial,
            keyboardType = prompt.keyboardType,
            onSubmit = { submit() },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FpSidebar(
    tool: FpTool,
    toolHint: String,
    floorPlan: FloorPlanData,
    allFurnitures: List<Furniture>,
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    onOpacityCommit: () -> Unit,
    sidebarTab: String,
    onTabChange: (String) -> Unit,
    selectedRoomIds: Set<Long>,
    roomSelectMode: Boolean,
    onToggleRoomSelect: (Long) -> Unit,
    onRoomSelectMode: (Boolean) -> Unit,
    placement: FpPlacement?,
    uploading: Boolean,
    onToolPick: (FpTool) -> Unit,
    onUpload: () -> Unit,
    onArmPreset: (FurnPreset) -> Unit,
    onArmLibrary: (Furniture) -> Unit,
    onCancelPlacement: () -> Unit,
    onOpenAddFurniture: () -> Unit,
    onEditFurniture: (Furniture) -> Unit,
    onRenameFurniture: (Furniture) -> Unit,
    onUnplaceFurniture: (Furniture) -> Unit,
    onDeleteFurniture: (Furniture) -> Unit,
    onDuplicateRoom: (Room) -> Unit,
    onDeleteRoom: (Room) -> Unit,
    onBatchDeleteRooms: () -> Unit,
    savedRulers: List<SavedRuler>,
    onJumpRuler: (SavedRuler) -> Unit,
    onDeleteRuler: (SavedRuler) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val scroll = rememberScrollState()
    val libraryFurnitures = allFurnitures.filter { it.roomId == null }
    val floorFurnitures = floorPlan.furnitures
    val roomNameById = floorPlan.rooms.associate { it.id to it.name }
    val itemCountByFurn = floorPlan.items.groupingBy { it.furnitureId ?: -1L }.eachCount()

    Column(
        modifier = modifier
            .background(palette.card)
            .verticalScroll(scroll)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("rooms" to "房间", "furnitures" to "家具").forEach { (key, label) ->
                val active = sidebarTab == key
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onTabChange(key) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = label,
                        color = if (active) palette.brand else palette.text2,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(2.dp)
                            .background(if (active) palette.brand else Color.Transparent),
                    )
                }
            }
        }

        if (sidebarTab == "rooms") {
            if (toolHint.isNotBlank()) {
                Text(
                    text = toolHint,
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.brand.copy(alpha = 0.09f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val toolWidth = 60.dp
                val toolButton: @Composable (FpTool) -> Unit = { t ->
                    val active = tool == t
                    Box(
                        modifier = Modifier
                            .width(toolWidth)
                            .height(42.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) palette.brand else palette.card2)
                            .border(1.dp, if (active) palette.brand else palette.border, RoundedCornerShape(9.dp))
                            .epClickable { onToolPick(t) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = t.label,
                            color = if (active) palette.brandText else palette.text,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
                toolButton(FpTool.DrawRect)
                toolButton(FpTool.DrawPoly)
                toolButton(FpTool.Cut)
                toolButton(FpTool.Glue)
                Box(
                    modifier = Modifier
                        .width(toolWidth)
                        .height(42.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.card2)
                        .border(1.dp, palette.border, RoundedCornerShape(9.dp))
                        .epClickable(enabled = !uploading) { onUpload() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "上传底图",
                        color = if (uploading) palette.text3 else palette.text,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                toolButton(FpTool.Calibrate)
                toolButton(FpTool.Ruler)
                if (!floorPlan.imageUrl.isNullOrBlank()) {
                    toolButton(FpTool.Image)
                }
            }
            if (!floorPlan.imageUrl.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("底图不透明度", color = palette.text2, fontSize = 12.sp)
                    Slider(
                        value = opacity,
                        onValueChange = onOpacityChange,
                        onValueChangeFinished = onOpacityCommit,
                        valueRange = 0.1f..1f,
                        steps = 17,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.brand,
                            activeTrackColor = palette.brand,
                            inactiveTrackColor = palette.border,
                        ),
                        modifier = Modifier.weight(1f).height(28.dp),
                    )
                }
            }
            if (savedRulers.isNotEmpty()) {
                Text(
                    text = "已保存的尺子",
                    color = palette.text3,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                )
                savedRulers.forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).epClickable { onJumpRuler(r) },
                        ) {
                            Text(r.houseName, color = palette.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${r.floor}F · ${r.meters} m", color = palette.text3, fontSize = 11.sp)
                        }
                        Box(
                            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).epClickable { onDeleteRuler(r) },
                            contentAlignment = Alignment.Center,
                        ) {
                            EpGlyphIcon(EpGlyph.Delete, palette.danger, size = 15.dp)
                        }
                    }
                }
            }
            if (floorPlan.rooms.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "房间",
                        color = palette.text3,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (!roomSelectMode) {
                        Text(
                            text = "多选",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onRoomSelectMode(true) }.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    } else {
                        Text(
                            text = "删除(${selectedRoomIds.size})",
                            color = if (selectedRoomIds.isEmpty()) palette.text3 else palette.danger,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .epClickable(enabled = selectedRoomIds.isNotEmpty()) { onBatchDeleteRooms() }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            text = "取消",
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onRoomSelectMode(false) }.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
                floorPlan.rooms.forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (roomSelectMode && r.id in selectedRoomIds) palette.brand else Color.Transparent)
                                .border(1.dp, if (roomSelectMode) palette.brand.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(4.dp))
                                .epClickable(enabled = roomSelectMode) { onToggleRoomSelect(r.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (roomSelectMode && r.id in selectedRoomIds) {
                                Text("✓", color = palette.brandText, fontSize = 11.sp)
                            }
                        }
                        Text(
                            text = r.name,
                            color = palette.text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "复制",
                            color = palette.text2,
                            fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onDuplicateRoom(r) }.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                        Text(
                            text = "删除",
                            color = palette.danger,
                            fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onDeleteRoom(r) }.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        } else {
            EpButton(text = "添加家具", onClick = onOpenAddFurniture, small = true, kind = EpButtonKind.Primary, modifier = Modifier.fillMaxWidth())
            Text(
                text = "家具预设(拖入画布)",
                color = palette.text3,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val cell = 44.dp
                FURN_PRESETS.forEach { p ->
                    val active = placement?.type == p.type
                    Box(
                        modifier = Modifier
                            .width(cell)
                            .height(cell)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) palette.brand.copy(alpha = 0.15f) else palette.card2)
                            .border(1.dp, if (active) palette.brand else palette.border, RoundedCornerShape(8.dp))
                            .epClickable { onArmPreset(p) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = p.type,
                            color = if (active) palette.brand else palette.text,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (placement != null) {
                Text(
                    text = "点击画布摆放：${placement.type ?: placement.furniture?.name.orEmpty()}（点此取消）",
                    color = palette.brand,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).epClickable { onCancelPlacement() }.padding(vertical = 3.dp),
                )
            }
            Text(
                text = "已摆放家具",
                color = palette.text3,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
            )
            floorFurnitures.forEach { f ->
                SidebarFurnRow(
                    furniture = f,
                    roomName = f.roomId?.let { roomNameById[it] }.orEmpty(),
                    itemCount = itemCountByFurn[f.id] ?: 0,
                    showRoom = true,
                    libraryMode = false,
                    armed = placement?.furniture?.id == f.id,
                    onRename = { onRenameFurniture(f) },
                    onEdit = { onEditFurniture(f) },
                    onUnplace = { onUnplaceFurniture(f) },
                    onDelete = { onDeleteFurniture(f) },
                    onArm = { onArmLibrary(f) },
                )
            }
            if (floorFurnitures.isEmpty()) {
                Text("还没有物品", color = palette.text2, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
            }
            Text(
                text = "仓库",
                color = palette.text3,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
            )
            if (libraryFurnitures.isNotEmpty()) {
                Text("拖拽家具到画板摆放", color = palette.text3, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            libraryFurnitures.forEach { f ->
                SidebarFurnRow(
                    furniture = f,
                    roomName = "",
                    itemCount = itemCountByFurn[f.id] ?: 0,
                    showRoom = false,
                    libraryMode = true,
                    armed = placement?.furniture?.id == f.id,
                    onRename = { onRenameFurniture(f) },
                    onEdit = { onEditFurniture(f) },
                    onUnplace = { onUnplaceFurniture(f) },
                    onDelete = { onDeleteFurniture(f) },
                    onArm = { onArmLibrary(f) },
                )
            }
            if (libraryFurnitures.isEmpty()) {
                Text("还没有物品", color = palette.text2, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun SidebarFurnRow(
    furniture: Furniture,
    roomName: String,
    itemCount: Int,
    showRoom: Boolean,
    libraryMode: Boolean,
    armed: Boolean,
    onRename: () -> Unit,
    onEdit: () -> Unit,
    onUnplace: () -> Unit,
    onDelete: () -> Unit,
    onArm: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = furniture.name,
                color = if (armed) palette.brand else palette.text,
                fontSize = 13.sp,
                fontWeight = if (armed) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).epClickable { onRename() },
            )
            if (libraryMode) {
                Text(
                    text = "摆放",
                    color = palette.brand,
                    fontSize = 11.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onArm() }.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            Text(
                text = "编辑",
                color = palette.text2,
                fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onEdit() }.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            Text(
                text = "删除",
                color = palette.danger,
                fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { if (libraryMode) onDelete() else onUnplace() }.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showRoom && roomName.isNotBlank()) {
                Text(
                    text = roomName,
                    color = palette.text2,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(palette.card2)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            if (!furniture.note.isNullOrBlank()) {
                Text(
                    text = furniture.note.orEmpty(),
                    color = palette.text3,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Text("$itemCount 件物品", color = palette.text3, fontSize = 11.sp)
        }
    }
}

@Composable
private fun FpCanvas(
    edit: Boolean,
    tool: FpTool,
    rooms: List<Room>,
    furnitures: List<Furniture>,
    items: List<FloorItem>,
    imageUrl: String?,
    opacity: Float,
    scale: Double,
    imageTransform: ImageTransform,
    rulers: List<PlanRuler>,
    highlightIds: Set<Long>,
    selectedFurnitureId: Long?,
    placement: FpPlacement?,
    fitKey: Int,
    focusItemId: Long?,
    focusRulerId: String?,
    focusSeq: Int,
    floorKey: String,
    finishPolyKey: Int,
    floors: List<Int>,
    currentFloor: Int,
    searchResults: List<ItemRow>,
    searchSource: String,
    searched: Boolean,
    aiSearching: Boolean,
    searchFailure: Boolean,
    onRetrySearch: () -> Unit,
    onLocateItem: (ItemRow) -> Unit,
    onToggleEdit: () -> Unit,
    onSwitchFloor: (Int) -> Unit,
    onAddFloor: () -> Unit,
    onSwapFloor: (Int, Int) -> Unit,
    onRenameFloor: (Int) -> Unit,
    onDeleteFloor: (Int) -> Unit,
    onCancelPlacement: () -> Unit,
    callbacks: FpCanvasCallbacks,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    var viewK by remember { mutableFloatStateOf(1f) }
    var viewTx by remember { mutableFloatStateOf(0f) }
    var viewTy by remember { mutableFloatStateOf(0f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var imgLocal by remember { mutableStateOf(imageTransform) }
    var fitPending by remember { mutableStateOf(true) }
    var handledFocusSeq by remember { mutableIntStateOf(0) }
    var roomDragPolys by remember { mutableStateOf<Map<Long, List<Pt>>>(emptyMap()) }
    var furnDragMap by remember { mutableStateOf<Map<Long, Furniture>>(emptyMap()) }
    var drawRect by remember { mutableStateOf<Pair<Pt, Pt>?>(null) }
    var drawPoly by remember { mutableStateOf<List<Pt>>(emptyList()) }
    var mouseWorld by remember { mutableStateOf<Pt?>(null) }
    var cutStart by remember { mutableStateOf<BoundaryHit?>(null) }
    var glueStart by remember { mutableStateOf<GlueStart?>(null) }
    var calibFirst by remember { mutableStateOf<Pt?>(null) }
    var calibLine by remember { mutableStateOf<Pair<Pt, Pt>?>(null) }
    var rulerFirst by remember { mutableStateOf<Pt?>(null) }
    var thumbCollapsed by remember { mutableStateOf(false) }
    var snapLine by remember { mutableStateOf<FpSnapLine?>(null) }
    var snapHint by remember { mutableStateOf<String?>(null) }
    var placeDragWorld by remember { mutableStateOf<Pt?>(null) }

    val imgUrl = imageUrl?.takeIf { it.isNotBlank() }?.let { AppConfig.fileUrl(it) }
    val painter = rememberAsyncImagePainter(
        model = imgUrl?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() },
    )
    val painterState = painter.state
    val imgSize: IntSize? = if (imgUrl != null && painterState is AsyncImagePainter.State.Success) {
        val sz = painter.intrinsicSize
        if (sz.width.isFinite() && sz.height.isFinite() && sz.width > 0f && sz.height > 0f) {
            IntSize(sz.width.toInt(), sz.height.toInt())
        } else {
            null
        }
    } else {
        null
    }
    val imageReady = imgUrl == null || painterState is AsyncImagePainter.State.Success || painterState is AsyncImagePainter.State.Error
    val floorDesigned = !imageUrl.isNullOrBlank() || rooms.any { parsePoly(it.geometry).size >= 3 }
    val visibleItems = remember(items, furnitures, rooms, edit, highlightIds, selectedFurnitureId) {
        if (edit) {
            emptyList()
        } else {
            items.filter { it.id in highlightIds || (selectedFurnitureId != null && it.furnitureId == selectedFurnitureId) }
                .map { absoluteItem(it, furnitures, rooms) }
        }
    }
    val data = FpCanvasData(
        edit = edit,
        tool = tool,
        rooms = rooms,
        furnitures = furnitures,
        items = items,
        imageUrl = imageUrl,
        scale = scale,
        imgSize = imgSize,
        imgLocal = imgLocal,
        rulers = rulers,
        highlightIds = highlightIds,
        selectedFurnitureId = selectedFurnitureId,
        placement = placement,
        floorDesigned = floorDesigned,
    )
    val latestData = rememberUpdatedState(data)
    val latestCb = rememberUpdatedState(callbacks)

    LaunchedEffect(imageTransform) { imgLocal = imageTransform }
    LaunchedEffect(floorKey) {
        roomDragPolys = emptyMap()
        furnDragMap = emptyMap()
        drawRect = null
        drawPoly = emptyList()
        mouseWorld = null
        cutStart = null
        glueStart = null
        calibFirst = null
        calibLine = null
        rulerFirst = null
        snapLine = null
        snapHint = null
        placeDragWorld = null
    }
    var prevTool by remember { mutableStateOf(tool) }
    var prevFinishKey by remember { mutableIntStateOf(finishPolyKey) }
    LaunchedEffect(tool, edit, finishPolyKey) {
        if (finishPolyKey != prevFinishKey) {
            val pts = drawPoly
            drawPoly = emptyList()
            if (pts.size >= 4) latestCb.value.onCreateRoom(pts)
            prevFinishKey = finishPolyKey
        }
        if (tool != prevTool || !edit) {
            cutStart = null
            glueStart = null
            calibFirst = null
            calibLine = null
            rulerFirst = null
            drawRect = null
            mouseWorld = null
            snapLine = null
            snapHint = null
            placeDragWorld = null
            if (tool != FpTool.DrawPoly) drawPoly = emptyList()
            prevTool = tool
        }
    }
    LaunchedEffect(fitKey) { fitPending = true }
    LaunchedEffect(fitPending, imageReady, imgSize, canvasSize) {
        if (fitPending && canvasSize.width > 0 && canvasSize.height > 0 && imageReady) {
            fitPending = false
            val w = canvasSize.width.toFloat()
            val h = canvasSize.height.toFloat()
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            var any = false
            fun include(x: Float, y: Float) {
                any = true
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
            rooms.forEach { room ->
                val poly = parsePoly(room.geometry)
                if (poly.size >= 3) poly.forEach { include(it.x, it.y) }
            }
            furnitures.filter { it.placed() }.forEach { f ->
                include(f.fx(), f.fy())
                include(f.fx() + f.fw(), f.fy() + f.fh())
            }
            if (imgSize != null) {
                include(imgLocal.x, imgLocal.y)
                include(imgLocal.x + imgSize.width * imgLocal.k, imgLocal.y + imgSize.height * imgLocal.k)
            }
            if (!any) {
                minX = 0f
                minY = 0f
                maxX = 1000f
                maxY = 700f
            }
            val bw = (maxX - minX).takeIf { it > 1f } ?: 1000f
            val bh = (maxY - minY).takeIf { it > 1f } ?: 700f
            val k = min(w / bw, h / bh) * 0.85f
            viewK = k
            viewTx = (w - bw * k) / 2f - minX * k
            viewTy = (h - bh * k) / 2f - minY * k
        }
    }
    LaunchedEffect(focusSeq, focusItemId, focusRulerId, floorKey, imageReady, canvasSize) {
        if (focusSeq <= 0 || focusSeq == handledFocusSeq) return@LaunchedEffect
        if (!imageReady || canvasSize.width <= 0 || canvasSize.height <= 0) return@LaunchedEffect
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        var target: Offset? = null
        if (focusRulerId != null) {
            val r = rulers.firstOrNull { it.id == focusRulerId }
            if (r != null) target = Offset((r.a.x + r.b.x) / 2f, (r.a.y + r.b.y) / 2f)
        } else if (focusItemId != null) {
            val item = items.firstOrNull { it.id == focusItemId }
            if (item != null) {
                val abs = absoluteItem(item, furnitures, rooms)
                if (abs.ax != 0f || abs.ay != 0f) {
                    target = Offset(abs.ax, abs.ay)
                } else if (item.furnitureId != null) {
                    val f = furnitures.firstOrNull { it.id == item.furnitureId }
                    if (f != null && f.placed()) target = Offset(f.fx() + f.fw() / 2f, f.fy() + f.fh() / 2f)
                } else {
                    val rid = item.roomId
                    val r = rooms.firstOrNull { it.id == rid }
                    val poly = parsePoly(r?.geometry)
                    if (poly.size >= 3) {
                        val bb = polyBBox(poly)
                        target = Offset(bb.cx, bb.cy)
                    }
                }
            }
        }
        handledFocusSeq = focusSeq
        if (target != null) {
            val nk = clamp(max(viewK, 1.6f), 0.1f, 8f)
            viewK = nk
            viewTx = w / 2f - target.x * nk
            viewTy = h / 2f - target.y * nk
        } else {
            fitPending = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF6EFE4))
            .onSizeChanged { canvasSize = it },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(edit, tool, floorKey) {
                    val slop = viewConfiguration.touchSlop
                    var lastTapAt = 0L
                    var lastTapPos = Offset.Zero

                    fun screenOf(p: Pt): Offset = Offset(p.x * viewK + viewTx, p.y * viewK + viewTy)
                    fun worldOf(s: Offset): Pt = Pt((s.x - viewTx) / viewK, (s.y - viewTy) / viewK)
                    fun currentPolys(): Map<Long, List<Pt>> {
                        val d0 = latestData.value
                        val base = d0.rooms.associate { it.id to parsePoly(it.geometry) }
                        if (roomDragPolys.isEmpty()) return base
                        return base + roomDragPolys
                    }
                    fun dist(a: Offset, b: Offset): Float = hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()

                    fun vertexAt(screen: Offset, polys: Map<Long, List<Pt>>): Pair<Long, Int>? {
                        val th = 22.dp.toPx()
                        var best: Pair<Long, Int>? = null
                        var bd = th
                        latestData.value.rooms.asReversed().forEach { room ->
                            val poly = polys[room.id] ?: emptyList()
                            poly.forEachIndexed { i, p ->
                                val d = dist(screen, screenOf(p))
                                if (d <= bd) {
                                    bd = d
                                    best = room.id to i
                                }
                            }
                        }
                        return best
                    }
                    fun edgeMidAt(screen: Offset, polys: Map<Long, List<Pt>>): Pair<Long, Int>? {
                        val th = 18.dp.toPx()
                        var best: Pair<Long, Int>? = null
                        var bd = th
                        latestData.value.rooms.asReversed().forEach { room ->
                            val poly = polys[room.id] ?: emptyList()
                            if (poly.size >= 2) {
                                for (i in poly.indices) {
                                    val a = screenOf(poly[i])
                                    val b = screenOf(poly[(i + 1) % poly.size])
                                    val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                                    val d = dist(screen, mid)
                                    if (d <= bd) {
                                        bd = d
                                        best = room.id to i
                                    }
                                }
                            }
                        }
                        return best
                    }
                    fun dimLabelAt(screen: Offset, polys: Map<Long, List<Pt>>): Pair<Long, Int>? {
                        val th = 18.dp.toPx()
                        var best: Pair<Long, Int>? = null
                        var bd = th
                        latestData.value.rooms.asReversed().forEach { room ->
                            val poly = polys[room.id] ?: emptyList()
                            if (poly.size >= 2) {
                                for (i in poly.indices) {
                                    val a = screenOf(poly[i])
                                    val b = screenOf(poly[(i + 1) % poly.size])
                                    val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f - 9.dp.toPx())
                                    val d = dist(screen, mid)
                                    if (d <= bd) {
                                        bd = d
                                        best = room.id to i
                                    }
                                }
                            }
                        }
                        return best
                    }
                    fun roomLabelAt(screen: Offset, polys: Map<Long, List<Pt>>): Long? {
                        val th = 20.dp.toPx()
                        var best: Long? = null
                        var bd = th
                        latestData.value.rooms.asReversed().forEach { room ->
                            val poly = polys[room.id] ?: emptyList()
                            if (poly.size >= 3 && room.name.isNotBlank()) {
                                val bb = polyBBox(poly)
                                val c = screenOf(Pt(bb.cx, bb.cy))
                                val d = dist(screen, c)
                                if (d <= bd) {
                                    bd = d
                                    best = room.id
                                }
                            }
                        }
                        return best
                    }
                    fun furnLabelAt(screen: Offset, polys: Map<Long, List<Pt>>): Long? {
                        val th = 20.dp.toPx()
                        var best: Long? = null
                        var bd = th
                        latestData.value.furnitures.asReversed().forEach { f ->
                            if (f.placed() && f.name.isNotBlank() && f.fw() > 40f && f.fh() > 18f) {
                                val c = screenOf(Pt(f.fx() + f.fw() / 2f, f.fy() + f.fh() / 2f))
                                val d = dist(screen, c)
                                if (d <= bd) {
                                    bd = d
                                    best = f.id
                                }
                            }
                        }
                        return best
                    }
                    fun furnHandleAt(screen: Offset, f: Furniture): String? {
                        if (!f.placed()) return null
                        val x = f.fx()
                        val y = f.fy()
                        val w = f.fw()
                        val h = f.fh()
                        val pts = listOf(
                            "nw" to Pt(x, y),
                            "ne" to Pt(x + w, y),
                            "sw" to Pt(x, y + h),
                            "se" to Pt(x + w, y + h),
                            "n" to Pt(x + w / 2f, y),
                            "s" to Pt(x + w / 2f, y + h),
                            "w" to Pt(x, y + h / 2f),
                            "e" to Pt(x + w, y + h / 2f),
                        )
                        val th = 22.dp.toPx()
                        for ((name, p) in pts) {
                            if (dist(screen, screenOf(p)) <= th) return name
                        }
                        return null
                    }
                    fun rulerBadgeAt(screen: Offset, rulers: List<PlanRuler>): PlanRuler? {
                        val th = 14.dp.toPx()
                        var best: PlanRuler? = null
                        var bd = th
                        rulers.asReversed().forEach { r ->
                            val aS = screenOf(Pt(r.a.x, r.a.y))
                            val bS = screenOf(Pt(r.b.x, r.b.y))
                            val center = Offset((aS.x + bS.x) / 2f, (aS.y + bS.y) / 2f + 12.dp.toPx())
                            val d = dist(screen, center)
                            if (d <= bd) {
                                bd = d
                                best = r
                            }
                        }
                        return best
                    }
                    fun snapMeasure(p: Pt, d: FpCanvasData, polys: Map<Long, List<Pt>>): Pt {
                        val info = fpSnapMeasureInfo(p, d.rooms, d.furnitures, polys, 12.dp.toPx() / viewK)
                        snapLine = info.line
                        snapHint = info.label?.let { "吸附：$it" }
                        return info.point
                    }

                    fun startRoomBody(roomId: Long, startWorld: Pt, polys: Map<Long, List<Pt>>): FpDrag {
                        val poly = polys[roomId] ?: emptyList()
                        return FpDrag.RoomBody(roomId, poly, startWorld, latestData.value.furnitures.filter { it.placed() && it.roomId == roomId })
                    }
                    fun startRoomVertex(roomId: Long, idx: Int, startWorld: Pt, polys: Map<Long, List<Pt>>): FpDrag {
                        val startPoint = polys[roomId]?.getOrNull(idx) ?: startWorld
                        val linked = mutableListOf<Pair<Long, Int>>()
                        polys.forEach { (rid, poly) ->
                            poly.forEachIndexed { i, p -> if (samePt(p, startPoint, 0.6f)) linked.add(rid to i) }
                        }
                        return FpDrag.RoomVertex(roomId, idx, startWorld, polys, startPoint, linked)
                    }
                    fun startRoomEdge(roomId: Long, edgeIdx: Int, startWorld: Pt, polys: Map<Long, List<Pt>>): FpDrag? {
                        val poly = polys[roomId] ?: return null
                        if (poly.size < 2) return null
                        val ia = ((edgeIdx % poly.size) + poly.size) % poly.size
                        val ib = (ia + 1) % poly.size
                        return FpDrag.RoomEdge(roomId, ia, ib, startWorld, polys, poly[ia], poly[ib])
                    }

                    fun resolveDrag(downScreen: Offset, world: Pt): FpDrag {
                        val d = latestData.value
                        val polys = currentPolys()
                        if (d.edit) {
                            when (d.tool) {
                                FpTool.Select -> {
                                    if (d.placement != null) {
                                        return FpDrag.Place(world)
                                    }
                                    d.furnitures.firstOrNull { it.id == d.selectedFurnitureId && it.placed() }?.let { sel ->
                                        val h = furnHandleAt(downScreen, sel)
                                        if (h != null) return FpDrag.FurnResize(sel.id, h, world, sel)
                                    }
                                    vertexAt(downScreen, polys)?.let { (rid, idx) ->
                                        return startRoomVertex(rid, idx, world, polys)
                                    }
                                    edgeMidAt(downScreen, polys)?.let { (rid, ei) ->
                                        startRoomEdge(rid, ei, world, polys)?.let { return it }
                                    }
                                    val furn = furnitureAtPoint(world, d.furnitures)
                                    if (furn != null && furn.placed()) {
                                        if (d.selectedFurnitureId != furn.id) latestCb.value.onSelectFurniture(furn.id)
                                        return FpDrag.FurnMove(furn.id, world, furn)
                                    }
                                    val rid = roomIdAt(world, d.rooms, polys)
                                    if (rid != null) return startRoomBody(rid, world, polys)
                                    return FpDrag.Pan(viewTx, viewTy, downScreen)
                                }
                                FpTool.Image -> {
                                    val rect = imageRectWorldOf(d.imgSize, d.imgLocal)
                                    if (rect != null && d.imageUrl != null) {
                                        val corners = listOf(
                                            "nw" to Pt(rect.minX, rect.minY),
                                            "ne" to Pt(rect.maxX, rect.minY),
                                            "se" to Pt(rect.maxX, rect.maxY),
                                            "sw" to Pt(rect.minX, rect.maxY),
                                        )
                                        val th = 20.dp.toPx()
                                        for ((name, p) in corners) {
                                            if (dist(downScreen, screenOf(p)) <= th) {
                                                val opposite = when (name) {
                                                    "nw" -> "se"
                                                    "ne" -> "sw"
                                                    "se" -> "nw"
                                                    else -> "ne"
                                                }
                                                val anchorWorld = corners.first { it.first == opposite }.second
                                                val sz = d.imgSize ?: return FpDrag.Pan(viewTx, viewTy, downScreen)
                                                val anchorLocal = when (opposite) {
                                                    "nw" -> Offset(0f, 0f)
                                                    "ne" -> Offset(sz.width.toFloat(), 0f)
                                                    "se" -> Offset(sz.width.toFloat(), sz.height.toFloat())
                                                    else -> Offset(0f, sz.height.toFloat())
                                                }
                                                val startLen = hypot((world.x - anchorWorld.x).toDouble(), (world.y - anchorWorld.y).toDouble()).toFloat()
                                                if (startLen > 1e-3f) {
                                                    return FpDrag.BgResize(name, world, d.imgLocal, anchorWorld, anchorLocal, startLen)
                                                }
                                            }
                                        }
                                        if (world.x in rect.minX..rect.maxX && world.y in rect.minY..rect.maxY) {
                                            return FpDrag.BgMove(world, d.imgLocal)
                                        }
                                    }
                                    return FpDrag.Pan(viewTx, viewTy, downScreen)
                                }
                                FpTool.DrawRect -> {
                                    val info = fpSnapAddPoint(world, d.rooms, d.furnitures, polys, 8.dp.toPx() / viewK)
                                    snapLine = info.line
                                    snapHint = info.label?.let { "吸附：$it" }
                                    return FpDrag.DrawRect(info.point)
                                }
                                FpTool.Calibrate -> {
                                    val line = calibLine
                                    if (line != null) {
                                        val th = 20.dp.toPx()
                                        val aS = screenOf(line.first)
                                        val bS = screenOf(line.second)
                                        if (dist(downScreen, aS) <= th) return FpDrag.CalibDrag("endpoint0", line, world)
                                        if (dist(downScreen, bS) <= th) return FpDrag.CalibDrag("endpoint1", line, world)
                                        val proj = projectToSegment(world, line.first, line.second)
                                        if (proj.dist <= 16.dp.toPx() / viewK) return FpDrag.CalibDrag("line", line, world)
                                    }
                                    return FpDrag.Pan(viewTx, viewTy, downScreen)
                                }
                                else -> return FpDrag.Pan(viewTx, viewTy, downScreen)
                            }
                        }
                        return FpDrag.Pan(viewTx, viewTy, downScreen)
                    }

                    fun commitRoomPreview(cb: FpCanvasCallbacks) {
                        val map = roomDragPolys
                        if (map.isEmpty()) return
                        if (map.size > 1) {
                            cb.onSaveRooms(map.toList())
                        } else {
                            val e = map.entries.first()
                            cb.onSaveRoom(e.key, e.value)
                        }
                        roomDragPolys = emptyMap()
                    }

                    fun commitDrag(drag: FpDrag?, cb: FpCanvasCallbacks) {
                        val d = latestData.value
                        when (drag) {
                            is FpDrag.RoomBody -> {
                                val poly = roomDragPolys[drag.roomId]
                                if (poly != null && poly != drag.startPoly) {
                                    // 房间与级联家具合并为一条历史记录提交
                                    val moved = drag.origFurn.map { f -> furnDragMap[f.id] ?: f }
                                    cb.onSaveRoomMove(drag.roomId, poly, moved)
                                }
                                roomDragPolys = emptyMap()
                                furnDragMap = emptyMap()
                            }
                            is FpDrag.RoomVertex, is FpDrag.RoomEdge -> commitRoomPreview(cb)
                            is FpDrag.FurnMove -> {
                                val f = furnDragMap[drag.id] ?: drag.startFurn
                                val polys = d.rooms.associate { it.id to parsePoly(it.geometry) }
                                val centerRid = roomIdAt(Pt(f.fx() + f.fw() / 2f, f.fy() + f.fh() / 2f), d.rooms, polys)
                                val newRid = if (centerRid != null && centerRid != drag.startFurn.roomId) centerRid else null
                                cb.onSaveFurniture(drag.id, f.fx(), f.fy(), f.fw(), f.fh(), newRid)
                                furnDragMap = emptyMap()
                            }
                            is FpDrag.FurnResize -> {
                                val f = furnDragMap[drag.id] ?: drag.startFurn
                                cb.onSaveFurniture(drag.id, f.fx(), f.fy(), f.fw(), f.fh(), null)
                                furnDragMap = emptyMap()
                            }
                            is FpDrag.BgMove, is FpDrag.BgResize -> cb.onSaveImageTransform(imgLocal)
                            is FpDrag.Place -> {
                                val pw = placeDragWorld ?: drag.startWorld
                                val polys = d.rooms.associate { it.id to parsePoly(it.geometry) }
                                placeDragWorld = null
                                cb.onPlace(pw, roomIdAt(pw, d.rooms, polys))
                            }
                            is FpDrag.DrawRect -> {
                                val rect = drawRect
                                drawRect = null
                                if (rect != null) {
                                    val x1 = min(rect.first.x, rect.second.x)
                                    val y1 = min(rect.first.y, rect.second.y)
                                    val x2 = max(rect.first.x, rect.second.x)
                                    val y2 = max(rect.first.y, rect.second.y)
                                    if (x2 - x1 > 10f && y2 - y1 > 10f) {
                                        cb.onCreateRoom(listOf(Pt(x1, y1), Pt(x2, y1), Pt(x2, y2), Pt(x1, y2)))
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }

                    fun handleTap(pos: Offset, isDouble: Boolean) {
                        val d = latestData.value
                        val cb = latestCb.value
                        val world = worldOf(pos)
                        val polys = currentPolys()
                        val th = 14.dp.toPx() / viewK
                        if (d.edit && d.tool == FpTool.Select) {
                            snapLine = null
                            snapHint = null
                        }
                        if (!d.edit) {
                            if (isDouble) {
                                val furn = furnitureAtPoint(world, d.furnitures)
                                if (furn != null) {
                                    val next = if (d.selectedFurnitureId == furn.id) null else furn.id
                                    cb.onSelectFurniture(next)
                                }
                            }
                            return
                        }
                        when (d.tool) {
                            FpTool.Select -> {
                                if (d.placement != null) {
                                    cb.onPlace(world, roomIdAt(world, d.rooms, polys))
                                    return
                                }
                                val furn = furnitureAtPoint(world, d.furnitures)
                                if (isDouble) {
                                    if (furn != null) {
                                        cb.onEditFurnitureItems(furn.id)
                                        return
                                    }
                                    val vh = vertexAt(pos, polys)
                                    if (vh != null) {
                                        val poly = polys[vh.first] ?: emptyList()
                                        if (poly.size > 4) {
                                            val np = poly.toMutableList().also { it.removeAt(vh.second) }
                                            cb.onSaveRoom(vh.first, np)
                                            return
                                        }
                                    }
                                    val em = edgeMidAt(pos, polys)
                                    if (em != null) {
                                        cb.onEditEdge(em.first, em.second)
                                        return
                                    }
                                    val dl = dimLabelAt(pos, polys)
                                    if (dl != null) cb.onEditEdge(dl.first, dl.second)
                                    return
                                }
                                val rl = roomLabelAt(pos, polys)
                                if (rl != null) {
                                    cb.onRenameRoom(rl)
                                    return
                                }
                                val fl = furnLabelAt(pos, polys)
                                if (fl != null) {
                                    cb.onRenameFurniture(fl)
                                    return
                                }
                                val dl = dimLabelAt(pos, polys)
                                if (dl != null) {
                                    cb.onEditEdge(dl.first, dl.second)
                                    return
                                }
                                if (vertexAt(pos, polys) != null || edgeMidAt(pos, polys) != null) return
                                if (furn != null) {
                                    if (d.selectedFurnitureId != furn.id) cb.onSelectFurniture(furn.id)
                                    return
                                }
                                val bh = detectBoundary(d.rooms, world, th, polys = polys)
                                if (bh != null && bh.kind == "edge") {
                                    val poly = polys[bh.roomId] ?: return
                                    if (poly.size >= 2) {
                                        val np = poly.toMutableList().also { it.add(bh.index + 1, bh.point) }
                                        cb.onSaveRoom(bh.roomId, np)
                                    }
                                }
                                return
                            }
                            FpTool.DrawPoly -> {
                                if (isDouble) {
                                    val pts = drawPoly.toMutableList()
                                    if (pts.size >= 2) {
                                        val a = pts[pts.size - 1]
                                        val b = pts[pts.size - 2]
                                        if (hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) < 12.dp.toPx() / viewK) {
                                            pts.removeAt(pts.lastIndex)
                                        }
                                    }
                                    drawPoly = emptyList()
                                    snapLine = null
                                    snapHint = null
                                    if (pts.size >= 4) cb.onCreateRoom(pts)
                                } else {
                                    val info = fpSnapAddPoint(world, d.rooms, d.furnitures, polys, 8.dp.toPx() / viewK)
                                    snapLine = info.line
                                    snapHint = info.label?.let { "吸附：$it" }
                                    drawPoly = drawPoly + info.point
                                }
                                return
                            }
                            FpTool.Cut -> {
                                if (cutStart == null) {
                                    val hit = detectBoundary(d.rooms, world, th, polys = polys)
                                    if (hit != null) cutStart = hit
                                } else {
                                    val start = cutStart!!
                                    val hit = detectBoundary(d.rooms, world, th, cutId = start.roomId, polys = polys)
                                    if (hit != null && hit.roomId == start.roomId) {
                                        val poly = polys[start.roomId] ?: emptyList()
                                        if (cutPlanValid(poly, start.index, start.point, hit.index, hit.point)) {
                                            cb.onCutRoom(start.roomId, start, hit)
                                            cutStart = null
                                        } else {
                                            cutStart = hit
                                        }
                                    } else if (hit != null) {
                                        cutStart = hit
                                    }
                                }
                                return
                            }
                            FpTool.Glue -> {
                                if (glueStart == null) {
                                    val hit = detectBoundary(d.rooms, world, th, polys = polys)
                                    if (hit != null) {
                                        val gs = findGlueStart(hit, d.rooms, polys)
                                        if (gs != null) glueStart = gs
                                    }
                                } else {
                                    val g = glueStart!!
                                    val proj = projectToSegment(world, g.s, g.t)
                                    if (proj.dist <= 12.dp.toPx() / viewK) {
                                        cb.onGlueRooms(g.roomAId, g.roomBId)
                                        glueStart = null
                                    }
                                }
                                return
                            }
                            FpTool.Calibrate -> {
                                val line = calibLine
                                if (isDouble) {
                                    if (line != null) {
                                        val px = hypot((line.second.x - line.first.x).toDouble(), (line.second.y - line.first.y).toDouble()).toFloat()
                                        calibLine = null
                                        calibFirst = null
                                        snapLine = null
                                        snapHint = null
                                        cb.onCalibrate(px)
                                    }
                                    return
                                }
                                if (line != null) return
                                val snapped = snapMeasure(world, d, polys)
                                val first = calibFirst
                                if (first == null) {
                                    calibFirst = snapped
                                } else {
                                    val distPx = hypot((snapped.x - first.x).toDouble(), (snapped.y - first.y).toDouble()).toFloat()
                                    if (distPx < 2f) {
                                        calibFirst = snapped
                                    } else {
                                        calibLine = first to snapped
                                        calibFirst = null
                                    }
                                }
                                return
                            }
                            FpTool.Ruler -> {
                                if (!isDouble) {
                                    val badgeHit = rulerBadgeAt(pos, d.rulers)
                                    if (badgeHit != null) {
                                        snapLine = null
                                        snapHint = null
                                        cb.onDeleteRuler(badgeHit)
                                        return
                                    }
                                }
                                val snapped = snapMeasure(world, d, polys)
                                val first = rulerFirst
                                if (first == null) {
                                    rulerFirst = snapped
                                } else {
                                    val distPx = hypot((snapped.x - first.x).toDouble(), (snapped.y - first.y).toDouble()).toFloat()
                                    if (distPx < 2f) {
                                        rulerFirst = null
                                    } else {
                                        val nr = PlanRuler(
                                            id = newRulerId(),
                                            a = RulerPoint(first.x, first.y),
                                            b = RulerPoint(snapped.x, snapped.y),
                                        )
                                        cb.onSaveRulers(d.rulers + nr)
                                        rulerFirst = null
                                        snapLine = null
                                        snapHint = null
                                    }
                                }
                                return
                            }
                            else -> return
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        val downWorld = worldOf(downPos)
                        snapLine = null
                        snapHint = null
                        placeDragWorld = null
                        var drag: FpDrag? = resolveDrag(downPos, downWorld)
                        var moved = false
                        var multi = false
                        var active = true
                        while (active) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (multi) {
                                if (pressedCount >= 2) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    if (centroid.x.isFinite() && centroid.y.isFinite() && zoom != 1f && zoom > 0f) {
                                        val oldK = viewK
                                        val newK = clamp(oldK * zoom, 0.1f, 8f)
                                        val ratio = newK / oldK
                                        viewTx = centroid.x - (centroid.x - viewTx) * ratio
                                        viewTy = centroid.y - (centroid.y - viewTy) * ratio
                                        viewK = newK
                                    }
                                    viewTx += pan.x
                                    viewTy += pan.y
                                    event.changes.forEach { it.consume() }
                                }
                                if (pressedCount == 0) active = false
                                continue
                            }
                            if (pressedCount >= 2) {
                                multi = true
                                roomDragPolys = emptyMap()
                                furnDragMap = emptyMap()
                                drawRect = null
                                snapLine = null
                                snapHint = null
                                placeDragWorld = null
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid.x.isFinite() && centroid.y.isFinite() && zoom != 1f && zoom > 0f) {
                                    val oldK = viewK
                                    val newK = clamp(oldK * zoom, 0.1f, 8f)
                                    val ratio = newK / oldK
                                    viewTx = centroid.x - (centroid.x - viewTx) * ratio
                                    viewTy = centroid.y - (centroid.y - viewTy) * ratio
                                    viewK = newK
                                }
                                viewTx += pan.x
                                viewTy += pan.y
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null) {
                                active = false
                                continue
                            }
                            if (change.pressed) {
                                val pos = change.position
                                val world = worldOf(pos)
                                mouseWorld = world
                                val dx = pos.x - downPos.x
                                val dy = pos.y - downPos.y
                                if (!moved && hypot(dx.toDouble(), dy.toDouble()) > slop) moved = true
                                if (moved) {
                                    val d = latestData.value
                                    when (val dr = drag) {
                                        is FpDrag.Pan -> {
                                            viewTx = dr.startTx + dx
                                            viewTy = dr.startTy + dy
                                        }
                                        is FpDrag.RoomBody -> {
                                            var dx = world.x - dr.startWorld.x
                                            var dy = world.y - dr.startWorld.y
                                            var label: String? = null
                                            var line: FpSnapLine? = null
                                            val basePolys = d.rooms.associate { it.id to parsePoly(it.geometry) }
                                            val others = mutableListOf<Pt>()
                                            d.rooms.forEach { r ->
                                                if (r.id != dr.roomId) (basePolys[r.id] ?: emptyList()).forEach { others.add(it) }
                                            }
                                            if (others.isNotEmpty()) {
                                                val th = 8.dp.toPx() / viewK
                                                for (p in dr.startPoly) {
                                                    val moved = Pt(p.x + dx, p.y + dy)
                                                    var best: Pt? = null
                                                    var bd = th
                                                    for (v in others) {
                                                        val dd = hypot((moved.x - v.x).toDouble(), (moved.y - v.y).toDouble()).toFloat()
                                                        if (dd < bd) {
                                                            bd = dd
                                                            best = v
                                                        }
                                                    }
                                                    if (best != null) {
                                                        line = FpSnapLine(moved, best)
                                                        label = "房间顶点"
                                                        dx += best.x - moved.x
                                                        dy += best.y - moved.y
                                                        break
                                                    }
                                                }
                                            }
                                            snapLine = line
                                            snapHint = label?.let { "吸附：$it" }
                                            val delta = Pt(dx, dy)
                                            val np = dr.startPoly.map { Pt(it.x + delta.x, it.y + delta.y) }
                                            roomDragPolys = mapOf(dr.roomId to np)
                                            furnDragMap = dr.origFurn.associate { f ->
                                                f.id to f.copy(
                                                    x = (f.x ?: f.fx().toDouble()) + delta.x,
                                                    y = (f.y ?: f.fy().toDouble()) + delta.y,
                                                )
                                            }
                                        }
                                        is FpDrag.RoomVertex -> {
                                            val raw = Pt(
                                                dr.startPoint.x + (world.x - dr.startWorld.x),
                                                dr.startPoint.y + (world.y - dr.startWorld.y),
                                            )
                                            val ownPoly = dr.origPolys[dr.roomId] ?: emptyList()
                                            val n = ownPoly.size
                                            val prev = if (n > 0) ownPoly[(dr.index - 1 + n) % n] else null
                                            val next = if (n > 0) ownPoly[(dr.index + 1) % n] else null
                                            val axis = fpSnapVertexAxis(prev, next, raw, 6.dp.toPx() / viewK)
                                            var vx = axis.first.x
                                            var vy = axis.first.y
                                            var label: String? = if (axis.second) {
                                                when {
                                                    vx != raw.x && vy != raw.y -> "邻边对齐"
                                                    vx != raw.x -> "保持垂直"
                                                    else -> "保持水平"
                                                }
                                            } else {
                                                null
                                            }
                                            var line: FpSnapLine? = if (axis.second) FpSnapLine(raw, Pt(vx, vy)) else null
                                            val target = fpNearestVertex(
                                                Pt(vx, vy),
                                                d.rooms,
                                                dr.origPolys,
                                                setOf(dr.roomId),
                                                dr.linked.toSet(),
                                                8.dp.toPx() / viewK,
                                            )
                                            if (target != null) {
                                                line = FpSnapLine(Pt(vx, vy), target)
                                                vx = target.x
                                                vy = target.y
                                                label = "房间顶点"
                                            }
                                            snapLine = line
                                            snapHint = label?.let { "吸附：$it" }
                                            val np = Pt(vx, vy)
                                            val outMap = linkedMapOf<Long, List<Pt>>()
                                            dr.linked.groupBy({ it.first }, { it.second }).forEach { (rid, indices) ->
                                                val poly = dr.origPolys[rid] ?: return@forEach
                                                val idxSet = indices.toSet()
                                                outMap[rid] = poly.mapIndexed { i, p -> if (i in idxSet) np else p }
                                            }
                                            roomDragPolys = outMap
                                        }
                                        is FpDrag.RoomEdge -> {
                                            var dx = world.x - dr.startWorld.x
                                            var dy = world.y - dr.startWorld.y
                                            var label: String? = null
                                            var line: FpSnapLine? = null
                                            for (p in listOf(dr.startA, dr.startB)) {
                                                val moved = Pt(p.x + dx, p.y + dy)
                                                val target = fpNearestVertex(
                                                    moved,
                                                    d.rooms,
                                                    dr.origPolys,
                                                    setOf(dr.roomId),
                                                    emptySet(),
                                                    8.dp.toPx() / viewK,
                                                )
                                                if (target != null) {
                                                    line = FpSnapLine(moved, target)
                                                    dx += target.x - moved.x
                                                    dy += target.y - moved.y
                                                    label = "房间顶点"
                                                    break
                                                }
                                            }
                                            val len = hypot((dr.startB.x - dr.startA.x).toDouble(), (dr.startB.y - dr.startA.y).toDouble()).toFloat()
                                            var na = Pt(dr.startA.x + dx, dr.startA.y + dy)
                                            var nb = Pt(dr.startB.x + dx, dr.startB.y + dy)
                                            if (len > 0.001f) {
                                                val nearH = abs(dr.startB.y - dr.startA.y) / len < 0.25f
                                                val nearV = abs(dr.startB.x - dr.startA.x) / len < 0.25f
                                                val straightTh = 8.dp.toPx() / viewK
                                                val alignTh = 6.dp.toPx() / viewK
                                                if (nearH) {
                                                    if (abs(dx) < straightTh) dx = 0f
                                                    var ty = (dr.startA.y + dr.startB.y) / 2f + dy
                                                    val ln = fpFindAlignLine(d.rooms, dr.origPolys, setOf(dr.roomId), ty, "y", alignTh)
                                                    if (ln != null) {
                                                        line = FpSnapLine(Pt(dr.startA.x + dx, ty), Pt(dr.startA.x + dx, ln))
                                                        label = "邻边对齐"
                                                        ty = ln
                                                    } else if (abs(dx) < 0.001f) {
                                                        label = label ?: "保持水平"
                                                    }
                                                    na = Pt(dr.startA.x + dx, ty)
                                                    nb = Pt(dr.startB.x + dx, ty)
                                                    if (label != null && line == null) {
                                                        line = FpSnapLine(Pt(dr.startA.x + dx, dr.startA.y + dy), na)
                                                    }
                                                } else if (nearV) {
                                                    if (abs(dy) < straightTh) dy = 0f
                                                    var tx = (dr.startA.x + dr.startB.x) / 2f + dx
                                                    val ln = fpFindAlignLine(d.rooms, dr.origPolys, setOf(dr.roomId), tx, "x", alignTh)
                                                    if (ln != null) {
                                                        line = FpSnapLine(Pt(tx, dr.startA.y + dy), Pt(ln, dr.startA.y + dy))
                                                        label = "邻边对齐"
                                                        tx = ln
                                                    } else if (abs(dy) < 0.001f) {
                                                        label = label ?: "保持垂直"
                                                    }
                                                    na = Pt(tx, dr.startA.y + dy)
                                                    nb = Pt(tx, dr.startB.y + dy)
                                                    if (label != null && line == null) {
                                                        line = FpSnapLine(Pt(dr.startA.x + dx, dr.startA.y + dy), na)
                                                    }
                                                }
                                            }
                                            snapLine = line
                                            snapHint = label?.let { "吸附：$it" }
                                            val deltaA = Pt(na.x - dr.startA.x, na.y - dr.startA.y)
                                            val deltaB = Pt(nb.x - dr.startB.x, nb.y - dr.startB.y)
                                            val outMap = linkedMapOf<Long, List<Pt>>()
                                            dr.origPolys.forEach { (rid, poly) ->
                                                var changed = false
                                                val out = poly.mapIndexed { i, p ->
                                                    val la = samePt(p, dr.startA, 0.6f)
                                                    val lb = samePt(p, dr.startB, 0.6f)
                                                    if (la || lb) {
                                                        changed = true
                                                        if (la) Pt(p.x + deltaA.x, p.y + deltaA.y) else Pt(p.x + deltaB.x, p.y + deltaB.y)
                                                    } else {
                                                        p
                                                    }
                                                }
                                                if (changed) outMap[rid] = out
                                            }
                                            roomDragPolys = outMap
                                        }
                                        is FpDrag.FurnMove -> {
                                            val nx = dr.startFurn.fx() + (world.x - dr.startWorld.x)
                                            val ny = dr.startFurn.fy() + (world.y - dr.startWorld.y)
                                            val targets = fpCollectSnapTargets(d.rooms, currentPolys(), d.furnitures, dr.id)
                                            val snap = fpSnapFurnitureMove(nx, ny, dr.startFurn.fw(), dr.startFurn.fh(), targets, 6.dp.toPx() / viewK)
                                            snapLine = snap.line
                                            snapHint = snap.label?.let { "吸附：$it" }
                                            furnDragMap = mapOf(
                                                dr.id to dr.startFurn.copy(
                                                    x = (nx + snap.dx).toDouble(),
                                                    y = (ny + snap.dy).toDouble(),
                                                ),
                                            )
                                        }
                                        is FpDrag.FurnResize -> {
                                            val orig = dr.startFurn
                                            val dxw = world.x - dr.startWorld.x
                                            val dyw = world.y - dr.startWorld.y
                                            var nx = orig.fx()
                                            var ny = orig.fy()
                                            var nw = orig.fw()
                                            var nh = orig.fh()
                                            if (dr.handle.contains("e")) nw = (orig.fw() + dxw).coerceAtLeast(20f)
                                            if (dr.handle.contains("s")) nh = (orig.fh() + dyw).coerceAtLeast(20f)
                                            if (dr.handle.contains("w")) {
                                                val nw2 = (orig.fw() - dxw).coerceAtLeast(20f)
                                                nx = orig.fx() + orig.fw() - nw2
                                                nw = nw2
                                            }
                                            if (dr.handle.contains("n")) {
                                                val nh2 = (orig.fh() - dyw).coerceAtLeast(20f)
                                                ny = orig.fy() + orig.fh() - nh2
                                                nh = nh2
                                            }
                                            val targets = fpCollectSnapTargets(d.rooms, currentPolys(), d.furnitures, dr.id)
                                            val snap = fpSnapFurnitureResize(nx, ny, nw, nh, dr.handle, targets, 6.dp.toPx() / viewK)
                                            snapLine = snap.line
                                            snapHint = snap.label?.let { "吸附：$it" }
                                            furnDragMap = mapOf(
                                                dr.id to orig.copy(
                                                    x = snap.x.toDouble(),
                                                    y = snap.y.toDouble(),
                                                    w = snap.w.toDouble(),
                                                    h = snap.h.toDouble(),
                                                ),
                                            )
                                        }
                                        is FpDrag.BgMove -> {
                                            imgLocal = dr.startImg.copy(
                                                x = dr.startImg.x + (world.x - dr.startWorld.x),
                                                y = dr.startImg.y + (world.y - dr.startWorld.y),
                                            )
                                        }
                                        is FpDrag.BgResize -> {
                                            val len = hypot((world.x - dr.anchor.x).toDouble(), (world.y - dr.anchor.y).toDouble()).toFloat()
                                            if (dr.startLen > 0.001f) {
                                                val nk = clamp(dr.startImg.k * (len / dr.startLen), 0.05f, 20f)
                                                imgLocal = dr.startImg.copy(
                                                    x = dr.anchor.x - dr.anchorLocal.x * nk,
                                                    y = dr.anchor.y - dr.anchorLocal.y * nk,
                                                    k = nk,
                                                )
                                            }
                                        }
                                        is FpDrag.Place -> {
                                            placeDragWorld = world
                                        }
                                        is FpDrag.DrawRect -> {
                                            val info = fpSnapAddPoint(world, d.rooms, d.furnitures, currentPolys(), 8.dp.toPx() / viewK)
                                            snapLine = info.line
                                            snapHint = info.label?.let { "吸附：$it" }
                                            drawRect = dr.startWorld to info.point
                                        }
                                        is FpDrag.CalibDrag -> {
                                            when (dr.mode) {
                                                "endpoint0" -> calibLine = snapMeasure(world, d, currentPolys()) to dr.startLine.second
                                                "endpoint1" -> calibLine = dr.startLine.first to snapMeasure(world, d, currentPolys())
                                                else -> {
                                                    val ddx = world.x - dr.startWorld.x
                                                    val ddy = world.y - dr.startWorld.y
                                                    val na = snapMeasure(Pt(dr.startLine.first.x + ddx, dr.startLine.first.y + ddy), d, currentPolys())
                                                    val nb = snapMeasure(Pt(dr.startLine.second.x + ddx, dr.startLine.second.y + ddy), d, currentPolys())
                                                    calibLine = na to nb
                                                }
                                            }
                                        }
                                        null -> Unit
                                    }
                                }
                                change.consume()
                            } else {
                                val upPos = change.position
                                if (moved) {
                                    // 双指缩放会取消拖拽预览;摆放拖拽此时不落点,保留待摆放状态
                                    if (!(multi && drag is FpDrag.Place)) commitDrag(drag, latestCb.value)
                                    snapLine = null
                                    snapHint = null
                                    placeDragWorld = null
                                } else if (!multi) {
                                    val now = change.uptimeMillis
                                    val isDouble = now - lastTapAt in 0L..320L && dist(upPos, lastTapPos) <= 36.dp.toPx()
                                    if (isDouble) {
                                        lastTapAt = 0L
                                        lastTapPos = Offset.Zero
                                    } else {
                                        lastTapAt = now
                                        lastTapPos = upPos
                                    }
                                    handleTap(upPos, isDouble)
                                }
                                active = false
                            }
                        }
                        mouseWorld = null
                    }
                },
        ) {
            val k = viewK
            val tx = viewTx
            val ty = viewTy
            fun w2s(p: Pt): Offset = Offset(p.x * k + tx, p.y * k + ty)
            val density = this
            val dash6 = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f)
            val dash5 = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)
            val dash3 = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.6.dp.toPx()), 0f)

            val basePolys = rooms.associate { it.id to parsePoly(it.geometry) }
            val effPolys = rooms.associate { it.id to (roomDragPolys[it.id] ?: basePolys[it.id] ?: emptyList()) }
            val effFurns = furnitures.map { furnDragMap[it.id] ?: it }

            // 1. 编辑态点阵网格
            if (edit) {
                val step0 = (if (scale > 0.0) scale else 100.0).toFloat()
                var step = step0
                if (step <= 0f) step = 100f
                while (step * k < 26.dp.toPx()) step *= 2f
                val stepPx = step * k
                if (stepPx > 1f) {
                    var x = ((tx % stepPx) + stepPx) % stepPx
                    while (x < size.width) {
                        var y = ((ty % stepPx) + stepPx) % stepPx
                        while (y < size.height) {
                            drawCircle(Color(0x47B88C6E), radius = 1.1.dp.toPx(), center = Offset(x, y))
                            y += stepPx
                        }
                        x += stepPx
                    }
                }
            }

            // 2. 底图
            if (imgSize != null && imageUrl != null && painterState is AsyncImagePainter.State.Success) {
                val iw = imgSize.width.toFloat()
                val ih = imgSize.height.toFloat()
                val sx = imgLocal.k * k
                val destW = iw * sx
                val destH = ih * sx
                if (destW > 0f && destH > 0f) {
                    val left = imgLocal.x * k + tx
                    val top = imgLocal.y * k + ty
                    withTransform({
                        translate(left, top)
                        scale(sx, sx, pivot = Offset.Zero)
                    }) {
                        with(painter) {
                            draw(size = Size(iw, ih), alpha = opacity.coerceIn(0f, 1f))
                        }
                    }
                }
            }

            // 3. 房间
            val highlightedRoomIds = buildSet {
                items.filter { it.id in highlightIds }.forEach { it ->
                    val f = it.furnitureId?.let { fid -> furnitures.firstOrNull { f2 -> f2.id == fid } }
                    val rid = f?.roomId ?: it.roomId
                    if (rid != null) add(rid)
                }
            }
            val overlapIds = mutableSetOf<Long>()
            rooms.forEach { room ->
                val poly = effPolys[room.id] ?: emptyList()
                if (poly.size >= 3) {
                    val others = rooms.filter { it.id != room.id }.mapNotNull { o ->
                        val op = effPolys[o.id] ?: emptyList()
                        if (op.size >= 3) o.id to op else null
                    }
                    if (polysOverlap(poly, others)) overlapIds.add(room.id)
                }
            }
            rooms.forEach { room ->
                val poly = effPolys[room.id] ?: emptyList()
                if (poly.size >= 3) {
                    val points = poly.map { w2s(it) }
                    val path = Path().apply {
                        moveTo(points[0].x, points[0].y)
                        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
                        close()
                    }
                    val overlap = room.id in overlapIds
                    val fill = when {
                        overlap -> Color(0x29B96058)
                        room.id in highlightedRoomIds -> Color(0x47B88C6E)
                        else -> Color(0x24B88C6E)
                    }
                    drawPath(path, fill)
                    if (edit) {
                        drawPath(
                            path,
                            if (overlap) Color(0xFFB04A3A) else Color(0xA6B88C6E),
                            style = Stroke(width = if (overlap) 2.5.dp.toPx() else 2.dp.toPx()),
                        )
                    }
                    if (room.name.isNotBlank()) {
                        val bb = polyBBox(poly)
                        val c = w2s(Pt(bb.cx, bb.cy))
                        drawFpText(room.name, c.x, c.y - 6.dp.toPx(), Color(0xFF5C4C3D), 13.sp.toPx(), bold = true)
                        val sc = if (scale > 0.0) scale.toFloat() else 100f
                        val area = fmtArea(polyArea(poly) / (sc * sc))
                        drawFpText("$area m²", c.x, c.y + 10.dp.toPx() + 10.sp.toPx(), Color(0xFFA89A8A), 11.sp.toPx())
                    }
                }
            }

            // 4. 家具
            effFurns.forEach { f ->
                if (!f.placed()) return@forEach
                val x = f.fx()
                val y = f.fy()
                val w = f.fw()
                val h = f.fh()
                if (w <= 0f || h <= 0f) return@forEach
                val tl = w2s(Pt(x, y))
                val sz = Size(w * k, h * k)
                val cr = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                val selected = edit && selectedFurnitureId == f.id
                drawRoundRect(Color(0x47609080), topLeft = tl, size = sz, cornerRadius = cr)
                if (edit) {
                    drawRoundRect(Color(0xFF4F806F), topLeft = tl, size = sz, cornerRadius = cr, style = Stroke(width = 1.6.dp.toPx()))
                }
                if (w > 40f && h > 18f && f.name.isNotBlank()) {
                    val c = w2s(Pt(x + w / 2f, y + h / 2f))
                    val fontPx = 11f * k
                    drawFpText(f.name, c.x, c.y + fontPx * 0.35f, Color(0xFF2F5A4C), fontPx)
                }
                if (selected) {
                    val handlePts = listOf(
                        "nw" to Pt(x, y),
                        "ne" to Pt(x + w, y),
                        "sw" to Pt(x, y + h),
                        "se" to Pt(x + w, y + h),
                    )
                    handlePts.forEach { (_, p) ->
                        val sp = w2s(p)
                        drawCircle(Color.White, radius = 6.dp.toPx(), center = sp)
                        drawCircle(Color(0xFF4F806F), radius = 6.dp.toPx(), center = sp, style = Stroke(width = 1.8.dp.toPx()))
                    }
                    val edgePts = listOf(
                        Pt(x + w / 2f, y), Pt(x + w / 2f, y + h), Pt(x, y + h / 2f), Pt(x + w, y + h / 2f),
                    )
                    edgePts.forEach { p ->
                        val sp = w2s(p)
                        val hs = 11.dp.toPx()
                        drawRoundRect(
                            Color.White,
                            topLeft = Offset(sp.x - hs / 2f, sp.y - hs / 2f),
                            size = Size(hs, hs),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                        drawRoundRect(
                            Color(0xFF4F806F),
                            topLeft = Offset(sp.x - hs / 2f, sp.y - hs / 2f),
                            size = Size(hs, hs),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                    }
                }
            }

            // 5. 物品点(仅查看模式)
            if (!edit) {
                visibleItems.forEach { abs ->
                    val c = w2s(Pt(abs.ax, abs.ay))
                    val hit = abs.item.id in highlightIds
                    val r = 6f * k
                    if (hit) {
                        drawCircle(Color(0x33E0A030), radius = r * 2.4f, center = c)
                        drawCircle(Color(0xFFE0A030), radius = r, center = c, style = Stroke(width = 2f * k))
                    }
                    drawCircle(if (hit) Color(0xFFE0A030) else Color(0xFFB04A3A), radius = r, center = c)
                    drawCircle(Color.White, radius = r, center = c, style = Stroke(width = 2f * k))
                    if (abs.item.name.isNotBlank()) {
                        val fontPx = 10f * k
                        drawFpText(
                            text = abs.item.name,
                            x = c.x,
                            y = c.y - 11f * k,
                            color = Color(0xFF5C4C3D),
                            sizePx = fontPx,
                            bold = hit,
                            strokeColor = Color(0xD9FFFDF8),
                            strokeWidth = (if (hit) 4f else 3f) * k,
                            align = Paint.Align.CENTER,
                        )
                    }
                }
            }

            // 6. 编辑态房间手柄 + 边长标签
            if (edit && (tool == FpTool.Select || tool == FpTool.Cut || tool == FpTool.Glue)) {
                rooms.forEach { room ->
                    val poly = effPolys[room.id] ?: emptyList()
                    if (poly.size >= 2) {
                        for (i in poly.indices) {
                            val a = poly[i]
                            val b = poly[(i + 1) % poly.size]
                            val aS = w2s(a)
                            val bS = w2s(b)
                            val mid = Offset((aS.x + bS.x) / 2f, (aS.y + bS.y) / 2f)
                            // 边中点手柄
                            val hs = 12.dp.toPx()
                            val isGlue = glueStart != null && (samePt(Pt((a.x + b.x) / 2f, (a.y + b.y) / 2f), glueStart!!.from) || samePt(a, glueStart!!.from) || samePt(b, glueStart!!.from))
                            drawRoundRect(
                                Color.White,
                                topLeft = Offset(mid.x - hs / 2f, mid.y - hs / 2f),
                                size = Size(hs, hs),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                            )
                            drawRoundRect(
                                if (isGlue) Color(0xFF6B9B6B) else Color(0xFFB88C6E),
                                topLeft = Offset(mid.x - hs / 2f, mid.y - hs / 2f),
                                size = Size(hs, hs),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                style = Stroke(width = 1.2.dp.toPx()),
                            )
                            // 边长标签
                            if (edgeLenM(scale, a, b).isNotBlank()) {
                                drawFpText(
                                    text = edgeLenM(scale, a, b),
                                    x = mid.x,
                                    y = mid.y - 9.dp.toPx(),
                                    color = Color(0xFF6B9B6B),
                                    sizePx = 10.sp.toPx(),
                                    strokeColor = Color(0xD9F6EFE4),
                                    strokeWidth = 3.dp.toPx(),
                                )
                            }
                            // 顶点手柄
                            val cutAt = cutStart?.let { it.roomId == room.id && ((it.kind == "vertex" && it.index == i) || (it.kind == "edge" && (it.index == i || it.index == (i - 1 + poly.size) % poly.size))) } == true
                            drawCircle(Color.White, radius = 7.dp.toPx(), center = aS)
                            drawCircle(
                                if (cutAt) Color(0xFFB04A3A) else Color(0xFFB88C6E),
                                radius = 7.dp.toPx(),
                                center = aS,
                                style = Stroke(width = 1.8.dp.toPx()),
                            )
                        }
                    }
                }
            }

            // 7. 底图调整手柄
            if (edit && tool == FpTool.Image && imgSize != null) {
                val rect = imageRectWorldOf(imgSize, imgLocal)
                if (rect != null) {
                    val corners = listOf(
                        Pt(rect.minX, rect.minY), Pt(rect.maxX, rect.minY),
                        Pt(rect.maxX, rect.maxY), Pt(rect.minX, rect.maxY),
                    )
                    corners.forEach { p ->
                        val sp = w2s(p)
                        val hs = 10.dp.toPx()
                        drawRoundRect(
                            Color.White,
                            topLeft = Offset(sp.x - hs / 2f, sp.y - hs / 2f),
                            size = Size(hs, hs),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                        drawRoundRect(
                            palette.brand,
                            topLeft = Offset(sp.x - hs / 2f, sp.y - hs / 2f),
                            size = Size(hs, hs),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                            style = Stroke(width = 1.4.dp.toPx()),
                        )
                    }
                }
            }

            // 8. 已保存尺子
            rulers.forEach { r ->
                val aS = w2s(Pt(r.a.x, r.a.y))
                val bS = w2s(Pt(r.b.x, r.b.y))
                drawLine(Color(0xFF4A8FC2), aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                listOf(aS, bS).forEach { c ->
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = c)
                    drawCircle(Color(0xFF4A8FC2), radius = 5.dp.toPx(), center = c, style = Stroke(width = 1.5.dp.toPx()))
                }
                val mid = Offset((aS.x + bS.x) / 2f, (aS.y + bS.y) / 2f)
                val px = hypot((r.b.x - r.a.x).toDouble(), (r.b.y - r.a.y).toDouble()).toFloat()
                drawFpText(fmtRulerM(px, scale), mid.x, mid.y - 6.dp.toPx(), Color(0xFF4A8FC2), 11.sp.toPx(), bold = true, strokeColor = Color(0xE6FFFDF8), strokeWidth = 3.dp.toPx())
                if (edit && tool == FpTool.Ruler) {
                    // 画布上点选已保存尺子的删除徽标
                    val bc = Offset(mid.x, mid.y + 12.dp.toPx())
                    val br = 8.dp.toPx()
                    drawCircle(Color(0xEBFFFFFF), radius = br, center = bc)
                    drawCircle(Color(0xFFB04A3A), radius = br, center = bc, style = Stroke(width = 1.4.dp.toPx()))
                    val cr = 3.dp.toPx()
                    drawLine(Color(0xFFB04A3A), Offset(bc.x - cr, bc.y - cr), Offset(bc.x + cr, bc.y + cr), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(Color(0xFFB04A3A), Offset(bc.x - cr, bc.y + cr), Offset(bc.x + cr, bc.y - cr), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            if (edit && tool == FpTool.Ruler) {
                rulerFirst?.let { first ->
                    val aS = w2s(first)
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = aS)
                    drawCircle(Color(0xFF4A8FC2), radius = 5.dp.toPx(), center = aS, style = Stroke(width = 1.5.dp.toPx()))
                    mouseWorld?.let { mw ->
                        val bS = w2s(mw)
                        drawLine(Color(0xFF4A8FC2), aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                    }
                }
            }

            // 9. 标定预览
            if (edit && tool == FpTool.Calibrate) {
                calibFirst?.let { first ->
                    val aS = w2s(first)
                    drawCircle(Color(0xFFE0A030), radius = 5.dp.toPx(), center = aS)
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = aS, style = Stroke(width = 1.5.dp.toPx()))
                    mouseWorld?.let { mw ->
                        val bS = w2s(mw)
                        drawLine(Color(0xFFE0A030), aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                    }
                }
                calibLine?.let { line ->
                    val aS = w2s(line.first)
                    val bS = w2s(line.second)
                    drawLine(Color(0xFFE0A030), aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                    listOf(aS, bS).forEach { c ->
                        drawCircle(Color(0xFFE0A030), radius = 5.dp.toPx(), center = c)
                        drawCircle(Color.White, radius = 5.dp.toPx(), center = c, style = Stroke(width = 2.dp.toPx()))
                    }
                    val px = hypot((line.second.x - line.first.x).toDouble(), (line.second.y - line.first.y).toDouble()).toFloat()
                    val mid = Offset((aS.x + bS.x) / 2f, (aS.y + bS.y) / 2f)
                    val sc = if (scale > 0.0) scale.toFloat() else 100f
                    drawFpText(fmtMeters(px / sc) + " m", mid.x, mid.y - 8.dp.toPx(), Color(0xFFE0A030), 11.sp.toPx(), bold = true, strokeColor = Color(0xE6FFFDF8), strokeWidth = 3.dp.toPx())
                }
            }

            // 10. 裁剪/粘合预览
            if (edit && tool == FpTool.Cut) {
                cutStart?.let { start ->
                    val aS = w2s(start.point)
                    drawCircle(Color(0xFFB04A3A), radius = 5.dp.toPx(), center = aS)
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = aS, style = Stroke(width = 1.5.dp.toPx()))
                    mouseWorld?.let { mw ->
                        drawLine(Color(0xFFB04A3A), aS, w2s(mw), strokeWidth = 2.dp.toPx(), pathEffect = dash5)
                    }
                }
            }
            if (edit && tool == FpTool.Glue) {
                glueStart?.let { g ->
                    val aS = w2s(g.from)
                    drawCircle(Color(0xFF6B9B6B), radius = 5.dp.toPx(), center = aS)
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = aS, style = Stroke(width = 1.5.dp.toPx()))
                    mouseWorld?.let { mw ->
                        drawLine(Color(0xFF6B9B6B), aS, w2s(mw), strokeWidth = 2.dp.toPx(), pathEffect = dash5)
                    }
                }
            }

            // 11. 绘制预览
            if (edit) {
                mouseWorld?.let { mw ->
                    if (tool == FpTool.DrawRect) {
                        val start = drawRect?.first
                        if (start != null) {
                            val p1 = w2s(start)
                            val p2 = w2s(drawRect?.second ?: mw)
                            val l = min(p1.x, p2.x)
                            val t = min(p1.y, p2.y)
                            val w = abs(p2.x - p1.x)
                            val h = abs(p2.y - p1.y)
                            drawRect(Color(0x1FB88C6E), topLeft = Offset(l, t), size = Size(w, h))
                            drawRect(palette.brand, topLeft = Offset(l, t), size = Size(w, h), style = Stroke(width = 2.dp.toPx(), pathEffect = dash6))
                        }
                    }
                    if (tool == FpTool.DrawPoly && drawPoly.isNotEmpty()) {
                        val pts = drawPoly.map { w2s(it) } + w2s(mw)
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        }
                        if (pts.size >= 3) {
                            // 仅填充预览外框时保持简单:不额外闭合不规则形状,Web 预览同样只画折线
                        }
                        drawPath(path, palette.brand, style = Stroke(width = 2.dp.toPx(), pathEffect = dash6))
                        drawPoly.forEach { p ->
                            val sp = w2s(p)
                            drawCircle(Color.White, radius = 4.dp.toPx(), center = sp)
                            drawCircle(palette.brand, radius = 4.dp.toPx(), center = sp, style = Stroke(width = 1.5.dp.toPx()))
                        }
                    }
                }
            }

            // 12. 摆放拖拽预览
            if (edit && placement != null) {
                val ghostCenter = placeDragWorld
                if (ghostCenter != null) {
                    val f = placement.furniture
                    val preset = placement.type?.let { t -> FURN_PRESETS.firstOrNull { it.type == t } }
                    val gw = if (f != null) 200f else (preset?.w ?: 100f)
                    val gh = if (f != null) 100f else (preset?.h ?: 100f)
                    val inside = rooms.any { r ->
                        val poly = effPolys[r.id] ?: emptyList()
                        poly.size >= 3 && pointInPoly(ghostCenter, poly)
                    }
                    // 已有家具落点可回退到首个房间;新建预设必须落在房间内
                    val okPlace = if (f != null) rooms.isNotEmpty() else inside
                    val gc = if (okPlace) Color(0xFF6B9B6B) else Color(0xFFB04A3A)
                    val tl = w2s(Pt(ghostCenter.x - gw / 2f, ghostCenter.y - gh / 2f))
                    val sz = Size(gw * k, gh * k)
                    drawRect(gc.copy(alpha = 0.16f), topLeft = tl, size = sz)
                    drawRect(gc, topLeft = tl, size = sz, style = Stroke(width = 2.dp.toPx(), pathEffect = dash6))
                    if (!okPlace) {
                        drawFpText("请拖到房间里", ghostCenter.x * k + tx, ghostCenter.y * k + ty - gh * k / 2f - 10.dp.toPx(), gc, 11.sp.toPx(), bold = true, strokeColor = Color(0xE6FFFDF8), strokeWidth = 3.dp.toPx())
                    }
                }
            }

            // 13. 吸附提示线
            val sl = snapLine
            if (sl != null) {
                val sa = w2s(sl.a)
                val sb = w2s(sl.b)
                val snapColor = Color(0xFF6B9B6B)
                drawLine(snapColor, sa, sb, strokeWidth = 1.6.dp.toPx(), pathEffect = dash5)
                drawCircle(snapColor.copy(alpha = 0.22f), radius = 6.dp.toPx(), center = sb)
                drawCircle(snapColor, radius = 3.dp.toPx(), center = sb)
            }
        }

        // 空户型引导
        if (!floorDesigned && !edit) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .epClickable { onToggleEdit() },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    val noRooms = rooms.isEmpty()
                    Text(
                        text = if (noRooms) "这一层还没有房间" else "还没有设计户型图",
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (noRooms) "画下第一个房间,开始你的户型图" else "已录入的房间还没画进户型图,点击下方按钮开始绘制",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    EpButton(text = "编辑", onClick = onToggleEdit, kind = EpButtonKind.Primary)
                }
            }
        }

        // 楼层切换 (左下)
        if (floors.size > 1 || edit) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                floors.forEachIndexed { idx, f ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val active = f == currentFloor
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.brand else palette.card.copy(alpha = 0.92f))
                                .border(1.dp, if (active) palette.brand else palette.border, RoundedCornerShape(8.dp))
                                .epClickable { onSwitchFloor(f) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${f}F",
                                color = if (active) palette.brandText else palette.text,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                        if (edit) {
                            if (floors.size > 1) {
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.card.copy(alpha = 0.92f))
                                        .border(1.dp, palette.border, RoundedCornerShape(6.dp)),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = "↑",
                                        color = if (idx > 0) palette.text2 else palette.text3.copy(alpha = 0.4f),
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .epClickable(enabled = idx > 0) { if (idx > 0) onSwapFloor(f, floors[idx - 1]) },
                                    )
                                    Text(
                                        text = "↓",
                                        color = if (idx < floors.lastIndex) palette.text2 else palette.text3.copy(alpha = 0.4f),
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .epClickable(enabled = idx < floors.lastIndex) { if (idx < floors.lastIndex) onSwapFloor(f, floors[idx + 1]) },
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.card.copy(alpha = 0.92f))
                                    .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                                    .epClickable { onRenameFloor(f) },
                                contentAlignment = Alignment.Center,
                            ) {
                                EpGlyphIcon(EpGlyph.Edit, palette.text2, size = 14.dp)
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.card.copy(alpha = 0.92f))
                                    .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                                    .epClickable { onDeleteFloor(f) },
                                contentAlignment = Alignment.Center,
                            ) {
                                EpGlyphIcon(EpGlyph.Delete, palette.danger, size = 14.dp)
                            }
                        }
                    }
                }
                if (edit) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.card.copy(alpha = 0.92f))
                            .border(1.dp, palette.brand.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .epClickable { onAddFloor() },
                        contentAlignment = Alignment.Center,
                    ) {
                        EpGlyphIcon(EpGlyph.Plus, palette.brand, size = 16.dp)
                    }
                }
            }
        }

        // 适配视图 (右下)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.card.copy(alpha = 0.92f))
                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                .epClickable {
                    fitPending = true
                    val w = if (canvasSize.width > 0) canvasSize.width.toFloat() else 800f
                    val h = if (canvasSize.height > 0) canvasSize.height.toFloat() else 500f
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE
                    var any = false
                    fun inc(x: Float, y: Float) {
                        any = true
                        if (x < minX) minX = x
                        if (y < minY) minY = y
                        if (x > maxX) maxX = x
                        if (y > maxY) maxY = y
                    }
                    rooms.forEach { room ->
                        val poly = parsePoly(room.geometry)
                        if (poly.size >= 3) poly.forEach { inc(it.x, it.y) }
                    }
                    furnitures.filter { it.placed() }.forEach { f ->
                        inc(f.fx(), f.fy())
                        inc(f.fx() + f.fw(), f.fy() + f.fh())
                    }
                    if (imgSize != null) {
                        inc(imgLocal.x, imgLocal.y)
                        inc(imgLocal.x + imgSize.width * imgLocal.k, imgLocal.y + imgSize.height * imgLocal.k)
                    }
                    if (!any) {
                        minX = 0f; minY = 0f; maxX = 1000f; maxY = 700f
                    }
                    val bw = (maxX - minX).takeIf { it > 1f } ?: 1000f
                    val bh = (maxY - minY).takeIf { it > 1f } ?: 700f
                    val nk = min(w / bw, h / bh) * 0.85f
                    viewK = nk
                    viewTx = (w - bw * nk) / 2f - minX * nk
                    viewTy = (h - bh * nk) / 2f - minY * nk
                    fitPending = false
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp)) {
                val c = Color(0xFF5C4C3D)
                val sw = 1.6.dp.toPx()
                val half = size.minDimension / 2f
                val len = half * 0.45f
                // 四个边角
                drawLine(c, Offset(0f, len), Offset(0f, 0f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, Offset(0f, 0f), Offset(len, 0f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, Offset(size.width - len, 0f), Offset(size.width, 0f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, Offset(size.width, 0f), Offset(size.width, len), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, Offset(0f, size.height - len), Offset(0f, size.height), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, Offset(0f, size.height), Offset(len, size.height), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, Offset(size.width - len, size.height), Offset(size.width, size.height), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(c, Offset(size.width, size.height - len), Offset(size.width, size.height), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }

        // 摆放 / 吸附提示
        if (edit && (placement != null || snapHint != null)) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (placement != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.brand.copy(alpha = 0.92f))
                            .epClickable { onCancelPlacement() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "点击或拖到画布摆放：${placement.type ?: placement.furniture?.name.orEmpty()}",
                            color = palette.brandText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                snapHint?.let { hint ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xE66B9B6B))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = hint,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // 缩略图 (右上)
        FpThumb(
            rooms = rooms,
            furnitures = furnitures.filter { it.placed() },
            visibleItems = visibleItems,
            highlightIds = highlightIds,
            viewK = viewK,
            viewTx = viewTx,
            viewTy = viewTy,
            canvasSize = canvasSize,
            collapsed = thumbCollapsed,
            onToggleCollapsed = { thumbCollapsed = !thumbCollapsed },
            onPanTo = { worldX, worldY ->
                val w = if (canvasSize.width > 0) canvasSize.width.toFloat() else 800f
                val h = if (canvasSize.height > 0) canvasSize.height.toFloat() else 500f
                viewTx = w / 2f - worldX * viewK
                viewTy = h / 2f - worldY * viewK
            },
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
        )

        // 标定确认 / 清除测量 (底部居中)
        if (edit && tool == FpTool.Calibrate && calibLine != null) {
            val line = calibLine!!
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xEBE0A030))
                    .epClickable {
                        val px = hypot((line.second.x - line.first.x).toDouble(), (line.second.y - line.first.y).toDouble()).toFloat()
                        calibLine = null
                        calibFirst = null
                        callbacks.onCalibrate(px)
                    }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text("确认标定", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        } else if (edit && tool == FpTool.Ruler && (rulers.isNotEmpty() || rulerFirst != null)) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xEB4A8FC2))
                    .epClickable {
                        rulerFirst = null
                        callbacks.onSaveRulers(emptyList())
                    }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text("清除测量", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 搜索结果面板 (右下,盖住适配按钮)
        if (searchFailure || searchResults.isNotEmpty() || aiSearching || searched) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .width(260.dp)
                    .heightIn(max = 260.dp)
                    .shadow(4.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.card.copy(alpha = 0.96f))
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
            ) {
                ItemSearchResults(searchResults, searchSource, searchFailure, aiSearching, searched, onRetrySearch, onLocateItem)
            }
        }
    }
}

@Composable
private fun FpThumb(
    rooms: List<Room>,
    furnitures: List<Furniture>,
    visibleItems: List<AbsItem>,
    highlightIds: Set<Long>,
    viewK: Float,
    viewTx: Float,
    viewTy: Float,
    canvasSize: IntSize,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    onPanTo: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var mapSize by remember { mutableStateOf(IntSize.Zero) }

    val bounds = remember(rooms, furnitures, visibleItems, highlightIds) {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var any = false
        fun inc(x: Float, y: Float) {
            any = true
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        rooms.forEach { r ->
            val poly = parsePoly(r.geometry)
            if (poly.size >= 3) poly.forEach { inc(it.x, it.y) }
        }
        furnitures.forEach { f ->
            if (f.placed()) {
                inc(f.fx(), f.fy())
                inc(f.fx() + f.fw(), f.fy() + f.fh())
            }
        }
        visibleItems.filter { it.item.id in highlightIds }.forEach { abs ->
            if (abs.ax != 0f || abs.ay != 0f) inc(abs.ax, abs.ay)
        }
        if (!any) {
            minX = 0f; minY = 0f; maxX = 1000f; maxY = 700f
        }
        // 留一点边距
        val padX = max((maxX - minX) * 0.06f, 10f)
        val padY = max((maxY - minY) * 0.06f, 10f)
        BBox(minX - padX, minY - padY, maxX + padX, maxY + padY)
    }

    val latestBounds = rememberUpdatedState(bounds)
    val latestPan = rememberUpdatedState(onPanTo)
    val latestMapSize = rememberUpdatedState(mapSize)

    Column(
        modifier = modifier
            .width(168.dp)
            .shadow(3.dp, shape)
            .clip(shape)
            .background(palette.card.copy(alpha = 0.96f))
            .border(1.dp, palette.brand.copy(alpha = 0.35f), shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (collapsed) 24.dp else 18.dp)
                .background(palette.brand.copy(alpha = 0.10f))
                .epClickable { onToggleCollapsed() }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(3) {
                    Box(Modifier.size(3.dp).clip(CircleShape).background(palette.text3.copy(alpha = 0.65f)))
                }
            }
        }
        if (!collapsed) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .onSizeChanged { mapSize = it }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun pan(screen: Offset) {
                                val ms = latestMapSize.value
                                if (ms.width <= 0 || ms.height <= 0) return
                                val b = latestBounds.value
                                val w = ms.width.toFloat()
                                val h = ms.height.toFloat()
                                val bw = (b.maxX - b.minX).takeIf { it > 0.001f } ?: 1f
                                val bh = (b.maxY - b.minY).takeIf { it > 0.001f } ?: 1f
                                val s = min(w / bw, h / bh)
                                val ox = (w - bw * s) / 2f - b.minX * s
                                val oy = (h - bh * s) / 2f - b.minY * s
                                val wx = (screen.x - ox) / s
                                val wy = (screen.y - oy) / s
                                latestPan.value(wx, wy)
                            }
                            pan(down.position)
                            var active = true
                            while (active) {
                                val event = awaitPointerEvent()
                                val ch = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (ch == null || !ch.pressed) {
                                    active = false
                                } else {
                                    pan(ch.position)
                                    ch.consume()
                                }
                            }
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val b = bounds
                val bw = (b.maxX - b.minX).takeIf { it > 0.001f } ?: 1f
                val bh = (b.maxY - b.minY).takeIf { it > 0.001f } ?: 1f
                val s = min(w / bw, h / bh)
                val ox = (w - bw * s) / 2f - b.minX * s
                val oy = (h - bh * s) / 2f - b.minY * s
                fun ts(p: Pt): Offset = Offset(p.x * s + ox, p.y * s + oy)

                rooms.forEach { r ->
                    val poly = parsePoly(r.geometry)
                    if (poly.size >= 3) {
                        val pts = poly.map { ts(it) }
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            close()
                        }
                        drawPath(path, Color(0x26B88C6E))
                        drawPath(path, Color(0x808B7355), style = Stroke(width = 1.dp.toPx()))
                    }
                }
                furnitures.forEach { f ->
                    if (f.placed()) {
                        val tl = ts(Pt(f.fx(), f.fy()))
                        val sz = Size(f.fw() * s, f.fh() * s)
                        drawRect(Color(0x33B04A3A), topLeft = tl, size = sz)
                        drawRect(Color(0x80B04A3A), topLeft = tl, size = sz, style = Stroke(width = 0.8.dp.toPx()))
                    }
                }
                visibleItems.filter { it.item.id in highlightIds }.forEach { abs ->
                    val c = ts(Pt(abs.ax, abs.ay))
                    drawCircle(Color(0xFFE0A030), radius = 3.dp.toPx(), center = c)
                    drawCircle(Color.White, radius = 3.dp.toPx(), center = c, style = Stroke(width = 1.dp.toPx()))
                }
                // 视口框
                if (canvasSize.width > 0 && canvasSize.height > 0 && viewK > 0f) {
                    val wx1 = -viewTx / viewK
                    val wy1 = -viewTy / viewK
                    val wx2 = (canvasSize.width - viewTx) / viewK
                    val wy2 = (canvasSize.height - viewTy) / viewK
                    val p1 = ts(Pt(wx1, wy1))
                    val p2 = ts(Pt(wx2, wy2))
                    val left = min(p1.x, p2.x)
                    val top = min(p1.y, p2.y)
                    val vw = abs(p2.x - p1.x)
                    val vh = abs(p2.y - p1.y)
                    drawRect(palette.brand.copy(alpha = 0.08f), topLeft = Offset(left, top), size = Size(vw, vh))
                    drawRect(palette.brand, topLeft = Offset(left, top), size = Size(vw, vh), style = Stroke(width = 2.dp.toPx()))
                }
            }
        }
    }
}

private fun DrawScope.drawFpText(
    text: String,
    x: Float,
    y: Float,
    color: Color,
    sizePx: Float,
    bold: Boolean = false,
    align: Paint.Align = Paint.Align.CENTER,
    strokeColor: Color? = null,
    strokeWidth: Float = 0f,
) {
    if (text.isEmpty() || sizePx <= 0f) return
    val canvas = drawContext.canvas.nativeCanvas
    val typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    if (strokeColor != null && strokeWidth > 0f) {
        val sp = Paint().apply {
            isAntiAlias = true
            textSize = sizePx
            textAlign = align
            this.color = strokeColor.toArgb()
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            this.typeface = typeface
        }
        canvas.drawText(text, x, y, sp)
    }
    val p = Paint().apply {
        isAntiAlias = true
        textSize = sizePx
        textAlign = align
        this.color = color.toArgb()
        style = Paint.Style.FILL
        this.typeface = typeface
    }
    canvas.drawText(text, x, y, p)
}

private sealed interface FpDrag {
    data class Pan(val startTx: Float, val startTy: Float, val downScreen: Offset) : FpDrag
    data class RoomBody(
        val roomId: Long,
        val startPoly: List<Pt>,
        val startWorld: Pt,
        val origFurn: List<Furniture>,
    ) : FpDrag
    data class RoomVertex(
        val roomId: Long,
        val index: Int,
        val startWorld: Pt,
        val origPolys: Map<Long, List<Pt>>,
        val startPoint: Pt,
        val linked: List<Pair<Long, Int>>,
    ) : FpDrag
    data class RoomEdge(
        val roomId: Long,
        val startIdx: Int,
        val endIdx: Int,
        val startWorld: Pt,
        val origPolys: Map<Long, List<Pt>>,
        val startA: Pt,
        val startB: Pt,
    ) : FpDrag
    data class FurnMove(val id: Long, val startWorld: Pt, val startFurn: Furniture) : FpDrag
    data class FurnResize(val id: Long, val handle: String, val startWorld: Pt, val startFurn: Furniture) : FpDrag
    data class BgMove(val startWorld: Pt, val startImg: ImageTransform) : FpDrag
    data class BgResize(
        val corner: String,
        val startWorld: Pt,
        val startImg: ImageTransform,
        val anchor: Pt,
        val anchorLocal: Offset,
        val startLen: Float,
    ) : FpDrag
    data class DrawRect(val startWorld: Pt) : FpDrag
    data class CalibDrag(val mode: String, val startLine: Pair<Pt, Pt>, val startWorld: Pt) : FpDrag
    data class Place(val startWorld: Pt) : FpDrag
}


@Composable
private fun ItemSearchResults(
    searchResults: List<ItemRow>,
    searchSource: String,
    searchFailure: Boolean,
    aiSearching: Boolean,
    searched: Boolean,
    onRetrySearch: () -> Unit,
    onLocateItem: (ItemRow) -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    when {
        searchFailure -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("暂时查不到，请重试。", color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(
                    text = "重试",
                    color = palette.brand,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onRetrySearch() }.padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        searchResults.isNotEmpty() -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "搜索命中 (${searchResults.size})",
                    color = palette.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (searchSource == "ai") "AI 找物" else "关键词搜索",
                    color = palette.text3,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.height(6.dp))
            searchResults.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .then(if (row.houseId != null) Modifier.epClickable { onLocateItem(row) } else Modifier)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!row.imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(AppConfig.fileUrl(row.imageUrl))
                                .crossfade(false)
                                .build(),
                            contentDescription = row.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(palette.card2),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = row.name,
                            color = palette.text,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val path = listOfNotNull(
                            row.houseName?.takeIf { it.isNotBlank() },
                            row.floor?.let { "${it} 层" },
                            row.roomName?.takeIf { it.isNotBlank() },
                            row.furnitureName?.takeIf { it.isNotBlank() },
                            row.position.takeIf { it.isNotBlank() },
                        ).joinToString(" / ")
                        if (path.isNotBlank()) {
                            Text(
                                text = path,
                                color = palette.text3,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        aiSearching -> {
            Text("AI 语义找物中…", color = palette.text2, fontSize = 12.sp)
        }
        searched -> {
            Text("未找到相关物品,换个说法试试", color = palette.text2, fontSize = 12.sp)
        }
    }
}
