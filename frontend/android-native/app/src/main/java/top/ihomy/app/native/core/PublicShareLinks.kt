package top.ihomy.app.nativeclient.core

import java.net.URI
import java.net.URLDecoder
import top.ihomy.app.nativeclient.core.config.AppConfig

/**
 * 免登录分享链接:健康报表只读快照 `/health/shared/:token`、公开相册 `/album/shared/:token`。
 * 支持站内 https 链接与 `ihomy://` / `ihomy-app://` 自定义 scheme。
 */
sealed interface PublicShareTarget {
    val key: String
    val token: String

    data class Health(override val token: String) : PublicShareTarget {
        override val key: String get() = "health:$token"
    }

    data class Album(override val token: String, val photoKey: String? = null) : PublicShareTarget {
        override val key: String get() = "album:$token" + photoKey?.let { ":$it" }.orEmpty()
    }
}

/** Web 的 p 是 32 位照片定位值的 base36 表示，独立于相册访问令牌。 */
internal fun albumPhotoKey(value: String?): String? =
    value?.lowercase()?.takeIf { it.length in 1..7 && it.all { c -> c in '0'..'9' || c in 'a'..'z' } }

fun parsePublicShareLink(raw: String?): PublicShareTarget? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase().orEmpty()
    when (scheme) {
        "http", "https" -> if (uri.rawUserInfo != null || !AppConfig.isSiteUrl(text)) return null
        "ihomy", "ihomy-app" -> Unit
        else -> return null
    }
    val host = uri.host?.lowercase().orEmpty()
    val rawPath = uri.path.orEmpty()
    // 自定义 scheme 时 host 可能承载第一段路径(ihomy://health/shared/xxx)
    val path = if ((scheme == "ihomy" || scheme == "ihomy-app") && host.isNotBlank()) {
        "/$host$rawPath"
    } else {
        rawPath
    }.trimEnd('/')
    val healthPrefix = "/health/shared/"
    val albumPrefix = "/album/shared/"
    val match = when {
        path.startsWith(healthPrefix) -> PublicShareTarget.Health(path.removePrefix(healthPrefix))
        path.startsWith(albumPrefix) -> PublicShareTarget.Album(path.removePrefix(albumPrefix))
        else -> return null
    }
    val token = runCatching { URLDecoder.decode(match.token, "UTF-8") }.getOrDefault(match.token).trim()
    if (token.isEmpty() || token.contains('/')) return null
    return when (match) {
        is PublicShareTarget.Health -> PublicShareTarget.Health(token)
        is PublicShareTarget.Album -> {
            val rawKey = uri.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("p=") }?.substringAfter('=')
            val photoKey = rawKey?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            PublicShareTarget.Album(token, albumPhotoKey(photoKey))
        }
    }
}
