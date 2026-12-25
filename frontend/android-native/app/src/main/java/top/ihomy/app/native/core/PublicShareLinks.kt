package top.ihomy.app.nativeclient.core

import java.net.URI
import java.net.URLDecoder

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

    data class Album(override val token: String) : PublicShareTarget {
        override val key: String get() = "album:$token"
    }
}

fun parsePublicShareLink(raw: String?): PublicShareTarget? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase().orEmpty()
    if (scheme != "http" && scheme != "https" && scheme != "ihomy" && scheme != "ihomy-app") return null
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
        is PublicShareTarget.Album -> PublicShareTarget.Album(token)
    }
}
