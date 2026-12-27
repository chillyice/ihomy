package top.ihomy.app.nativeclient.features.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import androidx.core.view.doOnLayout
import top.ihomy.app.nativeclient.BuildConfig
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.features.home.RecentActivityStore
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.Palette
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TXT_CHARS_PER_PAGE = 3000
private const val READER_PREFS = "ihomy_reader"
private const val PREF_FONT_SIZE = "ihomy:reader:fontSize"
private const val PREF_LINE_HEIGHT = "ihomy:reader:lineHeight"
private const val PREF_MARGIN = "ihomy:reader:margin"

private fun txtTotalPageCount(text: String): Int = maxOf(1, (text.length + TXT_CHARS_PER_PAGE - 1) / TXT_CHARS_PER_PAGE)

private fun Color.toReaderHex(): String = String.format(Locale.US, "#%06X", toArgb() and 0x00FFFFFF)

private fun readerColors(palette: Palette): EpubReaderColors = EpubReaderColors(
    background = palette.bg.toReaderHex(),
    text = palette.text.toReaderHex(),
    link = palette.brand.toReaderHex(),
)

private fun epubProgressForLocation(info: EpubBookInfo, location: EpubLocation): Int {
    if (info.chapters.isEmpty()) return 0
    val chapter = location.chapterIndex.coerceIn(0, info.chapters.lastIndex)
    val before = info.chapters.take(chapter).sumOf { it.textLength }
    val offset = location.charOffset.coerceIn(0, info.chapters[chapter].textLength)
    val fraction = (before + offset).toFloat() / info.totalChars.coerceAtLeast(1).toFloat()
    return (fraction.coerceIn(0f, 1f) * 100f).roundToInt()
}

private class EpubWebController {
    var webView: WebView? = null
    var destroyed: Boolean = false

