package top.ihomy.app.nativeclient.features.kitchen

import android.widget.Toast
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.net.ApiError

/**
 * 菜谱详情：封面/元信息头部、素材、设备、步骤（平板双栏）、厨房计时与删除。
 * 对应 frontend/src/views/kitchen/RecipeDetail.vue。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    recipeId: Long,
    fromTag: Boolean = false,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onEdit: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val userId = env.session.currentUserSnapshot()?.id

    var recipe by remember(recipeId) { mutableStateOf<RecipeDetail?>(null) }
    var error by remember(recipeId) { mutableStateOf<String?>(null) }
    var loading by remember(recipeId) { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(recipeId, refreshKey) {
        loading = true
        error = null
        recipe = try {
            env.api.get<RecipeDetail>("/kitchen/recipe/$recipeId")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "菜谱加载失败"
            null
        } finally {
            loading = false
        }
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    var following by remember(recipeId, userId, env.session.currentUserSnapshot()?.familyId) {
        mutableStateOf<FollowStart?>(null)
    }

    val current = recipe
    val ingredients = remember(current) { parseRecipeIngredients(current?.ingredients) }
    val equipment = remember(current) { parseRecipeEquipment(current?.equipment) }
    val steps = remember(current) { parseRecipeSteps(current?.steps).filter { it.hasContent() } }
    val canEdit = loggedIn && current?.canEditRecipe(userId, isOwner) == true
    val timerText = remember(current, steps) {
        if (current == null) {
            null
        } else {
            val lines = mutableListOf<String>()
            if (current.name.isNotBlank()) lines.add(current.name)
            steps.forEach { st -> if (st.content.isNotBlank()) lines.add(st.content) }
            lines.joinToString("\n")
        }
    }

    val history = remember(current, env.session.sessionGeneration) { current?.let { CookingHistory.Store(context, env, it) } }
    val count = ingredients.size + equipment.size
    var saved by remember(history) { mutableStateOf(history?.read(steps.size, count)) }
    var restart by remember(history) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(history, lifecycle, following) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && following == null && history != null) {
                scope.launch {
                    history.sync()
                    if (following == null) saved = history.read(steps.size, count)
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun begin(target: FollowStart) {
        history?.registerTimer()
        following = target.copy(restored = saved)
    }
    var tagConsumed by androidx.compose.runtime.saveable.rememberSaveable(recipeId) { mutableStateOf(false) }
    LaunchedEffect(history, fromTag) {
        if (fromTag && !tagConsumed && history != null && steps.isNotEmpty()) {
            val generation = env.session.sessionGeneration
            history.sync()
            if (generation == env.session.sessionGeneration && following == null && env.session.isLoggedIn) {
                saved = history.read(steps.size, count)
                tagConsumed = true
                begin(FollowStart(saved?.step ?: 0, readOnStart = true))
            }
        }
    }
    fun persist(value: CookingState) {
        history?.save(value)
        saved = value.takeIf { it.step >= 0 }
    }
    if (restart) EpConfirmDialog(
        title = "从头开始", message = "清除这道菜的跟做进度、备料勾选和计时？",
        onDismiss = { restart = false }, onConfirm = {
            restart = false
            persist(CookingState(step = -1))
            following = FollowStart(0)
        }, confirmText = "从头开始", cancelText = "取消",
    )
    val start = following
    if (start != null && current != null && start.index in steps.indices) {
        RecipeFollow(current.id, current.name, steps, ingredients, equipment, start, onSave = ::persist, onDismiss = { following = null })
    }
    EpScaffold(
        title = "菜谱详情",
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        when {
            loading && current == null -> LoadingState()
            error != null -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            current == null -> EmptyState("菜谱不存在")
            else -> {
                RecipeHeader(
                    recipe = current,
                    canEdit = canEdit,
                    onEdit = onEdit,
                    onDelete = { confirmDelete = true },
                )
                if (steps.isNotEmpty()) {
                    val resume = saved
                    RecipeAction(
                        if (resume == null) "开始做菜" else "继续做菜 · 第${resume.step + 1}步",
                        Modifier.fillMaxWidth().padding(top = 12.dp), prominent = true,
                    ) { begin(FollowStart(resume?.step ?: 0)) }
                }
                if (loggedIn || saved != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (loggedIn) top.ihomy.app.nativeclient.features.touch.TouchBind(
                            "RECIPE", recipeId.toString(), Modifier.weight(1f).heightIn(min = 46.dp),
                        )
                        if (steps.isNotEmpty() && saved != null) RecipeAction("从头开始") { restart = true }
                    }
                }
                if (loggedIn) KitchenTimerCard(recipeText = timerText?.takeIf { it.isNotBlank() })
                val hasIngredients = ingredients.isNotEmpty()
                val hasEquipment = equipment.isNotEmpty()
                val hasSteps = steps.isNotEmpty()
                if (hasIngredients || hasEquipment || hasSteps) {
                    val twoColumn = device.isTablet && hasSteps && (hasIngredients || hasEquipment)
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        if (twoColumn) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    if (hasIngredients) {
                                        IngredientsBlock(ingredients)
                                    }
                                    if (hasEquipment) {
                                        EquipmentBlock(equipment)
                                    }
                                }
                                Column(modifier = Modifier.weight(1.65f)) {
                                    if (hasSteps) {
                                        StepsBlock(steps = steps, onFollow = ::begin)
                                    }
                                }
                            }
                        } else {
                            if (hasIngredients) IngredientsBlock(ingredients)
                            if (hasEquipment) EquipmentBlock(equipment)
                            if (hasSteps) StepsBlock(steps = steps, onFollow = ::begin)
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete && current != null) {
        EpConfirmDialog(
            title = "提示",
            message = "确定删除这道菜谱吗？",
            onDismiss = { if (!deleting) confirmDelete = false },
            onConfirm = {
                if (!deleting) {
                    deleting = true
                    scope.launch {
                        try {
                            env.api.delete<Unit>("/kitchen/recipe/${current.id}")
                            toast("已删除")
                            confirmDelete = false
                            deleting = false
                            onBack()
                        } catch (e: Exception) {
                            deleting = false
                            toast((e as? ApiError)?.userMessage ?: "删除失败")
                        }
                    }
                }
            },
            busy = deleting,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeHeader(
    recipe: RecipeDetail,
    canEdit: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val cover = AppConfig.fileUrl(recipe.coverImage)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stacked = maxWidth <= 700.dp
        val coverWidth = if (stacked) 0.dp else 280.dp
        val coverHeight = if (stacked) 164.dp else 220.dp
        val coverContent: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .then(if (stacked) Modifier.fillMaxWidth() else Modifier.width(coverWidth))
                    .height(coverHeight)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.card2),
                contentAlignment = Alignment.Center,
            ) {
                if (cover != null) {
                    AsyncImage(
                        model = cover,
                        contentDescription = recipe.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    BowlGlyph(tint = palette.primary.copy(alpha = 0.55f), size = 60.dp)
                }
            }
        }
        val infoContent: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = recipe.name, modifier = Modifier.weight(1f),
                        color = palette.text, fontSize = if (stacked) 24.sp else 28.sp,
                        lineHeight = 32.sp, fontWeight = FontWeight.SemiBold,
                    )
                    if (canEdit) {
                        var showing by remember(recipe.id) { mutableStateOf(false) }
                        Box {
                            RecipeAction("更多") { showing = true }
                            DropdownMenu(expanded = showing, onDismissRequest = { showing = false }) {
                                DropdownMenuItem(text = { Text("编辑菜谱") }, onClick = {
                                    showing = false
                                    onEdit()
                                })
                                DropdownMenuItem(text = { Text("删除菜谱", color = palette.danger) }, onClick = {
                                    showing = false
                                    onDelete()
                                })
                            }
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MetaItem(label = "菜系", value = recipeDictText(RECIPE_CUISINES, recipe.cuisine))
                    MetaItem(label = "类别", value = recipeDictText(RECIPE_CATEGORIES, recipe.category))
                    val flavor = if (recipe.flavor.isNullOrBlank()) "" else recipeDictText(RECIPE_FLAVORS, recipe.flavor)
                    if (flavor.isNotEmpty()) {
                        MetaItem(label = "风味", value = flavor)
                    }
                }
                if (!recipe.description.isNullOrBlank()) {
                    Text(
                        text = recipe.description.orEmpty(),
                        color = palette.text2,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                if (!recipe.authorName.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EpGlyphIcon(glyph = EpGlyph.User, tint = palette.text2, size = 14.dp)
                        Text(
                            text = "作者: ${recipe.authorName.orEmpty()}",
                            color = palette.text2,
                            fontSize = 13.sp,
                        )
                    }
                }

            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .paperSurface(palette, radius = 14)
                .padding(16.dp),
        ) {
            if (cover == null) {
                infoContent()
            } else if (stacked) {
                coverContent()
                Spacer(Modifier.height(16.dp))
                infoContent()
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    coverContent()
                    Column(modifier = Modifier.weight(1f)) {
                        infoContent()
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaItem(label: String, value: String) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = "$label:", color = palette.text2, fontSize = 14.sp)
        Spacer(Modifier.width(4.dp))
        Text(text = value, color = palette.text2, fontSize = 14.sp)
    }
}

@Composable
private fun BlockTitle(icon: @Composable () -> Unit, text: String) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        icon()
        Text(
            text = text,
            color = palette.text,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun IngredientsBlock(ingredients: List<RecipeIngredient>) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
        BlockTitle(
            icon = { GoodsGlyph(tint = palette.text, size = 18.dp) },
            text = "用料",
        )
        EpAdaptiveGrid(
            items = ingredients,
            minCellWidth = 180.dp,
            spacing = 10.dp,
        ) { ing ->
            val shape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(palette.card, shape)
                    .border(1.dp, palette.border, shape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ing.name,
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (ing.quantity.isNotBlank()) {
                    Text(
                        text = ing.quantity + ing.unit,
                        color = palette.text2,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EquipmentBlock(equipment: List<RecipeEquipment>) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
        BlockTitle(
            icon = { CpuGlyph(tint = palette.text, size = 18.dp) },
            text = "厨具",
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            equipment.forEach { eq ->
                val shape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .clip(shape)
                        .background(palette.card, shape)
                        .border(1.dp, palette.border, shape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CpuGlyph(tint = palette.text2, size = 16.dp)
                    Text(
                        text = eq.name,
                        color = palette.text,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepsBlock(
    steps: List<RecipeStep>,
    onFollow: (FollowStart) -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
        BlockTitle(
            icon = { EpGlyphIcon(glyph = EpGlyph.List, tint = palette.text, size = 18.dp) },
            text = "步骤",
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            steps.forEachIndexed { index, st ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(palette.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = (index + 1).toString(),
                            color = palette.brandText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    val bodyShape = RoundedCornerShape(12.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(bodyShape)
                            .background(palette.card, bodyShape)
                            .border(1.dp, palette.border, bodyShape)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        RecipeGuidance(st)
                        if (st.content.isNotBlank()) {
                            Text(
                                text = st.content,
                                color = palette.text,
                                fontSize = 17.sp,
                                lineHeight = 26.sp,
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                        val image = AppConfig.fileUrl(st.imageUrl)
                        if (image != null) {
                            AsyncImage(
                                model = image,
                                contentDescription = "第 ${index + 1} 步图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .fillMaxWidth()
                                    .heightIn(max = 400.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                        if (st.videoUrl.isNotBlank()) {
                            RecipeAction("播放视频", Modifier.fillMaxWidth().padding(top = 8.dp)) { onFollow(FollowStart(index, "video")) }
                        }
                        if (st.audioUrl.isNotBlank()) {
                            RecipeAction("播放语音", Modifier.fillMaxWidth().padding(top = 8.dp)) { onFollow(FollowStart(index, "audio")) }
                        }
                        if (st.timerSeconds > 0) {
                            RecipeAction("从这一步跟做", Modifier.fillMaxWidth().padding(top = 8.dp), selected = true) {
                                onFollow(FollowStart(index))
                            }
                        }
                    }
                }
            }
        }
    }
}
