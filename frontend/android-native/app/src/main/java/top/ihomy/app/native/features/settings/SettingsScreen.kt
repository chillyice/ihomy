package top.ihomy.app.nativeclient.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.GcButton
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.SettingsIcon
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.me.roleLabel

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

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    val theme by env.themeStore.theme.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val autoMode by env.themeStore.autoMode.collectAsState()
    val user = env.session.currentUserSnapshot()

    var showLogoutConfirm by remember { mutableStateOf(false) }
    var familyName by remember { mutableStateOf("") }
    var activeId by remember { mutableStateOf(if (device.isTablet) "profile" else "") }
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

    val resolvedActiveId = when {
        activeId.isNotBlank() && panelById.containsKey(activeId) -> activeId
        device.isTablet -> if (panelById.containsKey("profile")) "profile" else visiblePanels.firstOrNull()?.id.orEmpty()
        else -> ""
    }
    val activePanel = panelById[resolvedActiveId]

    LaunchedEffect(resolvedActiveId) {
        tabletScroll.scrollTo(0)
        phoneScroll.scrollTo(0)
    }
    BackHandler(enabled = device.isPhone && resolvedActiveId.isNotBlank()) {
        activeId = ""
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "设置",
            onBack = {
                if (device.isPhone && resolvedActiveId.isNotBlank()) activeId = "" else onBack()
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
                    onSelect = { activeId = it },
                    modifier = Modifier.width(190.dp).fillMaxHeight(),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(tabletScroll),
                ) {
                    if (activePanel != null) {
                        SettingsPanelBody(
                            panel = activePanel,
                            user = user,
                            theme = theme,
                            mode = mode,
                            autoMode = autoMode,
                            onSetTheme = { env.themeStore.setTheme(it) },
                            onSetAutoMode = { env.themeStore.setAutoMode(true) },
                            onSetMode = { env.themeStore.setMode(it) },
                            onOpenWeb = onOpenWeb,
                            onLogoutRequest = { showLogoutConfirm = true },
                        )
                        Spacer(Modifier.height(16.dp))
                    }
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
                            onOpen = { activeId = it },
                        )
                    } else {
                        SettingsPanelBar(
                            panel = activePanel,
                            onBack = { activeId = "" },
                        )
                        Spacer(Modifier.height(12.dp))
                        SettingsPanelBody(
                            panel = activePanel,
                            user = user,
                            theme = theme,
                            mode = mode,
                            autoMode = autoMode,
                            onSetTheme = { env.themeStore.setTheme(it) },
                            onSetAutoMode = { env.themeStore.setAutoMode(true) },
                            onSetMode = { env.themeStore.setMode(it) },
                            onOpenWeb = onOpenWeb,
                            onLogoutRequest = { showLogoutConfirm = true },
                        )
                    }
                }
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = palette.card,
            titleContentColor = palette.text,
            textContentColor = palette.text2,
            title = { Text("退出登录") },
            text = { Text("退出后需要重新输入账号密码登录，确定退出吗？") },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutConfirm = false
                    scope.launch { env.session.logout() }
                }) {
                    Text("退出", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("取消", color = palette.text2)
                }
            },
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
                SettingsIcon("family", size = 60.dp)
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
        SettingsIcon(panel.id, size = 28.dp)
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
            SettingsIcon(panel.id, size = 36.dp)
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
        SettingsIcon(panel.id, size = 36.dp)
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
                SettingsIcon(panel.id, size = 36.dp)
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
                    SettingsIcon(panel.id, size = 26.dp)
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
        SettingsIcon(panel.id, size = 32.dp)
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
    user: AuthUser?,
    theme: String,
    mode: String,
    autoMode: Boolean,
    onSetTheme: (String) -> Unit,
    onSetAutoMode: () -> Unit,
    onSetMode: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onLogoutRequest: () -> Unit,
) {
    when (panel.id) {
        "profile" -> ProfilePanel(
            user = user,
            onOpenWeb = onOpenWeb,
            onLogoutRequest = onLogoutRequest,
        )
        "appearance" -> AppearancePanel(
            theme = theme,
            mode = mode,
            autoMode = autoMode,
            onSetTheme = onSetTheme,
            onSetAutoMode = onSetAutoMode,
            onSetMode = onSetMode,
            onOpenWeb = onOpenWeb,
        )
        else -> WebSettingsEntry(
            panel = panel,
            onOpenWeb = onOpenWeb,
        )
    }
}

