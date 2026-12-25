package top.ihomy.app.nativeclient.core.auth

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** 登录 / 续期 / 改密返回的用户信息(字段与后端 buildTokens 的 user 一致) */
@Serializable
data class AuthUser(
    val id: Long = 0,
    val username: String = "",
    val nickname: String? = null,
    val avatar: String? = null,
    val role: String? = null,
    val familyId: Long? = null,
    val presenceStatus: String? = null,
    val mustChangePassword: Boolean = false,
    val isOps: Boolean = false,
    val permissions: List<String> = emptyList(),
    val bookLevel: String? = null,
) {
    val displayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: username
}

/** 落盘/加密存储的单条会话快照 */
@Serializable
data class StoredSession(
    val accessToken: String = "",
    val refreshToken: String = "",
    val user: AuthUser? = null,
    val shareToken: String? = null,
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
    val captchaId: String,
    val captchaCode: String,
)

@Serializable
data class CaptchaResponse(
    val captchaId: String = "",
    val image: String = "",
)

@Serializable
data class TokenResponse(
    val accessToken: String = "",
    val refreshToken: String? = null,
    val expiresIn: Long? = null,
    val user: AuthUser? = null,
    val shareToken: String? = null,
)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class LogoutRequest(val refreshToken: String)

@Serializable
data class ChangePasswordRequest(val oldPassword: String, val newPassword: String)

@Serializable
data class SwitchFamilyRequest(val familyId: Long, val setDefault: Boolean = false)

/** 我的家庭列表项 */
@Serializable
data class FamilySummary(
    val familyId: Long = 0,
    val name: String = "",
    val coverImage: String? = null,
    // 后端 family.isDemo 是 tinyint,Jackson 原样输出 1/0,也兼容布尔值
    val isDemo: JsonElement? = null,
    val role: String? = null,
    val isPrimary: Boolean = false,
    val isDefault: Boolean = false,
    val isCurrent: Boolean = false,
) {
    val isDemoFamily: Boolean
        get() = when (val v = isDemo) {
            is JsonPrimitive -> v.booleanOrNull ?: (v.contentOrNull == "1")
            else -> false
        }
}
