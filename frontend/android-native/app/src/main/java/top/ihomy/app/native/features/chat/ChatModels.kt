package top.ihomy.app.nativeclient.features.chat

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import java.net.URI
import kotlin.math.max

const val CHAT_BUCKET_HOME = "home"
const val CHAT_DM_PREFIX = "p:"
const val CHAT_ROOM_PREFIX = "f:"
const val CHAT_KEEP_MESSAGES = 200
/** 翻页累积上限(Web 缓存只留 200;原生支持继续向上翻页,保留更多上下文) */
const val CHAT_HISTORY_CAP = 1000
const val CHAT_PAGE_SIZE = 50
const val CHAT_DRAFT_MAX = 2000
const val CHAT_PAYLOAD_MAX = 4096
const val CHAT_IMAGE_MAX_BYTES = 20L * 1024 * 1024
const val CHAT_FONT_MIN = 12
const val CHAT_FONT_MAX = 20
const val CHAT_FONT_DEFAULT = 14
const val CHAT_CALL_MAX_PARTICIPANTS = 8
const val CHAT_CALL_RING_TIMEOUT_MS = 30_000L
const val CHAT_ASSISTANT_PAGE_SIZE = 100
const val CHAT_ASSISTANT_KEEP = 200
const val CHAT_ASSISTANT_DRAFT_MAX = 4000

const val CHAT_MSG_TEXT = "TEXT"
const val CHAT_MSG_IMAGE = "IMAGE"
const val CHAT_MSG_LINK = "LINK"
const val CHAT_MSG_CARD = "CARD"
const val CHAT_MSG_GAME_INVITE = "GAME_INVITE"
const val CHAT_MSG_CALL = "CALL"

const val CHAT_PRESENCE_ONLINE = "ONLINE"
const val CHAT_PRESENCE_BUSY = "BUSY"
const val CHAT_PRESENCE_AWAY = "AWAY"
const val CHAT_PRESENCE_OFFLINE = "OFFLINE"

val CHAT_PRESENCE_VALID = setOf(
    CHAT_PRESENCE_ONLINE,
    CHAT_PRESENCE_BUSY,
    CHAT_PRESENCE_AWAY,
    CHAT_PRESENCE_OFFLINE,
)

/** 自己发出的气泡可选的文字颜色;空串表示跟随主题 */
val CHAT_TEXT_COLORS = listOf(
    "",
    "#d94b3f",
    "#e07b21",
    "#2f9b62",
    "#2f7fe0",
    "#7a5af5",
    "#d6417f",
)

val CHAT_EMOJIS = listOf(
    "😀", "😄", "😁", "😊", "😉", "😍", "🥰", "😘", "😜", "🤪",
    "🤗", "🤔", "😐", "😴", "😪", "🥱", "😅", "😂", "🤣", "😭",
    "🥲", "😮", "😱", "😤", "😡", "🥺", "😇", "🫠", "👍", "👎",
    "👌", "✌️", "🤝", "👏", "🙌", "🙏", "💪", "👊", "✍️", "👋",
    "🫶", "❤️", "🧡", "💛", "💚", "💙", "💜", "💔", "💯", "🔥",
    "✨", "🎉", "🎂", "🎁", "🌹", "🌻", "☀️", "🌙", "⭐", "🌈",
    "☕", "🍚", "🍜", "🍰", "🍉", "🍎", "🐶", "🐱", "🐼", "🐰",
)

data class ChatGame(
    val code: String,
    val name: String,
    val route: String,
)

/** 与 Web H5_GAMES 同序,名称取 zh-CN games.*.title */
val CHAT_GAMES = listOf(
    ChatGame("game_eight_ball", "双人八球", "/games/eight-ball"),
    ChatGame("game_bubble", "泡泡龙", "/games/embed/bubble"),
    ChatGame("game_2048", "2048", "/games/2048"),
    ChatGame("game_sudoku", "数独", "/games/sudoku"),
    ChatGame("game_minesweeper", "扫雷", "/games/minesweeper"),
    ChatGame("game_petlink", "宠物连连看", "/games/petlink"),
    ChatGame("game_tetris", "俄罗斯方块", "/games/tetris"),
    ChatGame("game_snake", "贪吃蛇", "/games/snake"),
    ChatGame("game_mahjong", "麻将", "/games/mahjong"),
    ChatGame("game_ludo", "飞行棋", "/games/ludo"),
    ChatGame("game_solitaire", "纸牌接龙", "/games/cards/klondike"),
    ChatGame("game_spider", "蜘蛛纸牌", "/games/cards/spider"),
    ChatGame("game_freecell", "空当接龙", "/games/cards/freecell"),
)

