package top.ihomy.app.nativeclient.features.kitchen

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.abs
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.item.canModifyHouseItem

private val INGREDIENT_UNITS = listOf("个", "斤", "瓶", "袋", "克", "千克", "升", "毫升", "把", "根", "盒", "包")

private val SHELF_LIFE_UNITS = linkedMapOf(
    "HOUR" to "小时",
    "DAY" to "天",
    "MONTH" to "月",
)

private val TAKE_QUICK_PRESETS = listOf(1.0, 5.0, 10.0)
private val TAKE_RATIOS = listOf(0.25, 0.33, 0.5, 0.66, 0.75, 1.0)

private data class IngredientFormState(
    val id: Long? = null,
    val aliases: String? = null,
    val position: String? = null,
    val name: String = "",
    val imageUrl: String = "",
    val quantityText: String = "",
    val unit: String = "",
    val locationPath: List<Long> = emptyList(),
    val note: String = "",
    val storedAt: String = "",
    val shelfLifeText: String = "",
    val shelfLifeUnit: String = "DAY",
)

private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0

/** 快捷取出数量：1/5/10 + 总数的 25%/33%/50%/66%/75%/100%，去重排序。 */
private fun quickTakeAmounts(total: Double?): List<Double> {
    val out = mutableListOf<Double>()
    fun add(value: Double) {
        if (value.isFinite() && value > 0.0 && out.none { abs(it - value) < 1e-9 }) out.add(value)
    }
    TAKE_QUICK_PRESETS.forEach { add(it) }
    if (total != null && total.isFinite() && total > 0.0) {
        TAKE_RATIOS.forEach { p ->
            val v = round2(total * p)
            if (v > 0.0) add(v)
        }
    }
    return out.sorted()
}

/** 滑块吸附点：左 1，右侧为总数的 25%/33%/50%/66%/75%/100%。 */
private fun takeSliderStops(total: Double?): List<Double> {
    val stops = mutableListOf<Double>()
    fun add(value: Double?) {
        if (value != null && value.isFinite() && value >= 1.0 && stops.none { abs(it - value) < 1e-9 }) {
            stops.add(value)
        }
    }
    add(1.0)
    if (total != null && total.isFinite() && total > 1.0) {
        TAKE_RATIOS.forEach { p -> add(round2(total * p)) }
    }
    return stops.sorted()
}

private fun snapToStop(value: Double, stops: List<Double>): Double {
    if (stops.isEmpty()) return value
    var nearest = stops.first()
    var minDist = Double.MAX_VALUE
    for (stop in stops) {
        val d = abs(stop - value)
        if (d < minDist) {
            minDist = d
            nearest = stop
        }
    }
    return nearest
}

/** 默认位置：优先已摆放进房间的冰箱，其次名称含「厨房」的房间，再次房间级。 */
private fun resolveDefaultLocation(
    houses: List<ItemHouse>,
    rooms: List<ItemRoom>,
    furnitures: List<ItemFurniture>,
): List<Long> {
    val fridge = furnitures.firstOrNull { f ->
        val typeHit = f.type?.contains("冰箱") == true
        val nameHit = f.name.contains("冰箱")
        (typeHit || nameHit) && f.roomId != null
    }
    if (fridge != null && fridge.roomId != null) {
        val room = rooms.firstOrNull { it.id == fridge.roomId }
        val house = room?.let { r -> houses.firstOrNull { it.id == r.houseId } }
        if (house != null && room != null) {
            return listOf(house.id, room.id, fridge.id)
        }
    }
    val kitchenRoom = rooms.firstOrNull { it.name.contains("厨房") }
    if (kitchenRoom != null) {
        val house = houses.firstOrNull { it.id == kitchenRoom.houseId }
        val furn = furnitures.firstOrNull { it.roomId == kitchenRoom.id }
        if (house != null && furn != null) {
            return listOf(house.id, kitchenRoom.id, furn.id)
        }
        if (house != null) {
            return listOf(house.id, kitchenRoom.id)
        }
    }
    return emptyList()
}

