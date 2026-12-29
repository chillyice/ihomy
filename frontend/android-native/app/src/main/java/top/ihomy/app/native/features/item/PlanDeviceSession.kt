package top.ihomy.app.nativeclient.features.item

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.core.net.ApiClient

/** 只在本层前台会话中订阅。网络超时只核验，不重发。 */
internal class PlanDeviceSession(private val api: ApiClient, private val plan: FloorPlanData) {
    var snapshot by mutableStateOf(PlanDevices())
        private set
    var reload by mutableIntStateOf(0)
        private set
    private val receipts = mutableStateMapOf<Long,String>()
    private data class Sample(val time: Long, val until: Long)
    private val tracking = mutableMapOf<Long, Sample>()
    private val active = mutableStateMapOf<Long,Long>()
    var saving by mutableStateOf(false)
        private set
    var notice by mutableStateOf("")
        private set
    private var generation = 0
    private val query = mapOf("houseId" to plan.houseId.toString(), "floor" to plan.floor.toString())

    fun clear() {
        generation++
        snapshot = PlanDevices()
        active.clear()
        receipts.clear()
        tracking.clear()
        saving = false
        notice = ""
    }

    fun receipt(id: Long) = receipts[id]
    val working get() = saving || active.isNotEmpty()
    fun blocked(d: PlanDevice) = saving || active.containsKey(d.id) || !snapshot.online || !snapshot.control ||
        !d.available || !d.controllable || snapshot.devices.none { it.id == d.id && it.anchorVersion == d.anchorVersion && it.available && it.controllable }
    fun refresh() { reload++ }

    suspend fun watch(changed: () -> Unit) {
        while (currentCoroutineContext().isActive) {
            val epoch = generation
            try {
                val next = api.get<PlanDevices>("/iot/plan", query)
                currentCoroutineContext().ensureActive()
                if (epoch != generation) return
                if (next.planVersion != null && next.planVersion != plan.planVersion) {
                    clear()
                    changed()
                    return
                }
                val prior = snapshot.devices.associateBy { it.id }
                snapshot = next.preservingNewer(snapshot)
                val keep = snapshot.devices.filter { it.anchorVersion == prior[it.id]?.anchorVersion }.map { it.id }.toSet()
                for (id in receipts.keys.toList()) if (id !in keep || !next.control) {
                    receipts.remove(id); tracking.remove(id); active.remove(id)
                }
                for (d in snapshot.devices) {
                    val previous = tracking[d.id] ?: continue
                    if (!d.available || android.os.SystemClock.elapsedRealtime() > previous.until) {
                        receipts[d.id] = "暂未确认"
                        tracking.remove(d.id)
                    } else if ((d.stateMicros ?: 0) > previous.time) {
                        receipts[d.id] = "已收到设备更新"
                        tracking.remove(d.id)
                    }
                }
                if (next.link == "disabled") return
                delay(240)
                val stamp = next.stamp
                if (!stamp.isNullOrEmpty()) api.get<Boolean>("/iot/plan/watch", query + ("stamp" to stamp))
                else delay(5000)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                clear()
                snapshot = PlanDevices(link = "offline")
                delay(6500)
            }
        }
    }

    suspend fun command(d: PlanDevice, method: String, data: JsonObject = JsonObject(emptyMap())) {
        if (blocked(d)) return
        val epoch = generation
        val payload = plan.sceneRequest {
            put("anchorVersion", d.anchorVersion); put("roomId", d.roomId)
            put("service", method); put("data", data)
        }
        active[d.id] = d.anchorVersion
        tracking.remove(d.id)
        receipts[d.id] = "等待设备确认"
        fun current() = generation == epoch && active[d.id] == d.anchorVersion &&
            snapshot.control && snapshot.devices.any { it.id == d.id && it.anchorVersion == d.anchorVersion }
        suspend fun check(path: String): Boolean {
            return try {
                val r = api.post<JsonObject,JsonObject>("/iot/plan/${d.id}/$path", payload)
                r["confirmed"]?.jsonPrimitive?.booleanOrNull == true &&
                    r["id"]?.jsonPrimitive?.longOrNull == d.id &&
                    r["anchorVersion"]?.jsonPrimitive?.longOrNull == d.anchorVersion
            } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        }
        try {
            val start = android.os.SystemClock.elapsedRealtime()
            var confirmed = check("command")
            if (!confirmed && current()) {
                receipts[d.id] = "正在核对设备状态"
                delay((8000 - (android.os.SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
                if (current()) confirmed = check("verify")
            }
            if (current()) {
                receipts[d.id] = if (confirmed) "已确认" else "暂未确认，请核对设备"
                refresh()
                // 即使局域网已回执，也等同一次连点结束才允许再次反向操作。
                if (confirmed && data.isEmpty()) delay((450L - (android.os.SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
            }
        } finally {
            if (generation == epoch && active[d.id] == d.anchorVersion) active.remove(d.id)
        }
    }

    suspend fun run(action: PlanDeviceAction) {
        if (working || !snapshot.control || !snapshot.online || !action.valid(snapshot)) return
        val scene = action.scene
        if (scene != null) {
            invokeScene(scene)
        } else coroutineScope {
            for (device in action.rows) launch { command(device, if (action.turnOn) "turn_on" else "turn_off") }
        }
    }

    private suspend fun invokeScene(scene: PlanScene) {
        if (saving || active.isNotEmpty() || !snapshot.control || !snapshot.online || scene !in snapshot.scenes) return
        val rows = snapshot.devices.filter { it.id in scene.ids }
        if (rows.size != scene.ids.size) return
        saving = true
        val epoch = generation
        val until = android.os.SystemClock.elapsedRealtime() + 15000L
        rows.forEach { tracking[it.id] = Sample(it.stateMicros ?: 0, until); receipts[it.id] = "等待设备更新" }
        try {
            api.post<JsonObject,JsonObject>("/iot/plan/${scene.id}/scene", plan.sceneRequest {
                put("ids", JsonArray(scene.ids.map { JsonPrimitive(it) }))
                put("anchorVersions", JsonObject(scene.anchorVersions.mapValues { JsonPrimitive(it.value) }))
            })
            if (epoch == generation) {
                for (row in rows) if (tracking.containsKey(row.id)) receipts[row.id] = "暂未确认"
                refresh()
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            if (epoch == generation) rows.forEach {
                if (tracking.remove(it.id) != null) receipts[it.id] = "未确认场景执行结果"
            }
        } finally { if (epoch == generation) saving = false }
    }

    suspend fun bind(d: PlanDevice, room: Room, point: Pt?, height: Double): Boolean {
        if (saving || !snapshot.manage || snapshot.choices.none { it.id == d.id && it.anchorVersion == d.anchorVersion }) return false
        saving = true
        val epoch = generation
        return try {
            api.put<Unit,JsonObject>("/iot/plan/${d.id}/anchor", plan.sceneRequest {
                put("anchorVersion", d.anchorVersion)
                if (point == null) put("remove", true)
                else {
                    val box = polyBBox(parsePoly(room.geometry))
                    put("roomId", room.id)
                    put("x", ((point.x-box.minX)/box.w).coerceIn(0f,1f))
                    put("y", ((point.y-box.minY)/box.h).coerceIn(0f,1f))
                    put("height", height)
                }
            })
            if (epoch == generation) { notice = "已更新设备位置"; refresh() }
            generation == epoch
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            if (epoch == generation) { notice = "未能保存位置，请刷新后重试"; refresh() }
            false
        } finally { if (epoch == generation) saving = false }
    }
}
