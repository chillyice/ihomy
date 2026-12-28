package top.ihomy.app.nativeclient.features.blog

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.features.settings.ContentReportButton
import top.ihomy.app.nativeclient.features.home.RecentActivityStore
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.design.paperSurface
import top.ihomy.app.nativeclient.core.models.BlogItem
import top.ihomy.app.nativeclient.core.models.CommentItem
import top.ihomy.app.nativeclient.core.models.CommentPayload
import top.ihomy.app.nativeclient.core.models.LikeState
import top.ihomy.app.nativeclient.core.models.LikeTogglePayload
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.util.shareText

/** 博客详情页:1:1 移植 BlogDetail.vue(正文 + 目录 + 点赞/分享 + 评论树)。 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun BlogDetailScreen(
    blogId: Long,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTablet = device.isTablet
    val loggedIn = env.session.isLoggedIn
    val isOwner = env.session.isOwner
    val userId = env.session.currentUserSnapshot()?.id

    var blog by remember { mutableStateOf<BlogItem?>(null) }
    var comments by remember { mutableStateOf<List<CommentItem>>(emptyList()) }
    var likeState by remember { mutableStateOf(LikeState()) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var commentText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<String?>(null) }
    var replyTargetId by remember { mutableStateOf<Long?>(null) }
    var replyToUserId by remember { mutableStateOf<Long?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var activeHeading by remember { mutableStateOf("") }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun loadComments() {
        try {
            comments = env.api.get<List<CommentItem>>(
                "/comment/list",
                mapOf("contentType" to "blog", "contentId" to blogId.toString()),
            )
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(blogId, refreshKey) {
        loading = true
        val generation = env.session.sessionGeneration
        val blogJob = async {
            runCatching {
                env.api.get<BlogItem>("/blog/$blogId")
            }.getOrNull()
        }
        val commentsJob = async {
            runCatching {
                env.api.get<List<CommentItem>>(
                    "/comment/list",
                    mapOf("contentType" to "blog", "contentId" to blogId.toString()),
                )
            }.getOrDefault(emptyList())
        }
        val likeJob = async {
            if (!loggedIn) {
                null
            } else {
                runCatching {
                    env.api.get<LikeState>(
                        "/like/state",
                        mapOf("contentType" to "blog", "contentId" to blogId.toString()),
                    )
                }.getOrNull()
            }
        }
        blog = blogJob.await()?.also { item ->
            if (item.id == blogId && blogId > 0 && loggedIn) {
                RecentActivityStore.record(context, env, generation, "BLOG_READ", blogId.toString(), item.title)
            }
        }
        comments = commentsJob.await()
        likeJob.await()?.let {
            likeState = it
        }
        loading = false
    }

    fun onLike() {
        if (!loggedIn) {
            toast("请先登录")
            return
        }
        scope.launch {
            try {
                val next = env.api.post<LikeState, LikeTogglePayload>(
                    "/like/toggle",
                    LikeTogglePayload(contentType = "blog", contentId = blogId),
                )
                likeState = next
                blog = blog?.copy(likeCount = next.likeCount)
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "操作失败")
            }
        }
    }

    fun onShare() {
        val current = blog ?: return
        shareText(context, AppConfig.webUrl("/blog/${current.id}"), current.title.ifBlank { "博客详情" })
    }

    fun setReply(c: CommentItem) {
        replyTarget = c.authorName ?: ""
        replyTargetId = c.id
        replyToUserId = c.authorId
        commentText = ""
    }

    fun cancelReply() {
        replyTarget = null
        replyTargetId = null
        replyToUserId = null
    }

    fun submitComment() {
        if (commentText.trim().isEmpty()) {
            toast("请输入内容")
            return
        }
        if (submitting) return
        submitting = true
        scope.launch {
            try {
                env.api.post<Unit, CommentPayload>(
                    "/comment",
                    CommentPayload(
                        contentType = "blog",
                        contentId = blogId,
                        content = commentText.trim(),
                        parentId = replyTargetId,
                        replyToUserId = replyToUserId,
                    ),
                )
                commentText = ""
                cancelReply()
                toast("评论成功")
                loadComments()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "评论失败")
            } finally {
                submitting = false
            }
        }
    }

    fun deleteComment(c: CommentItem) {
        scope.launch {
            try {
                env.api.delete<Unit>("/comment/${c.id}")
                toast("已删除")
                loadComments()
            } catch (e: Exception) {
                toast((e as? ApiError)?.userMessage ?: "删除失败")
            }
        }
    }

    fun canDelete(c: CommentItem): Boolean = loggedIn && (isOwner || c.authorId == userId)

    val blocks = remember(blog?.content) { parseMarkdown(blog?.content) }
    val toc = remember(blocks) { markdownHeadings(blocks) }
    val requesters = remember(toc) { List(toc.size) { BringIntoViewRequester() } }

    EpScaffold(
        title = "博客详情",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/blog/$blogId",
        onRefresh = { refreshKey++ },
    ) {
        when {
            loading && blog == null -> LoadingState()
            blog == null -> EmptyState("博客不存在或无权查看")
            else -> {
                val current = blog ?: return@EpScaffold
                // 目录断点对应 Web 窗口宽度，正文和评论必须按文档顺序排布。
                Column(modifier = Modifier.fillMaxWidth()) {
                    val wide = isTablet && LocalConfiguration.current.screenWidthDp > 900
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        EpCard(
                            padding = PaddingValues(
                                horizontal = if (wide) 28.dp else if (isTablet) 20.dp else 14.dp,
                                vertical = if (wide) 24.dp else if (isTablet) 20.dp else 14.dp,
                            ),
                            radius = 14.dp,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = current.title,
                                color = palette.primary,
                                fontSize = if (isTablet) 24.sp else 20.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = if (isTablet) 34.sp else 28.sp,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "${formatBlogDate(current.createdAt)} · ${current.viewCount} 次浏览",
                                    color = palette.text2,
                                    fontSize = 13.sp,
                                )
                                val tags = splitBlogTags(current.tags)
                                if (tags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        tags.forEach { tg ->
                                            val shape = RoundedCornerShape(10.dp)
                                            Text(
                                                text = "#$tg",
                                                color = palette.accent,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .clip(shape)
                                                    .background(palette.accent.copy(alpha = 0.08f), shape)
                                                    .padding(horizontal = 8.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (!current.coverImage.isNullOrBlank()) {
                                var ratio by remember(current.coverImage) { mutableStateOf(1.6f) }
                                AsyncImage(
                                    model = AppConfig.fileUrl(current.coverImage),
                                    contentDescription = current.title,
                                    onSuccess = { state ->
                                        val drawable = state.result.drawable
                                        if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                                            ratio = drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight
                                        }
                                    },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 16.dp)
                                        .heightIn(max = 300.dp)
                                        .aspectRatio(ratio)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                            }
                            MarkdownView(
                                blocks = blocks,
                                headingModifiers = { idx ->
                                    requesters.getOrNull(idx)?.let { Modifier.bringIntoViewRequester(it) } ?: Modifier
                                },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 24.dp, bottom = 16.dp)
                                    .height(1.dp)
                                    .background(palette.line),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                RoundLikeButton(
                                    liked = likeState.liked,
                                    count = likeState.likeCount,
                                    onClick = { onLike() },
                                )
                                if (loggedIn) {
                                    RoundShareButton(onClick = { onShare() })
                                    ContentReportButton("BLOG", current.id, current.authorId)
                                }
                            }
                        }
                        if (wide && toc.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .width(200.dp)
                                    .paperSurface(palette, radius = 8)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    text = "目录",
                                    color = palette.primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(palette.border),
                                )
                                Spacer(Modifier.height(8.dp))
                                toc.forEachIndexed { idx, (level, text) ->
                                    val key = "toc-$idx"
                                    val active = activeHeading == key
                                    val shape = RoundedCornerShape(4.dp)
                                    Text(
                                        text = text,
                                        color = if (active) palette.accent else palette.text2,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(shape)
                                            .background(
                                                if (active) palette.accent.copy(alpha = 0.12f) else Color.Transparent,
                                                shape,
                                            )
                                            .epClickable {
                                                activeHeading = key
                                                scope.launch {
                                                    requesters.getOrNull(idx)?.bringIntoView()
                                                }
                                            }
                                            .padding(
                                                start = (8 + (level - 2).coerceAtLeast(0) * 12).dp,
                                                end = 8.dp,
                                                top = 4.dp,
                                                bottom = 4.dp,
                                            ),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    EpCard(
                        padding = PaddingValues(
                            horizontal = 28.dp,
                            vertical = 20.dp,
                        ),
                        radius = 14.dp,
                        modifier = if (wide && toc.isNotEmpty()) Modifier.padding(end = 224.dp) else Modifier,
                    ) {
                        Text(
                            text = "评论 (${comments.size})",
                            color = palette.primary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                        if (loggedIn) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                EpInput(
                                    value = commentText,
                                    onValueChange = { commentText = it },
                                    placeholder = if (replyTarget != null) "回复 ${replyTarget}：" else "写下你的评论...",
                                    onSubmit = { submitComment() },
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (replyTarget != null) {
                                        EpButton(
                                            text = "取消回复",
                                            onClick = { cancelReply() },
                                            kind = EpButtonKind.Text,
                                            small = true,
                                        )
                                    }
                                    EpButton(
                                        text = "发表",
                                        modifier = if (isTablet) Modifier else Modifier.weight(1f),
                                        onClick = { submitComment() },
                                        kind = EpButtonKind.Primary,
                                        small = true,
                                        loading = submitting,
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "登录后参与评论", color = palette.text2, fontSize = 14.sp)
                            }
                        }
                        if (comments.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                comments.forEach { c ->
                                    CommentItemView(
                                        comment = c,
                                        loggedIn = loggedIn,
                                        canDelete = canDelete(c),
                                        canDeleteReply = { canDelete(it) },
                                        onReply = { setReply(c) },
                                        onDelete = { deleteComment(c) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundLikeButton(
    liked: Boolean,
    count: Int,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val bg = if (liked) palette.brand else if (palette.isWarm) palette.line else palette.card
    val fg = if (liked) palette.brandText else palette.text
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, if (liked) palette.brand else palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (liked) Icons.Filled.Star else Icons.Outlined.Star,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = (if (liked) "已赞" else "点赞") + if (count > 0) "($count)" else "",
            color = fg,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun RoundShareButton(onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(shape)
            .background(if (palette.isWarm) palette.line else palette.card, shape)
            .border(1.dp, palette.border, shape)
            .epClickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Share,
            contentDescription = null,
            tint = palette.text,
            modifier = Modifier.size(14.dp),
        )
        Text(text = "分享", color = palette.text, fontSize = 14.sp)
    }
}

@Composable
private fun CommentItemView(
    comment: CommentItem,
    loggedIn: Boolean,
    canDelete: Boolean,
    canDeleteReply: (CommentItem) -> Boolean,
    onReply: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(bottom = 4.dp),
        ) {
            Text(
                text = comment.authorName.orEmpty(),
                color = palette.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = formatBlogDateTime(comment.createdAt),
                color = palette.text2,
                fontSize = 12.sp,
            )
        }
        Text(
            text = comment.content,
            color = palette.text,
            fontSize = 14.sp,
            lineHeight = 22.sp,
        )
        Row(
            modifier = Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (loggedIn) {
                EpButton(
                    text = "回复",
                    onClick = onReply,
                    kind = EpButtonKind.Text,
                    small = true,
                )
            }
            if (loggedIn) ContentReportButton("COMMENT", comment.id, comment.authorId)
            if (canDelete) {
                EpButton(
                    text = "删除",
                    onClick = onDelete,
                    kind = EpButtonKind.DangerText,
                    small = true,
                )
            }
        }
        if (comment.replies.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(start = 16.dp)
                        .width(2.dp)
                        .height(20.dp)
                        .background(palette.accent.copy(alpha = 0.15f)),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                comment.replies.forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    color = palette.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                ),
                            ) { append(r.authorName.orEmpty()) }
                            if (!r.replyToName.isNullOrBlank()) {
                                withStyle(SpanStyle(color = palette.text2, fontSize = 13.sp)) {
                                    append(" 回复 @${r.replyToName} ")
                                }
                            }
                            withStyle(SpanStyle(color = palette.text, fontSize = 13.sp)) {
                                append(r.content)
                            }
                        }
                        Text(
                            text = text,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.weight(1f),
                        )
                        if (loggedIn) ContentReportButton("COMMENT", r.id, r.authorId)
                        if (canDeleteReply(r)) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .epClickable { onDelete() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "删除",
                                    tint = if (palette.isDark) palette.danger else Color(0xFFB96058),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(1.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.line),
        )
    }
}
