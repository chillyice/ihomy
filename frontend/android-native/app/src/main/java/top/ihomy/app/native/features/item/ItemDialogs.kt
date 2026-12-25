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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.config.AppConfig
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
    val inputBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, borderColor, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = value.ifBlank { placeholder },
            color = if (value.isBlank()) palette.text3 else palette.text,
            fontSize = 14.sp,
            maxLines = 1,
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
    EpDialog(title = title, onDismiss = onDismiss, width = 360.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (allowClear) {
                val active = selected == null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) palette.leafWash else Color.Transparent)
                        .epClickable { onSelect(null); onDismiss() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = clearLabel,
                        color = if (active) palette.leafInk else palette.text2,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
            options.forEach { (key, label) ->
                val active = key == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) palette.leafWash else Color.Transparent)
                        .epClickable { onSelect(key); onDismiss() }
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
                                env.api.put<Unit, HousePayload>("/item/house/${house.id}", body)
                            } else {
                                env.api.post<House, HousePayload>("/item/house", body)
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
    onDismiss: () -> Unit,
    onSaved: (Int) -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val geometry = presetGeometry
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
        title = if (room != null) "编辑房间" else "添加房间",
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
                    if (name.isBlank()) {
                        context.itemToast("请填写房间名")
                        return@EpButton
                    }
                    val floor = floorText.trim().toIntOrNull()?.coerceIn(-2, 99) ?: 1
                    saving = true
                    scope.launch {
                        try {
                            if (room != null) {
                                env.api.put<Unit, RoomPayload>(
                                    "/item/room/${room.id}",
                                    RoomPayload(houseId = houseId, name = name.trim(), floor = floor, note = note.trim().ifBlank { null }),
                                )
                                if (geometry != null) {
                                    env.api.put<Unit, RoomGeometryPayload>("/item/room/${room.id}/geometry", RoomGeometryPayload(geometry))
                                }
                            } else {
                                val created = env.api.post<Room, RoomPayload>(
                                    "/item/room",
                                    RoomPayload(
                                        houseId = houseId,
                                        name = name.trim(),
                                        floor = floor,
                                        note = note.trim().ifBlank { null },
                                    ),
                                )
                                if (geometry != null) {
                                    env.api.put<Unit, RoomGeometryPayload>(
                                        "/item/room/${created.id}/geometry",
                                        RoomGeometryPayload(geometry),
                                    )
                                }
                            }
                            context.itemToast("操作成功")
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
                PickerField(
                    value = houseName,
                    placeholder = "请选择房子",
                    onClick = { if (houses.isNotEmpty()) showHousePick = true },
                )
            }
        }
        EpField("房间") {
            EpInput(value = name, onValueChange = { name = it }, placeholder = "如：客厅/主卧/厨房")
        }
        EpField("楼层") {
            EpInput(
                value = floorText,
                onValueChange = { floorText = it.filter { ch -> ch.isDigit() || ch == '-' }.take(3) },
                placeholder = "1",
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
            )
        }
        EpField("备注") {
            EpInput(value = note, onValueChange = { note = it }, singleLine = false, minHeight = 64.dp, maxLines = 3)
        }
    }
}