    fun evaluate(script: String) {
        val view = webView ?: return
        if (destroyed) return
        runCatching { view.evaluateJavascript(script, null) }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    val uri = Uri.parse(url)
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    if (scheme != "http" && scheme != "https" && scheme != "mailto" && scheme != "tel") return
    try {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
        // 没有可处理该外部链接的应用时忽略
    }
}

/**
 * 沉浸式阅读器:对齐 Web LibraryReader.vue。
 * TXT 按 3000 字分页;EPUB 用离线 WebView 加载本机解压的 XHTML/CSS/图片,按列分页并保留 CFI 进度;
 * PDF 用共享 PdfRenderer 会话 + 连续懒加载列表,支持双指缩放、按钮缩放与页码跳转。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun LibraryReaderScreen(
    bookId: Long,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val isTablet = LocalDeviceLayout.current.isTablet
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn
    val readerGeneration = remember(bookId) { env.session.sessionGeneration }

    val prefs = remember {
        context.getSharedPreferences(READER_PREFS, Context.MODE_PRIVATE)
    }
    var fontSize by remember {
        mutableIntStateOf(
            prefs.getString(PREF_FONT_SIZE, null)?.toIntOrNull()?.coerceIn(12, 28) ?: 16,
        )
    }
    var lineHeight by remember {
        mutableStateOf(
            prefs.getString(PREF_LINE_HEIGHT, null)?.toFloatOrNull()?.coerceIn(1.2f, 3.0f) ?: 1.8f,
        )
    }
    var margin by remember {
        mutableIntStateOf(
            prefs.getString(PREF_MARGIN, null)?.toIntOrNull()?.coerceIn(0, 100) ?: 40,
        )
    }

    var book by remember { mutableStateOf<LibraryBook?>(null) }
    var bookLoading by remember { mutableStateOf(true) }
    var retryKey by remember { mutableIntStateOf(0) }

    var contentKey by remember { mutableIntStateOf(0) }
    var contentLoading by remember { mutableStateOf(false) }
    var contentError by remember { mutableStateOf(false) }
    var contentSettled by remember { mutableStateOf(false) }
    var txtContent by remember { mutableStateOf("") }
    var epubInfo by remember { mutableStateOf<EpubBookInfo?>(null) }
    var epubServer by remember { mutableStateOf<EpubAssetServer?>(null) }
    var epubHtmlReady by remember { mutableStateOf(false) }
    var epubInitialLocation by remember { mutableStateOf<EpubLocation?>(null) }
    var pdfSession by remember { mutableStateOf<PdfSession?>(null) }

    var txtPage by remember { mutableIntStateOf(0) }
    var pdfPage by remember { mutableIntStateOf(1) }
    var pdfPageCount by remember { mutableIntStateOf(0) }
    var pdfZoom by remember { mutableStateOf(1f) }
    var pdfJumpTarget by remember { mutableIntStateOf(1) }
    var pdfJumpToken by remember { mutableIntStateOf(0) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }

    var epubChapter by remember { mutableIntStateOf(0) }
    var epubPage by remember { mutableIntStateOf(0) }
    var epubPageCount by remember { mutableIntStateOf(1) }
    var epubCfi by remember { mutableStateOf("") }
    var epubProgress by remember { mutableIntStateOf(0) }
    var epubRelocated by remember { mutableStateOf(false) }
    // 初次排版、字体变化和旋转都可能产生近似位置，只有主动翻页、目录或书签跳转才更新云端。
    var epubUserPosition by remember(bookId, contentKey) { mutableStateOf<EpubBridgeMessage?>(null) }
    val epubController = remember { EpubWebController() }

    var restored by remember { mutableStateOf(false) }
    var bookmarks by remember { mutableStateOf<List<BookBookmark>>(emptyList()) }
    var downloading by remember { mutableStateOf(false) }

    var showToc by remember { mutableStateOf(false) }
    var showSidebar by remember { mutableStateOf(false) }
    var activePanel by remember { mutableStateOf("metadata") }
    var isFullscreen by remember { mutableStateOf(false) }

    val format = book?.fileFormat?.uppercase().orEmpty()
    val fileUrl = book?.fileUrl
    val readable = format in LIBRARY_READABLE_FORMATS && !fileUrl.isNullOrBlank()
    val txtTotalPages = remember(txtContent) { txtTotalPageCount(txtContent) }
    val txtPageText = remember(txtContent, txtPage) {
        if (txtContent.isEmpty()) {
            ""
        } else {
            val start = (txtPage * TXT_CHARS_PER_PAGE).coerceIn(0, txtContent.length)
            val end = minOf(start + TXT_CHARS_PER_PAGE, txtContent.length)
            txtContent.substring(start, end)
        }
    }
    val epubToc = epubInfo?.toc.orEmpty()
    val activeTocIndex = remember(format, epubChapter, epubToc) {
        if (format != "EPUB" || epubToc.isEmpty()) {
            -1
        } else {
            val exact = epubToc.indexOfLast { it.chapterIndex == epubChapter }
            if (exact >= 0) exact else epubToc.indexOfLast { it.chapterIndex <= epubChapter }
        }
    }
    val colors = remember(palette.bg, palette.text, palette.brand) { readerColors(palette) }
    val epubSettingsJson = remember(fontSize, lineHeight, margin, colors) {
        buildEpubSettingsJson(fontSize, lineHeight, margin, colors)
    }
    val contentReady = contentSettled && !contentLoading && !contentError && restored

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun currentCfi(): String? = when (format) {
        "TXT" -> txtPage.toString()
        "EPUB" -> if (epubRelocated && epubCfi.isNotBlank()) epubCfi else null
        "PDF" -> if (pdfPageCount > 0) pdfPage.toString() else null
        else -> null
    }

    fun currentProgress(): Int? = when (format) {
        "TXT" -> libraryPercent(txtPage, txtTotalPages)
        "EPUB" -> when {
            epubRelocated -> epubProgress
            epubInfo != null && epubInitialLocation != null -> {
                val info = epubInfo
                val loc = epubInitialLocation
                if (info != null && loc != null) epubProgressForLocation(info, loc) else null
            }
            else -> null
        }
        "PDF" -> if (pdfPageCount > 0) libraryPercent(pdfPage, pdfPageCount) else null
        else -> null
    }

    fun progressPayload(): BorrowPayload? {
        if (format == "EPUB") {
            val position = epubUserPosition ?: return null
            return BorrowPayload(cfi = position.cfi, progress = position.progress.coerceIn(0, 100))
        }
        return BorrowPayload(cfi = currentCfi() ?: return null, progress = currentProgress())
    }

    fun saveProgressNow() {
        if (!loggedIn || !restored || contentLoading || contentError || !contentSettled) return
        if (env.session.sessionGeneration != readerGeneration) return
        val payload = progressPayload()
        if (format in LIBRARY_READABLE_FORMATS) {
            RecentActivityStore.record(
                context, env, readerGeneration, "BOOK", bookId.toString(), book?.title.orEmpty(),
                progress = payload?.progress,
            )
        }
        // EPUB 未收到用户实际翻页事件时只记书名，保留 Web 端的原始 CFI。
        if (payload == null) return
        env.scope.launch {
            try {
                env.api.put<Unit, BorrowPayload>(
                    "/library/$bookId/borrow",
                    payload,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun downloadBook(title: String, url: String?, bookFormat: String?) {
        if (url.isNullOrBlank() || downloading) return
        downloading = true
        scope.launch {
            try {
                val name = saveLibraryFileToDownloads(
                    context = context,
                    cacheDir = context.cacheDir,
                    env = env,
                    url = url,
                    title = title,
                    format = bookFormat,
                )
                toast("已保存到下载目录：$name")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "下载失败")
            } finally {
                downloading = false
            }
        }
    }

    fun closeReader() {
        // 由下方 DisposableEffect 统一保存，避免关闭和页面卸载重复写入。
        onBack()
    }

    fun jumpToPdfPage(target: Int) {
        if (pdfPageCount <= 0) return
        val page = target.coerceIn(1, pdfPageCount)
        pdfPage = page
        pdfJumpTarget = page
        pdfJumpToken += 1
    }

    fun zoomPdfByStep(delta: Int) {
        if (pdfPageCount <= 0) return
        val next = ((pdfZoom + delta * 0.2f) * 100f).roundToInt() / 100f
        val clamped = next.coerceIn(0.5f, 3f)
        if (clamped == pdfZoom) return
        pdfZoom = clamped
        pdfJumpTarget = pdfPage
        pdfJumpToken += 1
    }

    fun applyPinchZoom(factor: Float) {
        val next = (pdfZoom * factor).coerceIn(0.5f, 3f)
        val rounded = (next * 100f).roundToInt() / 100f
        val clamped = rounded.coerceIn(0.5f, 3f)
        if (abs(clamped - pdfZoom) >= 0.005f) pdfZoom = clamped
    }

    fun prevPage() {
        when (format) {
            "TXT" -> if (txtPage > 0) txtPage -= 1
            "EPUB" -> epubController.evaluate("window.ihomyPrev && window.ihomyPrev();")
            "PDF" -> if (pdfPage > 1) jumpToPdfPage(pdfPage - 1)
        }
    }

    fun nextPage() {
        when (format) {
            "TXT" -> if (txtPage < txtTotalPages - 1) txtPage += 1
            "EPUB" -> epubController.evaluate("window.ihomyNext && window.ihomyNext();")
            "PDF" -> if (pdfPage < pdfPageCount) jumpToPdfPage(pdfPage + 1)
        }
    }

    fun changeFontSize(delta: Int) {
        val next = (fontSize + delta).coerceIn(12, 28)
        if (next == fontSize) return
        fontSize = next
        prefs.edit().putString(PREF_FONT_SIZE, next.toString()).apply()
    }

    fun changeLineHeight(delta: Float) {
        val next = ((lineHeight + delta) * 10f).roundToInt() / 10f
        val clamped = next.coerceIn(1.2f, 3.0f)
        if (clamped == lineHeight) return
        lineHeight = clamped
        prefs.edit().putString(PREF_LINE_HEIGHT, String.format(Locale.US, "%.1f", clamped)).apply()
    }

    fun changeMargin(delta: Int) {
        val next = (margin + delta).coerceIn(0, 100)
        if (next == margin) return
        margin = next
        prefs.edit().putString(PREF_MARGIN, next.toString()).apply()
    }

    fun toggleToc() {
        showToc = !showToc
        if (showToc) showSidebar = false
    }

    fun togglePanel(panel: String) {
        if (showSidebar && activePanel == panel) {
            showSidebar = false
        } else {
            activePanel = panel
            showSidebar = true
            showToc = false
        }
    }

    fun toggleFullscreen() {
        if (format == "PDF") {
            // Web 全屏切换后 refitPdf 会重置 PDF 缩放,并回到当前页
            pdfZoom = 1f
            pdfJumpTarget = pdfPage
            pdfJumpToken += 1
        }
        isFullscreen = !isFullscreen
    }

    fun goToToc(item: EpubTocEntry) {
        if (format == "EPUB" && epubHtmlReady) {
            val frag = JsonPrimitive(item.fragment).toString()
            epubController.evaluate("window.ihomyGoChapter && window.ihomyGoChapter(${item.chapterIndex}, $frag, 0);")
        }
        showToc = false
    }

    fun goToBookmark(bookmark: BookBookmark) {
        val cfi = bookmark.cfi.orEmpty()
        when (format) {
            "TXT" -> {
                val page = cfi.toIntOrNull()
                if (page != null) txtPage = page.coerceIn(0, txtTotalPages - 1)
            }
            "EPUB" -> {
                val info = epubInfo
                if (info != null && epubHtmlReady) {
                    val parsed = parseEpubCfiChapterOffset(info, cfi)
                    if (parsed != null) {
                        epubController.evaluate("window.ihomyGoCfi && window.ihomyGoCfi(${parsed.first}, ${parsed.second});")
                    } else {
                        toast("无法定位这条书签，已保留原位置")
                    }
                }
            }
            "PDF" -> {
                val page = cfi.toIntOrNull()
                if (page != null && pdfPageCount > 0) jumpToPdfPage(page)
            }
        }
        showSidebar = false
    }

    fun addBookmark() {
        if (!loggedIn) return
        val cfi = currentCfi().orEmpty()
        if (cfi.isBlank()) {
            toast("书签")
            return
        }
        scope.launch {
            try {
                env.api.post<Unit, BookmarkPayload>(
                    "/library/$bookId/bookmarks",
                    BookmarkPayload(cfi = cfi, label = ""),
                )
                toast("保存成功")
                try {
                    bookmarks = env.api.get<List<BookBookmark>>("/library/$bookId/bookmarks")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            }
        }
    }

    fun deleteBookmark(id: Long) {
        scope.launch {
            try {
                env.api.delete<Unit>("/library/bookmarks/$id")
                try {
                    bookmarks = env.api.get<List<BookBookmark>>("/library/$bookId/bookmarks")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(bookId, retryKey) {
        bookLoading = true
        book = null
        contentSettled = false
        contentLoading = false
        contentError = false
        restored = false
        txtContent = ""
        epubInfo = null
        epubServer = null
        epubHtmlReady = false
        epubInitialLocation = null
        val oldSession = pdfSession
        pdfSession = null
        if (oldSession != null) {
            withContext(Dispatchers.IO) { oldSession.close() }
        }
        txtPage = 0
        epubChapter = 0
        epubPage = 0
        epubPageCount = 1
        epubCfi = ""
        epubProgress = 0
        epubRelocated = false
        pdfPage = 1
        pdfPageCount = 0
        pdfZoom = 1f
        pdfJumpTarget = 1
        pdfJumpToken = 0
        showJumpDialog = false
        bookmarks = emptyList()
        val loaded = try {
            env.api.get<LibraryBook>("/library/$bookId")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        book = loaded
        bookLoading = false
    }

    LaunchedEffect(book?.id, book?.fileUrl, book?.fileFormat, contentKey) {
        val data = book ?: return@LaunchedEffect
        val bookFormat = data.fileFormat?.uppercase().orEmpty()
        val oldSession = pdfSession
        pdfSession = null
        contentError = false
        contentLoading = false
        contentSettled = false
        restored = false
        txtContent = ""
        epubInfo = null
        epubServer = null
        epubHtmlReady = false
        epubInitialLocation = null
        epubChapter = 0
        epubPage = 0
        epubPageCount = 1
        epubCfi = ""
        epubProgress = 0
        epubRelocated = false
        txtPage = 0
        pdfPage = 1
        pdfPageCount = 0
        pdfZoom = 1f
        pdfJumpTarget = 1
        pdfJumpToken = 0
        showJumpDialog = false
        bookmarks = emptyList()
        if (oldSession != null) {
            withContext(Dispatchers.IO) { oldSession.close() }
        }
        val url = data.fileUrl
        if (bookFormat !in LIBRARY_READABLE_FORMATS || url.isNullOrBlank()) {
            contentSettled = true
            return@LaunchedEffect
        }
        contentLoading = true
        try {
            val hash = url.hashCode().toString().replace("-", "n")
            when (bookFormat) {
                "TXT" -> {
                    val file = downloadLibraryFile(
                        cacheDir = context.cacheDir,
                        env = env,
                        url = url,
                        key = "book_${data.id}_$hash.txt",
                    )
                    txtContent = withContext(Dispatchers.IO) { readTxtFile(file) }
                }
                "EPUB" -> {
                    val file = downloadLibraryFile(
                        cacheDir = context.cacheDir,
                        env = env,
                        url = url,
                        key = "book_${data.id}_$hash.epub",
                    )
                    val info = loadEpubBook(context.cacheDir, file, data.id)
                    if (info.chapters.isEmpty()) {
                        contentError = true
                    } else {
                        epubInfo = info
                    }
                }
                "PDF" -> {
                    val file = downloadLibraryFile(
                        cacheDir = context.cacheDir,
                        env = env,
                        url = url,
                        key = "book_${data.id}_$hash.pdf",
                    )
                    val session = withContext(Dispatchers.IO) { PdfSession(file) }
                    if (session.pageCount <= 0) {
                        withContext(Dispatchers.IO) { session.close() }
                        contentError = true
                    } else {
                        pdfSession = session
                        pdfPageCount = session.pageCount
                        pdfPage = 1
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            contentError = true
        }
        contentLoading = false
        contentSettled = true
    }

    LaunchedEffect(bookId, contentSettled, contentKey) {
        if (!contentSettled) {
            restored = false
            return@LaunchedEffect
        }
        restored = false
        val data = book
        if (data == null) return@LaunchedEffect
        val bookFormat = data.fileFormat?.uppercase().orEmpty()
        var current: BookBorrow? = null
        if (loggedIn) {
            try {
                current = env.api.get<BookBorrow>("/library/${data.id}/borrow")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current = null
            }
        }
        if (!contentError) {
            when (bookFormat) {
                "TXT" -> {
                    val cfi = current?.cfi
                    val page = cfi?.toIntOrNull()
                    if (page != null && page >= 0) {
                        txtPage = page.coerceAtMost(txtTotalPageCount(txtContent) - 1)
                    }
                }
                "PDF" -> {
                    val page = current?.cfi?.toIntOrNull()
                    if (page != null && page >= 1 && page <= pdfPageCount) {
                        pdfPage = page
                        pdfJumpTarget = page
                    }
                }
                "EPUB" -> {
                    val info = epubInfo
                    if (info != null && info.chapters.isNotEmpty()) {
                        val location = resolveEpubLocation(info, current?.cfi, current?.progress)
                        epubInitialLocation = location
                        epubChapter = location.chapterIndex
                        epubPage = 0
                        try {
                            withContext(Dispatchers.IO) {
                                val config = buildEpubReaderConfig(
                                    info = info,
                                    location = location,
                                    fontSize = fontSize,
                                    lineHeight = lineHeight,
                                    margin = margin,
                                    colors = colors,
                                    loadingText = "加载中...",
                                )
                                val html = buildEpubReaderHtml(config, colors)
                                File(info.rootDir, EPUB_READER_ENTRY).writeText(html, Charsets.UTF_8)
                            }
                            epubServer = withContext(Dispatchers.IO) { EpubAssetServer(info) }
                            epubHtmlReady = true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            contentError = true
                        }
                    } else {
                        contentError = true
                    }
                }
            }
        }
        if (loggedIn) {
            try {
                bookmarks = env.api.get<List<BookBookmark>>("/library/${data.id}/bookmarks")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            if (current?.status != "READING") {
                try {
                    env.api.put<Unit, BorrowPayload>(
                        "/library/${data.id}/borrow",
                        BorrowPayload(status = "READING"),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
        restored = true
    }

    // 离线章节解析失败或 WebView 无法创建首屏时仍能重试或下载。
    LaunchedEffect(epubServer, epubHtmlReady, epubRelocated, contentKey) {
        if (epubHtmlReady && epubServer != null && !epubRelocated) {
            delay(20_000)
            if (!epubRelocated) contentError = true
        }
    }

    LaunchedEffect(epubSettingsJson, epubHtmlReady, epubServer) {
        if (format == "EPUB" && epubHtmlReady) {
            epubController.evaluate("window.ihomyApplySettings && window.ihomyApplySettings($epubSettingsJson);")
        }
    }

    val positionKey = when (format) {
        "TXT" -> txtPage.toString()
        "EPUB" -> epubUserPosition?.cfi.orEmpty()
        "PDF" -> if (pdfPageCount > 0) "$pdfPage/$pdfPageCount" else ""
        else -> ""
    }
    LaunchedEffect(
        bookId,
        format,
        positionKey,
        restored,
        contentSettled,
        contentLoading,
        contentError,
        epubRelocated,
    ) {
        if (
            !loggedIn || env.session.sessionGeneration != readerGeneration ||
            !restored ||
            !contentSettled ||
            contentLoading ||
            contentError ||
            format !in LIBRARY_READABLE_FORMATS
        ) {
            return@LaunchedEffect
        }
        val payload = progressPayload() ?: return@LaunchedEffect
        if (format == "EPUB") delay(500)
        try {
            env.api.put<Unit, BorrowPayload>(
                "/library/$bookId/borrow",
                payload,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    val saveLatest = rememberUpdatedState { saveProgressNow() }
    DisposableEffect(bookId) {
        onDispose {
            saveLatest.value()
            val session = pdfSession
            pdfSession = null
            if (session != null) {
                env.scope.launch(Dispatchers.IO) { session.close() }
            }
        }
    }

    BackHandler {
        if (isFullscreen) {
            toggleFullscreen()
        } else {
            closeReader()
        }
    }

    val progressPercent: Int? = if (contentReady) {
        when (format) {
            "TXT" -> if (txtContent.isNotEmpty()) libraryPercent(txtPage, txtTotalPages) else null
            "EPUB" -> currentProgress()
            "PDF" -> if (pdfPageCount > 0) libraryPercent(pdfPage, pdfPageCount) else null
            else -> null
        }
    } else {
        null
    }

    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            if (!isFullscreen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .paperSurface(palette, radius = 0),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ReaderIconButton(
                            glyph = ReaderGlyph.Menu,
                            contentDescription = "目录",
                            onClick = { toggleToc() },
                            palette = palette,
                            size = 32.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = book?.title.orEmpty(),
                            color = palette.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .epClickable(enabled = book != null) {
                                    if (showSidebar && activePanel == "metadata") {
                                        showSidebar = false
                                    } else {
                                        activePanel = "metadata"
                                        showSidebar = true
                                        showToc = false
                                    }
                                },
                        )
                        val pct = progressPercent
                        if (pct != null) {
                            Text(
                                text = "$pct%",
                                color = palette.text.copy(alpha = 0.55f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 6.dp, end = 6.dp),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (format == "PDF" && pdfPageCount > 0) {
                                Row(
                                    modifier = Modifier.padding(end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    ReaderTextButton(
                                        text = "−",
                                        onClick = { zoomPdfByStep(-1) },
                                        palette = palette,
                                        width = 30.dp,
                                        height = 32.dp,
                                        fontSize = 17.sp,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .widthIn(min = 46.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .semantics { contentDescription = "跳转页码" }
                                            .epClickable {
                                                jumpInput = pdfPage.toString()
                                                showJumpDialog = true
                                            }
                                            .padding(horizontal = 2.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "$pdfPage / $pdfPageCount",
                                            color = palette.text.copy(alpha = 0.75f),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                    ReaderTextButton(
                                        text = "+",
                                        onClick = { zoomPdfByStep(1) },
                                        palette = palette,
                                        width = 30.dp,
                                        height = 32.dp,
                                        fontSize = 17.sp,
                                    )
                                }
                            }
                            if (format == "EPUB") {
                                ReaderIconButton(
                                    glyph = ReaderGlyph.FontSettings,
                                    contentDescription = "字号",
                                    onClick = { togglePanel("settings") },
                                    palette = palette,
                                    size = 32.dp,
                                )
                            }
                            if (format == "EPUB" || format == "PDF") {
                                ReaderIconButton(
                                    glyph = ReaderGlyph.Bookmark,
                                    contentDescription = "书签",
                                    onClick = { togglePanel("bookmarks") },
                                    palette = palette,
                                    size = 32.dp,
                                )
                            }
                            ReaderIconButton(
                                glyph = ReaderGlyph.Plus,
                                contentDescription = "添加书签",
                                onClick = { addBookmark() },
                                palette = palette,
                                size = 32.dp,
                            )
                            ReaderIconButton(
                                glyph = if (isFullscreen) ReaderGlyph.ExitFullscreen else ReaderGlyph.Fullscreen,
                                contentDescription = if (isFullscreen) "退出全屏" else "全屏",
                                onClick = { toggleFullscreen() },
                                palette = palette,
                                size = 32.dp,
                            )
                            ReaderIconButton(
                                glyph = ReaderGlyph.Close,
                                contentDescription = "关闭",
                                onClick = { closeReader() },
                                palette = palette,
                                size = 32.dp,
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border))
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val phoneDrawerWidth = minOf(maxWidth * 0.8f, 300.dp)
                Row(Modifier.fillMaxSize()) {
                    if (isTablet && showToc && !isFullscreen) {
                        ReaderTocDrawer(
                            items = epubToc,
                            activeIndex = activeTocIndex,
                            palette = palette,
                            onSelect = { item -> goToToc(item) },
                            modifier = Modifier.width(240.dp).fillMaxHeight(),
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border))
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val data = book
                        when {
                            bookLoading -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingState()
                            }
                            data == null -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                ErrorState(message = "加载失败", onRetry = { retryKey += 1 })
                            }
                            !readable -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                ReaderEmptyContent(
                                    palette = palette,
                                    hint = "该格式不支持在线阅读，请下载",
                                    canDownload = !fileUrl.isNullOrBlank(),
                                    downloading = downloading,
                                    onDownload = { downloadBook(data.title, fileUrl, data.fileFormat) },
                                )
                            }
                            !contentSettled || contentLoading -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingState()
                            }
                            contentError -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(24.dp),
                                ) {
                                    Text(
                                        text = "加载失败",
                                        color = palette.danger,
                                        fontSize = 14.sp,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        EpButton(text = "重试", onClick = { contentKey += 1 })
                                        if (!fileUrl.isNullOrBlank()) {
                                            EpButton(
                                                text = "下载",
                                                onClick = { downloadBook(data.title, fileUrl, data.fileFormat) },
                                                kind = EpButtonKind.Primary,
                                                loading = downloading,
                                            )
                                        }
                                    }
                                }
                            }
                            !restored -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingState()
                            }
                            format == "TXT" -> {
                                if (txtContent.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ReaderEmptyContent(
                                            palette = palette,
                                            hint = "暂无内容",
                                            canDownload = !fileUrl.isNullOrBlank(),
                                            downloading = downloading,
                                            onDownload = { downloadBook(data.title, fileUrl, data.fileFormat) },
                                        )
                                    }
                                } else {
                                    ReaderTxtPage(
                                        pageKey = "TXT:$txtPage",
                                        text = txtPageText,
                                        fontSize = fontSize,
                                        lineHeight = lineHeight,
                                        margin = margin,
                                        palette = palette,
                                        onPrev = { prevPage() },
                                        onNext = { nextPage() },
                                    )
                                }
                            }
                            format == "EPUB" -> {
                                val server = epubServer
                                if (!epubHtmlReady || server == null) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LoadingState()
                                    }
                                } else {
                                    key(bookId, contentKey, epubHtmlReady) {
                                        EpubReaderView(
                                            server = server,
                                            controller = epubController,
                                            palette = palette,
                                            onBridge = { message ->
                                                if (message.type == "relocate") {
                                                    val info = epubInfo
                                                    val chapterCount = info?.chapters?.size ?: 0
                                                    if (chapterCount > 0) {
                                                        epubChapter = message.chapter.coerceIn(0, chapterCount - 1)
                                                    } else {
                                                        epubChapter = message.chapter.coerceAtLeast(0)
                                                    }
                                                    epubPage = message.page.coerceAtLeast(0)
                                                    epubPageCount = message.pageCount.coerceAtLeast(1)
                                                    epubCfi = message.cfi
                                                    epubProgress = message.progress.coerceIn(0, 100)
                                                    epubRelocated = true
                                                    if (message.userNavigation && message.cfi.isNotBlank()) {
                                                        epubUserPosition = message
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            format == "PDF" -> {
                                val session = pdfSession
                                if (session == null || pdfPageCount <= 0) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LoadingState()
                                    }
                                } else {
                                    PdfReaderContent(
                                        session = session,
                                        initialPage = pdfPage,
                                        zoom = pdfZoom,
                                        palette = palette,
                                        jumpTarget = pdfJumpTarget,
                                        jumpToken = pdfJumpToken,
                                        onPageChange = { page -> pdfPage = page },
                                        onZoomFactor = { factor -> applyPinchZoom(factor) },
                                        onPinchEnd = {
                                            pdfJumpTarget = pdfPage
                                            pdfJumpToken += 1
                                        },
                                    )
                                }
                            }
                            else -> Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                ReaderEmptyContent(
                                    palette = palette,
                                    hint = "该格式不支持在线阅读，请下载",
                                    canDownload = !fileUrl.isNullOrBlank(),
                                    downloading = downloading,
                                    onDownload = { downloadBook(data.title, fileUrl, data.fileFormat) },
                                )
                            }
                        }

                        val showNavArrows = !bookLoading &&
                            data != null &&
                            readable &&
                            contentSettled &&
                            !contentLoading &&
                            !contentError &&
                            restored &&
                            (
                                (format == "TXT" && txtContent.isNotEmpty()) ||
                                    (format == "EPUB" && epubHtmlReady) ||
                                    (format == "PDF" && pdfSession != null && pdfPageCount > 0)
                                )
                        if (showNavArrows) {
                            ReaderNavArrow(
                                left = true,
                                onClick = { prevPage() },
                                palette = palette,
                                modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                            )
                            ReaderNavArrow(
                                left = false,
                                onClick = { nextPage() },
                                palette = palette,
                                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
                            )
                        }
                    }

                    if (isTablet && showSidebar && !isFullscreen) {
                        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border))
                        ReaderSideDrawer(
                            panel = activePanel,
                            book = book,
                            bookmarks = bookmarks,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            margin = margin,
                            palette = palette,
                            onFontSizeDelta = { delta -> changeFontSize(delta) },
                            onLineHeightDelta = { delta -> changeLineHeight(delta) },
                            onMarginDelta = { delta -> changeMargin(delta) },
                            onDeleteBookmark = { id -> deleteBookmark(id) },
                            onGoBookmark = { bookmark -> goToBookmark(bookmark) },
                            modifier = Modifier.width(260.dp).fillMaxHeight(),
                        )
                    }
                }

                if (!isTablet && showToc && !isFullscreen) {
                    ReaderTocDrawer(
                        items = epubToc,
                        activeIndex = activeTocIndex,
                        palette = palette,
                        onSelect = { item -> goToToc(item) },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(phoneDrawerWidth)
                            .fillMaxHeight()
                            .shadow(6.dp),
                    )
                }
                if (!isTablet && showSidebar && !isFullscreen) {
                    ReaderSideDrawer(
                        panel = activePanel,
                        book = book,
                        bookmarks = bookmarks,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        margin = margin,
                        palette = palette,
                        onFontSizeDelta = { delta -> changeFontSize(delta) },
                        onLineHeightDelta = { delta -> changeLineHeight(delta) },
                        onMarginDelta = { delta -> changeMargin(delta) },
                        onDeleteBookmark = { id -> deleteBookmark(id) },
                        onGoBookmark = { bookmark -> goToBookmark(bookmark) },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(phoneDrawerWidth)
                            .fillMaxHeight()
                            .shadow(6.dp),
                    )
                }
            }
        }

        if (isFullscreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 16.dp, end = 16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .semantics { contentDescription = "关闭" }
                    .epClickable { closeReader() },
                contentAlignment = Alignment.Center,
            ) {
                ReaderGlyphIcon(
                    glyph = ReaderGlyph.Close,
                    tint = Color.White,
                    size = 20.dp,
                    strokeWidth = 2f,
                )
            }
        }
    }

    if (showJumpDialog) {
        EpDialog(
            title = "跳转页码",
            onDismiss = { showJumpDialog = false },
            width = 320.dp,
            footer = {
                EpButton(
                    text = "取消",
                    onClick = { showJumpDialog = false },
                    kind = EpButtonKind.Text,
                )
                EpButton(
                    text = "确定",
                    onClick = {
                        val target = jumpInput.toIntOrNull() ?: pdfPage
                        jumpToPdfPage(target)
                        showJumpDialog = false
                    },
                    kind = EpButtonKind.Primary,
                )
            },
        ) {
            EpInput(
                value = jumpInput,
                onValueChange = { next -> jumpInput = next.filter(Char::isDigit).take(6) },
                placeholder = "输入页码",
                keyboardType = KeyboardType.Number,
                onSubmit = {
                    val target = jumpInput.toIntOrNull() ?: pdfPage
                    jumpToPdfPage(target)
                    showJumpDialog = false
                },
            )
        }
    }
}

@Composable
private fun ReaderEmptyContent(
    palette: Palette,
    hint: String,
    canDownload: Boolean,
    downloading: Boolean,
    onDownload: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(24.dp),
    ) {
        Text(
            text = hint,
            color = palette.text.copy(alpha = 0.6f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        if (canDownload) {
            EpButton(
                text = "下载",
                onClick = onDownload,
                kind = EpButtonKind.Primary,
                loading = downloading,
            )
        }
    }
}

/** 只为独立测试包检查实际章节，日志不含书名、位置、段落或网址。 */
private fun confirmEpubFrame(view: WebView, dark: Boolean) {
    if (!view.isAttachedToWindow || !view.isShown) return
    view.evaluateJavascript(
        """(() => {
            const frame = document.getElementById('frame');
            if (!frame || frame.clientHeight < 120 || frame.clientWidth < 120) return false;
            if (getComputedStyle(frame).visibility !== 'visible') return false;
            const body = frame.contentDocument?.body;
            if (!body || !body.innerText.trim()) return false;
            const range = frame.contentDocument.createRange();
            range.selectNodeContents(body);
            return [...range.getClientRects()].some(rect =>
                rect.width > 0 && rect.height > 0 && rect.bottom > 0 && rect.top < frame.clientHeight &&
                rect.right > 0 && rect.left < frame.clientWidth);
        })()""".trimIndent(),
    ) { result ->
        if (result == "true" && view.isAttachedToWindow) {
            val mode = if (dark) "dusk" else "dawn"
            android.util.Log.i("IhomyLayout", "${android.os.SystemClock.elapsedRealtime()} $mode /library/reader visible")
        }
    }
}

@Composable
private fun EpubReaderView(
    server: EpubAssetServer,
    controller: EpubWebController,
    palette: Palette,
    onBridge: (EpubBridgeMessage) -> Unit,
) {
    val bridgeState = rememberUpdatedState(onBridge)
    val isDark = rememberUpdatedState(palette.isDark)
    val webViewHolder = remember { mutableStateOf<WebView?>(null) }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                // 使用真实的阅读区约束。WRAP_CONTENT 在部分系统 WebView 会把百分比高度算为零。
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.setSupportZoom(false)
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.textZoom = 100
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setBackgroundColor(palette.bg.toArgb())
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val uri = request?.url ?: return null
                        val scheme = uri.scheme?.lowercase(Locale.ROOT)
                        if (scheme == "data" || scheme == "blob" || scheme == "about") return null
                        return server.intercept(uri)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val uri = request?.url ?: return true
                        if (uri.host.equals(EPUB_READER_HOST, ignoreCase = true)) return false
                        openExternalUrl(ctx, uri.toString())
                        return true
                    }
                }
                val hostView = this
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun onMessage(raw: String?) {
                        val message = raw?.let { parseEpubBridgeMessage(it) } ?: return
                        hostView.post {
                            if (message.type == "external") {
                                openExternalUrl(ctx, message.url)
                            } else if (message.type == "relocate") {
                                bridgeState.value(message)
                                if (BuildConfig.DEBUG && BuildConfig.APPLICATION_ID == "top.ihomy.app.reviews26") {
                                    confirmEpubFrame(hostView, isDark.value)
                                }
                            }
                        }
                    }
                }, "IhomyEpub")
                controller.webView = this
                controller.destroyed = false
                webViewHolder.value = this
                doOnLayout {
                    if (controller.webView === hostView && !controller.destroyed) {
                        hostView.loadUrl("https://$EPUB_READER_HOST/$EPUB_READER_ENTRY")
                    }
                }
            }
        },
        update = { view ->
            view.setBackgroundColor(palette.bg.toArgb())
            controller.webView = view
            controller.destroyed = false
            webViewHolder.value = view
        },
        modifier = Modifier.fillMaxSize(),
    )

    DisposableEffect(controller, server) {
        onDispose {
            val view = webViewHolder.value
            webViewHolder.value = null
            if (view != null) {
                if (controller.webView === view) {
                    controller.webView = null
                    controller.destroyed = true
                }
                runCatching { view.stopLoading() }
                runCatching { view.removeJavascriptInterface("IhomyEpub") }
                runCatching { view.destroy() }
            }
        }
    }
}

