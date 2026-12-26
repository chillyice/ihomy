package top.ihomy.app.nativeclient.core.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// ---------- 首页 ----------

@Serializable
data class HomeModule(
    val id: Long = 0,
    val code: String = "",
    val title: String = "",
    val icon: String? = null,
    val path: String? = null,
    val category: String? = null,
    val position: String? = null,
    val sortOrder: Int = 99,
    val enabled: Int = 1,
    val familyId: Long? = null,
)

@Serializable
data class HomeDashboard(
    val modules: List<HomeModule> = emptyList(),
)

@Serializable
data class FeedItem(
    val type: String = "",
    val id: Long = 0,
    val authorId: Long? = null,
    val authorName: String? = null,
    val authorAvatar: String? = null,
    val familyId: Long? = null,
    val createdAt: String? = null,
    val title: String? = null,
    val summary: String? = null,
    val content: String? = null,
    val coverImage: String? = null,
    val images: JsonElement? = null,
    val urls: List<String> = emptyList(),
    val descriptions: List<String?> = emptyList(),
    val count: Int = 0,
    val status: String? = null,
    val likeCount: Int? = null,
    val commentCount: Int? = null,
    val mood: String? = null,
    val weather: String? = null,
    val shared: Boolean = false,
)

// ---------- 相册 ----------

@Serializable
data class AlbumItem(
    val id: Long = 0,
    val name: String = "",
    val type: String? = null,
    val visibility: String? = null,
    val coverPhotoUrl: String? = null,
    val cover: String? = null,
    val photoCount: Int? = null,
    val totalPhotoCount: Int? = null,
    val childCount: Int? = null,
    val parentId: Long? = null,
    val readOnly: Boolean = false,
    val sharedFrom: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class PhotoItem(
    val id: Long = 0,
    val albumId: Long? = null,
    val url: String = "",
    val title: String? = null,
    val description: String? = null,
    val takenAt: String? = null,
    val location: String? = null,
    val likeCount: Int? = null,
    val liveVideoUrl: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class AlbumChild(
    val id: Long = 0,
    val name: String = "",
    val cover: String? = null,
    val photoCount: Int? = null,
    val childCount: Int? = null,
)

@Serializable
data class AlbumParent(
    val id: Long = 0,
    val name: String = "",
)

@Serializable
data class AlbumDetail(
    val album: AlbumItem = AlbumItem(),
    val photos: List<PhotoItem> = emptyList(),
    val children: List<AlbumChild> = emptyList(),
    val parents: List<AlbumParent> = emptyList(),
    val readOnly: Boolean = false,
    val sharedFrom: String? = null,
)

@Serializable
data class CreateAlbumRequest(
    val name: String,
    val type: String = "public",
    val visibility: String? = null,
)

// ---------- 日程 / 提醒 / 任务 ----------

@Serializable
data class ScheduleItem(
    val kind: String = "",
    val id: Long = 0,
    val title: String = "",
    val date: String? = null,
    val time: String? = null,
    val repeat: String? = null,
    val calendar: String? = null,
    val done: Boolean = false,
    val doneToday: Boolean = false,
    val readOnly: Boolean = false,
    val shared: Boolean = false,
    val sharedFrom: String? = null,
    val days: Int? = null,
    val members: List<String> = emptyList(),
    val status: String? = null,
    val planId: Long? = null,
    val planTitle: String? = null,
    val itemKey: String? = null,
    val appNotify: Boolean? = null,
)

@Serializable
data class ScheduleEventsResponse(
    val days: Map<String, List<ScheduleItem>> = emptyMap(),
    val undated: List<ScheduleItem> = emptyList(),
)

/** 发布悬赏任务表单:rewardType NONE 无奖励 / POINTS 积分 / ITEM 自定义物品 */
@Serializable
data class CreateTaskRequest(
    val title: String,
    val description: String? = null,
    val rewardType: String = "NONE",
    val rewardPoints: Int? = null,
    val rewardItem: String? = null,
)

@Serializable
data class TaskItem(
    val id: Long = 0,
    val title: String = "",
    val description: String? = null,
    val rewardType: String? = null,
    val rewardPoints: Int? = null,
    val rewardItem: String? = null,
    val status: String? = null,
    val createdBy: Long? = null,
    val creatorName: String? = null,
    val assigneeId: Long? = null,
    val assigneeName: String? = null,
    val createdAt: String? = null,
)

// ---------- 通知 ----------

@Serializable
data class NotificationItem(
    val id: Long = 0,
    val type: String? = null,
    val content: String = "",
    val contentType: String? = null,
    val contentId: Long? = null,
    val isRead: Int? = null,
    val createdAt: String? = null,
) {
    val read: Boolean get() = isRead == 1
}

// ---------- 成员 ----------

@Serializable
data class MemberItem(
    val id: Long = 0,
    val username: String = "",
    val nickname: String? = null,
    val avatar: String? = null,
    val gender: String? = null,
    val birthday: String? = null,
    val presenceStatus: String? = null,
    val roleCode: String? = null,
    val label: String? = null,
    val labelColor: String? = null,
    val online: Boolean = false,
) {
    val displayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: username
}
