package top.ihomy.app.nativeclient.features.settings

import top.ihomy.app.nativeclient.core.design.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.Role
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.auth.parseReceiptStatus
import top.ihomy.app.nativeclient.features.auth.receiptStatusLabel
import java.security.SecureRandom

internal const val POLICY_VERSION = "2026-12-21.2"

internal fun privacyDataMatches(
    policy: JsonObject?,
    profile: JsonObject?,
    userId: Long?,
    familyId: Long?,
): Boolean {
    if (policy == null || policy.string("version") != POLICY_VERSION || policy["dedicated"] != JsonPrimitive(false)) return false
    if (userId == null) return profile == null
    return profile != null && profile.longOrNull("userId") == userId && profile.longOrNull("familyId") == (familyId ?: 0L)
}

// 请求结果不确定时保留新回执，避免申请已经生效却无法再查询。
internal fun shouldRestoreReceipt(error: Exception): Boolean = error is ApiError.Business ||
    (error is ApiError.Http && error.status in 400..499 && error.status != 408)

@Composable
internal fun SettingsPrivacyPanel(onLogout: () -> Unit) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = env.session.currentUserSnapshot()
    val receiptKey = "receipt_${user?.id ?: 0}_${top.ihomy.app.nativeclient.core.config.AppConfig.apiBase.hashCode()}"

    var policy by remember { mutableStateOf<JsonObject?>(null) }
    var profile by remember { mutableStateOf<JsonObject?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var agreed by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var readingPolicy by remember { mutableStateOf(false) }
    var ticket by remember { mutableStateOf(settingsPrefs(context).getString(receiptKey, null) ?: "") }
    var receiptStatus by remember { mutableStateOf("") }

    var expandedMember by remember { mutableStateOf<Long?>(null) }
    var reportReason by remember { mutableStateOf("ABUSE") }
    var pairTarget by remember { mutableStateOf<JsonObject?>(null) }
    var pairCode by remember { mutableStateOf("") }
    var pairPassword by remember { mutableStateOf("") }
    var pairChecked by remember { mutableStateOf(false) }
    var inviteCode by remember { mutableStateOf("") }
    var appealText by remember { mutableStateOf("") }

    var deletePlan by remember { mutableStateOf<JsonObject?>(null) }
    var deletePassword by remember { mutableStateOf("") }
    var exportPassword by remember { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }
    var dialogMessage by remember { mutableStateOf("") }
    var pendingConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingConfirmAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun askConfirm(title: String, body: String, action: () -> Unit) {
        pendingConfirm = title to body
        pendingConfirmAction = action
    }

    fun reload() {
        scope.launch {
            busy = true
            notice = ""
            try {
                val (p, me) = coroutineScope {
                    val policyTask = async { env.api.get<JsonElement>("/public/store/policy").asObject }
                    val profileTask = async {
                        if (user != null) env.api.get<JsonElement>("/store/profile").asObject else null
                    }
                    policyTask.await() to profileTask.await()
                }
                val current = env.session.currentUserSnapshot()
                if (current?.id != user?.id || current?.familyId != user?.familyId) return@launch
                if (!privacyDataMatches(p, me, user?.id, user?.familyId)) {
                    policy = null
                    profile = null
                    agreed = false
                    code = ""
                    notice = "协议版本或当前家庭已变更，请刷新后重试。"
                    return@launch
                }
                policy = p
                profile = me
                if (me?.bool("open") == true || me?.bool("suspended") == true) code = ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = "暂时无法获取服务信息，可稍后刷新重试。"
            } finally {
                busy = false
                loading = false
            }
        }
    }

    fun actRaw(action: String, target: Long? = null, note: String? = null) {
        if (busy) return
        busy = true
        notice = ""
        scope.launch {
            try {
                env.api.post<Unit, JsonElement>(
                    "/store/actions",
                    buildJsonObject {
                        put("action", action)
                        if (target != null) put("target", target)
                        if (!note.isNullOrBlank()) put("note", note)
                    },
                )
                if (action == "REVOKE") {
                    env.session.logout()
                    onLogout()
                } else {
                    reload()
                }
            } catch (e: Exception) {
                notice = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
            } finally {
                busy = false
            }
        }
    }

    fun actConfirmed(action: String, target: Long? = null, note: String? = null) {
        val label = privacyText(action)
        askConfirm(label, "确认此操作？") { actRaw(action, target, note) }
    }


    LaunchedEffect(user?.id, user?.familyId) { reload() }
    LaunchedEffect(code) {
        if (code.isNotBlank()) {
            delay(600_000L)
            code = ""
        }
    }
    LaunchedEffect(pairTarget) {
        if (pairTarget == null) {
            pairPassword = ""
            pairCode = ""
            pairChecked = false
        }
    }
    LaunchedEffect(deletePlan) { if (deletePlan == null) deletePassword = "" }
    LaunchedEffect(showExportDialog) { if (!showExportDialog) exportPassword = "" }

    fun act(action: String, target: Long? = null, note: String? = null) {
        if (action == "REVOKE") {
            askConfirm("撤回家庭安全授权并退出", "确认此操作？") { actRaw(action, target, note) }
        } else {
            actRaw(action, target, note)
        }
    }

    val info = profile
    val members = info?.objects("members") ?: emptyList()
    val cases = info?.objects("cases") ?: emptyList()
    val history = info?.objects("history") ?: emptyList()
    val families = info?.objects("families") ?: emptyList()
    val me = members.firstOrNull { it.long("id") == (user?.id ?: 0L) }
    val others = members.filter { it.long("id") != (user?.id ?: 0L) }
    val records = cases.filter { it.string("kind") in setOf("OFFER", "GUARDIAN", "REPORT", "DELETION", "AGE", "APPEAL") }
    val pendingDeletion = cases.any { it.string("kind") == "DELETION" && it.string("state") == "PENDING" }
    val pendingAge = cases.any { it.string("kind") == "AGE" && it.string("state") == "PENDING" }
    val restricted = info?.bool("suspended") == true || (info?.bool("minor") == true && info?.bool("open") != true)
    val currentFamily = families.firstOrNull { it.long("id") == info?.long("familyId") }
    fun findCase(kind: String, id: Long, state: String): Boolean =
        cases.any { it.string("kind") == kind && it.long("actorId") == (user?.id ?: 0L) && it.long("subjectId") == id && it.string("state") == state }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { SectionLabel("隐私协议") }
                EpButton(text = "刷新", onClick = { reload() }, kind = EpButtonKind.Text, small = true, loading = busy)
            }
            if (notice.isNotBlank()) {
                NoticeBanner(notice, warning = notice != "已保存")
            }
            if (busy && profile == null) {
                Spacer(Modifier.height(8.dp))
                HintText("正在读取账号状态…")
            }
            policy?.get("agreement")?.asObject?.let { agreement ->
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "版本 ${agreement.string("edition") ?: ""}",
                            color = palette.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        HintText("查看当前协议，管理家庭授权与个人数据。")
                    }
                    EpButton(text = "查看全文", onClick = { readingPolicy = true }, plain = true)
                }
            }
        }

        if (profile != null) {
        val p = profile!!
        val accountId = user?.id ?: 0L
        val householdId = user?.familyId ?: 0L
        if (p.bool("member") && !p.bool("suspended") && householdId > 0 &&
            privacyDataMatches(policy, p, accountId, householdId)
        ) {
            AiConsentCard(accountId, householdId, busy)
        }
            if (p.containsKey("member") && (p.bool("member") || p.bool("suspended") || families.isNotEmpty())) {
                SettingsCard(title = "家庭安全授权") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                currentFamily?.string("name")?.takeIf { it.isNotBlank() }
                                    ?: user?.displayName?.takeIf { it.isNotBlank() }
                                    ?: user?.username.orEmpty(),
                                color = palette.text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (currentFamily != null) {
                                HintText(user?.displayName ?: user?.username.orEmpty())
                            }
                        }
                        if (families.size > 1) {
                            SettingsSelect(
                                value = p.long("familyId").toString(),
                                options = families.map { it.long("id").toString() to (it.string("name") ?: "#${it.long("id")}") },
                                onSelect = { next ->
                                    val previous = p.long("familyId").toString()
                                    if (next != previous && !busy) {
                                        busy = true
                                        scope.launch {
                                            try {
                                                env.session.switchFamily(next.toLong(), true)
                                            } catch (e: Exception) {
                                                notice = (e as? ApiError)?.userMessage ?: "切换家庭失败，请重试"
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.padding(start = 4.dp),
                                placeholder = "切换家庭",
                            )
                        }
                        if (p.bool("open")) {
                            EpTag("已完成确认", EpTagKind.Success)
                        }
                    }
                    if (p.bool("suspended")) {
                        Spacer(Modifier.height(8.dp))
                        NoticeBanner("访问已受限，可在家庭安全页申诉。", warning = true)
                    } else if (p.bool("member") && !p.bool("consent")) {
                        Spacer(Modifier.height(8.dp))
                        HintText("开启后可按年龄组建立监护关系、处理家庭成员的安全申请。")
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().toggleable(agreed, enabled = !busy, role = Role.Checkbox) { agreed = it }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier.size(18.dp).clip(RoundedCornerShape(4.dp))
                                    .background(if (agreed) palette.brand else Color.Transparent)
                                    .border(1.dp, if (agreed) palette.brand else palette.border, RoundedCornerShape(4.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (agreed) Text("✓", color = palette.card2, fontSize = 12.sp)
                            }
                            Text("我同意开启当前家庭的安全与监护功能", color = palette.text, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            EpButton(
                                text = "开启家庭安全",
                                onClick = { act("CONSENT", note = POLICY_VERSION) },
                                kind = EpButtonKind.Primary,
                                enabled = agreed && !busy,
                            )
                        }
                    } else if (p.bool("member") && !p.bool("verified")) {
                        Spacer(Modifier.height(8.dp))
                        HintText(if (pendingAge) "等待家人确认" else "选择年龄组后，系统管理员会核对申请。儿童需由监护人当面配对。")
                        if (!pendingAge) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EpButton(text = "成年人", onClick = { act("AGE", note = "ADULT") }, plain = true)
                                EpButton(text = "未成年人", onClick = { act("AGE", note = "MINOR") }, plain = true)
                            }
                        }
                    } else if (p.bool("minor") && !p.bool("open")) {
                        Spacer(Modifier.height(8.dp))
                        HintText("由监护人在自己的设备打开家庭安全页，选择孩子并输入此码。配对码 10 分钟内有效，仅可使用一次。")
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (code.isNotBlank()) {
                                Text(code, color = palette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                            }
                            EpButton(
                                text = "生成配对码",
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    code = ""
                                    scope.launch {
                                        try {
                                            val next = env.api.post<JsonElement, JsonElement>("/store/code", buildJsonObject {})
                                            val raw = next.asObject?.string("code") ?: next.asObject?.string("data") ?: next.toString()
                                            code = raw.trim('"')
                                            reload()
                                        } catch (e: Exception) {
                                            notice = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                kind = EpButtonKind.Primary,
                            )
                        }
                    }
                    if (restricted || p.bool("consent")) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (p.bool("consent")) {
                                EpButton(text = "撤回家庭安全授权并退出", onClick = { act("REVOKE") }, kind = EpButtonKind.DangerText)
                            }
                            if (restricted) {
                                EpButton(
                                    text = "退出登录",
                                    onClick = {
                                        scope.launch {
                                            env.session.logout()
                                            onLogout()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // --- 安全 / 成员 / 申诉 ---
            val meRole = me?.string("role")
            val meAdult = me?.bool("adult") == true
            if (meRole == "OWNER" && meAdult) {
                SettingsCard(title = "邀请家人") {
                    HintText("邀请儿童时选择未成年成员。对方从注册页加入家庭后，由监护人当面配对。")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("MEMBER" to "成年成员", "CHILD" to "未成年成员").forEach { (role, label) ->
                            EpButton(
                                text = label,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            val result = env.api.post<JsonElement, JsonElement>("/store/invite/$role", buildJsonObject {})
                                            inviteCode = result.asObject?.string("code") ?: result.asObject?.string("inviteCode") ?: result.toString().trim('"')
                                        } catch (e: Exception) {
                                            notice = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                plain = true,
                                enabled = !busy,
                            )
                        }
                    }
                    if (inviteCode.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(inviteCode, color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            HintText("仅限本人使用，24 小时有效")
                        }
                    }
                }
            }

            val outside = cases.filter { row ->
                row.string("kind") in communicationOptions.keys && row.string("state") == "ACTIVE" &&
                    others.none { it.long("id") == row.long("subjectId") }
            }
            if (others.isNotEmpty() || outside.isNotEmpty()) {
                SettingsCard(title = "成员与举报") {
                    HintText("通信保护默认关闭，按账号跨家庭生效。拒收只影响新私聊，拒接只影响新来电。隐藏群聊不删除历史，取消后重新打开聊天可查看。")
                    outside.forEach { row ->
                        val key = row.string("kind").orEmpty()
                        val peer = row.long("subjectId")
                        EpButton(text = "#$peer · 取消${communicationOptions[key]}", small = true, plain = true, enabled = !busy,
                            onClick = { actRaw(key, peer, "OFF:${p.long("userId")}:${p.long("familyId")}") })
                    }
                    HintText("屏蔽后，在当前家庭的日程、任务列表和相册中隐藏这位家人的内容。其他页面和聊天不受影响。")
                    Spacer(Modifier.height(6.dp))
                    others.forEach { member ->
                        val id = member.long("id")
                        val expanded = expandedMember == id
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().epClickable { expandedMember = if (expanded) null else id }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(member.string("nickname") ?: "#$id", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                HintText("#$id")
                            }
                            if (expanded) {
                                CommunicationButtons(communicationOptions.keys.filter { findCase(it, id, "ACTIVE") }.toSet(), busy) { key, on ->
                                    val state = if (on) "ON" else "OFF"
                                    askConfirm(communicationOptions.getValue(key), "确认对这位成员${if (on) "开启" else "关闭"}此项账号级保护？") {
                                        actRaw(key, id, "$state:${p.long("userId")}:${p.long("familyId")}")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (findCase("BLOCK", id, "ACTIVE")) {
                                        EpButton(text = "解除屏蔽", onClick = { actConfirmed("UNBLOCK", id) }, plain = true, small = true)
                                    } else {
                                        EpButton(text = "屏蔽", onClick = { actConfirmed("BLOCK", id) }, plain = true, small = true)
                                    }
                                    if (meRole == "OWNER" && meAdult && member.bool("adult") && member.string("role") == "MEMBER") {
                                        EpButton(text = "邀请接任", onClick = { actConfirmed("OFFER", id) }, plain = true, small = true)
                                    }
                                    if (meAdult && member.bool("minor")) {
                                        if (findCase("GUARDIAN", id, "APPROVED") || findCase("GUARDIAN", id, "PENDING")) {
                                            EpButton(text = "撤回监护同意", onClick = { actConfirmed("RETRACT", id) }, plain = true, small = true)
                                        } else {
                                            EpButton(
                                                text = "当面配对",
                                                onClick = {
                                                    pairTarget = member
                                                    pairCode = ""
                                                    pairPassword = ""
                                                    pairChecked = false
                                                    dialogMessage = ""
                                                },
                                                kind = EpButtonKind.Primary,
                                                small = true,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SettingsSelect(
                                        value = reportReason,
                                        options = listOf("ABUSE" to "骚扰", "PRIVACY" to "泄露隐私", "HARM" to "危险内容", "SPAM" to "垃圾信息"),
                                        onSelect = { reportReason = it },
                                        modifier = Modifier.weight(1f),
                                    )
                                    EpButton(
                                        text = "举报",
                                        onClick = { actConfirmed("REPORT", id, reportReason) },
                                        kind = EpButtonKind.Danger,
                                        plain = true,
                                        small = true,
                                        enabled = !findCase("REPORT", id, "PENDING"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (records.isNotEmpty() || history.isNotEmpty()) {
                SettingsCard(title = "申请记录") {
                    records.forEach { item ->
                        val kind = item.string("kind").orEmpty()
                        val state = item.string("state").orEmpty()
                        val actorId = item.long("actorId")
                        val subjectId = item.long("subjectId")
                        val otherId = if (actorId == (user?.id ?: 0L)) subjectId else actorId
                        val nickname = others.firstOrNull { it.long("id") == otherId }?.string("nickname")
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${privacyText(kind)} · #${item.long("id")}", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    if (!nickname.isNullOrBlank()) HintText(nickname)
                                }
                                EpTag(privacyText(state), EpTagKind.Info)
                            }
                            if (kind == "OFFER" && (state == "PENDING" || state == "ACCEPTED")) {
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (actorId == (user?.id ?: 0L)) {
                                        EpButton(text = "撤回接任邀请", onClick = { actConfirmed("CANCEL") }, small = true)
                                    } else if (state == "PENDING") {
                                        EpButton(text = "拒绝", onClick = { actConfirmed("DECLINE", item.long("id")) }, small = true)
                                        EpButton(text = "同意接任", onClick = { actConfirmed("ACCEPT", item.long("id")) }, kind = EpButtonKind.Primary, small = true)
                                    }
                                }
                            }
                        }
                    }
                    history.forEach { h ->
                        val kind = h.string("kind").orEmpty()
                        val state = h.string("state").orEmpty()
                        val reference = h.long("reference").toString()
                        val hasAppeal = records.any { it.string("kind") == "APPEAL" && (it.string("note") ?: "").startsWith("$reference ") }
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${privacyText(kind)} · #$reference", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                EpTag(privacyText(state), EpTagKind.Info)
                            }
                            h.string("note")?.takeIf { it.isNotBlank() }?.let {
                                Spacer(Modifier.height(4.dp))
                                HintText(it)
                            }
                            if (kind == "NOTICE" && state == "SUSPENDED" && !hasAppeal) {
                                Spacer(Modifier.height(8.dp))
                                EpInput(
                                    value = appealText,
                                    onValueChange = { appealText = it.take(180) },
                                    placeholder = "说明情况",
                                    singleLine = false,
                                    maxLines = 3,
                                )
                                Spacer(Modifier.height(6.dp))
                                EpButton(
                                    text = "申诉",
                                    onClick = {
                                        val text = appealText.trim()
                                        if (text.isNotEmpty()) {
                                            scope.launch {
                                                try {
                                                    env.api.post<Unit, JsonElement>("/store/appeal", buildJsonObject { put("report", h.long("reference")); put("reason", text) })
                                                    appealText = ""
                                                    reload()
                                                } catch (e: Exception) {
                                                    notice = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
                                                }
                                            }
                                        }
                                    },
                                    kind = EpButtonKind.Primary,
                                    enabled = appealText.trim().isNotEmpty(),
                                )
                            }
                        }
                    }
                }
            }

            // --- 个人数据 / 导出 / 注销 ---
            SettingsCard(title = "个人数据") {
                SettingsActionLayout { textModifier, buttonModifier ->
                    Column(textModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("导出个人数据与照片", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        HintText("ZIP 含账号、家庭关系、日程、本人上传的本地原图、健康记录、个人内容和申请记录等。请妥善保管。密码、保险箱内容、家庭账本及外部存储原件不包含在内。")
                    }
                    EpButton(
                        text = "导出数据",
                        modifier = buttonModifier,
                        onClick = {
                            dialogMessage = ""
                            exportPassword = ""
                            showExportDialog = true
                        },
                        plain = true,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("账号注销", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                HintText("注销影响这个账号的所有客户端和家庭。审核前可撤回。批准后将永久删除账号、私人保险箱条目、个人健康记录及本人上传的本地照片等。家庭账本、共用日程、已发送的消息、外部存储及仍有其他引用的文件保留。接任意向 48 小时内有效。")
                val noReviewer = p.boolOrNull("hasReviewer") == false
                val canQueue = p.boolOrNull("canQueueDeletion") == true
                if (noReviewer && canQueue) {
                    HintText("当前没有其他可用的系统管理员。可先登记、查询或撤回，须经另一位管理员复核后才能删除。请保留回执，超过 7 天未处理请联系 chillyice@live.com，勿发送密码或回执。")
                }
                if (!pendingDeletion && noReviewer && !canQueue) {
                    Spacer(Modifier.height(6.dp))
                    HintText("需由另一位系统管理员复核，请先安排审核人。")
                } else if (pendingDeletion) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HintText("等待管理员审核，可在审核前撤回。", modifier = Modifier.weight(1f))
                        EpButton(text = "撤回注销申请", onClick = { actConfirmed("WITHDRAW") })
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    EpButton(
                        text = "核对注销影响",
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    val plan = env.api.get<JsonElement>("/store/preview").asObject
                                    check(!plan?.string("version").isNullOrBlank())
                                    deletePlan = plan
                                    deletePassword = ""
                                    dialogMessage = ""
                                } catch (e: Exception) {
                                    notice = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        kind = EpButtonKind.Danger,
                        plain = true,
                        loading = busy,
                    )
                }
            }
        }

        if (ticket.isNotBlank()) {
            SettingsCard(title = "查询注销进度") {
                if (receiptStatus.isNotBlank()) {
                    EpTag(receiptStatusLabel(receiptStatus), EpTagKind.Info)
                    Spacer(Modifier.height(6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EpButton(
                        text = "移除本机回执",
                        enabled = !busy,
                        onClick = {
                            settingsPrefs(context).edit().remove(receiptKey).apply()
                            ticket = ""
                            receiptStatus = ""
                        },
                        kind = EpButtonKind.DangerText,
                    )
                    EpButton(
                        text = "查询注销进度",
                        onClick = {
                            val receipt = ticket
                            busy = true
                            notice = ""
                            receiptStatus = ""
                            scope.launch {
                                try {
                                    val result = env.api.post<JsonElement, JsonElement>("/public/store/receipt", buildJsonObject { put("receipt", receipt) })
                                    if (ticket == receipt) receiptStatus = parseReceiptStatus(result)
                                } catch (e: Exception) {
                                    notice = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        plain = true,
                        enabled = !busy,
                    )
                }
            }
        }
    }

    if (readingPolicy) {
        val p = policy
        EpDialog(title = "隐私协议", onDismiss = { readingPolicy = false }, width = 720.dp) {
            if (p != null) AgreementContent(p)
        }
    }

    pairTarget?.let { member ->
        EpDialog(
            title = "当面配对",
            onDismiss = {
                if (!busy) {
                    pairTarget = null
                    dialogMessage = ""
                }
            },
            width = 400.dp,
            footer = {
                EpButton(text = "取消", onClick = { pairTarget = null }, enabled = !busy, dialog = true)
                EpButton(
                    text = "当面配对",
                    onClick = {
                        scope.launch {
                            busy = true
                            dialogMessage = ""
                            try {
                                env.api.post<Unit, JsonElement>(
                                    "/store/pair",
                                    buildJsonObject {
                                        put("child", member.long("id"))
                                        put("password", pairPassword)
                                        put("version", POLICY_VERSION)
                                        put("code", pairCode)
                                    },
                                )
                                pairTarget = null
                                reload()
                            } catch (_: Exception) {
                                dialogMessage = "操作未完成，请重试"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    kind = EpButtonKind.Primary,
                    enabled = pairChecked && pairPassword.isNotEmpty() && pairCode.length == 8 && !busy,
                    loading = busy,
                    dialog = true,
                )
            },
        ) {
            Text(member.string("nickname") ?: "", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            HintText("邀请儿童时选择未成年成员。对方从注册页加入家庭后，由监护人当面配对。")
            Spacer(Modifier.height(10.dp))
            EpInput(value = pairCode, onValueChange = { pairCode = it.filter(Char::isDigit).take(8) }, placeholder = "8 位配对码")
            Spacer(Modifier.height(8.dp))
            EpInput(value = pairPassword, onValueChange = { pairPassword = it }, placeholder = "再次输入密码", password = true)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().toggleable(pairChecked, enabled = !busy, role = Role.Checkbox) { pairChecked = it }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.size(18.dp).clip(RoundedCornerShape(4.dp))
                        .background(if (pairChecked) palette.brand else Color.Transparent)
                        .border(1.dp, if (pairChecked) palette.brand else palette.border, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (pairChecked) Text("✓", color = palette.card2, fontSize = 12.sp)
                }
                Text("我是其法定监护人，同意其使用并申请核验", color = palette.text, fontSize = 13.sp)
            }
            if (dialogMessage.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                NoticeBanner(dialogMessage, warning = true)
            }
        }
    }

    deletePlan?.let { plan ->
        EpDialog(
            title = "账号注销",
            onDismiss = { if (!busy) deletePlan = null },
            width = 420.dp,
            footer = {
                EpButton(text = "取消", onClick = { deletePlan = null }, enabled = !busy, dialog = true)
                EpButton(
                    text = "提交注销申请",
                    onClick = {
                        askConfirm("账号注销", "注销影响这个账号的所有客户端和家庭。审核前可撤回。批准后将永久删除账号、私人保险箱条目、个人健康记录及本人上传的本地照片等。家庭账本、共用日程、已发送的消息、外部存储及仍有其他引用的文件保留。接任意向 48 小时内有效。") {
                            scope.launch {
                                busy = true
                                dialogMessage = ""
                                val previous = ticket
                                val random = SecureRandom()
                                val hex = ByteArray(32).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
                                settingsPrefs(context).edit().putString(receiptKey, hex).apply()
                                ticket = hex
                                receiptStatus = ""
                                try {
                                    env.api.post<Unit, JsonElement>(
                                        "/store/deletion",
                                        buildJsonObject {
                                            put("password", deletePassword)
                                            put("version", plan.string("version").orEmpty())
                                            put("receipt", hex)
                                        },
                                    )
                                    deletePlan = null
                                    reload()
                                } catch (e: Exception) {
                                    if (shouldRestoreReceipt(e)) {
                                        settingsPrefs(context).edit().apply {
                                            if (previous.isNullOrBlank()) remove(receiptKey) else putString(receiptKey, previous)
                                        }.apply()
                                        ticket = previous
                                    }
                                    dialogMessage = (e as? ApiError)?.userMessage ?: "操作未完成，请重试"
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                    kind = EpButtonKind.Danger,
                    enabled = deletePassword.isNotBlank() && !busy,
                    loading = busy,
                    dialog = true,
                )
            },
        ) {
            plan.objects("plan").forEach { family ->
                val id = family.long("family")
                val name = families.firstOrNull { it.long("id") == id }?.string("name") ?: ""
                Text("$name · #$id", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                HintText(deletionOutcome(family.string("outcome").orEmpty(), family.long("next")))
                Spacer(Modifier.height(8.dp))
            }
            HintText("本人本地照片 ${plan.long("photos")} 张，含回收站")
            Spacer(Modifier.height(10.dp))
            EpInput(value = deletePassword, onValueChange = { deletePassword = it }, placeholder = "再次输入密码", password = true)
            if (dialogMessage.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                NoticeBanner(dialogMessage, warning = true)
            }
        }
    }

    if (showExportDialog) {
        EpDialog(
            title = "导出个人数据与照片",
            onDismiss = { if (!busy) showExportDialog = false },
            width = 400.dp,
            footer = {
                EpButton(text = "取消", onClick = { showExportDialog = false }, enabled = !busy, dialog = true)
                EpButton(
                    text = "导出数据",
                    onClick = {
                        scope.launch {
                            busy = true
                            dialogMessage = ""
                            val passwordJson = buildJsonObject { put("password", exportPassword) }.toString()
                            val result = downloadApiFile(
                                context,
                                env,
                                "/store/export",
                                method = "POST",
                                jsonBody = passwordJson,
                                filename = "ihomy-personal-${todayIso()}.zip",
                                mime = "application/zip",
                            )
                            busy = false
                            if (result.ok) {
                                showExportDialog = false
                                context.toast("导出文件已保存到 ${result.path}")
                            } else {
                                dialogMessage = result.error
                            }
                        }
                    },
                    kind = EpButtonKind.Primary,
                    enabled = exportPassword.isNotBlank() && !busy,
                    loading = busy,
                    dialog = true,
                )
            },
        ) {
            HintText("ZIP 含账号、家庭关系、日程、本人上传的本地原图、健康记录、个人内容和申请记录等。请妥善保管。密码、保险箱内容、家庭账本及外部存储原件不包含在内。")
            Spacer(Modifier.height(10.dp))
            EpInput(value = exportPassword, onValueChange = { exportPassword = it }, placeholder = "再次输入密码", password = true)
            if (dialogMessage.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                NoticeBanner(dialogMessage, warning = true)
            }
        }
    }

    pendingConfirm?.let { (title, body) ->
        EpConfirmDialog(
            title = title,
            message = body,
            onDismiss = {
                pendingConfirm = null
                pendingConfirmAction = null
            },
            onConfirm = {
                val action = pendingConfirmAction
                pendingConfirm = null
                pendingConfirmAction = null
                action?.invoke()
            },
            busy = busy,
        )
    }
}

@Composable
private fun NoticeBanner(text: String, warning: Boolean) {
    val palette = LocalPalette.current
    val bg = if (warning) palette.warning.copy(alpha = 0.12f) else palette.green.copy(alpha = 0.14f)
    val fg = if (warning) palette.warning else palette.green
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(text, color = fg, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun AgreementContent(policy: JsonObject) {
    val palette = LocalPalette.current
    val agreement = policy["agreement"]?.asObject ?: return
    val sectionsObj = agreement["sections"]?.asObject?.get("zh-CN")?.asArray
        ?: agreement["sections"]?.asObject?.get("en")?.asArray
        ?: emptyList()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HintText("版本 ${agreement.string("edition") ?: ""}" + (policy.string("region")?.let { " · $it" } ?: ""))
        sectionsObj.forEach { sectionEl ->
            val section = sectionEl.asObject ?: return@forEach
            Spacer(Modifier.height(12.dp))
            Text(section.string("title") ?: "", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            val retention = section.string("retention")
            val backupDays = policy.string("backupDays")
            if (!retention.isNullOrBlank() && !backupDays.isNullOrBlank()) {
                Text(retention.replace("{days}", backupDays), color = palette.text2, fontSize = 14.sp, lineHeight = 24.sp)
            } else {
                section.array("paragraphs").forEach { p ->
                    val text = (p as? JsonPrimitive)?.content ?: p.toString()
                    Text(text, color = palette.text2, fontSize = 14.sp, lineHeight = 24.sp)
                }
            }
        }
    }
}

private fun privacyText(key: String): String = when (key) {
    "BLOCK" -> "屏蔽"
    "UNBLOCK" -> "解除屏蔽"
    "REPORT" -> "举报"
    "OFFER" -> "邀请接任"
    "ACCEPT" -> "同意接任"
    "DECLINE" -> "拒绝"
    "CANCEL" -> "撤回接任邀请"
    "GUARDIAN" -> "监护同意"
    "RETRACT" -> "撤回监护同意"
    "PAIR" -> "当面配对"
    "DELETION" -> "账号注销"
    "WITHDRAW" -> "撤回注销申请"
    "AGE" -> "年龄组确认"
    "APPEAL" -> "申诉"
    "NOTICE" -> "处理通知"
    "CONSENT" -> "开启家庭安全"
    "REVOKE" -> "撤回家庭安全授权并退出"
    "ADULT" -> "成年人"
    "MINOR" -> "未成年人"
    "CHILD" -> "未成年成员"
    "MEMBER" -> "成年成员"
    "SUSPENDED" -> "已限制访问"
    "APPROVED" -> "已核验"
    "PENDING" -> "等待复核或回应"
    "ACCEPTED" -> "已同意，尚未移交"
    "DECLINED" -> "已拒绝"
    "REVOKED" -> "已撤回"
    "CANCELLED" -> "已取消"
    "RESOLVED" -> "已处理"
    "ACTIVE" -> "生效中"
    "DONE" -> "已完成"
    "REJECTED" -> "已拒绝"
    "ABUSE" -> "骚扰"
    "PRIVACY" -> "泄露隐私"
    "HARM" -> "危险内容"
    "SPAM" -> "垃圾信息"
    else -> key
}

private fun deletionOutcome(outcome: String, id: Long): String = when (outcome) {
    "TRANSFER" -> "家庭将移交给成员 #$id"
    "DELETE" -> "家庭及其中内容将被删除"
    "KEEP" -> "家庭保留，其他成员不受影响"
    "TRANSFER_OWNER" -> "家长身份将移交给成员 #$id"
    else -> outcome.replace("{id}", id.toString())
}
