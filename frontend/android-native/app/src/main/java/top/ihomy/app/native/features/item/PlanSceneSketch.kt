package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

/** 与 WebGL 和 Apple 简化实景使用同样的角度、反向手势与缩放范围。 */
internal data class PlanSceneOrbit(
    val spin: Float = 0f, val elevation: Float = 68.5f, val zoom: Float = 1f, val focus: Pt? = null,
) {
    fun drag(dx: Float, dy: Float, scale: Float = 1f) = copy(
        spin = spin - dx * .44f, elevation = (elevation + dy * .29f).coerceIn(24f,90f),
        zoom = (zoom * scale).coerceIn(.48f,5f),
    )

    fun locate(point: Pt) = copy(focus = point, zoom = 1.46f, elevation = max(58f,elevation))

    fun applyAction(key: String) = when (key) {
        "reset" -> PlanSceneOrbit()
        "flat" -> if (elevation > 88f) copy(elevation = 48f, spin = 33f) else copy(elevation = 90f, spin = 0f)
        "left" -> copy(spin = spin - 30f)
        "right" -> copy(spin = spin + 30f)
        "in" -> drag(0f,0f,1.185f)
        "out" -> drag(0f,0f,.845f)
        else -> this
    }
}

internal class PlanSceneFrame(
    view: PlanSceneOrbit, val width: Float, val height: Float, bounds: BBox, scale: Double, density: Float,
) {
    private val a = Math.toRadians(view.spin.toDouble()).toFloat()
    private val b = Math.toRadians(view.elevation.toDouble()).toFloat()
    private val ca = cos(a)
    private val sa = sin(a)
    private val ce = cos(b)
    private val se = sin(b)
    private val unit = scale.takeIf { it.isFinite() && it > 0 }?.toFloat() ?: 100f
    private val cx = bounds.cx + ((view.focus?.x ?: bounds.cx) - bounds.cx) * .68f
    private val cy = bounds.cy + ((view.focus?.y ?: bounds.cy) - bounds.cy) * .68f
    private val distance = 3.5f * max(17f * unit,bounds.w + bounds.h)
    private val fit: Float

    init {
        val w = abs(ca) * bounds.w + abs(sa) * bounds.h
        val h = (abs(sa) * bounds.w + abs(ca) * bounds.h) * se + 1.16f * unit * ce
        val ratio = if (width <= 680f * density) .147f else .094f
        val margin = (max(bounds.w,bounds.h) * ratio).coerceIn(.45f * unit,3.8f * unit)
        fit = minOf(width / (w + margin), height / (h + margin),
            max(96f * density,height - 56f * density) / (h + .33f * unit)) * view.zoom
    }

    fun depth(p: Pt) = (p.x - cx) * sa + (p.y - cy) * ca

    fun project(p: Pt, z: Float = 0f): Pt {
        val h = (z - .32f) * unit
        val d = depth(p)
        val k = fit / max(.1f,1f - (d * ce + h * se) / distance)
        return Pt(width / 2f + ((p.x - cx) * ca - (p.y - cy) * sa) * k,
            height / 2f + (d * se - h * ce) * k)
    }

    fun marker(device: PlanDevice, rooms: Map<Long,List<Pt>>): Pt? {
        val room = rooms[device.roomId ?: return null] ?: return null
        val x = device.x?.takeIf { it in 0.0..1.0 }?.toFloat() ?: return null
        val y = device.y?.takeIf { it in 0.0..1.0 }?.toFloat() ?: return null
        val box = polyBBox(room)
        val position = Pt(box.minX + x * box.w, box.minY + y * box.h)
        if (!containsPoint(room,position)) return null
        return project(position,(device.height ?: 1.05).toFloat().coerceIn(.15f,1.05f))
            .takeIf { it.x in 0f..width && it.y in 0f..height }
    }
}

