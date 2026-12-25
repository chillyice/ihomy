package top.ihomy.app.nativeclient.features.messages

import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.DeviceLayout
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.ErrorState
import top.ihomy.app.nativeclient.core.design.GcButton
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LoadingState
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.models.NotificationItem
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.home.formatRelativeTime

/** 对齐 web `.mobile-sub-content .page`(手机)与平板主区(左右 24、底部 16)的内边距 */
private fun pageInset(device: DeviceLayout): Modifier =
    if (device.isPhone) {
        Modifier.padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 12.dp)
    } else {
        Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
    }

@Composable
fun MessagesScreen(
    onOpenWeb: (String, String) -> Unit,
    onOpenNotifications: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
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

    fun markLocalRead(id: Long) {
        notifications = notifications.map { item ->
            if (item.id == id) item.copy(isRead = 1) else item
        }
    }

    fun markRead(item: NotificationItem, open: Boolean) {
        if (actingId != null) {
            if (open && item.read) openNotificationTarget(item, onOpenWeb)
            return
        }
        if (item.read) {
            if (open) openNotificationTarget(item, onOpenWeb)
            return
        }
        actingId = item.id
        scope.launch {
            try {
                env.api.put<Unit>("/notification/${item.id}/read")
                markLocalRead(item.id)
                unreadCount = maxOf(0L, unreadCount - 1)
            } catch (e: Exception) {
                // 已读失败不挡跳转,与 web Notification.vue 一致
                Toast.makeText(
                    context,
                    (e as? ApiError)?.userMessage ?: "操作失败",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                actingId = null
            }
            if (open) openNotificationTarget(item, onOpenWeb)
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
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .then(pageInset(device)),
        ) {
            // 快捷入口:沿用 web `.notify-page` 的卡内纵向行(标题 + 摘要 + 右侧箭头)
            IhomyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                MessageEntryRow(
                    title = "聊天室",
                    subtitle = "和家人实时聊天",
                    icon = { tint -> EpGlyphIcon(EpGlyph.UserFilled, tint, size = 18.dp) },
                    onClick = { onOpenWeb("/chat", "聊天室") },
                )
                HorizontalDivider(thickness = 1.dp, color = palette.border)
                MessageEntryRow(
                    title = "通知中心",
                    subtitle = if (unreadCount > 0) "$unreadCount 条未读" else "全部已读",
                    icon = { tint -> EpGlyphIcon(EpGlyph.List, tint, size = 18.dp) },
                    trailing = {
                        if (unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.brand)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = unreadCount.toString(),
                                    color = palette.brandText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    },
                    onClick = onOpenNotifications,
                )
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("最近通知")
            Spacer(Modifier.height(10.dp))

            IhomyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                when {
                    loading && notifications.isEmpty() -> LoadingState()
                    error != null && notifications.isEmpty() -> ErrorState(
                        message = error.orEmpty(),
                        onRetry = { refreshKey++ },
                    )
                    notifications.isEmpty() -> EmptyState("暂无通知")
                    else -> {
                        val recent = notifications.take(6)
                        recent.forEachIndexed { index, item ->
                            NotificationRow(
                                item = item,
                                busy = actingId == item.id,
                                onClick = { markRead(item, open = true) },
                                onMarkRead = { markRead(item, open = false) },
                            )
                            if (index < recent.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = palette.border)
                            }
                        }
                        if (notifications.size > 6) {
                            HorizontalDivider(thickness = 1.dp, color = palette.border)
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(onClick = onOpenNotifications) {
                                    Text(
                                        text = "查看全部 ${notifications.size} 条通知",
                                        color = palette.brand,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MessageEntryRow(
    title: String,
    subtitle: String,
    icon: @Composable (androidx.compose.ui.graphics.Color) -> Unit,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.card2),
            contentAlignment = Alignment.Center,
        ) {
            icon(if (palette.isWarm && palette.isDark) palette.text else palette.brand)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = palette.text3,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        Spacer(Modifier.width(6.dp))
        EpGlyphIcon(EpGlyph.ArrowRight, palette.text3, size = 15.dp)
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
    val context = LocalContext.current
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
            notifications = emptyList()
            error = (e as? ApiError)?.userMessage ?: "通知加载失败"
        } finally {
            loading = false
        }
    }

    fun markLocalRead(id: Long) {
        notifications = notifications.map { item ->
            if (item.id == id) item.copy(isRead = 1) else item
        }
    }

    fun markRead(item: NotificationItem) {
        if (item.read || actingId != null) return
        actingId = item.id
        scope.launch {
            try {
                env.api.put<Unit>("/notification/${item.id}/read")
                markLocalRead(item.id)
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    (e as? ApiError)?.userMessage ?: "操作失败",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                actingId = null
            }
        }
    }

    fun openItem(item: NotificationItem) {
        if (item.read || actingId != null) {
            openNotificationTarget(item, onOpenWeb)
            return
        }
        actingId = item.id
        scope.launch {
            try {
                env.api.put<Unit>("/notification/${item.id}/read")
                markLocalRead(item.id)
            } catch (e: Exception) {
                // 已读失败不挡跳转,与 web Notification.vue 一致
                Toast.makeText(
                    context,
                    (e as? ApiError)?.userMessage ?: "操作失败",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                actingId = null
            }
            openNotificationTarget(item, onOpenWeb)
        }
    }

    fun markAllRead() {
        if (markingAll) return
        markingAll = true
        scope.launch {
            try {
                env.api.put<Unit>("/notification/read-all")
                notifications = notifications.map { it.copy(isRead = 1) }
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    (e as? ApiError)?.userMessage ?: "全部已读失败",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                markingAll = false
            }
        }
    }

    val hasUnread = notifications.any { !it.read }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "通知",
            onBack = onBack,
            subtitle = if (notifications.isNotEmpty()) "${notifications.count { !it.read }} 条未读" else null,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .then(pageInset(device)),
        ) {
            // web PageToolbar:左侧留空,右侧「全部已读」(仅存在未读时显示)
            WebToolbar {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolbarRight {
                        if (hasUnread) {
                            GcButton(
                                text = if (markingAll) "处理中…" else "全部已读",
                                onClick = { markAllRead() },
                                enabled = !markingAll,
                            )
                        }
                    }
                }
            }

            // web `.card.notify-page.paper-surface`: padding 8px 16px,列表行以 1px 分隔
            IhomyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                when {
                    loading && notifications.isEmpty() -> LoadingState()
                    error != null && notifications.isEmpty() -> ErrorState(
                        message = error.orEmpty(),
                        onRetry = { refreshKey++ },
                    )
                    notifications.isEmpty() -> EmptyState("暂无通知")
                    else -> {
                        notifications.forEachIndexed { index, item ->
                            NotificationRow(
                                item = item,
                                busy = actingId == item.id,
                                onClick = { openItem(item) },
                                onMarkRead = { markRead(item) },
                            )
                            if (index < notifications.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = palette.border)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * 通知行(对齐 web Notification.vue):
 * 类型 12sp 次要色 → 内容 14sp/1.5(未读 600)→ 相对时间 12sp 次要色;
 * 未读行右侧提供「标为已读」动作,点击行本身先已读再按 contentType/type 跳转。
 */
@Composable
private fun NotificationRow(
    item: NotificationItem,
    busy: Boolean,
    onClick: () -> Unit,
    onMarkRead: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = notificationTypeLabel(item.type),
                color = palette.text2,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.content.ifBlank { "" },
                color = palette.text,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = formatRelativeTime(item.createdAt),
                color = palette.text2,
                fontSize = 12.sp,
            )
        }
        if (!item.read) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !busy, onClick = onMarkRead)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (busy) "处理中…" else "标为已读",
                    color = if (busy) palette.text3 else palette.brand,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 对齐 web Notification.vue onClick 的跳转目标(保留原原生已支持的旧 contentType) */
private fun openNotificationTarget(item: NotificationItem, onOpenWeb: (String, String) -> Unit) {
    val contentType = item.contentType?.lowercase().orEmpty()
    val type = item.type?.lowercase().orEmpty()
    val contentId = item.contentId
    when {
        contentType == "blog" && contentId != null -> onOpenWeb("/blog/$contentId", "博客")
        contentType == "diary" -> onOpenWeb("/diary", "日记")
        contentType == "photo" && contentId != null -> onOpenWeb("/album", "相册")
        contentType == "item" -> onOpenWeb("/kitchen/ingredients", "食材")
        // 祝福通知落到对方的纪念日详情
        type == "bless" && contentId != null ->
            onOpenWeb("/plan?kind=ANNIVERSARY&id=$contentId", "纪念日")
        contentType == "reminder" || contentType == "anniversary" -> {
            val day = item.createdAt?.take(10)?.takeIf { it.length == 10 } ?: LocalDate.now().toString()
            onOpenWeb("/plan?date=$day", "日程")
        }
        contentType == "album" -> onOpenWeb("/album", "相册")
        contentType == "video" -> onOpenWeb("/cinema", "放映厅")
        contentType == "task" -> onOpenWeb("/task", "任务")
        contentType == "wish" -> onOpenWeb("/wish", "愿望")
    }
}

/** 对齐 web utils/notificationType.js + i18n notify.type*;默认「评论」 */
private fun notificationTypeLabel(type: String?): String = when (type?.lowercase()) {
    "reply" -> "回复"
    "system" -> "系统"
    "family_notice" -> "家庭通知"
    "item_expiry" -> "食材预警"
    "reminder" -> "提醒"
    "anniversary" -> "纪念日"
    "bless" -> "祝福"
    // 兼容旧原生分类
    "weather_alert" -> "天气预警"
    "task" -> "任务"
    "interaction" -> "互动"
    "announcement" -> "公告"
    else -> "评论"
}
