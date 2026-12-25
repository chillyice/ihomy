package top.ihomy.app.nativeclient.features.tools

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.floor

// ---------- 老黄历纯逻辑(1:1 移植 frontend/src/utils/tools/almanac.js) ----------

internal object AlmanacLogic {
    const val MIN_DATE = "1900-01-01"
    const val MAX_DATE = "2100-12-31"

    private val STEMS = listOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    private val BRANCHES = listOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
    private val ZODIAC = listOf("鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪")
    private val LUNAR_MONTH_TEXT = listOf("", "正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月")
    private val LUNAR_DAY_DIGITS = listOf("", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十")

    private val SOLAR_TERMS = listOf(
        "小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨", "立夏", "小满", "芒种", "夏至",
        "小暑", "大暑", "立秋", "处暑", "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至",
    )
    private val TERM_INFO = listOf(
        0, 21208, 42467, 63836, 85337, 107014, 128867, 150921, 173149, 195551, 218072, 240693,
        263343, 285989, 308563, 331033, 353350, 375494, 397447, 419210, 440795, 462224, 483532, 504758,
    )

    private val JIANCHU = listOf("建", "除", "满", "平", "定", "执", "破", "危", "成", "收", "开", "闭")
    private val JIANCHU_YIJI = listOf(
        Pair(listOf("出行", "上任", "会友", "上书", "见工"), listOf("动土", "开仓", "嫁娶", "安葬")),
        Pair(listOf("除服", "疗病", "出行", "拆卸", "入宅"), listOf("求官", "上任", "开张", "搬家", "探病")),
        Pair(listOf("祈福", "祭祀", "结亲", "开市", "交易"), listOf("服药", "求医", "栽种", "动土", "迁移")),
        Pair(listOf("祭祀", "嫁娶", "修造", "动土", "涂泥"), listOf("祈福", "求嗣", "赴任", "开市", "安葬")),
        Pair(
            listOf("祭祀", "祈福", "嫁娶", "造屋", "装修", "修路", "开市", "入学", "上任", "入宅"),
            listOf("诉讼", "出行", "交涉"),
        ),
        Pair(listOf("祈福", "祭祀", "求子", "结婚", "立约"), listOf("搬家", "远行")),
        Pair(listOf("破屋", "坏垣", "求医", "治病"), listOf("嫁娶", "开市", "交易", "安葬", "出行")),
        Pair(listOf("祭祀", "祈福", "安床", "拆卸", "破土"), listOf("登山", "乘船", "出行", "嫁娶", "造葬", "迁徙")),
        Pair(
            listOf("结婚", "开市", "修造", "动土", "安床", "破土", "安葬", "搬迁", "交易", "求财", "出行", "立契", "竖柱", "栽种", "牧养"),
            listOf("诉讼"),
        ),
        Pair(listOf("祭祀", "求财", "签约", "嫁娶", "订盟"), listOf("开市", "安床", "安葬", "入宅", "破土")),
        Pair(
            listOf("疗病", "结婚", "交易", "入仓", "求职", "祭祀", "祈福", "开市", "出行", "求财", "手术", "修造"),
            listOf("安葬"),
        ),
        Pair(listOf("祭祀", "交易", "收敛", "埋穴", "造葬", "填坑", "补垣"), listOf("开市", "出行", "求医", "手术", "嫁娶")),
    )

    private val DAY_GODS = listOf("青龙", "明堂", "天刑", "朱雀", "金匮", "天德", "白虎", "玉堂", "天牢", "玄武", "司命", "勾陈")
    private val AUSPICIOUS_GOD_INDEXES = listOf(0, 1, 4, 5, 7, 10)

    private val NAYIN = listOf(
        "海中金", "炉中火", "大林木", "路旁土", "剑锋金", "山头火", "涧下水", "城头土", "白蜡金", "杨柳木",
        "泉中水", "屋上土", "霹雳火", "松柏木", "长流水", "沙中金", "山下火", "平地木", "壁上土", "金箔金",
        "覆灯火", "天河水", "大驿土", "钗钏金", "桑柘木", "大溪水", "沙中土", "天上火", "石榴木", "大海水",
    )

    private val PENGZU_STEM = listOf(
        "甲不开仓财物耗散", "乙不栽植千株不长", "丙不修灶必见灾殃", "丁不剃头头必生疮", "戊不受田田主不祥",
        "己不破券二比并亡", "庚不经络织机虚张", "辛不合酱主人不尝", "壬不汲水更难提防", "癸不词讼理弱敌强",
    )
    private val PENGZU_BRANCH = listOf(
        "子不问卜自惹祸殃", "丑不冠带主不还乡", "寅不祭祀神鬼不尝", "卯不穿井水泉不香", "辰不哭泣必主重丧", "巳不远行财物伏藏",
        "午不苫盖屋主更张", "未不服药毒气入肠", "申不安床鬼祟入房", "酉不会客醉坐颠狂", "戌不吃犬作怪上床", "亥不嫁娶不利新郎",
    )

    data class HourSeed(val branch: String, val label: String, val range: String)

    private val HOURS = listOf(
        HourSeed("子", "子时", "23:00-01:00"),
        HourSeed("丑", "丑时", "01:00-03:00"),
        HourSeed("寅", "寅时", "03:00-05:00"),
        HourSeed("卯", "卯时", "05:00-07:00"),
        HourSeed("辰", "辰时", "07:00-09:00"),
        HourSeed("巳", "巳时", "09:00-11:00"),
        HourSeed("午", "午时", "11:00-13:00"),
        HourSeed("未", "未时", "13:00-15:00"),
        HourSeed("申", "申时", "15:00-17:00"),
        HourSeed("酉", "酉时", "17:00-19:00"),
        HourSeed("戌", "戌时", "19:00-21:00"),
        HourSeed("亥", "亥时", "21:00-23:00"),
    )

    private val LUNAR_FESTIVALS = mapOf(
        "1-1" to "春节", "1-15" to "元宵节", "2-2" to "龙抬头", "5-5" to "端午节", "7-7" to "七夕",
        "7-15" to "中元节", "8-15" to "中秋节", "9-9" to "重阳节", "12-8" to "腊八节", "12-23" to "小年",
    )
    private val SOLAR_FESTIVALS = mapOf(
        "1-1" to "元旦", "2-14" to "情人节", "3-8" to "妇女节", "3-12" to "植树节", "4-1" to "愚人节",
        "5-1" to "劳动节", "5-4" to "青年节", "6-1" to "儿童节", "7-1" to "建党节", "8-1" to "建军节",
        "9-10" to "教师节", "10-1" to "国庆节", "12-24" to "平安夜", "12-25" to "圣诞节",
    )
    private val WEEKDAY_FESTIVALS = listOf(
        Triple(5, 0, "母亲节"),
        Triple(6, 0, "父亲节"),
        Triple(11, 4, "感恩节"),
    )

    // 1900-2099 农历编码表(与 Hutool LunarInfo 一致),补 2100 年以覆盖 Web 的 2100-12-31 上限
    private val LUNAR_CODE = longArrayOf(
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
        0x06566, 0x0d4a0, 0x0ea50, 0x16a95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
        0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
        0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
        0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
        0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0,
        0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
        0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
        0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
        0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
        0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
        0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
        0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
        0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
        0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d160,
        0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a2d0, 0x0d150, 0x0f252,
        0x0d520,
    )

    data class Lunar(
        val year: Int,
        val yearGanZhi: String,
        val month: Int,
        val day: Int,
        val leap: Boolean,
        val monthText: String,
        val dayText: String,
        val text: String,
        val fullText: String,
        val zodiac: String,
    )

    data class SolarTerm(val name: String, val year: Int, val month: Int, val day: Int, val num: Int, val date: String)
    data class Hour(val branch: String, val label: String, val range: String, val ganZhi: String, val god: String, val lucky: Boolean)

    data class Almanac(
        val date: String,
        val year: Int,
        val month: Int,
        val day: Int,
        val weekday: Int,
        val lunar: Lunar,
        val yearPillar: String,
        val monthPillar: String,
        val dayPillar: String,
        val pillarsText: String,
        val jianchu: String,
        val dayGod: String,
        val auspicious: Boolean,
        val yi: List<String>,
        val ji: List<String>,
        val chongZodiac: String,
        val chongBranch: String,
        val sha: String,
        val nayin: String,
        val pengzu: List<String>,
        val term: String,
        val festivals: List<String>,
        val nextTermName: String,
        val nextTermDate: String,
        val hours: List<Hour>,
    )

    private fun mod(n: Int, base: Int): Int = ((n % base) + base) % base
    private fun pad2(n: Int): String = n.toString().padStart(2, '0')
    private fun ymd(y: Int, m: Int, d: Int): String = "${y.toString().padStart(4, '0')}-${pad2(m)}-${pad2(d)}"

    fun parseYmd(raw: String): Triple<Int, Int, Int>? {
        val match = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(raw.trim()) ?: return null
        val y = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues[2].toIntOrNull() ?: return null
        val d = match.groupValues[3].toIntOrNull() ?: return null
        return runCatching {
            val date = LocalDate.of(y, m, d)
            Triple(date.year, date.monthValue, date.dayOfMonth)
        }.getOrNull()
    }

    fun todayDate(): String {
        val now = LocalDate.now()
        return ymd(now.year, now.monthValue, now.dayOfMonth)
    }

    fun clampDate(date: String): String {
        if (date < MIN_DATE) return MIN_DATE
        if (date > MAX_DATE) return MAX_DATE
        return date
    }

    fun shiftDate(date: String, days: Long): String {
        val parts = parseYmd(date) ?: return MIN_DATE
        val next = LocalDate.of(parts.first, parts.second, parts.third).plusDays(days)
        return ymd(next.year, next.monthValue, next.dayOfMonth)
    }

    fun weekdayText(weekday: Int): String {
        val names = listOf("日", "一", "二", "三", "四", "五", "六")
        return "星期" + names[mod(weekday, 7)]
    }

    private fun code(year: Int): Long {
        val index = (year - 1900).coerceIn(0, LUNAR_CODE.size - 1)
        return LUNAR_CODE[index]
    }

    private fun leapMonth(year: Int): Int = (code(year) and 0xFL).toInt()
    private fun leapDays(year: Int): Int {
        if (leapMonth(year) == 0) return 0
        return if ((code(year) and 0x10000L) != 0L) 30 else 29
    }
    private fun monthDays(year: Int, month: Int): Int = if ((code(year) and (0x10000L shr month)) == 0L) 29 else 30
    private fun yearDays(year: Int): Int {
        var sum = 348
        var bit = 0x8000
        while (bit > 0x8) {
            if ((code(year) and bit.toLong()) != 0L) sum += 1
            bit = bit shr 1
        }
        return sum + leapDays(year)
    }

    private fun lunarOf(y: Int, m: Int, d: Int): Lunar {
        val baseEpoch = LocalDate.of(1900, 1, 31).toEpochDay()
        var offset = LocalDate.of(y, m, d).toEpochDay() - baseEpoch
        var lunarYear = 1900
        while (lunarYear < 2100) {
            val days = yearDays(lunarYear)
            if (offset < days) break
            offset -= days
            lunarYear++
        }
        val leapMonthValue = leapMonth(lunarYear)
        var lunarMonth = 1
        var isLeap = false
        var lunarDay = 1
        var month = 1
        while (month <= 12) {
            val normalDays = monthDays(lunarYear, month)
            if (offset < normalDays) {
                lunarMonth = month
                isLeap = false
                lunarDay = offset.toInt() + 1
                break
            }
            offset -= normalDays
            if (leapMonthValue == month) {
                val lDays = leapDays(lunarYear)
                if (offset < lDays) {
                    lunarMonth = month
                    isLeap = true
                    lunarDay = offset.toInt() + 1
                    break
                }
                offset -= lDays
            }
            month++
        }
        val cycle = mod(lunarYear - 4, 60)
        val yearGanZhi = STEMS[cycle % 10] + BRANCHES[cycle % 12]
        val monthText = (if (isLeap) "闰" else "") + LUNAR_MONTH_TEXT.getOrElse(lunarMonth) { "" }
        val dayText = lunarDayText(lunarDay)
        return Lunar(
            year = lunarYear,
            yearGanZhi = yearGanZhi,
            month = lunarMonth,
            day = lunarDay,
            leap = isLeap,
            monthText = monthText,
            dayText = dayText,
            text = monthText + dayText,
            fullText = yearGanZhi + "年" + monthText + dayText,
            zodiac = ZODIAC[mod(BRANCHES.indexOf(yearGanZhi.takeLast(1)), 12)],
        )
    }

    private fun lunarDayText(day: Int): String = when {
        day <= 10 -> "初" + LUNAR_DAY_DIGITS[day.coerceIn(0, 10)]
        day < 20 -> "十" + LUNAR_DAY_DIGITS[(day - 10).coerceIn(0, 10)]
        day == 20 -> "二十"
        day < 30 -> "廿" + LUNAR_DAY_DIGITS[(day - 20).coerceIn(0, 10)]
        else -> "三十"
    }

    private const val TERM_EPOCH_MILLIS = -2208549300000.0

    fun solarTermDate(year: Int, index: Int): SolarTerm {
        val ms = 31556925974.7 * (year - 1900) + TERM_INFO[index] * 60000.0 + TERM_EPOCH_MILLIS
        val instant = java.time.Instant.ofEpochMilli(floor(ms).toLong())
        val dt = instant.atOffset(ZoneOffset.UTC)
        val month = index / 2 + 1
        val day = dt.dayOfMonth
        return SolarTerm(
            name = SOLAR_TERMS[index],
            year = year,
            month = month,
            day = day,
            num = year * 10000 + month * 100 + day,
            date = ymd(year, month, day),
        )
    }

    private fun dayCycleIndex(y: Int, m: Int, d: Int): Int {
        val epochDay = LocalDate.of(y, m, d).toEpochDay()
        return mod((epochDay + 2440588L + 49L).toInt(), 60)
    }

    private fun solarMonthOf(y: Int, m: Int, d: Int): Pair<SolarTerm, Int> {
        val num = y * 10000 + m * 100 + d
        var best: SolarTerm? = null
        var bestBranch = 0
        for (year in listOf(y - 1, y)) {
            var i = 0
            while (i < 24) {
                val term = solarTermDate(year, i)
                if (term.num <= num && (best == null || term.num > best.num)) {
                    best = term
                    bestBranch = (i / 2 + 1) % 12
                }
                i += 2
            }
        }
        return (best ?: solarTermDate(y, 22)) to bestBranch
    }

    private fun buildHours(dayStem: Int, dayBranch: Int): List<Hour> {
        val godStart = mod((dayBranch - 2) * 2, 12)
        return HOURS.mapIndexed { index, hour ->
            val stem = ((dayStem % 5) * 2 + index) % 10
            val godIndex = mod(index - godStart, 12)
            Hour(
                branch = hour.branch,
                label = hour.label,
                range = hour.range,
                ganZhi = STEMS[stem] + BRANCHES[index],
                god = DAY_GODS[godIndex],
                lucky = AUSPICIOUS_GOD_INDEXES.contains(godIndex),
            )
        }
    }

    fun buildAlmanac(dateStr: String): Almanac? {
        val parts = parseYmd(dateStr) ?: return null
        val y = parts.first
        val m = parts.second
        val d = parts.third
        if (dateStr < MIN_DATE || dateStr > MAX_DATE) return null
        val date = ymd(y, m, d)
        val num = y * 10000 + m * 100 + d
        val lunar = lunarOf(y, m, d)
        val (_, monthBranch) = solarMonthOf(y, m, d)

        val lichun = solarTermDate(y, 2)
        val pillarYear = if (num >= lichun.num) y else y - 1
        val yearCycle = mod(pillarYear - 4, 60)
        val yearPillar = STEMS[yearCycle % 10] + BRANCHES[yearCycle % 12]
        val yearStem = yearCycle % 10
        val monthOrder = mod(monthBranch - 2, 12)
        val monthStem = ((yearStem % 5) * 2 + monthOrder + 2) % 10
        val monthPillar = STEMS[monthStem] + BRANCHES[monthBranch]

        val dayCycle = dayCycleIndex(y, m, d)
        val dayStem = dayCycle % 10
        val dayBranch = dayCycle % 12
        val dayPillar = STEMS[dayStem] + BRANCHES[dayBranch]

        val jianchuIndex = mod(dayBranch - monthBranch, 12)
        val jianchu = JIANCHU[jianchuIndex]
        val yiJi = JIANCHU_YIJI[jianchuIndex]

        val godStart = mod((monthBranch - 2) * 2, 12)
        val godIndex = mod(dayBranch - godStart, 12)
        val god = DAY_GODS[godIndex]
        val auspicious = AUSPICIOUS_GOD_INDEXES.contains(godIndex)

        val chongBranch = (dayBranch + 6) % 12
        val sha = when (dayBranch) {
            8, 0, 4 -> "南"
            2, 6, 10 -> "北"
            5, 9, 1 -> "东"
            else -> "西"
        }

        var term = ""
        var nextTerm: SolarTerm? = null
        for (year in listOf(y, y + 1)) {
            for (i in 0 until 24) {
                val item = solarTermDate(year, i)
                if (item.num == num) term = item.name
                if (item.num > num && nextTerm == null) nextTerm = item
            }
        }

        val festivals = mutableListOf<String>()
        val nextParts = parseYmd(shiftDate(date, 1)) ?: parts
        val nextLunar = lunarOf(nextParts.first, nextParts.second, nextParts.third)
        if (nextLunar.month == 1 && nextLunar.day == 1 && !nextLunar.leap) festivals.add("除夕")
        if (!lunar.leap) {
            LUNAR_FESTIVALS["${lunar.month}-${lunar.day}"]?.let { festivals.add(it) }
        }
        SOLAR_FESTIVALS["$m-$d"]?.let { festivals.add(it) }
        val weekday = mod(LocalDate.of(y, m, d).dayOfWeek.value, 7)
        val nthWeekday = (d - 1) / 7 + 1
        for ((fm, fw, name) in WEEKDAY_FESTIVALS) {
            val expectedNth = when (name) {
                "母亲节" -> 2
                "父亲节" -> 3
                else -> 4
            }
            if (fm == m && fw == weekday && expectedNth == nthWeekday) festivals.add(name)
        }

        return Almanac(
            date = date,
            year = y,
            month = m,
            day = d,
            weekday = weekday,
            lunar = lunar,
            yearPillar = yearPillar,
            monthPillar = monthPillar,
            dayPillar = dayPillar,
            pillarsText = "${yearPillar}年 ${monthPillar}月 ${dayPillar}日",
            jianchu = jianchu,
            dayGod = god,
            auspicious = auspicious,
            yi = yiJi.first,
            ji = yiJi.second,
            chongZodiac = ZODIAC[chongBranch],
            chongBranch = BRANCHES[chongBranch],
            sha = sha,
            nayin = NAYIN[dayCycle / 2],
            pengzu = listOf(PENGZU_STEM[dayStem], PENGZU_BRANCH[dayBranch]),
            term = term,
            festivals = festivals,
            nextTermName = nextTerm?.name.orEmpty(),
            nextTermDate = nextTerm?.date.orEmpty(),
            hours = buildHours(dayStem, dayBranch),
        )
    }
}

// ---------- 页面(移植 frontend/src/views/tools/Almanac.vue) ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlmanacScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val today = remember { AlmanacLogic.todayDate() }
    var dateStr by remember { mutableStateOf(today) }
    val almanac = remember(dateStr) { AlmanacLogic.buildAlmanac(dateStr) }

