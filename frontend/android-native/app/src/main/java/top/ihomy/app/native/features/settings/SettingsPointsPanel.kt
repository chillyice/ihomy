package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.net.ApiError

private data class PointsRule(
    val featureCode: String,
    val group: String,
    val enabled: Boolean,
    val points: String,
    val hasPoints: Boolean,
)

@Composable
internal fun SettingsPointsPanel() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    var rules by remember { mutableStateOf<List<PointsRule>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }

    fun load() {
        loading = true
        scope.launch {
            try {
                val arr = env.api.get<JsonElement>("/points/rules").asArray
                rules = arr.mapNotNull { it as? JsonObject }.map { r ->
                    PointsRule(
                        featureCode = r.string("featureCode") ?: "",
                        group = r.string("group") ?: "",
                        enabled = r.bool("enabled", true),
                        points = r.intOrNull("points")?.toString() ?: "0",
                        hasPoints = r.containsKey("hasPoints") && r.bool("hasPoints") || (!r.containsKey("hasPoints") && r.string("featureCode") != "task"),
                    )
                }
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "加载失败")
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    SettingsCard(title = "积分获取规则") {
        HintText("关闭只是不再发放积分，功能照常可用；任务分值由任务自己设定。")
        Spacer(Modifier.height(6.dp))
        val groups = listOf("content", "task", "game", "garden")
        groups.forEach { groupCode ->
            val groupRules = rules.filter { it.group == groupCode }
            if (groupRules.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    when (groupCode) {
                        "content" -> "内容"
                        "task" -> "任务"
                        "game" -> "游戏"
                        else -> "花园"
                    },
                    color = palette.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                groupRules.forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = pointsFeatureLabel(rule.featureCode),
                            color = palette.text,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                        IhomySwitch(
                            checked = rule.enabled,
                            onCheckedChange = { enabled ->
                                rules = rules.map { if (it.featureCode == rule.featureCode) it.copy(enabled = enabled) else it }
                            },
                        )
                        if (rule.hasPoints) {
                            EpInput(
                                value = rule.points,
                                onValueChange = { next ->
                                    val digits = next.filter(Char::isDigit).take(4)
                                    rules = rules.map { if (it.featureCode == rule.featureCode) it.copy(points = digits) else it }
                                },
                                modifier = Modifier.width(100.dp),
                            )
                        } else {
                            Text("分值由任务自身设定", color = palette.text2, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            EpButton(
                text = "保存",
                onClick = {
                    if (saving) return@EpButton
                    saving = true
                    scope.launch {
                        try {
                            val body = buildJsonArray {
                                rules.forEach { r ->
                                    add(
                                        buildJsonObject {
                                            put("featureCode", r.featureCode)
                                            put("enabled", r.enabled)
                                            if (r.hasPoints) put("points", r.points.toIntOrNull()?.coerceIn(0, 9999) ?: 0)
                                            else put("points", JsonNull)
                                        },
                                    )
                                }
                            }
                            env.api.put<JsonElement, JsonElement>("/points/rules", body)
                            context.toast("积分规则已保存")
                            load()
                        } catch (e: Exception) {
                            context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                        } finally {
                            saving = false
                        }
                    }
                },
                kind = EpButtonKind.Primary,
                loading = saving,
                enabled = !loading && !saving,
            )
        }
    }
}

private fun pointsFeatureLabel(code: String): String = when (code) {
    "checkin" -> "每日签到(基础分)"
    "blog" -> "发布博客"
    "diary" -> "写日记"
    "photo" -> "上传照片(每张)"
    "video" -> "发布视频"
    "task" -> "完成任务"
    "game_petlink" -> "宠物连连看通关"
    "game_sudoku" -> "数独完成"
    "game_2048" -> "2048 达成"
    "game_minesweeper" -> "扫雷通关"
    "game_solitaire" -> "纸牌接龙完成"
    "game_spider" -> "蜘蛛纸牌完成"
    "game_freecell" -> "空当接龙完成"
    "game_tetris" -> "俄罗斯方块消行"
    "game_snake" -> "贪吃蛇得分"
    "game_homestead" -> "生活技能升级"
    else -> code
}
