package top.ihomy.app.nativeclient.features.main

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.compose.ui.window.Dialog
import top.ihomy.app.nativeclient.features.health.HealthSharedScreen
import top.ihomy.app.nativeclient.features.tools.WorldTimeScreen
import top.ihomy.app.nativeclient.features.tools.UnitToolScreen
import top.ihomy.app.nativeclient.features.tools.PdfConverterScreen
import top.ihomy.app.nativeclient.features.tools.MindMapListScreen
import top.ihomy.app.nativeclient.features.tools.MindMapEditorScreen
import top.ihomy.app.nativeclient.features.tools.MarkdownReaderScreen
import top.ihomy.app.nativeclient.features.tools.LoanCalculatorScreen
import top.ihomy.app.nativeclient.features.tools.ImageToolScreen
import top.ihomy.app.nativeclient.features.tools.FileToolScreen
import top.ihomy.app.nativeclient.features.tools.ColorToolScreen
import top.ihomy.app.nativeclient.features.tools.AlmanacScreen
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick as onSemanticClick
import androidx.compose.ui.semantics.onLongClick as onSemanticLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import top.ihomy.app.nativeclient.core.design.mobileBar
import androidx.compose.runtime.setValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.R
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.PublicShareTarget
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalGoHome
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.LocalOpenWebVersion
import top.ihomy.app.nativeclient.core.design.LocalMobileTabHasActive
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.WarmBlobColor
import top.ihomy.app.nativeclient.core.design.WarmModeToggle
import top.ihomy.app.nativeclient.core.design.clothBackground
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.features.settings.WarmDesktopBackground
import top.ihomy.app.nativeclient.core.models.HomeDashboard
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.album.hasCameraApp
import top.ihomy.app.nativeclient.features.album.rememberCameraCapture
import top.ihomy.app.nativeclient.features.album.uploadCameraPhoto
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.achievements.AchievementsScreen
import top.ihomy.app.nativeclient.features.ai.AiPlaygroundScreen
import top.ihomy.app.nativeclient.features.album.AlbumDetailScreen
import top.ihomy.app.nativeclient.features.album.AlbumListScreen
import top.ihomy.app.nativeclient.features.album.AlbumSharedScreen
import top.ihomy.app.nativeclient.features.album.LocalAlbumBrowse
import top.ihomy.app.nativeclient.features.album.rememberAlbumBrowseState
import top.ihomy.app.nativeclient.features.announcement.AnnouncementScreen
import top.ihomy.app.nativeclient.features.blog.BlogDetailScreen
import top.ihomy.app.nativeclient.features.blog.BlogEditScreen
import top.ihomy.app.nativeclient.features.blog.BlogListScreen
import top.ihomy.app.nativeclient.features.book.BookScreen
import top.ihomy.app.nativeclient.features.chat.ChatGlobalHost
import top.ihomy.app.nativeclient.features.chat.ChatScreen
import top.ihomy.app.nativeclient.features.chat.ChatNavState
import top.ihomy.app.nativeclient.features.chat.LocalChatController
import top.ihomy.app.nativeclient.features.cinema.CinemaDetailScreen
import top.ihomy.app.nativeclient.features.cinema.CinemaMediaDetailDialog
import top.ihomy.app.nativeclient.features.cinema.CinemaScreen
import top.ihomy.app.nativeclient.features.diary.DiaryBookScreen
import top.ihomy.app.nativeclient.features.diary.DiaryEditScreen
import top.ihomy.app.nativeclient.features.diary.DiaryListScreen
import top.ihomy.app.nativeclient.features.health.HealthScreen
import top.ihomy.app.nativeclient.features.help.HelpScreen
import top.ihomy.app.nativeclient.features.home.DailyMorningOverlay
import top.ihomy.app.nativeclient.features.home.HomeScreen
import top.ihomy.app.nativeclient.features.home.LocalMorningSchedule
import top.ihomy.app.nativeclient.features.home.PublicHome
import top.ihomy.app.nativeclient.features.home.homeGet
import top.ihomy.app.nativeclient.features.games.GamesScreen
import top.ihomy.app.nativeclient.features.home.RecentlyActiveCard
import top.ihomy.app.nativeclient.features.iot.IotScreen
import top.ihomy.app.nativeclient.features.item.ItemScreen
import top.ihomy.app.nativeclient.features.item.LocalItemEditorFocus
import top.ihomy.app.nativeclient.features.kitchen.KitchenIngredientsScreen
import top.ihomy.app.nativeclient.features.kitchen.KitchenScreen
import top.ihomy.app.nativeclient.features.kitchen.RecipeDetailScreen
import top.ihomy.app.nativeclient.features.kitchen.RecipeEditScreen
import top.ihomy.app.nativeclient.features.library.LibraryDetailScreen
import top.ihomy.app.nativeclient.features.library.LibraryEditScreen
import top.ihomy.app.nativeclient.features.library.LibraryListScreen
import top.ihomy.app.nativeclient.features.library.LibraryReaderScreen
import top.ihomy.app.nativeclient.features.me.MeScreen
import top.ihomy.app.nativeclient.features.members.MembersScreen
import top.ihomy.app.nativeclient.features.messages.MessagesScreen
import top.ihomy.app.nativeclient.features.messages.NotificationsScreen
import top.ihomy.app.nativeclient.features.music.MusicGlobalMiniPlayer
import top.ihomy.app.nativeclient.features.music.MusicScreen
import top.ihomy.app.nativeclient.features.points.PointsScreen
import top.ihomy.app.nativeclient.features.recycle.RecycleScreen
import top.ihomy.app.nativeclient.features.schedule.ScheduleScreen
import top.ihomy.app.nativeclient.features.settings.AmbientLightLayer
import top.ihomy.app.nativeclient.features.settings.AutomaticScreensaver
import top.ihomy.app.nativeclient.features.settings.FeatureGates
import top.ihomy.app.nativeclient.features.settings.isModuleEnabled
import top.ihomy.app.nativeclient.features.settings.isPathEnabled
import top.ihomy.app.nativeclient.features.settings.LocalWindowDesk
import top.ihomy.app.nativeclient.features.settings.WindowDeskScene
import top.ihomy.app.nativeclient.features.settings.WindowDeskLayer
import top.ihomy.app.nativeclient.features.settings.PhoneWindowDesk
import top.ihomy.app.nativeclient.features.settings.activeDeskPrefs
import top.ihomy.app.nativeclient.features.settings.rememberFeatureGates
import top.ihomy.app.nativeclient.features.settings.SettingsScreen
import top.ihomy.app.nativeclient.features.shared.SharedScreen
import top.ihomy.app.nativeclient.features.storage.FileBrowseScreen
import top.ihomy.app.nativeclient.features.storage.StorageScreen
import top.ihomy.app.nativeclient.features.tasks.TasksScreen
import top.ihomy.app.nativeclient.features.tools.ToolsScreen
import top.ihomy.app.nativeclient.features.tree.TreeScreen
import top.ihomy.app.nativeclient.features.share.ShareInboxScreen
import top.ihomy.app.nativeclient.platform.ShareInboxManager
import top.ihomy.app.nativeclient.features.vault.VaultScreen
import top.ihomy.app.nativeclient.features.web.WebContainerScreen
import top.ihomy.app.nativeclient.features.weather.WeatherScreen
import top.ihomy.app.nativeclient.features.wish.WishScreen

