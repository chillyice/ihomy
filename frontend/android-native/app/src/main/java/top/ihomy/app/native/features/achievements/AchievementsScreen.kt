package top.ihomy.app.nativeclient.features.achievements

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpAdaptiveGrid
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpProgressBar
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTabs
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.models.AchievementItem
import top.ihomy.app.nativeclient.core.models.AchievementOverview
import top.ihomy.app.nativeclient.core.models.AchievementSummary
import kotlin.math.max

private val LEVEL_THRESHOLDS = listOf(0, 100, 250, 450, 650, 800)

private val LEVEL_NAMES = mapOf(
    1 to "初见",
    2 to "常客",
    3 to "熟手",
    4 to "老友",
    5 to "达人",
    6 to "传奇",
)

private val CATEGORY_ORDER = listOf("CHECKIN", "POINTS", "CONTENT", "TASK", "GAME")

private val CATEGORY_NAMES = mapOf(
    "CHECKIN" to "签到",
    "POINTS" to "积分",
    "CONTENT" to "内容",
    "TASK" to "任务",
    "GAME" to "游戏",
)

private val CATALOG: Map<String, Pair<String, String>> = mapOf(
    "checkin_first" to ("初次打卡" to "完成第一次签到"),
    "checkin_week" to ("七日之约" to "连续签到 7 天"),
    "checkin_month" to ("月度坚持" to "连续签到 30 天"),
    "checkin_100" to ("百日之约" to "累计签到 100 天"),
    "points_100" to ("小有积蓄" to "累计获得 100 积分"),
    "points_1000" to ("积分能手" to "累计获得 1000 积分"),
    "points_5000" to ("家底殷实" to "累计获得 5000 积分"),
    "blog_first" to ("第一篇博客" to "发布第一篇博客"),
    "blog_10" to ("笔耕不辍" to "累计发布 10 篇博客"),
    "diary_first" to ("翻开日记" to "写下第一篇日记"),
    "diary_50" to ("日记常客" to "累计写下 50 篇日记"),
    "photo_first" to ("第一张照片" to "上传第一张照片"),
    "photo_100" to ("影像档案" to "累计上传 100 张照片"),
    "video_first" to ("第一段视频" to "上传第一段视频"),
    "video_20" to ("影像收藏家" to "累计上传 20 段视频"),
    "book_first" to ("添书上架" to "上架第一本图书"),
    "wish_first" to ("许下心愿" to "记录第一个愿望"),
    "task_first" to ("初次帮手" to "完成第一个任务"),
    "task_10" to ("家务能手" to "累计完成 10 个任务"),
    "game_first" to ("第一局游戏" to "完成第一局游戏"),
    "game_5" to ("五花八门" to "玩过 5 款不同的游戏"),
    "game_10" to ("游戏收藏家" to "玩过 10 款不同的游戏"),
    "game_50" to ("五十连击" to "累计完成 50 局游戏"),
    "game_room_win" to ("一起玩赢家" to "一起玩房间获胜 10 次"),
    "mahjong_master" to ("麻将宗师" to "麻将系（含立体麻将）获胜 10 次"),
    "homestead_first" to ("第一锄" to "在小院完成第一次劳作"),
    "homestead_skills" to ("样样上手" to "17 门生活技能都动过手"),
    "homestead_level" to ("田园熟手" to "17 门生活技能等级合计 400 级"),
    "homestead_expert" to ("老把式" to "有一门生活技能练到 50 级"),
    "homestead_boss" to ("初破关隘" to "在瓦舍炊烟击败一名副本首领"),
    "homestead_veteran" to ("慢生活长客" to "在小院累计劳作 5000 次"),
)

private fun nextLevelScore(score: Int): Int {
    for (t in LEVEL_THRESHOLDS) {
        if (score < t) return t
    }
    return -1
}

private fun levelFloor(level: Int): Int = LEVEL_THRESHOLDS.getOrElse(level - 1) { 0 }

private fun levelProgress(score: Int, level: Int): Float {
    val next = nextLevelScore(score)
    if (next < 0) return 1f
    val floor = levelFloor(level)
    val span = next - floor
    if (span <= 0) return 1f
    return ((score - floor).toFloat() / span).coerceIn(0f, 1f)
}

