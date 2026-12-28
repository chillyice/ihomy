package top.ihomy.app.nativeclient.features.item

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlin.math.*

internal fun planMetres(value: String, centimetres: Boolean = false): Float? {
    val input = value.trim().replace(',', '.').replace('。', '.')
    if (!Regex("""\d+(\.\d{1,3})?""").matches(input)) return null
    return input.toFloatOrNull()?.let { if (centimetres) it / 100f else it }?.takeIf { it > 0 && it <= 1000 && it.isFinite() }
}

internal fun roomTemplate(w: Float, h: Float, cutW: Float = 0f, cutH: Float = 0f, corner: String = "NE"): List<Pt> {
    if (!listOf(w, h, cutW, cutH).all { it.isFinite() && it >= 0 } ||
        cutW >= w || cutH >= h || (cutW == 0f) != (cutH == 0f)
    ) return emptyList()
    if (cutW == 0f) return listOf(Pt(0f, 0f), Pt(w, 0f), Pt(w, h), Pt(0f, h))
    return listOf(Pt(0f, 0f), Pt(w - cutW, 0f), Pt(w - cutW, cutH), Pt(w, cutH), Pt(w, h), Pt(0f, h)).map {
        Pt(if (corner.endsWith('W')) w - it.x else it.x, if (corner.startsWith('S')) h - it.y else it.y)
    }
}

internal fun containsPoint(poly: List<Pt>, p: Pt): Boolean = poly.size >= 3 &&
    (pointInPoly(p, poly) || poly.indices.any { onSegment(p, poly[it], poly[(it + 1) % poly.size]) })

internal fun signedPlanArea(poly: List<Pt>): Double = poly.indices.sumOf {
    val a = poly[it]
    val b = poly[(it + 1) % poly.size]
    a.x.toDouble() * b.y - a.y.toDouble() * b.x
} / 2.0

/** Returns the index of the invalid wall. Straight intermediate points remain editable. */
internal fun badWall(poly: List<Pt>, closed: Boolean): Int? {
    val n = poly.size
    val count = if (closed) n else n - 1
    for (i in 0 until count) {
        val a = poly[i]
        val b = poly[(i + 1) % n]
        if (!a.x.isFinite() || !a.y.isFinite() || !b.x.isFinite() || !b.y.isFinite() || samePt(a, b, .01f)) return i
        if (closed || i > 0) {
            val p = poly[(i + n - 1) % n]
            if (onSegment(b, p, a) || onSegment(p, a, b)) return i
        }
        for (j in 0 until i - 1) {
            if (closed && i == n - 1 && j == 0) continue
            val c = poly[j]
            val d = poly[j + 1]
            if (segsIntersect(a, b, c, d) || onSegment(a, c, d) || onSegment(b, c, d) ||
                onSegment(c, a, b) || onSegment(d, a, b)
            ) return i
        }
    }
    return if (closed && (n < 3 || abs(signedPlanArea(poly)) <= .01)) max(0, n - 1) else null
}

internal fun fitFurniture(f: Furniture, poly: List<Pt>): Boolean {
    if (!f.placed() || poly.size < 3) return false
    val corners = rectCorners(f)
    return corners.indices.all { i ->
        val a = corners[i]
        val b = corners[(i + 1) % 4]
        if (!containsPoint(poly, a)) return@all false
        if (poly.indices.any { segsIntersect(a, b, poly[it], poly[(it + 1) % poly.size]) }) return@all false
        val stops = (listOf(a, b) + poly.filter { onSegment(it, a, b) }).sortedBy { abs(it.x - a.x) + abs(it.y - a.y) }
        stops.zipWithNext().all { (u, v) -> containsPoint(poly, Pt((u.x + v.x) / 2f, (u.y + v.y) / 2f)) }
    }
}

internal fun placementRooms(rooms: List<Room>, center: Pt): List<Room> =
    rooms.filter { containsPoint(parsePoly(it.geometry), center) }

