package top.ihomy.app.nativeclient.features.kitchen

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.DialogSystemBars
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable

internal data class FollowStart(val index: Int, val play: String = "")

@Composable
internal fun RecipeFollow(
    name: String,
    steps: List<RecipeStep>,
    ingredients: List<RecipeIngredient>,
    equipment: List<RecipeEquipment>,
    start: FollowStart,
    onDismiss: () -> Unit,
) {
    var index by rememberSaveable { mutableIntStateOf(start.index) }
    var large by rememberSaveable { mutableStateOf(false) }
    var showList by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var exit by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(start.play) }
    var checked by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var timerOwner by rememberSaveable { mutableIntStateOf(-1) }
    var deadline by rememberSaveable { mutableLongStateOf(0L) }
    var left by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index]
    val timedOut = timerOwner >= 0 && left == 0
    val hasList = ingredients.isNotEmpty() || equipment.isNotEmpty()
    val p = LocalPalette.current
    fun close() {
        when {
            zoom -> zoom = false
            showList -> showList = false
            timerOwner >= 0 && left > 0 -> exit = true
            else -> onDismiss()
        }
    }
    fun move(by: Int) {
        if (index + by >= steps.size) return close()
        if (index + by < 0) return
        playing = ""
        index += by
    }
    LaunchedEffect(deadline) {
        while (deadline > 0) {
            left = stepTimeLeft(deadline, SystemClock.elapsedRealtime())
            if (left == 0) {
                deadline = 0L
                break
            }
            delay(250)
        }
    }
    LaunchedEffect(timedOut) {
        if (!timedOut) return@LaunchedEffect
        showList = false
        zoom = false
        exit = false
        playing = ""
        val sound = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80) }.getOrNull()
        try {
            sound?.startTone(ToneGenerator.TONE_PROP_BEEP2, 650)
            delay(800)
        } finally { sound?.release() }
    }

    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSystemBars()
        val view = LocalView.current
        DisposableEffect(view) {
            val original = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = original }
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(p.card).safeDrawingPadding()) {
            val short = maxHeight < 500.dp
            val wide = maxWidth >= 720.dp && !short
            val showAside = hasList && (wide || showList)
            val prepWidth = (maxWidth * 0.3f).coerceIn(226.dp, 360.dp)
            val pad = if (wide) 24.dp else 12.dp
            val pictureHeight = (maxHeight * if (short) 0.41f else 0.33f).coerceIn(100.dp, 420.dp)
            LaunchedEffect(wide) { if (wide) showList = false }
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = pad, vertical = if (short) 0.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecipeAction("退出") { close() }
                    Text(name, Modifier.weight(1f), fontSize = if (wide) 24.sp else 18.sp,
                        color = p.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    RecipeAction(if (large) "标准" else "大字", selected = large) { large = !large }
                    if (hasList && !wide) RecipeAction(if (showList) "回到步骤" else "用料") {
                        playing = ""
                        showList = !showList
                    }
                }
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    if (showAside) {
                        PrepList(
                            ingredients, equipment, step, checked, large,
                            modifier = if (wide) Modifier.fillMaxHeight().width(prepWidth)
                                else Modifier.fillMaxSize(),
                        ) { i -> checked = if (i in checked) checked - i else checked + i }
                    }
                    if (wide || !showAside) {
                        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = pad)) {
                            Row(Modifier.fillMaxWidth().padding(vertical = if (short) 1.dp else 12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("第 ${index + 1} / ${steps.size} 步", fontSize = 17.sp, color = p.text, fontWeight = FontWeight.SemiBold)
                                LinearProgressIndicator(
                                    progress = { (index + 1f) / steps.size }, modifier = Modifier.weight(1f),
                                    color = p.leafInk, trackColor = p.card2,
                                )
                                recipeHeats[step.heat]?.let { Text(it, color = p.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                            }
                            key(index) {
                                val visual = step.videoUrl.isNotBlank() || step.imageUrl.isNotBlank()
                                val mediaOnly = visual && step.content.isBlank() && step.ingredients.isEmpty() && step.audioUrl.isBlank()
                                if (mediaOnly) {
                                    // 纯画面用剩下的全部高度，给竖屏视频的播放控件留足宽度。
                                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp)) {
                                        val imageSwitch = playing == "video" && step.imageUrl.isNotBlank()
                                        val height = if (imageSwitch) (maxHeight - 52.dp).coerceAtLeast(92.dp) else maxHeight
                                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.Center) {
                                            StepVisual(step, height, playing, { playing = it }, { zoom = true })
                                        }
                                    }
                                } else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    if (short && visual) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            Column(Modifier.weight(0.9f)) { StepVisual(step, pictureHeight, playing, { playing = it }, { zoom = true }) }
                                            Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                StepDirections(step, large, playing) { playing = it }
                                            }
                                        }
                                    } else {
                                        if (visual) StepVisual(step, pictureHeight, playing, { playing = it }, { zoom = true })
                                        StepDirections(step, large, playing) { playing = it }
                                    }
                                }
                            }
                            if (timerOwner >= 0) {
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.leafWash),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                                    Text("第 ${timerOwner + 1} 步" + if (timedOut) "时间到" else "", color = p.leafInk, fontWeight = FontWeight.Bold)
                                    if (!timedOut) {
                                        RecipeAction((if (deadline > 0L) "暂停 " else "继续 ") + stepClock(left), selected = true) {
                                            val now = SystemClock.elapsedRealtime()
                                            if (deadline > 0) {
                                                left = stepTimeLeft(deadline, now)
                                                deadline = 0
                                            } else deadline = now + left * 1000L
                                        }
                                    }
                                    RecipeAction(if (timedOut) "知道了" else "取消", selected = true) {
                                        deadline = 0
                                        timerOwner = -1
                                        left = 0
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(vertical = if (short) 2.dp else 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                RecipeAction("上一步", Modifier.weight(1f).heightIn(min = 56.dp), enabled = index > 0) { move(-1) }
                                if (step.timerSeconds > 0 && timerOwner == -1) {
                                    RecipeAction("计时 " + stepClock(step.timerSeconds), Modifier.weight(1.15f).heightIn(min = 56.dp), selected = true) {
                                        left = step.timerSeconds
                                        timerOwner = index
                                        deadline = SystemClock.elapsedRealtime() + left * 1000L
                                    }
                                }
                                RecipeAction(if (index < steps.lastIndex) "下一步" else "做好了", Modifier.weight(1.2f), prominent = true) { move(1) }
                            }
                        }
                    }
                }
            }
            if (zoom) {
                Box(Modifier.fillMaxSize().background(p.bg).epClickable { zoom = false }) {
                    AsyncImage(AppConfig.fileUrl(step.imageUrl), "第 ${index + 1} 步大图", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    RecipeAction("收起大图", Modifier.align(Alignment.TopEnd).padding(12.dp)) { zoom = false }
                }
            }
        }
    }
    if (exit) EpConfirmDialog(
        title = "退出跟做", message = "计时还在进行，退出会结束本次计时。",
        onDismiss = { exit = false }, onConfirm = onDismiss, confirmText = "退出", cancelText = "继续跟做",
    )
}

