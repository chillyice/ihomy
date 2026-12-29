package top.ihomy.app.nativeclient.features.kitchen

import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.LocalPalette
import java.time.LocalDate

@Serializable private data class MealDish(val id: Long, val step: Int = 0, val done: Boolean = false, val recipe: RecipeDetail, val prepared: List<Int> = emptyList())
@Serializable private data class MealAlarm(val id: String, val dishId: Long, val step: Int, val end: Long, val left: Int, val label: String, val interval: Int = 0, val repeats: Int = 0)
@Serializable private data class MealSession(val day: String, val slot: String, val revision: Long, val status: String,
    val primaryDevice: String = "", val activeDish: Long? = null, val dishes: List<MealDish> = emptyList(), val alarms: List<MealAlarm> = emptyList())
@Serializable private data class MealAdvance(val familyId: Long, val day: String, val slot: String, val dishId: Long,
    val expectedStep: Int, val step: Int, val owner: Int, val end: Long, val left: Int, val device: String, val revision: Long, val prepared: List<Int>)

@Composable
internal fun KitchenMeals() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val family = env.session.currentUserSnapshot()?.familyId ?: return
    val generation = env.session.sessionGeneration
    key(generation, family) {
        var slot by remember { mutableStateOf("DINNER") }
        var meal by remember { mutableStateOf<MealSession?>(null) }
        var selected by remember { mutableStateOf<Long?>(null) }
        var spoken by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf(false) }
        var reload by remember { mutableIntStateOf(0) }
        val lock = remember { Mutex() }
        val device = remember { MealAlerts.device(context) }
        val cache = remember { context.getSharedPreferences("kitchen_session", android.content.Context.MODE_PRIVATE) }
        val uid = env.session.currentUserSnapshot()?.id
        val scope = "$uid.$family"
        val json = remember { kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true } }
        var warning by remember { mutableStateOf(false) }
        fun bind(m: MealSession) {
            if (generation != env.session.sessionGeneration) return
            meal = m
            val plan = MealBellPlan(m.day,m.slot,m.revision,m.primaryDevice,m.alarms.map { a ->
                val title = m.dishes.find { it.id == a.dishId }?.recipe?.name.orEmpty()
                MealBell(a.id,a.end,"$title · ${a.label}",a.interval,a.repeats)
            })
            warning = !MealAlerts.apply(context,plan)
        }
        LaunchedEffect(slot, reload) {
            lock.withLock {
                meal = null
                problem = false
                try {
                    val day = LocalDate.now().toString()
                    val key = "$scope.$day.$slot"
                    var fresh = env.api.get<MealSession>("/kitchen/meals", mapOf("day" to day, "slot" to slot))
                    if (generation == env.session.sessionGeneration) {
                        val pending = cache.getString(key,null)?.let { json.decodeFromString(MealAdvance.serializer(), it) }
                        if (pending != null && pending.revision == fresh.revision) {
                            fresh = env.api.post<MealSession,MealAdvance>("/kitchen/meals/step",pending)
                            cache.edit().remove(key).apply()
                        } else if (pending != null) {
                            problem = true
                            cache.edit().remove(key).apply()
                        }
                        bind(fresh)
                    }
                } catch (e: Exception) { problem = true }
            }
        }
        LaunchedEffect(slot, selected, reload) {
            while (true) {
                kotlinx.coroutines.delay(7500)
                val old = meal ?: continue
                if (problem || old.status == "DONE" || selected != null ||
                    generation != env.session.sessionGeneration || (context as? android.app.Activity)?.hasWindowFocus() == false) continue
                lock.withLock {
                    try {
                        val fresh = env.api.get<MealSession>("/kitchen/meals", mapOf("day" to old.day,"slot" to old.slot))
                        if (fresh.revision > (meal?.revision ?: 0L)) bind(fresh)
                    } catch (_: java.io.IOException) { /* 前台恢复网络后重试 */ }
                    catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
                }
            }
        }
        val options = meal?.dishes.orEmpty().filter { !it.done && parseRecipeSteps(it.recipe.steps).any { s -> s.hasContent() } }
        val slots = listOf("早餐" to "BREAKFAST", "午餐" to "LUNCH", "晚餐" to "DINNER", "加餐" to "SNACK")
        var showSlots by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    val current = slots.first { it.second == slot }.first
                    RecipeAction("今日$current ▾", Modifier.fillMaxWidth()) { showSlots = true }
                    DropdownMenu(expanded = showSlots, onDismissRequest = { showSlots = false }) {
                        slots.forEach { (label, value) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                showSlots = false
                                if (value != slot) {
                                    meal = null
                                    slot = value
                                    reload++
                                }
                            })
                        }
                    }
                }
                RecipeAction(if (problem) "重试" else "刷新") { reload++ }
            }
            if (android.os.Build.VERSION.SDK_INT >= 33 && !androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                val ask = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { warning = !it }
                RecipeAction("开启锁屏提醒", Modifier.fillMaxWidth()) { ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
            }
            if (warning) Text("请检查系统通知权限或减少重复提醒", color = LocalPalette.current.text)
            if (meal?.primaryDevice?.let { it.isNotBlank() && it != device } == true)
                Text("提醒由其他设备接收", color = LocalPalette.current.text)
            if (problem) Text("同步中断，进度已存本机", color = LocalPalette.current.text)
            if (options.size > 1) Text("语音切菜说“小厨，切换到”加菜名", color = LocalPalette.current.text)
            options.sortedByDescending { it.id == meal?.activeDish }.forEach { d ->
                RecipeAction("${d.recipe.name} · 第${d.step + 1}步", Modifier.fillMaxWidth()) { spoken = false; selected = d.id }
            }
        }
        val d = options.find { it.id == selected }
        if (d != null) key(d.id) {
            val r = remember { d.recipe.copy(id = d.id) }
            val steps = remember { parseRecipeSteps(r.steps).filter { it.hasContent() } }
            val ingredients = remember { parseRecipeIngredients(r.ingredients) }
            val equipment = remember { parseRecipeEquipment(r.equipment) }
            val history = remember { CookingHistory.Store(context, env, r) }
            val start = remember {
                val a = meal?.alarms?.find { it.dishId == d.id && it.id.startsWith("step-") && it.step in steps.indices }
                val state = CookingState(d.step, d.prepared.filter { it in 0 until (ingredients.size + equipment.size) },
                    a?.step ?: -1, a?.end ?: 0L, a?.left ?: 0)
                FollowStart(d.step, restored = state)
            }
            RecipeFollow(d.id, r.name, steps, ingredients, equipment, start, resumeMic = spoken,
                switchDish = { target ->
                    val match = options.singleOrNull { it.recipe.name == target } ?: options.singleOrNull { it.recipe.name.contains(target) }
                    if (match != null) { spoken = true; selected = match.id }
                    match != null
                },
                onSave = { state ->
                    history.save(state.copy(owner = -1, end = 0, left = 0, lead = 0))
                    env.scope.launch {
                        lock.withLock {
                            val m = meal ?: return@withLock
                            if (generation != env.session.sessionGeneration || m.slot != slot) return@withLock
                            val row = m.dishes.find { it.id == d.id } ?: return@withLock
                            val body = MealAdvance(family.toLong(), m.day, m.slot, d.id, row.step, state.step,
                                state.owner, state.end, state.left, device, m.revision, state.checked)
                            val key = "$scope.${m.day}.${m.slot}"
                            cache.edit().putString(key, json.encodeToString(MealAdvance.serializer(),body)).apply()
                            try {
                                val fresh = env.api.post<MealSession, MealAdvance>("/kitchen/meals/step", body)
                                cache.edit().remove(key).apply()
                                bind(fresh)
                                problem = false
                            }
                            catch (e: Exception) { problem = true }
                        }
                    }
                }, onDismiss = { selected = null; spoken = false })
        }
    }
}
