package top.ihomy.app.nativeclient.features.album

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.GcButton
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.models.AlbumChild
import top.ihomy.app.nativeclient.core.models.AlbumDetail
import top.ihomy.app.nativeclient.core.models.AlbumItem
import top.ihomy.app.nativeclient.core.models.CreateAlbumRequest
import top.ihomy.app.nativeclient.core.models.PhotoItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.home.formatPhotoDate
import java.io.File
import java.util.UUID

/** Web 相册可见范围四档,见 frontend/src/utils/visibility.js */
private val ALBUM_VISIBILITIES = listOf(
    "PUBLIC" to "公开",
    "CIRCLE" to "亲友圈",
    "FAMILY" to "家庭",
    "PRIVATE" to "私密",
)

private fun albumVisibility(album: AlbumItem): String =
    album.visibility ?: if (album.type == "private") "PRIVATE" else "PUBLIC"

private fun visibilityLabel(value: String): String =
    ALBUM_VISIBILITIES.firstOrNull { it.first == value }?.second ?: "公开"

private fun visibilityColor(value: String, warm: Boolean, palette: top.ihomy.app.nativeclient.core.theme.Palette): Color =
    if (warm) {
        if (value == "PRIVATE") palette.accent else palette.brand
    } else {
        when (value) {
            "CIRCLE" -> Color(0xE07E57C2)
            "FAMILY" -> Color(0xE04C9174)
            "PRIVATE" -> Color(0xE6E6A23C)
            else -> Color(0xD92E74B5)
        }
    }

private fun albumCover(album: AlbumItem): String? =
    AppConfig.fileUrl(album.coverPhotoUrl?.takeIf { it.isNotBlank() } ?: album.cover)