private val CHAT_GAME_CODES = CHAT_GAMES.map { it.code }.toSet()

val CHAT_CARD_OBJ_TYPES = setOf("ALBUM", "PHOTO", "VIDEO", "BLOG", "DIARY", "BOOK", "WISH", "MATCH")

fun chatDmBucket(peerId: Long): String = "$CHAT_DM_PREFIX$peerId"

fun chatRoomBucket(familyId: Long): String = "$CHAT_ROOM_PREFIX$familyId"

@Serializable
data class ChatDmRef(
    val userId: Long? = null,
)

/** 家庭聊天/亲友圈房间消息视图;私聊消息复用同一结构(附 peerId 或 WS 的 dm) */
@Serializable
data class ChatMessageDto(
    val id: Long = 0,
    val familyId: Long? = null,
    val senderId: Long = 0,
    val recipientId: Long? = null,
    val peerId: Long? = null,
    val senderName: String? = null,
    val senderAvatar: String? = null,
    val senderFamilyName: String? = null,
    val content: String? = null,
    val msgType: String? = null,
    val payload: String? = null,
    val createdAt: String? = null,
    val dm: ChatDmRef? = null,
) {
    val senderDisplayName: String
        get() = senderName?.takeIf { it.isNotBlank() } ?: "未知成员"

    val type: String
        get() = msgType?.takeIf { it.isNotBlank() } ?: CHAT_MSG_TEXT
}

@Serializable
data class ChatRoomDto(
    val familyId: Long? = null,
    val familyName: String? = null,
    val coverImage: String? = null,
    val alias: String? = null,
    val self: Boolean = false,
    val unread: Long = 0,
    val lastMsgId: Long = 0,
)

@Serializable
data class ChatUnreadDto(
    val unread: Long = 0,
    val lastMsgId: Long? = null,
    val lastMsg: ChatMessageDto? = null,
)

@Serializable
data class ChatDmUnreadDto(
    val userId: Long = 0,
    val name: String? = null,
    val avatar: String? = null,
    val unread: Long = 0,
    val lastMsg: ChatMessageDto? = null,
)

@Serializable
data class ChatReadRequest(
    val msgId: Long? = null,
    val familyId: Long? = null,
    val peerId: Long? = null,
)

@Serializable
data class ChatDmReadResponse(
    val read: Int = 0,
)

@Serializable
data class ChatUnfurlRequest(
    val url: String,
)

@Serializable
data class LinkPreviewDto(
    val title: String? = null,
    val description: String? = null,
    val image: String? = null,
    val siteName: String? = null,
)

@Serializable
data class ChatUnfurlResponse(
    val url: String? = null,
    val preview: LinkPreviewDto? = null,
)

@Serializable
data class CircleFamilyDto(
    val familyId: Long = 0,
    val familyName: String? = null,
    val familyCoverImage: String? = null,
    val coverImage: String? = null,
    val alias: String? = null,
    val joinedAt: String? = null,
    val self: Boolean = false,
    val owner: Boolean = false,
) {
    /** 后端列表页给 familyCoverImage,屏蔽字段差异 */
    val displayCover: String?
        get() = coverImage?.takeIf { it.isNotBlank() } ?: familyCoverImage?.takeIf { it.isNotBlank() }

    val displayName: String
        get() = alias?.takeIf { it.isNotBlank() } ?: familyName?.takeIf { it.isNotBlank() } ?: "家庭"
}

@Serializable
data class CircleDto(
    val id: Long = 0,
    val name: String? = null,
    val coverImage: String? = null,
    val ownerFamilyId: Long? = null,
    val mine: Boolean = false,
    val maxFamilies: Int? = null,
    val status: String? = null,
    val families: List<CircleFamilyDto> = emptyList(),
)

@Serializable
data class CircleFamilyMemberDto(
    val id: Long = 0,
    val name: String? = null,
    val avatar: String? = null,
    val online: Boolean = false,
    val presenceStatus: String? = null,
)

