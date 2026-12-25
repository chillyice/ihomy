package top.ihomy.app.nativeclient.features.main

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.clothBackground
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.HomeDashboard
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.album.AlbumDetailScreen
import top.ihomy.app.nativeclient.features.album.AlbumListScreen
import top.ihomy.app.nativeclient.features.home.HomeScreen
import top.ihomy.app.nativeclient.features.me.MeScreen
import top.ihomy.app.nativeclient.features.members.MembersScreen
import top.ihomy.app.nativeclient.features.messages.MessagesScreen
import top.ihomy.app.nativeclient.features.messages.NotificationsScreen
import top.ihomy.app.nativeclient.features.schedule.ScheduleScreen
import top.ihomy.app.nativeclient.features.settings.SettingsScreen
import top.ihomy.app.nativeclient.features.tasks.TasksScreen
import top.ihomy.app.nativeclient.features.web.WebContainerScreen

// 与 PHONE_TABS 槽位一致(槽位 2 为中心拍摄圆钮,不是页面页签)
const val TAB_HOME = 0
const val TAB_ALBUM = 1
const val CAPTURE_SLOT = 2
const val TAB_SCHEDULE = 3
const val TAB_ME = 4

/** 手机底栏五格:首页 / 相册 / 拍摄(中心圆钮)/ 日程 / 我的,对齐 web utils/mobileTabs.js 默认槽位 */
private data class PhoneTab(val label: String, val icon: ImageVector? = null, val capture: Boolean = false)

private val PHONE_TABS = listOf(
    PhoneTab("首页", Icons.Filled.Home),
    PhoneTab("相册", Icons.Filled.Favorite),
    PhoneTab("拍摄", capture = true),
    PhoneTab("日程", Icons.Filled.DateRange),
    PhoneTab("我的", Icons.Filled.Person),
)

/**
 * 登录后的主壳,按设备拆两套外壳(判据见 [LocalDeviceLayout],对齐 web utils/platform.js):
 * - 手机:仿 web MobileLayout —— 无顶栏页头走页面自绘 48dp 书布/半透条,底部五格常驻 + 中心拍摄圆钮;
 * - 平板:仿 web 暖居桌面外壳 —— 顶栏(家庭名)+ 230dp 侧栏(用户块 + 可折叠分组导航)+ 纸纹主区。
 * 两套外壳共用同一个返回栈与同一批原生页面,二级页与 WebView 长尾容器压栈。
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

    // 平板顶栏/侧栏需要家庭名与模块列表;手机跟导航一致,无需额外拉取
    var modules by remember { mutableStateOf<List<HomeModule>>(emptyList()) }
    var familyName by remember { mutableStateOf("ihomy") }
    var familyDescription by remember { mutableStateOf("") }

    LaunchedEffect(device.isTablet) {
        if (!device.isTablet) return@LaunchedEffect
        runCatching { env.api.get<HomeDashboard>("/home/dashboard") }.onSuccess { modules = it.modules }
        runCatching { env.api.get<List<FamilySummary>>("/auth/families") }.onSuccess { list ->
            list.firstOrNull { it.isCurrent }?.let { current ->
                familyName = current.name.ifBlank { "ihomy" }
            }
        }
    }

    val openWeb: (String, String) -> Unit = { path, title -> stack.add(NativeRoute.Web(path, title)) }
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
        if (!capturing) capturePicker.launch("image/*")
    }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }
    BackHandler(enabled = stack.isEmpty() && device.isPhone && tab != TAB_HOME) { tab = TAB_HOME }

    CompositionLocalProvider(LocalGoHome provides goHome) {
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
                    selected = phoneActiveTab(stack, tab),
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
    }
}

private fun phoneActiveTab(stack: List<NativeRoute>, tab: Int): Int {
    val top = stack.lastOrNull() ?: return tab
    return when (top) {
        is NativeRoute.AlbumDetail, NativeRoute.AlbumList -> TAB_ALBUM
        is NativeRoute.SchedulePage -> TAB_SCHEDULE
        NativeRoute.MePage, NativeRoute.Settings, NativeRoute.Messages, NativeRoute.Notifications -> TAB_ME
        is NativeRoute.Web -> when {
            top.path.startsWith("/album") -> TAB_ALBUM
            top.path.startsWith("/schedule") || top.path.startsWith("/plan") ||
                top.path.startsWith("/reminder") || top.path.startsWith("/anniversary") -> TAB_SCHEDULE
            top.path.startsWith("/home") -> TAB_HOME
            top.path.startsWith("/me") || top.path.startsWith("/settings") -> TAB_ME
            else -> -1
        }
        else -> -1
    }
}

/**
 * 手机底栏,对齐 web MobileTabBar:高 56dp + 底部安全区,暖居书布/浅深色半透底,
 * 顶部 3dp 指示条居中 28dp 叶绿条跟随当前格,中心拍摄圆钮上浮 50dp 渐变圆 + 3dp 栏体色描边。
 */
