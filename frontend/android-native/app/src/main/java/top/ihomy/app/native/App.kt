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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import top.ihomy.app.nativeclient.core.auth.SessionState
import top.ihomy.app.nativeclient.core.design.IhomyTheme
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.auth.ForcePasswordChangeScreen
import top.ihomy.app.nativeclient.features.auth.LoginScreen
import top.ihomy.app.nativeclient.features.main.MainShell

val LocalEnvironment = staticCompositionLocalOf<AppEnvironment> { error("AppEnvironment 未提供") }

@Composable
fun IhomyApp(env: AppEnvironment) {
    val theme by env.themeStore.theme.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val palette = remember(theme, mode) { ThemePalettes.palette(theme, mode) }
    val sessionState by env.session.state.collectAsState()

    LaunchedEffect(Unit) {
        env.session.bootstrap()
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

    CompositionLocalProvider(LocalEnvironment provides env, LocalPalette provides palette) {
        IhomyTheme(palette) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.bg) {
                when (val state = sessionState) {
                    SessionState.Booting -> SplashScreen()
                    SessionState.LoggedOut -> LoginScreen()
                    is SessionState.MustChangePassword -> ForcePasswordChangeScreen(user = state.user)
                    is SessionState.Authenticated -> MainShell(user = state.user)
                }
            }
        }
    }
}

@Composable
private fun SplashScreen() {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier.fillMaxSize().paperGround(palette),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("ihomy", color = palette.primary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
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
