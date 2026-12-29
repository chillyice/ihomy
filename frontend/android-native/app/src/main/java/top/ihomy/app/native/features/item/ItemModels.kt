package top.ihomy.app.nativeclient.features.item

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// ---------- 接口模型 ----------

@Serializable
data class House(
    val id: Long = 0,
    val familyId: Long? = null,
    val name: String = "",
    val address: String? = null,
    val floorPlans: String? = null,
    val sortOrder: Int? = null,
    val createdBy: Long? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val shared: Boolean = false,
    val ownerFamilyId: Long? = null,
    val ownerFamilyName: String? = null,
    val planVersion: Long? = null,
)

@Serializable
data class Room(
    val id: Long = 0,
    val familyId: Long? = null,
    val houseId: Long? = null,
    val name: String = "",
    val floor: Int = 1,
    val sortOrder: Int? = null,
    val note: String? = null,
    val geometry: String? = null,
    val design: String? = null,
    val createdBy: Long? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class Furniture(
    val id: Long = 0,
    val familyId: Long? = null,
    val roomId: Long? = null,
    val name: String = "",
    val type: String? = null,
    val x: Double? = null,
    val y: Double? = null,
    val w: Double? = null,
    val h: Double? = null,
    val rotation: Int? = null,
    val note: String? = null,
    val createdBy: Long? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

/** /item/floor-plan 返回的 items 元素(实体字段,驼峰)。 */
@Serializable
data class FloorItem(
    val id: Long = 0,
    val familyId: Long? = null,
    val furnitureId: Long? = null,
    val roomId: Long? = null,
    val name: String = "",
    val aliases: String? = null,
    val position: String? = null,
    val imageUrl: String? = null,
    val type: String? = null,
    val visibility: String? = null,
    val quantity: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val storedAt: String? = null,
    val shelfLife: Int? = null,
    val shelfLifeUnit: String? = null,
    val relX: Double? = null,
    val relY: Double? = null,
    val locationVersion: Long? = null,
    val markSource: String? = null,
    val createdBy: Long? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

/** /item/list 与 /item/ai/find 的 matches 元素(MyBatis Map,下划线字段)。 */
@Serializable
data class ItemRow(
    val id: Long = 0,
    @SerialName("family_id") val familyId: Long? = null,
    @SerialName("created_by") val createdBy: Long? = null,
    val name: String = "",
    val aliases: String = "",
    val position: String = "",
    @SerialName("image_url") val imageUrl: String? = null,
    val type: String = "OTHER",
    val visibility: String = "FAMILY",
    val quantity: Double? = null,
    val unit: String = "",
    val note: String = "",
    @SerialName("stored_at") val storedAt: String? = null,
    @SerialName("shelf_life") val shelfLife: Int? = null,
    @SerialName("shelf_life_unit") val shelfLifeUnit: String = "",
    @SerialName("rel_x") val relX: Double? = null,
    @SerialName("rel_y") val relY: Double? = null,
    @SerialName("item_room_id") val itemRoomId: Long? = null,
    @SerialName("room_id") val roomId: Long? = null,
    @SerialName("house_id") val houseId: Long? = null,
    @SerialName("room_name") val roomName: String? = null,
    val floor: Int? = null,
    @SerialName("furniture_id") val furnitureId: Long? = null,
    @SerialName("furniture_name") val furnitureName: String? = null,
    @SerialName("house_name") val houseName: String? = null,
    @SerialName("plan_version") val planVersion: Long? = null,
    @SerialName("location_version") val locationVersion: Long? = null,
    @SerialName("mark_source") val markSource: String? = null,
    @SerialName("location_level") val locationLevel: String? = null,
    @SerialName("can_map") val canMap: Int? = null,
    @SerialName("can_edit") val canEdit: Int? = null,
    @SerialName("check_anchor") val checkAnchor: Int? = null,
    @SerialName("check_mark") val checkMark: Boolean? = null,
    @SerialName("outside") val outside: Boolean? = null,
)

/** 对齐 ItemService.assertEditable0。亲友圈分享只读，跨家庭修改还需该房子的协作授权。 */
internal fun canModifyHouseItem(
    viewerId: Long?,
    viewerFamilyId: Long?,
    owner: Boolean,
    itemFamilyId: Long?,
    createdBy: Long?,
    visibility: String?,
    houseId: Long?,
    sharedHouseIds: Set<Long>,
): Boolean {
    if (viewerId == null || viewerId <= 0 || viewerFamilyId == null || itemFamilyId == null) return false
    val privateToAnotherMember = visibility == "PRIVATE" && createdBy != viewerId
    if (viewerFamilyId == itemFamilyId) return !privateToAnotherMember || owner
    return houseId != null && houseId in sharedHouseIds && !privateToAnotherMember
}

@Serializable
data class FloorPlanData(
    val houseId: Long = 0,
    val houseName: String? = null,
    val floor: Int = 1,
    val imageUrl: String? = null,
    val scale: Double = 100.0,
    val rooms: List<Room> = emptyList(),
    val furnitures: List<Furniture> = emptyList(),
    val items: List<FloorItem> = emptyList(),
    val planVersion: Long? = null,
    val capabilities: List<String> = emptyList(),
    val undo: PlanReceipt? = null,
)

@Serializable
data class HouseShare(
    val familyId: Long = 0,
    val familyName: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class AiFindResponse(
    val aiParsed: Boolean = false,
    val reply: String? = null,
    val keywords: List<String> = emptyList(),
    val matches: List<ItemRow> = emptyList(),
)

@Serializable
data class AiPutResponse(
    val requiresConfirmation: Boolean = false,
    val plan: PutDraft? = null,
    val matches: List<ItemRow> = emptyList(),
    val moved: Boolean = false,
    val itemId: Long? = null,
    val name: String? = null,
    val location: String? = null,
    val reply: String? = null,
)

// ---------- 请求体 ----------

@Serializable
data class HousePayload(
    val name: String? = null,
    val address: String? = null,
    val floorPlans: String? = null,
    val sortOrder: Int? = null,
)

@Serializable
data class FloorPlansPayload(val floorPlans: String)

@Serializable
data class HouseSharePayload(val familyIds: List<Long>)

@Serializable
data class RoomPayload(
    val houseId: Long? = null,
    val name: String? = null,
    val floor: Int? = null,
    val sortOrder: Int? = null,
    val note: String? = null,
    val geometry: String? = null,
)

@Serializable
data class RoomGeometryPayload(val geometry: String)

@Serializable
data class FurniturePayload(
    val roomId: Long? = null,
    val name: String? = null,
    val type: String? = null,
    val x: Double? = null,
    val y: Double? = null,
    val w: Double? = null,
    val h: Double? = null,
    val note: String? = null,
)

@Serializable
data class ItemPayload(
    val furnitureId: Long? = null,
    val roomId: Long? = null,
    val name: String = "",
    val aliases: String? = null,
    val position: String? = null,
    val imageUrl: String? = null,
    val type: String? = null,
    val visibility: String? = null,
    val quantity: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val storedAt: String? = null,
    val shelfLife: Int? = null,
    val shelfLifeUnit: String? = null,
    val relX: Double? = null,
    val relY: Double? = null,
)

@Serializable
data class ItemPlacePayload(val relX: Double, val relY: Double)

@Serializable
data class ItemBatchPayload(val ids: List<Long>, val furnitureId: Long? = null)

@Serializable
data class AiFindPayload(val query: String)

@Serializable
data class AiPutPayload(val text: String)

// ---------- 常量(与 Web FloorPlanPanel / schema 对齐) ----------

val ITEM_TYPES = listOf("KITCHENWARE", "INGREDIENT", "DAILY", "CLOTHES", "TOOL", "OTHER")

fun itemTypeLabel(type: String?): String = when (type) {
    "KITCHENWARE" -> "厨具"
    "INGREDIENT" -> "食材"
    "DAILY" -> "日化"
    "CLOTHES" -> "衣服"
    "TOOL" -> "工具"
    "OTHER" -> "其他"
    else -> "其他"
}

val FURNITURE_TYPES = listOf("衣柜", "床", "冰箱", "书桌", "沙发", "茶几", "柜子", "餐桌", "书架", "电视柜", "床头柜", "绿植", "单椅", "橱柜", "边柜", "地毯", "椅子", "其他")

data class FurnPreset(val type: String, val w: Float, val h: Float)

val FURN_PRESETS = listOf(
    FurnPreset("衣柜", 120f, 60f),
    FurnPreset("床", 150f, 200f),
    FurnPreset("书桌", 120f, 60f),
    FurnPreset("餐桌", 140f, 80f),
    FurnPreset("沙发", 180f, 90f),
    FurnPreset("茶几", 90f, 50f),
    FurnPreset("冰箱", 70f, 70f),
    FurnPreset("柜子", 80f, 40f),
    FurnPreset("电视柜", 180f, 40f),
    FurnPreset("书架", 90f, 35f),
    FurnPreset("床头柜", 45f, 42f),
    FurnPreset("绿植", 45f, 45f),
    FurnPreset("单椅", 80f, 75f),
    FurnPreset("橱柜", 180f, 60f),
    FurnPreset("边柜", 120f, 40f),
    FurnPreset("地毯", 180f, 240f),
    FurnPreset("椅子", 48f, 48f),
)

// ---------- 户型图 floorPlans JSON 辅助 ----------

@Serializable
data class ImageTransform(val x: Float = 0f, val y: Float = 0f, val k: Float = 1f)

@Serializable
data class RulerPoint(val x: Float = 0f, val y: Float = 0f)

@Serializable
data class PlanRuler(val id: String = "", val a: RulerPoint = RulerPoint(), val b: RulerPoint = RulerPoint())

private val planJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
private data class FloorLevelRaw(
    val imageUrl: String? = null,
    val scale: Double? = null,
    val opacity: Double? = null,
    val img: ImageTransform? = null,
    val rulers: List<PlanRuler> = emptyList(),
    val floorOrder: List<Int> = emptyList(),
)

fun parseFloorPlans(raw: String?): JsonObject {
    if (raw.isNullOrBlank()) return JsonObject(emptyMap())
    return try {
        Json.parseToJsonElement(raw) as? JsonObject ?: JsonObject(emptyMap())
    } catch (_: Exception) {
        JsonObject(emptyMap())
    }
}

fun floorLevel(root: JsonObject, floor: Int): JsonObject? = root[floor.toString()] as? JsonObject

fun floorLevelImage(root: JsonObject, floor: Int): String? =
    (floorLevel(root, floor)?.get("imageUrl") as? JsonPrimitive)?.contentOrNull

fun floorLevelScale(root: JsonObject, floor: Int): Double =
    (floorLevel(root, floor)?.get("scale") as? JsonPrimitive)?.doubleOrNull ?: 100.0

fun floorLevelOpacity(root: JsonObject, floor: Int): Float =
    ((floorLevel(root, floor)?.get("opacity") as? JsonPrimitive)?.doubleOrNull ?: 1.0).toFloat().coerceIn(0.1f, 1f)

fun floorLevelImageTransform(root: JsonObject, floor: Int): ImageTransform {
    val img = floorLevel(root, floor)?.get("img")?.let { el ->
        runCatching { planJson.decodeFromJsonElement(ImageTransform.serializer(), el) }.getOrNull()
    } ?: ImageTransform()
    return ImageTransform(
        x = img.x.takeIf { it.isFinite() } ?: 0f,
        y = img.y.takeIf { it.isFinite() } ?: 0f,
        k = (img.k.takeIf { it.isFinite() } ?: 1f).coerceIn(0.1f, 10f),
    )
}

fun floorLevelRulers(root: JsonObject, floor: Int): List<PlanRuler> {
    val arr = floorLevel(root, floor)?.get("rulers") as? JsonArray ?: return emptyList()
    return arr.mapNotNull { el ->
        runCatching { planJson.decodeFromJsonElement(PlanRuler.serializer(), el) }.getOrNull()
    }
}

fun floorOrder(root: JsonObject): List<Int> {
    val arr = root["floorOrder"] as? JsonArray ?: return emptyList()
    return arr.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
}

/** 写回某楼层配置:保留层内未知键与根级其他字段。 */
fun updateFloorLevel(raw: String?, floor: Int, mutate: (JsonObject) -> JsonObject): String {
    val root = parseFloorPlans(raw)
    val current = floorLevel(root, floor) ?: JsonObject(emptyMap())
    val next = mutate(current)
    val out = buildJsonObject {
        root.forEach { (k, v) -> if (k != floor.toString()) put(k, v) }
        put(floor.toString(), next)
    }
    return out.toString()
}

/** 更新/移除根级 floorOrder。 */
fun withFloorOrder(raw: String?, order: List<Int>?): String {
    val root = parseFloorPlans(raw)
    val out = buildJsonObject {
        root.forEach { (k, v) -> if (k != "floorOrder") put(k, v) }
        if (order != null && order.size > 1) {
            put("floorOrder", buildJsonArray { order.forEach { add(JsonPrimitive(it)) } })
        }
    }
    return out.toString()
}

fun floorPlansWithLevelImage(raw: String?, floor: Int, imageUrl: String): String =
    updateFloorLevel(raw, floor) { buildJsonObject { it.forEach { (k, v) -> put(k, v) }; put("imageUrl", imageUrl) } }

fun floorPlansWithScale(raw: String?, floor: Int, scale: Double): String =
    updateFloorLevel(raw, floor) { buildJsonObject { it.forEach { (k, v) -> put(k, v) }; put("scale", scale) } }

fun floorPlansWithOpacity(raw: String?, floor: Int, opacity: Float): String =
    updateFloorLevel(raw, floor) { buildJsonObject { it.forEach { (k, v) -> put(k, v) }; put("opacity", opacity.toDouble()) } }

fun floorPlansWithImageTransform(raw: String?, floor: Int, img: ImageTransform): String =
    updateFloorLevel(raw, floor) {
        buildJsonObject {
            it.forEach { (k, v) -> put(k, v) }
            put("img", buildJsonObject { put("x", img.x.toDouble()); put("y", img.y.toDouble()); put("k", img.k.toDouble()) })
        }
    }

fun floorPlansWithRulers(raw: String?, floor: Int, rulers: List<PlanRuler>): String =
    updateFloorLevel(raw, floor) {
        buildJsonObject {
            it.forEach { (k, v) -> if (!(rulers.isEmpty() && k == "rulers")) put(k, v) }
            if (rulers.isNotEmpty()) put("rulers", buildJsonArray {
                rulers.forEach { r ->
                    add(buildJsonObject {
                        put("id", r.id)
                        put("a", buildJsonObject { put("x", r.a.x.toDouble()); put("y", r.a.y.toDouble()) })
                        put("b", buildJsonObject { put("x", r.b.x.toDouble()); put("y", r.b.y.toDouble()) })
                    })
                }
            })
        }
    }

fun floorPlansAddEmptyFloor(raw: String?, floor: Int): String {
    val root = parseFloorPlans(raw)
    if (floorLevel(root, floor) != null) return root.toString()
    val out = buildJsonObject {
        root.forEach { (k, v) -> put(k, v) }
        put(floor.toString(), buildJsonObject { put("scale", 100) })
    }
    return out.toString()
}

fun floorPlansRenameFloor(raw: String?, oldFloor: Int, newFloor: Int): String {
    val root = parseFloorPlans(raw)
    val order = floorOrder(root)
    val out = buildJsonObject {
        root.forEach { (k, v) ->
            if (k == "floorOrder") return@forEach
            if (k == oldFloor.toString()) put(newFloor.toString(), v) else put(k, v)
        }
        if (order.isNotEmpty()) {
            put("floorOrder", buildJsonArray {
                order.forEach { add(JsonPrimitive(if (it == oldFloor) newFloor else it)) }
            })
        }
    }
    return out.toString()
}

fun floorPlansDeleteFloor(raw: String?, floor: Int): String {
    val root = parseFloorPlans(raw)
    val order = floorOrder(root).filter { it != floor }
    val out = buildJsonObject {
        root.forEach { (k, v) ->
            if (k == "floorOrder") return@forEach
            if (k != floor.toString()) put(k, v)
        }
        if (order.size > 1) put("floorOrder", buildJsonArray { order.forEach { add(JsonPrimitive(it)) } })
    }
    return out.toString()
}

/** 默认楼层:有 1 楼选 1 楼;否则选最高层;无楼层回 1。 */
fun pickDefaultFloor(raw: String?, extraFloors: List<Int> = emptyList()): Int {
    val set = mutableSetOf<Int>()
    parseFloorPlans(raw).keys.forEach { k -> if (k != "floorOrder") k.toIntOrNull()?.let { set.add(it) } }
    extraFloors.forEach { set.add(it) }
    if (set.contains(1)) return 1
    if (set.isNotEmpty()) return set.max()
    return 1
}

/** 楼层列表:floorPlans 键 ∪ 房间 floor ∪ 当前层,按 floorOrder 排序,余下按从高到低。 */
fun floorsOf(raw: String?, roomFloors: List<Int>, currentFloor: Int): List<Int> {
    val root = parseFloorPlans(raw)
    val set = mutableSetOf<Int>()
    set.addAll(roomFloors)
    root.keys.forEach { k -> if (k != "floorOrder") k.toIntOrNull()?.let { set.add(it) } }
    set.add(currentFloor)
    val order = floorOrder(root)
    return if (order.isNotEmpty()) {
        set.sortedWith { a, b ->
            val ai = order.indexOf(a)
            val bi = order.indexOf(b)
            when {
                ai != -1 && bi != -1 -> ai - bi
                ai != -1 -> -1
                bi != -1 -> 1
                else -> b - a
            }
        }
    } else {
        set.sortedDescending()
    }
}

// ---------- 几何工具(移植 utils/floorPlanGeom.js / floorPlanCanvasUtil.js) ----------

data class Pt(val x: Float, val y: Float)

data class BBox(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float) {
    val w: Float get() = maxX - minX
    val h: Float get() = maxY - minY
    val cx: Float get() = (minX + maxX) / 2f
    val cy: Float get() = (minY + maxY) / 2f
}

fun parsePoly(geometry: String?): List<Pt> {
    if (geometry.isNullOrBlank()) return emptyList()
    return try {
        val arr = Json.parseToJsonElement(geometry) as? JsonArray ?: return emptyList()
        arr.map { el ->
            val obj = el as? JsonObject ?: return emptyList()
            val x = (obj["x"] as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() } ?: return emptyList()
            val y = (obj["y"] as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() } ?: return emptyList()
            Pt(x, y)
        }
    } catch (_: Exception) {
        emptyList()
    }
}

fun polyToJson(poly: List<Pt>): String = buildJsonArray {
    poly.forEach { p ->
        add(buildJsonObject {
            put("x", p.x.toDouble())
            put("y", p.y.toDouble())
        })
    }
}.toString()

fun polyBBox(poly: List<Pt>): BBox {
    if (poly.isEmpty()) return BBox(0f, 0f, 0f, 0f)
    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    poly.forEach {
        if (it.x < minX) minX = it.x
        if (it.x > maxX) maxX = it.x
        if (it.y < minY) minY = it.y
        if (it.y > maxY) maxY = it.y
    }
    return BBox(minX, minY, maxX, maxY)
}

fun polyArea(poly: List<Pt>): Float {
    if (poly.size < 3) return 0f
    var sum = 0f
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[(i + 1) % poly.size]
        sum += a.x * b.y - b.x * a.y
    }
    return abs(sum) / 2f
}

fun samePt(p: Pt, q: Pt, eps: Float = 0.5f): Boolean = hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble()) < eps

fun pointInPoly(p: Pt, poly: List<Pt>): Boolean {
    if (poly.size < 3) return false
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val pi = poly[i]
        val pj = poly[j]
        if ((pi.y > p.y) != (pj.y > p.y) &&
            p.x < (pj.x - pi.x) * (p.y - pi.y) / (pj.y - pi.y) + pi.x
        ) {
            inside = !inside
        }
        j = i
    }
    return inside
}

fun onSegment(p: Pt, a: Pt, b: Pt): Boolean {
    val cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
    if (abs(cross) > 1e-9f) return false
    return p.x >= min(a.x, b.x) - 1e-9f && p.x <= max(a.x, b.x) + 1e-9f &&
        p.y >= min(a.y, b.y) - 1e-9f && p.y <= max(a.y, b.y) + 1e-9f
}

fun pointStrictlyInside(p: Pt, poly: List<Pt>): Boolean {
    for (i in poly.indices) {
        if (onSegment(p, poly[i], poly[(i + 1) % poly.size])) return false
    }
    return pointInPoly(p, poly)
}

fun segsIntersect(p1: Pt, p2: Pt, p3: Pt, p4: Pt): Boolean {
    fun d(a: Pt, b: Pt, c: Pt): Float = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
    val d1 = d(p3, p4, p1)
    val d2 = d(p3, p4, p2)
    val d3 = d(p1, p2, p3)
    val d4 = d(p1, p2, p4)
    return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) &&
        ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
}

