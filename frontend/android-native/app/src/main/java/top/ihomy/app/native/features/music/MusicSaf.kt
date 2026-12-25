package top.ihomy.app.nativeclient.features.music

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/** SAF 文件夹扫描结果:根文件夹名(作为默认专辑名)+ 递归收集到的音频文档 Uri */
internal data class MusicSafFolder(
    val name: String,
    val audioUris: List<Uri>,
)

private val SAF_AUDIO_EXTENSIONS = listOf(
    "mp3", "flac", "wav", "m4a", "aac", "ogg", "oga", "opus", "wma", "ape", "aiff", "aif", "mka", "mp4",
)

/**
 * 对齐 Web `input[webkitdirectory]` 的文件夹导入:
 * 选择文件夹后递归遍历所有子目录,收集音频文件;
 * 专辑默认名取所选根文件夹名(Web 取 webkitRelativePath.split('/')[0])。
 * 仅用 framework DocumentsContract,不引入 androidx.documentfile。
 */
internal fun scanSafAudioFolder(context: Context, treeUri: Uri): MusicSafFolder {
    val resolver = context.contentResolver
    val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        ?: return MusicSafFolder("", emptyList())
    val rootName = queryDocumentName(resolver, treeUri, rootDocId)
        ?: rootDocId.substringAfterLast('/').substringAfterLast(':').takeIf { it.isNotBlank() }
        ?: ""
    val found = mutableListOf<Uri>()
    collectAudioDocuments(resolver, treeUri, rootDocId, found, 0)
    return MusicSafFolder(rootName, found)
}

private fun collectAudioDocuments(
    resolver: ContentResolver,
    treeUri: Uri,
    dirDocId: String,
    out: MutableList<Uri>,
    depth: Int,
) {
    if (depth > 32) return
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    try {
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            if (idIndex < 0) return
            while (cursor.moveToNext()) {
                val docId = cursor.getString(idIndex) ?: continue
                val name = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty() else ""
                val mime = if (mimeIndex >= 0) cursor.getString(mimeIndex) else null
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    collectAudioDocuments(resolver, treeUri, docId, out, depth + 1)
                } else if (isSafAudioDocument(name, mime)) {
                    out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))
                }
            }
        }
    } catch (_: Exception) {
        // 单个目录读取失败时跳过,继续其余目录
    }
}

private fun queryDocumentName(resolver: ContentResolver, treeUri: Uri, docId: String): String? {
    return try {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        resolver.query(
            docUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
            } else {
                null
            }
        }
    } catch (_: Exception) {
        null
    }
}

private fun isSafAudioDocument(name: String, mime: String?): Boolean {
    if (!mime.isNullOrBlank()) {
        if (mime.startsWith("audio/", ignoreCase = true)) return true
        // 部分文档提供方对音频返回 octet-stream,回退看扩展名
        if (!mime.equals("application/octet-stream", ignoreCase = true)) return false
    }
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext.isNotEmpty() && ext in SAF_AUDIO_EXTENSIONS
}