/**
 * 食材（素材）页：横向食材条 + 搜索 + 添加/编辑弹窗 + 取出弹窗。
 * 对应 frontend/src/views/kitchen/Ingredient.vue。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KitchenIngredientsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.role) {
        IngredientsContent(onBack)
    }
}

@Composable
private fun IngredientsContent(onBack: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val compact = LocalConfiguration.current.screenWidthDp <= 600
    val loggedIn = env.session.isLoggedIn

    var items by remember { mutableStateOf(listOf<IngredientItem>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var keyword by remember { mutableStateOf("") }
    var refreshKey by remember { mutableIntStateOf(0) }

    var houses by remember { mutableStateOf(listOf<ItemHouse>()) }
    var rooms by remember { mutableStateOf(listOf<ItemRoom>()) }
    var furnitures by remember { mutableStateOf(listOf<ItemFurniture>()) }
    val sharedHouses = remember(houses) { houses.filter { it.shared }.map { it.id }.toSet() }
    val user = env.session.currentUserSnapshot()
    fun writable(item: IngredientItem) = loggedIn && canModifyHouseItem(
        user?.id, user?.familyId, env.session.isOwner,
        item.familyId, item.createdBy, item.visibility, item.houseId, sharedHouses,
    )

    var editorOpen by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(IngredientFormState()) }
    var unitPickerOpen by remember { mutableStateOf(false) }
    var unitCustom by remember { mutableStateOf("") }
    var locationExpanded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }

    var takeItem by remember { mutableStateOf<IngredientItem?>(null) }
    var takeAmountText by remember { mutableStateOf("1") }
    var takeSaving by remember { mutableStateOf(false) }
    var takingOneId by remember { mutableStateOf<Long?>(null) }

    var deleteTarget by remember { mutableStateOf<IngredientItem?>(null) }
    var deleting by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun locationLabel(path: List<Long>): String {
        val house = houses.firstOrNull { it.id == path.getOrNull(0) }
        val room = rooms.firstOrNull { it.id == path.getOrNull(1) }
        val furniture = furnitures.firstOrNull { it.id == path.getOrNull(2) }
        return listOfNotNull(house?.name, room?.name, furniture?.name)
            .filter { it.isNotBlank() }
            .joinToString(" / ")
    }

    fun openAdd() {
        form = IngredientFormState(
            storedAt = nowDateTimeString(),
            locationPath = resolveDefaultLocation(houses, rooms, furnitures),
            shelfLifeUnit = "DAY",
        )
        locationExpanded = false
        unitPickerOpen = false
        editorOpen = true
    }

    fun openEdit(item: IngredientItem) {
        if (!writable(item)) return
        val furnitureId = item.furnitureId
        val roomId = item.roomId
        val houseId = item.houseId
        val path = if (furnitureId != null && roomId != null && houseId != null) {
            listOf(houseId, roomId, furnitureId)
        } else {
            emptyList()
        }
        form = IngredientFormState(
            id = item.id,
            aliases = item.aliases,
            position = item.position,
            name = item.name,
            imageUrl = item.imageUrl.orEmpty(),
            quantityText = item.quantityValue()?.let { formatQty(it) }.orEmpty(),
            unit = item.unit.orEmpty(),
            locationPath = path,
            note = item.note.orEmpty(),
            storedAt = item.storedAt.orEmpty(),
            shelfLifeText = item.shelfLife?.toString().orEmpty(),
            shelfLifeUnit = item.shelfLifeUnit?.takeIf { it.isNotBlank() } ?: "DAY",
        )
        locationExpanded = false
        unitPickerOpen = false
        editorOpen = true
    }

    fun openTake(item: IngredientItem) {
        if (!writable(item) || takingOneId != null) return
        takeItem = item
        takeAmountText = "1"
    }

    fun saveIngredient() {
        if (form.name.trim().isEmpty()) {
            toast("请填写食材名称")
            return
        }
        if (!loggedIn || saving || uploading) return
        val snapshot = form
        saving = true
        scope.launch {
            try {
                val quantity = parsePositiveDouble(snapshot.quantityText)?.takeIf { it.isFinite() && it >= 0.0 }
                val shelfLife = snapshot.shelfLifeText.trim().toIntOrNull()?.coerceAtLeast(0)
                val furnitureId = if (snapshot.locationPath.size == 3) snapshot.locationPath[2] else null
                val payload = ItemPayload(
                    name = snapshot.name.trim(),
                    aliases = snapshot.aliases,
                    position = snapshot.position,
                    imageUrl = snapshot.imageUrl,
                    type = "INGREDIENT",
                    quantity = quantity,
                    unit = snapshot.unit,
                    furnitureId = furnitureId,
                    note = snapshot.note,
                    storedAt = snapshot.storedAt.takeIf { it.isNotBlank() },
                    shelfLife = shelfLife,
                    shelfLifeUnit = snapshot.shelfLifeUnit,
                )
                if (snapshot.id != null) {
                    env.api.put<Unit, ItemPayload>("/item/${snapshot.id}", payload)
                } else {
                    env.api.post<Unit, ItemPayload>("/item", payload)
                }
                toast("已保存")
                editorOpen = false
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun confirmTake() {
        val target = takeItem ?: return
        if (!writable(target) || takeSaving || takingOneId != null) return
        val total = target.quantityValue()
        val amount = parsePositiveDouble(takeAmountText)
        if (amount == null || amount <= 0.0) {
            toast("请输入取出数量")
            return
        }
        if (total != null && amount > total) {
            toast("取出数量不能超过现有数量")
            return
        }
        takeSaving = true
        scope.launch {
            try {
                env.api.post<Unit, TakePayload>("/item/${target.id}/take", TakePayload(amount))
                toast("取出成功")
                takeItem = null
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "取出失败")
            } finally {
                takeSaving = false
            }
        }
    }

    fun takeOne(item: IngredientItem) {
        val quantity = item.quantityValue()
        if (!writable(item) || takingOneId != null || takeSaving) return
        if (quantity == null || quantity < 1.0) return
        takingOneId = item.id
        scope.launch {
            try {
                env.api.post<Unit, TakePayload>("/item/${item.id}/take", TakePayload(1.0))
                toast("取出成功")
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "取出失败")
            } finally {
                takingOneId = null
            }
        }
    }

    fun confirmDelete() {
        val target = deleteTarget ?: return
        if (deleting || !writable(target)) return
        deleting = true
        scope.launch {
            try {
                env.api.delete<Unit>("/item/${target.id}")
                toast("已删除")
                deleteTarget = null
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                deleting = false
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || uploading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                val url = uploadPickedMedia(context, env.api, uri, video = false)
                form = form.copy(imageUrl = url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                uploading = false
            }
        }
    }

    // 列表：搜索关键字变化或刷新时重新拉取
    LaunchedEffect(keyword, refreshKey) {
        if (!loggedIn) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            if (keyword.isNotBlank()) delay(250)
            val query = mutableMapOf<String, String?>("type" to "INGREDIENT")
            if (keyword.isNotBlank()) query["keyword"] = keyword.trim()
            items = env.api.get<List<IngredientItem>>("/item/list", query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "食材加载失败"
        } finally {
            loading = false
        }
    }

    // 房间和家具接口均支持不传父级，直接获取当前家庭可见的完整位置树。
    LaunchedEffect(loggedIn) {
        if (!loggedIn) return@LaunchedEffect
        try {
            try {
                env.api.get<ItemFurniture>("/item/furniture/default-fridge")
            } catch (e: ApiError) {
                // 已有位置仍可独立选择。
            }
            coroutineScope {
                val hs = async { env.api.get<List<ItemHouse>>("/item/house/list") }
                val rs = async { env.api.get<List<ItemRoom>>("/item/room/list") }
                val fs = async { env.api.get<List<ItemFurniture>>("/item/furniture/list") }
                houses = hs.await()
                rooms = rs.await()
                furnitures = fs.await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toast((e as? ApiError)?.userMessage ?: "存放位置加载失败")
        }
    }

    EpScaffold(
        title = "食材",
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        WebToolbar {
            if (device.isTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EpTabletToolbarActions(
                        title = "食材",
                        webPath = null,
                        onOpenWeb = null,
                        onRefresh = { refreshKey++ },
                    )
                    Box(modifier = Modifier.width(300.dp)) {
                        IngredientSearchInput(value = keyword, onValueChange = { keyword = it })
                    }
                    Spacer(Modifier.weight(1f))
                    ToolbarRight {
                        if (loggedIn) {
                            EpButton(
                                text = "添加素材",
                                onClick = { openAdd() },
                                kind = EpButtonKind.Primary,
                            )
                        }
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val reserved = if (loggedIn) 130.dp else 0.dp
                    val inputWidth = (maxWidth - reserved).coerceAtMost(300.dp).coerceAtLeast(120.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(modifier = Modifier.width(inputWidth)) {
                            IngredientSearchInput(value = keyword, onValueChange = { keyword = it })
                        }
                        Spacer(Modifier.weight(1f))
                        ToolbarRight {
                            if (loggedIn) {
                                EpButton(
                                    text = "添加素材",
                                    onClick = { openAdd() },
                                    kind = EpButtonKind.Primary,
                                )
                            }
                        }
                    }
                }
            }
        }

        when {
            loading && items.isEmpty() -> LoadingState()
            !loggedIn -> EmptyState("登录后即可查看和管理食材")
            error != null -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            items.isEmpty() -> EmptyState(if (keyword.isBlank()) "还没有食材，点击右上角添加素材" else "没有符合条件的食材")
            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items.forEach { item ->
                        IngredientBar(
                            item = item,
                            compact = compact,
                            writable = writable(item),
                            takingOne = takingOneId == item.id,
                            onOpenTake = { openTake(item) },
                            onTakeOne = { takeOne(item) },
                            onEdit = { openEdit(item) },
                            onDelete = { deleteTarget = item },
                        )
                    }
                }
            }
        }
    }

    // ---------- 编辑/添加弹窗 ----------
    if (editorOpen) {
        val locationText = locationLabel(form.locationPath)
        EpDialog(
            title = if (form.id != null) "编辑食材" else "添加素材",
            onDismiss = { if (!saving && !uploading) editorOpen = false },
            width = 500.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { editorOpen = false },
                    kind = EpButtonKind.Default,
                    enabled = !saving && !uploading,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { saveIngredient() },
                    kind = EpButtonKind.Primary,
                    enabled = !saving && !uploading,
                    loading = saving,
                    dialog = true,
                )
            },
        ) {
            EpField("食材图片") {
                if (form.imageUrl.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(width = 200.dp, height = 140.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable(enabled = !uploading) { imagePicker.launch("image/*") },
                    ) {
                        AsyncImage(
                            model = AppConfig.fileUrl(form.imageUrl),
                            contentDescription = form.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    EpButton(
                        text = "食材图片",
                        onClick = { imagePicker.launch("image/*") },
                        enabled = !uploading,
                    )
                }
            }

            EpField("食材名") {
                EpInput(
                    value = form.name,
                    onValueChange = { form = form.copy(name = it) },
                    placeholder = "食材名",
                    maxLength = 100,
                )
            }

            if (!compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        IngredientQuantityField(
                            value = form.quantityText,
                            onValueChange = { form = form.copy(quantityText = it) },
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        IngredientUnitField(
                            value = form.unit,
                            onOpen = {
                                unitCustom = ""
                                unitPickerOpen = true
                            },
                        )
                    }
                }
            } else {
                IngredientQuantityField(
                    value = form.quantityText,
                    onValueChange = { form = form.copy(quantityText = it) },
                )
                IngredientUnitField(
                    value = form.unit,
                    onOpen = {
                        unitCustom = ""
                        unitPickerOpen = true
                    },
                )
            }

            EpField("存入时间") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        EpInput(
                            value = form.storedAt,
                            onValueChange = { form = form.copy(storedAt = it) },
                            placeholder = "选择存入时间",
                            clearable = true,
                        )
                    }
                    EpButton(
                        text = "现在",
                        onClick = { form = form.copy(storedAt = nowDateTimeString()) },
                        small = true,
                    )
                }
            }

            if (!compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        IngredientShelfLifeField(
                            value = form.shelfLifeText,
                            onValueChange = { form = form.copy(shelfLifeText = it) },
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        RecipeSelectField(
                            label = "保质期单位",
                            value = form.shelfLifeUnit,
                            options = SHELF_LIFE_UNITS,
                            onSelect = { form = form.copy(shelfLifeUnit = it) },
                        )
                    }
                }
            } else {
                IngredientShelfLifeField(
                    value = form.shelfLifeText,
                    onValueChange = { form = form.copy(shelfLifeText = it) },
                )
                RecipeSelectField(
                    label = "保质期单位",
                    value = form.shelfLifeUnit,
                    options = SHELF_LIFE_UNITS,
                    onSelect = { form = form.copy(shelfLifeUnit = it) },
                )
            }

            EpField("存放位置") {
                SelectLikeBox(
                    text = locationText.ifBlank { "选择存放位置(可选)" },
                    placeholder = locationText.isBlank(),
                    onClick = { locationExpanded = !locationExpanded },
                )
                if (locationExpanded) {
                    LocationPanel(
                        houses = houses,
                        rooms = rooms,
                        furnitures = furnitures,
                        path = form.locationPath,
                        onPathChange = { form = form.copy(locationPath = it) },
                    )
                }
            }

            EpField("步骤说明") {
                EpInput(
                    value = form.note,
                    onValueChange = { form = form.copy(note = it) },
                    singleLine = false,
                    minHeight = 60.dp,
                    maxLines = 2,
                    maxLength = 500,
                )
            }
        }
    }

    // ---------- 单位选择弹窗 ----------
    if (unitPickerOpen) {
        EpDialog(
            title = "单位",
            onDismiss = { unitPickerOpen = false },
            width = 420.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    EpInput(
                        value = unitCustom,
                        onValueChange = { unitCustom = it },
                        placeholder = "自定义单位",
                        maxLength = 20,
                    )
                }
                EpButton(
                    text = "使用",
                    onClick = {
                        val value = unitCustom.trim()
                        if (value.isNotEmpty()) {
                            form = form.copy(unit = value)
                            unitPickerOpen = false
                        }
                    },
                    kind = EpButtonKind.Primary,
                    enabled = unitCustom.isNotBlank(),
                    dialog = true,
                )
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                INGREDIENT_UNITS.forEach { unit ->
                    ChoiceChip(
                        text = unit,
                        selected = form.unit == unit,
                        onClick = {
                            form = form.copy(unit = unit)
                            unitPickerOpen = false
                        },
                    )
                }
                if (form.unit.isNotBlank()) {
                    ChoiceChip(
                        text = "清空",
                        selected = false,
                        onClick = {
                            form = form.copy(unit = "")
                            unitPickerOpen = false
                        },
                    )
                }
            }
        }
    }

    // ---------- 取出弹窗 ----------
    if (takeItem != null) {
        val takeTarget = takeItem!!
        val total = takeTarget.quantityValue()
        val quickAmounts = quickTakeAmounts(total)
        val stops = takeSliderStops(total)
        val sliderMax = if (total != null && total > 1.0) total else 1.0
        val currentAmount = parsePositiveDouble(takeAmountText)
        val sliderValue = ((currentAmount ?: 1.0).coerceIn(1.0, sliderMax)).toFloat()
        EpDialog(
            title = "取出",
            onDismiss = { if (!takeSaving) takeItem = null },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { takeItem = null },
                    kind = EpButtonKind.Default,
                    enabled = !takeSaving,
                    dialog = true,
                )
                EpButton(
                    text = "取出",
                    onClick = { confirmTake() },
                    kind = EpButtonKind.Primary,
                    loading = takeSaving,
                    dialog = true,
                )
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "当前数量：",
                    color = palette.text2,
                    fontSize = 13.sp,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    text = total?.let { formatQty(it) } ?: "—",
                    color = palette.primary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                if (!takeTarget.unit.isNullOrBlank()) {
                    Text(
                        text = takeTarget.unit,
                        color = palette.text2,
                        fontSize = 13.sp,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            EpField("取出数量") {
                EpInput(
                    value = takeAmountText,
                    onValueChange = { takeAmountText = filterDecimalInput(it, 2) },
                    singleLine = true,
                    keyboardType = KeyboardType.Decimal,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickAmounts.forEach { q ->
                    ChoiceChip(
                        text = formatQty(q),
                        selected = currentAmount != null && abs(currentAmount - q) < 0.005,
                        onClick = { takeAmountText = formatQty(q) },
                    )
                }
            }
            if (sliderMax > 1.0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, start = 6.dp, end = 6.dp, bottom = 10.dp),
                ) {
                    Slider(
                        value = sliderValue,
                        onValueChange = { raw ->
                            val snapped = snapToStop(raw.toDouble(), stops)
                            takeAmountText = formatQty(snapped)
                        },
                        valueRange = 1f..sliderMax.toFloat(),
                        enabled = !takeSaving,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.primary,
                            activeTrackColor = palette.primary,
                            inactiveTrackColor = palette.border,
                        ),
                        modifier = Modifier.fillMaxWidth().height(28.dp),
                    )
                }
            }
        }
    }

    // ---------- 删除确认 ----------
    if (deleteTarget != null) {
        EpConfirmDialog(
            title = "提示",
            message = "确定删除这道菜谱吗？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = { confirmDelete() },
            busy = deleting,
        )
    }
}

@Composable
private fun IngredientSearchInput(
    value: String,
    onValueChange: (String) -> Unit,
) {
    val palette = LocalPalette.current
    EpInput(
        value = value,
        onValueChange = onValueChange,
        placeholder = "食材名",
        clearable = true,
        leading = {
            WebGlyphIcon(
                glyph = WebGlyph.Search,
                tint = palette.text3,
                size = 16.dp,
            )
        },
    )
}

@Composable
private fun IngredientBar(
    item: IngredientItem,
    compact: Boolean,
    writable: Boolean,
    takingOne: Boolean,
    onOpenTake: () -> Unit,
    onTakeOne: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val shadowColor = if (palette.isDark) Color(0x66000000) else Color(0x0F000000)
    val quantity = item.quantityValue()
    val warn = ingredientWarnInfo(item)
    val controls: @Composable () -> Unit = {
            Row(
                modifier = Modifier.padding(horizontal = if (compact) 0.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CircleActionButton(
                    glyph = null,
                    text = "−",
                    tint = if (quantity != null && quantity >= 1.0) palette.text2 else palette.text3,
                    enabled = quantity != null && quantity >= 1.0 && !takingOne,
                    onClick = onTakeOne,
                )
                CircleActionButton(
                    glyph = EpGlyph.Edit,
                    text = null,
                    tint = palette.text2,
                    enabled = true,
                    onClick = onEdit,
                )
                CircleActionButton(
                    glyph = EpGlyph.Delete,
                    text = null,
                    tint = palette.danger,
                    enabled = true,
                    danger = true,
                    onClick = onDelete,
                )
            }
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact && warn != null) 158.dp else if (compact || !writable) 128.dp else 98.dp)
            .shadow(4.dp, shape, clip = false, ambientColor = shadowColor, spotColor = shadowColor)
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape)
            .then(if (writable) Modifier.epClickable { onOpenTake() } else Modifier),
    ) {
        val imageWidth = maxWidth * (if (compact) 0.3f else 0.3333f)
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(imageWidth)
                    .fillMaxHeight()
                    .background(palette.card2),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = AppConfig.fileUrl(item.imageUrl),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    BowlGlyph(tint = palette.primary.copy(alpha = 0.55f), size = 24.dp)
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.5f to Color.Transparent,
                                1.0f to palette.card,
                            ),
                        ),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(
                        horizontal = if (compact) 14.dp else 16.dp,
                        vertical = if (compact) 10.dp else 8.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.name,
                        color = palette.text,
                        fontSize = if (compact) 16.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (warn != null && !compact) {
                        WarnBadge(warn)
                    }
                }
                if (compact && warn != null) WarnBadge(warn)
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (quantity != null) {
                        Text(
                            text = formatQty(quantity),
                            color = palette.primary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (!item.unit.isNullOrBlank()) {
                        Text(
                            text = item.unit,
                            color = palette.text2,
                            fontSize = 12.sp,
                        )
                    }
                    if (quantity == null && item.unit.isNullOrBlank()) {
                        Text(
                            text = "—",
                            color = palette.text3,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (!item.houseName.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        LocationGlyph(tint = palette.text2, size = 12.dp)
                        val parts = listOfNotNull(item.houseName, item.roomName, item.furnitureName)
                            .filter { it.isNotBlank() }
                        Text(
                            text = parts.joinToString(" "),
                            color = palette.text2,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (compact && writable) controls()
                if (!writable) Text("只读", fontSize = 11.sp, color = palette.text2)
            }
            if (!compact && writable) controls()
        }
    }
}

@Composable
private fun WarnBadge(info: WarnInfo) {
    val palette = LocalPalette.current
    val foreground = when (info.level) {
        "red" -> palette.danger
        "yellow" -> palette.warning
        else -> palette.green
    }
    val background = when (info.level) {
        "red" -> palette.danger.copy(alpha = 0.14f)
        "yellow" -> palette.warning.copy(alpha = 0.16f)
        else -> palette.green.copy(alpha = 0.14f)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = info.text,
            color = foreground,
            fontSize = 11.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun CircleActionButton(
    glyph: EpGlyph?,
    text: String?,
    tint: Color,
    enabled: Boolean,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = CircleShape
    val background = when {
        danger -> palette.danger.copy(alpha = if (enabled) 0.10f else 0.05f)
        !enabled -> palette.card2
        else -> palette.card
    }
    val borderColor = if (danger) palette.danger.copy(alpha = if (enabled) 0.35f else 0.20f) else palette.border
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(shape)
            .background(background, shape)
            .border(1.dp, borderColor, shape)
            .semantics {
                contentDescription = when (glyph) {
                    EpGlyph.Edit -> "编辑食材"
                    EpGlyph.Delete -> "删除食材"
                    else -> "取出一份"
                }
            }
            .epClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (glyph != null) {
            EpGlyphIcon(glyph = glyph, tint = tint, size = 14.dp)
        } else {
            Text(
                text = text.orEmpty(),
                color = tint,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SelectLikeBox(
    text: String,
    placeholder: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val inputBg = palette.card
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            color = if (placeholder) palette.text3 else palette.text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 20.dp),
        )
        WebGlyphIcon(
            glyph = WebGlyph.ChevronDown,
            tint = palette.text3,
            modifier = Modifier.align(Alignment.CenterEnd),
            size = 14.dp,
        )
    }
}

@Composable
private fun IngredientQuantityField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    EpField("用量") {
        EpInput(
            value = value,
            onValueChange = { onValueChange(filterDecimalInput(it, 2)) },
            singleLine = true,
            keyboardType = KeyboardType.Decimal,
        )
    }
}

@Composable
private fun IngredientUnitField(
    value: String,
    onOpen: () -> Unit,
) {
    EpField("单位") {
        SelectLikeBox(
            text = value.ifBlank { "单位" },
            placeholder = value.isBlank(),
            onClick = onOpen,
        )
    }
}

@Composable
private fun IngredientShelfLifeField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    EpField("保质期") {
        EpInput(
            value = value,
            onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() }.take(6)) },
            singleLine = true,
            keyboardType = KeyboardType.Number,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationPanel(
    houses: List<ItemHouse>,
    rooms: List<ItemRoom>,
    furnitures: List<ItemFurniture>,
    path: List<Long>,
    onPathChange: (List<Long>) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val selectedHouse = path.getOrNull(0)
    val selectedRoom = path.getOrNull(1)
    val selectedFurniture = path.getOrNull(2)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(shape)
            .background(palette.card2, shape)
            .border(1.dp, palette.border, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (houses.isEmpty()) {
            Text(
                text = "暂无可用位置",
                color = palette.text3,
                fontSize = 12.sp,
            )
        } else {
            LocationGroup(label = "房子") {
                houses.forEach { house ->
                    ChoiceChip(
                        text = house.name,
                        selected = selectedHouse == house.id,
                        onClick = { onPathChange(listOf(house.id)) },
                    )
                }
            }
            val houseId = selectedHouse
            if (houseId != null) {
                val houseRooms = rooms.filter { it.houseId == houseId }
                if (houseRooms.isNotEmpty()) {
                    LocationGroup(label = "房间") {
                        houseRooms.forEach { room ->
                            ChoiceChip(
                                text = room.name,
                                selected = selectedRoom == room.id,
                                onClick = { onPathChange(listOf(houseId, room.id)) },
                            )
                        }
                    }
                }
                val roomId = selectedRoom
                if (roomId != null) {
                    val roomFurnitures = furnitures.filter { it.roomId == roomId }
                    if (roomFurnitures.isNotEmpty()) {
                        LocationGroup(label = "家具") {
                            roomFurnitures.forEach { furniture ->
                                ChoiceChip(
                                    text = furniture.name,
                                    selected = selectedFurniture == furniture.id,
                                    onClick = {
                                        val next = if (selectedFurniture == furniture.id) {
                                            listOf(houseId, roomId)
                                        } else {
                                            listOf(houseId, roomId, furniture.id)
                                        }
                                        onPathChange(next)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (path.isNotEmpty()) {
                ChoiceChip(
                    text = "清空位置",
                    selected = false,
                    onClick = { onPathChange(emptyList()) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationGroup(
    label: String,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            color = palette.text3,
            fontSize = 12.sp,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}