// ---------- 家具 ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FurnitureEditDialog(
    furniture: Furniture?,
    rooms: List<Room>,
    presetRoomId: Long? = null,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var roomId by remember(furniture?.id, presetRoomId) { mutableStateOf(furniture?.roomId ?: presetRoomId) }
    var name by remember(furniture?.id) { mutableStateOf(furniture?.name.orEmpty()) }
    var type by remember(furniture?.id) { mutableStateOf(furniture?.type.orEmpty()) }
    var note by remember(furniture?.id) { mutableStateOf(furniture?.note.orEmpty()) }
    var showRoomPick by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val palette = LocalPalette.current
    val roomName = rooms.firstOrNull { it.id == roomId }?.name.orEmpty()

    if (showRoomPick) {
        ChoiceDialog(
            title = "请选择房间",
            options = rooms.map { it.id as Long? to it.name },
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
                            if (furniture != null) {
                                env.api.put<Unit, FurniturePayload>(
                                    "/item/furniture/${furniture.id}",
                                    FurniturePayload(roomId = roomId, name = name.trim(), type = cleanType, note = cleanNote),
                                )
                                if (roomId == null && furniture.roomId != null) {
                                    env.api.put<Unit>("/item/furniture/${furniture.id}/unplace")
                                }
                            } else {
                                env.api.post<Furniture, FurniturePayload>(
                                    "/item/furniture",
                                    FurniturePayload(roomId = roomId, name = name.trim(), type = cleanType, note = cleanNote),
                                )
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
            PickerField(
                value = roomName,
                placeholder = "请选择房间",
                onClick = { if (rooms.isNotEmpty()) showRoomPick = true },
                onClear = if (roomId != null) ({ roomId = null }) else null,
            )
        }
        EpField("家具") {
            EpInput(value = name, onValueChange = { name = it }, placeholder = "如：柜子/茶几/冰箱")
        }
        EpField("类型") {
            Column(modifier = Modifier.fillMaxWidth()) {
                EpInput(value = type, onValueChange = { type = it }, placeholder = "类型")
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
            EpInput(value = note, onValueChange = { note = it }, singleLine = false, minHeight = 64.dp, maxLines = 3)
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
    val compact: Boolean = false,
    val pinToFurnitureCenter: Boolean = false,
)

fun itemRowToSeed(row: ItemRow, rooms: List<Room>): ItemFormSeed {
    val furn = row.furnitureId
    val roomId = row.roomId ?: row.itemRoomId
    val houseId = row.houseId ?: rowsHouseId(row, rooms)
    return ItemFormSeed(
        id = row.id,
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
        compact = false,
        pinToFurnitureCenter = false,
    )
}

private fun rowsHouseId(row: ItemRow, rooms: List<Room>): Long? {
    val rid = row.roomId ?: row.itemRoomId ?: return null
    return rooms.firstOrNull { it.id == rid }?.houseId
}

fun floorItemToSeed(item: FloorItem?, furnitureId: Long, floorPlan: FloorPlanData): ItemFormSeed {
    val furn = floorPlan.furnitures.firstOrNull { it.id == furnitureId }
    return if (item == null) {
        ItemFormSeed(
            furnitureId = furnitureId,
            roomId = furn?.roomId,
            name = "",
            type = "OTHER",
            visibility = "FAMILY",
            compact = true,
            pinToFurnitureCenter = true,
        )
    } else {
        ItemFormSeed(
            id = item.id,
            houseId = null,
            roomId = item.roomId ?: furn?.roomId,
            furnitureId = furnitureId,
            name = item.name,
            position = item.position.orEmpty(),
            imageUrl = item.imageUrl.orEmpty(),
            type = item.type?.ifBlank { "OTHER" } ?: "OTHER",
            note = item.note.orEmpty(),
            visibility = item.visibility?.ifBlank { "FAMILY" } ?: "FAMILY",
            compact = true,
            pinToFurnitureCenter = true,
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
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var houseId by remember(seed.id, seed.houseId) { mutableStateOf(seed.houseId ?: houses.firstOrNull()?.id) }
    var roomId by remember(seed.id, seed.roomId) { mutableStateOf(seed.roomId) }
    var furnitureId by remember(seed.id, seed.furnitureId) { mutableStateOf(seed.furnitureId) }
    var name by remember(seed.id) { mutableStateOf(seed.name) }
    var imageUrl by remember(seed.id) { mutableStateOf(seed.imageUrl) }
    var type by remember(seed.id) { mutableStateOf(seed.type.ifBlank { "OTHER" }) }
    var position by remember(seed.id) { mutableStateOf(seed.position) }
    var note by remember(seed.id) { mutableStateOf(seed.note) }
    var visibility by remember(seed.id) { mutableStateOf(seed.visibility.ifBlank { "FAMILY" }) }
    var uploading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showHousePick by remember { mutableStateOf(false) }
    var showRoomPick by remember { mutableStateOf(false) }
    var showFurnPick by remember { mutableStateOf(false) }

    var audienceLoaded by remember { mutableStateOf(false) }
    var audienceFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var audienceSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var audienceCanShare by remember { mutableStateOf(false) }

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
                val uploaded = env.api.postMultipart<UploadResult>("/file/upload", listOf(part))
                imageUrl = uploaded.url
            } catch (e: Exception) {
                context.itemToast(itemErrorText(e, "图片上传失败"))
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                uploading = false
            }
        }
    }

    val roomOptions = rooms.filter { it.houseId == houseId }
    val furnOptions = furnitures.filter { it.roomId == roomId }
    val houseName = houses.firstOrNull { it.id == houseId }?.name.orEmpty()
    val roomName = rooms.firstOrNull { it.id == roomId }?.name.orEmpty()
    val furnName = furnitures.firstOrNull { it.id == furnitureId }?.name.orEmpty()

    if (showHousePick) {
        ChoiceDialog(
            title = "请选择房子",
            options = houses.map { it.id as Long? to it.name },
            selected = houseId,
            onDismiss = { showHousePick = false },
            onSelect = { picked ->
                if (picked != houseId) {
                    houseId = picked
                    roomId = null
                    furnitureId = null
                }
            },
        )
    }
    if (showRoomPick) {
        ChoiceDialog(
            title = "请选择房间",
            options = roomOptions.map { it.id as Long? to it.name },
            selected = roomId,
            onDismiss = { showRoomPick = false },
            onSelect = { picked ->
                roomId = picked
                furnitureId = null
            },
            allowClear = true,
            clearLabel = "不选择房间",
        )
    }
    if (showFurnPick) {
        ChoiceDialog(
            title = "请选择家具",
            options = furnOptions.map { it.id as Long? to it.name },
            selected = furnitureId,
            onDismiss = { showFurnPick = false },
            onSelect = { furnitureId = it },
            allowClear = true,
            clearLabel = "不选择家具",
        )
    }

    EpDialog(
        title = if (seed.id != null) "编辑物品" else "添加物品",
        onDismiss = { if (!saving) onDismiss() },
        width = if (seed.compact) 420.dp else 480.dp,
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
                            val body = ItemPayload(
                                furnitureId = furnitureId,
                                roomId = roomId,
                                name = name.trim(),
                                aliases = if (seed.compact) null else seed.aliases,
                                position = position.trim().ifBlank { null },
                                imageUrl = if (seed.compact) seed.imageUrl.ifBlank { null } else imageUrl.trim().ifBlank { null },
                                type = type.ifBlank { "OTHER" },
                                visibility = visibility,
                                quantity = if (seed.compact) null else seed.quantity,
                                unit = if (seed.compact) null else seed.unit,
                                note = note.trim().ifBlank { null },
                                storedAt = if (seed.compact) null else seed.storedAt,
                                shelfLife = if (seed.compact) null else seed.shelfLife,
                                shelfLifeUnit = if (seed.compact) null else seed.shelfLifeUnit,
                                relX = if (furnitureId != null || seed.pinToFurnitureCenter) 0.5 else null,
                                relY = if (furnitureId != null || seed.pinToFurnitureCenter) 0.5 else null,
                            )
                            val savedId: Long = if (seed.id != null) {
                                env.api.put<Unit, ItemPayload>("/item/${seed.id}", body)
                                seed.id
                            } else {
                                env.api.post<FloorItem, ItemPayload>("/item", body).id
                            }
                            if (savedId > 0 && audienceLoaded && audienceCanShare) {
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
        if (!seed.compact) {
            EpField("房子") {
                PickerField(
                    value = houseName,
                    placeholder = "请选择房子",
                    onClick = { if (houses.isNotEmpty()) showHousePick = true },
                )
            }
            EpField("房间") {
                PickerField(
                    value = roomName,
                    placeholder = "请选择房间",
                    onClick = { if (roomOptions.isNotEmpty()) showRoomPick = true },
                    onClear = if (roomId != null) ({ roomId = null; furnitureId = null }) else null,
                )
            }
            EpField("家具") {
                PickerField(
                    value = furnName,
                    placeholder = "请选择家具",
                    onClick = { if (furnOptions.isNotEmpty()) showFurnPick = true },
                    onClear = if (furnitureId != null) ({ furnitureId = null }) else null,
                )
            }
        }
        EpField("物品名") {
            EpInput(value = name, onValueChange = { name = it }, placeholder = "如：工具箱")
        }
        if (!seed.compact) {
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
        EpField("位置") {
            EpInput(value = position, onValueChange = { position = it }, placeholder = "如：最上层抽屉/台面/挂墙")
        }
        EpField("备注") {
            EpInput(value = note, onValueChange = { note = it }, singleLine = false, minHeight = 64.dp, maxLines = 3)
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
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    ItemFormDialog(
        seed = floorItemToSeed(item, furnitureId, floorPlan),
        houses = emptyList(),
        rooms = emptyList(),
        furnitures = floorPlan.furnitures,
        onDismiss = onDismiss,
        onSaved = onSaved,
    )
}

// ---------- 批量编辑所属家具 ----------

@Composable
fun BatchFurnDialog(
    selectedIds: List<Long>,
    furnitures: List<Furniture>,
    rooms: List<Room>,
    onDismiss: () -> Unit,
    onApplied: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    var furnitureId by remember { mutableStateOf<Long?>(null) }
    var showPick by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val labelOf = { f: Furniture ->
        val rn = rooms.firstOrNull { it.id == f.roomId }?.name
        if (f.roomId != null && rn != null) "${f.name}（$rn）" else "${f.name}（仓库）"
    }
    val currentLabel = furnitures.firstOrNull { it.id == furnitureId }?.let(labelOf).orEmpty()

    if (showPick) {
        ChoiceDialog(
            title = "请选择家具",
            options = furnitures.map { it.id as Long? to labelOf(it) },
            selected = furnitureId,
            onDismiss = { showPick = false },
            onSelect = { furnitureId = it },
            allowClear = true,
            clearLabel = "留空（移出家具 / 解除归属）",
        )
    }

    EpDialog(
        title = "编辑所属家具",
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
                            env.api.put<Unit, ItemBatchPayload>(
                                "/item/batch/furniture",
                                ItemBatchPayload(ids = selectedIds, furnitureId = furnitureId),
                            )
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
            )
        },
    ) {
        EpField("家具") {
            PickerField(
                value = currentLabel,
                placeholder = "请选择家具",
                onClick = { showPick = true },
                onClear = if (furnitureId != null) ({ furnitureId = null }) else null,
            )
        }
        Text(
            text = "选择家具后，所选物品将归入该家具；留空则移出家具（解除归属）",
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 19.sp,
        )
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
    var candidates by remember { mutableStateOf<List<FamilySummary>>(emptyList()) }
    var checked by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(house.id) {
        loading = true
        try {
            val currentFamilyId = env.session.currentUserSnapshot()?.familyId
            val families = env.api.get<List<FamilySummary>>("/auth/families")
            candidates = families.filter { it.familyId != currentFamilyId }
            val shares = env.api.get<List<HouseShare>>("/item/house/${house.id}/shares")
            checked = shares.map { it.familyId }.toSet()
        } catch (_: Exception) {
            candidates = emptyList()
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
                    if (saving) return@EpButton
                    saving = true
                    scope.launch {
                        try {
                            env.api.put<Unit, HouseSharePayload>(
                                "/item/house/${house.id}/shares",
                                HouseSharePayload(familyIds = checked.toList()),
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
        if (loading) {
            Text(text = "加载中...", color = palette.text2, fontSize = 13.sp)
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
                            .epClickable {
                                checked = if (on) checked - f.familyId else checked + f.familyId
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

@Composable
fun AiRegisterDialog(
    text: String,
    onTextChange: (String) -> Unit,
    reply: String?,
    putting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    EpDialog(
        title = "AI 智能登记物品",
        onDismiss = { if (!putting) onDismiss() },
        width = 480.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, enabled = !putting, dialog = true, kind = EpButtonKind.Default)
            EpButton(
                text = "登记",
                onClick = onConfirm,
                enabled = !putting && text.isNotBlank(),
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = putting,
            )
        },
    ) {
        Text(
            text = "用一句话描述物品和位置(如\"把剪刀放在厨房上层的抽屉里\");之前登记过的会自动更新位置,新物品则新增一条,登记后还能随时手动修正。",
            color = palette.text2,
            fontSize = 13.sp,
            lineHeight = 21.sp,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        EpInput(
            value = text,
            onValueChange = { onTextChange(it.take(200)) },
            singleLine = false,
            minHeight = 84.dp,
            maxLines = 4,
            maxLength = 200,
            placeholder = "如:把剪刀放在厨房上层的抽屉里",
        )
        if (!reply.isNullOrBlank()) {
            Text(
                text = reply,
                color = palette.text,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card2)
                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

// ---------- 家具下的物品管理 ----------

@Composable
fun FurnItemsDialog(
    furnitureId: Long,
    floorPlan: FloorPlanData,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val furniture = floorPlan.furnitures.firstOrNull { it.id == furnitureId }
    val items = floorPlan.items.filter { it.furnitureId == furnitureId }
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
            furnitureId = furnitureId,
            floorPlan = floorPlan,
            onDismiss = { showItemDialog = false; editingItem = null },
            onSaved = { onSaved() },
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
                        env.api.delete<Unit>("/item/${target.id}")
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
        title = if (furniture != null) "${furniture.name} - 物品" else "物品",
        onDismiss = onDismiss,
        width = 560.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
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
        }
        if (items.isEmpty()) {
            Text(
                text = "还没有物品，点右上角添加吧",
                color = palette.text2,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            items.forEach { it ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = it.name,
                                color = palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            EpTag(text = itemTypeLabel(it.type), kind = EpTagKind.Default)
                        }
                        val sub = listOfNotNull(it.position?.takeIf { v -> v.isNotBlank() }, it.note?.takeIf { v -> v.isNotBlank() })
                        if (sub.isNotEmpty()) {
                            Text(
                                text = sub.joinToString(" · "),
                                color = palette.text2,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    EpButton(text = "编辑", onClick = { editingItem = it; showItemDialog = true }, small = true, kind = EpButtonKind.Text)
                    EpButton(text = "删除", onClick = { deletingItem = it }, small = true, kind = EpButtonKind.DangerText)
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
                                    env.api.put<Unit, FurniturePayload>(
                                        "/item/furniture/${furnitureId}",
                                        FurniturePayload(
                                            name = editName.trim(),
                                            type = editType.trim().ifBlank { null },
                                            note = editNote.trim().ifBlank { null },
                                        ),
                                    )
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
