package top.ihomy.app.nativeclient.features.main

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.serialization.Serializable
import org.json.JSONArray
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.models.HomeModule

// 移动端底部导航(纵屏)的五格配置,逐条对齐 frontend/src/utils/mobileTabs.js 与
// composables/useMobileTabs.js:默认五格、整格替换、去重归一、本机缓存 + 账号偏好同步。

const val MOBILE_TAB_COUNT = 5
const val MOBILE_TABS_LOCAL_KEY = "ihomy:mobile:tabs:v1"
const val MOBILE_TABS_SERVER_KEY = "mobile.tabs.v1"
val DEFAULT_MOBILE_TABS = listOf("home", "album", "capture", "plan", "me")

/** 可渲染的底栏入口:shellTab 非空表示三 Tab 外壳页(home/more/me),capture 是动作不是页面 */
data class MobileTabItem(
    val code: String,
    val title: String,
    val path: String,
    val capture: Boolean = false,
    val shellTab: String? = null,
)

/** 可选功能清单:三 Tab 外壳虚拟入口 + 拍摄 + 后端模块(经 NavCatalog 过滤/补天气与帮助) */
fun buildMobileTabCandidates(modules: List<HomeModule>, hasOps: Boolean = false): List<MobileTabItem> {
    val list = mutableListOf(
        MobileTabItem("home", "首页", "/home", shellTab = "home"),
        MobileTabItem("more", "更多", "/home", shellTab = "more"),
        MobileTabItem("me", "我的", "/home", shellTab = "me"),
        MobileTabItem("capture", "拍摄", "", capture = true),
    )
    val seen = list.map { it.code }.toMutableSet()
    NavCatalog.entries(modules, hasOps).forEach { entry ->
        if (seen.add(entry.code)) {
            list.add(MobileTabItem(entry.code, entry.title, entry.path))
        }
    }
    return list
}

/** 对齐 mobileTabs.js normalizeMobileTabs:未知/重复留空,同位置默认项优先补位,其余用候选补满 */
fun normalizeMobileTabs(codes: List<String>?, validCodes: List<String> = DEFAULT_MOBILE_TABS): List<String> {
    val valid = validCodes.ifEmpty { DEFAULT_MOBILE_TABS }
    val validSet = valid.toSet()
    val out = arrayOfNulls<String>(MOBILE_TAB_COUNT)
    val used = mutableSetOf<String>()
    val input = codes.orEmpty()
    for (i in 0 until MOBILE_TAB_COUNT) {
        val code = input.getOrNull(i)
        if (code != null && code in validSet && used.add(code)) out[i] = code
    }
    for (i in 0 until MOBILE_TAB_COUNT) {
        if (out[i] != null) continue
        val code = DEFAULT_MOBILE_TABS.getOrNull(i)
        if (code != null && code in validSet && used.add(code)) out[i] = code
    }
    val fillers = DEFAULT_MOBILE_TABS.filter { it in validSet } + valid
    for (code in fillers) {
        val idx = out.indexOfFirst { it == null }
        if (idx < 0) break
        if (used.add(code)) out[idx] = code
    }
    return out.map { it ?: "capture" }
}

fun parseMobileTabs(raw: String?): List<String>? {
    if (raw.isNullOrBlank()) return null
    return try {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                if (item is String) add(item)
            }
        }
    } catch (_: Exception) {
        null
    }
}

fun serializeMobileTabs(codes: List<String>): String {
    val arr = JSONArray()
    codes.filter { it.isNotEmpty() }.take(MOBILE_TAB_COUNT).forEach { arr.put(it) }
    return arr.toString()
}

fun resolveMobileTab(code: String, candidates: List<MobileTabItem>): MobileTabItem? {
    if (code == "capture") return MobileTabItem("capture", "拍摄", "", capture = true)
    val hit = candidates.firstOrNull { it.code == code } ?: return null
    return if (hit.code == "home" || hit.code == "more" || hit.code == "me") {
        hit.copy(shellTab = hit.code)
    } else {
        hit
    }
}

@Serializable
private data class UserPrefPayload(val key: String, val value: String)

