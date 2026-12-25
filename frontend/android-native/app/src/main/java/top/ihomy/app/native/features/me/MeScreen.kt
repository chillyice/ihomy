package top.ihomy.app.nativeclient.features.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.theme.ThemePalettes

@Composable
fun MeScreen(
    user: AuthUser?,
    onOpenMembers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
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

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        PageHeader(title = "我的", subtitle = "账号、家庭与外观")
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IhomyCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(
                        name = user?.displayName ?: "我",
                        avatarUrl = user?.avatar,
                        size = 56.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = user?.displayName ?: "家人",
                            color = palette.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TagChip(roleLabel(user?.role))
                            if (user?.isOps == true) {
                                TagChip("运维", color = palette.warning)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                SectionLabel("在线状态")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("在线", presence == "ONLINE", enabled = !presenceBusy) { switchPresence("ONLINE") }
                    ChoiceChip("忙碌", presence == "BUSY", enabled = !presenceBusy) { switchPresence("BUSY") }
                    ChoiceChip("离开", presence == "AWAY", enabled = !presenceBusy) { switchPresence("AWAY") }
                }
                if (presenceError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(presenceError.orEmpty(), color = palette.danger, fontSize = 12.sp)
                }
            }

            SectionLabel("外观")
            IhomyCard(padding = PaddingValues(16.dp)) {
                SectionLabel("主题")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePalettes.themes.forEach { option ->
                        ChoiceChip(option.label, theme == option.id) { env.themeStore.setTheme(option.id) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                SectionLabel("晨暮")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("自动", autoMode) { env.themeStore.setAutoMode(true) }
                    ChoiceChip("晨", !autoMode && mode == ThemePalettes.DAWN) {
                        env.themeStore.setMode(ThemePalettes.DAWN)
                    }
                    ChoiceChip("暮", !autoMode && mode == ThemePalettes.DUSK) {
                        env.themeStore.setMode(ThemePalettes.DUSK)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "自动模式按本地时间 06:00–18:00 为晨，其余为暮",
                    color = palette.text3,
                    fontSize = 11.sp,
                )
            }

            SectionLabel("我的家庭")
            IhomyCard(padding = PaddingValues(4.dp)) {
                if (families.isEmpty() && familiesError == null) {
                    Text(
                        "加载中…",
                        color = palette.text3,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                } else {
                    families.forEach { family ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { switchFamily(family) }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    if (family.isDemo == true) TagChip("演示", color = palette.warning)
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
                    }
                }
                if (familiesError != null) {
                    Text(
                        familiesError.orEmpty(),
                        color = palette.danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            SectionLabel("更多")
            IhomyCard(padding = PaddingValues(4.dp)) {
                MenuRow("家庭成员", "查看成员与在线状态", onClick = onOpenMembers)
                MenuRow("设置", "主题、通知与账号设置", onClick = onOpenSettings)
                MenuRow("积分", "查看积分明细与排行") { onOpenWeb("/points", "积分") }
                MenuRow("成就", "查看已解锁成就") { onOpenWeb("/achievements", "成就") }
                MenuRow("帮助与关于", "使用说明与问题反馈") { onOpenWeb("/help", "帮助") }
                MenuRow("退出登录", "退出当前账号", danger = true) { showLogoutConfirm = true }
            }

            Text(
                text = "ihomy ${AppConfig.appVersion}",
                color = palette.text3,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(20.dp))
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
private fun MenuRow(
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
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
                Text(subtitle, color = palette.text3, fontSize = 11.sp)
            }
        }
        if (!danger) {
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