/**
 * 登录后的主壳,按设备拆两套外壳(判据见 [LocalDeviceLayout],对齐 web utils/platform.js):
 * - 手机:仿 web MobileLayout —— 首页/更多/我的三 Tab 外壳 + 五格底栏（第 3、4 格可换）(长按编辑、账号同步),
 *   其余底栏功能直接压入原生页面栈;仅命中入口路径时高亮。
 * - 平板:仿 web WarmLayout —— 顶栏(品牌 + 返回 + 晨暮开关)+ 230dp 侧栏(用户块 + 可折叠分组导航)
 *   + 暖居折纸外框 studio 与纸纹主区。
 */
@Composable
fun MainShell(
    user: AuthUser?,
    deepLinkRaw: String? = null,
    deepLinkTick: Int = 0,
    shareTick: Int = 0,
    publicShare: PublicShareTarget? = null,
    onPublicShareHandled: (PublicShareTarget) -> Unit = {},
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val stack = remember(user?.id, user?.familyId) { mutableStateListOf<NativeRoute>() }
    var shellTab by rememberSaveable(user?.id, user?.familyId) { mutableStateOf("home") }
    val browseState = key(user?.id, user?.familyId) { rememberSaveableStateHolder() }
    val rootScroll = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    var capturing by remember { mutableStateOf(false) }
    val mobileTabsState = rememberMobileTabsState(env, user != null)
    val hasOps = user?.role == "OWNER" || user?.isOps == true

    val gates = rememberFeatureGates(user?.id)
    var allModules by remember { mutableStateOf<List<HomeModule>>(emptyList()) }
    val modules = remember(allModules, gates) { allModules.filter { isModuleEnabled(gates, it.code) } }
    var familyName by remember { mutableStateOf("ihomy") }
    var familyDescription by remember { mutableStateOf("") }
    var familyCover by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { env.api.get<HomeDashboard>("/home/dashboard") }.onSuccess { allModules = it.modules }
        runCatching { env.api.get<List<FamilySummary>>("/auth/families") }.onSuccess { list ->
            list.firstOrNull { it.isCurrent }?.let { current ->
                familyName = current.name.ifBlank { "ihomy" }
                familyCover = current.coverImage
            }
        }
    }

    val tabCandidates = remember(modules, hasOps, gates) {
        buildMobileTabCandidates(modules, hasOps).filter {
            isModuleEnabled(gates, it.code) && (!it.capture || isModuleEnabled(gates, "album"))
        }
    }
    val mobileTabs = mobileTabsState.tabs(tabCandidates)

    fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }
    val goHome: () -> Unit = {
        stack.clear()
        shellTab = "home"
    }
    fun pushRoute(route: NativeRoute) {
        if (!isPathEnabled(gates, routePathOf(route))) {
            Toast.makeText(context, "此功能已在本机隐藏", Toast.LENGTH_SHORT).show()
            return
        }
        NativeRoutes.push(stack, route)
    }
    val openWeb: (String, String) -> Unit = { path, title ->
        val cleanPath = path.substringBefore('#').substringBefore('?').trimEnd('/')
        if (cleanPath.isEmpty() || cleanPath == "/home") {
            goHome()
        } else {
            pushRoute(NativeRoutes.routeFor(path, title, isOps = user?.isOps == true, pureOps = user?.role == "OPS"))
        }
    }
    // 系统分享进来的内容:登录后压入 /share 收件页;已在收件页时按新 receivedAt 刷新
    LaunchedEffect(shareTick, user?.id) {
        if (user == null) return@LaunchedEffect
        val pending = runCatching { ShareInboxManager.pending(context) }.getOrNull() ?: return@LaunchedEffect
        if (!pending.has) return@LaunchedEffect
        val route = NativeRoute.Share(pending.receivedAt)
        if (stack.lastOrNull() is NativeRoute.Share) stack[stack.lastIndex] = route else pushRoute(route)
    }
    // 公开分享沿用只读路由和本机功能开关，保留原返回栈。content/file 地址由系统分享入口处理。
    LaunchedEffect(deepLinkTick, user?.id) {
        if (user == null) return@LaunchedEffect
        if (publicShare != null) {
            pushRoute(NativeRoutes.forPublicShare(publicShare))
            onPublicShareHandled(publicShare)
            return@LaunchedEffect
        }
        val raw = deepLinkRaw ?: return@LaunchedEffect
        val path = parseDeepLinkPath(raw) ?: return@LaunchedEffect
        val cleanPath = path.substringBefore('?').substringBefore('#').trimEnd('/').ifEmpty { "/" }
        if (cleanPath == "/" || cleanPath == "/home") {
            goHome()
            return@LaunchedEffect
        }
        if (cleanPath == "/login" || cleanPath == "/reset-password") return@LaunchedEffect
        if (cleanPath == "/share" && stack.lastOrNull() is NativeRoute.Share) return@LaunchedEffect
        openWeb(path, "")
    }
    fun openRootTab(index: Int) {
        if (index == TAB_HOME) {
            goHome()
            return
        }
        val target = when (index) {
            TAB_ALBUM -> NativeRoute.AlbumList()
            TAB_SCHEDULE -> NativeRoute.SchedulePage("plan")
            TAB_ME -> NativeRoute.MePage
            else -> null
        }
        if (target == null) goHome() else pushRoute(target)
    }

    suspend fun uploadCapture(upload: suspend () -> Int) {
        if (capturing) return
        capturing = true
        try {
            val count = upload()
            Toast.makeText(context, "已上传 $count 张到「$QUICK_ALBUM_NAME」", Toast.LENGTH_SHORT).show()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Toast.makeText(context, (e as? ApiError)?.userMessage ?: "上传失败，请稍后重试", Toast.LENGTH_SHORT).show()
        } finally {
            capturing = false
        }
    }
    val capturePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) scope.launch { uploadCapture { quickCaptureUpload(context, env, uris) } }
    }
    val takePhoto = rememberCameraCapture { file ->
        uploadCapture {
            uploadCameraPhoto(env, quickAlbumId(env), file)
            1
        }
    }
    val runCapture: () -> Unit = {
        if (user == null) {
            Toast.makeText(context, "登录后才能拍照上传", Toast.LENGTH_SHORT).show()
        } else if (!capturing) {
            if (hasCameraApp(context)) takePhoto() else capturePicker.launch("image/*")
        }
    }
    val pickMobileTab: (MobileTabItem) -> Unit = { item ->
        when {
            item.capture -> runCapture()
            item.shellTab != null -> {
                if (shellTab == item.shellTab && stack.isEmpty()) rootScroll.tryEmit(Unit)
                stack.clear()
                shellTab = item.shellTab
            }
            item.path.isNotBlank() && item.path != stack.lastOrNull()?.let(::routePathOf) -> openWeb(item.path, item.title)
        }
    }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }
    BackHandler(enabled = stack.isEmpty() && device.isPhone && shellTab != "home") { shellTab = "home" }

    val top = stack.lastOrNull()
    // Vue 的 history.pushState 不会改变 Compose 返回栈，从大厅进入游戏时同步切换外壳。
    var webPath by remember(top) { mutableStateOf<String?>(null) }
    val routePath = webPath ?: top?.let(::routePathOf) ?: "/home"
    val kitchenOrTouch = NativeRoutes.isKitchenOrTouch(routePath)
    val activeCode = when {
        !device.isPhone -> ""
        top == null -> shellTab
        else -> phoneActiveCode(routePath, mobileTabs)
    }
    val routeName = stack.lastOrNull()?.let { routeTitleOf(it) } ?: "Home"
    val immersive = top is NativeRoute.LibraryReader || NativeRoutes.isImmersive(routePath)
    val itemFocus = remember(top) { mutableStateOf(false) }
    val editingPlan = top is NativeRoute.Item && itemFocus.value
    val hideTabBar = immersive || editingPlan || routePath == "/login" || routePath == "/reset-password"
    val morePull = remember(device.isPhone, hideTabBar, user?.id, user?.familyId) { MorePullState() }

    LaunchedEffect(gates, routePath) {
        // 开关变更同时清理返回栈。站内 WebView 的 history.pushState 也须应用相同限制。
        if (webPath != null && !isPathEnabled(gates, routePath) && stack.lastOrNull() == top) pop()
        stack.removeAll { !isPathEnabled(gates, routePathOf(it)) }
    }

    // 返回相册时沿用选中项和筛选，退出这段导航或切换家庭时一起释放。
    val albumBrowse = if (stack.any { it is NativeRoute.AlbumList }) {
        key(user?.id, user?.familyId) { rememberAlbumBrowseState() }
    } else null
    CompositionLocalProvider(
        LocalItemEditorFocus provides itemFocus,
        LocalAlbumBrowse provides albumBrowse,
        LocalNavGates provides gates,
        LocalWindowDesk provides remember(user?.id, user?.familyId) { WindowDeskScene() },
        LocalBrowseState provides browseState,
        LocalRootScrollRequest provides rootScroll,
        LocalGoHome provides goHome,
        LocalOpenTabEditor provides if (device.isPhone) ({ mobileTabsState.editorOpen = true }) else null,
        LocalOpenWebVersion provides { path, title -> pushRoute(NativeRoute.Web(path, title)) },
        LocalMorningSchedule provides { openWeb("/plan", "日程提醒") },
        LocalWebPathChanged provides { path -> webPath = path },
        // 跨手机/平板断点时迁移同一个菜谱页面，保留系统相机回调、步骤草稿和跟做计时。
        LocalRecipeHost provides remember(top) { movableContentOf<@Composable () -> Unit> { it() } },
        LocalMobileTabHasActive provides (hideTabBar || activeCode.isNotEmpty()),
    ) {
        ChatGlobalHost(
            onOpenWeb = openWeb,
            modifier = Modifier.fillMaxSize(),
            standalone = editingPlan || kitchenOrTouch || top is NativeRoute.AiPlayground || NativeRoutes.isStandalone(routePath) || !isModuleEnabled(gates, "chat"),
            immersive = immersive,
            routePath = routePath,
            routeName = routeName,
        ) {
            if (device.isPhone) {
                Column(modifier = Modifier.fillMaxSize().paperGround(palette, home = stack.isEmpty() && shellTab == "home")) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        PhoneContent(
                            user = user,
                            shellTab = shellTab,
                            onShowAll = { shellTab = "more" },
                            modules = modules,
                            hasOps = hasOps,
                            stack = stack,
                            onPush = ::pushRoute,
                            onPop = { pop() },
                            onHome = goHome,
                            openWeb = openWeb,
                            onOpenTabEditor = { mobileTabsState.editorOpen = true },
                        )
                        // 双栏缩成单栏时仍是列表路由。按照片详情处理，避免边缘物件截走照片菜单的点击。
                        val photoPanel = top is NativeRoute.AlbumList && albumBrowse?.opened?.value == true
                        if (!photoPanel && !kitchenOrTouch && user != null && user.role != "OPS" && !hideTabBar && webPath == null &&
                            !mobileTabsState.editorOpen && !capturing && !ChatNavState.floatPanelOpen &&
                            LocalChatController.current?.callInCall != true
                        ) {
                            PhoneWindowDesk(user, modules, if (top == null) "/$shellTab" else routePath, openWeb)
                        }
                        if (!immersive && !editingPlan) MusicGlobalMiniPlayer(
                            onOpenMusic = {
                                pushRoute(NativeRoute.Music)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (!hideTabBar) {
                        PhoneTabBar(
                            tabs = mobileTabs,
                            activeCode = activeCode,
                            capturing = capturing,
                            onPick = pickMobileTab,
                            pull = morePull,
                            onEdit = { mobileTabsState.editorOpen = true },
                        )
                    }
                }
                if (mobileTabsState.editorOpen) {
                    MobileTabEditorSheet(
                        candidates = tabCandidates,
                        codes = mobileTabsState.normalized(tabCandidates),
                        tabs = mobileTabs,
                        onAssign = { index, code -> mobileTabsState.assign(index, code, tabCandidates) },
                        onReset = { mobileTabsState.reset(tabCandidates) },
                        onDismiss = { mobileTabsState.editorOpen = false },
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    TabletShell(
                        user = user,
                        immersive = immersive,
                        familyName = familyName,
                        familyDescription = familyDescription,
                        familyCover = familyCover,
                        modules = modules,
                        hasOps = hasOps,
                        stack = stack,
                        onPush = ::pushRoute,
                        onPop = { pop() },
                        onHome = goHome,
                        openWeb = openWeb,
                        onRootTab = { openRootTab(it) },
                    )
                    MusicGlobalMiniPlayer(
                        onOpenMusic = {
                            pushRoute(NativeRoute.Music)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            val overlayBusy = morePull.phase != PullPhase.Idle || immersive || editingPlan || mobileTabsState.editorOpen || capturing ||
                ChatNavState.floatPanelOpen || LocalChatController.current?.callInCall == true
            val showMorning = top == null && shellTab == "home" && deepLinkRaw == null && !overlayBusy
            var morningVisible by remember(showMorning) { mutableStateOf(false) }
            if (showMorning) {
                DailyMorningOverlay(
                    onOpenSchedule = { openWeb("/plan", "日程提醒") },
                    onVisibilityChange = { morningVisible = it },
                )
            }
            AmbientLightLayer(routePath = routePath, suppressed = overlayBusy || morningVisible)
            AutomaticScreensaver(routePath = routePath, suppressed = overlayBusy || morningVisible)
            if (device.isPhone && !hideTabBar) MorePullPanel(morePull, modules, hasOps, openWeb)
        }
    }
}

@Composable
private fun PhoneContent(
    user: AuthUser?,
    shellTab: String,
    onShowAll: () -> Unit,
    modules: List<HomeModule>,
    hasOps: Boolean,
    stack: SnapshotStateList<NativeRoute>,
    onPush: (NativeRoute) -> Unit,
    onPop: () -> Unit,
    onHome: () -> Unit,
    openWeb: (String, String) -> Unit,
    onOpenTabEditor: () -> Unit,
) {
    val top = stack.lastOrNull()
    if (top != null) {
        RouteScreen(
            route = top,
            user = user,
            onBack = onPop,
            onPush = onPush,
            onHome = onHome,
            openWeb = openWeb,
        )
        return
    }
    LocalBrowseState.current.SaveableStateProvider("root-$shellTab") {
        when (shellTab) {
            "more" -> MobileMoreScreen(
                modules = modules,
                hasOps = hasOps,
                onPickPath = { path, title -> openWeb(path, title) },
            )
            "me" -> MeScreen(
                user = user,
                onOpenMembers = { onPush(NativeRoute.Members) },
                onOpenSettings = { onPush(NativeRoute.Settings()) },
                onOpenMessages = { onPush(NativeRoute.Messages) },
                onOpenWeb = openWeb,
                onOpenTabEditor = onOpenTabEditor,
            )
            else -> HomeScreen(
                user = user,
                modules = modules,
                onOpenWeb = openWeb,
                onOpenTab = { if (it == TAB_MORE) onShowAll() },
                onOpenTasks = { onPush(NativeRoute.Tasks) },
                onOpenMembers = { onPush(NativeRoute.Members) },
                onOpenSettings = { onPush(NativeRoute.Settings()) },
                onOpenNotifications = { onPush(NativeRoute.Notifications) },
            )
        }
    }
}

internal val LocalRootScrollRequest = staticCompositionLocalOf { MutableSharedFlow<Unit>() }
private val LocalBrowseState = staticCompositionLocalOf<SaveableStateHolder> { error("Missing shell state") }
internal val LocalNavGates = staticCompositionLocalOf { FeatureGates(emptyMap(), "normal") }
private val LocalOpenTabEditor = staticCompositionLocalOf<(() -> Unit)?> { null }
private val LocalWebPathChanged = staticCompositionLocalOf<(String) -> Unit> { {} }
private val LocalRecipeHost = staticCompositionLocalOf<@Composable (@Composable () -> Unit) -> Unit> { { it() } }

@Composable
private fun RouteScreen(
    route: NativeRoute,
    user: AuthUser?,
    onBack: () -> Unit,
    onPush: (NativeRoute) -> Unit,
    onHome: () -> Unit,
    openWeb: (String, String) -> Unit,
) = key(route) {
    val routeGates by rememberUpdatedState(LocalNavGates.current)
    when (route) {
        is NativeRoute.Web -> WebContainerScreen(
            path = route.path,
            title = route.title,
            onBack = onBack,
            onPathChanged = LocalWebPathChanged.current,
            onTouchCook = { id ->
                val enabled = isPathEnabled(routeGates, "/kitchen/recipe/$id")
                if (enabled) onPush(NativeRoute.RecipeDetail(id, fromTag = true))
                enabled
            },
        )
        is NativeRoute.Share -> ShareInboxScreen(
            refreshKey = route.receivedAt,
            onBack = onBack,
            onDone = { path ->
                onBack()
                if (path == "/" || path == "/home" || path.isBlank()) {
                    onHome()
                } else {
                    val title = when {
                        path.startsWith("/album/") -> "相册"
                        path == "/wish" -> "愿望"
                        path == "/diary" -> "日记"
                        path == "/cinema" -> "放映厅"
                        path == "/library" -> "图书"
                        else -> ""
                    }
                    onPush(NativeRoutes.routeFor(path, title))
                }
            },
        )
        is NativeRoute.AlbumDetail -> AlbumDetailScreen(
            albumId = route.albumId,
            initialName = route.name,
            photoKey = route.photoKey,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        is NativeRoute.AlbumList -> LocalBrowseState.current.SaveableStateProvider("album") {
            AlbumListScreen(
                onBack = onBack,
                onOpenAlbum = { album -> onPush(NativeRoute.AlbumDetail(album.id, album.name)) },
                onOpenWeb = openWeb,
                initialCascade = route.openCascade,
            )
        }
        is NativeRoute.AlbumShared -> AlbumSharedScreen(
            token = route.token,
            photoKey = route.photoKey,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        is NativeRoute.SchedulePage -> ScheduleScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenTasks = { onPush(NativeRoute.Tasks) },
            initialTab = route.tab,
            initialDate = route.date,
            initialFocus = route.focus,
            initialNew = route.isNew,
            initialKind = route.kind,
            initialKindId = route.kindId,
            initialType = route.type,
        )
        NativeRoute.Tasks -> TasksScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Members -> MembersScreen(onBack = onBack, onOpenWeb = openWeb, onOpenTree = { onPush(NativeRoute.Tree) })
        NativeRoute.Notifications -> NotificationsScreen(onBack = onBack, onOpenWeb = openWeb)
        is NativeRoute.Settings -> SettingsScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            initialTab = route.tab,
            onOpenFiles = { onPush(NativeRoute.StorageFiles) },
        )
        NativeRoute.Messages -> MessagesScreen(
            onOpenWeb = openWeb,
            onOpenNotifications = { onPush(NativeRoute.Notifications) },
            onBack = onBack,
        )
        NativeRoute.MePage -> MeScreen(
            user = user,
            onOpenMembers = { onPush(NativeRoute.Members) },
            onOpenSettings = { onPush(NativeRoute.Settings()) },
            onOpenMessages = { onPush(NativeRoute.Messages) },
            onOpenWeb = openWeb,
            onOpenTabEditor = LocalOpenTabEditor.current,
        )
        is NativeRoute.Announcement -> AnnouncementScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            initialHid = route.hid,
            initialHomeId = route.homeId,
        )
        NativeRoute.Points -> PointsScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Achievements -> AchievementsScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Recycle -> RecycleScreen(onBack = onBack, onOpenWeb = openWeb)
        is NativeRoute.Wish -> WishScreen(onBack = onBack, onOpenWeb = openWeb, initialShopping = route.shopping)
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
        is NativeRoute.AiPlayground -> AiPlaygroundScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            initialAnchor = route.anchor,
        )
        is NativeRoute.Games -> GamesScreen(
            category = route.category,
            onBack = onBack,
            onOpen = openWeb,
        )
        NativeRoute.Tools -> ToolsScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenAi = { onPush(NativeRoute.AiPlayground()) },
            onOpenTool = { code, id -> onPush(NativeRoute.Tool(code, id)) },
        )
        is NativeRoute.Tool -> when (route.code) {
            "mindmap" -> if (route.id == null) {
                MindMapListScreen(
                    onBack = onBack,
                    onOpenEditor = { id -> onPush(NativeRoute.Tool("mindmap", id)) },
                    onOpenWeb = openWeb,
                )
            } else {
                MindMapEditorScreen(
                    id = route.id,
                    onBack = onBack,
                    onOpenWeb = openWeb,
                )
            }
            "pdf" -> PdfConverterScreen(onBack = onBack, onOpenWeb = openWeb)
            "image" -> ImageToolScreen(onBack = onBack, onOpenWeb = openWeb)
            "file" -> FileToolScreen(onBack = onBack, onOpenWeb = openWeb)
            "color" -> ColorToolScreen(onBack = onBack, onOpenWeb = openWeb)
            "unit" -> UnitToolScreen(onBack = onBack, onOpenWeb = openWeb)
            "world-time" -> WorldTimeScreen(onBack = onBack, onOpenWeb = openWeb)
            "almanac" -> AlmanacScreen(onBack = onBack, onOpenWeb = openWeb)
            "markdown" -> MarkdownReaderScreen(onBack = onBack, onOpenWeb = openWeb)
            "loan" -> LoanCalculatorScreen(
                onBack = onBack,
                onOpenWeb = openWeb,
                onGoLogin = { openWeb("/login", "登录") },
            )
            else -> WebContainerScreen(
                path = "/tools/${route.code}",
                title = route.code,
                onBack = onBack,
                onPathChanged = LocalWebPathChanged.current,
            )
        }
        NativeRoute.Tree -> TreeScreen(onBack = onBack, onOpenWeb = openWeb, onOpenMembers = { onPush(NativeRoute.Members) })
        NativeRoute.Kitchen -> KitchenScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenRecipe = { id -> onPush(NativeRoute.RecipeDetail(id)) },
            onOpenIngredients = { onPush(NativeRoute.KitchenIngredients) },
            onOpenEdit = { id -> onPush(NativeRoute.RecipeEdit(id)) },
        )
        NativeRoute.KitchenIngredients -> KitchenIngredientsScreen(onBack = onBack, onOpenWeb = openWeb)
        is NativeRoute.RecipeDetail -> LocalRecipeHost.current.invoke {
            RecipeDetailScreen(
                recipeId = route.recipeId,
                fromTag = route.fromTag,
                onBack = onBack,
                onOpenWeb = openWeb,
                onEdit = { onPush(NativeRoute.RecipeEdit(route.recipeId)) },
            )
        }
        is NativeRoute.RecipeEdit -> LocalRecipeHost.current.invoke {
            RecipeEditScreen(
                recipeId = route.recipeId,
                onBack = onBack,
                onOpenWeb = openWeb,
            )
        }
        is NativeRoute.Health -> HealthScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            initialTab = route.tab,
            initialMetric = route.metric,
        )
        is NativeRoute.HealthShared -> HealthSharedScreen(
            token = route.token,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        is NativeRoute.LibraryList -> LibraryListScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenBook = { id -> onPush(NativeRoute.LibraryDetail(id)) },
            onOpenEdit = { id -> onPush(NativeRoute.LibraryEdit(id)) },
            initialBookId = route.initialBookId,
        )
        is NativeRoute.LibraryDetail -> LibraryDetailScreen(
            bookId = route.bookId,
            onBack = onBack,
            onOpenWeb = openWeb,
            onRead = { onPush(NativeRoute.LibraryReader(route.bookId)) },
            onEdit = { onPush(NativeRoute.LibraryEdit(route.bookId)) },
        )
        is NativeRoute.LibraryEdit -> LibraryEditScreen(
            bookId = route.bookId,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        is NativeRoute.LibraryReader -> LibraryReaderScreen(
            bookId = route.bookId,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        is NativeRoute.Item -> ItemScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            initialSearch = route.search,
            initialMap = route.map,
            initialItemId = route.itemId,
        )
        is NativeRoute.Book -> BookScreen(onBack = onBack, onOpenWeb = openWeb, initialTab = route.tab, initialIntent = route.intent)
        is NativeRoute.Chat -> ChatScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            initialPeerId = route.peerId,
        )
        NativeRoute.Music -> MusicScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Weather -> WeatherScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenAiPlayground = { anchor -> onPush(NativeRoute.AiPlayground(anchor)) },
        )
        NativeRoute.StorageFiles -> FileBrowseScreen(onBack = onBack, onOpenWeb = openWeb)
        NativeRoute.Cinema -> CinemaScreen(
            onBack = onBack,
            onOpenWeb = openWeb,
            onOpenVideo = { id -> onPush(NativeRoute.CinemaDetail(id)) },
        )
        is NativeRoute.CinemaMediaDetail -> CinemaMediaDetailDialog(
            itemId = route.itemId,
            initialEpisodeId = route.episodeId,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
        is NativeRoute.CinemaDetail -> CinemaDetailScreen(
            itemId = route.itemId,
            onBack = onBack,
            onOpenWeb = openWeb,
        )
    }
}

