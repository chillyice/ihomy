package top.ihomy.app.nativeclient.features.library

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.text.Html
import android.webkit.WebResourceResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.roundToInt

// Reserved host for the offline EPUB reader. All requests to this host are answered
// from the extracted EPUB directory by [EpubAssetServer], never from the network.
internal const val EPUB_READER_HOST = "epub.local"
internal const val EPUB_READER_ENTRY = "__reader.html"

internal data class EpubChapter(
    val index: Int,
    val archivePath: String,
    val servePath: String,
    val textLength: Int,
)

internal data class EpubTocEntry(
    val label: String,
    val chapterIndex: Int,
    val fragment: String = "",
    val depth: Int = 0,
)

internal data class EpubLegacyPage(
    val chapterIndex: Int,
    val charOffset: Int,
)

internal data class EpubBookInfo(
    val rootDir: File,
    val chapters: List<EpubChapter>,
    val toc: List<EpubTocEntry>,
    val totalChars: Int,
    val legacyPages: List<EpubLegacyPage>,
)

internal data class EpubLocation(
    val chapterIndex: Int,
    val charOffset: Int,
)

internal data class EpubReaderColors(
    val background: String,
    val text: String,
    val link: String,
)

internal data class EpubBridgeMessage(
    val type: String,
    val userNavigation: Boolean = false,
    val chapter: Int = 0,
    val page: Int = 0,
    val pageCount: Int = 1,
    val charOffset: Int = 0,
    val fraction: Float = 0f,
    val progress: Int = 0,
    val cfi: String = "",
    val url: String = "",
)

/**
 * 下载受保护的图书文件到缓存目录。复用带 Bearer 的 imageOkHttpClient,
 * 让 Nginx 放行的 /files 请求也能读取登录态文件。
 */
internal suspend fun downloadLibraryFile(
    cacheDir: File,
    env: AppEnvironment,
    url: String,
    key: String,
): File = withContext(Dispatchers.IO) {
    val fullUrl = AppConfig.fileUrl(url) ?: throw IllegalStateException("invalid file url")
    val safeKey = key.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "library_book" }
    val dir = File(cacheDir, "library_reader").apply { mkdirs() }
    val target = File(dir, safeKey)
    if (target.exists() && target.length() > 0L) return@withContext target
    val request = Request.Builder().url(fullUrl).build()
    env.imageOkHttpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
        val body = response.body ?: throw IllegalStateException("empty body")
        val temp = File(dir, "$safeKey.tmp")
        body.byteStream().use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }
    target
}

/**
 * 把图书保存到系统“下载”目录。minSdk 29 下通过 MediaStore.Downloads 写入,无需存储权限,
 * 也不需要 FileProvider。替代 Web 的 `<a download>`。
 */
internal suspend fun saveLibraryFileToDownloads(
    context: Context,
    cacheDir: File,
    env: AppEnvironment,
    url: String,
    title: String,
    format: String?,
): String = withContext(Dispatchers.IO) {
    val ext = resolveBookExtension(url, format)
    val rawTitle = title.trim().replace(Regex("""[\\/:*?"<>|\r\n]"""), "_").trim('.')
    val base = rawTitle.ifBlank { "book" }
    val filename = if (base.endsWith(".$ext", ignoreCase = true)) base else "$base.$ext"
    val cacheKey = "save_${url.hashCode()}_${url.length}.$ext"
    val file = downloadLibraryFile(cacheDir, env, url, cacheKey)
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, filename)
        put(MediaStore.Downloads.MIME_TYPE, bookMimeType(ext))
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ihomy")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("无法创建下载文件")
    try {
        val output = resolver.openOutputStream(uri) ?: throw IllegalStateException("无法写入下载文件")
        output.use { out ->
            FileInputStream(file).use { input -> input.copyTo(out) }
        }
        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
    }
    filename
}

private fun resolveBookExtension(url: String, format: String?): String {
    val fromFormat = when (format?.uppercase(Locale.ROOT)) {
        "EPUB" -> "epub"
        "PDF" -> "pdf"
        "TXT" -> "txt"
        "MOBI" -> "mobi"
        else -> null
    }
    if (fromFormat != null) return fromFormat
    val fromUrl = url.substringBefore('?').substringBefore('#')
        .substringAfterLast('.', "")
        .lowercase(Locale.ROOT)
    return fromUrl.takeIf { it in setOf("epub", "pdf", "txt", "mobi") } ?: "bin"
}

private fun bookMimeType(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
    "epub" -> "application/epub+zip"
    "pdf" -> "application/pdf"
    "txt" -> "text/plain"
    "mobi" -> "application/x-mobipocket-ebook"
    else -> "application/octet-stream"
}

/** TXT 文本按 UTF-8 读取;Web 的 fetch().text() 默认也是 UTF-8。 */
internal fun readTxtFile(file: File): String {
    val text = file.readText(Charsets.UTF_8)
    return text.removePrefix("\uFEFF")
}

// ---------------------------------------------------------------------------
// PDF
// ---------------------------------------------------------------------------

/** 共享一次 PdfRenderer 会话,供连续翻页列表懒渲染;所有页面操作串行化。 */
internal class PdfSession(file: File) : AutoCloseable {
    private val pfd: ParcelFileDescriptor =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = PdfRenderer(pfd)
    private val lock = Any()
    private var closed = false

    val pageCount: Int = renderer.pageCount
    val pageSizes: List<Pair<Int, Int>> = buildList {
        for (i in 0 until pageCount) {
            try {
                val page = renderer.openPage(i)
                try {
                    add(max(1, page.width) to max(1, page.height))
                } finally {
                    page.close()
                }
            } catch (_: Exception) {
                add(600 to 800)
            }
        }
    }

