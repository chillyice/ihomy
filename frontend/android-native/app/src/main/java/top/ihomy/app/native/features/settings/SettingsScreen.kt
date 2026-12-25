package top.ihomy.app.nativeclient.features.settings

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.IhomyCard
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.TagChip
import top.ihomy.app.nativeclient.core.design.paperGround
import top.ihomy.app.nativeclient.core.theme.ThemePalettes
import top.ihomy.app.nativeclient.features.me.roleLabel

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val scope = rememberCoroutineScope()

    val theme by env.themeStore.theme.collectAsState()
    val mode by env.themeStore.mode.collectAsState()
    val autoMode by env.themeStore.autoMode.collectAsState()
    val user = env.session.currentUserSnapshot()

    var showLogoutConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().paperGround(palette)) {
        PageHeader(
            title = "设置",
            subtitle = "外观、账号与关于",
            onBack = onBack,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = device.pagePadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel("账号")
            IhomyCard(padding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = user?.displayName ?: "家人",
                            color = palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = user?.username ?: "未获取到账号信息",
                            color = palette.text3,
                            fontSize = 12.sp,
                        )
                    }
                    TagChip(roleLabel(user?.role))
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenWeb("/settings", "账号与安全") }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("账号与安全设置", color = palette.brand, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text("›", color = palette.text3, fontSize = 18.sp)
                }
            }

            SectionLabel("外观")
            IhomyCard(padding = PaddingValues(16.dp)) {
                Text("主题", color = palette.text2, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePalettes.themes.forEach { option ->
                        ChoiceChip(option.label, theme == option.id) { env.themeStore.setTheme(option.id) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("晨暮", color = palette.text2, fontSize = 12.sp)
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
            }

            SectionLabel("更多设置")
            IhomyCard(padding = PaddingValues(4.dp)) {
                SettingsRow("完整设置", "消息通知、隐私与家庭设置") { onOpenWeb("/settings", "设置") }
                SettingsRow("帮助与反馈", "使用说明与常见问题") { onOpenWeb("/help", "帮助") }
                SettingsRow("公告", "查看系统公告") { onOpenWeb("/announcement", "公告") }
            }

            SectionLabel("关于")
            IhomyCard(padding = PaddingValues(16.dp)) {
                InfoRow("版本", AppConfig.appVersion)
                Spacer(Modifier.height(8.dp))
                InfoRow("接口地址", AppConfig.apiBase)
            }

            IhomyCard(
                padding = PaddingValues(14.dp),
                onClick = { showLogoutConfirm = true },
            ) {
                Text(
                    text = "退出登录",
                    color = palette.danger,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            shape = RoundedCornerShape(16.dp),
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
private fun SettingsRow(title: String, subtitle: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = palette.text3, fontSize = 11.sp)
        }
        Text("›", color = palette.text3, fontSize = 20.sp)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val palette = LocalPalette.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.text2, fontSize = 13.sp)
        Spacer(Modifier.weight(1f))
        Text(value, color = palette.text, fontSize = 13.sp)
    }
}
