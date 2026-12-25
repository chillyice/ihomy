package top.ihomy.app.nativeclient.features.tasks

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.CreateTaskRequest
import top.ihomy.app.nativeclient.core.models.TaskItem
import top.ihomy.app.nativeclient.core.net.ApiError

/**
 * 悬赏任务原生页:1:1 移植 task/Task.vue。
 * 状态机 OPEN → IN_PROGRESS → REVIEW → DONE / CANCELLED;按身份与状态渲染领取/放弃/完成/确认/取消与发布弹窗。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasksScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val goHome = LocalGoHome.current
    val loggedIn = env.session.isLoggedIn
    val myId = env.session.currentUserSnapshot()?.id

    var tasks by remember { mutableStateOf<List<TaskItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var actingId by remember { mutableStateOf<Long?>(null) }
    var filter by remember { mutableStateOf("all") }

    var showCreate by remember { mutableStateOf(false) }
    var createTitle by remember { mutableStateOf("") }
    var createDesc by remember { mutableStateOf("") }
    var createRewardType by remember { mutableStateOf("NONE") }
    var createPoints by remember { mutableStateOf("10") }
    var createItem by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    var confirmAction by remember { mutableStateOf<String?>(null) }
    var confirmTask by remember { mutableStateOf<TaskItem?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(refreshKey, loggedIn) {
        if (!loggedIn) {
            tasks = emptyList()
            error = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            tasks = env.api.get<List<TaskItem>>("/task/list")
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "任务加载失败"
        } finally {
            loading = false
        }
    }

    fun runAction(task: TaskItem, action: String) {
        if (actingId != null) return
        actingId = task.id
        actionError = null
        scope.launch {
            try {
                env.api.post<Unit>("/task/${task.id}/$action")
                toast("操作成功")
                refreshKey++
            } catch (e: Exception) {
                actionError = (e as? ApiError)?.userMessage ?: "操作失败，请稍后重试"
            } finally {
                actingId = null
            }
        }
    }

    fun doAction(task: TaskItem, key: String) {
        if (confirmMessage(key) != null) {
            confirmAction = key
            confirmTask = task
        } else {
            runAction(task, key)
        }
    }

    fun openEditor() {
        createTitle = ""
        createDesc = ""
        createRewardType = "NONE"
        createPoints = "10"
        createItem = ""
        createError = null
        showCreate = true
    }

    fun submitCreate() {
        if (creating) return
        val title = createTitle.trim()
        if (title.isEmpty()) {
            val message = "请填写任务标题"
            createError = message
            toast(message)
            return
        }
        val points = createPoints.trim().toIntOrNull()
        if (createRewardType == "POINTS" && (points == null || points <= 0)) {
            val message = "请填写积分数量"
            createError = message
            toast(message)
            return
        }
        creating = true
        createError = null
        scope.launch {
            try {
                env.api.post<Unit, CreateTaskRequest>(
                    "/task",
                    CreateTaskRequest(
                        title = title,
                        description = createDesc.trim().ifBlank { null },
                        rewardType = createRewardType,
                        rewardPoints = if (createRewardType == "POINTS") points else null,
                        rewardItem = if (createRewardType == "ITEM") createItem.trim() else null,
                    ),
                )
                toast("任务已发布")
                showCreate = false
                createTitle = ""
                createDesc = ""
                createRewardType = "NONE"
                createPoints = "10"
                createItem = ""
                refreshKey++
            } catch (e: Exception) {
                createError = (e as? ApiError)?.userMessage ?: "发布任务失败"
            } finally {
                creating = false
            }
        }
    }

    val filtered = when (filter) {
        "mine" -> if (myId == null) emptyList() else tasks.filter { it.createdBy == myId }
        "claim" -> if (myId == null) emptyList() else tasks.filter { it.assigneeId == myId }
        else -> tasks
    }

    val isTablet = device.isTablet

    Column(
        modifier = if (isTablet) Modifier.fillMaxSize() else Modifier.fillMaxSize().paperGround(palette),
    ) {
        if (!isTablet) {
            PageHeader(
                title = "任务悬赏",
                subtitle = if (tasks.isNotEmpty()) "共 ${tasks.size} 个任务" else null,
                onBack = onBack,
                actions = {
                    HeaderTextAction("网页版", palette.text2) { onOpenWeb("/task", "任务管理") }
                    HeaderIconAction { refreshKey++ }
                },
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .then(
                        if (isTablet) {
                            Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
                        } else {
                            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                        },
                    ),
                horizontalAlignment = if (isTablet) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                Column(
                    modifier = Modifier.then(
                        if (isTablet) Modifier.widthIn(max = 1100.dp).fillMaxWidth() else Modifier.fillMaxWidth(),
                    ),
                ) {
                    if (isTablet && !palette.isWarm) {
                        WebBreadcrumb(
                            label = "任务悬赏",
                            onHome = { (goHome ?: onBack)() },
                        )
                    }

                    WebToolbar {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isTablet) {
                                HeaderTextAction("网页版", palette.text2) { onOpenWeb("/task", "任务管理") }
                                Spacer(Modifier.width(4.dp))
                                HeaderIconAction { refreshKey++ }
                            }
                            Spacer(Modifier.weight(1f))
                            ToolbarRight {
                                if (loggedIn) {
                                    WebButton(
                                        text = "发布任务",
                                        onClick = { openEditor() },
                                        kind = WebButtonKind.Primary,
                                    )
                                }
                            }
                        }
                    }

                    WebTabs(
                        tabs = listOf(
                            "all" to "全部",
                            "mine" to "我发布的",
                            "claim" to "我领取的",
                        ),
                        selected = filter,
                        onSelect = { filter = it },
                    )

                    if (actionError != null) {
                        Text(
                            text = actionError.orEmpty(),
                            color = palette.danger,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }

                    when {
                        !loggedIn -> EmptyState("登录后即可发布与领取家庭任务")
                        loading && tasks.isEmpty() -> LoadingState()
                        error != null && tasks.isEmpty() -> ErrorState(
                            message = error.orEmpty(),
                            onRetry = { refreshKey++ },
                        )
                        filtered.isEmpty() -> EmptyState("还没有任务，发布第一个悬赏吧")
                        else -> Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            filtered.forEach { task ->
                                TaskCard(
                                    task = task,
                                    me = myId,
                                    busy = actingId == task.id,
                                    onAction = { key -> doAction(task, key) },
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
        }
    }

    val taskToConfirm = confirmTask
    val actionKey = confirmAction
    if (taskToConfirm != null && actionKey != null) {
        val message = confirmMessage(actionKey)
        if (message != null) {
            WebConfirmDialog(
                title = "提示",
                message = message,
                onDismiss = {
                    confirmAction = null
                    confirmTask = null
                },
                onConfirm = {
                    confirmAction = null
                    confirmTask = null
                    runAction(taskToConfirm, actionKey)
                },
                busy = actingId != null,
            )
        }
    }

    if (showCreate) {
        WebDialog(
            title = "发布任务",
            onDismiss = { if (!creating) showCreate = false },
            width = 460.dp,
            footer = {
                WebButton(
                    text = "取消",
                    onClick = { if (!creating) showCreate = false },
                    kind = WebButtonKind.Default,
                    enabled = !creating,
                    dialog = true,
                )
                WebButton(
                    text = "保存",
                    onClick = { submitCreate() },
                    kind = WebButtonKind.Primary,
                    enabled = !creating,
                    loading = creating,
                    dialog = true,
                )
            },
        ) {
            FormField(label = "任务标题") {
                DialogInput(
                    value = createTitle,
                    onValueChange = { createTitle = it },
                    placeholder = "如：今晚洗碗、帮忙拿快递",
                )
            }
            FormField(label = "任务描述") {
                DialogInput(
                    value = createDesc,
                    onValueChange = { createDesc = it },
                    placeholder = "补充说明（可选）",
                    singleLine = false,
                    minHeight = 74.dp,
                )
            }
            FormField(label = "奖励") {
                FlowRow(modifier = Modifier.fillMaxWidth()) {
                    WebRadio(
                        label = "无奖励",
                        selected = createRewardType == "NONE",
                        onClick = { createRewardType = "NONE" },
                    )
                    WebRadio(
                        label = "积分",
                        selected = createRewardType == "POINTS",
                        onClick = { createRewardType = "POINTS" },
                    )
                    WebRadio(
                        label = "物品描述",
                        selected = createRewardType == "ITEM",
                        onClick = { createRewardType = "ITEM" },
                    )
                }
            }
            if (createRewardType == "POINTS") {
                FormField(label = "积分数量") {
                    WebNumberInput(
                        value = createPoints,
                        onValueChange = { createPoints = it.filter { ch -> ch.isDigit() }.take(6) },
                        min = 1,
                    )
                }
            }
            if (createRewardType == "ITEM") {
                FormField(label = "物品奖励") {
                    DialogInput(
                        value = createItem,
                        onValueChange = { createItem = it },
                        placeholder = "如：一杯奶茶、周末免做家务一天",
                    )
                }
            }
            if (createError != null) {
                Text(
                    text = createError.orEmpty(),
                    color = palette.danger,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

// ---------- 卡片 ----------

private data class TaskAction(
    val key: String,
    val label: String,
    val kind: WebButtonKind,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskCard(
    task: TaskItem,
    me: Long?,
    busy: Boolean,
    onAction: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val status = task.status?.uppercase() ?: "OPEN"
    val isCreator = me != null && task.createdBy == me
    val isAssignee = me != null && task.assigneeId == me

    val actions = buildList {
        if (status == "OPEN" && !isCreator) {
            add(TaskAction("claim", "领取", WebButtonKind.Primary))
        }
        if (status == "IN_PROGRESS" && isAssignee) {
            add(TaskAction("finish", "完成任务", WebButtonKind.Primary))
            add(TaskAction("abandon", "放弃", WebButtonKind.Default))
        }
        if (status == "REVIEW" && isCreator) {
            add(TaskAction("confirm", "确认完成并结算", WebButtonKind.Default))
        }
        if ((status == "OPEN" || status == "IN_PROGRESS") && isCreator) {
            add(TaskAction("cancel", "取消任务", WebButtonKind.Danger))
        }
    }

    WebCard(padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = task.title.ifBlank { "未命名任务" },
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            WebTag(
                text = statusLabel(status),
                kind = statusTagKind(status),
            )
        }

        val description = task.description?.takeIf { it.isNotBlank() }
        if (description != null) {
            Text(
                text = description,
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "发布者 ${task.creatorName ?: "成员"}",
                color = palette.text2,
                fontSize = 12.sp,
            )
            val assignee = task.assigneeName
            if (!assignee.isNullOrBlank()) {
                Text(
                    text = "领取人 $assignee",
                    color = palette.text2,
                    fontSize = 12.sp,
                )
            }
            Text(
                text = rewardText(task),
                color = palette.warning,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            val time = formatDateTimeSlash(task.createdAt).take(16)
            if (time.isNotEmpty()) {
                Text(
                    text = time,
                    color = palette.text2,
                    fontSize = 12.sp,
                )
            }
        }

        if (actions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            if (device.isPhone && actions.size > 2) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    actions.chunked(2).forEach { rowActions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowActions.forEach { action ->
                                WebButton(
                                    text = action.label,
                                    onClick = { if (!busy) onAction(action.key) },
                                    kind = action.kind,
                                    small = true,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    actions.forEach { action ->
                        WebButton(
                            text = action.label,
                            onClick = { if (!busy) onAction(action.key) },
                            kind = action.kind,
                            small = true,
                            enabled = !busy,
                            modifier = if (device.isPhone) Modifier.weight(1f) else Modifier,
                        )
                    }
                }
            }
        }
    }
}

// ---------- 表单 ----------

@Composable
private fun FormField(label: String, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
    ) {
        Text(
            text = label,
            color = palette.text,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun WebRadio(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val radioColor = if (palette.isDark) {
        Color(0xFFE8DCC8).copy(alpha = 0.35f)
    } else {
        Color(0xFFDCDFE6)
    }
    Row(
        modifier = Modifier
            .padding(end = 30.dp)
            .height(32.dp)
            .webClickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(if (selected) palette.brand else Color.Transparent, CircleShape)
                .border(1.dp, if (selected) palette.brand else radioColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
        Text(
            text = label,
            color = palette.text,
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun WebNumberInput(
    value: String,
    onValueChange: (String) -> Unit,
    min: Int = 1,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    val buttonBg = if (palette.isDark) palette.card2 else Color(0xFFF5F7FA)
    val current = value.toIntOrNull()
    Row(
        modifier = modifier
            .width(150.dp)
            .height(38.dp)
            .clip(shape)
            .background(if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8), shape)
            .border(1.dp, borderColor, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .webClickable {
                    val next = ((current ?: min) - 1).coerceAtLeast(min)
                    onValueChange(next.toString())
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "−", color = palette.text2, fontSize = 16.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = { next -> onValueChange(next.filter { it.isDigit() }) },
            singleLine = true,
            textStyle = TextStyle(
                color = palette.text,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            ),
            cursorBrush = SolidColor(palette.brand),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    inner()
                }
            },
        )
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .webClickable {
                    val next = ((current ?: (min - 1)) + 1).coerceAtLeast(min)
                    onValueChange(next.toString())
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "+", color = palette.text2, fontSize = 16.sp)
        }
    }
}

// ---------- 通用 Web 风格控件(本页私有) ----------

private enum class WebButtonKind { Primary, Default, Text, Danger, DangerText }

@Composable
private fun WebButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: WebButtonKind = WebButtonKind.Default,
    small: Boolean = false,
    enabled: Boolean = true,
    dialog: Boolean = false,
    loading: Boolean = false,
) {
    val palette = LocalPalette.current
    val active = enabled && !loading
    val height = if (small) 28.dp else 34.dp
    val shape = RoundedCornerShape(if (small || dialog) 10.dp else 12.dp)
    val hPad = if (small) 12.dp else if (dialog) 18.dp else 16.dp
    val fontSize = if (small) 12 else if (dialog) 13 else 14
    var bg = Color.Transparent
    var fg = palette.text
    if (!active) {
        if (kind == WebButtonKind.Text || kind == WebButtonKind.DangerText) {
            bg = Color.Transparent
            fg = if (palette.isWarm) {
                palette.text3
            } else if (palette.isDark) {
                Color(0xFFE8DCC8).copy(alpha = 0.30f)
            } else {
                Color(0xFFB0A898)
            }
        } else if (palette.isWarm) {
            bg = palette.line
            fg = palette.text3
        } else if (palette.isDark) {
            bg = Color(0xFFE8DCC8).copy(alpha = 0.06f)
            fg = Color(0xFFE8DCC8).copy(alpha = 0.30f)
        } else {
            bg = Color(0xFFE4DDD0)
            fg = Color(0xFFB0A898)
        }
    } else {
        when (kind) {
            WebButtonKind.Primary -> {
                bg = palette.brand
                fg = palette.brandText
            }
            WebButtonKind.Danger -> {
                if (palette.isDark) {
                    bg = Color(0xFFC97474).copy(alpha = 0.15f)
                    fg = palette.danger
                } else {
                    bg = Color(0xFFF9ECEA)
                    fg = Color(0xFFB96058)
                }
            }
            WebButtonKind.DangerText -> {
                bg = Color.Transparent
                fg = if (palette.isDark) palette.danger else Color(0xFFB96058)
            }
            WebButtonKind.Text -> {
                bg = Color.Transparent
                fg = if (palette.isWarm) palette.text else if (palette.isDark) Color(0xFFE8DCC8) else Color(0xFF5C4C3D)
            }
            WebButtonKind.Default -> {
                if (palette.isWarm) {
                    bg = palette.line
                    fg = palette.text
                } else if (palette.isDark) {
                    bg = Color.White.copy(alpha = 0.12f)
                    fg = Color(0xFFE8DCC8)
                } else {
                    bg = Color(0xFFF3EEE6)
                    fg = if (dialog) Color(0xFF3A2E22) else Color(0xFF5C4C3D)
                }
            }
        }
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bg, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                onClick = onClick,
            )
            .padding(horizontal = hPad),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (small) 11.dp else 13.dp),
                    color = fg,
                    strokeWidth = 1.6.dp,
                )
            }
            Text(
                text = text,
                color = fg,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

private enum class WebTagKind { Default, Info, Success, Warning, Danger, Label }

@Composable
private fun WebTag(
    text: String,
    kind: WebTagKind = WebTagKind.Default,
    color: Color? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    var bg = Color.Transparent
    var fg = palette.text
    var borderColor = Color.Transparent
    if (kind == WebTagKind.Label) {
        val base = color ?: Color(0xFFC9807A)
        bg = base
        fg = Color.White
        borderColor = Color.Transparent
    } else if (palette.isDark) {
        when (kind) {
            WebTagKind.Success -> {
                bg = Color(0xFF7DBA7D).copy(alpha = 0.15f)
                borderColor = Color(0xFF7DBA7D).copy(alpha = 0.20f)
                fg = Color(0xFF7DBA7D)
            }
            WebTagKind.Warning -> {
                bg = palette.brand.copy(alpha = 0.15f)
                borderColor = palette.brand.copy(alpha = 0.20f)
                fg = palette.brand
            }
            WebTagKind.Danger -> {
                bg = Color(0xFFC97474).copy(alpha = 0.15f)
                borderColor = Color(0xFFC97474).copy(alpha = 0.20f)
                fg = palette.danger
            }
            WebTagKind.Info -> {
                bg = Color.White.copy(alpha = 0.08f)
                borderColor = Color.White.copy(alpha = 0.10f)
                fg = Color(0xFFE8DCC8).copy(alpha = 0.60f)
            }
            else -> {
                bg = palette.brand.copy(alpha = 0.25f)
                borderColor = palette.brand.copy(alpha = 0.20f)
                fg = palette.brand
            }
        }
    } else {
        when (kind) {
            WebTagKind.Success -> {
                bg = Color(0xFF6B9B6B).copy(alpha = 0.10f)
                borderColor = Color(0xFF6B9B6B).copy(alpha = 0.20f)
                fg = Color(0xFF4A7A4A)
            }
            WebTagKind.Warning -> {
                bg = Color(0xFF8A6D3B).copy(alpha = 0.10f)
                borderColor = Color(0xFF8A6D3B).copy(alpha = 0.20f)
                fg = Color(0xFF8A6D3B)
            }
            WebTagKind.Danger -> {
                bg = Color(0xFFB96058).copy(alpha = 0.10f)
                borderColor = Color(0xFFB96058).copy(alpha = 0.20f)
                fg = Color(0xFFB96058)
            }
            WebTagKind.Info -> {
                bg = Color(0xFF3A2E22).copy(alpha = 0.06f)
                borderColor = Color(0xFF3A2E22).copy(alpha = 0.12f)
                fg = Color(0xFF5C4C3D)
            }
            else -> {
                bg = palette.brand.copy(alpha = 0.08f)
                borderColor = palette.brand.copy(alpha = 0.20f)
                fg = Color(0xFF5C4C3D)
            }
        }
    }
    Box(
        modifier = modifier
            .height(20.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun WebCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    val shadowColor = when {
        palette.isWarm -> Color(0x247A5A3C)
        palette.isDark -> Color(0x66000000)
        else -> Color(0x143A2E22)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (palette.isWarm) 6.dp else 3.dp,
                shape = shape,
                clip = false,
                ambientColor = shadowColor,
                spotColor = shadowColor,
            )
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape)
            .padding(padding),
        content = content,
    )
}

@Composable
private fun WebTabs(
    tabs: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 15.dp)) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(palette.border),
            )
            Row {
                tabs.forEachIndexed { index, (key, label) ->
                    val active = key == selected
                    Column(modifier = Modifier.webClickable { onSelect(key) }) {
                        Box(
                            modifier = Modifier
                                .height(40.dp)
                                .padding(
                                    start = if (index == 0) 0.dp else 20.dp,
                                    end = if (index == tabs.lastIndex) 0.dp else 20.dp,
                                ),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = label,
                                color = if (active) palette.brand else palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (active) palette.leaf else Color.Transparent),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebBreadcrumb(label: String, onHome: () -> Unit) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).webClickable(onClick = onHome),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EpGlyphIcon(glyph = EpGlyph.HomeFilled, tint = palette.text2, size = 14.dp)
                Text(text = "首页", color = palette.text2, fontSize = 13.sp)
            }
            Text(
                text = "/",
                color = palette.text3,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Text(
                text = label,
                color = palette.leafInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.border))
    }
}

@Composable
private fun HeaderTextAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text = text,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .webClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun HeaderIconAction(onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .webClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        WebGlyphIcon(glyph = WebGlyph.Refresh, tint = palette.text2, size = 18.dp)
    }
}

@Composable
private fun WebDialog(
    title: String,
    onDismiss: () -> Unit,
    width: Dp,
    footer: (@Composable RowScope.() -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            val top = maxHeight * 0.14f
            Box(
                modifier = Modifier.fillMaxSize().padding(top = top),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = width)
                        .fillMaxWidth()
                        .heightIn(max = this@BoxWithConstraints.maxHeight - top - 8.dp)
                        .shadow(
                            elevation = 20.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x553A2E22),
                            spotColor = Color(0x553A2E22),
                        )
                        .clip(shape)
                        .background(bg, shape)
                        .border(1.dp, palette.border, shape)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            color = palette.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .webClickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = "✕", color = palette.text3, fontSize = 14.sp)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
                        content = body,
                    )
                    if (footer != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                            content = footer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebConfirmDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    busy: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bg = if (palette.isWarm) palette.card else if (palette.isDark) palette.card else Color(0xFFFCF8F0)
    val amber = if (palette.isDark) Color(0xFFFFC107) else Color(0xFFE09800)
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            val top = maxHeight * 0.18f
            Box(
                modifier = Modifier.fillMaxSize().padding(top = top),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .shadow(
                            elevation = 16.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x553A2E22),
                            spotColor = Color(0x553A2E22),
                        )
                        .clip(shape)
                        .background(bg, shape)
                        .border(1.dp, palette.border, shape),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(amber.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "!",
                                color = amber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = title,
                            color = palette.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = message,
                        color = palette.text,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WebButton(
                            text = "取消",
                            onClick = onDismiss,
                            kind = WebButtonKind.Default,
                            enabled = !busy,
                            dialog = true,
                        )
                        WebButton(
                            text = "确定",
                            onClick = onConfirm,
                            kind = WebButtonKind.Primary,
                            enabled = !busy,
                            loading = busy,
                            dialog = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minHeight: Dp = 38.dp,
    maxLength: Int? = null,
    clearable: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
    onSubmit: (() -> Unit)? = null,
    isError: Boolean = false,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        isError -> palette.danger
        focused -> palette.leaf
        palette.isDark -> Color(0xFFE8DCC8).copy(alpha = 0.12f)
        else -> Color(0xFFE4DDD0)
    }
    val borderWidth = if (focused || isError) 2.dp else 1.dp
    val inputBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    val placeholderColor = if (palette.isDark) {
        Color(0xFFE8DCC8).copy(alpha = 0.35f)
    } else {
        Color(0xFFC4B8A8).copy(alpha = 0.70f)
    }
    BasicTextField(
        value = value,
        onValueChange = { next ->
            onValueChange(if (maxLength != null) next.take(maxLength) else next)
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(shape)
            .background(inputBg, shape)
            .border(borderWidth, borderColor, shape)
            .onFocusChanged { focused = it.isFocused },
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 5,
        textStyle = TextStyle(color = palette.text, fontSize = 14.sp, lineHeight = 22.sp),
        cursorBrush = SolidColor(palette.brand),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onDone = { onSubmit?.invoke() },
            onSearch = { onSubmit?.invoke() },
        ),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .padding(horizontal = 12.dp, vertical = if (singleLine) 0.dp else 8.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = placeholderColor,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            maxLines = if (singleLine) 1 else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (clearable && value.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = palette.text3,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .webClickable { onValueChange("") },
                    )
                }
            }
        },
    )
}

@Composable
private fun Modifier.webClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
}

// ---------- 文本与辅助 ----------

private fun confirmMessage(key: String): String? = when (key) {
    "finish" -> "确认已完成该任务并提交给发布者验收吗？"
    "confirm" -> "确认任务完成吗？积分奖励将发放给领取人。"
    "cancel" -> "确定取消该任务吗？"
    else -> null
}

private fun statusLabel(status: String): String = when (status) {
    "OPEN" -> "待领取"
    "IN_PROGRESS" -> "进行中"
    "REVIEW" -> "待确认"
    "DONE" -> "已完成"
    "CANCELLED" -> "已取消"
    else -> status
}

private fun statusTagKind(status: String): WebTagKind = when (status) {
    "OPEN" -> WebTagKind.Danger
    "IN_PROGRESS" -> WebTagKind.Warning
    "REVIEW" -> WebTagKind.Info
    "DONE" -> WebTagKind.Success
    else -> WebTagKind.Info
}

private fun rewardText(task: TaskItem): String = when (task.rewardType?.uppercase()) {
    "POINTS" -> "奖励 ${task.rewardPoints} 积分"
    "ITEM" -> "奖励 ${task.rewardItem.orEmpty()}"
    else -> "无奖励"
}

private fun formatDateTimeSlash(value: String?): String {
    if (value.isNullOrBlank()) return ""
    return value.replace("T", " ").replace('-', '/').take(19)
}
