package top.ihomy.app.nativeclient.features.tools

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.EpSegmented
import top.ihomy.app.nativeclient.core.design.ToolbarLeft
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val FILE_TOOL_MAX_PACK_BYTES = 200L * 1024 * 1024

private data class FileToolPick(
    val uri: Uri,
    val name: String,
    val size: Long,
)

private data class FileToolInfo(
    val name: String,
    val mime: String,
)

private data class FileToolInspect(
    val headHex: String,
    val detected: FileToolInfo?,
    val sha256: String,
)

private data class FileToolEntry(
    val name: String,
    val data: ByteArray,
    val size: Long,
)

private data class FileToolPacked(
    val file: File,
    val size: Long,
    val count: Int,
)

/* ---------------- magic bytes 类型识别(1:1 对齐 fileTool.js) ---------------- */

private data class FileToolSig(
    val offset: Int,
    val bytes: IntArray,
)

private data class FileToolType(
    val mime: String,
    val name: String,
    val signatures: List<FileToolSig>,
    val compound: Boolean = false,
)

private fun fileToolSig(hex: String, offset: Int = 0): FileToolSig {
    val clean = hex.filterNot { it.isWhitespace() }
    val values = IntArray(clean.length / 2) { index ->
        clean.substring(index * 2, index * 2 + 2).toInt(16)
    }
    return FileToolSig(offset, values)
}

private fun fileToolAscii(text: String, offset: Int = 0): FileToolSig =
    FileToolSig(offset, IntArray(text.length) { text[it].code })

private val FILE_TOOL_TYPES: List<FileToolType> = listOf(
    FileToolType("image/png", "PNG 图片", listOf(fileToolSig("89504e470d0a1a0a"))),
    FileToolType("image/jpeg", "JPEG 图片", listOf(fileToolSig("ffd8ff"))),
    FileToolType("image/gif", "GIF 图片", listOf(fileToolSig("47494638"))),
    FileToolType(
        "image/webp",
        "WebP 图片",
        listOf(fileToolAscii("RIFF", 0), fileToolAscii("WEBP", 8)),
        compound = true,
    ),
    FileToolType("image/bmp", "BMP 图片", listOf(fileToolSig("424d"))),
    FileToolType("image/tiff", "TIFF 图片", listOf(fileToolSig("49492a00"), fileToolSig("4d4d002a"))),
    FileToolType("image/x-icon", "ICO 图标", listOf(fileToolSig("00000100"))),
    FileToolType("application/pdf", "PDF 文档", listOf(fileToolSig("25504446"))),
    FileToolType("application/zip", "ZIP 压缩包", listOf(fileToolSig("504b0304"), fileToolSig("504b0506"))),
    FileToolType("application/gzip", "GZIP 压缩包", listOf(fileToolSig("1f8b"))),
    FileToolType("application/vnd.rar", "RAR 压缩包", listOf(fileToolSig("526172211a07"))),
    FileToolType("application/x-7z-compressed", "7-Zip 压缩包", listOf(fileToolSig("377abcaf271c"))),
    FileToolType("audio/mpeg", "MP3 音频", listOf(fileToolSig("494433"), fileToolSig("fffb"), fileToolSig("fff3"))),
    FileToolType("audio/flac", "FLAC 音频", listOf(fileToolSig("664c6143"))),
    FileToolType("audio/ogg", "OGG 音频", listOf(fileToolSig("4f676753"))),
    FileToolType(
        "audio/wav",
        "WAV 音频",
        listOf(fileToolAscii("RIFF", 0), fileToolAscii("WAVE", 8)),
        compound = true,
    ),
    FileToolType("video/mp4", "MP4 视频", listOf(fileToolAscii("ftyp", 4))),
    FileToolType("video/x-matroska", "Matroska 视频", listOf(fileToolSig("1a45dfa3"))),
    FileToolType(
        "video/x-msvideo",
        "AVI 视频",
        listOf(fileToolAscii("RIFF", 0), fileToolAscii("AVI ", 8)),
        compound = true,
    ),
    FileToolType("application/x-elf", "ELF 可执行文件", listOf(fileToolSig("7f454c46"))),
    FileToolType(
        "application/vnd.microsoft.portable-executable",
        "Windows 可执行文件",
        listOf(fileToolSig("4d5a")),
    ),
    FileToolType("application/vnd.sqlite3", "SQLite 数据库", listOf(fileToolAscii("SQLite format 3\u0000"))),
    FileToolType("font/ttf", "TrueType 字体", listOf(fileToolSig("00010000"))),
    FileToolType("font/otf", "OpenType 字体", listOf(fileToolAscii("OTTO"))),
    FileToolType("font/woff", "WOFF 字体", listOf(fileToolAscii("wOFF"))),
    FileToolType("font/woff2", "WOFF2 字体", listOf(fileToolAscii("wOF2"))),
    FileToolType("image/vnd.adobe.photoshop", "Photoshop 文档", listOf(fileToolAscii("8BPS"))),
    FileToolType("application/wasm", "WebAssembly 模块", listOf(fileToolSig("0061736d"))),
    FileToolType("audio/midi", "MIDI 音频", listOf(fileToolAscii("MThd"))),
    FileToolType("video/x-flv", "FLV 视频", listOf(fileToolAscii("FLV"))),
)

