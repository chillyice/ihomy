package top.ihomy.app.nativeclient.features.chat

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.Manifest
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.theme.Palette
import kotlin.math.roundToInt

/**
 * 输入区(对照 Web ChatComposer.vue):
 * 工具栏顺序/禁用口径、光标处插入表情、字体与气泡颜色面板、待发送分享卡片、
 * 图片选择与粘贴、站内对象选择、游戏邀请、站外链接预览、通话选人与权限引导。
 */
@Composable
internal fun ChatComposer(
    controller: ChatController,
    palette: Palette,
    isTablet: Boolean,
    fontSize: Int,
    fontColor: String,
    onFontSizeChange: (Int) -> Unit,
    onFontColorChange: (String) -> Unit,
    onResetFont: () -> Unit,
    toast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected = controller.connStatus == ChatConnectionStatus.OPEN

    var uploading by remember { mutableStateOf(false) }
    var emojiOpen by remember { mutableStateOf(false) }
    var extrasOpen by remember { mutableStateOf(false) }
    var fontOpen by remember { mutableStateOf(false) }
    var objectsVisible by remember { mutableStateOf(false) }
    var gameVisible by remember { mutableStateOf(false) }
    var linkVisible by remember { mutableStateOf(false) }
    var linkUrl by remember { mutableStateOf("") }
    var linkPreview by remember { mutableStateOf<LinkPreviewDto?>(null) }
    var linkLoading by remember { mutableStateOf(false) }
    var previewSeq by remember { mutableStateOf(0) }

    var callVisible by remember { mutableStateOf(false) }
    var callMembers by remember { mutableStateOf<List<MemberItem>?>(null) }
    var callMembersLoading by remember { mutableStateOf(false) }
    var callSelected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var permissionIntro by remember { mutableStateOf<Pair<List<ChatMember>, String>?>(null) }
    var pendingPermissionCall by remember { mutableStateOf<Pair<List<ChatMember>, String>?>(null) }

    val focusRequester = remember { FocusRequester() }
    var field by remember(controller.draftKey) {
        val initial = controller.activeDraft
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    LaunchedEffect(controller.draftKey, controller.activeDraft) {
        val external = controller.activeDraft
        if (field.text != external) {
            val pos = field.selection.end.coerceIn(0, external.length)
            field = TextFieldValue(external, TextRange(pos))
        }
    }

    val linkUrlOk = remember(linkUrl) {
        val trimmed = linkUrl.trim()
        trimmed.length <= 2000 &&
            (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true))
    }

    LaunchedEffect(connected) {
        if (!connected) emojiOpen = false
    }

    val sendImageUri: (Uri) -> Unit = { uri ->
        if (controller.connStatus == ChatConnectionStatus.OPEN && !uploading) {
            uploading = true
            scope.launch {
                try {
                    controller.uploadAndSendImage(context, uri)
                } finally {
                    uploading = false
                }
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) sendImageUri(uri)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val req = pendingPermissionCall
        pendingPermissionCall = null
        if (req != null) {
            val (members, media) = req
            val ok = if (media == "VIDEO") {
                result[Manifest.permission.RECORD_AUDIO] == true && result[Manifest.permission.CAMERA] == true
            } else {
                result[Manifest.permission.RECORD_AUDIO] == true
            }
            if (!ok) {
                toast(
                    if (media == "VIDEO") {
                        "没有麦克风或摄像头权限，无法视频通话：请到手机「设置 → 应用 → ihomy → 权限」中打开后重试"
                    } else {
                        "没有麦克风权限，无法通话：请到手机「设置 → 应用 → ihomy → 权限」中打开麦克风后重试"
                    },
                )
            } else {
                val started = controller.startCall(members, media)
                if (started) {
                    callVisible = false
                    callSelected = emptySet()
                } else {
                    val reason = controller.callFailReason
                    when {
                        reason.isEmpty() -> toast("无法发起通话，请检查连接")
                        reason == "cancelled" || reason == "permission" -> Unit
                        else -> toast(chatCallErrorText(reason))
                    }
                }
            }
        }
    }

    val submit: () -> Unit = {
        if (connected && !uploading) {
            val text = controller.activeDraft.trim()
            var proceed = true
            if (text.isNotEmpty()) {
                if (controller.sendText(text)) {
                    controller.clearDraft()
                    field = TextFieldValue("", TextRange(0))
                } else {
                    proceed = false
                }
            }
            if (proceed) {
                val card = controller.shareCard
                if (card != null) {
                    if (controller.sendShareCard(card)) {
                        controller.consumeShareCard()
                    } else {
                        toast("发送失败，连接可能已断开")
                    }
                }
            }
        }
    }

    val insertEmoji: (String) -> Unit = { emoji ->
        val current = field
        val text = current.text
        val start = current.selection.start.coerceIn(0, text.length)
        val end = current.selection.end.coerceIn(start, text.length)
        if (text.length - (end - start) + emoji.length <= CHAT_DRAFT_MAX) {
            val next = text.substring(0, start) + emoji + text.substring(end)
            controller.updateDraft(next)
            val pos = start + emoji.length
            field = TextFieldValue(next, TextRange(pos))
            runCatching { focusRequester.requestFocus() }
        }
    }

    val openLinkDialog: () -> Unit = {
        previewSeq += 1
        linkLoading = false
        linkUrl = ""
        linkPreview = null
        linkVisible = true
    }

    val dismissLinkDialog: () -> Unit = {
        previewSeq += 1
        linkLoading = false
        linkVisible = false
    }

    val fetchPreview: () -> Unit = {
        val url = linkUrl.trim()
        if (linkUrlOk && !linkLoading) {
            val seq = previewSeq + 1
            previewSeq = seq
            linkLoading = true
            scope.launch {
                try {
                    val res = env.api.post<ChatUnfurlResponse, ChatUnfurlRequest>(
                        "/chat/unfurl",
                        ChatUnfurlRequest(url),
                    )
                    if (seq == previewSeq && linkVisible && linkUrl.trim() == url) {
                        linkPreview = res.preview
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (seq == previewSeq && linkVisible && linkUrl.trim() == url) {
                        linkPreview = null
                        toast("拿不到预览，将发送纯链接")
                    }
                } finally {
                    if (seq == previewSeq) linkLoading = false
                }
            }
        }
    }

    val sendLinkAction: () -> Unit = {
        val url = linkUrl.trim()
        if (linkUrlOk) {
            if (controller.sendLink(url, linkPreview)) {
                dismissLinkDialog()
                controller.consumeShareCard()
            } else {
                toast("发送失败，连接可能已断开")
            }
        }
    }

    val pickGame: (ChatGame) -> Unit = { game ->
        val payload = buildChatGameInvitePayload(game.code)
        if (payload != null) {
            controller.share(ChatShareCard(CHAT_MSG_GAME_INVITE, game.name, payload))
            gameVisible = false
        }
    }

    val openCallDialog: () -> Unit = {
        callVisible = true
        callSelected = emptySet()
        if (callMembers == null && !callMembersLoading) {
            callMembersLoading = true
            scope.launch {
                try {
                    val rows = env.api.get<List<MemberItem>>("/member/list")
                    callMembers = rows.filter { it.id > 0 && it.id != controller.myId }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    callMembers = emptyList()
                } finally {
                    callMembersLoading = false
                }
            }
        }
    }

    val requestCall: (List<ChatMember>, String) -> Unit = { members, media ->
        if (members.isNotEmpty()) {
            if (!controller.callMediaSupported) {
                toast(chatCallErrorText("unsupported"))
            } else {
                permissionIntro = members to media
            }
        }
    }

    Column(
        modifier = modifier
            .then(
                if (palette.isWarm) {
                    Modifier
                        .drawBehind {
                            drawLine(
                                color = chatMatEdge(palette),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                        .padding(horizontal = warmChatInset(isTablet), vertical = 8.dp)
                } else {
                    Modifier.padding(top = 4.dp)
                },
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ComposerIconButton(
                label = "表情",
                enabled = connected,
                active = emojiOpen,
                palette = palette,
                onClick = { if (connected) emojiOpen = !emojiOpen },
            ) { tint ->
                ChatIconView(ChatIcon.Smile, tint, size = 17.dp)
            }
            ComposerIconButton(
                label = "发图片",
                enabled = connected && !uploading,
                active = false,
                palette = palette,
                onClick = { if (connected && !uploading) imagePicker.launch("image/*") },
            ) { tint ->
                ChatIconView(ChatIcon.Picture, tint, size = 17.dp)
            }
            ComposerIconButton(
                label = "通话",
                enabled = connected,
                active = callVisible,
                palette = palette,
                onClick = { if (connected) openCallDialog() },
            ) { tint ->
                ChatIconView(ChatIcon.Phone, tint, size = 17.dp)
            }
            Box {
                ComposerIconButton(
                    label = "更多",
                    enabled = true,
                    active = extrasOpen || fontOpen || objectsVisible || gameVisible || linkVisible,
                    palette = palette,
                    onClick = { extrasOpen = true },
                ) { tint ->
                    Text("⋯", color = tint, fontSize = 20.sp)
                }
                DropdownMenu(expanded = extrasOpen, onDismissRequest = { extrasOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("分享站内内容") },
                        enabled = connected,
                        onClick = { extrasOpen = false; objectsVisible = true },
                    )
                    DropdownMenuItem(
                        text = { Text("站外链接") },
                        enabled = connected,
                        onClick = { extrasOpen = false; openLinkDialog() },
                    )
                    DropdownMenuItem(
                        text = { Text("游戏邀请") },
                        enabled = connected,
                        onClick = { extrasOpen = false; gameVisible = true },
                    )
                    DropdownMenuItem(
                        text = { Text("字体设置") },
                        onClick = { extrasOpen = false; fontOpen = !fontOpen },
                    )
                }
            }
        }

        if (fontOpen) {
            FontPanel(
                palette = palette,
                fontSize = fontSize,
                fontColor = fontColor,
                onFontSizeChange = onFontSizeChange,
                onFontColorChange = onFontColorChange,
                onReset = onResetFont,
                onDismiss = { fontOpen = false },
            )
            Spacer(Modifier.height(6.dp))
        }

        if (emojiOpen) {
            EmojiPanel(palette = palette, onPick = insertEmoji)
            Spacer(Modifier.height(6.dp))
        }

        val pendingCard = controller.shareCard
        if (pendingCard != null) {
            PendingCardRow(
                card = pendingCard,
                palette = palette,
                onRemove = { controller.consumeShareCard() },
            )
            Spacer(Modifier.height(6.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTablet) 10.dp else 8.dp),
        ) {
            val shape = RoundedCornerShape(10.dp)
            val inputBg = if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8)
            val borderColor = when {
                palette.isDark -> Color(0xFFE8DCC8).copy(alpha = 0.12f)
                else -> Color(0xFFE4DDD0)
            }
            val placeholderColor = if (palette.isDark) {
                Color(0xFFE8DCC8).copy(alpha = 0.35f)
            } else {
                Color(0xFFC4B8A8).copy(alpha = 0.70f)
            }
            BasicTextField(
                value = field,
                onValueChange = { next ->
                    if (!uploading) {
                        val clipped = if (next.text.length > CHAT_DRAFT_MAX) {
                            val text = next.text.take(CHAT_DRAFT_MAX)
                            val start = next.selection.start.coerceIn(0, text.length)
                            val end = next.selection.end.coerceIn(start, text.length)
                            TextFieldValue(text, TextRange(start, end))
                        } else {
                            next
                        }
                        field = clipped
                        controller.updateDraft(clipped.text)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(shape)
                    .background(inputBg, shape)
                    .border(1.dp, borderColor, shape)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.V) {
                            val uri = clipboardImageUri(context)
                            if (uri != null) {
                                sendImageUri(uri)
                                true
                            } else {
                                false
                            }
                        } else {
                            false
                        }
                    },
                enabled = !uploading,
                singleLine = true,
                textStyle = TextStyle(
                    color = palette.text,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                ),
                cursorBrush = SolidColor(palette.brand),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                decorationBox = { inner ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (field.text.isEmpty()) {
                                Text(
                                    text = "输入消息，回车发送",
                                    color = placeholderColor,
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                        if (field.text.isNotEmpty()) {
                            Text(
                                text = "${field.text.length}/$CHAT_DRAFT_MAX",
                                color = palette.text3,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                },
            )
            EpButton(
                text = "发送",
                onClick = { submit() },
                kind = EpButtonKind.Primary,
                enabled = connected,
                loading = uploading,
            )
        }
    }

    if (objectsVisible) {
        ChatObjectPicker(
            palette = palette,
            onPick = { item ->
                val payload = buildChatCardPayload(item)
                if (payload != null) {
                    controller.share(ChatShareCard(CHAT_MSG_CARD, item.title, payload))
                    objectsVisible = false
                } else {
                    toast("内容无法分享")
                }
            },
            onDismiss = { objectsVisible = false },
        )
    }
    if (linkVisible) {
        LinkDialog(
            palette = palette,
            linkUrl = linkUrl,
            linkPreview = linkPreview,
            linkUrlOk = linkUrlOk,
            linkLoading = linkLoading,
            onUrlChange = {
                linkUrl = it
                linkPreview = null
            },
            onFetch = fetchPreview,
            onSend = sendLinkAction,
            onDismiss = dismissLinkDialog,
        )
    }
    if (gameVisible) {
        GameInviteDialog(
            palette = palette,
            isTablet = isTablet,
            onPick = pickGame,
            onDismiss = { gameVisible = false },
        )
    }
    if (callVisible) {
        CallMemberDialog(
            palette = palette,
            loading = callMembersLoading && callMembers == null,
            members = callMembers.orEmpty(),
            selected = callSelected,
            onToggle = { id ->
                val next = if (id in callSelected) {
                    callSelected - id
                } else if (callSelected.size < CHAT_CALL_MAX_PARTICIPANTS - 1) {
                    callSelected + id
                } else {
                    callSelected
                }
                callSelected = next
            },
            onStart = { media ->
                val picked = callMembers.orEmpty()
                    .filter { it.id in callSelected }
                    .map {
                        ChatMember(
                            id = it.id,
                            name = it.displayName,
                            avatar = it.avatar,
                            online = it.online,
                            presenceStatus = it.presenceStatus,
                        )
                    }
                requestCall(picked, media)
            },
            onDismiss = {
                callVisible = false
                callSelected = emptySet()
            },
        )
    }
    val intro = permissionIntro
    if (intro != null) {
        val video = intro.second == "VIDEO"
        EpDialog(
            title = "通话权限",
            onDismiss = { permissionIntro = null },
            width = 380.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { permissionIntro = null },
                    dialog = true,
                )
                EpButton(
                    text = "继续",
                    onClick = {
                        val request = permissionIntro
                        permissionIntro = null
                        if (request != null) {
                            pendingPermissionCall = request
                            val perms = if (request.second == "VIDEO") {
                                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                            } else {
                                arrayOf(Manifest.permission.RECORD_AUDIO)
                            }
                            permissionLauncher.launch(perms)
                        }
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            },
        ) {
            Text(
                text = if (video) {
                    "视频通话需要使用麦克风和摄像头。接下来会弹出系统授权框，请选择「允许」。"
                } else {
                    "语音通话需要使用麦克风。接下来会弹出系统授权框，请选择「允许」。"
                },
                color = palette.text,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
        }
    }
}

@Composable
private fun ComposerIconButton(
    label: String,
    enabled: Boolean,
    active: Boolean,
    palette: Palette,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    val tint = if (active) palette.accent else palette.text2
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = label }
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(8.dp))
            .epClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon(tint)
    }
}

@Composable
private fun PendingCardRow(
    card: ChatShareCard,
    palette: Palette,
    onRemove: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.brand.copy(alpha = 0.06f), shape)
            .drawBehind {
                drawRoundRect(
                    color = palette.brand.copy(alpha = 0.40f),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                        ),
                    ),
                )
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChatIconView(ChatIcon.Paperclip, palette.accent, size = 15.dp)
        Text(
            text = card.content,
            color = palette.text,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "移除待发送内容" }
                .clip(RoundedCornerShape(6.dp))
                .epClickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            ChatIconView(ChatIcon.CircleClose, palette.text2, size = 15.dp)
        }
    }
}

