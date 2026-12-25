package top.ihomy.app.nativeclient.features.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.SmallPrimaryButton
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.models.NotificationItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.home.formatDateTime

@Composable
fun MessagesScreen(
    onOpenWeb: (String, String) -> Unit,
    onOpenNotifications: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    var notifications by remember { mutableStateOf<List<NotificationItem>>(emptyList()) }
    var unreadCount by remember { mutableStateOf(0L) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var actingId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            val list = env.api.get<List<NotificationItem>>("/notification/list")
            notifications = list
            unreadCount = runCatching {
                env.api.get<Long>("/notification/unread-count")
            }.getOrDefault(list.count { !it.read }.toLong())
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "消息加载失败"
        } finally {
            loading = false
        }
    }

    fun openTarget(item: NotificationItem) {
        val contentType = item.contentType?.uppercase()
        val contentId = item.contentId
        when (contentType) {
            "BLOG" -> if (contentId != null) onOpenWeb("/blog/$contentId", "博客")
            "DIARY" -> onOpenWeb("/diary", "日记")
            "ALBUM", "PHOTO" -> onOpenWeb("/album", "相册")
            "VIDEO" -> onOpenWeb("/cinema", "放映厅")
            "TASK" -> onOpenWeb("/task", "任务")
            "WISH" -> onOpenWeb("/wish", "愿望")
            else -> Unit
        }
    }

    fun markRead(item: NotificationItem, openTarget: Boolean) {
        if (actingId != null) return
        if (item.read) {
            if (openTarget) openTarget(item)
            return
        }
        actingId = item.id
        scope.launch {
            try {
                env.api.put<Unit>("/notification/${item.id}/read")
                if (openTarget) openTarget(item)
                refreshKey++
            } catch (e: Exception) {
                error = (e as? ApiError)?.userMessage ?: "标记已读失败"
            } finally {
                actingId = null
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "消息",
            onBack = onBack,
            subtitle = if (unreadCount > 0) "$unreadCount 条未读通知" else "暂无未读通知",
            actions = {
                IconButton(onClick = { refreshKey++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = palette.text2)
                }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = device.pagePadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IhomyCard(
                    modifier = Modifier.weight(1f),
                    padding = PaddingValues(14.dp),
                    onClick = { onOpenWeb("/chat", "聊天室") },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Email, contentDescription = null, tint = palette.brand)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("聊天室", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("和家人实时聊天", color = palette.text3, fontSize = 11.sp)
                        }
                    }
                }
                IhomyCard(
                    modifier = Modifier.weight(1f),
                    padding = PaddingValues(14.dp),
                    onClick = onOpenNotifications,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("通知中心", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (unreadCount > 0) "$unreadCount 条未读" else "全部已读",
                                color = if (unreadCount > 0) palette.brand else palette.text3,
                                fontSize = 11.sp,
                            )
                        }
                        if (unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(palette.brand),
                            )
                        }
                    }
                }
            }

            SectionLabel("最近通知")

            when {
                loading && notifications.isEmpty() -> LoadingState()
                error != null && notifications.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
                notifications.isEmpty() -> EmptyState("还没有收到通知")
                else -> {
                    notifications.take(6).forEach { item ->
                        NotificationCard(
                            item = item,
                            busy = actingId == item.id,
                            onClick = { markRead(item, openTarget = true) },
                        )
                    }
                    if (notifications.size > 6) {
                        TextButton(
                            onClick = onOpenNotifications,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text("查看全部 ${notifications.size} 条通知", color = palette.brand, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    var notifications by remember { mutableStateOf<List<NotificationItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var actingId by remember { mutableStateOf<Long?>(null) }
    var markingAll by remember { mutableStateOf(false) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        try {
            notifications = env.api.get<List<NotificationItem>>("/notification/list")
        } catch (e: Exception) {
            error = (e as? ApiError)?.userMessage ?: "通知加载失败"
        } finally {
            loading = false
        }
    }

    fun openTarget(item: NotificationItem) {
        val contentType = item.contentType?.uppercase()
        val contentId = item.contentId
        when (contentType) {
            "BLOG" -> if (contentId != null) onOpenWeb("/blog/$contentId", "博客")
            "DIARY" -> onOpenWeb("/diary", "日记")
            "ALBUM", "PHOTO" -> onOpenWeb("/album", "相册")
            "VIDEO" -> onOpenWeb("/cinema", "放映厅")
            "TASK" -> onOpenWeb("/task", "任务")
            "WISH" -> onOpenWeb("/wish", "愿望")
            else -> Unit
        }
    }

    fun markRead(item: NotificationItem) {
        if (item.read || actingId != null) {
            if (item.read) openTarget(item)
            return
        }
        actingId = item.id
        scope.launch {
            try {
                env.api.put<Unit>("/notification/${item.id}/read")
                openTarget(item)
                refreshKey++
            } catch (e: Exception) {
                error = (e as? ApiError)?.userMessage ?: "标记已读失败"
            } finally {
                actingId = null
            }
        }
    }

    fun markAllRead() {
        if (markingAll) return
        markingAll = true
        scope.launch {
            try {
                env.api.put<Unit>("/notification/read-all")
                refreshKey++
            } catch (e: Exception) {
                error = (e as? ApiError)?.userMessage ?: "全部已读失败"
            } finally {
                markingAll = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "通知中心",
            onBack = onBack,
            subtitle = "${notifications.count { !it.read }} 条未读",
            actions = {
                TextButton(onClick = { markAllRead() }, enabled = !markingAll) {
                    Text(if (markingAll) "处理中…" else "全部已读", color = palette.brand, fontSize = 13.sp)
                }
            },
        )
        val unread = notifications.count { !it.read }
        if (unread > 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = device.pagePadding, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("你有 $unread 条未读通知", color = palette.text2, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                SmallPrimaryButton("全部已读", onClick = { markAllRead() }, enabled = !markingAll)
            }
        }
        when {
            loading && notifications.isEmpty() -> LoadingState()
            error != null && notifications.isEmpty() -> ErrorState(message = error.orEmpty(), onRetry = { refreshKey++ })
            notifications.isEmpty() -> EmptyState("还没有收到通知")
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = device.pagePadding, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                notifications.forEach { item ->
                    NotificationCard(
                        item = item,
                        busy = actingId == item.id,
                        onClick = { markRead(item) },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun NotificationCard(
    item: NotificationItem,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    IhomyCard(onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (item.read) palette.border else palette.brand),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.content.ifBlank { "有一条新通知" },
                    color = if (item.read) palette.text2 else palette.text,
                    fontSize = 14.sp,
                    fontWeight = if (item.read) FontWeight.Normal else FontWeight.Medium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val type = item.type
                    if (!type.isNullOrBlank()) {
                        TagChip(notificationTypeLabel(type))
                    }
                    Text(formatDateTime(item.createdAt), color = palette.text3, fontSize = 11.sp)
                    if (busy) {
                        Text("处理中…", color = palette.text3, fontSize = 11.sp)
                    }
                }
            }
            if (!item.read) {
                Spacer(Modifier.width(6.dp))
                TagChip("未读", color = palette.brand)
            }
        }
    }
}

private fun notificationTypeLabel(type: String): String = when (type.uppercase()) {
    "SYSTEM" -> "系统"
    "WEATHER_ALERT" -> "天气预警"
    "TASK" -> "任务"
    "REMINDER" -> "提醒"
    "INTERACTION" -> "互动"
    "ANNOUNCEMENT" -> "公告"
    else -> "通知"
}
