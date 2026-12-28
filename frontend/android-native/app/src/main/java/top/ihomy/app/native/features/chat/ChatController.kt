package top.ihomy.app.nativeclient.features.chat

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.models.MemberItem
import top.ihomy.app.nativeclient.core.models.UploadResult
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

private suspend fun <T> chatSafeCall(block: suspend () -> T): T? {
    return try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

private fun chatErrorText(e: Throwable): String =
    (e as? ApiError)?.userMessage ?: e.message?.takeIf { it.isNotBlank() } ?: "请求失败"

private fun isCallActiveStatus(status: String): Boolean =
    status == "inviting" || status == "ringing" || status == "joined"

private fun upsertCallParticipant(
    list: List<ChatCallParticipant>,
    entry: ChatCallParticipant,
): List<ChatCallParticipant> {
    val index = list.indexOfFirst { it.id == entry.id }
    if (index < 0) return list + entry
    val cur = list[index]
    val terminal = !isCallActiveStatus(cur.status)
    val next = cur.copy(
        name = entry.name.takeIf { it.isNotBlank() } ?: cur.name,
        status = if (terminal) cur.status else entry.status,
    )
    return list.toMutableList().also { it[index] = next }
}

private fun markCallPeer(list: List<ChatCallParticipant>, id: Long, status: String): List<ChatCallParticipant> =
    list.map { if (it.id == id) it.copy(status = status) else it }

private fun parseChatToolRuns(element: JsonElement?): List<ChatAssistantToolRun> {
    val array = element as? JsonArray ?: return emptyList()
    return array.mapNotNull { row ->
        val obj = row as? JsonObject ?: return@mapNotNull null
        val name = obj.chatString("name") ?: obj.chatString("toolName") ?: return@mapNotNull null
        ChatAssistantToolRun(name = name, result = obj["result"])
    }
}

private fun parseChatNotices(element: JsonElement?): List<String> {
    val array = element as? JsonArray ?: return emptyList()
    return array.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { s -> s.isNotBlank() } }
}

private fun parseChatActions(element: JsonElement?): List<ChatAssistantAction> {
    val array = element as? JsonArray ?: return emptyList()
    return array.mapNotNull { row ->
        val obj = row as? JsonObject ?: return@mapNotNull null
        parseChatAction(obj)
    }
}

private fun parseChatAction(obj: JsonObject): ChatAssistantAction = ChatAssistantAction(
    id = obj.chatLong("id") ?: 0L,
    toolName = obj.chatString("toolName").orEmpty(),
    status = obj.chatString("status")?.takeIf { it.isNotBlank() } ?: "PENDING",
    preview = obj.chatString("preview").orEmpty(),
    error = obj.chatString("error")?.takeIf { it.isNotBlank() },
    visibility = obj.chatString("visibility")?.takeIf { it.isNotBlank() } ?: "PRIVATE",
    result = obj["result"],
)

private fun parseChatAssistantMessage(obj: JsonObject, index: Int): ChatAssistantMessage {
    val id = obj.chatLong("id")
    val role = obj.chatString("role")?.uppercase() ?: "ASSISTANT"
    val actions = parseChatActions(obj["pendingActions"])
    return ChatAssistantMessage(
        key = if (id != null) "msg-$id" else "row-$index",
        id = id,
        role = role,
        content = obj.chatString("content").orEmpty(),
        toolRuns = parseChatToolRuns(obj["toolRuns"]),
        notices = parseChatNotices(obj["notices"]),
        actions = actions,
    )
}

/**
 * 聊天室状态与协议控制:对应 Web `stores/chat.js` + `stores/assistant.js` + `stores/call.js` 的核心能力。
 * - 家庭房 / 亲友圈房间 / 私聊分桶,支持初始历史(50)与向上翻页(beforeId),草稿按 用户/家庭/会话 分组
 * - 未读/已读游标、进入会话时的未读锚点与实时新消息提示
 * - AI 助手对话流(私有会话、工具记录、待确认操作、语音转写)
 * - 通话信令状态机(mesh,WS call-signal);音视频媒体由 ChatCallMediaEngine 接入(默认无 WebRTC 依赖)
 * - 待发送分享卡片(其他功能 share 到聊天)
 */
