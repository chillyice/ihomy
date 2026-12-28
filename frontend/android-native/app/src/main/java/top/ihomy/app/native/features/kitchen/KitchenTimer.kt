package top.ihomy.app.nativeclient.features.kitchen

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.ceil
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.R
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpNumberInput
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.util.shareText

private const val TIMER_PREFS = "ihomy.kitchen_timer"
private const val KEY_OWNER = "owner"
private const val KEY_END = "end"
private const val TIMER_MAX_MINUTES = 360
private const val RESTORE_WINDOW_MS = 6 * 60 * 60 * 1000L
private const val TIMER_CHANNEL_ID = "ihomy_kitchen_timer"
private const val TIMER_NOTIFICATION_ID = 2147483631
private const val TIMER_ALARM_ACTION = "top.ihomy.app.nativeclient.action.KITCHEN_TIMER"

private fun timerAlarmIntent(context: Context): PendingIntent {
    val intent = Intent(context, KitchenTimerReceiver::class.java).setAction(TIMER_ALARM_ACTION)
    return PendingIntent.getBroadcast(
        context,
        TIMER_NOTIFICATION_ID,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal fun ensureTimerChannel(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(TIMER_CHANNEL_ID) == null) {
        val channel = NotificationChannel(
            TIMER_CHANNEL_ID,
            "厨房计时",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "厨房计时到点提醒"
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 500L, 200L, 500L)
        }
        manager.createNotificationChannel(channel)
    }
}

internal fun cancelKitchenTimer(context: Context) {
    val alarmManager = context.getSystemService(AlarmManager::class.java)
    runCatching { alarmManager?.cancel(timerAlarmIntent(context)) }
    runCatching { NotificationManagerCompat.from(context).cancel(TIMER_NOTIFICATION_ID) }
}

internal fun scheduleKitchenTimer(context: Context, endAt: Long) {
    cancelKitchenTimer(context)
    if (endAt <= 0L) return
    scheduleTimerAlarm(context, endAt, timerAlarmIntent(context))
}

internal fun scheduleTimerAlarm(context: Context, endAt: Long, pending: PendingIntent) {
    val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
    val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    runCatching {
        if (exactAllowed) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
        }
    }.onFailure {
        runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending) }
    }
}

