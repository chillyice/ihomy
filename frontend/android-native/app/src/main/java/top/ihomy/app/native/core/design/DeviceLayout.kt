package top.ihomy.app.nativeclient.core.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 手机 / 平板两套外壳口径,与 web `utils/platform.js` 的 `classifyViewport` 对齐:
 * - 屏幕短边 ≥600dp 且窗口宽度 >768dp → 平板走桌面式布局(顶栏 + 侧栏 + 主区);
 * - 其余(手机,或平板分屏 / 窄窗口 ≤768dp)→ 手机走移动端布局(半透明页头 + 底部五格)。
 */
data class DeviceLayout(
    val isTablet: Boolean,
) {
    val isPhone: Boolean get() = !isTablet
    val pagePadding: Dp get() = if (isTablet) 24.dp else 16.dp
    val moduleColumns: Int get() = if (isTablet) 6 else 4
    val feedColumns: Int get() = if (isTablet) 2 else 1
    val albumColumns: Int get() = if (isTablet) 4 else 2
}

val LocalDeviceLayout = staticCompositionLocalOf { DeviceLayout(isTablet = false) }

/** 子页面页头的「回首页」动作,由主壳注入;独立页面(登录)为 null */
val LocalGoHome = staticCompositionLocalOf<(() -> Unit)?> { null }

/** 显式「网页版」入口须直达站内 WebView，普通页内链接仍优先匹配原生路由。 */
val LocalOpenWebVersion = staticCompositionLocalOf<((String, String) -> Unit)?> { null }

/** 底栏当前是否有高亮格;没有时手机页头标题前补叶绿小点(web MobileLayout 标题位置提示) */
val LocalMobileTabHasActive = staticCompositionLocalOf { true }

/** 纯函数判定(便于单测):短边 ≥600dp 且当前窗口宽 >768dp 才走平板桌面外壳 */
fun classifyDeviceLayout(widthDp: Int, heightDp: Int, smallestWidthDp: Int = 0): DeviceLayout {
    val shortest = if (smallestWidthDp > 0) smallestWidthDp else minOf(widthDp, heightDp)
    return DeviceLayout(isTablet = shortest >= 600 && widthDp > 768)
}

@Composable
fun currentDeviceLayout(): DeviceLayout {
    val config = LocalConfiguration.current
    return classifyDeviceLayout(
        widthDp = config.screenWidthDp,
        heightDp = config.screenHeightDp,
        smallestWidthDp = config.smallestScreenWidthDp,
    )
}