private data class FileToolTextType(
    val mime: String,
    val name: String,
    val matches: (String) -> Boolean,
)

private val FILE_TOOL_TEXT_TYPES: List<FileToolTextType> = listOf(
    FileToolTextType("image/svg+xml", "SVG 图片") { head ->
        Regex("<svg[\\s>]", RegexOption.IGNORE_CASE).containsMatchIn(head)
    },
    FileToolTextType("text/html", "HTML 文档") { head ->
        Regex("<!doctype html|<html[\\s>]", RegexOption.IGNORE_CASE).containsMatchIn(head)
    },
    FileToolTextType("application/xml", "XML 文档") { head ->
        Regex("^\\s*<\\?xml", RegexOption.IGNORE_CASE).containsMatchIn(head)
    },
    FileToolTextType("application/json", "JSON 文本") { head ->
        Regex("^\\s*[{\\[]\\s\\S]*[}\\]]\\s*$").containsMatchIn(head)
    },
)

private fun fileToolStartsWith(data: ByteArray, signature: FileToolSig): Boolean {
    if (signature.offset < 0) return false
    for (index in signature.bytes.indices) {
        val pos = signature.offset + index
        if (pos >= data.size) return false
        if ((data[pos].toInt() and 0xFF) != signature.bytes[index]) return false
    }
    return true
}

private fun fileToolDetect(data: ByteArray): FileToolInfo? {
    if (data.isEmpty()) return null
    for (type in FILE_TOOL_TYPES) {
        val hit = if (type.compound) {
            type.signatures.all { fileToolStartsWith(data, it) }
        } else {
            type.signatures.any { fileToolStartsWith(data, it) }
        }
        if (hit) return FileToolInfo(type.name, type.mime)
    }
    val head = String(data.copyOf(minOf(512, data.size)), Charsets.UTF_8)
    for (type in FILE_TOOL_TEXT_TYPES) {
        if (type.matches(head)) return FileToolInfo(type.name, type.mime)
    }
    return null
}

/* ---------------- ZIP 命名去重(1:1 对齐 uniqueName / planZipNames) ---------------- */

private fun fileToolUniqueName(input: String, used: MutableSet<String>): String {
    val raw = input.ifEmpty { "file" }
    if (used.add(raw.lowercase(Locale.ROOT))) return raw
    val dot = raw.lastIndexOf('.')
    val base = if (dot > 0) raw.substring(0, dot) else raw
    val ext = if (dot > 0) raw.substring(dot) else ""
    var index = 1
    while (true) {
        val candidate = "$base($index)$ext"
        if (used.add(candidate.lowercase(Locale.ROOT))) return candidate
        index += 1
    }
}

private fun fileToolPlanZipNames(names: List<String>): List<String> {
    val used = HashSet<String>()
    return names.map { fileToolUniqueName(it, used) }
}

/* ---------------- 文件读取 / 检测 / ZIP ---------------- */

private fun fileToolHex(bytes: ByteArray): String {
    val digits = "0123456789abcdef"
    val builder = StringBuilder(bytes.size * 2)
    for (byte in bytes) {
        val value = byte.toInt() and 0xFF
        builder.append(digits[value ushr 4])
        builder.append(digits[value and 0x0F])
    }
    return builder.toString()
}

private fun fileToolInspect(context: Context, uri: Uri): FileToolInspect {
    val digest = MessageDigest.getInstance("SHA-256")
    val head = ByteArray(64)
    var headLength = 0
    val buffer = ByteArray(8192)
    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("无法打开文件")
    input.use { stream ->
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            if (read > 0) {
                digest.update(buffer, 0, read)
                if (headLength < head.size) {
                    val copy = minOf(read, head.size - headLength)
                    System.arraycopy(buffer, 0, head, headLength, copy)
                    headLength += copy
                }
            }
        }
    }
    val headBytes = head.copyOf(headLength)
    val headHex = headBytes.joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    val detected = if (headBytes.isEmpty()) null else fileToolDetect(headBytes)
    return FileToolInspect(headHex, detected, fileToolHex(digest.digest()))
}