data class ProjResult(val point: Pt, val dist: Float)

fun projectToSegment(p: Pt, a: Pt, b: Pt): ProjResult {
    val abx = b.x - a.x
    val aby = b.y - a.y
    val len2 = abx * abx + aby * aby
    var t = 0f
    if (len2 > 0f) t = ((p.x - a.x) * abx + (p.y - a.y) * aby) / len2
    t = t.coerceIn(0f, 1f)
    val point = Pt(a.x + t * abx, a.y + t * aby)
    return ProjResult(point, hypot((p.x - point.x).toDouble(), (p.y - point.y).toDouble()).toFloat())
}

data class BoundaryHit(
    val roomId: Long,
    val kind: String, // "vertex" | "edge"
    val index: Int,
    val point: Pt,
)

/** 边界吸附检测:顶点优先,再边投影;传入 cutId 时先优先裁剪房间。 */
fun detectBoundary(
    rooms: List<Room>,
    p: Pt,
    th: Float,
    cutId: Long? = null,
    polys: Map<Long, List<Pt>> = emptyMap(),
): BoundaryHit? {
    data class Cand(val room: Room, val kind: String, val index: Int, val point: Pt, val dist: Float)
    val vCands = mutableListOf<Cand>()
    val eCands = mutableListOf<Cand>()
    rooms.forEach { room ->
        val poly = polys[room.id] ?: parsePoly(room.geometry)
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val vd = hypot((p.x - a.x).toDouble(), (p.y - a.y).toDouble()).toFloat()
            if (vd < th) vCands.add(Cand(room, "vertex", i, a, vd))
            val proj = projectToSegment(p, a, b)
            if (proj.dist < th) eCands.add(Cand(room, "edge", i, proj.point, proj.dist))
        }
    }
    if (cutId != null) {
        val cv = vCands.filter { it.room.id == cutId }.minByOrNull { it.dist }
        if (cv != null) return BoundaryHit(cv.room.id, "vertex", cv.index, cv.point)
        val ce = eCands.filter { it.room.id == cutId }.minByOrNull { it.dist }
        if (ce != null) return BoundaryHit(ce.room.id, "edge", ce.index, ce.point)
    }
    val nearestEdge = eCands.minByOrNull { it.dist }
    fun pickPool(cands: List<Cand>): List<Cand> {
        if (cands.size < 2) return cands
        var pref = cands.filter { pointInPoly(p, polys[it.room.id] ?: parsePoly(it.room.geometry)) }
        if (pref.isEmpty() && nearestEdge != null) pref = cands.filter { it.room.id == nearestEdge.room.id }
        return pref.ifEmpty { cands }
    }
    if (vCands.isNotEmpty()) {
        val v = pickPool(vCands).minByOrNull { it.dist }!!
        return BoundaryHit(v.room.id, "vertex", v.index, v.point)
    }
    if (eCands.isNotEmpty()) {
        val e = pickPool(eCands).minByOrNull { it.dist }!!
        return BoundaryHit(e.room.id, "edge", e.index, e.point)
    }
    return null
}

