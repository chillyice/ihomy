package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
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
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTable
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
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.role, initialSearch, initialMap) {
        var listMode by rememberSaveable { mutableStateOf(false) }
        if (listMode) {
            BackHandler { listMode = false }
            ItemListScreen { listMode = false }
        } else {
            FloorPlanScreen(
                onBack = onBack,
                onOpenList = { listMode = true },
                focusedSearch = initialSearch,
                initialMap = initialMap,
            )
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

    val loggedIn = env.session.isLoggedIn
    val canShare = env.session.isOwner

    var tab by remember { mutableStateOf("houses") }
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
    var showHouseFilter by remember { mutableStateOf(false) }
    var showRoomFilter by remember { mutableStateOf(false) }

    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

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
    var aiReply by remember { mutableStateOf<String?>(null) }
    var aiPutting by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ItemDeleteTarget?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }
    val user = env.session.currentUserSnapshot()
    fun writable(row: ItemRow, sharedIds: Set<Long>) = canModifyHouseItem(
        user?.id, user?.familyId, canShare, row.familyId, row.createdBy,
        row.visibility, row.houseId, sharedIds,
    )
    val writableIds = remember(items, houses, user?.id, user?.familyId, canShare) {
        val sharedIds = houses.filter { it.shared }.map { it.id }.toSet()
        items.filter { writable(it, sharedIds) }.map { it.id }.toSet()
    }

    LaunchedEffect(writableIds) {
        selectedIds = selectedIds.intersect(writableIds)
    }

    LaunchedEffect(refreshKey, appliedKeyword) {
        if (!loggedIn) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            val hs = env.api.get<List<House>>("/item/house/list")
            val rs = env.api.get<List<Room>>("/item/room/list")
            val fs = env.api.get<List<Furniture>>("/item/furniture/list")
            val its = env.api.get<List<ItemRow>>(
                "/item/list",
                mapOf("keyword" to appliedKeyword.trim().takeIf { it.isNotBlank() }),
            )
            houses = hs
            rooms = rs
            furnitures = fs
            items = its
            if (roomHouseFilter != null && houses.none { it.id == roomHouseFilter }) roomHouseFilter = null
            if (roomFilter != null && rooms.none { it.id == roomFilter }) roomFilter = null
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            loading = false
        }
    }

    fun openAddItem() {
        itemSeed = ItemFormSeed(
            houseId = if (tab == "items") (roomHouseFilter ?: houses.firstOrNull()?.id) else houses.firstOrNull()?.id,
            roomId = roomFilter,
            visibility = "FAMILY",
        )
    }

    fun runSearch() {
        appliedKeyword = keyword.trim()
        refreshKey++
    }

    EpScaffold(
        title = "物品定位",
        onBack = onBack,
        onRefresh = { refreshKey++ },
        headerActions = {
            EpHeaderTextAction("户型图", palette.brand) { onBack() }
        },
    ) {
        if (device.isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpHeaderTextAction("户型图", palette.brand) { onBack() }
                EpTabletToolbarActions(
                    title = "物品定位",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = { refreshKey++ },
                )
            }
        }

        if (!loggedIn) {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                Text(text = "登录后即可登记与查找物品", color = palette.text2, fontSize = 14.sp)
            }
            return@EpScaffold
        }

        if (error != null && houses.isEmpty() && items.isEmpty() && rooms.isEmpty() && furnitures.isEmpty()) {
            ErrorState(message = error ?: "加载失败", onRetry = { refreshKey++ })
            return@EpScaffold
        }

        EpTabs(
            tabs = listOf(
                "houses" to "房子",
                "rooms" to "房间",
                "furnitures" to "家具",
                "items" to "物品",
            ),
            selected = tab,
            onSelect = {
                tab = it
                selectMode = false
                selectedIds = emptySet()
            },
        )

        if (loading && houses.isEmpty() && items.isEmpty()) {
            LoadingState()
        }

        when (tab) {
            "houses" -> {
                WebToolbar {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EpButton(
                                text = "添加房子",
                                onClick = { editingHouse = null; showHouseDialog = true },
                                kind = EpButtonKind.Primary,
                            )
                        }
                    }
                }
                if (houses.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        Text(text = "还没有房子，点击中间加号添加一个吧", color = palette.text2, fontSize = 14.sp)
                    }
                } else {
                    ItemTableFrame { tableWidth ->
                        EpTable(
                            headers = listOf("房子" to 1.5f, "地址" to 1.8f, "操作" to 1.3f),
                            rowCount = houses.size,
                            modifier = Modifier.width(maxOf(tableWidth, 640.dp)),
                        ) { index ->
                            val h = houses[index]
                            Row(
                                modifier = Modifier.weight(1.5f).padding(end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = h.name,
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (h.shared) {
                                    EpTag(text = "共享自 ${h.ownerFamilyName ?: "-"}", kind = EpTagKind.Info)
                                }
                            }
                            Text(
                                text = h.address.orEmpty().ifBlank { "-" },
                                color = palette.text2,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.8f).padding(end = 6.dp),
                            )
                            Row(
                                modifier = Modifier.weight(1.3f),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (canShare && !h.shared) {
                                    EpButton(
                                        text = "共享",
                                        onClick = { sharingHouse = h },
                                        small = true,
                                        kind = EpButtonKind.Text,
                                    )
                                }
                                EpButton(
                                    text = "编辑",
                                    onClick = { editingHouse = h; showHouseDialog = true },
                                    small = true,
                                    kind = EpButtonKind.Text,
                                )
                                if (!h.shared) {
                                    EpButton(
                                        text = "删除",
                                        onClick = { deleteTarget = ItemDeleteTarget.HouseDelete(h) },
                                        small = true,
                                        kind = EpButtonKind.DangerText,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            "rooms" -> {
                WebToolbar {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PickerField(
                                value = houses.firstOrNull { it.id == roomHouseFilter }?.name.orEmpty(),
                                placeholder = "全部房子",
                                onClick = { showHouseFilter = true },
                                onClear = if (roomHouseFilter != null) ({ roomHouseFilter = null }) else null,
                                modifier = Modifier.width(200.dp),
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            EpButton(
                                text = "添加房间",
                                onClick = { editingRoom = null; showRoomDialog = true },
                                kind = EpButtonKind.Primary,
                            )
                        }
                    }
                }
                val visibleRooms = rooms.filter { roomHouseFilter == null || it.houseId == roomHouseFilter }
                if (visibleRooms.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        Text(text = "还没有房间", color = palette.text2, fontSize = 14.sp)
                    }
                } else {
                    ItemTableFrame { tableWidth ->
                        EpTable(
                            headers = listOf("房子" to 1.2f, "房间" to 1.2f, "楼层" to 0.5f, "备注" to 1.4f, "操作" to 1.0f),
                            rowCount = visibleRooms.size,
                            modifier = Modifier.width(maxOf(tableWidth, 680.dp)),
                        ) { index ->
                            val r = visibleRooms[index]
                            Text(
                                text = houses.firstOrNull { it.id == r.houseId }?.name ?: "-",
                                color = palette.text,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.2f).padding(end = 6.dp),
                            )
                            Text(
                                text = r.name,
                                color = palette.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.2f).padding(end = 6.dp),
                            )
                            Text(
                                text = "${r.floor}F",
                                color = palette.text2,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(0.5f).padding(end = 6.dp),
                            )
                            Text(
                                text = r.note.orEmpty().ifBlank { "-" },
                                color = palette.text2,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.4f).padding(end = 6.dp),
                            )
                            Row(
                                modifier = Modifier.weight(1.0f),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                EpButton(
                                    text = "编辑",
                                    onClick = { editingRoom = r; showRoomDialog = true },
                                    small = true,
                                    kind = EpButtonKind.Text,
                                )
                                EpButton(
                                    text = "删除",
                                    onClick = { deleteTarget = ItemDeleteTarget.RoomDelete(r) },
                                    small = true,
                                    kind = EpButtonKind.DangerText,
                                )
                            }
                        }
                    }
                }
            }

            "furnitures" -> {
                WebToolbar {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PickerField(
                                value = rooms.firstOrNull { it.id == roomFilter }?.name.orEmpty(),
                                placeholder = "全部房间",
                                onClick = { showRoomFilter = true },
                                onClear = if (roomFilter != null) ({ roomFilter = null }) else null,
                                modifier = Modifier.width(200.dp),
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            EpButton(
                                text = "添加家具",
                                onClick = { editingFurniture = null; showFurnitureDialog = true },
                                kind = EpButtonKind.Primary,
                            )
                        }
                    }
                }
                val visibleFurnitures = furnitures.filter { roomFilter == null || it.roomId == roomFilter }
                if (visibleFurnitures.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        Text(text = "还没有家具", color = palette.text2, fontSize = 14.sp)
                    }
                } else {
                    ItemTableFrame { tableWidth ->
                        EpTable(
                            headers = listOf("家具" to 1.4f, "房间" to 1.2f, "类型" to 0.7f, "操作" to 0.9f),
                            rowCount = visibleFurnitures.size,
                            modifier = Modifier.width(maxOf(tableWidth, 560.dp)),
                        ) { index ->
                            val f = visibleFurnitures[index]
                            Text(
                                text = f.name,
                                color = palette.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.4f).padding(end = 6.dp),
                            )
                            Text(
                                text = rooms.firstOrNull { it.id == f.roomId }?.name ?: "仓库",
                                color = palette.text,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.2f).padding(end = 6.dp),
                            )
                            Text(
                                text = f.type.orEmpty().ifBlank { "-" },
                                color = palette.text2,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.7f).padding(end = 6.dp),
                            )
                            Row(
                                modifier = Modifier.weight(0.9f),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                EpButton(
                                    text = "编辑",
                                    onClick = { editingFurniture = f; showFurnitureDialog = true },
                                    small = true,
                                    kind = EpButtonKind.Text,
                                )
                                EpButton(
                                    text = "删除",
                                    onClick = { deleteTarget = ItemDeleteTarget.FurnitureDelete(f) },
                                    small = true,
                                    kind = EpButtonKind.DangerText,
                                )
                            }
                        }
                    }
                }
            }

            "items" -> {
                val filteredItems = items.filter { typeFilter == null || it.type == typeFilter }
                WebToolbar {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (!selectMode) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                EpInput(
                                    value = keyword,
                                    onValueChange = { v ->
                                        keyword = v
                                        if (v.isBlank() && appliedKeyword.isNotBlank()) {
                                            appliedKeyword = ""
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    placeholder = "搜物品名/别名/位置/家具/房间",
                                    clearable = true,
                                    onSubmit = { runSearch() },
                                )
                                EpButton(text = "搜索", onClick = { runSearch() })
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                EpButton(
                                    text = "多选",
                                    onClick = {
                                        selectMode = true
                                        selectedIds = emptySet()
                                    },
                                    enabled = items.isNotEmpty(),
                                )
                                EpButton(
                                    text = "✨ AI 登记",
                                    onClick = {
                                        aiText = ""
                                        aiReply = ""
                                        showAiDialog = true
                                    },
                                )
                                EpButton(
                                    text = "添加物品",
                                    onClick = { openAddItem() },
                                    kind = EpButtonKind.Primary,
                                )
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (typeFilter == null) palette.leafWash else palette.card2)
                                        .border(
                                            1.dp,
                                            if (typeFilter == null) palette.leaf else palette.border,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .epClickable { typeFilter = null }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = "全部",
                                        color = if (typeFilter == null) palette.leafInk else palette.text2,
                                        fontSize = 13.sp,
                                    )
                                }
                                ITEM_TYPES.forEach { tp ->
                                    val on = typeFilter == tp
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (on) palette.leafWash else palette.card2)
                                            .border(
                                                1.dp,
                                                if (on) palette.leaf else palette.border,
                                                RoundedCornerShape(10.dp),
                                            )
                                            .epClickable { typeFilter = if (on) null else tp }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = itemTypeLabel(tp),
                                            color = if (on) palette.leafInk else palette.text2,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "已选 ${selectedIds.size} 件",
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                EpButton(
                                    text = "退出多选",
                                    onClick = {
                                        selectMode = false
                                        selectedIds = emptySet()
                                    },
                                )
                                EpButton(
                                    text = "编辑所属家具",
                                    onClick = { showBatchDialog = true },
                                    enabled = selectedIds.isNotEmpty(),
                                    kind = EpButtonKind.Primary,
                                )
                            }
                        }
                    }
                }

                if (filteredItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (appliedKeyword.isNotBlank()) "未找到匹配的物品" else "还没有物品，点右上角添加吧",
                            color = palette.text2,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        filteredItems.forEach { it ->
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
                                            selectedIds = if (picked) selectedIds - it.id else selectedIds + it.id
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
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                EpTag(text = itemTypeLabel(it.type), kind = EpTagKind.Default)
                                            }
                                            if (it.position.isNotBlank()) {
                                                EpTag(
                                                    text = it.position,
                                                    kind = EpTagKind.Info,
                                                    modifier = Modifier.padding(top = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                    val path = listOfNotNull(
                                        it.houseName?.takeIf { v -> v.isNotBlank() },
                                        it.roomName?.takeIf { v -> v.isNotBlank() },
                                        it.furnitureName?.takeIf { v -> v.isNotBlank() },
                                    ).joinToString(" / ").ifBlank { "-" }
                                    Text(
                                        text = path,
                                        color = palette.text2,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                    if (!writableItem) {
                                        EpTag(text = "只读", kind = EpTagKind.Info, modifier = Modifier.padding(top = 8.dp))
                                    } else if (!selectMode) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            EpButton(
                                                text = "编辑",
                                                onClick = { itemSeed = itemRowToSeed(it, rooms) },
                                                small = true,
                                                kind = EpButtonKind.Text,
                                            )
                                            EpButton(
                                                text = "删除",
                                                onClick = { deleteTarget = ItemDeleteTarget.ItemDelete(it) },
                                                small = true,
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
            options = rooms.map { it.id as Long? to it.name },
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
            rooms = rooms,
            presetRoomId = roomFilter ?: rooms.firstOrNull()?.id,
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
            selectedIds = selectedIds.toList(),
            furnitures = furnitures,
            rooms = rooms,
            onDismiss = { showBatchDialog = false },
            onApplied = {
                selectMode = false
                selectedIds = emptySet()
                refreshKey++
            },
        )
    }
    if (showAiDialog) {
        AiRegisterDialog(
            text = aiText,
            onTextChange = { aiText = it },
            reply = aiReply,
            putting = aiPutting,
            onDismiss = { if (!aiPutting) showAiDialog = false },
            onConfirm = {
                val text = aiText.trim()
                if (text.isBlank() || aiPutting) return@AiRegisterDialog
                aiPutting = true
                scope.launch {
                    try {
                        val res = env.api.post<AiPutResponse, AiPutPayload>("/item/ai/put", AiPutPayload(text))
                        aiReply = res.reply.orEmpty().ifBlank { "操作成功" }
                        context.itemToast(aiReply ?: "操作成功")
                        refreshKey++
                    } catch (e: Exception) {
                        context.itemToast((e as? ApiError)?.userMessage ?: "识别失败")
                    } finally {
                        aiPutting = false
                    }
                }
            },
        )
    }
    deleteTarget?.let { target ->
        val message = when (target) {
            is ItemDeleteTarget.HouseDelete -> "确定删除该房子吗？房子下的房间会阻止删除"
            is ItemDeleteTarget.RoomDelete -> "确定删除该房间吗？房间下的家具会阻止删除"
            is ItemDeleteTarget.FurnitureDelete -> "确定删除该家具吗？家具上的物品会解除归属（物品不会被删除）"
            is ItemDeleteTarget.ItemDelete -> "确定删除该物品吗？"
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
                        val path = when (target) {
                            is ItemDeleteTarget.HouseDelete -> "/item/house/${target.value.id}"
                            is ItemDeleteTarget.RoomDelete -> "/item/room/${target.value.id}"
                            is ItemDeleteTarget.FurnitureDelete -> "/item/furniture/${target.value.id}"
                            is ItemDeleteTarget.ItemDelete -> "/item/${target.value.id}"
                        }
                        env.api.delete<Unit>(path)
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

// 横滚容器向子项提供无限宽，表格须使用滚动前量得的可用宽度，避免平板上的加权列被压成一条线。
@Composable
private fun ItemTableFrame(content: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            content(width)
        }
    }
}