private fun fileToolWriteZip(
    context: Context,
    picks: List<FileToolPick>,
    names: List<String>,
    outFile: File,
) {
    ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
        for (index in picks.indices) {
            val entry = ZipEntry(names[index])
            zip.putNextEntry(entry)
            val input = context.contentResolver.openInputStream(picks[index].uri)
                ?: throw IOException("无法打开文件")
            input.use { stream -> stream.copyTo(zip) }
            zip.closeEntry()
        }
    }
}

private fun fileToolUnzip(context: Context, uri: Uri): List<FileToolEntry>? {
    val raw = context.contentResolver.openInputStream(uri) ?: throw IOException("无法打开文件")
    BufferedInputStream(raw).use { buffered ->
        buffered.mark(4)
        val sig = ByteArray(4)
        var count = 0
        while (count < 4) {
            val read = buffered.read(sig, count, 4 - count)
            if (read < 0) break
            count += read
        }
        buffered.reset()
        if (count < 4) return null
        val b0 = sig[0].toInt() and 0xFF
        val b1 = sig[1].toInt() and 0xFF
        val b2 = sig[2].toInt() and 0xFF
        val b3 = sig[3].toInt() and 0xFF
        val isLocal = b0 == 0x50 && b1 == 0x4B && b2 == 0x03 && b3 == 0x04
        val isEmpty = b0 == 0x50 && b1 == 0x4B && b2 == 0x05 && b3 == 0x06
        if (!isLocal && !isEmpty) return null
        val entries = ArrayList<FileToolEntry>()
        ZipInputStream(buffered).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name ?: ""
                if (!entry.isDirectory && name.isNotEmpty() && !name.endsWith("/")) {
                    val data = zip.readBytes()
                    entries.add(FileToolEntry(name, data, data.size.toLong()))
                }
                zip.closeEntry()
            }
        }
        return entries
    }
}

private fun fileToolSaveFile(context: Context, file: File, fileName: String, mime: String): Boolean {
    if (fileName.isBlank()) return false
    val safeName = fileName.replace('/', '_').replace('\\', '_')
    return try {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ihomy")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        val ok = try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
                out.flush()
                true
            } ?: false
        } catch (_: Exception) {
            false
        }
        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
        true
    } catch (_: Exception) {
        false
    }
}

/**
 * 文件工具原生页:类型识别(文件头 / magic / SHA-256)、ZIP 打包与解压。
 * 对齐 Web `FileTool.vue`,文件读写走 SAF,下载写入系统「下载/ihomy」。
 */
