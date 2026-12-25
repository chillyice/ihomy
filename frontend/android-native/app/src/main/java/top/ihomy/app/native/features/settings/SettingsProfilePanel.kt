package top.ihomy.app.nativeclient.features.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

@Composable
internal fun SettingsProfilePanel(
    onOpenPrivacy: () -> Unit,
    onLogoutRequest: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val user = env.session.currentUserSnapshot()

    var nickname by remember { mutableStateOf(user?.displayName.orEmpty()) }
    var avatar by remember { mutableStateOf(user?.avatar.orEmpty()) }
    var birthday by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("0") }
    var presenceStatus by remember { mutableStateOf(user?.presenceStatus?.takeIf { it.isNotBlank() } ?: "ONLINE") }
    var label by remember { mutableStateOf("") }
    var labelColor by remember { mutableStateOf("#C9807A") }
    var presets by remember { mutableStateOf(listOf("爸爸", "妈妈")) }
    var showLabelDialog by remember { mutableStateOf(false) }
    var newLabelName by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(settingsPrefs(context).getString("locale", "zh-CN") ?: "zh-CN") }
    var saving by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    val labelColors = listOf("#C9807A", "#D7B17B", "#A4B18B", "#8B9DC3", "#B79AC9", "#7FA8A0")

    LaunchedEffect(Unit) {
        loading = true
        val p = runCatching { env.api.get<JsonElement>("/profile") }.getOrNull()?.asObject
        val l = runCatching { env.api.get<JsonElement>("/profile/label") }.getOrNull()?.asObject
        if (p != null) {
            nickname = p.string("nickname") ?: nickname
            avatar = p.string("avatar") ?: ""
            birthday = formatDate(p.string("birthday"))
            gender = p.intOrNull("gender")?.toString() ?: "0"
            val presence = p.string("presenceStatus")
            if (!presence.isNullOrBlank()) presenceStatus = presence
        }
        if (l != null) {
            label = l.string("label") ?: ""
            labelColor = l.string("color") ?: "#C9807A"
        }
        loading = false
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val data = uploadUriToApi(context, env, "/file/upload", uri)?.asObject
                val url = data?.string("url") ?: data?.string("path")
                if (url.isNullOrBlank()) error("上传失败")
                avatar = url
                context.toast("头像已上传，点击保存资料生效")
            } catch (e: Exception) {
                context.toast("上传失败")
            }
        }
    }

    fun setPresence(next: String) {
        val previous = presenceStatus
        presenceStatus = next
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>("/member/presence", buildJsonObject { put("status", next) })
                context.toast("状态已更新")
            } catch (_: Exception) {
                presenceStatus = previous
                context.toast("状态更新失败")
            }
        }
    }

    fun saveProfile() {
        if (saving) return
        saving = true
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>(
                    "/profile",
                    buildJsonObject {
                        put("nickname", nickname)
                        put("avatar", avatar)
                        if (birthday.isBlank()) put("birthday", JsonNull) else put("birthday", birthday)
                        put("gender", gender.toIntOrNull() ?: 0)
                    },
                )
                if (label.isNotBlank()) {
                    env.api.put<JsonElement, JsonElement>(
                        "/profile/label",
                        buildJsonObject {
                            put("label", label)
                            put("color", labelColor)
                        },
                    )
                }
                context.toast("资料已保存")
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    fun clearLabel() {
        scope.launch {
            try {
                env.api.delete<JsonElement>("/profile/label")
                label = ""
                context.toast("已取消身份标签")
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "操作失败")
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsCard(title = "个人资料") {
            EpField(label = "昵称") {
                EpInput(value = nickname, onValueChange = { nickname = it })
            }
            EpField(label = "头像") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(palette.bg2)
                            .border(1.dp, palette.border, CircleShape)
                            .epClickable { avatarPicker.launch("image/*") },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (avatar.isNotBlank()) {
                            AsyncImage(
                                model = AppConfig.fileUrl(avatar),
                                contentDescription = "头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(80.dp).clip(CircleShape),
                            )
                        } else {
                            androidx.compose.material3.Text(
                                text = "点击上传头像",
                                color = palette.text2,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                    if (avatar.isNotBlank()) {
                        EpButton(text = "移除", onClick = { avatar = "" }, kind = EpButtonKind.DangerText, small = true)
                    }
                }
            }
            EpField(label = "生日") {
                EpInput(value = birthday, onValueChange = { birthday = it.take(10) }, placeholder = "YYYY-MM-DD")
            }
            EpField(label = "性别") {
                SettingsRadioRow(
                    options = listOf("0" to "保密", "1" to "男", "2" to "女"),
                    value = gender,
                    onSelect = { gender = it },
                )
            }
            EpField(label = "我的状态") {
                SettingsRadioRow(
                    options = listOf(
                        "ONLINE" to "在线",
                        "BUSY" to "忙碌",
                        "AWAY" to "离开",
                    ),
                    value = presenceStatus,
                    onSelect = { setPresence(it) },
                )
            }
            EpField(label = "身份标签") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsSelect(
                            value = label,
                            options = presets.map { it to it },
                            onSelect = { label = it },
                            modifier = Modifier.weight(1f),
                            placeholder = "选择标签",
                            clearable = true,
                            onClear = { if (label.isNotBlank()) clearLabel() },
                        )
                        EpButton(text = "+ 新建标签", onClick = { showLabelDialog = true })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        labelColors.forEach { color ->
                            val parsed = runCatching { Color(android.graphics.Color.parseColor(color)) }.getOrDefault(Color(0xFFC9807A))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(parsed)
                                    .border(
                                        if (labelColor.equals(color, ignoreCase = true)) 2.dp else 1.dp,
                                        if (labelColor.equals(color, ignoreCase = true)) palette.text else palette.border,
                                        CircleShape,
                                    )
                                    .epClickable { labelColor = color },
                            )
                        }
                        EpInput(
                            value = labelColor,
                            onValueChange = { labelColor = it },
                            modifier = Modifier.weight(1f),
                            placeholder = "#C9807A",
                        )
                    }
                    if (label.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EpTag(text = label, kind = EpTagKind.Label, color = runCatching { Color(android.graphics.Color.parseColor(labelColor)) }.getOrNull())
                            EpButton(text = "取消", onClick = { clearLabel() }, kind = EpButtonKind.DangerText, small = true)
                        }
                    }
                }
            }
            EpField(label = "语言") {
                SettingsRadioRow(
                    options = listOf("zh-CN" to "中文", "en" to "English"),
                    value = language,
                    onSelect = {
                        language = it
                        settingsPrefs(context).edit().putString("locale", it).apply()
                    },
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                EpButton(
                    text = "保存资料",
                    onClick = { saveProfile() },
                    kind = EpButtonKind.Primary,
                    loading = saving,
                    enabled = !loading,
                )
            }
        }

        SettingsCard(
            modifier = Modifier.epClickable { onOpenPrivacy() },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.leafWash),
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(EpGlyph.Lock, palette.leafInk, size = 20.dp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.material3.Text("账号与家庭安全", color = palette.text, fontSize = 15.sp)
                    androidx.compose.material3.Text(
                        "查看隐私协议、管理监护授权与个人数据",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
                EpGlyphIcon(EpGlyph.ArrowRight, palette.leafInk, size = 16.dp)
            }
        }

        SettingsCard(title = "退出登录") {
            EpButton(
                text = "退出登录",
                onClick = onLogoutRequest,
                kind = EpButtonKind.Danger,
                plain = true,
            )
        }
    }

    if (showLabelDialog) {
        EpDialog(
            title = "新建标签",
            onDismiss = { showLabelDialog = false },
            width = 360.dp,
            footer = {
                EpButton(text = "取消", onClick = { showLabelDialog = false }, dialog = true)
                EpButton(
                    text = "确定",
                    onClick = {
                        val name = newLabelName.trim()
                        if (name.isEmpty()) {
                            context.toast("选择标签")
                        } else {
                            if (!presets.contains(name)) presets = presets + name
                            label = name
                            newLabelName = ""
                            showLabelDialog = false
                        }
                    },
                    kind = EpButtonKind.Primary,
                    enabled = newLabelName.trim().isNotEmpty(),
                    dialog = true,
                )
            },
        ) {
            EpInput(
                value = newLabelName,
                onValueChange = { newLabelName = it },
                placeholder = "选择标签",
                onSubmit = {
                    val name = newLabelName.trim()
                    if (name.isNotEmpty()) {
                        if (!presets.contains(name)) presets = presets + name
                        label = name
                        newLabelName = ""
                        showLabelDialog = false
                    }
                },
            )
        }
    }
}