@Composable
fun AlbumListScreen(
    onOpenAlbum: (AlbumItem) -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    var albums by remember { mutableStateOf<List<AlbumItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var search by remember { mutableStateOf("") }
    var visibilityFilter by remember { mutableStateOf("") }
    var sourceFilter by remember { mutableStateOf("") }

    var showCreate by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var createVisibility by remember { mutableStateOf("PUBLIC") }
    var creating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            albums = env.api.get<List<AlbumItem>>("/album/list")
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            loading = false
        }
    }

    val topAlbums = remember(albums, search, visibilityFilter, sourceFilter) {
        albums.filter { a ->
            if (a.parentId != null) return@filter false
            if (search.isNotBlank() && !a.name.contains(search, ignoreCase = true)) return@filter false
            if (visibilityFilter.isNotEmpty() && albumVisibility(a) != visibilityFilter) return@filter false
            if (sourceFilter == "LOCAL") return@filter true
            true
        }
    }

    fun submitCreate() {
        if (creating) return
        val name = createName.trim()
        if (name.isEmpty()) {
            createError = "请输入相册名称"
            return
        }
        creating = true
        createError = null
        scope.launch {
            try {
                env.api.post<AlbumItem, CreateAlbumRequest>(
                    "/album",
                    CreateAlbumRequest(
                        name = name,
                        type = if (createVisibility == "PUBLIC") "public" else "private",
                        visibility = createVisibility,
                    ),
                )
                showCreate = false
                createName = ""
                refreshKey++
            } catch (e: Exception) {
                createError = (e as? ApiError)?.userMessage ?: "新建相册失败"
            } finally {
                creating = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        if (device.isPhone) {
            PageHeader(
                title = "相册",
                actions = {
                    TextButton(onClick = { onOpenWeb("/recycle", "回收站") }) {
                        Text("回收站", color = palette.text2, fontSize = 13.sp)
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { refreshKey++ },
                        contentAlignment = Alignment.Center,
                    ) {
                        WebGlyphIcon(WebGlyph.Refresh, palette.text2, size = 18.dp)
                    }
                },
            )
        }
        when {
            loading && albums.isEmpty() -> AlbumCenteredState("加载中...")
            error != null && albums.isEmpty() -> AlbumCenteredState("加载失败", "重试") { refreshKey++ }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(if (device.isPhone) 2 else 4),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = if (device.isPhone) 12.dp else 24.dp,
                    end = if (device.isPhone) 12.dp else 24.dp,
                    top = if (device.isPhone) 4.dp else 0.dp,
                    bottom = 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(if (device.isPhone) 10.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(if (device.isPhone) 10.dp else 18.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    WebToolbar(modifier = Modifier.padding(bottom = if (device.isPhone) 4.dp else 12.dp)) {
                        if (device.isPhone) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                AlbumSearchField(value = search, onValueChange = { search = it })
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AlbumFilterDropdown(
                                        value = sourceFilter,
                                        placeholder = "全部来源",
                                        options = listOf("" to "全部来源", "LOCAL" to "本地上传"),
                                        onSelect = { sourceFilter = it },
                                        modifier = Modifier.weight(1f),
                                    )
                                    AlbumFilterDropdown(
                                        value = visibilityFilter,
                                        placeholder = "全部类型",
                                        options = listOf("" to "全部类型") + ALBUM_VISIBILITIES,
                                        onSelect = { visibilityFilter = it },
                                        modifier = Modifier.weight(1f),
                                    )
                                    GcButton(
                                        text = "新建相册",
                                        onClick = {
                                            createError = null
                                            createVisibility = "PUBLIC"
                                            showCreate = true
                                        },
                                        primary = true,
                                        small = true,
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AlbumSearchField(
                                    value = search,
                                    onValueChange = { search = it },
                                    modifier = Modifier.width(200.dp),
                                )
                                AlbumFilterDropdown(
                                    value = sourceFilter,
                                    placeholder = "全部来源",
                                    options = listOf("" to "全部来源", "LOCAL" to "本地上传"),
                                    onSelect = { sourceFilter = it },
                                    modifier = Modifier.width(150.dp),
                                )
                                AlbumFilterDropdown(
                                    value = visibilityFilter,
                                    placeholder = "全部类型",
                                    options = listOf("" to "全部类型") + ALBUM_VISIBILITIES,
                                    onSelect = { visibilityFilter = it },
                                    modifier = Modifier.width(120.dp),
                                )
                                Spacer(Modifier.weight(1f))
                                GcButton(
                                    text = "新建相册",
                                    onClick = {
                                        createError = null
                                        createVisibility = "PUBLIC"
                                        showCreate = true
                                    },
                                    primary = true,
                                    small = true,
                                )
                            }
                        }
                    }
                }
                if (error != null && albums.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        AlbumInlineError(error.orEmpty()) { refreshKey++ }
                    }
                }
                if (topAlbums.isEmpty() && !loading) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("还没有相册", color = palette.text2, fontSize = 13.sp)
                        }
                    }
                }
                itemsIndexed(topAlbums, key = { _, album -> album.id }) { _, album ->
                    AlbumCard(album = album, onClick = { onOpenAlbum(album) })
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { if (!creating) showCreate = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = palette.card,
            titleContentColor = palette.text,
            textContentColor = palette.text2,
            title = { Text("新建相册") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        Text("相册名称", color = palette.text2, fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        AlbumSearchBox(
                            value = createName,
                            onValueChange = { createName = it },
                            placeholder = "例如：2026 春节",
                        )
                    }
                    Column {
                        Text("可见范围", color = palette.text2, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ALBUM_VISIBILITIES.forEach { (value, label) ->
                                val active = createVisibility == value
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) palette.leafWash else palette.card2)
                                        .border(1.dp, if (active) palette.leaf else palette.border, RoundedCornerShape(8.dp))
                                        .clickable { createVisibility = value }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                ) {
                                    Text(label, color = if (active) palette.leafInk else palette.text2, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    if (createError != null) {
                        Text(createError.orEmpty(), color = palette.danger, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { submitCreate() }, enabled = !creating) {
                    Text(if (creating) "创建中…" else "保存", color = palette.brand, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!creating) showCreate = false }) {
                    Text("取消", color = palette.text2)
                }
            },
        )
    }
}

@Composable
private fun AlbumCenteredState(text: String, retry: String? = null, onRetry: () -> Unit = {}) {
    val palette = LocalPalette.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, color = palette.text2, fontSize = 13.sp)
            if (retry != null) {
                Text(
                    text = retry,
                    color = palette.brand,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(onClick = onRetry).padding(4.dp),
                )
            }
        }
    }
}

@Composable
private fun AlbumInlineError(message: String, onRetry: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message.ifBlank { "加载失败" }, color = palette.text2, fontSize = 13.sp)
        Text("重试", color = palette.brand, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onRetry))
    }
}

