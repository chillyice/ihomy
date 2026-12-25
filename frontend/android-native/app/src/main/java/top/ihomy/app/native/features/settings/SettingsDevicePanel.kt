package top.ihomy.app.nativeclient.features.settings

import android.Manifest
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.features.health.HealthDataManager
import top.ihomy.app.nativeclient.platform.BiometricPromptManager
import top.ihomy.app.nativeclient.platform.LocalPrefs
import top.ihomy.app.nativeclient.platform.UpdaterManager

private val PERMISSION_KEYS = listOf("camera", "microphone", "photos", "notifications", "calendar", "health", "biometric")

private fun devicePermissionTitle(key: String): String = when (key) {
    "camera" -> "相机"
    "microphone" -> "麦克风"
    "photos" -> "照片"
    "notifications" -> "通知"
    "calendar" -> "日历"
    "health" -> "健康数据"
    "biometric" -> "生物识别"
    "widget" -> "桌面小组件与分享扩展"
    else -> key
}

private fun hasWidgetProviders(context: Context): Boolean {
    return try {
        val manager = AppWidgetManager.getInstance(context)
        manager.installedProviders.any { it.provider.packageName == context.packageName }
    } catch (_: Exception) {
        false
    }
}

private suspend fun inspectDeviceStatus(context: Context): Map<String, String> {
    val out = mutableMapOf<String, String>()
    fun allowed(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    out["camera"] = if (allowed(Manifest.permission.CAMERA)) "granted" else "denied"
    out["microphone"] = if (allowed(Manifest.permission.RECORD_AUDIO)) "granted" else "denied"
    val readCal = allowed(Manifest.permission.READ_CALENDAR)
    val writeCal = allowed(Manifest.permission.WRITE_CALENDAR)
    out["calendar"] = when {
        readCal && writeCal -> "granted"
        readCal || writeCal -> "limited"
        else -> "denied"
    }
    val photoFull = allowed(
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE,
    )
    out["photos"] = when {
        photoFull -> "granted"
        Build.VERSION.SDK_INT >= 34 && allowed(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> "limited"
        else -> "denied"
    }
    if (Build.VERSION.SDK_INT >= 33) {
        out["notifications"] = when {
            allowed(Manifest.permission.POST_NOTIFICATIONS) -> "granted"
            settingsPrefs(context).getBoolean("notif_requested", false) -> "denied"
            else -> "prompt"
        }
    } else {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        out["notifications"] = if (nm.areNotificationsEnabled()) "granted" else "denied"
    }
    val health = runCatching { HealthDataManager.availability(context) }.getOrNull()
    out["health"] = when {
        health == null -> "unknown"
        !health.available -> "unsupported"
        else -> {
            val granted = runCatching { HealthDataManager.groupStatus(context, HealthDataManager.GROUPS).granted }
                .getOrNull()
            if (!granted.isNullOrEmpty()) "granted" else "available"
        }
    }
    val bio = runCatching { BiometricPromptManager.available(context) }.getOrNull()
    out["biometric"] = when {
        bio == null -> "unsupported"
        bio.available && bio.enrolled -> "available"
        bio.available && !bio.enrolled -> "disabled"
        else -> "unsupported"
    }
    out["widget"] = if (hasWidgetProviders(context)) "available" else "unsupported"
    return out
}

@Composable
internal fun SettingsDevicePanel(onOpenHealth: () -> Unit = {}) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    var tick by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var statuses by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var motion by remember { mutableStateOf(LocalPrefs.motionPref(context)) }
    var larger by remember { mutableStateOf(LocalPrefs.largerPref(context)) }

    fun refresh() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                statuses = inspectDeviceStatus(context)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(tick) { refresh() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        settingsPrefs(context).edit().putBoolean("notif_requested", true).apply()
        tick++
    }

    fun openAppSettings() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (_: Exception) {
            context.toast("无法打开，请前往系统设置。")
        }
    }

    fun openNotificationSettings() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= 26) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            context.toast("无法打开，请前往系统设置。")
        }
    }

    fun actionLabel(key: String, status: String): String = when {
        key == "health" -> "管理"
        key == "notifications" && status == "prompt" -> "开启通知"
        else -> "系统设置"
    }

    fun manage(key: String) {
        val status = statuses[key] ?: "unknown"
        when {
            key == "health" -> onOpenHealth()
            key == "notifications" && status == "prompt" -> {
                runCatching { notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    .onFailure {
                        settingsPrefs(context).edit().putBoolean("notif_requested", true).apply()
                        tick++
                        openNotificationSettings()
                    }
            }
            key == "notifications" -> openNotificationSettings()
            else -> openAppSettings()
        }
    }

    val version = UpdaterManager.currentVersion(context).ifBlank { "—" }
    val build = top.ihomy.app.nativeclient.core.config.AppConfig.appVersionCode.toString()

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "系统权限",
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                EpButton(text = "重新检测", onClick = { refresh() }, kind = top.ihomy.app.nativeclient.core.design.EpButtonKind.Default, plain = true, loading = busy)
            }
            Spacer(Modifier.height(4.dp))
            HintText("仅查看状态。使用具体功能时才会请求相应权限。")
            Spacer(Modifier.height(4.dp))
            PERMISSION_KEYS.forEachIndexed { index, key ->
                if (index > 0) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.copy(alpha = 0.5f)))
                }
                val status = statuses[key] ?: "unknown"
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(devicePermissionTitle(key), color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    EpTag(deviceStatusLabel(status), deviceStatusKind(status))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable { manage(key) }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(actionLabel(key, status), color = palette.brand, fontSize = 13.sp)
                        EpGlyphIcon(EpGlyph.ArrowRight, palette.brand, size = 11.dp)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            HintText("可在健康设置中查看和调整授权范围。")
        }

        SettingsCard {
            Text("原生能力", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            HintText("Android · ihomy $version ($build)")
            Spacer(Modifier.height(4.dp))
            val widgetStatus = statuses["widget"] ?: "unknown"
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("桌面小组件与分享扩展", color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                EpTag(deviceStatusLabel(widgetStatus), deviceStatusKind(widgetStatus))
            }
        }

        SettingsCard(title = "阅读与操作") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("减少动态效果", color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IhomySwitch(checked = motion, onCheckedChange = {
                    motion = it
                    LocalPrefs.setMotionPref(context, it)
                })
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("放大文字", color = palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IhomySwitch(checked = larger, onCheckedChange = {
                    larger = it
                    LocalPrefs.setLargerPref(context, it)
                })
            }
        }
    }
}

private fun deviceStatusLabel(status: String): String = when (status) {
    "available" -> "可用"
    "granted" -> "已允许"
    "limited" -> "部分允许"
    "denied" -> "未允许"
    "prompt" -> "未请求"
    "disabled" -> "未启用"
    "unsupported" -> "不可用"
    else -> "未检测到"
}

private fun deviceStatusKind(status: String): EpTagKind = when (status) {
    "available", "granted" -> EpTagKind.Success
    "limited" -> EpTagKind.Warning
    else -> EpTagKind.Default
}