@Composable
private fun EmojiPanel(palette: Palette, onPick: (String) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .widthIn(max = 296.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(if (palette.isDark) palette.card else Color(0xFFFCF8F0), shape)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Text(
            text = "常用表情",
            color = palette.text2,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
        Column(
            modifier = Modifier
                .heightIn(max = 200.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            CHAT_EMOJIS.chunked(5).forEach { rowEmojis ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowEmojis.forEach { emoji ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .epClickable { onPick(emoji) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = emoji,
                                color = palette.text,
                                fontSize = 18.sp,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                    repeat(5 - rowEmojis.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun FontPanel(
    palette: Palette,
    fontSize: Int,
    fontColor: String,
    onFontSizeChange: (Int) -> Unit,
    onFontColorChange: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .widthIn(max = 264.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(if (palette.isDark) palette.card else Color(0xFFFCF8F0), shape)
            .border(1.dp, palette.border, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "聊天字体",
                color = palette.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                ChatIconView(ChatIcon.Close, palette.text3, size = 13.dp)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "字号", color = palette.text2, fontSize = 12.sp)
            Text(text = "${fontSize}px", color = palette.text, fontSize = 12.sp)
        }
        Slider(
            value = fontSize.toFloat(),
            onValueChange = { onFontSizeChange(it.roundToInt()) },
            valueRange = CHAT_FONT_MIN.toFloat()..CHAT_FONT_MAX.toFloat(),
            steps = CHAT_FONT_MAX - CHAT_FONT_MIN - 1,
            colors = SliderDefaults.colors(
                thumbColor = palette.brand,
                activeTrackColor = palette.brand,
                inactiveTrackColor = palette.line,
                activeTickColor = palette.brandText,
                inactiveTickColor = palette.text3.copy(alpha = 0.5f),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(text = "我的气泡颜色", color = palette.text2, fontSize = 12.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CHAT_TEXT_COLORS.forEach { colorValue ->
                val selected = fontColor == colorValue
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .then(
                            if (selected) {
                                Modifier.border(2.dp, palette.brand.copy(alpha = 0.55f), CircleShape)
                            } else {
                                Modifier
                            },
                        )
                        .epClickable { onFontColorChange(colorValue) },
                    contentAlignment = Alignment.Center,
                ) {
                    val swatch = if (colorValue.isEmpty()) {
                        Modifier.background(
                            brush = Brush.linearGradient(listOf(palette.card2, palette.text)),
                            shape = CircleShape,
                        )
                    } else {
                        Modifier.background(
                            color = parseChatColorHex(colorValue) ?: palette.text,
                            shape = CircleShape,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .then(swatch)
                            .border(1.dp, palette.border, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            ChatIconView(ChatIcon.Check, Color.White, size = 11.dp)
                        }
                    }
                }
            }
        }
        Text(
            text = "字号作用于全部消息，颜色只作用于自己发出的消息",
            color = palette.text2,
            fontSize = 11.sp,
            lineHeight = 17.sp,
        )
        EpButton(
            text = "恢复默认",
            onClick = onReset,
            kind = EpButtonKind.Text,
            small = true,
        )
    }
}

@Composable
private fun LinkDialog(
    palette: Palette,
    linkUrl: String,
    linkPreview: LinkPreviewDto?,
    linkUrlOk: Boolean,
    linkLoading: Boolean,
    onUrlChange: (String) -> Unit,
    onFetch: () -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    EpDialog(
        title = "分享站外链接",
        onDismiss = onDismiss,
        width = 420.dp,
        footer = {
            EpButton(
                text = "取消",
                onClick = onDismiss,
                dialog = true,
            )
            EpButton(
                text = "获取预览",
                onClick = onFetch,
                dialog = true,
                enabled = linkUrlOk,
                loading = linkLoading,
            )
            EpButton(
                text = "发送",
                onClick = onSend,
                dialog = true,
                kind = EpButtonKind.Primary,
                enabled = linkUrlOk,
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            EpInput(
                value = linkUrl,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = "粘贴 https:// 链接",
                clearable = true,
                maxLength = 2000,
                keyboardType = KeyboardType.Uri,
            )
            if (linkPreview != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.bg2)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = linkPreview.title?.takeIf { it.isNotBlank() } ?: linkUrl,
                        color = palette.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val desc = linkPreview.description?.takeIf { it.isNotBlank() }
                    if (desc != null) {
                        Text(
                            text = desc,
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GameInviteDialog(
    palette: Palette,
    isTablet: Boolean,
    onPick: (ChatGame) -> Unit,
    onDismiss: () -> Unit,
) {
    val columns = if (isTablet) 4 else 3
    EpDialog(
        title = "邀请一起玩",
        onDismiss = onDismiss,
        width = 460.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CHAT_GAMES.chunked(columns).forEach { rowGames ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowGames.forEach { game ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .epClickable { onPick(game) }
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GameIconTile(code = game.code, palette = palette, size = 32.dp)
                            Text(
                                text = game.name,
                                color = palette.text,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(columns - rowGames.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CallMemberDialog(
    palette: Palette,
    loading: Boolean,
    members: List<MemberItem>,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onStart: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val maxSelected = CHAT_CALL_MAX_PARTICIPANTS - 1
    EpDialog(
        title = "发起通话",
        onDismiss = onDismiss,
        width = 420.dp,
        footer = {
            Text(
                text = "可多选，最多 $maxSelected 人",
                color = palette.text2,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            EpButton(
                text = "语音",
                onClick = { onStart("AUDIO") },
                kind = EpButtonKind.Primary,
                dialog = true,
                enabled = selected.isNotEmpty(),
            )
            EpButton(
                text = "视频",
                onClick = { onStart("VIDEO") },
                kind = EpButtonKind.Primary,
                dialog = true,
                plain = true,
                enabled = selected.isNotEmpty(),
            )
        },
    ) {
        when {
            loading -> {
                LoadingState()
            }
            members.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "家里还没有其他成员",
                        color = palette.text2,
                        fontSize = 13.sp,
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    members.forEach { member ->
                        val checked = member.id in selected
                        val disabled = !checked && selected.size >= maxSelected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (disabled) 0.45f else 1f)
                                .clip(RoundedCornerShape(8.dp))
                                .epClickable(enabled = !disabled) { onToggle(member.id) }
                                .padding(horizontal = 6.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (checked) palette.brand else Color.Transparent,
                                        RoundedCornerShape(4.dp),
                                    )
                                    .border(
                                        1.dp,
                                        if (checked) palette.brand else palette.border,
                                        RoundedCornerShape(4.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checked) {
                                    ChatIconView(ChatIcon.Check, palette.brandText, size = 11.dp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.brand.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = member.displayName.trim().take(1).ifBlank { "成" },
                                    color = palette.accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = member.displayName,
                                color = palette.text,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun clipboardImageUri(context: Context): Uri? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val desc = clip.description
    var imageMime = false
    for (i in 0 until desc.mimeTypeCount) {
        if (desc.getMimeType(i)?.startsWith("image/") == true) {
            imageMime = true
            break
        }
    }
    val item = clip.getItemAt(0)
    val uri = item.uri ?: item.intent?.data
    if (uri != null) {
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (type?.startsWith("image/") == true || imageMime) return uri
        // 部分相册复制只给 content:// 且暂取不到 MIME,仍尝试按图片上传
        if (uri.scheme == "content" && type == null) return uri
    }
    return if (imageMime) item.uri else null
}
