package top.ihomy.app.nativeclient.features.album

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.Locale

/** 与 LivePhotoUtil 一致。同批只有静态图会生成照片，短片必须有且仅有一个同名搭档。 */
internal data class AlbumUploadFile(val name: String, val mime: String?) {
    private val normalized = name.replace('\\', '/').substringAfterLast('/').lowercase(Locale.ROOT)
    val key = normalized.let { if (it.lastIndexOf('.') > 0) it.substringBeforeLast('.') else it }
    val video = mime?.startsWith("video/", ignoreCase = true) == true ||
        normalized.substringAfterLast('.', "") in setOf("mov", "mp4", "m4v")
}

internal fun expectedAlbumPhotos(files: List<AlbumUploadFile>): Int {
    val (clips, photos) = files.partition { it.video }
    check(photos.isNotEmpty()) { "请先选择照片，实况短片需要和同名照片一起上传" }
    val names = photos.groupingBy { it.key }.eachCount()
    val seen = mutableSetOf<String>()
    for (clip in clips) {
        check(clip.key in names) { "实况短片缺少同名照片，本次未上传，请重新选择" }
        check(names[clip.key] == 1 && seen.add(clip.key)) { "实况照片有多组同名文件，请分批上传" }
    }
    return photos.size
}

internal fun verifyAlbumUpload(expected: Int, actual: Int) {
    check(expected > 0 && actual == expected) {
        "服务端返回 $actual 张照片，所选照片共 $expected 张，请刷新相册核对后再补传"
    }
}

/** 只持有本批新建的应用缓存副本。任何一个文件读取失败，都在请求前中止整批。 */
internal class AlbumUploadCache(private val directory: File) {
    private val copies = mutableListOf<File>()

    suspend fun stage(index: Int, open: () -> InputStream?): File {
        try {
            val file = File.createTempFile("album_", ".upload", directory)
            copies += file
            val coroutine = currentCoroutineContext()
            val source = open() ?: error("文件不可读")
            source.use { input ->
                file.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutine.ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        check(size > 0) { "文件未返回数据" }
                        output.write(buffer, 0, size)
                    }
                }
            }
            check(file.length() > 0) { "文件为空" }
            return file
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("第 " + (index + 1) + " 个文件读取失败，本次未上传，请重新选择", e)
        }
    }

    suspend fun <T> useCopies(action: suspend AlbumUploadCache.() -> T): T {
        try {
            return action()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                copies.forEach { runCatching { it.delete() } }
                copies.clear()
            }
        }
    }
}
