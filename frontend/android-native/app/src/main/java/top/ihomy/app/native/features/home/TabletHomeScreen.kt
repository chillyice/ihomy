package top.ihomy.app.nativeclient.features.home

import androidx.compose.runtime.Composable
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.design.LocalPalette

/**
 * 平板首页入口:按当前主题分发,等价 Web 的两套首页实现。
 * - warm(暖居):WarmHome.vue + components/warm/widgets/registry.js → [WarmHomeScreen]
 * - 光尘 / 流动玻璃等桌面主题:views/Home.vue 自由布局仪表盘 → [DesktopHomeScreen]
 */
@Composable
internal fun TabletHomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onOpenMembers: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    if (LocalPalette.current.isWarm) {
        WarmHomeScreen(
            user = user,
            onOpenWeb = onOpenWeb,
            onOpenMembers = onOpenMembers,
            onOpenNotifications = onOpenNotifications,
            onOpenAlbum = onOpenAlbum,
        )
    } else {
        DesktopHomeScreen(
            user = user,
            onOpenWeb = onOpenWeb,
        )
    }
}
