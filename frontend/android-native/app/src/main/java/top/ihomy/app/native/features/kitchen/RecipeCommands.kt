package top.ihomy.app.nativeclient.features.kitchen

internal enum class CookAction {
    NEXT, PREVIOUS, STEP, REPEAT, INGREDIENTS, ALL, AUDIO, VIDEO,
    START, PAUSE, RESUME, CANCEL, TIME, ACK, READ, MUTE, MIC_OFF, HELP, ASK, PROGRESS, PREPARE, DISHES, SWITCH,
}

internal data class CookCommand(val action: CookAction, val value: Int = 0, val question: RecipeQuestion? = null, val target: String = "")

internal enum class Ask { PREVIEW, WHEN, AMOUNT, TOTAL, CURRENT }
internal data class RecipeQuestion(val kind: Ask, val name: String = "")

private val progressQuestion = Regex("(?:我)?(?:刚才|刚刚|现在|目前)?(?:我)?(?:已经)?(?:做到|到|做到了|到了)(?:哪|哪儿|哪里|哪步|哪一步|第几步)(?:了|啦)?|(?:我)?(?:现在|目前)(?:是|在)?(?:第几步|哪一步)(?:了)?|(?:当前|现在的|刚才的)?进度(?:怎么样了)?")
private val prepareQuestion = Regex("(?:下一步|下1步|接下来)(?:要|该|需要|得)?(?:提前)?(?:准备|备好|用)(?:什么|哪些)(?:食材|材料|用料)?")
private val preview = Regex("(?:下一步|下1步|接下来|然后)(?:该|要)?(?:怎么做|做什么|干什么|怎么办|怎么弄)|后面怎么做")
private val askWhen = Regex("(?:([一-龥a-zA-Z0-9]{1,16}?)(?:要|应该|是)?(?:什么时候|何时|第几步|在哪一步|哪一步)(?:再)?(?:放入|加入|放|加|下锅|下|用)|(?:什么时候|何时|第几步|在哪一步|哪一步)(?:再)?(?:放入|加入|放|加|下)([一-龥a-zA-Z0-9]{1,16}))")
private val askAmount = Regex("(?:([一-龥a-zA-Z0-9]{1,16}?)(?:的用量是|的用量|需要|应该|要|得|该|用)?(?:放入|加入|放|加|用|准备)?(?:多少|几克|几个|几勺|几毫升)|(?:需要|应该|要|得|该)?(?:放入|加入|放|加|用|准备)?(?:多少|几克|几个|几勺|几毫升)([一-龥a-zA-Z0-9]{1,16}))")
private val askPrefix = Regex("^(?:请问|问一下|告诉我|问)?(?:那|那么)?(?:刚才说的|刚才说|刚才|刚刚说)?")
private val askEnding = Regex("(?:呢|啊|呀|来着)$")
private val askTotal = Regex("一共|总共|总量|整道菜")
private val askCurrent = Regex("这一步|这步|本步|现在")
private val followAmount = Regex("(?:它)?(?:要|应该)?(?:放|用|加)?多少")
private val followWhen = Regex("(?:它)?(?:什么时候|第几步|哪一步)(?:放|加|用)")

private fun question(text: String): RecipeQuestion? {
    val body = text.replaceFirst(askPrefix, "").replace(askEnding, "")
    if (preview.matches(body)) return RecipeQuestion(Ask.PREVIEW)
    val kind = when {
        askTotal.containsMatchIn(body) -> Ask.TOTAL
        askCurrent.containsMatchIn(body) -> Ask.CURRENT
        else -> Ask.AMOUNT
    }
    val words = body.replace(askTotal, "").replace(askCurrent, "")
    if (followWhen.matches(words)) return RecipeQuestion(Ask.WHEN)
    if (followAmount.matches(words)) return RecipeQuestion(kind)
    val timing = askWhen.matchEntire(words)
    val match = timing ?: askAmount.matchEntire(words) ?: return null
    return RecipeQuestion(if (timing != null) Ask.WHEN else kind, match.groupValues[1].ifEmpty { match.groupValues[2] })
}

