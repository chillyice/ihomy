package top.ihomy.app.nativeclient.features.tools

import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// ---------- 世界时间纯逻辑(移植 frontend/src/utils/tools/worldTime.js) ----------

internal object WorldTimeLogic {
    val REGIONS = listOf("asia", "europe", "americas", "oceania", "africa")

    val REGION_LABELS = mapOf(
        "asia" to "亚洲",
        "europe" to "欧洲",
        "americas" to "美洲",
        "oceania" to "大洋洲",
        "africa" to "非洲",
    )

    data class City(val id: String, val name: String, val zone: String, val region: String)

    val CITIES = listOf(
        City("beijing", "北京", "Asia/Shanghai", "asia"),
        City("hongkong", "香港", "Asia/Hong_Kong", "asia"),
        City("taipei", "台北", "Asia/Taipei", "asia"),
        City("tokyo", "东京", "Asia/Tokyo", "asia"),
        City("seoul", "首尔", "Asia/Seoul", "asia"),
        City("singapore", "新加坡", "Asia/Singapore", "asia"),
        City("bangkok", "曼谷", "Asia/Bangkok", "asia"),
        City("newdelhi", "新德里", "Asia/Kolkata", "asia"),
        City("dubai", "迪拜", "Asia/Dubai", "asia"),
        City("london", "伦敦", "Europe/London", "europe"),
        City("paris", "巴黎", "Europe/Paris", "europe"),
        City("berlin", "柏林", "Europe/Berlin", "europe"),
        City("rome", "罗马", "Europe/Rome", "europe"),
        City("madrid", "马德里", "Europe/Madrid", "europe"),
        City("moscow", "莫斯科", "Europe/Moscow", "europe"),
        City("istanbul", "伊斯坦布尔", "Europe/Istanbul", "europe"),
        City("reykjavik", "雷克雅未克", "Atlantic/Reykjavik", "europe"),
        City("newYork", "纽约", "America/New_York", "americas"),
        City("chicago", "芝加哥", "America/Chicago", "americas"),
        City("losAngeles", "洛杉矶", "America/Los_Angeles", "americas"),
        City("toronto", "多伦多", "America/Toronto", "americas"),
        City("vancouver", "温哥华", "America/Vancouver", "americas"),
        City("mexicoCity", "墨西哥城", "America/Mexico_City", "americas"),
        City("saoPaulo", "圣保罗", "America/Sao_Paulo", "americas"),
        City("buenosAires", "布宜诺斯艾利斯", "America/Argentina/Buenos_Aires", "americas"),
        City("sydney", "悉尼", "Australia/Sydney", "oceania"),
        City("melbourne", "墨尔本", "Australia/Melbourne", "oceania"),
        City("perth", "珀斯", "Australia/Perth", "oceania"),
        City("auckland", "奥克兰", "Pacific/Auckland", "oceania"),
        City("cairo", "开罗", "Africa/Cairo", "africa"),
        City("johannesburg", "约翰内斯堡", "Africa/Johannesburg", "africa"),
        City("nairobi", "内罗毕", "Africa/Nairobi", "africa"),
        City("lagos", "拉各斯", "Africa/Lagos", "africa"),
    )

    data class ZoneTime(
        val zone: String,
        val date: String,
        val time: String,
        val weekday: String,
        val offsetMinutes: Int,
        val offset: String,
        val dayDiff: Int,
    )

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun localTimeZone(): String = runCatching { ZoneId.systemDefault().id }.getOrElse { "UTC" }

    fun formatOffset(minutes: Int): String {
        if (minutes == 0) return "UTC"
        val sign = if (minutes > 0) "+" else "-"
        val abs = kotlin.math.abs(minutes)
        val hh = (abs / 60).toString().padStart(2, '0')
        val mm = (abs % 60).toString().padStart(2, '0')
        return "UTC$sign$hh:$mm"
    }

    fun formatZoneTime(ms: Long, timeZone: String, referenceZone: String): ZoneTime {
        val zone = runCatching { ZoneId.of(timeZone) }.getOrElse { ZoneId.of("UTC") }
        val reference = runCatching { ZoneId.of(referenceZone) }.getOrElse { ZoneId.of("UTC") }
        val instant = Instant.ofEpochMilli(ms)
        val zdt = ZonedDateTime.ofInstant(instant, zone)
        val offsetMinutes = zdt.offset.totalSeconds / 60
        val zoneDate = zdt.toLocalDate()
        val refDate = LocalDate.ofInstant(instant, reference)
        val dayDiff = ChronoUnit.DAYS.between(refDate, zoneDate).toInt()
        val weekday = "星期" + listOf("一", "二", "三", "四", "五", "六", "日")[zdt.dayOfWeek.value - 1]
        return ZoneTime(
            zone = timeZone,
            date = zdt.format(dateFormatter),
            time = zdt.format(timeFormatter),
            weekday = weekday,
            offsetMinutes = offsetMinutes,
            offset = formatOffset(offsetMinutes),
            dayDiff = dayDiff,
        )
    }

