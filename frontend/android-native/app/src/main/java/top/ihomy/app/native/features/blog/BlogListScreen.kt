package top.ihomy.app.nativeclient.features.blog

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.BlogCategoryNode
import top.ihomy.app.nativeclient.core.models.BlogItem
import top.ihomy.app.nativeclient.core.models.BlogPage
import top.ihomy.app.nativeclient.core.models.CategoryPayload
import top.ihomy.app.nativeclient.core.models.CategoryRenamePayload
import top.ihomy.app.nativeclient.core.net.ApiError

/** 博客列表页:1:1 移植 BlogList.vue(原生平板最大 1100dp,始终走无侧栏形态)。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlogListScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenBlog: (Long) -> Unit,
    onEditBlog: (Long?) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet
    val user = env.session.currentUserSnapshot()
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val authUser = user

    var list by remember { mutableStateOf<List<BlogItem>>(emptyList()) }
    var catCounts by remember { mutableStateOf<List<BlogCategoryNode>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searchKeyword by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("") }
    var activeTag by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf("recent") }
    var refreshKey by remember { mutableIntStateOf(0) }
    var categoryPickerOpen by remember { mutableStateOf(false) }
    var tagMenuOpen by remember { mutableStateOf(false) }

    var catDialogVisible by remember { mutableStateOf(false) }
    var catDialogMode by remember { mutableStateOf("add") }
    var catDialogId by remember { mutableStateOf<Long?>(null) }
    var catDialogName by remember { mutableStateOf("") }
    var catDialogParentId by remember { mutableStateOf<Long?>(null) }
    var catDialogOldPath by remember { mutableStateOf("") }
    var catDialogSaving by remember { mutableStateOf(false) }
    var parentPickerOpen by remember { mutableStateOf(false) }

    var delCatVisible by remember { mutableStateOf(false) }
    var delCatId by remember { mutableStateOf<Long?>(null) }
    var delCatName by remember { mutableStateOf("") }
    var delCatPath by remember { mutableStateOf("") }
    var delCatCount by remember { mutableIntStateOf(0) }
    var delCatMode by remember { mutableStateOf("move") }
    var delCatSaving by remember { mutableStateOf(false) }

    var deleteBlogTarget by remember { mutableStateOf<BlogItem?>(null) }
    var deleteBlogBusy by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun load() {
        loading = true
        try {
            val query = mutableMapOf(
                "current" to "1",
                "size" to "50",
            )
            if (activeCategory.isNotEmpty()) query["category"] = activeCategory
            if (searchKeyword.isNotEmpty()) query["keyword"] = searchKeyword
            val data = env.api.get<BlogPage>("/blog/list", query)
            list = data.records
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            toast((e as? ApiError)?.userMessage ?: "加载失败")
        } finally {
            loading = false
        }
    }

    suspend fun loadCategoryCounts() {
        try {
            catCounts = env.api.get<List<BlogCategoryNode>>("/blog/categories/counts")
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(refreshKey) {
        val counts = async { loadCategoryCounts() }
        load()
        counts.await()
    }

    val allTags = remember(list) {
        val set = LinkedHashSet<String>()
        list.forEach { b -> splitBlogTags(b.tags).forEach { set.add(it) } }
        set.toList()
    }
    val filteredList = remember(list, activeTag, sortBy) {
        var arr = list
        if (activeTag.isNotEmpty()) {
            arr = arr.filter { splitBlogTags(it.tags).contains(activeTag) }
        }
        if (sortBy == "views") {
            arr = arr.sortedByDescending { it.viewCount }
        }
        arr
    }
    val categoryChoices = remember(catCounts) { flattenBlogCategories(catCounts, valueByPath = true) }
    val activeCategoryLabel = remember(activeCategory, categoryChoices) {
        categoryChoices.firstOrNull { it.value == activeCategory }?.label ?: activeCategory
    }

    fun reloadList() {
        scope.launch { load() }
    }

    fun toggleSort() {
        sortBy = if (sortBy == "recent") "views" else "recent"
        reloadList()
    }

    fun openCategoryDialog(mode: String, node: BlogCategoryNode? = null) {
        catDialogMode = mode
        if (mode == "edit" && node != null) {
            catDialogId = node.id
            catDialogName = node.name
            catDialogParentId = node.parentId
            catDialogOldPath = node.path
        } else {
            catDialogId = null
            catDialogName = ""
            catDialogParentId = null
            catDialogOldPath = ""
        }
        catDialogVisible = true
    }

    fun saveCategory() {
        val name = catDialogName.trim()
        if (name.isEmpty() || catDialogSaving) return
        catDialogSaving = true
        scope.launch {
            try {
                if (catDialogMode == "add") {
                    env.api.post<Unit, CategoryPayload>("/blog/categories", CategoryPayload(name = name, parentId = catDialogParentId))
                } else {
                    val id = catDialogId ?: return@launch
                    env.api.put<Unit, CategoryRenamePayload>("/blog/categories", CategoryRenamePayload(id = id, name = name, parentId = catDialogParentId))
                }
                toast("保存成功")
                catDialogVisible = false
                loadCategoryCounts()
                if (catDialogMode == "edit" && activeCategory == catDialogOldPath) {
                    load()
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                catDialogSaving = false
            }
        }
    }

    fun openDeleteCategory(node: BlogCategoryNode) {
        delCatId = node.id
        delCatName = node.name
        delCatPath = node.path
        delCatCount = blogCategoryCountWithChildren(catCounts, node)
        delCatMode = "move"
        delCatVisible = true
    }

    fun confirmDeleteCategory() {
        if (delCatSaving) return
        val id = delCatId ?: return
        delCatSaving = true
        scope.launch {
            try {
                env.api.delete<Unit>(
                    "/blog/categories",
                    mapOf("id" to id.toString(), "mode" to delCatMode),
                )
                toast("已删除")
                delCatVisible = false
                if (activeCategory == delCatPath) activeCategory = ""
                loadCategoryCounts()
                load()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                delCatSaving = false
            }
        }
    }

    fun confirmDeleteBlog() {
        val target = deleteBlogTarget ?: return
        if (deleteBlogBusy) return
        deleteBlogBusy = true
        scope.launch {
            try {
                env.api.delete<Unit>("/blog/${target.id}")
                toast("已删除")
                deleteBlogTarget = null
                load()
                loadCategoryCounts()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                deleteBlogBusy = false
            }
        }
    }

    EpScaffold(
        title = "博客",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/blog",
        onRefresh = { refreshKey++ },
    ) {
        WebToolbar {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BlogSearchInput(
                    value = searchKeyword,
                    onValueChange = { next ->
                        val had = searchKeyword
                        searchKeyword = next
                        if (next.isEmpty() && had.isNotEmpty()) reloadList()
                    },
                    onSubmit = { reloadList() },
                    modifier = Modifier.width(220.dp),
                )
                if (catCounts.isNotEmpty() || loggedIn) {
                    CategorySelectBox(
                        text = activeCategoryLabel,
                        placeholder = "全部",
                        onClick = { categoryPickerOpen = true },
                        modifier = Modifier.width(160.dp),
                        clearable = activeCategory.isNotEmpty(),
                        onClear = {
                            activeCategory = ""
                            reloadList()
                        },
                        height = 32,
                    )
                }
                if (allTags.isNotEmpty()) {
                    Box {
                        Row(
                            modifier = Modifier
                                .width(140.dp)
                                .height(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.card)
                                .border(
                                    1.dp,
                                    palette.border,
                                    RoundedCornerShape(10.dp),
                                )
                                .epClickable { tagMenuOpen = true }
                                .padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = activeTag.ifEmpty { "标签" },
                                color = if (activeTag.isEmpty()) {
                                    palette.text3
                                } else {
                                    palette.text
                                },
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (activeTag.isNotEmpty()) {
                                Text(
                                    text = "✕",
                                    color = palette.text3,
                                    fontSize = 11.sp,
                                    modifier = Modifier.epClickable { activeTag = "" },
                                )
                            }
                            WebGlyphIcon(WebGlyph.ChevronDown, palette.text2.copy(alpha = 0.7f), size = 13.dp)
                        }
                        DropdownMenu(
                            expanded = tagMenuOpen,
                            onDismissRequest = { tagMenuOpen = false },
                        ) {
                            allTags.forEach { tg ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "#$tg",
                                            color = if (activeTag == tg) palette.accent else palette.text,
                                            fontSize = 13.sp,
                                        )
                                    },
                                    onClick = {
                                        activeTag = if (activeTag == tg) "" else tg
                                        tagMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
                BlogSortButton(sortBy = sortBy, onClick = { toggleSort() })
                Text(
                    text = "${filteredList.size} 篇",
                    color = palette.text2.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    maxLines = 1,
                )
                if (isTablet) {
                    EpTabletToolbarActions(
                        title = "博客",
                        webPath = "/blog",
                        onOpenWeb = onOpenWeb,
                        onRefresh = { refreshKey++ },
                    )
                }
                Spacer(Modifier.weight(1f))
                if (loggedIn) {
                    ManageCategoryButton(onClick = { openCategoryDialog("add") })
                    BlogWriteButton(text = "写博客", onClick = { onEditBlog(null) })
                }
            }
        }

        when {
            loading && list.isEmpty() -> LoadingState()
            else -> {
                if (filteredList.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = when {
                                activeCategory.isNotEmpty() -> "分类「$activeCategory」下还没有博客"
                                !loggedIn -> "暂无公开博客"
                                else -> "还没有博客，去写第一篇吧"
                            },
                            color = palette.text2,
                            fontSize = 14.sp,
                        )
                        if (loggedIn) {
                            BlogWriteButton(text = "写第一篇博客", onClick = { onEditBlog(null) })
                        }
                    }
                } else if (palette.isWarm) {
                    BlogColumns {
                        filteredList.forEach { blog ->
                            BlogCard(
                                blog = blog,
                                warm = true,
                                isTablet = isTablet,
                                canEdit = loggedIn && blogCanEdit(blog, isOwner, authUser?.id),
                                onClick = { onOpenBlog(blog.id) },
                                onEdit = { onEditBlog(blog.id) },
                                onDelete = { deleteBlogTarget = blog },
                                onTagClick = { tg -> activeTag = if (activeTag == tg) "" else tg },
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        filteredList.forEach { blog ->
                            BlogCard(
                                blog = blog,
                                warm = false,
                                isTablet = isTablet,
                                canEdit = loggedIn && blogCanEdit(blog, isOwner, authUser?.id),
                                onClick = { onOpenBlog(blog.id) },
                                onEdit = { onEditBlog(blog.id) },
                                onDelete = { deleteBlogTarget = blog },
                                onTagClick = { tg -> activeTag = if (activeTag == tg) "" else tg },
                            )
                        }
                    }
                }
            }
        }
    }

    if (categoryPickerOpen) {
        CategoryChoiceDialog(
            title = "选择分类",
            choices = categoryChoices,
            selected = activeCategory,
            noneLabel = "全部",
            onSelect = { value ->
                activeCategory = value
                categoryPickerOpen = false
                reloadList()
            },
            onDismiss = { categoryPickerOpen = false },
            width = 360,
        )
    }

    if (catDialogVisible) {
        val exclude = remember(catCounts, catDialogMode, catDialogId) {
            if (catDialogMode == "edit") blogCategoryExcludeIds(catCounts, catDialogId) else emptySet()
        }
        val parentChoices = remember(catCounts, exclude) {
            flattenBlogCategories(catCounts, valueByPath = false, excludeIds = exclude)
        }
        val parentLabel = remember(catDialogParentId, parentChoices) {
            parentChoices.firstOrNull { it.value == catDialogParentId?.toString() }?.label ?: ""
        }
        EpDialog(
            title = if (catDialogMode == "add") "新建分类" else "重命名",
            onDismiss = { if (!catDialogSaving) catDialogVisible = false },
            width = 360.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { catDialogVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !catDialogSaving,
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = { saveCategory() },
                    kind = EpButtonKind.Primary,
                    enabled = catDialogName.trim().isNotEmpty() && !catDialogSaving,
                    loading = catDialogSaving,
                    dialog = true,
                )
            },
        ) {
            Text(text = "父分类", color = palette.text, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            CategorySelectBox(
                text = parentLabel,
                placeholder = "顶级分类",
                onClick = { parentPickerOpen = true },
                modifier = Modifier.fillMaxWidth(),
                clearable = catDialogParentId != null,
                onClear = { catDialogParentId = null },
            )
            Spacer(Modifier.height(18.dp))
            Text(text = "输入分类名称", color = palette.text, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            BlogSingleInput(
                value = catDialogName,
                onValueChange = { catDialogName = it },
                placeholder = "",
                onSubmit = { saveCategory() },
            )
        }
        if (parentPickerOpen) {
            CategoryChoiceDialog(
                title = "父分类",
                choices = parentChoices,
                selected = catDialogParentId?.toString().orEmpty(),
                noneLabel = "顶级分类",
                onSelect = { value ->
                    catDialogParentId = value.toLongOrNull()
                    parentPickerOpen = false
                },
                onDismiss = { parentPickerOpen = false },
                width = 360,
            )
        }
    }

    if (delCatVisible) {
        EpDialog(
            title = "删除分类",
            onDismiss = { if (!delCatSaving) delCatVisible = false },
            width = 380.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { delCatVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !delCatSaving,
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = { confirmDeleteCategory() },
                    kind = EpButtonKind.Danger,
                    enabled = !delCatSaving,
                    loading = delCatSaving,
                    dialog = true,
                )
            },
        ) {
            Text(
                text = delCatName,
                color = palette.primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            if (delCatCount > 0) {
                Text(
                    text = "该分类下有博客，请选择处理方式：",
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpRadio(
                        label = "移入全部 (${delCatCount})",
                        selected = delCatMode == "move",
                        onClick = { delCatMode = "move" },
                    )
                    EpRadio(
                        label = "删除博客 (${delCatCount})",
                        selected = delCatMode == "delete",
                        onClick = { delCatMode = "delete" },
                    )
                }
            } else {
                Text(
                    text = "确定删除分类?",
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }

    val deleteTarget = deleteBlogTarget
    if (deleteTarget != null) {
        EpDialog(
            title = "提示",
            onDismiss = { if (!deleteBlogBusy) deleteBlogTarget = null },
            width = 360.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { deleteBlogTarget = null },
                    kind = EpButtonKind.Default,
                    enabled = !deleteBlogBusy,
                    dialog = true,
                )
                EpButton(
                    text = "删除",
                    onClick = { confirmDeleteBlog() },
                    kind = EpButtonKind.Danger,
                    enabled = !deleteBlogBusy,
                    loading = deleteBlogBusy,
                    dialog = true,
                )
            },
        ) {
            Text(
                text = "确定删除这篇博客？",
                color = palette.text,
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
        }
    }
}

@Composable
private fun BlogSearchInput(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val inputBg = palette.card
    val borderColor = palette.border
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = palette.text, fontSize = 14.sp),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, borderColor, shape),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WebGlyphIcon(WebGlyph.Search, palette.text2, size = 14.dp)
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = "搜索标题/内容",
                            color = palette.text3,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (value.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = palette.text3,
                        fontSize = 11.sp,
                        modifier = Modifier.epClickable { onValueChange("") },
                    )
                }
            }
        },
    )
}

@Composable
private fun BlogSingleInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val inputBg = palette.card
    val borderColor = palette.border
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = palette.text, fontSize = 14.sp),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, borderColor, shape),
        decorationBox = { inner ->
            Box(
                modifier = Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(text = placeholder, color = palette.text3, fontSize = 14.sp)
                }
                inner()
            }
        },
    )
}

/** 对齐 Web column-count: 2 和 break-inside: avoid。保持顺序，以两列实际高度决定断点。 */
internal fun blogColumnSplit(heights: List<Int>, gap: Int): Int {
    if (heights.size < 2) return heights.size
    val total = heights.sum() + gap * (heights.size - 2)
    var left = 0
    var best = Int.MAX_VALUE
    var split = 1
    for (index in 0 until heights.lastIndex) {
        left += heights[index] + if (index == 0) 0 else gap
        val taller = maxOf(left, total - left)
        if (taller <= best) {
            best = taller
            split = index + 1
        }
    }
    return split
}

