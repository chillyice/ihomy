package top.ihomy.app.nativeclient.features.item

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.config.AppConfig
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.core.design.AudiencePicker
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.VisibilityPickerButton
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.needsAudience
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.UUID

internal fun Context.itemToast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

private fun itemErrorText(e: Exception, fallback: String): String =
    (e as? ApiError)?.userMessage?.takeIf { it.isNotBlank() } ?: fallback

// ---------- 通用选择器 ----------

@Composable
fun PickerField(
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val inputBg = palette.card
    val borderColor = palette.border
    val focus = LocalFocusManager.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, borderColor, shape)
            .epClickable { focus.clearFocus(); onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = value.ifBlank { placeholder },
            color = if (value.isBlank()) palette.text3 else palette.text,
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onClear != null && value.isNotBlank()) {
            Text(
                text = "✕",
                color = palette.text3,
                fontSize = 11.sp,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .epClickable { onClear() },
            )
        }
        Text(
            text = "▾",
            color = palette.text3,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
fun ChoiceDialog(
    title: String,
    options: List<Pair<Long?, String>>,
    selected: Long?,
    onDismiss: () -> Unit,
    onSelect: (Long?) -> Unit,
    allowClear: Boolean = false,
    clearLabel: String = "留空（移出家具）",
) {
    val palette = LocalPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = options.filter { it.second.contains(query.trim(), ignoreCase = true) }
    EpDialog(title = title, onDismiss = onDismiss, width = 360.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (options.size > 6) {
                EpInput(query, { query = it }, placeholder = "输入名称筛选", clearable = true)
                if (filtered.isEmpty()) PlanNote("没有匹配项")
            }
            // 长列表单独滚动，换筛选词时从头显示，避免软键盘和列表挤走筛选框。
            val density = LocalDensity.current
            val keyboard = with(density) { WindowInsets.ime.getBottom(density).toDp() }
            val viewport = LocalConfiguration.current.screenHeightDp.dp - keyboard
            val listHeight = (viewport * .82f - 164.dp).coerceIn(108.dp, 520.dp)
            val choices = if (allowClear) listOf(null to clearLabel) + filtered else filtered
            key(query.trim()) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = listHeight)) {
                    items(choices) { (id, label) ->
                        val active = id == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.leafWash else Color.Transparent)
                                .epClickable { onSelect(id); onDismiss() }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                color = if (active) palette.leafInk else palette.text,
                                fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (active) Text(text = "✓", color = palette.leafInk, fontSize = 14.sp)
                        }
                    }
                }
            }
            if (options.isEmpty() && !allowClear) {
                Text(
                    text = "暂无可选项",
                    color = palette.text2,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
}

// ---------- 房子 ----------

@Composable
fun HouseEditDialog(house: House?, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = LocalItemCommands.current
    var name by remember(house?.id) { mutableStateOf(house?.name.orEmpty()) }
    var address by remember(house?.id) { mutableStateOf(house?.address.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    EpDialog(
        title = if (house != null) "编辑房子" else "添加房子",
        onDismiss = { if (!saving) onDismiss() },
        width = 420.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, enabled = !saving, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "确定",
                onClick = {
                    if (saving) return@EpButton
                    if (name.isBlank()) {
                        context.itemToast("请填写房子名")
                        return@EpButton
                    }
                    saving = true
                    scope.launch {
                        try {
                            val body = HousePayload(
                                name = name.trim(),
                                address = address.trim().ifBlank { null },
                            )
                            if (house != null) {
                                commands.write("/item/house/${house.id}", body.itemFields(), house.id)
                            } else {
                                commands.write("/item/house", body.itemFields(), method = "CREATE")
                            }
                            context.itemToast("操作成功")
                            onSaved()
                            onDismiss()
                        } catch (e: Exception) {
                            context.itemToast(itemErrorText(e, "保存失败"))
                        } finally {
                            saving = false
                        }
                    }
                },
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
            )
        },
    ) {
        EpField("房子") {
            EpInput(value = name, onValueChange = { name = it }, placeholder = "如：自住房/度假屋")
        }
        EpField("地址") {
            EpInput(value = address, onValueChange = { address = it }, placeholder = "如：幸福路 88 号")
        }
    }
}

// ---------- 房间 ----------

@Composable
fun RoomEditDialog(
    room: Room?,
    houses: List<House>,
    presetHouseId: Long? = null,
    presetName: String = "",
    presetFloor: Int? = null,
    presetNote: String = "",
    presetGeometry: String? = null,
    unplaced: List<Room> = emptyList(),
    planScale: Double = 100.0,
    onDrawn: (Long) -> Unit = {},
    onDismiss: () -> Unit,
    onSaved: (Int) -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = LocalItemCommands.current
    val geometry = presetGeometry
    var original by remember(room, geometry) { mutableStateOf(room) }
    val expected = remember { commands.snapshot() }
    var houseId by remember(room?.id, presetHouseId) {
        mutableStateOf(room?.houseId ?: presetHouseId ?: houses.firstOrNull()?.id)
    }
    var name by remember(room?.id, presetName) { mutableStateOf(room?.name ?: presetName) }
    var floorText by remember(room?.id, presetFloor) { mutableStateOf((room?.floor ?: presetFloor ?: 1).toString()) }
    var note by remember(room?.id, presetNote) { mutableStateOf(room?.note ?: presetNote) }
    var showHousePick by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val houseName = houses.firstOrNull { it.id == houseId }?.name.orEmpty()

    if (showHousePick) {
        ChoiceDialog(
            title = "请选择房子",
            options = houses.map { it.id as Long? to it.name },
            selected = houseId,
            onDismiss = { showHousePick = false },
            onSelect = { houseId = it },
        )
    }

    EpDialog(
        title = when { geometry != null && original != null -> "补画房间"; room != null -> "编辑房间"; else -> "添加房间" },
        onDismiss = { if (!saving) onDismiss() },
        width = 420.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, enabled = !saving, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "确定",
                onClick = {
                    if (saving) return@EpButton
                    if (geometry == null && houseId == null) {
                        context.itemToast("请选择房子")
                        return@EpButton
                    }
                    if (name.isBlank() && (geometry == null || original == null)) {
                        context.itemToast("请填写房间名")
                        return@EpButton
                    }
                    val floor = floorText.trim().toIntOrNull() ?: run { context.itemToast("请输入整数楼层"); return@EpButton }
                    saving = true
                    scope.launch {
                        try {
                            val target = original
                            val payload = RoomPayload(houseId, name.trim(), floor, note = note.trim(), geometry = geometry)
                            val createdId = when {
                                target != null && geometry != null ->
                                    commands.write("/item/room/${target.id}/geometry", RoomGeometryPayload(geometry).itemFields(), houseId, expected = expected)
                                target != null -> {
                                    val fields = payload.itemFields()
                                    val change = if (target.floor == floor) fields else {
                                        val hid = target.houseId ?: itemError("请先选择房屋")
                                        val impact = commands.preview(hid, target.floor, "MOVE_ROOMS", listOf(target.id), targetFloor = floor)
                                        if (!commands.ask("移至 ${floor}F", impact.description() + "\n此操作不能撤销")) return@launch
                                        fields.withFields { put("previewId", impact.previewId) }
                                    }
                                    commands.write("/item/room/${target.id}", change, houseId, expected = expected)
                                }
                                else -> commands.write("/item/room", payload.itemFields(), houseId, "CREATE", expected)
                            }
                            context.itemToast("操作成功")
                            if (geometry != null) (target?.id ?: createdId)?.let(onDrawn)
                            onSaved(floor)
                            onDismiss()
                        } catch (e: Exception) {
                            context.itemToast(itemErrorText(e, "保存失败"))
                        } finally {
                            saving = false
                        }
                    }
                },
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
            )
        },
    ) {
        if (geometry == null) {
            EpField("房子") {
                if (room != null) PlanNote(houseName) else PickerField(
                    value = houseName,
                    placeholder = "请选择房子",
                    onClick = { if (houses.isNotEmpty()) showHousePick = true },
                )
            }
        }
        if (geometry != null) {
            val shape = parsePoly(geometry)
            PlanSketch(listOf(shape))
            PlanNote("$houseName › ${floorText}F · ${fmtArea((polyArea(shape)/planScale/planScale).toFloat())} m²")
            if (unplaced.isNotEmpty()) {
                PlanOptions(listOf("新建") + unplaced.map { "补画 · ${it.name}" },
                    unplaced.indexOfFirst { it.id == original?.id } + 1) { original = unplaced.getOrNull(it-1) }
            }
        }
        if (geometry != null && original != null) {
            PlanNote("保留 ${original?.name} 的备注、家具、物品和原编号，只补充轮廓。", true)
        } else {
            if (room == null) PlanOptions(listOf("书房","卧室","客厅","厨房","玄关"), -1) {
                name = listOf("书房","卧室","客厅","厨房","玄关")[it]
            }
            EpField("房间") {
                EpInput(value = name, onValueChange = { name = it.take(50) }, placeholder = "如：客厅/主卧/厨房")
            }
            if (geometry == null) EpField("楼层") {
                EpInput(value = floorText, onValueChange = { floorText = it.filter { ch -> ch.isDigit() || ch == '-' }.take(11) }, placeholder = "1")
            }
            EpField("备注") {
                EpInput(value = note, onValueChange = { note = it.take(255) }, singleLine = false, minHeight = 64.dp, maxLines = 3)
            }
        }
    }
}

