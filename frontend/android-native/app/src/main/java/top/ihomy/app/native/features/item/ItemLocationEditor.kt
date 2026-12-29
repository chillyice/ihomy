package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.*
import top.ihomy.app.nativeclient.core.net.ApiError
import kotlin.math.*

/** 正 ID 代表家具，负 ID 代表房间。只有用户明确选了“暂无位置”才发送空归属。 */
internal data class ItemTarget(
    val room: Room?,
    val cabinet: Furniture?,
    val title: String,
    val familyId: Long?,
) {
    val key: Long? get() = cabinet?.id ?: room?.id?.let { -it }
    fun accepts(owner: Long?) = owner == null || familyId == null || owner == familyId
}

internal fun itemTargets(
    houses: List<House>, rooms: List<Room>, furniture: List<Furniture>, family: Long?,
): List<ItemTarget> {
    val buildings = houses.associateBy { it.id }
    val space = rooms.associateBy { it.id }
    fun target(room: Room?, f: Furniture?): ItemTarget {
        val house = buildings[room?.houseId]
        val caption = listOfNotNull(
            house?.name?.takeIf { it.isNotBlank() }, room?.let { "${it.floor}F" },
            room?.name ?: "家具库", f?.name,
        ).joinToString(" › ")
        return ItemTarget(room, f, caption, room?.familyId ?: house?.familyId ?: f?.familyId ?: family)
    }
    val options = listOf(ItemTarget(null, null, "暂无位置", family)) +
        rooms.map { target(it,null) } + furniture.mapNotNull { f ->
            val room = space[f.roomId]
            if (f.roomId != null && room == null) null else target(room, f)
        }
    val counts = options.groupingBy { it.title }.eachCount()
    return options.map { option ->
        val id = option.cabinet?.id ?: option.room?.id
        if (id == null || counts[option.title] == 1) option else option.copy(title = "${option.title} · #$id")
    }
}

private val quantityPattern = Regex("""(?:[0-9]+(?:\.[0-9]{0,2})?|\.[0-9]{1,2})""")

internal fun validItemQuantity(value: String): Boolean =
    value.isBlank() || (value.matches(quantityPattern) && value.toBigDecimal() < java.math.BigDecimal("100000000"))

internal fun itemQuantityText(value: Double?): String =
    value?.takeIf { it.isFinite() }?.let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }.orEmpty()

internal fun ItemFormSeed.sameAnchor(room: Long?, furniture: Long?) =
    furniture == furnitureId && (furniture != null || room == roomId)

// 保存之后再从服务器读取坐标。只记录原锚点上的手动标记，撤销不覆盖同次保存的备注、数量或权限。
internal fun FloorPlanData.follows(previous: FloorPlanData): Boolean =
    previous.houseId == houseId && previous.floor == floor && previous.planVersion != null &&
        planVersion == previous.planVersion + 1

private fun FloorItem.manualPoint(): Pair<Double, Double>? =
    if (markSource == "MANUAL" && relX != null && relY != null && relX in 0.0..1.0 && relY in 0.0..1.0) {
        relX to relY
    } else null

@ConsistentCopyVisibility
internal data class ItemPinStep private constructor(
    val itemId: Long,
    val cabinet: Long?,
    val room: Long?,
    val before: Pair<Double, Double>?,
    val after: Pair<Double, Double>?,
) {
    companion object {
        fun from(old: FloorPlanData, fresh: FloorPlanData, id: Long): ItemPinStep? {
            if (!fresh.follows(old)) return null
            val a = old.items.find { it.id == id } ?: return null
            val b = fresh.items.find { it.id == id } ?: return null
            if (a.locationVersion == null || b.locationVersion != a.locationVersion + 1 ||
                a.furnitureId != b.furnitureId || a.furnitureId == null && (a.roomId == null || a.roomId != b.roomId)
            ) return null
            val start = a.manualPoint()
            val end = b.manualPoint()
            if (start == end) return null
            return ItemPinStep(id, a.furnitureId, a.roomId, start, end)
        }
    }

    fun payload(plan: FloorPlanData, redo: Boolean): JsonObject? {
        val row = plan.items.find { it.id == itemId } ?: return null
        val version = row.locationVersion ?: return null
        if (row.furnitureId != cabinet || cabinet == null && row.roomId != room ||
            row.manualPoint() != (if (redo) before else after)
        ) return null
        val mark = if (redo) after else before
        val move = buildJsonObject {
            put("id", itemId)
            put("expectedLocationVersion", version)
            if (mark == null) put("markSource", "NONE")
            else {
                put("markSource", "MANUAL")
                put("relX", mark.first)
                put("relY", mark.second)
            }
        }
        return buildJsonObject { put("items", JsonArray(listOf(move))) }
    }
}

