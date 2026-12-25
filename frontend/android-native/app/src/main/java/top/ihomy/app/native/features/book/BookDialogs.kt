package top.ihomy.app.nativeclient.features.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalPalette

// ==================== 记账弹窗(新增/编辑) ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookRecordEditorDialog(
    record: BookRecord?,
    accounts: List<BookAccount>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    prefill: BookRecord? = null,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val base = record ?: prefill

    var type by remember(record, prefill) { mutableStateOf(base?.type ?: "EXPENSE") }
    var amount by remember(record, prefill) {
        mutableStateOf(if (base != null && base.amount > 0.0) plainNumberText(base.amount) else "")
    }
    var recordDate by remember(record, prefill) {
        mutableStateOf(base?.recordDate?.take(10)?.takeIf { it.isNotBlank() } ?: todayStr())
    }
    var accountId by remember(record, prefill) { mutableStateOf(base?.accountId) }
    var fromAccountId by remember(record, prefill) { mutableStateOf(base?.fromAccountId) }
    var toAccountId by remember(record, prefill) { mutableStateOf(base?.toAccountId) }
    var category by remember(record, prefill) { mutableStateOf(base?.category?.takeIf { it.isNotBlank() } ?: "其他") }
    var remark by remember(record, prefill) { mutableStateOf(base?.remark ?: "") }
    var saving by remember { mutableStateOf(false) }

    val save: () -> Unit = save@{
        if (saving) return@save
        val amt = amount.trim().toDoubleOrNull()
        if (amt == null || amt <= 0.0) {
            showToast(context, "请填写金额")
            return@save
        }
        if (parseDate(recordDate.trim()) == null) {
            showToast(context, "请按 YYYY-MM-DD 填写日期")
            return@save
        }
        if (type == "TRANSFER" && fromAccountId == null && toAccountId == null) {
            showToast(context, "转账请至少选择转出或转入账户")
            return@save
        }
        val isTransfer = type == "TRANSFER"
        val payload = jsonObjectOf {
            put("type", jsonString(type))
            put("amount", JsonPrimitive(amt))
            put("category", jsonString(category.trim().ifEmpty { "其他" }))
            put("remark", jsonString(remark.trim()))
            put("recordDate", jsonString(recordDate.trim().take(10)))
            putNullable(this, "accountId", if (isTransfer) JsonNull else jsonLong(accountId))
            putNullable(this, "fromAccountId", if (isTransfer) jsonLong(fromAccountId) else JsonNull)
            putNullable(this, "toAccountId", if (isTransfer) jsonLong(toAccountId) else JsonNull)
        }
        scope.launch {
            saving = true
            try {
                if (record != null) {
                    env.api.put<Unit, JsonObject>("/book/${record.id}", payload)
                } else {
                    env.api.post<Unit, JsonObject>("/book", payload)
                }
                showToast(context, "保存成功")
                onSaved()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = if (record != null) "编辑账目" else "记一笔",
        onDismiss = { if (!saving) onDismiss() },
        width = 420.dp,
        footer = {
            EpButton("取消", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true, enabled = !saving)
            EpButton("保存", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        EpField("类型") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("EXPENSE" to "支出", "INCOME" to "收入", "TRANSFER" to "转账").forEach { (value, label) ->
                    ChoiceChip(text = label, selected = type == value, onClick = { type = value })
                }
            }
        }
        EpField("金额") {
            EpInput(
                value = amount,
                onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' } },
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
        }
        EpField("日期") {
            BookDateField(value = recordDate, onChange = { recordDate = it })
        }
        if (type != "TRANSFER") {
            EpField("账户") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(text = "不挂账户", selected = accountId == null, onClick = { accountId = null })
                    accounts.forEach { a ->
                        ChoiceChip(
                            text = a.name,
                            selected = accountId == a.id,
                            onClick = { accountId = a.id },
                        )
                    }
                }
            }
        } else {
            EpField("转出账户") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(text = "账户外", selected = fromAccountId == null, onClick = { fromAccountId = null })
                    accounts.forEach { a ->
                        ChoiceChip(
                            text = a.name,
                            selected = fromAccountId == a.id,
                            onClick = { fromAccountId = a.id },
                        )
                    }
                }
            }
            EpField("转入账户") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(text = "账户外", selected = toAccountId == null, onClick = { toAccountId = null })
                    accounts.forEach { a ->
                        ChoiceChip(
                            text = a.name,
                            selected = toAccountId == a.id,
                            onClick = { toAccountId = a.id },
                        )
                    }
                }
            }
        }
        EpField("分类") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BOOK_CATEGORIES.forEach { c ->
                        ChoiceChip(
                            text = c,
                            selected = category == c,
                            onClick = { category = c },
                        )
                    }
                }
                EpInput(
                    value = category,
                    onValueChange = { category = it },
                    placeholder = "选择或输入",
                    maxLength = 30,
                )
            }
        }
        EpField("备注") {
            EpInput(
                value = remark,
                onValueChange = { remark = it },
                placeholder = "如：周末买菜（可选）",
                maxLength = 200,
            )
        }
    }
}