// ---------- 家具 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FurnitureEditDialog(
    furniture: Furniture?,
    rooms: List<Room>,
    houses: List<House>,
    presetRoomId: Long? = null,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = LocalItemCommands.current
    var roomId by remember(furniture?.id, presetRoomId) { mutableStateOf(if (furniture == null) presetRoomId else furniture.roomId) }
    var name by remember(furniture?.id) { mutableStateOf(furniture?.name.orEmpty()) }
    var type by remember(furniture?.id) { mutableStateOf(furniture?.type.orEmpty()) }
    var note by remember(furniture?.id) { mutableStateOf(furniture?.note.orEmpty()) }
    var showRoomPick by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val palette = LocalPalette.current
    val original = rooms.find { it.id == furniture?.roomId }
    val placed = furniture?.let { it.x != null || it.y != null } == true
    val candidates = rooms.filter { original == null || it.houseId == original.houseId }
    fun display(r: Room): String = listOfNotNull(houses.find { it.id == r.houseId }?.name, "${r.floor}F", r.name).joinToString(" · ")
    val roomName = rooms.firstOrNull { it.id == roomId }?.let { display(it) }.orEmpty()

    if (showRoomPick) {
        ChoiceDialog(
            title = "请选择房间",
            options = candidates.map { it.id as Long? to display(it) },
            selected = roomId,
            onDismiss = { showRoomPick = false },
            onSelect = { roomId = it },
            allowClear = true,
            clearLabel = "不选择房间（放入仓库）",
        )
    }

    EpDialog(
        title = if (furniture != null) "编辑家具" else "添加家具",
        onDismiss = { if (!saving) onDismiss() },
        width = 420.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, enabled = !saving, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "确定",
                onClick = {
                    if (saving) return@EpButton
                    if (name.isBlank()) {
                        context.itemToast("请填写家具名")
                        return@EpButton
                    }
                    saving = true
                    scope.launch {
                        try {
                            val cleanType = type.trim().ifBlank { null }
                            val cleanNote = note.trim().ifBlank { null }
                            val fields = FurniturePayload(roomId = roomId, name = name.trim(), type = cleanType, note = cleanNote ?: "").itemFields()
                            val hid = rooms.firstOrNull { it.id == roomId }?.houseId
                            when {
                                furniture == null -> commands.write("/item/furniture", fields, hid, "CREATE")
                                roomId == null && furniture.roomId != null -> {
                                    if (name.trim() != furniture.name || cleanType != furniture.type || cleanNote != furniture.note?.ifBlank { null }) {
                                        itemError("请先保存名称或备注，再移回家具库")
                                    }
                                    if (!commands.shelve(furniture.id, rooms.find { it.id == furniture.roomId }, false)) return@launch
                                }
                                else -> commands.write("/item/furniture/${furniture.id}", fields, hid)
                            }
                            context.itemToast("操作成功")
                            onSaved()
                            onDismiss()
                        } catch (e: Exception) {
                            context.itemToast(itemErrorText(e, "保存失败"))
                        } finally {
                            saving = false
                        }
                    }
                },
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
            )
        },
    ) {
        EpField("房间") {
            if (placed) PlanNote(roomName + "\n已摆放的家具请在图上移动，或先放回家具库。") else PickerField(
                value = roomName,
                placeholder = "请选择房间",
                onClick = { if (rooms.isNotEmpty()) showRoomPick = true },
                onClear = if (roomId != null) ({ roomId = null }) else null,
            )
        }
        EpField("家具") {
            EpInput(value = name, onValueChange = { name = it.take(50) }, placeholder = "如：柜子/茶几/冰箱")
        }
        EpField("类型") {
            Column(modifier = Modifier.fillMaxWidth()) {
                EpInput(value = type, onValueChange = { type = it.take(20) }, placeholder = "类型")
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FURNITURE_TYPES.forEach { tp ->
                        ChoiceChip(text = tp, selected = type == tp, onClick = { type = tp })
                    }
                }
            }
        }
        EpField("备注") {
            EpInput(value = note, onValueChange = { note = it.take(255) }, singleLine = false, minHeight = 64.dp, maxLines = 3)
        }
    }
}

