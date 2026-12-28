package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as rowsFor
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.serialization.json.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpHeaderTextAction
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpBreadcrumb
import top.ihomy.app.nativeclient.core.design.EpHeaderIconAction
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

private sealed interface ItemDeleteTarget {
    data class HouseDelete(val value: House) : ItemDeleteTarget
    data class RoomDelete(val value: Room) : ItemDeleteTarget
    data class FurnitureDelete(val value: Furniture) : ItemDeleteTarget
    data class ItemDelete(val value: ItemRow) : ItemDeleteTarget
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialSearch: Boolean = false,
    initialMap: Boolean = false,
    initialItemId: Long? = null,
) {
    val env = LocalEnvironment.current
    val session = env.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.role, initialSearch, initialMap, initialItemId) {
        var listMode by rememberSaveable { mutableStateOf(false) }
        val commands = remember { ItemCommands(env.api) }
        CompositionLocalProvider(LocalItemCommands provides commands) {
            key(commands.epoch) {
                if (listMode) {
                    BackHandler { listMode = false }
                    ItemListScreen { listMode = false }
                } else {
                    FloorPlanScreen(
                        onBack = onBack,
                        onOpenList = { listMode = true },
                        focusedSearch = initialSearch || initialItemId != null,
                        initialMap = initialMap && initialItemId == null,
                        initialItemId = initialItemId,
                    )
                }
            }
            ItemCommandDialogs(commands)
            VerifyItemSession(commands)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemListScreen(onBack: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val commands = LocalItemCommands.current
    val loggedIn = env.session.isLoggedIn
    val canShare = env.session.isOwner

    var tab by rememberSaveable { mutableStateOf("houses") }
    var houses by remember { mutableStateOf<List<House>>(emptyList()) }
    var rooms by remember { mutableStateOf<List<Room>>(emptyList()) }
    var furnitures by remember { mutableStateOf<List<Furniture>>(emptyList()) }
    var items by remember { mutableStateOf<List<ItemRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    var keyword by remember { mutableStateOf("") }
    var appliedKeyword by remember { mutableStateOf("") }

    var roomHouseFilter by remember { mutableStateOf<Long?>(null) }
    var roomFilter by remember { mutableStateOf<Long?>(null) }
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var locationFilter by remember { mutableStateOf<String?>(null) }
    var choosingType by remember { mutableStateOf(false) }
    var choosingFilter by remember { mutableStateOf(false) }
    var showHouseFilter by remember { mutableStateOf(false) }
    var showRoomFilter by remember { mutableStateOf(false) }

    var selectMode by remember { mutableStateOf(false) }
    var pickedRows by remember { mutableStateOf<Map<Long,ItemRow>>(emptyMap()) }
    val selectedIds = pickedRows.keys
    var located by remember { mutableStateOf<ItemRow?>(null) }

    var editingHouse by remember { mutableStateOf<House?>(null) }
    var showHouseDialog by remember { mutableStateOf(false) }
    var editingRoom by remember { mutableStateOf<Room?>(null) }
    var showRoomDialog by remember { mutableStateOf(false) }
    var editingFurniture by remember { mutableStateOf<Furniture?>(null) }
    var showFurnitureDialog by remember { mutableStateOf(false) }
    var itemSeed by remember { mutableStateOf<ItemFormSeed?>(null) }
    var sharingHouse by remember { mutableStateOf<House?>(null) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var showAiDialog by remember { mutableStateOf(false) }
    var aiText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ItemDeleteTarget?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }
    val user = env.session.currentUserSnapshot()
    fun writable(row: ItemRow, sharedIds: Set<Long>) = row.canEdit != 0 && canModifyHouseItem(
        user?.id, user?.familyId, canShare, row.familyId, row.createdBy,
        row.visibility, row.houseId, sharedIds,
    )
    val writableIds = remember(items, houses, user?.id, user?.familyId, canShare) {
        val sharedIds = houses.filter { it.shared }.map { it.id }.toSet()
        items.filter { writable(it, sharedIds) }.map { it.id }.toSet()
    }

    LaunchedEffect(items, writableIds) {
        val invalid = items.filterNot { it.id in writableIds }.map { it.id }.toSet()
        pickedRows = pickedRows - invalid
    }

    LaunchedEffect(refreshKey, appliedKeyword) {
        if (!loggedIn) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            coroutineScope {
                val hs = async { env.api.get<List<House>>("/item/house/list") }
                val rs = async { env.api.get<List<Room>>("/item/room/list") }
                val fs = async { env.api.get<List<Furniture>>("/item/furniture/list") }
                val its = async { env.api.get<List<ItemRow>>("/item/list", mapOf("keyword" to appliedKeyword.trim().ifBlank { null })) }
                val catalog = hs.await()
                rooms = rs.await()
                furnitures = fs.await()
                items = its.await()
                houses = catalog
                commands.catalog(catalog)
                commands.refreshed()
            }
            if (roomHouseFilter != null && houses.none { it.id == roomHouseFilter }) roomHouseFilter = null
            if (roomFilter != null && rooms.none { it.id == roomFilter }) roomFilter = null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            loading = false
        }
    }

    fun openAddItem() {
        itemSeed = ItemFormSeed(
            houseId = null,
            roomId = null,
            visibility = "FAMILY",
        )
    }

    fun runSearch() {
        appliedKeyword = keyword.trim()
        refreshKey++
    }

    val homeNames = remember(houses) { houses.associateBy { it.id } }
    val roomNames = remember(rooms, homeNames) { rooms.associate { it.id to roomDirectoryPath(it, homeNames) } }
    var houseQuery by rememberSaveable { mutableStateOf("") }
    var roomQuery by rememberSaveable { mutableStateOf("") }
    var furnitureQuery by rememberSaveable { mutableStateOf("") }
    val houseScroll = rememberLazyListState()
    val roomScroll = rememberLazyListState()
    val furnitureScroll = rememberLazyListState()
    val itemScroll = rememberLazyListState()

    if (located != null) {
        BackHandler { located = null; refreshKey++ }
        FloorPlanScreen(onBack = { located = null; refreshKey++ }, onOpenList = { located = null; refreshKey++ },
            focusedSearch = true, initialMap = true, initialResult = located)
        return
    }

    // 每个标签只有一个纵向滚动容器。保留各自的 LazyListState，查看图纸后返回原位置。
    val tablet = device.isTablet
    val home = LocalGoHome.current
    val ground = if (tablet) Modifier.fillMaxSize() else Modifier.fillMaxSize().paperGround(palette)
    Column(modifier = ground, horizontalAlignment = Alignment.CenterHorizontally) {
        if (!tablet) {
            PageHeader(title = "物品定位", onBack = onBack) {
                EpHeaderTextAction("户型图", palette.brand) { onBack() }
                EpHeaderIconAction { refreshKey++ }
            }
        }
        val pad = if (tablet) 24.dp else 12.dp
        Column(
            modifier = Modifier.weight(1f).widthIn(max = 1100.dp).fillMaxWidth()
                .padding(start = pad, end = pad, top = if (tablet) 16.dp else 6.dp),
        ) list@ {
            if (tablet) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!palette.isWarm) {
                        Box(Modifier.weight(1f)) { EpBreadcrumb(label = "物品定位", onHome = home ?: onBack) }
                    }
                    EpHeaderTextAction("户型图", palette.brand) { onBack() }
                    EpTabletToolbarActions(
                        title = "物品定位",
                        webPath = null,
                        onOpenWeb = null,
                        onRefresh = { refreshKey++ },
                    )
                }
            }

            when {
                !loggedIn -> {
                    Text("登录后即可登记与查找物品", color = palette.text2, fontSize = 14.sp, modifier = Modifier.padding(vertical = 32.dp))
                    return@list
                }
                error != null -> {
                    ErrorState(message = error ?: "加载失败", onRetry = { refreshKey++ })
                    return@list
                }
                loading && houses.isEmpty() && items.isEmpty() && rooms.isEmpty() && furnitures.isEmpty() -> {
                    LoadingState()
                    return@list
                }
            }

            EpTabs(
                tabs = listOf("houses" to "房子", "rooms" to "房间", "furnitures" to "家具", "items" to "物品"),
                selected = tab,
                onSelect = { next ->
                    if (next != tab) {
                        tab = next
                        selectMode = false
                        pickedRows = emptyMap()
                    }
                },
            )
            when (tab) {
                "houses" -> {
                    val entries = remember(houses) {
                        houses.map { h ->
                            ItemPlace(h.id, h, h.name, h.address, null, if (h.shared) h.ownerFamilyName ?: "其他家庭" else null)
                        }
                    }
                    ItemPlaceDirectory(
                        houseScroll, entries, houseQuery, { houseQuery = it }, "房子", "搜房屋、地址、共享家庭",
                        add = { editingHouse = null; showHouseDialog = true },
                        edit = { editingHouse = it; showHouseDialog = true },
                        remove = { deleteTarget = ItemDeleteTarget.HouseDelete(it) },
                        share = if (canShare) ({ h -> sharingHouse = h }) else null,
                    )
                }
                "rooms" -> {
                    val entries = remember(rooms, roomHouseFilter, homeNames) {
                        rooms.filter { roomHouseFilter == null || it.houseId == roomHouseFilter }.map { r ->
                            ItemPlace(r.id, r, r.name, roomDirectoryPath(r, homeNames, withName = false), r.note)
                        }
                    }
                    ItemPlaceDirectory(
                        roomScroll, entries, roomQuery, { roomQuery = it }, "房间", "搜房间、楼层或备注",
                        add = { editingRoom = null; showRoomDialog = true },
                        edit = { editingRoom = it; showRoomDialog = true },
                        remove = { deleteTarget = ItemDeleteTarget.RoomDelete(it) },
                        filter = { width ->
                            PickerField(
                                value = roomHouseFilter?.let { homeNames[it]?.name }.orEmpty(),
                                placeholder = "全部房子",
                                onClick = { showHouseFilter = true },
                                onClear = if (roomHouseFilter != null) ({ roomHouseFilter = null }) else null,
                                modifier = width.heightIn(min = 48.dp),
                            )
                        },
                    )
                }
                "furnitures" -> {
                    val entries = remember(furnitures, roomFilter, roomNames) {
                        furnitures.filter { roomFilter == null || it.roomId == roomFilter }
                            .map { furnitureDirectoryEntry(it, roomNames) }
                    }
                    ItemPlaceDirectory(
                        furnitureScroll, entries, furnitureQuery, { furnitureQuery = it }, "家具", "搜家具、房间、类型或备注",
                        add = { editingFurniture = null; showFurnitureDialog = true },
                        edit = { editingFurniture = it; showFurnitureDialog = true },
                        remove = { deleteTarget = ItemDeleteTarget.FurnitureDelete(it) },
                        filter = { width ->
                            PickerField(
                                value = roomFilter?.let { roomNames[it] }.orEmpty(),
                                placeholder = "全部房间",
                                onClick = { showRoomFilter = true },
                                onClear = if (roomFilter != null) ({ roomFilter = null }) else null,
                                modifier = width.heightIn(min = 48.dp),
                            )
                        },
                    )
                }
                "items" -> {
                    val groups = listOf("待整理", "无归属", "家具未摆放", "标点待核对", "家具越界", "归属待核对")
                    val unplaced = remember(furnitures) { furnitures.filterNot { it.placed() }.map { it.id }.toSet() }
                    val checks = remember(items, unplaced, writableIds) { items.associate { it.id to it.tidyReasons(unplaced, writableIds) } }
                    val filteredItems = items.filter { row ->
                        val reasons = checks[row.id].orEmpty()
                        (typeFilter == null || row.type == typeFilter) && when (locationFilter) {
                            null -> true
                            "待整理" -> reasons.isNotEmpty()
                            else -> reasons.any { it == locationFilter }
                        }
                    }
                    val hidden = selectedIds.size - filteredItems.count { it.id in selectedIds }
                    if (choosingFilter) {
                        ChoiceDialog(
                            "按位置筛选", groups.mapIndexed { i, label -> i.toLong() to label },
                            locationFilter?.let { groups.indexOf(it).toLong() }, onDismiss = { choosingFilter = false },
                            onSelect = { locationFilter = it?.let { id -> groups[id.toInt()] } },
                            allowClear = true, clearLabel = "全部位置",
                        )
                    }
                    if (choosingType) {
                        ChoiceDialog(
                            title = "按分类筛选",
                            options = ITEM_TYPES.mapIndexed { i, t -> i.toLong() to itemTypeLabel(t) },
                            selected = typeFilter?.let { ITEM_TYPES.indexOf(it).toLong() },
                            onDismiss = { choosingType = false },
                            onSelect = { index -> typeFilter = index?.let { ITEM_TYPES[it.toInt()] } },
                            allowClear = true,
                            clearLabel = "全部分类",
                        )
                    }
                    val touch = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
                    if (selectMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "已选 ${selectedIds.size} 件" + if (hidden > 0) " · 隐藏 $hidden" else "",
                                color = palette.text2, fontSize = 13.sp, modifier = Modifier.weight(1f),
                            )
                            EpButton("退出多选", { selectMode = false; pickedRows = emptyMap() }, modifier = touch)
                            EpButton(
                                text = "批量改放",
                                onClick = { showBatchDialog = true },
                                modifier = touch,
                                enabled = selectedIds.isNotEmpty(),
                                kind = EpButtonKind.Primary,
                            )
                        }
                    }
                    LazyColumn(state = itemScroll, modifier = Modifier.fillMaxWidth()) {
                        item("toolbar") {
                            WebToolbar {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        EpInput(
                                            value = keyword,
                                            onValueChange = { v ->
                                                keyword = v
                                                if (v.isBlank() && appliedKeyword.isNotBlank()) appliedKeyword = ""
                                            },
                                            modifier = Modifier.weight(1f),
                                            placeholder = "搜名称、别名或位置",
                                            clearable = true,
                                            minHeight = 48.dp,
                                            onSubmit = { runSearch() },
                                        )
                                        EpButton("搜索", { runSearch() }, modifier = touch)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PickerField(
                                            value = typeFilter?.let { itemTypeLabel(it) }.orEmpty(),
                                            placeholder = "全部分类",
                                            onClick = { choosingType = true },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                            onClear = if (typeFilter != null) ({ typeFilter = null }) else null,
                                        )
                                        PickerField(
                                            value = locationFilter.orEmpty(),
                                            placeholder = "全部位置",
                                            onClick = { choosingFilter = true },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                            onClear = if (locationFilter != null) ({ locationFilter = null }) else null,
                                        )
                                    }
                                    if (!selectMode) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            EpButton(
                                                "多选", { selectMode = true; pickedRows = emptyMap() }, modifier = touch,
                                                enabled = writableIds.isNotEmpty(),
                                            )
                                            EpButton("✨ AI 登记", { aiText = ""; showAiDialog = true }, modifier = touch)
                                            EpButton("添加物品", { openAddItem() }, modifier = touch, kind = EpButtonKind.Primary)
                                        }
                                    }
                                }
                            }
                        }
                        if (filteredItems.isEmpty()) {
                            item("empty") {
                                val filtered = appliedKeyword.isNotBlank() || typeFilter != null || locationFilter != null
                                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        if (filtered) "没有符合筛选的物品" else "暂时没有物品，点「添加物品」开始记录",
                                        color = palette.text2, fontSize = 14.sp,
                                    )
                                }
                            }
                        }
                        rowsFor(filteredItems, key = { it.id }) {
                            val writableItem = it.id in writableIds
                            val picked = writableItem && it.id in selectedIds
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(17.dp))
                                    .background(if (selectMode && picked) palette.leaf else Color.Transparent)
                                    .padding(if (selectMode && picked) 2.dp else 0.dp),
                            ) {
                                EpCard(
                                    padding = PaddingValues(16.dp),
                                    modifier = Modifier
                                        .then(if (selectMode && writableItem) Modifier.epClickable {
                                            pickedRows = if (picked) pickedRows - it.id else pickedRows + (it.id to it)
                                        } else Modifier),
                                ) {
                                    if (selectMode && writableItem) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(if (picked) palette.leaf else palette.card2)
                                                .border(
                                                    1.dp,
                                                    if (picked) palette.leaf else palette.border,
                                                    CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (picked) Text(text = "✓", color = Color.White, fontSize = 13.sp)
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (!it.imageUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = AppConfig.fileUrl(it.imageUrl),
                                                contentDescription = it.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(RoundedCornerShape(10.dp)),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = it.name,
                                                    color = palette.text,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    softWrap = true,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                EpTag(text = itemTypeLabel(it.type), kind = EpTagKind.Default)
                                            }
                                            if (it.position.isNotBlank()) {
                                                Text(
                                                    text = it.position, fontSize = 14.sp, color = palette.text,
                                                    modifier = Modifier.padding(top = 5.dp),
                                                )
                                            }
                                        }
                                    }
                                    val path = it.pathLabel().ifBlank { "尚未归属" } + " · " + it.locationLabel()
                                    checks[it.id]?.takeIf { reasons -> reasons.isNotEmpty() }?.let { reasons -> PlanNote(reasons.joinToString(" · "), true) }
                                    Text(
                                        text = path,
                                        color = palette.text2,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                    if (!writableItem) {
                                        EpTag(text = "只读", kind = EpTagKind.Info, modifier = Modifier.padding(top = 8.dp))
                                    }
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                                    ) {
                                        if (it.onMap()) {
                                            EpButton("在图中查看", { located = it }, modifier = touch, kind = EpButtonKind.Text)
                                        }
                                        if (writableItem && !selectMode) {
                                            EpButton(
                                                text = "编辑",
                                                onClick = { itemSeed = itemRowToSeed(it, rooms) },
                                                modifier = touch,
                                                kind = EpButtonKind.Text,
                                            )
                                            EpButton(
                                                text = "删除",
                                                onClick = { deleteTarget = ItemDeleteTarget.ItemDelete(it) },
                                                modifier = touch,
                                                kind = EpButtonKind.DangerText,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHouseFilter) {
        ChoiceDialog(
            title = "全部房子",
            options = houses.map { it.id as Long? to it.name },
            selected = roomHouseFilter,
            onDismiss = { showHouseFilter = false },
            onSelect = { roomHouseFilter = it },
            allowClear = true,
            clearLabel = "全部房子",
        )
    }
    if (showRoomFilter) {
        ChoiceDialog(
            title = "全部房间",
            options = rooms.map { it.id as Long? to (roomNames[it.id] ?: it.name) },
            selected = roomFilter,
            onDismiss = { showRoomFilter = false },
            onSelect = { roomFilter = it },
            allowClear = true,
            clearLabel = "全部房间",
        )
    }

    if (showHouseDialog) {
        HouseEditDialog(
            house = editingHouse,
            onDismiss = { showHouseDialog = false; editingHouse = null },
            onSaved = { refreshKey++ },
        )
    }
    if (showRoomDialog) {
        RoomEditDialog(
            room = editingRoom,
            houses = houses,
            presetHouseId = roomHouseFilter ?: houses.firstOrNull()?.id,
            presetFloor = 1,
            onDismiss = { showRoomDialog = false; editingRoom = null },
            onSaved = { refreshKey++ },
        )
    }
    if (showFurnitureDialog) {
        FurnitureEditDialog(
            furniture = editingFurniture,
            houses = houses,
            rooms = rooms,
            presetRoomId = roomFilter,
            onDismiss = { showFurnitureDialog = false; editingFurniture = null },
            onSaved = { refreshKey++ },
        )
    }
    itemSeed?.let { seed ->
        ItemFormDialog(
            seed = seed,
            houses = houses,
            rooms = rooms,
            furnitures = furnitures,
            onDismiss = { itemSeed = null },
            onSaved = { refreshKey++ },
        )
    }
    sharingHouse?.let { h ->
        HouseShareDialog(
            house = h,
            onDismiss = { sharingHouse = null },
            onSaved = { refreshKey++ },
        )
    }
    if (showBatchDialog) {
        BatchFurnDialog(
            selected = pickedRows.values.toList(),
            houses = houses,
            furnitures = furnitures,
            rooms = rooms,
            onDismiss = { showBatchDialog = false },
            onApplied = {
                selectMode = false
                pickedRows = emptyMap()
                refreshKey++
            },
        )
    }
    if (showAiDialog) {
        RegistrationDialog(aiText, houses, rooms, furnitures, { showAiDialog = false }) { refreshKey++ }
    }
    deleteTarget?.let { target ->
        val message = when (target) {
            is ItemDeleteTarget.HouseDelete -> "确定删除「${target.value.name}」吗？房子有房间时无法删除。"
            is ItemDeleteTarget.RoomDelete -> "确定删除「${roomNames[target.value.id] ?: target.value.name}」吗？下一步将显示受影响的家具和物品。"
            is ItemDeleteTarget.FurnitureDelete -> "确定删除「${target.value.name}」吗？家具内的物品将保留，旧位置和标点会清除。"
            is ItemDeleteTarget.ItemDelete -> "确定删除「${target.value.name}」吗？"
        }
        EpConfirmDialog(
            title = "提示",
            message = message,
            onDismiss = { if (!deleteBusy) deleteTarget = null },
            busy = deleteBusy,
            onConfirm = {
                if (deleteBusy) return@EpConfirmDialog
                deleteBusy = true
                scope.launch {
                    try {
                        val obj = when (target) {
                            is ItemDeleteTarget.HouseDelete -> {
                                val h = target.value
                                commands.write("/item/house/${h.id}", buildJsonObject {}, h.id, "DELETE")
                                true
                            }
                            is ItemDeleteTarget.RoomDelete -> {
                                val r = target.value
                                commands.levels(r.houseId ?: itemError("缺少房屋"), r.floor, "DELETE_ROOMS", ids = listOf(r.id))
                            }
                            is ItemDeleteTarget.FurnitureDelete -> {
                                val f = target.value
                                commands.shelve(f.id, rooms.find { it.id == f.roomId }, true)
                            }
                            is ItemDeleteTarget.ItemDelete -> {
                                val row = target.value
                                commands.write("/item/${row.id}", buildJsonObject { put("expectedLocationVersion",row.locationVersion) }, row.houseId, "DELETE")
                                pickedRows = pickedRows - row.id
                                true
                            }
                        }
                        if (!obj) { deleteTarget = null; return@launch }
                        context.itemToast("操作成功")
                        deleteTarget = null
                        refreshKey++
                    } catch (e: Exception) {
                        context.itemToast((e as? ApiError)?.userMessage ?: "删除失败")
                    } finally {
                        deleteBusy = false
                    }
                }
            },
        )
    }
}
