package top.ihomy.app.nativeclient.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.storage.StorageScreen

/** 设置大类:移动端列表与桌面侧栏共用(对齐 web Settings.vue PANELS) */
private data class SettingsPanel(
    val id: String,
    val label: String,
    val summary: String? = null,
    val perm: String? = null,
)

private data class SettingsGroup(
    val key: String,
    val label: String,
    val ids: List<String>,
)

/** 旧 ?tab= 别名:合并后落地到新大类,旧链接（放映厅/相册/日程等页面跳转）不失效 */
private val TAB_ALIAS = mapOf(
    "daily" to "content",
    "weather" to "content",
    "theme" to "appearance",
    "light" to "appearance",
    "display" to "appearance",
)

/** 合并后旧链接仍指向某一小块:进页直接滚到那张卡（面板内按语义 key 定位） */
private val TAB_ANCHOR_KEYS = setOf("daily", "weather", "theme", "light", "display")

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    initialTab: String? = null,
    onOpenFiles: () -> Unit = {},
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    val theme by env.themeStore.theme.collectAsState()
    val user = env.session.currentUserSnapshot()

    var showLogoutConfirm by remember { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }
    var familyName by remember { mutableStateOf("") }
    // rawTab 保留旧别名（daily/weather/theme/light/display），用于决定锚点
    var rawTab by remember { mutableStateOf(initialTab.orEmpty()) }
    LaunchedEffect(initialTab) {
        if (initialTab != null) rawTab = initialTab
    }
    val phoneScroll = rememberScrollState()
    val tabletScroll = rememberScrollState()

    // 对齐 web SettingsDirectory.vue 的 appStore.familyName;读取失败保持空,封面回退为「家庭设置」
    LaunchedEffect(user?.familyId) {
        if (user == null) return@LaunchedEffect
        runCatching { env.api.get<List<FamilySummary>>("/auth/families") }
            .onSuccess { list ->
                familyName = list.firstOrNull { it.isCurrent }?.name.orEmpty()
            }
    }

    val permissions = user?.permissions.orEmpty()
    val allPanels = listOf(
        SettingsPanel("profile", "个人资料", user?.nickname?.takeIf { it.isNotBlank() }),
        SettingsPanel("health", "健康数据", "隐私与数据"),
        SettingsPanel("privacy", "账号与家庭安全", "查看隐私协议、管理监护授权与个人数据"),
        SettingsPanel("family", "家庭设置"),
        SettingsPanel("pointsRule", "积分规则", perm = "points:manage"),
        SettingsPanel("ai", "AI 配置", perm = "family:manage"),
        SettingsPanel("backup", "数据导出", perm = "family:manage"),
        SettingsPanel("content", "首页内容", "每日内容"),
        SettingsPanel("media", "放映厅", "我的播放档案"),
        SettingsPanel("storage", "存储管理", "存储设备"),
        SettingsPanel(
            "appearance",
            "外观与显示",
            ThemePalettes.themes.firstOrNull { it.id == theme }?.label ?: "暖居",
        ),
        SettingsPanel("features", "功能开关"),
        SettingsPanel("capabilities", "权限与设备"),
        SettingsPanel("client", "手机客户端"),
    )
    val visiblePanels = allPanels.filter { panel ->
        panel.perm == null || permissions.contains(panel.perm)
    }
    val panelById = visiblePanels.associateBy { it.id }

    val groupDefs = listOf(
        SettingsGroup("account", "账号", listOf("profile", "health", "privacy")),
        SettingsGroup("family", "家庭", listOf("family", "pointsRule", "ai", "backup")),
        SettingsGroup("content", "内容与媒体", listOf("content", "media", "storage")),
        SettingsGroup("device", "外观与设备", listOf("appearance", "features", "capabilities", "client")),
    )
    val groups: List<Pair<SettingsGroup, List<SettingsPanel>>> = groupDefs.mapNotNull { group ->
        val items = group.ids.mapNotNull { panelById[it] }
        if (items.isEmpty()) null else group to items
    }
    // 移动端目录把「家庭」组提到最前(web SettingsDirectory.orderedGroups)
    val directoryGroups = groups.filter { it.first.key == "family" } + groups.filter { it.first.key != "family" }

    val aliasId = TAB_ALIAS[rawTab] ?: rawTab
    val resolvedActiveId = when {
        aliasId.isNotBlank() && panelById.containsKey(aliasId) -> aliasId
        device.isTablet -> if (panelById.containsKey("profile")) "profile" else visiblePanels.firstOrNull()?.id.orEmpty()
        else -> ""
    }
    val activePanel = panelById[resolvedActiveId]
    val anchor = rawTab.takeIf { it in TAB_ANCHOR_KEYS && resolvedActiveId.isNotBlank() }

    LaunchedEffect(resolvedActiveId) {
        tabletScroll.scrollTo(0)
        phoneScroll.scrollTo(0)
    }
    BackHandler(enabled = device.isPhone && resolvedActiveId.isNotBlank()) {
        rawTab = ""
    }

    fun logout() {
        if (loggingOut) return
        loggingOut = true
        scope.launch {
            try {
                env.session.logout()
                showLogoutConfirm = false
                rawTab = ""
            } finally {
                loggingOut = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "设置",
            onBack = {
                if (device.isPhone && resolvedActiveId.isNotBlank()) rawTab = "" else onBack()
            },
        )

        if (device.isTablet) {
            // 桌面端:左侧分组导航(190dp paper-surface) + 右侧配置区
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                SettingsSidebar(
                    groups = groups,
                    activeId = resolvedActiveId,
                    onSelect = { rawTab = it },
                    modifier = Modifier.width(190.dp).fillMaxHeight(),
                )
                if (activePanel?.id == "storage") {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        StorageScreen(
                            onBack = {},
                            onOpenWeb = onOpenWeb,
                            onOpenFiles = onOpenFiles,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(tabletScroll),
                    ) {
                        if (activePanel != null) {
                            SettingsPanelBody(
                                panel = activePanel,
                                anchor = anchor,
                                onOpenPrivacy = { rawTab = "privacy" },
                                onLogoutRequest = { showLogoutConfirm = true },
                                onLogout = onBack,
                                onOpenHealth = { rawTab = "health" },
                                onOpenWeb = onOpenWeb,
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }
            }
        } else {
            if (activePanel?.id == "storage") {
                // 存储管理复用 features/storage/StorageScreen（整页 Scaffold,自带标题栏）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 14.dp),
                    ) {
                        SettingsPanelBar(
                            panel = activePanel,
                            onBack = { rawTab = "" },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        StorageScreen(
                            onBack = {},
                            onOpenWeb = onOpenWeb,
                            onOpenFiles = onOpenFiles,
                        )
                    }
                }
            } else {
                // 移动端:`.page` 左右 12 + `.settings-mobile` 14/clamp/20 的内边距叠加
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(phoneScroll)
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 20.dp),
                    ) {
                        if (activePanel == null) {
                            SettingsDirectoryContent(
                                groups = directoryGroups,
                                familyName = familyName,
                                onOpen = { rawTab = it },
                            )
                        } else {
                            SettingsPanelBar(
                                panel = activePanel,
                                onBack = { rawTab = "" },
                            )
                            Spacer(Modifier.height(12.dp))
                            SettingsPanelBody(
                                panel = activePanel,
                                anchor = anchor,
                                onOpenPrivacy = { rawTab = "privacy" },
                                onLogoutRequest = { showLogoutConfirm = true },
                                onLogout = onBack,
                                onOpenHealth = { rawTab = "health" },
                                onOpenWeb = onOpenWeb,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showLogoutConfirm) {
        EpConfirmDialog(
            title = "退出登录",
            message = "确定退出登录吗?",
            onDismiss = { if (!loggingOut) showLogoutConfirm = false },
            onConfirm = { logout() },
            busy = loggingOut,
        )
    }
}

// ---------- 移动端目录(SettingsDirectory.vue) ----------

@Composable
private fun SettingsDirectoryContent(
    groups: List<Pair<SettingsGroup, List<SettingsPanel>>>,
    familyName: String,
    onOpen: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val summaryColor = lerp(palette.text2, palette.text, 0.24f)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        groups.forEach { (group, items) ->
            Column(modifier = Modifier.fillMaxWidth()) {
                // .directory-label:13sp/650 + 间距 0.045em,右侧延伸 1px 分隔线
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, end = 2.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = group.label,
                        color = palette.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight(650),
                        letterSpacing = 0.6.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).height(1.dp).background(palette.border))
                }
                when (group.key) {
                    "family" -> FamilyGroupEntries(
                        items = items,
                        familyName = familyName,
                        summaryColor = summaryColor,
                        onOpen = onOpen,
                    )
                    "account" -> AccountGroupEntries(
                        items = items,
                        summaryColor = summaryColor,
                        onOpen = onOpen,
                    )
                    else -> PlainGroupEntries(
                        items = items,
                        summaryColor = summaryColor,
                        onOpen = onOpen,
                    )
                }
            }
        }
    }
}

