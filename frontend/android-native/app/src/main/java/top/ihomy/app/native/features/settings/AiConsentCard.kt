package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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

private const val consentPath = "/store/ai-consent"
@Serializable
internal data class AiConsentPage(val userId: Long, val familyId: Long, val options: List<AiConsentOption>) {
    fun matches(user: Long, family: Long): Boolean =
        userId == user && familyId == family && user > 0 && family > 0 &&
            options.all { it.valid() } && options.distinctBy { it.feature to it.fallback }.size == options.size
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
    val generation = env.session.sessionGeneration
    key(userId, familyId, generation) {
        val scope = rememberCoroutineScope()
        val palette = LocalPalette.current
        var rows by remember { mutableStateOf<List<AiConsentOption>?>(null) }
        var pending by remember { mutableStateOf<Pair<AiConsentOption, Boolean>?>(null) }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        fun current(): Boolean {
            val user = env.session.currentUserSnapshot()
            return user?.id == userId && user.familyId == familyId && env.session.sessionGeneration == generation
        }
        fun load(change: AiConsentChange? = null) {
            if (disabled || busy || !current()) return
            busy = true
            failed = false
            rows = null
            scope.launch {
                try {
                    if (!current()) return@launch
                    if (change != null) env.api.post<Unit, AiConsentChange>(consentPath, change)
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
            HintText(explanation)
            HintText(withdrawal)
            EpButton(
                text = if (rows == null && !failed) t("查看授权", "View permissions") else t("刷新授权", "Refresh"),
                onClick = { load() }, kind = EpButtonKind.Text, small = true, loading = busy, enabled = !disabled && !busy,
            )
            if (failed) HintText(t("暂时无法确认授权状态，请刷新后核对。", "Permission status is unavailable. Refresh to check again."))
            if (rows?.isEmpty() == true) HintText(t("当前家庭没有绑定外部模型。", "No external model is linked to this household."))
            rows?.forEach { row ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(row.label(t), fontSize = 14.sp, color = palette.text, fontWeight = FontWeight.SemiBold)
                    if (row.recipient().isNotBlank()) HintText(row.recipient())
                    HintText(t(row.data, row.dataEn))
                    HintText(row.statusText(t))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (row.canAllow) EpButton(
                            text = t("同意发送", "Allow sharing"), onClick = { pending = row to true }, kind = EpButtonKind.Primary,
                            small = true, enabled = !disabled && !busy,
                        )
                        if (row.canRevoke) EpButton(
                            text = t("撤回授权", "Withdraw permission"), onClick = { pending = row to false },
                            small = true, enabled = !disabled && !busy,
                        )
                    }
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
