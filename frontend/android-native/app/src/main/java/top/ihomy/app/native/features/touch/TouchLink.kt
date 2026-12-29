package top.ihomy.app.nativeclient.features.touch

import java.net.URI

/** NFC contains one HTTPS URI. Never pass an arbitrary tag URI to a WebView. */
object TouchLink {
    private val format = Regex("[A-Za-z0-9_-]{22}")

    fun url(origin: String, code: String): String? {
        val site = runCatching { URI(origin) }.getOrNull() ?: return null
        if (site.scheme != "https" || site.host == null || site.rawUserInfo != null ||
            site.rawQuery != null || site.rawFragment != null || !site.rawPath.isNullOrEmpty() ||
            !format.matches(code)
        ) return null
        return "$origin/n/$code"
    }

    fun code(raw: String, origin: String): String? {
        val code = raw.substringAfterLast('/')
        return code.takeIf { url(origin, it) == raw }
    }

    fun writeBlock(writable: Boolean, capacity: Int, bytes: Int, occupied: Boolean, overwrite: Boolean): String? = when {
        !writable -> "readOnly"
        bytes > capacity -> "small"
        occupied && !overwrite -> "occupied"
        else -> null
    }
}