/**
 * 当前高亮槽位,对齐 web MobileLayout.activeCode + isMobileTabActive:
 * 只有路由命中某个页签路径(或前缀,详情页也算)才点亮;设置/消息/成员/任务等模块页保持全不亮。
 */
private const val TAB_HOME = 0
private const val TAB_ALBUM = 1
private const val TAB_SCHEDULE = 2
internal const val TAB_MORE = 3
private const val TAB_ME = 4

/** 当前路由对应的站内路径,用于底栏高亮、沉浸判定与登录/重置页隐藏底栏。 */
private fun routePathOf(route: NativeRoute): String = when (route) {
    is NativeRoute.AlbumDetail -> "/album/${route.albumId}"
    is NativeRoute.Web -> route.path.substringBefore('?').substringBefore('#').ifBlank { "/" }
    is NativeRoute.SchedulePage -> when (route.code) {
        "anniversary" -> "/anniversary"
        "reminder" -> "/reminder"
        else -> "/plan"
    }
    is NativeRoute.AlbumList -> if (route.openCascade) "/album?cascade=1" else "/album"
    is NativeRoute.AlbumShared -> "/album/shared/${route.token}"
    is NativeRoute.Share -> "/share"
    NativeRoute.Messages -> "/messages"
    NativeRoute.Members -> "/member"
    NativeRoute.Notifications -> "/notification"
    is NativeRoute.Settings -> "/settings"
    NativeRoute.Tasks -> "/task"
    NativeRoute.MePage -> "/me"
    is NativeRoute.Announcement -> "/announcement"
    NativeRoute.Points -> "/points"
    NativeRoute.Achievements -> "/achievements"
    NativeRoute.Recycle -> "/recycle"
    is NativeRoute.Wish -> "/wish"
    NativeRoute.BlogList -> "/blog"
    is NativeRoute.BlogDetail -> "/blog/${route.blogId}"
    is NativeRoute.BlogEdit -> if (route.blogId != null) "/blog/edit/${route.blogId}" else "/blog/edit"
    NativeRoute.DiaryList -> "/diary"
    is NativeRoute.DiaryBook -> "/diary/book/${route.authorId}"
    is NativeRoute.DiaryEdit -> if (route.diaryId != null) "/diary/edit/${route.diaryId}" else "/diary/edit"
    NativeRoute.Iot -> "/iot"
    is NativeRoute.Vault -> "/vault"
    NativeRoute.Shared -> "/shared"
    is NativeRoute.Help -> "/help"
    NativeRoute.Tree -> "/tree"
    is NativeRoute.Chat -> "/chat"
    NativeRoute.Kitchen -> "/kitchen"
    NativeRoute.KitchenIngredients -> "/kitchen/ingredients"
    is NativeRoute.RecipeDetail -> "/kitchen/recipe/${route.recipeId}"
    is NativeRoute.RecipeEdit -> if (route.recipeId != null) "/kitchen/recipe/${route.recipeId}/edit" else "/kitchen/recipe/new"
    NativeRoute.StorageFiles -> "/storage/files"
    is NativeRoute.Health -> "/health"
    is NativeRoute.HealthShared -> "/health/shared/${route.token}"
    is NativeRoute.Item -> "/item"
    is NativeRoute.LibraryList -> "/library"
    is NativeRoute.LibraryEdit -> if (route.bookId != null) "/library/edit/${route.bookId}" else "/library/edit"
    is NativeRoute.LibraryDetail -> "/library/${route.bookId}"
    is NativeRoute.LibraryReader -> "/library/${route.bookId}/read"
    is NativeRoute.Book -> "/book"
    NativeRoute.Weather -> "/weather"
    is NativeRoute.Games -> "/games"
    NativeRoute.Tools -> "/tools"
    is NativeRoute.Tool -> if (route.id != null) "/tools/${route.code}/${route.id}" else "/tools/${route.code}"
    is NativeRoute.AiPlayground -> "/tools/ai-playground"
    NativeRoute.Music -> "/music"
    NativeRoute.Cinema -> "/cinema"
    is NativeRoute.CinemaDetail -> "/cinema/${route.itemId}"
    is NativeRoute.CinemaMediaDetail -> "/cinema/${route.itemId}"
}

