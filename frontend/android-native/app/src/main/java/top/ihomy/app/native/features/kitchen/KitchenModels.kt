package top.ihomy.app.nativeclient.features.kitchen

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.math.BigDecimal
import java.util.Calendar

/** 厨房接口的宽松 JSON：忽略未知字段、容忍异常值。 */
internal val KitchenJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
}

// ---------- 字典（对齐 zh-CN 的 recipe_* 字典） ----------

internal val RECIPE_CATEGORIES = linkedMapOf(
    "HOT" to "热菜",
    "HARD" to "硬菜",
    "COLD" to "凉菜",
    "STAPLE" to "主食",
    "PORRIDGE" to "粥饮",
    "DESSERT" to "甜点",
)

internal val RECIPE_CUISINES = linkedMapOf(
    "CHUAN" to "川菜",
    "YUE" to "粤菜",
    "LU" to "鲁菜",
    "SU" to "苏菜",
    "ZHE" to "浙菜",
    "MIN" to "闽菜",
    "XIANG" to "湘菜",
    "HUI" to "徽菜",
    "OTHER" to "其他",
)

internal val RECIPE_FLAVORS = linkedMapOf(
    "SAVORY" to "咸鲜",
    "SPICY" to "麻辣",
    "SWEET_SOUR" to "酸甜",
    "LIGHT" to "清淡",
    "OTHER" to "其他",
)

internal val RECIPE_CUISINE_KEYS = RECIPE_CUISINES.keys.toList()
internal val RECIPE_CATEGORY_KEYS = RECIPE_CATEGORIES.keys.toList()
internal val RECIPE_FLAVOR_KEYS = RECIPE_FLAVORS.keys.toList()

internal fun recipeDictText(dict: Map<String, String>, key: String?): String {
    val k = key?.trim().orEmpty()
    if (k.isEmpty()) return ""
    return dict[k] ?: k
}

// ---------- 菜谱接口模型 ----------

