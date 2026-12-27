package top.ihomy.app.nativeclient.core.config

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

import top.ihomy.app.nativeclient.BuildConfig

/**
 * 应用级常量:接口基址、站点 origin、版本号。
 * 接口基址默认 https://ihomy.top/api,可在 local.properties / -P 用 ihomy.apiBase 覆盖。
 */
object AppConfig {
    val apiBase: String = BuildConfig.IHOMY_API_BASE.trim().trimEnd('/')
    val webOrigin: String = apiBase.removeSuffix("/api").trimEnd('/')
    val appVersion: String = BuildConfig.IHOMY_VERSION_NAME
    val appVersionCode: Int = BuildConfig.IHOMY_VERSION_CODE

    fun isSiteUrl(url: String): Boolean = sameSiteOrigin(url, webOrigin)

    /** 把服务端返回的 /files/... 等相对地址补成完整 URL */
    fun fileUrl(path: String?): String? {
        val raw = path?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        return if (raw.startsWith("/")) webOrigin + raw else "$webOrigin/$raw"
    }

    /** 站内路由拼成 Web 页面地址(WebView 容器用) */
    fun webUrl(route: String): String {
        val clean = route.trimStart('/')
        return "$webOrigin/$clean"
    }
}

/** 文件字段可能包含第三方绝对地址。只把站点凭证交给同协议、主机和端口。 */
internal fun sameSiteOrigin(url: String, origin: String): Boolean {
    val target = url.toHttpUrlOrNull() ?: return false
    val site = origin.toHttpUrlOrNull() ?: return false
    return target.scheme == site.scheme && target.host == site.host && target.port == site.port &&
        target.username.isEmpty() && target.password.isEmpty()
}
