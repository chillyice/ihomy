package top.ihomy.app.nativeclient.features.main

import java.net.URI

/**
 * 对齐 web `native/deeplink.js` 的地址解析:
 * `ihomy://plan?date=...` 手动剥前缀,`ihomy:` 同理,站内路径原样,http(s) 取 path+search+hash。
 * content:// / file:// / blob: 是「用 ihomy 打开」的文件地址,交给 ShareIntake,不进站内路由。
 */
fun parseDeepLinkPath(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (Regex("^(content|file|blob):", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
    val path = when {
        text.startsWith("ihomy://") -> "/" + text.removePrefix("ihomy://").trimStart('/')
        text.startsWith("ihomy:") -> "/" + text.removePrefix("ihomy:").trimStart('/')
        text.startsWith("/") -> text
        else -> runCatching {
            val uri = URI(text)
            val scheme = uri.scheme?.lowercase().orEmpty()
            if (scheme != "http" && scheme != "https") return null
            val p = uri.rawPath.orEmpty().ifEmpty { "/" }
            val q = uri.rawQuery?.let { "?$it" }.orEmpty()
            val h = uri.rawFragment?.let { "#$it" }.orEmpty()
            p + q + h
        }.getOrNull()
    }
    if (path.isNullOrBlank() || !path.startsWith("/")) return null
    // 去掉一次性动作参数 draft / search,避免分享草稿 nonce 留在前端路由上
    val hashAt = path.indexOf('#')
    val hash = if (hashAt >= 0) path.substring(hashAt) else ""
    val noHash = if (hashAt >= 0) path.substring(0, hashAt) else path
    val queryAt = noHash.indexOf('?')
    val pathname = if (queryAt >= 0) noHash.substring(0, queryAt) else noHash
    val query = if (queryAt >= 0) noHash.substring(queryAt + 1) else ""
    val kept = query.split('&').filter { it.isNotBlank() && !it.startsWith("draft=") && it != "search=1" }
    return pathname + (if (kept.isNotEmpty()) "?" + kept.joinToString("&") else "") + hash
}
