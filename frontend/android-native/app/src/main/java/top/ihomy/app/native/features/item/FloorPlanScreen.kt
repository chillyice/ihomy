package top.ihomy.app.nativeclient.features.item

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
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

internal data class FpPlacement(
    val type: String? = null, val furniture: Furniture? = null,
    val template: List<Pt>? = null, val copyName: String? = null,
    val sourceScale: Double = 100.0,
    val destination: Pair<Long, Int>? = null,
) {
    fun onLevelChange(houseId: Long?, floor: Int): FpPlacement? =
        takeIf { destination == (houseId to floor) }

    val label: String get() = copyName ?: type ?: furniture?.name ?: "房间轮廓"
    fun dimensions(scale: Double): Pair<Float, Float> = furnitureDimensions(furniture, type, sourceScale, scale)
}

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


private data class GlueStart(
    val roomAId: Long,
    val roomBId: Long,
    val from: Pt,
    val s: Pt,
    val t: Pt,
)

@Serializable
private data class FpRoomSnap(val id: Long, val geometry: String)

@Serializable
private data class FpFurnSnap(
    val id: Long,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val roomId: Long?,
    val rotation: Int,
)

/** 一次可撤销的编辑操作:房间几何与家具几何可同时记录(拖房间时家具级联平移合为一步)。 */
private data class FpHistoryEntry(
    val beforeRooms: List<FpRoomSnap> = emptyList(),
    val afterRooms: List<FpRoomSnap> = emptyList(),
    val beforeFurn: List<FpFurnSnap> = emptyList(),
    val afterFurn: List<FpFurnSnap> = emptyList(),
    val pins: List<JsonObject> = emptyList(),
    val pinStep: ItemPinStep? = null,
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
    val onCorner: (Long, Int) -> Unit,
    val onSelectFurniture: (Long?) -> Unit,
    val onManageFurniture: (Long) -> Unit,
    val onEditFurnitureItems: (Long) -> Unit,
    val onOpenPins: (Long, Set<Long>) -> Unit,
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
    val lockedFurniture: Set<Long>,
    val placement: FpPlacement?,
    val floorDesigned: Boolean,
)

private fun fpErrorText(e: Exception, fallback: String): String =
    (e as? ApiError)?.userMessage?.takeIf { it.isNotBlank() } ?: fallback

private fun houseDisplayName(h: House): String =
    if (h.shared) "${h.name} · 共享自 ${h.ownerFamilyName ?: "-"}" else h.name

private fun toolHintOf(tool: FpTool): String = when (tool) {
    FpTool.DrawRect -> "拖动对角，或点起点再点对角。尺寸可继续调整。"
    FpTool.DrawPoly -> "沿墙依次点按。点起点或「闭合」完成，撤销优先退一点。"
    FpTool.Cut -> "在房间边或顶点上下刀,再点击另一条边或顶点(自动吸附),沿连线把房间拆成两个(连线不能穿过顶点或跨出房间)"
    FpTool.Glue -> "两个房间的边贴合后,点贴合边或其端点,再点共享段上任意处,把两个房间合并成一个"
    FpTool.Calibrate -> "在底图上点两个点(如已知长度的墙),输入两点间真实距离(米),自动换算画布比例尺,面积与边长更准确"
    FpTool.Ruler -> "点两点测量距离（自动吸附房间边角与家具），可连续测多次，结果以米显示"
    FpTool.Image -> "拖动底图移动位置，拖四角等比缩放，把底图尺寸与画好的房间对齐（底图分辨率和画布比例尺往往不一致）"
    FpTool.Select -> "拖动房间、墙角或家具。点墙边可精调尺寸，点家具查看物品或改位置。"
}

private fun fmtRulerM(px: Float, scale: Double): String {
    val m = px / (if (scale != 0.0) scale.toFloat() else 100f)
    return if (m >= 100f) String.format(Locale.US, "%.0f", m) else String.format(Locale.US, "%.2f", m)
}

private fun edgeLenM(scale: Double, a: Pt, b: Pt): String {
    val px = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
    return fmtRulerM(px, scale)
}

private fun absoluteItem(it: FloorItem, furnitures: List<Furniture>, rooms: List<Room>): PlanPin? =
    itemAnchor(it, furnitures, rooms)?.takeIf { a -> a.level == "point" }?.let { a -> PlanPin(it, a.point) }

private fun posInPoly(p: Pt, poly: List<Pt>): Boolean =
    if (poly.size < 3) false else pointInPoly(p, poly)

private fun roomIdAt(p: Pt, rooms: List<Room>, polys: Map<Long, List<Pt>>): Long? {
    for (room in rooms.asReversed()) {
        val poly = polys[room.id] ?: parsePoly(room.geometry)
        if (poly.size >= 3 && pointInPoly(p, poly)) return room.id
    }
    return null
}

