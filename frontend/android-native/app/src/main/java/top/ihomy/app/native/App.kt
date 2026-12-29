package top.ihomy.app.nativeclient

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import top.ihomy.app.nativeclient.core.PublicShareTarget
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.IhomyTheme
import top.ihomy.app.nativeclient.core.design.IhomyWordmark
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.parsePublicShareLink
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.album.AlbumSharedScreen
import top.ihomy.app.nativeclient.features.auth.AccountBoundaryScreen
import top.ihomy.app.nativeclient.features.auth.AccountGate
import top.ihomy.app.nativeclient.features.auth.rememberAccountGate
import top.ihomy.app.nativeclient.features.auth.ForcePasswordChangeScreen
import top.ihomy.app.nativeclient.features.auth.LoginScreen
import top.ihomy.app.nativeclient.features.health.HealthDataManager
import top.ihomy.app.nativeclient.features.health.HealthPrefs
import top.ihomy.app.nativeclient.features.health.HealthSharedScreen
import top.ihomy.app.nativeclient.features.main.MainShell
import top.ihomy.app.nativeclient.features.weather.SunInfo
import top.ihomy.app.nativeclient.features.weather.isNightAt
import top.ihomy.app.nativeclient.core.net.decodeEnvelopeData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.features.settings.AppUpdateDialogHost
import top.ihomy.app.nativeclient.platform.LiveController
import top.ihomy.app.nativeclient.platform.LocalPrefs
import top.ihomy.app.nativeclient.platform.PhotoBackupManager
import top.ihomy.app.nativeclient.platform.WidgetBridge

val LocalEnvironment = staticCompositionLocalOf<AppEnvironment> { error("AppEnvironment 未提供") }