internal fun furnitureDimensions(
    furniture: Furniture?, type: String?, sourceScale: Double, scale: Double,
): Pair<Float, Float> {
    val preset = FURN_PRESETS.firstOrNull { it.type == (type ?: furniture?.type) }
    // 移回库时服务端按 100 px/m 保留尺寸。已摆放的家具从原楼层的标尺换算。
    val base = if (furniture?.placed() == true && sourceScale > 0) sourceScale else 100.0
    val width = furniture?.w?.takeIf { it > 0 }?.div(base) ?: (preset?.w ?: 80f) / 100.0
    val depth = furniture?.h?.takeIf { it > 0 }?.div(base) ?: (preset?.h ?: 40f) / 100.0
    return (width * scale).toFloat() to (depth * scale).toFloat()
}

internal data class WallPlacement(val box: Furniture, val distance: Float)

internal fun nearestFurnitureWall(f: Furniture, poly: List<Pt>): WallPlacement? {
    if (!f.placed() || poly.size < 3) return null
    var best: WallPlacement? = null
    fun consider(box: Furniture, distance: Float) {
        if (distance < (best?.distance ?: Float.POSITIVE_INFINITY) && fitFurniture(box, poly)) {
            best = WallPlacement(box, distance)
        }
    }
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        if (abs(a.x-b.x) < .001f && max(a.y,b.y) > f.fy() && min(a.y,b.y) < f.fy()+f.fh()) {
            for (x in listOf(a.x, a.x-f.fw())) consider(f.copy(x = x.toDouble()), abs(f.fx()-x))
        }
        if (abs(a.y-b.y) < .001f && max(a.x,b.x) > f.fx() && min(a.x,b.x) < f.fx()+f.fw()) {
            for (y in listOf(a.y, a.y-f.fh())) consider(f.copy(y = y.toDouble()), abs(f.fy()-y))
        }
    }
    return best
}

internal fun resizeWall(poly: List<Pt>, index: Int, pixels: Float, fixedEnd: Boolean = false): List<Pt> {
    val n = poly.size
    if (n < 3 || pixels <= 0 || !pixels.isFinite() || index !in poly.indices) return emptyList()
    val from = if (fixedEnd) (index + 1) % n else index
    val to = if (fixedEnd) index else (index + 1) % n
    val a = poly[from]
    val b = poly[to]
    val len = hypot(a.x - b.x, a.y - b.y)
    if (len < .01f) return emptyList()
    val rectangle = n == 4 && poly.indices.all {
        val p = poly[it]
        val u = poly[(it + 3) % n]
        val v = poly[(it + 1) % n]
        abs((p.x-u.x)*(p.x-v.x)+(p.y-u.y)*(p.y-v.y)) <=
            1e-6f * hypot(p.x-u.x, p.y-u.y) * hypot(p.x-v.x, p.y-v.y)
    }
    val follow = if (fixedEnd) (index + n - 1) % n else (index + 2) % n
    val change = pixels / len - 1f
    return poly.mapIndexed { i, p ->
        if (i == to || (rectangle && i == follow)) Pt(p.x + (b.x-a.x)*change, p.y + (b.y-a.y)*change) else p
    }
}

internal fun moveCorner(points: List<Pt>, i: Int, to: Pt, rightAngle: Boolean = true): List<Pt> {
    if (i !in points.indices || points.size < 3) return points
    val current = points[i]
    val next = (i + 1) % points.size
    val prev = (i + points.size - 1) % points.size
    val a = points[prev]
    val b = points[next]
    val vertical = abs(current.x - a.x) < .001f && abs(current.y - b.y) < .001f
    val horizontal = abs(current.y - a.y) < .001f && abs(current.x - b.x) < .001f
    return points.toMutableList().apply {
        this[i] = to
        if (rightAngle && (vertical || horizontal)) {
            this[prev] = if (vertical) Pt(to.x, a.y) else Pt(a.x, to.y)
            this[next] = if (vertical) Pt(b.x, to.y) else Pt(to.x, b.y)
        }
    }
}

internal fun segmentVector(length: Float, angle: Double): Pt {
    val r = Math.toRadians(angle)
    return Pt((cos(r) * length).toFloat(), (sin(r) * length).toFloat())
}

internal data class PlanChange(
    val changes: Map<Long, List<Pt>>,
    val review: Set<Long>,
    val overlaps: Set<Long>,
    val valid: Boolean,
)

