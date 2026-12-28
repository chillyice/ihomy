package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.*

private val separators = Regex("[,，/、|]")

/** 与 Web 一致，相关度相同才优先当前房屋，最后遵循服务端稳定顺序。 */
internal fun List<ItemRow>.orderItems(query: String, houseId: Long? = null): List<ItemRow> {
    val term = query.trim()
    fun rank(row: ItemRow): Int = with(row) {
        when {
            name.equals(term, true) -> 0
            aliases.split(separators).any { it.trim().equals(term, true) } -> 1
            name.contains(term, true) -> 2
            aliases.contains(term, true) -> 3
            position.contains(term, true) -> 4
            furnitureName?.contains(term, true) == true -> 5
            roomName?.contains(term, true) == true -> 6
            houseName?.contains(term, true) == true -> 7
            else -> 8
        }
    }
    return distinctBy { it.id }.map { it to rank(it) }
        .sortedWith(compareBy({ it.second }, { houseId != null && it.first.houseId != houseId }))
        .map { it.first }
}

internal data class ItemScope(
    val houseId: Long? = null,
    val level: Int? = null,
    val roomId: Long? = null,
    val label: String,
) {
    fun contains(row: ItemRow): Boolean =
        houseId == row.houseId && (level == null || level == row.floor) && (roomId == null || roomId == row.roomId)
}

internal fun itemScopes(rows: List<ItemRow>): List<ItemScope> {
    val scopes = linkedSetOf<ItemScope>()
    rows.forEach { row ->
        val house = row.houseName?.takeIf { it.isNotBlank() } ?: "未关联房屋"
        scopes += ItemScope(row.houseId, label = house)
        if (row.houseId != null && row.floor != null) {
            val label = "$house › ${row.floor}F"
            scopes += ItemScope(row.houseId, row.floor, label = label)
            if (row.roomId != null) scopes += ItemScope(row.houseId, row.floor, row.roomId, "$label › ${row.roomName.orEmpty()}")
        }
    }
    return scopes.toList()
}

@Composable
internal fun FinderResults(
    state: LazyListState,
    area: Int,
    group: ItemScope?,
    scopes: List<ItemScope>,
    rows: List<ItemRow>,
    source: String,
    busy: Boolean,
    failed: Boolean,
    searched: Boolean,
    ai: Boolean,
    hasHouse: Boolean,
    currentId: Long?,
    onFilter: (Int, ItemScope?) -> Unit,
    onOpen: (ItemRow) -> Unit,
    onSearch: () -> Unit,
    onStop: () -> Unit,
    onRegister: () -> Unit,
) {
    val palette = LocalPalette.current
    var choose by remember { mutableStateOf(false) }
    if (choose) ChoiceDialog(
        title = "按房屋、楼层或房间筛选",
        options = scopes.mapIndexed { i, item -> i.toLong() to item.label },
        selected = scopes.indexOf(group).takeIf { it >= 0 }?.toLong(),
        onDismiss = { choose = false },
        onSelect = { index -> onFilter(area, index?.let { scopes.getOrNull(it.toInt()) }) },
        allowClear = true, clearLabel = "所有位置",
    )
    LazyColumn(
        state = state, verticalArrangement = Arrangement.spacedBy(9.dp),
        modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 90.dp),
    ) {
        when {
            failed -> item {
                PlanNote(if (source == "keyword") "没有直接匹配，语义查找暂不可用" else "暂时无法查找，请重试")
                EpButton("重试", onSearch)
            }
            ai -> item {
                PlanNote("没有直接匹配，正在尝试语义查找…")
                EpButton("停止查找", onStop)
            }
            busy -> item { PlanNote("正在查找…") }
            !searched -> item { PlanNote("输入物品名称、别名或位置，找到后可查看收纳说明和户型图。") }
            else -> {
                if (scopes.isNotEmpty() || area != 0 || group != null) item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PlanOptions(if (hasHouse) listOf("全部", "当前房屋", "未标点") else listOf("全部", "未标点"),
                            if (hasHouse || area == 0) area else 1) { onFilter(if (!hasHouse && it > 0) 2 else it, null) }
                        if (scopes.isNotEmpty()) PickerField(
                            value = group?.label ?: "所有位置", placeholder = "所有位置", onClick = { choose = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        )
                        PlanNote("${if (source == "ai") "语义查找" else "关键词"} · ${rows.size} 件")
                    }
                }
                if (rows.isEmpty()) item {
                    if (area != 0 || group != null) {
                        PlanNote("这个范围内没有匹配的物品")
                        EpButton("显示全部", { onFilter(0, null) })
                    } else PlanNote("未找到相关物品，可以换个说法或登记放置位置。")
                }
                items(rows, key = { it.id }) { row ->
                    FoundItem(row, currentId == row.id) { onOpen(row) }
                }
            }
        }
        if (!busy) item { EpButton("登记物品位置", onRegister, modifier = Modifier.heightIn(min = 48.dp)) }
    }
}

@Composable
private fun FoundItem(row: ItemRow, active: Boolean, open: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .background(if (active) p.leafWash else p.card).epClickable { open() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!row.imageUrl.isNullOrBlank()) {
            AsyncImage(model = AppConfig.fileUrl(row.imageUrl), contentDescription = row.name,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(9.dp)).background(p.card2),
                contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(row.name, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (row.position.isNotBlank()) Text(row.position, color = p.text, fontSize = 15.sp)
            if (row.pathLabel().isNotBlank()) Text(row.pathLabel(), color = p.text2, fontSize = 13.sp)
            Text((if (active) "已选 · " else "") + row.locationLabel(), color = p.brand, fontSize = 13.sp)
        }
        Text(when {
            !row.onMap() -> "查看记录"
            row.locationLevel == "room" -> "查看房间"
            row.locationLevel == "furniture" -> "查看家具"
            else -> "在图中查看"
        }, color = p.brand, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    }
}

@Composable
internal fun FoundRecord(row: ItemRow, close: () -> Unit, edit: () -> Unit) {
    EpDialog(title = row.name, width = 412.dp, onDismiss = close, footer = {
        EpButton("关闭", close, dialog = true)
        if (row.canEdit == 1) EpButton("补充位置", edit, dialog = true, kind = EpButtonKind.Primary)
    }) {
        Column {
            PlanNote(row.position.ifBlank { "还没有收纳说明" }, true)
            PlanNote(row.pathLabel().ifBlank { "暂无可用的图上位置" })
            if (row.note.isNotBlank()) PlanNote(row.note)
            if (row.canEdit != 1) PlanNote("此记录只读")
        }
    }
}
