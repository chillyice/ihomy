package top.ihomy.app.nativeclient.features.kitchen

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.album.rememberCameraCapture
import top.ihomy.app.nativeclient.features.chat.ChatVoiceRecorder

@Composable
internal fun RecipeStepEditRow(
    index: Int,
    step: RecipeStep,
    onEdit: (RecipeStep) -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalPalette.current
    var preview by remember(step.audioUrl, step.videoUrl) { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("第 ${index + 1} 步", Modifier.weight(1f), color = palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            EpButton("删除", onClick = onRemove, kind = EpButtonKind.DangerText, dialog = true)
        }
        EpInput(
            value = step.content, onValueChange = { onEdit(step.copy(content = it)) },
            placeholder = "写下做法，或直接录制", minHeight = 76.dp, singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
        if (step.imageUrl.isNotBlank()) {
            AsyncImage(
                model = AppConfig.fileUrl(step.imageUrl), contentDescription = "第 ${index + 1} 步图片",
                modifier = Modifier.fillMaxWidth().height(166.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit,
            )
            EpButton("移除图片", { onEdit(step.copy(imageUrl = "")) }, dialog = true)
        }
        listOf("视频" to step.videoUrl, "语音" to step.audioUrl).forEach { (name, url) ->
            if (url.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EpButton("播放$name", { preview = name }, Modifier.weight(1f), dialog = true)
                    EpButton("移除$name", {
                        onEdit(if (name == "视频") step.copy(videoUrl = "") else step.copy(audioUrl = ""))
                    }, Modifier.weight(1f), dialog = true)
                }
            }
        }
        RecipeGuidance(step)
        EpButton("＋ 添加内容", onAdd, Modifier.fillMaxWidth(), dialog = true)
    }
    if (preview.isNotEmpty()) {
        EpDialog("步骤$preview", onDismiss = { preview = "" }, width = 500.dp) {
            RecipePlayback(if (preview == "视频") step.videoUrl else step.audioUrl, video = preview == "视频")
        }
    }
}

@Composable
internal fun RecipeStepTools(
    number: Int,
    step: RecipeStep,
    ingredients: List<RecipeIngredient>,
    onUpdate: (RecipeStep) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val api = LocalEnvironment.current.api
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var panel by rememberSaveable { mutableStateOf("添加内容") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var retryCapture by remember { mutableStateOf<Pair<File, String>?>(null) }
    DisposableEffect(Unit) { onDispose { retryCapture?.first?.delete() } }

    suspend fun upload(kind: String, send: suspend () -> String) {
        if (busy) return
        busy = true
        error = ""
        try {
            val url = send()
            check(url.isNotBlank())
            onUpdate(when (kind) {
                "video" -> step.copy(videoUrl = url)
                "audio" -> step.copy(audioUrl = url)
                else -> step.copy(imageUrl = url)
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "上传失败，请重试"
        } finally {
            busy = false
        }
    }

    suspend fun sendFile(file: File, type: String) {
        upload(type.substringBefore('/')) {
            val part = MultipartBody.Part.createFormData("file", file.name, file.asRequestBody(type.toMediaType()))
            api.postMultipartLong<UploadResult>("/kitchen/media", listOf(part)).url
        }
    }
    suspend fun sendCapture(file: File, type: String) {
        sendFile(file, type)
        if (error.isNotEmpty()) {
            // 相机用完会回收原文件，同目录重命名保留到重试或关闭为止。
            val retained = File(file.parentFile, "retry_" + file.name)
            if (file.renameTo(retained)) retryCapture = retained to type
        }
    }
    val photo = rememberCameraCapture { sendCapture(it, "image/jpeg") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val kind = context.contentResolver.getType(uri)?.substringBefore('/')
            if (kind !in listOf("audio", "video", "image")) {
                error = "请选择照片、视频或语音文件"
            } else scope.launch {
                upload(kind.orEmpty()) { uploadPickedMedia(context, api, uri, kind == "video", recipeStep = true) }
            }
        }
    }
    val videoPermissions = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (videoPermissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) panel = "录视频"
        else error = "录视频需要相机和麦克风权限，也可以从相册选择"
    }

    EpDialog("第 $number 步 · $panel", onDismiss = { if (!busy) onDismiss() }, width = 480.dp, showClose = !busy) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (panel) {
                "添加内容" -> {
                    val options = listOf("拍照", "录视频", "录语音", "从相册选", "本步用料", "火候", "计时")
                    options.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { option ->
                                RecipeAction(option, Modifier.weight(1f), enabled = !busy) {
                                    retryCapture?.first?.delete()
                                    retryCapture = null
                                    error = ""
                                    when (option) {
                                        "拍照" -> photo()
                                        "录视频" -> permission.launch(videoPermissions)
                                        "从相册选" -> pick.launch(arrayOf("image/*", "video/*", "audio/*"))
                                        else -> panel = option
                                    }
                                }
                            }
                        }
                    }
                    Text("录制内容仅当前家庭可见", color = palette.text2, fontSize = 14.sp)
                }
                "录语音" -> RecipeVoiceCapture(busy, retry = error.isNotEmpty(), onReset = { error = "" }) { file ->
                    scope.launch { sendFile(file, "audio/wav") }
                }
                "录视频" -> RecipeVideoCapture(busy, retry = error.isNotEmpty(), onReset = { error = "" }) { file ->
                    scope.launch { sendFile(file, "video/mp4") }
                }
                "本步用料" -> StepAmounts(step, ingredients, onUpdate)
                "火候" -> {
                    recipeHeats.forEach { (code, label) ->
                        RecipeAction(label, Modifier.fillMaxWidth(), selected = step.heat == code) { onUpdate(step.copy(heat = code)) }
                    }
                    EpButton("清除", { onUpdate(step.copy(heat = "")) }, dialog = true)
                }
                "计时" -> StepTime(step.timerSeconds) { onUpdate(step.copy(timerSeconds = it)) }
            }
            if (busy) Text("正在上传…", color = palette.text2)
            if (error.isNotEmpty()) Text(error, color = palette.danger)
            retryCapture?.let { (file, type) ->
                RecipeAction("重新上传", Modifier.fillMaxWidth(), enabled = !busy) {
                    scope.launch { sendFile(file, type) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepAmounts(step: RecipeStep, all: List<RecipeIngredient>, apply: (RecipeStep) -> Unit) {
    val palette = LocalPalette.current
    var items by remember { mutableStateOf(step.ingredients) }
    Text(if (all.isEmpty()) "先在用料清单中添加食材" else "选中用料后可以单独调整本步用量。", color = palette.text2)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        all.forEach { item ->
            val selected = items.any { it.name == item.name }
            RecipeAction("${item.name} ${item.quantity}${item.unit}", selected = selected) {
                items = if (selected) items.filterNot { it.name == item.name } else items + item
            }
        }
    }
    fun update(i: Int, item: RecipeIngredient) {
        items = items.toMutableList().also { it[i] = item }
    }
    items.forEachIndexed { index, item ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.name, Modifier.weight(1f), color = palette.text)
            EpInput(item.quantity, { update(index, item.copy(quantity = it)) }, Modifier.weight(1f), placeholder = "用量")
            EpInput(item.unit, { update(index, item.copy(unit = it)) }, Modifier.weight(1f), placeholder = "单位")
            RecipeAction("移除") { items = items.filterIndexed { i, _ -> i != index } }
        }
    }
    EpButton("确定", { apply(step.copy(ingredients = items)) }, Modifier.fillMaxWidth(), EpButtonKind.Primary, dialog = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepTime(initial: Int, apply: (Int) -> Unit) {
    val seconds = initial.takeIf { it > 0 } ?: 60
    var m by remember { mutableStateOf((seconds / 60).toString()) }
    var s by remember { mutableStateOf((seconds % 60).toString()) }
    val minutes = m.toIntOrNull() ?: 0
    val remainder = s.toIntOrNull() ?: 0
    val total = minutes * 60 + remainder
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(30, 60, 180, 300, 600, 1800).forEach { n ->
            RecipeAction(if (n < 60) "$n 秒" else "${n / 60} 分钟", selected = n == total) {
                m = (n / 60).toString()
                s = (n % 60).toString()
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        EpInput(m, { m = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), keyboardType = KeyboardType.Number)
        Text("分", color = LocalPalette.current.text)
        EpInput(s, { s = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), keyboardType = KeyboardType.Number)
        Text("秒", color = LocalPalette.current.text)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        EpButton("清除", { apply(0) }, Modifier.weight(1f), dialog = true)
        EpButton("确定", { apply(total) }, Modifier.weight(1f), EpButtonKind.Primary, dialog = true,
            enabled = minutes < 1440 && remainder < 60 && total > 0)
    }
}

@Composable
private fun RecipeVoiceCapture(busy: Boolean, retry: Boolean, onReset: () -> Unit, onAccept: (File) -> Unit) {
    val context = LocalContext.current
    val recorder = remember { ChatVoiceRecorder(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var recording by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<File?>(null) }
    var elapsed by remember { mutableIntStateOf(0) }
    var disposed by remember { mutableStateOf(false) }
    fun fail() = Toast.makeText(context, "未能录音，请检查麦克风权限并重试", Toast.LENGTH_SHORT).show()
    fun begin() {
        if (busy || changing || recording || disposed) return
        onReset()
        preview?.delete()
        preview = null
        changing = true
        scope.launch {
            try {
                // 不在录音器初始化途中取消，离开后立即释放设备。
                withContext(NonCancellable) {
                    recorder.start()
                    if (disposed || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) recorder.cancel()
                    else {
                        elapsed = 0
                        recording = true
                    }
                }
            } catch (_: Exception) { if (!disposed) fail() }
            finally { changing = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) begin() else fail()
    }
    fun stop() {
        if (changing || !recording) return
        changing = true
        recording = false
        scope.launch {
            try {
                withContext(NonCancellable) {
                    val file = recorder.stop()
                    if (!disposed && file != null && file.length() > 44) preview = file
                    else {
                        file?.delete()
                        if (!disposed) fail()
                    }
                }
            } finally { changing = false }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stop() }
        lifecycle.addObserver(observer)
        onDispose {
            disposed = true
            lifecycle.removeObserver(observer)
            if (!changing) recorder.cancel()
            preview?.delete()
        }
    }
    LaunchedEffect(recording) {
        if (recording) {
            val start = android.os.SystemClock.elapsedRealtime()
            while (recording) {
                delay(250)
                elapsed = ((android.os.SystemClock.elapsedRealtime() - start) / 1000).toInt()
                if (elapsed >= 120) stop()
            }
        }
    }
    Text("点一下开始，再点一下结束。最长 2 分钟。", color = LocalPalette.current.text2)
    Text(stepClock(elapsed), fontSize = 28.sp, color = LocalPalette.current.text, fontWeight = FontWeight.Bold)
    val file = preview
    if (file != null) {
        RecipePlayback(file.path, video = false, local = true, autoPlay = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EpButton("重录", { begin() }, Modifier.weight(1f), dialog = true, enabled = !busy)
            EpButton(if (retry) "重新上传" else "使用这段", { onAccept(file) }, Modifier.weight(1f),
                EpButtonKind.Primary, dialog = true, enabled = !busy)
        }
    } else {
        EpButton(if (recording) "停止录制" else "开始录制", onClick = {
            if (recording) stop()
            else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }, modifier = Modifier.fillMaxWidth(), kind = if (recording) EpButtonKind.Danger else EpButtonKind.Primary,
            dialog = true, enabled = !changing && !busy)
    }
}