@Serializable
internal data class RecipeBrief(
    val id: Long = 0,
    val name: String = "",
    val coverImage: String? = null,
    val cuisine: String? = null,
    val category: String? = null,
    val flavor: String? = null,
    val authorId: Long? = null,
    val authorName: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class RecipeGroup(
    val category: String = "HOT",
    val items: List<RecipeBrief> = emptyList(),
)

@Serializable
internal data class RecipeRecommend(
    val id: Long = 0,
    val name: String = "",
    val coverImage: String? = null,
    val category: String? = null,
    val reason: String? = null,
)

@Serializable
internal data class RecipeMenu(
    val groups: List<RecipeGroup> = emptyList(),
    val todayRecommend: List<RecipeRecommend> = emptyList(),
)

@Serializable
internal data class RecipeDetail(
    val id: Long = 0,
    val name: String = "",
    val coverImage: String? = null,
    val cuisine: String? = null,
    val category: String? = null,
    val flavor: String? = null,
    val description: String? = null,
    val ingredients: String? = null,
    val equipment: String? = null,
    val steps: String? = null,
    val authorId: Long? = null,
    val authorName: String? = null,
    val createdAt: String? = null,
)

internal fun RecipeDetail.canEditRecipe(userId: Long?, isOwner: Boolean): Boolean =
    userId != null && userId > 0 && (isOwner || authorId == userId)

@Serializable
internal data class RecipePayload(
    val name: String,
    val coverImage: String = "",
    val cuisine: String = "OTHER",
    val category: String = "HOT",
    val flavor: String = "",
    val description: String = "",
    val ingredients: String = "[]",
    val equipment: String = "[]",
    val steps: String = "[]",
    val stepVersion: Int = 2,
)

/** 菜谱内的素材项（JSON 字符串里 camelCase: name/quantity/unit）。 */
@Serializable
internal data class RecipeIngredient(
    val name: String = "",
    val quantity: String = "",
    val unit: String = "",
)

/** 菜谱内的设备项（JSON 字符串里 name）。 */
@Serializable
internal data class RecipeEquipment(
    val name: String = "",
)

internal val recipeHeats = linkedMapOf("LOW" to "小火", "MEDIUM" to "中火", "HIGH" to "大火", "OFF" to "关火")

/** 对齐 Web / iOS。用料是本步的独立用量，不随总量一起修改。 */
@Serializable
internal data class RecipeStep(
    val content: String = "",
    @SerialName("image_url") val imageUrl: String = "",
    @SerialName("video_url") val videoUrl: String = "",
    @SerialName("audio_url") val audioUrl: String = "",
    val heat: String = "",
    @SerialName("timer_seconds") val timerSeconds: Int = 0,
    val ingredients: List<RecipeIngredient> = emptyList(),
) {
    fun hasContent(): Boolean = content.isNotBlank() || imageUrl.isNotBlank() || videoUrl.isNotBlank() ||
        audioUrl.isNotBlank() || heat.isNotBlank() || timerSeconds > 0 || ingredients.isNotEmpty()
}

internal fun stepClock(seconds: Int): String {
    val text = listOf(seconds / 3600, seconds / 60 % 60, seconds % 60)
    return text.drop(if (seconds >= 3600) 0 else 1).joinToString(":") { it.toString().padStart(2, '0') }
}

internal fun stepTimeLeft(endMs: Long, nowMs: Long): Int =
    ((endMs - nowMs).coerceAtLeast(0L) + 999L).div(1000L).toInt()

private fun parseJsonObjects(raw: String?): List<JsonObject> {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty() || text == "null") return emptyList()
    return try {
        val element = KitchenJson.parseToJsonElement(text)
        val array = element as? JsonArray ?: return emptyList()
        array.mapNotNull { it as? JsonObject }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun JsonObject.textOf(key: String): String {
    val element = this[key] ?: return ""
    return when (element) {
        is JsonNull -> ""
        is JsonPrimitive -> element.contentOrNull ?: element.content ?: ""
        else -> element.toString()
    }
}

private fun JsonObject.asIngredient() =
    RecipeIngredient(name = textOf("name"), quantity = textOf("quantity"), unit = textOf("unit"))

internal fun parseRecipeIngredients(raw: String?): List<RecipeIngredient> =
    parseJsonObjects(raw).map { it.asIngredient() }

internal fun parseRecipeEquipment(raw: String?): List<RecipeEquipment> =
    parseJsonObjects(raw).map { obj -> RecipeEquipment(name = obj.textOf("name")) }

internal fun parseRecipeSteps(raw: String?): List<RecipeStep> =
    parseJsonObjects(raw).map { obj ->
        RecipeStep(
            content = obj.textOf("content"),
            imageUrl = obj.textOf("image_url"),
            videoUrl = obj.textOf("video_url"),
            audioUrl = obj.textOf("audio_url"),
            heat = obj.textOf("heat").takeIf { it in recipeHeats }.orEmpty(),
            timerSeconds = obj.textOf("timer_seconds").toIntOrNull()?.takeIf { it in 1..86399 } ?: 0,
            ingredients = (obj["ingredients"] as? JsonArray).orEmpty().mapNotNull {
                (it as? JsonObject)?.asIngredient()?.takeIf { item -> item.name.isNotBlank() }
            },
        )
    }

internal fun encodeRecipeIngredients(list: List<RecipeIngredient>): String =
    KitchenJson.encodeToString(list)

internal fun encodeRecipeEquipment(list: List<RecipeEquipment>): String =
    KitchenJson.encodeToString(list)

internal fun encodeRecipeSteps(list: List<RecipeStep>): String =
    KitchenJson.encodeToString(list)

// ---------- 食材（/item）接口模型 ----------

@Serializable
internal data class IngredientItem(
    val id: Long = 0,
    @SerialName("family_id") val familyId: Long? = null,
    @SerialName("created_by") val createdBy: Long? = null,
    val visibility: String? = null,
    val aliases: String? = null,
    val position: String? = null,
    val name: String = "",
    @SerialName("image_url") val imageUrl: String? = null,
    val quantity: JsonElement? = null,
    val unit: String? = null,
    val note: String? = null,
    @SerialName("stored_at") val storedAt: String? = null,
    @SerialName("shelf_life") val shelfLife: Int? = null,
    @SerialName("shelf_life_unit") val shelfLifeUnit: String? = null,
    @SerialName("furniture_id") val furnitureId: Long? = null,
    @SerialName("room_id") val roomId: Long? = null,
    @SerialName("house_id") val houseId: Long? = null,
    @SerialName("room_name") val roomName: String? = null,
    @SerialName("furniture_name") val furnitureName: String? = null,
    @SerialName("house_name") val houseName: String? = null,
)

internal fun IngredientItem.quantityValue(): Double? {
    val element = quantity ?: return null
    val primitive = element as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    return primitive.doubleOrNull ?: primitive.contentOrNull?.trim()?.toDoubleOrNull()
}

@Serializable
internal data class ItemHouse(
    val id: Long = 0,
    val name: String = "",
    val shared: Boolean = false,
)

@Serializable
internal data class ItemRoom(
    val id: Long = 0,
    val houseId: Long? = null,
    val name: String = "",
)

@Serializable
internal data class ItemFurniture(
    val id: Long = 0,
    val roomId: Long? = null,
    val name: String = "",
    val type: String? = null,
)

@Serializable
internal data class ItemPayload(
    val name: String,
    val aliases: String? = null,
    val position: String? = null,
    val imageUrl: String = "",
    val type: String = "INGREDIENT",
    val quantity: Double? = null,
    val unit: String = "",
    val furnitureId: Long? = null,
    val note: String = "",
    val storedAt: String? = null,
    val shelfLife: Int? = null,
    val shelfLifeUnit: String = "DAY",
)

@Serializable
internal data class TakePayload(val amount: Double)

// ---------- 食材保质期预警（对齐 Ingredient.vue 的 warnInfo） ----------

internal data class WarnInfo(val level: String, val text: String)

internal fun shelfTotalMs(shelfLife: Int?, shelfLifeUnit: String?): Double? {
    if (shelfLife == null || shelfLife <= 0) return null
    val unit = shelfLifeUnit?.takeIf { it.isNotBlank() } ?: "DAY"
    val factor = when (unit) {
        "HOUR" -> 3_600_000.0
        "MONTH" -> 30 * 86_400_000.0
        else -> 86_400_000.0
    }
    return shelfLife * factor
}

private fun parseStoredAtMillis(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    return try {
        val parser = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).apply {
            isLenient = false
        }
        parser.parse(text.replace('T', ' '))?.time
    } catch (_: Exception) {
        null
    }
}

private fun formatDateMillis(millis: Long): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = millis
    return "${cal.get(Calendar.YEAR)}-${pad2(cal.get(Calendar.MONTH) + 1)}-${pad2(cal.get(Calendar.DAY_OF_MONTH))}"
}

