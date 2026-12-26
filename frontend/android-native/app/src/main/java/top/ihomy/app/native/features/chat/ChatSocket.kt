package top.ihomy.app.nativeclient.features.chat

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class ChatConnectionStatus {
    IDLE,
    CONNECTING,
    OPEN,
    CLOSED,
}

private const val HEARTBEAT_MS = 25_000L
private const val SILENCE_TIMEOUT_MS = 50_000L
private const val BASE_RETRY_MS = 3_000L
private const val MAX_RETRY_MS = 60_000L
private const val CONNECT_TIMEOUT_MS = 10_000L

/** 与 Web `stores/chat.js#buildUrl` 同口径:基于 API 基址推导 ws/wss,access token 走 query */
fun buildChatSocketUrl(apiBase: String, token: String): String {
    val base = apiBase.trim().trimEnd('/')
    val wsBase = when {
        base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
        base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
        base.startsWith("wss://") || base.startsWith("ws://") -> base
        else -> "wss://$base"
    }
    val encoded = URLEncoder.encode(token, "UTF-8")
    return "$wsBase/ws/chat?token=$encoded"
}

/**
 * 聊天 WebSocket:OkHttp 直连,带 token query 鉴权、心跳、断线指数退避重连。
 * 生命周期由调用方(ChatScreen 的 DisposableEffect)控制,dispose 后不再回调。
 * 所有状态在主线程执行(scope 应为主线程调度器),避免 OkHttp 回调线程直接改 Compose 状态。
 */
class ChatSocket(
    private val scope: CoroutineScope,
    private val tokenProvider: suspend () -> String?,
    private val onEnvelope: (String, JsonElement?) -> Unit,
    private val onStatus: (ChatConnectionStatus) -> Unit,
    private val onReconnected: () -> Unit,
) {
    private var status: ChatConnectionStatus = ChatConnectionStatus.IDLE
    private var socket: WebSocket? = null
    private var generation = 0
    private var disposed = false
    private var everOpened = false
    private var retryCount = 0
    private var lastActivityAt = 0L
    private var connectJob: Job? = null
    private var retryJob: Job? = null
    private var heartbeatJob: Job? = null
    private var connectTimeoutJob: Job? = null

    private fun post(block: () -> Unit) {
        scope.launch { block() }
    }

    private fun setStatus(next: ChatConnectionStatus) {
        if (status != next) {
            status = next
            onStatus(next)
        }
    }

    fun connect() {
        if (disposed) return
        if (status == ChatConnectionStatus.OPEN || status == ChatConnectionStatus.CONNECTING) return
        retryCount = 0
        everOpened = false
        startConnection()
    }

    /** 主动立即重连(用于静默超时),重置退避计数 */
    fun reconnectNow() {
        if (disposed) return
        retryCount = 0
        forceReconnect()
    }

    fun sendEnvelope(type: String, data: JsonObject? = null): Boolean {
        if (disposed || status != ChatConnectionStatus.OPEN) return false
        val ws = socket ?: return false
        val payload = buildJsonObject {
            put("type", type)
            if (data != null) put("data", data)
        }.toString()
        return try {
            ws.send(payload)
        } catch (_: Exception) {
            false
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        connectJob?.cancel()
        connectJob = null
        retryJob?.cancel()
        retryJob = null
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        generation += 1
        val ws = socket
        socket = null
        if (ws != null) {
            runCatching { ws.close(1000, "bye") }
        }
        status = ChatConnectionStatus.IDLE
    }

    private fun startConnection() {
        if (disposed) return
        retryJob?.cancel()
        retryJob = null
        connectJob?.cancel()
        connectJob = null
        // 递增 generation,旧 socket 的迟到回调会被丢弃
        dropSocketInternal(1000, "reconnect")
        setStatus(ChatConnectionStatus.CONNECTING)
        val gen = generation
        connectJob = scope.launch {
            val token = try {
                tokenProvider()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (disposed || gen != generation) return@launch
            if (token.isNullOrBlank()) {
                failBeforeOpen(gen)
                return@launch
            }
            openSocket(gen, token)
        }
    }

    private fun failBeforeOpen(gen: Int) {
        if (disposed || gen != generation) return
        dropSocketInternal(1000, "no-token")
        setStatus(ChatConnectionStatus.CLOSED)
        scheduleRetry()
    }

    private fun openSocket(gen: Int, token: String) {
        if (disposed || gen != generation) return
        val request = Request.Builder()
            .url(buildChatSocketUrl(AppConfig.apiBase, token))
            .build()
        val ws = webSocketClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    post {
                        if (disposed || gen != generation || socket !== webSocket) return@post
                        connectTimeoutJob?.cancel()
                        connectTimeoutJob = null
                        retryCount = 0
                        val reconnected = everOpened
                        everOpened = true
                        lastActivityAt = SystemClock.elapsedRealtime()
                        setStatus(ChatConnectionStatus.OPEN)
                        startHeartbeat(gen)
                        if (reconnected) onReconnected()
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    post {
                        if (disposed || gen != generation || socket !== webSocket) return@post
                        handleIncomingText(text)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    post {
                        if (disposed || gen != generation || socket !== webSocket) return@post
                        runCatching { webSocket.close(1000, null) }
                        handleClosed(gen)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    post {
                        if (disposed || gen != generation || socket !== webSocket) return@post
                        handleClosed(gen)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    post {
                        if (disposed || gen != generation || socket !== webSocket) return@post
                        handleClosed(gen)
                    }
                }
            },
        )
        if (disposed || gen != generation) {
            runCatching { ws.cancel() }
            return
        }
        socket = ws
        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch {
            delay(CONNECT_TIMEOUT_MS)
            if (disposed || gen != generation || status != ChatConnectionStatus.CONNECTING) {
                return@launch
            }
            handleClosed(gen)
        }
    }

    private fun handleIncomingText(text: String) {
        val root = try {
            ApiEnvelopeParser.json.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            return
        }
        val type = (root["type"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: return
        // 任何合法下行都算对端活着;pong 之外照常分发
        lastActivityAt = SystemClock.elapsedRealtime()
        if (type == "pong") return
        onEnvelope(type, root["data"])
    }

    private fun handleClosed(gen: Int) {
        if (disposed || gen != generation) return
        dropSocketInternal(1000, "closed")
        setStatus(ChatConnectionStatus.CLOSED)
        scheduleRetry()
    }

    private fun startHeartbeat(gen: Int) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_MS)
                if (disposed || gen != generation || status != ChatConnectionStatus.OPEN) break
                val now = SystemClock.elapsedRealtime()
                if (now - lastActivityAt > SILENCE_TIMEOUT_MS) {
                    forceReconnect()
                    break
                }
                sendEnvelope("ping", null)
            }
        }
    }

    private fun forceReconnect() {
        if (disposed) return
        retryJob?.cancel()
        retryJob = null
        dropSocketInternal(1000, "reconnect")
        setStatus(ChatConnectionStatus.CLOSED)
        startConnection()
    }

    private fun scheduleRetry() {
        if (disposed) return
        retryJob?.cancel()
        val shift = retryCount.coerceAtMost(10)
        val delayMs = minOf(BASE_RETRY_MS * (1L shl shift), MAX_RETRY_MS)
        retryCount += 1
        retryJob = scope.launch {
            delay(delayMs)
            if (disposed) return@launch
            startConnection()
        }
    }

    private fun dropSocketInternal(code: Int, reason: String) {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        generation += 1
        val old = socket
        socket = null
        if (old != null) {
            runCatching { old.close(code, reason) }
        }
    }

    private companion object {
        val webSocketClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}