@Composable
private fun StepVisual(step: RecipeStep, height: Dp, playing: String, onPlay: (String) -> Unit, onZoom: () -> Unit) {
    val p = LocalPalette.current
    if (playing == "video") {
        RecipePlayback(step.videoUrl, video = true, height = height)
        if (step.imageUrl.isNotBlank()) RecipeAction("查看步骤图", Modifier.fillMaxWidth()) { onPlay("") }
    } else {
        Box(Modifier.fillMaxWidth().height(if (step.imageUrl.isBlank()) 76.dp else height)
            .clip(RoundedCornerShape(16.dp)).background(p.bg)) {
            if (step.imageUrl.isNotBlank()) {
                AsyncImage(AppConfig.fileUrl(step.imageUrl), "查看步骤大图", Modifier.fillMaxSize().epClickable(onClick = onZoom),
                    contentScale = ContentScale.Fit)
            }
            if (step.videoUrl.isNotBlank()) {
                RecipeAction("播放视频", Modifier.align(Alignment.BottomCenter).padding(10.dp)) { onPlay("video") }
            }
        }
    }
}

@Composable
private fun StepDirections(step: RecipeStep, large: Boolean, playing: String, onPlay: (String) -> Unit) {
    RecipeGuidance(step, large, cooking = true)
    if (step.content.isNotBlank()) {
        Text(step.content, color = LocalPalette.current.text, fontSize = if (large) 32.sp else 23.sp,
            lineHeight = if (large) 46.sp else 35.sp, fontWeight = FontWeight.Medium)
    }
    if (step.audioUrl.isNotBlank()) {
        if (playing == "audio") RecipePlayback(step.audioUrl, video = false)
        else RecipeAction("播放语音", Modifier.fillMaxWidth(), selected = true) { onPlay("audio") }
    }
}

@Composable
private fun PrepList(
    ingredients: List<RecipeIngredient>,
    equipment: List<RecipeEquipment>,
    step: RecipeStep,
    checked: List<Int>,
    large: Boolean,
    modifier: Modifier,
    toggle: (Int) -> Unit,
) {
    val p = LocalPalette.current
    val used = step.ingredients.map { it.name.trim() }.toSet()
    Column(modifier.background(p.bg).verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("备料清单", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("已备好 ${checked.size} / ${ingredients.size + equipment.size}", color = p.text2)
        if (ingredients.isNotEmpty()) Text("用料总量", color = p.text, fontWeight = FontWeight.SemiBold)
        ingredients.forEachIndexed { i, food ->
            val highlighted = food.name.trim() in used
            val color = if (highlighted) p.leafInk else p.text
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                .then(if (highlighted) Modifier.background(p.leafWash) else Modifier)
                .epClickable { toggle(i) }.padding(9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(i in checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = p.leafInk, uncheckedColor = p.text2))
                Text(food.name, Modifier.weight(1f), fontSize = if (large) 22.sp else 17.sp, color = color,
                    textDecoration = if (i in checked) TextDecoration.LineThrough else null)
                Text(food.quantity + food.unit, fontSize = if (large) 22.sp else 17.sp, color = color, fontWeight = FontWeight.SemiBold)
            }
        }
        if (equipment.isNotEmpty()) {
            Text("厨具", Modifier.padding(top = 12.dp), color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            equipment.forEachIndexed { index, item ->
                val i = ingredients.size + index
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                    .epClickable { toggle(i) }.padding(9.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(i in checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = p.leafInk, uncheckedColor = p.text2))
                    Text(item.name, Modifier.weight(1f), fontSize = if (large) 22.sp else 17.sp, color = p.text,
                        textDecoration = if (i in checked) TextDecoration.LineThrough else null)
                }
            }
        }
    }
}