/**
 * 三档预警：红=已过期；黄=总时长≤3天或剩余≤10%；绿=健康。
 * 与 Web 一样，stored_at 按本地时间解析，shelf_life 为 null/≤0 时无预警。
 */
internal fun ingredientWarnInfo(item: IngredientItem, now: Long = System.currentTimeMillis()): WarnInfo? {
    val totalMs = shelfTotalMs(item.shelfLife, item.shelfLifeUnit) ?: return null
    val base = parseStoredAtMillis(item.storedAt) ?: return null
    val expiry = base + totalMs.toLong()
    val date = formatDateMillis(expiry)
    val remainingMs = expiry - now
    if (remainingMs < 0) {
        val days = kotlin.math.ceil((-remainingMs) / 86_400_000.0).toInt()
        val text = if (days >= 1) "已过期${days}天" else "已过期"
        return WarnInfo("red", "$text · 到期 $date")
    }
    val level = if (totalMs / 86_400_000.0 <= 3 || remainingMs <= totalMs * 0.1) "yellow" else "green"
    val days = kotlin.math.ceil(remainingMs / 86_400_000.0).toInt()
    return WarnInfo(level, "剩余${days}天 · 到期 $date")
}

// ---------- 通用数字/时间格式 ----------

internal fun pad2(n: Int): String = n.toString().padStart(2, '0')

internal fun nowDateTimeString(now: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = now
    return "${cal.get(Calendar.YEAR)}-${pad2(cal.get(Calendar.MONTH) + 1)}-${pad2(cal.get(Calendar.DAY_OF_MONTH))} " +
        "${pad2(cal.get(Calendar.HOUR_OF_DAY))}:${pad2(cal.get(Calendar.MINUTE))}:${pad2(cal.get(Calendar.SECOND))}"
}

/** 与 JS Number 展示对齐：5 → "5"，2.50 → "2.5"。 */
internal fun formatQty(value: Double?): String {
    if (value == null) return ""
    return try {
        BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    } catch (_: Exception) {
        value.toString()
    }
}

internal fun formatQty(value: JsonElement?): String {
    val primitive = value as? JsonPrimitive ?: return ""
    if (primitive is JsonNull) return ""
    return primitive.contentOrNull?.trim().orEmpty()
}

/** 只保留数字和一个小数点（数量/取出数量输入框用）。 */
internal fun filterDecimalInput(raw: String, decimals: Int = 2): String {
    val cleaned = raw.filter { it.isDigit() || it == '.' }
    val firstDot = cleaned.indexOf('.')
    if (firstDot < 0) return cleaned
    val intPart = cleaned.substring(0, firstDot)
    val rest = cleaned.substring(firstDot + 1).filter { it.isDigit() }
    return "$intPart.${rest.take(decimals)}"
}

internal fun parsePositiveDouble(raw: String): Double? {
    val v = raw.trim().toDoubleOrNull() ?: return null
    if (!v.isFinite()) return null
    return v
}
