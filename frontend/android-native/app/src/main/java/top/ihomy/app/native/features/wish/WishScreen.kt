package top.ihomy.app.nativeclient.features.wish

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.core.models.WishItem
import top.ihomy.app.nativeclient.core.models.WishPayload
import top.ihomy.app.nativeclient.core.net.ApiError

/** 一次打开对应一个请求，即使关闭后重开同一愿望，也不能接收上一次的家庭列表。 */
internal class WishShareRequest(val wishId: Long, private val generation: Long) {
    fun isCurrent(active: WishShareRequest?, sessionGeneration: Long): Boolean =
        this === active && generation == sessionGeneration
}

private val WISH_CATEGORIES = listOf("生日礼物", "家庭用品", "旅行", "数码设备", "美食", "影视", "其他")

internal fun wishCategories(raw: String?): List<String> =
    raw.orEmpty().split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/** 折叠时保留已选项，输入尚未按下“添加”也可直接保存。 */
internal fun mergeWishCategories(selected: List<String>, draft: String): List<String> =
    (selected + wishCategories(draft)).distinct()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WishCategoryField(
    selected: List<String>,
    draft: String,
    enabled: Boolean,
    onDraftChange: (String) -> Unit,
    onChange: (List<String>) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var expanded by remember { mutableStateOf(false) }
    fun acceptDraft() {
        onChange(mergeWishCategories(selected, draft))
        onDraftChange("")
    }
    fun toggleExpanded() {
        if (expanded) acceptDraft()
        expanded = !expanded
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.dp, palette.border, shape)
                .heightIn(min = 44.dp)
                .semantics {
                    stateDescription = if (expanded) "已展开" else "已收起"
                }
                .epClickable(enabled = enabled) { toggleExpanded() }
                .padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected.isEmpty()) {
                Text(
                    text = "选择或输入分类",
                    color = palette.text3,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            } else {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    selected.forEach { value ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .semantics { contentDescription = "移除分类$value" }
                                .epClickable(enabled = enabled) { onChange(selected - value) },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = "$value  ×",
                                fontSize = 12.sp,
                                color = palette.text,
                                modifier = Modifier
                                    .background(palette.text.copy(alpha = 0.06f), RoundedCornerShape(7.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .semantics { contentDescription = if (expanded) "收起分类" else "展开分类" }
                    .epClickable(enabled = enabled) { toggleExpanded() },
                contentAlignment = Alignment.Center,
            ) {
                WebGlyphIcon(
                    glyph = WebGlyph.ChevronDown,
                    tint = palette.text3,
                    size = 16.dp,
                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                )
            }
        }
        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EpInput(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.weight(1f),
                    placeholder = "选择或输入分类",
                    clearable = true,
                    enabled = enabled,
                    onSubmit = { acceptDraft() },
                )
                EpButton(
                    text = "添加",
                    onClick = { acceptDraft() },
                    enabled = enabled && draft.isNotBlank(),
                    small = true,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WISH_CATEGORIES.filter { it.contains(draft.trim(), ignoreCase = true) }.forEach { value ->
                    val active = value in selected
                    EpButton(
                        text = value,
                        onClick = {
                            onChange(if (active) selected - value else selected + value)
                            onDraftChange("")
                        },
                        kind = if (active) EpButtonKind.Primary else EpButtonKind.Default,
                        enabled = enabled,
                        small = true,
                        plain = active,
                    )
                }
            }
        }
    }
}

private val VISIBILITY_OPTIONS = listOf(
    "PUBLIC" to "公开",
    "CIRCLE" to "亲友圈",
    "FAMILY" to "家庭",
    "PRIVATE" to "私密",
)

private val SOURCE_LABELS = mapOf(
    "CINEMA" to "放映厅",
    "ANNIVERSARY" to "纪念日",
    "GAME" to "小游戏",
    "PLAN" to "家庭计划",
)

private fun statusLabel(status: String): String = when (status) {
    "ACHIEVED" -> "已实现"
    "ABANDONED" -> "已放弃"
    else -> "待实现"
}

private fun statusTagKind(status: String): EpTagKind = when (status) {
    "ACHIEVED" -> EpTagKind.Success
    "ABANDONED" -> EpTagKind.Info
    else -> EpTagKind.Default
}

private fun sourceRoute(sourceType: String?, sourceId: String?): Pair<String, String>? {
    val title = SOURCE_LABELS[sourceType] ?: return null
    val path = when (sourceType) {
        "CINEMA" -> if (!sourceId.isNullOrBlank()) "/cinema/$sourceId" else "/cinema"
        "ANNIVERSARY" -> "/plan?tab=anniversary"
        "GAME" -> "/games"
        "PLAN" -> "/plan"
        else -> return null
    }
    return path to title
}

