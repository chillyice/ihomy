package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebToolbar

internal data class ItemPlace<T>(
    val id: Long,
    val value: T,
    val name: String,
    val path: String?,
    val note: String?,
    val owner: String? = null,
) {
    fun matches(query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || listOfNotNull(name, path, note, owner).any { it.contains(q, ignoreCase = true) }
    }
}

internal fun roomDirectoryPath(room: Room, houses: Map<Long, House>, withName: Boolean = true): String =
    listOfNotNull(room.houseId?.let { houses[it]?.name }, "${room.floor}F", room.name.takeIf { withName })
        .joinToString(" › ")

internal fun furnitureDirectoryEntry(
    f: Furniture,
    names: Map<Long, String>,
): ItemPlace<Furniture> {
    val room = if (f.roomId == null) "家具库" else names[f.roomId] ?: "房间待核对"
    val path = listOfNotNull(room, f.type?.takeIf { it.isNotBlank() }).joinToString(" · ")
    return ItemPlace(f.id, f, f.name, path, f.note)
}

/** 手机让操作和名称同屏，平板并排显示。筛选后保留完整归属路径。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ItemPlaceDirectory(
    state: LazyListState,
    entries: List<ItemPlace<T>>,
    query: String,
    update: (String) -> Unit,
    label: String,
    placeholder: String,
    add: () -> Unit,
    edit: (T) -> Unit,
    remove: (T) -> Unit,
    share: ((T) -> Unit)? = null,
    filter: (@Composable (Modifier) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val shown = remember(entries, query) { entries.filter { it.matches(query) } }
    val tap = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        state = state,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item("query") {
            WebToolbar {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable fun field(modifier: Modifier) {
                        EpInput(
                            value = query,
                            onValueChange = { value ->
                                update(value)
                                if (state.firstVisibleItemIndex > 0) scope.launch { state.scrollToItem(0) }
                            },
                            modifier = modifier,
                            placeholder = placeholder,
                            clearable = true,
                            minHeight = 48.dp,
                        )
                    }
                    if (filter != null) field(Modifier.fillMaxWidth())
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (filter == null) field(Modifier.weight(1f)) else filter(Modifier.weight(1f))
                        EpButton("添加$label", add, modifier = tap, kind = EpButtonKind.Primary)
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            item("empty") {
                val text = if (entries.isEmpty() && query.isBlank()) "暂无$label" else "没有匹配的$label，试试其他关键词"
                Text(text, color = palette.text2, fontSize = 14.sp, modifier = Modifier.padding(vertical = 18.dp))
            }
        }
        items(shown, key = { it.id }) { row ->
            EpCard(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                @Composable fun summary(modifier: Modifier) {
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.name, color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        row.owner?.let { Text("共享自 $it", color = palette.leafInk, fontSize = 13.sp) }
                        row.path?.takeIf { it.isNotBlank() }?.let { Text(it, color = palette.text2, fontSize = 14.sp) }
                        row.note?.takeIf { it.isNotBlank() }?.let { Text(it, color = palette.text2, fontSize = 13.sp) }
                    }
                }
                @Composable fun actions(modifier: Modifier) {
                    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                        if (share != null && row.owner == null) {
                            EpButton("共享", { share(row.value) }, modifier = tap, kind = EpButtonKind.Text)
                        }
                        EpButton("编辑", { edit(row.value) }, modifier = tap, kind = EpButtonKind.Text)
                        if (row.owner == null) {
                            EpButton("删除", { remove(row.value) }, modifier = tap, kind = EpButtonKind.DangerText)
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 520.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            summary(Modifier.weight(1f).padding(end = 16.dp))
                            actions(Modifier.widthIn(max = 300.dp))
                        }
                    } else {
                        Column {
                            summary(Modifier.fillMaxWidth())
                            actions(Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}