internal fun ItemFormSeed.patch(draft: ItemFormSeed): JsonObject = buildJsonObject {
    val creating = id == null
    if (!creating) put("expectedLocationVersion", locationVersion ?: itemError("缺少位置版本，请刷新"))
    val clear = mutableListOf<String>()
    fun field(key: String, old: String?, value: String?) {
        if (!creating && old.orEmpty() == value.orEmpty()) return
        if (!value.isNullOrBlank()) put(key, value.trim()) else if (!creating) clear.add(key)
    }
    field("name", name, draft.name)
    field("aliases", aliases, draft.aliases)
    field("position", position, draft.position)
    field("type", type, draft.type)
    field("note", note, draft.note)
    field("unit", unit, draft.unit)
    field("visibility", visibility, draft.visibility)
    field("imageUrl", imageUrl, draft.imageUrl)
    field("storedAt", storedAt?.replace("T", " "), draft.storedAt?.replace("T", " "))
    field("shelfLifeUnit", shelfLifeUnit, draft.shelfLifeUnit)
    if (creating || draft.quantity != quantity) {
        if (draft.quantity != null) put("quantity", draft.quantity) else if (!creating) clear.add("quantity")
    }
    if (creating || draft.shelfLife != shelfLife) {
        if (draft.shelfLife != null) put("shelfLife", draft.shelfLife) else if (!creating) clear.add("shelfLife")
    }
    if (clear.isNotEmpty()) put("clearFields", JsonArray(clear.map { JsonPrimitive(it) }))
    val moved = !sameAnchor(draft.roomId, draft.furnitureId)
    if (creating || moved) {
        put("replaceAnchor", true)
        if (draft.furnitureId != null) put("furnitureId", draft.furnitureId)
        else draft.roomId?.let { put("roomId", it) }
    }
    if (creating || moved || markSource != draft.markSource || relX != draft.relX || relY != draft.relY) {
        if (draft.markSource == "MANUAL" && draft.relX != null && draft.relY != null) {
            put("markSource", "MANUAL")
            put("relX", draft.relX)
            put("relY", draft.relY)
        } else put("markSource", "NONE")
    }
}

internal fun locationChange(row: ItemRow, room: Long?, cabinet: Long?, text: String? = null): JsonObject =
    buildJsonObject {
        put("id", row.id)
        put("expectedLocationVersion", row.locationVersion ?: itemError("请刷新物品位置"))
        if (row.furnitureId != cabinet || (cabinet == null && row.roomId != room)) {
            put("replaceAnchor", true)
            if (cabinet != null) put("furnitureId", cabinet) else room?.let { put("roomId", it) }
            put("markSource", "NONE")
        }
        if (text != null && text.trim() != row.position) {
            if (text.isBlank()) put("clearPosition", true) else put("position", text.trim())
        }
    }

internal fun relativePin(x: Double, y: Double, shape: List<Pt>, box: BBox): Pair<Double, Double>? {
    if (x !in 0.0..1.0 || y !in 0.0..1.0 || box.w <= 0f || box.h <= 0f) return null
    val rx = round(x*10000)/10000
    val ry = round(y*10000)/10000
    return (rx to ry).takeIf { containsPoint(shape, Pt(box.minX + rx.toFloat()*box.w, box.minY + ry.toFloat()*box.h)) }
}