    fun openPicker() {
        val parts = AlmanacLogic.parseYmd(dateStr) ?: return
        val dialog = DatePickerDialog(
            context,
            { _, year, month, day ->
                dateStr = AlmanacLogic.clampDate(
                    "%04d-%02d-%02d".format(year, month + 1, day),
                )
            },
            parts.first,
            parts.second - 1,
            parts.third,
        )
        val zone = ZoneId.systemDefault()
        runCatching {
            dialog.datePicker.minDate = LocalDate.of(1900, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            dialog.datePicker.maxDate = LocalDate.of(2100, 12, 31).atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli()
        }
        dialog.setTitle("选择日期")
        dialog.show()
    }

    EpScaffold(
        title = "老黄历",
        subtitle = "农历、干支、宜忌、冲煞与时辰吉凶，离线可查的传统黄历",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/almanac",
    ) {
        WebToolbar {
            ToolbarLeft {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .epClickable {
                            dateStr = AlmanacLogic.clampDate(AlmanacLogic.shiftDate(dateStr, -1))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(EpGlyph.ArrowLeft, palette.text, size = 15.dp)
                }
                Row(
                    modifier = Modifier
                        .width(150.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (palette.isDark) Color.White.copy(alpha = 0.04f) else Color(0xFFFDFBF8))
                        .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                        .epClickable { openPicker() }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(dateStr, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    ToolGlyphIcon(ToolGlyph.Calendar, palette.text2, size = 15.dp)
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .epClickable {
                            dateStr = AlmanacLogic.clampDate(AlmanacLogic.shiftDate(dateStr, 1))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(EpGlyph.ArrowRight, palette.text, size = 15.dp)
                }
                EpButton(
                    text = "回到今天",
                    onClick = { dateStr = today },
                    enabled = dateStr != today,
                    small = true,
                )
            }
            ToolbarRight {
                Text("纯本地推算，不联网", color = palette.text2, fontSize = 12.sp)
                EpTabletToolbarActions(
                    title = "老黄历",
                    webPath = "/tools/almanac",
                    onOpenWeb = onOpenWeb,
                    onRefresh = null,
                )
            }
        }

        if (almanac == null) {
            EpCard {
                Text("日期超出支持范围", color = palette.text3, fontSize = 14.sp)
            }
            return@EpScaffold
        }

        // 顶部主卡
        EpCard(modifier = Modifier.padding(bottom = 16.dp), padding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = 0.10f), Color.Transparent),
                            center = Offset(0f, 0f),
                            radius = 900f,
                        ),
                    )
                    .padding(horizontal = 22.dp, vertical = 20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "${almanac.year}年${almanac.month}月${almanac.day}日",
                                color = palette.text,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp,
                                lineHeight = 34.sp,
                            )
                            Text(
                                text = AlmanacLogic.weekdayText(almanac.weekday),
                                color = palette.text2,
                                fontSize = 13.sp,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("农历", color = palette.text2, fontSize = 12.sp)
                            Text(
                                text = almanac.lunar.fullText,
                                color = palette.text,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp,
                                lineHeight = 26.sp,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("生肖", color = palette.text2, fontSize = 13.sp)
                                Text(almanac.lunar.zodiac, color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (almanac.auspicious) {
                            EpTag("黄道吉日", kind = EpTagKind.Success)
                        } else {
                            EpTag("黑道日", kind = EpTagKind.Danger)
                        }
                        if (almanac.term.isNotEmpty()) {
                            EpTag("节气 · ${almanac.term}", kind = EpTagKind.Warning)
                        }
                        almanac.festivals.forEach { festival ->
                            EpTag("节日 · $festival", kind = EpTagKind.Info)
                        }
                        if (almanac.nextTermName.isNotEmpty()) {
                            Text(
                                text = "下一节气：${almanac.nextTermName}（${almanac.nextTermDate}）",
                                color = palette.text2,
                                fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("四柱干支", color = palette.text2, fontSize = 12.sp)
                            Text(
                                text = almanac.pillarsText,
                                color = palette.text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp,
                            )
                        }
                    }
                }
            }
        }

        // 宜 / 忌
        YijiGrid(almanac = almanac)

        // 建除 / 值神 / 冲煞 / 纳音
        AlmanacTiles(almanac = almanac)

        // 彭祖百忌
        EpCard(
            modifier = Modifier.padding(bottom = 20.dp),
            padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Text(
                text = "彭祖百忌",
                color = palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(bottom = 2.dp),
            )
            almanac.pengzu.forEach { line ->
                Text(
                    text = line,
                    color = palette.text,
                    fontSize = 14.sp,
                    lineHeight = 24.sp,
                    letterSpacing = 0.5.sp,
                )
            }
        }

        // 十二时辰吉凶
        Column(modifier = Modifier.padding(bottom = 16.dp)) {
            SectionLabel("十二时辰吉凶")
            AlmanacHours(hours = almanac.hours)
        }

        Text(
            text = "农历取自浏览器内置历法，干支与宜忌据传统历法推算，仅供传统文化参考。",
            color = palette.text3,
            fontSize = 12.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YijiGrid(almanac: AlmanacLogic.Almanac) {
    val palette = LocalPalette.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        val columns = if (maxWidth > 640.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val panes = listOf(
                Triple("宜", almanac.yi, palette.green),
                Triple("忌", almanac.ji, palette.danger),
            )
            panes.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    rowItems.forEach { (title, items, color) ->
                        EpCard(
                            modifier = Modifier.weight(1f),
                            padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(color),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = title,
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                FlowRow(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items.forEach { item ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(palette.bg2)
                                                .padding(horizontal = 9.dp, vertical = 2.dp),
                                        ) {
                                            Text(item, color = palette.text, fontSize = 13.sp, lineHeight = 21.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class AlmanacTileData(val label: String, val value: String, val sub: String = "", val subGood: Boolean = true)

@Composable
private fun AlmanacTiles(almanac: AlmanacLogic.Almanac) {
    val palette = LocalPalette.current
    val tiles = listOf(
        AlmanacTileData("建除", almanac.jianchu),
        AlmanacTileData("值神", almanac.dayGod, if (almanac.auspicious) "黄道" else "黑道", almanac.auspicious),
        AlmanacTileData("冲煞", "冲${almanac.chongZodiac}（${almanac.chongBranch}）", "煞${almanac.sha}"),
        AlmanacTileData("纳音", almanac.nayin),
    )
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        val columns = if (maxWidth > 900.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            tiles.chunked(columns).forEach { rowItems ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowItems.forEach { tile ->
                        EpCard(
                            modifier = Modifier.weight(1f),
                            padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(tile.label, color = palette.text2, fontSize = 12.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = tile.value,
                                color = palette.text,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 24.sp,
                            )
                            if (tile.sub.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                val pillColor = if (tile.subGood) palette.green else palette.danger
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(pillColor.copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(tile.sub, color = pillColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AlmanacHours(hours: List<AlmanacLogic.Hour>) {
    val palette = LocalPalette.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth > 900.dp -> 6
            maxWidth > 640.dp -> 4
            else -> 3
        }
        val compactHours = maxWidth <= 640.dp
        val spacing = if (compactHours) 8.dp else 10.dp
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            hours.chunked(columns).forEach { rowHours ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    rowHours.forEach { hour ->
                        val accent = if (hour.lucky) palette.green else palette.danger.copy(alpha = 0.65f)
                        val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(IntrinsicSize.Min)
                                .clip(shape)
                                .background(palette.card, shape)
                                .border(1.dp, palette.border, shape),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(accent),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(
                                        horizontal = if (compactHours) 10.dp else 12.dp,
                                        vertical = if (compactHours) 8.dp else 10.dp,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(hour.label, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accent.copy(alpha = 0.14f))
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = if (hour.lucky) "吉" else "凶",
                                            color = accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                Text(hour.ganZhi, color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
                                Text(hour.range, color = palette.text2, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Text(hour.god, color = palette.text2, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    repeat(columns - rowHours.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
