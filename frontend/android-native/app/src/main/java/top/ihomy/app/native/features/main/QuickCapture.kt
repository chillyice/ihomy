package top.ihomy.app.nativeclient.features.main

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.models.AlbumItem
import top.ihomy.app.nativeclient.core.models.CreateAlbumRequest
import top.ihomy.app.nativeclient.core.net.ApiError
import java.io.File
import java.util.UUID

const val QUICK_ALBUM_NAME = "随手拍"

/**
 * 对齐 web `utils/quickCapture.js`:找到可写的同名「随手拍」相册(共享来源/只读的不算),
 * 找不到就新建一个。拍摄原片和没有系统相机时的选图共用相册。
 */
internal suspend fun quickAlbumId(env: AppEnvironment): Long {
    val albums = env.api.get<List<AlbumItem>>("/album/list")
    val existing = albums.firstOrNull {
        it.name == QUICK_ALBUM_NAME && !it.readOnly && it.sharedFrom.isNullOrBlank()
    }
    val album = existing ?: env.api.post<AlbumItem, CreateAlbumRequest>(
        "/album",
        CreateAlbumRequest(name = QUICK_ALBUM_NAME, type = "public", visibility = "FAMILY"),
    )
    return album.id
}

suspend fun quickCaptureUpload(context: Context, env: AppEnvironment, uris: List<Uri>): Int {
    if (uris.isEmpty()) return 0
    val albumId = quickAlbumId(env)
    val tempFiles = mutableListOf<File>()
    try {
        val parts = withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val ext = when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val file = File(context.cacheDir, "capture_${UUID.randomUUID()}.$ext")
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                } catch (_: Exception) {
                    // 单张失败跳过
                }
                if (file.exists() && file.length() > 0) {
                    tempFiles.add(file)
                    MultipartBody.Part.createFormData(
                        "files",
                        "photo.$ext",
                        file.asRequestBody(mime.toMediaTypeOrNull()),
                    )
                } else {
                    file.delete()
                    null
                }
            }
        }
        if (parts.isEmpty()) throw ApiError.Business(0, "没有读取到可上传的图片")
        env.api.postMultipart<Unit>("/album/$albumId/photos", parts)
        return parts.size
    } finally {
        withContext(Dispatchers.IO) { tempFiles.forEach { runCatching { it.delete() } } }
    }
}
