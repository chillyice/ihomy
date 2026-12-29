package top.ihomy.app.nativeclient.features.item

import androidx.compose.runtime.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.net.ApiClient
import top.ihomy.app.nativeclient.core.net.ApiError
import java.util.UUID

// 由当前 Item 路由持有，离开编辑或切换家庭时恢复应用外壳。
internal val LocalItemEditorFocus = compositionLocalOf<MutableState<Boolean>?> { null }

@Serializable
data class PlanReceipt(
    val requestId: String = "",
    val status: String = "",
    val resultId: Long? = null,
    val undoSeconds: Long? = null,
    val action: String? = null,
)

@Serializable
data class PutDraft(
    val name: String? = null, val aliases: String? = null, val type: String? = null,
    val roomId: Long? = null, val furnitureId: Long? = null, val position: String? = null,
    val quantity: Double? = null, val unit: String? = null, val move: Boolean = false,
)

@Serializable
internal data class PlanImpact(
    val previewId: String,
    val rooms: List<Room> = emptyList(),
    val furnitureCount: Int = 0,
    val itemCount: Int = 0,
    val scatterCount: Int = 0,
    val newFloor: Boolean = false,
    val sourceScale: Double? = null,
    val targetScale: Double? = null,
    val overlapRooms: List<String> = emptyList(),
) {
    fun description(): String = listOfNotNull(
        rooms.joinToString("、") { it.name },
        "房间 ${rooms.size} 间 · 家具 $furnitureCount 件 · 物品 $itemCount 件（散放 $scatterCount 件）",
        if (newFloor) "保存时将同时创建目标楼层。" else null,
        if (sourceScale != null && targetScale != null && sourceScale != targetScale)
            "按 $sourceScale → $targetScale px/m 换算，保留实际尺寸。" else null,
        if (overlapRooms.isNotEmpty()) "将与以下房间重叠：${overlapRooms.joinToString("、")}" else null,
    ).filter { it.isNotBlank() }.joinToString("\n")
}

@Serializable
private data class CreatedId(val id: Long)

internal val itemJson = Json { encodeDefaults = false; explicitNulls = false; ignoreUnknownKeys = true; coerceInputValues = true }

internal inline fun <reified T> T.itemFields(): JsonObject = itemJson.encodeToJsonElement(this).jsonObject

internal fun JsonObject.withFields(extra: JsonObjectBuilder.() -> Unit) =
    buildJsonObject { this@withFields.forEach { (k, v) -> put(k, v) }; extra() }

internal fun Map<Long, Long>.forHomes(target: Long?, sources: Set<Long> = emptySet()): Map<Long, Long> =
    filterKeys { it == target || it in sources }

internal fun JsonObject.withVersion(
    houseId: Long?, versions: Map<Long, Long>, uuid: String,
    single: Boolean = false,
) = withFields {
    put("requestId", uuid)
    houseId?.let { versions[it] }?.let { put("expectedPlanVersion", it) }
    if (!single) put("expectedPlanVersions", buildJsonObject {
        versions.forEach { (k, v) -> put(k.toString(), v) }
    })
}

internal val ApiError.itemStatus get() = when (this) {
    is ApiError.Business -> code
    is ApiError.Http -> status
    else -> 0
}

internal fun itemError(message: String): Nothing = throw ApiError.Business(400, message)

internal enum class ItemDecision { Cancel, Apply, Alone }

internal data class ConfirmAdjustment(
    val title: String, val detail: String, val result: CompletableDeferred<ItemDecision>,
    val junction: PlanWallReview? = null,
)

internal val LocalItemCommands = staticCompositionLocalOf<ItemCommands> { error("ItemCommands missing") }

/** 一个页面会话持有一组版本。原始请求在网络重试期间冻结，确认写入后只刷新，不再发送修改。 */
internal class ItemCommands(private val api: ApiClient) {
    private var versions = emptyMap<Long, Long>()
    private var readOnly = false
    var epoch by mutableIntStateOf(0)
        private set
    var active by mutableStateOf(false)
        private set
    var retry by mutableStateOf<CompletableDeferred<Boolean>?>(null)
        private set
    var confirm by mutableStateOf<ConfirmAdjustment?>(null)
        private set
    var needsRefresh by mutableStateOf(false)
        private set

    fun catalog(houses: List<House>) {
        versions = houses.mapNotNull { h -> h.planVersion?.let { h.id to it } }.toMap()
        readOnly = houses.any { it.planVersion == null }
    }