    fun renderPage(pageIndex: Int, targetWidth: Int): Bitmap? {
        synchronized(lock) {
            if (closed || pageIndex < 0 || pageIndex >= pageCount) return null
            val page = try {
                renderer.openPage(pageIndex)
            } catch (_: Exception) {
                return null
            }
            try {
                if (page.width <= 0 || page.height <= 0) return null
                val width = targetWidth.coerceIn(120, 2800)
                val height = max(1, (width * page.height.toFloat() / page.width.toFloat()).roundToInt())
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bitmap
            } catch (_: Exception) {
                return null
            } finally {
                runCatching { page.close() }
            }
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }
}

/** 单次阅读会话内的 PDF 页面位图 LRU 缓存,避免回滚时重复解码相邻页。 */
internal class PdfRenderCache(
    private val session: PdfSession,
    private val maxEntries: Int = 6,
) {
    private data class Key(val pageIndex: Int, val targetWidth: Int)

    private val entries = object : LinkedHashMap<Key, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Bitmap>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun get(pageIndex: Int, targetWidth: Int): Bitmap? = entries[Key(pageIndex, targetWidth)]

    fun getOrRender(pageIndex: Int, targetWidth: Int): Bitmap? {
        val key = Key(pageIndex, targetWidth)
        synchronized(this) { entries[key]?.let { return it } }
        val rendered = session.renderPage(pageIndex, targetWidth) ?: return null
        synchronized(this) {
            entries[key] = rendered
            val snapshot = entries.values.toList()
            snapshot.getOrNull(snapshot.size - maxEntries - 1)?.let { entries.values.remove(it) }
        }
        return rendered
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}

// ---------------------------------------------------------------------------
// EPUB extraction & parsing
// ---------------------------------------------------------------------------

private class EpubArchive(private val root: File) {
    private val rootCanonical: File = root.canonicalFile
    private val rootPrefix: String = rootCanonical.path + File.separator
    private val filesByLower: Map<String, File> = rootCanonical.walkTopDown()
        .filter { it.isFile }
        .associateBy { it.relativeTo(rootCanonical).invariantSeparatorsPath.lowercase(Locale.ROOT) }

    fun file(path: String): File? {
        val clean = path.trimStart('/').replace('\\', '/')
        if (clean.isEmpty()) return null
        val direct = File(rootCanonical, clean).canonicalFile
        if (direct.path.startsWith(rootPrefix) || direct == rootCanonical) {
            if (direct.isFile) return direct
        }
        return filesByLower[clean.lowercase(Locale.ROOT)]
    }

    fun readText(path: String): String? {
        val f = file(path) ?: return null
        return try {
            f.readText(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}

private data class EpubManifestItem(
    val path: String,
    val mediaType: String,
    val properties: String,
)

private data class EpubRawToc(
    val href: String,
    val label: String,
    val depth: Int,
)

/**
 * 解压并解析 EPUB:container.xml → OPF(manifest/spine) → nav/NCX 目录。
 * 同时保留旧版纯文本 3000 字分页映射,用于兼容恢复老原生版本写入的 `epub:<page>` 进度。
 */
internal suspend fun loadEpubBook(
    cacheDir: File,
    file: File,
    bookId: Long,
): EpubBookInfo = withContext(Dispatchers.IO) {
    val readerRoot = File(cacheDir, "library_reader").apply { mkdirs() }
    val root = File(readerRoot, "epub_${bookId}_${file.length()}_${file.lastModified()}").canonicalFile
    cleanupOldEpubDirs(readerRoot, bookId, root)
    val marker = File(root, ".ihomy_epub_ready")
    if (!marker.isFile) {
        root.deleteRecursively()
        root.mkdirs()
        extractEpubZip(file, root)
        marker.writeText("ok", Charsets.UTF_8)
    }

    val archive = EpubArchive(root)
    val container = archive.readText("META-INF/container.xml")
        ?: return@withContext emptyEpubInfo(root)
    val opfRaw = Regex("""(?is)full-path\s*=\s*["']([^"']+)["']""")
        .find(container)?.groupValues?.get(1)
        ?: return@withContext emptyEpubInfo(root)
    val opfPath = resolveArchivePath("", decodeZipPath(opfRaw))
    val opf = archive.readText(opfPath) ?: return@withContext emptyEpubInfo(root)
    val opfDir = opfPath.substringBeforeLast('/', "")

    val manifest = mutableMapOf<String, EpubManifestItem>()
    Regex("""(?is)<(?:[A-Za-z0-9_]+:)?item\b([^>]*)>""").findAll(opf).forEach { match ->
        val attrs = match.groupValues[1]
        val id = epubAttr(attrs, "id") ?: return@forEach
        val href = epubAttr(attrs, "href") ?: return@forEach
        manifest[id] = EpubManifestItem(
            path = resolveArchivePath(opfDir, decodeZipPath(href)),
            mediaType = epubAttr(attrs, "media-type").orEmpty(),
            properties = epubAttr(attrs, "properties").orEmpty(),
        )
    }

    val spineAttrs = Regex("""(?is)<(?:[A-Za-z0-9_]+:)?spine\b([^>]*)>""")
        .find(opf)?.groupValues?.get(1).orEmpty()
    val tocId = epubAttr(spineAttrs, "toc")
    // 保留 linear="no" 的辅文(注释/答案等),否则正文里指向它们的脚注链接无法打开。
    val spinePaths = Regex("""(?is)<(?:[A-Za-z0-9_]+:)?itemref\b([^>]*)>""")
        .findAll(opf)
        .mapNotNull { match ->
            val attrs = match.groupValues[1]
            val idref = epubAttr(attrs, "idref") ?: return@mapNotNull null
            manifest[idref]?.path
        }
        .filter { path -> archive.file(path) != null }
        .toList()
    if (spinePaths.isEmpty()) return@withContext emptyEpubInfo(root)

    val chapters = mutableListOf<EpubChapter>()
    val chapterPlainTexts = mutableListOf<String>()
    val chapterHeadings = mutableListOf<String?>()
    spinePaths.forEachIndexed { index, path ->
        val rawHtml = archive.readText(path).orEmpty()
        val plain = epubHtmlToText(rawHtml)
        chapterPlainTexts.add(plain)
        chapterHeadings.add(firstHeading(rawHtml))
        chapters.add(
            EpubChapter(
                index = index,
                archivePath = path,
                servePath = encodeServePath(path),
                textLength = plain.length,
            ),
        )
    }
    val legacyPages = buildLegacyPages(chapterPlainTexts)
    val totalChars = max(1, chapters.sumOf { it.textLength })

    var toc = parseEpubToc(
        archive = archive,
        opfDir = opfDir,
        spinePaths = spinePaths,
        manifest = manifest,
        tocId = tocId,
    )
    if (toc.isEmpty()) {
        toc = chapters.map { chapter ->
            val label = chapterHeadings.getOrNull(chapter.index)?.takeIf { it.isNotBlank() }
                ?: "第 ${chapter.index + 1} 章"
            EpubTocEntry(
                label = label,
                chapterIndex = chapter.index,
                fragment = "",
                depth = 0,
            )
        }
    }

    EpubBookInfo(
        rootDir = root,
        chapters = chapters,
        toc = toc,
        totalChars = totalChars,
        legacyPages = legacyPages,
    )
}

private fun emptyEpubInfo(root: File): EpubBookInfo =
    EpubBookInfo(root, emptyList(), emptyList(), 1, emptyList())

/**
 * 旧原生版本把 EPUB 转成全文纯文本后按 3000 字分页写入 `epub:<page>`。
 * 这里按“章节以换行拼接”的旧分页口径还原页码对应的章节与字符偏移;空白页不落映射。
 */
private fun buildLegacyPages(chapterTexts: List<String>): List<EpubLegacyPage> {
    if (chapterTexts.isEmpty()) return emptyList()
    val starts = IntArray(chapterTexts.size)
    val joined = StringBuilder()
    chapterTexts.forEachIndexed { index, text ->
        if (index > 0) joined.append('\n')
        starts[index] = joined.length
        joined.append(text)
    }
    val pages = mutableListOf<EpubLegacyPage>()
    var cursor = 0
    while (cursor < joined.length) {
        var pos = cursor
        while (pos < joined.length && joined[pos].isWhitespace()) pos += 1
        if (pos >= joined.length) break
        var chapter = 0
        for (i in starts.indices) {
            if (starts[i] <= pos) chapter = i else break
        }
        val local = (pos - starts[chapter]).coerceIn(0, chapterTexts[chapter].length)
        pages.add(EpubLegacyPage(chapter, local))
        cursor += 3000
    }
    if (pages.isEmpty()) pages.add(EpubLegacyPage(0, 0))
    return pages
}

private fun cleanupOldEpubDirs(readerRoot: File, bookId: Long, keepRoot: File) {
    val prefix = "epub_${bookId}_"
    val children = readerRoot.listFiles() ?: return
    val keepPath = keepRoot.canonicalPath
    children.forEach { child ->
        if (!child.isDirectory || !child.name.startsWith(prefix)) return@forEach
        if (runCatching { child.canonicalPath == keepPath }.getOrDefault(false)) return@forEach
        runCatching { child.deleteRecursively() }
    }
}

private fun extractEpubZip(zipFile: File, root: File) {
    val rootCanonical = root.canonicalFile
    val rootPrefix = rootCanonical.path + File.separator
    ZipFile(zipFile).use { zip ->
        val entries = zip.entries()
        var totalBytes = 0L
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory) continue
            val name = entry.name.trimStart('/')
            if (name.isEmpty()) continue
            val target = File(rootCanonical, name).canonicalFile
            if (!target.path.startsWith(rootPrefix)) continue
            target.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        totalBytes += read
                        if (totalBytes > 500L * 1024L * 1024L) {
                            throw IOException("EPUB 文件过大")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
    }
}

private fun parseEpubToc(
    archive: EpubArchive,
    opfDir: String,
    spinePaths: List<String>,
    manifest: Map<String, EpubManifestItem>,
    tocId: String?,
): List<EpubTocEntry> {
    val navItem = manifest.values.firstOrNull { item ->
        item.properties.split(Regex("\\s+")).any { it == "nav" }
    }
    if (navItem != null) {
        val navHtml = archive.readText(navItem.path).orEmpty()
        if (navHtml.isNotBlank()) {
            val navBaseDir = navItem.path.substringBeforeLast('/', "")
            val rawLinks = parseNavLinks(navHtml)
            val resolved = resolveTocLinks(rawLinks, listOf(navBaseDir, opfDir), spinePaths)
            if (resolved.isNotEmpty()) return resolved
        }
    }
    val ncxItem = manifest.values.firstOrNull { it.mediaType.contains("dtbncx", ignoreCase = true) }
        ?: manifest[tocId.orEmpty()]
        ?: manifest.values.firstOrNull { it.path.endsWith(".ncx", ignoreCase = true) }
    if (ncxItem != null) {
        val ncx = archive.readText(ncxItem.path).orEmpty()
        if (ncx.isNotBlank()) {
            val ncxBaseDir = ncxItem.path.substringBeforeLast('/', "")
            val rawLinks = parseNcxLinks(ncx)
            val resolved = resolveTocLinks(rawLinks, listOf(ncxBaseDir, opfDir), spinePaths)
            if (resolved.isNotEmpty()) return resolved
        }
    }
    return emptyList()
}

private fun resolveTocLinks(
    rawLinks: List<EpubRawToc>,
    baseDirs: List<String>,
    spinePaths: List<String>,
): List<EpubTocEntry> {
    val entries = mutableListOf<EpubTocEntry>()
    for (raw in rawLinks) {
        val href = raw.href.trim()
        if (href.isEmpty()) continue
        if (href.startsWith("http://", true) || href.startsWith("https://", true)) continue
        if (href.startsWith("#")) continue
        var found: Pair<Int, String>? = null
        for (baseDir in baseDirs) {
            found = chapterForHref(spinePaths, href, baseDir)
            if (found != null) break
        }
        val hit = found ?: continue
        entries.add(
            EpubTocEntry(
                label = raw.label,
                chapterIndex = hit.first,
                fragment = hit.second,
                depth = raw.depth.coerceAtLeast(0),
            ),
        )
    }
    return entries
}

private fun chapterForHref(
    spinePaths: List<String>,
    href: String,
    baseDir: String,
): Pair<Int, String>? {
    val rawPath = href.substringBefore('#')
    if (rawPath.isBlank()) return null
    val fragmentRaw = href.substringAfter('#', "")
    val fragment = if (fragmentRaw.isNotEmpty()) decodeFragment(fragmentRaw) else ""
    val resolved = resolveArchivePath(baseDir, decodeZipPath(rawPath))
    var index = spinePaths.indexOfFirst { it.equals(resolved, ignoreCase = true) }
    if (index < 0) {
        index = spinePaths.indexOfFirst { spine ->
            spine.endsWith("/$resolved", ignoreCase = true) || resolved.endsWith("/$spine", ignoreCase = true)
        }
    }
    return if (index >= 0) index to fragment else null
}

private fun parseNavLinks(navHtml: String): List<EpubRawToc> {
    val navBlocks = Regex(
        """(?is)<(?:[A-Za-z0-9_]+:)?nav\b([^>]*)>(.*?)</(?:[A-Za-z0-9_]+:)?nav>""",
    ).findAll(navHtml).toList()
    val tocBlock = navBlocks
        .firstOrNull { it.groupValues[1].contains("toc", ignoreCase = true) }
        ?.groupValues?.get(2)
        ?: navBlocks.firstOrNull()?.groupValues?.get(2)
        ?: navHtml
    val token = Regex("""(?is)<(?:ol|ul)\b[^>]*>|</(?:ol|ul)\s*>|<a\b([^>]*)>(.*?)</a>""")
    val result = mutableListOf<EpubRawToc>()
    var depth = 0
    for (match in token.findAll(tocBlock)) {
        val tokenText = match.value.trim()
        val lower = tokenText.lowercase(Locale.ROOT)
        when {
            lower.startsWith("</") -> depth = (depth - 1).coerceAtLeast(0)
            lower.startsWith("<ol") || lower.startsWith("<ul") -> depth += 1
            lower.startsWith("<a") -> {
                val attrs = match.groupValues[1]
                val labelHtml = match.groupValues[2]
                val href = epubAttr(attrs, "href") ?: continue
                val label = epubHtmlToText(labelHtml).replace(Regex("\\s+"), " ").trim()
                if (label.isNotEmpty()) {
                    result.add(EpubRawToc(href = href, label = label, depth = (depth - 1).coerceAtLeast(0)))
                }
            }
        }
    }
    return result
}

private fun parseNcxLinks(ncx: String): List<EpubRawToc> {
    val token = Regex(
        """(?is)<(?:[A-Za-z0-9_]+:)?navPoint\b[^>]*>|</(?:[A-Za-z0-9_]+:)?navPoint\s*>|"""
            + """<(?:[A-Za-z0-9_]+:)?text\b[^>]*>(.*?)</(?:[A-Za-z0-9_]+:)?text>|"""
            + """<(?:[A-Za-z0-9_]+:)?content\b([^>]*)>""",
    )
    val result = mutableListOf<EpubRawToc>()
    var depth = 0
    var pendingLabel: String? = null
    for (match in token.findAll(ncx)) {
        val tokenText = match.value.trim()
        val lower = tokenText.lowercase(Locale.ROOT)
        when {
            lower.startsWith("</") -> depth = (depth - 1).coerceAtLeast(0)
            lower.startsWith("<navpoint") || Regex("""(?is)^<(?:[A-Za-z0-9_]+:)?navPoint\b""").containsMatchIn(tokenText) -> {
                depth += 1
            }
            tokenText.contains("<content", ignoreCase = true) -> {
                val src = epubAttr(match.groupValues[1], "src")
                val label = pendingLabel
                if (!src.isNullOrBlank() && !label.isNullOrBlank()) {
                    result.add(
                        EpubRawToc(
                            href = src,
                            label = label,
                            depth = (depth - 1).coerceAtLeast(0),
                        ),
                    )
                    pendingLabel = null
                }
            }
            tokenText.contains("<text", ignoreCase = true) -> {
                val textHtml = match.groupValues[1]
                val label = epubHtmlToText(textHtml).replace(Regex("\\s+"), " ").trim()
                if (label.isNotEmpty()) pendingLabel = label
            }
        }
    }
    return result
}

private fun encodeServePath(path: String): String {
    val encoded = path.trimStart('/').split('/').joinToString("/") { segment ->
        try {
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        } catch (_: Exception) {
            segment
        }
    }
    return "/$encoded"
}

private fun decodeZipPath(raw: String): String {
    val noFragment = raw.substringBefore('#').substringBefore('?')
    return try {
        // 保留文件名里的 '+' ,URLDecoder 默认会把它变成空格
        URLDecoder.decode(noFragment.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        noFragment
    }
}

private fun decodeFragment(raw: String): String {
    return try {
        URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        raw
    }
}

private fun resolveArchivePath(baseDir: String, href: String): String {
    val decoded = decodeZipPath(href).replace('\\', '/')
    val combined = when {
        decoded.startsWith("/") -> decoded.trimStart('/')
        baseDir.isBlank() -> decoded
        else -> "$baseDir/$decoded"
    }
    val parts = ArrayList<String>()
    combined.split('/').forEach { part ->
        when (part) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            else -> parts.add(part)
        }
    }
    return parts.joinToString("/")
}

private fun epubAttr(attrs: String, name: String): String? {
    val pattern = Regex("""(?is)(?:^|\s)${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    val match = pattern.find(attrs) ?: return null
    val value = match.groupValues[1].ifEmpty { match.groupValues[2] }
    val decoded = decodeXmlEntities(value.trim())
    return decoded.takeIf { it.isNotEmpty() }
}

private fun decodeXmlEntities(value: String): String {
    if (!value.contains('&')) return value
    var result = value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
    result = Regex("""&#x([0-9a-fA-F]+);""").replace(result) { match ->
        val code = match.groupValues[1].toIntOrNull(16)
        if (code != null && code in 0..0x10FFFF) String(Character.toChars(code)) else match.value
    }
    result = Regex("""&#(\d+);""").replace(result) { match ->
        val code = match.groupValues[1].toIntOrNull()
        if (code != null && code in 0..0x10FFFF) String(Character.toChars(code)) else match.value
    }
    return result
}

private fun firstHeading(html: String): String? {
    if (html.isBlank()) return null
    val match = Regex("""(?is)<h[1-4]\b[^>]*>(.*?)</h[1-4]>""").find(html) ?: return null
    return epubHtmlToText(match.groupValues[1])
        .replace(Regex("\\s+"), " ")
        .trim()
        .takeIf { it.isNotBlank() }
}

private fun epubHtmlToText(html: String): String {
    if (html.isBlank()) return ""
    val stripped = Regex("""(?is)<(script|style)\b[^>]*>.*?</\1>""").replace(html, "")
    val text = try {
        Html.fromHtml(stripped, Html.FROM_HTML_MODE_LEGACY).toString()
    } catch (_: Exception) {
        stripped.replace(Regex("(?is)<[^>]+>"), "")
    }
    return text
        .replace('\u00A0', ' ')
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .lines()
        .joinToString("\n") { it.trim() }
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()
}

// ---------------------------------------------------------------------------
// EPUB location / CFI compatibility
// ---------------------------------------------------------------------------

internal fun encodeEpubCfi(chapterIndex: Int, charOffset: Int): String {
    val chapter = chapterIndex.coerceAtLeast(0)
    return "epubcfi(/6/${(chapter + 1) * 2}!/4/1:${charOffset.coerceAtLeast(0)})"
}

/**
 * 解析新版伪 CFI、Web epubjs 的真实 CFI 以及旧原生 `epub:<page>` 进度。
 * 真实 epubjs CFI 的章节步长位于 `/6/<step>`;字符偏移取末尾 `:<offset>)`。
 */
internal fun parseEpubCfiChapterOffset(
    info: EpubBookInfo,
    cfi: String?,
): Pair<Int, Int>? {
    val raw = cfi?.trim().orEmpty()
    if (raw.isEmpty() || info.chapters.isEmpty()) return null
    if (raw.startsWith("epub:", ignoreCase = true)) {
        val legacyPage = raw.substringAfter(':').toIntOrNull() ?: return null
        val legacy = info.legacyPages.getOrNull(legacyPage) ?: return null
        val chapter = legacy.chapterIndex.coerceIn(0, info.chapters.lastIndex)
        val offset = legacy.charOffset.coerceIn(0, info.chapters[chapter].textLength)
        return chapter to offset
    }
    val spineStep = Regex("""^epubcfi\(\s*/\d+/(\d+)(?:\[[^]]*])?!""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
    if (spineStep != null) {
        val chapter = spineStep / 2 - 1
        if (spineStep % 2 != 0 || chapter !in info.chapters.indices || !raw.endsWith(')')) return null
        val offset = Regex(""":(\d+)\s*\)\s*$""").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return chapter to offset.coerceIn(0, info.chapters[chapter].textLength)
    }
    val legacyInt = raw.toIntOrNull()
    if (legacyInt != null) {
        val legacy = info.legacyPages.getOrNull(legacyInt) ?: return null
        val chapter = legacy.chapterIndex.coerceIn(0, info.chapters.lastIndex)
        return chapter to legacy.charOffset.coerceIn(0, info.chapters[chapter].textLength)
    }
    return null
}

/**
 * 恢复阅读位置:优先 CFI(兼容旧版 `epub:<page>`),缺失或无法解析时退回 progress 百分比。
 * 任何异常位置都安全回退到第一章开头,不会越界。
 */
internal fun resolveEpubLocation(
    info: EpubBookInfo,
    cfi: String?,
    progress: Int?,
): EpubLocation {
    if (info.chapters.isEmpty()) return EpubLocation(0, 0)
    parseEpubCfiChapterOffset(info, cfi)?.let { (chapter, offset) ->
        val safeChapter = chapter.coerceIn(0, info.chapters.lastIndex)
        return EpubLocation(safeChapter, offset.coerceIn(0, info.chapters[safeChapter].textLength))
    }
    val pct = (progress ?: 0).coerceIn(0, 100)
    if (pct > 0 && info.totalChars > 1) {
        val target = ((info.totalChars - 1L) * pct / 100L).toInt().coerceIn(0, info.totalChars - 1)
        var before = 0
        for (chapter in info.chapters) {
            val len = chapter.textLength
            if (len > 0 && target < before + len) {
                return EpubLocation(chapter.index, (target - before).coerceIn(0, len))
            }
            before += len
        }
        val last = info.chapters.last()
        return EpubLocation(last.index, last.textLength)
    }
    return EpubLocation(0, 0)
}

internal fun parseEpubBridgeMessage(raw: String): EpubBridgeMessage? {
    return try {
        val obj = Json.parseToJsonElement(raw).jsonObject
        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return null
        EpubBridgeMessage(
            type = type,
            userNavigation = obj["userNavigation"]?.jsonPrimitive?.booleanOrNull == true,
            chapter = obj["chapter"]?.jsonPrimitive?.intOrNull ?: 0,
            page = obj["page"]?.jsonPrimitive?.intOrNull ?: 0,
            pageCount = obj["pageCount"]?.jsonPrimitive?.intOrNull ?: 1,
            charOffset = obj["charOffset"]?.jsonPrimitive?.intOrNull ?: 0,
            fraction = obj["fraction"]?.jsonPrimitive?.floatOrNull ?: 0f,
            progress = obj["progress"]?.jsonPrimitive?.intOrNull ?: 0,
            cfi = obj["cfi"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        )
    } catch (_: Exception) {
        null
    }
}

// ---------------------------------------------------------------------------
// EPUB offline reader document & asset server
// ---------------------------------------------------------------------------

internal fun buildEpubReaderConfig(
    info: EpubBookInfo,
    location: EpubLocation,
    fontSize: Int,
    lineHeight: Float,
    margin: Int,
    colors: EpubReaderColors,
    loadingText: String,
): String {
    val payload = buildString {
        append("{")
        append("\"chapter\":").append(location.chapterIndex).append(",")
        append("\"charOffset\":").append(location.charOffset).append(",")
        append("\"fragment\":\"\",")
        append("\"loadingText\":\"").append(jsonStringEscape(loadingText)).append("\",")
        append("\"chapters\":[")
        info.chapters.forEachIndexed { index, chapter ->
            if (index > 0) append(",")
            append("{\"path\":\"").append(jsonStringEscape(chapter.servePath)).append("\",")
            append("\"key\":\"").append(jsonStringEscape("/${chapter.archivePath}")).append("\",")
            append("\"length\":").append(chapter.textLength).append("}")
        }
        append("],")
        append("\"settings\":{")
        append("\"fontSize\":").append(fontSize.coerceIn(12, 28)).append(",")
        append("\"lineHeight\":").append(String.format(Locale.US, "%.2f", lineHeight.coerceIn(1.2f, 3.0f))).append(",")
        append("\"margin\":").append(margin.coerceIn(0, 100)).append(",")
        append("\"colors\":{")
        append("\"background\":\"").append(jsonStringEscape(colors.background)).append("\",")
        append("\"text\":\"").append(jsonStringEscape(colors.text)).append("\",")
        append("\"link\":\"").append(jsonStringEscape(colors.link)).append("\"")
        append("}}")
        append("}")
    }
    return payload
}

internal fun buildEpubSettingsJson(
    fontSize: Int,
    lineHeight: Float,
    margin: Int,
    colors: EpubReaderColors,
): String {
    val payload = buildString {
        append("{")
        append("\"fontSize\":").append(fontSize.coerceIn(12, 28)).append(",")
        append("\"lineHeight\":").append(String.format(Locale.US, "%.2f", lineHeight.coerceIn(1.2f, 3.0f))).append(",")
        append("\"margin\":").append(margin.coerceIn(0, 100)).append(",")
        append("\"colors\":{")
        append("\"background\":\"").append(jsonStringEscape(colors.background)).append("\",")
        append("\"text\":\"").append(jsonStringEscape(colors.text)).append("\",")
        append("\"link\":\"").append(jsonStringEscape(colors.link)).append("\"")
        append("}}")
    }
    return payload
}

private fun jsonStringEscape(value: String): String = buildString {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch.code < 0x20) {
                append(String.format(Locale.US, "\\u%04x", ch.code))
            } else {
                append(ch)
            }
        }
    }
}

private fun safeInlineJson(raw: String): String =
    raw.replace("<", "\\u003c")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")

/** 生成完全离线的 EPUB 阅读页:只加载本机解压出来的章节与资源,不访问 ihomy 网站。 */
internal fun buildEpubReaderHtml(configJson: String, colors: EpubReaderColors): String {
    val safeConfig = safeInlineJson(configJson)
    val background = safeInlineJson(colors.background.ifBlank { "#ffffff" })
    val text = safeInlineJson(colors.text.ifBlank { "#333333" })
    return """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<title>Ihomy Reader</title>
<style>
  html, body { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; background: $background; }
  #stage { position: relative; width: 100%; height: 100%; overflow: hidden; background: $background; }
  #frame { position: absolute; left: 0; top: 0; border: 0; background: transparent; display: block; visibility: hidden; }
  #loading { position: absolute; left: 0; top: 0; right: 0; bottom: 0; display: none; align-items: center; justify-content: center; font-family: sans-serif; font-size: 14px; color: $text; opacity: 0.55; pointer-events: none; }
</style>
</head>
<body>
<div id="stage"><iframe id="frame" sandbox="allow-same-origin" scrolling="no"></iframe><div id="loading"></div></div>
<script>
window.__IHOMY_CONFIG__ = $safeConfig;
(function () {
  var cfg = window.__IHOMY_CONFIG__ || {};
  var chapters = cfg.chapters || [];
  var stage = document.getElementById('stage');
  var frame = document.getElementById('frame');
  var loading = document.getElementById('loading');
  var frameWin = null;
  var frameDoc = null;
  var relayoutTimer = null;
  var state = {
    chapter: 0,
    page: 0,
    pageCount: 1,
    charOffset: 0,
    ready: false,
    settings: cfg.settings || {},
    loadToken: 0,
    userNavigation: false,
    pendingOffset: 0,
    pendingFragment: '',
    pendingEnd: false
  };

  function clamp(v, a, b) { return Math.max(a, Math.min(b, v)); }
  function chapterInfo(i) { return chapters[clamp(i, 0, Math.max(0, chapters.length - 1))] || { path: '', key: '', length: 0 }; }
  function totalChars() { var s = 0; for (var i = 0; i < chapters.length; i++) s += (chapters[i].length || 0); return Math.max(1, s); }
  function beforeChars(idx) { var s = 0; for (var i = 0; i < idx && i < chapters.length; i++) s += (chapters[i].length || 0); return s; }
  function safeDecode(x) { try { return decodeURIComponent(x); } catch (e) { return x; } }
  function normalizePath(p) {
    var s = safeDecode(p || '').replace(/\\/g, '/');
    if (s.charAt(0) !== '/') s = '/' + s;
    return s;
  }
  function metrics() {
    var s = state.settings || {};
    var fs = clamp(parseFloat(s.fontSize) || 16, 12, 28);
    var lh = clamp(parseFloat(s.lineHeight) || 1.8, 1.2, 3.0);
    var margin = clamp(parseFloat(s.margin) || 0, 0, 100);
    var sw = Math.max(1, stage.clientWidth);
    var sh = Math.max(1, stage.clientHeight);
    var marginPx = margin;
    var w = sw - marginPx * 2;
    if (w < 120) {
      marginPx = Math.max(0, Math.floor((sw - 120) / 2));
      w = Math.max(80, sw - marginPx * 2);
    }
    return { fs: fs, lh: lh, margin: marginPx, stageW: sw, stageH: sh, w: Math.max(80, w), h: Math.max(80, sh), gap: 32 };
  }
  function findChapterByPath(path) {
    var target = normalizePath(path);
    for (var i = 0; i < chapters.length; i++) {
      if (normalizePath(chapters[i].key || chapters[i].path) === target) return i;
      if (normalizePath(chapters[i].path) === target) return i;
    }
    var lower = target.toLowerCase();
    for (var j = 0; j < chapters.length; j++) {
      if (normalizePath(chapters[j].key || chapters[j].path).toLowerCase() === lower) return j;
    }
    return -1;
  }
  function applyFrameStyle() {
    if (!frameDoc) return;
    var m = metrics();
    var colors = (state.settings || {}).colors || {};
    var bg = colors.background || '#ffffff';
    var fg = colors.text || '#333333';
    var link = colors.link || '#b88c6e';
    frame.style.width = m.w + 'px';
    frame.style.height = m.h + 'px';
    frame.style.left = m.margin + 'px';
    frame.style.top = '0px';
    var css = 'html{overflow:hidden!important;background-color:transparent!important;}'
      + 'body{margin:0!important;padding:0!important;width:' + m.w + 'px!important;height:' + m.h + 'px!important;min-width:' + m.w + 'px!important;max-width:none!important;'
      + 'column-width:' + m.w + 'px!important;column-gap:' + m.gap + 'px!important;column-fill:auto!important;overflow:visible!important;'
      + 'font-size:' + m.fs + 'px!important;line-height:' + m.lh + '!important;color:' + fg + '!important;background-color:' + bg + '!important;'
      + 'box-sizing:border-box!important;overflow-wrap:break-word!important;word-wrap:break-word!important;'
      + 'transform:translateX(0px);}'
      + 'img,svg,video,canvas{max-width:' + m.w + 'px!important;height:auto!important;}'
      + 'table{max-width:100%!important;border-collapse:collapse;}'
      + 'pre{white-space:pre-wrap!important;word-wrap:break-word!important;}'
      + 'a{color:' + link + '!important;}'
      + '::selection{background:rgba(184,140,110,0.25);}';
    var style = frameDoc.getElementById('__ihomy_reader_style');
    if (!style) {
      style = frameDoc.createElement('style');
      style.id = '__ihomy_reader_style';
      (frameDoc.head || frameDoc.documentElement).appendChild(style);
    }
    style.textContent = css;
    if (frameDoc.body) frameDoc.body.style.transform = 'translateX(0px)';
  }
  function measurePageCount() {
    if (!frameDoc || !frameDoc.body) return 1;
    var m = metrics();
    var step = m.w + m.gap;
    var body = frameDoc.body;
    var maxRight = 0;
    try {
      var bodyRect = body.getBoundingClientRect();
      var nodes = body.querySelectorAll('*');
      for (var i = 0; i < nodes.length; i++) {
        var el = nodes[i];
        var tag = el.tagName;
        if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'LINK') continue;
        var r = el.getBoundingClientRect();
        if (r.width <= 0 && r.height <= 0) continue;
        var right = r.right - bodyRect.left;
        if (right > maxRight) maxRight = right;
      }
    } catch (e) {}
    if (maxRight <= 0) {
      var sw = Math.max(body.scrollWidth || 0, (frameDoc.documentElement && frameDoc.documentElement.scrollWidth) || 0);
      return Math.max(1, Math.round(sw / step));
    }
    return Math.max(1, Math.ceil((maxRight + m.gap - 1) / step));
  }
  function charOffsetFromPage(page, count) {
    var len = chapterInfo(state.chapter).length || 0;
    if (count <= 1 || len <= 0) return 0;
    return clamp(Math.round(len * page / count), 0, len);
  }
  function pageFromCharOffset(off, count) {
    var len = chapterInfo(state.chapter).length || 0;
    if (count <= 1 || len <= 0) return 0;
    return clamp(Math.floor((clamp(off, 0, len) / len) * count), 0, count - 1);
  }
  function makeCfi(ch, off) {
    return 'epubcfi(/6/' + ((ch + 1) * 2) + '!/4/1:' + Math.max(0, Math.round(off || 0)) + ')';
  }
  function postLocation() {
    if (!state.ready) return;
    var len = chapterInfo(state.chapter).length || 0;
    var count = Math.max(1, state.pageCount || 1);
    var charOff = charOffsetFromPage(state.page, count);
    state.charOffset = charOff;
    var total = totalChars();
    var fraction = clamp((beforeChars(state.chapter) + charOff) / total, 0, 1);
    var payload = {
      type: 'relocate',
      userNavigation: state.userNavigation,
      chapter: state.chapter,
      page: state.page,
      pageCount: count,
      charOffset: charOff,
      fraction: fraction,
      progress: Math.round(fraction * 100),
      cfi: makeCfi(state.chapter, charOff)
    };
    state.userNavigation = false;
    try {
      if (window.IhomyEpub && window.IhomyEpub.onMessage) {
        window.IhomyEpub.onMessage(JSON.stringify(payload));
      }
    } catch (e) {}
  }
  function applyPage(page, emit) {
    if (!frameDoc || !frameDoc.body) return;
    var m = metrics();
    var count = Math.max(1, state.pageCount || 1);
    state.page = clamp(Math.round(page), 0, count - 1);
    frameDoc.body.style.transform = 'translateX(-' + (state.page * (m.w + m.gap)) + 'px)';
    if (emit !== false) postLocation();
  }
  function goFragment(frag, silent) {
    if (!frameDoc || !frameDoc.body || !frag) return false;
    var el = null;
    try {
      el = frameDoc.getElementById(frag)
        || frameDoc.getElementsByName(frag)[0]
        || frameDoc.querySelector('[id="' + String(frag).replace(/"/g, '\\"') + '"]');
    } catch (e) {}
    if (!el) return false;
    state.pageCount = measurePageCount();
    var m = metrics();
    var old = frameDoc.body.style.transform;
    frameDoc.body.style.transform = 'translateX(0px)';
    var bodyRect = frameDoc.body.getBoundingClientRect();
    var r = el.getBoundingClientRect();
    frameDoc.body.style.transform = old;
    var x = r.left - bodyRect.left;
    var page = clamp(Math.floor(Math.max(0, x) / (m.w + m.gap)), 0, Math.max(0, state.pageCount - 1));
    applyPage(page, silent !== true);
    return true;
  }
  function finishChapterLoad() {
    if (!frameDoc || !frameDoc.body) {
      loading.style.display = 'flex';
      loading.textContent = cfg.loadingText || '';
      return;
    }
    state.ready = true;
    loading.style.display = 'none';
    frame.style.visibility = 'visible';
    applyFrameStyle();
    state.pageCount = measurePageCount();
    if (state.pendingFragment) {
      var frag = state.pendingFragment;
      state.pendingFragment = '';
      if (!goFragment(frag, false)) applyPage(0, true);
    } else if (state.pendingEnd) {
      state.pendingEnd = false;
      applyPage(state.pageCount - 1, true);
    } else {
      var off = state.pendingOffset || 0;
      state.pendingOffset = 0;
      applyPage(pageFromCharOffset(off, state.pageCount), true);
    }
  }
  function relayout(preserveOffset) {
    if (!frameDoc || !frameDoc.body || !state.ready) return;
    var keep = (preserveOffset != null)
      ? preserveOffset
      : charOffsetFromPage(state.page, Math.max(1, state.pageCount || 1));
    applyFrameStyle();
    state.pageCount = measurePageCount();
    applyPage(pageFromCharOffset(keep, state.pageCount), true);
  }
  function scheduleRelayout(delay) {
    if (relayoutTimer) clearTimeout(relayoutTimer);
    relayoutTimer = setTimeout(function () {
      relayoutTimer = null;
      relayout(null);
    }, delay == null ? 60 : delay);
  }
  function goToOffset(offset) {
    if (!frameDoc || !frameDoc.body) return;
    if (!state.ready) {
      state.pendingOffset = offset || 0;
      return;
    }
    var keep = clamp(offset || 0, 0, chapterInfo(state.chapter).length || 0);
    state.pageCount = measurePageCount();
    applyPage(pageFromCharOffset(keep, state.pageCount), true);
  }
  function handleLink(href) {
    var raw = (href || '').trim();
    if (!raw) return;
    var resolved;
    try {
      resolved = new URL(raw, frameWin && frameWin.location ? frameWin.location.href : location.href);
    } catch (e) {
      return;
    }
    if (resolved.origin === location.origin) {
      var chapter = findChapterByPath(resolved.pathname);
      var frag = resolved.hash ? safeDecode(resolved.hash.replace(/^#/, '')) : '';
      if (chapter >= 0) {
        goChapter(chapter, frag, 0);
        return;
      }
      if (frag) {
        state.userNavigation = true;
        if (!goFragment(frag, false)) state.userNavigation = false;
      }
      return;
    }
    if (resolved.protocol === 'http:' || resolved.protocol === 'https:'
      || resolved.protocol === 'mailto:' || resolved.protocol === 'tel:') {
      try {
        if (window.IhomyEpub && window.IhomyEpub.onMessage) {
          window.IhomyEpub.onMessage(JSON.stringify({ type: 'external', url: resolved.href }));
        }
      } catch (e) {}
    }
  }
  function onFrameClick(e) {
    if (!state.ready) return;
    var target = e.target;
    var anchor = null;
    try {
      while (target && target !== frameDoc) {
        if (target.tagName && String(target.tagName).toLowerCase() === 'a') {
          anchor = target;
          break;
        }
        target = target.parentNode;
      }
    } catch (err) {}
    if (anchor) {
      var href = anchor.getAttribute('href') || '';
      if (href) {
        e.preventDefault();
        e.stopPropagation();
        handleLink(href);
        return;
      }
    }
    try {
      if (frameWin && frameWin.getSelection && frameWin.getSelection().toString()) return;
    } catch (err2) {}
    var stageW = stage.clientWidth;
    var rect = frame.getBoundingClientRect();
    var x = rect.left + e.clientX;
    if (x < stageW * 0.3) prev();
    else if (x > stageW * 0.7) next();
  }
  function attachBookEvents() {
    if (!frameDoc) return;
    try { frameDoc.addEventListener('click', onFrameClick, true); } catch (e) {}
    try { frameWin.addEventListener('load', function () { scheduleRelayout(80); }); } catch (e2) {}
    try {
      var imgs = frameDoc.getElementsByTagName('img');
      for (var i = 0; i < imgs.length; i++) {
        if (!imgs[i].complete) {
          imgs[i].addEventListener('load', function () { scheduleRelayout(40); });
          imgs[i].addEventListener('error', function () { scheduleRelayout(40); });
        }
      }
    } catch (e3) {}
    try {
      if (frameDoc.fonts && frameDoc.fonts.ready) {
        frameDoc.fonts.ready.then(function () { scheduleRelayout(40); }).catch(function () {});
      }
    } catch (e4) {}
  }
  function loadChapter(idx, offset, fragment, end) {
    if (!chapters.length) return;
    idx = clamp(idx, 0, chapters.length - 1);
    state.chapter = idx;
    state.page = 0;
    state.pageCount = 1;
    state.ready = false;
    state.pendingOffset = offset || 0;
    state.pendingFragment = fragment || '';
    state.pendingEnd = !!end;
    var token = ++state.loadToken;
    loading.style.display = 'flex';
    loading.textContent = cfg.loadingText || '';
    frame.style.visibility = 'hidden';
    frame.onload = function () {
      if (token !== state.loadToken) return;
      frameWin = frame.contentWindow;
      try {
        frameDoc = frame.contentDocument || (frameWin && frameWin.document);
      } catch (e) {
        frameDoc = null;
      }
      if (!frameDoc) return;
      applyFrameStyle();
      attachBookEvents();
      requestAnimationFrame(function () {
        if (token !== state.loadToken) return;
        requestAnimationFrame(function () {
          if (token !== state.loadToken) return;
          finishChapterLoad();
        });
      });
    };
    frame.src = chapterInfo(idx).path;
  }
  function goChapter(idx, fragment, offset) {
    if (!chapters.length) return;
    state.userNavigation = true;
    idx = clamp(idx, 0, chapters.length - 1);
    if (idx === state.chapter && state.ready) {
      if (fragment) {
        if (!goFragment(fragment, false)) applyPage(0, true);
      } else if (offset != null && offset > 0) {
        goToOffset(offset);
      } else {
        applyPage(0, true);
      }
    } else {
      loadChapter(idx, offset || 0, fragment || '', false);
    }
  }
  function prev() {
    if (!state.ready) return;
    if (state.page === 0 && state.chapter === 0) return;
    state.userNavigation = true;
    if (state.page > 0) {
      applyPage(state.page - 1, true);
      return;
    }
    if (state.chapter > 0) loadChapter(state.chapter - 1, 0, '', true);
  }
  function next() {
    if (!state.ready) return;
    if (state.page >= state.pageCount - 1 && state.chapter >= chapters.length - 1) return;
    state.userNavigation = true;
    if (state.page < Math.max(1, state.pageCount) - 1) {
      applyPage(state.page + 1, true);
      return;
    }
    if (state.chapter < chapters.length - 1) loadChapter(state.chapter + 1, 0, '', false);
  }
  function start() {
    var idx = clamp(Number(cfg.chapter) || 0, 0, Math.max(0, chapters.length - 1));
    loadChapter(idx, cfg.charOffset || 0, cfg.fragment || '', false);
  }

  window.ihomyPrev = prev;
  window.ihomyNext = next;
  window.ihomyGoChapter = function (chapter, fragment, offset) {
    goChapter(Number(chapter) || 0, fragment || '', Number(offset) || 0);
  };
  window.ihomyGoCfi = function (chapter, charOffset) {
    state.userNavigation = true;
    var target = clamp(Number(chapter) || 0, 0, Math.max(0, chapters.length - 1));
    var off = Number(charOffset) || 0;
    if (target === state.chapter && state.ready) goToOffset(off);
    else loadChapter(target, off, '', false);
  };
  window.ihomyApplySettings = function (s) {
    if (!s) return;
    var old = state.settings || {};
    var next = {
      fontSize: (s.fontSize != null ? s.fontSize : old.fontSize),
      lineHeight: (s.lineHeight != null ? s.lineHeight : old.lineHeight),
      margin: (s.margin != null ? s.margin : old.margin)
    };
    if (s.colors) next.colors = s.colors;
    else if (old.colors) next.colors = old.colors;
    state.settings = next;
    scheduleRelayout(0);
  };

  document.addEventListener('click', function (e) {
    if (e.target === frame || !state.ready) return;
    var x = e.clientX;
    if (x < stage.clientWidth * 0.3) prev();
    else if (x > stage.clientWidth * 0.7) next();
  });
  if (window.ResizeObserver) {
    try {
      var observer = new ResizeObserver(function () {
        if (state.ready) scheduleRelayout(60);
      });
      observer.observe(stage);
    } catch (e) {}
  }
  window.addEventListener('resize', function () {
    if (state.ready) scheduleRelayout(60);
  });
  if (document.readyState === 'complete') start();
  else window.addEventListener('load', start);
})();
</script>
</body>
</html>
    """.trimIndent()
}

private fun mimeTypeForPath(path: String): String {
    val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return when (ext) {
        "html", "htm", "xhtml", "xht" -> "text/html"
        "css" -> "text/css"
        "js", "mjs" -> "application/javascript"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "ico" -> "image/x-icon"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "webm" -> "video/webm"
        "xml", "ncx", "opf" -> "application/xml"
        "txt" -> "text/plain"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }
}

private fun isTextualMime(mime: String): Boolean =
    mime.startsWith("text/") ||
        mime == "application/javascript" ||
        mime == "application/json" ||
        mime == "image/svg+xml" ||
        mime == "application/xml"

/** 将 `https://epub.local/...` 的请求映射到解压目录,拒绝目录穿越与一切外网资源。 */
internal class EpubAssetServer(private val info: EpubBookInfo) {
    private val rootCanonical: File = info.rootDir.canonicalFile
    private val rootPrefix: String = rootCanonical.path + File.separator
    private val filesByLower: Map<String, File> = rootCanonical.walkTopDown()
        .filter { it.isFile }
        .associateBy { it.relativeTo(rootCanonical).invariantSeparatorsPath.lowercase(Locale.ROOT) }

    fun intercept(uri: Uri): WebResourceResponse {
        val host = uri.host.orEmpty()
        if (!host.equals(EPUB_READER_HOST, ignoreCase = true)) {
            return errorResponse(403, "Forbidden")
        }
        val rawPath = uri.path.orEmpty().trimStart('/')
        val decoded = try {
            URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            rawPath
        }
        val clean = decoded.replace('\\', '/')
        if (clean.isEmpty()) return errorResponse(404, "Not Found")
        val target = File(rootCanonical, clean).canonicalFile
        val file = when {
            target.isFile && (target.path.startsWith(rootPrefix) || target == rootCanonical) -> target
            else -> filesByLower[clean.lowercase(Locale.ROOT)]
        } ?: return errorResponse(404, "Not Found")
        if (!file.isFile) return errorResponse(404, "Not Found")
        return try {
            val mime = mimeTypeForPath(file.name)
            val encoding = if (isTextualMime(mime)) "utf-8" else null
            WebResourceResponse(mime, encoding, FileInputStream(file))
        } catch (_: Exception) {
            errorResponse(500, "Read Failed")
        }
    }

    private fun errorResponse(status: Int, reason: String): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "utf-8",
            status,
            reason,
            emptyMap(),
            ByteArrayInputStream(ByteArray(0)) as InputStream,
        )
}