@Composable
private fun AlbumSearchBox(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索相册…",
    leadingIcon: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = palette.text, fontSize = 13.sp),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .clip(shape)
                    .background(if (palette.isDark) palette.card2.copy(alpha = 0.6f) else palette.card)
                    .border(1.dp, palette.border, shape)
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (leadingIcon) {
                    WebGlyphIcon(WebGlyph.Search, palette.text3, size = 14.dp)
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = palette.text3, fontSize = 13.sp, maxLines = 1)
                    }
                    inner()
                }
                if (value.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = palette.text3,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable { onValueChange("") }.padding(2.dp),
                    )
                }
            }
        },
    )
}

@Composable
private fun AlbumSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) = AlbumSearchBox(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    placeholder = "搜索相册…",
    leadingIcon = true,
)

@Composable
private fun AlbumFilterDropdown(
    value: String,
    placeholder: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val label = options.firstOrNull { it.first == value }?.second ?: placeholder
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(shape)
                .background(if (palette.isDark) palette.card2.copy(alpha = 0.6f) else palette.card)
                .border(1.dp, palette.border, shape)
                .clickable { open = true }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (value.isBlank()) palette.text3 else palette.text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            WebGlyphIcon(WebGlyph.ChevronDown, palette.text3, size = 12.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, l) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = l,
                            color = if (v == value) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (v == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onSelect(v)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun AlbumCard(album: AlbumItem, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val cover = albumCover(album)
    val vis = albumVisibility(album)
    val total = album.totalPhotoCount ?: album.photoCount ?: 0
    val childCount = album.childCount ?: 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (palette.isWarm) 1f else 4f / 3f)
                .background(palette.card2),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                AsyncImage(
                    model = cover,
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(album.name.take(1), color = palette.text3, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            AlbumBadge(
                text = visibilityLabel(vis),
                background = visibilityColor(vis, palette.isWarm, palette),
                textColor = when {
                    palette.isWarm && vis == "PRIVATE" -> Color(0xFFFFF7F0)
                    palette.isWarm -> palette.card
                    else -> Color.White
                },
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
            )
            AlbumBadge(
                text = "$total 张照片",
                background = Color.Black.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
            )
            if (!album.sharedFrom.isNullOrBlank()) {
                AlbumBadge(
                    text = "共享自 ${album.sharedFrom}",
                    background = palette.brand.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                )
            } else if (childCount > 0) {
                AlbumBadge(
                    text = "$childCount 个子相册",
                    background = Color.Black.copy(alpha = 0.5f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                )
            }
        }
        Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)) {
            Text(
                text = album.name.ifBlank { "未命名相册" },
                color = palette.text,
                fontSize = if (device.isPhone) 14.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val date = formatPhotoDate(album.createdAt)
            if (date.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = date,
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AlbumBadge(
    text: String,
    background: Color,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
) {
    Text(
        text = text,
        color = textColor,
        fontSize = 11.sp,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

@Composable
fun AlbumDetailScreen(
    albumId: Long,
    initialName: String,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeId by remember(albumId) { mutableStateOf(albumId) }
    var activeName by remember(albumId) { mutableStateOf(initialName) }
    val internalStack = remember(albumId) { mutableStateListOf<Pair<Long, String>>() }
    var detail by remember { mutableStateOf<AlbumDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var uploadMessage by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (uploading) return@rememberLauncherForActivityResult
        uploading = true
        uploadMessage = null
        scope.launch {
            val tempFiles = mutableListOf<File>()
            try {
                val parts = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                        val ext = when {
                            mime.contains("png") -> "png"
                            mime.contains("webp") -> "webp"
                            mime.contains("gif") -> "gif"
                            else -> "jpg"
                        }
                        val file = File(context.cacheDir, "upload_${UUID.randomUUID()}.$ext")
                        try {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                file.outputStream().use { output -> input.copyTo(output) }
                            }
                        } catch (_: Exception) {
                            // 单张失败跳过
                        }
                        if (file.exists() && file.length() > 0) {
                            tempFiles.add(file)
                            MultipartBody.Part.createFormData(
                                "files",
                                "photo.$ext",
                                file.asRequestBody(mime.toMediaTypeOrNull()),
                            )
                        } else {
                            file.delete()
                            null
                        }
                    }
                }
                if (parts.isEmpty()) throw ApiError.Business(0, "没有读取到可上传的图片")
                env.api.postMultipart<Unit>("/album/$activeId/photos", parts)
                refreshKey++
            } catch (e: Exception) {
                uploadMessage = (e as? ApiError)?.userMessage ?: "上传失败，请稍后重试"
            } finally {
                withContext(Dispatchers.IO) { tempFiles.forEach { runCatching { it.delete() } } }
                uploading = false
            }
        }
    }

    LaunchedEffect(activeId, refreshKey) {
        loading = true
        error = null
        try {
            val loaded = env.api.get<AlbumDetail>("/album/$activeId")
            detail = loaded
            if (loaded.album.name.isNotBlank()) activeName = loaded.album.name
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "加载失败"
        } finally {
            loading = false
        }
    }

    fun navigateTo(id: Long, name: String) {
        if (id == activeId) return
        internalStack.add(activeId to activeName)
        activeId = id
        activeName = name
        viewerIndex = null
        uploadMessage = null
    }

    fun handleBack() {
        when {
            viewerIndex != null -> viewerIndex = null
            internalStack.isNotEmpty() -> {
                val prev = internalStack.removeAt(internalStack.lastIndex)
                activeId = prev.first
                activeName = prev.second
                uploadMessage = null
            }
            else -> onBack()
        }
    }
    BackHandler { handleBack() }

    val loaded = detail
    val album = loaded?.album
    val readOnly = loaded?.readOnly == true || album?.readOnly == true
    val photos = loaded?.photos.orEmpty()
    val children = loaded?.children.orEmpty()
    val canUpload = !readOnly && loaded != null

    Box(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        Column(modifier = Modifier.fillMaxSize()) {
            PageHeader(
                title = activeName.ifBlank { "相册" },
                onBack = { handleBack() },
                subtitle = loaded?.sharedFrom?.takeIf { it.isNotBlank() }?.let { "来自 $it · 只读" },
                actions = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { refreshKey++ },
                        contentAlignment = Alignment.Center,
                    ) {
                        WebGlyphIcon(WebGlyph.Refresh, palette.text2, size = 18.dp)
                    }
                },
            )

            when {
                loading && loaded == null -> AlbumCenteredState("加载中...")
                error != null && loaded == null -> AlbumCenteredState("加载失败", "重试") { refreshKey++ }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (device.isPhone) 2 else 4),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = if (device.isPhone) 12.dp else 24.dp,
                        end = if (device.isPhone) 12.dp else 24.dp,
                        top = if (device.isPhone) 8.dp else 0.dp,
                        bottom = 24.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (device.isPhone) 6.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(if (device.isPhone) 6.dp else 14.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            val parents = loaded?.parents.orEmpty()
                            if (parents.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(bottom = 8.dp),
                                ) {
                                    Text("上级：", color = palette.text3, fontSize = 12.sp)
                                    parents.forEach { parent ->
                                        Text(
                                            text = parent.name,
                                            color = palette.brand,
                                            fontSize = 12.sp,
                                            modifier = Modifier.clickable { navigateTo(parent.id, parent.name) },
                                        )
                                    }
                                }
                            }
                            if (album != null) {
                                AlbumDetailHeaderCard(
                                    album = album,
                                    sharedFrom = loaded?.sharedFrom,
                                    photoCount = photos.size,
                                    readOnly = readOnly,
                                    uploading = uploading,
                                    canUpload = canUpload,
                                    onUpload = { if (!uploading) picker.launch("image/*") },
                                )
                            }
                            if (uploading) {
                                Text(
                                    text = "正在上传照片…",
                                    color = palette.brand,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }
                            if (uploadMessage != null) {
                                Text(
                                    text = uploadMessage.orEmpty(),
                                    color = palette.danger,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }
                            if (error != null) {
                                AlbumInlineError(error.orEmpty()) { refreshKey++ }
                            }
                        }
                    }
                    if (children.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            AlbumChildrenSection(
                                children = children,
                                columns = if (device.isPhone) 2 else 4,
                                onOpen = { child -> navigateTo(child.id, child.name) },
                            )
                        }
                    }
                    if (children.isEmpty() && photos.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = if (readOnly) "这个相册还没有照片" else "还没有照片",
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                )
                                if (canUpload) {
                                    GcButton(
                                        text = "上传照片",
                                        onClick = { if (!uploading) picker.launch("image/*") },
                                        primary = true,
                                        small = true,
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(photos, key = { index, photo -> photo.id.takeIf { it != 0L } ?: index.toLong() }) { index, photo ->
                        PhotoThumb(photo = photo, albumName = activeName, onClick = { viewerIndex = index })
                    }
                }
            }
        }

        val currentViewer = viewerIndex
        if (currentViewer != null && currentViewer in photos.indices) {
            PhotoViewer(
                photos = photos,
                index = currentViewer,
                onClose = { viewerIndex = null },
                onChange = { viewerIndex = it },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlbumDetailHeaderCard(
    album: AlbumItem,
    sharedFrom: String?,
    photoCount: Int,
    readOnly: Boolean,
    uploading: Boolean,
    canUpload: Boolean,
    onUpload: () -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val vis = albumVisibility(album)
    val content: @Composable () -> Unit = {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(if (device.isPhone) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (device.isPhone) 6.dp else 0.dp),
        ) {
            Text(
                text = album.name.ifBlank { "相册" },
                color = palette.primary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = visibilityLabel(vis),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(visibilityColor(vis, palette.isWarm, palette))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            if (!sharedFrom.isNullOrBlank()) {
                Text(
                    text = "共享自 $sharedFrom",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.brand.copy(alpha = 0.85f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
            if (readOnly) {
                Text("只读", color = palette.text2, fontSize = 12.sp)
            }
            Text("共 $photoCount 张照片", color = palette.text2, fontSize = 13.sp)
        }
    }
    val actions: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canUpload) {
                GcButton(
                    text = if (uploading) "上传中…" else "上传照片",
                    onClick = onUpload,
                    enabled = !uploading,
                    primary = true,
                    small = device.isPhone,
                )
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(if (device.isPhone) 12.dp else 10.dp)
            .padding(horizontal = if (device.isPhone) 0.dp else 6.dp),
        verticalArrangement = Arrangement.spacedBy(if (device.isPhone) 10.dp else 0.dp),
    ) {
        if (device.isPhone) {
            content()
            actions()
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) { content() }
                actions()
            }
        }
    }
}

@Composable
private fun AlbumChildrenSection(
    children: List<AlbumChild>,
    columns: Int,
    onOpen: (AlbumChild) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        children.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                rowItems.forEach { child ->
                    AlbumChildTile(
                        child = child,
                        onClick = { onOpen(child) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AlbumChildTile(child: AlbumChild, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val cover = AppConfig.fileUrl(child.cover)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(palette.card2),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                AsyncImage(
                    model = cover,
                    contentDescription = child.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(child.name.take(1), color = palette.text3, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = child.name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            val sub = child.childCount ?: 0
            Text(
                text = "${child.photoCount ?: 0} 张照片" + if (sub > 0) " · $sub 个子相册" else "",
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PhotoThumb(photo: PhotoItem, albumName: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val url = AppConfig.fileUrl(photo.url)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.card2)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = photo.title ?: photo.description ?: albumName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!photo.liveVideoUrl.isNullOrBlank()) {
            Text(
                text = "LIVE",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            )
        }
    }
}

/**
 * 照片查看器,对齐 web components/PhotoViewer.vue 的沉浸式阶段:
 * 顶部序号胶囊 + 关闭,左右切换圆箭头,底部标题/描述,纯黑半透明遮罩。
 */
@Composable
private fun PhotoViewer(
    photos: List<PhotoItem>,
    index: Int,
    onClose: () -> Unit,
    onChange: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    val photo = photos.getOrNull(index) ?: return
    val url = AppConfig.fileUrl(photo.url)
    val hasPrev = index > 0
    val hasNext = index < photos.lastIndex

    Box(modifier = Modifier.fillMaxSize().background(Color(0xEE000000))) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = photo.title ?: photo.description ?: "照片",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${index + 1} / ${photos.size}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Color.White, fontSize = 16.sp)
            }
        }
        if (photos.size > 1) {
            PhotoViewerNav(
                left = true,
                enabled = hasPrev,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp),
                onClick = { if (hasPrev) onChange(index - 1) },
            )
            PhotoViewerNav(
                left = false,
                enabled = hasNext,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
                onClick = { if (hasNext) onChange(index + 1) },
            )
        }
        val title = photo.title?.takeIf { it.isNotBlank() }
        val desc = photo.description?.takeIf { it.isNotBlank() }
        if (title != null || desc != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (title != null) {
                    Text(text = title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                if (desc != null) {
                    Text(text = desc, color = Color.White.copy(alpha = 0.82f), fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}

@Composable
private fun PhotoViewerNav(
    left: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (left) "‹" else "›",
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.32f),
            fontSize = 26.sp,
            fontWeight = FontWeight.Light,
        )
    }
}
