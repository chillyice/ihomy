package top.ihomy.app.nativeclient.features.tasks

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpNumberInput
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebToolbar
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn
    val myId = env.session.currentUserSnapshot()?.id?.takeIf { it > 0 }

    var tasks by remember { mutableStateOf<List<TaskItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var actingId by remember { mutableStateOf<Long?>(null) }
    var filter by rememberSaveable { mutableStateOf("all") }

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
        if (actingId != null || taskActions(task, myId).none { it.key == action }) return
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

    EpScaffold(
        title = "任务悬赏",
        subtitle = if (tasks.isNotEmpty()) "共 ${tasks.size} 个任务" else null,
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        WebToolbar {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                EpTabletToolbarActions(
                    title = "任务悬赏",
                    webPath = null,
                    onOpenWeb = null,
                    onRefresh = { refreshKey++ },
                )
                Spacer(Modifier.weight(1f))
                if (loggedIn) {
                    EpButton(text = "发布任务", onClick = { openEditor() }, kind = EpButtonKind.Primary)
                }
            }
        }
        EpTabs(
            tabs = listOf("all" to "全部", "mine" to "我发布的", "claim" to "我领取的"),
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
            error != null -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            filtered.isEmpty() -> EmptyState(
                when (filter) {
                    "mine" -> "还没有发布过任务"
                    "claim" -> "还没有领取过任务"
                    else -> "还没有任务，发布第一个悬赏吧"
                },
            )
            else -> Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                filtered.forEach { task ->
                    TaskCard(
                        task = task,
                        me = myId,
                        busy = actingId != null || loading,
                        onAction = { key -> doAction(task, key) },
                    )
                }
            }
        }
    }

    val taskToConfirm = confirmTask
    val actionKey = confirmAction
    if (taskToConfirm != null && actionKey != null) {
        val message = confirmMessage(actionKey)
        if (message != null) {
            EpConfirmDialog(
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
        EpDialog(
            title = "发布任务",
            onDismiss = { if (!creating) showCreate = false },
            width = 460.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { if (!creating) showCreate = false },
                    kind = EpButtonKind.Default,
                    enabled = !creating,
                    dialog = true,
                )
                EpButton(
                    text = "保存",
                    onClick = { submitCreate() },
                    kind = EpButtonKind.Primary,
                    enabled = !creating,
                    loading = creating,
                    dialog = true,
                )
            },
        ) {
            EpField(label = "任务标题") {
                EpInput(
                    value = createTitle,
                    maxLength = 100,
                    onValueChange = { createTitle = it },
                    placeholder = "如：今晚洗碗、帮忙拿快递",
                )
            }
            EpField(label = "任务描述") {
                EpInput(
                    value = createDesc,
                    maxLength = 500,
                    onValueChange = { createDesc = it },
                    placeholder = "补充说明（可选）",
                    singleLine = false,
                    minHeight = 74.dp,
                )
            }
            EpField(label = "奖励") {
                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    EpRadio(
                        label = "无奖励",
                        selected = createRewardType == "NONE",
                        onClick = { createRewardType = "NONE" },
                    )
                    EpRadio(
                        label = "积分",
                        selected = createRewardType == "POINTS",
                        onClick = { createRewardType = "POINTS" },
                    )
                    EpRadio(
                        label = "物品描述",
                        selected = createRewardType == "ITEM",
                        onClick = { createRewardType = "ITEM" },
                    )
                }
            }
            if (createRewardType == "POINTS") {
                EpField(label = "积分数量") {
                    EpNumberInput(
                        value = createPoints,
                        onValueChange = { createPoints = it.filter { ch -> ch.isDigit() }.take(6) },
                        min = 1,
                    )
                }
            }
            if (createRewardType == "ITEM") {
                EpField(label = "物品奖励") {
                    EpInput(
                        value = createItem,
                        maxLength = 100,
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

internal data class TaskAction(
    val key: String,
    val label: String,
    val kind: EpButtonKind,
)

internal fun taskActions(task: TaskItem, me: Long?): List<TaskAction> {
    if (me == null) return emptyList()
    val status = task.status?.uppercase()
    val isCreator = task.createdBy == me
    val isAssignee = task.assigneeId == me

    return buildList {
        if (status == "OPEN" && !isCreator) {
            add(TaskAction("claim", "领取", EpButtonKind.Primary))
        }
        if (status == "IN_PROGRESS" && isAssignee) {
            add(TaskAction("finish", "完成任务", EpButtonKind.Primary))
            add(TaskAction("abandon", "放弃", EpButtonKind.Default))
        }
        if (status == "REVIEW" && isCreator) {
            add(TaskAction("confirm", "确认完成并结算", EpButtonKind.Success))
        }
        if ((status == "OPEN" || status == "IN_PROGRESS") && isCreator) {
            add(TaskAction("cancel", "取消任务", EpButtonKind.Danger))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskCard(
    task: TaskItem,
    me: Long?,
    busy: Boolean,
    onAction: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val status = task.status?.uppercase().orEmpty()
    val actions = taskActions(task, me)

    EpCard(padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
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
            EpTag(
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
            val phone = LocalDeviceLayout.current.isPhone
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                actions.forEach { action ->
                    EpButton(
                        text = action.label,
                        modifier = if (phone) Modifier.weight(1f) else Modifier,
                        onClick = { onAction(action.key) },
                        kind = action.kind,
                        small = true,
                        plain = true,
                        enabled = !busy,
                    )
                }
            }
        }
    }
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
    else -> status.ifBlank { "状态未知" }
}

private fun statusTagKind(status: String): EpTagKind = when (status) {
    "OPEN" -> EpTagKind.Danger
    "IN_PROGRESS" -> EpTagKind.Warning
    "REVIEW" -> EpTagKind.Info
    "DONE" -> EpTagKind.Success
    else -> EpTagKind.Info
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
