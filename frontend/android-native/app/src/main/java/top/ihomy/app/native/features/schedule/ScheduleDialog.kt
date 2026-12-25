@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package top.ihomy.app.nativeclient.features.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.AudiencePicker
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpRadio
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.CreatedId
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.features.book.apiMessage
import top.ihomy.app.nativeclient.features.book.showToast
import java.time.LocalDate

private data class ScheduleFormState(
    val id: Long? = null,
    val title: String = "",
    val content: String = "",
    val date: String = "",
    val repeat: String = SCHEDULE_REPEAT_NONE,
    val remind: String = SCHEDULE_REMIND_NONE,
    val notifyChannels: List<String> = emptyList(),
    val time: String = "08:00",
    val advanceDays: Int = 3,
    val calendar: String = "solar",
    val lunarYear: Int = 2026,
    val month: Int = 1,
    val day: Int = 1,
    val isLeap: Int = 0,
    val memberIds: List<Long> = emptyList(),
    val planRemindTime: String = "",
    val initialDate: String = "",
)

private data class DialogAudienceState(
    val loaded: Boolean = false,
    val canShare: Boolean = true,
    val selected: List<Long> = emptyList(),
    val families: List<ShareFamily> = emptyList(),
)

private fun blankForm(defaultDate: String, channels: List<String>): ScheduleFormState {
    val today = if (isDateString(defaultDate)) defaultDate else schedToday()
    val parsed = runCatching { LocalDate.parse(today) }.getOrNull() ?: LocalDate.now()
    return ScheduleFormState(
        date = today,
        notifyChannels = normalizeChannels(channels),
        lunarYear = parsed.year,
        month = parsed.monthValue,
        day = parsed.dayOfMonth,
    )
}

private fun fillForm(
    target: ScheduleEditTarget?,
    defaultDate: String,
    channels: List<String>,
): ScheduleFormState {
    val base = blankForm(defaultDate, channels)
    if (target == null) return base
    return when (target.kind) {
        "ANNIVERSARY" -> {
            val record = target.anniversary ?: return base
            base.copy(
                id = record.id,
                title = record.name,
                repeat = if (record.recurring == "MONTHLY") SCHEDULE_REPEAT_MONTHLY else SCHEDULE_REPEAT_YEARLY,
                calendar = record.calendar?.takeIf { it.isNotBlank() } ?: "solar",
                month = record.month?.takeIf { it > 0 } ?: 1,
                day = record.day?.takeIf { it > 0 } ?: 1,
                isLeap = record.isLeap ?: 0,
                remind = if ((record.remindDaysBefore ?: 0) > 0) SCHEDULE_REMIND_ADVANCE else SCHEDULE_REMIND_NONE,
                advanceDays = record.remindDaysBefore?.takeIf { it > 0 } ?: 3,
                time = record.remindTime?.takeIf { it.isNotBlank() }?.let { formatClock(it) } ?: "08:00",
                memberIds = record.memberIds,
            )
        }
        "REMINDER", "TASK" -> {
            val record = target.reminder ?: return base
            val recurring = !record.repeatType.isNullOrBlank() && record.repeatType != "ONCE"
            val yearly = record.repeatType == SCHEDULE_REPEAT_YEARLY
            val lunar = (record.calendar ?: "solar") == "lunar"
            var month = base.month
            var day = base.day
            if (lunar) {
                month = record.lunarMonth?.takeIf { it > 0 } ?: base.month
                day = record.lunarDay?.takeIf { it > 0 } ?: base.day
            } else if ((yearly || record.repeatType == SCHEDULE_REPEAT_MONTHLY) && (record.remindDate?.length ?: 0) >= 10) {
                val rd = record.remindDate.orEmpty()
                month = rd.substring(5, 7).toIntOrNull() ?: month
                day = rd.substring(8, 10).toIntOrNull() ?: day
            }
            base.copy(
                id = record.id,
                title = record.title,
                content = record.content.orEmpty(),
                date = record.remindDate.orEmpty(),
                initialDate = record.remindDate.orEmpty(),
                repeat = if (recurring) record.repeatType.orEmpty() else SCHEDULE_REPEAT_NONE,
                remind = SCHEDULE_REMIND_ON_TIME,
                notifyChannels = normalizeChannels(record.notifyChannels),
                time = record.remindTime?.takeIf { it.isNotBlank() }?.let { formatClock(it) } ?: "08:00",
                calendar = if (lunar) "lunar" else "solar",
                month = month,
                day = day,
                isLeap = record.isLeap ?: 0,
            )
        }
        else -> {
            val record = target.plan ?: return base
            base.copy(
                id = record.id,
                title = record.title,
                content = record.description.orEmpty(),
                date = record.targetDate.orEmpty(),
                initialDate = record.targetDate.orEmpty(),
                calendar = record.calendar?.takeIf { it.isNotBlank() } ?: "solar",
                month = record.lunarMonth?.takeIf { it > 0 } ?: base.month,
                day = record.lunarDay?.takeIf { it > 0 } ?: base.day,
                isLeap = record.isLeap ?: 0,
                repeat = SCHEDULE_REPEAT_NONE,
                remind = SCHEDULE_REMIND_NONE,
                planRemindTime = record.remindTime?.takeIf { it.isNotBlank() }?.let { formatClock(it) } ?: "",
            )
        }
    }
}

