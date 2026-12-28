package top.ihomy.app.nativeclient.features.kitchen

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale

// 识别服务也可能报告权限不足。应用已授权时，重复申请无法解决。
internal fun microphonePermissionHint(appGranted: Boolean): String =
    if (appGranted) "语音识别无法使用麦克风，请检查系统麦克风开关和语音服务权限"
    else "麦克风未授权，可在系统设置中开启。单独朗读无需授权"

@Composable
internal fun rememberRecipeSpeech(): RecipeSpeech {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val speech = remember(context, lifecycle) { RecipeSpeech(context) }
    DisposableEffect(speech) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> speech.resume()
                Lifecycle.Event.ON_PAUSE -> speech.leaveForeground()
                Lifecycle.Event.ON_STOP -> speech.cancelPermission()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            speech.release()
        }
    }
    return speech
}

/** 只在本次跟做中持有系统语音服务。朗读、播放、弹窗与收音互斥。 */
internal class RecipeSpeech(private val context: Context) {
    var command: (CookCommand) -> Unit = {}
    var microphone by mutableStateOf(false)
        private set
    var listening by mutableStateOf(false)
        private set
    var speaking by mutableStateOf(false)
        private set
    var noisy by mutableStateOf(true)
    var trial by mutableStateOf<KitchenTrial?>(null)
        private set
    private var roundStarted = false
    private val roundTimeout = Runnable { score(null) }
    private var filter = KitchenCommandFilter()
    var reading by mutableStateOf(false)
    var notice by mutableStateOf("")
        private set

    private val main = Handler(Looper.getMainLooper())
    private var foreground = false
    private var released = false
    private var blocked = false
    private var hearing = false
    val canPrompt get() = foreground && !released && !blocked && !requesting && !speaking && !hearing && notice.isEmpty()
    var requesting by mutableStateOf(false)
        private set
    private var granted = false
    private var recognizer: SpeechRecognizer? = null
    private var useSystem = false
    private var idleSince = 0L
    private var failures = 0
    private val restart = Runnable { listen() }
    private val timeout = Runnable { stopMic("语音服务没有响应，点语音控制重试") }
    private val clearNotice = Runnable { notice = "" }
    private val idle = Runnable { stopMic("长时间没有口令，麦克风已关闭") }

    fun message(text: String) {
        notice = text
        main.removeCallbacks(clearNotice)
        if (text.isNotEmpty()) main.postDelayed(clearNotice, 6000)
    }

    private fun hasMicPermission() =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startTrial(withPrefix: Boolean, request: () -> Unit) {
        if (requesting || microphone) return
        noisy = withPrefix
        trial = KitchenTrial()
        requestMic(request)
    }

    private fun score(result: CookCommand?) {
        val current = trial ?: return
        if (result?.action == CookAction.MIC_OFF) return stopMic()
        val next = current.record(result)
        trial = next
        if (next.finished) return stopMic()
        if (current.round != next.round) {
            main.removeCallbacks(roundTimeout)
            roundStarted = false
            dropRecognizer()
            schedule()
        }
    }