@Composable
private fun ProfilePanel(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onLogoutRequest: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("账号")
        IhomyCard(padding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user?.displayName ?: "家人",
                        color = palette.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = user?.username ?: "未获取到账号信息",
                        color = palette.text3,
                        fontSize = 12.sp,
                    )
                }
                TagChip(roleLabel(user?.role))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenWeb("/settings", "账号与安全") }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "账号与安全设置",
                    color = palette.brand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                EpGlyphIcon(EpGlyph.ArrowRight, palette.text3, size = 14.dp)
            }
        }

        Spacer(Modifier.height(4.dp))
        SectionLabel("更多设置")
        IhomyCard(padding = PaddingValues(4.dp)) {
            SettingsNavRow("完整设置", "消息通知、隐私与家庭设置") { onOpenWeb("/settings", "设置") }
            SettingsNavRow("分享给我的", "亲友圈里别的家庭分享的内容") { onOpenWeb("/shared", "分享给我的") }
            SettingsNavRow("帮助与反馈", "使用说明与常见问题") { onOpenWeb("/help", "帮助") }
            SettingsNavRow("公告", "查看系统公告") { onOpenWeb("/announcement", "公告") }
        }

        Spacer(Modifier.height(4.dp))
        SectionLabel("关于")
        IhomyCard(padding = PaddingValues(16.dp)) {
            InfoRow("版本", AppConfig.appVersion)
            Spacer(Modifier.height(8.dp))
            InfoRow("接口地址", AppConfig.apiBase)
        }

        IhomyCard(
            padding = PaddingValues(14.dp),
            onClick = onLogoutRequest,
        ) {
            Text(
                text = "退出登录",
                color = palette.danger,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun AppearancePanel(
    theme: String,
    mode: String,
    autoMode: Boolean,
    onSetTheme: (String) -> Unit,
    onSetAutoMode: () -> Unit,
    onSetMode: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("外观")
        IhomyCard(padding = PaddingValues(16.dp)) {
            Text("主题", color = palette.text2, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePalettes.themes.forEach { option ->
                    ChoiceChip(option.label, theme == option.id) { onSetTheme(option.id) }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("晨暮", color = palette.text2, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("自动", autoMode) { onSetAutoMode() }
                ChoiceChip("晨", !autoMode && mode == ThemePalettes.DAWN) {
                    onSetMode(ThemePalettes.DAWN)
                }
                ChoiceChip("暮", !autoMode && mode == ThemePalettes.DUSK) {
                    onSetMode(ThemePalettes.DUSK)
                }
            }
        }
        GcButton(
            text = "打开完整外观设置",
            onClick = { onOpenWeb("/settings?tab=appearance", "外观与显示") },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WebSettingsEntry(
    panel: SettingsPanel,
    onOpenWeb: (String, String) -> Unit,
) {
    val palette = LocalPalette.current
    IhomyCard(padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(panel.id, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = panel.label,
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!panel.summary.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = panel.summary,
                        color = palette.text2,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "该分类的完整配置在站内设置页中维护。",
            color = palette.text2,
            fontSize = 13.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(14.dp))
        GcButton(
            text = "打开完整设置",
            primary = true,
            onClick = { onOpenWeb("/settings?tab=${panel.id}", panel.label) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SettingsNavRow(title: String, subtitle: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = palette.text3, fontSize = 11.sp)
        }
        EpGlyphIcon(EpGlyph.ArrowRight, palette.text3, size = 14.dp)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val palette = LocalPalette.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.text2, fontSize = 13.sp)
        Spacer(Modifier.weight(1f))
        Text(value, color = palette.text, fontSize = 13.sp)
    }
}