private fun isFullLunarState(state: ScheduleFormState): Boolean =
    !(state.repeat == SCHEDULE_REPEAT_YEARLY || state.repeat == SCHEDULE_REPEAT_MONTHLY)

private fun clampDayState(state: ScheduleFormState): ScheduleFormState {
    val max = maxDayFor(state.calendar, state.month, state.repeat == SCHEDULE_REPEAT_MONTHLY)
    return if (state.day > max) state.copy(day = max) else state
}

private fun applyLunar(state: ScheduleFormState, res: CalendarConvertResponse): ScheduleFormState = state.copy(
    lunarYear = res.lunarYear?.takeIf { it > 0 } ?: state.lunarYear,
    month = res.lunarMonth?.takeIf { it > 0 } ?: state.month,
    day = res.lunarDay?.takeIf { it > 0 } ?: state.day,
    isLeap = if ((res.isLeap ?: 0) != 0) 1 else 0,
)

@Composable
private fun hintText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = LocalPalette.current.text2,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        modifier = modifier.padding(top = 4.dp),
    )
}

/** 统一新增/编辑弹窗:1:1 移植 ScheduleDialog.vue,保存按 classify 路由到计划/提醒/纪念日接口。 */
@Composable
internal fun ScheduleDialog(
    item: ScheduleEditTarget?,
    defaultDate: String,
    members: List<MemberItem>,
    onDismiss: () -> Unit,
    onSaved: (ScheduleWriteResult) -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val sessionState by env.session.state.collectAsState()
    val loggedIn = sessionState is SessionState.Authenticated || sessionState is SessionState.MustChangePassword

    var form by remember { mutableStateOf(fillForm(item, defaultDate, loadLastChannels(context))) }
    var saving by remember { mutableStateOf(false) }
    var pendingShare by remember { mutableStateOf<ScheduleWriteResult?>(null) }
    var audience by remember { mutableStateOf(DialogAudienceState()) }
    var contentExpanded by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val isEdit = form.id != null
    val editingKind = item?.kind
    val kind = scheduleClassify(
        hasDate = form.repeat == SCHEDULE_REPEAT_YEARLY || form.repeat == SCHEDULE_REPEAT_MONTHLY || form.date.isNotBlank(),
        repeat = form.repeat,
        remind = form.remind,
    )
    val typeText = scheduleTypeLabel(kind)
    val monthlyDayOnly = form.repeat == SCHEDULE_REPEAT_MONTHLY
    val showMonthDay = form.repeat == SCHEDULE_REPEAT_YEARLY || monthlyDayOnly
    val showDateField = form.calendar == "solar" && !showMonthDay
    val isFullLunar = isFullLunarState(form)
    val showLunarYear = form.calendar == "lunar" && isFullLunar
    val showLunarLeap = form.calendar == "lunar" && !monthlyDayOnly
    val showNotifyChannels = form.remind != SCHEDULE_REMIND_NONE && (kind == "REMINDER" || kind == "TASK")
    val shareable = kind == "ANNIVERSARY" || kind == "REMINDER" || kind == "TASK"

    val repeatOptions = when (editingKind) {
        null -> SCHEDULE_REPEAT_OPTIONS
        "ANNIVERSARY" -> listOf(SCHEDULE_REPEAT_YEARLY, SCHEDULE_REPEAT_MONTHLY)
        "TASK" -> listOf(SCHEDULE_REPEAT_DAILY, SCHEDULE_REPEAT_WEEKLY, SCHEDULE_REPEAT_MONTHLY, SCHEDULE_REPEAT_YEARLY)
        else -> listOf(SCHEDULE_REPEAT_NONE)
    }
    val remindOptions = when (editingKind) {
        null -> if (form.repeat == SCHEDULE_REPEAT_YEARLY || form.repeat == SCHEDULE_REPEAT_MONTHLY) {
            listOf(SCHEDULE_REMIND_NONE, SCHEDULE_REMIND_ON_TIME, SCHEDULE_REMIND_ADVANCE)
        } else {
            listOf(SCHEDULE_REMIND_NONE, SCHEDULE_REMIND_ON_TIME)
        }
        "ANNIVERSARY" -> listOf(SCHEDULE_REMIND_NONE, SCHEDULE_REMIND_ADVANCE)
        "REMINDER", "TASK" -> listOf(SCHEDULE_REMIND_ON_TIME)
        else -> listOf(SCHEDULE_REMIND_NONE)
    }
    val repeatLabels = repeatOptions.map { it to scheduleRepeatText(it, form.calendar) }
    val remindLabels = remindOptions.map { it to scheduleRemindText(it) }
    val lunarYearOptions = remember { (1900..2100).map { it to "$it 年" } }
    val maxDay = maxDayFor(form.calendar, form.month, monthlyDayOnly)
    val dayOptions = (1..maxOf(maxDay, form.day)).map { it to "$it 日" }
    val monthOptions = (1..12).map { it to "$it 月" }
    val advanceOptions = (1..30).map { it to "提前 $it 天" }
    val planReminderHint = if (isEdit && form.planRemindTime.isNotBlank()) {
        "该计划已设置提醒 ${form.planRemindTime}，会继续保留"
    } else ""

    suspend fun convertLunarToSolar(year: Int, month: Int, day: Int, isLeap: Int): String {
        val res = env.api.get<CalendarConvertResponse>(
            "/public/calendar/convert",
            mapOf(
                "year" to year.toString(),
                "month" to month.toString(),
                "day" to day.toString(),
                "leap" to if (isLeap != 0) "1" else "0",
            ),
        )
        return res.date.orEmpty()
    }

    suspend fun hydrateLunarFromDate() {
        try {
            val date = form.date.ifBlank { schedToday() }
            val res = env.api.get<CalendarConvertResponse>("/public/calendar/convert", mapOf("date" to date))
            form = applyLunar(form, res)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 转换失败保留原值,保存时再校验
        }
    }

    suspend fun refreshLunarContext(syncMonth: Boolean) {
        try {
            val res = env.api.get<CalendarConvertResponse>("/public/calendar/convert", mapOf("date" to schedToday()))
            var next = form
            if ((res.lunarYear ?: 0) > 0) next = next.copy(lunarYear = res.lunarYear ?: next.lunarYear)
            if (syncMonth && (res.lunarMonth ?: 0) > 0) next = next.copy(month = res.lunarMonth ?: next.month)
            form = next
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 取不到今天的农历时沿用当前月份锚点
        }
    }

    suspend fun onLunarFieldChange() {
        val current = form
        if (current.calendar != "lunar" || !isFullLunarState(current)) return
        try {
            val date = convertLunarToSolar(current.lunarYear, current.month, current.day, current.isLeap)
            if (date.isNotBlank()) form = form.copy(date = date)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            showToast(context, apiMessage(e))
        }
    }

    suspend fun onCalendarChange(nextCalendar: String) {
        val current = form
        val currentFullLunar = isFullLunarState(current)
        val currentMonthlyDayOnly = current.repeat == SCHEDULE_REPEAT_MONTHLY
        if (nextCalendar == "solar") {
            if (currentFullLunar) {
                try {
                    val date = convertLunarToSolar(current.lunarYear, current.month, current.day, current.isLeap)
                    if (date.isBlank()) throw IllegalStateException("invalid-lunar")
                    form = clampDayState(current.copy(calendar = "solar", date = date))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    form = current.copy(calendar = "lunar")
                    showToast(context, "该日期不存在，请重新选择")
                }
            } else {
                form = clampDayState(current.copy(calendar = "solar"))
            }
            return
        }
        if (currentFullLunar) {
            val base = current.copy(calendar = "lunar", date = current.date.ifBlank { schedToday() })
            form = base
            hydrateLunarFromDate()
        } else {
            form = current.copy(calendar = "lunar")
            refreshLunarContext(syncMonth = currentMonthlyDayOnly)
            if (currentMonthlyDayOnly) form = form.copy(isLeap = 0)
        }
        form = clampDayState(form)
    }

    suspend fun onRepeatChange(nextRepeat: String) {
        var next = form.copy(repeat = nextRepeat)
        if (nextRepeat != SCHEDULE_REPEAT_NONE && nextRepeat != SCHEDULE_REPEAT_YEARLY && next.date.isBlank()) {
            next = next.copy(date = schedToday())
        }
        if (nextRepeat != SCHEDULE_REPEAT_YEARLY && nextRepeat != SCHEDULE_REPEAT_MONTHLY &&
            next.remind == SCHEDULE_REMIND_ADVANCE && editingKind == null
        ) {
            next = next.copy(remind = SCHEDULE_REMIND_NONE)
        }
        if (nextRepeat == SCHEDULE_REPEAT_YEARLY && next.calendar == "solar" && isDateString(next.date)) {
            next = next.copy(
                month = next.date.substring(5, 7).toIntOrNull() ?: next.month,
                day = next.date.substring(8, 10).toIntOrNull() ?: next.day,
            )
        }
        if (nextRepeat == SCHEDULE_REPEAT_MONTHLY && next.calendar == "solar" && isDateString(next.date)) {
            next = next.copy(day = next.date.substring(8, 10).toIntOrNull() ?: next.day)
        }
        next = clampDayState(next)
        form = next
        if (next.calendar == "lunar" && isFullLunarState(next)) {
            onLunarFieldChange()
        }
    }

    fun applyAudienceLoad() {
        scope.launch {
            if (!loggedIn) {
                audience = DialogAudienceState(loaded = true, canShare = true)
                return@launch
            }
            try {
                val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
                var selected = emptyList<Long>()
                var canShare = true
                val id = form.id
                if (item != null && id != null) {
                    val type = if (item.kind == "ANNIVERSARY") "anniversary" else "reminder"
                    val data = env.api.get<AudienceResponse>("/$type/$id/audience")
                    selected = data.selectedFamilyIds
                    canShare = data.canShare
                }
                audience = DialogAudienceState(
                    loaded = true,
                    canShare = canShare,
                    selected = selected,
                    families = defaults.families,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                audience = DialogAudienceState(loaded = true, canShare = false)
            }
        }
    }

    suspend fun saveAudience(saved: ScheduleWriteResult) {
        val savedId = saved.id
        if (savedId == 0L || !audience.loaded || !audience.canShare) return
        if (saved.kind !in listOf("ANNIVERSARY", "REMINDER", "TASK")) return
        if (audience.selected.isEmpty() && !isEdit) return
        val type = if (saved.kind == "ANNIVERSARY") "anniversary" else "reminder"
        val data = env.api.put<AudienceSaveResponse, AudiencePayload>(
            "/$type/$savedId/audience",
            AudiencePayload(audience.selected),
        )
        if (data.targetCount == 0 && audience.selected.isNotEmpty()) {
            showToast(context, "还没有勾选具体家庭，保存后仍然只有自家人能看到。")
        }
    }

    suspend fun saveRecord(): ScheduleWriteResult? {
        val k = kind
        val yearly = form.repeat == SCHEDULE_REPEAT_YEARLY
        val monthly = form.repeat == SCHEDULE_REPEAT_MONTHLY
        val lunar = form.calendar == "lunar"
        val dayOnly = monthlyDayOnly
        val lunarFull = lunar && showLunarYear

        if (form.title.trim().isEmpty()) {
            showToast(context, "请填写标题")
            return null
        }
        if (lunar && (if (dayOnly) form.day <= 0 else (form.month <= 0 || form.day <= 0))) {
            showToast(context, "请选择农历月份与日期")
            return null
        }
        if (form.remind != SCHEDULE_REMIND_NONE && form.time.isBlank()) {
            showToast(context, "请选择提醒时刻")
            return null
        }
        if (form.content.isNotEmpty() && form.content.length > 500) {
            showToast(context, "内容不能超过 500 个字")
            return null
        }

        var resolvedDate = form.date
        if (lunarFull) {
            val current = form
            try {
                resolvedDate = convertLunarToSolar(current.lunarYear, current.month, current.day, current.isLeap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(context, apiMessage(e))
                return null
            }
            if (resolvedDate.isBlank()) {
                showToast(context, "该日期不存在，请重新选择")
                return null
            }
            form = form.copy(date = resolvedDate)
        }
        if (!yearly && !dayOnly && form.repeat != SCHEDULE_REPEAT_NONE && resolvedDate.isBlank()) {
            showToast(context, "请选择日期")
            return null
        }
        if ((k == "REMINDER" || k == "TASK") && !yearly && !dayOnly && resolvedDate.isBlank()) {
            showToast(context, "请选择日期")
            return null
        }
        if (isEdit && form.initialDate.isNotBlank() && form.date.isBlank() && (k == "PLAN" || k == "ITEM")) {
            showToast(context, "编辑时不能清空日期，请选择新的日期")
            return null
        }
        val solarAnchor = if (k == "TASK" && yearly && !lunar) anchorSolar(form.month, form.day) else ""
        val solarMonthlyAnchor = if (k == "TASK" && monthly && !lunar) anchorSolarMonthly(form.day) else ""
        if (k == "TASK" && ((yearly && !lunar && solarAnchor.isEmpty()) || (monthly && !lunar && solarMonthlyAnchor.isEmpty()))) {
            showToast(context, "该日期不存在，请重新选择")
            return null
        }

        var savedId: Long? = form.id
        if (k == "PLAN" || k == "ITEM") {
            val withDate = k == "ITEM"
            val payload = schedulePlanPayload(
                title = form.title.trim(),
                description = form.content,
                targetDate = if (withDate) resolvedDate else null,
                calendar = if (withDate && lunar) "lunar" else "solar",
                lunarMonth = if (withDate && lunar) form.month else null,
                lunarDay = if (withDate && lunar) form.day else null,
                isLeap = if (withDate && lunar) form.isLeap else 0,
            )
            if (form.id != null) {
                env.api.put<CreatedId, JsonObject>("/plan/${form.id}", payload)
            } else {
                savedId = env.api.post<CreatedId, JsonObject>("/plan", payload).id
            }
        } else if (k == "REMINDER" || k == "TASK") {
            val lunarDayOnly = lunar && monthly
            val remindDate = when {
                yearly && !lunar -> solarAnchor
                monthly && !lunar -> solarMonthlyAnchor
                (yearly && lunar) || lunarDayOnly -> form.initialDate.takeIf { it.isNotBlank() } ?: schedToday()
                else -> resolvedDate
            }
            val payload = scheduleReminderPayload(
                title = form.title.trim(),
                content = form.content,
                remindDate = remindDate,
                remindTime = "${form.time}:00",
                repeatType = if (k == "REMINDER") "ONCE" else form.repeat,
                calendar = if (lunar) "lunar" else "solar",
                lunarMonth = if (lunar && !monthly) form.month else null,
                lunarDay = if (lunar) form.day else null,
                isLeap = if (lunar && !monthly) form.isLeap else 0,
                notifyChannels = normalizeChannels(form.notifyChannels),
            )
            if (form.id != null) {
                env.api.put<CreatedId, JsonObject>("/reminder/${form.id}", payload)
            } else {
                savedId = env.api.post<CreatedId, JsonObject>("/reminder", payload).id
            }
            saveLastChannels(context, form.notifyChannels)
        } else {
            val payload = scheduleAnniversaryPayload(
                name = form.title.trim(),
                calendar = form.calendar,
                month = form.month.coerceAtLeast(1),
                day = form.day,
                isLeap = if (lunar && !monthly) form.isLeap else 0,
                memberIds = form.memberIds,
                recurring = if (monthly) 0 else 1,
                repeatType = form.repeat,
                remindDaysBefore = if (form.remind == SCHEDULE_REMIND_ADVANCE) form.advanceDays else 0,
                remindTime = if (form.remind == SCHEDULE_REMIND_ADVANCE) form.time else null,
            )
            if (form.id != null) {
                env.api.put<CreatedId, JsonObject>("/anniversary/${form.id}", payload)
            } else {
                savedId = env.api.post<CreatedId, JsonObject>("/anniversary", payload).id
            }
        }
        return ScheduleWriteResult(k, savedId ?: 0L)
    }

    fun submit() {
        if (saving) return
        scope.launch {
            saving = true
            try {
                val existingPending = pendingShare
                val saved = if (existingPending != null) existingPending else saveRecord()
                if (saved == null) return@launch
                try {
                    saveAudience(saved)
                    pendingShare = null
                    showToast(context, "保存成功")
                    onSaved(saved)
                    onDismiss()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (existingPending == null) onSaved(saved)
                    pendingShare = saved
                    showToast(context, apiMessage(e))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    LaunchedEffect(Unit) {
        pendingShare = null
        val initial = fillForm(item, defaultDate, loadLastChannels(context))
        form = initial
        if (initial.calendar == "lunar") {
            if (isFullLunarState(initial)) hydrateLunarFromDate()
            else refreshLunarContext(syncMonth = initial.repeat == SCHEDULE_REPEAT_MONTHLY)
        }
        applyAudienceLoad()
    }

    EpDialog(
        title = if (isEdit) "编辑日程" else "新增日程",
        onDismiss = { if (!saving) onDismiss() },
        width = 480.dp,
        footer = {
            EpButton(
                text = if (pendingShare != null) "关闭" else "取消",
                onClick = { if (!saving) onDismiss() },
                kind = EpButtonKind.Default,
                enabled = !saving,
                dialog = true,
            )
            EpButton(
                text = if (pendingShare != null) "重试" else "保存",
                onClick = { submit() },
                kind = EpButtonKind.Primary,
                enabled = !saving,
                loading = saving,
                dialog = true,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "将保存为「$typeText」", color = palette.text2, fontSize = 13.sp)
            EpTag(text = typeText)
        }

        val pending = pendingShare
        if (pending != null) {
            val warnShape = RoundedCornerShape(8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(warnShape)
                    .background(palette.warning.copy(alpha = 0.12f), warnShape)
                    .border(1.dp, palette.warning.copy(alpha = 0.35f), warnShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = "!", color = palette.warning, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(text = "内容已保存，但分享没有设置成功", color = palette.text, fontSize = 13.sp)
            }
        } else {
            EpField("标题") {
                EpInput(
                    value = form.title,
                    onValueChange = { form = form.copy(title = it) },
                    placeholder = "如：交物业费、妈妈生日",
                    maxLength = 100,
                )
            }
            EpField("内容") {
                ScheduleContentEditor(
                    value = form.content,
                    onValueChange = { form = form.copy(content = it) },
                    maxLength = 500,
                    placeholder = "补充说明（可选）",
                    onExpandedChange = { contentExpanded = it },
                )
            }
            EpField("历法") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EpRadio(
                        label = "阳历",
                        selected = form.calendar == "solar",
                        enabled = !saving,
                        onClick = {
                            if (form.calendar != "solar") scope.launch { onCalendarChange("solar") }
                        },
                    )
                    EpRadio(
                        label = "农历",
                        selected = form.calendar == "lunar",
                        enabled = !saving,
                        onClick = {
                            if (form.calendar != "lunar") scope.launch { onCalendarChange("lunar") }
                        },
                    )
                }
                hintText("纪念日与循环提醒都适用；选农历后按农历年月日换算公历")
            }

            if (showDateField) {
                EpField("日期") {
                    ScheduleFormFieldButton(
                        value = form.date,
                        placeholder = "选择日期",
                        enabled = !saving,
                        onClick = { showDatePicker = true },
                    )
                    hintText("不选日期会先放进「待安排」")
                }
            }

            if (form.calendar == "solar" && showMonthDay) {
                if (!monthlyDayOnly) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            EpField("月份") {
                                ScheduleSelectField(
                                    value = form.month,
                                    options = monthOptions,
                                    enabled = !saving,
                                    onSelect = { form = clampDayState(form.copy(month = it)) },
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            EpField("日期") {
                                ScheduleSelectField(
                                    value = form.day,
                                    options = dayOptions,
                                    enabled = !saving,
                                    onSelect = { form = form.copy(day = it) },
                                )
                            }
                        }
                    }
                } else {
                    EpField("日期") {
                        ScheduleSelectField(
                            value = form.day,
                            options = dayOptions,
                            enabled = !saving,
                            onSelect = { form = form.copy(day = it) },
                        )
                    }
                }
            }

            if (form.calendar == "lunar") {
                if (showLunarYear) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            EpField("农历年") {
                                ScheduleSelectField(
                                    value = form.lunarYear,
                                    options = lunarYearOptions,
                                    enabled = !saving,
                                    onSelect = {
                                        form = form.copy(lunarYear = it)
                                        scope.launch { onLunarFieldChange() }
                                    },
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            EpField("月份") {
                                ScheduleSelectField(
                                    value = form.month,
                                    options = monthOptions,
                                    enabled = !saving,
                                    onSelect = {
                                        form = clampDayState(form.copy(month = it))
                                        scope.launch { onLunarFieldChange() }
                                    },
                                )
                            }
                        }
                    }
                    EpField("日期") {
                        ScheduleSelectField(
                            value = form.day,
                            options = dayOptions,
                            enabled = !saving,
                            onSelect = {
                                form = form.copy(day = it)
                                scope.launch { onLunarFieldChange() }
                            },
                        )
                    }
                } else if (!monthlyDayOnly) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            EpField("月份") {
                                ScheduleSelectField(
                                    value = form.month,
                                    options = monthOptions,
                                    enabled = !saving,
                                    onSelect = { form = clampDayState(form.copy(month = it)) },
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            EpField("日期") {
                                ScheduleSelectField(
                                    value = form.day,
                                    options = dayOptions,
                                    enabled = !saving,
                                    onSelect = { form = form.copy(day = it) },
                                )
                            }
                        }
                    }
                } else {
                    EpField("日期") {
                        ScheduleSelectField(
                            value = form.day,
                            options = dayOptions,
                            enabled = !saving,
                            onSelect = { form = form.copy(day = it) },
                        )
                    }
                }
                if (showLunarLeap) {
                    EpField("闰月") {
                        IhomySwitch(
                            checked = form.isLeap == 1,
                            enabled = !saving,
                            onCheckedChange = { checked ->
                                form = form.copy(isLeap = if (checked) 1 else 0)
                                scope.launch { onLunarFieldChange() }
                            },
                        )
                    }
                }
                if (showLunarYear && form.date.isNotBlank()) {
                    hintText("对应公历：${form.date}")
                }
            }

            EpField("循环") {
                ScheduleSelectField(
                    value = form.repeat,
                    options = repeatLabels,
                    enabled = !saving,
                    onSelect = { next -> scope.launch { onRepeatChange(next) } },
                )
                if (form.repeat != SCHEDULE_REPEAT_NONE) {
                    hintText(
                        if (form.calendar == "lunar") {
                            "农历每年 / 农历每月按农历日期推算；农历每月按农历日号重复，遇闰月不触发；纪念日与循环提醒都适用"
                        } else {
                            "每天 / 每周 / 每月按所选日期推算"
                        },
                    )
                }
            }

            if (kind == "ANNIVERSARY") {
                EpField("关联成员") {
                    MemberMultiSelect(
                        members = members,
                        selected = form.memberIds,
                        enabled = !saving,
                        onChange = { form = form.copy(memberIds = it) },
                    )
                    hintText("可选择多位成员（不选则为家庭纪念日）")
                }
            }

            EpField("提醒") {
                ScheduleSelectField(
                    value = form.remind,
                    options = remindLabels,
                    enabled = !saving,
                    onSelect = { form = form.copy(remind = it) },
                )
            }

            if (form.remind != SCHEDULE_REMIND_NONE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (form.remind == SCHEDULE_REMIND_ADVANCE) {
                        Column(modifier = Modifier.weight(1f)) {
                            EpField("提前天数") {
                                ScheduleSelectField(
                                    value = form.advanceDays,
                                    options = advanceOptions,
                                    enabled = !saving,
                                    onSelect = { form = form.copy(advanceDays = it) },
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        EpField("提醒时刻") {
                            ScheduleFormFieldButton(
                                value = form.time,
                                placeholder = "选择时间",
                                enabled = !saving,
                                onClick = { showTimePicker = true },
                            )
                        }
                    }
                }
            }

            if (showNotifyChannels) {
                EpField("提醒方式") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScheduleCheckbox(
                            label = "邮箱",
                            checked = "EMAIL" in form.notifyChannels,
                            enabled = !saving,
                            onCheckedChange = { checked ->
                                val next = if (checked) form.notifyChannels + "EMAIL" else form.notifyChannels - "EMAIL"
                                form = form.copy(notifyChannels = normalizeChannels(next))
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        ScheduleCheckbox(
                            label = "App 提醒",
                            checked = "APP" in form.notifyChannels,
                            enabled = !saving,
                            onCheckedChange = { checked ->
                                val next = if (checked) form.notifyChannels + "APP" else form.notifyChannels - "APP"
                                form = form.copy(notifyChannels = normalizeChannels(next))
                            },
                        )
                    }
                    hintText("都不勾选时默认在 App 内提醒；勾选邮箱会发送到你的账号邮箱。")
                }
            }

            if (planReminderHint.isNotBlank()) {
                hintText(planReminderHint, modifier = Modifier.padding(bottom = 8.dp))
            }

            if (shareable && audience.loaded) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp)) {
                    if (audience.canShare) {
                        AudiencePicker(
                            selected = audience.selected,
                            families = audience.families,
                            onToggle = { id ->
                                val next = if (id in audience.selected) audience.selected - id else audience.selected + id
                                audience = audience.copy(selected = next)
                            },
                        )
                    } else {
                        hintText("当前设置下，你不能再把这条内容分享到圈外。")
                    }
                }
            }

            if (isEdit) {
                hintText("类型与提醒方式保存后不可更改，需要变更请删除后重新添加")
            }
        }
    }

    if (showDatePicker) {
        ScheduleDatePickerDialog(
            title = "选择日期",
            value = form.date,
            onDismiss = { showDatePicker = false },
            allowClear = true,
            onConfirm = { picked ->
                form = form.copy(date = picked.orEmpty())
                showDatePicker = false
            },
        )
    }
    if (showTimePicker) {
        ScheduleTimePickerDialog(
            value = form.time,
            onDismiss = { showTimePicker = false },
            onConfirm = { picked ->
                form = form.copy(time = picked)
                showTimePicker = false
            },
        )
    }
}

@Composable
private fun MemberMultiSelect(
    members: List<MemberItem>,
    selected: List<Long>,
    enabled: Boolean,
    onChange: (List<Long>) -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    var expanded by remember { mutableStateOf(false) }
    val selectedNames = members.filter { it.id in selected }.map { it.displayName }
    val label = if (selectedNames.isNotEmpty()) selectedNames.joinToString("、") else ""
    val borderColor = if (palette.isDark) Color(0xFFE8DCC8).copy(alpha = 0.12f) else Color(0xFFE4DDD0)
    val bgColor = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .clip(shape)
                .background(bgColor, shape)
                .border(1.dp, borderColor, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = enabled,
                ) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label.ifBlank { "可选择多位成员（不选则为家庭纪念日）" },
                color = if (label.isNotBlank()) palette.text else palette.text3,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (selected.isNotEmpty()) {
                Text(
                    text = "✕",
                    color = palette.text3,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = enabled,
                        ) { onChange(emptyList()) },
                )
            }
            Text(text = "▾", color = palette.text3, fontSize = 12.sp)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 300.dp),
            containerColor = if (palette.isDark) palette.card else Color(0xFFFCF8F0),
        ) {
            if (members.isEmpty()) {
                DropdownMenuItem(text = { Text("暂无可选成员", color = palette.text3, fontSize = 13.sp) }, onClick = { expanded = false })
            }
            members.forEach { member ->
                val checked = member.id in selected
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val boxShape = RoundedCornerShape(4.dp)
                            Box(
                                modifier = Modifier
                                    .width(15.dp)
                                    .height(15.dp)
                                    .clip(boxShape)
                                    .background(if (checked) palette.brand else Color.Transparent, boxShape)
                                    .border(1.dp, if (checked) palette.brand else palette.text2.copy(alpha = 0.5f), boxShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checked) Text("✓", color = palette.brandText, fontSize = 10.sp, lineHeight = 10.sp)
                            }
                            Text(text = member.displayName, color = palette.text, fontSize = 14.sp)
                        }
                    },
                    onClick = {
                        val next = if (member.id in selected) selected - member.id else selected + member.id
                        onChange(next)
                    },
                )
            }
        }
    }
}