@Serializable
data class FamilyDto(
    val id: Long? = null,
    val name: String? = null,
    val coverImage: String? = null,
)

data class ChatMember(
    val id: Long,
    val name: String,
    val avatar: String?,
    val online: Boolean = false,
    val presenceStatus: String? = null,
)

data class ChatIncoming(
    val bucketKey: String,
    val message: ChatMessageDto,
)

/** 进入会话时快照的未读锚点:对应 Web chatStore.unreadAnchor */
data class ChatUnreadAnchor(
    val key: String,
    val count: Int,
    val firstId: Long,
)

/** 待发送卡片草稿(分享注入/站内选择/游戏邀请);对应 Web chatStore.shareCard + ChatComposer.pendingCard */
data class ChatShareCard(
    val msgType: String,
    val content: String,
    val payload: JsonObject,
)

/** 站内对象选择器条目:产出 {objType,objId,title,sub,url,cover} */
data class ChatPickItem(
    val objType: String,
    val objId: String,
    val title: String,
    val sub: String = "",
    val url: String,
    val cover: String = "",
)

// ---------- AI 助手(对应 stores/assistant.js 与 AssistantConversation/AssistantActionCard) ----------

data class ChatAssistantStatus(
    val enabled: Boolean = false,
    val available: Boolean = false,
    val model: String? = null,
    val asrAvailable: Boolean = false,
    val reason: String? = null,
)

data class ChatAssistantToolRun(
    val name: String,
    val result: JsonElement? = null,
)

data class ChatAssistantAction(
    val id: Long = 0,
    val toolName: String = "",
    val status: String = "PENDING",
    val preview: String = "",
    val error: String? = null,
    val visibility: String = "PRIVATE",
    val result: JsonElement? = null,
)

data class ChatAssistantMessage(
    val key: String,
    val id: Long? = null,
    val role: String = "ASSISTANT",
    val content: String = "",
    val toolRuns: List<ChatAssistantToolRun> = emptyList(),
    val notices: List<String> = emptyList(),
    val actions: List<ChatAssistantAction> = emptyList(),
)

// ---------- 通话(对应 stores/call.js 状态机) ----------

enum class ChatCallStatus {
    IDLE,
    RINGING_OUT,
    RINGING_IN,
    CONNECTING,
    ACTIVE,
    ENDED,
}

data class ChatCallParticipant(
    val id: Long,
    val name: String = "",
    val status: String = "inviting", // inviting/ringing/joined/rejected/busy/timeout/left/failed
) {
    val active: Boolean
        get() = status == "inviting" || status == "ringing" || status == "joined"
}

/** 媒体引擎接口:信令/UI/状态机在无 WebRTC 依赖时仍可完整工作;真正音视频由实现方接入 WebRTC */
interface ChatCallMediaEngine {
    val supported: Boolean
    /** 摄像头不可用降级为纯音频时置真(发起方按 Web 口径把整通改 AUDIO) */
    val downgraded: Boolean get() = false
    /** acquire 失败后的错误码(denied/notfound/busy/generic),供调用方给出对应提示 */
    val lastErrorCode: String get() = ""
    /** 控制器创建后回绑,引擎用于回调 markCallActive / markCallPeerFailed */
    fun attachController(controller: ChatController) {}
    /** 收到 /chat/ice-servers 的 iceServers 数组(或失败时的 null);实现方建 PeerConnection 前使用 */
    fun setIceServers(iceServers: JsonElement?) {}
    suspend fun acquire(media: String): Boolean
    fun stop() {}
    fun setMuted(muted: Boolean) {}
    fun setCameraOff(off: Boolean) {}
    suspend fun switchCamera(): Boolean = false
    /** 建立/维护一路 PeerConnection;initiator 为 true 时应发出 offer */
    fun ensurePeer(
        peerId: Long,
        initiator: Boolean,
        sendSignal: (event: String, sdp: JsonElement?, candidate: JsonElement?) -> Unit,
    ) {}
    /** 处理远端 offer/answer/ice;answer 等回包通过 ensurePeer 注册的 sendSignal 发出 */
    fun handlePeerSignal(peerId: Long, event: String, sdp: JsonElement?, candidate: JsonElement?) {}
    fun closePeer(peerId: Long) {}
    fun setMediaLayout(layout: String, pinnedId: Long?) {}
}

