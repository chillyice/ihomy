package top.ihomy.app.nativeclient.core.net

/**
 * 接口错误四类:传输失败、HTTP 错误、业务非 0 码、响应解析失败。
 * 只有业务码 401 或 HTTP 401 视为登录态失效(isUnauthorized)。
 */
sealed class ApiError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Transport(cause: Throwable? = null, message: String = "网络连接失败，请检查网络后重试") :
        ApiError(message, cause)

    class Http(val status: Int, message: String) : ApiError(message)

    class Business(val code: Int, message: String) : ApiError(message)

    class Decoding(cause: Throwable? = null) : ApiError("数据解析失败", cause)

    class EmptyData : ApiError("服务端未返回数据")

    val isUnauthorized: Boolean
        get() = (this is Http && status == 401) || (this is Business && code == 401)

    val isNetwork: Boolean
        get() = this is Transport

    val userMessage: String
        get() = message?.takeIf { it.isNotBlank() } ?: "请求失败"
}
