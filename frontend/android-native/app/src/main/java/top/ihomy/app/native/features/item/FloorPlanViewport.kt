package top.ihomy.app.nativeclient.features.item

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 与 Web FloorPlanCanvas 的 fit 共用同一口径，只计已画出的房间、已摆放的家具和底图。 */
internal data class FloorPlanBounds(val box: BBox?, val drawnRooms: Int) {
    companion object {
        fun measure(rooms: List<Room>, furniture: List<Furniture>): FloorPlanBounds {
            var box: BBox? = null
            var count = 0
            rooms.forEach { room ->
                val poly = parsePoly(room.geometry)
                if (poly.size >= 3 && poly.all { it.x.isFinite() && it.y.isFinite() }) {
                    box = union(box, polyBBox(poly))
                    count++
                }
            }
            furniture.filter { it.placed() }.forEach { f ->
                box = union(box, BBox(f.fx(), f.fy(), f.fx() + f.fw(), f.fy() + f.fh()))
            }
            return FloorPlanBounds(box, count)
        }

        private fun union(a: BBox?, b: BBox): BBox = if (a == null) b else BBox(
            min(a.minX, b.minX), min(a.minY, b.minY), max(a.maxX, b.maxX), max(a.maxY, b.maxY),
        )
    }

    fun withImage(width: Int, height: Int, transform: ImageTransform): BBox? {
        if (width <= 0 || height <= 0) return box
        val (x, y, k) = transform
        return union(box, BBox(x, y, x + width * k, y + height * k))
    }
}

internal data class FloorPlanViewport(val k: Float, val tx: Float, val ty: Float) {
    companion object {
        fun fit(width: Int, height: Int, content: BBox?): FloorPlanViewport? {
            if (width <= 0 || height <= 0) return null
            val bounds = content ?: BBox(0f, 0f, 1000f, 700f)
            val w = bounds.w.takeIf { it > 0f } ?: 1000f
            val h = bounds.h.takeIf { it > 0f } ?: 700f
            val k = min(width / w, height / h) * .85f
            return FloorPlanViewport(k, (width - w * k) / 2f - bounds.minX * k, (height - h * k) / 2f - bounds.minY * k)
        }
    }

    fun isCentered(width: Int, height: Int, bounds: BBox?): Boolean {
        if (bounds == null || width <= 0 || height <= 0) return false
        val coverage = max(bounds.w * k / width, bounds.h * k / height)
        return coverage in 0.81f..0.89f &&
            abs(bounds.cx * k + tx - width / 2f) < width * .03f &&
            abs(bounds.cy * k + ty - height / 2f) < height * .03f
    }
}

/** A short-lived record per level. Coordinates cannot be reused after a resize or a change to the plan bounds. */
internal class FloorPlanViews {
    private data class Entry(
        val width: Int, val height: Int, val bounds: BBox?, val view: FloorPlanViewport,
    )
    private val saved = linkedMapOf<String, Entry>()

    fun save(key: String, width: Int, height: Int, bounds: BBox?, view: FloorPlanViewport) {
        if (width <= 0 || height <= 0 || !view.k.isFinite() || view.k <= 0 ||
            !view.tx.isFinite() || !view.ty.isFinite()) return
        saved.remove(key)
        if (saved.size >= 24) saved.remove(saved.keys.first())
        saved[key] = Entry(width, height, bounds, view)
    }

    // 初次进入可能先经历占位布局。一次未命中的测量不能吃掉随后真实尺寸所需的视口。
    fun lookup(key: String, width: Int, height: Int, bounds: BBox?): FloorPlanViewport? =
        saved[key]?.takeIf { it.width == width && it.height == height && it.bounds == bounds }?.view

    fun forget(key: String) {
        saved.remove(key)
    }
}
