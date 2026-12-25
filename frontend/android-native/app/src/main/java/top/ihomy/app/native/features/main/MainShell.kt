package top.ihomy.app.nativeclient.features.main

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.R
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.LocalMobileTabHasActive
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WarmBlobColor
import top.ihomy.app.nativeclient.core.design.WarmModeToggle
import top.ihomy.app.nativeclient.core.design.clothBackground
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.HomeDashboard
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.achievements.AchievementsScreen
import top.ihomy.app.nativeclient.features.album.AlbumDetailScreen
import top.ihomy.app.nativeclient.features.album.AlbumListScreen
import top.ihomy.app.nativeclient.features.announcement.AnnouncementScreen
import top.ihomy.app.nativeclient.features.blog.BlogDetailScreen
import top.ihomy.app.nativeclient.features.blog.BlogEditScreen
import top.ihomy.app.nativeclient.features.blog.BlogListScreen
import top.ihomy.app.nativeclient.features.diary.DiaryBookScreen
import top.ihomy.app.nativeclient.features.diary.DiaryEditScreen
import top.ihomy.app.nativeclient.features.diary.DiaryListScreen
import top.ihomy.app.nativeclient.features.help.HelpScreen
import top.ihomy.app.nativeclient.features.home.HomeScreen
import top.ihomy.app.nativeclient.features.iot.IotScreen
import top.ihomy.app.nativeclient.features.me.MeScreen
import top.ihomy.app.nativeclient.features.members.MembersScreen
import top.ihomy.app.nativeclient.features.messages.MessagesScreen
import top.ihomy.app.nativeclient.features.messages.NotificationsScreen
import top.ihomy.app.nativeclient.features.points.PointsScreen
import top.ihomy.app.nativeclient.features.recycle.RecycleScreen
import top.ihomy.app.nativeclient.features.schedule.ScheduleScreen
import top.ihomy.app.nativeclient.features.settings.SettingsScreen
import top.ihomy.app.nativeclient.features.shared.SharedScreen
import top.ihomy.app.nativeclient.features.tasks.TasksScreen
import top.ihomy.app.nativeclient.features.vault.VaultScreen
import top.ihomy.app.nativeclient.features.web.WebContainerScreen
import top.ihomy.app.nativeclient.features.wish.WishScreen

// 与 PHONE_TABS 槽位一致(槽位 2 为中心拍摄圆钮,不是页面页签)
const val TAB_HOME = 0
const val TAB_ALBUM = 1
const val CAPTURE_SLOT = 2
const val TAB_SCHEDULE = 3
const val TAB_ME = 4

/** 手机底栏五格:首页 / 相册 / 拍摄(中心圆钮)/ 计划 / 我的,对齐 web utils/mobileTabs.js 默认槽位 */
private data class PhoneTab(val label: String, val glyph: EpGlyph? = null, val capture: Boolean = false)

private val PHONE_TABS = listOf(
    PhoneTab("首页", EpGlyph.HomeFilled),
    PhoneTab("相册", EpGlyph.Picture),
    PhoneTab("拍摄", capture = true),
    PhoneTab("计划", EpGlyph.List),
    PhoneTab("我的", EpGlyph.User),
)

/**
 * 登录后的主壳,按设备拆两套外壳(判据见 [LocalDeviceLayout],对齐 web utils/platform.js):
 * - 手机:仿 web MobileLayout —— 根页无固定页头,二级页走 48dp 书布/半透条 PageHeader,
 *   底部五格常驻 + 中心拍摄圆钮;仅命中页签路径时高亮(MobileLayout.activeCode)。
 * - 平板:仿 web WarmLayout —— 顶栏(品牌 + 返回 + 晨暮开关)+ 230dp 侧栏(用户块 + 可折叠分组导航)
 *   + 暖居折纸外框 studio 与纸纹主区。
 */