/** 愿望单原生页:1:1 移植 wish/Wish.vue + AudiencePicker + VisibilityPicker。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WishScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialShopping: Boolean = false,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn

    var list by remember { mutableStateOf<List<WishItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var shoppingConsumed by rememberSaveable(initialShopping) { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var editorVisible by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<Long?>(null) }
    var title by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var cats by remember { mutableStateOf<List<String>>(emptyList()) }
    var customCat by remember { mutableStateOf("") }
    var visibility by remember { mutableStateOf("FAMILY") }
    var saving by remember { mutableStateOf(false) }

    var edFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var edSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var edCanShare by remember { mutableStateOf(true) }
    var edLoaded by remember { mutableStateOf(false) }
    var edLoading by remember { mutableStateOf(false) }

    var shareTarget by remember { mutableStateOf<WishShareRequest?>(null) }
    var shareLoading by remember { mutableStateOf(false) }
    var shareFailed by remember { mutableStateOf(false) }
    var shareSaving by remember { mutableStateOf(false) }
    var shareFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var shareSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var shareCanShare by remember { mutableStateOf(false) }

    var deleteTarget by remember { mutableStateOf<WishItem?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }
    var statusBusyId by remember { mutableStateOf<Long?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(refreshKey) {
        loading = true
        loadError = false
        try {
            list = env.api.get<List<WishItem>>("/wish/list")
        } catch (_: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    val filtered = when (filter) {
        "done" -> list.filter { it.status == "ACHIEVED" }
        "open" -> list.filter { it.status == "PENDING" }
        else -> list
    }

    fun openEditor(w: WishItem?) {
        editId = w?.id
        title = w?.title.orEmpty()
        reason = w?.reason.orEmpty()
        cats = wishCategories(w?.category)
        customCat = ""
        visibility = w?.visibility?.takeIf { it.isNotBlank() } ?: "FAMILY"
        edFamilies = emptyList()
        edSelected = emptyList()
        edCanShare = true
        edLoaded = false
        editorVisible = true
        if (!loggedIn) {
            edLoaded = true
            edCanShare = false
            return
        }
        edLoading = true
    }

    LaunchedEffect(initialShopping, loggedIn) {
        if (initialShopping && loggedIn && !shoppingConsumed && !editorVisible) {
            shoppingConsumed = true
            openEditor(null)
            cats = listOf("购物清单")
        }
    }

    // 由当前编辑弹窗持有受众请求。切换愿望即取消旧请求，避免把上一条的分享家庭带入。
    LaunchedEffect(editorVisible, editId, loggedIn) {
        if (!editorVisible || !loggedIn) return@LaunchedEffect
        val target = editId
        try {
            val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
            val audience = target?.let { env.api.get<AudienceResponse>("/wish/$it/audience") }
            edFamilies = defaults.families
            edSelected = audience?.selectedFamilyIds ?: defaults.targetFamilyIds
            edCanShare = audience?.canShare ?: true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            edCanShare = false
        }
        edLoaded = true
        edLoading = false
    }

    fun toggleEditorFamily(id: Long) {
        edSelected = if (id in edSelected) edSelected - id else edSelected + id
    }

    fun saveWish() {
        if (saving || !loggedIn || (visibility == "CIRCLE" && edLoading)) return
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            toast("请填写愿望内容")
            return
        }
        val categories = mergeWishCategories(cats, customCat).joinToString(",")
        if (categories.length > 50) {
            toast("分类合计最多 50 字")
            return
        }
        val generation = env.session.sessionGeneration
        val target = editId
        val payload = WishPayload(
            title = cleanTitle,
            reason = reason.trim(),
            category = categories,
            visibility = visibility,
        )
        val picked = if (edLoaded && edCanShare) {
            if (visibility == "CIRCLE") edSelected else emptyList()
        } else {
            null
        }
        saving = true
        scope.launch {
            try {
                if (generation != env.session.sessionGeneration) return@launch
                val wishId = if (target != null) {
                    env.api.put<Unit, WishPayload>("/wish/$target", payload)
                    target
                } else {
                    env.api.post<WishItem, WishPayload>("/wish", payload).id
                }
                if (generation != env.session.sessionGeneration) return@launch
                var notice = "操作成功"
                if (wishId != null && picked != null) {
                    try {
                        val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                            "/wish/$wishId/audience",
                            AudiencePayload(picked),
                        )
                        if (picked.isNotEmpty() && res.targetCount == 0) {
                            notice = "还没有勾选具体家庭，保存后仍然只有自家人能看到。"
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        notice = "内容已保存，但分享没有设置成功"
                    }
                }
                if (generation != env.session.sessionGeneration) return@launch
                toast(notice)
                editorVisible = false
                refreshKey++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == env.session.sessionGeneration) toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun openShare(wishId: Long) {
        if (!env.session.isLoggedIn || shareSaving) return
        shareTarget = WishShareRequest(wishId, env.session.sessionGeneration)
        shareLoading = true
        shareFailed = false
        shareFamilies = emptyList()
        shareSelected = emptyList()
        shareCanShare = false
    }

    fun currentShare(request: WishShareRequest) =
        env.session.isLoggedIn && request.isCurrent(shareTarget, env.session.sessionGeneration)

    val sharing = shareTarget
    LaunchedEffect(sharing) {
        if (sharing == null || !currentShare(sharing)) return@LaunchedEffect
        try {
            val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
            if (!currentShare(sharing)) return@LaunchedEffect
            val audience = env.api.get<AudienceResponse>("/wish/${sharing.wishId}/audience")
            if (!currentShare(sharing)) return@LaunchedEffect
            shareFamilies = defaults.families
            shareSelected = audience.selectedFamilyIds
            shareCanShare = audience.canShare
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (currentShare(sharing)) shareFailed = true
        } finally {
            if (currentShare(sharing)) shareLoading = false
        }
    }

    fun saveShare(target: WishShareRequest) {
        if (shareSaving || shareLoading || !shareCanShare || !currentShare(target)) return
        val picked = shareSelected
        shareSaving = true
        scope.launch {
            try {
                if (!currentShare(target)) return@launch
                val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                    "/wish/${target.wishId}/audience",
                    AudiencePayload(picked),
                )
                if (!currentShare(target)) return@launch
                if (picked.isNotEmpty() && res.targetCount == 0) {
                    toast("还没有勾选具体家庭，保存后仍然只有自家人能看到。")
                } else {
                    toast("已保存")
                }
                shareTarget = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentShare(target)) toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                shareSaving = false
            }
        }
    }

    fun setStatus(w: WishItem, status: String) {
        if (statusBusyId != null) return
        statusBusyId = w.id
        scope.launch {
            try {
                env.api.put<Unit, WishPayload>("/wish/${w.id}", WishPayload(status = status))
                toast(
                    when (status) {
                        "ACHIEVED" -> "愿望达成了，恭喜！"
                        "ABANDONED" -> "已放弃"
                        else -> "已恢复"
                    },
                )
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作失败")
            } finally {
                statusBusyId = null
            }
        }
    }

    fun doDelete() {
        val target = deleteTarget ?: return
        if (deleteBusy) return
        deleteBusy = true
        scope.launch {
            try {
                env.api.delete<Unit>("/wish/${target.id}")
                toast("已删除")
                deleteTarget = null
                refreshKey++
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            } finally {
                deleteBusy = false
            }
        }
    }

    EpScaffold(
        title = "愿望单",
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        WebToolbar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EpTabletToolbarActions(
                    title = "愿望单",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = { refreshKey++ },
                )
                Spacer(Modifier.weight(1f))
                ToolbarRight {
                    if (loggedIn) {
                        EpButton(
                            text = "添加愿望",
                            onClick = { openEditor(null) },
                            kind = EpButtonKind.Primary,
                        )
                    }
                }
            }
        }

        EpTabs(
            tabs = listOf("all" to "全部", "open" to "待实现", "done" to "已实现"),
            selected = filter,
            onSelect = { filter = it },
        )

        when {
            loading && list.isEmpty() -> LoadingState()
            filtered.isNotEmpty() -> {
                EpAdaptiveGrid(
                    items = filtered,
                    minCellWidth = 220.dp,
                    spacing = 14.dp,
                ) { wish ->
                    WishCard(
                        wish = wish,
                        loggedIn = loggedIn,
                        busy = statusBusyId == wish.id,
                        onSetStatus = { setStatus(wish, it) },
                        onShare = { openShare(wish.id) },
                        onEdit = { openEditor(wish) },
                        onDelete = { deleteTarget = wish },
                        onSource = { type, id ->
                            sourceRoute(type, id)?.let { (path, t) -> onOpenWeb(path, t) }
                        },
                    )
                }
            }
            loadError -> Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "加载失败", color = palette.text2, fontSize = 13.sp)
                Spacer(Modifier.width(4.dp))
                EpButton(
                    text = "重试",
                    onClick = { refreshKey++ },
                    kind = EpButtonKind.Text,
                    small = true,
                )
            }
            else -> EmptyState("还没有愿望，许一个全家一起实现的吧")
        }
        Spacer(Modifier.height(4.dp))
    }

    if (editorVisible) {
        EpDialog(
            title = if (editId != null) "编辑愿望" else "添加愿望",
            onDismiss = { if (!saving) editorVisible = false },
            width = 440.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { editorVisible = false },
                    kind = EpButtonKind.Default,
                    enabled = !saving,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { saveWish() },
                    kind = EpButtonKind.Primary,
                    enabled = !saving && (visibility != "CIRCLE" || !edLoading),
                    loading = saving,
                    dialog = true,
                )
            },
        ) {
            EpField("愿望") {
                EpInput(
                    value = title,
                    onValueChange = { title = it },
                    enabled = !saving,
                    maxLength = 100,
                    placeholder = "如：全家去看一场极光",
                    clearable = true,
                )
            }
            EpField("理由") {
                EpInput(
                    value = reason,
                    onValueChange = { reason = it },
                    enabled = !saving,
                    maxLength = 500,
                    placeholder = "为什么想实现它（可选）",
                    singleLine = false,
                    minHeight = 62.dp,
                    clearable = true,
                )
            }
            EpField("分类") {
                WishCategoryField(
                    selected = cats,
                    draft = customCat,
                    enabled = !saving,
                    onDraftChange = { customCat = it },
                    onChange = { cats = it },
                )
            }
            EpField("可见范围") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    VISIBILITY_OPTIONS.forEach { (value, label) ->
                        EpRadio(
                            label = label,
                            selected = visibility == value,
                            onClick = { visibility = value },
                            enabled = !saving,
                            minHeight = 44.dp,
                            trailingGap = 0.dp,
                        )
                    }
                }
            }
            if (visibility == "CIRCLE") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (edLoading) {
                        Text(text = "加载中…", color = palette.text2, fontSize = 12.sp)
                    } else if (edCanShare) {
                        AudiencePickerView(
                            selected = edSelected,
                            families = edFamilies,
                            onToggle = { if (!saving) toggleEditorFamily(it) },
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
        }
    }

    if (sharing != null) {
        EpDialog(
            title = "分享给哪些家庭",
            onDismiss = { if (!shareSaving) shareTarget = null },
            showClose = !shareSaving,
            width = 420.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { if (!shareSaving) shareTarget = null },
                    kind = EpButtonKind.Default,
                    enabled = !shareSaving,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { saveShare(sharing) },
                    kind = EpButtonKind.Primary,
                    enabled = shareCanShare && !shareLoading && !shareSaving,
                    loading = shareSaving,
                    dialog = true,
                )
            },
        ) {
            if (shareLoading) {
                Text(text = "加载中…", color = palette.text2, fontSize = 12.sp)
            } else if (shareFailed) {
                Text(text = "分享范围读取失败，请重试。", color = palette.text2, fontSize = 12.sp)
                EpButton("重试", onClick = { if (currentShare(sharing)) openShare(sharing.wishId) }, small = true)
            } else if (shareCanShare) {
                AudiencePickerView(
                    selected = shareSelected,
                    families = shareFamilies,
                    onToggle = { id ->
                        if (!shareSaving && currentShare(sharing)) {
                            shareSelected = if (id in shareSelected) shareSelected - id else shareSelected + id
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

    val toDelete = deleteTarget
    if (toDelete != null) {
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除愿望「${toDelete.title}」吗？",
            onDismiss = { if (!deleteBusy) deleteTarget = null },
            onConfirm = { doDelete() },
            busy = deleteBusy,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WishCard(
    wish: WishItem,
    loggedIn: Boolean,
    busy: Boolean,
    onSetStatus: (String) -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSource: (String?, String?) -> Unit,
) {
    val palette = LocalPalette.current
    val cardAlpha = when (wish.status) {
        "ACHIEVED" -> 0.65f
        "ABANDONED" -> 0.45f
        else -> 1f
    }
    Box(modifier = Modifier.fillMaxWidth().alpha(cardAlpha)) {
        EpCard(
            padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            radius = 12.dp,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = wish.title,
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (wish.status == "ACHIEVED") TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    EpTag(text = statusLabel(wish.status), kind = statusTagKind(wish.status))
                }

                val shared = wish.sharedFrom
                if (shared != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WebGlyphIcon(
                            glyph = WebGlyph.Forward,
                            tint = palette.accent,
                            size = 12.dp,
                        )
                        Text(
                            text = "来自 ${shared.alias?.takeIf { it.isNotBlank() } ?: shared.familyName.orEmpty()}",
                            color = palette.accent,
                            fontSize = 11.sp,
                        )
                    }
                }

                if (!wish.sourceType.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier.epClickable { onSource(wish.sourceType, wish.sourceId) },
                        ) {
                            EpTag(
                                text = "来自${SOURCE_LABELS[wish.sourceType] ?: wish.sourceType}",
                                plain = true,
                            )
                        }
                        if (!wish.sourceTitle.isNullOrBlank()) {
                            Text(
                                text = wish.sourceTitle,
                                color = palette.text2,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (!wish.reason.isNullOrBlank()) {
                    Text(
                        text = wish.reason,
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }

                val catList = wish.category?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
                if (catList.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        catList.forEach { c ->
                            EpTag(text = c, plain = true)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${wish.requesterName.orEmpty()} 许下",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                    val date = if (wish.status == "ACHIEVED" && !wish.achievedAt.isNullOrBlank()) {
                        "达成于 ${wish.achievedAt.take(10)}"
                    } else {
                        wish.createdAt.orEmpty().take(10)
                    }
                    Text(
                        text = date,
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }

                if (loggedIn && !wish.readOnly) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (wish.status == "PENDING") {
                            EpButton(
                                text = "已实现",
                                onClick = { onSetStatus("ACHIEVED") },
                                kind = EpButtonKind.Success,
                                small = true,
                                plain = true,
                                enabled = !busy,
                            )
                            EpButton(
                                text = "放弃",
                                onClick = { onSetStatus("ABANDONED") },
                                kind = EpButtonKind.Info,
                                small = true,
                                plain = true,
                                enabled = !busy,
                            )
                        } else {
                            EpButton(
                                text = "恢复",
                                onClick = { onSetStatus("PENDING") },
                                small = true,
                                enabled = !busy,
                            )
                        }
                        if (wish.visibility == "CIRCLE") {
                            EpButton(
                                text = "分享",
                                onClick = onShare,
                                kind = EpButtonKind.Text,
                                small = true,
                            )
                        }
                        EpButton(
                            text = "编辑",
                            onClick = onEdit,
                            kind = EpButtonKind.Text,
                            small = true,
                        )
                        EpButton(
                            text = "删除",
                            onClick = onDelete,
                            kind = EpButtonKind.DangerText,
                            small = true,
                        )
                    }
                }
            }
        }
    }
}

/** 分享家庭选择器:1:1 移植 common/AudiencePicker.vue。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudiencePickerView(
    selected: List<Long>,
    families: List<ShareFamily>,
    onToggle: (Long) -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "分享给哪些家庭",
            color = palette.text2,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val onlyFamily = selected.isEmpty()
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2, RoundedCornerShape(10.dp))
                .border(
                    1.dp,
                    if (onlyFamily) palette.brand.copy(alpha = 0.35f) else palette.border,
                    RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = "🔒", fontSize = 12.sp)
            Text(
                text = "只给自家人",
                color = if (onlyFamily) palette.text else palette.text2,
                fontSize = 13.sp,
            )
            Text(
                text = "不勾选家庭时，只有本家庭成员能看到。",
                color = palette.text2,
                fontSize = 12.sp,
            )
        }
        if (families.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                families.forEach { f ->
                    val checked = f.familyId in selected
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (checked) palette.brand.copy(alpha = 0.10f) else palette.card,
                                RoundedCornerShape(10.dp),
                            )
                            .border(
                                1.dp,
                                if (checked) palette.brand else palette.border,
                                RoundedCornerShape(10.dp),
                            )
                            .epClickable { onToggle(f.familyId) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (checked) palette.brand else palette.card)
                                .border(1.dp, if (checked) palette.brand else palette.text2.copy(alpha = 0.4f), RoundedCornerShape(3.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                Text(text = "✓", color = palette.brandText, fontSize = 10.sp, lineHeight = 10.sp)
                            }
                        }
                        Text(
                            text = f.displayName,
                            color = palette.text,
                            fontSize = 13.sp,
                        )
                        val label = f.circleLabel
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                color = palette.text2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = if (families.isNotEmpty()) {
                "勾选的家庭也能看到这条内容；加入亲友圈本身不会共享任何内容。"
            } else {
                "还没有可分享的亲友圈家庭，可到「设置 → 家庭设置」里创建或加入亲友圈。"
            },
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
