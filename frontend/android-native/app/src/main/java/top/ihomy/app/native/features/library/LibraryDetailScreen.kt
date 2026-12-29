package top.ihomy.app.nativeclient.features.library

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

@Suppress("UNUSED_PARAMETER")
@Composable
fun LibraryDetailScreen(
    bookId: Long,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onRead: () -> Unit,
    onEdit: () -> Unit,
) {
    val env = LocalEnvironment.current
    val isTablet = LocalDeviceLayout.current.isTablet
    var categories by remember { mutableStateOf<List<LibraryCategory>>(emptyList()) }

    LaunchedEffect(Unit) {
        try {
            categories = env.api.get<List<LibraryCategory>>("/library/categories")
        } catch (_: Exception) {
        }
    }

    EpScaffold(
        title = "详情",
        onBack = onBack,
    ) {
        EpCard(
            padding = PaddingValues(
                horizontal = if (isTablet) 24.dp else 16.dp,
                vertical = if (isTablet) 20.dp else 16.dp,
            ),
            radius = 14.dp,
        ) {
            LibraryDetailPanel(
                bookId = bookId,
                categories = categories,
                onRead = onRead,
                onEdit = onEdit,
            )
        }
    }
}

/**
 * 图书详情主体:详情页与平板书架右侧详情栏共用。
 * 对齐 Web LibraryDetailBody.vue:封面、标题/作者/格式/大小/浏览/标签/日期、简介、分类与操作按钮。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryDetailPanel(
    bookId: Long,
    categories: List<LibraryCategory>,
    onRead: () -> Unit,
    onEdit: () -> Unit,
    inline: Boolean = false,
    onClose: (() -> Unit)? = null,
    onUpdated: () -> Unit = {},
    refreshKey: Int = 0,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val userId = env.session.currentUserSnapshot()?.id

    var book by remember { mutableStateOf<LibraryBook?>(null) }
    var borrow by remember { mutableStateOf<BookBorrow?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadErrorMessage by remember { mutableStateOf("加载失败") }
    var savingStatus by remember { mutableStateOf(false) }
    var coverFailed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var downloading by remember { mutableStateOf(false) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun downloadBook(book: LibraryBook) {
        val url = book.fileUrl
        if (url.isNullOrBlank() || downloading) return
        downloading = true
        scope.launch {
            try {
                val name = saveLibraryFileToDownloads(
                    context = context,
                    cacheDir = context.cacheDir,
                    env = env,
                    url = url,
                    title = book.title,
                    format = book.fileFormat,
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

    LaunchedEffect(bookId, refreshKey, reloadKey) {
        loading = true
        borrow = null
        coverFailed = false
        try {
            book = env.api.get<LibraryBook>("/library/$bookId")
        } catch (e: Exception) {
            book = null
            loadErrorMessage = when (val err = e as? ApiError) {
                is ApiError.Http -> if (err.status == 404) "图书不存在或无权查看" else "加载失败"
                is ApiError.Business -> if (err.code == 404) "图书不存在或无权查看" else "加载失败"
                else -> "加载失败"
            }
            loading = false
            return@LaunchedEffect
        }
        borrow = if (loggedIn) {
            runCatching { env.api.get<BookBorrow>("/library/$bookId/borrow") }.getOrNull()
        } else {
            null
        }
        loading = false
    }

    fun cycleBorrowStatus() {
        if (!loggedIn || savingStatus) return
        val next = when (borrow?.status) {
            "WANT_READ" -> "READING"
            "READING" -> "FINISHED"
            "FINISHED" -> "READING"
            else -> "WANT_READ"
        }
        savingStatus = true
        scope.launch {
            try {
                val updated = env.api.put<BookBorrow, BorrowPayload>(
                    "/library/$bookId/borrow",
                    BorrowPayload(status = next),
                )
                borrow = updated
                toast(
                    when (next) {
                        "READING" -> "已记录阅读状态"
                        "FINISHED" -> "已标记为已读完"
                        else -> "保存成功"
                    },
                )
                onUpdated()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingStatus = false
            }
        }
    }

    if (loading) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            LoadingState()
        }
        return
    }

    val data = book
    if (data == null) {
        ErrorState(message = loadErrorMessage, onRetry = { reloadKey += 1 })
        return
    }

    val format = data.fileFormat?.uppercase().orEmpty()
    val readable = libraryCanReadOnline(data)
    val canEdit = libraryCanEdit(data, loggedIn, isOwner, userId)
    val borrowLabel = when (borrow?.status) {
        "WANT_READ" -> "开始阅读"
        "READING" -> "标为已读"
        "FINISHED" -> "重读"
        else -> "想读"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (inline) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "详情",
                    color = palette.text2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (onClose != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.size(13.dp)) {
                            val stroke = 1.8.dp.toPx()
                            drawLine(
                                color = palette.text3,
                                start = androidx.compose.ui.geometry.Offset(0f, 0f),
                                end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                                strokeWidth = stroke,
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                            drawLine(
                                color = palette.text3,
                                start = androidx.compose.ui.geometry.Offset(size.width, 0f),
                                end = androidx.compose.ui.geometry.Offset(0f, size.height),
                                strokeWidth = stroke,
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val coverShape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .height(124.dp)
                    .clip(coverShape)
                    .background(palette.brand.copy(alpha = 0.10f))
                    .border(1.dp, palette.border, coverShape),
                contentAlignment = Alignment.Center,
            ) {
                val cover = AppConfig.fileUrl(data.coverUrl)
                if (cover != null && !coverFailed) {
                    AsyncImage(
                        model = cover,
                        contentDescription = data.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                        onError = { coverFailed = true },
                    )
                } else {
                    LibraryBookGlyph(tint = palette.brand, size = 38.dp)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = data.title,
                    color = palette.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 26.sp,
                )
                if (!data.author.isNullOrBlank()) {
                    Text(text = data.author, color = palette.text2, fontSize = 14.sp)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (format.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.brand.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = format,
                                color = palette.brand,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    val sizeText = libraryFormatSize(data.fileSize)
                    if (sizeText.isNotEmpty()) {
                        Text(text = sizeText, color = palette.text3, fontSize = 12.sp)
                    }
                }
                Text(
                    text = "${data.viewCount ?: 0} 次浏览",
                    color = palette.text3,
                    fontSize = 12.sp,
                )
                val tags = libraryTags(data.tags)
                if (tags.isNotEmpty()) {
                    Text(
                        text = tags.joinToString(" ") { "#$it" },
                        color = palette.text2,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
                val date = libraryFormatDate(data.createdAt)
                if (date.isNotEmpty()) {
                    Text(text = date, color = palette.text3, fontSize = 12.sp)
                }
            }
        }

        if (!data.description.isNullOrBlank()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text = "简介", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = data.description,
                    color = palette.text2,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = "所属分类", color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val categoryNames = data.categoryIds.orEmpty()
                .map { libraryCategoryName(categories, it) }
                .filter { it.isNotBlank() }
            if (categoryNames.isEmpty()) {
                Text(text = "未分类", color = palette.text3, fontSize = 13.sp)
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categoryNames.forEach { name ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.card2)
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text(text = name, color = palette.text2, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (readable) {
                EpButton(text = "在线阅读", onClick = onRead, kind = EpButtonKind.Primary)
            }
            val fileUrl = data.fileUrl
            if (!fileUrl.isNullOrBlank()) {
                EpButton(text = "下载", onClick = { downloadBook(data) }, loading = downloading)
            }
            if (loggedIn) {
                if (!data.readOnly) top.ihomy.app.nativeclient.features.touch.TouchBind("BOOK", bookId.toString())
                EpButton(text = borrowLabel, onClick = { cycleBorrowStatus() }, loading = savingStatus)
            }
            if (canEdit) {
                EpButton(text = "编辑", onClick = onEdit)
            }
        }
    }
}