@Composable
private fun BlogColumns(content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { children, constraints ->
        val gap = 16.dp.roundToPx()
        val width = constraints.maxWidth
        val column = ((width - gap) / 2).coerceAtLeast(0)
        val cells = children.map { it.measure(Constraints.fixedWidth(column)) }
        val split = blogColumnSplit(cells.map { it.height }, gap)
        val offsets = IntArray(cells.size)
        val heights = IntArray(2)
        cells.forEachIndexed { index, cell ->
            val side = if (index < split) 0 else 1
            offsets[index] = heights[side] + if (index == 0 || index == split) 0 else gap
            heights[side] = offsets[index] + cell.height
        }
        layout(width, maxOf(heights[0], heights[1]).coerceIn(constraints.minHeight, constraints.maxHeight)) {
            cells.forEachIndexed { index, cell ->
                cell.placeRelative(if (index < split) 0 else width - column, offsets[index])
            }
        }
    }
}

@Composable
private fun BlogCard(
    blog: BlogItem,
    warm: Boolean,
    isTablet: Boolean,
    canEdit: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onTagClick: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val original = AppConfig.fileUrl(blog.coverImage)
    val thumb = AppConfig.fileUrl(blogThumbUrl(blog.coverImage))
    var thumbFailed by remember(original, thumb) { mutableStateOf(false) }
    val coverModel = if (thumbFailed || thumb.isNullOrBlank()) original else thumb
    val draftColor = if (palette.isDark) Color(0xFFD4B86A) else Color(0xFF8A6D3B)
    val cardShape = RoundedCornerShape(if (warm) 16.dp else 14.dp)
    Box(modifier = Modifier.fillMaxWidth()) {
        if (warm) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(palette.card, cardShape)
                    .border(1.dp, palette.border, cardShape)
                    .epClickable(onClick = onClick),
            ) {
                if (!blog.coverImage.isNullOrBlank()) {
                    AsyncImage(
                        model = coverModel,
                        onError = { if (coverModel != original) thumbFailed = true },
                        contentDescription = blog.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = blog.title,
                            color = palette.text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 24.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (blog.status == "DRAFT") {
                            Text(
                                text = "草稿",
                                color = draftColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (palette.isDark) palette.brand.copy(alpha = 0.15f) else Color(0xFF8A6D3B).copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 1.dp),
                            )
                        }
                        if (blog.sharedFrom != null) {
                            Text(
                                text = sharedFromText(blog.sharedFrom),
                                color = palette.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.brand.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 1.dp),
                            )
                        }
                    }
                    val summary = getBlogSummary(blog)
                    if (summary.isNotEmpty()) {
                        Text(
                            text = summary,
                            color = palette.text2,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BlogCardFooter(blog, isTablet, stacked = !isTablet, onTagClick)
                }
            }
        } else {
            EpCard(
                padding = PaddingValues(0.dp),
                radius = 14.dp,
                modifier = Modifier.epClickable(onClick = onClick),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 90.dp)
                        .padding(horizontal = if (isTablet) 20.dp else 12.dp, vertical = if (isTablet) 18.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (!blog.coverImage.isNullOrBlank()) {
                        AsyncImage(
                            model = coverModel,
                            onError = { if (coverModel != original) thumbFailed = true },
                            contentDescription = blog.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = if (isTablet) 120.dp else 90.dp, height = if (isTablet) 80.dp else 64.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(end = if (canEdit) 56.dp else 0.dp),
                        ) {
                            Text(
                                text = blog.title,
                                color = palette.text,
                                fontSize = if (isTablet) 16.sp else 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 24.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (blog.status == "DRAFT") {
                                Text(
                                    text = "草稿",
                                    color = draftColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (palette.isDark) palette.brand.copy(alpha = 0.15f) else Color(0xFF8A6D3B).copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 1.dp),
                                )
                            }
                            if (blog.sharedFrom != null) {
                                Text(
                                    text = sharedFromText(blog.sharedFrom),
                                    color = palette.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.brand.copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 1.dp),
                                )
                            }
                        }
                        val summary = getBlogSummary(blog)
                        if (summary.isNotEmpty()) {
                            Text(
                                text = summary,
                                color = palette.text2,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(0.7f),
                            )
                        }
                        BlogCardFooter(blog, isTablet, stacked = !isTablet, onTagClick = onTagClick)
                    }
                }
            }
        }
        if (canEdit) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val actionBg = if (warm && !blog.coverImage.isNullOrBlank()) {
                    palette.card.copy(alpha = 0.86f)
                } else {
                    Color.Transparent
                }
                BlogIconAction(
                    icon = Icons.Filled.Edit,
                    tint = palette.text2,
                    background = actionBg,
                    contentDescription = "编辑博客",
                    onClick = onEdit,
                )
                BlogIconAction(
                    icon = Icons.Filled.Delete,
                    tint = if (palette.isDark) palette.danger else Color(0xFFB96058),
                    background = actionBg,
                    contentDescription = "删除",
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun BlogIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    background: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun BlogCardFooter(
    blog: BlogItem,
    isTablet: Boolean,
    stacked: Boolean,
    onTagClick: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val tags = splitBlogTags(blog.tags)
    val meta: @Composable () -> Unit = {
        Text(
            text = "${blog.viewCount} 次浏览 · ${formatBlogDate(blog.createdAt)}",
            color = palette.text2.copy(alpha = 0.6f),
            fontSize = if (isTablet) 11.sp else 12.sp,
            lineHeight = 15.sp,
            maxLines = 1,
        )
    }
    val sub: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!blog.category.isNullOrBlank()) {
                val shape = RoundedCornerShape(8.dp)
                Text(
                    text = blog.category,
                    color = if (palette.isDark) palette.brand else palette.accent,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(shape)
                        .background(palette.brand.copy(alpha = if (palette.isDark) 0.15f else 0.10f), shape)
                        .border(1.dp, palette.brand.copy(alpha = if (palette.isDark) 0.20f else 0.15f), shape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    tags.forEach { tg -> BlogTagChip(tag = tg) { onTagClick(tg) } }
                }
            }
        }
    }
    if (stacked) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            sub()
            meta()
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                sub()
            }
            meta()
        }
    }
}