internal fun showKitchenTimerNotification(context: Context, text: String = "厨房计时已到", tag: String? = null) {
    ensureTimerChannel(context)
    // 应用在前台时由页面负责 Toast + 震动,这里仍先挂通知以覆盖后台/锁屏场景
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
    val contentIntent = launchIntent?.let {
        PendingIntent.getActivity(
            context,
            0,
            it,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
    val notification = NotificationCompat.Builder(context, TIMER_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_timer)
        .setContentTitle("ihomy")
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(contentIntent)
        .build()
    runCatching {
        val manager = NotificationManagerCompat.from(context)
        if (tag == null) manager.notify(TIMER_NOTIFICATION_ID, notification) else manager.notify(tag, 1, notification)
    }
    runCatching {
        val vibrator = context.getSystemService(Vibrator::class.java)
        vibrator?.vibrate(VibrationEffect.createOneShot(500L, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

/** 厨房计时到点:仅当 SharedPreferences 里的 owner/end 仍匹配(未被取消或改期)时才提醒。 */
class KitchenTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) return MealAlerts.boot(context)
        if (intent != null && intent.action == MealAlerts.ACTION) return MealAlerts.deliver(context, intent)
        if (intent != null && intent.action == DishTimers.ACTION) return DishTimers.deliver(context, intent)
        val prefs = context.getSharedPreferences(TIMER_PREFS, Context.MODE_PRIVATE)
        val owner = prefs.getString(KEY_OWNER, "").orEmpty()
        val end = prefs.getLong(KEY_END, 0L)
        val now = System.currentTimeMillis()
        if (owner.isEmpty() || end <= 0L || end > now + 5_000L) return
        prefs.edit().remove(KEY_OWNER).remove(KEY_END).apply()
        showKitchenTimerNotification(context)
    }
}

private fun timerHousehold(loggedIn: Boolean, userId: Long, familyId: Long?): String {
    if (!loggedIn) return ""
    if (userId <= 0L || familyId == null || familyId <= 0L) return ""
    return "$userId:$familyId"
}

private fun readRestoredTimer(prefs: SharedPreferences, owner: String, now: Long): Long {
    if (owner.isEmpty()) return 0L
    val storedOwner = prefs.getString(KEY_OWNER, "").orEmpty()
    val storedEnd = prefs.getLong(KEY_END, 0L)
    return if (storedOwner == owner && storedEnd > now && storedEnd <= now + RESTORE_WINDOW_MS) storedEnd else 0L
}

/**
 * 厨房计时卡：1:1 移植 KitchenTimer.vue 的交互（3/5/10 分钟、自定义 1..360、取消、分享菜谱文字）。
 * 计时期间即使离开页面，结束时间也会落在 SharedPreferences，返回厨房时按 6 小时内恢复；
 * 到点通过 AlarmManager 发送本地通知并震动（对齐 Web LocalNotifications + haptics），前台同时 Toast。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KitchenTimerCard(recipeText: String? = null) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val user = env.session.currentUserSnapshot()
    val loggedIn = env.session.isLoggedIn
    val owner = remember(loggedIn, user?.id, user?.familyId) {
        timerHousehold(loggedIn, user?.id ?: 0L, user?.familyId)
    }
    val prefs = remember(context) { context.getSharedPreferences(TIMER_PREFS, Context.MODE_PRIVATE) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    var endAt by remember(owner) {
        mutableStateOf(readRestoredTimer(prefs, owner, System.currentTimeMillis()))
    }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var menuOpen by remember { mutableStateOf(false) }
    var minutes by remember { mutableIntStateOf(15) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    fun setTimer(nextMinutes: Int) {
        if (owner.isEmpty()) return
        if (nextMinutes < 0 || nextMinutes > TIMER_MAX_MINUTES) return
        val current = System.currentTimeMillis()
        now = current
        if (nextMinutes == 0) {
            endAt = 0L
            prefs.edit().remove(KEY_OWNER).remove(KEY_END).apply()
            cancelKitchenTimer(context)
        } else {
            val end = current + nextMinutes * 60_000L
            endAt = end
            prefs.edit().putString(KEY_OWNER, owner).putLong(KEY_END, end).apply()
            scheduleKitchenTimer(context, end)
            ensureNotificationPermission()
        }
    }

    // 业主（用户:家庭）变化时重新对齐本地计时状态
    LaunchedEffect(owner) {
        val current = System.currentTimeMillis()
        now = current
        if (owner.isEmpty()) {
            endAt = 0L
            prefs.edit().remove(KEY_OWNER).remove(KEY_END).apply()
            cancelKitchenTimer(context)
        } else {
            val restored = readRestoredTimer(prefs, owner, current)
            endAt = restored
            if (restored == 0L) {
                prefs.edit().remove(KEY_OWNER).remove(KEY_END).apply()
                cancelKitchenTimer(context)
            } else {
                scheduleKitchenTimer(context, restored)
            }
        }
    }

    // 每秒刷新倒计时；到点后清空并提示（前台 Toast + 震动,同时撤掉后台通知）
    LaunchedEffect(endAt) {
        val target = endAt
        if (target <= 0L) return@LaunchedEffect
        while (true) {
            val current = System.currentTimeMillis()
            now = current
            if (target <= current) {
                prefs.edit().remove(KEY_OWNER).remove(KEY_END).apply()
                cancelKitchenTimer(context)
                endAt = 0L
                toast("厨房计时已到")
                runCatching {
                    val vibrator = context.getSystemService(Vibrator::class.java)
                    vibrator?.vibrate(VibrationEffect.createOneShot(500L, VibrationEffect.DEFAULT_AMPLITUDE))
                }
                break
            }
            delay(1000L)
        }
    }

    if (owner.isEmpty()) return

    val remainingSecs = if (endAt > 0L) {
        ceil((endAt - now) / 1000.0).toLong().coerceAtLeast(0L)
    } else {
        0L
    }
    val remainingText = "${remainingSecs / 60}:${(remainingSecs % 60).toString().padStart(2, '0')}"

    EpCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        padding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(16.dp)
                            .background(palette.leaf),
                    )
                    TimerGlyph(tint = palette.text, size = 16.dp)
                    Text(
                        text = "厨房计时",
                        color = palette.text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (endAt > 0L) {
                Box(modifier = Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = remainingText,
                        color = palette.brand,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(modifier = Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                    EpButton(
                        text = "取消计时",
                        onClick = { setTimer(0) },
                        kind = EpButtonKind.Default,
                    )
                }
            } else {
                listOf(3, 5, 10).forEach { m ->
                    Box(modifier = Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                        EpButton(
                            text = "$m 分钟",
                            onClick = { setTimer(m) },
                            kind = EpButtonKind.Default,
                        )
                    }
                }
            }
            Box(modifier = Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (palette.isWarm) palette.line else palette.card2, CircleShape)
                        .border(1.dp, palette.border, CircleShape)
                        .epClickable { menuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "⋯",
                        color = palette.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    if (menuOpen) {
        EpDialog(
            title = "厨房计时",
            onDismiss = { menuOpen = false },
            width = 420.dp,
            footer = {
                EpButton(
                    text = if (endAt > 0L) "取消计时" else "开始计时",
                    onClick = {
                        if (endAt > 0L) setTimer(0) else setTimer(minutes)
                        menuOpen = false
                    },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    enabled = endAt > 0L || minutes > 0,
                )
            },
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (endAt > 0L) {
                    Box(modifier = Modifier.height(38.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "计时中：$remainingText",
                            color = palette.text2,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    EpNumberInput(
                        value = if (minutes <= 0) "" else minutes.toString(),
                        onValueChange = { raw ->
                            minutes = raw.toIntOrNull()?.coerceIn(0, TIMER_MAX_MINUTES) ?: 0
                        },
                        min = 1,
                    )
                }
                if (!recipeText.isNullOrBlank()) {
                    Box(modifier = Modifier.height(38.dp), contentAlignment = Alignment.Center) {
                        EpButton(
                            text = "分享菜谱文字",
                            onClick = {
                                menuOpen = false
                                shareText(context, recipeText, "ihomy")
                            },
                            kind = EpButtonKind.Default,
                            dialog = true,
                        )
                    }
                }
            }
        }
    }
}
