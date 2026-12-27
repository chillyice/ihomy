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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDateTimeField
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.parseComposeHexColor
import top.ihomy.app.nativeclient.core.net.ApiError

internal enum class ProfileInputError { NICKNAME, LABEL, COLOR }

private const val DEFAULT_PROFILE_COLOR = "#C9807A"
private val profileColorPattern = Regex("^#[0-9a-fA-F]{6}$")

internal fun profileMatchesUser(user: AuthUser, data: JsonObject, isLabel: Boolean = false): Boolean =
    data.longOrNull(if (isLabel) "userId" else "id") == user.id && data.longOrNull("familyId") == user.familyId

internal fun validateProfile(nickname: String, label: String, color: String): ProfileInputError? = when {
    nickname.trim().length !in 1..50 -> ProfileInputError.NICKNAME
    label.trim().length > 20 -> ProfileInputError.LABEL
    label.isNotBlank() && !profileColorPattern.matches(color) -> ProfileInputError.COLOR
    else -> null
}

internal fun profilePayload(nickname: String, avatar: String, birthday: String, gender: String) = buildJsonObject {
    put("nickname", nickname.trim())
    put("avatar", avatar)
    if (birthday.isBlank()) put("birthday", JsonNull) else put("birthday", birthday)
    put("gender", gender.toIntOrNull() ?: 0)
}

internal enum class ProfileLabelAction { KEEP, REMOVE, WRITE }

internal fun profileLabelAction(
    saved: String?,
    savedColor: String,
    draft: String,
    color: String,
    uncertain: Boolean = false,
): ProfileLabelAction = when {
    saved == null -> ProfileLabelAction.KEEP
    draft.isBlank() -> if (saved.isBlank() && !uncertain) ProfileLabelAction.KEEP else ProfileLabelAction.REMOVE
    !uncertain && draft.trim() == saved && color.equals(savedColor, true) -> ProfileLabelAction.KEEP
    else -> ProfileLabelAction.WRITE
}