/** Only a whole matched edge links rooms. A point or partial edge cannot choose a neighbour. */
internal fun planChange(
    originals: Map<Long, List<Pt>>, room: Long, after: List<Pt>, isolated: Boolean = false,
    dragging: Boolean = false,
): PlanChange {
    val before = originals[room] ?: return PlanChange(emptyMap(), emptySet(), emptySet(), false)
    val review = mutableSetOf<Long>()
    val changes = linkedMapOf(room to after)
    val pending = mutableMapOf<Long, MutableMap<Int, Int>>()
    fun equal(a: Pt, b: Pt) = samePt(a, b, .001f)
    fun moved(i: Int) = before.size != after.size || before[i] != after[i]
    for (i in before.indices) {
        val j = (i + 1) % before.size
        if (!moved(i) && !moved(j)) continue
        val a = before[i]
        val b = before[j]
        val matches = mutableListOf<Triple<Long, Int, Int>>()
        for ((id, p) in originals) {
            if (id == room) continue
            for (k in p.indices) {
                val l = (k + 1) % p.size
                when {
                    equal(a, p[k]) && equal(b, p[l]) -> matches.add(Triple(id, k, l))
                    equal(a, p[l]) && equal(b, p[k]) -> matches.add(Triple(id, l, k))
                    segOverlap(a, b, p[k], p[l]) != null -> review.add(id)
                }
            }
        }
        if (isolated || before.size != after.size || matches.size > 1) review.addAll(matches.map { it.first })
        else matches.firstOrNull()?.let { (id, x, y) ->
            val links = pending.getOrPut(id) { mutableMapOf() }
            if (moved(i)) links[x] = i
            if (moved(j)) links[y] = j
        }
    }
    for ((id, links) in pending) if (id !in review) {
        changes[id] = originals.getValue(id).mapIndexed { i, p -> links[i]?.let { after[it] } ?: p }
    }
    if (changes.size > 2) review.addAll(changes.keys - room)
    if (dragging) return PlanChange(changes, review, emptySet(), true)
    val valid = changes.all { (id, p) ->
        badWall(p, true) == null && signedPlanArea(p) * signedPlanArea(originals.getValue(id)) > 0
    }
    val overlaps = mutableSetOf<Long>()
    if (valid) for ((id, p) in changes) for ((other, old) in originals) {
        val q = changes[other] ?: old
        if (id != other && interiorOverlap(p, q)) overlaps.add(other)
    }
    return PlanChange(changes, review, overlaps, valid)
}

internal fun interiorOverlap(a: List<Pt>, b: List<Pt>): Boolean {
    if (a.size < 3 || b.size < 3) return false
    val left = polyBBox(a)
    val right = polyBBox(b)
    if (left.maxX <= right.minX || right.maxX <= left.minX ||
        left.maxY <= right.minY || right.maxY <= left.minY
    ) return false
    fun crosses(p: List<Pt>, q: List<Pt>): Boolean {
        val direction = if (signedPlanArea(p) > 0) 1f else -1f
        return p.indices.any { i ->
            val u = p[i]
            val v = p[(i+1) % p.size]
            val d = max(.01f, hypot(u.x-v.x, u.y-v.y))
            val inner = Pt((u.x+v.x)/2f+(u.y-v.y)*direction*.002f/d, (u.y+v.y)/2f+(v.x-u.x)*direction*.002f/d)
            pointStrictlyInside(u, q) || pointStrictlyInside(inner, q) ||
                q.indices.any { j -> segsIntersect(u, v, q[j], q[(j+1) % q.size]) }
        }
    }
    return crosses(a, b) || crosses(b, a)
}

