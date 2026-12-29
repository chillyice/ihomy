package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WebGlyph
import top.ihomy.app.nativeclient.core.design.WebGlyphIcon

private const val consentPath = "/store/ai-consent"

@Serializable
internal data class AiConsentEntry(val feature: String, val fallback: Boolean, val revision: String)

@Serializable
internal data class AiConsentAll(val userId: Long, val familyId: Long, val entries: List<AiConsentEntry>)

internal enum class AiConsentBatch(val path: String) {
    ALLOW(consentPath + "/all"),
    REVOKE(consentPath + "/revoke-all"),
}

private data class BatchReview(val action: AiConsentBatch, val rows: List<AiConsentOption>)

@Serializable
internal data class AiConsentPage(val userId: Long, val familyId: Long, val options: List<AiConsentOption>) {
    fun matches(user: Long, family: Long): Boolean =
        userId == user && familyId == family && user > 0 && family > 0 &&
            options.all { it.valid() } && options.distinctBy { it.feature to it.fallback }.size == options.size

    fun batchRows(action: AiConsentBatch) = when (action) {
        AiConsentBatch.ALLOW -> options.filter { it.batchable && it.canAllow && it.feature != "ASSISTANT_CONTEXT" }
        AiConsentBatch.REVOKE -> options.filter { it.canRevoke }
    }

    fun batch(action: AiConsentBatch, user: Long, family: Long): AiConsentAll? {
        if (!matches(user, family)) return null
        val entries = batchRows(action).map { AiConsentEntry(it.feature, it.fallback, it.revision) }
        return if (entries.isEmpty()) null else AiConsentAll(user, family, entries)
    }
}

@Serializable
internal data class AiConsentOption(
    val feature: String,
    val fallback: Boolean,
    val purpose: String,
    val data: String,
    val name: String,
    val origin: String,
    val status: String,
    val canAllow: Boolean,
    val canRevoke: Boolean,
    val revision: String,
    val purposeEn: String,
    val dataEn: String,
    val batchable: Boolean = false,
) {
    fun valid(): Boolean = feature.isNotBlank() && purpose.isNotBlank() && data.isNotBlank() &&
        purposeEn.isNotBlank() && dataEn.isNotBlank() &&
        revision.matches(Regex("[0-9a-f]{64}")) &&
        (!canAllow || (name.isNotBlank() && origin.isNotBlank())) &&
        when (status) {
            "ASK", "REVOKED" -> canAllow && !canRevoke
            "ALLOWED" -> !canAllow && canRevoke
            "CHANGED" -> canAllow && canRevoke
            "UNAVAILABLE" -> !canAllow
            else -> false
        }

    fun statusText(t: SettingsLanguage): String = when (status) {
        "ALLOWED" -> t("已同意", "Allowed")
        "REVOKED" -> t("已撤回", "Withdrawn")
        "CHANGED" -> t("配置或说明已变更，请重新确认", "Configuration or disclosure changed. Review it again.")
        "ASK" -> t("未授权", "Not authorized")
        else -> t("当前不可用", "Currently unavailable")
    }

    fun label(t: SettingsLanguage) = t(purpose, purposeEn) + " · " +
        (if (fallback) t("备用模型", "Backup model") else t("主模型", "Primary model"))

    fun recipient() = listOf(name, origin).filter { it.isNotBlank() }.joinToString(" · ")

    fun change(user: Long, family: Long, allow: Boolean): AiConsentChange {
        require(valid() && user > 0 && family > 0 && (if (allow) canAllow else canRevoke))
        return AiConsentChange(user, family, feature, fallback, if (allow) "ALLOW" else "REVOKE", revision)
    }
}

@Serializable
internal data class AiConsentChange(
    val userId: Long, val familyId: Long, val feature: String, val fallback: Boolean,
    val action: String, val revision: String,
)

