package top.ihomy.app.nativeclient.features.kitchen

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.ihomy.app.nativeclient.AppEnvironment
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.LocalPalette

// 设备本地的通知索引。菜名不进入云偏好，使用原进度的绝对截止时间。
@Serializable
internal data class DishTask(val id: Long, val name: String, val step: Int, val end: Long, val left: Int, val at: Long) {
    fun remaining(now: Long) = if (end > 0) stepTimeLeft(end, now) else left
    fun label(now: Long, spoken: Boolean = false): String {
        val seconds = remaining(now)
        val time = if (spoken) spokenDuration(seconds) else stepClock(seconds)
        val status = when {
            seconds == 0 -> "时间到，请处理"
            end == 0L -> "已暂停，剩余$time"
            else -> "还剩$time"
        }
        return "$name，第${step + 1}步，$status"
    }
}

internal fun orderedDishes(tasks: List<DishTask>, now: Long) = tasks
    .filter { it.at in (now - 604800000)..(now + 300000) }
    .sortedBy { if (it.end == 0L && it.left > 0) Long.MAX_VALUE else it.end }

internal object DishTimers {
    const val ACTION = "top.ihomy.app.nativeclient.action.DISH_TIMER"
    private fun prefs(context: Context) = context.getSharedPreferences("kitchen_dish_tasks", Context.MODE_PRIVATE)
    private fun owner(env: AppEnvironment): String {
        val user = env.session.currentUserSnapshot()
        return if (env.session.isLoggedIn) "${user?.id}:${user?.familyId}" else "guest"
    }
    private fun tasks(context: Context): List<DishTask> = runCatching {
        Json.decodeFromString<List<DishTask>>(prefs(context).getString("list", null) ?: "[]")
    }.getOrDefault(emptyList())

    fun list(context: Context, env: AppEnvironment, now: Long): List<DishTask> =
        if (prefs(context).getString("owner", null) == owner(env)) orderedDishes(tasks(context), now) else emptyList()

    private fun alarm(context: Context, task: DishTask): PendingIntent {
        val intent = Intent(context, KitchenTimerReceiver::class.java).setAction(ACTION)
            .setData(Uri.parse("ihomy-dish://timer/${task.id}/${task.end}"))
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun cancel(context: Context, task: DishTask) {
        if (task.end > 0) runCatching { context.getSystemService(AlarmManager::class.java)?.cancel(alarm(context, task)) }
        NotificationManagerCompat.from(context).cancel("dish:${task.id}", 1)
    }

    @Synchronized fun clear(context: Context) {
        MealAlerts.clear(context)
        val old = tasks(context)
        prefs(context).edit().clear().apply()
        old.forEach { cancel(context, it) }
    }

    @Synchronized fun update(context: Context, env: AppEnvironment, id: Long, name: String, row: CookingEntry?) {
        val now = System.currentTimeMillis()
        val key = owner(env)
        if (prefs(context).getString("owner", key) != key) clear(context)
        val old = tasks(context)
        val state = row?.state
        val task = if (state != null && state.step >= 0 && state.owner >= 0)
            DishTask(id, name.take(48), state.owner, state.end, state.left, row.at) else null
        val next = (listOfNotNull(task) + old.filter { it.id != id && it.at >= now - 604800000 }).take(12)
        if (old == next) return
        prefs(context).edit().putString("owner", key).putString("list", Json.encodeToString(next)).apply()
        old.filter { before -> next.none { it.id == before.id && it.end == before.end } }.forEach { cancel(context, it) }
        if (task != null && task.end > now && old.none { it.id == id && it.end == task.end }) {
            ensureTimerChannel(context)
            scheduleTimerAlarm(context, task.end, alarm(context, task))
        }
    }

    @Synchronized fun deliver(context: Context, intent: Intent) {
        val now = System.currentTimeMillis()
        val task = tasks(context).firstOrNull {
            it.end > 0 && it.end in (now - 3600000)..(now + 1000) && intent.data?.path == "/${it.id}/${it.end}"
        } ?: return
        showKitchenTimerNotification(context, task.label(maxOf(task.end, now)), "dish:${task.id}")
    }
}

@Composable
internal fun DishTaskList(open: (Long) -> Unit) {
    val context = LocalContext.current
    val env = LocalEnvironment.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val tasks = DishTimers.list(context, env, now)
    if (tasks.isEmpty()) return
    LaunchedEffect(Unit) {
        while (true) { delay(1000); now = System.currentTimeMillis() }
    }
    Text("正在烹饪 · ${tasks.size}", color = LocalPalette.current.text)
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
        Text("通知未开启，锁屏时可能收不到提醒", color = LocalPalette.current.text2)
    }
    tasks.forEach { task ->
        RecipeAction(task.label(now), Modifier.fillMaxWidth(), selected = task.remaining(now) == 0) { open(task.id) }
    }
}
