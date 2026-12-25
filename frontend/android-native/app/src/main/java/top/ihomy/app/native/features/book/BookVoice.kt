package top.ihomy.app.nativeclient.features.book

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlin.math.round

// 「说一句话记一笔」:口语解析严格对齐 Web utils/voiceRecord.js,识别走系统 SpeechRecognizer。

internal data class VoiceParsed(
    val type: String,
    val amount: Double,
    val note: String,
    val category: String,
)

private val VOICE_CN_DIGITS = mapOf(
    '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
    '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
)

private val VOICE_CN_UNITS = mapOf('十' to 10, '百' to 100, '千' to 1000)

/** 中文数字段(万以内)→ 阿拉伯数字;含不认识的字符返回 null */
internal fun cnToNumber(text: String?): Int? {
    val s = (text ?: "").trim()
    if (s.isEmpty()) return null
    var total = 0
    var current = 0
    var seen = false
    for (ch in s) {
        val digit = VOICE_CN_DIGITS[ch]
        if (digit != null) {
            current = digit
            seen = true
        } else {
            val unit = VOICE_CN_UNITS[ch]
            if (unit != null) {
                total += (if (current == 0) 1 else current) * unit
                current = 0
                seen = true
            } else {
                return null
            }
        }
    }
    return if (seen) total + current else null
}

/** 全角数字/小数点归一,便于后面统一按半角匹配 */
private fun normalizeVoice(text: String?): String {
    val raw = text ?: ""
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when {
            ch in '０'..'９' -> sb.append((ch.code - 0xFEE0).toChar())
            ch == '．' -> sb.append('.')
            ch == '，' || ch == '、' || ch == '；' || ch == ';' -> sb.append(' ')
            else -> sb.append(ch)
        }
    }
    return sb.toString().replace(Regex("\\s+"), " ").trim()
}

private val VOICE_ARABIC_RE = Regex("(\\d+(?:\\.\\d{1,2})?)\\s*(块钱|块|元|圆|钱)?")
private val VOICE_CN_RE = Regex("([零〇一二两三四五六七八九十百千]+)\\s*(块钱|块|元|圆|钱)")
private val VOICE_TYPE_RE = Regex("收入|收到|赚了|赚|工资|奖金|报销|退款")
private val VOICE_PREFIX_RE = Regex("^(帮我|给我|请|麻烦)?\\s*(记一笔|记一下|记账|记录一下|记上)")
private val VOICE_NOISE_RE = Regex("(一共|总共|花了|花掉|付了|付|支付|支出|消费|用了|买了|买)")
private val VOICE_EDGE_PUNCT_RE = Regex("^[\\s,.:;!?~。、-]+|[\\s,.:;!?~。、-]+$")

private data class VoiceBestAmount(val value: Double, val raw: String, val withSuffix: Boolean)

private data class VoiceAmount(val yuan: Double, val raw: String, val withSuffix: Boolean)

/** 抽金额:优先「带货币后缀」的那个(口语里最后说的通常是金额,取最后一个后缀命中),没有后缀取最后一个阿拉伯数字 */
private fun extractVoiceAmount(text: String): VoiceAmount? {
    val s = normalizeVoice(text)
    var best: VoiceBestAmount? = null
    for (m in VOICE_ARABIC_RE.findAll(s)) {
        val value = m.groupValues[1].toDoubleOrNull() ?: continue
        if (!value.isFinite() || value <= 0.0) continue
        val withSuffix = m.groupValues[2].isNotEmpty()
        if (withSuffix || best == null || !best.withSuffix) {
            best = VoiceBestAmount(value, m.value.trim(), withSuffix)
        }
    }
    for (m in VOICE_CN_RE.findAll(s)) {
        val value = cnToNumber(m.groupValues[1])
        if (value == null || value <= 0) continue
        if (best == null || !best.withSuffix) {
            best = VoiceBestAmount(value.toDouble(), m.value.trim(), true)
        }
    }
    val found = best ?: return null
    return VoiceAmount(round(found.value * 100.0) / 100.0, found.raw, found.withSuffix)
}

