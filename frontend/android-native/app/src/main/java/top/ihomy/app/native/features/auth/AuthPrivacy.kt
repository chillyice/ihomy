package top.ihomy.app.nativeclient.features.auth

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.HttpClient
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData

internal data class AgreementSection(
    val title: String,
    val paragraphs: List<String>,
    val retention: String?,
)

internal data class PolicyAgreement(
    val version: String,
    val edition: String,
    val sections: Map<String, List<AgreementSection>>,
)

internal data class PrivacyPolicy(
    val region: String,
    val backupDays: String,
    val version: String,
    val dedicated: Boolean,
    val agreement: PolicyAgreement,
    val appIcp: String? = null,
    val appPolice: String? = null,
)

private data class LocalReceipt(val key: String, val value: String)

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun parseSections(raw: JsonArray): List<AgreementSection> =
    raw.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val paragraphElements = obj["paragraphs"] as? JsonArray
        val paragraphs = paragraphElements?.mapNotNull { item ->
            (item as? JsonPrimitive)?.contentOrNull
        } ?: emptyList()
        AgreementSection(
            title = obj.str("title").orEmpty(),
            paragraphs = paragraphs,
            retention = obj.str("retention")?.takeIf { it.isNotBlank() },
        )
    }

/** 与 Web `useAgreement.validPolicy` 一致：version、edition 与中英 sections 均非空。 */
internal suspend fun fetchPolicy(http: HttpClient): PrivacyPolicy {
    val root = decodeEnvelopeData<JsonElement>(http.get("/public/store/policy")) as? JsonObject
        ?: throw IllegalStateException("invalid policy")
    return parsePrivacyPolicy(root)
}

/** 登录校验只相信当前账号的服务端结果，且只认布尔值 true。 */
internal fun pendingAgreement(data: JsonObject, expectedUserId: Long?): PrivacyPolicy? {
    val subject = (data["userId"] as? JsonPrimitive)?.longOrNull
    require(subject != null && subject > 0 && (expectedUserId == null || subject == expectedUserId))
    val policy = parsePrivacyPolicy(data["policy"] as? JsonObject ?: error("invalid policy"))
    return policy.takeUnless { data["accepted"] == JsonPrimitive(true) }
}

private fun parsePrivacyPolicy(root: JsonObject): PrivacyPolicy {
    val agreement = root["agreement"] as? JsonObject
        ?: throw IllegalStateException("invalid policy")
    val version = agreement.str("version").orEmpty()
    val edition = agreement.str("edition").orEmpty()
    val sectionsObj = agreement["sections"] as? JsonObject
    val zhRaw = sectionsObj?.get("zh-CN") as? JsonArray
    val enRaw = sectionsObj?.get("en") as? JsonArray
    if (
        version.isBlank() ||
        edition.isBlank() ||
        zhRaw == null ||
        zhRaw.isEmpty() ||
        enRaw == null ||
        enRaw.isEmpty()
    ) {
        throw IllegalStateException("invalid policy")
    }
    val dedicated = (root["dedicated"] as? JsonPrimitive)?.let { primitive ->
        primitive.booleanOrNull ?: (primitive.contentOrNull == "1" || primitive.contentOrNull == "true")
    } ?: false
    val sections = mapOf("zh-CN" to parseSections(zhRaw), "en" to parseSections(enRaw))
    require(sections.values.all { group -> group.isNotEmpty() && group.all { it.title.isNotBlank() && it.paragraphs.any(String::isNotBlank) } })
    return PrivacyPolicy(
        region = root.str("region").orEmpty(),
        appIcp = root.str("appIcp"),
        appPolice = root.str("appPolice"),
        backupDays = root.str("backupDays").orEmpty(),
        version = root.str("version").orEmpty(),
        dedicated = dedicated,
        agreement = PolicyAgreement(
            version = version,
            edition = edition,
            sections = sections,
        ),
    )
}

/** 回执接口 data 是状态字符串（Result<String>），兼容对象形态。 */
private suspend fun fetchReceiptStatus(http: HttpClient, receipt: String): String {
    val body = buildJsonObject { put("receipt", receipt) }.toString()
    val data = decodeEnvelopeData<JsonElement>(http.postJson("/public/store/receipt", body))
    return parseReceiptStatus(data)
}

internal fun parseReceiptStatus(data: JsonElement): String {
    val status = when (data) {
        is JsonPrimitive -> data.contentOrNull
        is JsonObject -> data.str("status") ?: data.str("state")
        else -> null
    }
    return status?.trim()?.takeIf { it.isNotBlank() } ?: "UNKNOWN"
}

private fun receiptPrefs(context: Context) =
    context.getSharedPreferences("ihomy_settings", Context.MODE_PRIVATE)

/** 与设置页删除回执共用存储：`receipt_<userId>_<apiBase.hashCode()>`。 */
private fun findLocalReceipt(context: Context): LocalReceipt? {
    val prefs = receiptPrefs(context)
    val suffix = "_${AppConfig.apiBase.hashCode()}"
    val keys = prefs.all.keys
        .filter { it.startsWith("receipt_") && it.endsWith(suffix) }
        .sortedDescending()
    for (key in keys) {
        val value = prefs.getString(key, null)?.takeIf { it.isNotBlank() } ?: continue
        return LocalReceipt(key, value)
    }
    return null
}