// 只保留菜谱内命中的食材名。预读不翻步、不触发媒体或计时。
internal class RecipeAnswers {
    private var last = ""
    fun reset() { last = "" }
    fun answer(q: RecipeQuestion, steps: List<RecipeStep>, index: Int, all: List<RecipeIngredient>): String {
        if (q.kind == Ask.PREVIEW) {
            reset()
            return steps.getOrNull(index + 1)?.let { spokenStep(it, index + 1, steps.size) } ?: "已经是最后一步"
        }
        val name = q.name.ifEmpty { last }
        reset()
        if (name.isBlank()) return "想问哪种食材？请说出食材名"
        fun matches(item: RecipeIngredient) = item.name.trim().equals(name, ignoreCase = true)
        val uses = steps.indices.filter { steps[it].ingredients.any(::matches) }
        val totals = all.filter(::matches)
        if (uses.isEmpty() && totals.isEmpty()) return "用料表里没有找到这项食材"
        last = name
        fun amount(items: List<RecipeIngredient>): String {
            val values = items.filter(::matches).map { if (it.quantity.isBlank()) "用量未注明" else it.quantity + it.unit }
            return values.joinToString("、")
        }
        if (q.kind == Ask.WHEN) {
            if (uses.isNotEmpty()) return name + "，" + uses.joinToString("，") { "第${it + 1}步用到" }
            val mentioned = steps.indices.filter { steps[it].content.contains(name) }
            return if (mentioned.isEmpty()) "菜谱没写${name}在哪一步放"
                else name + "在" + mentioned.joinToString("、") { "第${it + 1}步" } + "的文字里提到"
        }
        if (q.kind != Ask.TOTAL && index in uses && steps[index].ingredients.any { matches(it) && it.quantity.isNotBlank() })
            return "本步用$name" + amount(steps[index].ingredients)
        val total = if (totals.any { it.quantity.isNotBlank() }) "整道菜用$name" + amount(totals) else ""
        if (q.kind == Ask.TOTAL) return total.ifEmpty { "菜谱没写${name}的总用量" }
        if (q.kind == Ask.CURRENT || index in uses) return "本步没写${name}的用量" + if (total.isEmpty()) "" else "。$total"
        if (uses.isEmpty()) return total.ifEmpty { "菜谱没写${name}的总用量" }
        return total.ifEmpty { name + "，" + uses.joinToString("，") { "第${it + 1}步，" + amount(steps[it].ingredients) } }
    }
}

// 环境音阶段只统计误触。三条试音均走原解析器，绝不送往跟做页。
internal data class KitchenTrial(
    val round: Int = 0, val hits: Int = 0, val wrong: Int = 0, val misses: Int = 0, val ambient: Int = 0,
) {
    val finished get() = round == 4
    fun record(command: CookCommand?): KitchenTrial {
        if (finished) return this
        if (round == 0) return if (command == null) copy(round = 1) else copy(ambient = ambient + 1)
        val expected = when (round) {
            1 -> CookCommand(CookAction.NEXT)
            2 -> CookCommand(CookAction.INGREDIENTS)
            else -> CookCommand(CookAction.START, 180)
        }
        return when (command) {
            null -> copy(round = round + 1, misses = misses + 1)
            expected -> copy(round = round + 1, hits = hits + 1)
            else -> copy(round = round + 1, wrong = wrong + 1)
        }
    }
}

// 只在本轮跟做中保存上次动作，不保存语音文本。0 和负数可能表示引擎没有提供可信度。
internal class KitchenCommandFilter {
    private val prefix = Regex("^\\s*小\\s*厨[\\s，,。！？!、]*")
    private var last: CookCommand? = null
    private var acceptedAt = 0L

    private val similar = Regex("^\\s*小\\s*[初出橱楚][\\s，,。！？!、]*")
    private var lastRetry: Long? = null
    var retry = false
        private set

    fun accept(text: String, noisy: Boolean, confidence: Float?, now: Long, alternatives: List<String> = emptyList()): CookCommand? {
        retry = false
        if (text.length > 80) return null
        val phrase = text.replaceFirst(prefix, "")
        if (!noisy) return cookCommand(phrase)
        val addressed = phrase != text
        val command = cookCommand(if (addressed) phrase else text.replaceFirst(similar, "")) ?: return null
        if (command.action == CookAction.MIC_OFF) return cookCommand(phrase)
        if (!addressed && !similar.containsMatchIn(text)) return null
        // 仅用候选核对动作和参数，不能从备选中捡出一句主结果没有的口令。
        val veto = alternatives.take(2).any {
            it.length <= 80 && prefix.containsMatchIn(it) && it.replaceFirst(prefix, "").startsWith("不")
        }
        val others = alternatives.take(2).mapNotNull {
            if (it.length <= 80 && prefix.containsMatchIn(it)) cookCommand(it.replaceFirst(prefix, "")) else null
        }
        if (!addressed && command !in others) return null
        if (last == command && now - acceptedAt in 0L until 1800L) return null
        if ((confidence != null && confidence > 0f && confidence < 0.55f) || veto || others.any { it != command }) {
            if (lastRetry?.let { now - it >= 8000 } != false) {
                retry = true
                lastRetry = now
            }
            return null
        }
        last = command
        acceptedAt = now
        return command
    }
}

