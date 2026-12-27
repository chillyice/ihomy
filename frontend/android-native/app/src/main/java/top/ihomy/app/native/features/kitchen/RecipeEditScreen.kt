package top.ihomy.app.nativeclient.features.kitchen

import android.content.Context
import android.net.Uri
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.net.ApiError

/**
 * 菜谱新增/编辑：基础信息、素材、设备、步骤（含图片/视频上传）。
 * 对应 frontend/src/views/kitchen/RecipeEdit.vue。
 */
@Composable
fun RecipeEditScreen(
    recipeId: Long?,
    initialTitle: String? = null,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val state by LocalEnvironment.current.session.state.collectAsState()
    val user = LocalEnvironment.current.session.currentUserSnapshot()
    key(state::class, user?.id, user?.familyId, user?.role, recipeId) {
        RecipeEditor(recipeId, initialTitle, onBack)
    }
}

@Composable
private fun RecipeEditor(recipeId: Long?, initialTitle: String?, onBack: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEdit = recipeId != null

    var loading by remember(recipeId) { mutableStateOf(isEdit) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }

    var name by remember(recipeId) { mutableStateOf(if (recipeId == null) initialTitle.orEmpty() else "") }
    var coverImage by remember(recipeId) { mutableStateOf("") }
    var cuisine by remember(recipeId) { mutableStateOf("OTHER") }
    var category by remember(recipeId) { mutableStateOf("HOT") }
    var flavor by remember(recipeId) { mutableStateOf("") }
    var description by remember(recipeId) { mutableStateOf("") }
    var ingredients by remember(recipeId) { mutableStateOf(listOf<RecipeIngredient>()) }
    var equipment by remember(recipeId) { mutableStateOf(listOf<RecipeEquipment>()) }
    var steps by remember(recipeId) { mutableStateOf(listOf<RecipeStep>()) }

    var pendingImageTarget by remember { mutableStateOf("cover") }
    var pendingVideoIndex by remember { mutableStateOf<Int?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(recipeId, refreshKey) {
        if (!env.session.isLoggedIn) {
            loading = false
            loadError = "登录后即可编辑菜谱"
            return@LaunchedEffect
        }
        val id = recipeId ?: return@LaunchedEffect
        loading = true
        loadError = null
        try {
            val r = env.api.get<RecipeDetail>("/kitchen/recipe/$id")
            if (!r.canEditRecipe(env.session.currentUserSnapshot()?.id, env.session.isOwner)) {
                loadError = "只有作者和家长可以编辑这道菜谱"
                return@LaunchedEffect
            }
            name = r.name
            coverImage = r.coverImage.orEmpty()
            cuisine = r.cuisine?.takeIf { it.isNotBlank() } ?: "OTHER"
            category = r.category?.takeIf { it.isNotBlank() } ?: "HOT"
            flavor = r.flavor.orEmpty()
            description = r.description.orEmpty()
            ingredients = parseRecipeIngredients(r.ingredients)
            equipment = parseRecipeEquipment(r.equipment)
            steps = parseRecipeSteps(r.steps)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = (e as? ApiError)?.userMessage ?: "菜谱加载失败"
        } finally {
            loading = false
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val target = pendingImageTarget
        pendingImageTarget = "cover"
        if (uri == null) return@rememberLauncherForActivityResult
        if (uploading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                val url = uploadPickedMedia(context, env.api, uri, video = false)
                if (target == "cover") {
                    coverImage = url
                } else {
                    val idx = target.removePrefix("stepImage:").toIntOrNull()
                    if (idx != null && idx in steps.indices) {
                        steps = steps.toMutableList().also { list ->
                            list[idx] = list[idx].copy(imageUrl = url)
                        }
                    }
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                uploading = false
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val idx = pendingVideoIndex
        pendingVideoIndex = null
        if (uri == null || idx == null) return@rememberLauncherForActivityResult
        if (uploading) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                val url = uploadPickedMedia(context, env.api, uri, video = true)
                if (idx in steps.indices) {
                    steps = steps.toMutableList().also { list ->
                        list[idx] = list[idx].copy(videoUrl = url)
                    }
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "上传失败")
            } finally {
                uploading = false
            }
        }
    }

    fun pickCover() {
        if (uploading) return
        pendingImageTarget = "cover"
        imagePicker.launch("image/*")
    }

    fun pickStepImage(index: Int) {
        if (uploading) return
        pendingImageTarget = "stepImage:$index"
        imagePicker.launch("image/*")
    }

    fun pickStepVideo(index: Int) {
        if (uploading) return
        pendingVideoIndex = index
        videoPicker.launch("video/*")
    }

    fun updateIngredient(index: Int, transform: (RecipeIngredient) -> RecipeIngredient) {
        if (index !in ingredients.indices) return
        ingredients = ingredients.toMutableList().also { it[index] = transform(it[index]) }
    }

    fun updateEquipment(index: Int, transform: (RecipeEquipment) -> RecipeEquipment) {
        if (index !in equipment.indices) return
        equipment = equipment.toMutableList().also { it[index] = transform(it[index]) }
    }

    fun updateStep(index: Int, transform: (RecipeStep) -> RecipeStep) {
        if (index !in steps.indices) return
        steps = steps.toMutableList().also { it[index] = transform(it[index]) }
    }

    fun save() {
        if (name.trim().isEmpty()) {
            toast("请填写菜名")
            return
        }
        if (saving || loading || uploading || loadError != null || !env.session.isLoggedIn) return
        saving = true
        scope.launch {
            try {
                val payload = RecipePayload(
                    name = name.trim(),
                    coverImage = coverImage,
                    cuisine = cuisine,
                    category = category,
                    flavor = flavor,
                    description = description,
                    ingredients = encodeRecipeIngredients(ingredients.filter { it.name.isNotBlank() }),
                    equipment = encodeRecipeEquipment(equipment.filter { it.name.isNotBlank() }),
                    steps = encodeRecipeSteps(
                        steps.filter { it.content.isNotBlank() || it.imageUrl.isNotBlank() || it.videoUrl.isNotBlank() },
                    ),
                )
                if (recipeId != null) {
                    env.api.put<Unit, RecipePayload>("/kitchen/recipe/$recipeId", payload)
                } else {
                    env.api.post<Unit, RecipePayload>("/kitchen/recipe", payload)
                }
                toast("已保存")
                onBack()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    EpScaffold(
        title = "编辑菜谱",
        onBack = onBack,
    ) {
        if (loading) {
            LoadingState()
        } else if (loadError != null) {
            ErrorState(message = loadError.orEmpty(), onRetry = { refreshKey++ })
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val compact = maxWidth <= 700.dp
                Column(modifier = Modifier.fillMaxWidth()) {

                    // 基础信息
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                        padding = PaddingValues(20.dp),
                        radius = 16.dp,
                    ) {
                        EpField("菜名（必填）") {
                            EpInput(
                                value = name,
                                onValueChange = { name = it },
                                maxLength = 100,
                                showCount = true,
                            )
                        }

                        EpField("封面图") {
                            val cover = AppConfig.fileUrl(coverImage)
                            val shape = RoundedCornerShape(8.dp)
                            if (cover != null) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 200.dp, height = 140.dp)
                                        .clip(shape)
                                        .epClickable(enabled = !uploading) { pickCover() },
                                ) {
                                    AsyncImage(
                                        model = cover,
                                        contentDescription = name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else {
                                EpButton(
                                    text = "+ 封面图",
                                    onClick = { pickCover() },
                                    kind = EpButtonKind.Default,
                                    small = true,
                                    enabled = !uploading,
                                )
                            }
                        }

                        if (compact) {
                            RecipeSelectField(
                                label = "菜系",
                                value = cuisine,
                                options = RECIPE_CUISINES,
                                onSelect = { cuisine = it },
                                clearable = true,
                            )
                            RecipeSelectField(
                                label = "类别",
                                value = category,
                                options = RECIPE_CATEGORIES,
                                onSelect = { category = it },
                            )
                            RecipeSelectField(
                                label = "风味",
                                value = flavor,
                                options = RECIPE_FLAVORS,
                                onSelect = { flavor = it },
                                clearable = true,
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    RecipeSelectField(
                                        label = "菜系",
                                        value = cuisine,
                                        options = RECIPE_CUISINES,
                                        onSelect = { cuisine = it },
                                        clearable = true,
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    RecipeSelectField(
                                        label = "类别",
                                        value = category,
                                        options = RECIPE_CATEGORIES,
                                        onSelect = { category = it },
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    RecipeSelectField(
                                        label = "风味",
                                        value = flavor,
                                        options = RECIPE_FLAVORS,
                                        onSelect = { flavor = it },
                                        clearable = true,
                                    )
                                }
                            }
                        }

                        EpField("简介") {
                            EpInput(
                                value = description,
                                onValueChange = { description = it },
                                singleLine = false,
                                minHeight = 60.dp,
                                maxLength = 500,
                                maxLines = 4,
                                showCount = true,
                            )
                        }
                    }

                    // 素材
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                        padding = PaddingValues(20.dp),
                        radius = 16.dp,
                    ) {
                        SectionHeader(
                            title = "素材",
                            addLabel = "添加素材",
                            onAdd = { ingredients = ingredients + RecipeIngredient() },
                        )
                        ingredients.forEachIndexed { index, ing ->
                            IngredientEditRow(
                                ingredient = ing,
                                compact = compact,
                                onNameChange = { v -> updateIngredient(index) { it.copy(name = v) } },
                                onQtyChange = { v -> updateIngredient(index) { it.copy(quantity = v) } },
                                onUnitChange = { v -> updateIngredient(index) { it.copy(unit = v) } },
                                onRemove = {
                                    ingredients = ingredients.toMutableList().also { it.removeAt(index) }
                                },
                            )
                        }
                    }

                    // 设备
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                        padding = PaddingValues(20.dp),
                        radius = 16.dp,
                    ) {
                        SectionHeader(
                            title = "设备",
                            addLabel = "添加设备",
                            onAdd = { equipment = equipment + RecipeEquipment() },
                        )
                        equipment.forEachIndexed { index, eq ->
                            EquipmentEditRow(
                                equipment = eq,
                                onNameChange = { v -> updateEquipment(index) { it.copy(name = v) } },
                                onRemove = {
                                    equipment = equipment.toMutableList().also { it.removeAt(index) }
                                },
                            )
                        }
                    }

                    // 步骤
                    EpCard(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                        padding = PaddingValues(20.dp),
                        radius = 16.dp,
                    ) {
                        SectionHeader(
                            title = "步骤",
                            addLabel = "添加步骤",
                            onAdd = { steps = steps + RecipeStep() },
                        )
                        steps.forEachIndexed { index, st ->
                            StepEditRow(
                                index = index,
                                step = st,
                                compact = compact,
                                uploading = uploading,
                                onContentChange = { v -> updateStep(index) { it.copy(content = v) } },
                                onPickImage = { pickStepImage(index) },
                                onPickVideo = { pickStepVideo(index) },
                                onRemove = {
                                    if (!uploading && index in steps.indices) {
                                        steps = steps.toMutableList().also { it.removeAt(index) }
                                    } else if (uploading) toast("请等图片或视频上传完成后再删除步骤")
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpButton(
                            text = "取消",
                            onClick = onBack,
                            kind = EpButtonKind.Default,
                            enabled = !saving,
                        )
                        EpButton(
                            text = "保存",
                            onClick = { save() },
                            kind = EpButtonKind.Primary,
                            enabled = !saving && !uploading,
                            loading = saving,
                        )
                    }
                }
            }
        }
    }
}

internal suspend fun uploadPickedMedia(
    context: Context,
    api: ApiClient,
    uri: Uri,
    video: Boolean,
): String {
    val fallbackMime = if (video) "video/mp4" else "image/jpeg"
    val mime = context.contentResolver.getType(uri) ?: fallbackMime
    val ext = when {
        mime.contains("png") -> "png"
        mime.contains("webp") -> "webp"
        mime.contains("gif") -> "gif"
        mime.contains("mp4") -> "mp4"
        mime.contains("webm") -> "webm"
        mime.contains("quicktime") -> "mov"
        mime.contains("3gpp") -> "3gp"
        video -> "mp4"
        else -> "jpg"
    }
    var temp: File? = null
    try {
        val part = withContext(Dispatchers.IO) {
            val file = File(context.cacheDir, "kitchen_${UUID.randomUUID()}.$ext")
            temp = file
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            MultipartBody.Part.createFormData(
                "file",
                "media.$ext",
                file.asRequestBody(mime.toMediaTypeOrNull()),
            )
        }
        val uploaded = api.postMultipart<UploadResult>("/file/upload", listOf(part))
        return uploaded.url
    } finally {
        withContext(Dispatchers.IO) { runCatching { temp?.delete() } }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    addLabel: String,
    onAdd: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            color = palette.text,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
        EpButton(
            text = addLabel,
            onClick = onAdd,
            kind = EpButtonKind.Default,
            small = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecipeSelectField(
    label: String,
    value: String,
    options: Map<String, String>,
    onSelect: (String) -> Unit,
    clearable: Boolean = false,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    EpField(label) {
        val shape = RoundedCornerShape(10.dp)
        val inputBg = palette.card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(shape)
                .background(inputBg, shape)
                .border(1.dp, palette.border, shape)
                .epClickable { open = true }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val shown = options[value] ?: if (value.isBlank()) "—" else value
            Text(
                text = shown,
                color = if (value.isBlank()) palette.text3 else palette.text,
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
    if (open) {
        EpDialog(
            title = label,
            onDismiss = { open = false },
            width = 420.dp,
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                options.forEach { (key, text) ->
                    ChoiceChip(
                        text = text,
                        selected = key == value,
                        onClick = {
                            onSelect(key)
                            open = false
                        },
                    )
                }
                if (clearable) {
                    ChoiceChip(
                        text = "清空",
                        selected = false,
                        onClick = {
                            onSelect("")
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CircleRemoveButton(onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(palette.danger)
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "✕",
            color = androidx.compose.ui.graphics.Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun IngredientEditRow(
    ingredient: RecipeIngredient,
    compact: Boolean,
    onNameChange: (String) -> Unit,
    onQtyChange: (String) -> Unit,
    onUnitChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    if (compact) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpInput(
                    value = ingredient.name,
                    onValueChange = onNameChange,
                    placeholder = "食材名",
                    modifier = Modifier.weight(1f),
                )
                CircleRemoveButton(onClick = onRemove)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpInput(
                    value = ingredient.quantity,
                    onValueChange = onQtyChange,
                    placeholder = "用量",
                    modifier = Modifier.weight(1f),
                )
                EpInput(
                    value = ingredient.unit,
                    onValueChange = onUnitChange,
                    placeholder = "单位",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EpInput(
            value = ingredient.name,
            onValueChange = onNameChange,
            placeholder = "食材名",
            modifier = Modifier.weight(1f),
        )
        EpInput(
            value = ingredient.quantity,
            onValueChange = onQtyChange,
            placeholder = "用量",
            modifier = Modifier.width(120.dp),
        )
        EpInput(
            value = ingredient.unit,
            onValueChange = onUnitChange,
            placeholder = "单位",
            modifier = Modifier.width(80.dp),
        )
        CircleRemoveButton(onClick = onRemove)
    }
}

@Composable
private fun EquipmentEditRow(
    equipment: RecipeEquipment,
    onNameChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EpInput(
            value = equipment.name,
            onValueChange = onNameChange,
            placeholder = "设备名",
            modifier = Modifier.weight(1f),
        )
        CircleRemoveButton(onClick = onRemove)
    }
}

@Composable
private fun StepEditRow(
    index: Int,
    step: RecipeStep,
    compact: Boolean,
    uploading: Boolean,
    onContentChange: (String) -> Unit,
    onPickImage: () -> Unit,
    onPickVideo: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.primary),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = (index + 1).toString(),
                color = palette.brandText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            EpInput(
                value = step.content,
                onValueChange = onContentChange,
                placeholder = "步骤说明",
                singleLine = false,
                minHeight = 60.dp,
                maxLines = 4,
            )
            if (compact) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StepMediaEditor(
                        label = "步骤图",
                        url = step.imageUrl,
                        isVideo = false,
                        uploading = uploading,
                        onPick = onPickImage,
                    )
                    StepMediaEditor(
                        label = "步骤视频",
                        url = step.videoUrl,
                        isVideo = true,
                        uploading = uploading,
                        onPick = onPickVideo,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        StepMediaEditor(
                            label = "步骤图",
                            url = step.imageUrl,
                            isVideo = false,
                            uploading = uploading,
                            onPick = onPickImage,
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        StepMediaEditor(
                            label = "步骤视频",
                            url = step.videoUrl,
                            isVideo = true,
                            uploading = uploading,
                            onPick = onPickVideo,
                        )
                    }
                }
            }
        }
        Box(modifier = Modifier.padding(top = 6.dp)) {
            CircleRemoveButton(onClick = onRemove)
        }
    }
}

@Composable
private fun StepMediaEditor(
    label: String,
    url: String,
    isVideo: Boolean,
    uploading: Boolean,
    onPick: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = palette.text2,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        val media = AppConfig.fileUrl(url)
        if (media == null) {
            EpButton(
                text = "+ $label",
                onClick = onPick,
                kind = EpButtonKind.Default,
                small = true,
                enabled = !uploading,
            )
        } else {
            val shape = RoundedCornerShape(8.dp)
            if (isVideo) {
                Row(
                    modifier = Modifier
                        .width(200.dp)
                        .height(140.dp)
                        .clip(shape)
                        .background(palette.card2, shape)
                        .border(1.dp, palette.border, shape)
                        .epClickable(enabled = !uploading) { onPick() }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    PlayGlyph(tint = palette.primary, size = 20.dp)
                    Text(
                        text = "步骤视频",
                        color = palette.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .width(200.dp)
                        .height(140.dp)
                        .clip(shape)
                        .epClickable(enabled = !uploading) { onPick() },
                ) {
                    AsyncImage(
                        model = media,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