    fun dayText(diff: Int): String = when {
        diff == 1 -> "明天"
        diff == -1 -> "昨天"
        diff > 0 -> "快 $diff 天"
        else -> "慢 ${-diff} 天"
    }
}

// ---------- 页面(移植 frontend/src/views/tools/WorldTime.vue) ----------

@Composable
fun WorldTimeScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val localZone = remember { WorldTimeLogic.localTimeZone() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    val localTime = remember(now, localZone) {
        WorldTimeLogic.formatZoneTime(now, localZone, localZone)
    }
    val keyword = query.trim().lowercase()
    val groups = remember(now, localZone, keyword) {
        WorldTimeLogic.REGIONS.mapNotNull { region ->
            val label = WorldTimeLogic.REGION_LABELS[region].orEmpty()
            val cities = WorldTimeLogic.CITIES
                .filter { it.region == region }
                .filter { city ->
                    keyword.isEmpty() ||
                        city.name.lowercase().contains(keyword) ||
                        city.zone.lowercase().contains(keyword) ||
                        label.lowercase().contains(keyword)
                }
                .map { city ->
                    city to WorldTimeLogic.formatZoneTime(now, city.zone, localZone)
                }
            if (cities.isEmpty()) null else Triple(region, label, cities)
        }
    }

    EpScaffold(
        title = "世界时间",
        subtitle = "全球主要城市与地区的当前时间、日期与 UTC 偏移",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/world-time",
    ) {
        WebToolbar {
            ToolbarLeft {
                EpInput(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.width(220.dp),
                    placeholder = "搜索城市、地区或时区",
                    clearable = true,
                    minHeight = 32.dp,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                )
            }
            ToolbarRight {
                Text("按本机时钟与系统时区计算", color = palette.text2, fontSize = 12.sp)
                EpTabletToolbarActions(
                    title = "世界时间",
                    webPath = "/tools/world-time",
                    onOpenWeb = onOpenWeb,
                    onRefresh = null,
                )
            }
        }

        EpCard(
            modifier = Modifier.padding(bottom = 18.dp),
            padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionLabel("本地时间")
                Text(
                    text = "${localTime.zone} · ${localTime.offset}",
                    color = palette.text2,
                    fontSize = 12.sp,
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(top = 10.dp),
            ) {
                Text(
                    text = localTime.time,
                    color = palette.text,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    lineHeight = 38.sp,
                )
                Text(
                    text = "${localTime.date} ${localTime.weekday}",
                    color = palette.text2,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }

        if (groups.isEmpty()) {
            EpCard(padding = PaddingValues(horizontal = 16.dp, vertical = 28.dp)) {
                Text(
                    text = "没有匹配的城市",
                    color = palette.text2,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val compact = maxWidth <= 640.dp
                Column {
                    groups.forEachIndexed { index, (_, label, cities) ->
                        Column(modifier = if (index == 0) Modifier else Modifier.padding(top = 20.dp)) {
                            SectionLabel(label)
                            EpAdaptiveGrid(
                                items = cities,
                                minCellWidth = if (compact) 160.dp else 210.dp,
                                spacing = 12.dp,
                            ) { (city, time) ->
                                WorldCityCard(city = city, time = time, isLocal = city.zone == localZone)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldCityCard(
    city: WorldTimeLogic.City,
    time: WorldTimeLogic.ZoneTime,
    isLocal: Boolean,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (palette.isWarm) 16.dp else 10.dp)
    EpCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isLocal) Modifier.border(1.dp, palette.accent, shape) else Modifier),
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = city.name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.bg2)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(time.offset, color = palette.text2, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = time.time,
            color = palette.text,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 28.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${time.date} ${time.weekday}",
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            if (time.dayDiff != 0) {
                val next = time.dayDiff > 0
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (next) palette.brand.copy(alpha = 0.14f) else palette.brand.copy(alpha = 0.08f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = WorldTimeLogic.dayText(time.dayDiff),
                        color = if (next) palette.accent else palette.warning,
                        fontSize = 11.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(city.zone, color = palette.text2, fontSize = 11.sp)
            if (isLocal) {
                Text(
                    text = "本机",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