@Stable
class MobileTabsState(
    private val prefs: SharedPreferences,
    private val api: top.ihomy.app.nativeclient.core.net.ApiClient?,
) {
    var storedCodes by mutableStateOf(parseMobileTabs(prefs.getString(MOBILE_TABS_LOCAL_KEY, null)))
        private set
    var editorOpen by mutableStateOf(false)
    var uploadTick by mutableIntStateOf(0)
        private set
    private var synced = false

    private fun unsyncedKey() = "ihomy:pref:unsynced:$MOBILE_TABS_LOCAL_KEY"

    fun normalized(candidates: List<MobileTabItem>): List<String> =
        normalizeMobileTabs(storedCodes, candidates.map { it.code })

    fun tabs(candidates: List<MobileTabItem>): List<MobileTabItem> {
        val codes = normalized(candidates)
        return codes.mapIndexed { i, code ->
            resolveMobileTab(code, candidates)
                ?: resolveMobileTab(DEFAULT_MOBILE_TABS.getOrElse(i) { "home" }, candidates)
                ?: MobileTabItem("home", "首页", "/home", shellTab = "home")
        }
    }

    fun assign(index: Int, code: String, candidates: List<MobileTabItem>) {
        val next = normalized(candidates).toMutableList()
        if (index !in next.indices) return
        val existing = next.indexOf(code)
        if (existing >= 0 && existing != index) next[existing] = next[index]
        next[index] = code
        save(next, candidates)
    }

    fun save(next: List<String>, candidates: List<MobileTabItem>) {
        val normalized = normalizeMobileTabs(next, candidates.map { it.code })
        storedCodes = normalized
        val raw = serializeMobileTabs(normalized)
        prefs.edit()
            .putString(MOBILE_TABS_LOCAL_KEY, raw)
            .putBoolean(unsyncedKey(), true)
            .apply()
        uploadTick++
    }

    fun reset(candidates: List<MobileTabItem>) = save(DEFAULT_MOBILE_TABS, candidates)

    private suspend fun pushRaw(raw: String) {
        val client = api ?: return
        try {
            client.put<Unit, UserPrefPayload>("/user-pref", UserPrefPayload(MOBILE_TABS_SERVER_KEY, raw))
            prefs.edit().putBoolean(unsyncedKey(), false).apply()
        } catch (_: Exception) {
            prefs.edit().putBoolean(unsyncedKey(), true).apply()
        }
    }

    /** 跟账号偏好对齐:服务端有值以服务端为准;服务端没有而本机有就交上去;失败下次再试 */
    suspend fun syncWithServer() {
        val client = api ?: return
        if (synced) return
        val map = runCatching { client.get<Map<String, String>>("/user-pref") }.getOrNull() ?: return
        val remoteRaw = map[MOBILE_TABS_SERVER_KEY]
        val localRaw = prefs.getString(MOBILE_TABS_LOCAL_KEY, null)
        val unsynced = prefs.getBoolean(unsyncedKey(), false)
        when {
            localRaw == null && remoteRaw != null -> {
                parseMobileTabs(remoteRaw)?.let { parsed ->
                    storedCodes = parsed
                    prefs.edit().putString(MOBILE_TABS_LOCAL_KEY, remoteRaw).apply()
                }
            }
            localRaw != null && remoteRaw == null -> pushRaw(localRaw)
            localRaw != null && remoteRaw != null && localRaw != remoteRaw -> {
                if (unsynced) {
                    pushRaw(localRaw)
                } else {
                    parseMobileTabs(remoteRaw)?.let { parsed ->
                        storedCodes = parsed
                        prefs.edit().putString(MOBILE_TABS_LOCAL_KEY, remoteRaw).apply()
                    }
                }
            }
        }
        synced = true
    }

    suspend fun pushLocal() {
        val raw = prefs.getString(MOBILE_TABS_LOCAL_KEY, null) ?: return
        if (prefs.getBoolean(unsyncedKey(), false)) pushRaw(raw)
    }
}

@Composable
fun rememberMobileTabsState(env: AppEnvironment, loggedIn: Boolean): MobileTabsState {
    val context = LocalContext.current
    val state = remember {
        MobileTabsState(
            prefs = context.getSharedPreferences("ihomy_mobile", Context.MODE_PRIVATE),
            api = env.api,
        )
    }
    LaunchedEffect(loggedIn) {
        if (loggedIn) state.syncWithServer()
    }
    LaunchedEffect(state.uploadTick) {
        if (loggedIn && state.uploadTick > 0) state.pushLocal()
    }
    return state
}

