package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.platform.AppUpdateManager

private fun formatBytes(n: Long): String {
    if (n < 1024L) return "$n B"
    val kb = n / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

@Composable
fun AppUpdateDialogHost() {
    val state by AppUpdateManager.state.collectAsState()
    if (!state.visible) return
    val context = LocalContext.current
    val palette = LocalPalette.current
    val warn = if (palette.isDark) androidx.compose.ui.graphics.Color(0xFFFFC107) else androidx.compose.ui.graphics.Color(0xFFE09800)
    val title = if (state.required) "需要更新到 ${state.version}" else "发现新版本 ${state.version}"
    val dismissible = !state.required && state.phase != "downloading"
    EpDialog(
        title = title,
        onDismiss = { if (dismissible) AppUpdateManager.dismiss() },
        width = 420.dp,
        showClose = !state.required,
        footer = {
            if (!state.required && state.phase != "downloading") {
                EpButton(
                    text = "稍后",
                    onClick = { AppUpdateManager.dismiss() },
                    kind = EpButtonKind.Default,
                    dialog = true,
                )
            }
            when (state.phase) {
                "available" -> EpButton(
                    text = if (state.downloaded) "立即安装" else "立即更新",
                    onClick = {
                        if (state.downloaded) AppUpdateManager.installNow(context)
                        else AppUpdateManager.retry(context)
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
                "downloading" -> EpButton(
                    text = "正在下载 ${state.percent}%",
                    onClick = {},
                    kind = EpButtonKind.Primary,
                    enabled = false,
                    dialog = true,
                )
                "installer" -> EpButton(
                    text = "重新打开安装界面",
                    onClick = { AppUpdateManager.installNow(context) },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
                "permission" -> {
                    EpButton(
                        text = "去设置",
                        onClick = { AppUpdateManager.openPermissionSettings(context) },
                        kind = EpButtonKind.Primary,
                        dialog = true,
                    )
                    EpButton(
                        text = "已授权，继续安装",
                        onClick = { AppUpdateManager.installNow(context) },
                        kind = EpButtonKind.Default,
                        dialog = true,
                        plain = true,
                    )
                }
                "error" -> EpButton(
                    text = "重试",
                    onClick = { AppUpdateManager.retry(context) },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                )
            }
        },
    ) {
        Text(
            text = if (state.required) "当前版本已不再受支持，更新后才能继续使用。"
            else "下载完成后会自动打开安装界面，装好即生效。",
            color = if (state.required) warn else palette.text2,
            fontSize = 13.5.sp,
            lineHeight = 21.6.sp,
        )
        if (state.notes.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card2)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("这个版本更新了什么", color = palette.text2, fontSize = 12.sp)
                Text(
                    text = state.notes,
                    color = palette.text,
                    fontSize = 13.sp,
                    lineHeight = 22.sp,
                )
            }
        }
        if (state.phase == "downloading") {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { state.percent / 100f },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = palette.brand,
                trackColor = palette.border,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "正在下载 ${state.percent}%" +
                    if (state.total > 0) " · ${formatBytes(state.done)} / ${formatBytes(state.total)}" else "",
                color = palette.text2,
                fontSize = 12.5.sp,
            )
            Text(
                text = "可以锁屏或切到后台，下载会继续进行；完成后会自动打开安装界面。",
                color = palette.text2,
                fontSize = 12.5.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else if (state.phase == "installer") {
            Spacer(Modifier.height(10.dp))
            HintText("已在系统安装界面，按提示确认安装即可；如果没看到，再点一次。")
        } else if (state.phase == "permission") {
            Spacer(Modifier.height(10.dp))
            Text("还差一步：请在系统设置里允许 ihomy 安装应用，返回后会自动继续。", color = warn, fontSize = 12.5.sp, lineHeight = 20.sp)
        } else if (state.phase == "error") {
            Spacer(Modifier.height(10.dp))
            Text(state.error.ifBlank { "下载没有完成，请检查网络后重试。" }, color = warn, fontSize = 12.5.sp, lineHeight = 20.sp)
        }
    }
}
