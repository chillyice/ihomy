package top.ihomy.app.nativeclient.features.library

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.features.chat.ChatPickItem
import top.ihomy.app.nativeclient.features.chat.shareChatObject

private const val PAGE_SIZE = 48

@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryListScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenBook: (Long) -> Unit = {},
    onOpenEdit: (Long?) -> Unit = {},
    initialBookId: Long? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val userId = env.session.currentUserSnapshot()?.id
    val libraryPrefs = remember { context.getSharedPreferences("ihomy_library", Context.MODE_PRIVATE) }

    var list by remember { mutableStateOf<List<LibraryBook>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var total by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var loadKey by remember { mutableIntStateOf(0) }
    val requestSeq = remember { IntArray(1) }

    var categories by remember { mutableStateOf<List<LibraryCategory>>(emptyList()) }
    var activeCategoryId by remember { mutableStateOf<Long?>(null) }
    var searchKeyword by remember { mutableStateOf("") }
    var appliedKeyword by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf("created") }
    var filterFormat by remember { mutableStateOf("") }
    var filterStatus by remember { mutableStateOf("") }
    var viewMode by remember {
        mutableStateOf(
            libraryPrefs.getString("ihomy:view:library", null)
                ?.takeIf { it == "grid" || it == "list" }
                ?: "grid",
        )
    }
    var failedCovers by remember { mutableStateOf<Set<String>>(emptySet()) }

    var batchMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var detailBookId by remember { mutableStateOf<Long?>(null) }
    var readerBookId by remember { mutableStateOf<Long?>(null) }

    var filterMenuOpen by remember { mutableStateOf(false) }
    var filterCategoryDialog by remember { mutableStateOf(false) }
    var filterFormatDialog by remember { mutableStateOf(false) }
    var filterStatusDialog by remember { mutableStateOf(false) }
    var filterSortDialog by remember { mutableStateOf(false) }

    var showCatDialog by remember { mutableStateOf(false) }
    var newCatName by remember { mutableStateOf("") }
    var newCatParentId by remember { mutableStateOf<Long?>(null) }
    var savingCategory by remember { mutableStateOf(false) }
    var showParentPicker by remember { mutableStateOf(false) }

    var showMoveDialog by remember { mutableStateOf(false) }
    var showMoveCategoryPicker by remember { mutableStateOf(false) }
    var moveBookIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var moveCategoryId by remember { mutableStateOf<Long?>(null) }
    var moving by remember { mutableStateOf(false) }

    var deleteTarget by remember { mutableStateOf<LibraryBook?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var batchDeleteConfirm by remember { mutableStateOf(false) }
    var batchDeleting by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun shareBook(book: LibraryBook) {
        if (!loggedIn || book.visibility?.uppercase() == "PRIVATE") return
        val ok = shareChatObject(
            ChatPickItem(
                objType = "BOOK", objId = book.id.toString(), title = book.title,
                sub = book.author.orEmpty(), url = "/library?book=${book.id}", cover = book.coverUrl.orEmpty(),
            ),
        )
        toast(if (ok) "已放入聊天草稿" else "分享失败")
    }

    val activeFilterCount = listOf(
        activeCategoryId != null,
        filterFormat.isNotEmpty(),
        filterStatus.isNotEmpty(),
    ).count { it }
    val hasQuery = appliedKeyword.isNotBlank() || activeFilterCount > 0
    val lastPage = ((total + PAGE_SIZE - 1) / PAGE_SIZE).toInt().coerceAtLeast(1)
    val selectableBooks = list.filter { libraryCanEdit(it, loggedIn, isOwner, userId) }

    fun goToPage(target: Int) {
        detailBookId = null
        selectedIds = emptySet()
        page = target.coerceAtLeast(1)
        loadKey += 1
    }

    fun applySearch() {
        appliedKeyword = searchKeyword.trim()
        goToPage(1)
    }

    fun clearFilters() {
        searchKeyword = ""
        appliedKeyword = ""
        activeCategoryId = null
        filterFormat = ""
        filterStatus = ""
        goToPage(1)
    }

    fun enterBatch() {
        detailBookId = null
        batchMode = true
        selectedIds = emptySet()
    }

    fun exitBatch() {
        batchMode = false
        selectedIds = emptySet()
    }

    fun openNewCategoryDialog() {
        newCatName = ""
        newCatParentId = null
        showCatDialog = true
    }

    fun saveCategory() {
        val name = newCatName.trim()
        if (name.isEmpty() || savingCategory) return
        savingCategory = true
        scope.launch {
            try {
                env.api.post<Unit, LibraryCategoryPayload>(
                    "/library/categories",
                    LibraryCategoryPayload(name = name, parentId = newCatParentId),
                )
                toast("保存成功")
                showCatDialog = false
                try {
                    categories = env.api.get<List<LibraryCategory>>("/library/categories")
                } catch (_: Exception) {
                }
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingCategory = false
            }
        }
    }

    fun confirmMove() {
        if (moving) return
        moving = true
        scope.launch {
            try {
                env.api.put<Unit, BatchMovePayload>(
                    "/library/batch/move",
                    BatchMovePayload(ids = moveBookIds, categoryId = moveCategoryId),
                )
                toast("保存成功")
                showMoveDialog = false
                if (batchMode) exitBatch()
                loadKey += 1
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                moving = false
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            categories = env.api.get<List<LibraryCategory>>("/library/categories")
        } catch (_: Exception) {
        }
    }

    // Web LibraryList 的 ?book=<id>:查到公开/可在线读的书后,平板打开详情,手机直接进阅读器
    LaunchedEffect(initialBookId) {
        val id = initialBookId ?: return@LaunchedEffect
        val detail = try {
            env.api.get<LibraryBook>("/library/$id")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (detail != null &&
            detail.visibility?.uppercase() != "PRIVATE" &&
            libraryCanReadOnline(detail)
        ) {
            if (isTablet) {
                detailBookId = id
            } else {
                readerBookId = id
            }
        }
    }

    LaunchedEffect(loadKey) {
        val req = ++requestSeq[0]
        loading = true
        loadError = false
        val targetPage = page
        try {
            val data = env.api.get<LibraryPage>(
                "/library/list",
                mapOf(
                    "current" to targetPage.toString(),
                    "size" to PAGE_SIZE.toString(),
                    "categoryId" to activeCategoryId?.toString(),
                    "keyword" to appliedKeyword.takeIf { it.isNotBlank() },
                    "fileFormat" to filterFormat.takeIf { it.isNotBlank() },
                    "borrowStatus" to filterStatus.takeIf { it.isNotBlank() },
                    "sortBy" to sortBy,
                ),
            )
            if (req != requestSeq[0]) return@LaunchedEffect
            val last = ((data.total + PAGE_SIZE - 1) / PAGE_SIZE).toInt().coerceAtLeast(1)
            if (targetPage > last) {
                page = last
                loadKey += 1
                return@LaunchedEffect
            }
            list = data.records
            total = data.total
            if (batchMode) {
                val editableIds = list
                    .filter { libraryCanEdit(it, loggedIn, isOwner, userId) }
                    .map { it.id }
                    .toSet()
                selectedIds = selectedIds.filter { it in editableIds }.toSet()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (req == requestSeq[0]) loadError = true
        } finally {
            if (req == requestSeq[0]) loading = false
        }
    }

    val emptyMessage = when {
        hasQuery -> "没有找到符合条件的图书"
        !loggedIn -> "暂无公开图书"
        else -> "书架还是空的，上传第一本书吧"
    }
    val activeCategoryLabel = if (activeCategoryId == null) "" else libraryCategoryName(categories, activeCategoryId)
    val activeFilterLabel = if (activeFilterCount > 0) "筛选 · $activeFilterCount" else "筛选"
    val statusLabel = when (filterStatus) {
        "UNREAD" -> "未读"
        "READING" -> "在读"
        "FINISHED" -> "已读完"
        else -> ""
    }
    val sortLabel = when (sortBy) {
        "recent" -> "最近阅读"
        "title" -> "书名"
        else -> "添加时间"
    }
    val searchWidth = if (isTablet) Modifier.width(320.dp) else Modifier.fillMaxWidth()

    Box(modifier = Modifier.fillMaxSize()) {
        EpScaffold(
            title = "书架",
            onBack = onBack,
            onRefresh = { loadKey += 1 },
        ) {
            WebToolbar {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = searchWidth.height(if (isTablet) 38.dp else 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpInput(
                            value = searchKeyword,
                            onValueChange = { next ->
                                val had = searchKeyword
                                searchKeyword = next
                                if (next.isEmpty() && had.isNotEmpty()) {
                                    appliedKeyword = ""
                                    goToPage(1)
                                }
                            },
                            placeholder = "搜索书名或作者",
                            singleLine = true,
                            clearable = true,
                            onSubmit = { applySearch() },
                            modifier = Modifier.weight(1f),
                        )
                        val appendShape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)
                        Box(
                            modifier = Modifier
                                .width(46.dp).fillMaxHeight()
                                .clip(appendShape)
                                .background(palette.text.copy(alpha = 0.07f))
                                .border(1.dp, palette.border, appendShape)
                                .semantics { contentDescription = "搜索" }
                                .epClickable { applySearch() },
                            contentAlignment = Alignment.Center,
                        ) {
                            WebGlyphIcon(glyph = WebGlyph.Search, tint = palette.text2, size = 16.dp)
                        }
                    }

                    if (isTablet) {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Box {
                        EpButton(
                            text = activeFilterLabel,
                            onClick = { filterMenuOpen = true },
                            small = true,
                            kind = if (activeFilterCount > 0) EpButtonKind.Primary else EpButtonKind.Default,
                            plain = activeFilterCount > 0,
                        )
                        DropdownMenu(
                            expanded = filterMenuOpen,
                            onDismissRequest = { filterMenuOpen = false },
                            modifier = Modifier.width(268.dp),
                        ) {
                            Column(
                                modifier = Modifier.width(244.dp).padding(vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                LibraryFilterLabel("分类")
                                LibrarySelectBox(
                                    text = activeCategoryLabel,
                                    placeholder = "全部分类",
                                    onClick = {
                                        filterMenuOpen = false
                                        filterCategoryDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    clearable = activeCategoryId != null,
                                    onClear = {
                                        activeCategoryId = null
                                        goToPage(1)
                                    },
                                    height = 34.dp,
                                )
                                LibraryFilterLabel("格式")
                                LibrarySelectBox(
                                    text = filterFormat,
                                    placeholder = "全部格式",
                                    onClick = {
                                        filterMenuOpen = false
                                        filterFormatDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    clearable = filterFormat.isNotEmpty(),
                                    onClear = {
                                        filterFormat = ""
                                        goToPage(1)
                                    },
                                    height = 34.dp,
                                )
                                if (loggedIn) {
                                    LibraryFilterLabel("阅读状态")
                                    LibrarySelectBox(
                                        text = statusLabel,
                                        placeholder = "全部状态",
                                        onClick = {
                                            filterMenuOpen = false
                                            filterStatusDialog = true
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        clearable = filterStatus.isNotEmpty(),
                                        onClear = {
                                            filterStatus = ""
                                            goToPage(1)
                                        },
                                        height = 34.dp,
                                    )
                                }
                                LibraryFilterLabel("排序")
                                LibrarySelectBox(
                                    text = sortLabel,
                                    placeholder = "排序",
                                    onClick = {
                                        filterMenuOpen = false
                                        filterSortDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 34.dp,
                                )
                                if (loggedIn) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        EpButton(
                                            text = "新建分类",
                                            onClick = {
                                                filterMenuOpen = false
                                                openNewCategoryDialog()
                                            },
                                            small = true,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    LibraryViewToggle(
                        mode = viewMode,
                        onChange = { next ->
                            viewMode = next
                            libraryPrefs.edit().putString("ihomy:view:library", next).apply()
                        },
                    )

                    if (!batchMode && loggedIn) {
                        EpButton(text = "批量操作", onClick = { enterBatch() }, small = true)
                        EpButton(
                            text = "＋ 上传图书",
                            onClick = { onOpenEdit(null) },
                            kind = EpButtonKind.Primary,
                            small = true,
                        )
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    batchMode -> Text(
                        text = "已选 ${selectedIds.size} 本书",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                    !loading && !loadError -> Text(
                        text = "$total 本书",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
                if (hasQuery) {
                    Text(
                        text = "清除搜索和筛选",
                        color = palette.brand,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .epClickable { clearFilters() }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                if (batchMode) {
                    if (isTablet) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    EpButton(
                        text = "本页全选",
                        onClick = { selectedIds = selectableBooks.map { it.id }.toSet() },
                        small = true,
                        enabled = selectableBooks.isNotEmpty() && !loading,
                    )
                    EpButton(
                        text = "批量移动分类",
                        onClick = {
                            if (selectedIds.isEmpty()) {
                                toast("选择分类")
                            } else {
                                moveBookIds = selectedIds.toList()
                                moveCategoryId = null
                                showMoveDialog = true
                            }
                        },
                        small = true,
                        enabled = selectedIds.isNotEmpty() && !loading,
                    )
                    EpButton(
                        text = "批量删除",
                        onClick = { if (selectedIds.isNotEmpty()) batchDeleteConfirm = true },
                        kind = EpButtonKind.Danger,
                        plain = true,
                        small = true,
                        enabled = selectedIds.isNotEmpty() && !loading,
                    )
                    EpButton(text = "退出批量", onClick = { exitBatch() }, small = true)
                }
            }

            val bookAreaContent: @Composable () -> Unit = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    when {
                        loadError -> ErrorState(message = "加载失败", onRetry = { loadKey += 1 })
                        list.isNotEmpty() -> {
                            if (viewMode == "grid") {
                                EpAdaptiveGrid(
                                    items = list,
                                    minCellWidth = if (isTablet) 128.dp else 120.dp,
                                    spacing = if (isTablet) 12.dp else 8.dp,
                                    modifier = Modifier.fillMaxWidth().padding(2.dp),
                                ) { book ->
                                    LibraryBookCard(
                                        book = book,
                                        palette = palette,
                                        grid = true,
                                        batchMode = batchMode,
                                        selected = batchMode && book.id in selectedIds,
                                        highlighted = if (batchMode) {
                                            book.id in selectedIds
                                        } else {
                                            isTablet && detailBookId == book.id
                                        },
                                        canEdit = libraryCanEdit(book, loggedIn, isOwner, userId),
                                        canRead = libraryCanReadOnline(book),
                                        canShare = loggedIn && book.visibility?.uppercase() != "PRIVATE",
                                        phone = !isTablet,
                                        loading = loading,
                                        coverFailed = book.coverUrl?.let { it in failedCovers } ?: false,
                                        onCoverError = {
                                            book.coverUrl?.let { failedCovers = failedCovers + it }
                                        },
                                        onClick = {
                                            if (!loading) {
                                                if (batchMode) {
                                                    if (libraryCanEdit(book, loggedIn, isOwner, userId)) {
                                                        selectedIds = if (book.id in selectedIds) {
                                                            selectedIds - book.id
                                                        } else {
                                                            selectedIds + book.id
                                                        }
                                                    }
                                                } else if (isTablet) {
                                                    detailBookId = book.id
                                                } else {
                                                    onOpenBook(book.id)
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            if (loggedIn && !batchMode && !loading &&
                                                libraryCanEdit(book, loggedIn, isOwner, userId)
                                            ) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                detailBookId = null
                                                batchMode = true
                                                selectedIds = setOf(book.id)
                                            }
                                        },
                                        onRead = { readerBookId = book.id },
                                        onShare = { shareBook(book) },
                                        onMove = {
                                            moveBookIds = listOf(book.id)
                                            moveCategoryId = null
                                            showMoveDialog = true
                                        },
                                        onDelete = { deleteTarget = book },
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(2.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    list.forEach { book ->
                                        LibraryBookCard(
                                            book = book,
                                            palette = palette,
                                            grid = false,
                                            batchMode = batchMode,
                                            selected = batchMode && book.id in selectedIds,
                                            highlighted = if (batchMode) {
                                                book.id in selectedIds
                                            } else {
                                                isTablet && detailBookId == book.id
                                            },
                                            canEdit = libraryCanEdit(book, loggedIn, isOwner, userId),
                                            canRead = libraryCanReadOnline(book),
                                            canShare = loggedIn && book.visibility?.uppercase() != "PRIVATE",
                                            phone = !isTablet,
                                            loading = loading,
                                            coverFailed = book.coverUrl?.let { it in failedCovers } ?: false,
                                            onCoverError = {
                                                book.coverUrl?.let { failedCovers = failedCovers + it }
                                            },
                                            onClick = {
                                                if (!loading) {
                                                    if (batchMode) {
                                                        if (libraryCanEdit(book, loggedIn, isOwner, userId)) {
                                                            selectedIds = if (book.id in selectedIds) {
                                                                selectedIds - book.id
                                                            } else {
                                                                selectedIds + book.id
                                                            }
                                                        }
                                                    } else if (isTablet) {
                                                        detailBookId = book.id
                                                    } else {
                                                        onOpenBook(book.id)
                                                    }
                                                }
                                            },
                                            onLongClick = {
                                                if (loggedIn && !batchMode && !loading &&
                                                    libraryCanEdit(book, loggedIn, isOwner, userId)
                                                ) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    detailBookId = null
                                                    batchMode = true
                                                    selectedIds = setOf(book.id)
                                                }
                                            },
                                            onRead = { readerBookId = book.id },
                                            onShare = { shareBook(book) },
                                            onMove = {
                                                moveBookIds = listOf(book.id)
                                                moveCategoryId = null
                                                showMoveDialog = true
                                            },
                                            onDelete = { deleteTarget = book },
                                        )
                                    }
                                }
                            }
                        }
                        loading -> LoadingState()
                        else -> Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(text = emptyMessage, color = palette.text2, fontSize = 14.sp)
                            if (!hasQuery && loggedIn) {
                                EpButton(
                                    text = "上传图书",
                                    onClick = { onOpenEdit(null) },
                                    kind = EpButtonKind.Primary,
                                    small = true,
                                )
                            }
                        }
                    }

                    if (!loadError && lastPage > 1) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, top = 16.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            EpButton(
                                text = "上一页",
                                onClick = { goToPage(page - 1) },
                                small = true,
                                enabled = page > 1 && !loading,
                            )
                            Text(text = "$page / $lastPage", color = palette.text2, fontSize = 13.sp)
                            EpButton(
                                text = "下一页",
                                onClick = { goToPage(page + 1) },
                                small = true,
                                enabled = page < lastPage && !loading,
                            )
                        }
                    }
                }
            }

            if (isTablet && !batchMode) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val detailWidth = (maxWidth * 0.38f).coerceIn(244.dp, 340.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            bookAreaContent()
                        }
                        val id = detailBookId
                        if (id != null) {
                            Box(modifier = Modifier.width(detailWidth)) {
                                EpCard(padding = PaddingValues(12.dp), radius = 14.dp) {
                                    LibraryDetailPanel(
                                        bookId = id,
                                        categories = categories,
                                        onRead = { readerBookId = id },
                                        onEdit = { onOpenEdit(id) },
                                        inline = true,
                                        onClose = { detailBookId = null },
                                        onUpdated = { loadKey += 1 },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                bookAreaContent()
            }
        }

        val readingId = readerBookId
        if (readingId != null) {
            // 阅读时保留底层书架及筛选，不让导航、桌沿或聊天浮窗占用正文区域。
            val close = {
                readerBookId = null
                loadKey += 1
            }
            Dialog(
                onDismissRequest = close,
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                    dismissOnClickOutside = false,
                ),
            ) {
                LibraryReaderScreen(bookId = readingId, onBack = close, onOpenWeb = onOpenWeb)
            }
        }

        // ---- 筛选弹窗 ----
        if (filterCategoryDialog) {
            LibraryChoiceDialog(
                title = "分类",
                choices = flattenLibraryCategories(categories),
                selected = activeCategoryId?.toString().orEmpty(),
                onSelect = { value ->
                    activeCategoryId = value.toLongOrNull()
                    goToPage(1)
                },
                onDismiss = { filterCategoryDialog = false },
                noneLabel = "全部分类",
            )
        }
        if (filterFormatDialog) {
            LibraryChoiceDialog(
                title = "格式",
                choices = LIBRARY_FORMATS.map { LibraryChoice(it, it) },
                selected = filterFormat,
                onSelect = { value ->
                    filterFormat = value
                    goToPage(1)
                },
                onDismiss = { filterFormatDialog = false },
                noneLabel = "全部格式",
            )
        }
        if (filterStatusDialog) {
            LibraryChoiceDialog(
                title = "阅读状态",
                choices = listOf(
                    LibraryChoice("UNREAD", "未读"),
                    LibraryChoice("READING", "在读"),
                    LibraryChoice("FINISHED", "已读完"),
                ),
                selected = filterStatus,
                onSelect = { value ->
                    filterStatus = value
                    goToPage(1)
                },
                onDismiss = { filterStatusDialog = false },
                noneLabel = "全部状态",
            )
        }
        if (filterSortDialog) {
            val sortChoices = buildList {
                if (loggedIn) add(LibraryChoice("recent", "最近阅读"))
                add(LibraryChoice("created", "添加时间"))
                add(LibraryChoice("title", "书名"))
            }
            LibraryChoiceDialog(
                title = "排序",
                choices = sortChoices,
                selected = sortBy,
                onSelect = { value ->
                    sortBy = value
                    goToPage(1)
                },
                onDismiss = { filterSortDialog = false },
            )
        }

        // ---- 新建分类弹窗 ----
        if (showCatDialog) {
            val parentLabel = libraryCategoryName(categories, newCatParentId)
            EpDialog(
                title = "新建分类",
                onDismiss = { if (!savingCategory) showCatDialog = false },
                width = 380.dp,
                footer = {
                    EpButton(
                        text = "取消",
                        onClick = { showCatDialog = false },
                        dialog = true,
                        enabled = !savingCategory,
                    )
                    EpButton(
                        text = "确定",
                        onClick = { saveCategory() },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                        enabled = newCatName.trim().isNotEmpty() && !savingCategory,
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
                        clearable = newCatParentId != null,
                        onClear = { newCatParentId = null },
                    )
                }
                EpField("输入分类名称") {
                    EpInput(
                        value = newCatName,
                        onValueChange = { newCatName = it },
                        onSubmit = { saveCategory() },
                    )
                }
            }
        }
        if (showParentPicker) {
            LibraryChoiceDialog(
                title = "父分类",
                choices = flattenLibraryCategories(categories),
                selected = newCatParentId?.toString().orEmpty(),
                onSelect = { value -> newCatParentId = value.toLongOrNull() },
                onDismiss = { showParentPicker = false },
                noneLabel = "根分类(无父级)",
            )
        }

        // ---- 移动分类弹窗 ----
        if (showMoveDialog) {
            val moveLabel = libraryCategoryName(categories, moveCategoryId)
            EpDialog(
                title = "移动分类",
                onDismiss = { if (!moving) showMoveDialog = false },
                width = 380.dp,
                footer = {
                    EpButton(
                        text = "取消",
                        onClick = { showMoveDialog = false },
                        dialog = true,
                        enabled = !moving,
                    )
                    EpButton(
                        text = "确定",
                        onClick = { confirmMove() },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                        loading = moving,
                    )
                },
            ) {
                LibrarySelectBox(
                    text = moveLabel,
                    placeholder = "选择分类",
                    onClick = { showMoveCategoryPicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    clearable = moveCategoryId != null,
                    onClear = { moveCategoryId = null },
                )
            }
        }
        if (showMoveCategoryPicker) {
            LibraryChoiceDialog(
                title = "选择分类",
                choices = flattenLibraryCategories(categories),
                selected = moveCategoryId?.toString().orEmpty(),
                onSelect = { value -> moveCategoryId = value.toLongOrNull() },
                onDismiss = { showMoveCategoryPicker = false },
                noneLabel = "未分类",
            )
        }

        // ---- 删除确认 ----
        deleteTarget?.let { target ->
            EpConfirmDialog(
                title = "提示",
                message = "确定删除这本书吗？",
                onDismiss = { if (!deleting) deleteTarget = null },
                onConfirm = {
                    if (deleting) return@EpConfirmDialog
                    deleting = true
                    scope.launch {
                        try {
                            env.api.delete<Unit>("/library/${target.id}")
                            if (detailBookId == target.id) detailBookId = null
                            toast("已删除")
                            deleteTarget = null
                            loadKey += 1
                        } catch (e: Exception) {
                            toast((e as? ApiError)?.userMessage ?: "删除失败")
                        } finally {
                            deleting = false
                        }
                    }
                },
                busy = deleting,
            )
        }

        if (batchDeleteConfirm) {
            EpConfirmDialog(
                title = "提示",
                message = "确定删除选中的 ${selectedIds.size} 本书吗？",
                onDismiss = { if (!batchDeleting) batchDeleteConfirm = false },
                onConfirm = {
                    if (batchDeleting) return@EpConfirmDialog
                    val ids = selectedIds.toList()
                    batchDeleting = true
                    scope.launch {
                        try {
                            val failed = env.api.deleteJson<List<Long>, BatchDeletePayload>(
                                "/library/batch",
                                BatchDeletePayload(ids = ids),
                            )
                            if (failed.isNotEmpty()) {
                                toast("有 ${failed.size} 本未能删除")
                            } else {
                                toast("已删除")
                            }
                            batchDeleteConfirm = false
                            exitBatch()
                            loadKey += 1
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast((e as? ApiError)?.userMessage ?: "删除失败")
                            batchDeleteConfirm = false
                        } finally {
                            batchDeleting = false
                        }
                    }
                },
                busy = batchDeleting,
            )
        }
    }
}

@Composable
private fun LibraryFilterLabel(text: String) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = palette.text2,
        fontSize = 12.sp,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun LibraryViewToggle(mode: String, onChange: (String) -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .border(1.dp, palette.border, shape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf("grid" to "网格视图", "list" to "列表视图").forEach { (value, label) ->
            val active = mode == value
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (active) palette.leafWash else Color.Transparent)
                    .semantics {
                        contentDescription = label
                        selected = active
                    }
                    .epClickable { onChange(value) },
                contentAlignment = Alignment.Center,
            ) {
                LibraryViewIcon(mode = value, tint = if (active) palette.leafInk else palette.text2)
            }
        }
    }
}

@Composable
private fun LibraryViewIcon(mode: String, tint: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.09f
        if (mode == "grid") {
            val cell = w * 0.34f
            val gap = w * 0.14f
            for (row in 0..1) {
                for (col in 0..1) {
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(col * (cell + gap), row * (cell + gap)),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
                        style = Stroke(sw),
                    )
                }
            }
        } else {
            for (i in 0..2) {
                val y = h * (0.22f + i * 0.28f)
                drawCircle(color = tint, radius = w * 0.055f, center = Offset(w * 0.12f, y))
                drawLine(
                    color = tint,
                    start = Offset(w * 0.30f, y),
                    end = Offset(w * 0.90f, y),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryBookCard(
    book: LibraryBook,
    palette: Palette,
    grid: Boolean,
    batchMode: Boolean,
    selected: Boolean,
    highlighted: Boolean,
    canEdit: Boolean,
    canRead: Boolean,
    canShare: Boolean,
    phone: Boolean,
    loading: Boolean,
    coverFailed: Boolean,
    onCoverError: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRead: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val enabled = !(batchMode && !canEdit)
    var moreOpen by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (highlighted) palette.leafWash else Color.Transparent)
            .border(1.dp, if (highlighted) palette.leaf else Color.Transparent, shape)
            .alpha(if (!enabled) 0.46f else 1f),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (grid) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            enabled = enabled,
                            onClick = onClick,
                            onLongClick = onLongClick,
                        )
                        .padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BookCover(
                        book = book,
                        palette = palette,
                        coverFailed = coverFailed,
                        onCoverError = onCoverError,
                        placeholderSize = 34.dp,
                        modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                    )
                    BookInfo(book = book, palette = palette)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 77.dp)
                        .combinedClickable(
                            enabled = enabled,
                            onClick = onClick,
                            onLongClick = onLongClick,
                        )
                        .padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BookCover(
                        book = book,
                        palette = palette,
                        coverFailed = coverFailed,
                        onCoverError = onCoverError,
                        placeholderSize = 18.dp,
                        modifier = Modifier.width(42.dp).aspectRatio(2f / 3f),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        BookInfo(book = book, palette = palette)
                    }
                }
            }

            if (!batchMode) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canRead) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = if (phone) 36.dp else 32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .epClickable(enabled = !loading, onClick = onRead)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "阅读",
                                color = palette.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (canShare || canEdit) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = if (phone) 36.dp else 32.dp)
                                    .widthIn(min = if (phone) 36.dp else 32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .semantics { contentDescription = "图书操作" }
                                    .epClickable(enabled = !loading) { moreOpen = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                LibraryMoreGlyph(tint = palette.text)
                            }
                            DropdownMenu(
                                expanded = moreOpen,
                                onDismissRequest = { moreOpen = false },
                            ) {
                                if (canShare) {
                                    DropdownMenuItem(
                                        text = { Text(text = "分享到聊天室", color = palette.text, fontSize = 13.sp) },
                                        onClick = {
                                            moreOpen = false
                                            onShare()
                                        },
                                    )
                                }
                                if (canEdit) {
                                    DropdownMenuItem(
                                        text = { Text(text = "移动分类", color = palette.text, fontSize = 13.sp) },
                                        onClick = {
                                            moreOpen = false
                                            onMove()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(text = "删除", color = palette.danger, fontSize = 13.sp) },
                                        onClick = {
                                            moreOpen = false
                                            onDelete()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (batchMode && canEdit) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (selected) palette.brand else palette.card.copy(alpha = 0.85f))
                    .border(1.dp, if (selected) palette.brand else palette.border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    WebGlyphIcon(
                        glyph = WebGlyph.Check,
                        tint = palette.brandText,
                        size = 12.dp,
                        strokeWidth = 2.4f,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookCover(
    book: LibraryBook,
    palette: Palette,
    coverFailed: Boolean,
    onCoverError: () -> Unit,
    placeholderSize: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 8.dp, bottomStart = 4.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape),
    ) {
        val cover = AppConfig.fileUrl(book.coverUrl)
        if (cover != null && !coverFailed) {
            AsyncImage(
                model = cover,
                contentDescription = book.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onError = { onCoverError() },
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize().background(palette.brand.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                LibraryBookGlyph(tint = palette.text2, size = placeholderSize)
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(5.dp)
                .fillMaxHeight()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = 0.15f), Color.Transparent),
                    ),
                ),
        )
    }
}

@Composable
private fun BookInfo(book: LibraryBook, palette: Palette) {
    val sharedText = librarySharedFromText(book.sharedFrom)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = book.title,
            color = palette.text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!book.author.isNullOrBlank()) {
            Text(
                text = book.author,
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!book.fileFormat.isNullOrBlank() || sharedText.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!book.fileFormat.isNullOrBlank()) {
                    Text(
                        text = book.fileFormat,
                        color = palette.text2,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.2.sp,
                    )
                }
                if (sharedText.isNotEmpty()) {
                    Box(modifier = Modifier.weight(1f)) {
                        Text(
                            text = sharedText,
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryMoreGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(17.dp)) {
        val r = size.minDimension * 0.075f
        val y = size.height / 2f
        drawCircle(color = tint, radius = r, center = Offset(size.width * 0.22f, y))
        drawCircle(color = tint, radius = r, center = Offset(size.width * 0.5f, y))
        drawCircle(color = tint, radius = r, center = Offset(size.width * 0.78f, y))
    }
}
