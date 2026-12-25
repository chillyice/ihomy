package top.ihomy.app.nativeclient.features.album

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.IhomyTextField
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.PrimaryButton
import top.ihomy.app.nativeclient.core.design.SecondaryButton
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.AlbumDetail
import top.ihomy.app.nativeclient.core.models.AlbumItem
import top.ihomy.app.nativeclient.core.models.CreateAlbumRequest
import top.ihomy.app.nativeclient.core.models.PhotoItem
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.UUID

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

    var showCreate by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var createVisibility by remember { mutableStateOf("FAMILY") }
    var creating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            albums = env.api.get<List<AlbumItem>>("/album/list")
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "相册加载失败"
        } finally {
            loading = false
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
                        type = if (createVisibility == "PRIVATE") "private" else "public",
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
        PageHeader(
            title = "相册",
            subtitle = "记录家庭时光",
            actions = {
                TextButton(onClick = { onOpenWeb("/recycle", "回收站") }) {
                    Text("回收站", color = palette.text2, fontSize = 13.sp)
                }
                IconButton(onClick = { refreshKey++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = palette.text2)
                }
                IconButton(onClick = {
                    createError = null
                    showCreate = true
                }) {
                    Icon(Icons.Filled.Add, contentDescription = "新建相册", tint = palette.brand)
                }
            },
        )
        when {
            loading && albums.isEmpty() -> LoadingState()
            error != null && albums.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            albums.isEmpty() -> EmptyState("还没有相册，点右上角 + 新建一个吧")
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(device.albumColumns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = device.pagePadding,
                    end = device.pagePadding,
                    top = 4.dp,
                    bottom = 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(if (device.isPhone) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (device.isPhone) 12.dp else 16.dp),
            ) {
                items(albums.size, key = { albums[it].id }) { index ->
                    val album = albums[index]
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
                    IhomyTextField(
                        value = createName,
                        onValueChange = { createName = it },
                        label = "相册名称",
                        placeholder = "例如：2026 春节",
                    )
                    SectionLabel("可见范围")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip("家庭", createVisibility == "FAMILY") { createVisibility = "FAMILY" }
                        ChoiceChip("私密", createVisibility == "PRIVATE") { createVisibility = "PRIVATE" }
                        ChoiceChip("公开", createVisibility == "PUBLIC") { createVisibility = "PUBLIC" }
                    }
                    if (createError != null) {
                        Text(createError.orEmpty(), color = palette.danger, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { submitCreate() },
                    enabled = !creating,
                ) {
                    Text(if (creating) "创建中…" else "创建", color = palette.brand, fontWeight = FontWeight.SemiBold)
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
private fun AlbumCard(album: AlbumItem, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val cover = AppConfig.fileUrl(album.coverPhotoUrl?.takeIf { it.isNotBlank() } ?: album.cover)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable { onClick() }
            .padding(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.15f)
                .clip(RoundedCornerShape(12.dp))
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
            if (album.readOnly) {
                TagChip("只读", color = palette.warning, modifier = Modifier.align(Alignment.TopStart).padding(6.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = album.name.ifBlank { "未命名相册" },
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        val total = album.totalPhotoCount ?: album.photoCount ?: 0
        val childCount = album.childCount ?: 0
        val meta = buildString {
            append("$total 张照片")
            if (childCount > 0) append(" · $childCount 个子相册")
        }
        Text(
            text = meta,
            color = palette.text3,
            fontSize = 11.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
        )
    }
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
            error = (e as? ApiError)?.userMessage ?: "相册加载失败"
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
    val readOnly = loaded?.readOnly == true || loaded?.album?.readOnly == true
    val photos = loaded?.photos.orEmpty()

    Box(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        Column(modifier = Modifier.fillMaxSize()) {
            PageHeader(
                title = activeName.ifBlank { "相册" },
                onBack = { handleBack() },
                subtitle = loaded?.sharedFrom?.takeIf { it.isNotBlank() }?.let { "来自 $it · 只读" },
                actions = {
                    IconButton(onClick = { refreshKey++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = palette.text2)
                    }
                    if (!readOnly && loaded != null) {
                        IconButton(onClick = { if (!uploading) picker.launch("image/*") }) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = "上传照片",
                                tint = if (uploading) palette.text3 else palette.brand,
                            )
                        }
                    }
                },
            )

            val parents = loaded?.parents.orEmpty()
            if (parents.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = device.pagePadding, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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

            if (uploading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = device.pagePadding, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("正在上传照片…", color = palette.brand, fontSize = 13.sp)
                }
            }
            if (uploadMessage != null) {
                Text(
                    text = uploadMessage.orEmpty(),
                    color = palette.danger,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = device.pagePadding, vertical = 4.dp),
                )
            }

            when {
                loading && loaded == null -> LoadingState()
                error != null && loaded == null -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
                else -> {
                    val children = loaded?.children.orEmpty()
                    if (children.isEmpty() && photos.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            EmptyState(if (readOnly) "这个相册还没有照片" else "还没有照片，点右上角 + 上传第一张吧")
                            if (!readOnly) {
                                SecondaryButton(
                                    text = "上传照片",
                                    onClick = { if (!uploading) picker.launch("image/*") },
                                    modifier = Modifier.padding(horizontal = 32.dp),
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(if (device.isPhone) 3 else 6),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = if (device.isPhone) 12.dp else device.pagePadding,
                                end = if (device.isPhone) 12.dp else device.pagePadding,
                                bottom = 24.dp,
                                top = 4.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(if (device.isPhone) 6.dp else 10.dp),
                            verticalArrangement = Arrangement.spacedBy(if (device.isPhone) 6.dp else 10.dp),
                        ) {
                            if (children.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("子相册")
                                        children.chunked(2).forEach { rowItems ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                rowItems.forEach { child ->
                                                    IhomyCard(
                                                        modifier = Modifier.weight(1f),
                                                        padding = PaddingValues(10.dp),
                                                        onClick = { navigateTo(child.id, child.name) },
                                                    ) {
                                                        val childCover = AppConfig.fileUrl(child.cover)
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(86.dp)
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(palette.card2),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (childCover != null) {
                                                                AsyncImage(
                                                                    model = childCover,
                                                                    contentDescription = child.name,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize(),
                                                                )
                                                            } else {
                                                                Text(
                                                                    child.name.take(1),
                                                                    color = palette.text3,
                                                                    fontSize = 22.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                )
                                                            }
                                                        }
                                                        Spacer(Modifier.height(6.dp))
                                                        Text(
                                                            child.name,
                                                            color = palette.text,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            "${child.photoCount ?: 0} 张照片",
                                                            color = palette.text3,
                                                            fontSize = 11.sp,
                                                        )
                                                    }
                                                }
                                                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                                            }
                                        }
                                        if (photos.isNotEmpty()) {
                                            Spacer(Modifier.height(4.dp))
                                            SectionLabel("照片 ${photos.size}")
                                        }
                                    }
                                }
                            }
                            itemsIndexed(photos, key = { index, photo -> photo.id.takeIf { it != 0L } ?: index.toLong() }) { index, photo ->
                                PhotoThumb(photo = photo, onClick = { viewerIndex = index })
                            }
                        }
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

@Composable
private fun PhotoThumb(photo: PhotoItem, onClick: () -> Unit) {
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
                contentDescription = photo.title ?: photo.description ?: "照片",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PhotoViewer(
    photos: List<PhotoItem>,
    index: Int,
    onClose: () -> Unit,
    onChange: (Int) -> Unit,
) {
    val photo = photos.getOrNull(index) ?: return
    val url = AppConfig.fileUrl(photo.url)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE000000))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onClose) {
                Text("关闭", color = Color.White, fontSize = 15.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("${index + 1} / ${photos.size}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            // 占位保持标题居中
            Box(modifier = Modifier.width(64.dp))
        }
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = url,
                contentDescription = photo.title ?: photo.description ?: "照片",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val caption = photo.description?.takeIf { it.isNotBlank() } ?: photo.title?.takeIf { it.isNotBlank() }
        if (caption != null) {
            Text(
                text = caption,
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TextButton(onClick = { if (index > 0) onChange(index - 1) }, enabled = index > 0) {
                Text("上一张", color = if (index > 0) Color.White else Color.White.copy(alpha = 0.35f))
            }
            TextButton(onClick = { if (index < photos.lastIndex) onChange(index + 1) }, enabled = index < photos.lastIndex) {
                Text("下一张", color = if (index < photos.lastIndex) Color.White else Color.White.copy(alpha = 0.35f))
            }
        }
    }
}