@Composable
private fun ReaderTxtPage(
    pageKey: Any,
    text: String,
    fontSize: Int,
    lineHeight: Float,
    margin: Int,
    palette: Palette,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val scroll = rememberScrollState()
    val currentPrev by rememberUpdatedState(onPrev)
    val currentNext by rememberUpdatedState(onNext)
    LaunchedEffect(pageKey) {
        scroll.scrollTo(0)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val width = size.width.toFloat()
                    if (width <= 0f) return@detectTapGestures
                    if (offset.x < width * 0.3f) {
                        currentPrev()
                    } else if (offset.x > width * 0.7f) {
                        currentNext()
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = margin.dp),
        ) {
            Text(
                text = text,
                color = palette.text,
                fontSize = fontSize.sp,
                lineHeight = (fontSize * lineHeight).sp,
            )
        }
    }
}

@Composable
private fun PdfReaderContent(
    session: PdfSession,
    initialPage: Int,
    zoom: Float,
    palette: Palette,
    jumpTarget: Int,
    jumpToken: Int,
    onPageChange: (Int) -> Unit,
    onZoomFactor: (Float) -> Unit,
    onPinchEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val pageCount = session.pageCount
    val cache = remember(session) { PdfRenderCache(session, maxEntries = 6) }
    val listState = remember(session) {
        LazyListState(
            firstVisibleItemIndex = (initialPage - 1).coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
        )
    }
    val zoomFactorState = rememberUpdatedState(onZoomFactor)
    val pinchEndState = rememberUpdatedState(onPinchEnd)
    val pageChangeState = rememberUpdatedState(onPageChange)
    val hScroll = rememberScrollState()

    DisposableEffect(session) {
        onDispose { cache.clear() }
    }

    LaunchedEffect(jumpToken) {
        if (jumpToken > 0 && pageCount > 0) {
            listState.scrollToItem((jumpTarget - 1).coerceIn(0, pageCount - 1))
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) {
                null
            } else {
                val probe = info.viewportStartOffset + info.viewportSize.height / 3
                var current = visible.first().index
                for (item in visible) {
                    if (item.offset <= probe) current = item.index else break
                }
                current + 1
            }
        }
            .filterNotNull()
            .distinctUntilChanged()
            .collectLatest { target ->
                delay(150)
                pageChangeState.value(target)
            }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg2)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var pinchActive = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            val factor = event.calculateZoom()
                            if (factor != 1f) {
                                zoomFactorState.value(factor)
                                pinchActive = true
                            }
                            event.changes.forEach { change -> if (change.pressed) change.consume() }
                        } else if (pressedCount == 0) {
                            break
                        } else if (pinchActive) {
                            event.changes.forEach { change -> if (change.pressed) change.consume() }
                        }
                    }
                    if (pinchActive) pinchEndState.value()
                }
            },
    ) {
        val fitWidth = (maxWidth - 40.dp).coerceAtLeast(80.dp)
        val pageWidth = fitWidth * zoom
        val contentWidth = maxOf(maxWidth, pageWidth + 32.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll),
        ) {
            Box(
                modifier = Modifier
                    .width(contentWidth)
                    .fillMaxHeight(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    itemsIndexed(session.pageSizes) { index, size ->
                        val ratio = size.second.toFloat() / size.first.coerceAtLeast(1).toFloat()
                        val pageHeight = pageWidth * ratio.coerceAtLeast(0.05f)
                        PdfPageItem(
                            cache = cache,
                            pageIndex = index,
                            width = pageWidth,
                            height = pageHeight,
                            density = density,
                            palette = palette,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageItem(
    cache: PdfRenderCache,
    pageIndex: Int,
    width: Dp,
    height: Dp,
    density: Density,
    palette: Palette,
) {
    val targetPx = with(density) { width.roundToPx() }.coerceIn(120, 2800)
    var bitmap by remember(pageIndex, targetPx) {
        mutableStateOf(cache.get(pageIndex, targetPx))
    }
    var failed by remember(pageIndex, targetPx) { mutableStateOf(false) }

    LaunchedEffect(pageIndex, targetPx) {
        if (bitmap != null) return@LaunchedEffect
        failed = false
        val rendered = withContext(Dispatchers.IO) {
            try {
                cache.getOrRender(pageIndex, targetPx)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (rendered != null) {
            bitmap = rendered
        } else {
            failed = true
        }
    }

    Box(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .shadow(6.dp, RoundedCornerShape(2.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "第 ${pageIndex + 1} 页",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (failed) {
                Text(
                    text = "加载失败",
                    color = palette.text.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun ReaderTocDrawer(
    items: List<EpubTocEntry>,
    activeIndex: Int,
    palette: Palette,
    onSelect: (EpubTocEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .background(palette.bg)
            .verticalScroll(scroll)
            .padding(10.dp),
    ) {
        ReaderDrawerHead(text = "目录", palette = palette)
        if (items.isEmpty()) {
            Text(
                text = "暂无数据",
                color = palette.text.copy(alpha = 0.5f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
            )
        } else {
            items.forEachIndexed { index, item ->
                val active = index == activeIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 1.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) palette.brand.copy(alpha = 0.12f) else Color.Transparent)
                        .epClickable { onSelect(item) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.depth > 0) {
                        Spacer(Modifier.width((item.depth * 12).dp))
                    }
                    Text(
                        text = item.label,
                        color = if (active) palette.brand else palette.text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSideDrawer(
    panel: String,
    book: LibraryBook?,
    bookmarks: List<BookBookmark>,
    fontSize: Int,
    lineHeight: Float,
    margin: Int,
    palette: Palette,
    onFontSizeDelta: (Int) -> Unit,
    onLineHeightDelta: (Float) -> Unit,
    onMarginDelta: (Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onGoBookmark: (BookBookmark) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .background(palette.bg)
            .verticalScroll(scroll)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (panel) {
            "settings" -> {
                ReaderDrawerHead(text = "字号", palette = palette)
                ReaderSettingRow(label = "字号", palette = palette) {
                    ReaderTextButton(
                        text = "A-",
                        onClick = { onFontSizeDelta(-1) },
                        palette = palette,
                        width = 26.dp,
                        height = 26.dp,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "${fontSize}px",
                        color = palette.text,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                    ReaderTextButton(
                        text = "A+",
                        onClick = { onFontSizeDelta(1) },
                        palette = palette,
                        width = 26.dp,
                        height = 26.dp,
                        fontSize = 12.sp,
                    )
                }
                ReaderSettingRow(label = "行间距", palette = palette) {
                    ReaderTextButton(
                        text = "−",
                        onClick = { onLineHeightDelta(-0.1f) },
                        palette = palette,
                        width = 26.dp,
                        height = 26.dp,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", lineHeight),
                        color = palette.text,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                    ReaderTextButton(
                        text = "+",
                        onClick = { onLineHeightDelta(0.1f) },
                        palette = palette,
                        width = 26.dp,
                        height = 26.dp,
                        fontSize = 12.sp,
                    )
                }
                ReaderSettingRow(label = "页边距", palette = palette) {
                    ReaderTextButton(
                        text = "−",
                        onClick = { onMarginDelta(-10) },
                        palette = palette,
                        width = 26.dp,
                        height = 26.dp,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "${margin}px",
                        color = palette.text,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                    ReaderTextButton(
                        text = "+",
                        onClick = { onMarginDelta(10) },
                        palette = palette,
                        width = 26.dp,
                        height = 26.dp,
                        fontSize = 12.sp,
                    )
                }
            }
            "bookmarks" -> {
                ReaderDrawerHead(text = "书签", palette = palette)
                if (bookmarks.isEmpty()) {
                    Text(
                        text = "暂无数据",
                        color = palette.text.copy(alpha = 0.5f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        bookmarks.forEach { bookmark ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .epClickable { onGoBookmark(bookmark) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = bookmark.label?.takeIf { it.isNotBlank() } ?: "书签",
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .semantics { contentDescription = "删除书签" }
                                        .epClickable { onDeleteBookmark(bookmark.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ReaderGlyphIcon(
                                        glyph = ReaderGlyph.Trash,
                                        tint = palette.text.copy(alpha = 0.5f),
                                        size = 12.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                ReaderDrawerHead(text = "元数据", palette = palette)
                ReaderMetaItem(label = "书名", value = book?.title.orEmpty(), palette = palette)
                if (!book?.author.isNullOrBlank()) {
                    ReaderMetaItem(label = "作者", value = book?.author.orEmpty(), palette = palette)
                }
                ReaderMetaItem(label = "格式", value = book?.fileFormat.orEmpty(), palette = palette)
                val sizeText = libraryFormatSize(book?.fileSize)
                if (sizeText.isNotEmpty()) {
                    // Web 元数据面板此处误用了 library.pageMargin(页边距),保持 1:1
                    ReaderMetaItem(label = "页边距", value = sizeText, palette = palette)
                }
                val categoryCount = book?.categoryIds?.size ?: 0
                ReaderMetaItem(
                    label = "所属分类",
                    value = if (categoryCount > 0) "$categoryCount 所属分类" else "未分类",
                    palette = palette,
                )
            }
        }
    }
}

@Composable
private fun ReaderDrawerHead(text: String, palette: Palette) {
    Text(
        text = text,
        color = palette.text.copy(alpha = 0.7f),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun ReaderSettingRow(
    label: String,
    palette: Palette,
    controls: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = palette.text,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            controls()
        }
    }
}

@Composable
private fun ReaderMetaItem(label: String, value: String, palette: Palette) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            color = palette.text.copy(alpha = 0.5f),
            fontSize = 11.sp,
        )
        Text(
            text = value,
            color = palette.text,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun ReaderIconButton(
    glyph: ReaderGlyph,
    contentDescription: String,
    onClick: () -> Unit,
    palette: Palette,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    strokeWidth: Float = 1.8f,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .semantics { this.contentDescription = contentDescription }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ReaderGlyphIcon(
            glyph = glyph,
            tint = palette.text,
            size = iconSize,
            strokeWidth = strokeWidth,
        )
    }
}

@Composable
private fun ReaderTextButton(
    text: String,
    onClick: () -> Unit,
    palette: Palette,
    modifier: Modifier = Modifier,
    width: Dp = 30.dp,
    height: Dp = 32.dp,
    fontSize: TextUnit = 16.sp,
) {
    Box(
        modifier = modifier
            .size(width, height)
            .clip(RoundedCornerShape(8.dp))
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = palette.text,
            fontSize = fontSize,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReaderNavArrow(
    left: Boolean,
    onClick: () -> Unit,
    palette: Palette,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(40.dp)
            .height(60.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.brand.copy(alpha = 0.08f))
            .semantics { contentDescription = if (left) "上一页" else "下一页" }
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ReaderGlyphIcon(
            glyph = if (left) ReaderGlyph.ChevronLeft else ReaderGlyph.ChevronRight,
            tint = palette.text.copy(alpha = 0.65f),
            size = 24.dp,
            strokeWidth = 1.5f,
        )
    }
}

private enum class ReaderGlyph {
    Menu,
    FontSettings,
    Bookmark,
    Plus,
    Fullscreen,
    ExitFullscreen,
    Close,
    Trash,
    ChevronLeft,
    ChevronRight,
}

@Composable
private fun ReaderGlyphIcon(
    glyph: ReaderGlyph,
    tint: Color,
    size: Dp = 18.dp,
    strokeWidth: Float = 1.8f,
) {
    Canvas(modifier = Modifier.size(size)) {
        val factor = this.size.minDimension / 24f
        scale(factor, factor, pivot = Offset.Zero) {
            when (glyph) {
                ReaderGlyph.Menu -> {
                    readerLine(tint, strokeWidth, 3f, 6f, 21f, 6f)
                    readerLine(tint, strokeWidth, 3f, 12f, 21f, 12f)
                    readerLine(tint, strokeWidth, 3f, 18f, 21f, 18f)
                }
                ReaderGlyph.Close -> {
                    readerLine(tint, strokeWidth, 18f, 6f, 6f, 18f)
                    readerLine(tint, strokeWidth, 6f, 6f, 18f, 18f)
                }
                ReaderGlyph.Plus -> {
                    readerLine(tint, strokeWidth, 12f, 5f, 12f, 19f)
                    readerLine(tint, strokeWidth, 5f, 12f, 19f, 12f)
                }
                ReaderGlyph.ChevronLeft -> readerPath(
                    tint,
                    strokeWidth,
                    Path().apply {
                        moveTo(15f, 18f)
                        lineTo(9f, 12f)
                        lineTo(15f, 6f)
                    },
                )
                ReaderGlyph.ChevronRight -> readerPath(
                    tint,
                    strokeWidth,
                    Path().apply {
                        moveTo(9f, 18f)
                        lineTo(15f, 12f)
                        lineTo(9f, 6f)
                    },
                )
                ReaderGlyph.FontSettings -> readerPath(
                    tint,
                    strokeWidth,
                    Path().apply {
                        moveTo(4f, 7f)
                        lineTo(4f, 4f)
                        lineTo(20f, 4f)
                        lineTo(20f, 7f)
                        moveTo(9f, 20f)
                        lineTo(15f, 20f)
                        moveTo(12f, 4f)
                        lineTo(12f, 20f)
                    },
                )
                ReaderGlyph.Bookmark -> readerPath(
                    tint,
                    strokeWidth,
                    Path().apply {
                        moveTo(19f, 21f)
                        lineTo(12f, 16f)
                        lineTo(5f, 21f)
                        lineTo(5f, 5f)
                        quadraticBezierTo(5f, 3f, 7f, 3f)
                        lineTo(17f, 3f)
                        quadraticBezierTo(19f, 3f, 19f, 5f)
                        close()
                    },
                )
                ReaderGlyph.Fullscreen -> readerPath(
                    tint,
                    strokeWidth,
                    Path().apply {
                        moveTo(8f, 3f)
                        lineTo(5f, 3f)
                        quadraticBezierTo(3f, 3f, 3f, 5f)
                        lineTo(3f, 8f)
                        moveTo(21f, 8f)
                        lineTo(21f, 5f)
                        quadraticBezierTo(21f, 3f, 19f, 3f)
                        lineTo(16f, 3f)
                        moveTo(3f, 16f)
                        lineTo(3f, 19f)
                        quadraticBezierTo(3f, 21f, 5f, 21f)
                        lineTo(8f, 21f)
                        moveTo(16f, 21f)
                        lineTo(19f, 21f)
                        quadraticBezierTo(21f, 21f, 21f, 19f)
                        lineTo(21f, 16f)
                    },
                )
                ReaderGlyph.ExitFullscreen -> readerPath(
                    tint,
                    strokeWidth,
                    Path().apply {
                        moveTo(8f, 3f)
                        lineTo(8f, 6f)
                        quadraticBezierTo(8f, 8f, 6f, 8f)
                        lineTo(3f, 8f)
                        moveTo(21f, 8f)
                        lineTo(18f, 8f)
                        quadraticBezierTo(16f, 8f, 16f, 6f)
                        lineTo(16f, 3f)
                        moveTo(3f, 16f)
                        lineTo(6f, 16f)
                        quadraticBezierTo(8f, 16f, 8f, 18f)
                        lineTo(8f, 21f)
                        moveTo(16f, 21f)
                        lineTo(16f, 18f)
                        quadraticBezierTo(16f, 16f, 18f, 16f)
                        lineTo(21f, 16f)
                    },
                )
                ReaderGlyph.Trash -> {
                    readerLine(tint, strokeWidth, 3f, 6f, 21f, 6f)
                    readerPath(
                        tint,
                        strokeWidth,
                        Path().apply {
                            moveTo(19f, 6f)
                            lineTo(19f, 20f)
                            quadraticBezierTo(19f, 22f, 17f, 22f)
                            lineTo(7f, 22f)
                            quadraticBezierTo(5f, 22f, 5f, 20f)
                            lineTo(5f, 6f)
                        },
                    )
                }
            }
        }
    }
}

private fun DrawScope.readerLine(
    tint: Color,
    strokeWidth: Float,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
) {
    drawLine(
        color = tint,
        start = Offset(x1, y1),
        end = Offset(x2, y2),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.readerPath(tint: Color, strokeWidth: Float, path: Path) {
    drawPath(
        path = path,
        color = tint,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}