@Composable
internal fun AiConsentCard(userId: Long, familyId: Long, disabled: Boolean) {
    val env = LocalEnvironment.current
    val t = rememberSettingsLanguage()
    val explanation = t(
        "家庭自行配置模型。只有你同意后，ihomy 才会把相应用途的数据发往所示地址。备用模型也需授权。",
        "Your household configures its models. Sharing requires permission for each purpose and backup model.",
    )
    val withdrawal = t(
        "撤回会停止后续发送，保留历史记录，已发出的内容无法收回。",
        "Withdrawal stops future sharing. Your history stays available. It cannot recall data already sent.",
    )
    val batchHint = t("助手敏感上下文需单独授权", "Sensitive context requires separate permission")
    val generation = env.session.sessionGeneration
    key(userId, familyId, generation) {
        val scope = rememberCoroutineScope()
        val palette = LocalPalette.current
        var rows by remember { mutableStateOf<List<AiConsentOption>?>(null) }
        var pending by remember { mutableStateOf<Pair<AiConsentOption, Boolean>?>(null) }
        var reviewing by remember { mutableStateOf<BatchReview?>(null) }
        val page = rows?.let { AiConsentPage(userId, familyId, it) }
        val allows = page?.batchRows(AiConsentBatch.ALLOW).orEmpty()
        val revokes = page?.batchRows(AiConsentBatch.REVOKE).orEmpty()
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        fun current(): Boolean {
            val user = env.session.currentUserSnapshot()
            return user?.id == userId && user.familyId == familyId && env.session.sessionGeneration == generation
        }
        fun load(change: AiConsentChange? = null, review: BatchReview? = null) {
            if (disabled || busy || !current()) return
            val body = if (review != null) {
                val currentPage = page ?: return
                if (review.rows != currentPage.batchRows(review.action)) return
                currentPage.batch(review.action, userId, familyId) ?: return
            } else null
            reviewing = null
            pending = null
            busy = true
            failed = false
            rows = null
            scope.launch {
                try {
                    if (!current()) return@launch
                    if (review != null && body != null) env.api.post<Unit, AiConsentAll>(review.action.path, body)
                    else if (change != null) env.api.post<Unit, AiConsentChange>(consentPath, change)
                    if (!current()) return@launch
                    val page = env.api.get<AiConsentPage>(consentPath)
                    if (current()) {
                        check(page.matches(userId, familyId))
                        rows = page.options
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (current()) failed = true
                } finally {
                    busy = false
                }
            }
        }
        SettingsCard(title = t("AI 数据授权", "AI data permissions")) {
            var showGuide by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                EpButton(
                    text = if (showGuide) t("收起说明", "Hide info") else t("授权说明", "About"),
                    onClick = { showGuide = !showGuide }, kind = EpButtonKind.Text, small = true,
                )
                Spacer(Modifier.weight(1f))
                EpButton(
                    text = if (rows == null && !failed) t("查看授权", "View permissions") else t("刷新", "Refresh"),
                    onClick = { load() }, kind = EpButtonKind.Text, small = true, loading = busy, enabled = !disabled && !busy,
                )
            }
            if (showGuide) {
                HintText(explanation)
                HintText(withdrawal)
            }
            if (allows.isNotEmpty() || revokes.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EpButton(
                        text = t("同意全部 (${allows.size})", "Allow all (${allows.size})"),
                        onClick = { reviewing = BatchReview(AiConsentBatch.ALLOW, allows) },
                        kind = EpButtonKind.Primary, plain = true, small = true,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        enabled = !disabled && !busy && allows.isNotEmpty(),
                    )
                    EpButton(
                        text = t("全部撤回 (${revokes.size})", "Withdraw all (${revokes.size})"),
                        onClick = { reviewing = BatchReview(AiConsentBatch.REVOKE, revokes) },
                        kind = EpButtonKind.Danger, plain = true, small = true,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        enabled = !disabled && !busy && revokes.isNotEmpty(),
                    )
                }
            }
            if (failed) HintText(t("暂时无法确认授权状态，请刷新后核对。", "Permission status is unavailable. Refresh to check again."))
            if (rows?.isEmpty() == true) HintText(t("当前家庭没有绑定外部模型。", "No external model is linked to this household."))
            rows?.forEach { row ->
                AiConsentLine(row, t) {
                    if (row.canAllow) EpButton(
                        text = t("同意发送", "Allow sharing"), onClick = { pending = row to true },
                        kind = EpButtonKind.Primary, small = true, enabled = !disabled && !busy,
                    )
                    if (row.canRevoke) EpButton(
                        text = t("撤回授权", "Withdraw permission"), onClick = { pending = row to false },
                        small = true, enabled = !disabled && !busy,
                    )
                }
            }
        }
        reviewing?.let { review ->
            val shown = review.rows
            val withdraw = review.action == AiConsentBatch.REVOKE
            EpDialog(
                title = if (withdraw) t("撤回以下全部授权？", "Withdraw all listed permissions?")
                    else t("同意以下全部用途？", "Allow all listed uses?"),
                width = 420.dp,
                onDismiss = { reviewing = null },
                footer = {
                    EpButton(text = t("取消", "Cancel"), onClick = { reviewing = null }, dialog = true)
                    EpButton(
                        text = if (withdraw) t("确认撤回", "Withdraw") else t("同意全部", "Allow all"),
                        kind = if (withdraw) EpButtonKind.Danger else EpButtonKind.Primary,
                        enabled = !disabled && !busy, dialog = true,
                        onClick = {
                            reviewing = null
                            load(review = review)
                        },
                    )
                },
            ) {
                if (withdraw) {
                    HintText(withdrawal)
                } else {
                    var showGuide by remember { mutableStateOf(false) }
                    DisclosureHeading(t, showGuide, { showGuide = !showGuide }) {
                        Text(batchHint, color = palette.text2, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                    if (showGuide) {
                        HintText(explanation)
                        HintText(withdrawal)
                    }
                    if (shown.any { it.status == "REVOKED" }) {
                        HintText(t("已撤回项将重新授权。", "Withdrawn items will be enabled again."))
                    }
                }
                Column {
                    shown.forEach { row -> AiConsentLine(row, t) }
                }
            }
        }
        pending?.let { (row, allow) ->
            // 完整的数据说明可能很长，使用可滚动的正文，让用户始终能取消或确认。
            EpDialog(
                title = if (allow) t("同意发送给此模型？", "Allow sharing?") else t("撤回此项授权？", "Withdraw permission?"),
                width = 400.dp,
                onDismiss = { pending = null },
                footer = {
                    EpButton(text = t("取消", "Cancel"), onClick = { pending = null }, dialog = true)
                    EpButton(
                        text = if (allow) t("同意发送", "Allow") else t("撤回授权", "Withdraw"),
                        kind = EpButtonKind.Primary, dialog = true,
                        onClick = {
                            pending = null
                            if (current() && rows?.contains(row) == true) load(row.change(userId, familyId, allow))
                        },
                    )
                },
            ) {
                Text(
                    text = listOf(row.label(t), row.recipient(), t(row.data, row.dataEn), withdrawal)
                        .filter { it.isNotBlank() }.joinToString("\n\n"),
                    color = palette.text, fontSize = 14.sp, lineHeight = 22.sp,
                )
            }
        }
    }
}

@Composable
private fun DisclosureHeading(
    t: SettingsLanguage,
    expanded: Boolean,
    toggle: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val state = if (expanded) t("已展开", "Expanded") else t("已收起", "Collapsed")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = toggle)
            .semantics { stateDescription = state },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        content()
        WebGlyphIcon(
            if (expanded) WebGlyph.ChevronDown else WebGlyph.ChevronRight,
            tint = LocalPalette.current.text2, size = 16.dp,
        )
    }
}