/** 对齐 web navModules.js ICON_MAP + MobileTabBar SHELL_ICON */
internal fun mobileTabGlyph(code: String): EpGlyph = when (code) {
    "home" -> EpGlyph.HomeFilled
    "more" -> EpGlyph.Grid
    "me" -> EpGlyph.User
    "capture" -> EpGlyph.Plus
    "blog" -> EpGlyph.Document
    "diary" -> EpGlyph.Notebook
    "album" -> EpGlyph.Picture
    "anniversary" -> EpGlyph.Calendar
    "cinema" -> EpGlyph.VideoPlay
    "music" -> EpGlyph.Headset
    "points" -> EpGlyph.Trophy
    "achievement" -> EpGlyph.Medal
    "task" -> EpGlyph.Aim
    "reminder" -> EpGlyph.AlarmClock
    "plan" -> EpGlyph.List
    "wish" -> EpGlyph.Star
    "book" -> EpGlyph.Wallet
    "tree" -> EpGlyph.Share
    "member" -> EpGlyph.User
    "storage" -> EpGlyph.Box
    "item" -> EpGlyph.MapLocation
    "chat" -> EpGlyph.ChatDotRound
    "kitchen" -> EpGlyph.Food
    "library" -> EpGlyph.Reading
    "settings" -> EpGlyph.Setting
    "ops" -> EpGlyph.Monitor
    "tools" -> EpGlyph.Tools
    "weather" -> EpGlyph.Sunny
    "games" -> EpGlyph.Aim
    "vault" -> EpGlyph.Lock
    "health" -> EpGlyph.FirstAidKit
    "iot" -> EpGlyph.MagicStick
    "help" -> EpGlyph.QuestionFilled
    "announcement" -> EpGlyph.Promotion
    "recycle" -> EpGlyph.Delete
    else -> EpGlyph.Document
}

/** 底部导航编辑弹层:72% 高的底部 sheet,五格预览 + 候选四列网格 + 重置 */
@Composable
fun MobileTabEditorSheet(
    candidates: List<MobileTabItem>,
    codes: List<String>,
    tabs: List<MobileTabItem>,
    onAssign: (Int, String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    var selected by remember { mutableIntStateOf(2) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.72f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(palette.card)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            ) {
                // 顶部抓手条
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(width = 36.dp, height = 5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.text2.copy(alpha = 0.35f)),
                    )
                }
                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "编辑底部导航",
                        color = palette.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "完成",
                        color = palette.primary,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "点一个位置,再从下面选功能放进去;已占用的功能会自动互换",
                    color = palette.text2,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(14.dp))

                // 五格预览
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (palette.isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.03f))
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tabs.forEachIndexed { i, tab ->
                        val picked = i == selected
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (picked) palette.brand.copy(alpha = 0.1f) else Color.Transparent)
                                .border(
                                    width = 1.dp,
                                    color = if (picked) palette.brand else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable { selected = i }
                                .padding(horizontal = 2.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (tab.capture) palette.brand else palette.brand.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                EpGlyphIcon(
                                    glyph = mobileTabGlyph(tab.code),
                                    tint = if (tab.capture) Color.White else palette.primary,
                                    size = 19.dp,
                                )
                            }
                            Text(
                                text = tab.title,
                                color = palette.text,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "选择要放到第 ${selected + 1} 格的功能",
                    color = palette.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(candidates, key = { it.code }) { item ->
                        val usedAt = codes.indexOf(item.code)
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onAssign(selected, item.code)
                                        if (selected < MOBILE_TAB_COUNT - 1) selected += 1
                                    }
                                    .padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(palette.brand.copy(alpha = 0.08f))
                                        .then(
                                            if (usedAt >= 0) {
                                                Modifier.border(2.dp, palette.brand, RoundedCornerShape(13.dp))
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    EpGlyphIcon(
                                        glyph = mobileTabGlyph(item.code),
                                        tint = palette.primary,
                                        size = 22.dp,
                                    )
                                }
                                Text(
                                    text = item.title,
                                    color = palette.text,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            if (usedAt >= 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = (-14).dp, y = (-4).dp)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(palette.brand),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${usedAt + 1}",
                                        color = palette.brandText,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "恢复默认",
                        color = palette.text2,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onReset()
                                selected = 2
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
