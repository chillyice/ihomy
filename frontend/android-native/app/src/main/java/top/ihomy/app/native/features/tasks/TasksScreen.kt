package top.ihomy.app.nativeclient.features.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.IhomyTextField
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.SmallPrimaryButton
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.CreateTaskRequest
import top.ihomy.app.nativeclient.core.models.TaskItem
import top.ihomy.app.nativeclient.core.net.ApiError

/**
 * 悬赏任务原生页:列表 + 领取/放弃/申报完成/确认结算/取消 + 发布任务。
 * 状态机与后端 TaskService 一致:OPEN → IN_PROGRESS → REVIEW → DONE / CANCELLED。
 */
@Composable
fun TasksScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    val me = env.session.currentUserSnapshot()?.id
    var tasks by remember { mutableStateOf<List<TaskItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var actingId by remember { mutableStateOf<Long?>(null) }

    var showCreate by remember { mutableStateOf(false) }
    var createTitle by remember { mutableStateOf("") }
    var createDesc by remember { mutableStateOf("") }
    var createRewardType by remember { mutableStateOf("NONE") }
    var createPoints by remember { mutableStateOf("") }
    var createItem by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshKey) {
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
                refreshKey++
            } catch (e: Exception) {
                actionError = (e as? ApiError)?.userMessage ?: "操作失败，请稍后重试"
            } finally {
                actingId = null
            }
        }
    }

    fun submitCreate() {
        if (creating) return
        val title = createTitle.trim()
        if (title.isEmpty()) {
            createError = "请填写任务标题"
            return
        }
        val points = createPoints.trim().toIntOrNull()
        if (createRewardType == "POINTS" && (points == null || points <= 0)) {
            createError = "请填写正整数积分"
            return
        }
        if (createRewardType == "ITEM" && createItem.trim().isEmpty()) {
            createError = "请填写奖励物品"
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
                showCreate = false
                createTitle = ""
                createDesc = ""
                createRewardType = "NONE"
                createPoints = ""
                createItem = ""
                refreshKey++
            } catch (e: Exception) {
                createError = (e as? ApiError)?.userMessage ?: "发布任务失败"
            } finally {
                creating = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "悬赏任务",
            subtitle = if (tasks.isNotEmpty()) "共 ${tasks.size} 个任务" else null,
            onBack = onBack,
            actions = {
                TextButton(onClick = { onOpenWeb("/task", "任务管理") }) {
                    Text("网页版", color = palette.text2, fontSize = 13.sp)
                }
                IconButton(onClick = { refreshKey++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = palette.text2)
                }
                TextButton(onClick = {
                    createError = null
                    showCreate = true
                }) {
                    Text("发布", color = palette.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            },
        )

        if (actionError != null) {
            Text(
                text = actionError.orEmpty(),
                color = palette.danger,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = device.pagePadding, vertical = 2.dp),
            )
        }

        when {
            loading && tasks.isEmpty() -> LoadingState()
            error != null && tasks.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            tasks.isEmpty() -> EmptyState("还没有悬赏任务，点右上角「发布」创建一个吧")
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = device.pagePadding, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                tasks.forEach { task ->
                    TaskCard(
                        task = task,
                        me = me,
                        busy = actingId == task.id,
                        onAction = { action -> runAction(task, action) },
                    )
                }
                Spacer(Modifier.height(16.dp))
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
            title = { Text("发布悬赏任务") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    IhomyTextField(
                        value = createTitle,
                        onValueChange = { createTitle = it },
                        label = "任务标题",
                        placeholder = "例如：帮忙浇一周的花",
                    )
                    IhomyTextField(
                        value = createDesc,
                        onValueChange = { createDesc = it },
                        label = "任务说明（选填）",
                        singleLine = false,
                    )
                    SectionLabel("奖励类型")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip("无奖励", createRewardType == "NONE") { createRewardType = "NONE" }
                        ChoiceChip("积分", createRewardType == "POINTS") { createRewardType = "POINTS" }
                        ChoiceChip("物品", createRewardType == "ITEM") { createRewardType = "ITEM" }
                    }
                    if (createRewardType == "POINTS") {
                        IhomyTextField(
                            value = createPoints,
                            onValueChange = { createPoints = it.filter { ch -> ch.isDigit() } },
                            label = "奖励积分",
                            keyboardType = KeyboardType.Number,
                        )
                    } else if (createRewardType == "ITEM") {
                        IhomyTextField(
                            value = createItem,
                            onValueChange = { createItem = it },
                            label = "奖励物品",
                            placeholder = "例如：一支冰淇淋",
                        )
                    }
                    if (createError != null) {
                        Text(createError.orEmpty(), color = palette.danger, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { submitCreate() }, enabled = !creating) {
                    Text(if (creating) "发布中…" else "发布", color = palette.brand, fontWeight = FontWeight.SemiBold)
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
private fun TaskCard(
    task: TaskItem,
    me: Long?,
    busy: Boolean,
    onAction: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val status = task.status?.uppercase() ?: "OPEN"
    val isCreator = me != null && task.createdBy == me
    val isAssignee = me != null && task.assigneeId == me

    IhomyCard(padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = task.title.ifBlank { "未命名任务" },
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.height(0.dp))
            TagChip(statusLabel(status), color = statusColor(status))
        }
        val description = task.description?.takeIf { it.isNotBlank() }
        if (description != null) {
            Spacer(Modifier.height(6.dp))
            Text(description, color = palette.text2, fontSize = 13.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val reward = rewardText(task)
            if (reward != null) {
                TagChip(reward, color = palette.warning)
            }
            Text(
                text = buildString {
                    append("发布：${task.creatorName ?: "成员"}")
                    val assignee = task.assigneeName
                    if (!assignee.isNullOrBlank()) append(" · 领取：$assignee")
                },
                color = palette.text3,
                fontSize = 11.sp,
            )
        }
        val actions = buildList {
            when {
                status == "OPEN" && !isCreator -> add("claim" to "领取")
                status == "IN_PROGRESS" && isAssignee -> {
                    add("finish" to "申报完成")
                    add("abandon" to "放弃")
                }
                status == "REVIEW" && isCreator -> add("confirm" to "确认结算")
            }
            if (isCreator && status in listOf("OPEN", "IN_PROGRESS", "REVIEW")) add("cancel" to "取消")
        }
        if (actions.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEach { (action, label) ->
                    if (action == "finish" || action == "claim" || action == "confirm") {
                        SmallPrimaryButton(
                            text = if (busy) "处理中…" else label,
                            onClick = { if (!busy) onAction(action) },
                            enabled = !busy,
                        )
                    } else {
                        TextButton(onClick = { if (!busy) onAction(action) }, enabled = !busy) {
                            Text(label, color = palette.text2, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun statusLabel(status: String): String = when (status) {
    "OPEN" -> "待领取"
    "IN_PROGRESS" -> "进行中"
    "REVIEW" -> "待确认"
    "DONE" -> "已完成"
    "CANCELLED" -> "已取消"
    else -> status
}

@Composable
private fun statusColor(status: String): androidx.compose.ui.graphics.Color {
    val palette = LocalPalette.current
    return when (status) {
        "OPEN" -> palette.brand
        "IN_PROGRESS" -> palette.warning
        "REVIEW" -> palette.leaf
        "DONE" -> palette.green
        else -> palette.text3
    }
}

private fun rewardText(task: TaskItem): String? = when (task.rewardType?.uppercase()) {
    "POINTS" -> (task.rewardPoints?.takeIf { it > 0 })?.let { "$it 积分" }
    "ITEM" -> task.rewardItem?.takeIf { it.isNotBlank() }
    else -> null
}