class ChatController(
    private val env: AppEnvironment,
    private val toast: (String) -> Unit,
    val callMediaEngine: ChatCallMediaEngine = UnsupportedChatCallMediaEngine,
) {
    private val initialUser: AuthUser? = env.session.currentUserSnapshot()
    val myId: Long = initialUser?.id ?: 0L
    private val ownFamilyId: Long? = initialUser?.familyId
    val myName: String = initialUser?.displayName ?: ""
    private var reporting = false

    fun reportMessage(msg: ChatMessageDto, reason: String) {
        val family = ownFamilyId ?: return
        val current = env.session.currentUserSnapshot()
        if (reporting || msg.id <= 0L || msg.senderId <= 0L || msg.senderId == myId ||
            current?.id != myId || current.familyId != family) return
        val channel = if (msg.recipientId != null || msg.dm != null) "DM" else "ROOM"
        reporting = true
        scope.launch {
            try {
                env.api.post<Unit, JsonElement>("/store/actions", buildJsonObject {
                    put("action", "REPORT_MESSAGE")
                    put("target", msg.senderId)
                    put("note", "$reason:$channel:${msg.id}:$myId:$family")
                })
                toast("已提交举报，可在账号管理中查看进度")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast("未能确认提交，请在账号管理中检查安全守护和待处理举报")
            } finally {
                reporting = false
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var connStatus by mutableStateOf(ChatConnectionStatus.IDLE)
        private set

    // ---------- 联系人 / 左列 ----------
    var loadingContacts by mutableStateOf(false)
        private set
    var ownFamilyName by mutableStateOf("")
        private set
    var ownFamilyCover by mutableStateOf<String?>(null)
        private set
    var ownMembers by mutableStateOf<List<ChatMember>>(emptyList())
        private set
    var circles by mutableStateOf<List<CircleDto>>(emptyList())
        private set
    val circleMembers = mutableStateMapOf<Long, List<ChatMember>>()
    val circleLoading = mutableStateMapOf<Long, Boolean>()

    // ---------- 未读 / 在线 ----------
    var homeUnread by mutableStateOf(0L)
        private set
    var roomUnread by mutableStateOf<Map<Long, Long>>(emptyMap())
        private set
    var dmUnread by mutableStateOf<Map<Long, Long>>(emptyMap())
        private set
    var presenceMap by mutableStateOf<Map<Long, String>>(emptyMap())
        private set

    private val roomsMeta = mutableStateMapOf<Long, ChatRoomDto>()

    // ---------- 消息分桶 / 草稿 / 翻页 ----------
    private val buckets = mutableStateMapOf<String, List<ChatMessageDto>>()
    private val loadedBuckets = mutableStateMapOf<String, Boolean>()
    private val loadingBuckets = mutableStateMapOf<String, Boolean>()
    private val hasOlderBuckets = mutableStateMapOf<String, Boolean>()
    private val loadingOlderBuckets = mutableStateMapOf<String, Boolean>()
    private val drafts = mutableStateMapOf<String, String>()
    private val pendingAnchorCounts = mutableMapOf<String, Int>()

    // ---------- 当前会话 ----------
    var activePeerId by mutableStateOf<Long?>(null)
        private set
    var activePeerName by mutableStateOf("")
        private set
    var activeRoomId by mutableStateOf<Long?>(null)
        private set
    var activeRoomName by mutableStateOf("")
        private set
    var lastIncoming by mutableStateOf<ChatIncoming?>(null)
        private set
    var unreadAnchor by mutableStateOf<ChatUnreadAnchor?>(null)
        private set

    // ---------- 待发送分享卡片 ----------
    var shareCard by mutableStateOf<ChatShareCard?>(null)
        private set

    // ---------- AI 助手 ----------
    var assistantActive by mutableStateOf(false)
        private set
    var assistantStatus by mutableStateOf<ChatAssistantStatus?>(null)
        private set
    var assistantMessages by mutableStateOf<List<ChatAssistantMessage>>(emptyList())
        private set
    var assistantPending by mutableStateOf(0)
        private set
    var assistantDraft by mutableStateOf("")
        private set
    var assistantSending by mutableStateOf("")
        private set
    var assistantLoading by mutableStateOf(false)
        private set
    var assistantHasOlder by mutableStateOf(false)
        private set
    var assistantClearing by mutableStateOf(false)
        private set
    var assistantDeciding by mutableStateOf<Set<Long>>(emptySet())
        private set
    var assistantError by mutableStateOf("")
        private set
    var assistantVoice by mutableStateOf("idle") // idle / starting / recording / transcribing
        private set
    var assistantVoiceAutoSend by mutableStateOf(false)
        private set
    private var assistantGeneration = 0
    private var assistantLocalKey = 0L
    private var assistantRecorder: ChatVoiceRecorder? = null
    private var assistantVoiceOwner: String? = null
    private var assistantVoiceStarted = false
    private var assistantVoicePageContext: JsonObject? = null
    private var assistantVoiceTimer: Job? = null
    private var assistantVoiceTake = 0L

    // ---------- 通话 ----------
    var callStatus by mutableStateOf(ChatCallStatus.IDLE)
        private set
    var callId by mutableStateOf("")
        private set
    var callMedia by mutableStateOf("AUDIO")
        private set
    var callDirection by mutableStateOf("")
        private set
    var callCallerId by mutableStateOf(0L)
        private set
    var callCallerName by mutableStateOf("")
        private set
    var callIsGroup by mutableStateOf(false)
        private set
    var callRingCount by mutableStateOf(2)
        private set
    var callParticipants by mutableStateOf<List<ChatCallParticipant>>(emptyList())
        private set
    var callMuted by mutableStateOf(false)
        private set
    var callCameraOff by mutableStateOf(false)
        private set
    var callMinimized by mutableStateOf(false)
        private set
    var callStartedAt by mutableStateOf(0L)
        private set
    var callFailReason by mutableStateOf("")
        private set
    var callFacing by mutableStateOf("user")
        private set
    var callLayout by mutableStateOf("grid")
        private set
    var callPinnedId by mutableStateOf<Long?>(null)
        private set
    private var callRingJob: Job? = null
    private var callEndResetJob: Job? = null
    private var callIceServers: JsonElement? = null
    private var callIceServersLoaded = false

    private var paneVisible = false
    private var started = false
    private var homeJob: Job? = null
    private var homePendingMarkRead = false
    private val pendingDmRead = mutableSetOf<Long>()
    private val pendingRoomRead = mutableSetOf<Long>()
    private var dmUnreadSeq = 0
    private var roomUnreadSeq = 0
    private var disposed = false

    private val socket: ChatSocket = ChatSocket(
        scope = scope,
        tokenProvider = { env.session.validAccessToken() },
        onEnvelope = { type, data -> handleEnvelope(type, data) },
        onStatus = { connStatus = it },
        onReconnected = { handleReconnected() },
    )

    init {
        callMediaEngine.attachController(this)
    }

    // ---------- 派生状态 ----------

    val activeKey: String
        get() {
            val peer = activePeerId
            if (peer != null) return chatDmBucket(peer)
            val room = activeRoomId
            if (room != null) return chatRoomBucket(room)
            return CHAT_BUCKET_HOME
        }

    val draftKey: String
        get() = "$myId/${ownFamilyId ?: ""}/$activeKey"

    val activeMessages: List<ChatMessageDto>
        get() = buckets[activeKey].orEmpty()

    val activeLoaded: Boolean
        get() = loadedBuckets[activeKey] == true

    val activeLoading: Boolean
        get() = loadingBuckets[activeKey] == true && !activeLoaded && activeMessages.isEmpty()

    val activeHasOlder: Boolean
        get() = hasOlderBuckets[activeKey] == true && activeMessages.isNotEmpty()

    val activeLoadingOlder: Boolean
        get() = loadingOlderBuckets[activeKey] == true

    val activeDraft: String
        get() = drafts[draftKey].orEmpty()

    val totalUnread: Long
        get() = homeUnread + dmUnread.values.sum() + roomUnread.values.sum()

    val conversationTitle: String
        get() = when {
            activePeerId != null -> activePeerName.ifBlank { "私聊(${activePeerId})" }
            activeRoomId != null -> {
                val meta = roomsMeta[activeRoomId]
                activeRoomName.ifBlank {
                    meta?.alias?.takeIf { it.isNotBlank() }
                        ?: meta?.familyName?.takeIf { it.isNotBlank() }
                        ?: "家庭聊天室"
                }
            }
            else -> ownFamilyName.ifBlank { "家庭聊天室" }
        }

    val assistantEligible: Boolean
        get() = myId > 0 && ownFamilyId != null && !(initialUser?.isOps == true && ownFamilyId == null)

    val assistantBusy: Boolean
        get() = assistantSending.isNotEmpty() || assistantLoading || assistantClearing || assistantDeciding.isNotEmpty()

    val assistantAvailable: Boolean
        get() = assistantStatus?.available == true

    val assistantAsrAvailable: Boolean
        get() = assistantStatus?.let { it.available && it.asrAvailable } == true

    val callInCall: Boolean
        get() = callStatus == ChatCallStatus.RINGING_OUT || callStatus == ChatCallStatus.RINGING_IN ||
            callStatus == ChatCallStatus.CONNECTING || callStatus == ChatCallStatus.ACTIVE

    val callIsCaller: Boolean
        get() = callCallerId != 0L && callCallerId == myId

    val callIsVideo: Boolean
        get() = callMedia == "VIDEO"

    val callMediaSupported: Boolean
        get() = callMediaEngine.supported

    val callJoinedPeers: List<ChatCallParticipant>
        get() = callParticipants.filter { it.status == "joined" }

    val callPrimaryPeer: ChatCallParticipant?
        get() {
            val pinnedId = callPinnedId
            val pinned = if (pinnedId != null) {
                callParticipants.firstOrNull { it.id == pinnedId && it.status == "joined" }
            } else null
            return pinned ?: callParticipants.firstOrNull { it.status == "joined" }
        }

    val callPeerName: String
        get() = callPrimaryPeer?.name?.takeIf { it.isNotBlank() } ?: callCallerName

    fun isAssistantDeciding(id: Long): Boolean = id in assistantDeciding

    fun presenceStatus(member: ChatMember): String = resolveChatPresence(member, presenceMap)

    fun unreadForRoom(familyId: Long): Long = roomUnread[familyId] ?: 0L

    fun unreadForDm(peerId: Long): Long = dmUnread[peerId] ?: 0L

    fun findMemberNameOrNull(peerId: Long): String? = findMemberName(peerId)

    // ---------- 生命周期 ----------

    fun setPaneVisible(visible: Boolean) {
        paneVisible = visible
    }

    fun start(homeVisible: Boolean) {
        if (disposed) return
        if (!started) {
            started = true
            ChatShareBridge.attach(this)
            loadContacts()
            socket.connect()
        }
        loadHome(force = true, markRead = homeVisible && !assistantActive)
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        ChatShareBridge.detach(this)
        discardAssistantVoice()
        callRingJob?.cancel()
        callEndResetJob?.cancel()
        callMediaEngine.stop()
        socket.dispose()
        scope.cancel()
    }

    // ---------- 分享卡片 ----------

    /** 其他功能分享到聊天:对应 Web chatStore.share;重复分享后一次覆盖前一次 */
    fun share(card: ChatShareCard) {
        if (disposed) return
        leaveAssistantUi()
        shareCard = card
    }

    fun consumeShareCard(): ChatShareCard? {
        val card = shareCard ?: return null
        shareCard = null
        return card
    }

    // ---------- 联系人 ----------

    fun loadContacts() {
        if (disposed || loadingContacts) return
        loadingContacts = true
        scope.launch {
            try {
                val membersDeferred = async {
                    chatSafeCall { env.api.get<List<MemberItem>>("/member/list") }
                }
                val circlesDeferred = async {
                    chatSafeCall { env.api.get<List<CircleDto>>("/circle/list") }
                }
                val familyDeferred = async {
                    chatSafeCall { env.api.get<FamilyDto>("/family") }
                }
                val members = membersDeferred.await()
                val circleList = circlesDeferred.await()
                val family = familyDeferred.await()
                if (disposed) return@launch

                if (members != null) {
                    ownMembers = members
                        .filter { it.id > 0 && it.id != myId }
                        .map {
                            ChatMember(
                                id = it.id,
                                name = it.displayName,
                                avatar = it.avatar,
                                online = it.online,
                                presenceStatus = it.presenceStatus,
                            )
                        }
                    ensureActivePeerName()
                }
                if (circleList != null) {
                    circles = circleList
                    loadCircleMembers(circleList)
                }
                if (family != null) {
                    family.name?.takeIf { it.isNotBlank() }?.let { ownFamilyName = it }
                    ownFamilyCover = family.coverImage
                }
                ensureActivePeerName()
            } finally {
                loadingContacts = false
            }
        }
    }

    private fun loadCircleMembers(circleList: List<CircleDto>) {
        val targetIds = circleList
            .flatMap { it.families }
            .filter { !it.self && it.familyId > 0 }
            .map { it.familyId }
            .distinct()
        targetIds.forEach { familyId ->
            if (circleMembers.containsKey(familyId) || circleLoading[familyId] == true) {
                if (circleMembers.containsKey(familyId)) return@forEach
            }
            circleLoading[familyId] = true
            scope.launch {
                try {
                    val rows = chatSafeCall {
                        env.api.get<List<CircleFamilyMemberDto>>(
                            "/circle/family-members",
                            mapOf("familyId" to familyId.toString()),
                        )
                    }
                    if (disposed) return@launch
                    val list = rows.orEmpty()
                        .filter { it.id > 0 && it.id != myId }
                        .map {
                            ChatMember(
                                id = it.id,
                                name = it.name?.takeIf { n -> n.isNotBlank() } ?: "成员",
                                avatar = it.avatar,
                                online = it.online,
                                presenceStatus = it.presenceStatus,
                            )
                        }
                    circleMembers[familyId] = list
                } finally {
                    circleLoading.remove(familyId)
                }
                ensureActivePeerName()
            }
        }
    }

    private fun findMemberName(peerId: Long): String? {
        ownMembers.firstOrNull { it.id == peerId }?.name?.takeIf { it.isNotBlank() }?.let { return it }
        circleMembers.values.forEach { list ->
            list.firstOrNull { it.id == peerId }?.name?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    private fun ensureActivePeerName() {
        val peer = activePeerId ?: return
        if (activePeerName.isNotBlank()) return
        findMemberName(peer)?.let { activePeerName = it }
    }

    // ---------- 未读基线 ----------

    fun loadDmUnread() {
        if (disposed) return
        val seq = ++dmUnreadSeq
        scope.launch {
            val rows = chatSafeCall { env.api.get<List<ChatDmUnreadDto>>("/chat/dm/unread") }
            if (disposed || seq != dmUnreadSeq || rows == null) return@launch
            val next = linkedMapOf<Long, Long>()
            rows.forEach { row ->
                if (row.userId <= 0) return@forEach
                val count = maxOf(0L, row.unread)
                if (count > 0) next[row.userId] = count
                if (row.userId == activePeerId && activePeerName.isBlank()) {
                    row.name?.takeIf { it.isNotBlank() }?.let { activePeerName = it }
                }
            }
            // 正在看的会话已读位点刚推进,不被基线旧未读覆盖
            if (paneVisible && !assistantActive) activePeerId?.let { next.remove(it) }
            dmUnread = next
        }
    }

    fun loadRoomUnread() {
        if (disposed) return
        val seq = ++roomUnreadSeq
        scope.launch {
            val rows = chatSafeCall { env.api.get<List<ChatRoomDto>>("/chat/rooms") }
            if (disposed || seq != roomUnreadSeq || rows == null) return@launch
            val nextMeta = linkedMapOf<Long, ChatRoomDto>()
            val nextUnread = linkedMapOf<Long, Long>()
            rows.forEach { row ->
                val familyId = row.familyId ?: return@forEach
                if (row.self) return@forEach
                nextMeta[familyId] = row
                val count = maxOf(0L, row.unread)
                if (count > 0) nextUnread[familyId] = count
                if (familyId == activeRoomId && activeRoomName.isBlank()) {
                    val name = row.alias?.takeIf { it.isNotBlank() }
                        ?: row.familyName?.takeIf { it.isNotBlank() }
                    if (name != null) activeRoomName = name
                }
            }
            if (paneVisible && !assistantActive) activeRoomId?.let { nextUnread.remove(it) }
            roomsMeta.clear()
            roomsMeta.putAll(nextMeta)
            roomUnread = nextUnread
        }
    }

    // ---------- 未读锚点 ----------

    private fun requestUnreadAnchor(key: String, count: Long) {
        val n = maxOf(0L, count).toInt()
        if (n <= 0) return
        pendingAnchorCounts[key] = n
        applyPendingAnchor(key)
    }

    private fun applyPendingAnchor(key: String) {
        val n = pendingAnchorCounts[key] ?: return
        if (n <= 0) {
            pendingAnchorCounts.remove(key)
            return
        }
        val incoming = buckets[key].orEmpty().filter { it.senderId != myId }
        if (incoming.isEmpty()) return
        val visible = min(n, incoming.size)
        val first = incoming[incoming.size - visible]
        unreadAnchor = ChatUnreadAnchor(key = key, count = visible, firstId = first.id)
        pendingAnchorCounts.remove(key)
    }

    fun clearUnreadAnchor() {
        unreadAnchor = null
        pendingAnchorCounts.remove(activeKey)
    }

    // ---------- 历史 ----------

    fun loadHome(force: Boolean = false, markRead: Boolean = false) {
        if (disposed) return
        if (homeJob?.isActive == true) {
            if (markRead) homePendingMarkRead = true
            return
        }
        val viewingHome = paneVisible && !assistantActive && activeKey == CHAT_BUCKET_HOME
        if (loadedBuckets[CHAT_BUCKET_HOME] == true && !force) {
            applyPendingAnchor(CHAT_BUCKET_HOME)
            if (markRead && viewingHome) {
                if (homeUnread > 0) requestUnreadAnchor(CHAT_BUCKET_HOME, homeUnread)
                homeUnread = 0L
                markHomeRead(null)
            }
            return
        }
        homeJob = scope.launch {
            loadingBuckets[CHAT_BUCKET_HOME] = true
            try {
                val unreadDeferred = async { chatSafeCall { env.api.get<ChatUnreadDto>("/chat/unread") } }
                val historyDeferred = async {
                    chatSafeCall {
                        env.api.get<List<ChatMessageDto>>(
                            "/chat/history",
                            mapOf("limit" to CHAT_PAGE_SIZE.toString()),
                        )
                    }
                }
                val unread = unreadDeferred.await()
                val history = historyDeferred.await()
                if (disposed) return@launch

                if (history != null) {
                    buckets[CHAT_BUCKET_HOME] = mergeChatHistory(
                        buckets[CHAT_BUCKET_HOME].orEmpty(),
                        history,
                    )
                    loadedBuckets[CHAT_BUCKET_HOME] = true
                    hasOlderBuckets[CHAT_BUCKET_HOME] =
                        hasOlderBuckets[CHAT_BUCKET_HOME] == true || history.size >= CHAT_PAGE_SIZE
                }
                applyPendingAnchor(CHAT_BUCKET_HOME)

                val doMarkRead = markRead || homePendingMarkRead
                homePendingMarkRead = false
                val viewingNow = paneVisible && !assistantActive && activeKey == CHAT_BUCKET_HOME
                if (unread != null) {
                    if (doMarkRead && viewingNow) {
                        val count = maxOf(0L, unread.unread)
                        if (count > 0) requestUnreadAnchor(CHAT_BUCKET_HOME, count)
                        else if (unreadAnchor?.key == CHAT_BUCKET_HOME && pendingAnchorCounts[CHAT_BUCKET_HOME] == null) {
                            unreadAnchor = null
                        }
                        markHomeRead(unread.lastMsgId?.takeIf { it > 0 })
                        homeUnread = 0L
                    } else {
                        homeUnread = maxOf(0L, unread.unread)
                    }
                } else if (doMarkRead && viewingNow) {
                    markHomeRead(null)
                    homeUnread = 0L
                }

                loadDmUnread()
                loadRoomUnread()
            } finally {
                loadingBuckets.remove(CHAT_BUCKET_HOME)
                homeJob = null
            }
        }
    }

    private fun loadDmConversation(peerId: Long, force: Boolean, markReadAfter: Boolean) {
        if (disposed || peerId <= 0) return
        val key = chatDmBucket(peerId)
        if (loadedBuckets[key] == true && !force) {
            applyPendingAnchor(key)
            if (markReadAfter && paneVisible && !assistantActive && activePeerId == peerId) {
                markDmRead(peerId)
                dmUnread = dmUnread - peerId
            }
            return
        }
        if (loadingBuckets[key] == true) {
            if (markReadAfter) pendingDmRead.add(peerId)
            return
        }
        loadingBuckets[key] = true
        scope.launch {
            try {
                val list = chatSafeCall {
                    env.api.get<List<ChatMessageDto>>(
                        "/chat/dm/history",
                        mapOf("peerId" to peerId.toString(), "limit" to CHAT_PAGE_SIZE.toString()),
                    )
                }
                if (disposed) return@launch
                if (list != null) {
                    buckets[key] = mergeChatHistory(buckets[key].orEmpty(), list)
                    loadedBuckets[key] = true
                    hasOlderBuckets[key] = hasOlderBuckets[key] == true || list.size >= CHAT_PAGE_SIZE
                }
                applyPendingAnchor(key)
                val shouldMark = (markReadAfter || pendingDmRead.remove(peerId)) &&
                    paneVisible && !assistantActive && activePeerId == peerId
                if (shouldMark) {
                    markDmRead(peerId)
                    dmUnread = dmUnread - peerId
                }
            } finally {
                loadingBuckets.remove(key)
            }
        }
    }

    private fun loadRoomConversation(familyId: Long, force: Boolean, markReadAfter: Boolean) {
        if (disposed || familyId <= 0) return
        val key = chatRoomBucket(familyId)
        if (loadedBuckets[key] == true && !force) {
            applyPendingAnchor(key)
            if (markReadAfter && paneVisible && !assistantActive && activeRoomId == familyId) {
                markRoomRead(familyId, null)
                roomUnread = roomUnread - familyId
            }
            return
        }
        if (loadingBuckets[key] == true) {
            if (markReadAfter) pendingRoomRead.add(familyId)
            return
        }
        loadingBuckets[key] = true
        scope.launch {
            try {
                val list = chatSafeCall {
                    env.api.get<List<ChatMessageDto>>(
                        "/chat/history",
                        mapOf("familyId" to familyId.toString(), "limit" to CHAT_PAGE_SIZE.toString()),
                    )
                }
                if (disposed) return@launch
                if (list != null) {
                    buckets[key] = mergeChatHistory(buckets[key].orEmpty(), list)
                    loadedBuckets[key] = true
                    hasOlderBuckets[key] = hasOlderBuckets[key] == true || list.size >= CHAT_PAGE_SIZE
                }
                applyPendingAnchor(key)
                val shouldMark = (markReadAfter || pendingRoomRead.remove(familyId)) &&
                    paneVisible && !assistantActive && activeRoomId == familyId
                if (shouldMark) {
                    markRoomRead(familyId, null)
                    roomUnread = roomUnread - familyId
                }
            } finally {
                loadingBuckets.remove(key)
            }
        }
    }

    /** 向上加载更早一页(50 条);Web 端目前只有初始 50 条,原生按用户要求补齐 beforeId 翻页 */
    fun loadOlder() {
        if (disposed) return
        val key = activeKey
        if (loadingOlderBuckets[key] == true) return
        if (hasOlderBuckets[key] != true) return
        val oldestId = buckets[key].orEmpty().firstOrNull()?.id ?: return
        loadingOlderBuckets[key] = true
        val query = mutableMapOf<String, String?>(
            "limit" to CHAT_PAGE_SIZE.toString(),
            "beforeId" to oldestId.toString(),
        )
        val path: String
        when {
            key.startsWith(CHAT_DM_PREFIX) -> {
                val peerId = key.removePrefix(CHAT_DM_PREFIX).toLongOrNull()
                if (peerId == null) {
                    loadingOlderBuckets.remove(key)
                    return
                }
                query["peerId"] = peerId.toString()
                path = "/chat/dm/history"
            }
            key.startsWith(CHAT_ROOM_PREFIX) -> {
                val familyId = key.removePrefix(CHAT_ROOM_PREFIX).toLongOrNull()
                if (familyId == null) {
                    loadingOlderBuckets.remove(key)
                    return
                }
                query["familyId"] = familyId.toString()
                path = "/chat/history"
            }
            else -> path = "/chat/history"
        }
        scope.launch {
            try {
                val list = chatSafeCall { env.api.get<List<ChatMessageDto>>(path, query) }
                if (disposed || list == null) return@launch
                val merged = mergeChatHistory(buckets[key].orEmpty(), list)
                buckets[key] = merged
                // 缓存达到累积上限后停止翻页,避免旧页被裁掉后反复请求同一个 beforeId
                hasOlderBuckets[key] = list.size >= CHAT_PAGE_SIZE && merged.size < CHAT_HISTORY_CAP
            } finally {
                loadingOlderBuckets.remove(key)
            }
        }
    }

    // ---------- 切换会话 ----------

    fun openHome() {
        val previousKey = activeKey
        val unreadBefore = homeUnread
        leaveAssistantUi()
        activePeerId = null
        activePeerName = ""
        activeRoomId = null
        activeRoomName = ""
        if (previousKey != CHAT_BUCKET_HOME) unreadAnchor = null
        if (unreadBefore > 0) requestUnreadAnchor(CHAT_BUCKET_HOME, unreadBefore)
        homeUnread = 0L
        markHomeRead(null)
        loadHome(force = false, markRead = true)
    }

    fun openDm(peerId: Long, name: String? = null) {
        if (peerId <= 0) return
        val previousKey = activeKey
        val previousPeer = activePeerId
        val resolved = name?.takeIf { it.isNotBlank() }
            ?: findMemberName(peerId)
            ?: if (previousPeer == peerId) activePeerName else ""
        leaveAssistantUi()
        activePeerId = peerId
        activePeerName = resolved
        activeRoomId = null
        activeRoomName = ""
        val key = chatDmBucket(peerId)
        if (previousKey != key) unreadAnchor = null
        val unreadBefore = dmUnread[peerId] ?: 0L
        if (unreadBefore > 0) requestUnreadAnchor(key, unreadBefore)
        dmUnread = dmUnread - peerId
        loadDmConversation(peerId, force = false, markReadAfter = true)
    }

    fun openRoom(familyId: Long, name: String? = null) {
        if (familyId <= 0) return
        val previousKey = activeKey
        val previousRoom = activeRoomId
        val meta = roomsMeta[familyId]
        val resolved = name?.takeIf { it.isNotBlank() }
            ?: meta?.alias?.takeIf { it.isNotBlank() }
            ?: meta?.familyName?.takeIf { it.isNotBlank() }
            ?: if (previousRoom == familyId) activeRoomName else ""
        leaveAssistantUi()
        activeRoomId = familyId
        activeRoomName = resolved
        activePeerId = null
        activePeerName = ""
        val key = chatRoomBucket(familyId)
        if (previousKey != key) unreadAnchor = null
        val unreadBefore = roomUnread[familyId] ?: 0L
        if (unreadBefore > 0) requestUnreadAnchor(key, unreadBefore)
        roomUnread = roomUnread - familyId
        loadRoomConversation(familyId, force = false, markReadAfter = true)
    }

    // ---------- 已读 ----------

    private fun launchIgnore(block: suspend () -> Unit) {
        if (disposed) return
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 已读推进失败不打断聊天
            }
        }
    }

    private fun markHomeRead(msgId: Long?) {
        launchIgnore {
            env.api.post<Unit, ChatReadRequest>(
                "/chat/read",
                ChatReadRequest(msgId = msgId?.takeIf { it > 0 }),
            )
        }
    }

    private fun markRoomRead(familyId: Long, msgId: Long?) {
        launchIgnore {
            env.api.post<Unit, ChatReadRequest>(
                "/chat/read",
                ChatReadRequest(msgId = msgId?.takeIf { it > 0 }, familyId = familyId),
            )
        }
    }

    private fun markDmRead(peerId: Long) {
        if (peerId <= 0) return
        launchIgnore {
            env.api.post<ChatDmReadResponse, ChatReadRequest>(
                "/chat/dm/read",
                ChatReadRequest(peerId = peerId),
            )
        }
    }

    // ---------- 发送 ----------

    private fun sendMessageData(msgType: String?, content: String, payloadString: String? = null): Boolean {
        // 失败提示由调用方按 Web 口径决定:普通发送静默,链接/邀请与上传完成后提示
        if (connStatus != ChatConnectionStatus.OPEN) return false
        val data = buildJsonObject {
            put("content", content)
            if (msgType != null) put("msgType", msgType)
            if (payloadString != null) put("payload", payloadString)
            val peer = activePeerId
            if (peer != null) {
                put("dm", buildJsonObject { put("userId", peer) })
            } else {
                val room = activeRoomId
                if (room != null) put("familyId", room)
            }
        }
        return socket.sendEnvelope("message", data)
    }

    fun sendText(raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty() || text.length > CHAT_DRAFT_MAX) return false
        return sendMessageData(null, text)
    }

    fun sendContent(msgType: String, content: String, payload: JsonObject?): Boolean {
        val type = msgType.takeIf { it.isNotBlank() } ?: CHAT_MSG_TEXT
        val payloadString = payload?.let { serializeChatPayload(it) }
        if (payload != null && payloadString == null) return false
        return sendMessageData(type, content, payloadString)
    }

    fun sendLink(url: String, preview: LinkPreviewDto?): Boolean {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return false
        if (clean.length > 2000) return false
        return sendContent(CHAT_MSG_LINK, clean, buildChatLinkPayload(preview))
    }

    fun sendGameInvite(game: ChatGame): Boolean {
        val payload = buildChatGameInvitePayload(game.code) ?: return false
        return sendContent(CHAT_MSG_GAME_INVITE, game.name, payload)
    }

    fun sendShareCard(card: ChatShareCard): Boolean {
        return sendContent(card.msgType, card.content, card.payload)
    }

    // ---------- 草稿 ----------

    fun updateDraft(value: String) {
        val key = draftKey
        val next = value.take(CHAT_DRAFT_MAX)
        if (next.isEmpty()) drafts.remove(key) else drafts[key] = next
    }

    fun clearDraft() {
        drafts.remove(draftKey)
    }

    fun clearDraftIfUnchanged(key: String, original: String) {
        if (draftKey == key && drafts[key].orEmpty() == original) {
            drafts.remove(key)
        }
    }

    /** 兼容旧调用:在末尾插入表情 */
    fun insertEmoji(emoji: String) {
        insertEmojiAt(emoji, null, null)
    }

    /** 在指定光标位置插入表情;selection 为空时退化为末尾追加(对应 Web 的选择区插入) */
    fun insertEmojiAt(emoji: String, selectionStart: Int?, selectionEnd: Int?) {
        val current = activeDraft
        val start = (selectionStart ?: current.length).coerceIn(0, current.length)
        val end = (selectionEnd ?: start).coerceIn(start, current.length)
        val next = current.substring(0, start) + emoji + current.substring(end)
        if (next.length > CHAT_DRAFT_MAX) return
        updateDraft(next)
    }

    // ---------- 图片上传并发送 ----------

    suspend fun uploadAndSendImage(context: Context, uri: Uri): Boolean {
        if (disposed) return false
        if (connStatus != ChatConnectionStatus.OPEN) {
            toast("发送失败，连接可能已断开")
            return false
        }
        val recipient = draftKey
        val originalDraft = activeDraft
        var temp: File? = null
        return try {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val ext = when {
                mime.contains("png") -> "png"
                mime.contains("webp") -> "webp"
                mime.contains("gif") -> "gif"
                else -> "jpg"
            }
            val info = withContext(Dispatchers.IO) {
                val file = File(context.cacheDir, "chat_${UUID.randomUUID()}.$ext")
                temp = file
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("无法读取图片")
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, options)
                Triple(
                    file,
                    options.outWidth.takeIf { it > 0 },
                    options.outHeight.takeIf { it > 0 },
                )
            }
            val file = info.first
            if (file.length() > CHAT_IMAGE_MAX_BYTES) {
                toast("图片不能超过 20MB")
                return false
            }
            val part = withContext(Dispatchers.IO) {
                MultipartBody.Part.createFormData(
                    "file",
                    "chat.$ext",
                    file.asRequestBody(mime.toMediaTypeOrNull()),
                )
            }
            val uploaded = env.api.postMultipart<UploadResult>("/file/upload", listOf(part))
            if (disposed || recipient != draftKey || assistantActive) {
                // 上传期间切了会话/进了助手:与 Web 一致放弃发送,避免把图错发到别的会话
                return false
            }
            val url = uploaded.url.trim()
            val payload = buildChatImagePayload(url, info.second, info.third)
            if (payload == null) {
                toast("图片发送失败，请重试")
                return false
            }
            val caption = originalDraft.trim()
            val sent = sendContent(CHAT_MSG_IMAGE, caption, payload)
            if (sent && caption.isNotEmpty()) {
                clearDraftIfUnchanged(recipient, originalDraft)
            }
            if (!sent) {
                // 上传耗时期间连接可能断开,或服务端拒绝了图片负载
                toast("发送失败，连接可能已断开")
            }
            sent
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            toast("图片发送失败，请重试")
            false
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { temp?.delete() }
            }
        }
    }

    // ---------- AI 助手:会话 ----------

    private fun leaveAssistantUi() {
        assistantActive = false
        discardAssistantVoice()
    }

    fun closeAssistant() {
        leaveAssistantUi()
    }

    fun openAssistant() {
        if (!assistantEligible || disposed) return
        activePeerId = null
        activePeerName = ""
        activeRoomId = null
        activeRoomName = ""
        unreadAnchor = null
        assistantActive = true
        syncAssistantPresence()
        scope.launch {
            val status = fetchAssistantStatus()
            if (assistantActive && status != null) {
                fetchAssistantMessages(older = false)
                refreshAssistantPendingInternal()
            }
        }
    }

    private fun syncAssistantPresence() {
        // Web: chatPageActive 仍由聊天页控制,助手激活时 viewing=false(见 stores/chat.js)
    }

    fun refreshAssistantStatus() {
        if (disposed) return
        scope.launch { fetchAssistantStatus() }
    }

    private suspend fun fetchAssistantStatus(): ChatAssistantStatus? {
        if (!assistantEligible || disposed) return null
        return try {
            val element = env.api.get<JsonElement>("/ai/assistant/status")
            val obj = element as? JsonObject ?: return null
            val status = ChatAssistantStatus(
                enabled = obj.chatBool("enabled") == true,
                available = obj.chatBool("available") == true,
                model = obj.chatString("model")?.takeIf { it.isNotBlank() },
                asrAvailable = obj.chatBool("asrAvailable") == true,
                reason = obj.chatString("reason"),
            )
            assistantStatus = status
            if (!status.available || !status.asrAvailable) discardAssistantVoice()
            status
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            assistantStatus = null
            assistantError = chatErrorText(e)
            null
        }
    }

    fun refreshAssistantPending() {
        if (disposed) return
        scope.launch { refreshAssistantPendingInternal() }
    }

    private suspend fun refreshAssistantPendingInternal() {
        if (!assistantEligible || disposed) return
        try {
            val element = env.api.get<JsonElement>("/ai/assistant/actions/pending")
            val count = (element as? JsonObject)?.chatInt("count") ?: 0
            assistantPending = max(0, count)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 下次打开助手时再对账
        }
    }

    fun loadAssistant(older: Boolean = false) {
        if (disposed || !assistantEligible || assistantBusy) return
        if (older && !assistantHasOlder) return
        scope.launch { fetchAssistantMessages(older) }
    }

    private suspend fun fetchAssistantMessages(older: Boolean) {
        if (!assistantEligible || disposed) return
        if (older && !assistantHasOlder) return
        val gen = assistantGeneration
        assistantLoading = true
        assistantError = ""
        try {
            val query = mutableMapOf<String, String?>()
            if (older) {
                val firstId = assistantMessages.firstOrNull()?.id
                if (firstId == null) {
                    if (gen == assistantGeneration) assistantLoading = false
                    return
                }
                query["beforeId"] = firstId.toString()
            }
            val element = env.api.get<JsonElement>("/ai/assistant/conversation", query)
            if (gen != assistantGeneration || disposed) return
            val rows = (element as? JsonObject)?.get("messages") as? JsonArray
            val parsed = rows?.mapIndexedNotNull { index, row ->
                (row as? JsonObject)?.let { parseChatAssistantMessage(it, index) }
            }.orEmpty()
            val next = if (older) parsed + assistantMessages else parsed
            assistantHasOlder = parsed.size >= CHAT_ASSISTANT_PAGE_SIZE && next.size < CHAT_ASSISTANT_KEEP
            assistantMessages = next
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gen == assistantGeneration) assistantError = chatErrorText(e)
        } finally {
            if (gen == assistantGeneration) assistantLoading = false
        }
    }

    fun updateAssistantDraft(value: String) {
        assistantDraft = value.take(CHAT_ASSISTANT_DRAFT_MAX)
    }

    fun sendAssistant(pageContext: JsonObject? = null) {
        val text = assistantDraft.trim()
        if (disposed || text.isEmpty() || assistantBusy || !assistantAvailable || assistantVoice != "idle") return
        val gen = assistantGeneration
        val sentDraft = assistantDraft
        assistantSending = text
        assistantError = ""
        assistantDraft = ""
        scope.launch {
            try {
                val body = buildJsonObject {
                    put("text", text)
                    if (pageContext != null) put("pageContext", pageContext)
                }
                val element = env.api.post<JsonElement, JsonObject>("/ai/assistant/chat", body)
                if (gen != assistantGeneration || disposed) return@launch
                val obj = element as? JsonObject ?: throw IllegalStateException("数据解析失败")
                val actions = parseChatActions(obj["pendingActions"])
                val reply = obj.chatString("reply").orEmpty()
                val messageId = obj.chatLong("messageId")
                val userMessage = ChatAssistantMessage(
                    key = "local-${++assistantLocalKey}",
                    role = "USER",
                    content = text,
                )
                val assistantMessage = ChatAssistantMessage(
                    key = if (messageId != null) "msg-$messageId" else "local-${++assistantLocalKey}",
                    id = messageId,
                    role = "ASSISTANT",
                    content = reply,
                    toolRuns = parseChatToolRuns(obj["toolRuns"]),
                    notices = parseChatNotices(obj["notices"]),
                    actions = actions,
                )
                assistantMessages = (assistantMessages + userMessage + assistantMessage).takeLast(CHAT_ASSISTANT_KEEP)
                assistantPending += actions.count { it.status == "PENDING" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == assistantGeneration) {
                    assistantDraft = sentDraft
                    assistantError = chatErrorText(e)
                    fetchAssistantStatus()
                }
            } finally {
                if (gen == assistantGeneration) assistantSending = ""
            }
        }
    }

    fun decideAssistant(action: ChatAssistantAction, confirm: Boolean, visibility: String = "PRIVATE") {
        if (disposed || assistantBusy || !assistantEligible) return
        if (confirm && assistantStatus?.enabled != true) return
        if (action.status != "PENDING" || action.id <= 0) return
        val gen = assistantGeneration
        assistantDeciding = assistantDeciding + action.id
        scope.launch {
            try {
                val element: JsonElement = if (confirm) {
                    val body = buildJsonObject {
                        if (action.toolName == "create_diary") put("visibility", visibility)
                    }
                    env.api.post<JsonElement, JsonObject>(
                        "/ai/assistant/actions/${action.id}/confirm",
                        body,
                    )
                } else {
                    env.api.post<JsonElement>("/ai/assistant/actions/${action.id}/cancel")
                }
                if (gen != assistantGeneration || disposed) return@launch
                val parsed = (element as? JsonObject)?.let { parseChatAction(it) }
                val merged = if (parsed == null) {
                    action.copy(status = if (confirm) "DONE" else "CANCELLED")
                } else {
                    action.copy(
                        toolName = parsed.toolName.ifBlank { action.toolName },
                        status = parsed.status.ifBlank { action.status },
                        preview = parsed.preview.ifBlank { action.preview },
                        error = parsed.error ?: action.error,
                        visibility = parsed.visibility.ifBlank { action.visibility },
                        result = parsed.result ?: action.result,
                    )
                }
                assistantMessages = assistantMessages.map { message ->
                    message.copy(
                        actions = message.actions.map { if (it.id == action.id) merged else it },
                    )
                }
                if (merged.status != "PENDING") {
                    assistantPending = max(0, assistantPending - 1)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == assistantGeneration) {
                    assistantError = chatErrorText(e)
                    fetchAssistantStatus()
                }
            } finally {
                if (gen == assistantGeneration) assistantDeciding = assistantDeciding - action.id
            }
        }
    }

    fun clearAssistant() {
        if (disposed || !assistantEligible || assistantBusy) return
        val gen = assistantGeneration
        assistantClearing = true
        scope.launch {
            try {
                env.api.delete<Unit>("/ai/assistant/conversation")
                if (gen == assistantGeneration && !disposed) {
                    discardAssistantVoice()
                    assistantMessages = emptyList()
                    assistantHasOlder = false
                    assistantPending = 0
                    assistantDraft = ""
                    assistantError = ""
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == assistantGeneration) assistantError = chatErrorText(e)
            } finally {
                if (gen == assistantGeneration) assistantClearing = false
            }
        }
    }

    // ---------- AI 助手:语音 ----------

    /** 开始录音;owner 用于区分面板与浮球,autoSend=true 时长按浮球松手即发送 */
    fun startAssistantVoice(
        recorder: ChatVoiceRecorder,
        owner: String,
        autoSend: Boolean = false,
        pageContext: JsonObject? = null,
    ) {
        if (disposed || !assistantEligible || !assistantActive) return
        if (assistantVoice != "idle" || assistantSending.isNotEmpty()) return
        val take = ++assistantVoiceTake
        assistantRecorder = recorder
        assistantVoiceOwner = owner
        assistantVoiceAutoSend = autoSend
        assistantVoiceStarted = false
        assistantVoicePageContext = pageContext
        assistantVoice = "starting"
        assistantError = ""
        scope.launch {
            val capability = fetchAssistantStatus()
            if (take != assistantVoiceTake || disposed) {
                recorder.cancel()
                return@launch
            }
            if (capability != null && capability.available && !capability.asrAvailable) {
                assistantError = "家庭尚未配置语音识别，可以继续打字。"
                discardAssistantVoice(owner)
                return@launch
            }
            if (capability == null || !capability.available) {
                discardAssistantVoice(owner)
                return@launch
            }
            try {
                recorder.start()
                if (take != assistantVoiceTake || disposed) {
                    recorder.cancel()
                    return@launch
                }
                assistantVoiceStarted = true
                assistantVoice = "recording"
                assistantVoiceTimer?.cancel()
                assistantVoiceTimer = scope.launch {
                    delay(60_000L)
                    finishAssistantVoice()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                recorder.cancel()
                if (take == assistantVoiceTake) {
                    discardAssistantVoice(owner)
                    assistantError = "无法使用麦克风，请检查话筒权限或继续打字。"
                }
            }
        }
    }

    fun finishAssistantVoice(owner: String? = null) {
        if (disposed) return
        if (owner != null && assistantVoiceOwner != owner) return
        val take = assistantVoiceTake
        val recorder = assistantRecorder ?: return
        if (assistantVoice == "transcribing") return
        if (!assistantVoiceStarted) {
            discardAssistantVoice(owner)
            return
        }
        assistantVoiceTimer?.cancel()
        assistantVoiceTimer = null
        assistantVoiceStarted = false
        assistantVoice = "transcribing"
        val autoSend = assistantVoiceAutoSend
        val pageContext = assistantVoicePageContext
        val ownerSnapshot = assistantVoiceOwner
        scope.launch {
            var said = ""
            try {
                val file = recorder.stop()
                if (take != assistantVoiceTake || disposed) {
                    withContext(Dispatchers.IO) { runCatching { file?.delete() } }
                    return@launch
                }
                if (file == null || file.length() <= 44L) throw IllegalStateException("empty")
                val part = withContext(Dispatchers.IO) {
                    MultipartBody.Part.createFormData(
                        "file",
                        "voice.wav",
                        file.asRequestBody("audio/wav".toMediaTypeOrNull()),
                    )
                }
                val element = env.api.postMultipart<JsonElement>("/ai/assistant/transcribe", listOf(part))
                withContext(Dispatchers.IO) { runCatching { file.delete() } }
                if (take != assistantVoiceTake || disposed) return@launch
                val text = (element as? JsonObject)?.chatString("text")?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    said = text
                    assistantDraft = listOf(assistantDraft.trim(), said)
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                } else {
                    assistantError = "没能识别这段语音，请重试或继续打字。"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (take == assistantVoiceTake) assistantError = "没能识别这段语音，请重试或继续打字。"
            } finally {
                if (take == assistantVoiceTake) discardAssistantVoice(ownerSnapshot)
            }
            if (said.isNotEmpty() && autoSend) {
                sendAssistant(pageContext)
            }
        }
    }

    /** 取消当前录音/转写(owner 为空表示无条件取消) */
    fun discardAssistantVoice(owner: String? = null) {
        if (owner != null && assistantVoiceOwner != owner) return
        assistantVoiceTake++
        assistantVoiceTimer?.cancel()
        assistantVoiceTimer = null
        val recorder = assistantRecorder
        assistantRecorder = null
        recorder?.cancel()
        assistantVoiceOwner = null
        assistantVoiceStarted = false
        assistantVoiceAutoSend = false
        assistantVoicePageContext = null
        if (assistantVoice != "idle") assistantVoice = "idle"
    }

    // ---------- 通话:状态机与信令 ----------

    private fun sendCallSignal(data: JsonObject): Boolean = socket.sendEnvelope("call-signal", data)

    private fun signalCall(
        event: String,
        to: Long,
        extra: JsonObject? = null,
    ): Boolean {
        val data = buildJsonObject {
            put("event", event)
            put("to", to)
            put("callId", callId)
            if (extra != null) {
                extra.forEach { (key, value) -> put(key, value) }
            }
        }
        return sendCallSignal(data)
    }

    private fun signalCallWithBody(
        event: String,
        to: Long,
        sdp: JsonElement? = null,
        candidate: JsonElement? = null,
    ): Boolean {
        val data = buildJsonObject {
            put("event", event)
            put("to", to)
            put("callId", callId)
            if (sdp != null) put("sdp", sdp)
            if (candidate != null) put("candidate", candidate)
        }
        return sendCallSignal(data)
    }

    /** 与 Web stores/call.js 一致:建连前拉一次 /chat/ice-servers,失败时按空配置继续 */
    private suspend fun fetchCallIceServers() {
        if (callIceServersLoaded) return
        val element = chatSafeCall { env.api.get<JsonElement>("/chat/ice-servers") }
        val servers = (element as? JsonObject)?.get("iceServers")
            ?: element?.takeIf { it is JsonArray }
        callIceServers = servers
        callIceServersLoaded = element != null
        callMediaEngine.setIceServers(servers)
    }

    private fun cancelCallRingJob() {
        callRingJob?.cancel()
        callRingJob = null
    }

    private fun armRingTimer() {
        cancelCallRingJob()
        callRingJob = scope.launch {
            delay(CHAT_CALL_RING_TIMEOUT_MS)
            if (callStatus != ChatCallStatus.RINGING_OUT && callStatus != ChatCallStatus.CONNECTING) return@launch
            val joined = callParticipants.filter { it.status == "joined" }
            if (joined.isEmpty()) {
                finishCallWith("timeout")
                return@launch
            }
            callParticipants.forEach { peer ->
                if (peer.status == "inviting" || peer.status == "ringing") {
                    signalCall("leave", peer.id)
                }
            }
            callParticipants = callParticipants.map { peer ->
                if (peer.status == "inviting" || peer.status == "ringing") peer.copy(status = "timeout") else peer
            }
        }
    }

    /** 发起通话;无媒体引擎或环境不满足时立即返回 false,原因见 callFailReason */
    fun startCall(members: List<ChatMember>, media: String): Boolean {
        if (disposed) return false
        if (callInCall) return false
        callFailReason = ""
        if (connStatus != ChatConnectionStatus.OPEN) return false
        val list = members.filter { it.id > 0 && it.id != myId }
        if (list.isEmpty()) return false
        if (list.size > CHAT_CALL_MAX_PARTICIPANTS - 1) {
            callFailReason = "tooMany"
            return false
        }
        if (!callMediaEngine.supported) {
            callFailReason = "unsupported"
            return false
        }
        callEndResetJob?.cancel()
        callEndResetJob = null
        callId = "c" + System.currentTimeMillis().toString(36) + UUID.randomUUID().toString().replace("-", "").take(8)
        callMedia = if (media == "VIDEO") "VIDEO" else "AUDIO"
        callDirection = "out"
        callIsGroup = list.size > 1
        callCallerId = myId
        callCallerName = myName
        callMinimized = false
        callMuted = false
        callCameraOff = false
        callFacing = "user"
        callLayout = "grid"
        callPinnedId = null
        callStartedAt = 0L
        callStatus = ChatCallStatus.RINGING_OUT
        val pendingCallId = callId
        val pendingList = list
        scope.launch {
            fetchCallIceServers()
            if (disposed) return@launch
            if (callId != pendingCallId || callStatus != ChatCallStatus.RINGING_OUT) return@launch
            val ok = try {
                callMediaEngine.acquire(callMedia)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (disposed) return@launch
            if (callId != pendingCallId || callStatus != ChatCallStatus.RINGING_OUT) return@launch
            if (!ok) {
                resetCallInternal()
                callFailReason = callMediaEngine.lastErrorCode.ifBlank { "generic" }
                return@launch
            }
            if (callMedia == "VIDEO" && callMediaEngine.downgraded) {
                callMedia = "AUDIO"
                toast("摄像头不可用，已转为语音通话")
            }
            callParticipants = pendingList.map { ChatCallParticipant(it.id, it.name, "inviting") }
            val total = pendingList.size + 1
            pendingList.forEach { member ->
                signalCall(
                    "invite",
                    member.id,
                    buildJsonObject {
                        put("media", callMedia)
                        put("group", total > 2)
                        put("count", total)
                    },
                )
            }
            armRingTimer()
        }
        return true
    }

    fun acceptCall() {
        if (disposed || callStatus != ChatCallStatus.RINGING_IN) return
        callStatus = ChatCallStatus.CONNECTING
        val caller = callCallerId
        val cid = callId
        if (!callMediaEngine.supported) {
            toast(chatCallErrorText("unsupported"))
            signalCall("reject", caller)
            resetCallInternal()
            return
        }
        val pendingMedia = callMedia
        scope.launch {
            fetchCallIceServers()
            if (disposed) return@launch
            if (callId != cid || callStatus != ChatCallStatus.CONNECTING) return@launch
            val ok = try {
                callMediaEngine.acquire(pendingMedia)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (disposed) return@launch
            if (callId != cid || callStatus != ChatCallStatus.CONNECTING) return@launch
            if (!ok) {
                toast(chatCallErrorText(callMediaEngine.lastErrorCode.ifBlank { "generic" }))
                signalCall("reject", caller)
                resetCallInternal()
                return@launch
            }
            // 被叫摄像头不可用时仍按邀请的媒体态接听(可继续收对端视频),只提示一句
            if (callMedia == "VIDEO" && callMediaEngine.downgraded) {
                toast("摄像头不可用，已转为语音通话")
            }
            callParticipants = upsertCallParticipant(
                emptyList(),
                ChatCallParticipant(caller, callCallerName, "joined"),
            )
            signalCall("accept", caller)
        }
    }

    fun rejectCall() {
        if (disposed || callStatus != ChatCallStatus.RINGING_IN) return
        signalCall("reject", callCallerId)
        resetCallInternal()
    }

    fun hangupCall() {
        if (disposed || !callInCall) return
        if (callIsCaller) {
            finishCallWith(if (callStatus == ChatCallStatus.ACTIVE) "completed" else "cancel")
            return
        }
        val others = callParticipants.filter {
            it.id != myId && isCallActiveStatus(it.status)
        }
        val duration = if (callStatus == ChatCallStatus.ACTIVE) {
            ((System.currentTimeMillis() - callStartedAt) / 1000L).toInt().coerceAtLeast(0)
        } else 0
        val reason = if (callStatus == ChatCallStatus.ACTIVE) "completed" else "cancel"
        if (others.size <= 1) {
            others.forEach { peer ->
                signalCall(
                    "end",
                    peer.id,
                    buildJsonObject {
                        put("reason", reason)
                        put("duration", duration)
                        put("media", callMedia)
                    },
                )
            }
        } else {
            others.forEach { peer ->
                signalCall("leave", peer.id)
            }
        }
        callFailReason = reason
        teardownCall()
    }

    private fun finishCallWith(reason: String) {
        if (callId.isBlank()) return
        val duration = if (callStatus == ChatCallStatus.ACTIVE) {
            ((System.currentTimeMillis() - callStartedAt) / 1000L).toInt().coerceAtLeast(0)
        } else 0
        callParticipants.forEach { peer ->
            if (!isCallActiveStatus(peer.status) || peer.id == myId) return@forEach
            signalCall(
                "end",
                peer.id,
                buildJsonObject {
                    put("reason", reason)
                    put("duration", duration)
                    put("media", callMedia)
                },
            )
        }
        callFailReason = reason
        teardownCall()
    }

    private fun teardownCall() {
        cancelCallRingJob()
        callMediaEngine.stop()
        callParticipants.forEach { callMediaEngine.closePeer(it.id) }
        val wasInCall = callInCall
        callParticipants = emptyList()
        callPinnedId = null
        if (wasInCall) {
            callStatus = ChatCallStatus.ENDED
            callEndResetJob?.cancel()
            callEndResetJob = scope.launch {
                delay(800L)
                if (callStatus == ChatCallStatus.ENDED) resetCallInternal()
            }
        } else {
            resetCallInternal()
        }
    }

    fun resetCall() {
        resetCallInternal()
    }

    private fun resetCallInternal() {
        cancelCallRingJob()
        callEndResetJob?.cancel()
        callEndResetJob = null
        callMediaEngine.stop()
        callParticipants = emptyList()
        callId = ""
        callMedia = "AUDIO"
        callDirection = ""
        callCallerId = 0L
        callCallerName = ""
        callIsGroup = false
        callRingCount = 2
        callStatus = ChatCallStatus.IDLE
        callMuted = false
        callCameraOff = false
        callMinimized = false
        callStartedAt = 0L
        callFailReason = ""
        callFacing = "user"
        callLayout = "grid"
        callPinnedId = null
    }

    fun clearCallFailure() {
        callFailReason = ""
    }

    private fun ensureCallPeer(peerId: Long, name: String, initiator: Boolean) {
        callParticipants = upsertCallParticipant(
            callParticipants,
            ChatCallParticipant(peerId, name, "joined"),
        )
        if (!callMediaEngine.supported) return
        callMediaEngine.ensurePeer(peerId, initiator) { event, sdp, candidate ->
            signalCallWithBody(event, peerId, sdp, candidate)
        }
    }

    private fun onCallSignal(d: JsonObject) {
        val event = d.chatString("event") ?: return
        when (event) {
            "invite" -> onCallInvite(d)
            "accept" -> onCallAccept(d)
            "reject" -> onCallReject(d)
            "busy" -> onCallBusy(d)
            "roster" -> onCallRoster(d)
            "join" -> onCallJoin(d)
            "offer" -> onCallOffer(d)
            "answer" -> onCallAnswer(d)
            "ice" -> onCallIce(d)
            "leave" -> onCallLeave(d)
            "end" -> onCallRemoteEnd(d)
        }
    }

    private fun onCallInvite(d: JsonObject) {
        val from = d.chatLong("from") ?: return
        val incomingCallId = d.chatString("callId") ?: return
        if (callInCall) {
            sendCallSignal(
                buildJsonObject {
                    put("event", "busy")
                    put("to", from)
                    put("callId", incomingCallId)
                },
            )
            return
        }
        callEndResetJob?.cancel()
        callEndResetJob = null
        callFailReason = ""
        callId = incomingCallId
        callCallerId = from
        callCallerName = d.chatString("fromName")?.takeIf { it.isNotBlank() }
            ?: findMemberName(from)
            ?: "成员"
        callMedia = if (d.chatString("media") == "VIDEO") "VIDEO" else "AUDIO"
        callDirection = "in"
        callIsGroup = d.chatBool("group") == true
        callRingCount = max(2, d.chatInt("count") ?: 2)
        callParticipants = emptyList()
        callMuted = false
        callCameraOff = false
        callMinimized = false
        callStartedAt = 0L
        callLayout = "grid"
        callPinnedId = null
        callStatus = ChatCallStatus.RINGING_IN
    }

    private fun onCallAccept(d: JsonObject) {
        if (d.chatString("callId") != callId || !callIsCaller) return
        if (callStatus != ChatCallStatus.RINGING_OUT && callStatus != ChatCallStatus.CONNECTING &&
            callStatus != ChatCallStatus.ACTIVE
        ) return
        val from = d.chatLong("from") ?: return
        cancelCallRingJob()
        if (callStatus == ChatCallStatus.RINGING_OUT) callStatus = ChatCallStatus.CONNECTING
        val entry = callParticipants.firstOrNull { it.id == from } ?: return
        if (entry.status == "joined") return
        callParticipants = markCallPeer(callParticipants, from, "joined")
        val roster = callParticipants
            .filter { it.status == "joined" && it.id != from }
            .map { buildJsonObject { put("id", it.id); put("name", it.name) } }
        signalCall(
            "roster",
            from,
            buildJsonObject {
                put("peers", buildJsonArray { roster.forEach { add(it) } })
                put("group", true)
            },
        )
        callParticipants
            .filter { it.id != myId && it.status == "joined" && it.id != from }
            .forEach { peer ->
                signalCall(
                    "join",
                    peer.id,
                    buildJsonObject {
                        put("peer", buildJsonObject { put("id", from); put("name", entry.name) })
                        put("group", true)
                    },
                )
            }
        ensureCallPeer(from, entry.name, initiator = true)
    }

    private fun onCallReject(d: JsonObject) {
        if (d.chatString("callId") != callId || !callIsCaller) return
        val from = d.chatLong("from") ?: return
        onCallDecline(from, "rejected")
    }

    private fun onCallBusy(d: JsonObject) {
        if (d.chatString("callId") != callId || !callIsCaller) return
        val from = d.chatLong("from") ?: return
        onCallDecline(from, "busy")
    }

    private fun onCallDecline(peerId: Long, status: String) {
        callParticipants = markCallPeer(callParticipants, peerId, status)
        val anyActive = callParticipants.any { isCallActiveStatus(it.status) }
        val anyJoined = callParticipants.any { it.status == "joined" }
        if (!anyJoined && !anyActive) finishCallWith(status)
    }

    private fun onCallRoster(d: JsonObject) {
        if (d.chatString("callId") != callId) return
        val peers = d["peers"] as? JsonArray
        var next = callParticipants
        peers?.forEach { row ->
            val obj = row as? JsonObject ?: return@forEach
            val id = obj.chatLong("id") ?: return@forEach
            if (next.none { it.id == id }) {
                next = next + ChatCallParticipant(id, obj.chatString("name").orEmpty(), "joined")
            }
        }
        callParticipants = next
        callParticipants
            .filter { it.id != myId && it.status == "joined" && it.id != callCallerId }
            .forEach { peer ->
                ensureCallPeer(peer.id, peer.name, initiator = true)
            }
    }

    private fun onCallJoin(d: JsonObject) {
        if (d.chatString("callId") != callId) return
        val peerObj = d["peer"] as? JsonObject ?: return
        val peerId = peerObj.chatLong("id") ?: return
        val cur = callParticipants.firstOrNull { it.id == peerId }
        if (cur != null && !isCallActiveStatus(cur.status)) return
        callParticipants = upsertCallParticipant(
            callParticipants,
            ChatCallParticipant(peerId, peerObj.chatString("name").orEmpty(), "joined"),
        )
    }

    private fun onCallOffer(d: JsonObject) {
        if (d.chatString("callId") != callId || !callInCall) return
        val from = d.chatLong("from") ?: return
        val cur = callParticipants.firstOrNull { it.id == from }
        if (cur != null && !isCallActiveStatus(cur.status)) return
        if (cur == null) ensureCallPeer(from, "", initiator = false)
        callMediaEngine.handlePeerSignal(from, "offer", d["sdp"], null)
    }

    private fun onCallAnswer(d: JsonObject) {
        if (d.chatString("callId") != callId) return
        val from = d.chatLong("from") ?: return
        callMediaEngine.handlePeerSignal(from, "answer", d["sdp"], null)
    }

    private fun onCallIce(d: JsonObject) {
        if (d.chatString("callId") != callId) return
        val from = d.chatLong("from") ?: return
        callMediaEngine.handlePeerSignal(from, "ice", null, d["candidate"])
    }

    private fun onCallLeave(d: JsonObject) {
        if (d.chatString("callId") != callId) return
        val from = d.chatLong("from") ?: return
        callMediaEngine.closePeer(from)
        callParticipants = callParticipants.map {
            if (it.id == from) it.copy(status = "left") else it
        }
        val joinedOthers = callParticipants.filter { it.id != myId && it.status == "joined" }
        if (joinedOthers.isEmpty()) {
            callFailReason = "completed"
            teardownCall()
        }
    }

    private fun onCallRemoteEnd(d: JsonObject) {
        if (d.chatString("callId") != callId) return
        cancelCallRingJob()
        callFailReason = d.chatString("reason").orEmpty()
        teardownCall()
    }

    fun toggleCallMute() {
        callMuted = !callMuted
        callMediaEngine.setMuted(callMuted)
    }

    fun toggleCallCamera() {
        callCameraOff = !callCameraOff
        callMediaEngine.setCameraOff(callCameraOff)
    }

    fun switchCallCamera() {
        if (!callIsVideo || !callMediaSupported) return
        val nextFacing = if (callFacing == "user") "environment" else "user"
        scope.launch {
            val ok = try {
                callMediaEngine.switchCamera()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (ok) {
                callFacing = nextFacing
            } else {
                toast("摄像头切换失败，当前设备可能只有一颗摄像头")
            }
        }
    }

    fun applyCallLayout(mode: String) {
        callLayout = if (mode == "focus") "focus" else "grid"
        if (callLayout == "grid") callPinnedId = null
        callMediaEngine.setMediaLayout(callLayout, callPinnedId)
    }

    fun pinCallPeer(id: Long) {
        callLayout = "focus"
        callPinnedId = id
        callMediaEngine.setMediaLayout(callLayout, callPinnedId)
    }

    fun minimizeCall() {
        if (callInCall) callMinimized = true
    }

    fun restoreCall() {
        callMinimized = false
    }

    fun callParticipantName(peerId: Long): String {
        callParticipants.firstOrNull { it.id == peerId }?.name?.takeIf { it.isNotBlank() }?.let { return it }
        findMemberName(peerId)?.let { return it }
        return if (peerId == callCallerId && callCallerName.isNotBlank()) callCallerName else "成员"
    }

    // ---------- 通话状态切换(媒体引擎回调可以由外部驱动接通) ----------

    /** 供 ChatCallMediaEngine 实现方在远端流到达时调用:连接建立 → active */
    fun markCallActive() {
        if (callStatus == ChatCallStatus.CONNECTING) {
            callStatus = ChatCallStatus.ACTIVE
            callStartedAt = System.currentTimeMillis()
        }
    }

    /** 供 ChatCallMediaEngine 实现方标记单路失败 */
    fun markCallPeerFailed(peerId: Long) {
        callParticipants = markCallPeer(callParticipants, peerId, "failed")
        callMediaEngine.closePeer(peerId)
    }

    // ---------- WebSocket 下行 ----------

    private fun handleEnvelope(type: String, data: JsonElement?) {
        if (disposed) return
        when (type) {
            "message" -> {
                val obj = data as? JsonObject ?: return
                val msg = try {
                    ApiEnvelopeParser.json.decodeFromJsonElement<ChatMessageDto>(obj)
                } catch (_: Exception) {
                    return
                }
                onIncoming(msg)
            }
            "room-preference" -> {
                val obj = data as? JsonObject ?: return
                val peer = obj.chatLong("peer") ?: return
                val mode = obj.chatString("mode") ?: return
                if (peer <= 0L || mode !in setOf("ON", "OFF")) return
                // Invalidate only group history, never private messages, drafts or calls.
                val groups = buckets.keys.filter { it == CHAT_BUCKET_HOME || it.startsWith(CHAT_ROOM_PREFIX) }
                for (key in groups) {
                    if (mode == "ON") buckets[key] = buckets[key].orEmpty().filterNot { it.senderId == peer }
                    loadedBuckets.remove(key)
                }
                loadHome(force = true, markRead = paneVisible && !assistantActive && activeKey == CHAT_BUCKET_HOME)
                activeRoomId?.let { loadRoomConversation(it, force = true, markReadAfter = paneVisible && !assistantActive) }
            }
            "presence" -> {
                val obj = data as? JsonObject ?: return
                val userId = obj.chatLong("userId") ?: return
                val status = obj.chatString("status")?.uppercase() ?: return
                if (status !in CHAT_PRESENCE_VALID) return
                presenceMap = presenceMap + (userId to status)
            }
            "call-signal" -> {
                val obj = data as? JsonObject ?: return
                onCallSignal(obj)
            }
            "game-signal" -> {
                // 对战/房间信令由对应页面处理,聊天模块只保证 WS 不被错误视为普通消息
            }
            "error" -> {
                val reason = (data as? JsonObject)?.chatString("reason")
                toast(chatErrorMessage(reason))
            }
            else -> {
                // pong 已由 ChatSocket 消费
            }
        }
    }

    private fun onIncoming(msg: ChatMessageDto) {
        if (msg.id <= 0) return
        val mine = msg.senderId == myId
        val dmRef = msg.dm?.userId
        if (dmRef != null) {
            val key = chatDmBucket(dmRef)
            val cached = buckets[key].orEmpty()
            if (cached.any { it.id == msg.id }) return
            buckets[key] = mergeChatHistory(cached, listOf(msg))
            lastIncoming = ChatIncoming(key, msg)
            val openHere = paneVisible && !assistantActive && activePeerId == dmRef
            if (mine || openHere) {
                markDmRead(dmRef)
                if (openHere) dmUnread = dmUnread - dmRef
            } else {
                dmUnread = dmUnread + (dmRef to ((dmUnread[dmRef] ?: 0L) + 1L))
            }
            return
        }

        val roomId = msg.familyId ?: ownFamilyId
        if (roomId != null && ownFamilyId != null && roomId != ownFamilyId) {
            val key = chatRoomBucket(roomId)
            val cached = buckets[key].orEmpty()
            if (cached.any { it.id == msg.id }) return
            buckets[key] = mergeChatHistory(cached, listOf(msg))
            lastIncoming = ChatIncoming(key, msg)
            val openHere = paneVisible && !assistantActive && activePeerId == null && activeRoomId == roomId
            if (mine || openHere) {
                markRoomRead(roomId, msg.id)
                if (openHere) roomUnread = roomUnread - roomId
            } else {
                roomUnread = roomUnread + (roomId to ((roomUnread[roomId] ?: 0L) + 1L))
            }
            return
        }

        val cached = buckets[CHAT_BUCKET_HOME].orEmpty()
        if (cached.any { it.id == msg.id }) return
        buckets[CHAT_BUCKET_HOME] = mergeChatHistory(cached, listOf(msg))
        lastIncoming = ChatIncoming(CHAT_BUCKET_HOME, msg)
        val openHere = paneVisible && !assistantActive && activeKey == CHAT_BUCKET_HOME
        if (mine || openHere) {
            markHomeRead(msg.id)
            if (openHere) homeUnread = 0L
        } else {
            homeUnread += 1L
        }
    }

    /** 重连后补拉:家庭流、未读基线,以及当前正在看的私聊/房间 */
    private fun handleReconnected() {
        if (disposed) return
        val homeWatched = paneVisible && !assistantActive && activeKey == CHAT_BUCKET_HOME
        loadHome(force = true, markRead = homeWatched)
        val peer = activePeerId
        if (peer != null) {
            loadDmConversation(peer, force = true, markReadAfter = paneVisible && !assistantActive && activePeerId == peer)
        }
        val room = activeRoomId
        if (room != null) {
            loadRoomConversation(room, force = true, markReadAfter = paneVisible && !assistantActive && activeRoomId == room)
        }
        if (assistantActive) refreshAssistantStatus()
    }
}