private fun face(points: List<Pt>) = Path().apply {
    moveTo(points.first().x, points.first().y)
    points.drop(1).forEach { lineTo(it.x,it.y) }
    close()
}

private fun DrawScope.drawCutaway(
    frame: PlanSceneFrame, rooms: Map<Long,List<Pt>>, furniture: List<Furniture>, target: PlanAnchor?,
    lit: Set<Long>, night: Boolean, roomId: Long?,
) {
    val wall = if (night) Color(0xFF697486) else Color(0xFFF9F2E6)
    val edge = if (night) Color.White.copy(alpha=.45f) else Color.Black.copy(alpha=.28f)
    val accent = Color(0xFFEC6B25)
    val wood = if (night) Color(0xFF404558) else Color(0xFFD1BB9E)
    val lines = Stroke(.85.dp.toPx())
    val walls = mutableListOf<Pair<Float,Path>>()
    for ((id, points) in rooms) {
        val surface = face(points.map { frame.project(it) })
        drawPath(surface,wood)
        if (id in lit) {
            val box = surface.getBounds()
            drawPath(surface, Brush.radialGradient(
                listOf(Color(0xCCFFAB54),Color(0x18FFF1A4)),box.center,max(1f,max(box.width,box.height) * .62f)
            ))
        }
        if (id == roomId || (target?.level == "room" && target.room == id)) {
            drawPath(surface,accent.copy(alpha=.25f))
            drawPath(surface,accent,style=Stroke(4.dp.toPx()))
        }
        val clockwise = signedPlanArea(points) > 0
        for (i in points.indices) {
            val p = points[i]
            val q = points[(i+1) % points.size]
            val a = frame.project(p)
            val b = frame.project(q)
            // 远侧留墙，近侧剖切至踢脚线，避免挡住柜体和寻物点。
            val h = if ((b.x > a.x) == clockwise) .96f else .075f
            walls += (frame.depth(p) + frame.depth(q)) * .5f to
                face(listOf(a,b,frame.project(q,h),frame.project(p,h)))
        }
    }
    for ((_, path) in walls.sortedBy { it.first }) {
        drawPath(path,wall)
        drawPath(path,edge,style=lines)
    }
    val cabinetColor = if (night) Color(0xFF877263) else Color(0xFFBE8C5D)
    for (f in furniture.sortedBy { frame.depth(Pt(it.fx() + it.fw()/2,it.fy() + it.fh()/2)) }) {
        val corners = rectCorners(f)
        val bottom = corners.map { frame.project(it) }
        val top = corners.map { frame.project(it,.62f) }
        for (i in corners.indices) {
            val j = (i+1) % corners.size
            if (bottom[i].x <= bottom[j].x) continue
            val side = face(listOf(bottom[i],bottom[j],top[j],top[i]))
            drawPath(side,cabinetColor)
            drawPath(side,Color.Black.copy(alpha=if (i % 2 == 0) .14f else .29f))
            drawPath(side,edge,style=lines)
        }
        val lid = face(top)
        drawPath(lid,cabinetColor)
        val active = target?.level == "furniture" && f.id == target.furniture
        drawPath(lid,if (active) accent else edge,style=if (active) Stroke(3.dp.toPx()) else lines)
    }
    if (target?.level == "point") {
        val spot = frame.project(target.point,if (target.furniture != null) .65f else .02f)
        val center = Offset(spot.x,spot.y)
        drawCircle(accent,9.dp.toPx(),center)
        drawCircle(Color.White,9.dp.toPx(),center,style=Stroke(3.dp.toPx()))
    }
}