/** 以屏幕字号反推文字占用的画布矩形，避开凹口、墙边和家具。优先保留房间名。 */
internal fun captionPoint(poly: List<Pt>, blocks: List<Furniture>, w: Float, h: Float): Pt? {
    if (poly.size < 3 || !(w > 0 && h > 0)) return null
    val b = polyBBox(poly)
    if (w > b.w || h > b.h) return null
    for ((dx, dy) in captionOffsets) {
        val x = b.cx + dx * (b.w - w)
        val y = b.cy + dy * (b.h - h)
        val l = x - w / 2f
        val t = y - h / 2f
        val r = l + w
        val bottom = t + h
        if (blocks.any { it.fx() < r && it.fx() + it.fw() > l && it.fy() < bottom && it.fy() + it.fh() > t }) continue
        val rect = listOf(Pt(l, t), Pt(r, t), Pt(r, bottom), Pt(l, bottom))
        if (rect.any { !containsPoint(poly, it) }) continue
        if (poly.indices.any { i ->
                val u = poly[i]
                val v = poly[(i + 1) % poly.size]
                u.x > l && u.x < r && u.y > t && u.y < bottom ||
                    rect.indices.any { j -> segsIntersect(u, v, rect[j], rect[(j + 1) % 4]) }
            }) continue
        if (containsPoint(poly, Pt(x, y))) return Pt(x, y)
    }
    return null
}

private val captionOffsets = (-2..2).flatMap { x ->
    (-2..2).map { y -> x * .22f to y * .22f }
}.sortedBy { (x, y) -> x*x + y*y }

internal fun fitCaption(name: String, available: Float, font: Float): String {
    val capacity = (available / font).toInt()
    if (capacity < 1) return ""
    if (name.codePointCount(0, name.length) <= capacity) return name
    return if (capacity < 2) "" else name.take(name.offsetByCodePoints(0, capacity - 1)) + "…"
}

internal data class PlanAnchor(val point: Pt, val level: String, val room: Long, val furniture: Long? = null)

internal fun itemAnchor(item: FloorItem, furniture: List<Furniture>, rooms: List<Room>): PlanAnchor? {
    val f = item.furnitureId?.let { id -> furniture.firstOrNull { it.id == id } ?: return null }
    val rid = if (f != null) f.roomId else item.roomId
    val room = rooms.firstOrNull { it.id == rid } ?: return null
    return itemAnchor(item, f, room, parsePoly(room.geometry))
}

internal fun itemAnchor(item: FloorItem, f: Furniture?, room: Room, poly: List<Pt>): PlanAnchor? {
    if (poly.size < 3) return null
    val cabinet = f?.takeIf { fitFurniture(it, poly) }
    val box = if (cabinet == null) polyBBox(poly) else polyBBox(rectCorners(cabinet))
    val x = item.relX
    val y = item.relY
    if ((f == null || cabinet != null) && item.markSource == "MANUAL" && x != null && y != null &&
        x in 0.0..1.0 && y in 0.0..1.0
    ) {
        val p = Pt(box.minX + x.toFloat() * box.w, box.minY + y.toFloat() * box.h)
        if (containsPoint(poly, p)) return PlanAnchor(p, "point", room.id, cabinet?.id)
    }
    val centre = Pt(box.cx, box.cy)
    if (cabinet != null) return PlanAnchor(centre, "furniture", room.id, cabinet.id)
    return PlanAnchor(roomFocusPoint(poly), "room", room.id)
}

/** 在凹多边形内部取最长水平截线的中点，避免用墙角代替房间。 */
internal fun roomFocusPoint(poly: List<Pt>): Pt {
    val box = polyBBox(poly)
    val centre = Pt(box.cx, box.cy)
    if (pointStrictlyInside(centre, poly)) return centre
    val rows = poly.map { it.y }.distinct().sorted()
    var best = -1f
    var focus = poly.first()
    for (j in 1 until rows.size) {
        val y = (rows[j-1] + rows[j]) / 2f
        val cuts = poly.indices.mapNotNull { i ->
            val a = poly[i]
            val b = poly[(i+1) % poly.size]
            if ((a.y > y) == (b.y > y)) null
            else a.x + (b.x-a.x) * (y-a.y) / (b.y-a.y)
        }.sorted()
        for (i in 1 until cuts.size step 2) {
            val width = cuts[i]-cuts[i-1]
            if (width > best) {
                best = width
                focus = Pt((cuts[i]+cuts[i-1])/2f, y)
            }
        }
    }
    return focus
}