    fun observe(plan: FloorPlanData) {
        if (plan.planVersion != null && "ITEM_REQUEST_V1" in plan.capabilities) {
            versions = versions + (plan.houseId to plan.planVersion)
        } else readOnly = true
    }

    fun snapshot() = versions.toMap()

    suspend fun recheck() {
        if (active || versions.isEmpty()) return
        val before = versions
        try {
            val current = api.get<List<House>>("/item/house/list")
                .mapNotNull { h -> h.planVersion?.let { h.id to it } }.toMap()
            if (!active && before == versions && current != before) invalidate()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: ApiError) {
            if (e.itemStatus in setOf(401, 403, 404)) invalidate() else throw e
        }
    }

    fun invalidate() {
        confirm?.result?.complete(ItemDecision.Cancel)
        retry?.complete(false)
        versions = emptyMap()
        readOnly = false
        needsRefresh = false
        epoch++
    }

    private fun checkReady() {
        if (readOnly) itemError("当前服务仅支持查看，请升级后再编辑")
        if (needsRefresh) itemError("已保存，请先刷新最新位置")
    }

    suspend fun ask(title: String, detail: String): Boolean =
        decide(title, detail) == ItemDecision.Apply

    suspend fun decide(title: String, detail: String, junction: PlanWallReview? = null): ItemDecision {
        if (confirm != null) return ItemDecision.Cancel
        val answer = CompletableDeferred<ItemDecision>()
        confirm = ConfirmAdjustment(title, detail, answer, junction)
        return try { answer.await() } finally { confirm = null }
    }

    suspend fun preview(
        houseId: Long, floor: Int, action: String,
        roomIds: List<Long> = emptyList(), furnitureId: Long? = null,
        targetFloor: Int? = null,
    ): PlanImpact {
        checkReady()
        val version = versions[houseId] ?: itemError("尚未读取当前房屋版本")
        val data = buildJsonObject {
            put("houseId", houseId)
            put("floor", floor)
            put("action", action)
            put("expectedPlanVersion", version)
            if (roomIds.isNotEmpty()) put("roomIds", JsonArray(roomIds.map { JsonPrimitive(it) }))
            furnitureId?.let { put("furnitureId", it) }
            targetFloor?.let { put("targetFloor", it) }
        }
        try {
            return api.post<PlanImpact, JsonObject>("/item/floor-plan/preview", data)
        } catch (e: ApiError) {
            if (e.itemStatus in setOf(401, 403, 404, 409)) invalidate()
            throw e
        }
    }

    suspend fun write(
        path: String, fields: JsonObject, houseId: Long? = null,
        method: String = "PUT", expected: Map<Long, Long> = versions,
        sources: Set<Long> = emptySet(),
    ): Long? {
        checkReady()
        if (active) itemError("正在保存，请稍候")
        if (houseId != null && houseId !in expected) itemError("请先读取房屋版本")
        val id = UUID.randomUUID().toString()
        val started = System.currentTimeMillis()
        val payload = fields.withVersion(houseId, expected.forHomes(houseId, sources), id, path.endsWith("floor-plan/geometry") || path.endsWith("/reshape"))
        val session = epoch
        active = true
        try {
            while (session == epoch && System.currentTimeMillis() - started < 86_400_000L) {
                try {
                    when (method) {
                        "CREATE" -> return api.post<CreatedId, JsonObject>(path, payload).id
                        "POST" -> api.post<Unit, JsonObject>(path, payload)
                        "DELETE" -> api.deleteJson<Unit, JsonObject>(path, payload)
                        else -> api.put<Unit, JsonObject>(path, payload)
                    }
                    return null
                } catch (e: ApiError) {
                    if (e is ApiError.Business || e is ApiError.Http && e.status in 400..499) throw e
                    val status = try {
                        api.get<PlanReceipt>("/item/operations/$id")
                    } catch (check: ApiError) {
                        if (check.itemStatus in setOf(401, 403)) throw check
                        null // 404 也可能是原事务仍在进行
                    }
                    if (status?.status in setOf("SAVED", "UNDONE")) return status?.resultId
                    val next = CompletableDeferred<Boolean>()
                    retry = next
                    if (!next.await()) throw CancellationException()
                    retry = null
                }
            }
            throw ApiError.Business(409, "操作已失效，请重新读取")
        } catch (e: ApiError) {
            if (e.itemStatus in setOf(401, 403, 404, 409)) invalidate()
            throw e
        } finally {
            active = false
            retry = null
        }
    }