private fun progressFraction(item: AchievementItem): Float {
    val threshold = item.threshold
    if (threshold <= 0) return 1f
    return (item.progress.toFloat() / threshold).coerceIn(0f, 1f)
}

private fun unlockDate(value: String?): String = value.orEmpty().replace('T', ' ').take(10)

/** 成就墙原生页:1:1 移植 achievements/Achievements.vue。 */
@Composable
fun AchievementsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val session by LocalEnvironment.current.session.state.collectAsState()
    val user = (session as? SessionState.Authenticated)?.user
    key(user?.id, user?.familyId) {
        AchievementsContent(onBack, session is SessionState.Authenticated, user?.id)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AchievementsContent(onBack: () -> Unit, loggedIn: Boolean, myUserId: Long?) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val isTablet = device.isTablet

    var summary by remember { mutableStateOf(AchievementSummary()) }
    var items by remember { mutableStateOf<List<AchievementItem>>(emptyList()) }
    var ranking by remember { mutableStateOf<List<top.ihomy.app.nativeclient.core.models.AchievementRanking>>(emptyList()) }
    var loading by remember { mutableStateOf(loggedIn) }
    var loadError by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("wall") }
    var filter by remember { mutableStateOf("ALL") }
    var refreshKey by remember { mutableIntStateOf(0) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(loggedIn, refreshKey) {
        if (!loggedIn) {
            loading = false
            loadError = false
            return@LaunchedEffect
        }
        loading = true
        loadError = false
        try {
            val data = env.api.get<AchievementOverview>("/achievements")
            summary = data.summary
            items = data.items
            ranking = data.ranking
            if (data.newlyUnlocked.isNotEmpty()) {
                data.newlyUnlocked.take(3).forEach { a ->
                    val name = CATALOG[a.code]?.first ?: a.code
                    toast("解锁成就「$name」")
                }
                if (data.newlyUnlocked.size > 3) {
                    toast("另有 ${data.newlyUnlocked.size - 3} 个成就一起解锁了")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    val filters = buildList {
        add("ALL" to "全部")
        CATEGORY_ORDER.filter { c -> items.any { it.category == c } }.forEach { c ->
            add(c to (CATEGORY_NAMES[c] ?: c))
        }
    }
    val visibleItems = if (filter == "ALL") items else items.filter { it.category == filter }
    val nextScore = summary.nextLevelScore
    val nextHint = if (nextScore < 0) {
        "已到最高等级，继续保持"
    } else {
        "距 Lv.${summary.level + 1} 还需 ${max(0, nextScore - summary.score)} 分"
    }

    EpScaffold(
        title = "成就墙",
        onBack = onBack,
        onRefresh = { refreshKey++ },
    ) {
        if (!loggedIn) {
            EpCard(padding = PaddingValues(0.dp), radius = 12.dp) {
                EmptyState("登录后即可查看并解锁你的成就")
            }
            return@EpScaffold
        }

        if (items.isEmpty() && (loading || loadError)) {
            if (loading) LoadingState() else ErrorState(message = "成就加载失败", onRetry = { refreshKey++ })
            return@EpScaffold
        }

        // 等级卡
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTablet) 24.dp else 14.dp),
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.brand.copy(alpha = 0.10f))
                    .padding(horizontal = 8.dp, vertical = 12.dp)
                    .widthIn(min = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Lv.${summary.level}",
                    color = palette.brand,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 28.sp,
                )
                Text(
                    text = LEVEL_NAMES[summary.level] ?: "",
                    color = palette.text2,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = summary.score.toString(),
                        color = palette.text,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 32.sp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "成就分",
                        color = palette.text2,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Text(
                    text = "已解锁 ${summary.unlocked}/${summary.total}",
                    color = palette.text2,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
                EpProgressBar(
                    fraction = levelProgress(summary.score, summary.level),
                    modifier = Modifier.widthIn(max = 420.dp),
                    height = 8.dp,
                )
                Text(
                    text = nextHint,
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        Text(
            text = "成就随日常使用自动解锁，进本页即结算最新进度",
            color = palette.text2,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 12.dp),
        )

        if (loadError) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ErrorState(message = "加载失败", onRetry = { refreshKey++ })
            }
        }

        EpTabs(
            tabs = listOf("wall" to "成就图鉴", "ranking" to "家庭成就榜"),
            selected = activeTab,
            onSelect = { activeTab = it },
        )

        if (activeTab == "wall") {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { (value, label) ->
                    val active = filter == value
                    EpButton(
                        text = label,
                        onClick = { filter = value },
                        kind = if (active) EpButtonKind.Primary else EpButtonKind.Default,
                        small = true,
                    )
                }
            }

            if (visibleItems.isNotEmpty()) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    EpAdaptiveGrid(
                        items = visibleItems,
                        minCellWidth = if (isTablet) 180.dp else ((maxWidth - 14.dp) / 2).coerceAtLeast(122.dp),
                        spacing = 14.dp,
                    ) { item -> AchievementCard(item) }
                }
            } else {
                EmptyState("这个分类暂无成就")
            }
        } else {
            Text(
                text = "按成就分排序，同分时解锁多的在前",
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            if (ranking.isNotEmpty()) {
                val table: @Composable () -> Unit = {
                    EpTable(
                        headers = listOf(
                            "名次" to 0.35f,
                            "成员" to 1.4f,
                            "解锁数" to 0.7f,
                            "成就分" to 0.7f,
                        ),
                        rowCount = ranking.size,
                    ) { index ->
                        val row = ranking[index]
                        val me = row.userId == myUserId
                        val weight = if (me) FontWeight.Bold else FontWeight.Normal
                        Text(
                            text = (index + 1).toString(),
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = weight,
                            modifier = Modifier.weight(0.35f),
                        )
                        Row(
                            modifier = Modifier.weight(1.4f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = row.name,
                                color = palette.text,
                                fontSize = 13.sp,
                                fontWeight = weight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (me) {
                                Spacer(Modifier.width(6.dp))
                                EpTag(
                                    text = "我",
                                    kind = EpTagKind.Success,
                                    plain = true,
                                    modifier = Modifier.alpha(0.8f),
                                )
                            }
                        }
                        Text(
                            text = row.unlocked.toString(),
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = weight,
                            modifier = Modifier.weight(0.7f),
                        )
                        Text(
                            text = row.score.toString(),
                            color = palette.text,
                            fontSize = 13.sp,
                            fontWeight = weight,
                            modifier = Modifier.weight(0.7f),
                        )
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 420.dp) {
                        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            Box(Modifier.width(420.dp)) { table() }
                        }
                    } else {
                        table()
                    }
                }
            } else {
                EmptyState("还没有家庭成员解锁成就")
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

// 对齐 Web 锁定态的 85% 灰度，背景与彩色 emoji 一起着色，只为锁定卡片分配图层。
private fun Modifier.lockedAchievement(): Modifier = drawWithCache {
    val paint = Paint().apply {
        colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.15f) })
        alpha = 0.65f
    }
    val bounds = Rect(Offset.Zero, size)
    onDrawWithContent {
        val canvas = drawContext.canvas
        canvas.saveLayer(bounds, paint)
        drawContent()
        canvas.restore()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AchievementCard(item: AchievementItem) {
    val palette = LocalPalette.current
    val info = CATALOG[item.code]
    val name = info?.first ?: item.code
    val desc = info?.second ?: ""
    val card: @Composable () -> Unit = {
        EpCard(
            padding = PaddingValues(16.dp),
            radius = 12.dp,
            modifier = Modifier.semantics(mergeDescendants = true) {
                stateDescription = if (item.unlocked) "已解锁" else "未解锁"
            }.then(if (item.unlocked) Modifier else Modifier.lockedAchievement()),
        ) {
            Text(
                text = item.icon,
                fontSize = 30.sp,
                lineHeight = 32.sp,
            )
            Text(
                text = name,
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
            Text(
                text = desc,
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.fillMaxWidth(),
            )
            if (item.unlocked) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    EpTag(text = "+${item.score}", kind = EpTagKind.Success, plain = true)
                    Text(
                        text = "${unlockDate(item.unlockedAt)} 解锁",
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }
            } else {
                Spacer(Modifier.height(10.dp))
                EpProgressBar(fraction = progressFraction(item), height = 4.dp)
                Text(
                    text = "${item.progress}/${item.threshold}",
                    color = palette.text2,
                    fontSize = 12.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
    if (item.unlocked) {
        val shape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.dp, palette.brand.copy(alpha = 0.40f), shape)
                .padding(1.dp),
        ) {
            card()
        }
    } else {
        card()
    }
}
