package top.ihomy.app.nativeclient.features.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import top.ihomy.app.nativeclient.core.design.parseComposeHexColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.theme.Palette

/** 翻历史期间累计的新消息浮标;对应 Web ChatMessages 的 liveNew */
private data class ChatLiveNew(val count: Int, val firstId: Long)

internal fun parseChatColorHex(raw: String?): Color? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    return parseComposeHexColor(value) ?: try {
        Color(android.graphics.Color.parseColor(value))
    } catch (_: Exception) {
        null
    }
}

internal fun openChatExternalUrl(context: Context, url: String) {
    val clean = url.trim()
    if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
        Toast.makeText(context.applicationContext, "无法打开链接", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean)))
    } catch (_: Exception) {
        Toast.makeText(context.applicationContext, "无法打开链接", Toast.LENGTH_SHORT).show()
    }
}

/**
 * 消息列表:与 Web ChatMessages.vue 对齐的整体滚动/浮标逻辑,另按需求补上 beforeId 向上翻页。
 * - 进会话与贴底时直达最新;用户主动上翻后暂停跟底
 * - 翻历史期间来的新消息累计为右上角「N 条新消息」,点击跳到这一批第一条
 * - 滚到顶部附近自动加载更早一页并保持当前阅读位置
 */
@Composable
internal fun ChatMessages(
    controller: ChatController,
    palette: Palette,
    isTablet: Boolean,
    fontSize: Int,
    fontColor: String,
    onOpenWeb: (String, String) -> Unit,
    onExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeKey = controller.activeKey
    val messages = controller.activeMessages
    val loading = controller.activeLoading
    val listState = remember(activeKey) { LazyListState() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val nearBottomThreshold = with(density) { 80.dp.toPx() }

    var stickBottom by remember(activeKey) { mutableStateOf(true) }
    var liveNew by remember(activeKey) { mutableStateOf<ChatLiveNew?>(null) }
    var flashId by remember(activeKey) { mutableStateOf<Long?>(null) }
    var initialScrollDone by remember(activeKey) { mutableStateOf(false) }
    var lastHandledId by remember(activeKey) { mutableStateOf(0L) }
    var pagingAnchorId by remember(activeKey) { mutableStateOf<Long?>(null) }
    var pagingAnchorOffset by remember(activeKey) { mutableStateOf(0) }
    var wasLoadingOlder by remember(activeKey) { mutableStateOf(false) }

    suspend fun scrollBottomAndPin() {
        val last = controller.activeMessages.lastIndex
        if (last < 0) return
        listState.scrollToItem(last)
        delay(320)
        if (stickBottom) {
            val latest = controller.activeMessages.lastIndex
            if (latest >= 0) listState.scrollToItem(latest)
        }
    }

    // 切换会话:重置滚动与浮标,进来先看最新(对齐 Web watch(activeKey))
    LaunchedEffect(activeKey) {
        stickBottom = true
        liveNew = null
        flashId = null
        initialScrollDone = false
        lastHandledId = 0L
        pagingAnchorId = null
        pagingAnchorOffset = 0
        wasLoadingOlder = false
    }

    // 贴底判定:距底 80px 内视为贴底;只有用户主动上滑才取消跟底
    LaunchedEffect(listState, activeKey) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            val last = layout.visibleItemsInfo.lastOrNull()
            val near = total == 0 || (
                last != null && last.index == total - 1 &&
                    (last.offset + last.size - layout.viewportEndOffset) <= nearBottomThreshold
                )
            Triple(near, listState.isScrollInProgress, total)
        }.collect { (near, scrolling, total) ->
            if (total == 0) return@collect
            if (near) {
                if (!stickBottom) stickBottom = true
                if (liveNew != null) liveNew = null
            } else if (scrolling) {
                if (stickBottom) stickBottom = false
            }
        }
    }

    // 首屏历史到位或切换会话后贴底;320ms 后补一次防图片异步撑高
    LaunchedEffect(activeKey, messages.size, loading) {
        if (loading || messages.isEmpty() || initialScrollDone) return@LaunchedEffect
        initialScrollDone = true
        scrollBottomAndPin()
    }

    // 新消息到达(含自己发的):贴底/自己发的回底部,否则累计浮标
    LaunchedEffect(controller, activeKey) {
        snapshotFlow { controller.activeMessages.lastOrNull()?.id ?: 0L }
            .collect { lastId ->
                if (lastId == 0L) {
                    lastHandledId = 0L
                    return@collect
                }
                if (lastHandledId == 0L) {
                    lastHandledId = lastId
                    return@collect
                }
                if (lastId == lastHandledId) return@collect
                val previous = lastHandledId
                lastHandledId = lastId
                val current = controller.activeMessages
                val newOnes = current.filter { it.id > previous }
                if (newOnes.isEmpty()) return@collect
                val firstNew = newOnes.first()
                if (firstNew.senderId == controller.myId) {
                    stickBottom = true
                    liveNew = null
                    scope.launch { scrollBottomAndPin() }
                } else if (stickBottom) {
                    scope.launch { scrollBottomAndPin() }
                } else {
                    val prev = liveNew
                    liveNew = if (prev == null) {
                        ChatLiveNew(newOnes.size, firstNew.id)
                    } else {
                        prev.copy(count = prev.count + newOnes.size)
                    }
                }
            }
    }

    // 顶部自动翻页:滚到第一条附近且还有更早消息时请求 beforeId 一页
    LaunchedEffect(listState, activeKey) {
        snapshotFlow {
            val idx = listState.firstVisibleItemIndex
            val off = listState.firstVisibleItemScrollOffset
            Triple(idx, off, listState.isScrollInProgress)
        }.collect { (idx, off, scrolling) ->
            if (!initialScrollDone) return@collect
            if (idx > 1) return@collect
            if (!scrolling && off != 0) return@collect
            if (!controller.activeHasOlder || controller.activeLoadingOlder) return@collect
            if (pagingAnchorId != null) return@collect
            val anchor = controller.activeMessages.getOrNull(idx)
                ?: controller.activeMessages.firstOrNull()
                ?: return@collect
            pagingAnchorId = anchor.id
            pagingAnchorOffset = off
            controller.loadOlder()
        }
    }

    // 更早一页合并完成后,把原先第一条消息滚回原位,避免视线跳动
    LaunchedEffect(activeKey, messages.size, controller.activeLoadingOlder) {
        val loadingNow = controller.activeLoadingOlder
        if (wasLoadingOlder && !loadingNow) {
            val anchorId = pagingAnchorId
            if (anchorId != null) {
                val idx = messages.indexOfFirst { it.id == anchorId }
                if (idx >= 0) {
                    listState.scrollToItem(idx, pagingAnchorOffset)
                }
                pagingAnchorId = null
                pagingAnchorOffset = 0
            }
        }
        wasLoadingOlder = loadingNow
    }

    val hasOlder = controller.activeHasOlder
    val loadingOlder = controller.activeLoadingOlder

    val insets = warmChatInset(isTablet)
    val listModifier = Modifier
        .fillMaxSize()
        .then(
            if (palette.isWarm) {
                Modifier.drawBehind {
                    val step = 28.dp.toPx()
                    var y = 27.dp.toPx()
                    while (y < size.height) {
                        drawLine(
                            color = palette.line,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx(),
                        )
                        y += step
                    }
                }
            } else {
                Modifier
            },
        )
        .padding(
            start = if (palette.isWarm) insets else 4.dp,
            end = if (palette.isWarm) insets else 4.dp,
            top = if (palette.isWarm) 12.dp else 10.dp,
            bottom = if (palette.isWarm) 12.dp else 10.dp,
        )

    Box(modifier = modifier) {
        LazyColumn(
            state = listState,
            modifier = listModifier,
        ) {
            if (loading && messages.isEmpty()) {
                item(key = "chat-loading") {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingState()
                    }
                }
            } else if (messages.isEmpty()) {
                item(key = "chat-empty") {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyState(text = "还没有消息，说点什么吧")
                    }
                }
            } else {
                items(items = messages, key = { it.id }) { msg ->
                    ChatMessageItem(
                        msg = msg,
                        myId = controller.myId,
                        onReport = controller::reportMessage,
                        palette = palette,
                        isTablet = isTablet,
                        fontSize = fontSize,
                        fontColor = fontColor,
                        flash = flashId == msg.id,
                        onOpenWeb = onOpenWeb,
                        onExternalUrl = onExternalUrl,
                    )
                }
            }
        }

        // 顶部翻页加载指示(覆盖在消息区上方,不占列表位)
        if (loadingOlder) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 2.dp)
                    .clip(CircleShape)
                    .background(palette.card.copy(alpha = 0.92f))
                    .padding(5.dp),
            ) {
                CircularProgressIndicator(
                    color = palette.brand,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else if (hasOlder) {
            // 仍有更早消息:顶部极轻的短线提示可继续上滑(不改变布局高度)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 1.dp)
                    .size(width = 28.dp, height = 2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.border.copy(alpha = 0.7f)),
            )
        }

        // 新消息浮标:翻历史期间的新消息优先(liveNew || anchor),点一下跳到这一批第一条
        val anchor = controller.unreadAnchor?.takeIf { it.key == activeKey && it.firstId > 0 }
        val jumpCount = liveNew?.count ?: anchor?.count ?: 0
        val jumpFirstId = liveNew?.firstId ?: anchor?.firstId ?: 0L
        if (jumpCount > 0 && jumpFirstId > 0L) {
            val pillShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .shadow(4.dp, pillShape)
                    .clip(pillShape)
                    .background(palette.brand.copy(alpha = 0.92f))
                    .border(1.dp, palette.brand.copy(alpha = 0.4f), pillShape)
                    .epClickable {
                        val targetId = jumpFirstId
                        controller.clearUnreadAnchor()
                        liveNew = null
                        val index = controller.activeMessages.indexOfFirst { it.id == targetId }
                        scope.launch {
                            if (index >= 0) {
                                stickBottom = false
                                listState.scrollToItem(index, 0)
                                flashId = targetId
                                delay(1600)
                                if (flashId == targetId) flashId = null
                            } else {
                                stickBottom = true
                                scrollBottomAndPin()
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "$jumpCount 条新消息",
                    color = palette.brandText,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ChatMessageItem(
    msg: ChatMessageDto,
    onReport: (ChatMessageDto, String) -> Unit,
    myId: Long,
    palette: Palette,
    isTablet: Boolean,
    fontSize: Int,
    fontColor: String,
    flash: Boolean,
    onOpenWeb: (String, String) -> Unit,
    onExternalUrl: (String) -> Unit,
) {
    val mine = msg.senderId == myId
    val isCard = msg.type != CHAT_MSG_TEXT
    val avatarSize = if (isTablet) 30.dp else 28.dp
    val metaSize = if (isTablet) 12.sp else 11.sp
    val contentColor = (if (mine) parseChatColorHex(fontColor) else null) ?: palette.text
    val bubbleShape = when {
        isCard -> RoundedCornerShape(8.dp)
        palette.isWarm && mine -> RoundedCornerShape(12.dp, 2.dp, 12.dp, 12.dp)
        palette.isWarm -> RoundedCornerShape(2.dp, 12.dp, 12.dp, 12.dp)
        else -> RoundedCornerShape(8.dp)
    }
    val bgColor = when {
        isCard -> Color.Transparent
        palette.isWarm -> if (mine) palette.card2 else palette.card
        mine -> palette.brand.copy(alpha = 0.16f)
        else -> palette.card2
    }
    val bubblePadding = if (isCard) {
        PaddingValues(4.dp)
    } else {
        PaddingValues(horizontal = if (isTablet) 12.dp else 10.dp, vertical = 8.dp)
    }
    val bubbleModifier = Modifier
        .background(bgColor, bubbleShape)
        .then(
            if (palette.isWarm && !isCard) {
                Modifier.border(1.dp, chatMatEdge(palette), bubbleShape)
            } else {
                Modifier
            },
        )
        .then(
            if (flash) {
                Modifier.border(2.dp, palette.brand.copy(alpha = 0.55f), bubbleShape)
            } else {
                Modifier
            },
        )
        .padding(bubblePadding)

    val meta = buildString {
        append(msg.senderDisplayName)
        val family = msg.senderFamilyName?.takeIf { it.isNotBlank() }
        if (family != null) append(" · 来自 $family")
        append(" · ")
        append(fmtChatTime(msg.createdAt))
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        val bodyMaxWidth = maxWidth * 0.78f
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top,
        ) {
            if (!mine) {
                Avatar(
                    name = msg.senderDisplayName,
                    avatarUrl = msg.senderAvatar,
                    size = avatarSize,
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(
                modifier = Modifier
                    .widthIn(max = bodyMaxWidth)
                    .weight(1f, fill = false),
                horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = meta,
                        color = palette.text2,
                        fontSize = metaSize,
                        textAlign = if (mine) TextAlign.End else TextAlign.Start,
                        modifier = Modifier.weight(1f, fill = false).padding(bottom = 4.dp),
                    )
                    if (!mine && msg.id > 0L && msg.senderId > 0L && myId > 0L) {
                        var showReport by remember(msg.id, msg.senderId, msg.recipientId) { mutableStateOf(false) }
                        Text("举报与保护", color = palette.text2, fontSize = metaSize,
                            modifier = Modifier.epClickable { showReport = true }.padding(horizontal = 8.dp, vertical = 4.dp))
                        if (showReport) {
                            EpDialog(title = "消息举报与通信保护", onDismiss = { showReport = false }, width = 360.dp) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    top.ihomy.app.nativeclient.features.settings.ChatProtection(msg.senderId)
                                    Text("选择原因后提交给系统审核人。仅附消息编号、会话类型和相关账号信息，不附正文，不会自动屏蔽。", color = palette.text2)
                                    for ((code, label) in listOf("ABUSE" to "骚扰", "SPAM" to "垃圾信息", "PRIVACY" to "泄露隐私", "HARM" to "危险内容")) {
                                        EpButton(text = label, plain = true, onClick = {
                                            showReport = false
                                            onReport(msg, code)
                                        })
                                    }
                                    EpButton(text = "取消", onClick = { showReport = false }, plain = true)
                                }
                            }
                        }
                    }
                }
                Box(modifier = bubbleModifier) {
                    if (!isCard) {
                        Text(
                            text = msg.content.orEmpty(),
                            color = contentColor,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.5f).sp,
                        )
                    } else {
                        when (msg.type) {
                            CHAT_MSG_IMAGE -> ImageMessageCard(msg, palette)
                            CHAT_MSG_LINK -> LinkMessageCard(msg, palette, contentColor, onExternalUrl)
                            CHAT_MSG_CARD -> ObjectMessageCard(msg, palette, contentColor, onOpenWeb)
                            CHAT_MSG_GAME_INVITE -> GameInviteMessageCard(msg, palette, contentColor, onOpenWeb)
                            CHAT_MSG_CALL -> CallMessageCard(msg, palette, contentColor)
                            else -> CardFallback(msg, palette)
                        }
                    }
                }
            }
            if (mine) {
                Spacer(Modifier.width(10.dp))
                Avatar(
                    name = msg.senderDisplayName,
                    avatarUrl = msg.senderAvatar,
                    size = avatarSize,
                )
            }
        }
    }
}

@Composable
private fun CardFallback(msg: ChatMessageDto, palette: Palette) {
    Text(
        text = msg.content?.takeIf { it.isNotBlank() } ?: chatMessageParseError(),
        color = palette.text2,
        fontSize = 14.sp,
    )
}

@Composable
private fun ImageMessageCard(
    msg: ChatMessageDto,
    palette: Palette,
) {
    val payload = parseChatPayload(msg.payload)
    val rawUrl = payload?.chatString("url")?.trim().orEmpty()
    val model = chatAssetUrl(rawUrl)
    var failed by remember(model) { mutableStateOf(model == null) }
    val widthPx = payload?.chatInt("width") ?: 0
    val heightPx = payload?.chatInt("height") ?: 0

    BoxWithConstraints(modifier = Modifier.widthIn(max = 280.dp)) {
        val maxW = maxWidth.value.coerceAtLeast(1f)
        val maxH = 320f
        val naturalW = if (widthPx > 0 && heightPx > 0) widthPx.toFloat() else 280f
        val naturalH = if (widthPx > 0 && heightPx > 0) heightPx.toFloat() else 210f
        var dw = minOf(naturalW, maxW)
        var dh = if (naturalW > 0f) dw * naturalH / naturalW else dw
        if (dh > maxH) {
            dh = maxH
            dw = if (naturalH > 0f) maxH * naturalW / naturalH else maxW
            if (dw > maxW) dw = maxW
        }
        Column(modifier = Modifier.widthIn(max = maxWidth)) {
            if (failed || model == null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.bg2)
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("图片加载失败", color = palette.text2, fontSize = 13.sp)
                }
            } else {
                AsyncImage(
                    model = model,
                    contentDescription = "图片消息",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = dw.dp, height = dh.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.bg2, RoundedCornerShape(10.dp)),
                    onError = { failed = true },
                )
            }
            val caption = msg.content?.takeIf { it.isNotBlank() }
            if (caption != null) {
                Text(
                    text = caption,
                    color = palette.text,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun LinkMessageCard(
    msg: ChatMessageDto,
    palette: Palette,
    textColor: Color,
    onExternalUrl: (String) -> Unit,
) {
    val url = msg.content?.trim().orEmpty()
    val payload = parseChatPayload(msg.payload)
    val title = payload?.chatString("title")?.takeIf { it.isNotBlank() } ?: url
    val description = payload?.chatString("description")?.takeIf { it.isNotBlank() }
    val host = chatLinkHost(url, payload?.chatString("siteName"))
    val thumb = chatAssetUrl(payload?.chatString("image"))
    var thumbFailed by remember(thumb) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)

    Row(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .clip(shape)
            .background(palette.bg2)
            .border(1.dp, palette.border, shape)
            .epClickable { if (url.isNotEmpty()) onExternalUrl(url) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = title,
                color = textColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (description != null) {
                Text(
                    text = description,
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            Text(
                text = host,
                color = palette.text3,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp),
            )
        }
        if (thumb != null && !thumbFailed) {
            AsyncImage(
                model = thumb,
                contentDescription = "预览图",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                onError = { thumbFailed = true },
            )
        }
    }
}

@Composable
private fun ObjectMessageCard(
    msg: ChatMessageDto,
    palette: Palette,
    textColor: Color,
    onOpenWeb: (String, String) -> Unit,
) {
    val payload = parseChatPayload(msg.payload)
    val objType = payload?.chatString("objType")
    val target = payload?.chatString("url")?.trim()?.takeIf { it.startsWith("/") }
    val sub = payload?.chatString("sub")?.takeIf { it.isNotBlank() }
    val cover = chatAssetUrl(payload?.chatString("cover"))
    var coverFailed by remember(cover) { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val base = Modifier
        .widthIn(max = 300.dp)
        .clip(shape)
        .background(palette.bg2)
        .border(1.dp, palette.border, shape)
    val clickable = if (target != null) {
        base.epClickable { onOpenWeb(target, msg.content.orEmpty()) }
    } else {
        base
    }

    Row(
        modifier = clickable.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cover != null && !coverFailed) {
            AsyncImage(
                model = cover,
                contentDescription = msg.content.orEmpty(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)),
                onError = { coverFailed = true },
            )
        } else {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.brand.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                ChatObjectIcon(objType, palette.accent, size = 22.dp)
            }
        }
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = msg.content.orEmpty(),
                color = textColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (sub != null) {
                Text(
                    text = sub,
                    color = palette.text2,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            val kind = chatCardKindLabel(objType)
            if (kind.isNotBlank()) {
                Text(
                    text = kind,
                    color = palette.text3,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun GameInviteMessageCard(
    msg: ChatMessageDto,
    palette: Palette,
    textColor: Color,
    onOpenWeb: (String, String) -> Unit,
) {
    val payload = parseChatPayload(msg.payload)
    val gameCode = payload?.chatString("gameCode")?.takeIf { it.isNotBlank() }
    val game = CHAT_GAMES.firstOrNull { it.code == gameCode }
    val roomId = payload?.chatLong("roomId")?.takeIf { it > 0 }
    val matchId = payload?.chatLong("matchId")?.takeIf { it > 0 }
    val gameName = game?.name
        ?: msg.content?.takeIf { it.isNotBlank() }
        ?: gameCode
        ?: ""
    val senderName = msg.senderName.orEmpty()
    val hint = if (roomId != null) {
        "$senderName 开了一间游戏房,点进来一起玩"
    } else {
        "$senderName 邀请你一起玩"
    }
    val action: Pair<String, String>? = when {
        roomId != null -> "/games/room/$roomId" to "进入房间"
        matchId != null -> "/games/match/$matchId" to "进入对战"
        game != null -> game.route to "一起玩"
        else -> null
    }
    val shape = RoundedCornerShape(10.dp)

    Row(
        modifier = Modifier
            .widthIn(max = 300.dp)
            .clip(shape)
            .background(palette.brand.copy(alpha = 0.08f))
            .border(1.dp, palette.brand.copy(alpha = 0.22f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GameIconTile(
            code = game?.code ?: gameCode.orEmpty(),
            palette = palette,
            size = 40.dp,
        )
        Column(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = gameName,
                color = textColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hint,
                color = palette.text2,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (action != null) {
            val (route, label) = action
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.brand)
                    .epClickable { onOpenWeb(route, gameName) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = palette.brandText,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CallMessageCard(
    msg: ChatMessageDto,
    palette: Palette,
    textColor: Color,
) {
    val payload = parseChatPayload(msg.payload)
    val media = if (payload?.chatString("media")?.uppercase() == "VIDEO") "VIDEO" else "AUDIO"
    val result = payload?.chatString("result")?.uppercase()?.takeIf { it.isNotBlank() } ?: "MISSED"
    val duration = payload?.chatInt("duration")
    val missed = result == "MISSED" || result == "REJECTED"
    val iconTint = if (missed) palette.danger else palette.accent
    val durationLabel = if (duration != null && duration > 0) chatCallDurationLabel(duration) else null

    Row(
        modifier = Modifier.padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            ChatIconView(
                icon = if (media == "VIDEO") ChatIcon.VideoCamera else ChatIcon.Phone,
                tint = iconTint,
                size = 18.dp,
            )
        }
        Column {
            Text(
                text = chatCallResultLabel(result),
                color = textColor,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            val mediaText = if (media == "VIDEO") "视频通话" else "语音通话"
            val sub = if (durationLabel != null) "$mediaText · $durationLabel" else mediaText
            Text(
                text = sub,
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}