// ---------- 物品(新增/编辑,含抽屉模式) ----------

data class ItemFormSeed(
    val id: Long? = null,
    val houseId: Long? = null,
    val roomId: Long? = null,
    val furnitureId: Long? = null,
    val name: String = "",
    val aliases: String? = null,
    val position: String = "",
    val imageUrl: String = "",
    val type: String = "OTHER",
    val quantity: Double? = null,
    val unit: String? = null,
    val note: String = "",
    val storedAt: String? = null,
    val shelfLife: Int? = null,
    val shelfLifeUnit: String? = null,
    val visibility: String = "FAMILY",
    val familyId: Long? = null,
    val locationVersion: Long? = null,
    val relX: Double? = null,
    val relY: Double? = null,
    val markSource: String? = null,

)

fun itemRowToSeed(row: ItemRow, rooms: List<Room>): ItemFormSeed {
    val furn = row.furnitureId
    val roomId = if (furn != null) row.roomId else row.roomId ?: row.itemRoomId
    val houseId = row.houseId ?: rowsHouseId(row, rooms)
    return ItemFormSeed(
        id = row.id,
        familyId = row.familyId,
        houseId = houseId,
        roomId = roomId,
        furnitureId = furn,
        name = row.name,
        aliases = row.aliases,
        position = row.position,
        imageUrl = row.imageUrl.orEmpty(),
        type = row.type.ifBlank { "OTHER" },
        quantity = row.quantity,
        unit = row.unit,
        note = row.note,
        storedAt = row.storedAt,
        shelfLife = row.shelfLife,
        shelfLifeUnit = row.shelfLifeUnit,
        visibility = row.visibility.ifBlank { "FAMILY" },
        locationVersion = row.locationVersion, relX = row.relX, relY = row.relY, markSource = row.markSource,

    )
}

private fun rowsHouseId(row: ItemRow, rooms: List<Room>): Long? {
    val rid = row.roomId ?: row.itemRoomId?.takeIf { row.furnitureId == null } ?: return null
    return rooms.firstOrNull { it.id == rid }?.houseId
}

