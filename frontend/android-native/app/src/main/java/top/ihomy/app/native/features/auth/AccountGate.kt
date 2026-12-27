package top.ihomy.app.nativeclient.features.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionStore
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.settings.SettingsPrivacyPanel

/** 不在本机记住同意状态。只有当前会话的 GET 结果或本人提交成功才会放行。 */
internal class AccountGate(
    private val api: ApiClient,
    private val session: SessionStore,
    val generation: Long = session.sessionGeneration,
) {
    enum class Phase { Checking, Ready, Offline, Review, Failed, Restricted }

    var phase by mutableStateOf(Phase.Checking)
        private set
    var policy by mutableStateOf<PrivacyPolicy?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    private var revision = 0

    val showPages get() = phase == Phase.Ready || phase == Phase.Offline
    private fun current(run: Int) = revision == run && generation == session.sessionGeneration

    suspend fun reload(allowOffline: Boolean = false) {
        if (session.sessionGeneration != generation) return
        val run = ++revision
        val restricted = phase == Phase.Restricted
        val canOpenOffline = allowOffline && (phase == Phase.Checking || phase == Phase.Offline)
        if (!allowOffline || phase != Phase.Offline) phase = Phase.Checking
        policy = null
        saving = false
        try {
            val userId = session.currentUserSnapshot()?.id
            val data = api.get<JsonObject>("/store/agreement")
            if (!current(run)) return
            val pending = pendingAgreement(data, userId)
            if (pending == null && restricted) api.get<Unit>("/auth/me")
            if (!current(run)) return
            policy = pending
            phase = if (pending == null) Phase.Ready else Phase.Review
            if (pending == null) api.resolveBoundary(generation, 40322)
            if (restricted) api.resolveBoundary(generation, 40321)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!current(run)) return
            phase = when {
                restricted || (e is ApiError.Business && e.code == 40321) -> Phase.Restricted
                canOpenOffline && e is ApiError.Transport -> Phase.Offline
                else -> Phase.Failed
            }
        }
    }

    fun restrict() {
        revision++
        saving = false
        policy = null
        phase = Phase.Restricted
    }

    suspend fun accept(checked: Boolean, version: String) {
        if (!checked || saving || phase != Phase.Review || policy?.agreement?.version != version ||
            version.isBlank() || session.sessionGeneration != generation) return
        val run = ++revision
        saving = true
        try {
            api.post<Unit, JsonObject>("/store/agreement", buildJsonObject {
                put("accepted", true)
                put("version", version)
            })
            if (!current(run)) return
            api.resolveBoundary(generation, 40322)
            phase = Phase.Ready
            policy = null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 协议可能已换版。重新读取后须重新勾选，不能重放旧确认。
            if (current(run)) reload()
        } finally {
            if (current(run)) saving = false
        }
    }
}

@Composable
internal fun rememberAccountGate(env: AppEnvironment, session: SessionState): AccountGate? {
    if (session !is SessionState.Authenticated) return null
    val gate = remember(env, env.session.sessionGeneration, session.user?.id, session.user?.familyId) {
        AccountGate(env.api, env.session)
    }
    val issue by env.api.accountBoundary.collectAsState()
    val code = issue?.takeIf { it.first == gate.generation }?.second
    LaunchedEffect(gate, code) {
        when (code) {
            40321 -> gate.restrict()
            40322 -> if (gate.phase != AccountGate.Phase.Review) gate.reload()
            else -> if (gate.phase == AccountGate.Phase.Checking) gate.reload(allowOffline = true)
        }
        while (gate.phase == AccountGate.Phase.Offline) {
            delay(30_000)
            if (gate.phase != AccountGate.Phase.Offline) break
            gate.reload(allowOffline = true)
        }
    }
    return gate
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountBoundaryScreen(gate: AccountGate) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val logout: () -> Unit = { env.scope.launch { env.session.logout() } }
    val retry: () -> Unit = { scope.launch { gate.reload() } }
    val shape = RoundedCornerShape(18.dp)
    val policy = gate.policy
    val restricted = gate.phase == AccountGate.Phase.Restricted
    Box(
        Modifier.fillMaxSize().paperGround(palette).safeDrawingPadding().padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = if (restricted) 800.dp else 540.dp).fillMaxWidth()
                .background(palette.card, shape).border(1.dp, palette.border, shape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (restricted) "账号与家庭安全" else "隐私协议", color = palette.text,
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (restricted) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    // 面板的撤销和注销操作已由面板本身清除会话。
                    SettingsPrivacyPanel(onLogout = {})
                }
            } else if (policy != null) {
                Text("请阅读新版协议，同意后即可继续使用 ihomy。", color = palette.text2, fontSize = 13.sp)
                key(policy.agreement.version) {
                    Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                        .background(palette.bg, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState()).padding(14.dp)) {
                        AgreementContent(policy)
                    }
                }
            } else {
                Text("暂时无法确认协议版本，请检查网络后重试。", color = palette.text2, fontSize = 14.sp)
            }
            var checked by remember(policy) { mutableStateOf(false) }
            if (policy != null) {
                Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !gate.saving,
                    role = Role.Checkbox, onValueChange = { checked = it }),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, onCheckedChange = null, enabled = !gate.saving,
                        colors = CheckboxDefaults.colors(checkedColor = palette.leafInk,
                            uncheckedColor = palette.text3, checkmarkColor = palette.card))
                    Text("我已阅读并同意《隐私协议》", color = palette.text, fontSize = 14.sp)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EpButton(if (policy != null) "不同意，退出登录" else "退出登录", onClick = logout,
                    enabled = !gate.saving, dialog = true)
                if (policy != null) {
                    EpButton("同意并继续", onClick = {
                        scope.launch { gate.accept(checked, policy.agreement.version) }
                    }, kind = EpButtonKind.Primary, enabled = checked, loading = gate.saving, dialog = true)
                } else {
                    EpButton(if (restricted) "重新检查" else "重新加载", onClick = retry,
                        kind = EpButtonKind.Primary, dialog = true)
                }
            }
        }
    }
}
