package top.ihomy.app.nativeclient.features.blog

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.features.home.RecentActivityStore
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.AudiencePicker
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.VisibilityPickerButton
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.needsAudience
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.BlogAiCoverRequest
import top.ihomy.app.nativeclient.core.models.BlogAiCoverResult
import top.ihomy.app.nativeclient.core.models.BlogAiCoverStatus
import top.ihomy.app.nativeclient.core.models.BlogCategoryNode
import top.ihomy.app.nativeclient.core.models.BlogItem
import top.ihomy.app.nativeclient.core.models.BlogPayload
import top.ihomy.app.nativeclient.core.models.CategoryPayload
import top.ihomy.app.nativeclient.core.models.CreatedId
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.UUID

/** 博客编辑页:1:1 移植 BlogEdit.vue(标题/封面/正文/分类/状态/可见范围/分享家庭)。 */
@Composable
fun BlogEditScreen(
    blogId: Long?,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet
    val isEdit = blogId != null
    val loggedIn = env.session.isLoggedIn

    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var coverImage by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("PUBLISHED") }
    var visibility by remember { mutableStateOf("FAMILY") }

    var categories by remember { mutableStateOf<List<BlogCategoryNode>>(emptyList()) }
    var legacyCategory by remember { mutableStateOf<String?>(null) }
    var categoryDialogOpen by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var newCatName by remember { mutableStateOf("") }
    var newCatParent by remember { mutableStateOf("") }
    var parentPickerOpen by remember { mutableStateOf(false) }
    var savingCategory by remember { mutableStateOf(false) }

    var aiAvailable by remember { mutableStateOf(false) }
    var aiCoverLoading by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var initLoaded by remember(blogId) { mutableStateOf(false) }
    var loadError by remember(blogId) { mutableStateOf<String?>(null) }
    var retry by remember(blogId) { mutableStateOf(0) }

    var audienceFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var audienceSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var audienceCanShare by remember { mutableStateOf(true) }
    var audienceLoaded by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(blogId, retry) {
        loadError = null
        initLoaded = false
        if (isEdit && blogId != null) {
            try {
                val b = env.api.get<BlogItem>("/blog/$blogId")
                title = b.title.orEmpty()
                content = b.content.orEmpty()
                coverImage = b.coverImage.orEmpty()
                category = b.category.orEmpty()
                status = if (b.status == "PUBLISHED") "PUBLISHED" else "DRAFT"
                visibility = b.visibility?.takeIf { it.isNotBlank() } ?: "FAMILY"
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                loadError = (e as? ApiError)?.userMessage ?: "加载失败"
                return@LaunchedEffect
            }
        }
        try {
            categories = env.api.get<List<BlogCategoryNode>>("/blog/categories")
        } catch (_: Exception) {
        }
        if (category.isNotEmpty() && categories.none { it.path == category }) legacyCategory = category
        try {
            val st = env.api.get<BlogAiCoverStatus>("/blog/ai-cover")
            aiAvailable = st.available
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
            if (isEdit && blogId != null) {
                val data = env.api.get<AudienceResponse>("/blog/$blogId/audience")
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

    val articleChoices = remember(categories, legacyCategory) {
        val list = flattenBlogCategories(categories, valueByPath = true).toMutableList()
        val legacy = legacyCategory
        if (!legacy.isNullOrBlank() && categories.none { it.path == legacy }) {
            list.add(CategoryChoice(value = legacy, label = legacy, depth = 0))
        }
        list
    }
    val parentChoices = remember(categories) { flattenBlogCategories(categories, valueByPath = false) }
    val parentName = remember(parentChoices, newCatParent) {
        parentChoices.firstOrNull { it.value == newCatParent }?.label.orEmpty()
    }

    fun openNewCatDialog() {
        newCatName = ""
        newCatParent = ""
        showCategoryDialog = true
    }

    fun addCategory() {
        val name = newCatName.trim()
        if (name.isEmpty() || savingCategory) return
        savingCategory = true
        scope.launch {
            try {
                env.api.post<Unit, CategoryPayload>(
                    "/blog/categories",
                    CategoryPayload(name = name, parentId = newCatParent.toLongOrNull()),
                )
                val parent = categories.firstOrNull { it.id?.toString() == newCatParent }
                category = if (parent != null) "${parent.path}/$name" else name
                showCategoryDialog = false
                toast("保存成功")
                try {
                    categories = env.api.get<List<BlogCategoryNode>>("/blog/categories")
                } catch (_: Exception) {
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingCategory = false
            }
        }
    }

    fun generateCover() {
        if (!aiAvailable || aiCoverLoading || uploading || loading) return
        if (title.trim().isEmpty()) {
            toast("请输入标题")
            return
        }
        aiCoverLoading = true
        scope.launch {
            try {
                val res = env.api.post<BlogAiCoverResult, BlogAiCoverRequest>(
                    "/blog/ai-cover",
                    BlogAiCoverRequest(title = title, content = content),
                )
                if (!res.url.isNullOrBlank()) {
                    coverImage = res.url
                    toast("封面已生成")
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "生成失败")
            } finally {
                aiCoverLoading = false
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || uploading || aiCoverLoading || loading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            var temp: File? = null
            try {
                val mime = withContext(Dispatchers.IO) { context.contentResolver.getType(uri) } ?: "image/jpeg"
                val ext = when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val part = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "blog_cover_${UUID.randomUUID()}.$ext")
                    temp = file
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    MultipartBody.Part.createFormData(
                        "file",
                        "cover.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                }
                val uploaded = env.api.postMultipart<UploadResult>("/file/upload", listOf(part))
                coverImage = uploaded.url
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { runCatching { temp?.delete() } }
                uploading = false
            }
        }
    }

    fun save() {
        if (!initLoaded || loadError != null || loading || uploading || aiCoverLoading || savingCategory) return
        if (title.trim().isEmpty()) {
            toast("请输入标题")
            return
        }
        val generation = env.session.sessionGeneration
        loading = true
        scope.launch {
            try {
                val payload = BlogPayload(
                    title = title.trim(),
                    content = content,
                    coverImage = coverImage,
                    category = category,
                    status = status,
                    visibility = visibility,
                )
                val picked: List<Long>? =
                    if (audienceLoaded && audienceCanShare && status == "PUBLISHED") {
                        if (needsAudience(visibility)) audienceSelected else emptyList()
                    } else {
                        null
                    }
                var id: Long? = blogId
                if (isEdit && blogId != null) {
                    env.api.put<Unit, BlogPayload>("/blog/$blogId", payload)
                    id = blogId
                } else {
                    val created = env.api.post<CreatedId, BlogPayload>("/blog", payload)
                    id = created.id
                }
                if (generation != env.session.sessionGeneration) return@launch
                if (id != null && picked != null) {
                    try {
                        val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                            "/blog/$id/audience",
                            AudiencePayload(picked),
                        )
                        if (picked.isNotEmpty() && res.targetCount == 0) {
                            toast("还没有勾选具体家庭，保存后仍然只有自家人能看到。")
                        }
                    } catch (_: Exception) {
                        toast("内容已保存，但分享没有设置成功")
                    }
                }
                if (generation != env.session.sessionGeneration) return@launch
                toast("保存成功")
                id?.takeIf { it > 0 }?.let {
                    RecentActivityStore.record(context, env, generation, "BLOG", it.toString(), payload.title)
                }
                onSaved()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                loading = false
            }
        }
    }

    EpScaffold(
        title = if (isEdit) "编辑博客" else "写博客",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = if (isEdit && blogId != null) "/blog/edit/$blogId" else "/blog/edit",
    ) {
        if (loadError != null) {
            top.ihomy.app.nativeclient.core.design.ErrorState(loadError.orEmpty(), onRetry = { retry++ })
        } else if (isEdit && !initLoaded) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                top.ihomy.app.nativeclient.core.design.LoadingState()
            }
        } else {
            EpCard(
                padding = PaddingValues(
                    horizontal = if (isTablet) 24.dp else 16.dp,
                    vertical = if (isTablet) 20.dp else 16.dp,
                ),
                radius = 14.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    EpField("标题") {
                        EpInput(
                            value = title,
                            onValueChange = { title = it },
                            placeholder = "博客标题",
                        )
                    }
                    EpField("封面图片") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val boxShape = RoundedCornerShape(8.dp)
                            val boxBorder = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.16f) else Color(0xFFE4DDD0)
                            Box(
                                modifier = Modifier
                                    .width(180.dp)
                                    .height(100.dp)
                                    .clip(boxShape)
                                    .border(
                                        1.dp,
                                        boxBorder,
                                        boxShape,
                                    )
                                    .epClickable(enabled = !uploading && !aiCoverLoading && !loading) { imagePicker.launch("image/*") },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (coverImage.isNotBlank()) {
                                    AsyncImage(
                                        model = AppConfig.fileUrl(coverImage),
                                        contentDescription = "封面图片",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(if (palette.isWarm) palette.bg else palette.card2),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "上传封面",
                                            color = palette.text2,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                                if (aiCoverLoading) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.55f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "正在生成封面…",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                            if (aiAvailable) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, boxBorder, CircleShape)
                                        .background(if (palette.isWarm) palette.card else palette.card2, CircleShape)
                                        .epClickable(enabled = !aiCoverLoading && !uploading && !loading) { generateCover() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = "AI 生成封面",
                                        tint = palette.text,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            if (coverImage.isNotBlank()) {
                                EpButton(
                                    text = "移除",
                                    onClick = { coverImage = "" },
                                    enabled = !uploading && !aiCoverLoading && !loading,
                                    kind = EpButtonKind.DangerText,
                                    small = true,
                                )
                            }
                        }
                    }
                    EpField("正文（Markdown）") {
                        BlogTextarea(
                            value = content,
                            onValueChange = { content = it },
                            placeholder = "支持 Markdown",
                            minHeight = 320,
                        )
                    }
                    EpField("分类") {
                        if (isTablet) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CategorySelectBox(
                                    text = category,
                                    placeholder = "选择分类",
                                    onClick = { categoryDialogOpen = true },
                                    onClear = { category = "" },
                                    clearable = true,
                                    modifier = Modifier.weight(1f),
                                )
                                EpButton(text = "+ 新建分类", onClick = { openNewCatDialog() })
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CategorySelectBox(
                                    text = category,
                                    placeholder = "选择分类",
                                    onClick = { categoryDialogOpen = true },
                                    onClear = { category = "" },
                                    clearable = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                EpButton(
                                    text = "+ 新建分类",
                                    onClick = { openNewCatDialog() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    EpField("状态") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EpRadio(
                                label = "草稿",
                                selected = status == "DRAFT",
                                onClick = { status = "DRAFT" },
                            )
                            EpRadio(
                                label = "发布",
                                selected = status == "PUBLISHED",
                                onClick = { status = "PUBLISHED" },
                            )
                        }
                    }
                    EpField("可见范围") {
                        VisibilityPickerButton(
                            value = visibility,
                            onChange = { visibility = it },
                        )
                    }
                    if (status == "PUBLISHED" && needsAudience(visibility)) {
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .border(1.dp, palette.border, shape)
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
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        ) {
                            EpButton(
                                text = "保存",
                                onClick = { save() },
                                enabled = initLoaded && !uploading && !aiCoverLoading && !savingCategory,
                                kind = EpButtonKind.Primary,
                                loading = loading,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        ) {
                            EpButton(
                                text = "保存",
                                onClick = { save() },
                                enabled = initLoaded && !uploading && !aiCoverLoading && !savingCategory,
                                kind = EpButtonKind.Primary,
                                loading = loading,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (categoryDialogOpen) {
        CategoryChoiceDialog(
            title = "选择分类",
            choices = articleChoices,
            selected = category,
            noneLabel = "无分类",
            onSelect = {
                category = it
                categoryDialogOpen = false
            },
            onDismiss = { categoryDialogOpen = false },
        )
    }

    if (showCategoryDialog) {
        EpDialog(
            title = "新建分类",
            onDismiss = { if (!savingCategory) showCategoryDialog = false },
            width = 380.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { showCategoryDialog = false },
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = { addCategory() },
                    kind = EpButtonKind.Primary,
                    enabled = newCatName.trim().isNotEmpty() && !savingCategory,
                    loading = savingCategory,
                    dialog = true,
                )
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                EpField("父分类") {
                    CategorySelectBox(
                        text = parentName,
                        placeholder = "顶级分类",
                        onClick = { parentPickerOpen = true },
                        onClear = { newCatParent = "" },
                        clearable = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                EpField("输入分类名称") {
                    EpInput(
                        value = newCatName,
                        onValueChange = { newCatName = it },
                        onSubmit = { addCategory() },
                    )
                }
            }
        }
    }

    if (parentPickerOpen) {
        CategoryChoiceDialog(
            title = "父分类",
            choices = parentChoices,
            selected = newCatParent,
            noneLabel = "顶级分类",
            onSelect = {
                newCatParent = it
                parentPickerOpen = false
            },
            onDismiss = { parentPickerOpen = false },
        )
    }
}
