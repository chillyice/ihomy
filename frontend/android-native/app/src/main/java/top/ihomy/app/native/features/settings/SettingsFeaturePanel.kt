package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpSegmented
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.HomeDashboard
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.main.NavCatalog

private data class GateGame(
    val id: String,
    val title: String,
    val path: String = "/games/" + id.removePrefix("game:"),
)

private val GATE_GAMES = listOf(
    GateGame("game:homestead", "瓦舍炊烟"),
    GateGame("game:petlink", "宠物连连看-ihomy版"),
    GateGame("game:sudoku", "数独"),
    GateGame("game:arrow-escape", "箭头出逃"),
    GateGame("game:huarong", "华容道"),
    GateGame("game:2048", "2048"),
    GateGame("game:minesweeper", "扫雷"),
    GateGame("game:solitaire", "纸牌接龙", "/games/cards/klondike"),
    GateGame("game:spider", "蜘蛛纸牌", "/games/cards/spider"),
    GateGame("game:freecell", "空当接龙", "/games/cards/freecell"),
    GateGame("game:tetris", "俄罗斯方块"),
    GateGame("game:snake", "贪吃蛇"),
    GateGame("game:chinese-checkers", "跳棋"),
    GateGame("game:gomoku", "五子棋"),
    GateGame("game:eight_ball", "双人八球", "/games/eight-ball"),
    GateGame("game:mahjong", "麻将"),
    GateGame("game:ludo", "飞行棋"),
    GateGame("game:doudizhu", "斗地主"),
    GateGame("game:mahjong3d", "立体麻将"),
    GateGame("game:guandan", "掼蛋"),
    GateGame("game:baohuang", "保皇"),
    GateGame("game:gouji", "够级"),
    GateGame("game:xiangqi", "中国象棋", "/games/embed/xiangqi"),
    GateGame("game:reversi", "黑白棋", "/games/embed/reversi"),
    GateGame("game:match3", "消消乐", "/games/embed/match3"),
    GateGame("game:bubble", "泡泡龙", "/games/embed/bubble"),
    GateGame("game:space-cadet", "三维弹球·太空军校生", "/games/embed/space-cadet"),
    GateGame("game:trex", "小恐龙快跑", "/games/embed/trex"),
)

internal val gameGatePaths = GATE_GAMES.associate { it.path to it.id }

private val GATE_STATES = listOf(
    "on" to "启用",
    "off" to "禁用",
    "adult" to "仅成年人",
)