    fun refreshFailed() { needsRefresh = true }
    fun refreshed() { needsRefresh = false }

    suspend fun levels(
        houseId: Long, floor: Int, action: String,
        target: Int? = null, order: List<Int>? = null, ids: List<Long> = emptyList(),
        patch: JsonObject? = null,
    ): Boolean {
        val impact = if (action in setOf("RENUMBER", "DELETE_FLOOR", "CLEAR", "DELETE_ROOMS", "MOVE_ROOMS")) {
            preview(houseId, floor, action, ids, targetFloor = target)
        } else null
        if (impact != null) {
            val title = when (action) {
                "RENUMBER" -> "将 ${floor}F 改为 ${target}F"
                "MOVE_ROOMS" -> "移动至 ${target}F"
                "CLEAR" -> "清除房间轮廓"
                "DELETE_ROOMS" -> "删除所选房间"
                else -> "删除 ${floor}F"
            }
            if (!ask(title, impact.description() + "\n此操作不能撤销")) return false
        }
        write("/item/house/$houseId/levels", buildJsonObject {
            put("houseId", houseId)
            put("floor", floor)
            put("action", action)
            impact?.let { put("previewId", it.previewId) }
            target?.let { put("targetFloor", it) }
            if (ids.isNotEmpty()) put("roomIds", JsonArray(ids.map { JsonPrimitive(it) }))
            order?.let { put("floorOrder", JsonArray(it.map { v -> JsonPrimitive(v) })) }
            patch?.let { put("patch", it) }
        }, houseId)
        return true
    }

    suspend fun shelve(id: Long, room: Room?, delete: Boolean): Boolean {
        val impact = room?.houseId?.let {
            preview(it, room.floor, if (delete) "DELETE_FURNITURE" else "LIBRARY", furnitureId = id)
        }
        val text = if (delete) "删除家具，保留物品并清除对应标点" else "移回家具库，保留柜内物品"
        if (!ask(text, impact?.description() ?: "请核对家具和关联物品")) return false
        write("/item/furniture/$id/placement", buildJsonObject {
            put("action", if (delete) "DELETE" else "LIBRARY")
            impact?.let { put("previewId", it.previewId) }
        }, room?.houseId)
        return true
    }
}

/** 系统文件选择、语音与前后台切换后复核版本。相同版本不销毁未确认的草稿。 */
@Composable
internal fun VerifyItemSession(commands: ItemCommands) {
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var verifyFailed by remember { mutableStateOf(false) }
    fun verify() {
        if (checking) return
        checking = true
        verifyFailed = false
        scope.launch {
            try {
                commands.recheck()
            } catch (e: ApiError) {
                verifyFailed = true
            } finally {
                checking = false
            }
        }
    }
    DisposableEffect(owner, commands) {
        var paused = false
        val watcher = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) paused = true
            if (event == Lifecycle.Event.ON_RESUME && paused) {
                paused = false
                verify()
            }
        }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }
    if (checking || verifyFailed) {
        EpConfirmDialog(
            title = if (checking) "正在核对房屋信息…" else "暂时无法核对访问权限",
            message = if (checking) "请稍等" else "请重试。取消将清空本页并重新读取。",
            onDismiss = { if (!checking) { verifyFailed = false; commands.invalidate() } },
            onConfirm = { if (!checking) verify() },
        )
    }
}

@Composable
internal fun ItemCommandDialogs(commands: ItemCommands) {
    commands.retry?.let { response ->
        EpConfirmDialog(
            title = "尚未确认保存结果",
            message = "未查到回执。使用原请求重新核对，不会重复创建。",
            onDismiss = { if (response.complete(false)) commands.invalidate() },
            onConfirm = { response.complete(true) },
        )
    }
    commands.confirm?.let { step ->
        if (step.junction != null) {
            WallChoiceDialog(step.junction) { step.result.complete(it) }
        } else EpConfirmDialog(
            title = step.title, message = step.detail,
            onDismiss = { step.result.complete(ItemDecision.Cancel) },
            onConfirm = { step.result.complete(ItemDecision.Apply) },
        )
    }
    if (commands.needsRefresh) {
        EpConfirmDialog(
            title = "已保存，刷新失败",
            message = "仅重新读取最新数据，不会重复提交。",
            onDismiss = { commands.invalidate() },
            onConfirm = { commands.invalidate() },
        )
    }
}