@Composable
internal fun PinDialog(
    room: Room, cabinet: Furniture?, scale: Double, current: Pair<Double, Double>?,
    reference: Pair<Double, Double>?, onDismiss: () -> Unit, onSave: (Pair<Double, Double>) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = remember(room,cabinet) { if (cabinet != null) rectCorners(cabinet) else parsePoly(room.geometry) }
    val bounds = polyBBox(shape)
    val history = reference?.takeIf { it != (.5 to .5) && relativePin(it.first,it.second,shape,bounds) != null }
    var value by remember { mutableStateOf(current) }
    val pin = value
    val valid = pin?.let { relativePin(it.first,it.second,shape,bounds) }
    EpDialog(title = "标记位置 · ${cabinet?.name ?: room.name}", width = 430.dp, onDismiss = onDismiss, footer = {
        EpButton("取消", onClick = onDismiss, dialog = true)
        EpButton("使用标点", { valid?.let(onSave) }, enabled = valid != null, kind = EpButtonKind.Primary, dialog = true)
    }) {
        PlanNote("点按轮廓内的实际位置。上方和左侧边界均可标记。")
        Canvas(Modifier.fillMaxWidth().height(222.dp).pointerInput(shape) {
            detectTapGestures { point ->
                val k = min((size.width-36.dp.toPx())/bounds.w, (size.height-36.dp.toPx())/bounds.h)
                val rx = (point.x - size.width/2f)/(bounds.w*k) + .5
                val ry = (point.y - size.height/2f)/(bounds.h*k) + .5
                value = rx to ry
            }
        }) {
            val k = min((size.width-36.dp.toPx())/bounds.w, (size.height-36.dp.toPx())/bounds.h)
            val path = Path()
            shape.forEachIndexed { i,p ->
                val pt = center + Offset((p.x-bounds.cx)*k, (p.y-bounds.cy)*k)
                if (i == 0) path.moveTo(pt.x,pt.y) else path.lineTo(pt.x,pt.y)
            }
            path.close()
            drawPath(path, palette.brand.copy(alpha=.12f))
            drawPath(path, palette.brand, style = Stroke(2.dp.toPx()))
            val marker = pin ?: history
            if (marker != null) {
                val point = center + Offset((marker.first.toFloat()-.5f)*bounds.w*k, (marker.second.toFloat()-.5f)*bounds.h*k)
                val color = if (pin == null || valid != null) palette.brand else palette.danger
                drawCircle(palette.card, 10.dp.toPx(), point)
                drawCircle(color, 8.dp.toPx(), point, style = Stroke(2.dp.toPx()))
                if (pin != null) {
                    val arm = 14.dp.toPx()
                    drawLine(color, point - Offset(arm,0f), point + Offset(arm,0f), 1.5.dp.toPx())
                    drawLine(color, point - Offset(0f,arm), point + Offset(0f,arm), 1.5.dp.toPx())
                }
            }
        }
        if (pin == null && history != null) {
            PlanNote("空心圈是历史参考，请核对后确认。")
            EpButton("确认历史位置", { value = history })
        }
        when {
            pin == null -> PlanNote("暂未放置。可只记录文字位置。")
            valid == null -> PlanNote("位置超出轮廓，请重新点选。", true)
            else -> PlanNote("距左 ${fmtMeters((valid.first*bounds.w/scale).toFloat())} m · 距上 ${fmtMeters((valid.second*bounds.h/scale).toFloat())} m")
        }
        PlanOptions(listOf("左上角", "中心", "←", "↑", "↓", "→"), -1) { idx ->
            if (idx == 0) value = 0.0 to 0.0
            else if (idx == 1) value = .5 to .5
            else if (pin != null) {
                val dx = when (idx) { 2 -> -1; 5 -> 1; else -> 0 }
                val dy = when (idx) { 3 -> -1; 4 -> 1; else -> 0 }
                value = (pin.first + dx*scale/100/bounds.w).coerceIn(0.0,1.0) to
                    (pin.second + dy*scale/100/bounds.h).coerceIn(0.0,1.0)
            }
        }
    }
}

