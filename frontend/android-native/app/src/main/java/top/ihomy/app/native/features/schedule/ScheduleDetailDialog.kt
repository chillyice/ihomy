@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.models.LikeState
import top.ihomy.app.nativeclient.core.models.LikeTogglePayload
import top.ihomy.app.nativeclient.core.models.WishPayload
import top.ihomy.app.nativeclient.features.book.apiMessage
import top.ihomy.app.nativeclient.features.book.showToast

private val WISH_CATEGORIES = listOf("生日礼物", "家庭用品", "旅行", "数码设备", "美食", "影视", "其他")

@Composable
internal fun ScheduleDetailDialog(
    kind: String,
    record: ScheduleDetailRecord?,
    isLoggedIn: Boolean,
    onDismiss: () -> Unit,
    onEdit: (ScheduleDetailRecord) -> Unit,
    onDelete: (ScheduleDetailRecord) -> Unit,
    onChanged: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val env = LocalEnvironment.current
    val scope = rememberCoroutineScope()

    val anniversary = if (kind == "ANNIVERSARY") record?.anniversary else null
    val plan = if (kind == "PLAN") record?.plan else null
    val reminder = if (kind == "REMINDER" || kind == "TASK") record?.reminder else null
    val id = anniversary?.id ?: plan?.id ?: reminder?.id ?: 0L
    val readOnly = anniversary?.readOnly ?: reminder?.readOnly ?: false
    val sharedFrom = anniversary?.sharedFrom ?: reminder?.sharedFrom
    val title = anniversary?.name ?: plan?.title ?: reminder?.title ?: ""

    val typeName = when (kind) {
        "ANNIVERSARY" -> "ANNIVERSARY"
        "REMINDER", "TASK" -> "REMINDER"
        else -> if (plan?.targetDate.isNullOrBlank()) "PLAN" else "ITEM"
    }

    var blessed by remember { mutableStateOf(false) }
    var blessCount by remember { mutableStateOf(0) }
    var blessing by remember { mutableStateOf(false) }
    var showBlessers by remember { mutableStateOf(false) }
    var blessersLoading by remember { mutableStateOf(false) }
    var blessers by remember { mutableStateOf<List<BlesserItem>>(emptyList()) }
    var showWish by remember { mutableStateOf(false) }

    LaunchedEffect(isLoggedIn, kind, id) {
        blessed = false
        blessCount = 0
        showBlessers = false
        blessers = emptyList()
        if (!isLoggedIn || kind != "ANNIVERSARY" || id <= 0L) return@LaunchedEffect
        runCatching {
            env.api.get<LikeState>(
                "/like/state",
                mapOf("contentType" to "anniversary", "contentId" to id.toString()),
            )
        }.onSuccess {
            blessed = it.liked
            blessCount = it.likeCount
        }
    }

    LaunchedEffect(showBlessers, id, readOnly) {
        if (!showBlessers || id <= 0L || readOnly) return@LaunchedEffect
        blessersLoading = true
        try {
            blessers = env.api.get<List<BlesserItem>>(
                "/like/list",
                mapOf("contentType" to "anniversary", "contentId" to id.toString()),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            blessers = emptyList()
        } finally {
            blessersLoading = false
        }
    }

    val recordContent = plan?.description ?: reminder?.content ?: ""
    var contentOverride by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(kind, id, recordContent) {
        contentOverride = null
    }
    val detailDescription = contentOverride ?: recordContent
    val canToggleContent = isLoggedIn && !readOnly && (kind == "PLAN" || kind == "REMINDER")

    val tasks = plan?.tasks.orEmpty()
    var newTask by remember { mutableStateOf("") }
    var addingTask by remember { mutableStateOf(false) }

    fun addTask() {
        val value = newTask.trim()
        if (value.isEmpty() || id <= 0L || addingTask) return
        addingTask = true
        scope.launch {
            try {
                env.api.post<Unit, JsonObject>("/plan/$id/task", buildJsonObject { put("title", value) })
                newTask = ""
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                addingTask = false
            }
        }
    }

    fun toggleTask(task: PlanTaskRecord) {
        if (id <= 0L) return
        scope.launch {
            try {
                env.api.put<Unit, JsonObject>(
                    "/plan/task/${task.id}",
                    buildJsonObject { put("done", if (task.done == 1) 0 else 1) },
                )
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            }
        }
    }

    fun removeTask(task: PlanTaskRecord) {
        scope.launch {
            try {
                env.api.delete<Unit>("/plan/task/${task.id}")
                showToast(context, "已删除")
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            }
        }
    }

    fun toggleBless() {
        if (id <= 0L || blessing) return
        blessing = true
        scope.launch {
            try {
                val res = env.api.post<LikeState, LikeTogglePayload>(
                    "/like/toggle",
                    LikeTogglePayload(contentType = "anniversary", contentId = id),
                )
                blessed = res.liked
                blessCount = res.likeCount
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                blessing = false
            }
        }
    }

    EpDialog(
        title = "详情",
        onDismiss = onDismiss,
        width = 460.dp,
        footer = {
            if (record != null && isLoggedIn && !readOnly) {
                EpButton(
                    text = "删除",
                    onClick = { onDelete(record) },
                    kind = EpButtonKind.Danger,
                    plain = true,
                    dialog = true,
                )
                EpButton(
                    text = "编辑",
                    onClick = { onEdit(record) },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            }
            EpButton(text = "关闭", onClick = onDismiss, dialog = true)
        },
    ) {
        if (record == null) {
            Text(
                text = "这条日程已不存在",
                color = palette.text2,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpTag(text = scheduleTypeLabel(typeName))
                    Text(
                        text = title,
                        color = palette.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                val sharedText = detailSharedFromName(sharedFrom)
                if (sharedText.isNotEmpty()) {
                    Text(
                        text = "来自 $sharedText",
                        color = palette.text2,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }

                if (kind == "ANNIVERSARY" && anniversary != null) {
                    val calendar = anniversary.calendar?.takeIf { it.isNotBlank() } ?: "solar"
                    val month = anniversary.month ?: 0
                    val day = anniversary.day ?: 0
                    val leap = if (anniversary.isLeap == 1 && calendar == "lunar") "闰" else ""
                    val dateText = if (anniversary.recurring == "MONTHLY") {
                        "每月${day}日"
                    } else {
                        "$leap${month}月${day}日"
                    }
                    DetailLine(label = "日期", value = "${if (calendar == "lunar") "农历" else "阳历"} · $dateText")

                    val names = anniversary.memberNames.filter { it.isNotBlank() }
                    val memberText = when {
                        names.isNotEmpty() -> names.joinToString("、")
                        readOnly -> ""
                        else -> "家庭纪念日"
                    }
                    if (memberText.isNotEmpty()) {
                        DetailLine(label = "成员", value = memberText)
                    }

                    val advanceDays = anniversary.remindDaysBefore ?: 0
                    if (advanceDays > 0) {
                        DetailLine(
                            label = "提前 $advanceDays 天提醒",
                            value = formatClock(anniversary.remindTime),
                        )
                    }

                    if (isLoggedIn) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpButton(
                                text = if (blessed) "已送祝福" else "送祝福",
                                onClick = { toggleBless() },
                                kind = if (blessed) EpButtonKind.Primary else EpButtonKind.Default,
                                small = true,
                                plain = true,
                                loading = blessing,
                            )
                            if (blessCount > 0) {
                                if (!readOnly) {
                                    EpButton(
                                        text = "共 $blessCount 条祝福",
                                        onClick = { showBlessers = !showBlessers },
                                        kind = EpButtonKind.Text,
                                        small = true,
                                    )
                                } else {
                                    Text(
                                        text = "共 $blessCount 条祝福",
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            if (!readOnly) {
                                EpButton(
                                    text = "许个愿",
                                    onClick = { showWish = true },
                                    kind = EpButtonKind.Default,
                                    small = true,
                                    plain = true,
                                )
                            }
                        }
                        if (showBlessers && !readOnly) {
                            Column(
                                modifier = Modifier
                                    .padding(top = 2.dp, bottom = 8.dp)
                                    .widthIn(max = 240.dp)
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState())
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.card2)
                                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                when {
                                    blessersLoading -> Text(
                                        text = "加载中…",
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                    )
                                    blessers.isEmpty() -> Text(
                                        text = "还没有人送祝福",
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                    )
                                    else -> blessers.forEach { b ->
                                        val name = listOfNotNull(
                                            b.memberName?.takeIf { it.isNotBlank() },
                                            b.alias?.takeIf { it.isNotBlank() },
                                            b.familyName?.takeIf { it.isNotBlank() },
                                        ).firstOrNull() ?: "—"
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = name,
                                                color = palette.text,
                                                fontSize = 12.sp,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = formatRelativeTime(b.createdAt),
                                                color = palette.text2,
                                                fontSize = 11.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val detailDate = when (kind) {
                        "PLAN" -> plan?.targetDate
                        "REMINDER", "TASK" -> reminder?.remindDate
                        else -> null
                    }
                    DetailLine(
                        label = "日期",
                        value = detailDate?.takeIf { it.isNotBlank() } ?: "待安排",
                    )

                    val calendar = plan?.calendar ?: reminder?.calendar
                    if (calendar == "lunar") {
                        val rawDay = plan?.lunarDay ?: reminder?.lunarDay
                        val rawMonth = plan?.lunarMonth ?: reminder?.lunarMonth
                        val isLeap = (plan?.isLeap ?: reminder?.isLeap) == 1
                        val lunarText = if (rawDay == null || rawDay <= 0) {
                            ""
                        } else if (reminder?.repeatType == "MONTHLY") {
                            "每月${rawDay}日"
                        } else if (rawMonth == null || rawMonth <= 0) {
                            ""
                        } else {
                            "${if (isLeap) "闰" else ""}${rawMonth}月${rawDay}日"
                        }
                        if (lunarText.isNotEmpty()) {
                            DetailLine(label = "农历", value = lunarText)
                        }
                    }

                    if (kind == "REMINDER" && !reminder?.remindTime.isNullOrBlank()) {
                        DetailLine(label = "时间", value = formatClock(reminder?.remindTime))
                    }

                    if (detailDescription.isNotEmpty()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                            Text(
                                text = "说明",
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                            ScheduleContent(
                                content = detailDescription,
                                interactive = canToggleContent,
                                onToggle = { next ->
                                    val previous = contentOverride
                                    contentOverride = next
                                    scope.launch {
                                        try {
                                            if (kind == "PLAN") {
                                                env.api.put<Unit, JsonObject>(
                                                    "/plan/$id",
                                                    buildJsonObject { put("description", next) },
                                                )
                                            } else {
                                                env.api.put<Unit, JsonObject>(
                                                    "/reminder/$id",
                                                    buildJsonObject { put("content", next) },
                                                )
                                            }
                                            onChanged()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Throwable) {
                                            contentOverride = previous
                                            showToast(context, apiMessage(e))
                                        }
                                    }
                                },
                            )
                        }
                    }

                    if (kind == "PLAN" && plan != null) {
                        DetailLine(label = "已完成 ${plan.doneCount}/${plan.totalCount}")
                        SectionLabel(text = "子任务", modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                        if (tasks.isEmpty()) {
                            Text(
                                text = "还没有子任务",
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                tasks.forEach { task ->
                                    val done = task.done == 1
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 34.dp)
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ScheduleCheckbox(
                                            label = null,
                                            checked = done,
                                            onCheckedChange = { toggleTask(task) },
                                            compact = true,
                                        )
                                        Text(
                                            text = task.title,
                                            color = if (done) palette.text2 else palette.text,
                                            fontSize = 13.sp,
                                            textDecoration = if (done) {
                                                androidx.compose.ui.text.style.TextDecoration.LineThrough
                                            } else {
                                                null
                                            },
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!task.dueDate.isNullOrBlank()) {
                                            Text(
                                                text = task.dueDate,
                                                color = palette.text2,
                                                fontSize = 12.sp,
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .clickable { removeTask(task) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            EpGlyphIcon(
                                                glyph = EpGlyph.Delete,
                                                tint = palette.danger,
                                                size = 15.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EpInput(
                                value = newTask,
                                onValueChange = { newTask = it },
                                modifier = Modifier.weight(1f),
                                placeholder = "添加子任务…",
                                maxLength = 100,
                                onSubmit = { addTask() },
                            )
                            EpButton(
                                text = "添加",
                                onClick = { addTask() },
                                kind = EpButtonKind.Primary,
                                small = true,
                                plain = true,
                                loading = addingTask,
                                enabled = newTask.trim().isNotEmpty() && !addingTask,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showWish && anniversary != null && isLoggedIn && !readOnly) {
        AddToWishDialog(
            sourceId = anniversary.id,
            sourceTitle = anniversary.name,
            onDismiss = { showWish = false },
            onSaved = {
                showWish = false
                onChanged()
            },
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String? = null, content: (@Composable () -> Unit)? = null) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 20.sp,
            modifier = Modifier.widthIn(min = 78.dp, max = 120.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (content != null) {
                content()
            } else {
                Text(
                    text = value.orEmpty(),
                    color = palette.text,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

private fun detailSharedFromName(sharedFrom: kotlinx.serialization.json.JsonElement?): String {
    if (sharedFrom == null || sharedFrom is JsonNull) return ""
    if (sharedFrom is JsonPrimitive) return sharedFrom.contentOrNull.orEmpty()
    val obj = sharedFrom as? JsonObject ?: return ""
    for (key in listOf("alias", "familyName")) {
        val value = (obj[key] as? JsonPrimitive)?.contentOrNull
        if (!value.isNullOrBlank()) return value
    }
    return ""
}

@Composable
private fun AddToWishDialog(
    sourceId: Long,
    sourceTitle: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val env = LocalEnvironment.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var categories by remember { mutableStateOf<List<String>>(emptyList()) }
    var customCategory by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) {
            showToast(context, "请填写愿望内容")
            return
        }
        if (saving) return
        saving = true
        scope.launch {
            try {
                env.api.post<Unit, WishPayload>(
                    "/wish",
                    WishPayload(
                        title = trimmed,
                        reason = reason.trim().ifEmpty { null },
                        category = categories.joinToString(","),
                        sourceType = "ANNIVERSARY",
                        sourceId = sourceId.toString(),
                        sourceTitle = sourceTitle,
                    ),
                )
                showToast(context, "已加入愿望单")
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = "添加愿望",
        onDismiss = onDismiss,
        width = 460.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, dialog = true)
            EpButton(
                text = "保存",
                onClick = { save() },
                kind = EpButtonKind.Primary,
                loading = saving,
                enabled = !saving,
                dialog = true,
            )
        },
    ) {
        EpField(label = "来源") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EpTag(text = "纪念日", plain = true)
                Text(
                    text = sourceTitle,
                    color = palette.text2,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        EpField(label = "愿望") {
            EpInput(
                value = title,
                onValueChange = { title = it },
                placeholder = "想为 $sourceTitle 准备什么",
                maxLength = 100,
            )
        }
        EpField(label = "理由") {
            EpInput(
                value = reason,
                onValueChange = { reason = it },
                placeholder = "为什么想实现它（可选）",
                singleLine = false,
                minHeight = 72.dp,
                maxLines = 3,
                maxLength = 500,
            )
        }
        EpField(label = "分类") {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WISH_CATEGORIES.forEach { cat ->
                        val selected = cat in categories
                        ChoiceChip(
                            text = cat,
                            selected = selected,
                            onClick = {
                                categories = if (selected) categories - cat else categories + cat
                            },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpInput(
                        value = customCategory,
                        onValueChange = { customCategory = it },
                        modifier = Modifier.weight(1f),
                        placeholder = "选择或输入分类",
                        maxLength = 20,
                    )
                    EpButton(
                        text = "添加",
                        onClick = {
                            val value = customCategory.trim()
                            if (value.isNotEmpty()) {
                                if (value !in categories) categories = categories + value
                                customCategory = ""
                            }
                        },
                        small = true,
                        plain = true,
                        enabled = customCategory.trim().isNotEmpty(),
                    )
                }
                val customSelected = categories.filter { it !in WISH_CATEGORIES }
                if (customSelected.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        customSelected.forEach { cat ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.leafWash)
                                    .border(1.dp, palette.leaf, RoundedCornerShape(10.dp))
                                    .clickable { categories = categories - cat }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "$cat ✕",
                                    color = palette.leafInk,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