private fun furnitureHits(p: Pt, furnitures: List<Furniture>): List<Furniture> =
    furnitures.filter { f ->
        f.placed() && p.x in f.fx()..(f.fx()+f.fw()) && p.y in f.fy()..(f.fy()+f.fh())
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

internal fun voiceIntentOf(text: String): String {
    val t = text.trim()
    if (Regex("[找哪]").containsMatchIn(t)) return "find"
    if (Regex("[放摆搁塞挂]").containsMatchIn(t)) return "put"
    return "find"
}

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
    initialResult: ItemRow? = null,
    initialItemId: Long? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = LocalItemCommands.current
    val loggedIn = env.session.isLoggedIn
    val isTablet = device.isTablet
    var planLayers by rememberPlanLayers()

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
    val itemFocus = LocalItemEditorFocus.current
    androidx.compose.runtime.DisposableEffect(editMode, itemFocus) {
        itemFocus?.value = editMode
        onDispose { itemFocus?.value = false }
    }
    var manageLevels by remember(currentHouseId, editMode) { mutableStateOf(false) }
    var tool by remember { mutableStateOf(FpTool.Select) }
    val sketch = remember { RoomSketch() }
    var sidebarTab by remember { mutableStateOf("rooms") }
    var opacity by remember { mutableFloatStateOf(1f) }
    var imageTransform by remember { mutableStateOf(ImageTransform()) }
    var fitKey by remember { mutableIntStateOf(0) }
    var loadedPlan by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var showScene by remember(currentHouseId, currentFloor, editMode) { mutableStateOf(false) }
    val planReady = currentHouseId != null && loadedPlan == (currentHouseId to currentFloor)
    var focusItemId by remember { mutableStateOf<Long?>(null) }
    var focusRulerId by remember { mutableStateOf<String?>(null) }
    var focusSeq by remember { mutableIntStateOf(0) }
    var selectedFurnitureId by remember { mutableStateOf<Long?>(null) }
    var placement by remember { mutableStateOf<FpPlacement?>(null) }
    var previewFurn by remember { mutableStateOf<Furniture?>(null) }
    var manageFurniture by remember { mutableStateOf<Furniture?>(null) }
    var lockedFurniture by remember(currentHouseId, currentFloor, editMode) { mutableStateOf(emptySet<Long>()) }
    var sizeDialog by remember { mutableStateOf(false) }
    var wallDialog by remember { mutableStateOf<Pair<Long,Int>?>(null) }
    var reshape by remember { mutableStateOf<ReshapeChoice?>(null) }
    var drawTarget by remember { mutableStateOf<Room?>(null) }
    var selectedRoom by remember { mutableStateOf<Room?>(null) }
    var designRoom by remember(currentHouseId,currentFloor,editMode) { mutableStateOf<Room?>(null) }
    var drawnRoom by remember(currentHouseId, currentFloor, editMode) { mutableStateOf<Long?>(null) }
    var chooseMove by remember { mutableStateOf(false) }
    var selectedRoomIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var roomSelectMode by remember { mutableStateOf(false) }
    var showHousePick by remember { mutableStateOf(false) }
    var showHouseDialog by remember { mutableStateOf(false) }
    var roomSeed by remember { mutableStateOf<FpRoomSeed?>(null) }
    var showFurnDialog by remember { mutableStateOf(false) }
    var editingFurniture by remember { mutableStateOf<Furniture?>(null) }
    var furnPresetRoomId by remember { mutableStateOf<Long?>(null) }
    var furnItemsId by remember { mutableStateOf<Long?>(null) }
    var nearbyIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var prompt by remember { mutableStateOf<FpPrompt?>(null) }
    var confirm by remember { mutableStateOf<FpConfirm?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var imageSource by remember { mutableStateOf<PlanImageSource?>(null) }
    var imageTarget by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var cornerDialog by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var segmentDialog by remember { mutableStateOf(false) }

    var undoStack by remember { mutableStateOf<List<FpHistoryEntry>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<FpHistoryEntry>>(emptyList()) }
    var historyBusy by remember { mutableStateOf(false) }

    var aiDlg by remember { mutableStateOf(false) }
    var aiText by remember { mutableStateOf("") }

    var voiceListening by remember { mutableStateOf(false) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var voiceTimeoutJob by remember { mutableStateOf<Job?>(null) }

    var homeSelection by remember(initialItemId) { mutableStateOf(initialItemId) }
    var searchKeyword by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ItemRow>>(emptyList()) }
    var searchSource by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }
    var searchBusy by remember { mutableStateOf(false) }
    var aiSearching by remember { mutableStateOf(false) }
    var searchFailure by remember { mutableStateOf(false) }
    var searchSeq by remember { mutableIntStateOf(0) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val resultScroll = rememberLazyListState()
    var resultArea by remember { mutableIntStateOf(0) }
    var resultGroup by remember { mutableStateOf<ItemScope?>(null) }
    var searchHouse by remember { mutableStateOf<Long?>(null) }
    var textRecord by remember { mutableStateOf<ItemRow?>(null) }
    var editRecord by remember { mutableStateOf<ItemFormSeed?>(null) }
    val scoped = remember(searchResults, resultArea, searchHouse) {
        when (resultArea) {
            1 -> searchResults.filter { it.houseId == searchHouse }
            2 -> searchResults.filter { it.locationLevel != "point" }
            else -> searchResults
        }
    }
    val resultScopes = remember(scoped) { itemScopes(scoped) }
    val visibleRows = remember(scoped, resultGroup) {
        resultGroup?.let { g -> scoped.filter(g::contains) } ?: scoped
    }
    var mapOpen by remember(focusedSearch, initialMap) { mutableStateOf(focusedSearch && initialMap) }
    val showResults = focusedSearch && !mapOpen
    val goBack: () -> Unit = { if (mapOpen && initialResult == null && initialItemId == null) mapOpen = false else onBack() }
    BackHandler(enabled = mapOpen) { goBack() }

    val currentHouse = houses.firstOrNull { it.id == currentHouseId }
    val floorViews = remember(currentHouseId, currentHouse?.floorPlans, editMode) { FloorPlanViews() }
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

    fun clearHistory() {
        undoStack = emptyList()
        redoStack = emptyList()
    }

    suspend fun loadPlanFor(houseId: Long, floor: Int, ownStep: Boolean = false): Boolean {
        if (houseId != currentHouseId || floor != currentFloor) return false
        val seq = ++planSeq
        val key = houseId to floor
        loadError = null
        return try {
            val fp = env.api.get<FloorPlanData>(
                "/item/floor-plan",
                mapOf("houseId" to houseId.toString(), "floor" to floor.toString()),
            )
            if (seq != planSeq || currentHouseId != houseId || currentFloor != floor) return false
            val root = parseFloorPlans(houses.firstOrNull { it.id == houseId }?.floorPlans)
            if (fp.houseId != houseId || fp.floor != floor) return false
            if (loadedPlan == key && fp.planVersion != floorPlan.planVersion && (!ownStep || !fp.follows(floorPlan))) {
                clearHistory()
            }
            commands.observe(fp)
            floorPlan = fp
            houses = houses.map { if (it.id == houseId) it.copy(planVersion = fp.planVersion) else it }
            opacity = floorLevelOpacity(root, floor)
            imageTransform = floorLevelImageTransform(root, floor)
            loadedPlan = key
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (seq == planSeq && currentHouseId == houseId && currentFloor == floor) {
                if ((e as? ApiError)?.itemStatus in setOf(401, 403, 404) && loadedPlan != null) {
                    commands.invalidate()
                    return false
                }
                val reason = fpErrorText(e, "加载失败")
                if (loadedPlan != key) loadError = reason else context.itemToast(reason)
            }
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
            if (housesToo) {
                houses = env.api.get("/item/house/list")
                commands.catalog(houses)
            }
            if (roomsToo) allRooms = env.api.get("/item/room/list")
            if (furnituresToo) allFurnitures = env.api.get("/item/furniture/list")
            val hid = currentHouseId
            if (plan && hid != null && !loadPlanFor(hid, currentFloor) && hid == currentHouseId) commands.refreshFailed()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            commands.refreshFailed()
            context.itemToast(fpErrorText(e, "加载失败"))
        }
    }

    suspend fun patchLevel(houseId: Long, floor: Int, patch: JsonObject): Boolean {
        return try {
            commands.levels(houseId, floor, "PATCH", patch = patch)
            reloadData(housesToo = true, plan = true)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            context.itemToast(fpErrorText(e, "保存失败"))
            opacity = floorLevelOpacity(floorRoot, currentFloor)
            imageTransform = floorLevelImageTransform(floorRoot, currentFloor)
            false
        }
    }

    fun saveLevel(
        house: House, floor: Int, action: String, target: Int? = null,
        order: List<Int>? = null, ids: List<Long> = emptyList(), next: Int? = null,
    ) {
        if (commands.active || historyBusy) return
        scope.launch {
            try {
                if (!commands.levels(house.id, floor, action, target, order, ids)) return@launch
                if (currentHouseId != house.id) return@launch
                next?.let { currentFloor = it }
                floorTouched = true
                selectedRoomIds = emptySet()
                roomSelectMode = false
                undoStack = emptyList()
                redoStack = emptyList()
                reloadData(true, true, true)
                fitKey++
                context.itemToast("更改已保存")
            } catch (e: ApiError) {
                context.itemToast(e.userMessage)
            }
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
        rotation = f.rotation ?: 0,
    )

    fun pushHistory(entry: FpHistoryEntry) {
        if (entry.beforeRooms.isEmpty() && entry.beforeFurn.isEmpty() && entry.pinStep == null) return
        undoStack = (undoStack + entry).takeLast(50)
        redoStack = emptyList()
    }

    fun geometry(entry: FpHistoryEntry, step: Int = 0, review: String? = null, onSaved: () -> Unit = {}) {
        val hid = currentHouseId ?: return
        val level = currentFloor
        if (!planReady || commands.active || historyBusy) return
        val previous = step < 0
        val rooms = if (previous) entry.beforeRooms else entry.afterRooms
        val furniture = if (previous) entry.beforeFurn else entry.afterFurn
        val prior = floorPlan
        val pinChange = entry.pinStep?.payload(prior, redo = step > 0)
        if (entry.pinStep != null && pinChange == null) {
            clearHistory()
            context.itemToast("位置已更新，请按最新结果操作")
            return
        }
        if (rooms.isEmpty() && furniture.isEmpty() && pinChange == null) return
        val ids = rooms.map { it.id }.toSet()
        val pins = floorPlan.items.mapNotNull { item ->
            if (item.furnitureId != null || item.roomId !in ids || item.markSource != "MANUAL" ||
                item.relX == null || item.relY == null) return@mapNotNull null
            buildJsonObject {
                put("id", item.id)
                put("roomId", item.roomId)
                put("relX", item.relX)
                put("relY", item.relY)
            }
        }
        val payload = buildJsonObject {
            put("houseId", hid)
            put("floor", level)
            put("rooms", itemJson.encodeToJsonElement(rooms))
            put("furnitures", itemJson.encodeToJsonElement(furniture))
            if (previous && entry.pins.isNotEmpty()) put("pins", JsonArray(entry.pins))
        }
        val expected = commands.snapshot()
        historyBusy = true
        scope.launch {
            try {
                if (review != null && !commands.ask("核对本次调整", review)) return@launch
                if (pinChange != null) commands.write("/item/locations", pinChange, hid, expected = expected)
                else commands.write("/item/floor-plan/geometry", payload, hid, expected = expected)
                onSaved()
                if (currentHouseId != hid || currentFloor != level) return@launch
                if (!loadPlanFor(hid, level, ownStep = true)) {
                    clearHistory()
                    commands.refreshFailed()
                    return@launch
                }
                if (!floorPlan.follows(prior)) {
                    clearHistory()
                    context.itemToast("户型已有其他调整，已按最新状态刷新")
                    return@launch
                }
                val loadedRooms = floorPlan.rooms.associateBy { it.id }
                val loadedFurn = floorPlan.furnitures.associateBy { it.id }
                allRooms = allRooms.map { loadedRooms[it.id] ?: it }
                allFurnitures = allFurnitures.map { loadedFurn[it.id] ?: it }
                when (step) {
                    -1 -> {
                        undoStack = undoStack.dropLast(1)
                        redoStack = (redoStack + entry).takeLast(50)
                    }
                    1 -> {
                        redoStack = redoStack.dropLast(1)
                        undoStack = (undoStack + entry).takeLast(50)
                    }
                    else -> pushHistory(entry.copy(
                        afterRooms = entry.afterRooms.map { snap ->
                            loadedRooms[snap.id]?.geometry?.let { FpRoomSnap(snap.id, it) } ?: snap
                        },
                        afterFurn = entry.afterFurn.map { snap -> loadedFurn[snap.id]?.let(::furnSnapOf) ?: snap },
                        pins = pins,
                    ))
                }
            } catch (e: ApiError) {
                context.itemToast(e.userMessage)
            } finally {
                historyBusy = false
            }
        }
    }

    fun runHistory(redo: Boolean) {
        if (historyBusy || commands.active) return
        val entry = (if (redo) redoStack else undoStack).lastOrNull()
        if (entry != null) {
            geometry(entry, if (redo) 1 else -1)
            return
        }
        val receipt = floorPlan.undo
        if (!redo && receipt != null && (receipt.undoSeconds ?: 0) > 0) {
            val hid = currentHouseId ?: return
            scope.launch {
                try {
                    if (!commands.ask("撤销上次拆分或合并", "将恢复原房间与物品归属，此操作不能重做。")) return@launch
                    commands.write("/item/operations/${receipt.requestId}/undo", buildJsonObject {}, hid, "POST")
                    clearHistory()
                    reloadData(true, true, true)
                } catch (e: ApiError) {
                    context.itemToast(e.userMessage)
                }
            }
        } else context.itemToast(if (redo) "没有可重做的操作" else "没有可撤销的操作")
    }

    fun applyOutline(id: Long, poly: List<Pt>, movedFurn: List<Furniture>? = null, isolated: Boolean = false,
                     normalOnly: Boolean = false, approved: PlanChange? = null) {
        val originals = floorPlan.rooms.associate { it.id to parsePoly(it.geometry) }
        val result = approved ?: planChange(originals, id, poly, isolated || movedFurn != null, normalOnly = normalOnly)
        if (approved == null && movedFurn == null && originals[id]?.size == poly.size &&
            result.review.isNotEmpty() && !historyBusy && !commands.active) {
            val linked = planChange(originals, id, poly, normalOnly = normalOnly, connectSections = true)
            if (linked.changes.size > 1 || !linked.valid) {
                val alone = planChange(originals, id, poly, isolated = true, normalOnly = normalOnly)
                val options = PlanWallReview(floorPlan, id, originals, linked, alone, isolated)
                val hid = currentHouseId
                val level = currentFloor
                val versions = commands.snapshot()
                val epoch = commands.epoch
                historyBusy = true
                scope.launch {
                    val choice = try {
                        commands.decide("核对相邻房间", "", options)
                    } finally {
                        historyBusy = false
                    }
                    if (choice == ItemDecision.Cancel) return@launch
                    if (hid != currentHouseId || level != currentFloor || commands.epoch != epoch ||
                        versions != commands.snapshot() || !planReady) {
                        context.itemToast("户型刚刚更新，请按最新状态核对")
                        return@launch
                    }
                    applyOutline(id, poly, approved = if (choice == ItemDecision.Apply) linked else alone)
                }
                return
            }
        }
        if (!result.valid) {
            context.itemToast("轮廓自交、反向或边长过短，请调整后再试")
            return
        }
        val diff = result.changes.filter { (rid, points) -> originals[rid] != points }
        if (diff.isEmpty()) return
        val old = movedFurn.orEmpty().mapNotNull { currentFurnOf(it.id)?.let(::furnSnapOf) }
        val next = movedFurn.orEmpty().map(::furnSnapOf)
        val affected = result.review + result.overlaps
        val outside = floorPlan.furnitures.filter { f ->
            val shape = diff[f.roomId]
            shape != null && f.placed() && fitFurniture(f, originals[f.roomId].orEmpty()) &&
                !fitFurniture(movedFurn?.find { it.id == f.id } ?: f, shape)
        }
        if (outside.isNotEmpty()) {
            context.itemToast("请先移动越界家具 · " + outside.take(3).joinToString("、") { it.name })
            selectedFurnitureId = outside.first().id
            return
        }
        val review = if (affected.isEmpty() || approved != null) null else buildString {
            if (result.review.isNotEmpty()) append("共边分段、断开或涉及多间房，仅同步明确的完整共墙。\n")
            if (result.overlaps.isNotEmpty()) append("调整后房间存在重叠。\n")
            append(floorPlan.rooms.filter { it.id in affected || it.id in diff }.joinToString("、") { it.name })
        }
        geometry(FpHistoryEntry(
            beforeRooms = diff.keys.mapNotNull(::roomSnapOf),
            afterRooms = diff.map { (key, p) -> FpRoomSnap(key, polyToJson(p)) },
            beforeFurn = old, afterFurn = next,
        ), review = review)
    }

    fun applyFurnitureGeometry(id: Long, x: Float, y: Float, w: Float, h: Float, roomIdOpt: Long?, rotation: Int? = null,
                               reviewed: Boolean = false, onSaved: () -> Unit = {}) {
        val f = currentFurnOf(id) ?: return
        val target = roomIdOpt ?: f.roomId ?: return
        val room = floorPlan.rooms.find { it.id == target } ?: return
        val next = f.copy(x=x.toDouble(), y=y.toDouble(), w=w.toDouble(), h=h.toDouble(), roomId=target, rotation=rotation ?: f.rotation)
        if (!fitFurniture(next, parsePoly(room.geometry))) {
            context.itemToast("家具需完整放在房间内")
            return
        }
        if (id in lockedFurniture) return
        if (next == f) { onSaved(); return }
        if (!reviewed && furnitureOverlaps(next, floorPlan.furnitures).isNotEmpty()) {
            manageFurniture = null
            previewFurn = next
            return
        }
        geometry(FpHistoryEntry(
            beforeFurn = listOf(furnSnapOf(f)), afterFurn = listOf(furnSnapOf(next))
        ), review = if (target != f.roomId) "将 ${f.name} 和柜内物品移至 ${room.name}" else null, onSaved = onSaved)
    }

    fun applyImageTransform(img: ImageTransform) {
        val hid = currentHouseId ?: return
        imageTransform = img
        scope.launch { patchLevel(hid, currentFloor, buildJsonObject { put("img", buildJsonObject { put("x", img.x); put("y", img.y); put("k", img.k) }) }) }
    }

    fun applyRulers(list: List<PlanRuler>) {
        val hid = currentHouseId ?: return
        scope.launch { patchLevel(hid, currentFloor, buildJsonObject { put("rulers", itemJson.encodeToJsonElement(list)) }) }
    }

    fun whenReadyToLeave(close: () -> Unit) {
        if (historyBusy || commands.active || uploading) return
        if (!sketch.dirty && placement == null) close()
        else confirm = FpConfirm("放弃当前草稿？", "已保存的房间和物品不受影响。") {
            sketch.clear()
            drawTarget = null
            placement = null
            close()
        }
    }

    fun toggleEdit() {
        if (historyBusy || commands.active) return
        if (!editMode && "ITEM_REQUEST_V1" !in floorPlan.capabilities) {
            context.itemToast("请升级服务后再编辑户型")
            return
        }
        if (editMode && (sketch.dirty || placement != null)) {
            whenReadyToLeave { editMode = false; tool = FpTool.Select; selectedFurnitureId = null }
            return
        }
        editMode = !editMode
        if (editMode) {
            searchJob?.cancel()
            aiSearching = false
            searchBusy = false
            searchFailure = false
            searchSeq++
            searchResults = emptyList()
            searchKeyword = ""
            searched = false
            focusItemId = null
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
        whenReadyToLeave {
            drawTarget = null
            tool = if (tool == next) FpTool.Select else next
            selectedFurnitureId = null
        }
    }

    fun step(redo: Boolean) {
        if (sketch.dirty) sketch.step(redo) else runHistory(redo)
    }

    fun clearSearch(keepKeyword: Boolean = false) {
        searchSeq++
        searchJob?.cancel()
        homeSelection = null
        focusItemId = null
        selectedFurnitureId = null
        resultArea = 0
        resultGroup = null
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
        val hits = rows.filter { it.onMap() && houses.any { h -> h.id == it.houseId } }
        if (hits.isEmpty()) return
        floorTouched = true
        val targetHouse = hits.first().houseId ?: return
        val targetFloor = hits.first().floor ?: return
        if (currentHouseId == targetHouse && currentFloor == targetFloor) return
        currentHouseId = targetHouse
        currentFloor = targetFloor
        selectedFurnitureId = null
        loadPlanFor(targetHouse, targetFloor)
    }

    fun focusFirstHit(rows: List<ItemRow>) {
        val hit = rows.firstOrNull { it.onMap() && it.houseId == currentHouseId && it.floor == currentFloor } ?: return
        requestFocusItem(hit.id)
    }

    fun startSearch() {
        if (!loggedIn) return
        homeSelection = null
        val query = searchKeyword.trim()
        if (query.isEmpty()) {
            clearSearch()
            return
        }
        if (focusedSearch) mapOpen = false
        clearSearch(keepKeyword = true)
        val seq = searchSeq
        searchHouse = currentHouseId
        searched = false
        searchSource = ""
        searchBusy = true
        searchFailure = false
        aiSearching = false
        searchJob = scope.launch {
            if (focusedSearch) resultScroll.scrollToItem(0)
            try {
                var rows = env.api.get<List<ItemRow>>("/item/list", mapOf("keyword" to query))
                if (seq != searchSeq) return@launch
                searchSource = "keyword"
                if (rows.isEmpty()) {
                    aiSearching = true
                    val ai = env.api.post<AiFindResponse, AiFindPayload>("/item/ai/find", AiFindPayload(query))
                    if (seq != searchSeq) return@launch
                    rows = ai.matches
                    if (rows.isNotEmpty()) searchSource = "ai"
                }
                rows = rows.orderItems(query, searchHouse)
                searchResults = rows
                searched = true
                if (rows.size == 1 && !focusedSearch) {
                    autoSwitchToHits(rows)
                    if (seq != searchSeq) return@launch
                    focusFirstHit(rows)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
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
        val hid = row.houseId
        if (!row.onMap() || hid == null || houses.none { it.id == hid }) {
            textRecord = row
            return
        }
        val ticket = ++searchSeq
        searchJob?.cancel()
        searchBusy = false
        aiSearching = false
        focusItemId = null
        focusSeq++
        if (focusedSearch) mapOpen = true
        val fl = row.floor ?: currentFloor
        floorTouched = true
        currentHouseId = hid
        currentFloor = fl
        selectedFurnitureId = null
        scope.launch {
            if (loadPlanFor(hid, fl)) {
                if (ticket != searchSeq) return@launch
                if (floorPlan.items.any { it.id == row.id } && (row.planVersion == null || row.planVersion == floorPlan.planVersion)) requestFocusItem(row.id)
                else {
                    context.itemToast("物品位置已变动，请重新查找")
                    mapOpen = false
                    searchResults = searchResults.filterNot { it.id == row.id }
                    if (searchKeyword.isNotBlank()) startSearch()
                }
            } else if (ticket == searchSeq && currentHouseId == hid && currentFloor == fl) {
                mapOpen = false
                context.itemToast("地图读取失败，已保留文字位置")
            }
        }
    }

    fun rememberPin(id: Long) {
        val hid = currentHouseId ?: return
        val level = currentFloor
        val prior = floorPlan
        historyBusy = true
        scope.launch {
            try {
                if (!loadPlanFor(hid, level, ownStep = true)) {
                    clearHistory()
                    if (hid == currentHouseId && level == currentFloor) commands.refreshFailed()
                    return@launch
                }
                val change = ItemPinStep.from(prior, floorPlan, id)
                if (change == null) clearHistory() else pushHistory(FpHistoryEntry(pinStep = change))
                if (searched && searchKeyword.isNotBlank()) startSearch()
            } finally {
                historyBusy = false
            }
        }
    }

    fun promptCalibrate(pxDist: Float) {
        val houseId = currentHouseId ?: return
        val floor = currentFloor
        prompt = FpPrompt("标定", "两点间的实际距离（米）", "1.0", KeyboardType.Decimal) { value ->
            val metres = planMetres(value)
            if (metres == null) context.itemToast("距离需大于零，最多三位小数")
            else {
                val newScale = pxDist.toDouble() / metres
                val oldScale = floorPlan.scale
                scope.launch {
                    if (newScale.isFinite() && newScale > 0 && commands.ask("核对比例尺", "每米 ${fmtMeters(oldScale.toFloat())} → ${fmtMeters(newScale.toFloat())} 个画布单位\n轮廓和家具不移动，尺寸及面积会重新计算。")) {
                        if (patchLevel(houseId, floor, buildJsonObject { put("scale", newScale) })) {
                            tool = FpTool.Select
                            clearHistory()
                        }
                    }
                }
            }
        }
    }

    fun promptEditEdge(roomId: Long, edgeIdx: Int) { wallDialog = roomId to edgeIdx }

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
                            commands.write("/item/room/${room.id}", RoomPayload(name = name, floor = room.floor, note = room.note).itemFields(), room.houseId)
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

    fun reviewReshape(input: List<Room>, targets: List<List<Pt>>) {
        if (targets.any { badWall(it, true) != null }) {
            context.itemToast("轮廓无效，请重新选择墙边")
            return
        }
        val hid = currentHouseId ?: return
        val floor = currentFloor
        scope.launch {
            try {
                val impact = commands.preview(hid, floor, "RESHAPE", input.map { it.id })
                if (hid == currentHouseId && floor == currentFloor) reshape = ReshapeChoice(input, targets, impact)
            } catch (e: ApiError) {
                context.itemToast(e.userMessage)
            }
        }
    }

    fun cutRoom(roomId: Long, a: BoundaryHit, b: BoundaryHit) {
        val room = floorPlan.rooms.firstOrNull { it.id == roomId } ?: return
        val poly = parsePoly(room.geometry)
        if (poly.size < 3 || a.roomId != roomId || b.roomId != roomId) return
        if (!cutPlanValid(poly, a.index, a.point, b.index, b.point)) return
        val (left, right) = splitPoly(poly, a.index, a.point, b.index, b.point)
        reviewReshape(listOf(room), listOf(left, right))
    }

    fun glueRooms(roomAId: Long, roomBId: Long) {
        val a = floorPlan.rooms.firstOrNull { it.id == roomAId } ?: return
        val b = floorPlan.rooms.firstOrNull { it.id == roomBId } ?: return
        val merged = mergePolys(parsePoly(a.geometry), parsePoly(b.geometry))
        if (merged == null) {
            context.itemToast("请选择有贴合边的两个房间")
            return
        }
        reviewReshape(listOf(a, b), listOf(merged))
    }

    fun requestRoom(poly: List<Pt>, name: String = "") {
        if (badWall(poly, true) != null) {
            if (sketch.poly == poly) sketch.invalid = badWall(poly, true)
            context.itemToast("墙边自交或过短，请退一点再调整")
            return
        }
        val overlap = floorPlan.rooms.filter { interiorOverlap(poly, parsePoly(it.geometry)) }
        val hid = currentHouseId
        val floor = currentFloor
        scope.launch {
            if (overlap.isNotEmpty() && !commands.ask("轮廓重叠", "与 ${overlap.joinToString("、") { it.name }} 重叠，继续保存吗？")) return@launch
            if (currentHouseId != hid || floor != currentFloor) return@launch
            roomSeed = FpRoomSeed(presetName = name, presetFloor = floor, presetGeometry = polyToJson(poly), houseId = hid)
        }
    }

    fun handlePlace(world: Pt) {
        val candidate = placement ?: return
        if (candidate.template != null) {
            val shape = candidate.template.map { Pt(world.x + it.x, world.y + it.y) }
            requestRoom(shape, candidate.copyName.orEmpty())
            return
        }
        val options = placementRooms(floorPlan.rooms, world)
        if (options.isEmpty()) {
            context.itemToast("请先在已绘制的房间内选择位置")
            return
        }
        val (width, depth) = candidate.dimensions(floorPlan.scale)
        val f = candidate.furniture ?: if (candidate.type == "自定义") Furniture(type = "其他")
            else Furniture(name = candidate.type.orEmpty(), type = candidate.type)
        previewFurn = f.copy(roomId = options.singleOrNull()?.id, x = (world.x-width/2).toDouble(), y = (world.y-depth/2).toDouble(),
            w = width.toDouble(), h = depth.toDouble())
    }

    fun armFurniture(f: Furniture, floor: Int) {
        if (f.id in lockedFurniture) return
        val hid = currentHouseId ?: return
        if (floor != currentFloor && allRooms.none { it.houseId == hid && it.floor == floor && parsePoly(it.geometry).size >= 3 }) {
            context.itemToast("请先在目标层绘制房间")
            return
        }
        val state = FpPlacement(furniture = f, sourceScale = floorPlan.scale)
        tool = FpTool.Select
        selectedFurnitureId = null
        if (floor == currentFloor) {
            placement = state
            return
        }
        val version = floorPlan.planVersion
        floorTouched = true
        currentFloor = floor
        scope.launch {
            if (loadPlanFor(hid, floor)) {
                if (floorPlan.planVersion != version) {
                    commands.invalidate()
                    context.itemToast("户型已有变化，请重新选择家具")
                } else if (editMode && tool == FpTool.Select) placement = state.copy(destination = hid to floor)
            }
        }
    }

    fun openRenameFloor(old: Int) {
        val house = currentHouse ?: return
        prompt = FpPrompt("修改楼层编号", "输入整数，支持负数与 0", old.toString(), KeyboardType.Text) { value ->
            val target = value.trim().toIntOrNull()
            when {
                target == null -> context.itemToast("请输入整数")
                target == old -> Unit
                target in floors -> context.itemToast("楼层号已存在")
                else -> saveLevel(house, old, "RENUMBER", target, next = if (currentFloor == old) target else null)
            }
        }
    }

    fun requestDeleteFloor(f: Int) {
        val house = currentHouse ?: return
        val remaining = floors.filter { it != f }
        if (remaining.isEmpty()) { context.itemToast("保留最后一层"); return }
        val next = if (1 in remaining) 1 else remaining.maxOrNull()
        saveLevel(house, f, "DELETE_FLOOR", next = if (f == currentFloor) next else null)
    }

    fun requestDeleteRoom(room: Room) {
        currentHouse?.let { saveLevel(it, room.floor, "DELETE_ROOMS", ids = listOf(room.id)) }
    }

    fun requestBatchDeleteRooms() {
        if (selectedRoomIds.isEmpty()) return
        currentHouse?.let { saveLevel(it, currentFloor, "DELETE_ROOMS", ids = selectedRoomIds.toList()) }
    }

    fun duplicateRoom(room: Room) {
        val poly = parsePoly(room.geometry)
        if (poly.size < 3) return
        val box = polyBBox(poly)
        tool = FpTool.Select
        placement = FpPlacement(template = poly.map { Pt(it.x - box.minX, it.y - box.minY) }, copyName = room.name.take(46) + " 副本")
    }

    fun removeFurniture(f: Furniture, delete: Boolean) {
        scope.launch {
            try {
                if (!commands.shelve(f.id, allRooms.find { it.id == f.roomId }, delete)) return@launch
                selectedFurnitureId = null
                clearHistory()
                reloadData(furnituresToo = true)
            } catch (e: ApiError) { context.itemToast(e.userMessage) }
        }
    }

    fun jumpToRuler(r: SavedRuler) {
        floorTouched = true
        currentHouseId = r.houseId
        currentFloor = r.floor
        selectedFurnitureId = null
        scope.launch {
            if (loadPlanFor(r.houseId, r.floor)) requestFocusRuler(r.id)
        }
    }

    fun requestDeleteRuler(r: SavedRuler) {
        confirm = FpConfirm(message = "确定删除这条尺子吗？") {
            val h = houses.firstOrNull { it.id == r.houseId }
            if (h != null) {
                val existing = floorLevelRulers(parseFloorPlans(h.floorPlans), r.floor)
                scope.launch { patchLevel(h.id, r.floor, buildJsonObject { put("rulers", itemJson.encodeToJsonElement(existing.filter { it.id != r.id })) }) }
            }
        }
    }

    fun openAddFurniture() {
        editingFurniture = null
        furnPresetRoomId = null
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
        val previous = speechRecognizer
        speechRecognizer = null
        voiceListening = false
        previous?.let { r ->
            if (cancelFirst) runCatching { r.cancel() }
            runCatching { r.destroy() }
        }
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
            override fun onReadyForSpeech(params: Bundle?) { if (speechRecognizer === r) voiceListening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                if (speechRecognizer !== r) return
                releaseSpeech(false)
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没听清，请再说一次"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "无法使用麦克风，请检查权限"
                    else -> "没听清，请再说一次"
                }
                context.itemToast(msg)
            }
            override fun onResults(results: Bundle?) {
                if (speechRecognizer !== r) return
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

    val voiceOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(voiceOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) releaseSpeech(true)
        }
        voiceOwner.lifecycle.addObserver(observer)
        onDispose {
            voiceOwner.lifecycle.removeObserver(observer)
            releaseSpeech(true)
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = imageTarget
        imageTarget = null
        if (uri != null && target != null && target == (currentHouseId to currentFloor) && !uploading) {
            uploading = true
            scope.launch {
                try {
                    val source = withContext(Dispatchers.IO) { readPlanImage(context, uri, target.first, target.second) }
                    if (target == (currentHouseId to currentFloor)) imageSource = source else source.file.delete()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    context.itemToast(fpErrorText(e, "无法读取底图，请重新选择"))
                } finally {
                    uploading = false
                }
            }
        }
    }

    imageSource?.let { source ->
        PlanImageReview(source, currentHouse?.let(::houseDisplayName).orEmpty(), uploading, { imageSource = null }) { page, degrees, crop ->
            if (!uploading && source.houseId == currentHouseId && source.floor == currentFloor) {
                uploading = true
                scope.launch {
                    val rendered = File(context.cacheDir, source.file.name + ".png")
                    try {
                        withContext(Dispatchers.IO) { source.render(page, degrees, rendered, crop) }
                        val part = MultipartBody.Part.createFormData("file", "floor-plan.png",
                            rendered.asRequestBody("image/png".toMediaTypeOrNull()))
                        val file = env.api.postMultipart<UploadResult>("/item/media", listOf(part))
                        if (patchLevel(source.houseId, source.floor, buildJsonObject {
                            put("imageUrl", file.url)
                            put("img", JsonNull)
                            put("imageVisible", true)
                        })) {
                            tool = FpTool.Select
                            imageSource = null
                            clearHistory()
                            fitKey++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        context.itemToast(fpErrorText(e, "导入失败，原底图未变"))
                    } finally {
                        rendered.delete()
                        uploading = false
                    }
                }
            }
        }
    }

    LaunchedEffect(refreshKey, loggedIn) {
        ++planSeq
        if (!loggedIn) {
            loading = false
            loadedPlan = null
            currentHouseId = null
            houses = emptyList()
            allRooms = emptyList()
            allFurnitures = emptyList()
            floorPlan = FloorPlanData()
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        try {
            val (hList, rList, fList) = coroutineScope {
                val h = async { env.api.get<List<House>>("/item/house/list") }
                val r = async { env.api.get<List<Room>>("/item/room/list") }
                val f = async { env.api.get<List<Furniture>>("/item/furniture/list") }
                Triple(h.await(), r.await(), f.await())
            }
            houses = hList
            commands.catalog(hList)
            allRooms = rList
            allFurnitures = fList
            // 首页只带 ID。重新读取服务器当前可见的结果，避免旧名称或旧位置泄露。
            val requested = homeSelection
            val fresh = requested?.let { id ->
                env.api.get<List<ItemRow>>("/item/list", mapOf("itemId" to id.toString()))
                    .firstOrNull { it.id == id }
            }?.takeIf { homeSelection == requested }
            if (requested != null && homeSelection == requested) {
                homeSelection = null
                searchResults = listOfNotNull(fresh)
                searched = true
                searchKeyword = fresh?.name.orEmpty()
                searchHouse = fresh?.houseId
                if (fresh?.onMap() != true) mapOpen = false
                if (fresh == null) context.itemToast("这件物品已变化，请重新查找")
            }
            val openResult = (fresh ?: initialResult)?.takeIf { it.onMap() && !floorTouched && hList.any { h -> h.id == it.houseId } }
            val house = hList.firstOrNull { it.id == (openResult?.houseId ?: currentHouseId) } ?: hList.firstOrNull()
            if (house?.id != currentHouseId) floorTouched = false
            currentHouseId = house?.id
            if (house != null) {
                if (!floorTouched) {
                    val floorsInHouse = rList.filter { it.houseId == house.id }.map { it.floor }
                    currentFloor = pickDefaultFloor(house.floorPlans, floorsInHouse)
                }
                if (openResult != null) {
                    currentFloor = openResult.floor ?: currentFloor
                    floorTouched = true
                    searchResults = listOf(openResult)
                }
                if (loadPlanFor(house.id, currentFloor) && openResult != null) {
                    if (floorPlan.items.any { it.id == openResult.id }) {
                        mapOpen = true
                        requestFocusItem(openResult.id)
                    } else {
                        searchResults = emptyList()
                        mapOpen = false
                        context.itemToast("物品位置已变化，请重新查找")
                    }
                }
            } else {
                loadedPlan = null
                floorPlan = FloorPlanData()
                opacity = 1f
                imageTransform = ImageTransform()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = fpErrorText(e, "加载失败")
            if (houses.isEmpty() || loadedPlan != (currentHouseId to currentFloor)) loadError = reason
            else context.itemToast(reason)
        } finally {
            loading = false
        }
    }

    LaunchedEffect(currentHouseId, currentFloor) {
        // 选中的家具随楼层/房子切换清空;搜索结果保留用于再次定位
        selectedFurnitureId = null
        selectedRoomIds = emptySet()
        roomSelectMode = false
        // 快速响应可能先于这一帧的切层清理完成。只保留已在目标层核过版本的家具。
        placement = placement?.onLevelChange(currentHouseId, currentFloor)
        previewFurn = null
        manageFurniture = null
        drawTarget = null
        sketch.clear()
        clearHistory()
    }

    LaunchedEffect(floorPlan.undo) {
        val receipt = floorPlan.undo ?: return@LaunchedEffect
        val seconds = receipt.undoSeconds ?: return@LaunchedEffect
        delay(seconds.coerceIn(0L, 600L) * 1000L)
        if (floorPlan.undo == receipt) floorPlan = floorPlan.copy(undo = null)
    }

    val canUndo = !historyBusy && (sketch.poly.isNotEmpty() || sketch.first != null || !sketch.dirty && (undoStack.isNotEmpty() || (floorPlan.undo?.undoSeconds ?: 0) > 0))
    val canRedo = !historyBusy && (if (sketch.dirty) sketch.redo.isNotEmpty() else redoStack.isNotEmpty())
    fun back() {
        when {
            editMode && (tool != FpTool.Select || placement != null) -> whenReadyToLeave { tool = FpTool.Select }
            editMode && selectedFurnitureId != null -> selectedFurnitureId = null
            editMode -> toggleEdit()
            else -> goBack()
        }
    }
    BackHandler(enabled = editMode) { back() }
    val compactHeader: @Composable () -> Unit = {
        PageHeader(
            title = if (mapOpen && initialResult != null) initialResult.name else if (showResults) "找物品" else "物品定位",
            onBack = { back() },
            actions = {
                if (loggedIn && !editMode) {
                    if (focusedSearch) {
                        EpHeaderTextAction(if (initialResult != null) "返回列表" else if (mapOpen) "返回结果" else "看户型图", palette.brand) { if (initialResult != null) onBack() else mapOpen = !mapOpen }
                    } else {
                        EpHeaderTextAction("列表", palette.brand) { onOpenList() }
                    }
                }
                if (loggedIn && planReady && editMode) {
                    EpButton(
                        "撤销", { step(false) }, kind = EpButtonKind.Text,
                        enabled = canUndo && !commands.active, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    )
                    EpButton(
                        "重做", { step(true) }, kind = EpButtonKind.Text,
                        enabled = canRedo && !commands.active, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    )
                }
                if (loggedIn && (planReady || editMode) && !focusedSearch) {
                    EpHeaderTextAction(if (editMode) "完成" else "编辑", palette.brand) { toggleEdit() }
                }
                if (!editMode) EpHeaderIconAction { refreshKey++ }
            },
        )
    }
    Column(modifier = if (isTablet) Modifier.fillMaxSize() else Modifier.fillMaxSize().paperGround(palette)) {
        if (!isTablet) compactHeader()
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val wideLayout = isTablet || (maxHeight < 450.dp && maxWidth >= 540.dp)
            val inspectorHeight = minOf(268.dp, maxHeight * .42f)
            val inline = isTablet && maxWidth >= 660.dp && LocalDensity.current.fontScale <= 1.25f &&
                loggedIn && houses.isNotEmpty()
            val houseWidth = when {
                maxWidth >= 600.dp -> 180.dp
                maxWidth >= 380.dp -> 116.dp
                else -> 94.dp
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isTablet) {
                            Modifier.padding(top = 4.dp, bottom = 6.dp)
                        } else {
                            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                        },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(),
                ) {
                    if (isTablet && !inline) compactHeader()

                    if (!loggedIn) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("登录后即可登记与查找物品", color = palette.text2, fontSize = 14.sp)
                        }
                    } else {
                        if (houses.isNotEmpty() || showResults) {
                            WebToolbar {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(if (inline) 10.dp else 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!showResults) {
                                        PickerField(
                                            value = currentHouse?.let { houseDisplayName(it) }.orEmpty(),
                                            placeholder = "请选择房子",
                                            onClick = { whenReadyToLeave { showHousePick = true } },
                                            modifier = Modifier.width(houseWidth).heightIn(min = 44.dp),
                                        )
                                    }
                                    if (editMode) {

                                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),

                                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {

                                            if (historyBusy || commands.active) PlanNote("保存中…")

                                            if (tool == FpTool.DrawPoly) {

                                                EpButton("下一段", { segmentDialog = true }, enabled = sketch.poly.isNotEmpty())
                                            EpButton("闭合", { requestRoom(sketch.poly) }, enabled = sketch.poly.size >= 3, kind = EpButtonKind.Primary)

                                                EpButton(if (sketch.snap) "吸附开" else "吸附关", { sketch.snap = !sketch.snap })
                                                EpButton("取消", { pickTool(FpTool.Select) })

                                            } else {

                                                EpButton("${currentFloor}F  ▾", { whenReadyToLeave { manageLevels = true } },
                                                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "楼层管理" })
                                                if (tool == FpTool.DrawRect) {
                                                    EpButton(if (sketch.snap) "吸附开" else "吸附关", { sketch.snap = !sketch.snap })
                                                    EpButton("取消", { pickTool(FpTool.Select) })
                                                } else if (tool == FpTool.Select && drawnRoom != null && placement == null && selectedFurnitureId == null) {
                                                    EpButton("再画一间", { drawnRoom = null; pickTool(FpTool.DrawRect) },
                                                        modifier = Modifier.heightIn(min = 48.dp), kind = EpButtonKind.Primary)
                                                }
                                                EpButton("按尺寸", { whenReadyToLeave { sizeDialog = true } }, modifier = Modifier.heightIn(min = 48.dp))

                                                EpButton("适配", { fitKey++ }, modifier = Modifier.heightIn(min = 48.dp))

                                                selectedFurnitureId?.let { fid -> EpButton("家具详情", { manageFurniture = currentFurnOf(fid) }) }

                                            }

                                        }

                                    } else {
                                    EpInput(
                                        value = searchKeyword,
                                        onValueChange = { v ->
                                            searchKeyword = v.take(100)
                                            clearSearch(keepKeyword = true)
                                        },
                                        modifier = Modifier.weight(1f),
                                        minHeight = 44.dp,
                                        placeholder = "搜物品名/别名/位置/家具/房间",
                                        clearable = true,
                                        leading = {
                                            if (!inline && !showResults && searchKeyword.isNotBlank()) {
                                                Box(
                                                    Modifier.size(32.dp).semantics { contentDescription = "搜索" }
                                                        .epClickable(enabled = !searchBusy) { startSearch() },
                                                    contentAlignment = Alignment.Center,
                                                ) { EpGlyphIcon(EpGlyph.Search, palette.brand, size = 18.dp) }
                                            } else {
                                                EpGlyphIcon(EpGlyph.Search, palette.text3, size = 16.dp)
                                            }
                                        },
                                        imeAction = ImeAction.Search,
                                        onSubmit = { startSearch() },
                                    )
                                    if (inline || showResults) {
                                        EpButton(
                                            text = "搜索",
                                            onClick = { startSearch() },
                                            kind = EpButtonKind.Primary,
                                            enabled = searchKeyword.isNotBlank() && !searchBusy,
                                            loading = searchBusy,
                                        )
                                    }
                                    FpMicButton(
                                        recording = voiceListening,
                                        enabled = loggedIn,
                                        onClick = { toggleVoiceSearch() },
                                    )
                                    }
                                    if (inline) {
                                        when {
                                            focusedSearch -> EpButton(
                                                if (mapOpen) "返回结果" else "看户型图",
                                                onClick = { mapOpen = !mapOpen },
                                            )
                                            editMode -> {
                                                EpButton("撤销", { step(false) }, enabled = planReady && canUndo)
                                                EpButton("重做", { step(true) }, enabled = planReady && canRedo)
                                            }
                                            else -> EpButton("列表", onOpenList)
                                        }
                                        if (!focusedSearch) {
                                            EpButton(
                                                if (editMode) "完成" else "编辑",
                                                onClick = { toggleEdit() },
                                                kind = EpButtonKind.Primary,
                                                enabled = planReady || editMode,
                                            )
                                        }
                                        if (!editMode) EpHeaderIconAction { refreshKey++ }
                                    }
                                }
                            }
                        }

                        if (mapOpen && focusItemId != null) {
                            val hits = visibleRows.filter { it.onMap() && houses.any { h -> h.id == it.houseId } }
                            val index = hits.indexOfFirst { it.id == focusItemId }
                            val active = hits.getOrNull(index)
                            if (active != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                if (hits.size > 1) EpButton("‹", { locateItem(hits[(index+hits.size-1)%hits.size]) })
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text(active.name + " · " + active.locationLabel() + "  ${index+1}/${hits.size}", color = palette.text, fontSize = 15.sp)
                                    Text(listOf(active.position, active.pathLabel()).filter(String::isNotBlank).joinToString(" · "), color = palette.text2, fontSize = 13.sp)
                                }
                                if (hits.size > 1) EpButton("›", { locateItem(hits[(index+1)%hits.size]) })
                            }
                        }
                        if (editMode && tool == FpTool.DrawPoly) {
                            val pts = sketch.poly
                            val area = if (pts.size >= 3) fmtArea((polyArea(pts) / floorPlan.scale / floorPlan.scale).toFloat()) else "—"
                            val last = if (pts.size > 1) edgeLenM(floorPlan.scale, pts[pts.lastIndex - 1], pts.last()) + " m" else "—"
                            PlanNote(sketch.invalid?.let { "第 ${it+1} 条边无效，请退一点调整" }
                                ?: "${pts.size} 点 · 上一段 $last · $area m²" + if (pts.size < 3) " · 至少三点闭合" else "", true)
                        }
                        when {
                            showResults -> Box(Modifier.fillMaxWidth().weight(1f)) {
                                FinderResults(
                                    resultScroll, resultArea, resultGroup, resultScopes, visibleRows, searchSource,
                                    searchBusy, searchFailure, searched, aiSearching, searchHouse != null, focusItemId,
                                    onFilter = { area, location ->
                                        resultArea = area
                                        resultGroup = location
                                        scope.launch { resultScroll.scrollToItem(0) }
                                    },
                                    onOpen = ::locateItem, onSearch = ::startSearch,
                                    onStop = { clearSearch(keepKeyword = true) },
                                    onRegister = { aiText = ""; aiDlg = true },
                                )
                            }
                            (loading && houses.isEmpty()) || (!planReady && houses.isNotEmpty() && loadError == null) -> {
                                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                    LoadingState()
                                }
                            }
                            loadError != null && !planReady -> {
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
                            else -> {
                                // 先绘制软装，保证床、沙发等处于地毯上方；命中沿用相同叠放次序。
                                val orderedFurniture = remember(floorPlan.furnitures) {
                                    floorPlan.furnitures.sortedBy { if (it.type == "地毯") 0 else 1 }
                                }
                                val displayFurnitures = if (floorDesigned && (editMode || planLayers.furniture ||
                                    focusItemId != null || searched || focusedSearch)) orderedFurniture else emptyList()
                                val displayItems = if (floorDesigned) floorPlan.items else emptyList()
                                val highlightIds = setOfNotNull(focusItemId)
                                val callbacks = FpCanvasCallbacks(
                                    onSaveRoom = { id, poly -> applyOutline(id, poly) },
                                    onSaveRoomMove = { id, poly, moved -> applyOutline(id, poly, moved) },
                                    onSaveFurniture = { id, x, y, w, h, rid ->
                                        val options = placementRooms(floorPlan.rooms, Pt(x + w/2, y + h/2))
                                        if (options.size > 1) {
                                            previewFurn = currentFurnOf(id)?.copy(roomId = null, x = x.toDouble(), y = y.toDouble(),
                                                w = w.toDouble(), h = h.toDouble())
                                        } else applyFurnitureGeometry(id, x, y, w, h, rid)
                                    },
                                    onSaveImageTransform = { img -> applyImageTransform(img) },
                                    onSaveRulers = { list -> applyRulers(list) },
                                    onDeleteRuler = { r ->
                                        val remaining = currentRulers.filter { it.id != r.id }
                                        if (remaining.size != currentRulers.size) applyRulers(remaining)
                                    },
                                    onCreateRoom = { poly -> requestRoom(poly) },
                                    onCutRoom = { roomId, a, b -> cutRoom(roomId, a, b) },
                                    onGlueRooms = { a, b -> glueRooms(a, b) },
                                    onCalibrate = { px -> promptCalibrate(px) },
                                    onEditEdge = { roomId, edge -> promptEditEdge(roomId, edge) },
                                    onRenameRoom = { roomId -> drawnRoom = null; selectedRoom = floorPlan.rooms.find { it.id == roomId } },
                                    onCorner = { id, index -> cornerDialog = id to index },
                                    onSelectFurniture = { id ->
                                        if (!editMode && !searched) focusItemId = null
                                        selectedFurnitureId = id
                                    },
                                    onEditFurnitureItems = { id ->
                                        if (!editMode && !searched) focusItemId = null
                                        nearbyIds = emptySet()
                                        furnItemsId = id
                                    },
                                    onOpenPins = { id, group ->
                                        nearbyIds = group
                                        furnItemsId = id
                                    },
                                    onManageFurniture = { id -> manageFurniture = currentFurnOf(id) },
                                    onPlace = { world, _ -> handlePlace(world) },
                                    onToast = { msg -> context.itemToast(msg) },
                                )
                                val canvasBlock: @Composable BoxScope.() -> Unit = {
                                    FpCanvas(
                                        edit = editMode,
                                        layers = planLayers,
                                        tool = tool,
                                        rooms = floorPlan.rooms,
                                        drawnRoom = drawnRoom,
                                        furnitures = displayFurnitures,
                                        items = displayItems,
                                        imageUrl = floorPlan.imageUrl.takeUnless { floorLevel(floorRoot, currentFloor)?.get("imageVisible")?.jsonPrimitive?.booleanOrNull == false },
                                        opacity = opacity,
                                        scale = if (floorPlan.scale > 0.0) floorPlan.scale else 100.0,
                                        imageTransform = imageTransform,
                                        rulers = currentRulers,
                                        highlightIds = highlightIds,
                                        selectedFurnitureId = selectedFurnitureId,
                                        lockedFurniture = lockedFurniture,
                                        placement = placement,
                                        fitKey = fitKey,
                                        focusItemId = focusItemId,
                                        focusRulerId = focusRulerId,
                                        focusSeq = focusSeq,
                                        floorKey = "$currentHouseId:$currentFloor",
                                        floorViews = floorViews,
                                        sketch = sketch,
                                        navigation = PlanNavigation(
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
                                                whenReadyToLeave {
                                                    floorTouched = true
                                                    if (f != currentFloor) {
                                                        currentFloor = f
                                                        scope.launch { currentHouseId?.let { loadPlanFor(it, f) } }
                                                    }
                                                }
                                            },
                                            manageLevels = manageLevels,
                                            onManageLevels = { manageLevels = it },
                                            onAddFloor = { nf ->
                                                val h = currentHouse
                                                if (h != null) {
                                                    saveLevel(h, currentFloor, "ADD", nf, next = nf)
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
                                                        saveLevel(h, currentFloor, "ORDER", order = base)
                                                    }
                                                }
                                            },
                                            onRenameFloor = { f -> openRenameFloor(f) },
                                            onDeleteFloor = { f -> requestDeleteFloor(f) },
                                            onCancelPlacement = { placement = null },
                                        ),
                                        callbacks = callbacks,
                                    )
                                    if (floorDesigned && (!editMode || tool == FpTool.Select && placement == null)) {
                                        PlanViewSwitch(editMode,loggedIn && !editMode && floorPlan.rooms.any { !it.geometry.isNullOrBlank() },
                                            planLayers, { planLayers = it }, { showScene = true })
                                    }
                                }
                                val sidebarBlock: @Composable (Modifier) -> Unit = { modifier ->
                                    FpSidebar(
                                        tool = tool,
                                        toolHint = toolHintOf(tool),
                                        floorPlan = floorPlan,
                                        allFurnitures = allFurnitures,
                                        ownerFamilyId = currentHouse?.ownerFamilyId ?: currentHouse?.familyId,
                                        lockedFurniture = lockedFurniture,
                                        opacity = opacity,
                                        onOpacityChange = { opacity = it },
                                        onOpacityCommit = {
                                            val hid = currentHouseId
                                            if (hid != null) {
                                                scope.launch { patchLevel(hid, currentFloor, buildJsonObject { put("opacity", opacity) }) }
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
                                        onToolPick = { t -> pickTool(t) },
                                        onUpload = {
                                            if (!uploading) currentHouseId?.let { id ->
                                                imageTarget = id to currentFloor
                                                uploadLauncher.launch(arrayOf("image/*", "application/pdf"))
                                            }
                                        },
                                        onArmPreset = { p ->
                                            if (placement?.type == p.type) placement = null
                                            else whenReadyToLeave {
                                                placement = FpPlacement(type = p.type)
                                                selectedFurnitureId = null
                                                tool = FpTool.Select
                                            }
                                        },
                                        onArmLibrary = { f ->
                                            if (placement?.furniture?.id == f.id) placement = null
                                            else whenReadyToLeave { armFurniture(f, currentFloor) }
                                        },
                                        onOpenAddFurniture = { whenReadyToLeave { openAddFurniture() } },
                                        onManageFurniture = { f -> whenReadyToLeave { manageFurniture = f } },
                                        onDuplicateRoom = { r -> duplicateRoom(r) },
                                        onDeleteRoom = { r -> requestDeleteRoom(r) },
                                        onBatchDeleteRooms = { requestBatchDeleteRooms() },
                                        onMove = { if (floors.size > 1) chooseMove = true else context.itemToast("请先添加目标楼层") },
                                        onDrawRoom = { r -> whenReadyToLeave { drawTarget = r; tool = FpTool.DrawRect } },
                                        onImage = { remove ->
                                            currentHouseId?.let { hid ->
                                                scope.launch {
                                                    if (!remove || commands.ask("移除本层底图", "保留房间、家具与物品的位置。")) {
                                                        patchLevel(hid, currentFloor, buildJsonObject {
                                                            if (remove) {
                                                                put("imageUrl", JsonNull)
                                                                put("img", JsonNull)
                                                            } else put("imageVisible", floorLevel(floorRoot, currentFloor)?.get("imageVisible")?.jsonPrimitive?.booleanOrNull == false)
                                                        })
                                                    }
                                                }
                                            }
                                        },
                                        savedRulers = savedRulers,
                                        onJumpRuler = { r -> jumpToRuler(r) },
                                        onDeleteRuler = { r -> requestDeleteRuler(r) },
                                        modifier = modifier,
                                    )
                                }

                                if (wideLayout) {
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
                                            sidebarBlock(Modifier.fillMaxWidth().height(inspectorHeight))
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

    if (showScene && planReady && !editMode && loggedIn) {
        PlanSceneDialog(
            floorPlan, focusItemId, searching = focusedSearch || searched || searchBusy || searchFailure,
            shared = currentHouse?.shared != false,
            onDismiss = { showScene = false },
            onChanged = { showScene = false; refreshKey++ },
            onPosition = { id ->
                if (planReady && floorPlan.items.any { it.id == id }) requestFocusItem(id)
            },
        )
    }

    manageFurniture?.let { f ->
        val locked = f.id in lockedFurniture
        PlanFurnitureActions(f, floorPlan, floors, locked,
            onDismiss = { manageFurniture = null },
            onLock = {
                lockedFurniture = if (locked) lockedFurniture - f.id else lockedFurniture + f.id
                manageFurniture = null
            },
            onEdit = { manageFurniture = null; openEditFurniture(f) },
            onContents = { manageFurniture = null; nearbyIds = emptySet(); furnItemsId = f.id },
            onAdjust = { manageFurniture = null; previewFurn = f },
            onRotate = {
                val rotated = turnFurniture(f)
                applyFurnitureGeometry(f.id, rotated.fx(), rotated.fy(), rotated.fw(), rotated.fh(), f.roomId, rotated.rotation) {
                    manageFurniture = null
                }
            },
            onMove = { floor -> manageFurniture = null; armFurniture(f, floor) },
            onShelve = { manageFurniture = null; removeFurniture(f, false) },
            onDelete = { manageFurniture = null; removeFurniture(f, true) },
        )
    }
    previewFurn?.let { f ->
        PlacementReview(floorPlan, f, saving = historyBusy, onCancel = {
            previewFurn = null
            placement = null
        }, onRepick = { next ->
            placement = FpPlacement(furniture = next, sourceScale = floorPlan.scale)
            previewFurn = null
        }, onAdjust = { draft ->
            applyFurnitureGeometry(draft.id, draft.fx(), draft.fy(), draft.fw(), draft.fh(), draft.roomId, draft.rotation, reviewed = true) {
                previewFurn = null
                placement = null
            }
        }) {
            placement = null
            previewFurn = null
            clearHistory()
            scope.launch { reloadData(true, true, true) }
        }
    }
    designRoom?.let { room ->
        RoomFinishDialog(room, floorPlan.scale, { designRoom = null }) {
            designRoom = null
            clearHistory()
            scope.launch { reloadData(true, true) }
        }
    }
    selectedRoom?.let { room ->
        val outlines = remember(floorPlan.rooms) { floorPlan.rooms.associate { it.id to parsePoly(it.geometry) } }
        val points = outlines[room.id].orEmpty()
        val frame = remember(outlines, room.id, floorPlan.scale) {
            roomRectangle(outlines, room.id, floorPlan.scale.toFloat())
        }
        var adjusting by remember(room.id, room.geometry) { mutableStateOf(false) }
        if (adjusting && frame != null) {
            PlanRectangleDialog(floorPlan, room, frame, outlines, dismiss = { adjusting = false }) { shape, detached ->
                selectedRoom = null
                applyOutline(room.id, shape, isolated = detached, normalOnly = true)
            }
            return@let
        }
        EpDialog(title = room.name, onDismiss = { selectedRoom = null }, width = 428.dp) {
            PlanSketch(listOf(points))
            PlanNote("${room.floor}F · ${fmtArea((polyArea(points)/floorPlan.scale/floorPlan.scale).toFloat())} m² · 家具 ${floorPlan.furnitures.count { it.roomId == room.id }} 件")
            if (frame != null) {
                EpButton("宽 ${fmtMeters(frame.width)} × 深 ${fmtMeters(frame.depth)} m · 调整",
                    { adjusting = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), kind = EpButtonKind.Primary)
                Spacer(Modifier.height(8.dp))
            }
            if (points.size >= 3) EpButton(
                if (room.finish().review == true) "门窗需核对 · 调整材质" else "门窗与材质",
                { selectedRoom = null; designRoom = room }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
            PlanRoomMove(points, floorPlan.scale.toFloat()) { dx, dy ->
                selectedRoom = null
                val contents = floorPlan.furnitures.asSequence().filter { it.roomId == room.id && it.placed() }
                    .map { it.copy(x = (it.fx() + dx).toDouble(), y = (it.fy() + dy).toDouble()) }.toList()
                applyOutline(room.id, points.map { Pt(it.x + dx,it.y + dy) }, contents)
            }
            for (i in points.indices) {
                val length = fmtMeters(hypot(points[i].x-points[(i+1)%points.size].x, points[i].y-points[(i+1)%points.size].y)/floorPlan.scale.toFloat())
                EpButton("墙边 ${i+1}     $length m", { selectedRoom = null; promptEditEdge(room.id, i) }, modifier = Modifier.fillMaxWidth())
            }
            EpButton("放在房间里", {
                selectedRoom = null
                editRecord = ItemFormSeed(houseId = room.houseId, roomId = room.id)
            }, modifier = Modifier.fillMaxWidth())
            PlanOptions(listOf("改名","复制轮廓","清除轮廓","删除房间"), -1) { index ->
                selectedRoom = null
                when (index) {
                    0 -> promptRenameRoom(room.id)
                    1 -> duplicateRoom(room)
                    2 -> currentHouse?.let { saveLevel(it, currentFloor, "CLEAR", ids = listOf(room.id)) }
                    3 -> requestDeleteRoom(room)
                }
            }
        }
    }
    if (chooseMove) {
        ChoiceDialog("移动到楼层", floors.filter { it != currentFloor }.map { it.toLong() to "${it}F" },
            null, onDismiss = { chooseMove = false }, onSelect = { nf ->
                if (nf != null && currentHouse != null) saveLevel(currentHouse, currentFloor, "MOVE_ROOMS",
                    target = nf.toInt(), ids = selectedRoomIds.toList(), next = nf.toInt())
            })
    }
    if (sizeDialog) {
        RoomTemplateDialog({ sizeDialog = false }) { poly ->
            tool = FpTool.Select
            placement = FpPlacement(template = poly.map { Pt((it.x*floorPlan.scale).toFloat(), (it.y*floorPlan.scale).toFloat()) })
            sizeDialog = false
        }
    }
    if (segmentDialog) SegmentLengthDialog(floorPlan.scale, { segmentDialog = false }) { delta ->
        sketch.poly.lastOrNull()?.let { p -> sketch.add(Pt(p.x + delta.x, p.y + delta.y)) }
        segmentDialog = false
    }
    cornerDialog?.let { (id, index) ->
        val room = floorPlan.rooms.find { it.id == id }
        if (room != null) CornerDialog(floorPlan.rooms, room, index, floorPlan.scale, { cornerDialog = null }) { poly, isolated ->
            cornerDialog = null
            applyOutline(id, poly, isolated = isolated)
        }
    }
    wallDialog?.let { (id, edge) ->
        val room = floorPlan.rooms.find { it.id == id }
        if (room != null) WallLengthDialog(floorPlan.rooms, room, edge, floorPlan.scale, { wallDialog = null }) { shape, isolated ->
            wallDialog = null
            applyOutline(id, shape, isolated = isolated)
        }
    }
    reshape?.let { change ->
        ReshapeReview(floorPlan, change, onDismiss = { reshape = null }) {
            tool = FpTool.Select
            reshape = null
            clearHistory()
            scope.launch { reloadData(true, true, true) }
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
                        scope.launch { loadPlanFor(picked, nf) }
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
                refreshKey++
            },
        )
    }

    roomSeed?.let { seed ->
        RoomEditDialog(
            room = drawTarget,
            houses = houses,
            unplaced = floorPlan.rooms.filter { parsePoly(it.geometry).isEmpty() },
            planScale = floorPlan.scale,
            onDrawn = { id -> drawnRoom = id },
            presetHouseId = seed.houseId ?: currentHouseId,
            presetName = seed.presetName,
            presetFloor = seed.presetFloor,
            presetNote = seed.presetNote,
            presetGeometry = seed.presetGeometry,
            onDismiss = { roomSeed = null },
            onSaved = { savedFloor ->
                sketch.clear()
                drawTarget = null
                placement = null
                tool = FpTool.Select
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
            houses = houses,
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
            houses = houses,
            rooms = allRooms,
            furnitures = allFurnitures,
            nearbyIds = nearbyIds,
            onShowPoint = if (editMode || searched) null else { id ->
                furnItemsId = null
                nearbyIds = emptySet()
                requestFocusItem(id)
            },
            onDismiss = { furnItemsId = null; nearbyIds = emptySet() },
            onPinSaved = ::rememberPin,
            onSaved = {
                clearHistory()
                scope.launch {
                    reloadData(furnituresToo = true, plan = true)
                    if (searched && searchKeyword.isNotBlank()) startSearch()
                }
            },
        )
    }

    textRecord?.let { row ->
        FoundRecord(row, close = { textRecord = null }, edit = {
            textRecord = null
            editRecord = itemRowToSeed(row, allRooms)
        })
    }
    editRecord?.let { seed ->
        ItemFormDialog(
            seed, houses, allRooms, allFurnitures,
            onDismiss = { editRecord = null }, onPinSaved = ::rememberPin,
        ) {
            clearHistory()
            scope.launch {
                reloadData(true, true, true)
                if (searchKeyword.isNotBlank()) startSearch()
            }
        }
    }
    if (aiDlg) {
        RegistrationDialog(aiText, houses, allRooms, allFurnitures, { aiDlg = false }) {
            clearHistory()
            clearSearch()
            scope.launch { reloadData(true, true, true) }
        }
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
            .size(44.dp)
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
    ownerFamilyId: Long?,
    lockedFurniture: Set<Long>,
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
    onOpenAddFurniture: () -> Unit,
    onManageFurniture: (Furniture) -> Unit,
    onDuplicateRoom: (Room) -> Unit,
    onDeleteRoom: (Room) -> Unit,
    onBatchDeleteRooms: () -> Unit,
    onMove: () -> Unit,
    onDrawRoom: (Room) -> Unit,
    onImage: (Boolean) -> Unit,
    savedRulers: List<SavedRuler>,
    onJumpRuler: (SavedRuler) -> Unit,
    onDeleteRuler: (SavedRuler) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val roomScroll = rememberScrollState()
    val furnitureScroll = rememberScrollState()
    val libraryFurnitures = remember(allFurnitures, ownerFamilyId) {
        allFurnitures.filter { it.roomId == null && it.familyId != null && it.familyId == ownerFamilyId }
    }
    Column(modifier = modifier.background(palette.card)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("rooms" to "房间", "furnitures" to "家具").forEach { (key, label) ->
                val active = sidebarTab == key
                Column(
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { onTabChange(key) }
                        .padding(horizontal = 10.dp).heightIn(min = 44.dp),
                    verticalArrangement = Arrangement.Center,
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

        // 滚动工具内容时保留两个入口。切回原页签时恢复它自己的滚动位置。
        Column(
            modifier = Modifier.fillMaxWidth()
                .verticalScroll(if (sidebarTab == "rooms") roomScroll else furnitureScroll)
                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        ) {
            if (sidebarTab == "rooms") {
                if (!floorPlan.imageUrl.isNullOrBlank()) {
                    PlanOptions(listOf("显示或隐藏底图","移除底图"), -1) { onImage(it == 1) }
                }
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
                    if (roomSelectMode && selectedRoomIds.isNotEmpty()) EpButton("移至其他楼层", onMove)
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
                            val undrawn = parsePoly(r.geometry).size < 3
                            Text(
                                text = if (undrawn) "补图" else "复制",
                                color = palette.text2,
                                fontSize = 11.sp,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).epClickable { if (undrawn) onDrawRoom(r) else onDuplicateRoom(r) }.padding(horizontal = 4.dp, vertical = 4.dp),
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
                PlanFurnitureShelf(
                    plan = floorPlan, library = libraryFurnitures,
                    activeType = placement?.type, activeId = placement?.furniture?.id, locked = lockedFurniture,
                    arm = onArmPreset, armExisting = onArmLibrary,
                    manage = onManageFurniture, add = onOpenAddFurniture,
                )
            }
        }
    }
}

/** 页面负责查询与切层。画布只把用户当前视口交给切层动作。 */
private class PlanNavigation(
    val floors: List<Int>,
    val currentFloor: Int,
    val searchResults: List<ItemRow>,
    val searchSource: String,
    val searched: Boolean,
    val aiSearching: Boolean,
    val searchFailure: Boolean,
    val onRetrySearch: () -> Unit,
    val onLocateItem: (ItemRow) -> Unit,
    val onToggleEdit: () -> Unit,
    val onSwitchFloor: (Int) -> Unit,
    val manageLevels: Boolean,
    val onManageLevels: (Boolean) -> Unit,
    val onAddFloor: (Int) -> Unit,
    val onSwapFloor: (Int, Int) -> Unit,
    val onRenameFloor: (Int) -> Unit,
    val onDeleteFloor: (Int) -> Unit,
    val onCancelPlacement: () -> Unit,
) {
    @Composable
    fun BoxScope.Controls(edit: Boolean, fitPlan: () -> Unit, keepView: () -> Unit) {
        val palette = LocalPalette.current
        // 楼层与适配都留在左下方，右侧留给全局聊天浮标。
        if (!edit && !searched && !aiSearching && !searchFailure) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (floors.size > 1) EpButton("${currentFloor}F  ▾", { onManageLevels(true) },
                    modifier = Modifier.heightIn(min = 48.dp)
                        .background(palette.card, RoundedCornerShape(10.dp))
                        .semantics { contentDescription = "切换楼层" })
                Box(
                    modifier = Modifier.size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                        .semantics { contentDescription = "适配视图" }.epClickable { fitPlan() },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(19.dp)) {
                        val c = palette.text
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
            }
        }
        if (manageLevels) {
            PlanLevelsDialog(floors, currentFloor, edit, { onManageLevels(false) },
                { next -> keepView(); onSwitchFloor(next) }, onAddFloor, onSwapFloor, onRenameFloor, onDeleteFloor)
        }

        // 主图内搜索的简版结果靠左，避开右下角聊天浮标。
        if (searchFailure || searchResults.isNotEmpty() || aiSearching || searched) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, end = 64.dp, bottom = 10.dp)
                    .width(284.dp)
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

/** 只有明确适配或视口尺寸、底图改变才重设取景。几何写入后的重读保留视口。 */
private class PlanCamera {
    val zoom = mutableFloatStateOf(1f)
    val x = mutableFloatStateOf(0f)
    val y = mutableFloatStateOf(0f)
    var ready = false

    fun snapshot() = FloorPlanViewport(zoom.floatValue, x.floatValue, y.floatValue)

    fun show(view: FloorPlanViewport?) {
        if (view == null) return
        zoom.floatValue = view.k
        x.floatValue = view.tx
        y.floatValue = view.ty
        ready = true
    }
}

@Composable
private fun PlanCamera.Restore(
    store: FloorPlanViews,
    level: String,
    size: IntSize,
    imageReady: Boolean,
    imageSize: IntSize?,
    bounds: BBox?,
    fitKey: Int,
) {
    var lastFit by remember(level, store) { mutableIntStateOf(fitKey) }
    LaunchedEffect(level, store, size, imageReady, imageSize, fitKey) {
        if (!imageReady || size.width <= 0 || size.height <= 0) return@LaunchedEffect
        if (lastFit != fitKey) {
            store.forget(level)
            lastFit = fitKey
        }
        show(store.lookup(level, size.width, size.height, bounds)
            ?: FloorPlanViewport.fit(size.width, size.height, bounds))
    }
}

@Composable
private fun FpCanvas(
    edit: Boolean,
    layers: PlanLayers,
    tool: FpTool,
    rooms: List<Room>,
    drawnRoom: Long?,
    furnitures: List<Furniture>,
    items: List<FloorItem>,
    imageUrl: String?,
    opacity: Float,
    scale: Double,
    imageTransform: ImageTransform,
    rulers: List<PlanRuler>,
    highlightIds: Set<Long>,
    selectedFurnitureId: Long?,
    lockedFurniture: Set<Long>,
    placement: FpPlacement?,
    fitKey: Int,
    focusItemId: Long?,
    focusRulerId: String?,
    focusSeq: Int,
    floorKey: String,
    floorViews: FloorPlanViews,
    sketch: RoomSketch,
    navigation: PlanNavigation,
    callbacks: FpCanvasCallbacks,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val camera = remember(floorKey) { PlanCamera() }
    var viewK by camera.zoom
    var viewTx by camera.x
    var viewTy by camera.y
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var imgLocal by remember { mutableStateOf(imageTransform) }
    var handledFocusSeq by remember { mutableIntStateOf(0) }
    var roomDragPolys by remember { mutableStateOf<Map<Long, List<Pt>>>(emptyMap()) }
    var moveGuide by remember { mutableStateOf<Pair<List<Pt>, List<PlanGap>>?>(null) }
    var furnDragMap by remember { mutableStateOf<Map<Long, Furniture>>(emptyMap()) }
    var drawRect by remember { mutableStateOf<Pair<Pt, Pt>?>(null) }
    val drawPoly = sketch.poly
    var precision by remember(edit, tool, floorKey) { mutableStateOf<Pt?>(null) }
    var mouseWorld by remember { mutableStateOf<Pt?>(null) }
    var cutStart by remember { mutableStateOf<BoundaryHit?>(null) }
    var glueStart by remember { mutableStateOf<GlueStart?>(null) }
    var calibFirst by remember { mutableStateOf<Pt?>(null) }
    var calibLine by remember { mutableStateOf<Pair<Pt, Pt>?>(null) }
    var rulerFirst by remember { mutableStateOf<Pt?>(null) }
    var thumbCollapsed by remember { mutableStateOf(true) }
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
    val focusAnchor = remember(items, furnitures, rooms, edit, focusItemId) {
        if (edit || focusItemId == null) null
        else items.firstOrNull { it.id == focusItemId }?.let { itemAnchor(it, furnitures, rooms) }
    }
    val focusLabel = remember(focusAnchor, focusItemId, items, rooms, furnitures) {
        focusAnchor?.let { anchor ->
            val item = items.firstOrNull { it.id == focusItemId }
            listOfNotNull(
                item?.name, rooms.find { it.id == anchor.room }?.name,
                anchor.furniture?.let { id -> furnitures.find { it.id == id }?.name },
                item?.position, anchor.precision,
            ).filter { it.isNotBlank() }.joinToString("，")
        }
    }
    val visibleItems = remember(items, furnitures, rooms, edit, highlightIds, selectedFurnitureId) {
        if (edit) {
            emptyList()
        } else {
            items.filter { it.id in highlightIds || (highlightIds.isEmpty() && selectedFurnitureId != null && it.furnitureId == selectedFurnitureId) }
                .mapNotNull { absoluteItem(it, furnitures, rooms) }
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
        lockedFurniture = lockedFurniture,
        placement = placement,
        floorDesigned = floorDesigned,
    )
    val outlines = remember(rooms) { rooms.associate { it.id to parsePoly(it.geometry) } }
    val latestOutlines = rememberUpdatedState(outlines)
    val finishes = remember(rooms) { rooms.associate { it.id to it.finish() } }
    val existingOverlaps = remember(outlines) { roomIntersections(outlines) }
    val latestPins = rememberUpdatedState(visibleItems)
    val latestData = rememberUpdatedState(data)
    val latestCb = rememberUpdatedState(callbacks)

    var targetPicker by remember(floorKey, edit, tool) { mutableStateOf<PlanTouchRequest?>(null) }
    var chooseBody by remember(floorKey, edit, tool) { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var chooseCabinet by remember(floorKey, edit, tool) { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var preferredRoom by remember(floorKey, edit, tool) { mutableStateOf<Long?>(null) }
    LaunchedEffect(drawnRoom) { if (drawnRoom != null) preferredRoom = drawnRoom }
    targetPicker?.let { request ->
        PlanTouchPicker(request, outlines) { targetPicker = null }
    }
    if (chooseBody.isNotEmpty()) {
        ChoiceDialog("选择房间", chooseBody, null, onDismiss = { chooseBody = emptyList() }, onSelect = { id ->
            if (id != null) {
                preferredRoom = id
                latestCb.value.onRenameRoom(id)
            }
        })
    }
    if (chooseCabinet.isNotEmpty()) {
        ChoiceDialog("选择家具", chooseCabinet, null, onDismiss = { chooseCabinet = emptyList() }, onSelect = { id ->
            if (id != null) {
                latestCb.value.onSelectFurniture(id)
                if (edit) latestCb.value.onManageFurniture(id) else latestCb.value.onEditFurnitureItems(id)
            }
        })
    }

    LaunchedEffect(imageTransform) { imgLocal = imageTransform }
    LaunchedEffect(floorKey) {
        roomDragPolys = emptyMap()
        moveGuide = null
        furnDragMap = emptyMap()
        drawRect = null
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
    LaunchedEffect(tool, edit) {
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
            prevTool = tool
        }
    }
    val measured = remember(rooms, furnitures) { FloorPlanBounds.measure(rooms, furnitures) }
    val bounds = measured.withImage(imgSize?.width ?: 0, imgSize?.height ?: 0, imgLocal)
    camera.Restore(floorViews, floorKey, canvasSize, imageReady, imgSize, bounds, fitKey)
    val keepView by rememberUpdatedState<() -> Unit>({
        if (imageReady && camera.ready) {
            floorViews.save(floorKey, canvasSize.width, canvasSize.height, bounds, camera.snapshot())
        }
    })
    LaunchedEffect(focusSeq, focusItemId, focusRulerId, floorKey, imageReady, canvasSize) {
        if (focusSeq <= 0 || focusSeq == handledFocusSeq || (focusItemId == null && focusRulerId == null)) return@LaunchedEffect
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
                val point = itemAnchor(item, furnitures, rooms)?.point
                if (point != null) target = Offset(point.x, point.y)
            }
        }
        handledFocusSeq = focusSeq
        if (target != null) {
            val nk = clamp(max(viewK, 1.6f), 0.1f, 8f)
            viewK = nk
            viewTx = w / 2f - target.x * nk
            viewTy = h / 2f - target.y * nk
        }
    }

    // 有底图时保持图纸基色，文字加反色描边。无底图时跟随主题，避免深色模式突然亮屏。
    val showBase = layers.background || (edit && (tool == FpTool.Calibrate || tool == FpTool.Image))
    val nightPaper = palette.isDark && (!showBase || imageUrl.isNullOrBlank())
    val natural = layers.style == 0 || (layers.style == 2 && edit)
    val naturalFloor = natural && (!showBase || imageUrl.isNullOrBlank())
    val paper = when {
        nightPaper && natural -> Color(0xFF282F2C)
        nightPaper -> palette.card
        layers.style == 1 -> Color(0xFFF4F6F6)
        else -> Color(0xFFF6F5F0)
    }
    val pencil = if (nightPaper) palette.text else Color(0xFF493A2D)
    val secondary = if (nightPaper) palette.text2 else Color(0xFF675648)
    val outline = if (nightPaper) paper else Color(0xF5FFFDF8)
    val wall = if (nightPaper) Color(0xFFCBCEC6) else if (layers.style == 2 && !edit) Color(0xFF926746) else Color(0xFF464E49)
    val cabinetLine = if (nightPaper) Color(0xFFA9D7C2) else Color(0xFF407463)
    val cabinetText = if (nightPaper) Color(0xFFE0FFED) else Color(0xFF193D33)
    val accent = if (nightPaper) Color(0xFFFFCB73) else Color(0xFFAD5A14)
    val danger = if (nightPaper) Color(0xFFFF978B) else Color(0xFFA43D2E)
    val measure = if (nightPaper) Color(0xFF99CEFF) else Color(0xFF255B89)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(paper)
            .onSizeChanged { canvasSize = it }
            .semantics {
                val viewport = FloorPlanViewport(viewK, viewTx, viewTy)
                val label = "户型图，已绘制 ${measured.drawnRooms} 个房间"
                contentDescription = when {
                    focusLabel != null -> "$label，$focusLabel"
                    imageReady && viewport.isCentered(canvasSize.width, canvasSize.height, bounds) -> "$label，已居中适配"
                    else -> label
                }
            },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                // Canvas 不会自动裁掉缩放后的图元，放大定位也要保留上方导航和下方编辑区。
                .clipToBounds()
                .pointerInput(edit, tool, floorKey) {
                    val slop = viewConfiguration.touchSlop
                    var lastTapAt = 0L
                    var lastTapPos = Offset.Zero

                    fun screenOf(p: Pt): Offset = Offset(p.x * viewK + viewTx, p.y * viewK + viewTy)
                    fun worldOf(s: Offset): Pt = Pt((s.x - viewTx) / viewK, (s.y - viewTy) / viewK)
                    fun currentPolys(): Map<Long, List<Pt>> {
                        val base = latestOutlines.value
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

                    fun snapSketch(world: Pt, d: FpCanvasData, polys: Map<Long, List<Pt>>): Pt {
                        if (!sketch.snap) return world
                        val threshold = 18.dp.toPx() / viewK
                        val info = fpSnapAddPoint(world, d.rooms, d.furnitures, polys, threshold)
                        snapLine = info.line
                        snapHint = info.label?.let { "吸附至 $it" }
                        val last = sketch.poly.lastOrNull()
                        val p = info.point
                        if (d.tool != FpTool.DrawPoly || last == null || info.label != null) return p
                        return when {
                            abs(last.x-p.x) < threshold -> Pt(last.x, p.y)
                            abs(last.y-p.y) < threshold -> Pt(p.x, last.y)
                            else -> p
                        }
                    }

                    fun startRoomBody(roomId: Long, startWorld: Pt, polys: Map<Long, List<Pt>>): FpDrag {
                        val poly = polys[roomId] ?: emptyList()
                        return FpDrag.RoomBody(roomId, poly, startWorld,
                            latestData.value.furnitures.filter { it.placed() && it.roomId == roomId },
                            PlanRoomMove(roomId, polys))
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
                                    d.furnitures.firstOrNull { it.id == d.selectedFurnitureId && it.id !in d.lockedFurniture && it.placed() }?.let { sel ->
                                        val h = furnHandleAt(downScreen, sel)
                                        if (h != null) return FpDrag.FurnResize(sel.id, h, world, sel)
                                    }
                                    vertexAt(downScreen, polys)?.let { (rid, idx) ->
                                        return startRoomVertex(rid, idx, world, polys)
                                    }
                                    edgeMidAt(downScreen, polys)?.let { (rid, ei) ->
                                        startRoomEdge(rid, ei, world, polys)?.let { return it }
                                    }
                                    val furnitureHits = furnitureHits(world, d.furnitures)
                                    val furn = furnitureHits.firstOrNull { it.id == d.selectedFurnitureId } ?: furnitureHits.singleOrNull()
                                    if (furnitureHits.size > 1 && furn == null) {
                                        latestCb.value.onToast("请先点按重叠处选择要移动的家具")
                                        return FpDrag.Pan(viewTx, viewTy, downScreen)
                                    }
                                    if (furn != null && furn.placed()) {
                                        if (d.selectedFurnitureId != furn.id) latestCb.value.onSelectFurniture(furn.id)
                                        if (furn.id in d.lockedFurniture) return FpDrag.Pan(viewTx, viewTy, downScreen)
                                        return FpDrag.FurnMove(furn.id, world, furn)
                                    }
                                    val bodies = d.rooms.filter { pointInPoly(world, polys[it.id].orEmpty()) }
                                    val rid = bodies.firstOrNull { it.id == preferredRoom }?.id ?: bodies.singleOrNull()?.id
                                    if (rid != null) return startRoomBody(rid, world, polys)
                                    if (bodies.size > 1) latestCb.value.onToast("请先点按重叠处选择要移动的房间")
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
                                FpTool.DrawRect -> return FpDrag.DrawRect(sketch.first ?: snapSketch(world, d, polys))
                                FpTool.DrawPoly, FpTool.Ruler -> return FpDrag.Trace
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
                                    return if (line == null) FpDrag.Trace else FpDrag.Pan(viewTx, viewTy, downScreen)
                                }
                                else -> return FpDrag.Pan(viewTx, viewTy, downScreen)
                            }
                        }
                        return FpDrag.Pan(viewTx, viewTy, downScreen)
                    }

                    fun commitRoomPreview(cb: FpCanvasCallbacks) {
                        val map = roomDragPolys
                        if (map.isEmpty()) return
                        val source = map.entries.first()
                        cb.onSaveRoom(source.key, source.value)
                        roomDragPolys = emptyMap()
                        moveGuide = null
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
                                moveGuide = null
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
                                    if (x2 - x1 > .01f && y2 - y1 > .01f) {
                                        cb.onCreateRoom(listOf(Pt(x1, y1), Pt(x2, y1), Pt(x2, y2), Pt(x1, y2)))
                                    } else cb.onToast("矩形边过短，请重新点选")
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
                        fun chooseStack(): Boolean {
                            val hits = furnitureHits(world, d.furnitures)
                            if (hits.size < 2) return false
                            chooseCabinet = hits.map { f ->
                                val room = d.rooms.firstOrNull { it.id == f.roomId }
                                f.id to listOfNotNull(f.name, room?.name, f.note?.takeIf { it.isNotBlank() }, "#${f.id}").joinToString(" · ")
                            }
                            return true
                        }
                        if (!d.edit) {
                            if (latestPins.value.isNotEmpty()) {
                                val group = nearbyPins(latestPins.value, 26.dp.toPx() / viewK)
                                    .minByOrNull { dist(screenOf(it.first().point), pos) }
                                val pin = group?.firstOrNull()
                                val cabinet = pin?.item?.furnitureId
                                if (pin != null && cabinet != null &&
                                    dist(screenOf(pin.point), pos) <= 21.dp.toPx()
                                ) {
                                    cb.onOpenPins(cabinet, group.mapTo(mutableSetOf()) { it.item.id })
                                    return
                                }
                            }
                            if (chooseStack()) return
                            val hit = furnitureAtPoint(world, d.furnitures)
                            if (hit != null) {
                                cb.onSelectFurniture(hit.id)
                                cb.onEditFurnitureItems(hit.id)
                            } else cb.onSelectFurniture(null)
                            return
                        }
                        when (d.tool) {
                            FpTool.Select -> {
                                if (d.placement != null) {
                                    cb.onPlace(world, roomIdAt(world, d.rooms, polys))
                                    return
                                }
                                if (chooseStack()) return
                                val furn = furnitureAtPoint(world, d.furnitures)
                                val corner = vertexAt(pos, polys)
                                val radius = 18.dp.toPx() / viewK
                                val near = nearPlanTargets(world, d.rooms, polys, radius, selecting = true)
                                if (furn == null && near.size > 1) {
                                    targetPicker = PlanTouchRequest(world, radius, near, drawing = false) { option ->
                                        if (option != null) {
                                            preferredRoom = option.roomId
                                            if (option.vertex) cb.onCorner(option.roomId, option.index)
                                            else cb.onEditEdge(option.roomId, option.index)
                                        }
                                    }
                                    return
                                }
                                val edge = dimLabelAt(pos, polys) ?: edgeMidAt(pos, polys)
                                when {
                                    edge != null -> cb.onEditEdge(edge.first, edge.second)
                                    furn != null -> {
                                        cb.onSelectFurniture(furn.id)
                                        if (isDouble) cb.onEditFurnitureItems(furn.id)
                                        else cb.onManageFurniture(furn.id)
                                    }
                                    corner != null -> cb.onCorner(corner.first, corner.second)
                                    else -> {
                                        val hit = detectBoundary(d.rooms, world, th, polys = polys)
                                        if (hit != null && hit.kind == "edge") cb.onEditEdge(hit.roomId, hit.index)
                                        else {
                                            cb.onSelectFurniture(null)
                                            val hits = d.rooms.filter { pointInPoly(world, polys[it.id].orEmpty()) }
                                            preferredRoom = hits.singleOrNull()?.id
                                            when {
                                                hits.size > 1 -> chooseBody = hits.map { it.id to "${it.name} · #${it.id}" }
                                                hits.size == 1 -> cb.onRenameRoom(hits.first().id)
                                            }
                                        }
                                    }
                                }
                                return
                            }
                            FpTool.DrawRect, FpTool.DrawPoly -> {
                                val pts = sketch.poly
                                val threshold = 18.dp.toPx() / viewK
                                if (d.tool == FpTool.DrawPoly && pts.size >= 3 &&
                                    (isDouble || samePt(world, pts.first(), threshold))
                                ) {
                                    cb.onCreateRoom(pts)
                                    return
                                }

                                fun accept(p: Pt) {
                                    if (d.tool == FpTool.DrawPoly) {
                                        sketch.add(p)
                                        return
                                    }
                                    val start = sketch.first
                                    if (start == null) sketch.first = p
                                    else {
                                        val x1 = min(p.x, start.x)
                                        val y1 = min(p.y, start.y)
                                        val x2 = max(p.x, start.x)
                                        val y2 = max(p.y, start.y)
                                        if (x2-x1 <= .01f || y2-y1 <= .01f) cb.onToast("请重新点选对角")
                                        else cb.onCreateRoom(listOf(Pt(x1,y1),Pt(x2,y1),Pt(x2,y2),Pt(x1,y2)))
                                    }
                                }

                                snapLine = null
                                snapHint = null
                                if (!sketch.snap) {
                                    accept(world)
                                    return
                                }
                                val near = nearPlanTargets(world, d.rooms, polys, threshold, selecting = false)
                                if (near.size > 1) {
                                    targetPicker = PlanTouchRequest(world, threshold, near, drawing = true) { option ->
                                        snapLine = option?.let { FpSnapLine(world, it.point) }
                                        snapHint = option?.let { "吸附至 ${it.label}" }
                                        accept(option?.point ?: world)
                                    }
                                    return
                                }
                                accept(snapSketch(world, d, polys))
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
                        val initialLine = calibLine
                        val drag = resolveDrag(downPos, downWorld)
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
                                calibLine = initialLine
                                mouseWorld = null
                                precision = null
                                lastTapAt = 0L
                                imgLocal = imageTransform
                                roomDragPolys = emptyMap()
                                moveGuide = null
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
                                        FpDrag.Trace -> {
                                            val p = if (d.tool == FpTool.DrawPoly) snapSketch(world, d, currentPolys())
                                                else snapMeasure(world, d, currentPolys())
                                            mouseWorld = p
                                            precision = p
                                        }
                                        is FpDrag.Pan -> {
                                            viewTx = dr.startTx + dx
                                            viewTy = dr.startTy + dy
                                        }
                                        is FpDrag.RoomBody -> {
                                            val raw = Pt(world.x - dr.startWorld.x, world.y - dr.startWorld.y)
                                            val delta = dr.motion.offset(raw, if (sketch.snap) 12.dp.toPx() / viewK else 0f)
                                            snapLine = dr.motion.snap?.let {
                                                FpSnapLine(Pt(it.vertex.x + raw.x, it.vertex.y + raw.y), it.target)
                                            }
                                            val gaps = dr.motion.gaps(delta)
                                            moveGuide = if (delta.x == 0f && delta.y == 0f) null else dr.startPoly to gaps
                                            snapHint = if (gaps.isNotEmpty()) {
                                                val first = gaps.first()
                                                val name = d.rooms.find { it.id == first.neighbor }?.name.orEmpty()
                                                val suffix = if (gaps.size > 1) " · +${gaps.size-1}" else ""
                                                "距${name.take(10)} ${fmtMeters(first.width / d.scale.toFloat())} m$suffix"
                                            } else if (dr.motion.snap != null) "对齐房间顶点" else null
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
                                            val source = moveCorner(dr.origPolys.getValue(dr.roomId), dr.index, np)
                                            precision = source.getOrNull(dr.index)
                                            roomDragPolys = planChange(dr.origPolys, dr.roomId, source, dragging = true).changes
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
                                                val nearH = abs(dr.startB.y - dr.startA.y) / len < .00001f
                                                val nearV = abs(dr.startB.x - dr.startA.x) / len < .00001f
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
                                            if (len > .001f) {
                                                val nx = (dr.startA.y - dr.startB.y)/len
                                                val ny = (dr.startB.x - dr.startA.x)/len
                                                val distance = (na.x-dr.startA.x)*nx + (na.y-dr.startA.y)*ny
                                                na = Pt(dr.startA.x+nx*distance, dr.startA.y+ny*distance)
                                                nb = Pt(dr.startB.x+nx*distance, dr.startB.y+ny*distance)
                                            }
                                            val source = dr.origPolys.getValue(dr.roomId).toMutableList()
                                            precision = projectToSegment(world, na, nb).point
                                            source[dr.startIdx] = na
                                            source[dr.endIdx] = nb
                                            roomDragPolys = planChange(dr.origPolys, dr.roomId, source, dragging = true).changes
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
                                            val p = snapSketch(world, d, currentPolys())
                                            mouseWorld = p
                                            precision = p
                                            drawRect = dr.startWorld to p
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
                                            precision = when (dr.mode) {
                                                "endpoint0" -> calibLine?.first
                                                "endpoint1" -> calibLine?.second
                                                else -> null
                                            }
                                        }
                                    }
                                }
                                change.consume()
                            } else {
                                val upPos = change.position
                                if (moved) {
                                    // 双指缩放会取消拖拽预览;摆放拖拽此时不落点,保留待摆放状态
                                    if (!multi && drag == FpDrag.Trace) handleTap(upPos, false)
                                    else if (!multi) commitDrag(drag, latestCb.value)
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
                        precision = null
                        if (multi || moved && drag is FpDrag.Pan) keepView()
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

            val effPolys = if (roomDragPolys.isEmpty()) outlines else outlines + roomDragPolys
            val effFurns = furnitures.map { furnDragMap[it.id] ?: it }
            val focusedPin = visibleItems.firstOrNull { it.item.id in highlightIds }
            val focusedBox = focusedPin?.item?.furnitureId?.let { id -> effFurns.find { it.id == id } }
            val titleFont = 12.sp.toPx()
            val title = fitCaption(focusedPin?.item?.name.orEmpty(), size.width * .75f, titleFont)
            val titleWidth = titleFont * title.codePointCount(0, title.length) + 10.dp.toPx()
            val titleCenter = focusedPin?.let { pin ->
                val pt = w2s(pin.point)
                val top = focusedBox?.let { it.fy() * k + ty }
                val bottom = focusedBox?.let { (it.fy() + it.fh()) * k + ty }
                val half = min(titleWidth / 2, size.width * .49f)
                Offset(pt.x.coerceIn(half, size.width - half),
                    pinTitleY(pt.y, top, bottom, 13.dp.toPx(), titleFont, size.height))
            }
            val occupied = effFurns.filter(Furniture::placed).toMutableList()
            for ((id, finish) in finishes) if (finish.openings.isNotEmpty()) {
                occupied.addAll(finish.doorBlocks(effPolys[id].orEmpty(), scale.toFloat()))
            }
            if (titleCenter != null && focusAnchor != null) {
                val left = (titleCenter.x - tx - titleWidth / 2) / k
                val top = (titleCenter.y - ty - titleFont) / k
                occupied.add(Furniture(roomId = focusAnchor.room, x = left.toDouble(), y = top.toDouble(),
                    w = (titleWidth / k).toDouble(), h = (2 * titleFont / k).toDouble()))
                val radius = 15.dp.toPx() / k
                occupied.add(Furniture(roomId = focusAnchor.room, x = (focusAnchor.point.x - radius).toDouble(),
                    y = (focusAnchor.point.y - radius).toDouble(), w = radius * 2.0, h = radius * 2.0))
            }
            // 房间重叠时还需避开相邻房间的家具、已绘制的房名和墙长标注。
            if (edit) for (poly in effPolys.values) for (i in poly.indices) {
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                val width = max(28.dp.toPx(), 7.sp.toPx() * edgeLenM(scale, a, b).length + 4.dp.toPx()) / k
                val height = 34.dp.toPx() / k
                val inset = 9.dp.toPx() / k
                occupied.add(Furniture(x = (a.x - inset).toDouble(), y = (a.y - inset).toDouble(),
                    w = inset * 2.0, h = inset * 2.0))
                occupied.add(Furniture(x = ((a.x + b.x - width)/2).toDouble(),
                    y = ((a.y+b.y)/2 - height*.75f).toDouble(), w = width.toDouble(), h = height.toDouble()))
            }
            val pinsByFurniture = visibleItems.groupBy { it.item.furnitureId }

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

            // 底图与指尖放大镜共用同一变换，放大时只重绘裁剪区内的底图和边界。
            fun DrawScope.drawUnderlay() {
                if (showBase && imgSize != null && imageUrl != null && painterState is AsyncImagePainter.State.Success) {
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
            }
            drawUnderlay()

            // 3. 房间
            val highlightedRoomIds = setOfNotNull(focusAnchor?.takeIf { it.level == "room" }?.room)
            val highlightedFurnitureIds = setOfNotNull(focusAnchor?.takeIf { it.level == "furniture" }?.furniture)
            val overlapIds = if (roomDragPolys.isEmpty()) existingOverlaps else roomIntersections(effPolys)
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
                    val focused = room.id in highlightedRoomIds || (edit && room.id == preferredRoom && selectedFurnitureId == null)
                    val fill = when {
                        overlap -> danger.copy(alpha = .14f)
                        focused -> accent.copy(alpha = .19f)
                        layers.style == 1 -> wall.copy(alpha=.045f)
                        layers.style == 2 && !edit -> wall.copy(alpha=.07f)
                        else -> (finishes[room.id]?.tone ?: wall).copy(alpha = if (nightPaper) .16f else .22f)
                    }
                    val colour = when {
                        overlap -> danger
                        focused -> accent
                        else -> wall
                    }
                    val weight = when {
                        focused || overlap -> 2.5.dp
                        edit -> 1.8.dp
                        naturalFloor -> 2.5.dp
                        else -> 1.25.dp
                    }
                    if (naturalFloor && !overlap) {
                        planFloor(path, finishes[room.id]?.floor ?: "wood", k*scale.toFloat(), nightPaper)
                        if (focused) drawPath(path, fill)
                    } else drawPath(path, fill)
                    drawPath(path, colour, style = Stroke(width = weight.toPx()))
                    if ((layers.labels || focused || focusAnchor?.room == room.id) && room.name.isNotBlank()) {
                        val bb = polyBBox(poly)
                        val blocks = occupied.filter { it.fx() < bb.maxX && it.fx()+it.fw() > bb.minX &&
                            it.fy() < bb.maxY && it.fy()+it.fh() > bb.minY }
                        val font = 13.sp.toPx()
                        val sub = 10.sp.toPx()
                        val name = fitCaption(room.name, bb.w * k - 14.dp.toPx(), font)
                        val sc = if (scale > 0.0) scale.toFloat() else 100f
                        val area = fmtArea(polyArea(poly) / (sc * sc)) + " m²"
                        val width = font * name.codePointCount(0, name.length) + 10.dp.toPx()
                        val fullWidth = max(width, area.length * sub * .65f + 10.dp.toPx())
                        val both = if (layers.measurements || edit) captionPoint(poly, blocks, fullWidth / k,
                            (font + sub + 12.dp.toPx()) / k) else null
                        val label = both ?: captionPoint(poly, blocks, width / k, (font + 8.dp.toPx()) / k)
                        if (label != null && name.isNotEmpty()) {
                            val dx = (if (both == null) width else fullWidth) / k
                            val dy = (if (both == null) font+8.dp.toPx() else font+sub+12.dp.toPx()) / k
                            occupied.add(Furniture(x = (label.x-dx/2).toDouble(), y = (label.y-dy/2).toDouble(),
                                w = dx.toDouble(), h = dy.toDouble()))
                            val c = w2s(label)
                            if (naturalFloor) {
                                val labelSize = Size(dx*k,dy*k)
                                drawRoundRect(paper.copy(alpha=.88f),c-Offset(labelSize.width/2,labelSize.height/2),
                                    labelSize, CornerRadius(5.dp.toPx()))
                            }
                            val baseline = c.y + if (both == null) font * .35f else -2.dp.toPx()
                            drawFpText(name, c.x, baseline, pencil, font, bold = true,
                                strokeColor = outline, strokeWidth = 2.dp.toPx())
                            if (both != null) drawFpText(area, c.x, baseline + sub + 5.dp.toPx(), secondary, sub,
                                strokeColor = outline, strokeWidth = 2.dp.toPx())
                        }
                    }
                }
            }

            moveGuide?.let { (original, gaps) ->
                fun outline(poly: List<Pt>) = Path().apply {
                    poly.forEachIndexed { index, p ->
                        val q = w2s(p)
                        if (index == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
                    }
                    close()
                }
                drawPath(outline(original), accent, style = Stroke(width = 1.5.dp.toPx(), pathEffect = dash5))
                for (gap in gaps) {
                    val band = outline(gap.band)
                    drawPath(band, accent.copy(alpha = .28f))
                    drawPath(band, accent, style = Stroke(width = 1.25.dp.toPx()))
                }
            }

            // 共边绘制完成后再描门窗，避免邻房边线盖回缺口。
            for (room in rooms) {
                val finish = finishes[room.id] ?: continue
                val points = effPolys[room.id] ?: continue
                if (finish.openings.isNotEmpty() && finish.review != true && points.size >= 3)
                    planOpenings(finish, points.map { w2s(it) }, k * scale.toFloat(), wall, paper)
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
                val located = f.id in highlightedFurnitureIds
                val colour = if (located) accent else cabinetLine
                val detailed = natural && planNaturalArt(f,tl,sz)
                if (!detailed) drawRoundRect(colour.copy(alpha = if (located) .24f else .16f), topLeft = tl, size = sz, cornerRadius = cr)
                val width = when {
                    located || selected -> 2.4.dp
                    edit -> 1.5.dp
                    else -> .85.dp
                }
                if (!detailed || located || selected) {
                    drawRoundRect(if (located || selected) accent else colour, topLeft = tl, size = sz,
                        cornerRadius = cr, style = Stroke(width = width.toPx()))
                }
                if (!detailed) planFurnitureArt(f,tl,sz,colour)
                val fontPx = 10.sp.toPx()
                if ((layers.captions || selected || located || layers.style == 2 && !edit || !detailed && f.type !in FURNITURE_TYPES || f.type == "其他")
                    && sz.height >= fontPx + 4.dp.toPx() && f.name.isNotBlank()) {
                    val text = fitCaption(f.name, sz.width - 6.dp.toPx(), fontPx)
                    val rows = pinsByFurniture[f.id].orEmpty().map { (it.point.y - y) * k }
                    val row = cabinetCaptionY(sz.height, fontPx, rows, 13.dp.toPx())
                    if (text.isNotEmpty() && row != null) {
                        drawFpText(text, tl.x + sz.width / 2, tl.y + row + fontPx * .35f, cabinetText, fontPx,
                            strokeColor = outline, strokeWidth = 2.dp.toPx())
                    }
                }
                if (selected && f.id !in lockedFurniture) {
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
                nearbyPins(visibleItems, 26.dp.toPx() / k).forEach { group ->
                    val pin = group.first()
                    val c = w2s(pin.point)
                    val hit = pin.item.id in highlightIds
                    val count = group.size
                    val radius = if (count > 1) 13.dp.toPx() else if (hit) 8.dp.toPx() else 6.dp.toPx()
                    if (hit) drawCircle(accent.copy(alpha = .24f), radius = radius * 2.2f, center = c)
                    drawCircle(if (hit) accent else Color(0xFF9B4331), radius = radius, center = c)
                    drawCircle(outline, radius = radius, center = c, style = Stroke(width = 1.8.dp.toPx()))
                    if (count > 1) {
                        val font = min(11.sp.toPx(), radius * .9f)
                        drawFpText(if (count > 99) "99+" else count.toString(), c.x, c.y + font * .35f, Color.White, font, bold = true)
                    } else if (hit && titleCenter != null && title.isNotEmpty()) {
                        drawFpText(title, titleCenter.x, titleCenter.y + titleFont * .35f, pencil, titleFont, bold = true,
                            strokeColor = outline, strokeWidth = 3.dp.toPx())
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
                                if (isGlue) cabinetLine else wall,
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
                                    color = cabinetLine,
                                    sizePx = 10.sp.toPx(),
                                    strokeColor = outline,
                                    strokeWidth = 3.dp.toPx(),
                                )
                            }
                            // 顶点手柄
                            val cutAt = cutStart?.let { it.roomId == room.id && ((it.kind == "vertex" && it.index == i) || (it.kind == "edge" && (it.index == i || it.index == (i - 1 + poly.size) % poly.size))) } == true
                            drawCircle(Color.White, radius = 7.dp.toPx(), center = aS)
                            drawCircle(
                                if (cutAt) Color(0xFFB04A3A) else wall,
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
                drawLine(measure, aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                listOf(aS, bS).forEach { c ->
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = c)
                    drawCircle(measure, radius = 5.dp.toPx(), center = c, style = Stroke(width = 1.5.dp.toPx()))
                }
                val mid = Offset((aS.x + bS.x) / 2f, (aS.y + bS.y) / 2f)
                val px = hypot((r.b.x - r.a.x).toDouble(), (r.b.y - r.a.y).toDouble()).toFloat()
                drawFpText(fmtRulerM(px, scale), mid.x, mid.y - 6.dp.toPx(), measure, 11.sp.toPx(), bold = true, strokeColor = outline, strokeWidth = 3.dp.toPx())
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
                    drawCircle(measure, radius = 5.dp.toPx(), center = aS, style = Stroke(width = 1.5.dp.toPx()))
                    mouseWorld?.let { mw ->
                        val bS = w2s(mw)
                        drawLine(measure, aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                    }
                }
            }

            // 9. 标定预览
            if (edit && tool == FpTool.Calibrate) {
                calibFirst?.let { first ->
                    val aS = w2s(first)
                    drawCircle(accent, radius = 5.dp.toPx(), center = aS)
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = aS, style = Stroke(width = 1.5.dp.toPx()))
                    mouseWorld?.let { mw ->
                        val bS = w2s(mw)
                        drawLine(accent, aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                    }
                }
                calibLine?.let { line ->
                    val aS = w2s(line.first)
                    val bS = w2s(line.second)
                    drawLine(accent, aS, bS, strokeWidth = 1.5.dp.toPx(), pathEffect = dash5)
                    listOf(aS, bS).forEach { c ->
                        drawCircle(accent, radius = 5.dp.toPx(), center = c)
                        drawCircle(Color.White, radius = 5.dp.toPx(), center = c, style = Stroke(width = 2.dp.toPx()))
                    }
                    val px = hypot((line.second.x - line.first.x).toDouble(), (line.second.y - line.first.y).toDouble()).toFloat()
                    val mid = Offset((aS.x + bS.x) / 2f, (aS.y + bS.y) / 2f)
                    val sc = if (scale > 0.0) scale.toFloat() else 100f
                    drawFpText(fmtMeters(px / sc) + " m", mid.x, mid.y - 8.dp.toPx(), accent, 11.sp.toPx(), bold = true, strokeColor = outline, strokeWidth = 3.dp.toPx())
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
                    drawCircle(cabinetLine, radius = 5.dp.toPx(), center = aS)
                    drawCircle(Color.White, radius = 5.dp.toPx(), center = aS, style = Stroke(width = 1.5.dp.toPx()))
                    mouseWorld?.let { mw ->
                        drawLine(cabinetLine, aS, w2s(mw), strokeWidth = 2.dp.toPx(), pathEffect = dash5)
                    }
                }
            }

            // 11. 即使手指离开也保留草稿和错误边
            if (edit) {
                sketch.first?.let { drawCircle(palette.brand, 6.dp.toPx(), w2s(it)) }
                (mouseWorld ?: drawPoly.lastOrNull())?.let { mw ->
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
                        sketch.invalid?.let { i ->
                            if (i in drawPoly.indices) drawLine(Color(0xFFB3432C), w2s(drawPoly[i]), w2s(drawPoly[(i+1)%drawPoly.size]), 3.dp.toPx())
                        }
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
                if (ghostCenter != null && placement.template != null) {
                    val path = Path()
                    placement.template.forEachIndexed { index, p ->
                        val pos = w2s(Pt(p.x+ghostCenter.x,p.y+ghostCenter.y))
                        if (index == 0) path.moveTo(pos.x,pos.y) else path.lineTo(pos.x,pos.y)
                    }
                    path.close()
                    drawPath(path, palette.brand, style = Stroke(width = 2.dp.toPx(), pathEffect = dash6))
                } else if (ghostCenter != null) {
                    val (gw, gh) = placement.dimensions(scale)
                    val candidates = rooms.filter { r -> containsPoint(effPolys[r.id].orEmpty(), ghostCenter) }
                    val ghost = Furniture(x = (ghostCenter.x-gw/2).toDouble(), y = (ghostCenter.y-gh/2).toDouble(),
                        w = gw.toDouble(), h = gh.toDouble())
                    val okPlace = candidates.any { r -> fitFurniture(ghost.copy(roomId = r.id), effPolys[r.id].orEmpty()) }
                    for (candidate in candidates) {
                        val path = Path()
                        effPolys[candidate.id].orEmpty().forEachIndexed { index, p ->
                            val pos = w2s(p)
                            if (index == 0) path.moveTo(pos.x, pos.y) else path.lineTo(pos.x, pos.y)
                        }
                        path.close()
                        drawPath(path, palette.brand, style = Stroke(width = 3.dp.toPx(), pathEffect = dash6))
                    }
                    val gc = if (okPlace) cabinetLine else Color(0xFFB04A3A)
                    val tl = w2s(Pt(ghostCenter.x - gw / 2f, ghostCenter.y - gh / 2f))
                    val sz = Size(gw * k, gh * k)
                    drawRect(gc.copy(alpha = 0.16f), topLeft = tl, size = sz)
                    drawRect(gc, topLeft = tl, size = sz, style = Stroke(width = 2.dp.toPx(), pathEffect = dash6))
                    val label = when {
                        candidates.isEmpty() -> "请拖到房间里"
                        candidates.size > 1 -> "有 ${candidates.size} 间房重叠，松手选择"
                        !okPlace -> "家具超出房间，请调整"
                        else -> {
                            val target = candidates.first()
                            val snap = nearestFurnitureWall(ghost.copy(roomId = target.id), effPolys[target.id].orEmpty())
                            val distance = snap?.let { " · 距墙 ${fmtMeters(it.distance/scale.toFloat())} m" }.orEmpty()
                            target.name.take(8) + distance
                        }
                    }
                    val padX = min(size.width/2f, label.length*5.sp.toPx())
                    val padY = min(size.height/2f, 14.dp.toPx())
                    val cx = (ghostCenter.x*k + tx).coerceIn(padX, size.width-padX)
                    val cy = (tl.y - 14.dp.toPx()).coerceIn(padY, size.height-padY)
                    drawFpText(label, cx, cy, gc, 11.sp.toPx(), bold = true, strokeColor = outline, strokeWidth = 3.dp.toPx())
                }
            }

            // 13. 吸附提示线
            val sl = snapLine
            if (sl != null) {
                val sa = w2s(sl.a)
                val sb = w2s(sl.b)
                val snapColor = cabinetLine
                drawLine(snapColor, sa, sb, strokeWidth = 1.6.dp.toPx(), pathEffect = dash5)
                drawCircle(snapColor.copy(alpha = 0.22f), radius = 6.dp.toPx(), center = sb)
                drawCircle(snapColor, radius = 3.dp.toPx(), center = sb)
            }
            if (edit) precision?.let { point ->
                val origin = when (tool) {
                    FpTool.DrawRect -> drawRect?.first
                    FpTool.DrawPoly -> drawPoly.lastOrNull()
                    FpTool.Calibrate -> calibFirst
                    FpTool.Ruler -> rulerFirst
                    else -> null
                }
                val label = origin?.let { start ->
                    val dx = abs(start.x - point.x) / scale.toFloat().coerceAtLeast(1f)
                    val dy = abs(start.y - point.y) / scale.toFloat().coerceAtLeast(1f)
                    if (tool == FpTool.DrawRect) "${fmtMeters(dx)} × ${fmtMeters(dy)} m"
                    else "${fmtMeters(hypot(dx, dy))} m"
                }
                drawPlanLoupe(w2s(point), paper, wall, cabinetLine, label) {
                    drawUnderlay()
                    for (poly in effPolys.values) {
                        if (poly.size < 3) continue
                        val line = Path()
                        poly.forEachIndexed { index, p ->
                            val at = w2s(p)
                            if (index == 0) line.moveTo(at.x, at.y) else line.lineTo(at.x, at.y)
                        }
                        line.close()
                        drawPath(line, wall, style = Stroke(width = 1.dp.toPx()))
                    }
                    origin?.let { drawLine(cabinetLine, w2s(it), w2s(point), 1.dp.toPx()) }
                }
            }
        }

        // 空户型引导
        if (!floorDesigned && !edit) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .epClickable { navigation.onToggleEdit() },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    val noRooms = rooms.isEmpty()
                    Text(
                        text = if (noRooms) "这一层还没有房间" else "还没有设计户型图",
                        color = pencil,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (noRooms) "画下第一个房间,开始你的户型图" else "已录入的房间还没画进户型图,点击下方按钮开始绘制",
                        color = secondary,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    EpButton(text = "编辑", onClick = navigation.onToggleEdit, kind = EpButtonKind.Primary)
                }
            }
        }

        with(navigation) {
            Controls(edit, fitPlan = {
                floorViews.forget(floorKey)
                camera.show(FloorPlanViewport.fit(canvasSize.width, canvasSize.height, bounds))
            }, keepView = keepView)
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
                            .epClickable { navigation.onCancelPlacement() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "点按或拖动放置「${placement.label}」  × 取消",
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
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
                            .background(Color(0xF02D5F4F))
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
        if (floorDesigned && layers.overview && !edit && !navigation.searched && highlightIds.isEmpty()) FpThumb(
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
                keepView()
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

    }
}

@Composable
private fun FpThumb(
    rooms: List<Room>,
    furnitures: List<Furniture>,
    visibleItems: List<PlanPin>,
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
            inc(abs.point.x, abs.point.y)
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
            .width(if (collapsed) 84.dp else 168.dp)
            .shadow(3.dp, shape)
            .clip(shape)
            .background(palette.card.copy(alpha = 0.96f))
            .border(1.dp, palette.brand.copy(alpha = 0.35f), shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .semantics { contentDescription = if (collapsed) "展开小地图" else "收起小地图" }
                .background(palette.brand.copy(alpha = 0.10f))
                .epClickable { onToggleCollapsed() }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = if (collapsed) "小地图  ▾" else "收起小地图  ▴",
                color = palette.text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(vertical = 5.dp),
            )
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
                        drawPath(path, palette.brand.copy(alpha = .14f))
                        drawPath(path, palette.text2, style = Stroke(width = 1.dp.toPx()))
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
                    val c = ts(abs.point)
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

private fun DrawScope.drawPlanLoupe(
    point: Offset, paper: Color, ink: Color, accent: Color, label: String?,
    detail: DrawScope.() -> Unit,
) {
    val r = min(45.dp.toPx(), min(size.width, size.height) / 4f)
    if (r < 25.dp.toPx()) return
    val margin = r + 4.dp.toPx()
    val gap = r + 36.dp.toPx()
    val top = point.y >= gap + margin
    val at = Offset(point.x.coerceIn(margin, size.width - margin),
        (point.y + if (top) -gap else gap).coerceIn(margin, size.height - margin))
    drawCircle(ink.copy(alpha = .14f), r + 3.dp.toPx(), at)
    drawCircle(paper, r, at)
    clipPath(Path().apply { addOval(Rect(at, r)) }) {
        withTransform({
            translate(at.x-point.x, at.y-point.y)
            scale(2.2f, 2.2f, pivot = point)
        }) { detail() }
    }
    drawCircle(accent, r, at, style = Stroke(width = 2.dp.toPx()))
    val d = 10.dp.toPx()
    for (axis in listOf(Offset(d, 0f), Offset(0f, d))) {
        drawLine(paper, at - axis, at + axis, 4.dp.toPx())
        drawLine(accent, at - axis, at + axis, 2.dp.toPx())
    }
    if (label != null) {
        val pad = min(size.width / 2f, 60.dp.toPx())
        drawFpText(label, at.x.coerceIn(pad, size.width - pad), at.y + if (top) r + 15.dp.toPx() else -r - 12.dp.toPx(),
            ink, 11.sp.toPx(), bold = true, strokeColor = paper, strokeWidth = 4.dp.toPx())
    }
}

private sealed interface FpDrag {
    data class Pan(val startTx: Float, val startTy: Float, val downScreen: Offset) : FpDrag
    data class RoomBody(
        val roomId: Long,
        val startPoly: List<Pt>,
        val startWorld: Pt,
        val origFurn: List<Furniture>,
        val motion: PlanRoomMove,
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
    data object Trace : FpDrag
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
                        .heightIn(min = 48.dp)
                        .epClickable { onLocateItem(row) }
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
                            text = row.name + " · " + row.locationLabel(),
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
