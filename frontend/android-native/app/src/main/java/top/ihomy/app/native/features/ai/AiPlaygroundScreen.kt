package top.ihomy.app.nativeclient.features.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.AlbumItem
import top.ihomy.app.nativeclient.core.models.CreateAlbumRequest
import top.ihomy.app.nativeclient.core.models.PhotoItem
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.HttpClient
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

// ---------- 接口模型(对齐 backend com.ihomy.dto.Ai* 与 /ai/* 返回体) ----------

@Serializable
private data class AiCapabilityStatus(
    val available: Boolean = false,
    val model: String = "",
    val timeoutMs: Long? = null,
)

@Serializable
private data class AiStatusResponse(
    val chat: AiCapabilityStatus = AiCapabilityStatus(),
    val image: AiCapabilityStatus = AiCapabilityStatus(),
    val weatherImage: AiCapabilityStatus = AiCapabilityStatus(),
    val asr: AiCapabilityStatus = AiCapabilityStatus(),
)

@Serializable
private data class AiChatMessage(
    val role: String,
    val content: String,
)

@Serializable
private data class AiChatRequest(
    val messages: List<AiChatMessage>,
    val temperature: Double,
)

@Serializable
private data class AiChatResponse(
    val content: String = "",
    val elapsedMs: Long = 0,
)

@Serializable
private data class AiImageRequest(
    val prompt: String,
    val size: String? = null,
    val n: Int? = null,
    val imageUrls: List<String> = emptyList(),
    val seed: Long? = null,
    val guidanceScale: Double? = null,
    val watermark: Boolean? = null,
    val responseFormat: String? = null,
    val sequentialMode: String? = null,
    val sequentialMaxImages: Int? = null,
)

@Serializable
private data class AiImageResult(
    val url: String? = null,
    @SerialName("b64_json") val b64Json: String? = null,
)

@Serializable
private data class AiTranscribeResponse(
    val text: String = "",
)

@Serializable
private data class AiSaveFromUrlRequest(
    val url: String,
    val name: String,
    val description: String,
)

@Serializable
private data class WeatherBgConfig(
    val enabled: Boolean = true,
    val style: String = "photo",
    val size: String = "2048x2048",
    val refreshDays: Int = 7,
    val sceneTheme: String = "auto",
    val scene: String = "",
    val watermark: Boolean = false,
)

private data class RefImage(
    val name: String,
    val mime: String,
    val bytes: ByteArray,
)

private data class PickedAudio(
    val name: String,
    val mime: String,
    val file: File,
    val size: Long,
)

private sealed interface DecodedImage {
    data object Loading : DecodedImage
    data class Ready(val bitmap: ImageBitmap) : DecodedImage
    data object Failed : DecodedImage
}

internal const val AI_ALBUM_NAME = "AI 生图"
private const val WEATHER_BG_PREFS = "ihomy.weather_bg"
private const val WEATHER_BG_KEY = "ihomy:weather-bg-config:v1"

private val WEATHER_STYLE_OPTIONS = listOf(
    "写实摄影" to "photo",
    "复古胶片" to "film",
    "透明水彩" to "watercolor",
    "写生油画" to "oil",
    "柔和手绘" to "illustration",
    "极简插画" to "minimal",
)

private val WEATHER_THEME_OPTIONS = listOf(
    "自动轮换取景" to "auto",
    "城市街区" to "city",
    "海边与港湾" to "coast",
    "公园绿地" to "park",
    "公共广场" to "plaza",
    "赛博机械" to "cyber",
    "田野村落" to "countryside",
    "山地峡谷" to "mountain",
    "自定义取景" to "custom",
)

private val WEATHER_SIZE_OPTIONS = listOf("2048x2048", "2560x1440", "1440x2560", "1920x1920").map { it to it }