object UnsupportedChatCallMediaEngine : ChatCallMediaEngine {
    override val supported: Boolean = false
    override suspend fun acquire(media: String): Boolean = false
}

fun parseChatPayload(raw: String?): JsonObject? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    return try {
        ApiEnvelopeParser.json.parseToJsonElement(text) as? JsonObject
    } catch (_: Exception) {
        null
    }
}

fun JsonObject.chatString(key: String): String? {
    val element = this[key] as? JsonPrimitive ?: return null
    return element.contentOrNull
}

fun JsonObject.chatLong(key: String): Long? {
    val element = this[key] as? JsonPrimitive ?: return null
    return element.longOrNull ?: element.contentOrNull?.toLongOrNull()
}

fun JsonObject.chatInt(key: String): Int? {
    val element = this[key] as? JsonPrimitive ?: return null
    return element.intOrNull ?: element.longOrNull?.toInt() ?: element.contentOrNull?.toIntOrNull()
}

fun JsonObject.chatBool(key: String): Boolean? {
    val element = this[key] as? JsonPrimitive ?: return null
    return element.contentOrNull?.toBooleanStrictOrNull()
}

fun buildChatImagePayload(url: String, width: Int?, height: Int?): JsonObject? {
    val clean = url.trim()
    if (!clean.startsWith("/files/") || clean.length > 1000) return null
    return buildJsonObject {
        put("url", clean)
        if (width != null && width > 0 && height != null && height > 0) {
            put("width", width)
            put("height", height)
        }
    }
}

fun buildChatLinkPayload(preview: LinkPreviewDto?): JsonObject? {
    if (preview == null) return null
    fun clip(value: String?, max: Int): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }?.take(max)

    val title = clip(preview.title, 200)
    val description = clip(preview.description, 500)
    val image = clip(preview.image, 1000)
    val siteName = clip(preview.siteName, 100)
    if (title == null && description == null && image == null && siteName == null) return null
    return buildJsonObject {
        if (title != null) put("title", title)
        if (description != null) put("description", description)
        if (image != null) put("image", image)
        if (siteName != null) put("siteName", siteName)
    }
}

fun buildChatGameInvitePayload(gameCode: String): JsonObject? {
    if (gameCode !in CHAT_GAME_CODES) return null
    return buildJsonObject { put("gameCode", gameCode) }
}

/** 游戏房邀请:payload {gameCode, roomId, mode?};对应 Web buildRoomInvitePayload */
fun buildChatRoomInvitePayload(gameCode: String, roomId: Long, mode: String? = null): JsonObject? {
    if (gameCode !in CHAT_GAME_CODES || roomId <= 0) return null
    return buildJsonObject {
        put("gameCode", gameCode)
        put("roomId", roomId)
        val m = mode?.trim()?.takeIf { it.isNotEmpty() }?.take(16)
        if (m != null) put("mode", m)
    }
}

/** 对战邀请:payload {gameCode, matchId} */
fun buildChatMatchInvitePayload(gameCode: String, matchId: Long): JsonObject? {
    if (gameCode !in CHAT_GAME_CODES || matchId <= 0) return null
    return buildJsonObject {
        put("gameCode", gameCode)
        put("matchId", matchId)
    }
}

/** 站内对象卡片 payload:对应 Web buildCardPayload */
fun buildChatCardPayload(item: ChatPickItem): JsonObject? {
    val type = item.objType.uppercase()
    if (type !in CHAT_CARD_OBJ_TYPES) return null
    val idText = item.objId.trim()
    if (idText.isEmpty() || idText.length > 64) return null
    val idNumber = idText.toLongOrNull()
    val url = item.url.trim()
    if (!url.startsWith("/") || url.startsWith("//") || url.length > 200) return null
    return buildJsonObject {
        put("objType", type)
        if (idNumber != null) put("objId", idNumber) else put("objId", idText)
        put("url", url)
        val sub = item.sub.trim().takeIf { it.isNotEmpty() }?.take(200)
        if (sub != null) put("sub", sub)
        val cover = item.cover.trim().takeIf { it.isNotEmpty() }?.take(1000)
        if (cover != null) put("cover", cover)
    }
}

