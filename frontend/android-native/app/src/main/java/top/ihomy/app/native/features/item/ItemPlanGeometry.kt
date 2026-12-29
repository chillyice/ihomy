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

/** 包围框随朝向交换宽深，柜内手动点由服务端按原始局部坐标投影。 */
internal fun turnFurniture(f: Furniture): Furniture {
    if (!f.placed()) return f
    val dx = (requireNotNull(f.w) - requireNotNull(f.h)) / 2.0
    return f.copy(x = requireNotNull(f.x) + dx, y = requireNotNull(f.y) - dx,
        w = f.h, h = f.w, rotation = ((f.rotation ?: 0) + 90) % 360)
}

internal data class WallPlacement(val box: Furniture, val distance: Float, val side: String)

/** 两个轴各取最近且能放下完整外框的墙面。凹口另一侧的墙不能作为吸附目标。 */
internal fun nearbyFurnitureWalls(f: Furniture, poly: List<Pt>): List<WallPlacement> {
    if (!f.placed() || poly.size < 3) return emptyList()
    var horizontal: WallPlacement? = null
    var vertical: WallPlacement? = null
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        if (abs(a.x-b.x) < .001f && max(a.y,b.y) > f.fy() && min(a.y,b.y) < f.fy()+f.fh()) {
            for (x in listOf(a.x, a.x-f.fw())) {
                val gap = abs(f.fx()-x)
                if (gap >= (horizontal?.distance ?: Float.POSITIVE_INFINITY)) continue
                val next = f.copy(x=x.toDouble())
                if (fitFurniture(next, poly)) horizontal = WallPlacement(next, gap, if (x==a.x) "左" else "右")
            }
        }
        if (abs(a.y-b.y) < .001f && max(a.x,b.x) > f.fx() && min(a.x,b.x) < f.fx()+f.fw()) {
            for (y in listOf(a.y, a.y-f.fh())) {
                val gap = abs(f.fy()-y)
                if (gap >= (vertical?.distance ?: Float.POSITIVE_INFINITY)) continue
                val next = f.copy(y=y.toDouble())
                if (fitFurniture(next, poly)) vertical = WallPlacement(next, gap, if (y==a.y) "上" else "下")
            }
        }
    }
    return listOfNotNull(horizontal, vertical).sortedBy { it.distance }
}

internal fun nearestFurnitureWall(f: Furniture, poly: List<Pt>): WallPlacement? =
    nearbyFurnitureWalls(f, poly).firstOrNull()

