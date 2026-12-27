package top.ihomy.app.nativeclient.features.diary

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.features.home.RecentActivityStore
import top.ihomy.app.nativeclient.core.design.AudiencePicker
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.VisibilityPickerButton
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.needsAudience
import top.ihomy.app.nativeclient.core.models.AudiencePayload
import top.ihomy.app.nativeclient.core.models.AudienceResponse
import top.ihomy.app.nativeclient.core.models.AudienceSaveResponse
import top.ihomy.app.nativeclient.core.models.CreatedId
import top.ihomy.app.nativeclient.core.models.DiaryItem
import top.ihomy.app.nativeclient.core.models.DiaryPayload
import top.ihomy.app.nativeclient.core.models.DoodleStroke
import top.ihomy.app.nativeclient.core.models.ShareDefaultsResponse
import top.ihomy.app.nativeclient.core.models.ShareFamily
import top.ihomy.app.nativeclient.core.models.WeatherText
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.Palette
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

/** 涂鸦控制器:笔画/实时笔/撤销重做/画笔参数,指针事件与笔盘共用同一份状态。 */
private class DiaryDoodleController {
    val strokes = mutableStateOf<List<DoodleStroke>>(emptyList())
    val live = mutableStateOf<DoodleStroke?>(null)
    val history = mutableStateOf<List<List<DoodleStroke>>>(emptyList())
    val hIndex = mutableIntStateOf(-1)
    val activeBrush = mutableStateOf<String?>(null)
    val brushSize = mutableIntStateOf(4)
    val brushAlpha = mutableIntStateOf(100)
    val pickedColor = mutableStateOf<String?>(null)

    val canUndo: Boolean get() = hIndex.intValue > 0
    val canRedo: Boolean get() = hIndex.intValue < history.value.size - 1

    fun reset(list: List<DoodleStroke>) {
        strokes.value = list
        live.value = null
        history.value = listOf(list)
        hIndex.intValue = 0
    }

    fun pushHistory() {
        val next = history.value.take(hIndex.intValue + 1).toMutableList()
        next.add(strokes.value)
        history.value = next
        hIndex.intValue = next.size - 1
    }

    fun commit() {
        val cur = live.value ?: return
        if (cur.pts.isEmpty()) {
            live.value = null
            return
        }
        strokes.value = strokes.value + cur
        live.value = null
        pushHistory()
    }

    fun undo() {
        if (!canUndo) return
        hIndex.intValue -= 1
        strokes.value = history.value[hIndex.intValue]
        live.value = null
    }

    fun redo() {
        if (!canRedo) return
        hIndex.intValue += 1
        strokes.value = history.value[hIndex.intValue]
        live.value = null
    }

    fun currentColor(dark: Boolean): String =
        pickedColor.value ?: if (dark) "#F5F2EA" else DIARY_INK_COLORS[0]
}

