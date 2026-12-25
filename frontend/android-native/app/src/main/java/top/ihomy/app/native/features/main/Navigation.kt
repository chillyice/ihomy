package top.ihomy.app.nativeclient.features.main

/** 原生页面路由:五 Tab 为根,二级页与 WebView 容器进简单返回栈 */
sealed interface NativeRoute {
    data class AlbumDetail(val albumId: Long, val name: String) : NativeRoute
    data class Web(val path: String, val title: String) : NativeRoute
    data object Members : NativeRoute
    data object Notifications : NativeRoute
    data object Settings : NativeRoute
    data object Tasks : NativeRoute
}