/** 在家具外沿安排行内标题。柜子比整个视口还大时退回到图钉附近。 */
internal fun pinTitleY(
    pin: Float, top: Float?, bottom: Float?, gap: Float, font: Float, height: Float,
): Float {
    val margin = font * .7f + gap * .25f
    val above = min(pin - gap - font * .5f, (top ?: pin) - margin)
    val below = max(pin + gap + font * .5f, (bottom ?: pin) + margin)
    return when {
        above >= margin && pin - above < height * .38f -> above
        below <= height - margin && below - pin < height * .38f -> below
        pin >= height * .5f -> pin - gap - font * .5f
        else -> pin + gap + font * .5f
    }
}

/** 家具名可挪到上沿或下沿，找不到空行时由结果卡提供完整名称。 */
internal fun cabinetCaptionY(height: Float, font: Float, pins: List<Float>, radius: Float): Float? {
    val pad = font * .7f
    if (height < 2 * pad) return null
    if (pins.isEmpty()) return height / 2f
    return listOf(height / 2f, pad, height - pad).firstOrNull { y ->
        pins.none { abs(y - it) < radius + pad }
    }
}

internal data class PlanPin(val item: FloorItem, val point: Pt)

/** 仅聚合同一家具的相邻标点。用首点画数量，绝不改写任何物品的坐标。 */
internal fun nearbyPins(pins: List<PlanPin>, radius: Float): List<List<PlanPin>> {
    val groups = mutableListOf<MutableList<PlanPin>>()
    for (pin in pins.sortedBy { it.item.id }) {
        val group = if (pin.item.furnitureId == null) null else groups.firstOrNull {
            val ref = it.first()
            ref.item.furnitureId == pin.item.furnitureId &&
                hypot(pin.point.x-ref.point.x, pin.point.y-ref.point.y) < radius
        }
        if (group == null) groups.add(mutableListOf(pin)) else group.add(pin)
    }
    return groups
}

internal fun roomIntersections(outlines: Map<Long, List<Pt>>): Set<Long> {
    val ids = outlines.keys.toList()
    return buildSet {
        for (i in ids.indices) for (j in i+1 until ids.size) {
            if (interiorOverlap(outlines.getValue(ids[i]), outlines.getValue(ids[j]))) {
                add(ids[i])
                add(ids[j])
            }
        }
    }
}

internal fun ItemRow.tidyReasons(unplaced: Set<Long>, writable: Set<Long>): List<String> = buildList {
    if (id !in writable) return@buildList
    if (furnitureId == null && roomId == null) add("无归属")
    if (furnitureId in unplaced) add("家具未摆放")
    if (checkMark == true) add("标点待核对")
    if (outside == true) add("家具越界")
    if (checkAnchor == 1) add("归属待核对")
}

internal fun ItemRow.onMap(): Boolean =
    canMap == 1 && locationLevel in setOf("room", "furniture", "point") && houseId != null && floor != null

internal fun ItemRow.locationLabel() = when (locationLevel) {
    "point" -> "准确标点"
    "furniture" -> "定位到家具"
    "room" -> "定位到房间"
    else -> "文字位置"
}

internal fun ItemRow.pathLabel() =
    listOfNotNull(houseName, floor?.let { "${it}F" }, roomName, furnitureName).filter { it.isNotBlank() }.joinToString(" › ")

internal class RoomSketch {
    var poly by androidx.compose.runtime.mutableStateOf<List<Pt>>(emptyList())
    var redo by androidx.compose.runtime.mutableStateOf<List<Pt>>(emptyList())
    var first by androidx.compose.runtime.mutableStateOf<Pt?>(null)
    var snap by androidx.compose.runtime.mutableStateOf(true)
    var invalid by androidx.compose.runtime.mutableStateOf<Int?>(null)
    val dirty get() = poly.isNotEmpty() || first != null || redo.isNotEmpty()
    fun clear() {
        poly = emptyList()
        redo = emptyList()
        first = null
        invalid = null
    }
    fun add(p: Pt) {
        poly = poly + p
        invalid = badWall(poly, false)
        redo = emptyList()
    }
    fun step(forward: Boolean) {
        if (forward && redo.isNotEmpty()) {
            poly = poly + redo.last()
            redo = redo.dropLast(1)
        } else if (!forward && poly.isNotEmpty()) {
            redo = redo + poly.last()
            poly = poly.dropLast(1)
        } else if (!forward && first != null) first = null
        invalid = badWall(poly, false)
    }
}
