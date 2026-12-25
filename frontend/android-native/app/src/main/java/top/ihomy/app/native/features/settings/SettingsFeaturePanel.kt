package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.models.HomeDashboard
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.main.ModuleEntry
import top.ihomy.app.nativeclient.features.main.NavCatalog

private data class GateGame(val id: String, val title: String)

private val GATE_GAMES = listOf(
    GateGame("game:homestead", "瓦舍炊烟"),
    GateGame("game:petlink", "宠物连连看-ihomy版"),
    GateGame("game:sudoku", "数独"),
    GateGame("game:arrow-escape", "箭头出逃"),
    GateGame("game:huarong", "华容道"),
    GateGame("game:2048", "2048"),
    GateGame("game:minesweeper", "扫雷"),
    GateGame("game:solitaire", "纸牌接龙"),
    GateGame("game:spider", "蜘蛛纸牌"),
    GateGame("game:freecell", "空当接龙"),
    GateGame("game:tetris", "俄罗斯方块"),
    GateGame("game:snake", "贪吃蛇"),
    GateGame("game:chinese-checkers", "跳棋"),
    GateGame("game:gomoku", "五子棋"),
    GateGame("game:eight_ball", "双人八球"),
    GateGame("game:mahjong", "麻将"),
    GateGame("game:ludo", "飞行棋"),
    GateGame("game:doudizhu", "斗地主"),
    GateGame("game:mahjong3d", "立体麻将"),
    GateGame("game:guandan", "掼蛋"),
    GateGame("game:baohuang", "保皇"),
    GateGame("game:gouji", "够级"),
    GateGame("game:xiangqi", "中国象棋"),
    GateGame("game:reversi", "黑白棋"),
    GateGame("game:match3", "消消乐"),
    GateGame("game:bubble", "泡泡龙"),
    GateGame("game:space-cadet", "三维弹球·太空军校生"),
    GateGame("game:trex", "小恐龙快跑"),
)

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
    val scope = rememberCoroutineScope()

    val me = env.session.currentUserSnapshot()
    val myId = me?.id
    val isOwner = env.session.isOwner

    var modules by remember { mutableStateOf(emptyList<top.ihomy.app.nativeclient.core.models.HomeModule>()) }
    var members by remember { mutableStateOf<List<MemberItem>>(emptyList()) }
    var targetId by remember { mutableStateOf(myId) }
    var gates by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var showGames by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        loading = true
        try {
            runCatching { env.api.get<HomeDashboard>("/home/dashboard").modules }.onSuccess { modules = it }
            if (isOwner) {
                runCatching { env.api.get<List<MemberItem>>("/member/list") }.onSuccess { list ->
                    members = list
                    if (list.none { it.id == targetId }) targetId = myId
                }
            }
        } catch (e: Exception) {
            context.toast((e as? ApiError)?.userMessage ?: "加载失败")
        } finally {
            loading = false
        }
    }

    LaunchedEffect(targetId) {
        gates = readFeatureGates(context, targetId)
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
    val grouped = remember(catalog) {
        NavCatalog.GROUP_ORDER.mapNotNull { category ->
            val items = catalog.filter { it.category == category }
            if (items.isEmpty()) null else category to items
        }
    }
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
            Text("启用", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("导航、首页与直达链接都正常显示。", color = palette.text2, fontSize = 13.sp, lineHeight = 19.sp)
            Text("禁用", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("这台设备上收起入口,内容与账号权限都不受影响。", color = palette.text2, fontSize = 13.sp, lineHeight = 19.sp)
            Text("仅成年人", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("只在未成年模式下隐藏,默认与老人模式正常显示。", color = palette.text2, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Spacer(Modifier.height(16.dp))

        if (loading && catalog.isEmpty()) {
            HintText("加载中…")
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
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) 5.dp else 8.dp)) {
        Text(
            text = title,
            color = if (state == "off") palette.text3 else palette.text,
            fontSize = if (compact) 13.sp else 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            GATE_STATES.forEachIndexed { index, (key, label) ->
                val selected = state == key
                val shape = when (index) {
                    0 -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp)
                    GATE_STATES.lastIndex -> RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                val bg = if (selected) palette.brand else Color.Transparent
                val fg = if (selected) Color.White else palette.text2
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(shape)
                        .background(bg)
                        .border(1.dp, if (selected) palette.brand else palette.border, shape)
                        .epClickable { onSelect(key) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = fg, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}