fun floorItemToSeed(item: FloorItem?, furnitureId: Long, floorPlan: FloorPlanData): ItemFormSeed {
    val furn = floorPlan.furnitures.firstOrNull { it.id == furnitureId }
    return if (item == null) {
        ItemFormSeed(
            furnitureId = furnitureId,
            houseId = floorPlan.houseId,
            roomId = furn?.roomId,
            name = "",
            type = "OTHER",
            visibility = "FAMILY",
        )
    } else {
        ItemFormSeed(
            id = item.id,
            familyId = item.familyId,
            houseId = floorPlan.houseId,
            roomId = furn?.roomId,
            locationVersion = item.locationVersion, relX = item.relX, relY = item.relY, markSource = item.markSource,
            furnitureId = furnitureId,
            name = item.name,
            aliases = item.aliases,
            position = item.position.orEmpty(),
            imageUrl = item.imageUrl.orEmpty(),
            type = item.type?.ifBlank { "OTHER" } ?: "OTHER",
            quantity = item.quantity,
            unit = item.unit,
            storedAt = item.storedAt,
            shelfLife = item.shelfLife,
            shelfLifeUnit = item.shelfLifeUnit,
            note = item.note.orEmpty(),
            visibility = item.visibility?.ifBlank { "FAMILY" } ?: "FAMILY",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemFormDialog(
    seed: ItemFormSeed,
    houses: List<House>,
    rooms: List<Room>,
    furnitures: List<Furniture>,
    onDismiss: () -> Unit,
    onPinSaved: ((Long) -> Unit)? = null,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = LocalItemCommands.current
    val palette = LocalPalette.current

    val family = env.session.currentUserSnapshot()?.familyId
    val destinations = remember(houses,rooms,furnitures,family,seed.familyId) {
        itemTargets(houses,rooms,furnitures,family).filter { it.accepts(seed.familyId) }
    }
    var details by remember(seed.id) { mutableStateOf(seed.type == "INGREDIENT" || seed.id == null && seed.note.isNotBlank()) }
    var houseId by remember(seed.id, seed.houseId) { mutableStateOf(seed.houseId) }
    var roomId by remember(seed.id, seed.roomId) { mutableStateOf(seed.roomId) }
    var furnitureId by remember(seed.id, seed.furnitureId) { mutableStateOf(seed.furnitureId) }
    var name by remember(seed.id) { mutableStateOf(seed.name) }
    var imageUrl by remember(seed.id) { mutableStateOf(seed.imageUrl) }
    var type by remember(seed.id) { mutableStateOf(seed.type.ifBlank { "OTHER" }) }
    var position by remember(seed.id) { mutableStateOf(seed.position) }
    var aliases by remember(seed.id) { mutableStateOf(seed.aliases.orEmpty()) }
    var quantity by remember(seed.id) { mutableStateOf(itemQuantityText(seed.quantity)) }
    var unit by remember(seed.id) { mutableStateOf(seed.unit.orEmpty()) }
    var stored by remember(seed.id) { mutableStateOf(seed.storedAt.orEmpty().replace('T',' ')) }
    var expiry by remember(seed.id) { mutableStateOf(seed.shelfLife?.toString().orEmpty()) }
    var expiryUnit by remember(seed.id) { mutableStateOf(seed.shelfLifeUnit) }
    val expected = remember(seed.id) { commands.snapshot() }
    val atOriginal = seed.sameAnchor(roomId, furnitureId)
    var cleared by remember(seed.id) { mutableStateOf(false) }
    var pin by remember(seed.id, roomId, furnitureId) {
        mutableStateOf(if (!cleared && atOriginal && seed.relX != null && seed.relY != null) seed.relX to seed.relY else null)
    }
    var source by remember(seed.id, roomId, furnitureId) { mutableStateOf(if (!cleared && atOriginal) seed.markSource else "NONE") }
    var showPin by remember { mutableStateOf(false) }
    var initialAudience by remember(seed.id) { mutableStateOf<List<Long>>(emptyList()) }
    var note by remember(seed.id) { mutableStateOf(seed.note) }
    var visibility by remember(seed.id) { mutableStateOf(seed.visibility.ifBlank { "FAMILY" }) }
    var uploading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showDestinations by remember { mutableStateOf(false) }

    var audienceLoaded by remember(seed.id) { mutableStateOf(false) }
    var audienceFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var audienceSelected by remember(seed.id) { mutableStateOf<List<Long>>(emptyList()) }
    var audienceCanShare by remember(seed.id) { mutableStateOf(false) }

    LaunchedEffect(seed.id) {
        try {
            val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
            audienceFamilies = defaults.families
            if (seed.id != null) {
                val data = env.api.get<AudienceResponse>("/item/${seed.id}/audience")
                audienceSelected = data.selectedFamilyIds
                audienceCanShare = data.canShare
            } else {
                audienceSelected = defaults.targetFamilyIds
                audienceCanShare = true
            }
        } catch (_: Exception) {
            audienceCanShare = false
        }
        initialAudience = audienceSelected
        audienceLoaded = true
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || uploading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            var temp: File? = null
            try {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val ext = when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val part = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "item_${UUID.randomUUID()}.$ext")
                    temp = file
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        "item.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val uploaded = env.api.postMultipart<UploadResult>("/item/media", listOf(part))
                imageUrl = uploaded.url
            } catch (e: Exception) {
                context.itemToast(itemErrorText(e, "图片上传失败"))
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                uploading = false
            }
        }
    }

    val selectedKey = furnitureId ?: roomId?.let { -it }
    val target = destinations.firstOrNull { it.key == selectedKey }
    if (showDestinations) {
        ChoiceDialog(
            title = "选择位置",
            options = destinations.map { it.key to it.title },
            selected = selectedKey,
            onDismiss = { showDestinations = false },
            onSelect = { key ->
                val selected = destinations.first { it.key == key }
                houseId = selected.room?.houseId
                roomId = selected.room?.id
                furnitureId = selected.cabinet?.id
            },
        )
    }
    val selectedRoom = rooms.firstOrNull { it.id == roomId }
    val cabinet = furnitures.firstOrNull { it.id == furnitureId }
    val canPin = selectedRoom != null && parsePoly(selectedRoom.geometry).isNotEmpty() &&
        (furnitureId == null || cabinet != null && fitFurniture(cabinet, parsePoly(selectedRoom.geometry)))
    if (showPin && selectedRoom != null && canPin) {
        PinDialog(selectedRoom, cabinet, floorLevelScale(parseFloorPlans(houses.find { it.id == houseId }?.floorPlans),selectedRoom.floor),
            if (source == "MANUAL") pin else null,
            if (source == null) pin else null,
            onDismiss = { showPin = false }) {
            pin = it
            source = "MANUAL"
            showPin = false
        }
    }
    EpDialog(
        title = if (seed.id != null) "编辑物品" else "添加物品",
        onDismiss = { if (!saving) onDismiss() },
        width = 480.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, enabled = !saving, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "确定",
                onClick = {
                    if (saving) return@EpButton
                    if (name.isBlank()) {
                        context.itemToast("请填写物品名")
                        return@EpButton
                    }
                    saving = true
                    scope.launch {
                        try {
                            if (!atOriginal && target == null) itemError("原位置已不可用，请重新选择")
                            if (!validItemQuantity(quantity)) itemError("数量应小于 100000000，最多两位小数")
                            if (expiry.isNotBlank() && expiry != seed.shelfLife?.toString() && (expiry.toIntOrNull() ?: 0) <= 0) {
                                itemError("保质期请填写正整数")
                            }
                            val draft = seed.copy(
                                name = name, houseId = houseId, roomId = roomId, furnitureId = furnitureId,
                                aliases = aliases, imageUrl = imageUrl, position = position, type = type,
                                quantity = quantity.toDoubleOrNull(), unit = unit, visibility = visibility, note = note,
                                relX = pin?.first, relY = pin?.second, markSource = source, storedAt = stored,
                                shelfLife = expiry.toIntOrNull(), shelfLifeUnit = if (expiry.isBlank()) seed.shelfLifeUnit.takeIf { seed.shelfLife == null } else expiryUnit ?: "DAY",
                            )
                            val body = seed.patch(draft)
                            val savedId = if (seed.id != null) {
                                if (body.size > 1 || audienceSelected != initialAudience) {
                                    commands.write("/item/${seed.id}", body, selectedRoom?.houseId, expected = expected, sources = setOfNotNull(seed.houseId))
                                }
                                seed.id
                            } else commands.write("/item", body, selectedRoom?.houseId, "CREATE", expected) ?: 0L
                            if (savedId > 0 && audienceLoaded && audienceCanShare &&
                                (audienceSelected != initialAudience || seed.id == null || visibility != seed.visibility)) {
                                val picked = if (needsAudience(visibility)) audienceSelected else emptyList()
                                try {
                                    val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                                        "/item/$savedId/audience",
                                        AudiencePayload(targetFamilyIds = picked),
                                    )
                                    if (picked.isNotEmpty() && res.targetCount == 0) {
                                        context.itemToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。")
                                    }
                                } catch (_: Exception) {
                                    context.itemToast("内容已保存，但分享没有设置成功")
                                }
                            }
                            context.itemToast("操作成功")
                            if (seed.id != null && atOriginal && onPinSaved != null && "markSource" in body) {
                                onPinSaved(seed.id)
                            } else onSaved()
                            onDismiss()
                        } catch (e: Exception) {
                            context.itemToast(itemErrorText(e, "保存失败"))
                        } finally {
                            saving = false
                        }
                    }
                },
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
                enabled = !saving && !uploading && (!needsAudience(visibility) || audienceLoaded),
            )
        },
    ) {
        val focus = LocalFocusManager.current
        EpField("物品名") {
            EpInput(value = name, onValueChange = { name = it.take(100) }, placeholder = "如：工具箱")
        }
        EpField("所在位置") {
            PickerField(
                value = target?.title.orEmpty(),
                placeholder = "选择房间或家具",
                onClick = { showDestinations = true },
            )
        }
        EpField("收纳说明") {
            EpInput(value = position, onValueChange = { position = it.take(50) }, placeholder = "如：最上层抽屉/台面/挂墙")
        }
        if (!atOriginal && seed.id != null) {
            val previous = destinations.firstOrNull { it.key == (seed.furnitureId ?: seed.roomId?.let { room -> -room }) }
            PlanNote("原位置 · ${previous?.title.orEmpty()}  ${seed.position}\n请核对位置说明。改放后需要重新标点。", true)
        }
        when {
            source == "MANUAL" && canPin -> PlanNote("已手动标记位置", true)
            pin != null -> PlanNote("原坐标待确认，仅显示已知房间或家具")
            !canPin -> PlanNote("可先填写文字，绘制房间并摆好家具后再标点。")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (canPin) EpButton(if (source == "MANUAL") "调整标点" else "图上标点", { focus.clearFocus(); showPin = true })
            if (pin != null) EpButton("清除标点", { pin = null; source = "NONE"; cleared = true })
        }
        EpField("可见范围") {
            VisibilityPickerButton(value = visibility, onChange = { visibility = it })
        }
        if (needsAudience(visibility) && audienceCanShare) {
            AudiencePicker(
                selected = audienceSelected,
                families = audienceFamilies,
                onToggle = { familyId ->
                    audienceSelected = if (familyId in audienceSelected) {
                        audienceSelected - familyId
                    } else {
                        audienceSelected + familyId
                    }
                },
            )
        }
        EpButton(
            text = if (details) "收起详细资料  ▴" else "详细资料  ▾  图片、分类、数量与备注",
            onClick = { details = !details },
            kind = EpButtonKind.Text,
        )
        if (details) {
            EpField("物品图片") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = AppConfig.fileUrl(imageUrl),
                            contentDescription = name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(200.dp)
                                .height(140.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .epClickable(enabled = !uploading) { imagePicker.launch("image/*") },
                        )
                        Row(
                            modifier = Modifier.padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EpButton(
                                text = if (uploading) "上传中..." else "更换图片",
                                onClick = { imagePicker.launch("image/*") },
                                small = true,
                                enabled = !uploading,
                                kind = EpButtonKind.Default,
                            )
                            EpButton(
                                text = "移除",
                                onClick = { imageUrl = "" },
                                small = true,
                                enabled = !uploading,
                                kind = EpButtonKind.DangerText,
                            )
                        }
                    } else {
                        EpButton(
                            text = if (uploading) "上传中..." else "＋ 物品图片",
                            onClick = { imagePicker.launch("image/*") },
                            small = true,
                            enabled = !uploading,
                            kind = EpButtonKind.Default,
                            loading = uploading,
                        )
                    }
                }
            }
            EpField("类型") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ITEM_TYPES.forEach { tp ->
                        ChoiceChip(text = itemTypeLabel(tp), selected = type == tp, onClick = { type = tp })
                    }
                }
            }
            EpField("别名") { EpInput(value = aliases, onValueChange = { aliases = it.take(200) }, placeholder = "多个别名用逗号分隔") }
            PlanNumber("数量", quantity) { quantity = it }
            EpField("单位") { EpInput(value = unit, onValueChange = { unit = it.take(20) }, placeholder = "件、盒、把") }
            if (type == "INGREDIENT" || stored.isNotBlank() || expiry.isNotBlank()) {
                EpField("存放时间") { EpInput(stored, { stored = it.take(19) }, placeholder = "2026-01-01 09:00:00") }
                PlanNumber("保质期", expiry) { expiry = it }
                val units = listOf("DAY", "MONTH", "YEAR")
                PlanOptions(listOf("天","月","年"), units.indexOf(expiryUnit ?: "DAY")) { expiryUnit = units[it] }
            }
            EpField("备注") {
                EpInput(value = note, onValueChange = { note = it.take(500) }, singleLine = false, minHeight = 64.dp, maxLines = 3)
            }
        }
        if (visibility.isNotBlank() && palette.isDark) {
            // 保持与浅色一致的底部留白
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
fun FurnItemEditDialog(
    item: FloorItem?,
    furnitureId: Long,
    floorPlan: FloorPlanData,
    houses: List<House>,
    rooms: List<Room>,
    furnitures: List<Furniture>,
    onDismiss: () -> Unit,
    onPinSaved: ((Long) -> Unit)? = null,
    onSaved: () -> Unit,
) {
    ItemFormDialog(
        seed = floorItemToSeed(item, furnitureId, floorPlan),
        houses = houses,
        rooms = rooms,
        furnitures = furnitures,
        onDismiss = onDismiss,
        onPinSaved = onPinSaved,
        onSaved = onSaved,
    )
}

// ---------- 批量改放 ----------

@Composable
fun BatchFurnDialog(
    selected: List<ItemRow>,
    houses: List<House>,
    furnitures: List<Furniture>,
    rooms: List<Room>,
    onDismiss: () -> Unit,
    onApplied: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = LocalItemCommands.current
    val expected = remember { commands.snapshot() }
    val family = env.session.currentUserSnapshot()?.familyId
    val choices = remember(houses,rooms,furnitures,selected,family) {
        itemTargets(houses,rooms,furnitures,family).filter { d -> selected.all { d.accepts(it.familyId) } }
    }
    var key by remember { mutableStateOf<Long?>(null) }
    var picked by remember { mutableStateOf(false) }
    var showPick by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val target = choices.firstOrNull { picked && it.key == key }
    val cabinet = target?.cabinet?.id
    val room = target?.room?.id
    val affected = selected.filter { it.furnitureId != cabinet || (cabinet == null && it.roomId != room) }
    val markers = affected.count { it.markSource == "MANUAL" }
    if (showPick) {
        ChoiceDialog(
            title = "选择位置",
            options = choices.map { it.key to it.title },
            selected = key.takeIf { picked },
            onDismiss = { showPick = false },
            onSelect = { key = it; picked = true },
        )
    }

    EpDialog(
        title = "批量改放",
        onDismiss = { if (!saving) onDismiss() },
        width = 420.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, enabled = !saving, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "确定",
                onClick = {
                    if (saving) return@EpButton
                    saving = true
                    scope.launch {
                        try {
                            if (selected.isEmpty() || selected.any { it.canEdit != 1 }) itemError("当前无法移放所选物品")
                            if (target == null) itemError("请选择目标位置")
                            if (!commands.ask("核对移动范围",
                                    "移至 ${target.title}\n已选 ${selected.size} 件，${affected.size} 件更换归属，$markers 个标点会清除。\n原收纳说明保留。"
                                )) return@launch
                            commands.write("/item/locations", buildJsonObject {
                                put("items", JsonArray(selected.map { locationChange(it,room,cabinet) }))
                            }, target.room?.houseId, expected = expected, sources = selected.mapNotNull { it.houseId }.toSet())
                            context.itemToast("操作成功")
                            onApplied()
                            onDismiss()
                        } catch (e: Exception) {
                            context.itemToast(itemErrorText(e, "操作失败"))
                        } finally {
                            saving = false
                        }
                    }
                },
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
                enabled = !saving && target != null && affected.isNotEmpty(),
            )
        },
    ) {
        PlanNote("已选 ${selected.size} 件")
        if (choices.isEmpty()) PlanNote("这些物品归属不同家庭，请分开移动。", true)
        else EpField("目标位置") {
            PickerField(value = target?.title.orEmpty(), placeholder = "选择房间、家具或暂无位置", onClick = { showPick = true })
        }
        if (target != null) {
            PlanNote(if (affected.isEmpty()) "已全部放在这个位置" else "${affected.size} 件更换位置，$markers 个标点会清除，保留原文字。")
        }
    }
}

