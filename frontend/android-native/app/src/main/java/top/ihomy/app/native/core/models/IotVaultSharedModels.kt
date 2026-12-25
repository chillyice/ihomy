package top.ihomy.app.nativeclient.core.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// ---------- 智能家居 ----------

@Serializable
data class IotConfig(
    val configured: Boolean = false,
    val baseUrl: String? = null,
    val hasToken: Boolean = false,
    val enabled: Boolean = true,
    val lastSyncAt: String? = null,
    val lastError: String? = null,
    val deviceCount: Int = 0,
)

@Serializable
data class IotDevice(
    val id: Long = 0,
    val entityId: String = "",
    val name: String = "",
    val domain: String = "",
    val deviceClass: String? = null,
    val unit: String? = null,
    val room: String? = null,
    val state: String? = null,
    val enabled: Boolean = true,
    val visibility: String? = null,
    val controllable: Boolean = false,
    val lastSeenAt: String? = null,
)

@Serializable
data class IotConfigPayload(
    val baseUrl: String = "",
    val token: String = "",
    val enabled: Boolean = true,
)

@Serializable
data class IotControlPayload(
    val entityId: String = "",
    val service: String = "",
    val data: Map<String, JsonElement>? = null,
)

@Serializable
data class IotDevicePayload(
    val name: String = "",
    val room: String? = null,
    val enabled: Boolean? = null,
    val visibility: String? = null,
)

@Serializable
data class IotTestResult(
    val ok: Boolean = false,
    val locationName: String? = null,
    val version: String? = null,
    val message: String? = null,
)

@Serializable
data class IotHistoryPoint(
    val t: Long = 0,
    val v: String? = null,
)

// ---------- 家庭保险箱 ----------

@Serializable
data class VaultItem(
    val id: Long = 0,
    val kind: String? = "CREDENTIAL",
    val name: String = "",
    val category: String? = null,
    val username: String? = null,
    val passwordMasked: String? = null,
    val secretMasked: String? = null,
    val url: String? = null,
    val tags: String? = null,
    val note: String? = null,
    val ownerId: Long? = null,
    val ownerName: String? = null,
    val visibility: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class VaultPayload(
    val kind: String = "CREDENTIAL",
    val name: String = "",
    val category: String? = null,
    val username: String? = null,
    val password: String? = null,
    val secret: String? = null,
    val url: String? = null,
    val tags: String? = null,
    val note: String? = null,
    val visibility: String? = null,
)

@Serializable
data class VaultRevealPayload(val password: String)

@Serializable
data class VaultPasswordResponse(val password: String? = null)

@Serializable
data class VaultSecretResponse(val secret: String? = null)

// ---------- 分享给我的(亲友圈接收侧) ----------

@Serializable
data class ShareSummaryItem(
    val type: String = "",
    val count: Long = 0,
)

@Serializable
data class ShareReceivedItem(
    val title: String? = null,
    val summary: String? = null,
    val coverUrl: String? = null,
    val createdAt: String? = null,
    val type: String = "",
    val contentId: Long = 0,
    val sharedAt: String? = null,
    val sharedFrom: SharedFrom? = null,
    val readOnly: Boolean = true,
)

@Serializable
data class ShareReceivedPage(
    val type: String? = null,
    val page: Int = 1,
    val size: Int = 20,
    val total: Long = 0,
    val items: List<ShareReceivedItem> = emptyList(),
)