@Composable
fun MainShell(user: AuthUser?) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val stack = remember { mutableStateListOf<NativeRoute>() }
    var tab by rememberSaveable { mutableIntStateOf(TAB_HOME) }
    var capturing by remember { mutableStateOf(false) }

    // 平板顶栏/侧栏需要家庭名/封面/简介与模块列表;手机跟导航一致,无需额外拉取
    var modules by remember { mutableStateOf<List<HomeModule>>(emptyList()) }
    var familyName by remember { mutableStateOf("ihomy") }
    var familyDescription by remember { mutableStateOf("") }
    var familyCover by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(device.isTablet) {
        if (!device.isTablet) return@LaunchedEffect
        runCatching { env.api.get<HomeDashboard>("/home/dashboard") }.onSuccess { modules = it.modules }
        runCatching { env.api.get<List<FamilySummary>>("/auth/families") }.onSuccess { list ->
            list.firstOrNull { it.isCurrent }?.let { current ->
                familyName = current.name.ifBlank { "ihomy" }
                familyCover = current.coverImage
            }
        }
    }

    val openWeb: (String, String) -> Unit = { path, title -> stack.add(NativeRoutes.routeFor(path, title)) }
    fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }
    val goHome: () -> Unit = {
        stack.clear()
        tab = TAB_HOME
    }
    fun openRootTab(index: Int) {
        stack.clear()
        tab = index
    }

    val capturePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty() || capturing) return@rememberLauncherForActivityResult
        capturing = true
        scope.launch {
            try {
                val count = quickCaptureUpload(context, env, uris)
                Toast.makeText(context, "已上传 $count 张到「$QUICK_ALBUM_NAME」", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    (e as? ApiError)?.userMessage ?: "上传失败，请稍后重试",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                capturing = false
            }
        }
    }
    val runCapture: () -> Unit = {
        if (user == null) {
            Toast.makeText(context, "登录后才能拍照上传", Toast.LENGTH_SHORT).show()
        } else if (!capturing) {
            capturePicker.launch("image/*")
        }
    }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }
    BackHandler(enabled = stack.isEmpty() && device.isPhone && tab != TAB_HOME) { tab = TAB_HOME }

    val activeTab = phoneActiveTab(stack, tab)

    CompositionLocalProvider(
        LocalGoHome provides goHome,
        LocalMobileTabHasActive provides (activeTab >= 0),
    ) {
        if (device.isPhone) {
            Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PhoneContent(
                        user = user,
                        tab = tab,
                        stack = stack,
                        onTab = { openRootTab(it) },
                        onPush = { stack.add(it) },
                        onPop = { pop() },
                        openWeb = openWeb,
                    )
                }
                PhoneTabBar(
                    selected = activeTab,
                    capturing = capturing,
                    onSelect = { index ->
                        if (index == CAPTURE_SLOT || PHONE_TABS[index].capture) {
                            runCapture()
                        } else {
                            openRootTab(index)
                        }
                    },
                )
            }
        } else {
            TabletShell(
                user = user,
                familyName = familyName,
                familyDescription = familyDescription,
                familyCover = familyCover,
                modules = modules,
                stack = stack,
                onPush = { stack.add(it) },
                onPop = { pop() },
                onHome = goHome,
                openWeb = openWeb,
                onRootTab = { openRootTab(it) },
            )
        }
    }
}

@Composable
private fun PhoneContent(
    user: AuthUser?,
    tab: Int,
    stack: SnapshotStateList<NativeRoute>,
    onTab: (Int) -> Unit,
    onPush: (NativeRoute) -> Unit,
    onPop: () -> Unit,
    openWeb: (String, String) -> Unit,
) {
    val top = stack.lastOrNull()
    if (top != null) {
        RouteScreen(
            route = top,
            user = user,
            onBack = onPop,
            onPush = onPush,
            openWeb = openWeb,
        )
        return
    }
    when (tab) {
        TAB_ALBUM -> AlbumListScreen(
            onOpenAlbum = { album -> onPush(NativeRoute.AlbumDetail(album.id, album.name)) },
            onOpenWeb = openWeb,
        )
        TAB_SCHEDULE -> ScheduleScreen(
            onOpenWeb = openWeb,
            onOpenTasks = { onPush(NativeRoute.Tasks) },
        )
        TAB_ME -> MeScreen(
            user = user,
            onOpenMembers = { onPush(NativeRoute.Members) },
            onOpenSettings = { onPush(NativeRoute.Settings) },
            onOpenMessages = { onPush(NativeRoute.Messages) },
            onOpenWeb = openWeb,
        )
        else -> HomeScreen(
            user = user,
            onOpenWeb = openWeb,
            onOpenTab = onTab,
            onOpenTasks = { onPush(NativeRoute.Tasks) },
            onOpenMembers = { onPush(NativeRoute.Members) },
            onOpenSettings = { onPush(NativeRoute.Settings) },
            onOpenNotifications = { onPush(NativeRoute.Notifications) },
        )
    }
}

