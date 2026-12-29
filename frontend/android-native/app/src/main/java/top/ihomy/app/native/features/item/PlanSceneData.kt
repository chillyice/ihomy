package top.ihomy.app.nativeclient.features.item

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class PlanDevice(
    val id: Long,
    val anchorVersion: Long,
    val name: String,
    val domain: String,
    val roomId: Long? = null,
    val houseId: Long? = null,
    val room: String? = null,
    val state: String? = null,
    val stateMicros: Long? = null,
    val unit: String? = null,
    val x: Double? = null, val y: Double? = null, val height: Double? = null,
    val available: Boolean = false, val controllable: Boolean = false, val review: Boolean = false,
    val attributes: JsonObject = JsonObject(emptyMap()),
) {
    val lit get() = available && state in setOf("on","playing","paused","idle","heat","cool","auto","dry","heat_cool","fan_only","open","opening")
    val power get() = when (domain) {
        "cover" -> if (lit) "close_cover" else "open_cover"
        else -> if (lit) "turn_off" else "turn_on"
    }
    fun number(key: String) = (attributes[key] as? JsonPrimitive)?.doubleOrNull
    fun modes(key: String) = (attributes[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    val caption: String get() {
        if (!available) return "不可用"
        if (domain == "cover") number("current_position")?.let { return "开合 ${it.toInt()}%" }
        if (domain == "light" && lit) number("brightness")?.let { return "亮度 ${(it * 100 / 255 + .5).toInt()}%" }
        val value = when (state) {
            "on" -> "已开启"
            "off" -> "已关闭"
            "playing" -> "播放中"
            "paused" -> "已暂停"
            "cool" -> "制冷"
            "heat" -> "制热"
            "dry" -> "除湿"
            "auto" -> "自动"
            "open" -> "已打开"
            "closed" -> "已合上"
            "opening" -> "正在打开"
            "closing" -> "正在合上"
            else -> (state ?: "未知") + unit.orEmpty()
        }
        return if (domain == "climate" && number("temperature") != null)
            "$value · ${number("temperature")}${unit ?: "°C"}" else value
    }
}

@Serializable
internal data class PlanScene(val id: Long, val name: String, val ids: List<Long>, val anchorVersions: Map<String,Long>)

/** 确认页保存本次选区和挂点版本。设备重绑后不可沿用旧的受影响清单。 */
internal data class PlanDeviceAction(
    val rows: List<PlanDevice>,
    val scene: PlanScene? = null,
    val turnOn: Boolean = false,
) {
    val title get() = scene?.name ?: if (turnOn) "全部开灯" else "全部关灯"

    fun valid(snap: PlanDevices): Boolean {
        if (rows.isEmpty() || !snap.online || !snap.control) return false
        if (scene != null && (scene !in snap.scenes || rows.map { it.id }.toSet() != scene.ids.toSet())) return false
        return rows.all { old ->
            snap.devices.any {
                it.id == old.id && it.anchorVersion == old.anchorVersion && it.available &&
                    if (scene == null) it.domain == "light" && it.controllable
                    else it.anchorVersion == scene.anchorVersions[it.id.toString()]
            }
        }
    }
}

@Serializable
internal data class PlanDevices(
    val link: String = "connecting", val stamp: String? = null, val planVersion: Long? = null,
    val manage: Boolean = false, val control: Boolean = false,
    val devices: List<PlanDevice> = emptyList(), val choices: List<PlanDevice> = emptyList(),
    val scenes: List<PlanScene> = emptyList(),
) {
    val online get() = link == "live" || link == "poll"

    fun preservingNewer(old: PlanDevices) = copy(devices = devices.map { d ->
        val prev = old.devices.find { it.id == d.id && it.anchorVersion == d.anchorVersion }
        if (prev != null && (prev.stateMicros ?: 0) > (d.stateMicros ?: 0) && d.available)
            d.copy(attributes = prev.attributes, state = prev.state, stateMicros = prev.stateMicros)
        else d
    })
}

/** 将模型投影为离线画布的数据。ID 传十进制字符串，物品、房名、网络配置和 HA 实体名不进入 webview。 */
internal fun FloorPlanData.sceneGeometry(): String = buildJsonObject {
    put("scale", scale)
    put("floor", floor)
    put("rooms", buildJsonArray {
        for (r in rooms) add(buildJsonObject {
            put("id", r.id.toString())
            put("geometry", r.geometry)
            put("design", r.design)
        })
    })
    put("furnitures", buildJsonArray {
        for (f in furnitures) if (f.placed()) add(buildJsonObject {
            put("id", f.id.toString())
            put("roomId", f.roomId?.toString())
            put("type", f.type)
            put("x", f.x); put("y", f.y); put("w", f.w); put("h", f.h)
            put("rotation", f.rotation ?: 0)
        })
    })
}.toString()

internal data class PlanSceneItem(val item: FloorItem, val path: String)

internal fun FloorPlanData.sceneItems(keyword: String): List<PlanSceneItem> {
    val term = keyword.trim()
    val storage = furnitures.associateBy { it.id }
    val space = rooms.associateBy { it.id }
    return items.mapNotNull { item ->
        val cabinet = storage[item.furnitureId]
        val room = space[cabinet?.roomId ?: item.roomId]
        val path = listOfNotNull(houseName, "${floor}F", room?.name, cabinet?.name, item.position)
            .filter { it.isNotBlank() }.joinToString(" › ")
        if (term.isEmpty() || listOfNotNull(item.name, item.aliases, path).any { it.contains(term, ignoreCase = true) })
            PlanSceneItem(item, path) else null
    }.sortedWith(compareBy<PlanSceneItem> { !it.item.name.equals(term, ignoreCase = true) }.thenBy { it.item.id })
}

internal fun sceneState(
    devices: List<PlanDevice>, spot: PlanAnchor?, night: Boolean, pins: Boolean = false,
    focus: Long? = null, room: Long? = null, locked: Boolean = false,
): String = buildJsonObject {
    put("night", night)
    put("locked", locked)
    if (spot == null && devices.isNotEmpty()) {
        put("pins", pins)
        put("focus", focus?.takeIf { id -> devices.any { it.id == id } }?.toString())
        put("room", room?.takeIf { id -> devices.any { it.roomId == id } }?.toString())
    }
    if (spot != null) put("spot", buildJsonObject {
        put("x", spot.point.x); put("y", spot.point.y)
        put("level", spot.level)
        put("roomId", spot.room.toString())
        put("furnitureId", spot.furniture?.toString())
    })
    put("devices", buildJsonArray {
        if (spot == null) for (d in devices) add(buildJsonObject {
            put("id", d.id.toString()); put("roomId", d.roomId?.toString())
            put("x", d.x); put("y", d.y); put("height", d.height)
            put("domain", d.domain); put("state", d.state); put("available", d.available)
            put("attributes", JsonObject(d.attributes.filterKeys {
                it in setOf("current_position","brightness","color_temp_kelvin","rgb_color")
            }))
        })
    })
}.toString()

internal fun FloorPlanData.sceneRequest(extra: JsonObjectBuilder.() -> Unit) = buildJsonObject {
    put("houseId", houseId)
    put("floor", floor)
    put("expectedPlanVersion", planVersion ?: 0)
    extra()
}