// ==================== 账户管理 ====================

@Composable
internal fun AccountManagerDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var rows by remember { mutableStateOf<List<BookAccount>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadTick by remember { mutableIntStateOf(0) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BookAccount?>(null) }
    var deleteTarget by remember { mutableStateOf<BookAccount?>(null) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(loadTick) {
        loading = true
        error = null
        try {
            rows = env.api.get<List<BookAccount>>("/book/accounts")
        } catch (e: Throwable) {
            error = apiMessage(e)
        } finally {
            loading = false
        }
    }

    if (editorOpen) {
        AccountEditorDialog(
            account = editing,
            onDismiss = { editorOpen = false },
            onSaved = {
                editorOpen = false
                loadTick++
                onChanged()
            },
        )
        return
    }

    EpDialog(
        title = "账户管理",
        onDismiss = onDismiss,
        width = 620.dp,
        footer = {
            EpButton("关闭", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = "共 ${rows.size} 个账户", color = palette.text2, fontSize = 12.sp)
            EpButton(
                "新增账户",
                onClick = {
                    editing = null
                    editorOpen = true
                },
                small = true,
                kind = EpButtonKind.Primary,
            )
        }
        when {
            loading -> LoadingState()
            error != null -> ErrorState(message = error ?: "加载失败", onRetry = { loadTick++ })
            rows.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BookEmptyText("还没有账户，先建一个吧")
                EpButton(
                    "新建第一个账户",
                    onClick = {
                        editing = null
                        editorOpen = true
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            }
            else -> Column(modifier = Modifier.fillMaxWidth()) {
                rows.forEachIndexed { index, a ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = a.name,
                                        color = palette.text,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    EpTag(text = accountTypeLabel(a.accountType), kind = EpTagKind.Default, plain = true)
                                }
                                val meta = listOfNotNull(
                                    a.institution?.takeIf { it.isNotBlank() },
                                    a.cardTail?.takeIf { it.isNotBlank() }?.let { "尾号 $it" },
                                ).joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = meta,
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                Text(
                                    text = "期初 ¥${money(a.initialBalance)} · 当前 ¥${money(a.balance)}",
                                    color = if (a.balance < 0) palette.danger else palette.text3,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                BookRowIconButton(
                                    glyph = EpGlyph.Edit,
                                    contentDescription = "编辑",
                                    onClick = {
                                        editing = a
                                        editorOpen = true
                                    },
                                )
                                BookRowIconButton(
                                    glyph = EpGlyph.Delete,
                                    contentDescription = "删除",
                                    onClick = { deleteTarget = a },
                                    tint = palette.danger,
                                )
                            }
                        }
                    }
                    if (index != rows.lastIndex) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(1.dp)
                                .background(palette.border.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除账户「${target.name}」吗？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = {
                scope.launch {
                    deleting = true
                    try {
                        env.api.delete<Unit>("/book/accounts/${target.id}")
                        showToast(context, "已删除")
                        deleteTarget = null
                        loadTick++
                        onChanged()
                    } catch (e: Throwable) {
                        showToast(context, apiMessage(e))
                    } finally {
                        deleting = false
                    }
                }
            },
            busy = deleting,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountEditorDialog(
    account: BookAccount?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var name by remember(account) { mutableStateOf(account?.name ?: "") }
    var accountType by remember(account) { mutableStateOf(account?.accountType?.takeIf { it.isNotBlank() } ?: "BANK") }
    var institution by remember(account) { mutableStateOf(account?.institution ?: "") }
    var cardTail by remember(account) { mutableStateOf(account?.cardTail ?: "") }
    var initialBalance by remember(account) {
        mutableStateOf(plainNumberText(account?.initialBalance ?: 0.0))
    }
    var note by remember(account) { mutableStateOf(account?.note ?: "") }
    var saving by remember { mutableStateOf(false) }

    val save: () -> Unit = save@{
        if (saving) return@save
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            showToast(context, "请填写账户名称")
            return@save
        }
        val balance = initialBalance.trim().ifEmpty { "0" }.toDoubleOrNull()
        if (balance == null || !balance.isFinite()) {
            showToast(context, "请填写正确的期初余额")
            return@save
        }
        val payload = jsonObjectOf {
            put("name", jsonString(trimmed))
            put("accountType", jsonString(accountType))
            putNullable(this, "institution", institution.trim().ifEmpty { null }?.let { jsonString(it) })
            putNullable(this, "cardTail", cardTail.trim().ifEmpty { null }?.let { jsonString(it) })
            put("initialBalance", JsonPrimitive(balance))
            putNullable(this, "note", note.trim().ifEmpty { null }?.let { jsonString(it) })
        }
        scope.launch {
            saving = true
            try {
                if (account != null) {
                    env.api.put<Unit, JsonObject>("/book/accounts/${account.id}", payload)
                } else {
                    env.api.post<Unit, JsonObject>("/book/accounts", payload)
                }
                showToast(context, "保存成功")
                onSaved()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = if (account != null) "编辑账户" else "新增账户",
        onDismiss = { if (!saving) onDismiss() },
        width = 460.dp,
        footer = {
            EpButton("取消", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true, enabled = !saving)
            EpButton("保存", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        EpField("账户名称") {
            EpInput(
                value = name,
                onValueChange = { name = it },
                placeholder = "如：招行工资卡",
                maxLength = 50,
            )
        }
        EpField("类型") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ACCOUNT_TYPES.forEach { tp ->
                    ChoiceChip(
                        text = accountTypeLabel(tp),
                        selected = accountType == tp,
                        onClick = { accountType = tp },
                    )
                }
            }
        }
        EpField("卡号尾号") {
            EpInput(
                value = cardTail,
                onValueChange = { cardTail = it },
                placeholder = "后四位（可选）",
                maxLength = 10,
            )
        }
        EpField("开户行/平台") {
            EpInput(
                value = institution,
                onValueChange = { institution = it },
                placeholder = "如：招商银行（可选）",
                maxLength = 60,
            )
        }
        EpField("期初余额") {
            EpInput(
                value = initialBalance,
                onValueChange = { initialBalance = it.filter { ch -> ch.isDigit() || ch == '.' || ch == '-' } },
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
        }
        EpField("备注") {
            EpInput(
                value = note,
                onValueChange = { note = it },
                placeholder = "如：家庭日常开销（可选）",
                maxLength = 200,
            )
        }
        Text(
            text = "当前余额由期初余额与全部流水实时计算，删除仍有流水的账户会被拒绝。",
            color = palette.text3,
            fontSize = 11.sp,
        )
    }
}

// ==================== 预算管理 ====================

@Composable
internal fun BudgetManagerDialog(
    month: String,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var rows by remember { mutableStateOf<List<BookBudgetItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadTick by remember { mutableIntStateOf(0) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BookBudgetItem?>(null) }
    var deleteTarget by remember { mutableStateOf<BookBudgetItem?>(null) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(loadTick) {
        loading = true
        error = null
        try {
            // 不带 month:管理弹窗只关心额度本身
            val data = env.api.get<BookBudgetData>("/book/budget")
            rows = data.items
        } catch (e: Throwable) {
            error = apiMessage(e)
        } finally {
            loading = false
        }
    }

    if (editorOpen) {
        BudgetEditorDialog(
            item = editing,
            onDismiss = { editorOpen = false },
            onSaved = {
                editorOpen = false
                loadTick++
                onChanged()
            },
        )
        return
    }

    EpDialog(
        title = "预算管理",
        onDismiss = onDismiss,
        width = 560.dp,
        footer = {
            EpButton("关闭", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = "共 ${rows.size} 个分类", color = palette.text2, fontSize = 12.sp)
            EpButton(
                "新增预算",
                onClick = {
                    editing = null
                    editorOpen = true
                },
                small = true,
                kind = EpButtonKind.Primary,
            )
        }
        when {
            loading -> LoadingState()
            error != null -> ErrorState(message = error ?: "加载失败", onRetry = { loadTick++ })
            rows.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BookEmptyText("还没有预算，设置后可按分类看花费进度")
                EpButton(
                    "设置第一个预算",
                    onClick = {
                        editing = null
                        editorOpen = true
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            }
            else -> Column(modifier = Modifier.fillMaxWidth()) {
                rows.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = item.category,
                                    color = palette.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "¥${money(item.amount)}/月",
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                )
                            }
                            if (!item.note.isNullOrBlank()) {
                                Text(
                                    text = item.note ?: "",
                                    color = palette.text3,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            BookRowIconButton(
                                glyph = EpGlyph.Edit,
                                contentDescription = "编辑",
                                onClick = {
                                    editing = item
                                    editorOpen = true
                                },
                            )
                            BookRowIconButton(
                                glyph = EpGlyph.Delete,
                                contentDescription = "删除",
                                onClick = { deleteTarget = item },
                                tint = palette.danger,
                            )
                        }
                    }
                    if (index != rows.lastIndex) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(1.dp)
                                .background(palette.border.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除「${target.category}」的预算吗？",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = {
                scope.launch {
                    deleting = true
                    try {
                        env.api.delete<Unit>("/book/budget/${target.id}")
                        showToast(context, "已删除")
                        deleteTarget = null
                        loadTick++
                        onChanged()
                    } catch (e: Throwable) {
                        showToast(context, apiMessage(e))
                    } finally {
                        deleting = false
                    }
                }
            },
            busy = deleting,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetEditorDialog(
    item: BookBudgetItem?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var category by remember(item) { mutableStateOf(item?.category ?: "") }
    var amount by remember(item) {
        mutableStateOf(if (item != null) plainNumberText(item.amount) else "")
    }
    var note by remember(item) { mutableStateOf(item?.note ?: "") }
    var saving by remember { mutableStateOf(false) }

    val save: () -> Unit = save@{
        if (saving) return@save
        val cat = category.trim()
        if (cat.isEmpty()) {
            showToast(context, "请选择支出分类")
            return@save
        }
        val amt = amount.trim().toDoubleOrNull()
        if (amt == null || amt <= 0.0) {
            showToast(context, "请填写预算金额")
            return@save
        }
        val payload = jsonObjectOf {
            put("category", jsonString(cat))
            put("amount", JsonPrimitive(amt))
            putNullable(this, "note", note.trim().ifEmpty { null }?.let { jsonString(it) })
        }
        scope.launch {
            saving = true
            try {
                if (item != null) {
                    env.api.put<Unit, JsonObject>("/book/budget/${item.id}", payload)
                } else {
                    env.api.post<Unit, JsonObject>("/book/budget", payload)
                }
                showToast(context, "保存成功")
                onSaved()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = if (item != null) "编辑预算" else "新增预算",
        onDismiss = { if (!saving) onDismiss() },
        width = 420.dp,
        footer = {
            EpButton("取消", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true, enabled = !saving)
            EpButton("保存", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        EpField("支出分类") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BOOK_CATEGORIES.forEach { c ->
                        ChoiceChip(
                            text = c,
                            selected = category == c,
                            onClick = { category = c },
                        )
                    }
                }
                EpInput(
                    value = category,
                    onValueChange = { category = it },
                    placeholder = "选择或输入分类",
                    maxLength = 30,
                )
            }
        }
        EpField("每月预算") {
            EpInput(
                value = amount,
                onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' } },
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
        }
        EpField("备注") {
            EpInput(
                value = note,
                onValueChange = { note = it },
                placeholder = "如：含外卖（可选）",
                maxLength = 200,
            )
        }
    }
}

// ==================== 周期账目管理 ====================

@Composable
internal fun RecurringManagerDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var rows by remember { mutableStateOf<List<BookRecurringItem>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<BookAccount>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadTick by remember { mutableIntStateOf(0) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BookRecurringItem?>(null) }
    var deleteTarget by remember { mutableStateOf<BookRecurringItem?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var runConfirm by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var togglingId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(loadTick) {
        loading = true
        error = null
        try {
            val result = coroutineScope {
                val listDeferred = async { env.api.get<List<BookRecurringItem>>("/book/recurring") }
                val accDeferred = async { env.api.get<List<BookAccount>>("/book/accounts") }
                listDeferred.await() to accDeferred.await()
            }
            rows = result.first
            accounts = result.second
        } catch (e: Throwable) {
            error = apiMessage(e)
        } finally {
            loading = false
        }
    }

    if (editorOpen) {
        RecurringEditorDialog(
            item = editing,
            accounts = accounts,
            onDismiss = { editorOpen = false },
            onSaved = {
                editorOpen = false
                loadTick++
                onChanged()
            },
        )
        return
    }

    EpDialog(
        title = "周期账目",
        onDismiss = onDismiss,
        width = 720.dp,
        footer = {
            EpButton("关闭", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "共 ${rows.size} 个模板", color = palette.text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
            EpButton(
                "立即生成账目",
                onClick = { runConfirm = true },
                small = true,
                loading = running,
            )
            EpButton(
                "新增周期账目",
                onClick = {
                    editing = null
                    editorOpen = true
                },
                small = true,
                kind = EpButtonKind.Primary,
            )
        }
        when {
            loading -> LoadingState()
            error != null -> ErrorState(message = error ?: "加载失败", onRetry = { loadTick++ })
            rows.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BookEmptyText("还没有周期模板，建一个每月房租或工资吧")
                EpButton(
                    "新建第一个周期模板",
                    onClick = {
                        editing = null
                        editorOpen = true
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            }
            else -> Column(modifier = Modifier.fillMaxWidth()) {
                rows.forEachIndexed { index, row ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = row.category,
                                        color = palette.text,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    EpTag(
                                        text = recurringPeriodLabel(row.period),
                                        kind = EpTagKind.Default,
                                        plain = true,
                                    )
                                    Text(
                                        text = bookTypeLabel(row.type),
                                        color = palette.text3,
                                        fontSize = 11.sp,
                                    )
                                    if (row.enabled == 0) {
                                        EpTag(text = "已暂停", kind = EpTagKind.Info, plain = true)
                                    }
                                }
                                val range = if (!row.endDate.isNullOrBlank()) {
                                    "${row.startDate} ~ ${row.endDate}"
                                } else {
                                    "${row.startDate} 起"
                                }
                                val accountName = row.accountName?.takeIf { it.isNotBlank() }
                                val meta = listOfNotNull(
                                    "生效期间 $range",
                                    accountName?.let { "账户 $it" },
                                    row.remark?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                Text(
                                    text = meta,
                                    color = palette.text2,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                                val nextText = when {
                                    row.enabled == 1 && !row.nextDate.isNullOrBlank() -> "下次生成 ${row.nextDate}"
                                    row.enabled == 1 -> "已结束"
                                    else -> "已暂停"
                                }
                                Text(
                                    text = if (row.enabled == 1 && !row.nextDate.isNullOrBlank()) {
                                        nextText
                                    } else {
                                        "已结束/已暂停 · $nextText"
                                    },
                                    color = palette.text3,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Text(
                                text = (if (row.type == "INCOME") "+" else "-") + money(row.amount),
                                color = if (row.type == "INCOME") palette.green else palette.danger,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BookRowIconButton(
                                glyph = EpGlyph.Edit,
                                contentDescription = "编辑",
                                onClick = {
                                    editing = row
                                    editorOpen = true
                                },
                            )
                            EpButton(
                                if (row.enabled == 1) "暂停" else "恢复",
                                onClick = {
                                    if (togglingId == null) {
                                        scope.launch {
                                            togglingId = row.id
                                            try {
                                                val next = if (row.enabled == 1) 0 else 1
                                                env.api.put<Unit>("/book/recurring/${row.id}/enabled?enabled=$next")
                                                showToast(context, "保存成功")
                                                loadTick++
                                                onChanged()
                                            } catch (e: Throwable) {
                                                showToast(context, apiMessage(e))
                                            } finally {
                                                togglingId = null
                                            }
                                        }
                                    }
                                },
                                small = true,
                                kind = EpButtonKind.Text,
                                enabled = togglingId == null,
                            )
                            BookRowIconButton(
                                glyph = EpGlyph.Delete,
                                contentDescription = "删除",
                                onClick = { deleteTarget = row },
                                tint = palette.danger,
                            )
                        }
                    }
                    if (index != rows.lastIndex) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(1.dp)
                                .background(palette.border.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "保存后会按起始日期把已到期的期次补齐；之后到点自动生成普通流水。「立即生成账目」会按模板从起始日重新核对到今天，缺哪期补哪期（已记过的不会重复），所以历史缺的账目也能补出来。生成的流水可像手记的一样修改或删除。",
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }

    if (runConfirm) {
        EpConfirmDialog(
            title = "立即生成账目",
            message = "将按每个模板从起始日期补齐到今天缺少的账目，已经记过的期次不会重复生成。是否继续？",
            onDismiss = { if (!running) runConfirm = false },
            onConfirm = {
                scope.launch {
                    running = true
                    try {
                        val result = env.api.post<BookRecurringRunResult>("/book/recurring/run")
                        showToast(context, "本次补齐 ${result.generated} 条账目")
                        runConfirm = false
                        loadTick++
                        onChanged()
                    } catch (e: Throwable) {
                        showToast(context, apiMessage(e))
                    } finally {
                        running = false
                    }
                }
            },
            busy = running,
        )
    }

    deleteTarget?.let { target ->
        EpConfirmDialog(
            title = "删除确认",
            message = "确定删除「${target.category}」的周期模板吗？已生成的流水会保留。",
            onDismiss = { if (!deleting) deleteTarget = null },
            onConfirm = {
                scope.launch {
                    deleting = true
                    try {
                        env.api.delete<Unit>("/book/recurring/${target.id}")
                        showToast(context, "已删除")
                        deleteTarget = null
                        loadTick++
                        onChanged()
                    } catch (e: Throwable) {
                        showToast(context, apiMessage(e))
                    } finally {
                        deleting = false
                    }
                }
            },
            busy = deleting,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecurringEditorDialog(
    item: BookRecurringItem?,
    accounts: List<BookAccount>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var type by remember(item) { mutableStateOf(item?.type ?: "EXPENSE") }
    var amount by remember(item) {
        mutableStateOf(if (item != null) plainNumberText(item.amount) else "")
    }
    var period by remember(item) { mutableStateOf(item?.period?.takeIf { it.isNotBlank() } ?: "MONTHLY") }
    var startDate by remember(item) { mutableStateOf(item?.startDate?.takeIf { it.isNotBlank() } ?: todayStr()) }
    var endDate by remember(item) { mutableStateOf(item?.endDate ?: "") }
    var accountId by remember(item) { mutableStateOf(item?.accountId) }
    var category by remember(item) { mutableStateOf(item?.category?.takeIf { it.isNotBlank() } ?: "其他") }
    var remark by remember(item) { mutableStateOf(item?.remark ?: "") }
    var saving by remember { mutableStateOf(false) }

    val save: () -> Unit = save@{
        if (saving) return@save
        val amt = amount.trim().toDoubleOrNull()
        if (amt == null || amt <= 0.0) {
            showToast(context, "请填写金额")
            return@save
        }
        val start = startDate.trim().take(10)
        if (parseDate(start) == null) {
            showToast(context, "请选择起始日期")
            return@save
        }
        val end = endDate.trim().take(10).takeIf { it.isNotEmpty() }
        if (end != null && (parseDate(end) == null || end < start)) {
            showToast(context, "结束日期不能早于起始日期")
            return@save
        }
        val payload = jsonObjectOf {
            put("type", jsonString(type))
            put("amount", JsonPrimitive(amt))
            put("category", jsonString(category.trim().ifEmpty { "其他" }))
            putNullable(this, "accountId", jsonLong(accountId))
            putNullable(this, "remark", remark.trim().ifEmpty { null }?.let { jsonString(it) })
            put("period", jsonString(period))
            put("startDate", jsonString(start))
            putNullable(this, "endDate", end?.let { jsonString(it) })
            put("enabled", JsonPrimitive(item?.enabled ?: 1))
        }
        scope.launch {
            saving = true
            try {
                val n: Int = if (item != null) {
                    env.api.put<Int, JsonObject>("/book/recurring/${item.id}", payload)
                } else {
                    env.api.post<BookRecurringCreateResult, JsonObject>("/book/recurring", payload).generated
                }
                showToast(
                    context,
                    if (n > 0) "已保存，并按起始日补记 $n 笔历史账目" else "保存成功",
                )
                onSaved()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = if (item != null) "编辑周期账目" else "新增周期账目",
        onDismiss = { if (!saving) onDismiss() },
        width = 460.dp,
        footer = {
            EpButton("取消", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true, enabled = !saving)
            EpButton("保存", onClick = save, kind = EpButtonKind.Primary, dialog = true, loading = saving)
        },
    ) {
        EpField("类型") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("EXPENSE" to "支出", "INCOME" to "收入").forEach { (value, label) ->
                    ChoiceChip(text = label, selected = type == value, onClick = { type = value })
                }
            }
        }
        EpField("金额") {
            EpInput(
                value = amount,
                onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' } },
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
        }
        EpField("周期") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RECURRING_PERIODS.forEach { p ->
                    ChoiceChip(
                        text = recurringPeriodLabel(p),
                        selected = period == p,
                        onClick = { period = p },
                    )
                }
            }
        }
        EpField("起始日期") {
            BookDateField(value = startDate, onChange = { startDate = it })
        }
        EpField("结束日期") {
            BookDateField(
                value = endDate,
                onChange = { endDate = it },
                placeholder = "留空表示长期有效（可选）",
                optional = true,
            )
        }
        EpField("账户") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoiceChip(text = "不挂账户", selected = accountId == null, onClick = { accountId = null })
                accounts.forEach { a ->
                    ChoiceChip(
                        text = a.name,
                        selected = accountId == a.id,
                        onClick = { accountId = a.id },
                    )
                }
            }
        }
        EpField("分类") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BOOK_CATEGORIES.forEach { c ->
                        ChoiceChip(
                            text = c,
                            selected = category == c,
                            onClick = { category = c },
                        )
                    }
                }
                EpInput(
                    value = category,
                    onValueChange = { category = it },
                    placeholder = "选择或输入",
                    maxLength = 30,
                )
            }
        }
        EpField("备注") {
            EpInput(
                value = remark,
                onValueChange = { remark = it },
                placeholder = "如：周末买菜（可选）",
                maxLength = 200,
            )
        }
    }
}

// ==================== 账本权限(仅家长) ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookPermissionDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current

    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadTick by remember { mutableIntStateOf(0) }
    var members by remember { mutableStateOf<List<BookMember>>(emptyList()) }
    var levels by remember { mutableStateOf(listOf("NONE", "READ", "WRITE", "MANAGE")) }
    val draft = remember { mutableStateMapOf<Long, String>() }
    val baseline = remember { mutableStateMapOf<Long, String>() }

    LaunchedEffect(loadTick) {
        loading = true
        error = null
        try {
            val data = env.api.get<BookPermissionData>("/book/permission")
            members = data.members
            if (data.levels.isNotEmpty()) levels = data.levels
            draft.clear()
            baseline.clear()
            data.members.forEach { m ->
                draft[m.userId] = m.level
                baseline[m.userId] = m.level
            }
        } catch (e: Throwable) {
            error = apiMessage(e)
        } finally {
            loading = false
        }
    }

    val changed = members.filter { m -> m.roleCode != "OWNER" && draft[m.userId] != baseline[m.userId] }

    val save: () -> Unit = save@{
        if (saving || changed.isEmpty()) return@save
        scope.launch {
            saving = true
            try {
                coroutineScope {
                    changed.map { m ->
                        async {
                            env.api.put<Unit, JsonObject>(
                                "/book/permission/${m.userId}",
                                jsonObjectOf { put("level", jsonString(draft[m.userId] ?: "WRITE")) },
                            )
                        }
                    }.awaitAll()
                }
                showToast(context, "保存成功")
                changed.forEach { m -> baseline[m.userId] = draft[m.userId] ?: "WRITE" }
                onSaved()
                onDismiss()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                saving = false
            }
        }
    }

    EpDialog(
        title = "账本权限",
        onDismiss = { if (!saving) onDismiss() },
        width = 520.dp,
        footer = {
            EpButton("取消", onClick = onDismiss, kind = EpButtonKind.Text, dialog = true, enabled = !saving)
            EpButton(
                "保存",
                onClick = save,
                kind = EpButtonKind.Primary,
                dialog = true,
                loading = saving,
                enabled = changed.isNotEmpty(),
            )
        },
    ) {
        Text(
            text = "默认家庭成员都能记账；家长可以按成员单独设置，家长本人始终可管理。",
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        when {
            loading -> LoadingState()
            error != null -> ErrorState(message = error ?: "加载失败", onRetry = { loadTick++ })
            members.isEmpty() -> BookEmptyText("还没有其他家庭成员")
            else -> Column(modifier = Modifier.fillMaxWidth()) {
                members.forEachIndexed { index, m ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = m.displayName,
                                color = palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (m.roleCode == "OWNER") {
                                EpTag(text = "家长", kind = EpTagKind.Warning, plain = true)
                            }
                        }
                        if (m.roleCode == "OWNER") {
                            Text(
                                text = "可管理",
                                color = palette.text2,
                                fontSize = 13.sp,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                        } else {
                            val current = draft[m.userId] ?: m.level
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                levels.forEach { lv ->
                                    ChoiceChip(
                                        text = permLevelLabel(lv),
                                        selected = current == lv,
                                        enabled = !saving,
                                        onClick = { draft[m.userId] = lv },
                                    )
                                }
                            }
                            Text(
                                text = permLevelDesc(current),
                                color = palette.text3,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    if (index != members.lastIndex) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(1.dp)
                                .background(palette.border.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
        }
    }
}

internal fun plainNumberText(value: Double?): String {
    val n = value ?: 0.0
    if (!n.isFinite()) return "0"
    return if (n == n.toLong().toDouble()) n.toLong().toString() else n.toString()
}