private fun removeLocalReceipt(context: Context, key: String) {
    receiptPrefs(context).edit().remove(key).apply()
}

internal fun receiptStatusLabel(status: String): String = when (status.uppercase()) {
    "UNKNOWN" -> "回执无效或已过期"
    "PENDING" -> "等待复核或回应"
    "COMPLETED" -> "注销已完成"
    "RECOVERY" -> "恢复家庭管理"
    "RETRY" -> "继续清理文件"
    "APPROVED" -> "已核验"
    "DECLINED" -> "已拒绝"
    "REVOKED" -> "已撤回"
    "CANCELLED" -> "已取消"
    "SUSPENDED" -> "已限制访问"
    else -> status
}

@Composable
internal fun AgreementContent(policy: PrivacyPolicy) {
    val palette = LocalPalette.current
    val sections = policy.agreement.sections["zh-CN"]?.takeIf { it.isNotEmpty() }
        ?: policy.agreement.sections["en"].orEmpty()
    val backupDays = policy.backupDays.takeIf { it.isNotBlank() && it != "0" }
    val editionLine = buildString {
        append("版本 ")
        append(policy.agreement.edition)
        if (policy.region.isNotBlank()) {
            append(" · ")
            append(policy.region)
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = editionLine,
            color = palette.leafInk,
            fontSize = 12.sp,
            lineHeight = 21.sp,
        )
        sections.forEach { section ->
            Spacer(Modifier.height(17.dp))
            Text(
                text = section.title,
                color = palette.text,
                fontSize = 15.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            val retention = section.retention
            if (retention != null && backupDays != null) {
                Text(
                    text = retention.replace("{days}", backupDays),
                    color = palette.text2,
                    fontSize = 14.sp,
                    lineHeight = 25.sp,
                )
            } else {
                section.paragraphs.forEach { paragraph ->
                    Text(
                        text = paragraph,
                        color = palette.text2,
                        fontSize = 14.sp,
                        lineHeight = 25.sp,
                    )
                }
            }
        }
    }
}

/** Web 的 dialog-md 最大 520 × 520。固定标题与页签，只让正文滚动。 */
@Composable
private fun AuthPolicyDialog(
    title: String,
    onDismiss: () -> Unit,
    page: String = "agreement",
    tabs: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(if (palette.isDark) 0.5f else 0.27f) }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val top = maxHeight * 0.12f
            val limit = minOf(520.dp, maxHeight - top - minOf(32.dp, maxHeight * 0.06f))
            Box(Modifier.matchParentSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } })
            Column(
                modifier = Modifier.padding(top = top).padding(horizontal = 16.dp)
                    .widthIn(max = 520.dp).fillMaxWidth().heightIn(max = limit)
                    .shadow(18.dp, shape).clip(shape).background(palette.card)
                    .border(1.dp, palette.border, shape)
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                val headerBackground = if (palette.isWarm) Modifier.paperGround(palette) else Modifier
                Row(
                    modifier = Modifier.fillMaxWidth().then(headerBackground)
                        .padding(start = 20.dp, end = 6.dp, top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, color = palette.primary, fontSize = 15.sp, lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).semantics { heading() })
                    Box(
                        Modifier.size(44.dp).clickable(role = Role.Button, onClickLabel = "关闭", onClick = onDismiss)
                            .semantics { contentDescription = "关闭" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", color = palette.text2, fontSize = 15.sp)
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                tabs?.invoke()
                val scroll = androidx.compose.runtime.key(page) { rememberScrollState() }
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .verticalScroll(scroll)
                        .padding(start = 20.dp, end = 20.dp, top = if (tabs == null) 15.dp else 0.dp, bottom = 20.dp),
                ) {
                    content()
                }
                if (footer != null) {
                    Box(Modifier.fillMaxWidth().padding(end = 20.dp, bottom = 18.dp), contentAlignment = Alignment.CenterEnd) {
                        footer()
                    }
                }
            }
        }
    }
}

