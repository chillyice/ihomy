package top.ihomy.app.nativeclient.core.design

import androidx.compose.ui.graphics.Color

/** CSS 的 #RGB、#RGBA、#RRGGBB、#RRGGBBAA。内部表单也允许省略井号。 */
internal fun parseComposeHexColor(hex: String?): Color? {
    var raw = hex?.trim()?.removePrefix("#") ?: return null
    if (raw.length == 3 || raw.length == 4) raw = raw.map { "$it$it" }.joinToString("")
    if (raw.length == 6) raw += "FF"
    if (raw.length != 8 || raw.any { it !in "0123456789abcdefABCDEF" }) return null
    // CSS 把透明度放在最后（RRGGBBAA），Compose Color(Int) 读取 AARRGGBB。
    val rgba = raw.toLong(16).toInt()
    return Color((rgba ushr 8) or (rgba shl 24))
}
