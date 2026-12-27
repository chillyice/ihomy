package top.ihomy.app.nativeclient.core.design

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// 纸纹、书布、卡纸都是不随主题变化的静态 nodpi 资源，晨暮调色留给绘制层。
// 只缓存最终大小的只读位图。淘汰时仍可能有画面在用，不主动回收。
private data class PaperKey(@DrawableRes val id: Int, val tilePixels: Int)
private val paperBitmaps = object : LruCache<PaperKey, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: PaperKey, value: Bitmap) = value.allocationByteCount
}
private val decodeLock = Mutex()

private fun decodePaper(resources: Resources, key: PaperKey): Bitmap? {
    val raw = BitmapFactory.decodeResource(resources, key.id) ?: return null
    val size = key.tilePixels
    val result = if (size > 0 && (raw.width != size || raw.height != size)) {
        Bitmap.createScaledBitmap(raw, size, size, true)
    } else {
        raw
    }
    result.prepareToDraw()
    return result
}

/** 首帧可以先画主题底色。等同一张纸的并发请求共用一次解码和缩放，不阻塞主线程。 */
@Composable
internal fun rememberPaperBitmap(@DrawableRes id: Int, tilePixels: Int = 0): ImageBitmap? {
    val resources = LocalContext.current.applicationContext.resources
    val request = PaperKey(id, tilePixels)
    return key(request) {
        produceState(initialValue = paperBitmaps.get(request)?.asImageBitmap(), key1 = request) {
            if (value == null) {
                value = withContext(Dispatchers.IO) {
                    decodeLock.withLock {
                        paperBitmaps.get(request) ?: runCatching { decodePaper(resources, request) }.getOrNull()
                            ?.also { paperBitmaps.put(request, it) }
                    }?.asImageBitmap()
                }
            }
        }.value
    }
}