private fun routeTitleOf(route: NativeRoute): String = when (route) {
    is NativeRoute.Web -> route.title
    is NativeRoute.AlbumDetail -> route.name.ifBlank { "相册" }
    is NativeRoute.SchedulePage -> when (route.code) {
        "anniversary" -> "纪念日"
        "reminder" -> "提醒"
        else -> "计划"
    }
    is NativeRoute.AlbumList -> "相册"
    is NativeRoute.AlbumShared -> "相册详情"
    is NativeRoute.Share -> "分享到家庭"
    NativeRoute.Messages -> "消息"
    NativeRoute.Members -> "家庭成员"
    NativeRoute.Notifications -> "通知"
    is NativeRoute.Settings -> "设置"
    NativeRoute.Tasks -> "任务悬赏"
    NativeRoute.MePage -> "我的"
    is NativeRoute.Announcement -> "家庭公告"
    NativeRoute.Points -> "积分商城"
    NativeRoute.Achievements -> "成就墙"
    NativeRoute.Recycle -> "回收站"
    is NativeRoute.Wish -> "愿望单"
    NativeRoute.BlogList -> "博客"
    is NativeRoute.BlogDetail -> route.title
    is NativeRoute.BlogEdit -> "编辑博客"
    NativeRoute.DiaryList -> "日记本"
    is NativeRoute.DiaryBook -> "日记本"
    is NativeRoute.DiaryEdit -> "写日记"
    NativeRoute.Iot -> "智能家居"
    is NativeRoute.Vault -> "家庭保险箱"
    NativeRoute.Shared -> "共享"
    is NativeRoute.Help -> "帮助"
    NativeRoute.Tree -> "家谱"
    is NativeRoute.Chat -> "聊天室"
    NativeRoute.Kitchen -> "厨房"
    NativeRoute.KitchenIngredients -> "食材"
    is NativeRoute.RecipeDetail -> "菜谱详情"
    is NativeRoute.RecipeEdit -> "编辑菜谱"
    NativeRoute.StorageFiles -> "存储管理"
    is NativeRoute.Health -> "健康"
    is NativeRoute.HealthShared -> "健康数据"
    is NativeRoute.Item -> "物品定位"
    is NativeRoute.LibraryList -> "书架"
    is NativeRoute.LibraryEdit -> "编辑图书"
    is NativeRoute.LibraryDetail -> "图书详情"
    is NativeRoute.LibraryReader -> "阅读"
    is NativeRoute.Book -> "记账本"
    NativeRoute.Weather -> "天气"
    is NativeRoute.Games -> "小游戏"
    NativeRoute.Tools -> "工具箱"
    is NativeRoute.Tool -> when (route.code) {
        "mindmap" -> if (route.id != null) "脑图编辑" else "脑图"
        "pdf" -> "PDF 转换"
        "image" -> "图片工具"
        "file" -> "文件工具"
        "color" -> "颜色工具"
        "unit" -> "单位换算"
        "world-time" -> "世界时间"
        "almanac" -> "老黄历"
        "markdown" -> "Markdown 阅读"
        "loan" -> "贷款计算器"
        else -> route.code
    }
    is NativeRoute.AiPlayground -> "AI 测试台"
    NativeRoute.Music -> "背景音乐"
    NativeRoute.Cinema -> "放映厅"
    is NativeRoute.CinemaDetail, is NativeRoute.CinemaMediaDetail -> "放映厅详情"
}