/** 仅在本地 3D 引擎无法启动或进程被回收时接管画布，设备命令仍需走外层面板。 */
@Composable
internal fun PlanSceneSketch(
    plan: FloorPlanData, target: PlanAnchor?, devices: List<PlanDevice>, night: Boolean, locked: Boolean,
    pins: Boolean, roomId: Long?, selected: Long?, action: Pair<Int,String>, pick: (String,Long) -> Unit,
) {
    val rooms = remember(plan) {
        plan.rooms.mapNotNull { room ->
            parsePoly(room.geometry).takeIf { it.size >= 3 }?.let { room.id to it }
        }.toMap()
    }
    val bounds = remember(rooms) {
        if (rooms.isEmpty()) BBox(0f,0f,1f,1f) else polyBBox(rooms.values.flatten())
    }
    val furniture = remember(plan) { plan.furnitures.filter { it.placed() && it.roomId?.let(rooms::containsKey) == true } }
    val visible = if (target == null) devices else emptyList()
    val lit = remember(visible) { visible.filter { it.domain == "light" && it.lit }.mapNotNull { it.roomId }.toSet() }
    var orbit by remember(plan) { mutableStateOf(PlanSceneOrbit()) }
    var saved by remember(plan) { mutableStateOf<PlanSceneOrbit?>(null) }
    var lastAction by remember(plan) { mutableIntStateOf(action.first) }
    LaunchedEffect(target) {
        if (target != null) {
            if (saved == null) saved = orbit
            orbit = orbit.locate(target.point)
        } else {
            saved?.let { orbit = it }
            saved = null
        }
    }
    LaunchedEffect(action.first) {
        if (action.first != lastAction && !locked) orbit = orbit.applyAction(action.second)
        lastAction = action.first
    }
    val density = LocalDensity.current.density
    val currentPick by rememberUpdatedState(pick)
    val background = if (night) Color(0xFF182033) else Color(0xFFF0EDE3)
    BoxWithConstraints(Modifier.fillMaxSize().background(background)) {
        val frame = PlanSceneFrame(orbit,constraints.maxWidth.toFloat(),constraints.maxHeight.toFloat(),bounds,plan.scale,density)
        val currentFrame by rememberUpdatedState(frame)
        val interactive = !locked && visible.isNotEmpty()
        Canvas(Modifier.fillMaxSize()
            .semantics {
                contentDescription = "简化立体户型图"
                stateDescription = "水平 ${orbit.spin.roundToInt()} 度，俯角 ${orbit.elevation.roundToInt()} 度"
            }
            .pointerInput(locked,density) {
                if (!locked) detectTransformGestures { _, pan, scale, _ ->
                    orbit = if (scale == 1f) orbit.drag(pan.x / density,pan.y / density) else orbit.drag(0f,0f,scale)
                }
            }
            .pointerInput(rooms,interactive) {
                if (interactive) detectTapGestures { tap ->
                    val hit = rooms.entries.firstOrNull { (_, points) ->
                        containsPoint(points.map { currentFrame.project(it) },Pt(tap.x,tap.y))
                    }
                    if (hit != null) currentPick("room",hit.key)
                }
            }
        ) { drawCutaway(frame,rooms,furniture,target,lit,night,roomId) }
        visible.forEachIndexed { index, device ->
            if ((!pins && selected != device.id) || roomId != null && device.roomId != roomId) return@forEachIndexed
            val point = frame.marker(device,rooms) ?: return@forEachIndexed
            val badge = if (selected == device.id) Color(0xFF145F4D) else Color(0xD9232E30)
            key(device.id) {
                Box(Modifier.absoluteOffset {
                    IntOffset(point.x.roundToInt()-24.dp.roundToPx(),point.y.roundToInt()-24.dp.roundToPx())
                }.size(48.dp).clickable { currentPick("device",device.id) }
                    .semantics { contentDescription = "${device.name}，${device.caption}" },
                    contentAlignment=Alignment.Center) {
                    Box(Modifier.size(30.dp).background(badge,CircleShape),contentAlignment=Alignment.Center) {
                        Text((index+1).toString(),color=if (device.lit) Color(0xFFFFDC7D) else Color.White,fontSize=13.sp)
                    }
                }
            }
        }
    }
}
