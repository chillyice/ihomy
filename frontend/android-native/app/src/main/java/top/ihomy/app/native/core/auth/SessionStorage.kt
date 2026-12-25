package top.ihomy.app.nativeclient.core.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** 会话快照持久化:整条 JSON 原子覆盖,令牌不落明文 */
interface SessionStorage {
    fun read(): String?
    fun write(value: String)
    fun clear()
}

class InMemorySessionStorage(initial: String? = null) : SessionStorage {
    private var value: String? = initial

    override fun read(): String? = value

    override fun write(value: String) {
        this.value = value
    }

    override fun clear() {
        value = null
    }
}

/**
 * Android Keystore 加密存储(EncryptedSharedPreferences, AES256_GCM)。
 * Keystore 不可用(极少数设备恢复后损坏)时降级为本次进程内存保存,不写明文偏好。
 */
class KeystoreSessionStorage(private val context: Context) : SessionStorage {
    private val prefs: SharedPreferences? by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (e: Exception) {
            Log.w(TAG, "创建加密会话存储失败，本次会话仅保存在内存", e)
            null
        }
    }
    private var memoryFallback: String? = null

    override fun read(): String? {
        val p = prefs ?: return memoryFallback
        return try {
            p.getString(KEY_SESSION, null)
        } catch (_: Exception) {
            null
        }
    }

    override fun write(value: String) {
        val p = prefs
        if (p == null) {
            memoryFallback = value
            return
        }
        p.edit().putString(KEY_SESSION, value).commit()
    }

    override fun clear() {
        memoryFallback = null
        val p = prefs ?: return
        p.edit().remove(KEY_SESSION).commit()
    }

    companion object {
        private const val TAG = "SessionStorage"
        private const val FILE_NAME = "ihomy_session"
        private const val KEY_SESSION = "session"
    }
}