@Composable
private fun RouteScreen(
    route: NativeRoute,
    user: AuthUser?,
    onBack: () -> Unit,
    onPush: (NativeRoute) -> Unit,
    openWeb: (String, String) -> Unit,
) {
    when (route) {
        is NativeRoute.Web -> WebContainerScreen(path = route.path, title = route.title, onBack = onBack)
        is NativeRoute.AlbumDetail -> AlbumDetailScreen(
            albumId = route.albumId,
            initialName = route.name,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        NativeRoute.AlbumList -> AlbumListScreen(
            onOpenAlbum = { album -> onPush(NativeRoute.AlbumDetail(album.id, album.name)) },
            onOpenWeb = openWeb,
        )
        is NativeRoute.SchedulePage -> ScheduleScreen(
            onOpenWeb = openWeb,
            onOpenTasks = { onPush(NativeRoute.Tasks) },
        )
        NativeRoute.Tasks -> TasksScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Members -> MembersScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Notifications -> NotificationsScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Settings -> SettingsScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Messages -> MessagesScreen(
            onOpenWeb = openWeb,
            onOpenNotifications = { onPush(NativeRoute.Notifications) },
            onBack = onBack,
        )
        NativeRoute.MePage -> MeScreen(
            user = user,
            onOpenMembers = { onPush(NativeRoute.Members) },
            onOpenSettings = { onPush(NativeRoute.Settings) },
            onOpenMessages = { onPush(NativeRoute.Messages) },
            onOpenWeb = openWeb,
        )
        NativeRoute.Announcement -> AnnouncementScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Points -> PointsScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Achievements -> AchievementsScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Recycle -> RecycleScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Wish -> WishScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.BlogList -> BlogListScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenBlog = { id -> onPush(NativeRoute.BlogDetail(id)) },
            onEditBlog = { id -> onPush(NativeRoute.BlogEdit(id)) },
        )
        is NativeRoute.BlogDetail -> BlogDetailScreen(
            blogId = route.blogId,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        is NativeRoute.BlogEdit -> BlogEditScreen(
            blogId = route.blogId,
            onBack = onBack,
            onOpenWeb = openWeb,
            onSaved = onBack,
        )
        NativeRoute.DiaryList -> DiaryListScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenBook = { authorId -> onPush(NativeRoute.DiaryBook(authorId)) },
            onNewDiary = { onPush(NativeRoute.DiaryEdit(null)) },
        )
        is NativeRoute.DiaryBook -> DiaryBookScreen(
            authorId = route.authorId,
            entryId = route.entryId,
            onBack = onBack,
            onOpenWeb = openWeb,
            onEdit = { entryId, _ -> onPush(NativeRoute.DiaryEdit(entryId)) },
        )
        is NativeRoute.DiaryEdit -> DiaryEditScreen(
            diaryId = route.diaryId,
            onBack = onBack,
            onOpenWeb = openWeb,
            onSaved = onBack,
        )
        NativeRoute.Iot -> IotScreen(onBack = onBack, onOpenWeb = openWeb)
        is NativeRoute.Vault -> VaultScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            initialCreate = route.initialCreate,
            initialName = route.initialName,
            initialUrl = route.initialUrl,
            initialCategory = route.initialCategory,
        )
        NativeRoute.Shared -> SharedScreen(onBack = onBack, onOpenWeb = openWeb)
        is NativeRoute.Help -> HelpScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            anchor = route.anchor,
        )
    }
}

/**
 * 当前高亮槽位,对齐 web MobileLayout.activeCode + isMobileTabActive:
 * 只有路由命中某个页签路径(或前缀,详情页也算)才点亮;设置/消息/成员/任务等模块页保持全不亮。
 */
