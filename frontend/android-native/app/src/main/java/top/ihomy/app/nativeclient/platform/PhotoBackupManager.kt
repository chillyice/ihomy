package top.ihomy.app.nativeclient.platform

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import top.ihomy.app.nativeclient.AppEnvironment
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 相册自动备份（对齐旧壳 PhotoBackupPlugin + native/photoBackup.js）：
 * 只在前台运行；按「近 90 天 / 游标」增量扫描系统相册，逐张流式算 SHA-256 并上传到「手机备份」相册。
 */
data class PhotoBackupState(
    val running: Boolean = false,
    val scanned: Int = 0,
    val created: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val total: Int = 0,
    val phase: String = "idle",
    val lastAt: Long = 0L,
    val lastCreated: Int = 0,
)

data class PhotoBackupOutcome(
    val reason: String = "",
    val created: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
)

data class PhotoBackupFolder(val id: String, val name: String, val count: Int)

private data class PhotoItem(
    val mediaId: Long,
    val name: String,
    val mime: String,
    val size: Long,
    val dateAdded: Long,
    val takenAt: Long,
)

private data class PreparedPhoto(
    val tooLarge: Boolean,
    val name: String = "",
    val mime: String = "image/jpeg",
    val takenAt: Long = 0L,
    val checksum: String = "",
    val path: String? = null,
)

object PhotoBackupManager {
    private const val MAX_PHOTO_BYTES = 30L * 1024L * 1024L
    private const val CACHE_DIR = "photo-backup"
    private const val PAGE_SIZE = 40
    private const val DEFAULT_DAYS = 90
    private const val AUTO_GAP_MS = 10 * 60 * 1000L
    private const val PREFS = "ihomy_photo_backup"

    private val KEY_ON = "on"
    private val KEY_WIFI = "wifi_only"
    private val KEY_CHARGE = "charge_only"
    private val KEY_CURSOR_D = "cursor_d"
    private val KEY_CURSOR_I = "cursor_i"
    private val KEY_LAST_AT = "last_at"
    private val KEY_LAST_CREATED = "last_created"
    private val KEY_DEVICE = "device"
    private val KEY_EXCLUDE = "exclude_folders"

    private val _state = MutableStateFlow(PhotoBackupState())
    val state: StateFlow<PhotoBackupState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runMutex = Mutex()
    private val running = AtomicBoolean(false)
    private val stopFlag = AtomicBoolean(false)
    @Volatile private var env: AppEnvironment? = null
    @Volatile private var appContextRef: Context? = null
    @Volatile private var lastAutoAt = 0L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun bind(applicationEnv: AppEnvironment, context: Context) {
        env = applicationEnv
        appContextRef = context.applicationContext
        val loggedIn = applicationEnv.session.isLoggedIn
        if (loggedIn && shouldAuto(context)) triggerAuto(context)
    }

    private fun shouldAuto(context: Context): Boolean {
        return enabled(context) &&
            (env?.session?.isLoggedIn == true) &&
            System.currentTimeMillis() - lastAutoAt >= AUTO_GAP_MS
    }

    /** App 回到前台：满足开关与间隔时自动补备份 */
    fun onForeground(context: Context) {
        val e = env ?: return
        if (!e.session.isLoggedIn) return
        if (!enabled(context)) return
        if (System.currentTimeMillis() - lastAutoAt < AUTO_GAP_MS) return
        triggerAuto(context)
    }

    private fun triggerAuto(context: Context) {
        val e = env ?: return
        if (running.get()) return
        lastAutoAt = System.currentTimeMillis()
        val generation = e.session.sessionGeneration
        scope.launch {
            if (generation == e.session.sessionGeneration && enabled(context))
                runInternal(context.applicationContext, e, full = false, generation = generation)
        }
    }

    // A legacy device-wide flag has no verifiable recipient. Require one explicit confirmation.
    private fun recipient(): String? {
        val session = env?.session ?: return null
        val user = session.currentUserSnapshot() ?: return null
        if (!session.isLoggedIn || user.mustChangePassword) return null
        val family = user.familyId ?: return null
        return "$KEY_ON.${user.id}.$family"
    }

    fun enabled(context: Context): Boolean =
        recipient()?.let { prefs(context).getBoolean(it, false) } ?: false
    fun wifiOnly(context: Context): Boolean = prefs(context).getBoolean(KEY_WIFI, true)
    fun chargeOnly(context: Context): Boolean = prefs(context).getBoolean(KEY_CHARGE, false)