private fun Modifier.entriesSurface(palette: top.ihomy.app.nativeclient.core.theme.Palette): Modifier {
    val shape = RoundedCornerShape(14.dp)
    return this
        .fillMaxWidth()
        .clip(shape)
        .background(palette.card)
        .border(1.dp, palette.border, shape)
}

@Composable
private fun FamilyGroupEntries(
    items: List<SettingsPanel>,
    familyName: String,
    summaryColor: Color,
    onOpen: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val familyPanel = items.firstOrNull { it.id == "family" }
    val others = items.filter { it.id != "family" }
    Column(modifier = Modifier.entriesSurface(palette)) {
        if (familyPanel != null) {
            FamilyCoverEntry(
                panel = familyPanel,
                familyName = familyName,
                summaryColor = summaryColor,
                onClick = { onOpen(familyPanel.id) },
            )
        }
        if (others.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                others.forEach { panel ->
                    FamilySmallEntry(
                        panel = panel,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpen(panel.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FamilyCoverEntry(
    panel: SettingsPanel,
    familyName: String,
    summaryColor: Color,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val familyBackground = lerp(palette.card, palette.green, 0.26f)
    val coverBg = if (palette.isWarm) {
        Modifier.background(
            Brush.horizontalGradient(
                listOf(familyBackground, lerp(familyBackground, palette.card, 0.28f)),
            ),
        )
    } else {
        Modifier.background(familyBackground)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 106.dp)
            .then(coverBg)
            .drawBehind {
                // ::before:左侧 9px 装订条 + 右缘 1px 分隔线
                val strip = 9.dp.toPx()
                drawRect(
                    color = palette.green.copy(alpha = 0.5f),
                    size = Size(strip, size.height),
                )
                drawLine(
                    color = palette.border,
                    start = Offset(strip, 0f),
                    end = Offset(strip, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .clickable(onClick = onClick)
            .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (familyName.isNotBlank()) {
                    Text(
                        text = familyName,
                        color = palette.text,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 26.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = panel.label,
                            color = summaryColor,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                        EpGlyphIcon(EpGlyph.ArrowRight, summaryColor, size = 12.dp)
                    }
                } else {
                    // 无家庭名时 label 直接充当封面标题(web .cover-link.cover-name)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = panel.label,
                            color = palette.text,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 26.sp,
                        )
                        EpGlyphIcon(EpGlyph.ArrowRight, palette.text, size = 16.dp)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(palette.card, Color.Transparent))),
                contentAlignment = Alignment.Center,
            ) {
                SettingsIconBadge("family", size = 60.dp)
            }
        }
    }
}

@Composable
private fun FamilySmallEntry(
    panel: SettingsPanel,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SettingsIconBadge(panel.id, size = 28.dp)
        Text(
            text = panel.label,
            color = palette.text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AccountGroupEntries(
    items: List<SettingsPanel>,
    summaryColor: Color,
    onOpen: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val topItems = items.filter { it.id != "privacy" }
    val privacy = items.firstOrNull { it.id == "privacy" }
    Column(modifier = Modifier.entriesSurface(palette)) {
        if (topItems.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                topItems.forEach { panel ->
                    AccountGridEntry(
                        panel = panel,
                        summaryColor = summaryColor,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpen(panel.id) },
                    )
                }
            }
        }
        if (privacy != null) {
            if (topItems.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border))
            }
            AccountPrivacyRow(
                panel = privacy,
                summaryColor = summaryColor,
                onClick = { onOpen(privacy.id) },
            )
        }
    }
}

@Composable
private fun AccountGridEntry(
    panel: SettingsPanel,
    summaryColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Column(
            modifier = Modifier.padding(end = 18.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            SettingsIconBadge(panel.id, size = 36.dp)
            Text(
                text = panel.label,
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 21.sp,
            )
            if (!panel.summary.isNullOrBlank()) {
                Text(
                    text = panel.summary,
                    color = summaryColor,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 3.dp),
        ) {
            EpGlyphIcon(EpGlyph.ArrowRight, palette.text2, size = 13.dp)
        }
    }
}

@Composable
private fun AccountPrivacyRow(
    panel: SettingsPanel,
    summaryColor: Color,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsIconBadge(panel.id, size = 36.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = panel.label,
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 21.sp,
            )
            if (!panel.summary.isNullOrBlank()) {
                Text(
                    text = panel.summary,
                    color = summaryColor,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        EpGlyphIcon(EpGlyph.ArrowRight, palette.text2, size = 13.dp)
    }
}

@Composable
private fun PlainGroupEntries(
    items: List<SettingsPanel>,
    summaryColor: Color,
    onOpen: (String) -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.entriesSurface(palette)) {
        items.forEach { panel ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(panel.id) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsIconBadge(panel.id, size = 36.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = panel.label,
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 21.sp,
                    )
                    if (!panel.summary.isNullOrBlank()) {
                        Text(
                            text = panel.summary,
                            color = summaryColor,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
                EpGlyphIcon(EpGlyph.ArrowRight, palette.text2, size = 13.dp)
            }
        }
    }
}

// ---------- 桌面端侧栏(Settings.vue settings-side) ----------

@Composable
private fun SettingsSidebar(
    groups: List<Pair<SettingsGroup, List<SettingsPanel>>>,
    activeId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val radius = when {
        palette.isWarm -> 16
        palette.isLiquid -> 18
        else -> 10
    }
    val shape = RoundedCornerShape(radius.dp)
    val shadowColor = if (palette.isDark) Color(0x66000000) else Color(0x1A3A2E22)
    Column(
        modifier = modifier
            .shadow(4.dp, shape, ambientColor = shadowColor, spotColor = shadowColor, clip = false)
            .paperSurface(palette, radius)
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
    ) {
        groups.forEachIndexed { index, (group, items) ->
            if (index > 0) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = group.label,
                color = palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight(650),
                lineHeight = 18.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 4.dp),
            )
            items.forEach { panel ->
                val selected = panel.id == activeId
                val itemShape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(itemShape)
                        .background(if (selected) palette.leafWash else Color.Transparent)
                        .clickable { onSelect(panel.id) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsIconBadge(panel.id, size = 26.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = panel.label,
                        color = if (selected) palette.leafInk else palette.text,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

// ---------- 移动端单大类返回条(Settings.vue panel-bar) ----------

@Composable
private fun SettingsPanelBar(
    panel: SettingsPanel,
    onBack: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperSurface(palette, 14)
            .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsIconBadge(panel.id, size = 32.dp)
        Text(
            text = panel.label,
            color = palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            EpGlyphIcon(EpGlyph.ArrowLeft, palette.text2, size = 14.dp)
            Text(
                text = "全部设置",
                color = palette.text,
                fontSize = 13.sp,
                maxLines = 1,
            )
        }
    }
}

// ---------- 配置区内容 ----------

@Composable
private fun SettingsPanelBody(
    panel: SettingsPanel,
    anchor: String?,
    onOpenPrivacy: () -> Unit,
    onLogoutRequest: () -> Unit,
    onLogout: () -> Unit,
    onOpenHealth: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    when (panel.id) {
        "profile" -> SettingsProfilePanel(
            onOpenPrivacy = onOpenPrivacy,
            onLogoutRequest = onLogoutRequest,
        )
        "privacy" -> SettingsPrivacyPanel(onLogout = onLogout)
        "health" -> SettingsHealthPanel()
        "family" -> SettingsFamilyPanel(onOpenWeb = onOpenWeb)
        "pointsRule" -> SettingsPointsPanel()
        "ai" -> SettingsAiPanel()
        "backup" -> SettingsBackupPanel()
        "content" -> ContentSettingsPanel(initialAnchor = anchor)
        "media" -> SettingsMediaPanel()
        "appearance" -> AppearanceSettingsPanel(initialAnchor = anchor)
        "features" -> SettingsFeaturePanel()
        "capabilities" -> SettingsDevicePanel(onOpenHealth = onOpenHealth)
        "client" -> SettingsClientPanel()
        // storage 由 SettingsScreen 单独整页承载
        else -> Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Text("暂无内容", color = LocalPalette.current.text3, fontSize = 13.sp)
        }
    }
}