@Composable
private fun AiConsentLine(
    row: AiConsentOption,
    t: SettingsLanguage,
    actions: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    var expanded by remember(row.feature, row.fallback, row.revision) { mutableStateOf(false) }
    val status = when (row.status) {
        "ASK" -> t("未授权", "Pending")
        "CHANGED" -> t("已变更", "Changed")
        "UNAVAILABLE" -> t("不可用", "Unavailable")
        else -> row.statusText(t)
    }
    HorizontalDivider(color = palette.border)
    DisclosureHeading(t, expanded, { expanded = !expanded }) {
        Text(
            t(row.purpose, row.purposeEn), modifier = Modifier.weight(1f),
            color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (row.fallback) t("备用", "Backup") else t("主用", "Main"),
            color = palette.text2, fontSize = 12.sp, maxLines = 1,
            modifier = Modifier.background(palette.border, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
        )
        Text(status, color = if (row.status == "ALLOWED") palette.primary else palette.text2, fontSize = 12.sp, maxLines = 1)
    }
    if (expanded) {
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HintText(row.label(t))
            if (row.recipient().isNotBlank()) HintText(row.recipient())
            HintText(t(row.data, row.dataEn))
            if (row.status == "CHANGED") HintText(row.statusText(t))
            actions?.invoke()
        }
    }
}