private val spokenSteps = Regex("(?:跳到|回到|转到|读)?第(.+)步")
private val spokenTimer = Regex("(?:开始)?(?:计时|倒计时)(.+?)(分钟|秒钟|秒)")
private val mixedTimer = Regex("(?:开始)?(?:计时|倒计时)(.+?)分钟?(?:半|(.+?)秒钟?)")
private val splitDigits = Regex("[0-9][\\s，,、､]+[0-9]")
private val spokenNumber = Regex("[0-9]{1,5}|[一二两三四五六七八九]|[一二三四五六七八九]?十[一二三四五六七八九]?")
private val spaces = Regex("[\\s，,、]+")
private val polite = Regex("^(?:请|麻烦)?(?:帮我|给我)?")
private fun number(text: String): Int? {
    if (!spokenNumber.matches(text)) return null
    text.toIntOrNull()?.let { return it }
    fun digit(s: String) = "零一二三四五六七八九".indexOf(s.replace('两', '二')).coerceAtLeast(0)
    val parts = text.split("十")
    return if (parts.size == 1) digit(text) else digit(parts[0]).coerceAtLeast(1) * 10 + digit(parts[1])
}

// 只接受最终结果里的一条完整口令。不要用 contains 或从多个备选结果中挑能命中的一句。
internal fun cookCommand(transcript: String): CookCommand? {
    if (transcript.length > 80) return null
    val normalized = transcript.map { if (it in '０'..'９') it - 0xfee0 else it }.joinToString("")
    if (splitDigits.containsMatchIn(normalized)) return null
    val text = normalized.replace(spaces, "").trim { it in "。.！!？?；;" }.replaceFirst(polite, "").removeSuffix("吧")
    val prompt = text.replace(askEnding, "").removePrefix("问")
    Regex("^(?:切换到|切到)(.{1,40})$").matchEntire(prompt)?.let { return CookCommand(CookAction.SWITCH, target = it.groupValues[1]) }
    if (Regex("^(?:哪(?:个|道|些)菜(?:快好|快到时间|该处理|好|到时间)了?|(?:现在)?(?:有哪些菜在计时|所有计时|查看计时|几个菜在计时))$").matches(prompt)) return CookCommand(CookAction.DISHES)
    if (progressQuestion.matches(prompt)) return CookCommand(CookAction.PROGRESS)
    if (prepareQuestion.matches(prompt)) return CookCommand(CookAction.PREPARE)
    question(text)?.let { return CookCommand(CookAction.ASK, question = it) }
    spokenSteps.matchEntire(text)?.let {
        val n = number(it.groupValues[1])?.takeIf { value -> value > 0 } ?: return null
        return CookCommand(CookAction.STEP, n)
    }
    mixedTimer.matchEntire(text)?.let {
        val minutes = number(it.groupValues[1]) ?: return null
        val seconds = if (it.groups[2] == null) 30 else number(it.groupValues[2]) ?: return null
        if (minutes !in 1..1439 || seconds !in 1..59) return null
        return CookCommand(CookAction.START, minutes * 60 + seconds)
    }
    spokenTimer.matchEntire(text)?.let {
        if (it.groupValues[1] == "半" && it.groupValues[2] == "分钟") return CookCommand(CookAction.START, 30)
        val amount = number(it.groupValues[1]) ?: return null
        val seconds = amount * if (it.groupValues[2] == "分钟") 60 else 1
        return if (seconds in 1..86399) CookCommand(CookAction.START, seconds) else null
    }
    val action = when (text) {
        "下一步", "下1步", "下步", "继续下一步", "下一个步骤" -> CookAction.NEXT
        "上一步", "上1步", "上步", "回到上一步", "前一步" -> CookAction.PREVIOUS
        "再来一遍", "再读一遍", "再读1遍", "再说一遍", "再听一遍", "重复", "重复这一步", "重读", "重听", "读这一步", "朗读这一步" -> CookAction.REPEAT
        "用料", "读用料", "本步用料", "读本步用料", "读材料", "需要什么材料", "需要哪些材料" -> CookAction.INGREDIENTS
        "全部用料", "读全部用料", "所有用料", "全部材料", "读全部材料" -> CookAction.ALL
        "播放原声", "播放语音", "播放录音", "播放讲解", "听原声" -> CookAction.AUDIO
        "播放视频", "看视频" -> CookAction.VIDEO
        "开始计时", "开始倒计时", "计时" -> CookAction.START
        "暂停计时", "暂停倒计时" -> CookAction.PAUSE
        "恢复计时", "继续计时", "继续倒计时" -> CookAction.RESUME
        "取消计时", "取消倒计时", "停止计时" -> CookAction.CANCEL
        "还剩多久", "还要多久", "还有多久", "还剩多少时间", "剩余时间" -> CookAction.TIME
        "知道了", "收到" -> CookAction.ACK
        "开启朗读", "继续朗读", "开始朗读", "朗读步骤" -> CookAction.READ
        "关闭朗读", "暂停朗读", "停止朗读" -> CookAction.MUTE
        "关闭语音", "关闭麦克风", "关闭语音控制", "停止监听" -> CookAction.MIC_OFF
        "语音帮助", "口令帮助", "有哪些口令", "怎么说" -> CookAction.HELP
        else -> return null
    }
    return CookCommand(action)
}

