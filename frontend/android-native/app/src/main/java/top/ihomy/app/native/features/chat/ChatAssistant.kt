package top.ihomy.app.nativeclient.features.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.theme.Palette
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.max

private const val ASSISTANT_VOICE_OWNER = "assistant-panel"

private val ASSISTANT_LIST_KEYS = listOf(
    "items",
    "matches",
    "plans",
    "reminders",
    "undated",
    "events",
    "tracks",
    "playlists",
    "albums",
    "products",
    "accounts",
    "todayRecommend",
)

private val ASSISTANT_HIDDEN_KEYS = setOf("reply", "summary", "error", "path", "page")

/**
 * 助手语音输入:16k/单声道/16bit PCM 录成 WAV 临时文件,交给 /ai/assistant/transcribe。
 * 需要运行时 RECORD_AUDIO 权限(见清单缺口报告)。
 */
class ChatVoiceRecorder(private val context: Context) {
    private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    @Volatile
    private var running = false
    private var output: File? = null
    private var dataBytes = 0L

    suspend fun start() {
        withContext(Dispatchers.IO) {
            cancel()
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                throw SecurityException("RECORD_AUDIO denied")
            }
            val minBuf = AudioRecord.getMinBufferSize(
                16_000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) throw IllegalStateException("AudioRecord unavailable")
            val bufferSize = max(minBuf, 3_200)
            val record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                16_000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { record.release() }
                throw IllegalStateException("AudioRecord init failed")
            }
            val file = File(
                context.cacheDir,
                "chat_voice_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.wav",
            )
            runCatching {
                RandomAccessFile(file, "rw").use { raf ->
                    raf.setLength(0)
                    raf.write(ByteArray(44))
                }
            }.onFailure {
                runCatching { record.release() }
                runCatching { file.delete() }
                throw it
            }
            try {
                record.startRecording()
            } catch (e: Exception) {
                runCatching { record.release() }
                runCatching { file.delete() }
                throw e
            }
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                runCatching { record.stop() }
                runCatching { record.release() }
                runCatching { file.delete() }
                throw IllegalStateException("AudioRecord not recording")
            }
            audioRecord = record
            output = file
            dataBytes = 0L
            running = true
            worker = Thread {
                val buf = ByteArray(3_200)
                try {
                    FileOutputStream(file, true).use { out ->
                        while (running) {
                            val read = record.read(buf, 0, buf.size)
                            if (read > 0) {
                                out.write(buf, 0, read)
                                dataBytes += read
                            } else if (read < 0) {
                                break
                            }
                        }
                    }
                } catch (_: Exception) {
                    // 录音线程退出,由 stop/cancel 收尾
                }
            }.apply {
                isDaemon = true
                start()
            }
        }
    }

    suspend fun stop(): File? = withContext(Dispatchers.IO) {
        running = false
        val thread = worker
        worker = null
        runCatching { thread?.join(1_500) }
        val record = audioRecord
        audioRecord = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
        val file = output
        output = null
        if (file != null && file.exists()) {
            runCatching {
                RandomAccessFile(file, "rw").use { raf -> writeWavHeader(raf, dataBytes) }
            }
        }
        file
    }

    fun cancel() {
        running = false
        val thread = worker
        worker = null
        if (thread != null && thread !== Thread.currentThread()) {
            runCatching { thread.join(600) }
        }
        val record = audioRecord
        audioRecord = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
        val file = output
        output = null
        runCatching { file?.delete() }
    }

    private fun writeWavHeader(raf: RandomAccessFile, dataLen: Long) {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        val data = dataLen.toInt()
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(data + 36)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(16_000)
        header.putInt(32_000)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(data)
        raf.seek(0)
        raf.write(header.array())
    }
}

private sealed interface AssistantEntry {
    data object Older : AssistantEntry
    data class Note(val key: String, val text: String) : AssistantEntry
    data object Suggestions : AssistantEntry
    data class MessageEntry(val message: ChatAssistantMessage) : AssistantEntry
    data object Sending : AssistantEntry
}

