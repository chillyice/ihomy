package top.ihomy.app.nativeclient.features.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LocalPalette
import kotlin.math.max
import kotlin.math.min

@Composable
private fun FormHint(text: String, accent: Boolean = false) {
    val palette = LocalPalette.current
    Text(
        text = text,
        color = if (accent) palette.accent else palette.text2,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    )
}

private fun numericFilter(input: String, decimal: Boolean, digitsOnly: Boolean = false): String =
    input.filter { ch -> ch.isDigit() || (decimal && ch == '.') || (!digitsOnly && !decimal && ch == '-') }

// ==================== 贷款编辑弹窗 ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanEditorDialog(
    canBind: Boolean,
    initial: LoanView?,
    groupNames: List<String>,
    accounts: List<BookAccount>,
    onDismiss: () -> Unit,
    onSaved: (newId: Long) -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    val loan = initial?.takeIf { !it.isGroup }?.originalLoan
    var name by remember(initial?.key) { mutableStateOf(loan?.name ?: "") }
    var contractNo by remember(initial?.key) { mutableStateOf(loan?.contractNo ?: "") }
    var channel by remember(initial?.key) { mutableStateOf(loan?.channel ?: "COMMERCIAL") }
    var method by remember(initial?.key) { mutableStateOf(loan?.method ?: REPAY_METHOD_EQUAL_INSTALLMENT) }
    var amountWan by remember(initial?.key) {
        mutableStateOf(if (loan != null) loanAmountWanText(loan.amount) else "100")
    }
    var years by remember(initial?.key) {
        mutableStateOf(if (loan != null) loanYearsText(loan.months) else "30")
    }
    var rate by remember(initial?.key) {
        mutableStateOf(if (loan != null) loanNumText(loan.rate) else "3.1")
    }
    var accountId by remember(initial?.key) { mutableStateOf(loan?.accountId) }
    var groupName by remember(initial?.key) { mutableStateOf(loan?.groupName ?: "") }
    var loanDate by remember(initial?.key) { mutableStateOf(loan?.loanDate?.take(10) ?: "") }
    var firstPayDate by remember(initial?.key) { mutableStateOf(loan?.firstPayDate?.take(10) ?: "") }
    var firstPayment by remember(initial?.key) {
        mutableStateOf(loan?.firstPayment?.let { loanNumText(it) } ?: "")
    }
    var note by remember(initial?.key) { mutableStateOf(loan?.note ?: "") }
    val events = remember(initial?.key) { loan?.events ?: emptyList() }
    var saving by remember { mutableStateOf(false) }

    val showAccount = canBind && (accountId != null || accounts.isNotEmpty())
    val previewDays = loanDaysBetween(loanDate, firstPayDate).toInt().takeIf { it > 0 } ?: 0
    val previewPayment = remember(amountWan, years, method, rate, previewDays) {
        val a = amountWan.toDoubleOrNull() ?: 0.0
        val y = years.toIntOrNull() ?: 0
        if (previewDays <= 0 || a <= 0 || y <= 0) {
            0.0
        } else {
            firstPaymentPreview(
                amount = a * 10000.0,
                months = y * 12,
                method = method,
                rate = rate.toDoubleOrNull() ?: 0.0,
                firstDays = previewDays,
            )
        }
    }

    val save: () -> Unit = save@{
        if (saving) return@save
        if (name.trim().isEmpty()) {
            showToast(context, "请填写贷款名称")
            return@save
        }
        saving = true
        val payload = loanEditorPayload(
            name = name,
            contractNo = contractNo,
            channel = channel,
            method = method,
            amountWan = amountWan.toDoubleOrNull() ?: 0.0,
            years = years.toIntOrNull() ?: 0,
            rate = rate.toDoubleOrNull() ?: 0.0,
            accountId = accountId,
            groupName = groupName,
            loanDate = loanDate.takeIf { it.isNotBlank() },
            firstPayDate = firstPayDate.takeIf { it.isNotBlank() },
            firstPayment = firstPayment.toDoubleOrNull(),
            note = note,
            events = events,
        )
        scope.launch {
            try {
                var newId = 0L
                if (loan != null) {
                    env.api.put<Unit, JsonObject>("/loan/${loan.id}", payload)
                } else {
                    newId = env.api.post<Long, JsonObject>("/loan", payload)
                }
                showToast(context, "已保存")
                onSaved(newId)
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = if (loan != null) "编辑贷款" else "新增贷款",
        onDismiss = onDismiss,
        width = 480.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, dialog = true)
            EpButton(text = "保存", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        EpField("贷款名称") {
            EpInput(value = name, onValueChange = { name = it }, placeholder = "如：建行房贷", maxLength = 60)
        }
        EpField("贷款合同编号（选填）") {
            EpInput(
                value = contractNo,
                onValueChange = { contractNo = it },
                placeholder = "照合同填写，如：HT20260101001",
                maxLength = 100,
                clearable = true,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EpField("资金渠道") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("COMMERCIAL", "FUND", "OTHER").forEach { c ->
                            ChoiceChip(text = loanChannelLabel(c), selected = channel == c, onClick = { channel = c })
                        }
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                EpField("还款方式") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(REPAY_METHOD_EQUAL_INSTALLMENT, REPAY_METHOD_EQUAL_PRINCIPAL).forEach { m ->
                            ChoiceChip(text = loanMethodLabel(m), selected = method == m, onClick = { method = m })
                        }
                    }
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EpField("贷款本金$LOAN_WAN_UNIT") {
                    EpInput(
                        value = amountWan,
                        onValueChange = { amountWan = numericFilter(it, decimal = true) },
                        keyboardType = KeyboardType.Decimal,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                EpField("贷款期限$LOAN_YEAR_UNIT") {
                    EpInput(
                        value = years,
                        onValueChange = { years = numericFilter(it, decimal = false, digitsOnly = true) },
                        keyboardType = KeyboardType.Number,
                    )
                }
            }
        }
        EpField("初始年利率$LOAN_PERCENT_UNIT") {
            EpInput(
                value = rate,
                onValueChange = { rate = numericFilter(it, decimal = true) },
                keyboardType = KeyboardType.Decimal,
            )
        }
        if (showAccount) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                Text(text = "还款账户", color = palette.text, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(
                        text = "不绑定账户（不自动记账）",
                        selected = accountId == null,
                        onClick = { accountId = null },
                    )
                    accounts.forEach { a ->
                        ChoiceChip(text = a.name, selected = accountId == a.id, onClick = { accountId = a.id })
                    }
                }
                FormHint("绑定后，已到期期次会自动补记成该账户的支出；中途换账户请在下方事件时间轴点「换账户」")
            }
        }
        EpField("贷款组（选填）") {
            Column {
                EpInput(
                    value = groupName,
                    onValueChange = { groupName = it },
                    placeholder = "如：组合贷",
                    maxLength = 50,
                )
                FormHint("两笔贷款填同一个组名即可看合计：列表里点组名看两笔合计，点单笔看单独流水")
                if (groupNames.isNotEmpty()) {
                    FormHint("已有组：${groupNames.joinToString("、")}")
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EpField("放款日（选填）") {
                    BookDateField(
                        value = loanDate,
                        onChange = { loanDate = it },
                        placeholder = "请选择日期",
                        optional = true,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                EpField("首期还款日（选填）") {
                    BookDateField(
                        value = firstPayDate,
                        onChange = { firstPayDate = it },
                        placeholder = "请选择日期",
                        optional = true,
                        minIso = loanDate.takeIf { it.isNotBlank() },
                    )
                }
            }
        }
        EpField("首期还款额$LOAN_YUAN_UNIT") {
            Column {
                EpInput(
                    value = firstPayment,
                    onValueChange = { firstPayment = numericFilter(it, decimal = true) },
                    keyboardType = KeyboardType.Decimal,
                )
                if (previewDays > 0) {
                    FormHint(
                        if (previewPayment > 0) {
                            "首期按 $previewDays 天计息，参考首期还款额 ${money(previewPayment)} 元，以账单为准"
                        } else {
                            "首期按 $previewDays 天计息（先填本金、期限与利率可看参考还款额）"
                        },
                    )
                } else {
                    FormHint("选填；照账单填写，留空按整月口径推算")
                }
            }
        }
        EpField("备注") {
            EpInput(value = note, onValueChange = { note = it }, maxLength = 200)
        }
    }
}

// ==================== 贷款事件弹窗 ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoanEventDialog(
    type: String,
    editing: LoanViewEvent?,
    target: LoanView,
    presetPeriod: Int?,
    accounts: List<BookAccount>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    val loan = target.originalLoan
    val editingEvent = editing?.event
    val editingId = editingEvent?.id ?: 0L
    val maxPeriod = max(1, target.months)
    val paid = target.paidPeriods
    val initialPeriod = when {
        presetPeriod != null && presetPeriod > 0 -> presetPeriod
        editingEvent != null -> editingEvent.effectivePeriod
        else -> max(1, min(if (paid > 0) paid else 1, maxPeriod))
    }.coerceIn(1, maxPeriod)

    var triggerDate by remember(type, editingEvent?.id, presetPeriod) {
        mutableStateOf(
            when {
                presetPeriod != null && presetPeriod > 0 -> periodDate(target.firstPayDate, initialPeriod)
                editingEvent != null -> editingEvent.triggerDate ?: ""
                else -> ""
            },
        )
    }
    var periodText by remember(type, editingEvent?.id, presetPeriod) { mutableStateOf(initialPeriod.toString()) }
    var rate by remember(type, editingEvent?.id, presetPeriod) {
        mutableStateOf(editingEvent?.rate?.let { loanNumText(it) } ?: loanNumText(target.rate))
    }
    var amount by remember(type, editingEvent?.id, presetPeriod) {
        mutableStateOf(editingEvent?.amount?.let { loanNumText(it) } ?: "100000")
    }
    var strategy by remember(type, editingEvent?.id, presetPeriod) {
        mutableStateOf(editingEvent?.strategy?.takeIf { it.isNotBlank() } ?: PREPAY_STRATEGY_SHORTEN)
    }
    var accountId by remember(type, editingEvent?.id, presetPeriod) {
        mutableStateOf(
            if (type != LOAN_EVENT_ACCOUNT_CHANGE) {
                null
            } else if (editingEvent != null) {
                editingEvent.accountId
            } else {
                loan?.let { loanAccountOfPeriod(it, initialPeriod) }
            },
        )
    }
    var note by remember(type, editingEvent?.id, presetPeriod) { mutableStateOf(editingEvent?.note ?: "") }
    var saving by remember { mutableStateOf(false) }

    val bindingInitial = type == LOAN_EVENT_ACCOUNT_CHANGE && target.accountId == null && editingId == 0L
    val dialogTitle = when {
        bindingInitial -> "绑定还款账户"
        type == LOAN_EVENT_ACCOUNT_CHANGE -> "换账户"
        type == LOAN_EVENT_RATE_CHANGE -> "调整利率"
        else -> "提前还款"
    }
    val periodHint = if (type == LOAN_EVENT_ACCOUNT_CHANGE) {
        "第 N 期还款之后生效：从第 N+1 期起月供记到新账户；账户留空表示不再自动记账"
    } else {
        "在第 N 期还款之后生效：利率自下一期起按新利率计息，提前还款在该期还完后扣减本金"
    }

    val prepayExtra: Pair<Int, Double>? = remember(type, target.key, loan?.events, editingId, triggerDate, amount, strategy, periodText) {
        if (type != LOAN_EVENT_PREPAY || target.firstPayDate.isNullOrBlank() || triggerDate.isBlank() || loan == null) {
            return@remember null
        }
        val amt = amount.toDoubleOrNull()
        if (amt == null || amt <= 0) return@remember null
        val period = (periodText.toIntOrNull() ?: 1).coerceIn(1, maxPeriod)
        val baseEvents = target.events.filter { editingId == 0L || it.id != editingId }
        val testEvents = baseEvents + LoanEvent(
            type = LOAN_EVENT_PREPAY,
            effectivePeriod = period,
            triggerDate = triggerDate,
            amount = amt,
            strategy = strategy,
        )
        val led = loanLedger(loanEngineInput(loan.copy(events = testEvents)))
        if (!led.valid) return@remember null
        val row = led.rows.getOrNull(period - 1)
        if (row != null && row.prepayInterest > 0) row.prepayDays to row.prepayInterest else null
    }

    val onTriggerPicked: (String) -> Unit = onTriggerPicked@{ date ->
        triggerDate = date
        if (date.isBlank()) return@onTriggerPicked
        val first = target.firstPayDate
        if (first.isNullOrBlank()) {
            triggerDate = ""
            showToast(context, "这笔贷款还没填首期还款日，无法从触发时间推算生效期次")
            return@onTriggerPicked
        }
        val picked = parseDate(date) ?: return@onTriggerPicked
        val derived = periodsPaid(first, picked).coerceIn(1, maxPeriod)
        periodText = derived.toString()
    }

    val save: () -> Unit = save@{
        if (saving || loan == null) return@save
        val amt = amount.toDoubleOrNull()
        if (type == LOAN_EVENT_PREPAY && (amt == null || amt <= 0)) {
            showToast(context, "事件内容无效（利率范围或还款金额），请核对后重填")
            return@save
        }
        val period = (periodText.toIntOrNull() ?: 1).coerceIn(1, maxPeriod)
        val fresh = LoanEvent(
            id = editingId,
            type = type,
            effectivePeriod = period,
            triggerDate = triggerDate.takeIf { it.isNotBlank() },
            rate = if (type == LOAN_EVENT_RATE_CHANGE) rate.toDoubleOrNull() ?: 0.0 else null,
            amount = if (type == LOAN_EVENT_PREPAY) amt else null,
            strategy = if (type == LOAN_EVENT_PREPAY) strategy else null,
            accountId = if (type == LOAN_EVENT_ACCOUNT_CHANGE) accountId else null,
            note = note.takeIf { it.isNotBlank() },
        )
        val nextEvents = (target.events.filter { editingId == 0L || it.id != editingId } + fresh)
            .sortedBy { it.effectivePeriod }
        saving = true
        scope.launch {
            try {
                env.api.put<Unit, JsonObject>("/loan/${loan.id}", loanPayload(loan, nextEvents))
                showToast(context, "已保存")
                onSaved()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = dialogTitle,
        onDismiss = onDismiss,
        width = 420.dp,
        footer = {
            EpButton(text = "取消", onClick = onDismiss, dialog = true)
            EpButton(text = "保存", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        EpField("触发时间（选填）") {
            Column {
                BookDateField(
                    value = triggerDate,
                    onChange = onTriggerPicked,
                    placeholder = "请选择日期",
                    optional = true,
                )
                FormHint("填写后自动推算生效期次；也可以不填，直接在下方自己填生效期次")
                if (prepayExtra != null) {
                    FormHint(
                        "提前还款另按 ${prepayExtra.first} 天计息 ${money(prepayExtra.second)} 元（上次还款日到还款日，基数=本次还款金额）",
                        accent = true,
                    )
                }
            }
        }
        EpField("生效期次") {
            Column {
                EpInput(
                    value = periodText,
                    onValueChange = { next ->
                        val filtered = next.filter { it.isDigit() }
                        periodText = filtered
                        if (triggerDate.isNotBlank()) triggerDate = ""
                    },
                    keyboardType = KeyboardType.Number,
                )
                FormHint(periodHint)
            }
        }
        if (type == LOAN_EVENT_RATE_CHANGE) {
            EpField("调整后年利率$LOAN_PERCENT_UNIT") {
                EpInput(
                    value = rate,
                    onValueChange = { rate = numericFilter(it, decimal = true) },
                    keyboardType = KeyboardType.Decimal,
                )
            }
        } else if (type == LOAN_EVENT_ACCOUNT_CHANGE) {
            EpField("还款账户") {
                Column {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(text = "未绑定账户", selected = accountId == null, onClick = { accountId = null })
                        accounts.forEach { a ->
                            ChoiceChip(text = a.name, selected = accountId == a.id, onClick = { accountId = a.id })
                        }
                    }
                    FormHint(
                        if (bindingInitial) {
                            "这笔贷款还没有还款账户：生效期次填 1 表示从第 1 期起生效（保存后即成为初始还款账户）；填更高期次表示第 N 期还款后再改扣新账户。"
                        } else {
                            "换账户后第 N+1 期起改扣新账户，这段时间已记进记账本的月供也会一起迁到新账户（手动改过账户的流水保留你的选择）"
                        },
                    )
                }
            }
        } else {
            EpField("提前还款金额$LOAN_YUAN_UNIT") {
                EpInput(
                    value = amount,
                    onValueChange = { amount = numericFilter(it, decimal = true) },
                    keyboardType = KeyboardType.Decimal,
                )
            }
            EpField("处理方式") {
                Column {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(
                            text = loanPrepayStrategyLabel(PREPAY_STRATEGY_SHORTEN),
                            selected = strategy == PREPAY_STRATEGY_SHORTEN,
                            onClick = { strategy = PREPAY_STRATEGY_SHORTEN },
                        )
                        ChoiceChip(
                            text = loanPrepayStrategyLabel(PREPAY_STRATEGY_REDUCE),
                            selected = strategy == PREPAY_STRATEGY_REDUCE,
                            onClick = { strategy = PREPAY_STRATEGY_REDUCE },
                        )
                    }
                    FormHint("缩短年限 = 月供不变提前结清；减少月供 = 期限不变降低月供")
                }
            }
        }
        EpField("备注") {
            EpInput(value = note, onValueChange = { note = it }, maxLength = 100)
        }
    }
}