internal fun furnitureOverlaps(f: Furniture, others: List<Furniture>): List<Furniture> {
    if (!f.placed() || f.type == "地毯") return emptyList()
    return others.filter { o ->
        o.id != f.id && o.roomId == f.roomId && o.type != "地毯" && o.placed() &&
            min(o.fx()+o.fw(),f.fx()+f.fw()) - max(o.fx(),f.fx()) > .001f &&
            min(o.fy()+o.fh(),f.fy()+f.fh()) - max(o.fy(),f.fy()) > .001f
    }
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

internal data class PlanGap(val neighbor: Long, val width: Float, val band: List<Pt>)
internal data class PlanSnapOffset(val delta: Pt, val vertex: Pt, val target: Pt)

/** 只在按下时寻找共用的墙段。斜墙沿法线测距，沿切线滑动不扩大间距。 */
internal class PlanRoomMove(val room: Long, outlines: Map<Long, List<Pt>>) {
    private data class Contact(
        val id: Long, val a: Pt, val u: Pt, val n: Pt, val length: Float,
        val start: Float, val end: Float,
    )
    val original = outlines[room].orEmpty()
    private val neighbors = outlines.filterKeys { it != room }
    private val vertices = neighbors.values.flatten()
    private val contacts: List<Contact> = buildList {
        val sign = kotlin.math.sign(signedPlanArea(original)).toFloat()
        for ((id, p) in neighbors) {
            val side = sign * kotlin.math.sign(signedPlanArea(p)).toFloat()
            for (i in original.indices) {
                val a = original[i]
                val b = original[(i+1) % original.size]
                val length = hypot(b.x-a.x,b.y-a.y)
                if (length <= .001f) continue
                val u = Pt((b.x-a.x)/length, (b.y-a.y)/length)
                for (j in p.indices) {
                    val c = p[j]
                    val d = p[(j+1) % p.size]
                    if (((d.x-c.x)*u.x+(d.y-c.y)*u.y)*side >= 0 || segOverlap(a,b,c,d) == null) continue
                    val s = (c.x-a.x)*u.x + (c.y-a.y)*u.y
                    val t = (d.x-a.x)*u.x + (d.y-a.y)*u.y
                    add(Contact(id, a, u, Pt(-sign*u.y,sign*u.x), length, min(s,t), max(s,t)))
                }
            }
        }
    }
    var snap: PlanSnapOffset? = null
        private set

    fun offset(raw: Pt, radius: Float): Pt {
        if (radius > 0) snap?.delta?.let {
            if (hypot(raw.x-it.x,raw.y-it.y) <= radius*1.5f) return it
        }
        snap = null
        if (radius <= 0) return raw
        var distance = radius
        for (p in original) for (other in vertices) {
            val dx = other.x-p.x
            val dy = other.y-p.y
            val next = hypot(raw.x-dx,raw.y-dy)
            if (next < distance) {
                distance = next
                snap = PlanSnapOffset(Pt(dx,dy),p,other)
            }
        }
        return snap?.delta ?: raw
    }
    fun gaps(delta: Pt): List<PlanGap> = contacts.mapNotNull { edge ->
        val (id,a,u,n,length,start,end) = edge
        val width = delta.x*n.x + delta.y*n.y
        if (width <= .001f) return@mapNotNull null
        val tangent = delta.x*u.x + delta.y*u.y
        val lo = max(tangent,start)
        val hi = min(tangent+length,end)
        if (hi-lo <= .001f) return@mapNotNull null
        fun point(t: Float, depth: Float) = Pt(a.x+t*u.x+depth*n.x, a.y+t*u.y+depth*n.y)
        PlanGap(id,width,listOf(point(lo,0f),point(hi,0f),point(hi,width),point(lo,width)))
    }
}

internal data class PlanChange(
    val changes: Map<Long, List<Pt>>,
    val review: Set<Long>,
    val overlaps: Set<Long>,
    val valid: Boolean,
)

// Only the common part of a longer wall follows the source. Keep the two outside segments in place.
private fun sharedSections(before: List<Pt>, after: List<Pt>, other: List<Pt>): List<Pt>? {
    if (before.size != after.size) return null
    val pins = mutableMapOf<Int, Pt>()
    val slots = mutableMapOf<Int, List<Pt>>()
    fun pin(i: Int, point: Pt): Boolean {
        val existing = pins[i]
        if (existing != null && !samePt(existing, point, .001f)) return false
        pins[i] = point
        return true
    }
    fun distance(a: Pt, b: Pt) = hypot(a.x-b.x, a.y-b.y)
    for (i in before.indices) {
        val j = (i+1) % before.size
        val a = before[i]; val b = before[j]; val u = after[i]; val v = after[j]
        fun normal(p: Pt) = (b.x-a.x)*(p.y-a.y)-(b.y-a.y)*(p.x-a.x)
        if (abs(normal(u))+abs(normal(v)) < .000001f) continue
        fun project(p: Pt): Pt {
            val t = distance(p,a)/distance(a,b)
            return Pt(u.x+(v.x-u.x)*t,u.y+(v.y-u.y)*t)
        }
        for (k in other.indices) {
            val l = (k+1)%other.size
            val c = other[k]; val d = other[l]
            val segment = segOverlap(a,b,c,d) ?: continue
            if (k in slots) return null
            val (left,right) = if (distance(segment.s,c) < distance(segment.t,c)) segment.s to segment.t else segment.t to segment.s
            val start = project(left); val end = project(right)
            val added = mutableListOf<Pt>()
            if (samePt(left,c,.001f)) {
                if (!pin(k,start)) return null
            } else if (!samePt(left,start,.001f)) added.addAll(listOf(left,start))
            if (samePt(right,d,.001f)) {
                if (!pin(l,end)) return null
            } else if (!samePt(right,end,.001f)) added.addAll(listOf(end,right))
            slots[k] = added
        }
    }
    return other.flatMapIndexed { i,p -> listOf(pins[i] ?: p) + slots[i].orEmpty() }
}

/** 分段墙只有在核对联动选项时才计算相邻房间的新轮廓。 */
internal fun planChange(
    originals: Map<Long, List<Pt>>, room: Long, after: List<Pt>, isolated: Boolean = false,
    dragging: Boolean = false, normalOnly: Boolean = false, connectSections: Boolean = false,
): PlanChange {
    val before = originals[room] ?: return PlanChange(emptyMap(), emptySet(), emptySet(), false)
    val review = mutableSetOf<Long>()
    val partial = mutableSetOf<Long>()
    val changes = linkedMapOf(room to after)
    val pending = mutableMapOf<Long, MutableMap<Int, Pt>>()
    fun equal(a: Pt, b: Pt) = samePt(a, b, .001f)
    fun moved(i: Int) = before.size != after.size || before[i] != after[i]
    for (i in before.indices) {
        val j = (i + 1) % before.size
        if (!moved(i) && !moved(j)) continue
        val a = before[i]
        val b = before[j]
        if (normalOnly && before.size == after.size &&
            abs((b.x-a.x)*(after[i].y-a.y)-(b.y-a.y)*(after[i].x-a.x)) < .000001f) continue
        val matches = mutableListOf<Triple<Long, Int, Int>>()
        for ((id, p) in originals) {
            if (id == room) continue
            for (k in p.indices) {
                val l = (k + 1) % p.size
                when {
                    equal(a, p[k]) && equal(b, p[l]) -> matches.add(Triple(id, k, l))
                    equal(a, p[l]) && equal(b, p[k]) -> matches.add(Triple(id, l, k))
                    segOverlap(a, b, p[k], p[l]) != null -> {
                        partial.add(id)
                        review.add(id)
                    }
                }
            }
        }
        if (isolated || before.size != after.size || matches.size > 1) review.addAll(matches.map { it.first })
        else matches.firstOrNull()?.let { (id, x, y) ->
            val links = pending.getOrPut(id) { mutableMapOf() }
            fun link(k: Int, index: Int) {
                if (!moved(index)) return
                val point = after[index]
                val prior = links[k] ?: originals.getValue(id)[k]
                links[k] = when {
                    !normalOnly -> point
                    a.x == b.x -> Pt(point.x, prior.y)
                    else -> Pt(prior.x,point.y)
                }
            }
            link(x,i)
            link(y,j)
        }
    }
    for ((id, links) in pending) if (id !in review) {
        changes[id] = originals.getValue(id).mapIndexed { i, p -> links[i] ?: p }
    }
    if (connectSections && !isolated && !dragging && before.size == after.size) {
        for (id in partial) {
            val shape = originals.getValue(id)
            val next = sharedSections(before, after, shape)
                ?: return PlanChange(changes, review, emptySet(), false)
            if (next != shape) changes[id] = next
        }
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

private val captionOffsets = (-4..4).flatMap { x ->
    (-4..4).map { y -> x * .115f to y * .115f }
}.sortedBy { (x, y) -> x*x + y*y }

internal fun fitCaption(name: String, available: Float, font: Float): String {
    val capacity = (available / font).toInt()
    if (capacity < 1) return ""
    if (name.codePointCount(0, name.length) <= capacity) return name
    return if (capacity < 2) "" else name.take(name.offsetByCodePoints(0, capacity - 1)) + "…"
}

internal data class PlanAnchor(val point: Pt, val level: String, val room: Long, val furniture: Long? = null) {
    val precision: String get() = when (level) {
        "point" -> "手动标点"
        "room" -> "定位到房间"
        "furniture" -> "定位到家具"
        else -> "暂无可用位置"
    }
}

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