private fun phoneActiveTab(stack: List<NativeRoute>, tab: Int): Int {
    val top = stack.lastOrNull() ?: return tab
    return when (top) {
        is NativeRoute.AlbumDetail, NativeRoute.AlbumList -> TAB_ALBUM
        is NativeRoute.SchedulePage -> if (NavCatalog.NAV_PATHS[top.code] == "/plan") TAB_SCHEDULE else -1
        NativeRoute.MePage -> TAB_ME
        NativeRoute.Settings, NativeRoute.Messages, NativeRoute.Notifications,
        NativeRoute.Tasks, NativeRoute.Members, NativeRoute.Announcement,
        NativeRoute.Points, NativeRoute.Achievements, NativeRoute.Recycle,
        NativeRoute.Wish, NativeRoute.BlogList, NativeRoute.DiaryList -> -1
        is NativeRoute.BlogDetail, is NativeRoute.BlogEdit,
        is NativeRoute.DiaryBook, is NativeRoute.DiaryEdit -> -1
        NativeRoute.Iot, NativeRoute.Shared, is NativeRoute.Vault, is NativeRoute.Help -> -1
        is NativeRoute.Web -> when {
            top.path == "/home" || top.path == "/" -> TAB_HOME
            top.path == "/album" || top.path.startsWith("/album/") -> TAB_ALBUM
            top.path == "/plan" || top.path.startsWith("/plan/") -> TAB_SCHEDULE
            top.path == "/me" -> TAB_ME
            else -> -1
        }
    }
}

/**
 * 手机底栏,逐条对齐 web MobileTabBar.vue:
 * 高 56dp + 底部安全区;浅色半透白 / 深色 card 92% / 暖居 card-2 + 书布;
 * top 3dp 条居中 28dp 叶绿圆角条跟随当前格;中心拍摄 50dp 圆钮上移(margin-top:-34px → 顶部 -14dp)
 * 160deg 径向渐变、26dp 相机图标、栏体色 3dp 描边;图标激活 -2dp 上移 + 1.1 放大。
 */
