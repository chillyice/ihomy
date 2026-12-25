package top.ihomy.app.nativeclient.features.auth

import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpTabs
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
    return PrivacyPolicy(
        region = root.str("region").orEmpty(),
        backupDays = root.str("backupDays").orEmpty(),
        version = root.str("version").orEmpty(),
        dedicated = dedicated,
        agreement = PolicyAgreement(
            version = version,
            edition = edition,
            sections = mapOf(
                "zh-CN" to parseSections(zhRaw),
                "en" to parseSections(enRaw),
            ),
        ),
    )
}

/** 回执接口 data 是状态字符串（Result<String>），兼容对象形态。 */
private suspend fun fetchReceiptStatus(http: HttpClient, receipt: String): String {
    val body = buildJsonObject { put("receipt", receipt) }.toString()
    val data = decodeEnvelopeData<JsonElement>(http.postJson("/public/store/receipt", body))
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

private fun receiptStatusLabel(status: String): String = when (status.uppercase()) {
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
private fun AgreementContent(policy: PrivacyPolicy) {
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

@Composable
private fun AgreementPreviewDialog(policy: PrivacyPolicy, onDismiss: () -> Unit) {
    EpDialog(
        title = "隐私协议",
        onDismiss = onDismiss,
        width = 540.dp,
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
                            .epClickable(enabled = enabled) { onCheckedChange(!checked) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(17.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (checked) palette.leafInk else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (checked) palette.leafInk else palette.border,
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

    EpDialog(
        title = "隐私协议与注销进度",
        onDismiss = onDismiss,
        width = 720.dp,
    ) {
        EpTabs(
            tabs = listOf(
                "policy" to "隐私协议",
                "receipt" to "查询注销进度",
            ),
            selected = tab,
            onSelect = { tab = it },
        )
        if (tab == "policy") {
            val currentPolicy = policy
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EpButton(
                            text = "移除本机回执",
                            onClick = {
                                if (!receiptBusy) {
                                    removeLocalReceipt(context, currentReceipt.key)
                                    receipt = null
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