@Composable
internal fun RegistrationDialog(
    initial: String, houses: List<House>, rooms: List<Room>, furniture: List<Furniture>,
    onDismiss: () -> Unit, onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val commands = LocalItemCommands.current
    val expected = remember { commands.snapshot() }
    var text by remember { mutableStateOf(initial.take(200)) }
    var manual by remember { mutableStateOf<ItemFormSeed?>(null) }
    var preview by remember { mutableStateOf<AiPutResponse?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var create by remember { mutableStateOf(false) }
    var place by remember { mutableStateOf("") }
    var roomId by remember { mutableStateOf<Long?>(null) }
    var furnitureId by remember { mutableStateOf<Long?>(null) }
    var pick by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(false) }
    val family = env.session.currentUserSnapshot()?.familyId
    val choices = remember(houses,rooms,furniture,family) { itemTargets(houses,rooms,furniture,family) }
    val plan = preview?.plan
    val matches = preview?.matches.orEmpty().filter { it.canEdit == 1 }
    val target = rooms.firstOrNull { it.id == roomId }
    val chosen = matches.find { it.id == selected }
    val destination = choices.find { it.key == (furnitureId ?: roomId?.let { id -> -id }) }
    val allowed = choices.filter { it.accepts(chosen?.familyId) }
    val validTarget = picked && destination?.accepts(chosen?.familyId) == true
    manual?.let { draft ->
        ItemFormDialog(draft, houses, rooms, furniture, onDismiss = { manual = null }) {
            onSaved()
            onDismiss()
        }
        return
    }

    fun openForm() {
        manual = if (plan == null) ItemFormSeed(note = text)
        else ItemFormSeed(
            name = plan.name.orEmpty(), type = plan.type ?: "OTHER", aliases = plan.aliases, position = place,
            quantity = plan.quantity, unit = plan.unit, houseId = target?.houseId.takeIf { validTarget },
            roomId = roomId.takeIf { validTarget }, furnitureId = furnitureId.takeIf { validTarget },
        )
    }

    fun choose(row: ItemRow?) {
        val old = plan?.position?.takeIf { it.isNotBlank() } ?: chosen?.position.orEmpty()
        if (place == old) place = plan?.position?.takeIf { it.isNotBlank() } ?: row?.position.orEmpty()
        if (destination?.accepts(row?.familyId) != true) {
            picked = false
            roomId = null
            furnitureId = null
        }
        selected = row?.id
        create = row == null
    }
    if (pick) {
        ChoiceDialog("选择目标", allowed.map { it.key to it.title }, destination?.key, onDismiss = { pick = false }, onSelect = { key ->
            val next = allowed.first { it.key == key }
            furnitureId = next.cabinet?.id
            roomId = next.room?.id
            picked = true
        })
    }
    fun next() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (plan == null) {
                    val result = env.api.post<AiPutResponse,AiPutPayload>("/item/ai/put-preview", AiPutPayload(text.trim()))
                    if (!result.requiresConfirmation) itemError("请先升级服务")
                    val draft = result.plan ?: itemError("未能解析，请补充物品名称或位置")
                    preview = result
                    place = draft.position.orEmpty()
                    furnitureId = draft.furnitureId
                    roomId = furniture.find { it.id == draft.furnitureId }?.roomId ?: draft.roomId
                    val candidates = choices.filter { it.key != null && it.key == (draft.furnitureId ?: draft.roomId?.let { id -> -id }) }
                    val suggested = candidates.singleOrNull()
                    picked = suggested != null && choices.count {
                        if (suggested.cabinet != null) it.cabinet?.name == suggested.cabinet.name
                        else it.cabinet == null && it.room?.name == suggested.room?.name
                    } == 1
                    val one = result.matches.singleOrNull { it.canEdit == 1 }
                    selected = one?.id
                    if (place.isBlank()) place = one?.position.orEmpty()
                    create = result.matches.isEmpty()
                } else {
                    if (!picked || destination == null) itemError("请先选择目标")
                    if (!destination.accepts(chosen?.familyId)) itemError("请在同一家庭内选择位置")
                    if (create) {
                        openForm()
                        return@launch
                    }
                    val row = chosen ?: itemError("请选择要移动的物品")
                    commands.write("/item/locations", buildJsonObject {
                        put("items", JsonArray(listOf(locationChange(row,roomId,furnitureId,place))))
                    }, target?.houseId, expected = expected, sources = setOfNotNull(row.houseId))
                    onSaved()
                    onDismiss()
                }
            } catch (e: ApiError) { context.itemToast(e.userMessage) }
            finally { busy = false }
        }
    }
    EpDialog(title = if (plan == null) "说出物品和位置" else "确认位置", onDismiss = { if (!busy) onDismiss() }, width = 448.dp, footer = {
        EpButton("取消", onClick = onDismiss, dialog = true, enabled = !busy)
        EpButton(if (plan == null) "查看预览" else if (create) "核对新物品" else "确认移动", ::next,
            enabled = text.isNotBlank() && !busy && (plan == null || (chosen != null || create) && picked && destination?.accepts(chosen?.familyId) == true),
            kind = EpButtonKind.Primary, dialog = true, loading = busy)
    }) {
        EpInput(text, { if (!busy) { text = it.take(200); preview = null } }, placeholder = "把钥匙放入玄关柜", singleLine = false, maxLines = 4)
        if (plan == null) {
            EpButton("手动新增", onClick = ::openForm, enabled = !busy)
            PlanNote("先识别再确认。取消不会新增或移动物品。")
        } else {
            for (row in matches) {
                ChoiceChip(text = row.name + " · " + row.position + " " + row.pathLabel(),
                    selected = selected == row.id, onClick = { choose(row) })
            }
            ChoiceChip(text = "新增 · ${plan.name}", selected = create, onClick = { choose(null) })
            EpField("移至") { PickerField(if (validTarget) destination?.title.orEmpty() else "", "选择目标", { pick = true }) }
            if (!validTarget) PlanNote("请核对目标房间或家具。也可以选“暂无位置”，只记录文字。", true)
            EpField("位置说明") { EpInput(place, { place = it.take(50) }, placeholder = chosen?.position ?: "例如左侧第一格") }
            if (chosen != null) PlanNote("原位置 · ${chosen.pathLabel()} · ${chosen.position}\n切换房间或家具后需要重新标点。")
        }
    }
}