/**
 * 当前高亮槽位,对齐 web MobileLayout.activeCode + isMobileTabActive:
 * 只有路由命中某个页签路径(或前缀,详情页也算)才点亮;设置/消息/成员/任务等模块页保持全不亮。
 */
internal fun phoneActiveCode(routePath: String, tabs: List<MobileTabItem>): String {
    val path = routePath.substringBefore('?').substringBefore('#').trimEnd('/')
    if (path == "/me") return tabs.firstOrNull { it.shellTab == "me" }?.code.orEmpty()
    return tabs.firstOrNull { tab ->
        if (tab.shellTab != null || tab.capture || tab.path.isBlank()) return@firstOrNull false
        val base = tab.path.substringBefore('?').substringBefore('#').trimEnd('/')
        base.isNotBlank() && (path == base || path.startsWith("$base/"))
    }?.code.orEmpty()
}

@Composable
private fun PhoneTabBar(
    tabs: List<MobileTabItem>,
    pull: MorePullState,
    activeCode: String,
    capturing: Boolean,
    onPick: (MobileTabItem) -> Unit,
    onEdit: () -> Unit,
) {
    val palette = LocalPalette.current
    val activeIndex = tabs.indexOfFirst { it.code == activeCode }
    val currentPick by rememberUpdatedState(onPick)
    Column(modifier = Modifier.fillMaxWidth().mobileBar(palette, top = false)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            val slotWidth = maxWidth / tabs.size.coerceAtLeast(1)
            val indicatorX by animateDpAsState(
                targetValue = slotWidth * activeIndex.coerceAtLeast(0).toFloat(),
                label = "mobileTabIndicatorX",
            )
            if (activeIndex in tabs.indices && !tabs[activeIndex].capture) {
                Box(
                    modifier = Modifier
                        .offset(x = indicatorX)
                        .width(slotWidth)
                        .height(3.dp)
                        .align(Alignment.TopStart),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                            .background(palette.leaf),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { spec ->
                    val active = spec.code == activeCode
                    val tint = if (active) palette.leafInk else palette.text2
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics(mergeDescendants = true) {
                                role = if (spec.capture) Role.Button else Role.Tab
                                if (spec.capture) contentDescription = spec.title else selected = active
                                if (spec.capture && capturing) {
                                    disabled()
                                } else {
                                    onSemanticClick(label = spec.title) { currentPick(spec); true }
                                    onSemanticLongClick(label = "编辑底栏") { onEdit(); true }
                                }
                            }
                            .then(if (spec.code == "home") {
                                Modifier.homePull(pull, { currentPick(spec) }, onEdit)
                            } else Modifier.pointerInput(spec, capturing) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    var finished = false
                                    var up: PointerInputChange? = null
                                    up = withTimeoutOrNull(550L) {
                                        val result = waitForUpOrCancellation()
                                        finished = true
                                        result
                                    }
                                    if (!finished) {
                                        // 长按 550ms 进入编辑,抬手不再触发一次跳转(对齐 MobileTabBar.vue)
                                        onEdit()
                                        waitForUpOrCancellation()
                                    } else if (up != null) {
                                        currentPick(spec)
                                    }
                                }
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (spec.capture) {
                            Box(
                                modifier = Modifier.fillMaxHeight(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 40.dp, height = 36.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(palette.brand),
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
                                            size = 22.dp,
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
                                        glyph = mobileTabGlyph(spec.code),
                                        tint = tint,
                                        size = 22.dp,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = spec.title,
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

/** 登录、注册与重置密码共享访客外壳。只读取公开首页，不开启家庭同步、聊天或后台任务。 */
@Composable
internal fun VisitorAuthFrame(
    resetting: Boolean,
    onReturnToLogin: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val env = LocalEnvironment.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val device = LocalDeviceLayout.current
    val title = if (resetting) "设置新密码" else "登录"
    val path = if (resetting) "/reset-password" else "/login"
    // 公开浏览沿用已有下载页的系统浏览器入口，不复制登录表单、深链令牌或宿主凭证。
    val browse: (String, String) -> Unit = { target, _ ->
        val publicPath = target.substringBefore('?').substringBefore('#')
        if (publicPath == "/home" || publicPath in NavCatalog.NAV_PATHS.values && publicPath != "/ops") {
            runCatching { uriHandler.openUri(AppConfig.webUrl(publicPath)) }.onFailure {
                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val home = { browse("/home", "首页") }
    val back = onReturnToLogin ?: home
    if (device.isPhone) {
        // 登录页无底栏，标题前不显示「底栏未选中」的小叶标。
        CompositionLocalProvider(LocalGoHome provides home, LocalMobileTabHasActive provides true) {
            Column(Modifier.fillMaxSize().clothBackground(LocalPalette.current).statusBarsPadding()) {
                PageHeader(title = title, onBack = back)
                Box(Modifier.fillMaxWidth().weight(1f)) { content() }
            }
        }
        return
    }

    var publicHome by remember { mutableStateOf(PublicHome()) }
    LaunchedEffect(env) {
        try {
            publicHome = env.homeGet<PublicHome>("/public/home")
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 网络不可用时保留登录表单和本地主题开关。
        }
    }
    val stack = remember(path) { mutableStateListOf<NativeRoute>(NativeRoute.Web(path, title)) }
    val gates = rememberFeatureGates(null)
    CompositionLocalProvider(LocalNavGates provides gates) {
        Box(Modifier.fillMaxSize()) {
            TabletShell(
                user = null,
                immersive = false,
                familyName = publicHome.family.name.ifBlank { "ihomy" },
                familyDescription = publicHome.family.description.orEmpty(),
                familyCover = publicHome.family.coverImage,
                modules = publicHome.modules,
                hasOps = false,
                stack = stack,
                onPush = { route -> browse(routePathOf(route), routeTitleOf(route)) },
                onPop = back,
                onHome = home,
                openWeb = browse,
                onRootTab = { home() },
                visitorContent = content,
                onVisitorLogin = onReturnToLogin,
            )
            AmbientLightLayer(routePath = path, suppressed = false, guest = true)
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
    immersive: Boolean,
    familyName: String,
    familyDescription: String,
    familyCover: String?,
    modules: List<HomeModule>,
    hasOps: Boolean,
    stack: SnapshotStateList<NativeRoute>,
    onPush: (NativeRoute) -> Unit,
    onPop: () -> Unit,
    onHome: () -> Unit,
    openWeb: (String, String) -> Unit,
    onRootTab: (Int) -> Unit,
    visitorContent: (@Composable () -> Unit)? = null,
    onVisitorLogin: (() -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val compact = LocalConfiguration.current.screenWidthDp < 1080
    var compactHidden by rememberSaveable { mutableStateOf(true) }
    var regularHidden by rememberSaveable { mutableStateOf(false) }
    var showModules by remember { mutableStateOf(false) }
    val sidebarHidden = if (compact) compactHidden else regularHidden
    val currentPath = stack.lastOrNull()?.let(::routePathOf)?.substringBefore('?')
    val workspace = currentPath in setOf("/album", "/library", "/plan", "/storage/files", "/chat", "/book", "/health", "/settings", "/ops", "/item", "/cinema")
    val autoMode by env.themeStore.autoMode.collectAsState()
    if (showModules && !immersive) {
        Dialog(onDismissRequest = { showModules = false }) {
            Box(Modifier.clip(RoundedCornerShape(18.dp)).background(palette.bg)) {
                MobileMoreScreen(modules, hasOps, onPickPath = { path, title ->
                    showModules = false
                    openWeb(path, title)
                }, onDismiss = { showModules = false })
            }
        }
    }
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
    var studioWidth by remember { mutableIntStateOf(0) }
    val deskPrefs = if (user != null && user.role != "OPS" && !immersive && visitorContent == null) {
        activeDeskPrefs(currentPath ?: "/home")
    } else null
    val deskInset = if (deskPrefs != null && currentPath != null && currentPath != "/home") 48.dp else 20.dp
    val foldColor = palette.text.copy(alpha = 0.14f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (palette.isWarm) Modifier.background(palette.bg) else Modifier.paperGround(palette, home = stack.isEmpty()))
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (palette.isWarm && !immersive) WarmDesktopBackground(Modifier.matchParentSize())
        Column(
            modifier = if (immersive) Modifier.fillMaxSize() else Modifier
                .widthIn(max = if (workspace) 1680.dp else 1180.dp)
                .fillMaxSize()
                .padding(horizontal = deskInset, vertical = 18.dp)
                .onSizeChanged { studioWidth = it.width },
        ) {
            // 保持内容槽挂载。WebView 内切换游戏大厅和舞台时，不能重建浏览历史。
            if (!immersive) Row(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(48.dp)
                        .semantics { contentDescription = if (sidebarHidden) "展开侧栏" else "收起侧栏" }
                        .clickable {
                            if (compact) compactHidden = !compactHidden else regularHidden = !regularHidden
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(glyph = EpGlyph.Grid, tint = palette.text2, size = 20.dp)
                }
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
                Box(
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "搜索功能" }
                        .clickable { showModules = true },
                    contentAlignment = Alignment.Center,
                ) {
                    EpGlyphIcon(glyph = EpGlyph.Search, tint = palette.text2, size = 20.dp)
                }
                WarmModeToggle(
                    autoMode = autoMode,
                    isDusk = isDusk,
                    onSetDawn = { env.themeStore.setMode(ThemePalettes.DAWN) },
                    onSetDusk = { env.themeStore.setMode(ThemePalettes.DUSK) },
                    onSetAuto = { env.themeStore.setAutoMode(true) },
                )
            }
            if (!immersive) Spacer(Modifier.height(14.dp))

            // studio 外框:左 230dp 侧栏 + 右主区
            Row(
                modifier = if (immersive) Modifier.fillMaxWidth().weight(1f) else Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(12.dp, studioShape, ambientColor = studioShadow, spotColor = studioShadow)
                    .clip(studioShape)
                    .studioSurface(palette)
                    .border(1.dp, palette.border, studioShape),
            ) {
                if (!immersive && !sidebarHidden) TabletSidebar(
                    modifier = Modifier.width(if (compact) 192.dp else 230.dp).fillMaxHeight(),
                    user = user,
                    familyName = familyName,
                    modules = modules,
                    hasOps = hasOps,
                    activeRoute = stack.lastOrNull(),
                    openWeb = openWeb,
                    onUserClick = {
                        if (user == null) {
                            onVisitorLogin?.invoke()
                        } else if (stack.lastOrNull() !is NativeRoute.Settings) {
                            onPush(NativeRoute.Settings())
                        }
                    },
                    onPickEntry = { entry ->
                        when (val dest = NavCatalog.destinationFor(entry)) {
                            is ModuleDestination.NativeTarget -> when (dest.target) {
                                NativeTabTarget.ALBUM -> onPush(NativeRoute.AlbumList())
                                NativeTabTarget.SCHEDULE -> onPush(NativeRoute.SchedulePage(entry.code))
                                NativeTabTarget.TASKS -> onPush(NativeRoute.Tasks)
                                NativeTabTarget.MEMBERS -> onPush(NativeRoute.Members)
                                NativeTabTarget.SETTINGS -> onPush(NativeRoute.Settings())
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
                            if (!immersive && !sidebarHidden && palette.isWarm) {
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
                    if (visitorContent != null) {
                        visitorContent()
                    } else if (top != null) {
                        RouteScreen(
                            route = top,
                            user = user,
                            onBack = onPop,
                            onPush = onPush,
                            onHome = onHome,
                            openWeb = openWeb,
                        )
                    } else {
                        HomeScreen(
                            user = user,
                            modules = modules,
                            onOpenWeb = openWeb,
                            onOpenTab = onRootTab,
                            onOpenTasks = { onPush(NativeRoute.Tasks) },
                            onOpenMembers = { onPush(NativeRoute.Members) },
                            onOpenSettings = { onPush(NativeRoute.Settings()) },
                            onOpenNotifications = { onPush(NativeRoute.Notifications) },
                            onOpenAlbum = { onPush(NativeRoute.AlbumList()) },
                        )
                    }
                }
            }
        }
        if (user != null && deskPrefs != null && studioWidth > 0) {
            val path = stack.lastOrNull()?.let(::routePathOf) ?: "/home"
            if (!NativeRoutes.isKitchenOrTouch(path)) WindowDeskLayer(user, modules, path, studioWidth, deskPrefs, openWeb)
        }
    }
}

/** studio 背景:暖居纸面(album-paper + 薄纱 + 颗粒);其余主题 bg + 右上/左下两团 12% 极淡色晕 */
@Composable
private fun Modifier.studioSurface(palette: top.ihomy.app.nativeclient.core.theme.Palette): Modifier {
    if (palette.isWarm) return paperGround(palette)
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
            .size(48.dp)
            .semantics { contentDescription = "返回上一级" }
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
    hasOps: Boolean,
    activeRoute: NativeRoute?,
    openWeb: (String, String) -> Unit,
    onUserClick: () -> Unit,
    onPickEntry: (ModuleEntry) -> Unit,
) {
    val palette = LocalPalette.current
    val gates = LocalNavGates.current
    val entries = remember(modules, hasOps, gates) {
        NavCatalog.entries(modules, hasOps).filter { isModuleEnabled(gates, it.code) }
    }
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
        RecentlyActiveCard(user = user, modules = modules, onOpenWeb = openWeb, dock = true)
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
    is NativeRoute.AlbumDetail, is NativeRoute.AlbumList, is NativeRoute.AlbumShared -> "album"
    is NativeRoute.Share -> "__share__"
    is NativeRoute.SchedulePage -> route.code
    NativeRoute.Tasks -> "task"
    NativeRoute.Members -> "member"
    is NativeRoute.Settings -> "settings"
    NativeRoute.MePage -> "__me__"
    NativeRoute.Messages -> "messages"
    NativeRoute.Notifications -> "notifications"
    is NativeRoute.Announcement -> "announcement"
    NativeRoute.Points -> "points"
    NativeRoute.Achievements -> "achievement"
    NativeRoute.Recycle -> "recycle"
    is NativeRoute.Wish -> "wish"
    NativeRoute.BlogList, is NativeRoute.BlogDetail, is NativeRoute.BlogEdit -> "blog"
    NativeRoute.DiaryList, is NativeRoute.DiaryBook, is NativeRoute.DiaryEdit -> "diary"
    NativeRoute.Iot -> "iot"
    is NativeRoute.Vault -> "vault"
    NativeRoute.Shared -> "shared"
    is NativeRoute.Help -> "help"
    is NativeRoute.Games -> "games"
    is NativeRoute.AiPlayground, NativeRoute.Tools, is NativeRoute.Tool -> "tools"
    NativeRoute.Tree -> "tree"
    NativeRoute.Kitchen, NativeRoute.KitchenIngredients, is NativeRoute.RecipeDetail, is NativeRoute.RecipeEdit -> "kitchen"
    is NativeRoute.Health, is NativeRoute.HealthShared -> "health"
    is NativeRoute.LibraryList, is NativeRoute.LibraryDetail, is NativeRoute.LibraryEdit,
    is NativeRoute.LibraryReader -> "library"
    is NativeRoute.Item -> "item"
    is NativeRoute.Book -> "book"
    NativeRoute.Cinema, is NativeRoute.CinemaDetail, is NativeRoute.CinemaMediaDetail -> "cinema"
    is NativeRoute.Chat -> "chat"
    NativeRoute.Music -> "music"
    NativeRoute.Weather -> "weather"
    NativeRoute.StorageFiles -> "storage"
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