fun cutSegmentValid(poly: List<Pt>, p1: Pt, p2: Pt): Boolean {
    if (samePt(p1, p2)) return false
    for (v in poly) {
        if (samePt(v, p1) || samePt(v, p2)) continue
        if (onSegment(v, p1, p2)) return false
    }
    for (i in poly.indices) {
        if (segsIntersect(p1, p2, poly[i], poly[(i + 1) % poly.size])) return false
    }
    return pointInPoly(Pt((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f), poly)
}

fun dedupSeq(pts: List<Pt>): List<Pt> {
    val out = mutableListOf<Pt>()
    for (p in pts) {
        if (out.isEmpty() || !samePt(out.last(), p)) out.add(p)
    }
    if (out.size > 1 && samePt(out.first(), out.last())) out.removeAt(out.lastIndex)
    return out
}

fun splitPoly(poly: List<Pt>, ia0: Int, pa0: Pt, ib0: Int, pb0: Pt): Pair<List<Pt>, List<Pt>> {
    var iA = ia0
    var iB = ib0
    var pA = pa0
    var pB = pb0
    if (iA > iB) {
        val ti = iA; iA = iB; iB = ti
        val tp = pA; pA = pB; pB = tp
    }
    val first = mutableListOf(pA)
    for (i in (iA + 1)..iB) first.add(poly[i])
    first.add(pB)
    val second = mutableListOf(pB)
    for (i in (iB + 1) until poly.size) second.add(poly[i])
    for (i in 0..iA) second.add(poly[i])
    second.add(pA)
    return dedupSeq(first) to dedupSeq(second)
}

fun cutPlanValid(poly: List<Pt>, iA: Int, pA: Pt, iB: Int, pB: Pt): Boolean {
    if (!cutSegmentValid(poly, pA, pB)) return false
    val (q1, q2) = splitPoly(poly, iA, pA, iB, pB)
    return q1.size >= 3 && q2.size >= 3
}

data class SegOverlap(val s: Pt, val t: Pt)

fun segOverlap(a1: Pt, a2: Pt, b1: Pt, b2: Pt): SegOverlap? {
    val ux = a2.x - a1.x
    val uy = a2.y - a1.y
    val len2 = ux * ux + uy * uy
    if (len2 < 1e-9f) return null
    val cross1 = abs(ux * (b1.y - a1.y) - uy * (b1.x - a1.x))
    val cross2 = abs(ux * (b2.y - a1.y) - uy * (b2.x - a1.x))
    if (cross1 > 2f || cross2 > 2f) return null
    val d1 = ((b1.x - a1.x) * ux + (b1.y - a1.y) * uy) / len2
    val d2 = ((b2.x - a1.x) * ux + (b2.y - a1.y) * uy) / len2
    val lo = max(0f, min(d1, d2))
    val hi = min(1f, max(d1, d2))
    if (hi - lo <= 1e-6f) return null
    val s = Pt(a1.x + ux * lo, a1.y + uy * lo)
    val t = Pt(a1.x + ux * hi, a1.y + uy * hi)
    if (hypot((t.x - s.x).toDouble(), (t.y - s.y).toDouble()) < 2.0) return null
    return SegOverlap(s, t)
}

private fun collinearBetween(p: Pt, a: Pt, b: Pt): Boolean {
    val ux = b.x - a.x
    val uy = b.y - a.y
    val len2 = ux * ux + uy * uy
    if (len2 < 1e-9f) return false
    val cross = abs(ux * (p.y - a.y) - uy * (p.x - a.x))
    if (cross / sqrt(len2) > 0.5f) return false
    val dot = (p.x - a.x) * ux + (p.y - a.y) * uy
    return dot > -1e-9f && dot < len2 + 1e-9f
}

private fun dropCollinear(pts: List<Pt>): List<Pt> {
    val out = pts.toMutableList()
    var changed = true
    while (changed && out.size > 3) {
        changed = false
        for (i in out.indices) {
            val prev = out[(i - 1 + out.size) % out.size]
            val next = out[(i + 1) % out.size]
            if (collinearBetween(out[i], prev, next)) {
                out.removeAt(i)
                changed = true
                break
            }
        }
    }
    return out
}

fun mergePolys(A: List<Pt>, B: List<Pt>): List<Pt>? {
    val n = A.size
    val m = B.size
    if (n < 3 || m < 3) return null
    for (i in 0 until n) {
        val a1 = A[i]
        val a2 = A[(i + 1) % n]
        for (j in 0 until m) {
            val b1 = B[j]
            val b2 = B[(j + 1) % m]
            val ov = segOverlap(a1, a2, b1, b2) ?: continue
            val pts = mutableListOf(ov.t)
            for (k in 0 until n) pts.add(A[(i + 1 + k) % n])
            pts.add(ov.s)
            for (k in 0 until m) pts.add(B[(j + 1 + k) % m])
            pts.add(ov.t)
            val out = mutableListOf<Pt>()
            for (p in pts) {
                if (out.isEmpty() || !samePt(out.last(), p)) out.add(p)
            }
            if (out.size > 1 && samePt(out.first(), out.last())) out.removeAt(out.lastIndex)
            return dropCollinear(out)
        }
    }
    return null
}

fun polysOverlap(pts: List<Pt>, others: List<Pair<Long, List<Pt>>>): Boolean {
    if (pts.size < 3) return false
    return others.any { (_, poly) ->
        poly.size >= 3 && (pts.any { pointStrictlyInside(it, poly) } || poly.any { pointStrictlyInside(it, pts) })
    }
}

fun rectCorners(f: Furniture): List<Pt> {
    val x = (f.x ?: 0.0).toFloat()
    val y = (f.y ?: 0.0).toFloat()
    val w = (f.w ?: 0.0).toFloat()
    val h = (f.h ?: 0.0).toFloat()
    return listOf(Pt(x, y), Pt(x + w, y), Pt(x + w, y + h), Pt(x, y + h))
}

/** 家具是否已摆放到画布(roomId 非空且坐标齐全)。 */
fun Furniture.placed(): Boolean =
    roomId != null && x?.isFinite() == true && y?.isFinite() == true &&
        w?.isFinite() == true && h?.isFinite() == true && w > 0 && h > 0

fun Furniture.fx(): Float = (x ?: 0.0).toFloat()
fun Furniture.fy(): Float = (y ?: 0.0).toFloat()
fun Furniture.fw(): Float = (w ?: 0.0).toFloat()
fun Furniture.fh(): Float = (h ?: 0.0).toFloat()

fun clamp(v: Float, lo: Float, hi: Float): Float = max(lo, min(hi, v))

fun fmtMeters(v: Float): String {
    val s = String.format(java.util.Locale.US, "%.3f", v)
    return s.trimEnd('0').trimEnd('.')
}

fun fmtArea(v: Float): String = String.format(java.util.Locale.US, "%.2f", v)
