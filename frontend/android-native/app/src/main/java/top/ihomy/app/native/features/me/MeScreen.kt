package top.ihomy.app.nativeclient.features.me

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.auth.FamilySummary
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.Avatar
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.ThemePalettes

/**
 * 我的页:对齐 web MobileMePage(圆角 16 的头像卡 + 圆角 14 的分区卡 + 14/16 内边距行),
 * 手机为底部 Tab 根页面,平板由侧栏「我的」进入主区。
 */
@Composable
fun MeScreen(
    user: AuthUser?,
    onOpenMembers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    val theme by env.themeStore.theme.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val autoMode by env.themeStore.autoMode.collectAsState()

    var families by remember { mutableStateOf<List<FamilySummary>>(emptyList()) }
    var familiesError by remember { mutableStateOf<String?>(null) }
    var switchingFamilyId by remember { mutableStateOf<Long?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var presence by remember(user?.presenceStatus) { mutableStateOf(user?.presenceStatus ?: "ONLINE") }
    var presenceBusy by remember { mutableStateOf(false) }
    var presenceError by remember { mutableStateOf<String?>(null) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        env.themeStore.refreshAutoMode()
    }

    LaunchedEffect(refreshKey) {
        familiesError = null
        try {
            families = env.api.get<List<FamilySummary>>("/auth/families")
        } catch (e: Exception) {
            familiesError = (e as? ApiError)?.userMessage ?: "家庭列表加载失败"
        }
    }

    fun switchPresence(status: String) {
        if (presenceBusy || status == presence) return
        presenceBusy = true
        presenceError = null
        scope.launch {
            try {
                env.api.put<Map<String, String>, Map<String, String>>(
                    "/member/presence",
                    mapOf("status" to status),
                )
                presence = status
            } catch (e: Exception) {
                presenceError = (e as? ApiError)?.userMessage ?: "状态切换失败"
            } finally {
                presenceBusy = false
            }
        }
    }

    fun switchFamily(item: FamilySummary) {
        if (switchingFamilyId != null || item.isCurrent) return
        switchingFamilyId = item.familyId
        familiesError = null
        scope.launch {
            try {
                env.session.switchFamily(item.familyId, setDefault = false)
                refreshKey++
            } catch (e: Exception) {
                familiesError = (e as? ApiError)?.userMessage ?: "切换家庭失败"
            } finally {
                switchingFamilyId = null
            }
        }
    }

    val currentFamilyName = families.firstOrNull { it.isCurrent }?.name?.takeIf { it.isNotBlank() }
    val horizontal = if (device.isPhone) 16.dp else 24.dp

    Box(
        modifier = Modifier.fillMaxSize().paperGround(palette),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!device.isPhone) {
                Column(modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp)) {
                    Text(
                        text = "我的",
                        color = palette.text,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text("账号、家庭与外观", color = palette.text2, fontSize = 13.sp)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (device.isPhone) Modifier else Modifier.widthIn(max = 760.dp))
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .then(if (device.isPhone) Modifier.statusBarsPadding() else Modifier),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (device.isPhone) {
                    Text(
                        text = "我的",
                        color = palette.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 0.dp),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontal),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 头像卡
                    IhomyCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(
                                name = user?.displayName ?: "我",
                                avatarUrl = user?.avatar,
                                size = 56.dp,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = user?.displayName ?: "家人",
                                        color = palette.text,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    TagChip(roleLabel(user?.role))
                                    if (user?.isOps == true) {
                                        TagChip("运维", color = palette.warning)
                                    }
                                }
                                if (currentFamilyName != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = currentFamilyName,
                                        color = palette.text2,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // 在线状态
                    MeSection(title = "在线状态") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("我的状态", color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ChoiceChip("在线", presence == "ONLINE", enabled = !presenceBusy) { switchPresence("ONLINE") }
                                ChoiceChip("忙碌", presence == "BUSY", enabled = !presenceBusy) { switchPresence("BUSY") }
                                ChoiceChip("离开", presence == "AWAY", enabled = !presenceBusy) { switchPresence("AWAY") }
                            }
                        }
                        if (presenceError != null) {
                            Text(
                                presenceError.orEmpty(),
                                color = palette.danger,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                            )
                        }
                    }

                    // 外观
                    MeSection(title = "外观") {
                        MeRow(title = "主题") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThemePalettes.themes.forEach { option ->
                                    ChoiceChip(option.label, theme == option.id) { env.themeStore.setTheme(option.id) }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.7.dp, color = palette.line)
                        MeRow(title = "晨暮") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ChoiceChip("自动", autoMode) { env.themeStore.setAutoMode(true) }
                                ChoiceChip("晨", !autoMode && mode == ThemePalettes.DAWN) {
                                    env.themeStore.setMode(ThemePalettes.DAWN)
                                }
                                ChoiceChip("暮", !autoMode && mode == ThemePalettes.DUSK) {
                                    env.themeStore.setMode(ThemePalettes.DUSK)
                                }
                            }
                        }
                        Text(
                            text = "自动模式按本地时间 06:00–18:00 为晨，其余为暮",
                            color = palette.text3,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        )
                    }

                    // 我的家庭
                    MeSection(title = "我的家庭") {
                        if (families.isEmpty() && familiesError == null) {
                            Text(
                                "加载中…",
                                color = palette.text3,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        } else {
                            families.forEachIndexed { index, family ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { switchFamily(family) }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = family.name.ifBlank { "家庭" },
                                                color = palette.text,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (family.isCurrent) TagChip("当前", color = palette.brand)
                                            if (family.isDefault) TagChip("默认", color = palette.leaf)
                                            if (family.isDemoFamily) TagChip("演示", color = palette.warning)
                                        }
                                        val sub = buildString {
                                            append(roleLabel(family.role))
                                            if (switchingFamilyId == family.familyId) append(" · 切换中…")
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(sub, color = palette.text3, fontSize = 11.sp)
                                    }
                                    if (!family.isCurrent) {
                                        Text("切换", color = palette.brand, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                                if (index < families.lastIndex) {
                                    HorizontalDivider(thickness = 0.7.dp, color = palette.line)
                                }
                            }
                        }
                        if (familiesError != null) {
                            Text(
                                familiesError.orEmpty(),
                                color = palette.danger,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }

                    // 更多
                    MeSection(title = "更多") {
                        MeRow("消息", subtitle = "聊天室与通知", onClick = onOpenMessages)
                        HorizontalDivider(thickness = 0.7.dp, color = palette.line)
                        MeRow("家庭成员", subtitle = "查看成员与在线状态", onClick = onOpenMembers)
                        HorizontalDivider(thickness = 0.7.dp, color = palette.line)
                        MeRow("设置", subtitle = "主题、通知与账号设置", onClick = onOpenSettings)
                        HorizontalDivider(thickness = 0.7.dp, color = palette.line)
                        MeRow("积分", subtitle = "查看积分明细与排行", onClick = { onOpenWeb("/points", "积分") })
                        HorizontalDivider(thickness = 0.7.dp, color = palette.line)
                        MeRow("成就", subtitle = "查看已解锁成就", onClick = { onOpenWeb("/achievements", "成就") })
                        HorizontalDivider(thickness = 0.7.dp, color = palette.line)
                        MeRow("帮助与关于", subtitle = "使用说明与问题反馈", onClick = { onOpenWeb("/help", "帮助") })
                    }

                    // 退出登录(居中危险行)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.card)
                            .clickable { showLogoutConfirm = true }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "退出登录",
                            color = palette.danger,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    Text(
                        text = "ihomy ${AppConfig.appVersion}",
                        color = palette.text3,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                Spacer(Modifier.height(if (device.isPhone) 20.dp else 24.dp))
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = palette.card,
            titleContentColor = palette.text,
            textContentColor = palette.text2,
            title = { Text("退出登录") },
            text = { Text("退出后需要重新输入账号密码登录，确定退出吗？") },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutConfirm = false
                    scope.launch { env.session.logout() }
                }) {
                    Text("退出", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("取消", color = palette.text2)
                }
            },
        )
    }
}

@Composable
private fun MeSection(title: String, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    IhomyCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Text(
            text = title,
            color = palette.text2,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
        )
        content()
    }
}

@Composable
private fun MeRow(
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (danger) palette.danger else palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = palette.text3, fontSize = 12.sp)
            }
        }
        if (trailing != null) {
            trailing()
        } else if (onClick != null && !danger) {
            Text("›", color = palette.text3, fontSize = 20.sp)
        }
    }
}

internal fun roleLabel(role: String?): String = when (role?.uppercase()) {
    "OWNER" -> "家长"
    "MEMBER" -> "成员"
    "CHILD" -> "孩子"
    "GUEST" -> "访客"
    else -> "成员"
}
