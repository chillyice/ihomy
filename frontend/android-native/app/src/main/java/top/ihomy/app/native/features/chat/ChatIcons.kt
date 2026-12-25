package top.ihomy.app.nativeclient.features.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.ihomy.app.nativeclient.core.theme.Palette

/**
 * 聊天室专用线性/实心图标:对照 Web 端使用的 Element Plus 图标与自定义 SVG 手写。
 * 核心包未覆盖的图标集中在这里,避免用 emoji 或字母占位。
 */
enum class ChatIcon {
    MagicStick,
    Brush,
    Smile,
    Picture,
    Folder,
    Trophy,
    Phone,
    PhoneOff,
    Link,
    Paperclip,
    CircleClose,
    Star,
    Collection,
    Film,
    Reading,
    Notebook,
    Document,
    Camera,
    VideoCamera,
    VideoCameraOff,
    CameraSwitch,
    Microphone,
    MicrophoneMuted,
    Grid,
    Focus,
    Minimize,
    Hangup,
    Expand,
    Fold,
    Close,
    Pin,
    Search,
    Check,
    Trash,
    ArrowUp,
    ArrowDown,
    ChatDot,
}

@Composable
internal fun ChatIconView(
    icon: ChatIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidth: Float = 1.8f,
) {
    Canvas(modifier = modifier.size(size)) {
        val factor = this.size.minDimension / 24f
        scale(factor, factor, pivot = Offset.Zero) {
            drawChatIcon(icon, tint, strokeWidth)
        }
    }
}

