package top.ihomy.app.nativeclient.features.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.theme.Palette

private data class PickerTab(val key: String, val label: String, val icon: ChatIcon)

private val PICKER_TABS = listOf(
    PickerTab("album", "相册", ChatIcon.Collection),
    PickerTab("video", "视频", ChatIcon.Film),
    PickerTab("book", "图书", ChatIcon.Reading),
    PickerTab("diary", "日记", ChatIcon.Notebook),
    PickerTab("wish", "愿望", ChatIcon.Star),
)

/**
 * 站内对象选择器(对照 Web ChatObjectPicker.vue):
 * 相册/视频/图书/日记/愿望五类各拉一次,客户端过滤 PRIVATE 与关键字;选中即产出卡片草稿。
 */
@Composable
internal fun ChatObjectPicker(
    palette: Palette,
    onPick: (ChatPickItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val env = LocalEnvironment.current
    var tab by remember { mutableStateOf("album") }
    var keyword by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var loaded by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<Map<String, List<ChatPickItem>>>(emptyMap()) }

    LaunchedEffect(Unit) {
        if (loaded) return@LaunchedEffect
        loading = true
        try {
            suspend fun fetch(path: String, query: Map<String, String?> = emptyMap()): JsonElement? {
                return try {
                    env.api.get<JsonElement>(path, query)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            val (albums, videos, books, diaries, wishes) = coroutineScope {
                val a = async { fetch("/album/list") }
                val v = async { fetch("/video/list") }
                val b = async { fetch("/library/list", mapOf("current" to "1", "size" to "200")) }
                val d = async { fetch("/diary/list", mapOf("current" to "1", "size" to "200")) }
                val w = async { fetch("/wish/list") }
                listOf(a.await(), v.await(), b.await(), d.await(), w.await())
            }
            if (!loaded) {
                items = mapOf(
                    "album" to pickerObjects(albums)
                        .filter { it.chatString("type") != "private" }
                        .mapNotNull { obj ->
                            val id = pickerId(obj) ?: return@mapNotNull null
                            ChatPickItem(
                                objType = "ALBUM",
                                objId = id,
                                title = obj.chatString("name").orEmpty(),
                                sub = "",
                                url = "/album/$id",
                                cover = obj.chatString("coverUrl")?.takeIf { it.isNotBlank() }
                                    ?: obj.chatString("coverPhotoUrl").orEmpty(),
                            )
                        },
                    "video" to pickerObjects(videos)
                        .filter { it.chatString("visibility") != "PRIVATE" }
                        .mapNotNull { obj ->
                            val id = pickerId(obj) ?: return@mapNotNull null
                            ChatPickItem(
                                objType = "VIDEO",
                                objId = id,
                                title = obj.chatString("title").orEmpty(),
                                sub = obj.chatString("year")?.takeIf { it.isNotBlank() } ?: "",
                                url = "/cinema/$id",
                                cover = obj.chatString("poster").orEmpty(),
                            )
                        },
                    "book" to pickerRecords(books)
                        .filter { it.chatString("visibility") != "PRIVATE" }
                        .mapNotNull { obj ->
                            val id = pickerId(obj) ?: return@mapNotNull null
                            ChatPickItem(
                                objType = "BOOK",
                                objId = id,
                                title = obj.chatString("title").orEmpty(),
                                sub = obj.chatString("author").orEmpty(),
                                url = "/library?book=$id",
                                cover = obj.chatString("coverUrl").orEmpty(),
                            )
                        },
                    "diary" to pickerRecords(diaries)
                        .filter { it.chatString("visibility") != "PRIVATE" }
                        .mapNotNull { obj ->
                            val id = pickerId(obj) ?: return@mapNotNull null
                            val authorId = pickerId(obj, "authorId") ?: return@mapNotNull null
                            ChatPickItem(
                                objType = "DIARY",
                                objId = id,
                                title = clipChatText(obj.chatString("content"), 40),
                                sub = "",
                                url = "/diary/book/$authorId?entry=$id",
                                cover = "",
                            )
                        },
                    "wish" to pickerObjects(wishes)
                        .filter { it.chatString("visibility") != "PRIVATE" }
                        .mapNotNull { obj ->
                            val id = pickerId(obj) ?: return@mapNotNull null
                            ChatPickItem(
                                objType = "WISH",
                                objId = id,
                                title = obj.chatString("title").orEmpty(),
                                sub = obj.chatString("reason").orEmpty(),
                                url = "/wish",
                                cover = "",
                            )
                        },
                )
                loaded = true
            }
        } finally {
            loading = false
        }
    }

    val kw = keyword.trim().lowercase()
    val current = items[tab].orEmpty()
    val filtered = if (kw.isEmpty()) {
        current
    } else {
        current.filter { item ->
            item.title.lowercase().contains(kw) || item.sub.lowercase().contains(kw)
        }
    }

    EpDialog(
        title = "分享站内内容",
        onDismiss = onDismiss,
        width = 620.dp,
    ) {
        EpTabs(
            tabs = PICKER_TABS.map { it.key to it.label },
            selected = tab,
            onSelect = { tab = it },
        )
        EpInput(
            value = keyword,
            onValueChange = { keyword = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "搜索标题",
            clearable = true,
            leading = {
                ChatIconView(ChatIcon.Search, palette.text2, size = 16.dp)
            },
        )
        Spacer(Modifier.height(10.dp))
        Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingState()
                }
            } else if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(text = "这里还没有可分享的内容")
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(
                        items = filtered,
                        key = { "${it.objType}-${it.objId}-${it.url}" },
                    ) { item ->
                        PickerRow(
                            item = item,
                            icon = PICKER_TABS.firstOrNull { it.key == tab }?.icon ?: ChatIcon.Document,
                            palette = palette,
                            onClick = { onPick(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    item: ChatPickItem,
    icon: ChatIcon,
    palette: Palette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val cover = chatAssetUrl(item.cover)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cover != null) {
            AsyncImage(
                model = cover,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.brand.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                ChatIconView(icon, palette.accent, size = 18.dp)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.sub.isNotBlank()) {
                Text(
                    text = item.sub,
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private fun pickerObjects(element: JsonElement?): List<JsonObject> = when (element) {
    is JsonArray -> element.mapNotNull { it as? JsonObject }
    is JsonObject -> {
        val array = (element["records"] as? JsonArray)
            ?: (element["list"] as? JsonArray)
            ?: (element["rows"] as? JsonArray)
        array?.mapNotNull { it as? JsonObject }.orEmpty()
    }
    else -> emptyList()
}

private fun pickerRecords(element: JsonElement?): List<JsonObject> {
    val obj = element as? JsonObject ?: return pickerObjects(element)
    val records = (obj["records"] as? JsonArray)
        ?: (obj["list"] as? JsonArray)
        ?: (obj["rows"] as? JsonArray)
    return records?.mapNotNull { it as? JsonObject }.orEmpty()
}

private fun pickerId(obj: JsonObject, key: String = "id"): String? {
    val asString = obj.chatString(key)?.trim()
    if (!asString.isNullOrEmpty()) return asString
    return obj.chatLong(key)?.toString()
}