// ---------- 房子共享 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HouseShareDialog(
    house: House,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val commands = LocalItemCommands.current
    val expected = remember(house.id) { commands.snapshot() }
    var candidates by remember(house.id) { mutableStateOf<List<FamilySummary>>(emptyList()) }
    var original by remember(house.id) { mutableStateOf<List<HouseShare>>(emptyList()) }
    var checked by remember(house.id) { mutableStateOf<Set<Long>>(emptySet()) }
    var loading by remember(house.id) { mutableStateOf(true) }
    var failed by remember(house.id) { mutableStateOf(false) }
    var retry by remember(house.id) { mutableStateOf(0) }
    var saving by remember(house.id) { mutableStateOf(false) }
    val removed = original.filterNot { it.familyId in checked }
    val canSave = !loading && !failed && !saving && checked != original.map { it.familyId }.toSet()
    val revokeNames = removed.joinToString("、") { it.familyName?.takeIf(String::isNotBlank) ?: "家庭 ${it.familyId}" }

    LaunchedEffect(house.id, retry) {
        loading = true
        failed = false
        try {
            val current = env.session.currentUserSnapshot()?.familyId
            coroutineScope {
                val families = async { env.api.get<List<FamilySummary>>("/auth/families") }
                val shares = async { env.api.get<List<HouseShare>>("/item/house/${house.id}/shares") }
                candidates = families.await().filterNot { it.familyId == current }
                original = shares.await()
            }
            val allowed = candidates.map { it.familyId }.toSet()
            checked = original.map { it.familyId }.toSet().intersect(allowed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    EpDialog(
        title = "共享给其他家庭",
        onDismiss = { if (!saving) onDismiss() },
        width = 460.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, enabled = !saving, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "确定",
                onClick = {
                    if (!canSave) return@EpButton
                    saving = true
                    val chosen = checked.sorted()
                    scope.launch {
                        try {
                            if (removed.isNotEmpty() && !commands.ask("撤销房屋协作？", "以下家庭将不能再共同维护「${house.name}」：$revokeNames")) return@launch
                            commands.write(
                                "/item/house/${house.id}/shares",
                                HouseSharePayload(familyIds = chosen).itemFields(), house.id, expected = expected,
                            )
                            context.itemToast("操作成功")
                            onSaved()
                            onDismiss()
                        } catch (e: Exception) {
                            context.itemToast(itemErrorText(e, "保存失败"))
                        } finally {
                            saving = false
                        }
                    }
                },
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
                enabled = canSave,
            )
        },
    ) {
        Text(
            text = "把「${house.name}」共享给选中的家庭后，对方家庭成员可以一起维护这座房子：" +
                "增删改房间、家具与物品，编辑户型图。房子本身仍归你家，删除与调整共享只归你家家长；" +
                "对方录入的私密物品只有他自己能看到。",
            color = palette.text2,
            fontSize = 13.sp,
            lineHeight = 21.sp,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        if (!loading && !failed && removed.isNotEmpty()) {
            PlanNote("将撤销协作：$revokeNames", true)
        }
        if (loading) {
            Text(text = "加载中...", color = palette.text2, fontSize = 13.sp)
        } else if (failed) {
            PlanNote("暂时无法读取共享清单，未更改任何授权。", true)
            EpButton("重新读取", onClick = { retry++ })
        } else if (candidates.isEmpty()) {
            Text(text = "你还没有加入其他家庭，暂时没有可共享的对象", color = palette.text2, fontSize = 13.sp)
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                candidates.forEach { f ->
                    val on = f.familyId in checked
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .heightIn(min = 48.dp)
                            .epClickable {
                                if (!saving) checked = if (on) checked - f.familyId else checked + f.familyId
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (on) palette.brand else palette.card)
                                .border(
                                    1.dp,
                                    if (on) palette.brand else palette.text2.copy(alpha = 0.4f),
                                    RoundedCornerShape(4.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) Text(text = "✓", color = palette.brandText, fontSize = 11.sp)
                        }
                        Text(
                            text = f.name,
                            color = palette.text,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }
}

// ---------- AI 登记 ----------

// ---------- 家具下的物品管理 ----------

@Composable
fun FurnItemsDialog(
    furnitureId: Long,
    floorPlan: FloorPlanData,
    houses: List<House>,
    rooms: List<Room>,
    furnitures: List<Furniture>,
    nearbyIds: Set<Long>,
    onShowPoint: ((Long) -> Unit)?,
    onDismiss: () -> Unit,
    onPinSaved: ((Long) -> Unit)? = null,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = LocalItemCommands.current
    val palette = LocalPalette.current
    val furniture = floorPlan.furnitures.firstOrNull { it.id == furnitureId }
    val user = env.session.currentUserSnapshot()
    val owners = houses.filter { it.shared }.map { it.id }.toSet()
    val all = floorPlan.items.filter { it.furnitureId == furnitureId }
    val editable = all.filter { row ->
        canModifyHouseItem(
            user?.id, user?.familyId, env.session.isOwner, row.familyId, row.createdBy,
            row.visibility, floorPlan.houseId, owners,
        )
    }.mapTo(mutableSetOf()) { it.id }
    var nearby by remember { mutableStateOf(nearbyIds.isNotEmpty()) }
    var query by remember { mutableStateOf("") }
    var multi by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var batch by remember { mutableStateOf(false) }
    val items = all.filter { row ->
        (!nearby || row.id in nearbyIds) && listOfNotNull(row.name,row.aliases,row.position,row.note)
            .any { it.contains(query.trim(),ignoreCase = true) }
    }
    if (batch) {
        val selected = all.filter { it.id in picked && it.id in editable }.map {
            ItemRow(id = it.id, familyId = it.familyId, houseId = floorPlan.houseId,
                roomId = furniture?.roomId, furnitureId = furnitureId, locationVersion = it.locationVersion,
                markSource = it.markSource, canEdit = 1, name = it.name)
        }
        if (selected.isNotEmpty() && selected.size == picked.size) BatchFurnDialog(
            selected, houses, furnitures, rooms,
            onDismiss = { batch = false },
            onApplied = { multi = false; picked = emptySet(); onSaved() },
        ) else LaunchedEffect(Unit) { batch = false; picked = emptySet() }
    }
    var showItemDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<FloorItem?>(null) }
    var deletingItem by remember { mutableStateOf<FloorItem?>(null) }
    var deletingBusy by remember { mutableStateOf(false) }
    var showFurnEdit by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf("") }
    var editType by remember { mutableStateOf("") }
    var editNote by remember { mutableStateOf("") }
    var savingFurn by remember { mutableStateOf(false) }

    if (showItemDialog) {
        FurnItemEditDialog(
            item = editingItem,
            houses = houses,
            rooms = rooms,
            furnitures = furnitures,
            furnitureId = furnitureId,
            floorPlan = floorPlan,
            onDismiss = { showItemDialog = false; editingItem = null },
            onPinSaved = onPinSaved,
            onSaved = onSaved,
        )
    }
    deletingItem?.let { target ->
        EpConfirmDialog(
            title = "提示",
            message = "确定删除该物品吗？",
            onDismiss = { if (!deletingBusy) deletingItem = null },
            busy = deletingBusy,
            onConfirm = {
                if (deletingBusy) return@EpConfirmDialog
                deletingBusy = true
                scope.launch {
                    try {
                        commands.write("/item/${target.id}", buildJsonObject { put("expectedLocationVersion", target.locationVersion) }, floorPlan.houseId, "DELETE")
                        context.itemToast("操作成功")
                        deletingItem = null
                        onSaved()
                    } catch (e: Exception) {
                        context.itemToast(itemErrorText(e, "删除失败"))
                    } finally {
                        deletingBusy = false
                    }
                }
            },
        )
    }

    EpDialog(
        title = "${furniture?.name ?: "柜内物品"} · ${all.size} 件",
        onDismiss = onDismiss,
        width = 560.dp,
    ) {
        if (all.isNotEmpty()) EpInput(query, { query = it }, placeholder = "搜索柜内物品", clearable = true)
        if (nearby) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("附近标点 · ${items.size} 件", color = palette.text, modifier = Modifier.weight(1f))
                EpButton("显示全部", { nearby = false }, kind = EpButtonKind.Text)
            }
        }
        if (multi) {
            val hidden = picked.size - items.count { it.id in picked }
            PlanNote("已选 ${picked.size} 件" + if (hidden > 0) "，其中 $hidden 件被筛选隐藏" else "")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpButton("退出多选", { multi = false; picked = emptySet() })
                EpButton("批量改放", { batch = true }, enabled = picked.isNotEmpty(), kind = EpButtonKind.Primary)
            }
        } else Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EpButton(
                text = "＋ 添加物品",
                onClick = { editingItem = null; showItemDialog = true },
                kind = EpButtonKind.Primary,
                small = true,
            )
            EpButton(
                text = "编辑家具",
                onClick = {
                    val f = furniture ?: return@EpButton
                    editName = f.name
                    editType = f.type.orEmpty()
                    editNote = f.note.orEmpty()
                    showFurnEdit = true
                },
                small = true,
                enabled = furniture != null,
            )
            if (editable.isNotEmpty()) EpButton("多选", { multi = true }, small = true)
        }
        if (items.isEmpty()) {
            Text(
                text = if (all.isEmpty()) "柜里还没有物品，可直接添加" else "没有匹配项",
                color = palette.text2,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            items.forEach { it ->
                val allowed = it.id in editable
                val checked = it.id in picked
                val exact = it.markSource == "MANUAL" && itemAnchor(it,furnitures,rooms)?.level == "point"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!it.imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = AppConfig.fileUrl(it.imageUrl),
                            contentDescription = it.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(it.name, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        val sub = listOfNotNull(it.position?.takeIf(String::isNotBlank), it.note?.takeIf(String::isNotBlank))
                        if (sub.isNotEmpty()) Text(sub.joinToString(" · "), color = palette.text2, fontSize = 12.sp)
                        if (exact && onShowPoint != null && !multi) {
                            EpButton("查看标点", { onShowPoint(it.id) }, small = true, kind = EpButtonKind.Text)
                        }
                    }
                    if (!allowed) EpTag(text = "只读", kind = EpTagKind.Info)
                    else if (multi) ChoiceChip(text = if (checked) "已选" else "选择", selected = checked,
                        onClick = { picked = if (checked) picked-it.id else picked+it.id })
                    else {
                        EpButton(text = "编辑", onClick = { editingItem = it; showItemDialog = true }, small = true, kind = EpButtonKind.Text)
                        EpButton(text = "删除", onClick = { deletingItem = it }, small = true, kind = EpButtonKind.DangerText)
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
            }
        }
        if (showFurnEdit && furniture != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                Spacer(modifier = Modifier.height(14.dp))
                EpField("家具") {
                    EpInput(value = editName, onValueChange = { editName = it })
                }
                EpField("类型") {
                    EpInput(value = editType, onValueChange = { editType = it })
                }
                EpField("备注") {
                    EpInput(value = editNote, onValueChange = { editNote = it }, singleLine = false, minHeight = 60.dp, maxLines = 3)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EpButton(
                        text = "确定",
                        onClick = {
                            if (savingFurn) return@EpButton
                            if (editName.isBlank()) {
                                context.itemToast("请填写家具名")
                                return@EpButton
                            }
                            savingFurn = true
                            scope.launch {
                                try {
                                    commands.write("/item/furniture/$furnitureId", FurniturePayload(
                                        name = editName.trim(), type = editType.trim().ifBlank { null }, note = editNote.trim()
                                    ).itemFields(), floorPlan.houseId)
                                    context.itemToast("操作成功")
                                    showFurnEdit = false
                                    onSaved()
                                } catch (e: Exception) {
                                    context.itemToast(itemErrorText(e, "保存失败"))
                                } finally {
                                    savingFurn = false
                                }
                            }
                        },
                        kind = EpButtonKind.Primary,
                        small = true,
                        loading = savingFurn,
                    )
                    EpButton(text = "取消", onClick = { showFurnEdit = false }, small = true, enabled = !savingFurn)
                }
            }
        }
    }
}