@Composable
fun IhomyApp(env: AppEnvironment, authLinkKey: Int = 0, deepLinkRaw: String? = null, shareTick: Int = 0) {
    val theme by env.themeStore.theme.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val palette = remember(theme, mode) { ThemePalettes.palette(theme, mode) }
    val sessionState by env.session.state.collectAsState()
    val autoMode by env.themeStore.autoMode.collectAsState()
    val user = (sessionState as? SessionState.Authenticated)?.user
    val gate = rememberAccountGate(env, sessionState)
    // 重试会暂时切回启动页。请求随当前账号和家庭存续，切换会话就取消。
    val accountScope = key(gate) { rememberCoroutineScope() }
    val authorized = gate?.phase == AccountGate.Phase.Ready
    val focused = LocalWindowInfo.current.isWindowFocused
    var sunInfo by remember(user?.id, user?.familyId) { mutableStateOf<SunInfo?>(null) }
    LaunchedEffect(autoMode, focused, user?.id, user?.familyId, authorized) {
        if (!autoMode || !focused || (user != null && !authorized)) return@LaunchedEffect
        var retryAfter = 0L
        while (isActive) {
            val now = System.currentTimeMillis()
            if (sunInfo?.isNightAt(now) == null && now >= retryAfter) {
                retryAfter = now + 5 * 60_000
                try {
                    sunInfo = if (user != null) {
                        env.api.get<SunInfo>("/public/sun-info")
                    } else {
                        decodeEnvelopeData<SunInfo>(env.http.get("/public/sun-info"))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 无日表时用本地时钟，弱网下避免持续请求。
                }
            }
            env.themeStore.refreshAutoMode(sunInfo?.isNightAt(System.currentTimeMillis()))
            delay(60_000)
        }
    }

    val appContext = LocalContext.current.applicationContext
    val readingVersion by LocalPrefs.readingVersion.collectAsState()
    val largerText = remember(readingVersion) { LocalPrefs.largerPref(appContext) }
    val baseDensity = LocalDensity.current
    val readingDensity = remember(baseDensity, largerText) {
        if (largerText) Density(baseDensity.density, baseDensity.fontScale * 1.2f) else baseDensity
    }
    LaunchedEffect(Unit) {
        env.session.bootstrap()
        // MainActivity.onResume 已按前台节流规则安排更新检查。
    }

    // 每个外部链接都可能引起 onResume。只在账号准入完成且窗口可见时请求一次后台提醒。
    LaunchedEffect(authorized, focused, user?.id, user?.familyId) {
        if (authorized && focused && !LiveController.isRunning()) {
            LiveController.sync(appContext, user?.familyId != null)
        }
    }

    LaunchedEffect(authorized, focused, user?.id) {
        val owner = user?.id?.toString() ?: return@LaunchedEffect
        if (!authorized) return@LaunchedEffect
        HealthPrefs.bindAccount(appContext, owner)
        if (focused) HealthDataManager.refreshIfNeeded(appContext, owner)
    }

    // 登录态变化:同步桌面卡片令牌/后台提醒服务;登出清理健康自动同步与卡片口令
    LaunchedEffect(sessionState::class, user?.id, user?.familyId, gate?.generation, gate?.phase) {
        val state = sessionState
        // 启动读取尚未结束时不清除桌面卡片，否则会丢失缓存并重复触发任务。
        if (state == SessionState.Booting || gate?.phase == AccountGate.Phase.Checking ||
            gate?.phase == AccountGate.Phase.Offline) return@LaunchedEffect
        if (state is SessionState.Authenticated && authorized) {
            if (user?.familyId == null) LiveController.stop(appContext)
            launch { WidgetBridge.syncToken(appContext, env) }
            runCatching { PhotoBackupManager.bind(env, appContext) }
        } else {
            LiveController.sync(appContext, false)
            WidgetBridge.clearToken(appContext)
        }
        if (state == SessionState.LoggedOut) {
            runCatching { HealthDataManager.clearAutoSync(appContext) }
            HealthPrefs.bindAccount(appContext, "")
        }
    }

    // 状态栏 / 导航栏图标深浅跟随 ihomy 主题,而不是系统深浅色
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !palette.isDark
            controller.isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    // 同一条外部分享只消费一次。账号校验通过的成员沿用站内导航，访客只打开公开内容。
    var closedShareKey by remember(authLinkKey, deepLinkRaw) { mutableStateOf<String?>(null) }
    val shareTarget = remember(authLinkKey, deepLinkRaw) {
        val raw = deepLinkRaw ?: runCatching { context.findActivity()?.intent?.data?.toString() }.getOrNull()
        parsePublicShareLink(raw)
    }
    val pendingShare = shareTarget?.takeIf { it.key != closedShareKey }
    val awaitingSession = sessionState is SessionState.Booting || (sessionState is SessionState.Authenticated &&
        (gate == null || gate.phase == AccountGate.Phase.Checking))
    val activeShare = pendingShare?.takeUnless { awaitingSession || (user != null && gate?.showPages == true) }

    CompositionLocalProvider(
        LocalEnvironment provides env,
        LocalPalette provides palette,
        LocalDensity provides readingDensity,
    ) {
        IhomyTheme(palette) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.bg) {
                if (activeShare != null) {
                    val close = { closedShareKey = activeShare.key }
                    val openWeb: (String, String) -> Unit = { path, _ ->
                        runCatching { uriHandler.openUri(AppConfig.webUrl(path)) }
                    }
                    when (activeShare) {
                        is PublicShareTarget.Health -> HealthSharedScreen(
                            token = activeShare.token,
                            onBack = close,
                            onOpenWeb = openWeb,
                        )
                        is PublicShareTarget.Album -> AlbumSharedScreen(
                            token = activeShare.token,
                            photoKey = activeShare.photoKey,
                            onBack = close,
                            onOpenWeb = openWeb,
                        )
                    }
                } else {
                    when (val state = sessionState) {
                        SessionState.Booting -> SplashScreen()
                        SessionState.LoggedOut -> key(authLinkKey) { LoginScreen() }
                        is SessionState.MustChangePassword -> ForcePasswordChangeScreen(user = state.user)
                        is SessionState.Authenticated -> key(state.user?.id, state.user?.familyId, gate?.generation) {
                            if (gate == null || gate.phase == AccountGate.Phase.Checking) {
                                SplashScreen()
                            } else if (!gate.showPages) {
                                AccountBoundaryScreen(gate, accountScope)
                            } else {
                                // 切换家庭时清空返回栈、动态与旧家庭页面的异步任务。
                                MainShell(
                                    user = state.user,
                                    deepLinkRaw = deepLinkRaw.takeIf { shareTarget == null },
                                    publicShare = pendingShare,
                                    onPublicShareHandled = { closedShareKey = it.key },
                                    deepLinkTick = authLinkKey,
                                    shareTick = shareTick,
                                )
                            }
                        }
                    }
                }
                AppUpdateDialogHost()
            }
        }
    }
}

@Composable
internal fun StartupSplash() {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val initial = if (dark) ThemePalettes.warmDusk else ThemePalettes.warmDawn
    CompositionLocalProvider(LocalPalette provides initial) { SplashScreen() }
}

@Composable
private fun SplashScreen() {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.fillMaxSize().background(palette.bg),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IhomyWordmark(fontSize = 34)
            Text("家庭内容共享空间", color = palette.text2, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = palette.brand, strokeWidth = 2.dp)
        }
    }
}

internal fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