/**
 * AI 助手会话(对照 Web AssistantConversation.vue + AssistantActionCard.vue):
 * 建议问题、历史翻页、工具结果折叠、待确认操作与可见范围、语音输入、清空确认、安全 Markdown 渲染。
 */
@Composable
internal fun ChatAssistantConversation(
    controller: ChatController,
    palette: Palette,
    isTablet: Boolean,
    onOpenWeb: (String, String) -> Unit,
    toast: (String) -> Unit,
    modifier: Modifier = Modifier,
    pageContext: JsonObject? = null,
) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val recorder = remember { ChatVoiceRecorder(context) }
    val isGuest = env.session.currentUserSnapshot()?.role == "GUEST"
    val suggestions = if (isGuest) {
        listOf("schedule", "item", "diary")
    } else {
        listOf("schedule", "plan", "reminder", "item", "diary")
    }
    val suggestionTexts = mapOf(
        "schedule" to "今天有什么安排？",
        "plan" to "这周有什么计划？",
        "reminder" to "明天早上九点提醒我交作业",
        "item" to "我的身份证放在哪里？",
        "diary" to "帮我找上周写的日记",
    )
    var clearConfirm by remember { mutableStateOf(false) }
    var olderAnchorKey by remember { mutableStateOf<String?>(null) }
    var olderAnchorOffset by remember { mutableStateOf(0) }

    val ctx = remember(pageContext) {
        pageContext ?: buildJsonObject {
            put("path", "/chat")
            put("name", "Chat")
        }
    }

    val voiceHint = when (controller.assistantVoice) {
        "starting" -> "正在打开麦克风…"
        "recording" -> "正在录音，点按结束"
        "transcribing" -> "正在转写…"
        else -> "语音输入"
    }

    fun sendAssistant() {
        if (controller.assistantBusy || controller.assistantVoice != "idle" || !controller.assistantAvailable) return
        if (controller.assistantDraft.trim().isEmpty()) return
        controller.sendAssistant(ctx)
    }

    val voicePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            controller.startAssistantVoice(recorder, ASSISTANT_VOICE_OWNER, autoSend = false, pageContext = ctx)
        } else {
            toast("无法使用麦克风，请检查话筒权限或继续打字。")
        }
    }

    fun toggleVoice() {
        if (controller.assistantBusy || !controller.assistantAvailable || controller.assistantVoice == "transcribing") return
        if (controller.assistantVoice == "idle") {
            val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                controller.startAssistantVoice(recorder, ASSISTANT_VOICE_OWNER, autoSend = false, pageContext = ctx)
            } else {
                voicePermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        } else {
            controller.finishAssistantVoice(ASSISTANT_VOICE_OWNER)
        }
    }

    LaunchedEffect(controller) {
        controller.openAssistant()
    }
    DisposableEffect(controller) {
        onDispose {
            controller.discardAssistantVoice(ASSISTANT_VOICE_OWNER)
        }
    }

    val entries = buildList {
        if (controller.assistantHasOlder) add(AssistantEntry.Older)
        val status = controller.assistantStatus
        if (status != null && !status.available) {
            add(AssistantEntry.Note("unavailable", status.reason?.takeIf { it.isNotBlank() } ?: "暂不可用"))
        }
        if (
            controller.assistantMessages.isEmpty() &&
            status?.available == true &&
            !controller.assistantLoading &&
            controller.assistantSending.isEmpty()
        ) {
            add(AssistantEntry.Suggestions)
        }
        controller.assistantMessages.forEach { add(AssistantEntry.MessageEntry(it)) }
        if (controller.assistantSending.isNotEmpty()) add(AssistantEntry.Sending)
        if (controller.assistantSending.isNotEmpty() || controller.assistantLoading) {
            add(
                AssistantEntry.Note(
                    "status",
                    if (controller.assistantSending.isNotEmpty()) "正在思考…" else "正在读取对话…",
                ),
            )
        }
    }

    LaunchedEffect(controller.assistantMessages.lastOrNull()?.key, controller.assistantSending) {
        if (entries.isNotEmpty()) {
            runCatching { listState.scrollToItem(entries.lastIndex) }
        }
    }

    LaunchedEffect(controller.assistantMessages, controller.assistantLoading) {
        if (!controller.assistantLoading) {
            val key = olderAnchorKey
            if (key != null) {
                val idx = entries.indexOfFirst { it is AssistantEntry.MessageEntry && it.message.key == key }
                if (idx >= 0) {
                    runCatching { listState.scrollToItem(idx, olderAnchorOffset) }
                }
                olderAnchorKey = null
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                items(
                    count = entries.size,
                    key = { index ->
                        when (val e = entries[index]) {
                            AssistantEntry.Older -> "older"
                            AssistantEntry.Suggestions -> "suggestions"
                            AssistantEntry.Sending -> "sending"
                            is AssistantEntry.Note -> "note-${e.key}-$index"
                            is AssistantEntry.MessageEntry -> "m-${e.message.key}-$index"
                        }
                    },
                ) { index ->
                    when (val entry = entries[index]) {
                        AssistantEntry.Older -> {
                            EpButton(
                                text = "查看更早的消息",
                                onClick = {
                                    if (!controller.assistantBusy) {
                                        val visible = listState.layoutInfo.visibleItemsInfo
                                        val anchorIndex = visible.firstOrNull()?.index ?: 0
                                        val anchor = entries.getOrNull(anchorIndex)
                                        if (anchor is AssistantEntry.MessageEntry) {
                                            olderAnchorKey = anchor.message.key
                                            olderAnchorOffset = visible.firstOrNull()?.offset ?: 0
                                        }
                                        controller.loadAssistant(true)
                                    }
                                },
                                kind = EpButtonKind.Text,
                                small = true,
                                enabled = !controller.assistantBusy,
                            )
                        }
                        AssistantEntry.Suggestions -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.Start,
                            ) {
                                suggestions.forEach { key ->
                                    val text = suggestionTexts[key].orEmpty()
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(palette.card)
                                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                                            .epClickable {
                                                controller.updateAssistantDraft(text)
                                                runCatching { focusRequester.requestFocus() }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(text = text, color = palette.text, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                        AssistantEntry.Sending -> {
                            AssistantBubbleRow(mine = true, palette = palette) {
                                Text(
                                    text = controller.assistantSending,
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                )
                            }
                        }
                        is AssistantEntry.Note -> {
                            Text(
                                text = entry.text,
                                color = palette.text2,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        is AssistantEntry.MessageEntry -> {
                            val msg = entry.message
                            val mine = msg.role == "USER"
                            AssistantBubbleRow(mine = mine, palette = palette) {
                                if (mine) {
                                    Text(
                                        text = msg.content,
                                        color = palette.text,
                                        fontSize = 13.sp,
                                        lineHeight = 20.sp,
                                    )
                                } else {
                                    if (msg.content.isNotBlank()) {
                                        AssistantMarkdown(content = msg.content, palette = palette)
                                    }
                                    msg.toolRuns.forEachIndexed { runIndex, run ->
                                        AssistantToolRunView(
                                            run = run,
                                            index = runIndex,
                                            messageKey = msg.key,
                                            palette = palette,
                                            onOpenWeb = onOpenWeb,
                                        )
                                    }
                                    msg.actions.forEach { action ->
                                        AssistantActionCard(
                                            controller = controller,
                                            action = action,
                                            palette = palette,
                                            onOpenWeb = onOpenWeb,
                                        )
                                    }
                                    msg.notices.forEach { notice ->
                                        Text(
                                            text = notice,
                                            color = palette.text2,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (controller.assistantError.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = controller.assistantError,
                    color = palette.danger,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f),
                )
                EpButton(
                    text = "重新加载",
                    onClick = { controller.openAssistant() },
                    kind = EpButtonKind.Text,
                    small = true,
                    enabled = !controller.assistantBusy,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, palette.border, RoundedCornerShape(0.dp))
                .padding(top = 1.dp),
        ) {
            val shape = RoundedCornerShape(10.dp)
            BasicTextField(
                value = controller.assistantDraft,
                onValueChange = { controller.updateAssistantDraft(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp, max = 100.dp)
                    .clip(shape)
                    .background(palette.card, shape)
                    .border(1.dp, palette.border, shape)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (
                            event.type == KeyEventType.KeyDown &&
                            event.key == Key.Enter &&
                            !event.isShiftPressed
                        ) {
                            sendAssistant()
                            true
                        } else {
                            false
                        }
                    },
                enabled = controller.assistantAvailable && controller.assistantSending.isEmpty(),
                maxLines = 4,
                textStyle = TextStyle(
                    color = palette.text,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                ),
                cursorBrush = SolidColor(palette.brand),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { sendAssistant() }),
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        if (controller.assistantDraft.isEmpty()) {
                            Text(
                                text = "和助手说点什么…",
                                color = palette.text3,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val voiceBusy = controller.assistantBusy || !controller.assistantAvailable ||
                    controller.assistantVoice == "transcribing"
                val recording = controller.assistantVoice == "recording"
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .alpha(if (voiceBusy) 0.4f else 1f)
                        .clip(CircleShape)
                        .background(if (recording) palette.danger.copy(alpha = 0.14f) else Color.Transparent, CircleShape)
                        .border(1.dp, if (recording) palette.danger else palette.border, CircleShape)
                        .epClickable(enabled = !voiceBusy) { toggleVoice() },
                    contentAlignment = Alignment.Center,
                ) {
                    ChatIconView(
                        icon = ChatIcon.Microphone,
                        tint = if (recording) palette.danger else palette.text2,
                        size = 16.dp,
                    )
                }
                if (controller.assistantVoice != "idle") {
                    Text(
                        text = voiceHint,
                        color = palette.text2,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (controller.assistantMessages.isNotEmpty()) {
                    val clearDisabled = controller.assistantBusy || controller.assistantVoice != "idle"
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .alpha(if (clearDisabled) 0.4f else 1f)
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable(enabled = !clearDisabled) { clearConfirm = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        ChatIconView(ChatIcon.Trash, palette.text2, size = 16.dp)
                    }
                }
                val sendDisabled = controller.assistantBusy || controller.assistantVoice != "idle" ||
                    !controller.assistantAvailable || controller.assistantDraft.trim().isEmpty()
                EpButton(
                    text = "发送",
                    onClick = { sendAssistant() },
                    kind = EpButtonKind.Primary,
                    small = true,
                    enabled = !sendDisabled,
                )
            }
        }
    }

    if (clearConfirm) {
        EpDialog(
            title = "清空对话",
            onDismiss = { clearConfirm = false },
            width = 380.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { clearConfirm = false },
                    dialog = true,
                )
                EpButton(
                    text = "清空对话",
                    onClick = {
                        clearConfirm = false
                        controller.clearAssistant()
                    },
                    kind = EpButtonKind.Danger,
                    dialog = true,
                    enabled = !controller.assistantBusy,
                )
            },
        ) {
            Text(
                text = "清空你在本家庭的助手对话和待确认操作？已经保存的内容会保留。",
                color = palette.text,
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
        }
    }
}

@Composable
private fun AssistantBubbleRow(
    mine: Boolean,
    palette: Palette,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (mine) palette.brand.copy(alpha = 0.12f) else palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun AssistantToolRunView(
    run: ChatAssistantToolRun,
    index: Int,
    messageKey: String,
    palette: Palette,
    onOpenWeb: (String, String) -> Unit,
) {
    val obj = chatJsonElementAsObject(run.result)
    if (run.name == "open_page" && obj != null) {
        val path = obj.chatString("path")?.takeIf { assistantSafePath(it) }
        if (path != null) {
            val page = obj.chatString("page").orEmpty()
            val label = assistantPageLabel(page)
            Text(
                text = "打开 · $label",
                color = palette.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable { onOpenWeb(path, label) }
                    .padding(vertical = 2.dp),
            )
            return
        }
    }
    if (obj == null || obj.chatString("error") != null) return
    var expanded by remember(messageKey, index) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = chatAssistantToolLabel(run.name),
            color = palette.text2,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .epClickable { expanded = !expanded }
                .padding(vertical = 2.dp),
        )
        if (expanded) {
            val reply = obj.chatString("reply")?.takeIf { it.isNotBlank() }
            val summary = obj.chatString("summary")?.takeIf { it.isNotBlank() }
            if (reply != null) {
                Text(text = reply, color = palette.text, fontSize = 12.sp, lineHeight = 18.sp)
            } else if (summary != null) {
                Text(text = summary, color = palette.text, fontSize = 12.sp, lineHeight = 18.sp)
            }
            var hasList = false
            ASSISTANT_LIST_KEYS.forEach { section ->
                val rows = obj[section] as? JsonArray
                if (!rows.isNullOrEmpty()) {
                    hasList = true
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        rows.take(20).forEach { row ->
                            val item = row as? JsonObject
                            val label = assistantItemLabel(row)
                            val path = item?.chatString("path")?.takeIf { assistantSafePath(it) }
                            if (path != null) {
                                Text(
                                    text = "• $label",
                                    color = palette.accent,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .epClickable { onOpenWeb(path, "打开") },
                                )
                            } else {
                                Text(
                                    text = "• $label",
                                    color = palette.text,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                )
                            }
                        }
                    }
                }
            }
            val fields = assistantFields(obj)
            if (fields.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    fields.forEach { (key, value) ->
                        Text(
                            text = "$key：$value",
                            color = palette.text,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
            if (reply == null && summary == null && !hasList && fields.isEmpty()) {
                Text(
                    text = "没有找到相关内容",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

@Composable
private fun AssistantActionCard(
    controller: ChatController,
    action: ChatAssistantAction,
    palette: Palette,
    onOpenWeb: (String, String) -> Unit,
) {
    val diary = action.toolName == "create_diary"
    var visibility by remember(action.id, action.status) {
        mutableStateOf(if (action.visibility == "FAMILY") "FAMILY" else "PRIVATE")
    }
    val enabledByStatus = controller.assistantStatus?.enabled == true
    val disabled = controller.assistantBusy || !enabledByStatus
    val deciding = controller.isAssistantDeciding(action.id)
    val stateColor = when (action.status.uppercase()) {
        "DONE" -> palette.green
        "FAILED" -> palette.danger
        "PENDING" -> palette.warning
        else -> palette.text2
    }
    val safePath = chatJsonElementAsObject(action.result)?.chatString("path")?.takeIf { assistantSafePath(it) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bg2)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = chatAssistantToolLabel(action.toolName),
                color = palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = chatAssistantStateLabel(action.status),
                color = stateColor,
                fontSize = 12.sp,
            )
        }
        if (action.preview.isNotBlank()) {
            Text(
                text = action.preview,
                color = palette.text,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            )
        }
        if (diary && action.status == "PENDING") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text = "谁可以看", color = palette.text2, fontSize = 12.sp)
                AssistantVisibilityOption(
                    label = "仅自己可见",
                    selected = visibility == "PRIVATE",
                    disabled = disabled,
                    palette = palette,
                    onClick = { visibility = "PRIVATE" },
                )
                AssistantVisibilityOption(
                    label = "本家庭可见",
                    selected = visibility == "FAMILY",
                    disabled = disabled,
                    palette = palette,
                    onClick = { visibility = "FAMILY" },
                )
            }
        } else if (diary && action.status == "DONE") {
            Text(
                text = "谁可以看 · ${if (action.visibility == "FAMILY") "本家庭可见" else "仅自己可见"}",
                color = palette.text2,
                fontSize = 12.sp,
            )
        }
        action.error?.takeIf { it.isNotBlank() }?.let { err ->
            Text(text = err, color = palette.danger, fontSize = 12.sp, lineHeight = 18.sp)
        }
        if (action.status == "PENDING") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EpButton(
                    text = "取消",
                    onClick = { controller.decideAssistant(action, false) },
                    small = true,
                    enabled = !disabled && !deciding,
                )
                EpButton(
                    text = "确认执行",
                    onClick = { controller.decideAssistant(action, true, visibility) },
                    kind = EpButtonKind.Primary,
                    small = true,
                    enabled = !disabled && !deciding,
                    loading = deciding,
                )
            }
        } else if (action.status == "DONE" && safePath != null) {
            Text(
                text = "打开",
                color = palette.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .epClickable { onOpenWeb(safePath, "打开") },
            )
        }
    }
}

@Composable
private fun AssistantVisibilityOption(
    label: String,
    selected: Boolean,
    disabled: Boolean,
    palette: Palette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .alpha(if (disabled) 0.5f else 1f)
            .clip(shape)
            .background(if (selected) palette.brand.copy(alpha = 0.12f) else palette.card, shape)
            .border(1.dp, if (selected) palette.brand.copy(alpha = 0.5f) else palette.border, shape)
            .epClickable(enabled = !disabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) palette.accent else palette.text2,
            fontSize = 11.sp,
        )
    }
}

// ---------- 轻量安全 Markdown 渲染(对应 Web renderMarkdown(proseOnly);不执行 HTML) ----------

private sealed interface AssistantMdBlock {
    data class Paragraph(val text: String) : AssistantMdBlock
    data class Heading(val text: String, val level: Int) : AssistantMdBlock
    data class ListItem(val marker: String, val text: String) : AssistantMdBlock
    data class Code(val text: String) : AssistantMdBlock
    data class Quote(val text: String) : AssistantMdBlock
}

private fun parseAssistantMarkdown(raw: String): List<AssistantMdBlock> {
    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<AssistantMdBlock>()
    val paragraph = mutableListOf<String>()
    val code = mutableListOf<String>()
    var inCode = false

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks.add(AssistantMdBlock.Paragraph(paragraph.joinToString("\n")))
            paragraph.clear()
        }
    }

    for (line in lines) {
        val trimmed = line.trim()
        if (inCode) {
            if (trimmed.startsWith("```")) {
                blocks.add(AssistantMdBlock.Code(code.joinToString("\n")))
                code.clear()
                inCode = false
            } else {
                code.add(line)
            }
            continue
        }
        if (trimmed.startsWith("```")) {
            flushParagraph()
            inCode = true
            code.clear()
            continue
        }
        if (trimmed.isEmpty()) {
            flushParagraph()
            continue
        }
        val heading = Regex("^(#{1,4})\\s+(.+)$").find(trimmed)
        if (heading != null) {
            flushParagraph()
            blocks.add(AssistantMdBlock.Heading(heading.groupValues[2], heading.groupValues[1].length))
            continue
        }
        val bullet = Regex("^[-*+]\\s+(.+)$").find(trimmed)
        if (bullet != null) {
            flushParagraph()
            blocks.add(AssistantMdBlock.ListItem("•", bullet.groupValues[1]))
            continue
        }
        val ordered = Regex("^(\\d+)[.)]\\s+(.+)$").find(trimmed)
        if (ordered != null) {
            flushParagraph()
            blocks.add(AssistantMdBlock.ListItem("${ordered.groupValues[1]}.", ordered.groupValues[2]))
            continue
        }
        if (trimmed.startsWith(">")) {
            flushParagraph()
            blocks.add(AssistantMdBlock.Quote(trimmed.removePrefix(">").trimStart()))
            continue
        }
        paragraph.add(line)
    }
    flushParagraph()
    if (inCode && code.isNotEmpty()) blocks.add(AssistantMdBlock.Code(code.joinToString("\n")))
    return blocks
}

private fun assistantInline(text: String, palette: Palette): AnnotatedString {
    return buildAnnotatedString {
        val plain = StringBuilder()
        fun flushPlain() {
            if (plain.isNotEmpty()) {
                append(plain.toString())
                plain.clear()
            }
        }
        var i = 0
        while (i < text.length) {
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flushPlain()
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            background = palette.bg2,
                        ),
                    ) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }
            if (text[i] == '*' && (i + 1 >= text.length || text[i + 1] != '*')) {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1 && (end + 1 >= text.length || text[end + 1] != '*')) {
                    flushPlain()
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }
            plain.append(text[i])
            i++
        }
        flushPlain()
    }
}

@Composable
internal fun AssistantMarkdown(content: String, palette: Palette) {
    val blocks = remember(content) { parseAssistantMarkdown(content) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        blocks.forEach { block ->
            when (block) {
                is AssistantMdBlock.Paragraph -> {
                    Text(
                        text = assistantInline(block.text, palette),
                        color = palette.text,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }
                is AssistantMdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 16.sp
                        2 -> 15.sp
                        3 -> 14.sp
                        else -> 13.sp
                    }
                    Text(
                        text = assistantInline(block.text, palette),
                        color = palette.text,
                        fontSize = size,
                        lineHeight = size * 1.45f,
                        fontWeight = FontWeight.Bold,
                    )
                }
                is AssistantMdBlock.ListItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = block.marker,
                            color = palette.text,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                        )
                        Text(
                            text = assistantInline(block.text, palette),
                            color = palette.text,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is AssistantMdBlock.Code -> {
                    Text(
                        text = block.text,
                        color = palette.text,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.bg2)
                            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                            .padding(8.dp),
                    )
                }
                is AssistantMdBlock.Quote -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .heightIn(min = 16.dp)
                                .background(palette.border, RoundedCornerShape(2.dp)),
                        )
                        Text(
                            text = assistantInline(block.text, palette),
                            color = palette.text2,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private fun assistantSafePath(path: String): Boolean {
    val p = path.trim()
    return p.length in 1..200 && p.startsWith("/") && !p.startsWith("//")
}

private fun assistantPageLabel(page: String): String = when (page.trim().lowercase()) {
    "home" -> "首页"
    "chat" -> "聊天室"
    "plan", "schedule" -> "计划"
    "reminder" -> "提醒"
    "item" -> "物品"
    "book" -> "记账本"
    "diary" -> "日记"
    "library" -> "图书"
    "wish" -> "愿望"
    "settings" -> "设置"
    "notification", "notifications" -> "通知"
    "album" -> "相册"
    "cinema" -> "放映厅"
    "music" -> "音乐"
    "health" -> "健康"
    "kitchen" -> "厨房"
    "task" -> "家庭任务"
    else -> "打开功能"
}

private fun assistantItemLabel(item: JsonElement?): String {
    if (item == null || item is JsonNull) return ""
    if (item is JsonPrimitive) return item.content
    val obj = item as? JsonObject ?: return ""
    val title = obj.chatString("title")?.takeIf { it.isNotBlank() }
        ?: obj.chatString("name")?.takeIf { it.isNotBlank() }
    val author = obj.chatString("author")?.takeIf { it.isNotBlank() }
        ?: obj.chatString("artist")?.takeIf { it.isNotBlank() }
    return listOf(
        obj.chatString("date"),
        obj.chatString("next"),
        obj.chatString("time"),
        obj.chatString("remindTime"),
        title,
        author,
        obj.chatString("room"),
        obj.chatString("year"),
        obj.chatString("location"),
    ).mapNotNull { it?.takeIf { v -> v.isNotBlank() } }.joinToString(" · ")
}

private fun assistantFields(obj: JsonObject): List<Pair<String, String>> {
    val out = mutableListOf<Pair<String, String>>()
    for ((key, value) in obj) {
        if (key in ASSISTANT_HIDDEN_KEYS) continue
        if (value is JsonNull) continue
        if (value is JsonPrimitive) {
            out.add(key to value.content)
            if (out.size >= 12) break
        }
    }
    return out
}
