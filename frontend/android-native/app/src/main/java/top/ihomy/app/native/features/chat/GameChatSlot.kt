package top.ihomy.app.nativeclient.features.chat

import top.ihomy.app.nativeclient.features.main.NativeRoutes
import kotlin.math.abs

/** Web 只提供空位的 CSS 像素。位置以窗口物理像素记录，绘制时再换算到聊天宿主坐标系。 */
internal data class GameChatSlot(val x: Float, val y: Float, val side: Float) {
    companion object {
        val Hidden = GameChatSlot(0f, 0f, 0f)
    }
}

internal fun isGameChatPath(path: String): Boolean =
    path.startsWith("/games/") && NativeRoutes.isImmersive(path)

internal fun measureGameChatSlot(
    x: Double, y: Double, width: Double, height: Double, viewport: Double,
    viewX: Int, viewY: Int, viewWidth: Int, viewHeight: Int, density: Float,
): GameChatSlot? {
    if (viewport <= 0 || !viewport.isFinite() || viewWidth <= 0 || viewHeight <= 0 || density <= 0f) return null
    val scale = viewWidth / viewport
    // 旋转尚未完成时丢弃上一帧。网页只可在自己的视口内放一个与工具栏匹配的正方形。
    if (width !in 24.0..44.0 || height !in 24.0..44.0 || abs(width - height) > 1 || width * scale / density !in 24.0..44.0) return null
    if (x !in 0.0..(viewport - width) || y !in 0.0..(viewHeight / scale - height)) return null
    return GameChatSlot((viewX + x * scale).toFloat(), (viewY + y * scale).toFloat(), (width * scale).toFloat())
}