@Composable
private fun PhoneTabBar(
    selected: Int,
    capturing: Boolean,
    onSelect: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    val captureBorder = if (palette.isDark) palette.card.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.92f)
    val borderTop = if (palette.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    Column(modifier = Modifier.fillMaxWidth().clothBackground(palette)) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(borderTop))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(56.dp),
        ) {
            val slotWidth = maxWidth / PHONE_TABS.size
            if (selected in PHONE_TABS.indices && !PHONE_TABS[selected].capture) {
                Box(
                    modifier = Modifier
                        .offset(x = slotWidth * selected.toFloat())
                        .width(slotWidth)
                        .height(3.dp)
                        .align(Alignment.TopStart),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                            .background(palette.leaf),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PHONE_TABS.forEachIndexed { index, spec ->
                    val active = index == selected
                    val tint = if (active) palette.leafInk else palette.text2
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelect(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (spec.capture) {
                            Box(
                                modifier = Modifier.fillMaxHeight(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset(y = (-14).dp)
                                        .size(50.dp)
                                        .shadow(
                                            elevation = 8.dp,
                                            shape = CircleShape,
                                            ambientColor = palette.brand.copy(alpha = 0.42f),
                                            spotColor = palette.brand.copy(alpha = 0.42f),
                                        )
                                        .clip(CircleShape)
                                        .background(Brush.linearGradient(listOf(palette.brand, palette.primary)))
                                        .border(3.dp, captureBorder, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (capturing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        EpGlyphIcon(
                                            glyph = EpGlyph.Camera,
                                            tint = Color.White,
                                            size = 26.dp,
                                        )
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                if (spec.glyph != null) {
                                    Box(
                                        modifier = Modifier.graphicsLayer {
                                            if (active) {
                                                translationY = -2.dp.toPx()
                                                scaleX = 1.1f
                                                scaleY = 1.1f
                                            }
                                        },
                                    ) {
                                        EpGlyphIcon(
                                            glyph = spec.glyph,
                                            tint = tint,
                                            size = 22.dp,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = spec.label,
                                    color = tint,
                                    fontSize = 11.sp,
                                    lineHeight = 12.1.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 平板外壳,对齐 web WarmLayout.vue:
 * 顶栏(家庭封面 + 名称/简介、34dp 返回、晨暮三态开关)→ studio 外框:
 * 暖居折纸圆角(12 19 16 10)与纸面底,230dp 侧栏(书布 + 右侧折痕),主区 24dp 内边距 + 左侧折痕渐变。
 */
@Composable
private fun TabletShell(
    user: AuthUser?,
    familyName: String,
    familyDescription: String,
    familyCover: String?,
    modules: List<HomeModule>,
    stack: SnapshotStateList<NativeRoute>,
    onPush: (NativeRoute) -> Unit,
    onPop: () -> Unit,
    onHome: () -> Unit,
    openWeb: (String, String) -> Unit,
    onRootTab: (Int) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val autoMode by env.themeStore.autoMode.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val isDusk = mode == ThemePalettes.DUSK
    val studioShape = if (palette.isWarm) {
        RoundedCornerShape(topStart = 12.dp, topEnd = 19.dp, bottomEnd = 16.dp, bottomStart = 10.dp)
    } else {
        RoundedCornerShape(22.dp)
    }
    val studioShadow = when {
        palette.isWarm && !palette.isDark -> Color(0x2E7A5A3C)
        palette.isDark -> Color(0x66000000)
        else -> Color(0x241A120A)
    }
    val foldColor = palette.text.copy(alpha = 0.14f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .paperGround(palette)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 1180.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 24.dp),
        ) {
            // 顶栏:品牌 / 返回 / 晨暮开关,高 44dp,bottom 18dp
            Row(
                modifier = Modifier.fillMaxWidth().height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onHome,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FamilyLogo(name = familyName, cover = familyCover, size = 44.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.widthIn(max = 460.dp)) {
                            Text(
                                text = familyName.ifBlank { "ihomy" },
                                color = palette.text,
                                fontSize = 18.sp,
                                fontWeight = FontWeight(650),
                                letterSpacing = 0.3.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = familyDescription.ifBlank { "一扇会呼吸的窗" },
                                color = palette.text2,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (stack.isNotEmpty()) {
                        Spacer(Modifier.width(16.dp))
                        BackButton(onPop)
                    }
                }
                Spacer(Modifier.width(16.dp))
                WarmModeToggle(
                    autoMode = autoMode,
                    isDusk = isDusk,
                    onSetDawn = { env.themeStore.setMode(ThemePalettes.DAWN) },
                    onSetDusk = { env.themeStore.setMode(ThemePalettes.DUSK) },
                    onSetAuto = { env.themeStore.setAutoMode(true) },
                )
            }
            Spacer(Modifier.height(18.dp))

            // studio 外框:左 230dp 侧栏 + 右主区
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(12.dp, studioShape, ambientColor = studioShadow, spotColor = studioShadow)
                    .clip(studioShape)
                    .studioSurface(palette)
                    .border(1.dp, palette.border, studioShape),
            ) {
                TabletSidebar(
                    modifier = Modifier.width(230.dp).fillMaxHeight(),
                    user = user,
                    familyName = familyName,
                    modules = modules,
                    activeRoute = stack.lastOrNull(),
                    onUserClick = {
                        if (user != null && stack.lastOrNull() != NativeRoute.Settings) {
                            onPush(NativeRoute.Settings)
                        }
                    },
                    onPickEntry = { entry ->
                        when (val dest = NavCatalog.destinationFor(entry)) {
                            is ModuleDestination.NativeTarget -> when (dest.target) {
                                NativeTabTarget.ALBUM -> onPush(NativeRoute.AlbumList)
                                NativeTabTarget.SCHEDULE -> onPush(NativeRoute.SchedulePage(entry.code))
                                NativeTabTarget.TASKS -> onPush(NativeRoute.Tasks)
                                NativeTabTarget.MEMBERS -> onPush(NativeRoute.Members)
                                NativeTabTarget.SETTINGS -> onPush(NativeRoute.Settings)
                            }
                            is ModuleDestination.WebTarget -> onPush(NativeRoutes.routeFor(dest.path, dest.title))
                        }
                    },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(
                            if (palette.isWarm) {
                                Modifier.drawBehind {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(foldColor, Color.Transparent),
                                            startX = 0f,
                                            endX = 17.dp.toPx(),
                                        ),
                                        size = Size(size.width, size.height),
                                    )
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    val top = stack.lastOrNull()
                    if (top != null) {
                        RouteScreen(
                            route = top,
                            user = user,
                            onBack = onPop,
                            onPush = onPush,
                            openWeb = openWeb,
                        )
                    } else {
                        HomeScreen(
                            user = user,
                            onOpenWeb = openWeb,
                            onOpenTab = onRootTab,
                            onOpenTasks = { onPush(NativeRoute.Tasks) },
                            onOpenMembers = { onPush(NativeRoute.Members) },
                            onOpenSettings = { onPush(NativeRoute.Settings) },
                            onOpenNotifications = { onPush(NativeRoute.Notifications) },
                            onOpenAlbum = { onPush(NativeRoute.AlbumList) },
                        )
                    }
                }
            }
        }
    }
}

/** studio 背景:暖居纸面(album-paper + 薄纱 + 颗粒);其余主题 bg + 右上/左下两团 12% 极淡色晕 */
@Composable
private fun Modifier.studioSurface(palette: top.ihomy.app.nativeclient.core.theme.Palette): Modifier {
    if (palette.isWarm) return paperGround(palette, wash = 0.88f)
    val blob1 = WarmBlobColor(1, palette)
    val blob3 = WarmBlobColor(3, palette)
    return drawBehind {
        drawRect(palette.bg)
        val w = size.width
        val h = size.height
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to blob1.copy(alpha = 0.12f),
                    0.64f to Color.Transparent,
                    1f to Color.Transparent,
                ),
                center = Offset(w * 0.82f, h * 0.04f),
                radius = 480.dp.toPx(),
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to blob3.copy(alpha = 0.12f),
                    0.62f to Color.Transparent,
                    1f to Color.Transparent,
                ),
                center = Offset(w * 0.06f, h * 0.96f),
                radius = 440.dp.toPx(),
            ),
        )
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val shadowColor = if (palette.isDark) Color(0x66000000) else Color(0x1F3A2E22)
    Box(
        modifier = Modifier
            .size(34.dp)
            .shadow(4.dp, shape, ambientColor = shadowColor, spotColor = shadowColor)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(glyph = EpGlyph.ArrowLeft, tint = palette.text2, size = 16.dp)
    }
}

@Composable
private fun TabletSidebar(
    modifier: Modifier,
    user: AuthUser?,
    familyName: String,
    modules: List<HomeModule>,
    activeRoute: NativeRoute?,
    onUserClick: () -> Unit,
    onPickEntry: (ModuleEntry) -> Unit,
) {
    val palette = LocalPalette.current
    val entries = remember(modules) { NavCatalog.entries(modules) }
    val groups = remember(entries) { NavCatalog.groups(entries) }
    var expanded by remember { mutableStateOf(setOf(NavCatalog.GROUP_CONTENT)) }
    val activeCode = activeNavCode(activeRoute)
    val foldColor = if (palette.isWarm) palette.text.copy(alpha = 0.22f) else palette.line
    val sideBase = modifier
        .clothBackground(palette)
        .drawBehind {
            // 右侧 1px 折痕 + inset -7px 0 9px -8px 的贴边内阴影近似
            val w = size.width
            val h = size.height
            if (palette.isWarm) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, foldColor.copy(alpha = 0.28f)),
                        startX = w - 9.dp.toPx(),
                        endX = w,
                    ),
                    topLeft = Offset(w - 9.dp.toPx(), 0f),
                    size = Size(9.dp.toPx(), h),
                )
            }
            drawLine(foldColor, Offset(w - 0.5f, 0f), Offset(w - 0.5f, h), strokeWidth = 1.dp.toPx())
        }

    Column(modifier = sideBase) {
        val userInteraction = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = userInteraction, indication = null, onClick = onUserClick)
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SidebarAvatar(user)
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (user != null) user.displayName.ifBlank { "我的" } else "登录 / 注册",
                    color = palette.text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = familyName.ifBlank { "ihomy" },
                    color = palette.text3,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 16.dp),
        ) {
            groups.forEach { (category, items) ->
                val open = category in expanded
                val groupHasActive = !open && items.any { it.code == activeCode }
                val headInteraction = remember(category) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .drawBehind {
                            if (groupHasActive) {
                                drawRect(
                                    color = palette.leaf,
                                    topLeft = Offset.Zero,
                                    size = Size(3.dp.toPx(), size.height),
                                )
                            }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(interactionSource = headInteraction, indication = null) {
                                expanded = if (open) expanded - category else expanded + category
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                rotationZ = if (open) 90f else 0f
                            },
                        ) {
                            EpGlyphIcon(
                                glyph = EpGlyph.ArrowRight,
                                tint = if (groupHasActive) palette.leafInk else text3ForWarm(palette),
                                size = 12.dp,
                            )
                        }
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = NavCatalog.GROUP_LABELS[category] ?: category,
                            color = if (groupHasActive) palette.leafInk else text3ForWarm(palette),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight(650),
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (open) {
                    Column {
                        items.forEach { entry ->
                            SidebarItem(
                                title = entry.title,
                                active = activeCode == entry.code,
                                indent = true,
                                onClick = { onPickEntry(entry) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun text3ForWarm(palette: top.ihomy.app.nativeclient.core.theme.Palette) =
    if (palette.isWarm) palette.text2 else palette.text3

@Composable
private fun SidebarAvatar(user: AuthUser?) {
    val palette = LocalPalette.current
    val url = AppConfig.fileUrl(user?.avatar)
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = user?.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(38.dp).clip(CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(palette.green),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = user?.displayName?.take(1)?.uppercase()?.ifBlank { "I" } ?: "I",
                color = palette.card,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private const val HOME_NAV_CODE = "__home__"

private fun activeNavCode(route: NativeRoute?): String? = when (route) {
    null -> HOME_NAV_CODE
    is NativeRoute.AlbumDetail, NativeRoute.AlbumList -> "album"
    is NativeRoute.SchedulePage -> route.code
    NativeRoute.Tasks -> "task"
    NativeRoute.Members -> "member"
    NativeRoute.Settings -> "settings"
    NativeRoute.MePage -> "__me__"
    NativeRoute.Messages -> "messages"
    NativeRoute.Notifications -> "notifications"
    NativeRoute.Announcement -> "announcement"
    NativeRoute.Points -> "points"
    NativeRoute.Achievements -> "achievement"
    NativeRoute.Recycle -> "recycle"
    NativeRoute.Wish -> "wish"
    NativeRoute.BlogList, is NativeRoute.BlogDetail, is NativeRoute.BlogEdit -> "blog"
    NativeRoute.DiaryList, is NativeRoute.DiaryBook, is NativeRoute.DiaryEdit -> "diary"
    NativeRoute.Iot -> "iot"
    is NativeRoute.Vault -> "vault"
    NativeRoute.Shared -> "shared"
    is NativeRoute.Help -> "help"
    is NativeRoute.Web -> NavCatalog.NAV_PATHS.entries.firstOrNull { (_, path) ->
        route.path == path || route.path.startsWith("$path/")
    }?.key
}

@Composable
private fun SidebarItem(
    title: String,
    active: Boolean,
    indent: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(11.dp)
    val fg = if (active) palette.leafInk else palette.text2
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
            .clip(shape)
            .background(if (active) palette.leafWash else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(
                start = if (indent) 28.dp else 12.dp,
                end = 12.dp,
                top = 11.dp,
                bottom = 11.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .then(
                    if (active) {
                        Modifier
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 6.dp, bottomEnd = 6.dp, bottomStart = 2.dp))
                            .background(palette.leaf)
                    } else {
                        Modifier
                            .clip(CircleShape)
                            .background(palette.text2.copy(alpha = 0.7f))
                    },
                ),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            color = fg,
            fontSize = 13.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FamilyLogo(name: String, cover: String?, size: Dp) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val shadowColor = if (palette.isDark) Color(0x66000000) else Color(0x263A2E22)
    val url = AppConfig.fileUrl(cover)
    Box(
        modifier = Modifier
            .size(size)
            .shadow(6.dp, shape, ambientColor = shadowColor, spotColor = shadowColor)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AsyncImage(
                model = R.drawable.ihomy_icon,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
