package top.ihomy.app.nativeclient.features.kitchen

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
internal data class MealBell(val id: String, val end: Long, val label: String, val interval: Int = 0, val repeats: Int = 0)

@Serializable
internal data class MealBellPlan(val day: String, val slot: String, val revision: Long, val primaryDevice: String, val alarms: List<MealBell>) {
    val key get() = "$day.$slot"
    fun pending(device: String, now: Long): List<MealBell> {
        if (primaryDevice != device || alarms.size > 40 || revision < 1 ||
            !Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(day) || slot !in listOf("BREAKFAST","LUNCH","DINNER","SNACK")) return emptyList()
        return alarms.flatMap { a ->
            if (a.end <= 0 || a.end > now + 86700000L || a.id.length !in 1..80 ||
                a.interval !in 0..86400 || a.repeats !in 0..20) emptyList()
            else (0..a.repeats).map { a.copy(end = a.end + it * a.interval * 1000L, label = a.label.take(100)) }
        }.filter { it.end > now }.distinctBy { it.id to it.end }.sortedBy { it.end }
    }
}

internal object MealAlerts {
    const val ACTION = "top.ihomy.app.nativeclient.action.MEAL_TIMER"
    private val format = Json { ignoreUnknownKeys = true }
    private fun prefs(c: Context) = c.getSharedPreferences("kitchen_meal_alarms", Context.MODE_PRIVATE)
    @Synchronized fun device(c: Context): String = prefs(c).getString("device", null) ?:
        ("android-" + UUID.randomUUID()).also { prefs(c).edit().putString("device", it).apply() }

    private fun all(c: Context) = runCatching {
        format.decodeFromString<List<MealBellPlan>>(prefs(c).getString("plans", null) ?: "[]")
    }.getOrDefault(emptyList())

    private fun key(p: MealBellPlan, a: MealBell) = Uri.Builder().scheme("ihomy-meal").authority("timer")
        .appendPath(p.key).appendPath(a.id).appendPath(a.end.toString()).build()

    private fun alarm(c: Context, p: MealBellPlan, a: MealBell) = PendingIntent.getBroadcast(c, 0,
        Intent(c, KitchenTimerReceiver::class.java).setAction(ACTION).setData(key(p, a)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun replace(c: Context, plans: List<MealBellPlan>, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val before = all(c)
        val old = before.flatMap { p -> p.alarms.map { key(p, it) to (p to it) } }.toMap()
        val next = plans.flatMap { p -> p.alarms.map { key(p, it) to (p to it) } }.toMap()
        prefs(c).edit().putString("plans", format.encodeToString(plans)).apply()
        for ((uri, pair) in old) if (uri !in next) {
            val (p,a) = pair
            runCatching { c.getSystemService(AlarmManager::class.java)?.cancel(alarm(c,p,a)) }
            NotificationManagerCompat.from(c).cancel(uri.toString(), 1)
        }
        if (next.isNotEmpty()) ensureTimerChannel(c)
        for ((uri, pair) in next) if (force || uri !in old) {
            val (p,a) = pair
            if (a.end > now) scheduleTimerAlarm(c, a.end, alarm(c,p,a))
        }
    }

    @Synchronized fun apply(c: Context, plan: MealBellPlan): Boolean {
        val now = System.currentTimeMillis()
        val old = all(c)
        val prior = old.find { it.key == plan.key }
        if (prior != null && prior.revision > plan.revision) return false
        if (plan.primaryDevice != device(c) || plan.alarms.none { it.end > 0 }) clearDelivered(c,plan.key)
        val rows = plan.pending(device(c), now)
        val remaining = old.filter { it.key != plan.key && it.alarms.any { a -> a.end > now } }
        val cap = (400 - remaining.sumOf { it.alarms.size }).coerceAtLeast(0)
        val updated = plan.copy(alarms = rows.take(cap))
        if (prior != updated) replace(c, listOf(updated) + remaining)
        return rows.size <= cap && (rows.isEmpty() || NotificationManagerCompat.from(c).areNotificationsEnabled())
    }

    fun bridge(c: Context, raw: String) = runCatching {
        raw.length <= 64000 && apply(c,format.decodeFromString<MealBellPlan>(raw))
    }.getOrDefault(false)

    private fun clearDelivered(c: Context, meal: String? = null) {
        val manager = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        manager.activeNotifications.forEach { status ->
            val uri = status.tag?.let(Uri::parse) ?: return@forEach
            if (uri.scheme == "ihomy-meal" && uri.authority == "timer" &&
                (meal == null || uri.pathSegments.firstOrNull() == meal)) {
                manager.cancel(status.tag, status.id)
            }
        }
    }

    @Synchronized fun clear(c: Context) {
        replace(c, emptyList())
        clearDelivered(c)
        prefs(c).edit().clear().apply()
    }

    @Synchronized fun boot(c: Context) = replace(c, all(c), true)

    @Synchronized fun deliver(c: Context, intent: Intent) {
        val now = System.currentTimeMillis()
        val plans = all(c)
        for (p in plans) {
            val a = p.alarms.firstOrNull { key(p,it) == intent.data && it.end in (now - 3600000)..(now + 1000) } ?: continue
            val updated = plans.map { if (it.key != p.key) it else p.copy(alarms = p.alarms - a) }
            prefs(c).edit().putString("plans",format.encodeToString(updated)).apply()
            showKitchenTimerNotification(c, a.label + " · 时间到", key(p,a).toString())
            return
        }
    }
}