    fun requestMic(request: () -> Unit) {
        if (!foreground || released || requesting) return
        val available = runCatching { onDevice() || SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        if (!available) return message("设备缺少语音识别服务，仍可使用朗读或手动翻步")
        message("")
        requesting = true
        if (hasMicPermission()) permission(true) else request()
    }

    fun permission(allowed: Boolean) {
        if (released || !requesting) return
        requesting = false
        if (!allowed) return message(microphonePermissionHint(false))
        granted = true
        if (foreground) resume()
    }

    fun cancelPermission() {
        requesting = false
        granted = false
    }

    fun resume() {
        if (released) return
        foreground = true
        if (!granted) return
        granted = false
        filter = KitchenCommandFilter()
        microphone = true
        message("")
        refreshIdle()
        if (trial == null) command(CookCommand(CookAction.READ))
        schedule()
    }

    fun leaveForeground() {
        foreground = false
        stopMic()
        stopSpeech()
    }

    fun release() {
        released = true
        leaveForeground()
        cancelPermission()
        main.removeCallbacksAndMessages(null)
        shutdown()
    }

    fun block(value: Boolean) {
        if (blocked == value) return
        blocked = value
        if (value) {
            dropRecognizer()
            stopSpeech()
        } else schedule()
    }

    fun stopMic(reason: String = "") {
        microphone = false
        main.removeCallbacks(roundTimeout)
        roundStarted = false
        if (!requesting && trial?.finished == false) trial = null
        dropRecognizer()
        if (reason.isNotEmpty()) message(reason)
    }

    private fun dropRecognizer() {
        hearing = false
        main.removeCallbacks(restart)
        main.removeCallbacks(timeout)
        main.removeCallbacks(idle)
        listening = false
        val old = recognizer
        recognizer = null
        runCatching { old?.cancel() }
        runCatching { old?.destroy() }
    }

    private fun refreshIdle() {
        idleSince = SystemClock.elapsedRealtime()
        failures = 0
    }

    private fun canListen() = microphone && !released && foreground && !blocked && !speaking

    private fun schedule(delay: Long = if (noisy) 750 else 450) {
        main.removeCallbacks(restart)
        if (canListen() && recognizer == null) main.postDelayed(restart, delay)
    }

    private fun onDevice() = Build.VERSION.SDK_INT >= 31 && !useSystem &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    private fun listen() {
        if (!canListen() || recognizer != null) return
        // 短轮识别，仅用户主动开启后工作；空闲三分钟结束，服务错误不无限重试。
        val remaining = 180_000L - (SystemClock.elapsedRealtime() - idleSince)
        if (remaining <= 0L) return idle.run()
        main.postDelayed(idle, remaining)
        runCatching {
            val offline = onDevice()
            val sr = if (offline && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                else SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = sr
            main.postDelayed(timeout, 12_000)
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (sr !== recognizer) return
                    listening = true
                    if (trial != null && !roundStarted) {
                        roundStarted = true
                        main.postDelayed(roundTimeout, if (trial?.round == 0) 6000L else 8000L)
                    }
                    main.removeCallbacks(timeout)
                    main.postDelayed(timeout, 65_000)
                }
                override fun onResults(results: Bundle?) {
                    if (sr !== recognizer || !canListen()) return
                    val candidates = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val text = candidates.firstOrNull()
                    dropRecognizer()
                    val confidence = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
                    val match = filter.accept(text.orEmpty(), noisy, confidence, SystemClock.elapsedRealtime(), candidates.take(3).drop(1))
                    if (match != null && (trial == null || roundStarted)) {
                        refreshIdle()
                        message("")
                        if (trial != null) score(match) else command(match)
                    } else if (filter.retry) {
                        val hint = "没听清，请带上小厨再说一次"
                        message(hint)
                        if (reading) say(hint)
                    } else if (noisy) {
                        schedule(350)
                        return
                    } else if (!text.isNullOrBlank()) message("没听清，可以说「下一步」或「再读一遍」")
                    schedule()
                }
                override fun onError(error: Int) {
                    if (sr !== recognizer) return
                    dropRecognizer()
                    when (error) {
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> {
                            failures = 0
                            schedule(650)
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> stopMic(microphonePermissionHint(hasMicPermission()))
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                            if (offline) { useSystem = true; schedule() } else stopMic("请在系统语音识别中安装中文语音包")
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
                            if (++failures <= 2) schedule(1000L * failures) else stopMic("语音服务忙，请稍后重试")
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> stopMic("语音识别无法联网，请检查网络再试")
                        else -> stopMic("语音识别暂不可用，请检查麦克风和系统语音服务")
                    }
                }
                override fun onBeginningOfSpeech() { if (sr === recognizer) hearing = true }
                override fun onEndOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, if (noisy) 3 else 1)
                if (noisy && Build.VERSION.SDK_INT >= 33) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, arrayListOf(
                        "小厨下一步", "小厨上一步", "小厨再读一遍", "小厨读用料", "小厨全部用料",
                        "小厨刚才做到哪一步了", "小厨下一步准备什么", "小厨下一步怎么做", "小厨什么时候放", "小厨放多少",
                        "小厨开始计时", "小厨暂停计时", "小厨继续计时", "小厨还剩多久", "关闭语音",
                    ))
                }
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            })
        }.onFailure { stopMic("无法开启语音识别，请检查系统语音服务") }
    }

    private var tts: TextToSpeech? = null
    private var ready = false
    private var utterance = 0L
    private var pending = ""
    private var after: (() -> Unit)? = null
    private val readTimeout = Runnable { readFailed() }

    fun say(text: String, onEnd: (() -> Unit)? = null) {
        if (released || !foreground || blocked || text.isBlank()) return
        dropRecognizer()
        stopSpeech()
        main.removeCallbacks(restart)
        speaking = true
        pending = text
        after = onEnd
        if (ready) return speakNext()
        main.postDelayed(readTimeout, 10000)
        if (tts != null) return
        runCatching {
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context) { result ->
                // 某些设备初始化失败时会同步回调；始终等构造结束再核对实例。
                main.post { if (!released && engine === tts) initialized(result) }
            }
            tts = engine
        }.onFailure { readFailed() }
    }

    private fun initialized(result: Int) {
        val engine = tts ?: return
        if (result != TextToSpeech.SUCCESS ||
            runCatching { engine.setLanguage(Locale.SIMPLIFIED_CHINESE) }.getOrDefault(-1) < 0) return readFailed()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { if (id == utterance.toString() && speaking) speakNext() } }
            override fun onStop(id: String?, interrupted: Boolean) {
                main.post { if (id == utterance.toString() && speaking) stopSpeech() }
            }
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(id: String?) = onError(id, TextToSpeech.ERROR)
            override fun onError(id: String?, errorCode: Int) {
                main.post { if (id == utterance.toString() && speaking) readFailed() }
            }
        })
        ready = true
        if (speaking) speakNext()
    }

    private fun speakNext() {
        main.removeCallbacks(readTimeout)
        if (pending.isEmpty()) {
            speaking = false
            val callback = after
            after = null
            callback?.invoke()
            schedule()
            return
        }
        // 长步骤分句交给系统，翻步时只需作废当前一句。
        val prefix = pending.take(150)
        val count = if (pending.length <= 150) pending.length else
            (prefix.indexOfLast { it in "，。！？,!? \n" } + 1).takeIf { it >= 50 }
                ?: if (prefix.last().isHighSurrogate()) 149 else 150
        val text = pending.take(count)
        pending = pending.drop(count)
        val id = (++utterance).toString()
        main.postDelayed(readTimeout, 12000L + 700L * count)
        val result = runCatching { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) }.getOrNull()
        if (result != TextToSpeech.SUCCESS) readFailed()
    }

    private fun readFailed() {
        val callback = after
        val wasSpeaking = speaking
        stopSpeech()
        shutdown()
        if (wasSpeaking) {
            reading = false
            message("无法朗读，请检查系统的中文语音包和媒体音量")
            callback?.invoke()
        }
    }

    fun stopSpeech() {
        ++utterance
        main.removeCallbacks(readTimeout)
        if (speaking) runCatching { tts?.stop() }
        speaking = false
        pending = ""
        after = null
        schedule()
    }

    private fun shutdown() {
        val old = tts
        tts = null
        ready = false
        runCatching { old?.shutdown() }
    }
}