/** 序列化富消息 payload;超过 4096 字符返回 null 由调用方拒绝发送 */
fun serializeChatPayload(payload: JsonObject): String? {
    return try {
        val text = ApiEnvelopeParser.json.encodeToString(JsonObject.serializer(), payload)
        if (text.length > CHAT_PAYLOAD_MAX) null else text
    } catch (_: Exception) {
        null
    }
}

fun keepChatMessages(list: List<ChatMessageDto>, keep: Int = CHAT_KEEP_MESSAGES): List<ChatMessageDto> {
    if (list.size <= keep) return list
    return list.takeLast(keep)
}

fun mergeChatMessages(
    cached: List<ChatMessageDto>,
    incoming: List<ChatMessageDto>,
    keep: Int = CHAT_KEEP_MESSAGES,
): List<ChatMessageDto> {
    if (incoming.isEmpty()) return keepChatMessages(cached, keep)
    val byId = LinkedHashMap<Long, ChatMessageDto>()
    cached.forEach { byId[it.id] = it }
    incoming.forEach { byId[it.id] = it }
    return byId.values.sortedBy { it.id }.takeLast(keep)
}

/** 翻页/初始历史合并:不像 WS 缓存那样截断旧页,支持持续向上翻页 */
fun mergeChatHistory(
    cached: List<ChatMessageDto>,
    incoming: List<ChatMessageDto>,
    cap: Int = CHAT_HISTORY_CAP,
): List<ChatMessageDto> {
    if (incoming.isEmpty()) return cached
    val byId = LinkedHashMap<Long, ChatMessageDto>()
    cached.forEach { byId[it.id] = it }
    incoming.forEach { byId[it.id] = it }
    val all = byId.values.sortedBy { it.id }
    return if (all.size > cap) all.takeLast(cap) else all
}

fun fmtChatTime(raw: String?): String {
    val text = raw?.trim()?.replace('T', ' ').orEmpty()
    if (text.length <= 5) return ""
    return text.substring(5, minOf(16, text.length))
}

fun clipChatText(value: String?, max: Int): String {
    val s = value?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
    return if (s.length > max) "${s.take(max)}…" else s
}

fun chatLinkHost(url: String, siteName: String?): String {
    siteName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    return try {
        URI(url.trim()).host?.takeIf { it.isNotBlank() } ?: url.trim()
    } catch (_: Exception) {
        url.trim()
    }
}

/** /files 相对路径补成站点绝对地址;外部地址与 data: 原样返回 */
fun chatAssetUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    if (value.startsWith("http://") || value.startsWith("https://") || value.startsWith("data:")) {
        return value
    }
    if (value.startsWith("//")) return "https:$value"
    return AppConfig.fileUrl(value)
}

/** 头像状态点口径:WS 实时覆盖 > 成员在线 false 视为离线 > 手动忙碌/离开 > 在线 */
fun resolveChatPresence(member: ChatMember, overrides: Map<Long, String>): String {
    val live = overrides[member.id]
    if (live != null && live in CHAT_PRESENCE_VALID) return live
    if (!member.online) return CHAT_PRESENCE_OFFLINE
    val manual = member.presenceStatus?.uppercase()
    if (manual == CHAT_PRESENCE_BUSY || manual == CHAT_PRESENCE_AWAY) return manual
    return CHAT_PRESENCE_ONLINE
}

fun normalizeChatFontSize(value: Int): Int = value.coerceIn(CHAT_FONT_MIN, CHAT_FONT_MAX)

fun normalizeChatColor(raw: String?): String {
    val value = raw?.trim()?.lowercase().orEmpty()
    return if (value in CHAT_TEXT_COLORS) value else ""
}

fun chatErrorMessage(reason: String?): String = when (reason) {
    "BAD_TARGET" -> "只能和同家庭或亲友圈家庭的成员私聊"
    "BAD_CONTENT" -> "消息内容不合规"
    "BAD_TYPE" -> "不支持的消息类型"
    "BAD_PAYLOAD" -> "消息内容格式不对"
    "BAD_FORMAT" -> "消息格式不对"
    "TOO_LARGE" -> "消息太长，发送失败"
    "BAD_CHAT" -> "当前不能发送聊天消息"
    "BAD_SIGNAL" -> "通话信令发送失败"
    else -> "消息发送失败"
}