private fun DrawScope.strokeStyle(color: Color, width: Float) =
    Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.drawChatIcon(icon: ChatIcon, tint: Color, w: Float) {
    val stroke = strokeStyle(tint, w)
    when (icon) {
        ChatIcon.MagicStick -> {
            // 斜向魔杖 + 星芒
            drawLine(tint, Offset(4f, 20f), Offset(15f, 9f), strokeWidth = w * 1.15f, cap = StrokeCap.Round)
            drawLine(tint, Offset(15f, 9f), Offset(18f, 6f), strokeWidth = w * 1.15f, cap = StrokeCap.Round)
            spark(Offset(18f, 5f), 3.2f, tint)
            spark(Offset(9f, 6f), 2.2f, tint)
            spark(Offset(19.5f, 15f), 2.2f, tint)
            spark(Offset(5f, 11f), 1.7f, tint)
        }
        ChatIcon.Brush -> {
            // 笔刷/字体:笔杆 + 笔尖
            val path = Path().apply {
                moveTo(5f, 19f)
                lineTo(6.6f, 13.4f)
                lineTo(15.6f, 4.4f)
                lineTo(19.6f, 8.4f)
                lineTo(10.6f, 17.4f)
                close()
            }
            drawPath(path, tint, style = stroke)
            drawLine(tint, Offset(13f, 7f), Offset(17f, 11f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Smile -> {
            drawCircle(tint, 9.2f, Offset(12f, 12f), style = stroke)
            drawCircle(tint, 1.05f, Offset(8.7f, 9.8f))
            drawCircle(tint, 1.05f, Offset(15.3f, 9.8f))
            val mouth = Path().apply {
                moveTo(8.2f, 14f)
                quadraticBezierTo(12f, 17.4f, 15.8f, 14f)
            }
            drawPath(mouth, tint, style = strokeStyle(tint, w * 0.95f))
        }
        ChatIcon.Picture -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(3f, 4.2f),
                size = Size(18f, 15.6f),
                cornerRadius = CornerRadius(2.8f, 2.8f),
                style = stroke,
            )
            drawCircle(tint, 1.8f, Offset(8.4f, 9.2f), style = Stroke(width = w))
            val p = Path().apply {
                moveTo(4.2f, 17f)
                lineTo(9.2f, 12.2f)
                lineTo(13f, 15.6f)
                lineTo(16f, 12.8f)
                lineTo(20f, 16.6f)
            }
            drawPath(p, tint, style = stroke)
        }
        ChatIcon.Folder -> {
            val p = Path().apply {
                moveTo(3.2f, 7f)
                lineTo(3.2f, 18.4f)
                quadraticBezierTo(3.2f, 19.6f, 4.4f, 19.6f)
                lineTo(19.6f, 19.6f)
                quadraticBezierTo(20.8f, 19.6f, 20.8f, 18.4f)
                lineTo(20.8f, 8.8f)
                quadraticBezierTo(20.8f, 7.6f, 19.6f, 7.6f)
                lineTo(12f, 7.6f)
                lineTo(10.2f, 5.2f)
                lineTo(4.4f, 5.2f)
                quadraticBezierTo(3.2f, 5.2f, 3.2f, 6.4f)
                close()
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(3.6f, 9.8f), Offset(20.4f, 9.8f), strokeWidth = w * 0.8f, cap = StrokeCap.Round)
        }
        ChatIcon.Trophy -> {
            val cup = Path().apply {
                moveTo(8f, 4.2f)
                lineTo(16f, 4.2f)
                lineTo(15.4f, 10.4f)
                quadraticBezierTo(15f, 14f, 12f, 14f)
                quadraticBezierTo(9f, 14f, 8.6f, 10.4f)
                close()
            }
            drawPath(cup, tint, style = stroke)
            val left = Path().apply {
                moveTo(8.2f, 6f)
                quadraticBezierTo(4f, 5.8f, 4.4f, 9.2f)
                quadraticBezierTo(4.8f, 11.6f, 8.8f, 11.4f)
            }
            val right = Path().apply {
                moveTo(15.8f, 6f)
                quadraticBezierTo(20f, 5.8f, 19.6f, 9.2f)
                quadraticBezierTo(19.2f, 11.6f, 15.2f, 11.4f)
            }
            drawPath(left, tint, style = stroke)
            drawPath(right, tint, style = stroke)
            drawLine(tint, Offset(12f, 14f), Offset(12f, 18.4f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(8.2f, 19.4f), Offset(15.8f, 19.4f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Phone -> {
            val p = Path().apply {
                moveTo(7.1f, 3.8f)
                lineTo(9.8f, 3.8f)
                lineTo(11.2f, 8f)
                lineTo(9f, 9.8f)
                quadraticBezierTo(10.4f, 13f, 14.2f, 14.8f)
                lineTo(16f, 12.6f)
                lineTo(20.2f, 14f)
                lineTo(20.2f, 16.7f)
                quadraticBezierTo(20.2f, 19.8f, 17.4f, 20f)
                quadraticBezierTo(9.4f, 19.6f, 5f, 14f)
                quadraticBezierTo(3.8f, 10f, 4.2f, 6.6f)
                quadraticBezierTo(4.4f, 3.8f, 7.1f, 3.8f)
                close()
            }
            drawPath(p, tint, style = stroke)
        }
        ChatIcon.PhoneOff -> {
            val p = Path().apply {
                moveTo(4f, 4f)
                lineTo(20f, 20f)
                moveTo(9.4f, 5.6f)
                lineTo(10.2f, 3.8f)
                lineTo(13f, 3.8f)
                lineTo(14.2f, 8f)
                lineTo(12.2f, 9.8f)
                quadraticBezierTo(12.8f, 11.2f, 13.8f, 12.2f)
                moveTo(6.6f, 7.4f)
                quadraticBezierTo(5.8f, 10f, 6.4f, 12.2f)
                quadraticBezierTo(8.4f, 16.8f, 14f, 18.6f)
                quadraticBezierTo(16.4f, 19.2f, 18.6f, 18.2f)
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(15.4f, 14.8f), Offset(16.4f, 13f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(18f, 15.8f), Offset(20.2f, 14.4f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Link -> {
            val a = Path().apply {
                moveTo(10.2f, 14f)
                quadraticBezierTo(8f, 12.4f, 9.6f, 10.4f)
                lineTo(12.6f, 7.4f)
                quadraticBezierTo(14.4f, 5.6f, 16.2f, 7.4f)
                quadraticBezierTo(18f, 9.2f, 16.2f, 11f)
                lineTo(14.6f, 12.6f)
            }
            val b = Path().apply {
                moveTo(13.8f, 10f)
                quadraticBezierTo(16f, 11.6f, 14.4f, 13.6f)
                lineTo(11.4f, 16.6f)
                quadraticBezierTo(9.6f, 18.4f, 7.8f, 16.6f)
                quadraticBezierTo(6f, 14.8f, 7.8f, 13f)
                lineTo(9.4f, 11.4f)
            }
            drawPath(a, tint, style = stroke)
            drawPath(b, tint, style = stroke)
        }
        ChatIcon.Paperclip -> {
            val p = Path().apply {
                moveTo(9.2f, 12.8f)
                lineTo(15.2f, 6.8f)
                quadraticBezierTo(17.2f, 4.8f, 19f, 6.6f)
                quadraticBezierTo(20.8f, 8.4f, 18.8f, 10.4f)
                lineTo(11.6f, 17.6f)
                quadraticBezierTo(8.4f, 20.8f, 5f, 17.4f)
                quadraticBezierTo(1.6f, 14f, 4.8f, 10.8f)
                lineTo(12.2f, 3.4f)
            }
            drawPath(p, tint, style = stroke)
        }
        ChatIcon.CircleClose -> {
            drawCircle(tint, 9f, Offset(12f, 12f), style = stroke)
            drawLine(tint, Offset(9f, 9f), Offset(15f, 15f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(15f, 9f), Offset(9f, 15f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Star -> {
            drawPath(starPath(12f, 12f, 9.4f, 4.3f), tint, style = stroke)
        }
        ChatIcon.Collection -> {
            // 相册:叠放图片
            drawRoundRect(
                color = tint,
                topLeft = Offset(6.4f, 3.4f),
                size = Size(14.2f, 14.2f),
                cornerRadius = CornerRadius(2.4f, 2.4f),
                style = stroke,
            )
            val p = Path().apply {
                moveTo(3.4f, 7.4f)
                lineTo(3.4f, 18f)
                quadraticBezierTo(3.4f, 20.4f, 5.8f, 20.4f)
                lineTo(16.4f, 20.4f)
            }
            drawPath(p, tint, style = stroke)
            val mountain = Path().apply {
                moveTo(8.8f, 14f)
                lineTo(11.2f, 11.4f)
                lineTo(13.4f, 13.8f)
                lineTo(15f, 12.2f)
                lineTo(17.6f, 14.8f)
            }
            drawPath(mountain, tint, style = strokeStyle(tint, w * 0.8f))
        }
        ChatIcon.Film -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(3.2f, 5f),
                size = Size(17.6f, 14f),
                cornerRadius = CornerRadius(2.2f, 2.2f),
                style = stroke,
            )
            drawLine(tint, Offset(7.4f, 5f), Offset(7.4f, 19f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(16.6f, 5f), Offset(16.6f, 19f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(3.2f, 9.6f), Offset(7.4f, 9.6f), strokeWidth = w)
            drawLine(tint, Offset(3.2f, 14.4f), Offset(7.4f, 14.4f), strokeWidth = w)
            drawLine(tint, Offset(16.6f, 9.6f), Offset(20.8f, 9.6f), strokeWidth = w)
            drawLine(tint, Offset(16.6f, 14.4f), Offset(20.8f, 14.4f), strokeWidth = w)
            val play = Path().apply {
                moveTo(10.2f, 9.4f)
                lineTo(14f, 12f)
                lineTo(10.2f, 14.6f)
                close()
            }
            drawPath(play, tint, style = strokeStyle(tint, w * 0.85f))
        }
        ChatIcon.Reading -> {
            val p = Path().apply {
                moveTo(12f, 6.4f)
                quadraticBezierTo(9f, 4.4f, 3.4f, 5.2f)
                lineTo(3.4f, 18.2f)
                quadraticBezierTo(9f, 17.4f, 12f, 19.4f)
                quadraticBezierTo(15f, 17.4f, 20.6f, 18.2f)
                lineTo(20.6f, 5.2f)
                quadraticBezierTo(15f, 4.4f, 12f, 6.4f)
                close()
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(12f, 6.4f), Offset(12f, 19.4f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Notebook -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(5f, 3.4f),
                size = Size(14.4f, 17.2f),
                cornerRadius = CornerRadius(2.4f, 2.4f),
                style = stroke,
            )
            drawLine(tint, Offset(8.4f, 3.4f), Offset(8.4f, 20.6f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(11.2f, 8f), Offset(16.4f, 8f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(11.2f, 12f), Offset(16.4f, 12f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(11.2f, 16f), Offset(14.6f, 16f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Document -> {
            val p = Path().apply {
                moveTo(6f, 3.4f)
                lineTo(14f, 3.4f)
                lineTo(18.6f, 8f)
                lineTo(18.6f, 20.6f)
                lineTo(6f, 20.6f)
                close()
            }
            drawPath(p, tint, style = stroke)
            val fold = Path().apply {
                moveTo(14f, 3.4f)
                lineTo(14f, 8f)
                lineTo(18.6f, 8f)
            }
            drawPath(fold, tint, style = stroke)
            drawLine(tint, Offset(9f, 12.4f), Offset(15.4f, 12.4f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(9f, 16.2f), Offset(13.8f, 16.2f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Camera -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(2.6f, 6.4f),
                size = Size(18.8f, 14f),
                cornerRadius = CornerRadius(3f, 3f),
                style = stroke,
            )
            val bump = Path().apply {
                moveTo(7.2f, 6.4f)
                lineTo(9.2f, 3.8f)
                lineTo(14.8f, 3.8f)
                lineTo(16.8f, 6.4f)
            }
            drawPath(bump, tint, style = stroke)
            drawCircle(tint, 3.2f, Offset(12f, 13.2f), style = Stroke(width = w))
        }
        ChatIcon.VideoCamera -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(2.6f, 6.2f),
                size = Size(12.8f, 11.6f),
                cornerRadius = CornerRadius(2.6f, 2.6f),
                style = stroke,
            )
            val lens = Path().apply {
                moveTo(15.4f, 10.4f)
                lineTo(21.4f, 7f)
                lineTo(21.4f, 17f)
                lineTo(15.4f, 13.6f)
                close()
            }
            drawPath(lens, tint, style = stroke)
        }
        ChatIcon.VideoCameraOff -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(2.6f, 6.2f),
                size = Size(12.8f, 11.6f),
                cornerRadius = CornerRadius(2.6f, 2.6f),
                style = stroke,
            )
            val lens = Path().apply {
                moveTo(15.4f, 10.4f)
                lineTo(21.4f, 7f)
                lineTo(21.4f, 17f)
                lineTo(15.4f, 13.6f)
                close()
            }
            drawPath(lens, tint, style = stroke)
            drawLine(tint, Offset(3.4f, 3.4f), Offset(20.6f, 20.6f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
        }
        ChatIcon.CameraSwitch -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(3f, 6.4f),
                size = Size(18f, 12.6f),
                cornerRadius = CornerRadius(2.8f, 2.8f),
                style = stroke,
            )
            drawCircle(tint, 2.8f, Offset(12f, 12.8f), style = Stroke(width = w))
            val a = Path().apply {
                moveTo(7f, 4f)
                quadraticBezierTo(9.4f, 2.2f, 12f, 2.2f)
                quadraticBezierTo(14.8f, 2.2f, 17f, 4.2f)
            }
            drawPath(a, tint, style = strokeStyle(tint, w * 0.85f))
            drawLine(tint, Offset(17f, 4.2f), Offset(17f, 1.8f), strokeWidth = w * 0.85f, cap = StrokeCap.Round)
            drawLine(tint, Offset(17f, 4.2f), Offset(19.4f, 3.8f), strokeWidth = w * 0.85f, cap = StrokeCap.Round)
        }
        ChatIcon.Microphone -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(9f, 2.8f),
                size = Size(6f, 11.4f),
                cornerRadius = CornerRadius(3f, 3f),
                style = stroke,
            )
            val arc = Path().apply {
                moveTo(5.4f, 11.4f)
                quadraticBezierTo(5.4f, 17.6f, 12f, 17.6f)
                quadraticBezierTo(18.6f, 17.6f, 18.6f, 11.4f)
            }
            drawPath(arc, tint, style = stroke)
            drawLine(tint, Offset(12f, 17.6f), Offset(12f, 21.2f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(8.6f, 21.2f), Offset(15.4f, 21.2f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.MicrophoneMuted -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(9f, 2.8f),
                size = Size(6f, 11.4f),
                cornerRadius = CornerRadius(3f, 3f),
                style = stroke,
            )
            val arc = Path().apply {
                moveTo(5.4f, 11.4f)
                quadraticBezierTo(5.4f, 17.6f, 12f, 17.6f)
                quadraticBezierTo(18.6f, 17.6f, 18.6f, 11.4f)
            }
            drawPath(arc, tint, style = stroke)
            drawLine(tint, Offset(12f, 17.6f), Offset(12f, 21.2f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(3.4f, 3.4f), Offset(20.6f, 20.6f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
        }
        ChatIcon.Grid -> {
            drawRoundRect(tint, Offset(3.6f, 3.6f), Size(7.2f, 7.2f), CornerRadius(1.6f, 1.6f), style = stroke)
            drawRoundRect(tint, Offset(13.2f, 3.6f), Size(7.2f, 7.2f), CornerRadius(1.6f, 1.6f), style = stroke)
            drawRoundRect(tint, Offset(3.6f, 13.2f), Size(7.2f, 7.2f), CornerRadius(1.6f, 1.6f), style = stroke)
            drawRoundRect(tint, Offset(13.2f, 13.2f), Size(7.2f, 7.2f), CornerRadius(1.6f, 1.6f), style = stroke)
        }
        ChatIcon.Focus -> {
            // 主画面:大框 + 右下小框
            drawRoundRect(tint, Offset(3.2f, 3.6f), Size(17.6f, 13.2f), CornerRadius(2f, 2f), style = stroke)
            drawRoundRect(tint, Offset(14f, 13.6f), Size(6.8f, 6.8f), CornerRadius(1.4f, 1.4f), style = stroke)
        }
        ChatIcon.Minimize -> {
            drawLine(tint, Offset(5f, 12f), Offset(19f, 12f), strokeWidth = w * 1.15f, cap = StrokeCap.Round)
        }
        ChatIcon.Hangup -> {
            // 开关式挂断:圆底 + 听筒
            drawCircle(tint, 9.4f, Offset(12f, 12f), style = stroke)
            val p = Path().apply {
                moveTo(8.2f, 10.4f)
                lineTo(9.4f, 9f)
                lineTo(11.2f, 10.2f)
                lineTo(10.4f, 11.6f)
                quadraticBezierTo(11.6f, 13.2f, 13.2f, 13.8f)
                lineTo(14.2f, 12.8f)
                lineTo(15.8f, 14.2f)
                lineTo(14.6f, 15.6f)
                quadraticBezierTo(11.4f, 15.4f, 8.2f, 10.4f)
                close()
            }
            drawPath(p, tint, style = Stroke(width = w * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        ChatIcon.Expand -> {
            // 双栏收起/展开:面板 + 指向左
            drawRoundRect(tint, Offset(3f, 4.4f), Size(18f, 15.2f), CornerRadius(2.4f, 2.4f), style = stroke)
            drawLine(tint, Offset(9.2f, 4.4f), Offset(9.2f, 19.6f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(14.2f, 9.4f), Offset(11.2f, 12f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(11.2f, 12f), Offset(14.2f, 14.6f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Fold -> {
            drawRoundRect(tint, Offset(3f, 4.4f), Size(18f, 15.2f), CornerRadius(2.4f, 2.4f), style = stroke)
            drawLine(tint, Offset(9.2f, 4.4f), Offset(9.2f, 19.6f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(11.4f, 9.4f), Offset(14.4f, 12f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(14.4f, 12f), Offset(11.4f, 14.6f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Close -> {
            drawLine(tint, Offset(6f, 6f), Offset(18f, 18f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
            drawLine(tint, Offset(18f, 6f), Offset(6f, 18f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
        }
        ChatIcon.Pin -> {
            val p = Path().apply {
                moveTo(12f, 3.2f)
                quadraticBezierTo(16.8f, 3.2f, 16.8f, 8f)
                quadraticBezierTo(16.8f, 11.6f, 12f, 14.8f)
                quadraticBezierTo(7.2f, 11.6f, 7.2f, 8f)
                quadraticBezierTo(7.2f, 3.2f, 12f, 3.2f)
                close()
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(12f, 14.8f), Offset(12f, 21f), strokeWidth = w, cap = StrokeCap.Round)
        }
        ChatIcon.Search -> {
            drawCircle(tint, 6.8f, Offset(10.6f, 10.6f), style = stroke)
            drawLine(tint, Offset(15.6f, 15.6f), Offset(20.4f, 20.4f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
        }
        ChatIcon.Check -> {
            val p = Path().apply {
                moveTo(5f, 12.6f)
                lineTo(9.8f, 17.2f)
                lineTo(19f, 7f)
            }
            drawPath(p, tint, style = stroke)
        }
        ChatIcon.Trash -> {
            drawLine(tint, Offset(4f, 6.8f), Offset(20f, 6.8f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(9.2f, 3.8f), Offset(14.8f, 3.8f), strokeWidth = w, cap = StrokeCap.Round)
            val p = Path().apply {
                moveTo(6.2f, 6.8f)
                lineTo(7.2f, 19.4f)
                quadraticBezierTo(7.4f, 20.6f, 8.6f, 20.6f)
                lineTo(15.4f, 20.6f)
                quadraticBezierTo(16.6f, 20.6f, 16.8f, 19.4f)
                lineTo(17.8f, 6.8f)
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(10.2f, 10.4f), Offset(10.2f, 17.2f), strokeWidth = w * 0.85f, cap = StrokeCap.Round)
            drawLine(tint, Offset(13.8f, 10.4f), Offset(13.8f, 17.2f), strokeWidth = w * 0.85f, cap = StrokeCap.Round)
        }
        ChatIcon.ArrowUp -> {
            drawLine(tint, Offset(12f, 4.4f), Offset(12f, 19.2f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
            drawLine(tint, Offset(6.2f, 10.2f), Offset(12f, 4.4f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
            drawLine(tint, Offset(17.8f, 10.2f), Offset(12f, 4.4f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
        }
        ChatIcon.ArrowDown -> {
            drawLine(tint, Offset(12f, 4.8f), Offset(12f, 19.6f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
            drawLine(tint, Offset(6.2f, 13.8f), Offset(12f, 19.6f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
            drawLine(tint, Offset(17.8f, 13.8f), Offset(12f, 19.6f), strokeWidth = w * 1.1f, cap = StrokeCap.Round)
        }
        ChatIcon.ChatDot -> {
            // 评论气泡
            val p = Path().apply {
                moveTo(5f, 4.4f)
                lineTo(19f, 4.4f)
                quadraticBezierTo(21f, 4.4f, 21f, 6.4f)
                lineTo(21f, 14.4f)
                quadraticBezierTo(21f, 16.4f, 19f, 16.4f)
                lineTo(11.2f, 16.4f)
                lineTo(7f, 20f)
                lineTo(7f, 16.4f)
                lineTo(5f, 16.4f)
                quadraticBezierTo(3f, 16.4f, 3f, 14.4f)
                lineTo(3f, 6.4f)
                quadraticBezierTo(3f, 4.4f, 5f, 4.4f)
                close()
            }
            drawPath(p, tint, style = stroke)
            drawCircle(tint, 1.1f, Offset(8.2f, 10.4f))
            drawCircle(tint, 1.1f, Offset(12f, 10.4f))
            drawCircle(tint, 1.1f, Offset(15.8f, 10.4f))
        }
    }
}

private fun DrawScope.spark(center: Offset, r: Float, color: Color) {
    drawLine(color, Offset(center.x - r, center.y), Offset(center.x + r, center.y), strokeWidth = 1.4f, cap = StrokeCap.Round)
    drawLine(color, Offset(center.x, center.y - r), Offset(center.x, center.y + r), strokeWidth = 1.4f, cap = StrokeCap.Round)
    drawLine(color, Offset(center.x - r * 0.55f, center.y - r * 0.55f), Offset(center.x + r * 0.55f, center.y + r * 0.55f), strokeWidth = 1.1f, cap = StrokeCap.Round)
    drawLine(color, Offset(center.x + r * 0.55f, center.y - r * 0.55f), Offset(center.x - r * 0.55f, center.y + r * 0.55f), strokeWidth = 1.1f, cap = StrokeCap.Round)
}

internal fun starPath(cx: Float, cy: Float, outer: Float, inner: Float): Path {
    val path = Path()
    var startAngle = -Math.PI / 2.0
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outer else inner
        val x = cx + (r * kotlin.math.cos(startAngle)).toFloat()
        val y = cy + (r * kotlin.math.sin(startAngle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        startAngle += Math.PI / 5.0
    }
    path.close()
    return path
}

/** 站内对象卡片/选择器图标映射:真实线性图标替代旧版星号字符 */
@Composable
internal fun ChatObjectIcon(objType: String?, tint: Color, size: Dp = 22.dp) {
    val icon = when (objType?.uppercase()) {
        "ALBUM" -> ChatIcon.Collection
        "PHOTO" -> ChatIcon.Camera
        "VIDEO" -> ChatIcon.Film
        "BLOG", "DIARY" -> ChatIcon.Document
        "BOOK" -> ChatIcon.Reading
        "WISH" -> ChatIcon.Star
        "MATCH" -> ChatIcon.Trophy
        else -> ChatIcon.Document
    }
    ChatIconView(icon = icon, tint = tint, size = size)
}

private val GAME_TILE_LIGHT = Color(0xFFEFDFC3)
private val GAME_TILE_DARK = Color(0xFFCEBA9B)
private val GAME_INK = Color(0xFF594737)
private val GAME_AMBER = Color(0xFFD3A257)
private val GAME_CLAY = Color(0xFFB6664E)
private val GAME_SAGE = Color(0xFF849579)
private val GAME_CREAM = Color(0xFFFFF2D6)
private val GAME_CHAR = Color(0xFF393C38)

/**
 * 游戏图标磁贴:对照 Web GameIcon.vue 与 13 个内联 SVG(gameIcons 目录)绘制真实图形,
 * 不使用字母占位。code 接受 'game_eight_ball' / 'eight_ball' 两种写法。
 */
@Composable
internal fun GameIconTile(
    code: String,
    palette: Palette,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val key = code.removePrefix("game_")
    val tile = if (palette.isDark) GAME_TILE_DARK else GAME_TILE_LIGHT
    val shape = RoundedCornerShape(size * 0.25f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tile, shape)
            .border(1.dp, Color(89, 71, 55).copy(alpha = 0.14f), shape),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val unit = this.size.minDimension / 48f
            scale(unit, unit, pivot = Offset.Zero) {
                drawGameMotif(key)
            }
        }
    }
}

private fun DrawScope.drawGameMotif(key: String) {
    val ink = GAME_INK
    val sw = 1.9f
    when (key) {
        "eight_ball" -> {
            drawCircle(GAME_CHAR, 13.2f, Offset(24f, 24f))
            drawCircle(GAME_CREAM, 5.2f, Offset(24f, 24f))
            drawCircle(GAME_CREAM, 1.2f, Offset(21.6f, 21.6f))
            drawCircle(GAME_CREAM, 1.2f, Offset(26.4f, 26.4f))
            drawRoundRect(
                color = GAME_CREAM,
                topLeft = Offset(15.8f, 6.4f),
                size = Size(8.4f, 8.4f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawCircle(ink, 1.1f, Offset(20f, 10.6f))
            drawCircle(ink, 1.1f, Offset(24f, 10.6f))
            drawCircle(ink, 1.1f, Offset(28f, 10.6f))
            drawLine(ink, Offset(10f, 34.4f), Offset(38f, 34.4f), strokeWidth = 2.2f, cap = StrokeCap.Round)
        }
        "bubble" -> {
            drawCircle(GAME_SAGE, 4.4f, Offset(13f, 18f))
            drawCircle(GAME_AMBER, 5.2f, Offset(23f, 14f))
            drawCircle(GAME_CLAY, 4.4f, Offset(33f, 19f))
            drawCircle(GAME_AMBER, 4.2f, Offset(18f, 28f))
            drawCircle(GAME_SAGE, 5f, Offset(29f, 29f))
            drawCircle(GAME_CREAM, 1.6f, Offset(11.6f, 16.4f))
            drawCircle(GAME_CREAM, 1.8f, Offset(21.4f, 12.4f))
            drawCircle(GAME_CREAM, 1.6f, Offset(31.4f, 17.4f))
            val launcher = Path().apply {
                moveTo(24f, 38f)
                lineTo(24f, 33f)
                lineTo(31.6f, 35.4f)
                lineTo(26f, 38f)
                lineTo(32f, 40.4f)
                lineTo(24f, 43f)
                close()
            }
            drawPath(launcher, ink, style = strokeStyle(ink, sw))
        }
        "2048" -> {
            drawRoundRect(GAME_CREAM, Offset(7f, 8f), Size(15.6f, 15.6f), CornerRadius(3.2f, 3.2f))
            drawRoundRect(GAME_AMBER, Offset(25.4f, 8f), Size(15.6f, 15.6f), CornerRadius(3.2f, 3.2f))
            drawRoundRect(GAME_SAGE, Offset(7f, 26.4f), Size(15.6f, 15.6f), CornerRadius(3.2f, 3.2f))
            drawRoundRect(GAME_CLAY, Offset(25.4f, 26.4f), Size(15.6f, 15.6f), CornerRadius(3.2f, 3.2f))
            drawLine(ink, Offset(14.8f, 12f), Offset(14.8f, 19.6f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawCircle(GAME_CHAR, 2.2f, Offset(33.2f, 15.8f))
            drawCircle(GAME_CREAM, 1f, Offset(33.2f, 15.8f))
            drawLine(ink, Offset(12f, 34.4f), Offset(18.4f, 34.4f), strokeWidth = 1.8f, cap = StrokeCap.Round)
            drawLine(ink, Offset(31f, 30.6f), Offset(35.4f, 30.6f), strokeWidth = 1.8f, cap = StrokeCap.Round)
            drawLine(ink, Offset(31f, 34.2f), Offset(35.4f, 34.2f), strokeWidth = 1.8f, cap = StrokeCap.Round)
            drawLine(ink, Offset(31f, 37.8f), Offset(35.4f, 37.8f), strokeWidth = 1.8f, cap = StrokeCap.Round)
        }
        "sudoku" -> {
            for (i in 0..4) {
                val p = 7f + i * 8.5f
                val width = if (i == 0 || i == 4) 2.2f else if (i == 2) 1.7f else 1f
                drawLine(ink.copy(alpha = if (i == 0 || i == 4 || i == 2) 0.9f else 0.5f), Offset(p, 7f), Offset(p, 41f), strokeWidth = width, cap = StrokeCap.Round)
                drawLine(ink.copy(alpha = if (i == 0 || i == 4 || i == 2) 0.9f else 0.5f), Offset(7f, p), Offset(41f, p), strokeWidth = width, cap = StrokeCap.Round)
            }
            drawRoundRect(GAME_AMBER, Offset(16.4f, 16.4f), Size(7.2f, 7.2f), CornerRadius(1.4f, 1.4f))
            drawCircle(ink, 1.3f, Offset(12.8f, 12.8f))
            drawCircle(GAME_CLAY, 1.6f, Offset(35.2f, 12.8f))
            drawCircle(GAME_SAGE, 1.6f, Offset(12.8f, 35.2f))
            drawCircle(GAME_CHAR, 1.4f, Offset(35.2f, 35.2f))
        }
        "minesweeper" -> {
            drawRoundRect(GAME_CREAM, Offset(8f, 8f), Size(32f, 32f), CornerRadius(5f, 5f), style = strokeStyle(ink, sw))
            drawLine(ink, Offset(22f, 13f), Offset(22f, 25f), strokeWidth = 2.4f, cap = StrokeCap.Round)
            val flag = Path().apply {
                moveTo(22.4f, 13.4f)
                lineTo(34f, 17.4f)
                lineTo(22.4f, 21.4f)
                close()
            }
            drawPath(flag, GAME_CLAY)
            drawLine(ink, Offset(16f, 30f), Offset(28f, 30f), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawCircle(GAME_CHAR, 3.4f, Offset(35f, 35f))
            drawLine(ink, Offset(35f, 30.4f), Offset(35f, 39.6f), strokeWidth = 1.6f, cap = StrokeCap.Round)
            drawLine(ink, Offset(30.4f, 35f), Offset(39.6f, 35f), strokeWidth = 1.6f, cap = StrokeCap.Round)
        }
        "petlink" -> {
            drawRoundRect(GAME_CREAM, Offset(5.4f, 7f), Size(17.6f, 17.6f), CornerRadius(4f, 4f), style = strokeStyle(ink, sw))
            drawRoundRect(GAME_AMBER, Offset(24.6f, 23f), Size(17.6f, 17.6f), CornerRadius(4f, 4f), style = strokeStyle(ink, sw))
            // 猫脸
            val earL = Path().apply { moveTo(9.4f, 12.2f); lineTo(10.6f, 9f); lineTo(13.4f, 11.2f); close() }
            val earR = Path().apply { moveTo(19.6f, 12.2f); lineTo(18.4f, 9f); lineTo(15.6f, 11.2f); close() }
            drawPath(earL, ink)
            drawPath(earR, ink)
            drawCircle(ink, 1.5f, Offset(12f, 16.2f))
            drawCircle(ink, 1.5f, Offset(16.8f, 16.2f))
            drawCircle(GAME_CLAY, 1f, Offset(14.4f, 18.2f))
            val earL2 = Path().apply { moveTo(28.8f, 28.2f); lineTo(30f, 25f); lineTo(32.8f, 27.2f); close() }
            val earR2 = Path().apply { moveTo(39f, 28.2f); lineTo(37.8f, 25f); lineTo(35f, 27.2f); close() }
            drawPath(earL2, ink)
            drawPath(earR2, ink)
            drawCircle(ink, 1.5f, Offset(31.4f, 32.2f))
            drawCircle(ink, 1.5f, Offset(36.2f, 32.2f))
            drawCircle(GAME_CLAY, 1f, Offset(33.8f, 34.2f))
        }
        "tetris" -> {
            val block = 7.4f
            fun cell(col: Int, row: Int, color: Color) {
                drawRoundRect(color, Offset(7f + col * block, 7f + row * block), Size(block - 1.2f, block - 1.2f), CornerRadius(1.6f, 1.6f))
            }
            cell(0, 0, GAME_SAGE)
            cell(1, 0, GAME_SAGE)
            cell(0, 1, GAME_SAGE)
            cell(1, 1, GAME_AMBER)
            cell(2, 2, GAME_CLAY)
            cell(3, 2, GAME_CLAY)
            cell(2, 3, GAME_AMBER)
            cell(3, 3, GAME_AMBER)
            cell(4, 4, GAME_SAGE)
            cell(5, 4, GAME_CREAM)
            cell(4, 5, GAME_CREAM)
            cell(5, 5, GAME_SAGE)
            drawRoundRect(ink, Offset(7f, 7f), Size(33.4f, 33.4f), CornerRadius(3f, 3f), style = strokeStyle(ink, 1.4f))
        }
        "snake" -> {
            val body = Path().apply {
                moveTo(9f, 36.6f)
                lineTo(26f, 36.6f)
                quadraticBezierTo(34f, 36.6f, 34f, 29.6f)
                quadraticBezierTo(34f, 23f, 26f, 23f)
                lineTo(17f, 23f)
                quadraticBezierTo(11.4f, 23f, 11.4f, 18f)
                quadraticBezierTo(11.4f, 13f, 18f, 13f)
                lineTo(25f, 13f)
            }
            drawPath(body, GAME_SAGE, style = Stroke(width = 5.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(body, ink, style = Stroke(width = 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(GAME_SAGE, 5.8f, Offset(28f, 13f))
            drawCircle(GAME_CREAM, 1.8f, Offset(30f, 11.4f))
            drawCircle(ink, 1f, Offset(30.2f, 11.4f))
            drawLine(GAME_CLAY, Offset(32.4f, 14.2f), Offset(37f, 16f), strokeWidth = 1.2f, cap = StrokeCap.Round)
            drawCircle(GAME_CLAY, 5.4f, Offset(38f, 33f))
            drawLine(ink, Offset(38f, 28f), Offset(38f, 30f), strokeWidth = 1.6f, cap = StrokeCap.Round)
            val leaf = Path().apply { moveTo(38f, 28f); quadraticBezierTo(42f, 26f, 42.4f, 29.4f); quadraticBezierTo(40f, 29.8f, 38f, 28f); close() }
            drawPath(leaf, GAME_SAGE)
        }
        "mahjong" -> {
            drawRoundRect(GAME_CREAM, Offset(9f, 6f), Size(30f, 36f), CornerRadius(4.6f, 4.6f), style = strokeStyle(ink, sw))
            drawRoundRect(ink.copy(alpha = 0.35f), Offset(13.4f, 10f), Size(21.2f, 28f), CornerRadius(3f, 3f), style = Stroke(width = 1.2f, cap = StrokeCap.Round))
            drawCircle(GAME_CLAY, 3.4f, Offset(24f, 17.4f))
            drawCircle(GAME_CREAM, 1.3f, Offset(24f, 17.4f))
            val bamboo = Path().apply {
                moveTo(24f, 23.4f)
                lineTo(24f, 35f)
                moveTo(19f, 27.4f)
                lineTo(29f, 27.4f)
                moveTo(19f, 32f)
                lineTo(29f, 32f)
            }
            drawPath(bamboo, GAME_SAGE, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
            drawPath(bamboo, ink, style = Stroke(width = 1f, cap = StrokeCap.Round))
        }
        "ludo" -> {
            drawRoundRect(GAME_CREAM, Offset(7f, 7f), Size(34f, 34f), CornerRadius(5f, 5f), style = strokeStyle(ink, sw))
            drawLine(ink, Offset(24f, 7f), Offset(24f, 41f), strokeWidth = 1.6f)
            drawLine(ink, Offset(7f, 24f), Offset(41f, 24f), strokeWidth = 1.6f)
            drawRoundRect(GAME_AMBER, Offset(10.4f, 10.4f), Size(9.6f, 9.6f), CornerRadius(2f, 2f))
            drawRoundRect(GAME_SAGE, Offset(28f, 10.4f), Size(9.6f, 9.6f), CornerRadius(2f, 2f))
            drawRoundRect(GAME_CLAY, Offset(10.4f, 28f), Size(9.6f, 9.6f), CornerRadius(2f, 2f))
            drawRoundRect(GAME_CHAR, Offset(28f, 28f), Size(9.6f, 9.6f), CornerRadius(2f, 2f))
            val plane = Path().apply {
                moveTo(24f, 15f)
                lineTo(28.2f, 23.6f)
                lineTo(24f, 22.4f)
                lineTo(19.8f, 23.6f)
                close()
            }
            drawPath(plane, GAME_CREAM)
            drawPath(plane, ink, style = Stroke(width = 1.2f, join = StrokeJoin.Round))
            drawCircle(GAME_AMBER, 2f, Offset(37f, 37f))
            drawCircle(GAME_CREAM, 0.9f, Offset(37f, 37f))
        }
        "solitaire" -> {
            drawRoundRect(GAME_CREAM, Offset(7f, 9f), Size(17f, 25f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            drawRoundRect(GAME_CREAM, Offset(12f, 6.4f), Size(17f, 25f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            drawRoundRect(GAME_CREAM, Offset(24f, 12f), Size(17f, 25f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            val spade = Path().apply {
                moveTo(32.4f, 17f)
                quadraticBezierTo(28f, 23f, 26.4f, 26.4f)
                quadraticBezierTo(25.4f, 30f, 29.4f, 29.8f)
                quadraticBezierTo(31f, 29.8f, 32.4f, 28.4f)
                quadraticBezierTo(33.8f, 29.8f, 35.4f, 29.8f)
                quadraticBezierTo(39.4f, 30f, 38.4f, 26.4f)
                quadraticBezierTo(36.8f, 23f, 32.4f, 17f)
                close()
            }
            drawPath(spade, GAME_CHAR)
            drawLine(ink, Offset(32.4f, 28.4f), Offset(32.4f, 32.4f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            drawLine(ink, Offset(29.6f, 32.4f), Offset(35.2f, 32.4f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            drawCircle(GAME_CLAY, 2.2f, Offset(11.4f, 14f))
        }
        "spider" -> {
            drawRoundRect(GAME_CREAM, Offset(6.4f, 8f), Size(17.4f, 25f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            drawRoundRect(GAME_CREAM, Offset(12f, 11.6f), Size(17.4f, 25f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            drawRoundRect(GAME_CREAM, Offset(18f, 15f), Size(17.4f, 25f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            drawCircle(GAME_CHAR, 4f, Offset(27f, 21.4f))
            drawCircle(GAME_CHAR, 2.6f, Offset(27f, 27f))
            val legs = Path().apply {
                moveTo(23.4f, 20.4f); lineTo(18.6f, 17.4f); lineTo(17f, 13.8f)
                moveTo(30.6f, 20.4f); lineTo(35.4f, 17.4f); lineTo(37f, 13.8f)
                moveTo(23.2f, 23f); lineTo(17.2f, 23f); lineTo(14f, 20.4f)
                moveTo(30.8f, 23f); lineTo(36.8f, 23f); lineTo(40f, 20.4f)
                moveTo(23.4f, 26.6f); lineTo(18f, 29f); lineTo(16.8f, 33f)
                moveTo(30.6f, 26.6f); lineTo(36f, 29f); lineTo(37.2f, 33f)
                moveTo(24.4f, 29.4f); lineTo(20.4f, 34.6f); lineTo(20.8f, 38.4f)
                moveTo(29.6f, 29.4f); lineTo(33.6f, 34.6f); lineTo(33.2f, 38.4f)
            }
            drawPath(legs, GAME_CHAR, style = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(GAME_CREAM, 1f, Offset(25.8f, 20.4f))
            drawCircle(GAME_CREAM, 1f, Offset(28.2f, 20.4f))
        }
        "freecell" -> {
            drawRoundRect(GAME_CREAM, Offset(6f, 7.6f), Size(17f, 24.4f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            drawRoundRect(GAME_AMBER, Offset(12.4f, 11.2f), Size(17f, 24.4f), CornerRadius(3f, 3f))
            drawRoundRect(ink.copy(alpha = 0.4f), Offset(12.4f, 11.2f), Size(17f, 24.4f), CornerRadius(3f, 3f), style = Stroke(width = 1.2f))
            drawRoundRect(GAME_CREAM, Offset(24.4f, 16f), Size(17f, 24.4f), CornerRadius(3f, 3f), style = strokeStyle(ink, sw))
            drawCircle(GAME_CHAR, 3f, Offset(15.6f, 20f))
            drawCircle(GAME_CREAM, 0.9f, Offset(14.8f, 19.2f))
            val heart = Path().apply {
                moveTo(33f, 29.4f)
                cubicTo(30f, 26.2f, 29.4f, 23.4f, 31.6f, 22.6f)
                cubicTo(32.8f, 22.2f, 33f, 23.6f, 33f, 24.2f)
                cubicTo(33f, 23.6f, 33.2f, 22.2f, 34.4f, 22.6f)
                cubicTo(36.6f, 23.4f, 36f, 26.2f, 33f, 29.4f)
                close()
            }
            drawPath(heart, GAME_CLAY)
            drawLine(GAME_CLAY, Offset(9f, 22f), Offset(16f, 22f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(GAME_CLAY, Offset(9f, 26f), Offset(14f, 26f), strokeWidth = 2f, cap = StrokeCap.Round)
        }
        else -> {
            drawRoundRect(GAME_CREAM, Offset(8f, 8f), Size(32f, 32f), CornerRadius(7f, 7f), style = strokeStyle(ink, 2f))
            drawCircle(GAME_AMBER, 5.4f, Offset(24f, 24f))
            drawCircle(ink, 1.6f, Offset(24f, 24f))
        }
    }
}