@Composable
fun FileToolScreen(
    onBack: () -> Unit,
    onOpenWeb: ((String, String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf("detect") }
    var files by remember { mutableStateOf<List<FileToolPick>>(emptyList()) }
    var detected by remember { mutableStateOf<FileToolInfo?>(null) }
    var head by remember { mutableStateOf("") }
    var sha256 by remember { mutableStateOf("") }
    var zipName by remember { mutableStateOf("archive") }
    var packed by remember { mutableStateOf<FileToolPacked?>(null) }
    var entries by remember { mutableStateOf<List<FileToolEntry>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun clearAll() {
        packed?.let { old -> runCatching { old.file.delete() } }
        files = emptyList()
        detected = null
        head = ""
        sha256 = ""
        packed = null
        entries = emptyList()
        error = ""
    }

    fun inspect(uri: Uri) {
        scope.launch {
            busy = true
            error = ""
            try {
                val result = withContext(Dispatchers.IO) { fileToolInspect(context, uri) }
                head = result.headHex
                detected = result.detected
                sha256 = result.sha256
            } catch (_: Throwable) {
                error = "文件读取失败"
            } finally {
                busy = false
            }
        }
    }

    fun unpack(uri: Uri) {
        scope.launch {
            busy = true
            error = ""
            try {
                val list = withContext(Dispatchers.IO) { fileToolUnzip(context, uri) }
                if (list == null) {
                    error = "解压失败，可能不是有效的 ZIP"
                } else {
                    entries = list
                }
            } catch (_: Throwable) {
                error = "解压失败，可能不是有效的 ZIP"
            } finally {
                busy = false
            }
        }
    }

    fun pack() {
        scope.launch {
            busy = true
            error = ""
            packed?.let { old -> runCatching { old.file.delete() } }
            packed = null
            try {
                val snapshot = files
                val total = snapshot.sumOf { it.size }
                if (total > FILE_TOOL_MAX_PACK_BYTES) {
                    error = "文件合计超过 ${toolFileSize(FILE_TOOL_MAX_PACK_BYTES)}，请分批打包"
                    return@launch
                }
                val names = fileToolPlanZipNames(snapshot.map { it.name })
                packed = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "file-tool").apply { mkdirs() }
                    val out = File(dir, "archive-${System.currentTimeMillis()}.zip")
                    try {
                        fileToolWriteZip(context, snapshot, names, out)
                        FileToolPacked(out, out.length(), names.size)
                    } catch (t: Throwable) {
                        runCatching { out.delete() }
                        throw t
                    }
                }
            } catch (_: Throwable) {
                error = "打包失败，请检查文件"
            } finally {
                busy = false
            }
        }
    }

    fun onPicked(uris: List<Uri>) {
        val targetMode = mode
        scope.launch {
            clearAll()
            if (uris.isEmpty()) return@launch
            val selected = if (targetMode == "pack") uris else uris.take(1)
            val picked = withContext(Dispatchers.IO) {
                selected.map { uri ->
                    FileToolPick(
                        uri = uri,
                        name = toolUriName(context, uri),
                        size = toolUriSize(context, uri),
                    )
                }
            }
            files = picked
            when (targetMode) {
                "detect" -> picked.firstOrNull()?.let { inspect(it.uri) }
                "unpack" -> picked.firstOrNull()?.let { unpack(it.uri) }
            }
        }
    }

    fun changeMode(next: String) {
        if (next == mode) return
        val current = files
        mode = next
        clearAll()
        if (current.isEmpty()) return
        val kept = if (next == "pack") current else current.take(1)
        files = kept
        when (next) {
            "detect" -> kept.firstOrNull()?.let { inspect(it.uri) }
            "unpack" -> kept.firstOrNull()?.let { unpack(it.uri) }
        }
    }

    val detectPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        onPicked(if (uri != null) listOf(uri) else emptyList())
    }
    val packPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        onPicked(uris)
    }
    val unpackPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        onPicked(if (uri != null) listOf(uri) else emptyList())
    }

    val latestPacked = rememberUpdatedState(packed)
    DisposableEffect(Unit) {
        onDispose {
            latestPacked.value?.let { old -> runCatching { old.file.delete() } }
        }
    }

    val previewNames = remember(files) { fileToolPlanZipNames(files.map { it.name }) }
    val hasInput = if (mode == "pack") files.isNotEmpty() else files.isNotEmpty() || detected != null
    val fileLabel = when {
        files.isEmpty() -> if (mode == "pack") "选择多个文件" else "选择文件"
        files.size == 1 -> files[0].name
        else -> "已选 ${files.size} 个文件"
    }
    val metaText = when (mode) {
        "pack" -> "合计 ${toolFileSize(files.sumOf { it.size })}"
        "unpack" -> if (entries.isNotEmpty()) "${entries.size} 个文件" else ""
        else -> files.firstOrNull()?.let { toolFileSize(it.size) } ?: ""
    }
    val privacyText = "文件不会上传，打包与解压都在浏览器内完成。"

    fun downloadPacked() {
        val current = packed ?: return
        val base = if (zipName.isEmpty()) "archive" else zipName
        val ok = fileToolSaveFile(context, current.file, "$base.zip", "application/zip")
        showToolToast(context, if (ok) "已开始下载" else "下载失败")
    }

    fun downloadEntry(entry: FileToolEntry) {
        val base = entry.name.substringAfterLast('/')
        val ok = saveToolBytes(context, entry.data, base, "application/octet-stream")
        showToolToast(context, if (ok) "已开始下载" else "下载失败")
    }

    EpScaffold(
        title = "文件工具",
        subtitle = "类型识别 / ZIP 打包与解压",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools/file",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            WebToolbar {
                ToolbarLeft {
                    EpSegmented(
                        toolbar = true,
                        options = listOf(
                            "detect" to "类型识别",
                            "pack" to "ZIP 打包",
                            "unpack" to "ZIP 解压",
                        ),
                        selected = mode,
                        onSelect = { changeMode(it) },
                    )
                    if (metaText.isNotEmpty()) {
                        Text(
                            text = metaText,
                            color = palette.text2,
                            fontSize = 12.sp,
                        )
                    }
                }
                ToolbarRight {
                    EpButton(
                        text = "清空",
                        onClick = { clearAll() },
                        small = true,
                        enabled = hasInput,
                    )
                }
            }

            val leftCard: @Composable () -> Unit = {
                EpCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ToolDropZone(
                            title = fileLabel,
                            sub = "文件只在本机处理，单次上限 ${toolFileSize(FILE_TOOL_MAX_PACK_BYTES)}",
                            icon = {
                                ToolGlyphIcon(ToolGlyph.Upload, palette.text2, size = 32.dp, strokeWidth = 1.5f)
                            },
                            onClick = {
                                if (!busy) {
                                    when (mode) {
                                        "pack" -> packPicker.launch("*/*")
                                        "unpack" -> unpackPicker.launch("application/zip")
                                        else -> detectPicker.launch("*/*")
                                    }
                                }
                            },
                            minHeight = 120,
                        )

                        when (mode) {
                            "detect" -> {
                                if (head.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SectionLabel("文件头(前 64 字节)")
                                        Text(
                                            text = head,
                                            color = palette.text,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            lineHeight = 20.sp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(palette.bg2)
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                        )
                                        val info = detected
                                        if (info != null) {
                                            Row(
                                                verticalAlignment = Alignment.Bottom,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Text(
                                                    text = info.name,
                                                    color = palette.text,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = info.mime,
                                                    color = palette.text2,
                                                    fontSize = 12.sp,
                                                )
                                            }
                                        } else {
                                            ToolEmptyHint("无法从文件头识别类型，可能是纯文本或专有格式")
                                        }
                                        if (sha256.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Text(
                                                    text = "SHA-256",
                                                    color = palette.text2,
                                                    fontSize = 12.sp,
                                                    modifier = Modifier.padding(top = 1.dp),
                                                )
                                                Text(
                                                    text = sha256,
                                                    color = palette.text,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.5.sp,
                                                    lineHeight = 17.sp,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            "pack" -> {
                                if (files.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
                                    ) {
                                        previewNames.forEachIndexed { index, name ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(if (index % 2 == 0) palette.bg2 else Color.Transparent)
                                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Text(
                                                    text = name,
                                                    color = palette.text,
                                                    fontSize = 12.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = toolFileSize(files.getOrNull(index)?.size ?: 0L),
                                                    color = palette.text2,
                                                    fontSize = 12.sp,
                                                )
                                            }
                                        }
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "压缩包名称",
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                    )
                                    EpInput(
                                        value = zipName,
                                        onValueChange = { zipName = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        placeholder = "archive",
                                        minHeight = 34.dp,
                                    )
                                }
                                EpButton(
                                    text = "打包并下载",
                                    onClick = { pack() },
                                    kind = EpButtonKind.Primary,
                                    small = true,
                                    enabled = files.isNotEmpty(),
                                    loading = busy,
                                )
                            }

                            else -> {
                                if (entries.isEmpty()) {
                                    ToolEmptyHint("选择 ZIP 后自动列出其中的文件")
                                }
                            }
                        }

                        Text(
                            text = privacyText,
                            color = palette.text2,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }

            val rightCard: @Composable () -> Unit = {
                EpCard(
                    modifier = Modifier.fillMaxWidth(),
                    padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    radius = 12.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel(if (mode == "unpack") "压缩包内容" else "结果")

                        if (error.isNotEmpty()) {
                            ToolErrorBox(error)
                        } else if (mode == "unpack") {
                            if (entries.isEmpty()) {
                                ToolEmptyHint("压缩包里没有可下载的文件")
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
                                ) {
                                    entries.forEachIndexed { index, entry ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(if (index % 2 == 0) palette.bg2 else Color.Transparent)
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Text(
                                                text = entry.name,
                                                color = palette.text,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = toolFileSize(entry.size),
                                                color = palette.text2,
                                                fontSize = 12.sp,
                                            )
                                            EpButton(
                                                text = "下载",
                                                onClick = { downloadEntry(entry) },
                                                kind = EpButtonKind.Text,
                                                small = true,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            val current = packed
                            if (current == null) {
                                ToolEmptyHint("打包后这里显示结果")
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "${if (zipName.isEmpty()) "archive" else zipName}.zip",
                                        color = palette.text,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Text(
                                        text = "${current.count} 个文件 · ${toolFileSize(current.size)}",
                                        color = palette.text2,
                                        fontSize = 12.sp,
                                    )
                                }
                                EpButton(
                                    text = "下载",
                                    onClick = { downloadPacked() },
                                    small = true,
                                )
                            }
                        }
                    }
                }
            }

            if (isTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(5f)) { leftCard() }
                    Column(modifier = Modifier.weight(4f)) { rightCard() }
                }
            } else {
                leftCard()
                rightCard()
            }
        }
    }
}
