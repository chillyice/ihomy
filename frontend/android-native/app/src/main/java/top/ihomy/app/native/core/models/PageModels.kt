package top.ihomy.app.nativeclient.core.models

import kotlinx.serialization.Serializable

// ---------- 公告 ----------

@Serializable
data class AnnouncementItem(
    val id: Long = 0,
    val title: String = "",
    val imageUrl: String? = null,
    val linkUrl: String? = null,
    val sortOrder: Int = 0,
    val enabled: Int = 1,
    val startDate: String? = null,
    val endDate: String? = null,
    val createdBy: Long? = null,
    val createdAt: String? = null,
)

@Serializable
data class AnnouncementPayload(
    val title: String,
    val imageUrl: String? = null,
    val linkUrl: String? = null,
    val sortOrder: Int = 0,
    val enabled: Int = 1,
    val startDate: String? = null,
    val endDate: String? = null,
)

@Serializable
data class UploadResult(val url: String = "")

// ---------- 积分商城 ----------

@Serializable
data class PointsStats(
    val balance: Int = 0,
    val checkedToday: Boolean = false,
    val streak: Int = 0,
    val todayPoints: Int = 0,
)

@Serializable
data class AchievementToast(
    val code: String = "",
    val icon: String? = null,
    val score: Int = 0,
)

@Serializable
data class CheckinResult(
    val points: Int = 0,
    val streak: Int = 0,
    val balance: Int = 0,
    val achievements: List<AchievementToast> = emptyList(),
)

@Serializable
data class PointsProduct(
    val id: Long = 0,
    val name: String = "",
    val icon: String? = null,
    val points: Int = 0,
    val stock: Int = -1,
    val perLimit: Int = 0,
    val enabled: Int = 1,
    val redeemedCount: Int = 0,
) {
    val soldOut: Boolean
        get() = enabled != 1 || stock == 0 || (perLimit > 0 && redeemedCount >= perLimit)
}

@Serializable
data class PointsProductPayload(
    val name: String,
    val icon: String? = null,
    val points: Int = 1,
    val stock: Int = -1,
    val perLimit: Int = 0,
    val enabled: Int = 1,
)

@Serializable
data class PointsOrder(
    val id: Long = 0,
    val productName: String = "",
    val pointsSpent: Int = 0,
    val status: String = "PENDING",
    val createdAt: String? = null,
    val nickname: String? = null,
    val userId: Long? = null,
    val familyId: Long? = null,
    val productId: Long? = null,
)

// ---------- 成就 ----------

@Serializable
data class AchievementSummary(
    val level: Int = 1,
    val score: Int = 0,
    val unlocked: Int = 0,
    val total: Int = 0,
    val nextLevelScore: Int = -1,
)

@Serializable
data class AchievementItem(
    val code: String = "",
    val category: String = "",
    val icon: String = "",
    val unlocked: Boolean = false,
    val score: Int = 0,
    val unlockedAt: String? = null,
    val progress: Int = 0,
    val threshold: Int = 0,
)

@Serializable
data class AchievementRanking(
    val userId: Long = 0,
    val name: String = "",
    val avatar: String? = null,
    val unlocked: Int = 0,
    val score: Int = 0,
)

@Serializable
data class AchievementOverview(
    val summary: AchievementSummary = AchievementSummary(),
    val items: List<AchievementItem> = emptyList(),
    val ranking: List<AchievementRanking> = emptyList(),
    val newlyUnlocked: List<AchievementToast> = emptyList(),
)

// ---------- 回收站 ----------

@Serializable
data class RecycleItem(
    val id: Long = 0,
    val title: String = "",
    val url: String? = null,
    val deletedAt: String? = null,
)

// ---------- 愿望单 ----------

@Serializable
data class SharedFrom(
    val familyId: Long? = null,
    val familyName: String? = null,
    val alias: String? = null,
)

@Serializable
data class WishItem(
    val id: Long = 0,
    val title: String = "",
    val reason: String? = null,
    val category: String? = null,
    val visibility: String? = null,
    val status: String = "PENDING",
    val requesterName: String? = null,
    val createdAt: String? = null,
    val achievedAt: String? = null,
    val sharedFrom: SharedFrom? = null,
    val sourceType: String? = null,
    val sourceId: String? = null,
    val sourceTitle: String? = null,
    val readOnly: Boolean = false,
    val familyId: Long? = null,
)

@Serializable
data class WishPayload(
    val title: String? = null,
    val reason: String? = null,
    val category: String? = null,
    val status: String? = null,
    val visibility: String? = null,
    val sourceType: String? = null,
    val sourceId: String? = null,
    val sourceTitle: String? = null,
)

@Serializable
data class ShareFamily(
    val familyId: Long = 0,
    val familyName: String? = null,
    val familyCoverImage: String? = null,
    val alias: String? = null,
    val circleId: Long? = null,
    val circleName: String? = null,
) {
    val displayName: String get() = alias?.takeIf { it.isNotBlank() } ?: familyName.orEmpty()
    val circleLabel: String
        get() = listOfNotNull(
            if (!alias.isNullOrBlank()) familyName?.takeIf { it.isNotBlank() } else null,
            circleName?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
}

@Serializable
data class ShareDefaultsResponse(
    val families: List<ShareFamily> = emptyList(),
    val targetFamilyIds: List<Long> = emptyList(),
)

@Serializable
data class AudienceResponse(
    val selectedFamilyIds: List<Long> = emptyList(),
    val canShare: Boolean = false,
)

@Serializable
data class AudiencePayload(
    val targetFamilyIds: List<Long>,
)

@Serializable
data class AudienceSaveResponse(
    val targetCount: Int = 0,
)