@Composable
internal fun SettingsFeaturePanel() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current

    val me = env.session.currentUserSnapshot()
    val myId = me?.id
    val isOwner = env.session.isOwner

    var modules by remember { mutableStateOf(emptyList<top.ihomy.app.nativeclient.core.models.HomeModule>()) }
    var members by remember { mutableStateOf<List<MemberItem>>(emptyList()) }
    var targetId by remember { mutableStateOf(myId) }
    var gates by remember(targetId) { mutableStateOf<Map<String, String>>(readFeatureGates(context, targetId)) }
    var showGames by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }

    LaunchedEffect(retry) {
        loading = true
        loadError = null
        try {
            modules = env.api.get<HomeDashboard>("/home/dashboard").modules
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = (e as? ApiError)?.userMessage ?: "加载功能清单失败"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(isOwner, myId) {
        if (!isOwner) {
            targetId = myId
            members = emptyList()
            return@LaunchedEffect
        }
        try {
            members = env.api.get<List<MemberItem>>("/member/list")
            if (members.none { it.id == targetId }) targetId = myId
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 与 Web 一致，获取家庭成员失败时仍能编辑本机自己的显示设置。
            targetId = myId
            members = emptyList()
        }
    }

    fun setGate(id: String, state: String) {
        val uid = targetId ?: return
        val next = gates.toMutableMap()
        if (state == "on") next.remove(id) else next[id] = state
        writeFeatureGates(context, uid, next)
        gates = next
    }

    val catalog = remember(modules) {
        NavCatalog.entries(modules).filter { it.code != "settings" && it.code != "ops" }
    }
    val grouped = remember(catalog) { NavCatalog.groups(catalog) }
    val tunedCount = gates.size
    val tunedGames = GATE_GAMES.count { (gates[it.id] ?: "on") != "on" }

    SettingsCard(title = "功能开关") {
        HintText("逐个决定这台设备上显示哪些功能,记录跟着账号保存在本机。")
        Spacer(Modifier.height(12.dp))

        if (isOwner) {
            Text("为谁设置", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            val options = (if (members.isEmpty()) listOf(me?.let { MemberItem(id = it.id, username = it.username, nickname = it.nickname) }) else members)
                .filterNotNull()
                .map { it.id.toString() to it.displayName }
            SettingsSelect(
                value = targetId?.toString().orEmpty(),
                options = options,
                onSelect = { targetId = it.toLongOrNull() },
                modifier = Modifier.width(220.dp),
                placeholder = "请选择",
            )
            Spacer(Modifier.height(4.dp))
            HintText("家长可以为家庭里任一成员设置,普通成员只能给自己设置。")
            Spacer(Modifier.height(14.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val hints = listOf(
                "导航、首页与直达链接都正常显示。",
                "这台设备上收起入口，内容与账号权限都不受影响。",
                "只在未成年模式下隐藏，默认与老人模式正常显示。",
            )
            GATE_STATES.forEachIndexed { index, (_, label) ->
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = palette.text, fontWeight = FontWeight.SemiBold)) { append(label) }
                        append("  ")
                        append(hints[index])
                    },
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        if (loading) HintText("加载中…")
        loadError?.let { message ->
            HintText(message)
            EpButton(text = "重试", onClick = { retry++ })
        }
        grouped.forEachIndexed { groupIndex, (category, items) ->
            if (groupIndex > 0) {
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.copy(alpha = 0.5f)))
                Spacer(Modifier.height(10.dp))
            }
            Text(
                when (category) {
                    "content" -> "内容"
                    "life" -> "生活"
                    "family" -> "家庭"
                    "system" -> "系统"
                    else -> category
                },
                color = palette.text3,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
            )
            items.forEach { item ->
                GateRow(
                    title = item.title,
                    state = gates[item.code] ?: "on",
                    onSelect = { setGate(item.code, it) },
                )
                if (item.code == "games") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp)
                            .border(2.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(2.dp))
                            .padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().epClickable { showGames = !showGames }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("单个小游戏", color = palette.text2, fontSize = 13.sp)
                            if (tunedGames > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.brand.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 1.dp),
                                ) {
                                    Text("已调整 $tunedGames 款", color = palette.text, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Text(if (showGames) "收起" else "展开设置", color = palette.text3, fontSize = 12.sp)
                        }
                        if (showGames) {
                            GATE_GAMES.forEach { game ->
                                GateRow(
                                    title = game.title,
                                    state = gates[game.id] ?: "on",
                                    onSelect = { setGate(game.id, it) },
                                    compact = true,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            HintText("「游戏」总开关关掉时,单个小游戏跟着一起隐藏;想分开控制就让总开关保持启用。")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.copy(alpha = 0.5f)))
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EpButton(
                text = "全部恢复默认",
                onClick = {
                    val uid = targetId
                    if (uid != null) {
                        writeFeatureGates(context, uid, emptyMap())
                        gates = emptyMap()
                    }
                    context.toast("已恢复默认")
                },
                enabled = tunedCount > 0,
            )
            Text("已调整 $tunedCount 项", color = palette.text3, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text("开关只改这台设备上的入口,不改变账号权限,也不会删除任何内容。", color = palette.text2, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun GateRow(
    title: String,
    state: String,
    onSelect: (String) -> Unit,
    compact: Boolean = false,
) {
    val palette = LocalPalette.current
    val stacked = LocalConfiguration.current.screenWidthDp <= 560
    val modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) 5.dp else 8.dp)
    val label: @Composable (Modifier) -> Unit = { labelModifier ->
        Text(
            text = title,
            color = if (state == "off") palette.text3 else palette.text,
            fontSize = if (compact) 13.sp else 14.sp,
            lineHeight = 20.sp,
            modifier = labelModifier,
        )
    }
    if (stacked) {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            label(Modifier)
            EpSegmented(GATE_STATES, state, onSelect, equalWidth = true)
        }
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            label(Modifier.weight(1f))
            EpSegmented(GATE_STATES, state, onSelect)
        }
    }
}
