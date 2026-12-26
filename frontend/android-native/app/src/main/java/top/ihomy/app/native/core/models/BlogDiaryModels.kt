package top.ihomy.app.nativeclient.core.models

import kotlinx.serialization.Serializable

// ---------- 博客 ----------

@Serializable
data class BlogItem(
    val id: Long = 0,
    val title: String = "",
    val summary: String? = null,
    val content: String? = null,
    val coverImage: String? = null,
    val category: String? = null,
    val tags: String? = null,
    val status: String = "PUBLISHED",
    val visibility: String? = null,
    val authorId: Long? = null,
    val viewCount: Int = 0,
    val likeCount: Int = 0,
    val createdAt: String? = null,
    val readOnly: Boolean = false,
    val sharedFrom: SharedFrom? = null,
)

@Serializable
data class BlogPage(
    val records: List<BlogItem> = emptyList(),
    val total: Long = 0,
    val size: Long = 0,
    val current: Long = 0,
)

@Serializable
data class BlogCategoryNode(
    val id: Long? = null,
    val name: String = "",
    val parentId: Long? = null,
    val path: String = "",
    val depth: Int = 0,
    val childCount: Int = 0,
    val cnt: Int = 0,
)

@Serializable
data class BlogPayload(
    val title: String = "",
    val content: String = "",
    val coverImage: String = "",
    val category: String = "",
    val status: String = "PUBLISHED",
    val visibility: String = "FAMILY",
)

@Serializable
data class CategoryPayload(
    val name: String,
    val parentId: Long? = null,
)

@Serializable
data class CategoryRenamePayload(
    val id: Long,
    val name: String,
    val parentId: Long? = null,
)

@Serializable
data class BlogAiCoverStatus(
    val enabled: Boolean = false,
    val available: Boolean = false,
)

@Serializable
data class BlogAiCoverRequest(
    val title: String,
    val content: String = "",
)

@Serializable
data class BlogAiCoverResult(
    val url: String? = null,
)

@Serializable
data class CreatedId(val id: Long = 0)

// ---------- 评论 / 点赞 ----------

@Serializable
data class CommentItem(
    val id: Long = 0,
    val content: String = "",
    val authorId: Long? = null,
    val authorName: String? = null,
    val createdAt: String? = null,
    val parentId: Long? = null,
    val replyToUserId: Long? = null,
    val replyToName: String? = null,
    val replies: List<CommentItem> = emptyList(),
)

@Serializable
data class CommentPayload(
    val contentType: String,
    val contentId: Long,
    val content: String,
    val parentId: Long? = null,
    val replyToUserId: Long? = null,
)

@Serializable
data class LikeState(
    val liked: Boolean = false,
    val likeCount: Int = 0,
)

@Serializable
data class LikeTogglePayload(
    val contentType: String,
    val contentId: Long,
)

// ---------- 日记 ----------

@Serializable
data class DiaryItem(
    val id: Long = 0,
    val content: String = "",
    val mood: String? = null,
    val weather: String? = null,
    val images: String? = null,
    val doodle: String? = null,
    val authorId: Long? = null,
    val authorName: String? = null,
    val familyId: Long? = null,
    val visibility: String? = null,
    val createdAt: String? = null,
    val sharedFrom: SharedFrom? = null,
    val readOnly: Boolean = false,
)

@Serializable
data class DiaryPage(
    val records: List<DiaryItem> = emptyList(),
    val total: Long = 0,
    val size: Long = 0,
    val current: Long = 0,
)

@Serializable
data class DiaryPayload(
    val content: String = "",
    val mood: String = "",
    val weather: String = "",
    val date: String = "",
    val visibility: String = "PRIVATE",
    val doodle: String? = null,
    val images: String? = null,
)

// ---------- 日记涂鸦 ----------

@Serializable
data class DoodleStroke(
    val t: String = "gel",
    val c: String = "#3A2E22",
    val w: Float = 4f,
    val a: Float = 1f,
    val s: Int = 0,
    val pts: List<List<Float>> = emptyList(),
)

@Serializable
data class DoodleDoc(
    val v: Int = 1,
    val strokes: List<DoodleStroke> = emptyList(),
)

@Serializable
data class WeatherText(
    val text: String? = null,
)