@Composable
private fun AgreementPreviewDialog(policy: PrivacyPolicy, onDismiss: () -> Unit) {
    AuthPolicyDialog(
        title = "隐私协议",
        onDismiss = onDismiss,
        footer = {
            EpButton(
                text = "返回注册",
                onClick = onDismiss,
                kind = EpButtonKind.Primary,
                dialog = true,
            )
        },
    ) {
        AgreementContent(policy = policy)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegistrationAgreementSection(
    policy: PrivacyPolicy?,
    loading: Boolean,
    failed: Boolean,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    val palette = LocalPalette.current
    var preview by remember(policy) { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        when {
            policy != null -> {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(shape)
                            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(17.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (checked) palette.leafInk else if (palette.isDark) palette.card2 else Color.White)
                                .border(
                                    1.dp,
                                    if (checked) palette.leafInk else palette.text3,
                                    RoundedCornerShape(4.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                Text(
                                    text = "✓",
                                    color = palette.card,
                                    fontSize = 12.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "我已阅读并同意",
                            color = palette.text2,
                            fontSize = 13.sp,
                            lineHeight = 19.5.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(shape)
                            .epClickable(enabled = enabled) { preview = true }
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "《隐私协议》",
                            color = palette.leafInk,
                            fontSize = 13.sp,
                            lineHeight = 19.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            failed && !loading -> {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        modifier = Modifier.heightIn(min = 36.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = "暂时无法确认协议版本，请检查网络后重试。",
                            color = palette.text2,
                            fontSize = 13.sp,
                            lineHeight = 19.5.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(shape)
                            .epClickable { onRetry() }
                            .padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "重新加载",
                            color = palette.leafInk,
                            fontSize = 13.sp,
                            lineHeight = 19.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            else -> {
                Box(
                    modifier = Modifier.heightIn(min = 36.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "正在获取隐私协议…",
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 19.5.sp,
                    )
                }
            }
        }

        if (preview && policy != null) {
            AgreementPreviewDialog(policy = policy, onDismiss = { preview = false })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoginPrivacyDialog(onDismiss: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf("policy") }
    var policy by remember { mutableStateOf<PrivacyPolicy?>(null) }
    var failed by remember { mutableStateOf(false) }
    var policyRequest by remember { mutableStateOf(0) }

    var receipt by remember { mutableStateOf(findLocalReceipt(context)) }
    var receiptStatus by remember { mutableStateOf("") }
    var receiptBusy by remember { mutableStateOf(false) }
    var receiptError by remember { mutableStateOf<String?>(null) }

    fun loadPolicy() {
        val request = ++policyRequest
        failed = false
        scope.launch {
            try {
                val loaded = fetchPolicy(env.http)
                if (request != policyRequest) return@launch
                policy = loaded
            } catch (_: Exception) {
                if (request == policyRequest) {
                    policy = null
                    failed = true
                }
            }
        }
    }

    LaunchedEffect(Unit) { loadPolicy() }

    AuthPolicyDialog(
        title = "隐私协议与注销进度",
        onDismiss = onDismiss,
        page = tab,
        tabs = {
            EpTabs(
                tabs = listOf("policy" to "隐私协议", "receipt" to "查询注销进度"),
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        },
    ) {
        if (tab == "policy") {
            val currentPolicy = policy
            val browser = LocalUriHandler.current
            val context = LocalContext.current
            fun openPublicPage(url: String) {
                runCatching { browser.openUri(url) }.onFailure {
                    android.widget.Toast.makeText(context, "无法打开浏览器", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            EpButton(text = "隐私与技术支持", kind = EpButtonKind.Text,
                onClick = { openPublicPage(AppConfig.webUrl("/support")) })
            currentPolicy?.appIcp?.takeIf { it.isNotBlank() }?.let {
                EpButton(text = it, kind = EpButtonKind.Text, onClick = { openPublicPage("https://beian.miit.gov.cn/") })
            }
            currentPolicy?.appPolice?.takeIf { it.isNotBlank() }?.let {
                EpButton(text = it, kind = EpButtonKind.Text, onClick = { openPublicPage("https://beian.mps.gov.cn/") })
            }
            when {
                currentPolicy != null -> AgreementContent(policy = currentPolicy)
                failed -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "暂时无法确认协议版本，请检查网络后重试。",
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    EpButton(
                        text = "重新加载",
                        onClick = { loadPolicy() },
                        kind = EpButtonKind.Text,
                        small = true,
                    )
                }

                else -> Text(
                    text = "正在获取隐私协议…",
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                )
            }
        } else {
            val currentReceipt = receipt
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("查询注销进度", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (receiptError != null) {
                    Text(
                        text = receiptError.orEmpty(),
                        color = palette.danger,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
                if (currentReceipt == null) {
                    Text(
                        text = "这台设备上没有注销回执。",
                        color = palette.text2,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                    )
                } else {
                    if (receiptStatus.isNotBlank()) {
                        EpTag(text = receiptStatusLabel(receiptStatus), kind = EpTagKind.Info)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EpButton(
                            text = "移除本机回执",
                            onClick = {
                                if (!receiptBusy) {
                                    removeLocalReceipt(context, currentReceipt.key)
                                    receipt = findLocalReceipt(context)
                                    receiptStatus = ""
                                    receiptError = null
                                }
                            },
                            kind = EpButtonKind.DangerText,
                            enabled = !receiptBusy,
                        )
                        EpButton(
                            text = "查询注销进度",
                            onClick = {
                                if (!receiptBusy) {
                                    receiptBusy = true
                                    receiptStatus = ""
                                    receiptError = null
                                    scope.launch {
                                        try {
                                            receiptStatus = fetchReceiptStatus(env.http, currentReceipt.value)
                                        } catch (e: Exception) {
                                            receiptError = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
                                        } finally {
                                            receiptBusy = false
                                        }
                                    }
                                }
                            },
                            plain = true,
                            enabled = !receiptBusy,
                            loading = receiptBusy,
                        )
                    }
                }
            }
        }
    }
}