/** 关键词 → 分类(命中即用,多个命中取先出现的规则;都没命中归「其他」) */
private val VOICE_CATEGORY_RULES: List<Pair<String, Regex>> = listOf(
    "工资" to Regex("工资|薪水|发薪|奖金|报销"),
    "红包" to Regex("红包|份子|礼金"),
    "餐饮" to Regex("饭|早餐|午饭|中饭|晚餐|夜宵|外卖|咖啡|奶茶|饮料|水果|菜|吃|食堂"),
    "交通" to Regex("打车|地铁|公交|加油|停车|高铁|火车|机票|过路费|洗车"),
    "水电燃气" to Regex("水费|电费|燃气|话费|宽带|物业费|取暖"),
    "医疗" to Regex("医院|看病|挂号|药|体检|牙医"),
    "教育" to Regex("学费|培训|课|书本|文具|补习"),
    "娱乐" to Regex("电影|游戏|唱歌|门票|旅游|健身|演出"),
    "家居" to Regex("家具|家电|房租|装修|日用|清洁"),
    "购物" to Regex("买|购|衣服|鞋|包|超市|淘宝|京东|拼多多"),
)

internal fun guessVoiceCategory(text: String?): String {
    val s = text ?: ""
    for ((category, re) in VOICE_CATEGORY_RULES) {
        if (re.containsMatchIn(s)) return category
    }
    return if ("其他" in BOOK_CATEGORIES) "其他" else BOOK_CATEGORIES.first()
}

/** 去掉金额与常见的口语前缀,剩下的当备注 */
private fun extractVoiceNote(text: String, rawAmount: String): String {
    var s = normalizeVoice(text)
    if (rawAmount.isNotEmpty()) s = s.replaceFirst(rawAmount, " ")
    s = VOICE_PREFIX_RE.replaceFirst(s, " ")
    s = VOICE_NOISE_RE.replace(s, " ")
    s = s.replace(Regex("\\s+"), " ")
    s = VOICE_EDGE_PUNCT_RE.replace(s, "")
    return s.trim().take(50)
}

/** 主入口:返回解析结果,解析不到金额返回 null;type 只区分 EXPENSE / INCOME */
internal fun parseVoiceRecord(text: String?): VoiceParsed? {
    val source = normalizeVoice(text)
    if (source.isEmpty()) return null
    val amount = extractVoiceAmount(source) ?: return null
    val note = extractVoiceNote(source, amount.raw)
    val type = if (VOICE_TYPE_RE.containsMatchIn(source)) "INCOME" else "EXPENSE"
    return VoiceParsed(type = type, amount = amount.yuan, note = note, category = guessVoiceCategory(source))
}

/** 系统语音识别会话:一次识别返回文本或错误码(cancel/permission/no_service/network/no_match/busy/failed) */
internal class BookSpeechController(
    private val context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var finished = false

    val isActive: Boolean get() = active

    fun start() {
        if (active) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("no_service")
            return
        }
        active = true
        finished = false
        try {
            destroyRecognizer()
            val r = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onError(error: Int) {
                    if (!active || finished) return
                    finished = true
                    active = false
                    stopAndDestroy()
                    onError(speechErrorName(error))
                }

                override fun onResults(results: Bundle?) {
                    if (!active || finished) return
                    finished = true
                    active = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    stopAndDestroy()
                    onResult(text)
                }
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            r.startListening(intent)
        } catch (_: Throwable) {
            active = false
            finished = true
            stopAndDestroy()
            onError("failed")
        }
    }

    fun cancel() {
        active = false
        finished = true
        stopAndDestroy()
    }

    fun destroy() {
        active = false
        finished = true
        stopAndDestroy()
    }

    private fun stopAndDestroy() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
        } catch (_: Throwable) {
            // 已经结束再停会抛,忽略
        }
        destroyRecognizer()
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.destroy()
        } catch (_: Throwable) {
            // 同上
        }
        recognizer = null
    }
}

private fun speechErrorName(error: Int): String = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no_match"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "permission"
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "busy"
    SpeechRecognizer.ERROR_CLIENT -> "cancel"
    else -> "failed"
}
