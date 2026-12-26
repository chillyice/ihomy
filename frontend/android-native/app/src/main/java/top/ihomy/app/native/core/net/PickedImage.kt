package top.ihomy.app.nativeclient.core.net

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.core.models.UploadResult

/** 选图只读一次，重试交给 ApiClient。读取云端相册和清理缓存均不阻塞主线程。 */
internal suspend fun ApiClient.uploadPickedImage(
    context: Context,
    uri: Uri,
    acceptsSession: () -> Boolean,
): String {
    var temporary: File? = null
    try {
        val part = withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri)?.lowercase() ?: "image/jpeg"
            val extension = when (mime) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                "image/heic" -> "heic"
                "image/heif" -> "heif"
                "image/avif" -> "avif"
                "image/bmp" -> "bmp"
                "image/jpeg", "image/jpg" -> "jpg"
                else -> throw IllegalArgumentException("请选择照片文件")
            }
            val file = File.createTempFile("photo_", ".$extension", context.cacheDir)
            temporary = file
            checkNotNull(resolver.openInputStream(uri)).use { input ->
                file.outputStream().use { output -> check(input.copyTo(output) > 0) }
            }
            MultipartBody.Part.createFormData("file", "image.$extension", file.asRequestBody(mime.toMediaTypeOrNull()))
        }
        if (!acceptsSession()) throw CancellationException("会话已切换")
        val response = postMultipart<UploadResult>("/file/upload", listOf(part))
        if (!acceptsSession()) throw CancellationException("会话已切换")
        return response.url.also { check(it.isNotBlank()) }
    } finally {
        withContext(NonCancellable + Dispatchers.IO) { runCatching { temporary?.delete() } }
    }
}
