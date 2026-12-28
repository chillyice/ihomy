package top.ihomy.app.nativeclient.features.settings

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.epClickable

internal val communicationOptions = mapOf("DM_DENY" to "拒收私聊", "CALL_DENY" to "拒接来电", "ROOM_HIDE" to "隐藏群聊消息")

@Composable
internal fun ContentReportButton(kind: String, id: Long, author: Long?, onDark: Boolean = false) {
    val env = LocalEnvironment.current
    val user = env.session.currentUserSnapshot() ?: return
    val family = user.familyId ?: return
    if (id <= 0 || author == user.id || !env.session.isLoggedIn) return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var show by remember(kind, id, user.id, family) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    if (onDark) {
        Text("举报", color = Color.White, fontSize = 13.sp, modifier = Modifier.epClickable { if (!busy) show = true }.padding(8.dp))
    } else {
        EpButton(text = "举报", onClick = { show = true }, enabled = !busy, plain = true, small = true)
    }
    if (show) EpDialog(title = "举报内容", onDismiss = { show = false }, width = 360.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("选择原因后提交给系统审核人。工单仅关联内容类型、编号和相关账号，不附正文或照片，不会自动屏蔽。")
            for ((code, title) in listOf("ABUSE" to "骚扰", "SPAM" to "垃圾信息", "PRIVACY" to "泄露隐私", "HARM" to "危险内容")) {
                EpButton(text = title, plain = true, enabled = !busy, onClick = {
                    show = false
                    busy = true
                    scope.launch {
                        try {
                            env.api.post<Unit, JsonElement>("/store/actions", buildJsonObject {
                                put("action", "REPORT_CONTENT")
                                put("target", id)
                                put("note", "$code:$kind:${user.id}:$family")
                            })
                            Toast.makeText(context, "已提交举报，可在账号管理中查看进度", Toast.LENGTH_SHORT).show()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            Toast.makeText(context, "请检查安全守护、访问权限和待处理举报", Toast.LENGTH_SHORT).show()
                        } finally {
                            busy = false
                        }
                    }
                })
            }
            EpButton(text = "取消", plain = true, onClick = { show = false })
        }
    }
}

@Composable
internal fun CommunicationButtons(active: Set<String>, busy: Boolean, change: (String, Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((key, label) in communicationOptions) {
            val enabled = key in active
            EpButton(text = if (enabled) "取消$label" else label, onClick = { change(key, !enabled) },
                enabled = !busy, plain = !enabled, small = true)
        }
    }
}

@Composable
internal fun ChatProtection(peer: Long) {
    val env = LocalEnvironment.current
    val user = env.session.currentUserSnapshot() ?: return
    val family = user.familyId ?: return
    val scope = rememberCoroutineScope()
    var expanded by remember(peer, user.id, family) { mutableStateOf(false) }
    var selected by remember(peer, user.id, family) { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    if (!expanded) {
        EpButton(text = "通信保护", enabled = !busy, plain = true, onClick = {
            busy = true
            scope.launch {
                try {
                    val profile = env.api.get<JsonObject>("/store/profile")
                    check(profile["userId"]?.jsonPrimitive?.longOrNull == user.id &&
                        profile["familyId"]?.jsonPrimitive?.longOrNull == family)
                    selected = profile["cases"]?.jsonArray.orEmpty().mapNotNull { item ->
                        val row = item.jsonObject
                        if (row["subjectId"]?.jsonPrimitive?.longOrNull == peer &&
                            row["state"]?.jsonPrimitive?.content == "ACTIVE") row["kind"]?.jsonPrimitive?.content else null
                    }.toSet()
                    expanded = true
                    hint = ""
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    hint = "无法读取通信设置，请稍后重试"
                } finally { busy = false }
            }
        })
    } else {
        Text("仅对这位成员生效，跨家庭同步。不删除历史，取消隐藏后重新打开聊天可查看。", fontSize = 13.sp)
        CommunicationButtons(selected, busy) { key, on ->
            busy = true
            scope.launch {
                try {
                    val state = if (on) "ON" else "OFF"
                    env.api.post<Unit, JsonElement>("/store/actions", buildJsonObject {
                        put("action", key)
                        put("target", peer)
                        put("note", "$state:${user.id}:$family")
                    })
                    selected = if (on) selected + key else selected - key
                    hint = "已更新，重新进入聊天可刷新历史"
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    hint = "未确认保存，请在账号管理中检查安全守护与设置"
                } finally { busy = false }
            }
        }
    }
    if (hint.isNotEmpty()) Text(hint, fontSize = 13.sp)
}
