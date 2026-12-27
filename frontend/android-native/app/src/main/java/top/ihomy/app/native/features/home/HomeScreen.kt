package top.ihomy.app.nativeclient.features.home

import androidx.compose.runtime.Composable
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.models.HomeModule

/**
 * 首页路由:手机走 MobileHomeFeed.vue 的 1:1 移植,平板走 WarmHome.vue 的 1:1 移植。
 * 其余参数保留给平板头部动作(提醒 / 成员)与子页面入口。
 */
@Composable
fun HomeScreen(
    user: AuthUser?,
    onOpenWeb: (String, String) -> Unit,
    onOpenTab: (Int) -> Unit,
    onOpenTasks: () -> Unit,
    onOpenMembers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenAlbum: (() -> Unit)? = null,
    modules: List<HomeModule> = emptyList(),
) {
    // web:老人模式优先于手机/平板与窗口首页,所有设备都展示 ElderHome
    val displayMode = rememberHomeDisplayMode(user?.id)
    if (displayMode == "elder") {
        ElderHomeScreen(user = user, onOpenWeb = onOpenWeb)
        return
    }

    if (LocalDeviceLayout.current.isPhone) {
        PhoneHomeScreen(
            user = user,
            onOpenWeb = onOpenWeb,
            onOpenTab = onOpenTab,
            modules = modules,
        )
    } else {
        TabletHomeScreen(
            user = user,
            onOpenWeb = onOpenWeb,
            onOpenMembers = onOpenMembers,
            onOpenNotifications = onOpenNotifications,
            onOpenAlbum = onOpenAlbum ?: { onOpenWeb("/album", "相册") },
        )
    }
}
