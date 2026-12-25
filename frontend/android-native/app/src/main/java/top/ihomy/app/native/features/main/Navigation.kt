package top.ihomy.app.nativeclient.features.main

/**
 * 原生页面路由:手机以底部五格为根、平板以首页为根,二级页与 WebView 容器压入简单返回栈。
 * 手机根 Tab 直接渲染,不进栈;平板侧栏入口与二级页统一走栈。
 */
sealed interface NativeRoute {
    data class AlbumDetail(val albumId: Long, val name: String) : NativeRoute
    data class Web(val path: String, val title: String) : NativeRoute
    data class SchedulePage(val code: String = "reminder") : NativeRoute
    data object AlbumList : NativeRoute
    data object Messages : NativeRoute
    data object Members : NativeRoute
    data object Notifications : NativeRoute
    data object Settings : NativeRoute
    data object Tasks : NativeRoute
    data object MePage : NativeRoute
}
