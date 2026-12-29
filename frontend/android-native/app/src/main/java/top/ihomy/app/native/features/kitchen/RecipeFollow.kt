package top.ihomy.app.nativeclient.features.kitchen

import android.Manifest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable

internal data class FollowStart(
    val index: Int, val play: String = "", val restored: CookingState? = null, val readOnStart: Boolean = false,
)

@Composable
internal fun RecipeFollow(
    recipeId: Long,
    name: String,
    steps: List<RecipeStep>,
    ingredients: List<RecipeIngredient>,
    equipment: List<RecipeEquipment>,
    start: FollowStart,
    onSave: (CookingState) -> Unit,
    resumeMic: Boolean = false,
    switchDish: ((String) -> Boolean)? = null,
    onDismiss: () -> Unit,
) {
    var index by rememberSaveable { mutableIntStateOf(start.index) }
    var large by rememberSaveable { mutableStateOf(false) }
    var showList by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var exit by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(start.play) }
    var output by remember { mutableStateOf(start.play.isNotEmpty()) }
    var playId by remember { mutableIntStateOf(0) }
    var help by remember { mutableStateOf(false) }
    var explained by remember { mutableStateOf(false) }
    val speech = rememberRecipeSpeech()
    val context = androidx.compose.ui.platform.LocalContext.current
    val env = top.ihomy.app.nativeclient.LocalEnvironment.current
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!allowed) speech.message("通知未开启，锁屏时可能收不到提醒")
    }
    val answers = remember(index, speech.microphone) { RecipeAnswers() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), speech::permission)
    val initial = remember { start.restored ?: CookingState() }
    var checked by rememberSaveable { mutableStateOf(initial.checked) }
    var completed by remember { mutableStateOf(false) }
    var lastSaved by remember { mutableStateOf(initial) }
    var prepLead by rememberSaveable { mutableIntStateOf(initial.lead) }
    var timerOwner by rememberSaveable { mutableIntStateOf(initial.owner) }
    var deadline by rememberSaveable {
        val remaining = (initial.end - System.currentTimeMillis()).coerceAtLeast(0)
        mutableLongStateOf(if (remaining > 0) SystemClock.elapsedRealtime() + remaining else 0L)
    }
    var left by rememberSaveable { mutableIntStateOf(initial.remaining(System.currentTimeMillis())) }
    var wallEnd by rememberSaveable { mutableLongStateOf(initial.end) }
    val step = steps[index]
    val timedOut = timerOwner >= 0 && left == 0
    val hasList = ingredients.isNotEmpty() || equipment.isNotEmpty()
    val p = LocalPalette.current
    fun audioOutput(active: Boolean) {
        output = active
        speech.block(active || exit || help || zoom)
    }
    fun play(kind: String) {
        if (kind == "video" || (kind.isNotEmpty() && playing == kind)) playId++
        playing = kind
        audioOutput(kind.isNotEmpty())
    }
    fun enableMic() {
        help = false
        explained = true
        play("")
        speech.requestMic { permission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    fun readStep() {
        showList = false
        play("")
        val current = steps[index]
        speech.say(spokenStep(current, index, steps.size)) {
            if (current.content.isBlank() && current.audioUrl.isNotBlank()) play("audio")
        }
    }
    fun goTo(target: Int) {
        if (target !in steps.indices) return
        speech.block(true)
        showList = false
        play("")
        index = target
        if (speech.reading) readStep()
    }
    fun changeTimer(action: CookAction, seconds: Int = 0) {
        val now = SystemClock.elapsedRealtime()
        when (action) {
            CookAction.START -> {
                left = seconds
                prepLead = preparationLead(seconds)
                timerOwner = index
                deadline = now + left * 1000L
            }
            CookAction.PAUSE -> {
                left = stepTimeLeft(deadline, now)
                deadline = 0
            }
            CookAction.RESUME -> deadline = now + left * 1000L
            CookAction.CANCEL -> {
                deadline = 0
                prepLead = 0
                timerOwner = -1
                left = 0
            }
            else -> Unit
        }
        wallEnd = if (deadline > 0) System.currentTimeMillis() + deadline - now else 0L
    }
    fun handle(command: CookCommand) {
        if (command.action != CookAction.ASK) answers.reset()
        when (command.action) {
            CookAction.SWITCH -> if (switchDish?.invoke(command.target) != true) speech.say("请说出今日菜单中的完整菜名")
            CookAction.DISHES -> {
                val now = System.currentTimeMillis()
                val tasks = DishTimers.list(context, env, now)
                speech.say(tasks.take(3).joinToString("。") { it.label(now, true) }.ifEmpty { "没有菜品在计时" })
            }
            CookAction.PROGRESS -> {
                val remaining = if (deadline > 0) stepTimeLeft(deadline, SystemClock.elapsedRealtime()) else left
                speech.say(cookingProgress(steps, index, timerOwner, remaining, deadline > 0))
            }
            CookAction.PREPARE -> speech.say(nextPreparation(steps.getOrNull(index + 1))
                ?: if (index == steps.lastIndex) "已经是最后一步" else "下一步没有单独列出食材")
            CookAction.ASK -> command.question?.let { speech.say(answers.answer(it, steps, index, ingredients)) }
            CookAction.NEXT -> if (index == steps.lastIndex) speech.say("已经是最后一步") else goTo(index + 1)
            CookAction.PREVIOUS -> if (index == 0) speech.say("已经是第一步") else goTo(index - 1)
            CookAction.STEP -> if (command.value in 1..steps.size) goTo(command.value - 1)
                else speech.say("这道菜共有${steps.size}步")
            CookAction.REPEAT -> readStep()
            CookAction.READ -> {
                speech.reading = true
                readStep()
            }
            CookAction.INGREDIENTS, CookAction.ALL -> {
                val all = command.action == CookAction.ALL || step.ingredients.isEmpty()
                speech.say(spokenIngredients(if (all) ingredients else step.ingredients, all))
            }
            CookAction.AUDIO, CookAction.VIDEO -> {
                val video = command.action == CookAction.VIDEO
                showList = false
                if (video && step.videoUrl.isNotBlank()) play("video")
                else if (!video && step.audioUrl.isNotBlank()) play("audio")
                else speech.say(if (video) "本步没有视频" else "本步没有录音")
            }
            CookAction.MUTE -> {
                speech.reading = false
                speech.say("已关闭自动朗读")
            }
            CookAction.MIC_OFF -> {
                speech.stopMic()
                speech.say("麦克风已关闭")
            }
            CookAction.HELP -> speech.say(if (speech.noisy) "可以问，小厨哪个菜快好了，小厨刚才做到哪一步了，小厨下一步准备什么，小厨盐放多少，小厨鸡蛋什么时候放，小厨下一步怎么做。说小厨下一步才会翻步。关闭语音可以直接说。" else "可以说，上一步，下一步，再读一遍，读用料，开始计时，还剩多久，或者关闭语音")
            else -> {
                if (deadline > 0) {
                    left = stepTimeLeft(deadline, SystemClock.elapsedRealtime())
                    if (left == 0) { deadline = 0; return }
                }
                val reply = timerReply(command, step.timerSeconds, timerOwner, left, deadline > 0)
                reply.change?.let { changeTimer(it, reply.seconds) }
                speech.say(reply.message)
            }
        }
    }
    fun finish() {
        completed = true
        onSave(CookingState(step = -1))
        onDismiss()
    }
    SideEffect {
        val now = CookingState(index, checked.sorted(), timerOwner, wallEnd, if (deadline > 0) 0 else left, prepLead)
        if (!completed && now != lastSaved) {
            lastSaved = now
            onSave(now)
        }
        speech.command = ::handle
        speech.block(output || zoom || exit || help)
    }
    @Composable fun voiceControls(modifier: Modifier) {
        SpeechControls(speech, modifier, onRead = {
            if (speech.reading || speech.speaking) {
                speech.reading = false
                speech.stopSpeech()
            } else handle(CookCommand(CookAction.READ))
        }, onMic = {
            if (speech.microphone) speech.stopMic()
            else if (explained) enableMic() else { play(""); help = true }
        }, onHelp = { play(""); help = true })
    }
    fun close() {
        when {
            zoom -> zoom = false
            showList -> showList = false
            else -> onDismiss()
        }
    }
    fun move(by: Int) {
        if (index + by >= steps.size) {
            if (timerOwner >= 0 && left > 0) { play(""); exit = true } else finish()
            return
        }
        goTo(index + by)
    }
    LaunchedEffect(wallEnd) {
        if (wallEnd > System.currentTimeMillis() && android.os.Build.VERSION.SDK_INT >= 33 &&
            !androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(recipeId) {
        if (resumeMic) enableMic()
        else if (start.readOnStart) handle(CookCommand(CookAction.READ))
        val announced = mutableSetOf<Pair<Long, Long>>()
        while (true) {
            delay(1000)
            if (!speech.canPrompt) continue
            val now = System.currentTimeMillis()
            val due = DishTimers.list(context, env, now).firstOrNull {
                it.id != recipeId && it.end in (now - 60000)..now && (it.id to it.end) !in announced
            } ?: continue
            announced.add(due.id to due.end)
            val hint = due.label(now)
            speech.message(hint)
            if (speech.reading || speech.microphone) speech.say(hint)
        }
    }
    LaunchedEffect(deadline) {
        while (deadline > 0) {
            left = stepTimeLeft(deadline, SystemClock.elapsedRealtime())
            if (left == 0) {
                deadline = 0L
                break
            }
            // 不打断正在说的话或媒体。暂停沿用同一计时的提醒状态。
            if (left in 10..prepLead && timerOwner == index && speech.canPrompt) {
                val prep = nextPreparation(steps.getOrNull(index + 1))
                prepLead = 0
                if (prep != null) {
                    val hint = "还剩${spokenDuration(left)}，$prep"
                    speech.message(hint)
                    if (speech.reading) speech.say(hint)
                }
            }
            delay(250)
        }
    }
    LaunchedEffect(timedOut) {
        if (!timedOut) return@LaunchedEffect
        showList = false
        zoom = false
        exit = false
        help = false
        play("")
        if (speech.microphone || speech.reading) speech.say("$name，第${timerOwner + 1}步，时间到")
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
            val inlineVoice = maxWidth >= 680.dp || (short && maxWidth >= 500.dp)
            val textFirst = maxHeight <= 700.dp && playing != "video"
            val replaceTitle = short && inlineVoice && maxWidth < 740.dp
            val showAside = hasList && (wide || showList)
            val prepWidth = (maxWidth * 0.3f).coerceIn(226.dp, 360.dp)
            val pad = if (wide) 24.dp else 12.dp
            val pictureHeight = (maxHeight * if (short) 0.41f else 0.33f).coerceIn(100.dp, 420.dp)
            LaunchedEffect(wide) { if (wide) showList = false }
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = pad, vertical = if (short) 0.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecipeAction("暂离") { close() }
                    if (!replaceTitle) {
                        Text(name, Modifier.weight(1f), fontSize = if (wide) 24.sp else 18.sp,
                            color = p.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (inlineVoice) voiceControls(if (replaceTitle) Modifier.weight(1f) else Modifier.width(310.dp))
                    RecipeAction(if (large) "标准" else "大字", selected = large) { large = !large }
                    if (hasList && !wide) RecipeAction(if (showList) "回到步骤" else "用料") {
                        play("")
                        showList = !showList
                    }
                }
                if (!inlineVoice) voiceControls(Modifier.fillMaxWidth().padding(horizontal = pad))
                if (speech.notice.isNotEmpty()) Text(speech.notice, Modifier.padding(horizontal = pad, vertical = 4.dp),
                    color = p.leafInk, fontWeight = FontWeight.Medium, fontSize = 15.sp)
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
                            key(index, playId) {
                                val visual = step.videoUrl.isNotBlank() || step.imageUrl.isNotBlank()
                                val mediaOnly = visual && step.content.isBlank() && step.ingredients.isEmpty() && step.audioUrl.isBlank()
                                if (mediaOnly) {
                                    // 纯画面用剩下的全部高度，给竖屏视频的播放控件留足宽度。
                                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp)) {
                                        val imageSwitch = playing == "video" && step.imageUrl.isNotBlank()
                                        val height = if (imageSwitch) (maxHeight - 52.dp).coerceAtLeast(92.dp) else maxHeight
                                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.Center) {
                                            StepVisual(step, height, playing, ::play, ::audioOutput) { zoom = true }
                                        }
                                    }
                                } else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    if (short && visual) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            Column(Modifier.weight(0.9f)) { StepVisual(step, pictureHeight, playing, ::play, ::audioOutput) { zoom = true } }
                                            Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                StepDirections(step, large, playing, ::play, ::audioOutput)
                                            }
                                        }
                                    } else {
                                        if (visual && !textFirst) StepVisual(step, pictureHeight, playing, ::play, ::audioOutput) { zoom = true }
                                        StepDirections(step, large, playing, ::play, ::audioOutput)
                                        if (visual && textFirst) StepVisual(step, pictureHeight, playing, ::play, ::audioOutput) { zoom = true }
                                    }
                                }
                            }
                            if (timerOwner >= 0) {
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.leafWash),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                                    Text("第 ${timerOwner + 1} 步" + if (timedOut) "时间到" else "", color = p.leafInk, fontWeight = FontWeight.Bold)
                                    if (!timedOut) {
                                        RecipeAction((if (deadline > 0L) "暂停 " else "继续 ") + stepClock(left), selected = true) {
                                            changeTimer(if (deadline > 0) CookAction.PAUSE else CookAction.RESUME)
                                        }
                                    }
                                    RecipeAction(if (timedOut) "知道了" else "取消", selected = true) {
                                        changeTimer(CookAction.CANCEL)
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(vertical = if (short) 2.dp else 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                RecipeAction("上一步", Modifier.weight(1f).heightIn(min = 56.dp), enabled = index > 0) { move(-1) }
                                if (step.timerSeconds > 0 && timerOwner == -1) {
                                    RecipeAction("计时 " + stepClock(step.timerSeconds), Modifier.weight(1.15f).heightIn(min = 56.dp), selected = true) {
                                        changeTimer(CookAction.START, step.timerSeconds)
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
    if (help) SpeechHelp(speech, { help = false }, ::enableMic)
    if (exit) EpConfirmDialog(
        title = "做好了？", message = "计时尚未结束，完成后会清除进度和计时。暂离可保留进度。",
        onDismiss = { exit = false }, onConfirm = ::finish, confirmText = "完成", cancelText = "继续跟做",
    )
}

@Composable
private fun SpeechControls(
    speech: RecipeSpeech, modifier: Modifier, onRead: () -> Unit, onMic: () -> Unit, onHelp: () -> Unit,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val read = if (speech.speaking) "朗读中" else if (speech.reading) "朗读已开" else "朗读步骤"
        val mic = if (speech.listening && speech.noisy) "小厨在听" else if (speech.listening) "正在听" else if (speech.microphone) "语音已开" else "语音控制"
        RecipeAction(read, Modifier.weight(1f), selected = speech.reading || speech.speaking, onClick = onRead)
        RecipeAction(mic, Modifier.weight(1f), selected = speech.microphone, onClick = onMic)
        RecipeAction("口令", onClick = onHelp)
    }
}

@Composable
private fun SpeechHelp(speech: RecipeSpeech, dismiss: () -> Unit, enable: () -> Unit) {
    val enabled = speech.microphone
    val probe = rememberRecipeSpeech()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), probe::permission)
    val testing = probe.microphone || probe.requesting
    val p = LocalPalette.current
    EpDialog("语音跟做", onDismiss = dismiss, width = 460.dp, footer = {
        if (testing) RecipeAction("结束试音", onClick = { probe.cancelPermission(); probe.stopMic() })
        else {
            if (!enabled) RecipeAction("暂不开启", onClick = dismiss)
            RecipeAction(if (enabled) "回到跟做" else "开启语音控制", prominent = true, onClick = if (enabled) dismiss else enable)
        }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val result = probe.trial
            if (testing && result != null && !result.finished) {
                val phrase = listOf("", "下一步", "读用料", "计时三分钟")[result.round]
                Text(if (!probe.listening) "准备收音…" else if (result.round == 0) "先保持安静 6 秒，让厨房声音继续"
                    else "第 ${result.round} / 3 句，照着说", color = p.text)
                if (result.round > 0) Text((if (probe.noisy) "小厨，" else "") + phrase,
                    color = p.leafInk, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("只做识别，不会翻步或计时。试音结束自动关麦。", color = p.text2)
                return@Column
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("嘈杂模式", Modifier.weight(1f), color = p.text, fontWeight = FontWeight.SemiBold)
                androidx.compose.material3.Switch(checked = speech.noisy, onCheckedChange = { speech.noisy = it },
                    modifier = Modifier.semantics { contentDescription = "嘈杂模式" })
            }
            if (!enabled) {
                if (result?.finished == true) {
                    Text("试音完成 · ${if (probe.noisy) "嘈杂模式" else "普通模式"}\n正确 ${result.hits}/3　听错 ${result.wrong}　未识别 ${result.misses}　环境误触 ${result.ambient}", color = p.leafInk, fontWeight = FontWeight.SemiBold)
                    if (result.hits < 3 || result.ambient > 0) Text("靠近设备，避开风口和水槽，再试一次。", color = p.text)
                }
                if (probe.notice.isNotEmpty()) Text(probe.notice, color = p.text)
                RecipeAction(if (result?.finished == true) "重新试音" else "厨房试音 · 3 句", Modifier.fillMaxWidth(), onClick = {
                    probe.startTrial(speech.noisy) { permission.launch(Manifest.permission.RECORD_AUDIO) }
                })
            }
            Text(
                if (speech.noisy) "听到朗读结束后说“小厨，下一步”。关闭语音不用加“小厨”。"
                else "看到“正在听”就能说口令。厨房嘈杂时可开启嘈杂模式。",
                color = p.text,
            )
            val expanded = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.leafWash).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("上一步　下一步　再读一遍", color = p.leafInk, fontWeight = FontWeight.SemiBold)
                Text("读用料　计时三分钟　关闭语音", color = p.leafInk, fontWeight = FontWeight.SemiBold)
                if (expanded.value) {
                    for (line in listOf("刚才做到哪一步了？　下一步准备什么？", "盐放多少？　鸡蛋什么时候放？",
                        "下一步怎么做？（只预读）　跳到第三步", "全部用料　播放原声　播放视频",
                        "开始计时　还剩多久　暂停计时", "继续计时　取消计时　停止朗读　继续朗读")) {
                        Text(line, color = p.leafInk)
                    }
                }
            }
            RecipeAction(if (expanded.value) "收起口令" else "更多口令", Modifier.fillMaxWidth()) {
                expanded.value = !expanded.value
            }
            Text("播放时暂停收音，切到后台或 3 分钟无口令后关麦。", color = p.text2)
            Text("语音服务可能联网。ihomy 不保存口令，单独朗读无需开麦。", color = p.text2)
        }
    }
}

@Composable
private fun StepVisual(step: RecipeStep, height: Dp, playing: String, onPlay: (String) -> Unit, onOutput: (Boolean) -> Unit, onZoom: () -> Unit) {
    val p = LocalPalette.current
    if (playing == "video") {
        RecipePlayback(step.videoUrl, video = true, height = height, onOutput = onOutput)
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
private fun StepDirections(step: RecipeStep, large: Boolean, playing: String, onPlay: (String) -> Unit, onOutput: (Boolean) -> Unit) {
    RecipeGuidance(step, large, cooking = true)
    if (step.content.isNotBlank()) {
        Text(step.content, color = LocalPalette.current.text, fontSize = if (large) 32.sp else 23.sp,
            lineHeight = if (large) 46.sp else 35.sp, fontWeight = FontWeight.Medium)
    }
    if (step.audioUrl.isNotBlank()) {
        if (playing == "audio") RecipePlayback(step.audioUrl, video = false, onOutput = onOutput)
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