/** 日记编辑页:1:1 移植 DiaryEdit.vue(单张信纸按整页自适应高度,涂鸦笔盘宽屏在右、窄屏在上)。 */
@Composable
fun DiaryEditScreen(
    diaryId: Long?,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onSaved: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEdit = diaryId != null
    val mode by env.themeStore.mode.collectAsState()
    val dusk = mode == ThemePalettes.DUSK

    var authorId by remember(diaryId) { mutableStateOf(env.session.currentUserSnapshot()?.id) }
    var content by remember { mutableStateOf("") }
    var mood by remember { mutableStateOf("") }
    var weather by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var time by remember { mutableStateOf(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))) }
    var visibility by remember { mutableStateOf("PRIVATE") }
    var saving by remember { mutableStateOf(false) }
    var originalPhotos by remember(diaryId) { mutableStateOf(emptyList<String>()) }
    var photos by remember(diaryId) { mutableStateOf(emptyList<String>()) }
    var uploadingPhoto by remember(diaryId) { mutableStateOf(false) }
    var ready by remember(diaryId) { mutableStateOf(!isEdit) }
    var retry by remember(diaryId) { mutableIntStateOf(0) }
    var loadError by remember(diaryId) { mutableStateOf<String?>(null) }

    var shareDialog by remember { mutableStateOf(false) }
    var shareLoading by remember { mutableStateOf(false) }
    var audienceFamilies by remember { mutableStateOf<List<ShareFamily>>(emptyList()) }
    var audienceSelected by remember { mutableStateOf<List<Long>>(emptyList()) }
    var audienceCanShare by remember { mutableStateOf(true) }
    var audienceLoaded by remember { mutableStateOf(false) }

    var picker by remember { mutableStateOf<String?>(null) }
    var dateDialogOpen by remember { mutableStateOf(false) }
    var timeDialogOpen by remember { mutableStateOf(false) }
    var dateY by remember { mutableStateOf("") }
    var dateM by remember { mutableStateOf("") }
    var dateD by remember { mutableStateOf("") }
    var timeH by remember { mutableStateOf("") }
    var timeMin by remember { mutableStateOf("") }

    val controller = remember { DiaryDoodleController() }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun loadAudience(id: Long?, applyDefaults: Boolean) {
        try {
            val defaults = env.api.get<ShareDefaultsResponse>("/family/share-default")
            audienceFamilies = defaults.families
            if (id != null) {
                val data = env.api.get<AudienceResponse>("/diary/$id/audience")
                audienceSelected = data.selectedFamilyIds
                audienceCanShare = data.canShare
            } else {
                audienceSelected = if (applyDefaults) defaults.targetFamilyIds else emptyList()
                audienceCanShare = true
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            audienceCanShare = false
        } finally {
            audienceLoaded = true
        }
    }

    LaunchedEffect(diaryId, retry) {
        val generation = env.session.sessionGeneration
        loadError = null
        if (isEdit && diaryId != null) {
            ready = false
            try {
                val d = env.api.get<DiaryItem>("/diary/$diaryId")
                if (generation != env.session.sessionGeneration) return@LaunchedEffect
                if (d.id != diaryId || !canEditDiary(d, env.session.currentUserSnapshot()?.id)) {
                    loadError = "仅作者本人可以编辑这篇日记"
                    return@LaunchedEffect
                }
                authorId = d.authorId
                content = d.content.orEmpty()
                controller.reset(parseDiaryDoodle(d.doodle))
                originalPhotos = DiaryPhotos.decode(d.images)
                photos = originalPhotos
                mood = d.mood.orEmpty()
                weather = d.weather.orEmpty()
                val raw = d.createdAt.orEmpty()
                if (raw.length >= 10) date = raw.take(10)
                if (raw.length >= 16) time = raw.drop(11).take(5)
                visibility = d.visibility?.takeIf { it.isNotBlank() } ?: "FAMILY"
                if (visibility == "CIRCLE") loadAudience(diaryId, applyDefaults = false)
                ready = generation == env.session.sessionGeneration
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                controller.reset(emptyList())
                loadError = (e as? ApiError)?.userMessage ?: "加载失败"
            }
        } else {
            controller.reset(emptyList())
            try {
                val w = env.api.get<WeatherText>("/public/weather")
                val text = w.text.orEmpty()
                if (generation == env.session.sessionGeneration && weather.isBlank() && text.isNotBlank()) {
                    val match = DIARY_WEATHERS.firstOrNull { text.contains(it.second) || it.second.contains(text) }
                    weather = match?.first ?: ""
                }
            } catch (_: Exception) {
            }
        }
    }

    fun openShare() {
        if (saving || shareLoading || !ready) return
        shareDialog = true
        shareLoading = true
        scope.launch {
            try {
                loadAudience(if (isEdit) diaryId else null, applyDefaults = !isEdit)
            } finally {
                shareLoading = false
            }
        }
    }

    fun confirmShare() {
        if (shareLoading || !audienceCanShare || !ready) return
        shareDialog = false
        if (!isEdit || diaryId == null) return
        shareLoading = true
        scope.launch {
            try {
                val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                    "/diary/$diaryId/audience",
                    AudiencePayload(audienceSelected),
                )
                if (audienceSelected.isNotEmpty() && res.targetCount == 0) {
                    Toast.makeText(context, "还没有勾选具体家庭，保存后仍然只有自家人能看到。", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "保存成功", Toast.LENGTH_SHORT).show()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                shareLoading = false
            }
        }
    }

    fun save() {
        if (!ready || loadError != null || saving || uploadingPhoto || shareLoading) return
        if (content.trim().isEmpty()) {
            toast("请输入内容")
            return
        }
        val generation = env.session.sessionGeneration
        saving = true
        scope.launch {
            try {
                val payload = DiaryPayload(
                    content = content,
                    mood = mood,
                    weather = weather,
                    date = "$date $time",
                    visibility = visibility,
                    doodle = encodeDiaryDoodle(controller.strokes.value),
                    images = DiaryPhotos.changes(photos, originalPhotos),
                )
                val picked: List<Long>? = if (audienceLoaded && audienceCanShare) {
                    if (needsAudience(visibility)) audienceSelected else emptyList()
                } else {
                    null
                }
                var id: Long? = diaryId
                if (isEdit && diaryId != null) {
                    env.api.put<Unit, DiaryPayload>("/diary/$diaryId", payload)
                } else {
                    val created = env.api.post<CreatedId, DiaryPayload>("/diary", payload)
                    id = created.id
                }
                if (generation != env.session.sessionGeneration) return@launch
                if (id != null && picked != null) {
                    try {
                        val res = env.api.put<AudienceSaveResponse, AudiencePayload>(
                            "/diary/$id/audience",
                            AudiencePayload(picked),
                        )
                        if (picked.isNotEmpty() && res.targetCount == 0) {
                            toast("还没有勾选具体家庭，保存后仍然只有自家人能看到。")
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        toast("内容已保存，但分享没有设置成功")
                    }
                }
                if (generation != env.session.sessionGeneration) return@launch
                toast("保存成功")
                id?.takeIf { it > 0 }?.let {
                    val excerpt = payload.content.orEmpty().trim().lineSequence().first().take(24)
                    RecentActivityStore.record(context, env, generation, "DIARY", it.toString(), excerpt, authorId = authorId)
                }
                onSaved()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                saving = false
            }
        }
    }

    val webPath = if (diaryId != null) "/diary/edit/$diaryId" else "/diary/edit"

    EpScaffold(
        title = if (isEdit) "编辑日记" else "写日记",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = webPath,
    ) {
        if (loadError != null) {
            top.ihomy.app.nativeclient.core.design.ErrorState(loadError.orEmpty(), onRetry = { retry++ })
            return@EpScaffold
        }
        if (!ready) {
            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                top.ihomy.app.nativeclient.core.design.LoadingState()
            }
            return@EpScaffold
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isTablet = LocalDeviceLayout.current.isTablet
            val layoutWidth = maxWidth.value
            val compactTray = !isTablet || layoutWidth < (DIARY_PAPER_W + 272 + 16).toFloat()
            val paperWidth = minOf(layoutWidth, DIARY_PAPER_W.toFloat()).coerceAtLeast(1f)
            val scale = if (paperWidth < DIARY_PAPER_W) paperWidth / DIARY_PAPER_W else 1f
            val fontScale = LocalDensity.current.fontScale
            val lines = remember(content, fontScale) { diaryTextLines(content, fontScale) }
            val extent = remember(controller.strokes.value) { diaryDoodleExtentY(controller.strokes.value) }
            val pages = diaryPaperCount(lines, extent, fontScale)
            val bodyPageCount = pages
            val wordCount = content.length

            val tray: @Composable () -> Unit = {
                DoodleTray(
                    compact = compactTray,
                    brush = controller.activeBrush.value,
                    size = controller.brushSize.intValue,
                    alpha = controller.brushAlpha.intValue,
                    brushColor = controller.currentColor(palette.isDark),
                    canUndo = controller.canUndo,
                    canRedo = controller.canRedo,
                    onBrushChange = { controller.activeBrush.value = it },
                    onSizeChange = { controller.brushSize.intValue = it },
                    onAlphaChange = { controller.brushAlpha.intValue = it },
                    onColorChange = { controller.pickedColor.value = it },
                    onUndo = { controller.undo() },
                    onRedo = { controller.redo() },
                )
            }

            val paper: @Composable () -> Unit = {
                DiaryPaperColumn(
                    scale = scale,
                    palette = palette,
                    controller = controller,
                    dusk = dusk,
                    content = content,
                    onContentChange = { content = it },
                    date = date,
                    time = time,
                    mood = mood,
                    weather = weather,
                    onDateClick = {
                        val parts = date.split("-")
                        dateY = parts.getOrNull(0) ?: LocalDate.now().year.toString()
                        dateM = parts.getOrNull(1) ?: "1"
                        dateD = parts.getOrNull(2) ?: "1"
                        dateDialogOpen = true
                    },
                    onTimeClick = {
                        val parts = time.split(":")
                        timeH = parts.getOrNull(0) ?: "0"
                        timeMin = parts.getOrNull(1) ?: "0"
                        timeDialogOpen = true
                    },
                    onMoodClick = { picker = "mood" },
                    onWeatherClick = { picker = "weather" },
                    pages = bodyPageCount,
                    wordCount = wordCount,
                    visibility = visibility,
                    onVisibilityChange = { visibility = it },
                    onOpenShare = { openShare() },
                    onSave = { save() },
                    saving = saving,
                    photos = photos,
                    uploading = uploadingPhoto,
                    onUploading = { uploadingPhoto = it },
                    onPhotos = { photos = it },
                )
            }

            if (compactTray) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tray()
                    paper()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Top,
                ) {
                    paper()
                    tray()
                }
            }
        }
    }

    // 心情 / 天气选择弹窗
    val pickerType = picker
    if (pickerType != null) {
        val isMood = pickerType == "mood"
        val items = if (isMood) DIARY_MOODS else DIARY_WEATHERS
        val currentValue = if (isMood) mood else weather
        EpDialog(
            title = if (isMood) "心情" else "天气",
            onDismiss = { picker = null },
            width = 272.dp,
        ) {
            items.chunked(4).forEach { rowItems ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { (icon, label) ->
                        val active = currentValue == icon
                        val cellShape = RoundedCornerShape(10.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(cellShape)
                                .background(if (active) palette.brand.copy(alpha = 0.12f) else Color.Transparent, cellShape)
                                .epClickable {
                                    if (isMood) mood = if (mood == icon) "" else icon
                                    else weather = if (weather == icon) "" else icon
                                    picker = null
                                }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(text = icon, fontSize = 22.sp, lineHeight = 22.sp)
                            Text(
                                text = label,
                                color = palette.text2,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                    repeat(4 - rowItems.size) {
                        Box(modifier = Modifier.weight(1f))
                    }
                }
            }
            if (currentValue.isNotEmpty()) {
                val clearShape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(clearShape)
                        .background(
                            if (palette.isDark) Color(0xFFC97474).copy(alpha = 0.08f) else Color(0xFFB96058).copy(alpha = 0.06f),
                            clearShape,
                        )
                        .epClickable {
                            if (isMood) mood = "" else weather = ""
                            picker = null
                        }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "清除选择",
                        color = if (palette.isDark) palette.danger else Color(0xFFB04A3A),
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }

    // 日期选择
    if (dateDialogOpen) {
        EpDialog(
            title = "选择日期",
            onDismiss = { dateDialogOpen = false },
            width = 320.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { dateDialogOpen = false },
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = {
                        val y = dateY.trim().toIntOrNull()
                        val m = dateM.trim().toIntOrNull()
                        val d = dateD.trim().toIntOrNull()
                        val parsed = if (y != null && m != null && d != null) {
                            runCatching { LocalDate.of(y, m, d) }.getOrNull()
                        } else {
                            null
                        }
                        if (parsed == null) {
                            toast("日期无效")
                        } else {
                            date = "%04d-%02d-%02d".format(parsed.year, parsed.monthValue, parsed.dayOfMonth)
                            dateDialogOpen = false
                        }
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            },
        ) {
            EpField("日期") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EpInput(value = dateY, onValueChange = { dateY = it.filter(Char::isDigit) }, placeholder = "年", maxLength = 4, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1.4f))
                    EpInput(value = dateM, onValueChange = { dateM = it.filter(Char::isDigit) }, placeholder = "月", maxLength = 2, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    EpInput(value = dateD, onValueChange = { dateD = it.filter(Char::isDigit) }, placeholder = "日", maxLength = 2, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // 时间选择
    if (timeDialogOpen) {
        EpDialog(
            title = "选择时间",
            onDismiss = { timeDialogOpen = false },
            width = 320.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { timeDialogOpen = false },
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = {
                        val h = timeH.trim().toIntOrNull()
                        val m = timeMin.trim().toIntOrNull()
                        if (h == null || m == null || h !in 0..23 || m !in 0..59) {
                            toast("时间无效")
                        } else {
                            time = "%02d:%02d".format(h, m)
                            timeDialogOpen = false
                        }
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            },
        ) {
            EpField("时间") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EpInput(value = timeH, onValueChange = { timeH = it.filter(Char::isDigit) }, placeholder = "时", maxLength = 2, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    EpInput(value = timeMin, onValueChange = { timeMin = it.filter(Char::isDigit) }, placeholder = "分", maxLength = 2, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // 分享范围Dialog
    if (shareDialog) {
        EpDialog(
            title = "分享给哪些家庭",
            onDismiss = { shareDialog = false },
            width = 420.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { shareDialog = false },
                    dialog = true,
                )
                EpButton(
                    text = "确定",
                    onClick = { confirmShare() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    enabled = audienceCanShare && !shareLoading,
                )
            },
        ) {
            if (shareLoading) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.brand)
                }
            } else if (audienceCanShare) {
                AudiencePicker(
                    selected = audienceSelected,
                    families = audienceFamilies,
                    onToggle = { id ->
                        audienceSelected = if (id in audienceSelected) audienceSelected - id else audienceSelected + id
                    },
                )
            } else {
                Text(
                    text = "当前设置下，你不能再把这条内容分享到圈外。",
                    color = palette.text2,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiaryPaperColumn(
    scale: Float,
    palette: Palette,
    controller: DiaryDoodleController,
    dusk: Boolean,
    content: String,
    onContentChange: (String) -> Unit,
    date: String,
    time: String,
    mood: String,
    weather: String,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    onMoodClick: () -> Unit,
    onWeatherClick: () -> Unit,
    pages: Int,
    wordCount: Int,
    visibility: String,
    onVisibilityChange: (String) -> Unit,
    onOpenShare: () -> Unit,
    onSave: () -> Unit,
    saving: Boolean,
    photos: List<String>,
    uploading: Boolean,
    onUploading: (Boolean) -> Unit,
    onPhotos: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val baseDensity = LocalDensity.current
    val bodyHeight = (pages * DIARY_PAGE_H).dp
    val ruling = palette.brand.copy(alpha = 0.21f)
    val brush = controller.activeBrush.value
    Column(
        modifier = modifier
            .width((DIARY_PAPER_W * scale).dp)
            .shadow(
                elevation = 6.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x243A2E22),
                spotColor = Color(0x243A2E22),
            )
            .clip(shape)
            .background(palette.card, shape)
            .border(1.dp, palette.border, shape),
    ) {
        CompositionLocalProvider(
            LocalDensity provides Density(baseDensity.density * scale, baseDensity.fontScale),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val h = size.height
                        if (palette.isWarm) {
                            val m = palette.danger.copy(alpha = 0.30f)
                            drawRect(m, topLeft = Offset(13.dp.toPx(), 0f), size = Size(1.dp.toPx(), h))
                            drawRect(m, topLeft = Offset(17.dp.toPx(), 0f), size = Size(1.dp.toPx(), h))
                        } else {
                            drawRect(palette.brand.copy(alpha = 0.29f), topLeft = Offset(16.dp.toPx(), 0f), size = Size(1.dp.toPx(), h))
                        }
                    },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 页眉:日期/时间 + 心情/天气
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(start = 24.dp, end = 24.dp, top = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(
                                modifier = Modifier.padding(bottom = 3.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                DateLineValue(text = date, palette = palette, onClick = onDateClick)
                                DateLineValue(text = time, palette = palette, onClick = onTimeClick)
                            }
                            Column {
                                MoodWeatherPickButton(
                                    icon = mood.ifEmpty { "😊" },
                                    label = diaryMoodLabel(mood.ifEmpty { null }),
                                    palette = palette,
                                    onClick = onMoodClick,
                                )
                                MoodWeatherPickButton(
                                    icon = weather.ifEmpty { "☀️" },
                                    label = diaryWeatherLabel(weather.ifEmpty { null }),
                                    palette = palette,
                                    onClick = onWeatherClick,
                                )
                            }
                        }
                    }

                    // 正文:横线背景 + 分页线 + 输入框 + 涂鸦三层画布
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bodyHeight)
                            .clipToBounds()
                            .drawBehind {
                                var y = DIARY_LINE_H.dp.toPx()
                                while (y <= bodyHeight.toPx() + 0.5f) {
                                    drawLine(ruling, Offset(24.dp.toPx(), y), Offset(size.width - 24.dp.toPx(), y), 1.dp.toPx())
                                    y += DIARY_LINE_H.dp.toPx()
                                }
                                val breakColor = palette.brand.copy(alpha = 0.42f)
                                for (p in 1 until pages) {
                                    val by = (p * DIARY_PAGE_H).dp.toPx()
                                    drawRect(
                                        color = breakColor,
                                        topLeft = Offset(12.dp.toPx(), by - 2.dp.toPx()),
                                        size = Size(size.width - 24.dp.toPx(), 2.dp.toPx()),
                                    )
                                }
                            },
                    ) {
                        BasicTextField(
                            value = content,
                            onValueChange = onContentChange,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            textStyle = TextStyle(
                                color = palette.text,
                                fontSize = 16.sp,
                                lineHeight = 28.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                            cursorBrush = SolidColor(palette.brand),
                            decorationBox = { inner ->
                                Box {
                                    if (content.isEmpty()) {
                                        Text(
                                            text = "请输入内容",
                                            color = palette.text2.copy(alpha = 0.4f),
                                            fontSize = 16.sp,
                                            lineHeight = 28.sp,
                                            fontFamily = FontFamily.Monospace,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        // 荧光笔层(multiply / 深色 screen)
                        Canvas(modifier = Modifier.matchParentSize()) {
                            drawDiaryMarkStrokes(controller.strokes.value, palette.isDark)
                        }
                        // 墨迹层
                        Canvas(modifier = Modifier.matchParentSize()) {
                            drawDiaryInkStrokes(controller.strokes.value)
                        }
                        // 实时层:接收指针
                        Canvas(
                            modifier = Modifier
                                .matchParentSize()
                                .then(
                                    if (brush != null) {
                                        Modifier.pointerInput(brush) {
                                            val k = density
                                            val isEraser = brush == "eraserP" || brush == "eraserO"
                                            awaitPointerEventScope {
                                                var drawingId: PointerId? = null
                                                var dragStart: List<DoodleStroke>? = null
                                                var lastErase: Pair<Float, Float>? = null

                                                fun eraseAt(x: Float, y: Float) {
                                                    val radius = maxOf(10f, controller.brushSize.intValue * 3f)
                                                    val cur = controller.strokes.value
                                                    controller.strokes.value = if (brush == "eraserO") {
                                                        diaryEraseObject(cur, x, y, radius)
                                                    } else {
                                                        diaryErasePixel(cur, x, y, radius)
                                                    }
                                                }

                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    when (event.type) {
                                                        PointerEventType.Press -> {
                                                            if (drawingId != null) {
                                                                event.changes.forEach { it.consume() }
                                                                continue
                                                            }
                                                            val c = event.changes.firstOrNull { it.pressed } ?: continue
                                                            event.changes.forEach { it.consume() }
                                                            drawingId = c.id
                                                            val x = (c.position.x / k).roundToInt().toFloat()
                                                            val y = (c.position.y / k).roundToInt().toFloat()
                                                            if (isEraser) {
                                                                dragStart = controller.strokes.value
                                                                lastErase = x to y
                                                                eraseAt(x, y)
                                                            } else {
                                                                controller.live.value = DoodleStroke(
                                                                    t = brush,
                                                                    c = controller.currentColor(palette.isDark),
                                                                    w = controller.brushSize.intValue.toFloat(),
                                                                    a = controller.brushAlpha.intValue / 100f,
                                                                    s = Random.nextInt(1, 1_000_000_000),
                                                                    pts = listOf(listOf(x, y)),
                                                                )
                                                            }
                                                        }
                                                        PointerEventType.Move -> {
                                                            val id = drawingId ?: continue
                                                            val c = event.changes.firstOrNull { it.id == id } ?: continue
                                                            if (!c.pressed) continue
                                                            event.changes.forEach { it.consume() }
                                                            val x = c.position.x / k
                                                            val y = c.position.y / k
                                                            if (isEraser) {
                                                                lastErase?.let { (lx, ly) ->
                                                                    val radius = maxOf(10f, controller.brushSize.intValue * 3f)
                                                                    val dist = hypot(x - lx, y - ly)
                                                                    val steps = maxOf(1, floor(dist / maxOf(2f, radius * 0.4f)).toInt())
                                                                    for (i in 1..steps) {
                                                                        eraseAt(lx + (x - lx) * i / steps, ly + (y - ly) * i / steps)
                                                                    }
                                                                }
                                                                lastErase = x to y
                                                            } else {
                                                                val cur = controller.live.value ?: continue
                                                                val last = cur.pts.lastOrNull() ?: continue
                                                                if (hypot(x - last[0], y - last[1]) >= 2f) {
                                                                    val nx = x.roundToInt().toFloat()
                                                                    val ny = y.roundToInt().toFloat()
                                                                    controller.live.value = cur.copy(pts = cur.pts + listOf(listOf(nx, ny)))
                                                                }
                                                            }
                                                        }
                                                        PointerEventType.Release -> {
                                                            val id = drawingId ?: continue
                                                            val c = event.changes.firstOrNull { it.id == id } ?: continue
                                                            drawingId = null
                                                            event.changes.forEach { it.consume() }
                                                            if (isEraser) {
                                                                if (dragStart !== controller.strokes.value) controller.pushHistory()
                                                            } else {
                                                                controller.commit()
                                                            }
                                                            dragStart = null
                                                            lastErase = null
                                                        }
                                                        else -> {}
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            val live = controller.live.value
                            if (live != null) {
                                if (live.t == "marker") {
                                    drawDiaryMarkStrokes(listOf(live), palette.isDark)
                                } else {
                                    drawDiaryInkStrokes(listOf(live))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 页脚不随纸张缩放。空间不够时整组换行，让“私密”和保存始终可见。
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawLine(palette.border, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            val compact = maxWidth < 430.dp
            val stat = "${pages + DiaryPhotos.pageCount(photos)} 页 · $wordCount 字"
            val sameLine = maxWidth >= ((stat.length * 9 + 132) * baseDensity.fontScale +
                (if (compact) 105 else 155) + (if (visibility == "CIRCLE") 130 else 0)).dp
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stat,
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = if (sameLine) Modifier else Modifier.fillMaxWidth(),
                )
                FlowRow(
                    modifier = if (sameLine) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    VisibilityPickerButton(value = visibility, onChange = onVisibilityChange, compact = compact)
                    if (visibility == "CIRCLE") {
                        EpButton(text = "分享给哪些家庭", onClick = onOpenShare, small = true)
                    }
                    EpButton(
                        text = "保存",
                        onClick = onSave,
                        kind = EpButtonKind.Primary,
                        loading = saving,
                        enabled = !uploading,
                    )
                }
            }
        }
        DiaryPhotoEditor(photos, saving, uploading, onUploading, onPhotos)
    }
}

@Composable
private fun DateLineValue(text: String, palette: Palette, onClick: () -> Unit) {
    Column(modifier = Modifier.width(100.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .epClickable(onClick = onClick),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = text,
                color = palette.text,
                fontSize = 13.sp,
                lineHeight = 24.sp,
                maxLines = 1,
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(palette.brand.copy(alpha = 0.21f)))
    }
}

@Composable
private fun MoodWeatherPickButton(
    icon: String,
    label: String,
    palette: Palette,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(80.dp)
            .alpha(0.72f)
            .epClickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.height(28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = icon, fontSize = 16.sp, lineHeight = 16.sp)
            Text(text = label, color = palette.text, fontSize = 13.sp, lineHeight = 28.sp, maxLines = 1)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.brand.copy(alpha = 0.21f)),
        )
    }
}