@Composable
internal fun SettingsProfilePanel(
    onOpenPrivacy: () -> Unit,
    onLogoutRequest: () -> Unit,
) {
    val session = LocalEnvironment.current.session
    val state by session.state.collectAsState()
    val user = (state as? SessionState.Authenticated)?.user ?: return
    val generation = session.sessionGeneration
    // 家庭身份标签和选图结果都不能随资料页复用到另一会话。
    key(generation, user.id, user.familyId) {
        SettingsProfileForm(user, generation, onOpenPrivacy, onLogoutRequest)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsProfileForm(
    user: AuthUser,
    generation: Long,
    onOpenPrivacy: () -> Unit,
    onLogoutRequest: () -> Unit,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val t = rememberSettingsLanguage()

    fun currentUser(): AuthUser? = env.session.currentUserSnapshot()?.takeIf {
        env.session.isLoggedIn && generation == env.session.sessionGeneration &&
            it.id == user.id && it.familyId == user.familyId
    }

    var nickname by remember { mutableStateOf("") }
    var avatar by remember { mutableStateOf("") }
    var birthday by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("0") }
    var presenceStatus by remember { mutableStateOf(user.presenceStatus?.takeIf { it.isNotBlank() } ?: "ONLINE") }
    var label by remember { mutableStateOf("") }
    var labelColor by remember { mutableStateOf(DEFAULT_PROFILE_COLOR) }
    // null 表示还没取得标签，空串表示已确认这个家庭没有标签。
    var savedLabel by remember { mutableStateOf<String?>(null) }
    var savedColor by remember { mutableStateOf(DEFAULT_PROFILE_COLOR) }
    var labelUnavailable by remember { mutableStateOf(false) }
    var labelRetry by remember { mutableStateOf(0) }
    var labelUncertain by remember { mutableStateOf(false) }
    var customLabels by remember { mutableStateOf(emptyList<String>()) }
    var showLabelDialog by remember { mutableStateOf(false) }
    var newLabelName by remember { mutableStateOf("") }
    val presets = (listOf(t("爸爸", "Dad"), t("妈妈", "Mom")) + customLabels + savedLabel.orEmpty() + label)
        .filter { it.isNotBlank() }.distinct()
    var pickingColor by remember { mutableStateOf(false) }
    var pickingBirthday by remember { mutableStateOf(false) }
    var pickingAvatar by remember { mutableStateOf(false) }
    var avatarUri by remember { mutableStateOf<Uri?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var settingPresence by remember { mutableStateOf(false) }
    var profileUnavailable by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    val labelColors = listOf("#C9807A", "#D7B17B", "#A4B18B", "#8B9DC3", "#B79AC9", "#7FA8A0")

    fun canEdit() = !loading && !profileUnavailable && !saving && !settingPresence && !pickingAvatar &&
        !uploading && avatarUri == null && currentUser() != null
    val editable = canEdit()

    LaunchedEffect(retry) {
        loading = true
        try {
            if (currentUser() == null) return@LaunchedEffect
            val p = env.api.get<JsonObject>("/profile")
            if (currentUser() == null) return@LaunchedEffect
            check(profileMatchesUser(user, p))
            nickname = p.string("nickname").orEmpty()
            avatar = p.string("avatar").orEmpty()
            birthday = formatDate(p.string("birthday"))
            gender = p.intOrNull("gender")?.toString() ?: "0"
            presenceStatus = p.string("presenceStatus")?.takeIf { it.isNotBlank() } ?: presenceStatus
            profileUnavailable = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (currentUser() != null) profileUnavailable = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(labelRetry) {
        labelUnavailable = false
        try {
            if (currentUser() == null) return@LaunchedEffect
            val result = try {
                env.api.get<JsonObject>("/profile/label")
            } catch (_: ApiError.EmptyData) {
                // 仅这个接口的成功空值表示当前家庭还没有身份标签。
                null
            }
            if (currentUser() == null) return@LaunchedEffect
            check(result == null || profileMatchesUser(user, result, isLabel = true))
            label = result?.string("label").orEmpty().trim()
            labelColor = result?.string("color")?.takeIf { profileColorPattern.matches(it) }
                ?.uppercase() ?: DEFAULT_PROFILE_COLOR
            savedLabel = label
            savedColor = labelColor
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (currentUser() != null) labelUnavailable = true
        }
    }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (pickingAvatar && currentUser() != null) avatarUri = uri
        pickingAvatar = false
    }

    fun pickAvatar() {
        if (!canEdit()) return
        pickingAvatar = true
        try {
            avatarPicker.launch("image/*")
        } catch (_: android.content.ActivityNotFoundException) {
            pickingAvatar = false
            context.toast(t("无法打开图片选择器", "Could not open the photo picker"))
        }
    }

    fun setPresence(next: String) {
        if (!canEdit() || next == presenceStatus) return
        settingPresence = true
        val previous = presenceStatus
        presenceStatus = next
        scope.launch {
            try {
                if (currentUser() == null) return@launch
                env.api.put<JsonObject, JsonObject>("/member/presence", buildJsonObject { put("status", next) })
                val latest = currentUser() ?: return@launch
                env.session.updateProfile(latest, latest.nickname, latest.avatar, next)
                if (currentUser() != null) context.toast(t("状态已更新", "Status updated"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (currentUser() != null) {
                    presenceStatus = previous
                    context.toast(t("状态更新失败", "Could not update status"))
                }
            } finally {
                settingPresence = false
            }
        }
    }

    suspend fun persistLabel(draft: String, color: String) {
        check(currentUser() != null)
        val action = profileLabelAction(savedLabel, savedColor, draft, color, labelUncertain)
        if (action != ProfileLabelAction.KEEP) {
            // 网络错误可能发生在提交之后，下次即使改回原值也需重试写入。
            labelUncertain = true
            if (action == ProfileLabelAction.REMOVE) {
                env.api.delete<Unit>("/profile/label")
            } else {
                env.api.put<JsonObject, JsonObject>(
                    "/profile/label",
                    buildJsonObject { put("label", draft); put("color", color) },
                )
            }
            check(currentUser() != null)
        }
        savedLabel = draft
        savedColor = if (draft.isBlank()) DEFAULT_PROFILE_COLOR else color
        label = draft
        labelColor = savedColor
        labelUncertain = false
    }

    fun saveProfile() {
        if (!canEdit()) return
        val error = when (validateProfile(nickname, label, labelColor)) {
            ProfileInputError.NICKNAME -> t("昵称需为 1 至 50 个字符", "Enter a nickname of 1 to 50 characters")
            ProfileInputError.LABEL -> t("标签最多 20 个字符", "Labels can have up to 20 characters")
            ProfileInputError.COLOR -> t("请输入六位颜色值，例如 #C9807A", "Enter a color such as #C9807A")
            null -> null
        }
        if (error != null) {
            context.toast(error)
            return
        }
        val payload = profilePayload(nickname, avatar, birthday, gender)
        val draft = if (savedLabel == null) null else label.trim()
        val color = labelColor.uppercase()
        saving = true
        scope.launch {
            var profileSaved = false
            try {
                if (currentUser() == null) return@launch
                val updated = env.api.put<JsonObject, JsonObject>("/profile", payload)
                val latest = currentUser() ?: return@launch
                check(profileMatchesUser(latest, updated))
                nickname = updated.string("nickname") ?: nickname.trim()
                avatar = updated.string("avatar") ?: avatar
                env.session.updateProfile(latest, nickname, avatar, presenceStatus)
                profileSaved = true
                if (draft != null) persistLabel(draft, color)
                if (currentUser() != null) context.toast(t("资料已保存", "Profile saved"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (currentUser() != null) {
                    context.toast(
                        if (profileSaved) t("资料已保存，身份标签未能确认，请重试", "Profile saved. Retry the label change.")
                        else t("保存失败，已保留修改", "Save failed. Your changes are still here."),
                    )
                }
            } finally {
                saving = false
            }
        }
    }

    fun clearLabel() {
        if (!canEdit() || savedLabel == null) return
        saving = true
        scope.launch {
            try {
                persistLabel("", labelColor)
                if (currentUser() != null) context.toast(t("已取消身份标签", "Label removed"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (currentUser() != null) context.toast(t("移除标签失败，请重试", "Could not remove the label. Try again."))
            } finally {
                saving = false
            }
        }
    }

    fun addLabel() {
        val name = newLabelName.trim()
        if (!canEdit() || name.length !in 1..20) return
        if (name !in presets) customLabels = customLabels + name
        label = name
        newLabelName = ""
        showLabelDialog = false
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsCard(title = t("个人资料", "Profile")) {
            if (loading) {
                HintText(t("正在读取资料…", "Loading profile…"))
                return@SettingsCard
            }
            if (profileUnavailable) {
                HintText(t("个人资料读取失败，重新加载后才能保存。", "Could not load your profile. Reload to save changes."))
                EpButton(text = t("重试", "Retry"), onClick = { retry++ })
                return@SettingsCard
            }
            EpField(label = t("昵称", "Nickname")) {
                EpInput(value = nickname, onValueChange = { nickname = it }, maxLength = 50, enabled = editable)
            }
            EpField(label = t("头像", "Profile photo")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(palette.bg2)
                            .border(1.dp, palette.border, CircleShape)
                            .semantics { contentDescription = t("选择并裁剪头像", "Choose and crop photo") }
                            .epClickable(enabled = editable) { pickAvatar() },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (avatar.isNotBlank()) {
                            AsyncImage(
                                model = AppConfig.fileUrl(avatar),
                                contentDescription = null,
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
                        EpButton(text = t("移除", "Remove"), onClick = { avatar = "" }, enabled = editable, kind = EpButtonKind.DangerText, small = true)
                    }
                }
            }
            EpField(label = t("生日", "Birthday")) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    EpDateTimeField(
                        value = birthday,
                        onClick = { pickingBirthday = true },
                        modifier = Modifier.weight(1f).semantics { contentDescription = t("选择生日", "Choose birthday") },
                        placeholder = "",
                        enabled = editable,
                    )
                    if (birthday.isNotBlank()) {
                        EpButton(text = t("清空", "Clear"), onClick = { birthday = "" }, enabled = editable, kind = EpButtonKind.Text, small = true)
                    }
                }
            }
            EpField(label = t("性别", "Gender")) {
                SettingsRadioRow(
                    options = listOf("0" to t("保密", "Private"), "1" to t("男", "Male"), "2" to t("女", "Female")),
                    value = gender,
                    onSelect = { if (canEdit()) gender = it },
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
                if (savedLabel == null) {
                    if (labelUnavailable) {
                        HintText(t("身份标签读取失败，保存资料不会更改标签。", "Could not load your label. Saving will leave it unchanged."))
                        EpButton(text = t("重试", "Retry"), onClick = { labelRetry++ }, enabled = editable)
                    } else {
                        HintText(t("正在读取身份标签…", "Loading label…"))
                    }
                    return@EpField
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 常规字号的手机也能并排选择和新建标签。放大字体时给长文案留足空间。
                    val rowWidth = 292.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                    SettingsActionLayout(minimumRowWidth = rowWidth) { textModifier, buttonModifier ->
                        SettingsSelect(
                            value = label,
                            options = presets.map { it to it },
                            onSelect = { if (canEdit()) label = it },
                            modifier = textModifier,
                            placeholder = t("选择标签", "Select label"),
                            clearable = true,
                            enabled = editable,
                            onClear = { if (canEdit()) label = "" },
                        )
                        EpButton(
                            text = t("+ 新建标签", "+ New label"),
                            onClick = { showLabelDialog = true },
                            modifier = buttonModifier,
                            enabled = editable,
                        )
                    }
                    val preview = parseComposeHexColor(labelColor) ?: Color(0xFFC9807A)
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(6.dp))
                            .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                            .semantics { contentDescription = t("标签颜色", "Label color") + " " + labelColor }
                            .epClickable(enabled = editable) { pickingColor = !pickingColor }
                            .padding(5.dp)
                            .background(preview, RoundedCornerShape(3.dp)),
                    )
                    if (pickingColor) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            labelColors.forEach { color ->
                                val parsed = parseComposeHexColor(color) ?: Color(0xFFC9807A)
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(parsed)
                                        .border(1.dp, if (labelColor.equals(color, true)) palette.text else palette.border, CircleShape)
                                        .semantics { contentDescription = color }
                                        .epClickable(enabled = editable) { labelColor = color },
                                )
                            }
                        }
                        EpInput(
                            value = labelColor, onValueChange = { labelColor = it },
                            placeholder = "#C9807A", maxLength = 7, enabled = editable,
                        )
                    }
                    if (label.isNotBlank()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EpTag(text = label, kind = EpTagKind.Label, color = parseComposeHexColor(labelColor))
                            EpButton(text = t("取消", "Cancel"), onClick = { clearLabel() }, kind = EpButtonKind.DangerText, small = true, enabled = editable)
                        }
                    }
                    if (labelUncertain && !saving) {
                        HintText(t("标签更改尚未确认，请重试。", "Label change unconfirmed. Please retry."))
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
                    enabled = editable,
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

    avatarUri?.let { uri ->
        ProfileAvatarCropper(
            uri = uri,
            onDismiss = { if (!uploading) avatarUri = null },
            onConfirmed = { png ->
                if (uploading || avatarUri != uri || currentUser() == null) {
                    false
                } else {
                    uploading = true
                    try {
                        val data = uploadBytesToApi(env, "/file/upload", "file", "avatar.png", "image/png", png)?.asObject
                        val path = data?.string("url") ?: data?.string("path")
                        if (currentUser() == null || avatarUri != uri || path.isNullOrBlank()) {
                            false
                        } else {
                            avatar = path
                            context.toast(t("头像已上传，点击保存资料生效", "Photo uploaded. Save your profile to apply it."))
                            true
                        }
                    } finally {
                        uploading = false
                    }
                }
            },
        )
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
                    onClick = { addLabel() },
                    kind = EpButtonKind.Primary,
                    enabled = editable && newLabelName.trim().length in 1..20,
                    dialog = true,
                )
            },
        ) {
            EpInput(
                value = newLabelName,
                maxLength = 20,
                onValueChange = { newLabelName = it },
                placeholder = t("选择标签", "Select label"),
                onSubmit = { addLabel() },
            )
        }
    }
}