private val weatherJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiPlaygroundScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialAnchor: String? = null,
) {
    var lab by remember { mutableStateOf(initialAnchor != null) }
    if (!lab) {
        AiWorkspace(onBack) { lab = true }
        return
    }
    androidx.activity.compose.BackHandler(enabled = initialAnchor == null) { lab = false }
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Web 端 AI 接口超时 150s/180s,原生默认 30s 读超时不够;此客户端复用会话预检与 401 重放
    val aiApi = remember(env) {
        ApiClient(
            http = HttpClient(AppConfig.apiBase, buildAiOkHttpClient()),
            session = env.session,
        )
    }

    // ---- 能力状态 ----
    var capability by remember { mutableStateOf("chat") }
    var statusMap by remember { mutableStateOf<Map<String, AiCapabilityStatus>>(emptyMap()) }
    var statusLoaded by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var statusReload by remember { mutableIntStateOf(0) }

    val currentStatus = statusMap[capability] ?: AiCapabilityStatus()
    val imageModel = statusMap["image"]?.model.orEmpty().lowercase(Locale.ROOT)
    val isProImage = imageModel.contains("seedream") && imageModel.contains("pro")
    val imageCountMax = if (isProImage) 1 else 4
    val sizePresets = if (isProImage) {
        listOf("1K", "1.5K", "2K")
    } else {
        listOf("2048x2048", "1920x1920", "1440x2560", "2560x1440", "2K", "4K", "adaptive")
    }
    val sizeTierNote = if (isProImage) {
        "Seedream 5.0 pro 档位仅 1K/1.5K/2K（默认 2K），可在提示词里描述宽高比/形状让模型定大小；宽高像素值需总像素 921600~4624220（≈≥1280×720）；仅出单图"
    } else {
        "档位（2K/4K）返回比例随机，固定比例请传具体宽高值；当前模型（Seedream 5.0）要求总像素 ≥ 3686400（≥1920×1920）"
    }

    LaunchedEffect(statusReload) {
        statusError = null
        try {
            val res = aiApi.get<AiStatusResponse>("/ai/status")
            statusMap = mapOf(
                "chat" to res.chat,
                "image" to res.image,
                "asr" to res.asr,
                "weatherImage" to res.weatherImage,
            )
            statusLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            statusError = errorMessage(e, "AI 状态加载失败")
        }
    }

    // ---- 对话 ----
    var chatSystem by remember { mutableStateOf("") }
    var chatTemperature by remember { mutableStateOf(0.7) }
    var chatMessages by remember { mutableStateOf<List<AiChatMessage>>(emptyList()) }
    var chatInput by remember { mutableStateOf("") }
    var chatLoading by remember { mutableStateOf(false) }
    var chatMeta by remember { mutableStateOf("") }
    var chatMore by remember { mutableStateOf(false) }
    var chatError by remember { mutableStateOf<String?>(null) }

    // ---- 图片生成 ----
    var imagePrompt by remember { mutableStateOf("") }
    var imageSize by remember { mutableStateOf("") }
    var imageCount by remember { mutableIntStateOf(1) }
    var imageSeed by remember { mutableIntStateOf(-1) }
    var imageGuidance by remember { mutableStateOf(2.5) }
    var guidanceCustom by remember { mutableStateOf(false) }
    var imageWatermark by remember { mutableStateOf(true) }
    var imageRf by remember { mutableStateOf("url") }
    var imageSequential by remember { mutableStateOf("disabled") }
    var imageMaxImages by remember { mutableIntStateOf(4) }
    var refImages by remember { mutableStateOf<List<RefImage>>(emptyList()) }
    var imageLoading by remember { mutableStateOf(false) }
    var imageResults by remember { mutableStateOf<List<String>>(emptyList()) }
    var imageMeta by remember { mutableStateOf("") }
    var imageMore by remember { mutableStateOf(false) }
    var imageError by remember { mutableStateOf<String?>(null) }
    var aiAlbumId by remember { mutableStateOf<Long?>(null) }
    var previewUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isProImage) {
        if (isProImage) {
            imageSequential = "disabled"
            if (imageCount > 1) imageCount = 1
        }
    }

    // ---- 语音识别 ----
    var audioFile by remember { mutableStateOf<PickedAudio?>(null) }
    var audioLanguage by remember { mutableStateOf("") }
    var asrLoading by remember { mutableStateOf(false) }
    var asrResult by remember { mutableStateOf("") }
    var asrMeta by remember { mutableStateOf("") }
    var asrError by remember { mutableStateOf<String?>(null) }

    // ---- 天气背景 AI 配置(本机 SharedPreferences,对齐 Web localStorage) ----
    var weatherCfg by remember { mutableStateOf(readWeatherBgConfig(context)) }

    // ---- 文件选择:参考图(多选,最多 10 张) ----
    val refPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val remaining = 10 - refImages.size
        if (remaining <= 0) return@rememberLauncherForActivityResult
        scope.launch {
            val picked: List<RefImage> = withContext(Dispatchers.IO) {
                uris.take(remaining).mapNotNull { uri ->
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes == null || bytes.isEmpty()) {
                            null
                        } else {
                            val mime = context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() } ?: "image/jpeg"
                            val name = queryDisplayName(context, uri)?.takeIf { it.isNotBlank() } ?: "image"
                            RefImage(name = name, mime = mime, bytes = bytes)
                        }
                    }.getOrNull()
                }
            }
            if (picked.isNotEmpty()) refImages = (refImages + picked).take(10)
        }
    }

    // ---- 文件选择:音频(单文件) ----
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val picked: PickedAudio? = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes == null || bytes.isEmpty()) {
                        null
                    } else {
                        val mime = context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() } ?: "audio/mpeg"
                        val name = queryDisplayName(context, uri)?.takeIf { it.isNotBlank() } ?: "audio"
                        val temp = File(context.cacheDir, "ai_asr_${System.nanoTime()}.${audioExt(mime, name)}")
                        temp.writeBytes(bytes)
                        PickedAudio(name = name, mime = mime, file = temp, size = bytes.size.toLong())
                    }
                }.getOrNull()
            }
            if (picked == null) {
                val msg = "读取音频失败"
                asrError = msg
                toast(context, msg)
            } else {
                audioFile = picked
                asrError = null
            }
        }
    }

    // ---- 对话发送 ----
    fun sendChat() {
        val text = chatInput.trim()
        if (text.isEmpty() || chatLoading) return
        val history = chatMessages + AiChatMessage("user", text)
        chatMessages = history
        chatInput = ""
        chatLoading = true
        chatError = null
        scope.launch {
            try {
                val sys = chatSystem.trim()
                val payloadMessages = if (sys.isNotEmpty()) {
                    listOf(AiChatMessage("system", sys)) + history
                } else {
                    history
                }
                val res = aiApi.post<AiChatResponse, AiChatRequest>(
                    "/ai/chat",
                    AiChatRequest(messages = payloadMessages, temperature = chatTemperature),
                )
                chatMessages = chatMessages + AiChatMessage("assistant", res.content)
                chatMeta = "${res.elapsedMs}ms"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 保留用户消息便于改参重发
                val msg = errorMessage(e, "发送失败")
                chatError = msg
                toast(context, msg)
            } finally {
                chatLoading = false
            }
        }
    }

    // ---- 图片生成 / 自动归档到「AI 生图」相册 ----
    suspend fun ensureAiAlbumId(): Long? {
        val cached = aiAlbumId
        if (cached != null && cached > 0L) return cached
        return try {
            val albums = env.api.get<List<AlbumItem>>("/album/list")
            val found = albums.firstOrNull { it.name == AI_ALBUM_NAME }
            val id = found?.id ?: env.api.post<AlbumItem, CreateAlbumRequest>(
                "/album",
                CreateAlbumRequest(name = AI_ALBUM_NAME, type = "private"),
            ).id
            if (id > 0L) aiAlbumId = id
            id.takeIf { it > 0L }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    suspend fun saveToAlbum(url: String, prompt: String, index: Int): Boolean {
        if (url.isBlank()) return false
        val isHttp = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
        if (!isHttp && !url.startsWith("data:", ignoreCase = true)) return false
        return try {
            val albumId = ensureAiAlbumId() ?: return false
            env.api.post<List<PhotoItem>, AiSaveFromUrlRequest>(
                "/album/$albumId/photos/from-url",
                AiSaveFromUrlRequest(url = url, name = aiImageName(index), description = prompt),
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 相册保存失败静默(不影响结果展示)
            false
        }
    }

    fun genImage() {
        val prompt = imagePrompt.trim()
        if (prompt.isEmpty() || imageLoading) return
        imageLoading = true
        imageResults = emptyList()
        imageMeta = ""
        imageError = null
        previewUrl = null
        val start = System.currentTimeMillis()
        scope.launch {
            try {
                val groupMode = imageSequential == "auto"
                val refUrls = withContext(Dispatchers.Default) {
                    refImages.map { "data:${it.mime};base64,${Base64.encodeToString(it.bytes, Base64.NO_WRAP)}" }
                }
                val payload = AiImageRequest(
                    prompt = prompt,
                    size = imageSize.ifEmpty { null },
                    n = if (groupMode) null else if (isProImage) 1 else imageCount,
                    imageUrls = refUrls,
                    seed = if (imageSeed >= 0) imageSeed.toLong() else null,
                    guidanceScale = if (guidanceCustom) imageGuidance else null,
                    watermark = imageWatermark,
                    responseFormat = imageRf,
                    sequentialMode = if (groupMode) "auto" else null,
                    sequentialMaxImages = if (groupMode) imageMaxImages else null,
                )
                val data = aiApi.post<List<AiImageResult>, AiImageRequest>("/ai/image", payload)
                val results = data.mapNotNull { item ->
                    val url = item.url?.takeIf { it.isNotBlank() }
                        ?: item.b64Json?.takeIf { it.isNotBlank() }?.let { "data:image/png;base64,$it" }
                    url?.takeIf { it.isNotBlank() }
                }
                imageResults = results
                imageMeta = "${results.size} · ${System.currentTimeMillis() - start}ms"
                var saved = 0
                results.forEachIndexed { index, url ->
                    if (saveToAlbum(url, prompt, index)) saved++
                }
                if (saved > 0) imageMeta += " · 已存「AI 生图」相册 $saved 张"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = errorMessage(e, "图片生成失败")
                imageError = msg
                toast(context, msg)
            } finally {
                imageLoading = false
            }
        }
    }

    fun copyImageUrl(url: String) {
        try {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("AI 图片链接", url))
            toast(context, "已复制")
        } catch (e: Exception) {
            toast(context, "复制失败")
        }
    }

    // ---- 语音转写 ----
    fun doTranscribe() {
        val picked = audioFile
        if (picked == null || asrLoading || !currentStatus.available) return
        asrLoading = true
        asrResult = ""
        asrMeta = ""
        asrError = null
        val start = System.currentTimeMillis()
        scope.launch {
            try {
                val ext = audioExt(picked.mime, picked.name)
                val parts = buildList {
                    add(
                        MultipartBody.Part.createFormData(
                            "file",
                            "audio.$ext",
                            picked.file.asRequestBody(picked.mime.toMediaTypeOrNull()),
                        ),
                    )
                    if (audioLanguage.isNotEmpty()) {
                        add(MultipartBody.Part.createFormData("language", audioLanguage))
                    }
                }
                val res = aiApi.postMultipart<AiTranscribeResponse>("/ai/transcribe", parts)
                asrResult = res.text.ifEmpty { "(空)" }
                asrMeta = "${System.currentTimeMillis() - start}ms"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = errorMessage(e, "转写失败")
                asrError = msg
                toast(context, msg)
            } finally {
                asrLoading = false
            }
        }
    }

    // ---- 天气背景配置保存 ----
    fun saveWeatherCfg() {
        try {
            val normalized = normalizeWeatherConfig(weatherCfg)
            weatherCfg = normalized
            saveWeatherBgConfig(context, normalized)
            toast(context, "已保存")
        } catch (e: Exception) {
            toast(context, "保存失败")
        }
    }

    EpScaffold(
        title = "AI 测试台",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/ai-playground",
    ) {
        WebToolbar {
            ToolbarLeft {
                ChoiceChip(text = "对话", selected = capability == "chat") { capability = "chat" }
                ChoiceChip(text = "图片生成", selected = capability == "image") { capability = "image" }
                ChoiceChip(text = "语音识别", selected = capability == "asr") { capability = "asr" }
                if (statusLoaded) {
                    if (currentStatus.model.isNotEmpty()) {
                        EpTag(text = currentStatus.model, kind = EpTagKind.Info)
                    }
                    if (currentStatus.available) {
                        EpTag(text = "可用", kind = EpTagKind.Success)
                    } else {
                        EpTag(text = "未配置", kind = EpTagKind.Danger)
                    }
                }
            }
            ToolbarRight {
                EpTabletToolbarActions(
                    title = "AI 测试台",
                    webPath = "/tools/ai-playground",
                    onOpenWeb = onOpenWeb,
                    onRefresh = null,
                )
            }
        }

        statusError?.let { err ->
            ErrorBanner(
                message = err,
                actionText = "重试",
                onAction = { statusReload++ },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
        }

        if (statusLoaded && !currentStatus.available) {
            WarnBanner(
                text = "该能力还没有可用的模型:请到「设置 → 家庭 AI 配置」为它绑定一个模型",
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth > 920.dp
            val bodyMin = if (wide) 300.dp else 200.dp
            val innerMin = bodyMin - 28.dp

            when (capability) {
                "chat" -> AiSplit(
                    wide = wide,
                    input = {
                        PgPanel(title = "输入 · 参数", minBodyHeight = bodyMin) {
                            Box(modifier = Modifier.fillMaxWidth().heightIn(min = innerMin)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 48.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("系统提示词")
                                        EpInput(
                                            value = chatSystem,
                                            onValueChange = { chatSystem = it },
                                            modifier = Modifier.fillMaxWidth(),
                                            placeholder = "可选，为对话设定角色与规则",
                                            singleLine = false,
                                            minHeight = 78.dp,
                                            maxLines = 3,
                                        )
                                    }
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
                                        Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                            MoreToggle(
                                                text = "更多设置",
                                                hint = "采样温度",
                                                expanded = chatMore,
                                                onToggle = { chatMore = !chatMore },
                                            )
                                            if (chatMore) {
                                                Column(
                                                    modifier = Modifier.fillMaxWidth()
                                                        .padding(start = 2.dp, end = 2.dp, top = 10.dp, bottom = 4.dp),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    SectionLabel("采样温度")
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        Slider(
                                                            value = chatTemperature.toFloat(),
                                                            onValueChange = { raw ->
                                                                chatTemperature = (((raw * 10f).roundToInt() / 10f)
                                                                    .coerceIn(0f, 2f)).toDouble()
                                                            },
                                                            valueRange = 0f..2f,
                                                            steps = 19,
                                                            colors = SliderDefaults.colors(
                                                                thumbColor = palette.brand,
                                                                activeTrackColor = palette.brand,
                                                                inactiveTrackColor = palette.border,
                                                                disabledThumbColor = palette.text3,
                                                                disabledActiveTrackColor = palette.text3,
                                                                disabledInactiveTrackColor = palette.border,
                                                            ),
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        Text(
                                                            text = String.format(Locale.US, "%.1f", chatTemperature),
                                                            color = palette.text2,
                                                            fontSize = 13.sp,
                                                            textAlign = TextAlign.End,
                                                            modifier = Modifier.widthIn(min = 28.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                Row(modifier = Modifier.align(Alignment.BottomEnd)) {
                                    EpButton(
                                        text = "清空",
                                        onClick = {
                                            chatMessages = emptyList()
                                            chatMeta = ""
                                            chatError = null
                                        },
                                        small = true,
                                        enabled = chatMessages.isNotEmpty(),
                                    )
                                }
                            }
                        }
                    },
                    output = {
                        PgPanel(title = "输出 · 结果", minBodyHeight = bodyMin, bodySpacing = 10.dp) {
                            ChatMessageList(messages = chatMessages)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                EpInput(
                                    value = chatInput,
                                    onValueChange = { chatInput = it },
                                    modifier = Modifier.weight(1f),
                                    placeholder = "输入消息，Enter 发送（Shift+Enter 换行）",
                                    singleLine = false,
                                    minHeight = 60.dp,
                                    maxLines = 2,
                                )
                                EpButton(
                                    text = "发送",
                                    onClick = { sendChat() },
                                    kind = EpButtonKind.Primary,
                                    enabled = chatInput.trim().isNotEmpty(),
                                    loading = chatLoading,
                                )
                            }
                            chatError?.let { ErrorBanner(it) }
                            if (chatMeta.isNotEmpty()) {
                                Text(text = chatMeta, color = palette.text2, fontSize = 12.sp)
                            }
                        }
                    },
                )

                "image" -> AiSplit(
                    wide = wide,
                    input = {
                        PgPanel(title = "输入 · 参数", minBodyHeight = bodyMin) {
                            Box(modifier = Modifier.fillMaxWidth().heightIn(min = innerMin)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 48.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("图片描述")
                                        EpInput(
                                            value = imagePrompt,
                                            onValueChange = { imagePrompt = it },
                                            modifier = Modifier.fillMaxWidth(),
                                            placeholder = "描述想生成的画面，支持中文",
                                            singleLine = false,
                                            minHeight = 100.dp,
                                            maxLines = 4,
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("参考图（图生图，最多 10 张）")
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            refImages.forEachIndexed { index, ref ->
                                                RefImageTile(
                                                    ref = ref,
                                                    onRemove = {
                                                        refImages = refImages.filterIndexed { i, _ -> i != index }
                                                    },
                                                )
                                            }
                                            if (refImages.size < 10) {
                                                Box(
                                                    modifier = Modifier.height(56.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    EpButton(
                                                        text = "+ 添加参考图",
                                                        onClick = { refPicker.launch("image/*") },
                                                        small = true,
                                                        plain = true,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("尺寸")
                                        AiSelect(
                                            value = imageSize,
                                            options = listOf("默认（比例随机）" to "") + sizePresets.map { it to it },
                                            onChange = { imageSize = it },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Text(
                                            text = sizeTierNote,
                                            color = palette.text2,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp,
                                        )
                                    }
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
                                        Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                            MoreToggle(
                                                text = "更多设置",
                                                hint = "高级参数，通常不用改",
                                                expanded = imageMore,
                                                onToggle = { imageMore = !imageMore },
                                            )
                                            if (imageMore) {
                                                Column(
                                                    modifier = Modifier.fillMaxWidth()
                                                        .padding(start = 2.dp, end = 2.dp, top = 10.dp, bottom = 4.dp),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                        MoreField(label = "张数", modifier = Modifier.weight(1f)) {
                                                            AiStepper(
                                                                value = imageCount,
                                                                onValueChange = { imageCount = it.coerceIn(1, imageCountMax) },
                                                                min = 1,
                                                                max = imageCountMax,
                                                                enabled = !isProImage,
                                                                modifier = Modifier.fillMaxWidth(),
                                                            )
                                                        }
                                                        MoreField(label = "随机种子", modifier = Modifier.weight(1f)) {
                                                            AiSeedInput(
                                                                value = imageSeed,
                                                                onValueChange = { imageSeed = it },
                                                                modifier = Modifier.fillMaxWidth(),
                                                            )
                                                            Text(text = "-1 为随机", color = palette.text2, fontSize = 12.sp)
                                                        }
                                                    }
                                                    MoreField(label = "引导强度", modifier = Modifier.fillMaxWidth()) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            AiCheckboxRow(
                                                                label = "自定义",
                                                                checked = guidanceCustom,
                                                                onCheckedChange = { guidanceCustom = it },
                                                            )
                                                            Slider(
                                                                value = imageGuidance.toFloat(),
                                                                onValueChange = { raw ->
                                                                    imageGuidance = (((raw * 2f).roundToInt() / 2f)
                                                                        .coerceIn(1f, 10f)).toDouble()
                                                                },
                                                                valueRange = 1f..10f,
                                                                steps = 17,
                                                                enabled = guidanceCustom,
                                                                colors = SliderDefaults.colors(
                                                                    thumbColor = palette.brand,
                                                                    activeTrackColor = palette.brand,
                                                                    inactiveTrackColor = palette.border,
                                                                    disabledThumbColor = palette.text3,
                                                                    disabledActiveTrackColor = palette.text3,
                                                                    disabledInactiveTrackColor = palette.border,
                                                                ),
                                                                modifier = Modifier.width(140.dp),
                                                            )
                                                            if (guidanceCustom) {
                                                                Text(
                                                                    text = formatTrim(imageGuidance),
                                                                    color = palette.text2,
                                                                    fontSize = 13.sp,
                                                                    textAlign = TextAlign.End,
                                                                    modifier = Modifier.widthIn(min = 28.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                    if (!isProImage) {
                                                        MoreField(label = "组图模式", modifier = Modifier.fillMaxWidth()) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            ) {
                                                                AiSelect(
                                                                    value = imageSequential,
                                                                    options = listOf("关闭" to "disabled", "自动组图" to "auto"),
                                                                    onChange = { imageSequential = it },
                                                                    modifier = Modifier.width(124.dp),
                                                                )
                                                                if (imageSequential == "auto") {
                                                                    Text(text = "组图上限", color = palette.text2, fontSize = 12.sp)
                                                                    AiStepper(
                                                                        value = imageMaxImages,
                                                                        onValueChange = { imageMaxImages = it.coerceIn(1, 10) },
                                                                        min = 1,
                                                                        max = 10,
                                                                        modifier = Modifier.width(96.dp),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                                        MoreField(label = "水印", modifier = Modifier.weight(1f)) {
                                                            IhomySwitch(
                                                                checked = imageWatermark,
                                                                onCheckedChange = { imageWatermark = it },
                                                            )
                                                        }
                                                        MoreField(label = "响应格式", modifier = Modifier.weight(1f)) {
                                                            AiSelect(
                                                                value = imageRf,
                                                                options = listOf("url" to "url", "b64_json" to "b64_json"),
                                                                onChange = { imageRf = it },
                                                                modifier = Modifier.width(124.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                            } else {
                                                Text(
                                                    text = "未自定义的参数不进请求体（用模型默认）；自动组图时张数由组图上限控制，单张生成仍用「张数」",
                                                    color = palette.text2,
                                                    fontSize = 12.sp,
                                                    lineHeight = 18.sp,
                                                    modifier = Modifier.padding(horizontal = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(modifier = Modifier.align(Alignment.BottomEnd)) {
                                    EpButton(
                                        text = "生成",
                                        onClick = { genImage() },
                                        kind = EpButtonKind.Primary,
                                        enabled = imagePrompt.trim().isNotEmpty(),
                                        loading = imageLoading,
                                    )
                                }
                            }
                        }
                    },
                    output = {
                        PgPanel(
                            title = "输出 · 结果",
                            minBodyHeight = bodyMin,
                            bodySpacing = 12.dp,
                            footerText = imageMeta,
                        ) {
                            imageError?.let { ErrorBanner(it) }
                            when {
                                imageLoading -> Box(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = palette.brand, strokeWidth = 2.5.dp)
                                }

                                imageResults.isNotEmpty() -> EpAdaptiveGrid(
                                    items = imageResults,
                                    minCellWidth = 150.dp,
                                    spacing = 12.dp,
                                ) { url ->
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(palette.bg2)
                                                .epClickable { previewUrl = url },
                                        ) {
                                            AiResultImage(url = url, modifier = Modifier.fillMaxSize())
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Start,
                                        ) {
                                            EpButton(
                                                text = "复制链接",
                                                onClick = { copyImageUrl(url) },
                                                kind = EpButtonKind.Text,
                                                small = true,
                                            )
                                        }
                                    }
                                }

                                else -> Box(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = innerMin),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "生成的图片会显示在这里",
                                        color = palette.text2,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    },
                )

                else -> AiSplit(
                    wide = wide,
                    input = {
                        PgPanel(title = "输入 · 参数", minBodyHeight = bodyMin) {
                            Box(modifier = Modifier.fillMaxWidth().heightIn(min = innerMin)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 48.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("选择音频")
                                        EpButton(
                                            text = "选择音频",
                                            onClick = { audioPicker.launch("audio/*") },
                                            enabled = currentStatus.available,
                                        )
                                        val picked = audioFile
                                        if (picked != null) {
                                            Text(
                                                text = "${picked.name} (${(picked.size / 1024.0).roundToInt()}KB)",
                                                color = palette.text2,
                                                fontSize = 13.sp,
                                            )
                                        }
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("语言")
                                        AiSelect(
                                            value = audioLanguage,
                                            options = listOf("中文 (zh)" to "zh", "English (en)" to "en"),
                                            onChange = { audioLanguage = it },
                                            placeholder = "语言",
                                            clearable = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                Row(modifier = Modifier.align(Alignment.BottomEnd)) {
                                    EpButton(
                                        text = "转写",
                                        onClick = { doTranscribe() },
                                        kind = EpButtonKind.Primary,
                                        enabled = audioFile != null && currentStatus.available,
                                        loading = asrLoading,
                                    )
                                }
                            }
                        }
                    },
                    output = {
                        PgPanel(title = "输出 · 结果", minBodyHeight = bodyMin, footerText = asrMeta) {
                            asrError?.let { ErrorBanner(it) }
                            if (asrResult.isNotEmpty()) {
                                Text(
                                    text = asrResult,
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    lineHeight = 22.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.card2)
                                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                        .padding(12.dp),
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = innerMin),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "识别结果会显示在这里",
                                        color = palette.text2,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    },
                )
            }
        }

        WeatherBgPanel(
            config = weatherCfg,
            onConfigChange = { weatherCfg = it },
            onSave = { saveWeatherCfg() },
            defaultOpen = initialAnchor == "weather-background",
        )
    }

    // ---- 图片预览(全屏遮罩,点击关闭) ----
    val currentPreview = previewUrl
    if (currentPreview != null) {
        Dialog(
            onDismissRequest = { previewUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.86f))
                    .epClickable { previewUrl = null },
                contentAlignment = Alignment.Center,
            ) {
                AiResultImage(
                    url = currentPreview,
                    fit = true,
                    modifier = Modifier.padding(16.dp).fillMaxWidth().aspectRatio(1f),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .epClickable { previewUrl = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "×", color = Color.White, fontSize = 22.sp)
                }
            }
        }
    }
}

// ---------- 布局与通用控件 ----------

@Composable
private fun AiSplit(
    wide: Boolean,
    input: @Composable () -> Unit,
    output: @Composable () -> Unit,
) {
    if (wide) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val gap = 18.dp
            val inputWidth = minOf((maxWidth - gap) * 0.4f, 420.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.Top,
            ) {
                Box(modifier = Modifier.width(inputWidth)) { input() }
                Box(modifier = Modifier.weight(1f)) { output() }
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            input()
            output()
        }
    }
}

@Composable
private fun PgPanel(
    title: String,
    modifier: Modifier = Modifier,
    minBodyHeight: Dp = 300.dp,
    bodySpacing: Dp = 14.dp,
    footerText: String? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.bg2)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = title,
                color = palette.text2,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.06.em,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.line))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minBodyHeight)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(bodySpacing),
            content = body,
        )
        if (!footerText.isNullOrEmpty()) {
            Text(
                text = footerText,
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun MoreToggle(
    text: String,
    hint: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .epClickable { onToggle() }
            .padding(horizontal = 2.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = text, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(
            text = hint,
            color = palette.text2,
            fontSize = 11.sp,
            modifier = Modifier.weight(1f),
        )
        Text(text = if (expanded) "▴" else "▾", color = palette.text2, fontSize = 11.sp)
    }
}

@Composable
private fun MoreField(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(label)
        content()
    }
}

@Composable
private fun AiSelect(
    value: String,
    options: List<Pair<String, String>>,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    clearable: Boolean = false,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val borderColor = palette.border
    val inputBg = palette.card
    val placeholderColor = if (palette.isDark) {
        Color(0xFFE8DCC8).copy(alpha = 0.35f)
    } else {
        Color(0xFFC4B8A8).copy(alpha = 0.70f)
    }
    val matched = options.firstOrNull { it.second == value }?.first
    val hasValue = matched != null || value.isNotEmpty()
    val display = matched ?: value.ifEmpty { placeholder }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(shape)
                .background(inputBg, shape)
                .border(1.dp, borderColor, shape)
                .epClickable(enabled = enabled) { open = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = display,
                color = when {
                    !hasValue -> placeholderColor
                    !enabled -> palette.text3
                    else -> palette.text
                },
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (clearable && value.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .epClickable { onChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "×", color = palette.text3, fontSize = 13.sp)
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            EpGlyphIcon(EpGlyph.ArrowDown, palette.text2, size = 12.dp)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.widthIn(min = 140.dp),
        ) {
            options.forEach { (label, optionValue) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            color = if (optionValue == value) palette.brand else palette.text,
                            fontSize = 13.sp,
                            fontWeight = if (optionValue == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onChange(optionValue)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun AiStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    min: Int,
    max: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val borderColor = palette.border
    val inputBg = palette.card
    val buttonBg = if (palette.isDark) palette.card2 else Color(0xFFF5F7FA)
    val fg = if (enabled) palette.text else palette.text3
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(inputBg, shape)
            .border(1.dp, borderColor, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .epClickable(enabled = enabled && value > min) {
                    onValueChange((value - 1).coerceIn(min, max))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "−",
                color = if (enabled && value > min) fg else palette.text3,
                fontSize = 15.sp,
            )
        }
        BasicTextField(
            value = value.toString(),
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }
                val parsed = digits.toIntOrNull() ?: min
                onValueChange(parsed.coerceIn(min, max))
            },
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = fg, fontSize = 13.sp, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(palette.brand),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    inner()
                }
            },
        )
        Box(
            modifier = Modifier
                .width(32.dp)
                .fillMaxHeight()
                .background(buttonBg)
                .epClickable(enabled = enabled && value < max) {
                    onValueChange((value + 1).coerceIn(min, max))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+",
                color = if (enabled && value < max) fg else palette.text3,
                fontSize = 15.sp,
            )
        }
    }
}

@Composable
private fun AiSeedInput(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    EpInput(
        value = text,
        onValueChange = { raw ->
            val cleaned = raw.filter { it.isDigit() || it == '-' }.take(11)
            if (cleaned.isEmpty() || cleaned == "-") {
                text = cleaned
            } else {
                val parsed = cleaned.toLongOrNull()
                if (parsed != null) {
                    val clamped = parsed.coerceIn(-1L, 2147483647L).toInt()
                    text = clamped.toString()
                    onValueChange(clamped)
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun AiCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val boxShape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .epClickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(boxShape)
                .background(if (checked) palette.brand else Color.Transparent)
                .border(1.dp, if (checked) palette.brand else palette.border, boxShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                EpGlyphIcon(EpGlyph.Check, palette.brandText, size = 11.dp)
            }
        }
        Text(text = label, color = palette.text, fontSize = 13.sp)
    }
}

@Composable
private fun WarnBanner(text: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.warning.copy(alpha = 0.12f))
            .border(1.dp, palette.warning.copy(alpha = 0.32f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier.size(18.dp).clip(CircleShape).background(palette.warning),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "!", color = palette.card, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            text = text,
            color = palette.text,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.danger.copy(alpha = 0.10f))
            .border(1.dp, palette.danger.copy(alpha = 0.32f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier.size(18.dp).clip(CircleShape).background(palette.danger),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "!", color = palette.card, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            text = message,
            color = palette.danger,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f),
        )
        if (actionText != null && onAction != null) {
            EpButton(
                text = actionText,
                onClick = onAction,
                kind = EpButtonKind.DangerText,
                small = true,
            )
        }
    }
}

@Composable
private fun ChatMessageList(messages: List<AiChatMessage>) {
    val palette = LocalPalette.current
    val scroll = rememberScrollState()
    LaunchedEffect(messages.size) {
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 200.dp, max = 320.dp)
            .clip(shape)
            .background(palette.bg2)
            .border(1.dp, palette.border, shape)
            .padding(12.dp),
    ) {
        val bubbleMax = maxWidth * 0.78f
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "还没有对话，输入消息开始测试", color = palette.text2, fontSize = 13.sp)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                messages.forEach { message ->
                    val isUser = message.role == "user"
                    val bubbleShape = RoundedCornerShape(12.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                    ) {
                        Text(
                            text = message.content,
                            color = if (isUser) Color.White else palette.text,
                            fontSize = 13.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier
                                .widthIn(max = bubbleMax)
                                .clip(bubbleShape)
                                .background(if (isUser) palette.accent else palette.card)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RefImageTile(ref: RefImage, onRemove: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(shape)
            .background(palette.bg2)
            .border(1.dp, palette.border, shape),
    ) {
        val decoded by produceState<DecodedImage>(initialValue = DecodedImage.Loading, ref.bytes) {
            value = withContext(Dispatchers.IO) {
                val bmp = decodeBytesToBitmap(ref.bytes, 512)
                if (bmp != null) DecodedImage.Ready(bmp) else DecodedImage.Failed
            }
        }
        when (val state = decoded) {
            is DecodedImage.Ready -> Image(
                bitmap = state.bitmap,
                contentDescription = ref.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            DecodedImage.Failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "图", color = palette.text2, fontSize = 12.sp)
            }

            DecodedImage.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = palette.brand,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(16.dp)
                .clip(RoundedCornerShape(bottomStart = 8.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .epClickable { onRemove() },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "×", color = Color.White, fontSize = 12.sp, lineHeight = 12.sp)
        }
    }
}

@Composable
private fun AiResultImage(
    url: String,
    modifier: Modifier = Modifier,
    fit: Boolean = false,
) {
    val palette = LocalPalette.current
    val scale = if (fit) ContentScale.Fit else ContentScale.Crop
    if (url.startsWith("data:", ignoreCase = true)) {
        val decoded by produceState<DecodedImage>(initialValue = DecodedImage.Loading, url) {
            value = withContext(Dispatchers.IO) {
                val bmp = decodeDataUrl(url, 1440)
                if (bmp != null) DecodedImage.Ready(bmp) else DecodedImage.Failed
            }
        }
        when (val state = decoded) {
            is DecodedImage.Ready -> Image(
                bitmap = state.bitmap,
                contentDescription = "AI 生成图片",
                contentScale = scale,
                modifier = modifier,
            )

            DecodedImage.Failed -> Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Text(text = "图片解码失败", color = palette.text2, fontSize = 12.sp)
            }

            DecodedImage.Loading -> Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = palette.brand,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    } else {
        AsyncImage(
            model = AppConfig.fileUrl(url),
            contentDescription = "AI 生成图片",
            contentScale = scale,
            modifier = modifier,
        )
    }
}

@Composable
private fun DashedDivider(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .drawBehind {
                drawLine(
                    color = palette.border,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = size.height,
                    pathEffect = PathEffect.dashPathEffect(
                        intervals = floatArrayOf(4.dp.toPx(), 3.dp.toPx()),
                        phase = 0f,
                    ),
                )
            },
    )
}

@Composable
private fun WeatherBgPanel(
    config: WeatherBgConfig,
    onConfigChange: (WeatherBgConfig) -> Unit,
    onSave: () -> Unit,
    defaultOpen: Boolean = false,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(defaultOpen) }
    EpCard(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .epClickable { open = !open },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "天气背景 AI 生成",
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(text = if (open) "▴" else "▾", color = palette.text2, fontSize = 11.sp)
        }
        Text(
            text = "为这台设备的天气窗选择风格。保存后，下次加载天气背景时会复用相同设置的图片，或使用家庭图片模型生成新图。",
            color = palette.text2,
            fontSize = 12.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (open) {
            DashedDivider(Modifier.padding(top = 12.dp))
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        MoreField(label = "启用 AI 背景", modifier = Modifier.weight(1f)) {
                            IhomySwitch(
                                checked = config.enabled,
                                onCheckedChange = { onConfigChange(config.copy(enabled = it)) },
                            )
                        }
                        MoreField(label = "画面风格", modifier = Modifier.weight(1f)) {
                            AiSelect(
                                value = config.style,
                                options = WEATHER_STYLE_OPTIONS,
                                onChange = { onConfigChange(config.copy(style = it)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        MoreField(label = "取景主题", modifier = Modifier.weight(1f)) {
                            AiSelect(
                                value = config.sceneTheme,
                                options = WEATHER_THEME_OPTIONS,
                                onChange = { onConfigChange(config.copy(sceneTheme = it)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        MoreField(label = "图片尺寸", modifier = Modifier.weight(1f)) {
                            AiSelect(
                                value = config.size,
                                options = WEATHER_SIZE_OPTIONS,
                                onChange = { onConfigChange(config.copy(size = it)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        MoreField(label = "图组保鲜（天）", modifier = Modifier.weight(1f)) {
                            AiStepper(
                                value = config.refreshDays,
                                onValueChange = { onConfigChange(config.copy(refreshDays = it)) },
                                min = 1,
                                max = 30,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        MoreField(label = "水印", modifier = Modifier.weight(1f)) {
                            IhomySwitch(
                                checked = config.watermark,
                                onCheckedChange = { onConfigChange(config.copy(watermark = it)) },
                            )
                        }
                    }
                    if (config.sceneTheme == "custom") {
                        MoreField(label = "自定义场景", modifier = Modifier.fillMaxWidth()) {
                            EpInput(
                                value = config.scene,
                                onValueChange = { onConfigChange(config.copy(scene = it)) },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = "例如「从高架栈桥俯看机械港口」。留空时自动轮换取景。",
                                singleLine = false,
                                minHeight = 68.dp,
                                maxLines = 2,
                                maxLength = 200,
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    EpButton(
                        text = "保存配置",
                        onClick = onSave,
                        kind = EpButtonKind.Primary,
                        small = true,
                    )
                }
            }
        }
    }
}

// ---------- 工具函数 ----------

private fun buildAiOkHttpClient(): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(200, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .callTimeout(210, TimeUnit.SECONDS)
        .build()

private fun errorMessage(e: Exception, fallback: String): String {
    val apiMessage = (e as? ApiError)?.userMessage
    if (!apiMessage.isNullOrBlank()) return apiMessage
    val message = e.message
    return if (!message.isNullOrBlank()) message else fallback
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun formatTrim(value: Double): String {
    return if (value == value.toInt().toDouble()) value.toInt().toString() else value.toString()
}

private fun aiImageName(index: Int): String {
    val stamp = SimpleDateFormat("yyyy-MM-dd-HH-mm", Locale.getDefault()).format(Date())
    return "AI-$stamp-${index + 1}"
}

private fun audioExt(mime: String, name: String): String {
    val fromName = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (fromName.isNotEmpty() && fromName.length <= 5 && fromName.all { it.isLetterOrDigit() }) {
        return fromName
    }
    return when {
        mime.contains("wav", ignoreCase = true) -> "wav"
        mime.contains("mp4", ignoreCase = true) || mime.contains("m4a", ignoreCase = true) ||
            mime.contains("aac", ignoreCase = true) -> "m4a"
        mime.contains("ogg", ignoreCase = true) -> "ogg"
        mime.contains("flac", ignoreCase = true) -> "flac"
        mime.contains("webm", ignoreCase = true) -> "webm"
        else -> "mp3"
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) cursor.getString(index) else null
        }
    }.getOrNull()
}

private fun decodeDataUrl(dataUrl: String, maxSide: Int): ImageBitmap? {
    val comma = dataUrl.indexOf(',')
    if (comma < 0) return null
    val encoded = dataUrl.substring(comma + 1)
    val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: return null
    return decodeBytesToBitmap(bytes, maxSide)
}

private fun decodeBytesToBitmap(bytes: ByteArray, maxSide: Int = 1440): ImageBitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
        bitmap.asImageBitmap()
    }.getOrNull()
}

internal fun weatherBackgroundEnabled(context: Context) = readWeatherBgConfig(context).enabled

private fun readWeatherBgConfig(context: Context): WeatherBgConfig {
    return try {
        val raw = context.getSharedPreferences(WEATHER_BG_PREFS, Context.MODE_PRIVATE)
            .getString(WEATHER_BG_KEY, null)
        if (raw.isNullOrBlank()) {
            WeatherBgConfig()
        } else {
            normalizeWeatherConfig(weatherJson.decodeFromString(WeatherBgConfig.serializer(), raw))
        }
    } catch (e: Exception) {
        WeatherBgConfig()
    }
}

private fun saveWeatherBgConfig(context: Context, config: WeatherBgConfig) {
    context.getSharedPreferences(WEATHER_BG_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(WEATHER_BG_KEY, weatherJson.encodeToString(WeatherBgConfig.serializer(), config))
        .apply()
}

private fun normalizeWeatherConfig(raw: WeatherBgConfig): WeatherBgConfig {
    val style = raw.style.takeIf { id -> WEATHER_STYLE_OPTIONS.any { it.second == id } } ?: "photo"
    val scene = raw.scene.trim().take(200)
    val sceneTheme = raw.sceneTheme.takeIf { id -> WEATHER_THEME_OPTIONS.any { it.second == id } }
        ?: if (scene.isNotEmpty()) "custom" else "auto"
    val size = raw.size.takeIf { s -> WEATHER_SIZE_OPTIONS.any { it.second == s } } ?: "2048x2048"
    return raw.copy(
        style = style,
        size = size,
        refreshDays = raw.refreshDays.coerceIn(1, 30),
        sceneTheme = sceneTheme,
        scene = scene,
    )
}