    fun setEnabled(context: Context, on: Boolean) {
        val key = recipient() ?: return
        prefs(context).edit().putBoolean(key, on).apply()
        if (!on) stop()
        if (on) {
            val e = env
            if (e != null && e.session.isLoggedIn) {
                val generation = e.session.sessionGeneration
                scope.launch {
                    if (recipient() == key && enabled(context))
                        runInternal(context.applicationContext, e, full = false, generation = generation)
                }
            }
        }
    }

    fun setWifiOnly(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_WIFI, on).apply()
    }

    fun setChargeOnly(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_CHARGE, on).apply()
    }

    fun excludedFolders(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_EXCLUDE, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun setExcludedFolders(context: Context, list: List<String>) {
        prefs(context).edit().putString(KEY_EXCLUDE, list.filter { it.isNotBlank() }.joinToString(",")).apply()
    }

    fun last(context: Context): Pair<Long, Int> {
        val p = prefs(context)
        val owner = recipient() ?: return 0L to 0
        return p.getLong("$KEY_LAST_AT.$owner", 0L) to p.getInt("$KEY_LAST_CREATED.$owner", 0)
    }

    fun hasPhotoAccess(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, photoReadPermission()) == PackageManager.PERMISSION_GRANTED ||
            hasSelectedAccess(context)
    }

    fun hasSelectedAccess(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED

    fun photoReadPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    fun requestPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        } else {
            arrayOf(photoReadPermission())
        }

    fun status(context: Context): Map<String, Any> {
        val granted = hasPhotoAccess(context)
        return mapOf(
            "permission" to if (granted) "granted" else "denied",
            "partial" to hasSelectedAccess(context),
            "charging" to isCharging(context),
            "wifi" to isWifi(context),
            "metered" to isMetered(context),
        )
    }

    fun pending(context: Context, full: Boolean = false): Int {
        if (!hasPhotoAccess(context)) return 0
        val sinceMs = if (full) 0L else pendingSinceMs(context)
        return countSince(context, sinceMs, excludedFolders(context))
    }

    private fun pendingSinceMs(context: Context): Long {
        val cursor = readCursor(context)
        return cursor?.first ?: backupWindowStart(System.currentTimeMillis())
    }

    private fun backupWindowStart(now: Long): Long =
        maxOf(0L, now - DEFAULT_DAYS * 24L * 3600L * 1000L)

    private fun readCursor(context: Context): Pair<Long, Long>? {
        val p = prefs(context)
        val owner = recipient() ?: return null
        val d = p.getLong("$KEY_CURSOR_D.$owner", 0L)
        val i = p.getLong("$KEY_CURSOR_I.$owner", 0L)
        return if (d > 0L && i > 0L) d to i else null
    }

    private fun saveCursor(context: Context, owner: String, dateAdded: Long, id: Long) {
        prefs(context).edit().putLong("$KEY_CURSOR_D.$owner", dateAdded).putLong("$KEY_CURSOR_I.$owner", id).apply()
    }

    private fun deviceId(context: Context): String {
        val p = prefs(context)
        val existing = p.getString(KEY_DEVICE, "") ?: ""
        if (existing.matches(Regex("^[A-Za-z0-9_-]{1,56}$"))) return existing
        val rnd = (Math.random() * Long.MAX_VALUE).toLong().toString(36).take(8)
        val stamp = System.currentTimeMillis().toString(36)
        val id = (rnd + stamp).take(56)
        p.edit().putString(KEY_DEVICE, id).apply()
        return id
    }

    fun stop() {
        stopFlag.set(true)
    }

    /** 手动/界面触发一次备份；返回结果给界面做提示 */
    suspend fun run(context: Context, full: Boolean = false): PhotoBackupOutcome {
        val e = env ?: return PhotoBackupOutcome(reason = "idle")
        return runInternal(context.applicationContext, e, full)
    }

    private suspend fun runInternal(
        context: Context, e: AppEnvironment, full: Boolean, generation: Long = e.session.sessionGeneration,
    ): PhotoBackupOutcome {
        val owner = recipient() ?: return PhotoBackupOutcome(reason = "idle")
        if (generation != e.session.sessionGeneration) return PhotoBackupOutcome(reason = "idle")
        if (!runMutex.tryLock()) return PhotoBackupOutcome(reason = "idle")
        try {
            if (running.get()) return PhotoBackupOutcome(reason = "idle")
            running.set(true)
            stopFlag.set(false)
            _state.value = PhotoBackupState(running = true, phase = "running")
            val result = doRun(context, e, full, owner) { generation != e.session.sessionGeneration || owner != recipient() }
            _state.value = _state.value.copy(running = false)
            return result
        } finally {
            running.set(false)
            runMutex.unlock()
        }
    }

    private suspend fun doRun(context: Context, e: AppEnvironment, full: Boolean, owner: String, changed: () -> Boolean): PhotoBackupOutcome {
        fun stopped(): Boolean {
            if (changed()) stopFlag.set(true)
            return stopFlag.get()
        }
        if (!hasPhotoAccess(context)) {
            _state.value = _state.value.copy(phase = "permission")
            return PhotoBackupOutcome(reason = "permission")
        }
        if (wifiOnly(context) && !isWifi(context)) {
            _state.value = _state.value.copy(phase = "network")
            return PhotoBackupOutcome(reason = "network")
        }
        if (chargeOnly(context) && !isCharging(context)) {
            _state.value = _state.value.copy(phase = "charging")
            return PhotoBackupOutcome(reason = "charging")
        }
        val key = "android:" + deviceId(context)
        val albumId = try {
            val body: JsonObject = buildJsonObject {
                put("key", key)
                put("name", "手机备份")
            }
            if (stopped()) return PhotoBackupOutcome(reason = "idle")
            val res = e.api.post<JsonObject, JsonObject>("/album/backup", body)
            val id = (res as? JsonObject)?.get("id")?.jsonPrimitive?.longOrNull
                ?: (res as? JsonObject)?.get("id")?.jsonPrimitive?.content?.toLongOrNull()
                ?: 0L
            id
        } catch (_: Exception) {
            0L
        }
        if (albumId <= 0L) {
            _state.value = _state.value.copy(phase = "error")
            return PhotoBackupOutcome(reason = "error")
        }

        val cursor = if (full) null else readCursor(context)
        val sinceMs = if (full) 0L else pendingSinceMs(context)
        var afterDateAdded = cursor?.first ?: 0L
        var afterId = cursor?.second ?: 0L
        val exclude = excludedFolders(context)
        var stoppedByFailure = false
        var created = 0
        var skipped = 0
        var scanned = 0
        var failed = 0

        for (page in 0 until 500) {
            if (stopFlag.get()) break
            val pageItems = queryPage(context, sinceMs, afterDateAdded, afterId, PAGE_SIZE, exclude)
            val items = pageItems.items
            if (items.isEmpty()) break
            for (item in items) {
                if (stopFlag.get()) break
                var prepared: PreparedPhoto? = null
                try {
                    prepared = prepare(context, item.mediaId)
                    if (stopped()) break
                    if (prepared.tooLarge) {
                        skipped++
                        scanned++
                        if (!full) saveCursor(context, owner, item.dateAdded, item.mediaId)
                        _state.value = _state.value.copy(scanned = scanned, skipped = skipped)
                        continue
                    }
                    val path = prepared.path ?: throw IllegalStateException("prepare-empty")
                    val file = File(path)
                    val name = prepared.name.ifBlank { item.name.ifBlank { "photo.jpg" } }
                    val mime = prepared.mime.ifBlank { item.mime.ifBlank { "image/jpeg" } }
                    val takenAt = if (prepared.takenAt > 0L) prepared.takenAt else item.takenAt
                    val requestBody = file.asRequestBody(mime.toMediaTypeOrNull())
                    val parts = mutableListOf(
                        MultipartBody.Part.createFormData("file", name, requestBody),
                        MultipartBody.Part.createFormData("checksum", prepared.checksum),
                    )
                    if (takenAt > 0L) {
                        parts.add(MultipartBody.Part.createFormData("takenAt", takenAt.toString()))
                    }
                    if (stopped()) break
                    val out = e.api.postMultipartLong<JsonObject>("/album/$albumId/photos/backup", parts)
                    if (stopped()) break
                    if (out.boolean("skipped") == true) skipped++ else created++
                    scanned++
                    if (!full) saveCursor(context, owner, item.dateAdded, item.mediaId)
                    _state.value = _state.value.copy(scanned = scanned, created = created, skipped = skipped)
                } catch (_: Exception) {
                    failed++
                    stoppedByFailure = true
                    _state.value = _state.value.copy(failed = failed, scanned = scanned, created = created, skipped = skipped)
                    break
                } finally {
                    prepared?.path?.let { runCatching { File(it).delete() } }
                }
            }
            if (stoppedByFailure) break
            if (!pageItems.hasMore) break
            val last = items.last()
            afterDateAdded = last.dateAdded
            afterId = last.mediaId
        }

        if (stopped()) {
            _state.value = _state.value.copy(phase = "stopped", created = created, skipped = skipped, failed = failed)
            cleanupCache(context)
            return PhotoBackupOutcome(created = created, skipped = skipped, failed = failed)
        }
        if (stoppedByFailure) {
            _state.value = _state.value.copy(phase = "error", created = created, skipped = skipped, failed = failed)
            return PhotoBackupOutcome(reason = "error", created = created, skipped = skipped, failed = failed)
        }
        val now = System.currentTimeMillis()
        prefs(context).edit().putLong("$KEY_LAST_AT.$owner", now).putInt("$KEY_LAST_CREATED.$owner", created).apply()
        _state.value = _state.value.copy(
            phase = "done",
            created = created,
            skipped = skipped,
            failed = failed,
            lastAt = now,
            lastCreated = created,
        )
        cleanupCache(context)
        return PhotoBackupOutcome(created = created, skipped = skipped, failed = failed)
    }

    private fun cleanupCache(context: Context) {
        val dir = File(context.cacheDir, CACHE_DIR)
        runCatching { dir.listFiles()?.forEach { if (it.isFile) it.delete() } }
    }

    // ---- 相册读取 ----

    private data class PageResult(val items: List<PhotoItem>, val hasMore: Boolean)

    private fun appendExclude(selection: StringBuilder, args: MutableList<String>, exclude: List<String>) {
        val ids = exclude.filter { it.matches(Regex("^\\d+$")) }.take(200)
        if (ids.isEmpty()) return
        selection.append(" AND (").append(MediaStore.Images.Media.BUCKET_ID).append(" IS NULL OR ")
            .append(MediaStore.Images.Media.BUCKET_ID).append(" NOT IN (")
            .append(ids.joinToString(",") { "?" }).append("))")
        args.addAll(ids)
    }

    private fun countSince(context: Context, sinceMs: Long, exclude: List<String>): Int {
        val sinceSec = maxOf(0L, sinceMs / 1000L)
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val selection = StringBuilder("${MediaStore.Images.Media.DATE_ADDED} >= ?")
        val args = mutableListOf(sinceSec.toString())
        appendExclude(selection, args, exclude)
        return runCatching {
            context.contentResolver.query(uri, projection, selection.toString(), args.toTypedArray(), null)?.use { it.count } ?: 0
        }.getOrDefault(0)
    }

    fun folders(context: Context): List<PhotoBackupFolder> {
        if (!hasPhotoAccess(context)) return emptyList()
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        val names = LinkedHashMap<Long, String>()
        val counts = HashMap<Long, Int>()
        val order = "${MediaStore.Images.Media.BUCKET_DISPLAY_NAME} ASC, ${MediaStore.Images.Media._ID} ASC"
        runCatching {
            context.contentResolver.query(uri, projection, null, null, order)?.use { c ->
                while (c.moveToNext()) {
                    val bucketId = c.getLong(0)
                    val raw = c.getString(1)
                    val name = if (raw.isNullOrBlank()) "其他" else raw
                    names.putIfAbsent(bucketId, name)
                    counts[bucketId] = (counts[bucketId] ?: 0) + 1
                }
            }
        }
        return names.map { (id, name) -> PhotoBackupFolder(id.toString(), name, counts[id] ?: 0) }
    }

    private fun queryPage(
        context: Context,
        sinceMs: Long,
        afterDateAdded: Long,
        afterId: Long,
        pageSize: Int,
        exclude: List<String>,
    ): PageResult {
        val sinceSec = maxOf(0L, sinceMs / 1000L)
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_TAKEN,
        )
        val selection = StringBuilder("${MediaStore.Images.Media.DATE_ADDED} >= ?")
        val args = mutableListOf(sinceSec.toString())
        if (afterDateAdded > 0L) {
            val afterSec = maxOf(0L, afterDateAdded / 1000L)
            selection.append(" AND (${MediaStore.Images.Media.DATE_ADDED} > ? OR (${MediaStore.Images.Media.DATE_ADDED} = ? AND ${MediaStore.Images.Media._ID} > ?))")
            args.add(afterSec.toString())
            args.add(afterSec.toString())
            args.add(afterId.toString())
        }
        appendExclude(selection, args, exclude)
        val order = "${MediaStore.Images.Media.DATE_ADDED} ASC, ${MediaStore.Images.Media._ID} ASC"
        val out = mutableListOf<PhotoItem>()
        var hasMore = false
        runCatching {
            context.contentResolver.query(uri, projection, selection.toString(), args.toTypedArray(), order)?.use { c ->
                var read = 0
                while (c.moveToNext() && read < pageSize) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: ""
                    val mime = c.getString(2) ?: "image/jpeg"
                    val size = c.getLong(3)
                    val dateAdded = c.getLong(4) * 1000L
                    val takenAt = runCatching { c.getLong(5) }.getOrDefault(0L)
                    out.add(PhotoItem(id, name, mime, size, dateAdded, takenAt))
                    read++
                }
                hasMore = read >= pageSize
            }
        }
        return PageResult(out, hasMore)
    }

    private fun prepare(context: Context, mediaId: Long): PreparedPhoto {
        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)
        val meta = readMeta(context, uri) ?: throw IllegalStateException("照片已不在相册里")
        if (meta.size > MAX_PHOTO_BYTES) {
            return PreparedPhoto(true, meta.name, meta.mime, meta.takenAt)
        }
        val dir = File(context.cacheDir, CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        val dest = File(dir, "$mediaId-${System.currentTimeMillis()}${extension(meta)}")
        val digest = MessageDigest.getInstance("SHA-256")
        val copied = copyStream(context, uri, dest, digest)
        if (copied <= 0L) {
            runCatching { dest.delete() }
            if (copied < 0L) return PreparedPhoto(true, meta.name, meta.mime, meta.takenAt)
            throw IllegalStateException("读取照片失败")
        }
        return PreparedPhoto(
            tooLarge = false,
            name = meta.name,
            mime = meta.mime,
            takenAt = meta.takenAt,
            checksum = digest.digest().joinToString("") { "%02x".format(it) },
            path = dest.absolutePath,
        )
    }

    private data class Meta(val name: String, val mime: String, val size: Long, val takenAt: Long)

    private fun readMeta(context: Context, uri: Uri): Meta? {
        val projection = arrayOf(
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_TAKEN,
        )
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                var name = c.getString(0) ?: "photo"
                var mime = c.getString(1) ?: ""
                val size = c.getLong(2)
                val takenAt = runCatching { c.getLong(3) }.getOrDefault(0L)
                if (name.isBlank()) name = "photo"
                if (!mime.contains("/")) mime = guessMime(name)
                Meta(name, mime, size, takenAt)
            }
        }.getOrNull()
    }

    private fun guessMime(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot >= 0) {
            val ext = name.substring(dot + 1).lowercase()
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        return "image/jpeg"
    }

    private fun extension(meta: Meta): String {
        val dot = meta.name.lastIndexOf('.')
        if (dot >= 0 && meta.name.length - dot <= 6) {
            return meta.name.substring(dot).replace(Regex("[^A-Za-z0-9.]"), "").ifEmpty { ".jpg" }
        }
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(meta.mime)
        return if (ext == null) ".jpg" else ".$ext"
    }

    /** 流式复制并同步算指纹；超过上限返回 -1（放弃这张，调用方按 tooLarge 跳过） */
    private fun copyStream(context: Context, uri: Uri, dest: File, digest: MessageDigest): Long {
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_PHOTO_BYTES) return -1L
                    digest.update(buf, 0, n)
                    output.write(buf, 0, n)
                }
                output.flush()
            }
        } ?: return 0L
        return total
    }

    // ---- 设备状态 ----

    private fun isCharging(context: Context): Boolean {
        return runCatching {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val prop = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
            if (prop == BatteryManager.BATTERY_STATUS_CHARGING || prop == BatteryManager.BATTERY_STATUS_FULL) return true
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        }.getOrDefault(false)
    }

    private fun isWifi(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }.getOrDefault(false)
    }

    private fun isMetered(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.isActiveNetworkMetered ?: true
        }.getOrDefault(true)
    }
}

private fun JsonObject.boolean(name: String): Boolean? = this[name]?.jsonPrimitive?.booleanOrNull
