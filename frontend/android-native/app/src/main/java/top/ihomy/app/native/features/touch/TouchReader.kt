package top.ihomy.app.nativeclient.features.touch

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.TagLostException
import android.nfc.tech.Ndef
import android.os.Handler
import android.os.Looper
import android.print.PrintManager
import android.webkit.WebView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import org.json.JSONObject
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** One foreground operation per hosted page. Tag I/O runs on the reader callback thread. */
class TouchReader {
    private val main = Handler(Looper.getMainLooper())
    private var release: (() -> Unit)? = null

    fun cancel() { release?.invoke() }

    private tailrec fun activity(ctx: Context): Activity? = when (ctx) {
        is Activity -> ctx
        is ContextWrapper -> activity(ctx.baseContext)
        else -> null
    }

    fun request(
        view: WebView, origin: String, request: JSONObject,
        valid: () -> Boolean, reply: (String) -> Unit,
    ) {
        fun respond(status: String, code: String? = null) {
            val result = JSONObject().put("id", request.optLong("id")).put("status", status)
            if (code != null) result.put("code", code)
            runCatching { reply(result.toString()) }
        }
        val host = activity(view.context) ?: return respond("unsupported")
        val life = (host as? LifecycleOwner)?.lifecycle ?: return respond("unsupported")
        val action = request.optString("action")
        if (action == "touchCancel") {
            cancel()
            return respond("ok")
        }
        fun active() = valid() && !host.isFinishing && !host.isDestroyed && life.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (!active()) return respond("cancelled")
        val link = TouchLink.url(origin, request.optString("code"))
        if (action == "touchShare" || action == "touchPrint") {
            if (link == null) return respond("invalid")
            val ok = runCatching {
                if (action == "touchPrint") {
                    host.getSystemService(PrintManager::class.java).print("ihomy", view.createPrintDocumentAdapter("ihomy"), null)
                } else {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                    host.startActivity(Intent.createChooser(send, null))
                }
            }.isSuccess
            return respond(if (ok) "ok" else "failed")
        }
        val adapter = runCatching { NfcAdapter.getDefaultAdapter(host) }.getOrNull() ?: return respond("unsupported")
        if (!adapter.isEnabled) return respond("off")
        if (action == "touchAvailable") return respond("ok")
        if (action != "touchRead" && (action != "touchWrite" || link == null)) return respond("invalid")
        if (release != null) return respond("busy")
        val taken = AtomicBoolean(false)
        val closed = AtomicBoolean(false)
        lateinit var observer: LifecycleEventObserver
        lateinit var timeout: Runnable
        fun finish(status: String, code: String? = null) {
            if (!closed.compareAndSet(false, true)) return
            release = null
            main.removeCallbacks(timeout)
            life.removeObserver(observer)
            runCatching { adapter.disableReaderMode(host) }
            respond(status, code)
        }
        timeout = Runnable { finish("timeout") }
        release = { finish("cancelled") }
        observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) cancel() }
        life.addObserver(observer)
        main.postDelayed(timeout, 55000)
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
        runCatching {
            adapter.enableReaderMode(host, { tag ->
                if (!closed.get() && taken.compareAndSet(false, true)) {
                    val result = try {
                        exchange(tag, origin, if (action == "touchWrite") link else null, request.optBoolean("overwrite")) {
                            val check = FutureTask { !closed.get() && active() }
                            main.post(check)
                            check.get(3, TimeUnit.SECONDS) && !closed.get()
                        }
                    } catch (_: TagLostException) {
                        "removed" to null
                    } catch (_: Exception) {
                        "failed" to null
                    }
                    main.post {
                        if (active()) finish(result.first, result.second) else finish("cancelled")
                    }
                }
            }, flags, null)
        }.onFailure { finish("failed") }
    }

    private fun exchange(
        tag: Tag, origin: String, link: String?, overwrite: Boolean, active: () -> Boolean,
    ): Pair<String, String?> {
        val ndef = Ndef.get(tag) ?: return "format" to null
        ndef.use {
            it.connect()
            val old = it.ndefMessage
            if (link == null) {
                val url = old?.records?.singleOrNull()?.toUri()?.toString() ?: return "invalid" to null
                val code = TouchLink.code(url, origin) ?: return "invalid" to null
                return "ok" to code
            }
            val message = NdefMessage(arrayOf(NdefRecord.createUri(link)))
            val occupied = old?.records?.any { record -> record.tnf != NdefRecord.TNF_EMPTY } == true
            TouchLink.writeBlock(it.isWritable, it.maxSize, message.toByteArray().size, occupied, overwrite)?.let { reason ->
                return reason to null
            }
            if (!active()) return "cancelled" to null
            it.writeNdefMessage(message)
            val actual = it.ndefMessage?.records?.singleOrNull()?.toUri()?.toString()
            return (if (actual == link) "ok" else "verify") to null
        }
    }
}
