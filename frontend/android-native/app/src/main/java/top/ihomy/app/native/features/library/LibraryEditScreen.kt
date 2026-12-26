package top.ihomy.app.nativeclient.features.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.AudiencePicker
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.VisibilityPickerButton
import top.ihomy.app.nativeclient.core.design.needsAudience
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.CreatedId
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.Locale
import java.util.UUID

@Suppress("UNUSED_PARAMETER")
@Composable
fun LibraryEditScreen(
    bookId: Long?,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = LocalDeviceLayout.current.isTablet
    val loggedIn = env.session.isLoggedIn
    val isEdit = bookId != null

    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var coverUrl by remember { mutableStateOf("") }
    var fileUrl by remember { mutableStateOf("") }
    var fileFormat by remember { mutableStateOf("") }
    var fileSize by remember { mutableStateOf<Long?>(null) }
    var categoryIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var tags by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("PUBLISHED") }
    var visibility by remember { mutableStateOf("FAMILY") }

    var categories by remember { mutableStateOf<List<LibraryCategory>>(emptyList()) }
    var audienceFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var audienceSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var audienceCanShare by remember { mutableStateOf(true) }
    var audienceLoaded by remember { mutableStateOf(false) }

    var initLoaded by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var initKey by remember { mutableIntStateOf(0) }

    var uploadingBook by remember { mutableStateOf(false) }
    var uploadingCover by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    var showCategoryPicker by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showParentPicker by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var newCategoryParentId by remember { mutableStateOf<Long?>(null) }
    var savingCategory by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(bookId, initKey) {
        initLoaded = false
        loadError = false
        title = ""
        author = ""
        description = ""
        coverUrl = ""
        fileUrl = ""
        fileFormat = ""
        fileSize = null
        categoryIds = emptyList()
        tags = ""
        status = "PUBLISHED"
        visibility = "FAMILY"
        audienceFamilies = emptyList()
        audienceSelected = emptyList()
        audienceCanShare = true
        audienceLoaded = false

        if (isEdit && bookId != null) {
            try {
                val b = env.api.get<LibraryBook>("/library/$bookId")
                title = b.title
                author = b.author.orEmpty()
                description = b.description.orEmpty()
                coverUrl = b.coverUrl.orEmpty()
                fileUrl = b.fileUrl.orEmpty()
                fileFormat = b.fileFormat.orEmpty()
                fileSize = b.fileSize
                categoryIds = b.categoryIds.orEmpty()
                tags = b.tags.orEmpty()
                status = b.status?.takeIf { it.isNotBlank() } ?: "PUBLISHED"
                visibility = b.visibility?.takeIf { it.isNotBlank() } ?: "FAMILY"
            } catch (_: Exception) {
                loadError = true
                initLoaded = true
                return@LaunchedEffect
            }
        }

        try {
            categories = env.api.get<List<LibraryCategory>>("/library/categories")
        } catch (_: Exception) {
        }

        if (!loggedIn) {
            audienceLoaded = true
            initLoaded = true
            return@LaunchedEffect
        }

        try {
            val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
            audienceFamilies = defaults.families
            if (isEdit && bookId != null) {
                val data = env.api.get<AudienceResponse>("/book/$bookId/audience")
                audienceSelected = data.selectedFamilyIds
                audienceCanShare = data.canShare
            } else {
                audienceSelected = defaults.targetFamilyIds
            }
        } catch (_: Exception) {
            audienceCanShare = false
        } finally {
            audienceLoaded = true
            initLoaded = true
        }
    }

    val bookPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || uploadingBook) return@rememberLauncherForActivityResult
        val rawName = libraryDisplayName(context, uri)
        val ext = libraryBookExtension(rawName, context.contentResolver.getType(uri))
        if (ext == null) {
            toast("上传失败")
            return@rememberLauncherForActivityResult
        }
        uploadingBook = true
        scope.launch {
            var temp: File? = null
            try {
                val fileName = rawName.ifBlank { "book.$ext" }
                val mime = libraryMimeOf(ext)
                val part = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "library_upload_${UUID.randomUUID()}.$ext")
                    temp = file
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        fileName,
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val res = env.api.postMultipart<LibraryUploadResult>("/library/upload", listOf(part))
                fileUrl = res.url
                fileFormat = res.fileFormat
                fileSize = res.fileSize
                if (title.isBlank()) {
                    title = fileName.replace(Regex("\\.[^.]+$"), "")
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                uploadingBook = false
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || uploadingCover) return@rememberLauncherForActivityResult
        uploadingCover = true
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
                    val file = File(context.cacheDir, "library_cover_${UUID.randomUUID()}.$ext")
                    temp = file
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        "cover.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val uploaded = env.api.postMultipart<UploadResult>("/file/upload", listOf(part))
                coverUrl = uploaded.url
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
                uploadingCover = false
            }
        }
    }

    fun addCategory() {
        val name = newCategoryName.trim()
        if (name.isEmpty() || savingCategory) return
        savingCategory = true
        scope.launch {
            try {
                env.api.post<Unit, LibraryCategoryPayload>(
                    "/library/categories",
                    LibraryCategoryPayload(name = name, parentId = newCategoryParentId),
                )
                try {
                    categories = env.api.get<List<LibraryCategory>>("/library/categories")
                } catch (_: Exception) {
                }
                toast("保存成功")
                newCategoryName = ""
                newCategoryParentId = null
                showCategoryDialog = false
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingCategory = false
            }
        }
    }

    fun save() {
        if (title.isBlank()) {
            toast("请输入书名")
            return
        }
        if (fileUrl.isBlank()) {
            toast("请上传文件")
            return
        }
        if (saving) return
        saving = true
        scope.launch {
            try {
                val payload = LibraryPayload(
                    title = title.trim(),
                    author = author,
                    description = description,
                    coverUrl = coverUrl.trim(),
                    fileUrl = fileUrl.trim(),
                    fileFormat = fileFormat,
                    fileSize = fileSize,
                    categoryIds = categoryIds,
                    tags = tags,
                    status = status,
                    visibility = visibility,
                )
                val picked: List<Long>? = if (audienceLoaded && audienceCanShare) {
                    if (needsAudience(visibility)) audienceSelected else emptyList()
                } else {
                    null
                }
                var id: Long? = bookId
                if (isEdit && bookId != null) {
                    env.api.put<Unit, LibraryPayload>("/library/$bookId", payload)
                    id = bookId
                } else {
                    val created = env.api.post<CreatedId, LibraryPayload>("/library", payload)
                    id = created.id
                }
                if (id != null && picked != null) {
                    try {
                        val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                            "/book/$id/audience",
                            AudiencePayload(targetFamilyIds = picked),
                        )
                        if (picked.isNotEmpty() && res.targetCount == 0) {
                            toast("还没有勾选具体家庭，保存后仍然只有自家人能看到。")
                        }
                    } catch (_: Exception) {
                        toast("内容已保存，但分享没有设置成功")
                    }
                }
                toast("保存成功")
                onBack()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    val flatCategories = remember(categories) { flattenLibraryCategories(categories) }
    val categoryLabel = categoryIds
        .mapNotNull { id -> categories.firstOrNull { it.id == id }?.name }
        .joinToString("、")

    EpScaffold(
        title = "编辑图书",
        onBack = onBack,
    ) {
        when {
            !initLoaded -> Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                LoadingState()
            }
            loadError -> ErrorState(message = "加载失败", onRetry = { initKey += 1 })
            else -> EpCard(
                padding = PaddingValues(
                    horizontal = if (isTablet) 24.dp else 16.dp,
                    vertical = if (isTablet) 20.dp else 16.dp,
                ),
                radius = 14.dp,
            ) {
                EpField("书名") {
                    EpInput(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = "请输入书名",
                    )
                }
                EpField("作者") {
                    EpInput(
                        value = author,
                        onValueChange = { author = it },
                        placeholder = "请输入作者",
                    )
                }
                EpField("电子书文件") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpInput(
                                value = fileUrl,
                                onValueChange = {},
                        readOnly = true,
                                placeholder = "点击右侧按钮上传文件",
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            EpButton(
                                text = "上传",
                                onClick = { bookPicker.launch(LIBRARY_UPLOAD_MIME_TYPES) },
                                loading = uploadingBook,
                            )
                        }
                        if (fileFormat.isNotEmpty()) {
                            val sizeText = (fileSize ?: 0L).takeIf { it > 0L }?.let { " · ${libraryFormatSize(it)}" }.orEmpty()
                            Text(
                                text = fileFormat + sizeText,
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                EpField("封面图片") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpInput(
                            value = coverUrl,
                            onValueChange = { coverUrl = it },
                            placeholder = "封面图片URL或点击上传",
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        EpButton(
                            text = "上传",
                            onClick = { coverPicker.launch("image/*") },
                            loading = uploadingCover,
                        )
                    }
                }
                EpField("简介") {
                    EpInput(
                        value = description,
                        onValueChange = { description = it },
                        placeholder = "请输入图书简介",
                        singleLine = false,
                        minHeight = 96.dp,
                        maxLines = 6,
                    )
                }
                EpField("所属分类") {
                    if (isTablet) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LibrarySelectBox(
                                text = categoryLabel,
                                placeholder = "选择分类(可多选)",
                                onClick = { showCategoryPicker = true },
                                modifier = Modifier.weight(1f),
                                clearable = categoryIds.isNotEmpty(),
                                onClear = { categoryIds = emptyList() },
                            )
                            EpButton(
                                text = "+ 新建分类",
                                onClick = {
                                    newCategoryName = ""
                                    newCategoryParentId = null
                                    showCategoryDialog = true
                                },
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LibrarySelectBox(
                                text = categoryLabel,
                                placeholder = "选择分类(可多选)",
                                onClick = { showCategoryPicker = true },
                                modifier = Modifier.fillMaxWidth(),
                                clearable = categoryIds.isNotEmpty(),
                                onClear = { categoryIds = emptyList() },
                            )
                            EpButton(
                                text = "+ 新建分类",
                                onClick = {
                                    newCategoryName = ""
                                    newCategoryParentId = null
                                    showCategoryDialog = true
                                },
                            )
                        }
                    }
                }
                EpField("标签") {
                    EpInput(
                        value = tags,
                        onValueChange = { tags = it },
                        placeholder = "标签，逗号分隔",
                    )
                }
                EpField("可见范围") {
                    VisibilityPickerButton(
                        value = visibility,
                        onChange = { visibility = it },
                    )
                }
                if (needsAudience(visibility)) {
                    val audienceShape = RoundedCornerShape(12.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 16.dp)
                            .clip(audienceShape)
                            .border(1.dp, palette.border, audienceShape)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (audienceCanShare) {
                            AudiencePicker(
                                selected = audienceSelected,
                                families = audienceFamilies,
                                onToggle = { id ->
                                    audienceSelected = if (id in audienceSelected) {
                                        audienceSelected - id
                                    } else {
                                        audienceSelected + id
                                    }
                                },
                            )
                        } else {
                            Text(
                                text = "当前设置下，你不能再把这条内容分享到圈外。",
                                color = palette.text2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
                if (isTablet) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        EpButton(
                            text = "保存",
                            onClick = { save() },
                            kind = EpButtonKind.Primary,
                            loading = saving,
                        )
                    }
                } else {
                    EpButton(
                        text = "保存",
                        onClick = { save() },
                        kind = EpButtonKind.Primary,
                        loading = saving,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        }
    }

    if (showCategoryPicker) {
        LibraryMultiChoiceDialog(
            title = "所属分类",
            choices = flatCategories,
            selected = categoryIds.map { it.toString() }.toSet(),
            onConfirm = { picked ->
                categoryIds = picked.mapNotNull { it.toLongOrNull() }
            },
            onDismiss = { showCategoryPicker = false },
            emptyText = "暂无分类，点击左侧+创建",
        )
    }

    if (showCategoryDialog) {
        val parentLabel = libraryCategoryName(categories, newCategoryParentId)
        EpDialog(
            title = "新建分类",
            onDismiss = { if (!savingCategory) showCategoryDialog = false },
            width = 380.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { showCategoryDialog = false },
                    dialog = true,
                    enabled = !savingCategory,
                )
                EpButton(
                    text = "确定",
                    onClick = { addCategory() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    enabled = newCategoryName.trim().isNotEmpty() && !savingCategory,
                    loading = savingCategory,
                )
            },
        ) {
            EpField("父分类") {
                LibrarySelectBox(
                    text = parentLabel,
                    placeholder = "根分类(无父级)",
                    onClick = { showParentPicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    clearable = newCategoryParentId != null,
                    onClear = { newCategoryParentId = null },
                )
            }
            EpField("输入分类名称") {
                EpInput(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    onSubmit = { addCategory() },
                )
            }
        }
    }

    if (showParentPicker) {
        LibraryChoiceDialog(
            title = "父分类",
            choices = flatCategories,
            selected = newCategoryParentId?.toString().orEmpty(),
            onSelect = { value -> newCategoryParentId = value.toLongOrNull() },
            onDismiss = { showParentPicker = false },
            noneLabel = "根分类(无父级)",
        )
    }
}

private val LIBRARY_UPLOAD_MIME_TYPES = arrayOf(
    "application/epub+zip",
    "application/pdf",
    "text/plain",
    "application/x-mobipocket-ebook",
    "application/octet-stream",
)

private fun libraryBookExtension(name: String, mime: String?): String? {
    val fromName = name.substringAfterLast('.', "").lowercase()
    if (fromName in setOf("epub", "pdf", "txt", "mobi")) return fromName
    return when (mime?.lowercase(Locale.ROOT)) {
        "application/epub+zip" -> "epub"
        "application/pdf" -> "pdf"
        "text/plain" -> "txt"
        "application/x-mobipocket-ebook" -> "mobi"
        else -> null
    }
}

private fun libraryDisplayName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
        } ?: uri.lastPathSegment.orEmpty()
    } catch (_: Exception) {
        uri.lastPathSegment.orEmpty()
    }
}

private fun libraryMimeOf(ext: String): String = when (ext.lowercase()) {
    "epub" -> "application/epub+zip"
    "pdf" -> "application/pdf"
    "txt" -> "text/plain"
    "mobi" -> "application/x-mobipocket-ebook"
    else -> "application/octet-stream"
}
