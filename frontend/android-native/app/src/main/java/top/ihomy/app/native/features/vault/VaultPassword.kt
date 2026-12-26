package top.ihomy.app.nativeclient.features.vault

import java.security.SecureRandom

/**
 * 密码工具:强度评估 + 随机生成,1:1 移植 Web `utils/password.js`。
 * 纯本地计算,不经后端、不落库(明文只在编辑弹窗内存在)。
 */
private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
private const val DIGIT = "0123456789"
private const val SYMBOL = "!@#$%^&*()-_=+[]{};:,.?/"

private val AMBIGUOUS = Regex("[0O1lI]")
private val COMMON = listOf("password", "123456", "qwerty", "abc123", "admin", "iloveyou", "888888", "111111")
private val random = SecureRandom()

/** [0, max) 区间随机整数,拒绝采样避免取模偏置 */
private fun randInt(max: Int): Int {
    if (max <= 0) return 0
    val limit = (0xffffffffL / max) * max
    var v: Long
    do {
        v = random.nextInt().toLong() and 0xffffffffL
    } while (v >= limit)
    return (v % max).toInt()
}

data class PasswordGeneratorOptions(
    val length: Int = 16,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val digit: Boolean = true,
    val symbol: Boolean = true,
    val noAmbiguous: Boolean = false,
)

/** 生成随机密码;未勾选任何字符集时返回空串(由界面提示) */
fun generatePassword(opts: PasswordGeneratorOptions = PasswordGeneratorOptions()): String {
    fun strip(s: String): String = if (opts.noAmbiguous) s.replace(AMBIGUOUS, "") else s
    val pools = mutableListOf<String>()
    if (opts.lower) pools.add(strip(LOWER))
    if (opts.upper) pools.add(strip(UPPER))
    if (opts.digit) pools.add(strip(DIGIT))
    if (opts.symbol) pools.add(strip(SYMBOL))
    val usable = pools.filter { it.isNotEmpty() }
    if (usable.isEmpty()) return ""
    val all = usable.joinToString("")
    val size = opts.length.coerceIn(4, 64)
    val chars = mutableListOf<Char>()
    // 先每类各取一个,保证勾选的字符集都出现;再补齐剩余位数并打乱
    usable.forEach { pool -> chars.add(pool[randInt(pool.length)]) }
    while (chars.size < size) chars.add(all[randInt(all.length)])
    for (i in chars.size - 1 downTo 1) {
        val j = randInt(i + 1)
        val tmp = chars[i]
        chars[i] = chars[j]
        chars[j] = tmp
    }
    return chars.joinToString("")
}

data class PasswordStrength(
    val score: Int,
    val labelKey: String,
    val hints: List<String>,
)

private fun isSequential(pwd: String): Boolean {
    if (pwd.length < 6) return false
    val codes = pwd.map { it.code }
    val up = codes.withIndex().all { (i, c) -> i == 0 || c - codes[i - 1] == 1 }
    val down = codes.withIndex().all { (i, c) -> i == 0 || codes[i - 1] - c == 1 }
    return up || down
}

/** 密码强度评估:score 0~4,labelKey ∈ empty/veryWeak/weak/fair/good/strong,hints ∈ common/longer/mix */
fun passwordStrength(pw: String): PasswordStrength {
    val hints = mutableListOf<String>()
    if (pw.isEmpty()) return PasswordStrength(0, "empty", hints)
    val lower = pw.lowercase()
    if (pw.length < 6 || COMMON.any { lower.contains(it) }) {
        hints.add("common")
        return PasswordStrength(0, "veryWeak", hints)
    }
    var score = 0
    if (pw.length >= 8) score += 1
    if (pw.length >= 12) score += 1
    if (pw.length >= 16) score += 1
    val kinds = listOf(
        Regex("[a-z]"),
        Regex("[A-Z]"),
        Regex("\\d"),
        Regex("[^a-zA-Z\\d]"),
    ).count { it.containsMatchIn(pw) }
    if (kinds >= 2) score += 1
    if (kinds >= 3) score += 1
    // 单一字符重复(如 aaaaaaaa)与连续序列(如 12345678)明显偏弱,降一档
    val allSame = pw.length > 1 && pw.all { it == pw[0] }
    if (allSame || isSequential(pw)) score -= 1
    score = score.coerceIn(0, 4)
    if (pw.length < 12) hints.add("longer")
    if (kinds < 3) hints.add("mix")
    val labelKey = listOf("veryWeak", "weak", "fair", "good", "strong")[score]
    return PasswordStrength(score, labelKey, hints)
}
