package top.ihomy.app.nativeclient.features.auth

import java.net.URI
import java.net.URLDecoder

internal enum class AuthInput { Email, NewEmail, Password, NewPassword, Confirm, Captcha, FamilyName, InviteCode, Token }

private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

internal fun authInputError(kind: AuthInput, value: String, matchingPassword: String? = null): String? =
    when (kind) {
        AuthInput.Email, AuthInput.NewEmail -> when {
            value.isBlank() -> "请输入注册邮箱"
            !EMAIL_REGEX.matches(value.trim()) -> "邮箱格式不正确"
            kind == AuthInput.NewEmail && value.trim().length > 100 -> "邮箱长度不能超过 100 个字符"
            else -> null
        }
        AuthInput.Password -> if (value.isEmpty()) "请输入密码" else null
        AuthInput.NewPassword -> if (value.isBlank() || value.length !in 6..30) "密码长度 6-30 位" else null
        AuthInput.Confirm -> when {
            value.isEmpty() -> "请再次输入密码"
            value != matchingPassword -> "两次输入的密码不一致"
            else -> null
        }
        AuthInput.Captcha -> if (value.isBlank()) "请输入验证码" else null
        AuthInput.FamilyName -> if (value.isBlank()) "请输入家庭名称" else null
        AuthInput.InviteCode -> if (value.isBlank()) "请输入邀请码" else null
        AuthInput.Token -> if (value.isBlank()) "请粘贴邮件中的重置链接" else null
    }

/** 令牌有效性由服务端判定。粘贴完整链接时只提取同站重置路由的唯一 token，不把整条 URL 发给服务端。 */
internal fun normalizeResetToken(raw: String, webOrigin: String): String {
    val value = raw.trim()
    if (value.isEmpty() || value.any { it.isWhitespace() }) return ""
    if (value.none { it in ":/?#&=" }) return value
    return runCatching {
        val link = URI(value)
        val origin = URI(webOrigin)
        val trusted = link.scheme.equals(origin.scheme, ignoreCase = true) &&
            link.host.equals(origin.host, ignoreCase = true) && link.port == origin.port &&
            link.userInfo == null && link.path == "/reset-password"
        val app = link.scheme in setOf("ihomy", "ihomy-app") &&
            link.host == "reset-password" && link.path.isNullOrEmpty() && link.userInfo == null
        if (!trusted && !app) return ""
        val encoded = link.rawQuery.orEmpty().split('&').singleOrNull { it.startsWith("token=") }
            ?.removePrefix("token=") ?: return ""
        URLDecoder.decode(encoded, "UTF-8").trim().takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }.orEmpty()
    }.getOrDefault("")
}