@Composable
private fun PhoneTabBar(
    selected: Int,
    capturing: Boolean,
    onSelect: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    val captureBorder = if (palette.isDark) palette.card.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.92f)
    Column(modifier = Modifier.fillMaxWidth().clothBackground(palette)) {
        HorizontalDivider(thickness = 1.dp, color = if (palette.isDark) Color.White.copy(alpha = 0.08f) else palette.line)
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
                                modifier = Modifier
                                    .offset(y = (-12).dp)
                                    .size(50.dp)
                                    .shadow(
                                        elevation = 10.dp,
                                        shape = CircleShape,
                                        ambientColor = palette.brand.copy(alpha = 0.5f),
                                        spotColor = palette.brand.copy(alpha = 0.45f),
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
                                    CameraGlyph(color = Color.White, size = 24.dp)
                                }
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                if (spec.icon != null) {
                                    Icon(
                                        imageVector = spec.icon,
                                        contentDescription = spec.label,
                                        tint = tint,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer {
                                                if (active) {
                                                    translationY = -2.dp.toPx()
                                                    scaleX = 1.1f
                                                    scaleY = 1.1f
                                                }
                                            },
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = spec.label,
                                    color = tint,
                                    fontSize = 11.sp,
                                    lineHeight = 12.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraGlyph(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.085f
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.06f, h * 0.28f),
            size = Size(w * 0.88f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = Stroke(width = stroke),
        )
        val bump = Path().apply {
            moveTo(w * 0.30f, h * 0.28f)
            lineTo(w * 0.38f, h * 0.16f)
            lineTo(w * 0.62f, h * 0.16f)
            lineTo(w * 0.70f, h * 0.28f)
        }
        drawPath(
            path = bump,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawCircle(
            color = color,
            radius = w * 0.13f,
            center = Offset(w * 0.5f, h * 0.58f),
            style = Stroke(width = stroke),
        )
    }
}

/**
 * 平板外壳,对齐 web WarmLayout:顶栏(家庭名/简介 + 返回/通知/设置)→ 22dp 圆角 studio 外框
 * (230dp 侧栏:用户块 + 可折叠分组导航;右侧纸纹主区 24dp 内边距)。
 */
@Composable
private fun TabletShell(
    user: AuthUser?,
    familyName: String,
    familyDescription: String,
    modules: List<HomeModule>,
    stack: SnapshotStateList<NativeRoute>,
    onPush: (NativeRoute) -> Unit,
    onPop: () -> Unit,
    onHome: () -> Unit,
    openWeb: (String, String) -> Unit,
    onRootTab: (Int) -> Unit,
) {
    val palette = LocalPalette.current
    val studioShape = RoundedCornerShape(22.dp)
    val studioShadow = if (palette.isWarm && !palette.isDark) Color(0x247A5A3C) else Color(0x33000000)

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
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            // 顶栏
            Row(
                modifier = Modifier.fillMaxWidth().height(44.dp).padding(bottom = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val brandInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .clickable(interactionSource = brandInteraction, indication = null) { onHome() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FamilyLogo(name = familyName, size = 44.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = familyName.ifBlank { "ihomy" },
                            color = palette.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = familyDescription.ifBlank { "家庭内容共享空间" },
                            color = palette.text2,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (stack.isNotEmpty()) {
                    TopBarButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", onPop)
                    Spacer(Modifier.width(10.dp))
                }
                TopBarButton(Icons.Filled.Notifications, "通知") { onPush(NativeRoute.Notifications) }
                Spacer(Modifier.width(10.dp))
                TopBarButton(Icons.Filled.Settings, "设置") { onPush(NativeRoute.Settings) }
            }
            Spacer(Modifier.height(18.dp))

            // studio 外框:左 230dp 侧栏 + 右主区
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(12.dp, studioShape, ambientColor = studioShadow, spotColor = studioShadow)
                    .clip(studioShape)
                    .background(palette.bg)
                    .border(1.dp, palette.border, studioShape),
            ) {
                TabletSidebar(
                    modifier = Modifier.width(230.dp).fillMaxHeight(),
                    user = user,
                    familyName = familyName,
                    modules = modules,
                    activeRoute = stack.lastOrNull(),
                    onHome = onHome,
                    onOpenMe = { if (stack.lastOrNull() != NativeRoute.MePage) onPush(NativeRoute.MePage) },
                    onPickEntry = { entry ->
                        when (val dest = NavCatalog.destinationFor(entry)) {
                            is ModuleDestination.NativeTarget -> when (dest.target) {
                                NativeTabTarget.ALBUM -> onPush(NativeRoute.AlbumList)
                                NativeTabTarget.SCHEDULE -> onPush(NativeRoute.SchedulePage(entry.code))
                                NativeTabTarget.TASKS -> onPush(NativeRoute.Tasks)
                                NativeTabTarget.MEMBERS -> onPush(NativeRoute.Members)
                                NativeTabTarget.SETTINGS -> onPush(NativeRoute.Settings)
                            }
                            is ModuleDestination.WebTarget -> onPush(NativeRoute.Web(dest.path, dest.title))
                        }
                    },
                )
                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(palette.line))
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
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
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletSidebar(
    modifier: Modifier,
    user: AuthUser?,
    familyName: String,
    modules: List<HomeModule>,
    activeRoute: NativeRoute?,
    onHome: () -> Unit,
    onOpenMe: () -> Unit,
    onPickEntry: (ModuleEntry) -> Unit,
) {
    val palette = LocalPalette.current
    val entries = remember(modules) { NavCatalog.entries(modules) }
    val groups = remember(entries) { NavCatalog.groups(entries) }
    var expanded by remember { mutableStateOf(setOf(NavCatalog.GROUP_CONTENT)) }
    val activeCode = activeNavCode(activeRoute)

    Column(modifier = modifier.clothBackground(palette)) {
        val userInteraction = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = userInteraction, indication = null) { onOpenMe() }
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(name = user?.displayName ?: "我", avatarUrl = user?.avatar, size = 38.dp)
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = user?.displayName ?: "我",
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
        HorizontalDivider(thickness = 1.dp, color = palette.line)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 16.dp),
        ) {
            SidebarItem(
                title = "首页",
                active = activeCode == HOME_NAV_CODE,
                onClick = onHome,
            )
            groups.forEach { (category, items) ->
                val open = category in expanded
                val headInteraction = remember(category) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = headInteraction, indication = null) {
                            expanded = if (open) expanded - category else expanded + category
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (open) "⌄" else "›",
                        color = palette.text3,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = NavCatalog.GROUP_LABELS[category] ?: category,
                        color = palette.text3,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                    )
                }
                if (open) {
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
    val fg = if (active) palette.card else palette.text2
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
            .then(
                if (active && palette.isWarm) {
                    Modifier.shadow(
                        elevation = 4.dp,
                        shape = shape,
                        ambientColor = Color(0x337A5A3C),
                        spotColor = Color(0x337A5A3C),
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(if (active) palette.brand else Color.Transparent)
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
                .clip(CircleShape)
                .background(fg.copy(alpha = 0.7f)),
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
private fun FamilyLogo(name: String, size: Dp) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .size(size)
            .shadow(6.dp, RoundedCornerShape(14.dp), ambientColor = Color(0x337A5A3C), spotColor = Color(0x337A5A3C))
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(palette.brand, palette.primary))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.take(1).ifBlank { "i" },
            color = palette.brandText,
            fontSize = (size.value * 0.42f).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun TopBarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.text2,
            modifier = Modifier.size(18.dp),
        )
    }
}