internal fun spokenDuration(seconds: Int) = buildString {
    if (seconds >= 3600) append("${seconds / 3600}小时")
    if (seconds / 60 % 60 > 0) append("${seconds / 60 % 60}分钟")
    if (seconds % 60 > 0 || seconds == 0) append("${seconds % 60}秒")
}

internal fun spokenIngredients(items: List<RecipeIngredient>, all: Boolean): String {
    val title = if (all) "全部用料" else "本步用料"
    if (items.isEmpty()) return "没有填写$title"
    return "$title，" + items.joinToString("，") { "${it.name}${it.quantity}${it.unit}" }
}

internal fun spokenStep(step: RecipeStep, index: Int, total: Int): String = buildList {
    add("第${index + 1}步，共${total}步")
    recipeHeats[step.heat]?.let { add(it) }
    if (step.ingredients.isNotEmpty()) add(spokenIngredients(step.ingredients, false))
    if (step.content.isNotBlank()) add(step.content.trim().trimEnd('。', '.'))
    if (step.timerSeconds > 0) add("建议计时${spokenDuration(step.timerSeconds)}")
    if (step.content.isBlank()) {
        when {
            step.audioUrl.isNotBlank() -> add("请听原声")
            step.videoUrl.isNotBlank() -> add("请看步骤视频")
            step.imageUrl.isNotBlank() -> add("请看步骤图片")
        }
    }
}.joinToString("。")

internal fun preparationLead(seconds: Int) = when {
    seconds >= 60 -> 30
    seconds >= 30 -> 15
    else -> 0
}

internal fun nextPreparation(next: RecipeStep?): String? {
    val items = next?.ingredients?.filter { it.name.isNotBlank() }.orEmpty()
    if (items.isEmpty()) return null
    val list = items.take(3).joinToString("、") { it.name + if (it.quantity.isBlank()) "" else it.quantity + it.unit }
    return "下一步准备" + list + if (items.size > 3) "等${items.size}种食材" else ""
}

internal fun cookingProgress(steps: List<RecipeStep>, index: Int, owner: Int, left: Int, running: Boolean): String {
    val current = steps[index]
    val status = if (owner >= 0) timerReply(CookCommand(CookAction.TIME), 0, owner, left, running).message else ""
    val detail = if (index == owner) current.copy(timerSeconds = 0) else current
    return listOf(status, spokenStep(detail, index, steps.size)).filter { it.isNotEmpty() }.joinToString("。")
}

internal data class CookTimerReply(val message: String, val change: CookAction? = null, val seconds: Int = 0)

// 口令是幂等动作，已有的计时跨步骤保留，不因重复听到「开始」而重置或暂停。
internal fun timerReply(
    command: CookCommand, suggested: Int, owner: Int, left: Int, running: Boolean,
): CookTimerReply {
    val step = "第${owner + 1}步"
    val remaining = "还剩${spokenDuration(left)}"
    val status = when {
        owner < 0 -> "还没有开始计时"
        left == 0 -> "${step}时间到"
        !running -> "${step}计时已暂停，$remaining"
        else -> "${step}计时$remaining"
    }
    return when {
        command.action == CookAction.ACK && owner >= 0 && left == 0 -> CookTimerReply("已关闭提醒", CookAction.CANCEL)
        command.action == CookAction.CANCEL && owner >= 0 -> CookTimerReply("计时已取消", CookAction.CANCEL)
        command.action == CookAction.START && owner < 0 -> {
            val seconds = command.value.takeIf { it > 0 } ?: suggested
            if (seconds in 1..86399) CookTimerReply("开始计时${spokenDuration(seconds)}", CookAction.START, seconds)
            else CookTimerReply("本步没有设置时间，可以说，计时三分钟")
        }
        command.action == CookAction.PAUSE && running -> CookTimerReply("计时已暂停，$remaining", CookAction.PAUSE)
        command.action == CookAction.RESUME && owner >= 0 && left > 0 && !running ->
            CookTimerReply("继续计时，$remaining", CookAction.RESUME)
        else -> CookTimerReply(status)
    }
}