fun chatCardKindLabel(objType: String?): String = when (objType?.uppercase()) {
    "ALBUM" -> "相册"
    "PHOTO" -> "照片"
    "VIDEO" -> "视频"
    "BLOG" -> "博客"
    "DIARY" -> "日记"
    "BOOK" -> "图书"
    "WISH" -> "愿望"
    "MATCH" -> "对战"
    else -> objType.orEmpty()
}

fun chatCallResultLabel(result: String?): String = when (result?.uppercase()) {
    "ANSWERED" -> "通话已接通"
    "REJECTED" -> "对方拒绝了通话"
    "MISSED" -> "未接听"
    "CANCELLED" -> "已取消"
    else -> "通话"
}

fun chatCallDurationLabel(durationSec: Int?): String {
    val sec = max(0, durationSec ?: 0)
    return "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
}

fun chatPreviewUrl(value: String?): String? = chatAssetUrl(value)

fun chatMessageParseError(): String = "[内容无法显示]"

fun chatJsonElementAsObject(element: JsonElement?): JsonObject? = element as? JsonObject

/** 助手工具中文名:取 zh-CN assistant.tools */
fun chatAssistantToolLabel(name: String): String = when (name) {
    "get_schedule" -> "查看日程"
    "find_item" -> "寻找物品"
    "list_family_members" -> "查看家庭成员"
    "search_content" -> "搜索家庭内容"
    "get_page_context" -> "查看当前页面"
    "open_page" -> "打开功能"
    "create_reminder" -> "新建提醒"
    "create_diary" -> "写日记"
    "create_blog" -> "写博客草稿"
    "create_book_record" -> "记一笔账"
    "create_wish" -> "添加愿望"
    "notify_family" -> "通知家人"
    "put_item" -> "登记物品位置"
    "get_plans" -> "查看计划"
    "list_anniversaries" -> "查看纪念日"
    "list_tasks" -> "查看家庭任务"
    "get_book_summary" -> "查看账本概览"
    "list_book_records" -> "查看账本明细"
    "list_library" -> "查看电子书"
    "list_videos" -> "查看影片"
    "list_music" -> "查看音乐"
    "list_announcements" -> "查看家庭公告"
    "search_recipes" -> "查看菜谱"
    "list_iot_devices" -> "查看智能设备"
    "get_health_summary" -> "查看健康摘要"
    "get_points" -> "查看积分"
    "list_family_tree" -> "查看家谱"
    "create_plan" -> "新建计划"
    "add_plan_task" -> "添加计划子任务"
    "create_task" -> "发布家庭任务"
    "create_anniversary" -> "新建纪念日"
    "create_recipe" -> "新建菜谱"
    "task_action" -> "推进家庭任务"
    "update_reading_status" -> "更新阅读状态"
    "iot_control" -> "控制智能设备"
    "redeem_points" -> "兑换积分商品"
    "check_in" -> "每日签到"
    "take_item" -> "取出库存物品"
    else -> name
}

fun chatAssistantStateLabel(status: String?): String = when (status?.uppercase()) {
    "PENDING" -> "待确认"
    "DONE" -> "已完成"
    "FAILED" -> "未完成"
    "CANCELLED" -> "已取消"
    else -> status.orEmpty()
}

fun chatCallErrorText(code: String?): String = when (code) {
    "unsupported" -> "当前环境不支持摄像头/麦克风，请换用最新版浏览器或 ihomy App 再试"
    "denied", "permission" -> "摄像头/麦克风权限被拒绝：请在浏览器地址栏的站点设置里允许，或到手机「设置 → 应用 → ihomy → 权限」中打开摄像头与麦克风后重试"
    "insecure" -> "当前页面不是安全连接，浏览器已禁用摄像头/麦克风，请改用 https 正式地址打开（局域网 IP 的 http 地址不行）"
    "notfound" -> "没有检测到可用的摄像头或麦克风"
    "busy" -> "摄像头或麦克风正被其他应用占用"
    "tooMany" -> "家庭内通话一次最多 8 人"
    "cancelled" -> ""
    else -> "暂时无法获取摄像头/麦克风，请检查设备后再试"
}
