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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate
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
    var customLabels by remember { mutableStateOf(emptyList<String>()) }
    var showLabelDialog by remember { mutableStateOf(false) }
    var newLabelName by remember { mutableStateOf("") }
    val t = rememberSettingsLanguage()
    val presets = (listOf(t("爸爸", "Dad"), t("妈妈", "Mom")) + customLabels + label).filter { it.isNotBlank() }.distinct()
    var pickingColor by remember { mutableStateOf(false) }
    var pickingBirthday by remember { mutableStateOf(false) }
    var settingPresence by remember { mutableStateOf(false) }
    var profileUnavailable by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    val labelColors = listOf("#C9807A", "#D7B17B", "#A4B18B", "#8B9DC3", "#B79AC9", "#7FA8A0")

    LaunchedEffect(retry) {
        loading = true
        val profile = async { runCatching { env.api.get<JsonElement>("/profile") }.getOrNull()?.asObject }
        val labels = async { runCatching { env.api.get<JsonElement>("/profile/label") }.getOrNull()?.asObject }
        val p = profile.await()
        val l = labels.await()
        profileUnavailable = p == null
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
                if (url.isNullOrBlank()) error(t("上传失败", "Upload failed"))
                avatar = url
                context.toast(t("头像已上传，点击保存资料生效", "Photo uploaded. Save your profile to apply it."))
            } catch (e: Exception) {
                context.toast(t("上传失败", "Upload failed"))
            }
        }
    }

    fun setPresence(next: String) {
        if (settingPresence || saving || loading || next == presenceStatus) return
        settingPresence = true
        val previous = presenceStatus
        presenceStatus = next
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>("/member/presence", buildJsonObject { put("status", next) })
                if (user != null) env.session.updateProfile(user, user.nickname, user.avatar, next)
                context.toast(t("状态已更新", "Status updated"))
            } catch (_: Exception) {
                presenceStatus = previous
                context.toast(t("状态更新失败", "Could not update status"))
            } finally {
                settingPresence = false
            }
        }
    }

    fun saveProfile() {
        if (saving || loading || settingPresence || profileUnavailable) return
        if (label.isNotBlank() && !Regex("^#[0-9a-fA-F]{6}$").matches(labelColor)) {
            context.toast(t("请输入六位颜色值，例如 #C9807A", "Enter a color such as #C9807A"))
            return
        }
        saving = true
        scope.launch {
            try {
                val updated = env.api.put<JsonElement, JsonElement>(
                    "/profile",
                    buildJsonObject {
                        put("nickname", nickname)
                        put("avatar", avatar)
                        if (birthday.isBlank()) put("birthday", JsonNull) else put("birthday", birthday)
                        put("gender", gender.toIntOrNull() ?: 0)
                    },
                ).asObject
                if (user != null) {
                    env.session.updateProfile(
                        user,
                        updated?.string("nickname") ?: nickname,
                        updated?.string("avatar") ?: avatar,
                        presenceStatus,
                    )
                }
                if (label.isNotBlank()) {
                    env.api.put<JsonElement, JsonElement>(
                        "/profile/label",
                        buildJsonObject {
                            put("label", label)
                            put("color", labelColor)
                        },
                    )
                }
                context.toast(t("资料已保存", "Profile saved"))
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: t("保存失败", "Save failed"))
            } finally {
                saving = false
            }
        }
    }

    fun clearLabel() {
        scope.launch {
            try {
                env.api.delete<Unit>("/profile/label")
                label = ""
                context.toast(t("已取消身份标签", "Label removed"))
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: t("操作失败", "Action failed"))
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsCard(title = t("个人资料", "Profile")) {
            if (profileUnavailable) {
                HintText(t("个人资料读取失败，重新加载后才能保存。", "Could not load your profile. Reload to save changes."))
                EpButton(text = t("重试", "Retry"), onClick = { retry++ }, loading = loading)
            }
            EpField(label = t("昵称", "Nickname")) {
                EpInput(value = nickname, onValueChange = { nickname = it })
            }
            EpField(label = t("头像", "Profile photo")) {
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
                                contentDescription = t("头像", "Profile photo"),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(80.dp).clip(CircleShape),
                            )
                        } else {
                            androidx.compose.material3.Text(
                                text = t("点击上传头像", "Upload photo"),
                                color = palette.text2,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                    if (avatar.isNotBlank()) {
                        EpButton(text = t("移除", "Remove"), onClick = { avatar = "" }, kind = EpButtonKind.DangerText, small = true)
                    }
                }
            }
            EpField(label = t("生日", "Birthday")) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    top.ihomy.app.nativeclient.features.health.HealthDatePickerField(
                        value = birthday,
                        onOpen = { pickingBirthday = true },
                        modifier = Modifier.weight(1f).semantics { contentDescription = t("选择生日", "Choose birthday") },
                        placeholder = "",
                        enabled = !loading,
                    )
                    if (birthday.isNotBlank()) {
                        EpButton(text = t("清空", "Clear"), onClick = { birthday = "" }, kind = EpButtonKind.Text, small = true)
                    }
                }
            }
            EpField(label = t("性别", "Gender")) {
                SettingsRadioRow(
                    options = listOf("0" to t("保密", "Private"), "1" to t("男", "Male"), "2" to t("女", "Female")),
                    value = gender,
                    onSelect = { gender = it },
                )
            }
            EpField(label = t("我的状态", "Status")) {
                SettingsRadioRow(
                    options = listOf(
                        "ONLINE" to t("在线", "Online"),
                        "BUSY" to t("忙碌", "Busy"),
                        "AWAY" to t("离开", "Away"),
                    ),
                    value = presenceStatus,
                    onSelect = { setPresence(it) },
                )
            }
            EpField(label = t("身份标签", "Label")) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsSelect(
                            value = label,
                            options = presets.map { it to it },
                            onSelect = { label = it },
                            modifier = Modifier.weight(1f),
                            placeholder = t("选择标签", "Select label"),
                            clearable = true,
                            onClear = { if (label.isNotBlank()) clearLabel() },
                        )
                        EpButton(text = t("+ 新建标签", "+ New label"), onClick = { showLabelDialog = true })
                    }
                    val preview = runCatching { Color(android.graphics.Color.parseColor(labelColor)) }.getOrDefault(Color(0xFFC9807A))
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(6.dp))
                            .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                            .semantics { contentDescription = t("标签颜色", "Label color") + " " + labelColor }
                            .epClickable { pickingColor = !pickingColor }
                            .padding(5.dp)
                            .background(preview, RoundedCornerShape(3.dp)),
                    )
                    if (pickingColor) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            labelColors.forEach { color ->
                                val parsed = Color(android.graphics.Color.parseColor(color))
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(parsed)
                                        .border(1.dp, if (labelColor.equals(color, true)) palette.text else palette.border, CircleShape)
                                        .semantics { contentDescription = color }
                                        .epClickable { labelColor = color },
                                )
                            }
                        }
                        EpInput(
                            value = labelColor, onValueChange = { labelColor = it },
                            placeholder = "#C9807A", maxLength = 7,
                        )
                    }
                    if (label.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EpTag(text = label, kind = EpTagKind.Label, color = runCatching { Color(android.graphics.Color.parseColor(labelColor)) }.getOrNull())
                            EpButton(text = t("取消", "Cancel"), onClick = { clearLabel() }, kind = EpButtonKind.DangerText, small = true)
                        }
                    }
                }
            }
            EpField(label = t("语言", "Language")) {
                SettingsRadioRow(
                    options = listOf("zh-CN" to "中文", "en" to "English"),
                    value = t.locale,
                    onSelect = {
                        settingsPrefs(context).edit().putString("locale", it).apply()
                    },
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                EpButton(
                    text = t("保存资料", "Save profile"),
                    onClick = { saveProfile() },
                    kind = EpButtonKind.Primary,
                    loading = saving,
                    enabled = !loading && !settingPresence && !profileUnavailable,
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
                    androidx.compose.material3.Text(t("账号与家庭安全", "Account and family safety"), color = palette.text, fontSize = 15.sp)
                    androidx.compose.material3.Text(
                        t("查看隐私协议、管理监护授权与个人数据", "Privacy policy, parental consent and personal data"),
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
                EpGlyphIcon(EpGlyph.ArrowRight, palette.leafInk, size = 16.dp)
            }
        }

        SettingsCard(title = t("退出登录", "Sign out")) {
            EpButton(
                text = t("退出登录", "Sign out"),
                onClick = onLogoutRequest,
                kind = EpButtonKind.Danger,
                plain = true,
            )
        }
    }

    if (pickingBirthday) {
        DisposableEffect(context) {
            val date = runCatching { LocalDate.parse(birthday) }.getOrDefault(LocalDate.now())
            val picker = android.app.DatePickerDialog(
                context,
                { _, year, month, day ->
                    birthday = LocalDate.of(year, month + 1, day).toString()
                },
                date.year, date.monthValue - 1, date.dayOfMonth,
            )
            picker.setOnDismissListener { pickingBirthday = false }
            picker.show()
            onDispose { picker.dismiss() }
        }
    }
    if (showLabelDialog) {
        EpDialog(
            title = t("新建标签", "New label"),
            onDismiss = { showLabelDialog = false },
            width = 360.dp,
            footer = {
                EpButton(text = t("取消", "Cancel"), onClick = { showLabelDialog = false }, dialog = true)
                EpButton(
                    text = t("确定", "OK"),
                    onClick = {
                        val name = newLabelName.trim()
                        if (name.isEmpty()) {
                            context.toast(t("选择标签", "Select label"))
                        } else {
                            if (!presets.contains(name)) customLabels = customLabels + name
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
                maxLength = 20,
                onValueChange = { newLabelName = it },
                placeholder = t("选择标签", "Select label"),
                onSubmit = {
                    val name = newLabelName.trim()
                    if (name.isNotEmpty()) {
                        if (!presets.contains(name)) customLabels = customLabels + name
                        label = name
                        newLabelName = ""
                        showLabelDialog = false
                    }
                },
            )
        }
    }
}
