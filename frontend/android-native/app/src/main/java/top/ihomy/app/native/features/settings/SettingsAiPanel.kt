package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.design.EpTagKind
import top.ihomy.app.nativeclient.core.design.IhomySwitch
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError

@Composable
internal fun SettingsAiPanel() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    var models by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var features by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var assistantEnabled by remember { mutableStateOf<Boolean?>(null) }
    var photoCaptionEnabled by remember { mutableStateOf<Boolean?>(null) }
    var blogCoverEnabled by remember { mutableStateOf<Boolean?>(null) }
    var loading by remember { mutableStateOf(true) }
    var savingAssistant by remember { mutableStateOf(false) }
    var savingCaption by remember { mutableStateOf(false) }
    var savingBlog by remember { mutableStateOf(false) }

    var dialogVisible by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<Long?>(null) }
    var formName by remember { mutableStateOf("") }
    var formType by remember { mutableStateOf("LLM") }
    var formProvider by remember { mutableStateOf("OPENAI") }
    var formBaseUrl by remember { mutableStateOf("") }
    var formApiKey by remember { mutableStateOf("") }
    var formSecretKey by remember { mutableStateOf("") }
    var formModel by remember { mutableStateOf("") }
    var formTimeout by remember { mutableStateOf("") }
    var apiKeySet by remember { mutableStateOf(false) }
    var secretKeySet by remember { mutableStateOf(false) }
    var savingModel by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<JsonObject?>(null) }

    fun load() {
        loading = true
        scope.launch {
            try {
                models = env.api.get<JsonElement>("/ai/models").asArray.mapNotNull { it as? JsonObject }
                features = env.api.get<JsonElement>("/ai/features").asArray.mapNotNull { it as? JsonObject }
                assistantEnabled = runCatching { env.api.get<JsonElement>("/ai/assistant/status").asObject?.boolOrNull("enabled") }.getOrNull()
                photoCaptionEnabled = runCatching { env.api.get<JsonElement>("/photo/ai-caption").asObject?.boolOrNull("enabled") }.getOrNull() ?: false
                blogCoverEnabled = runCatching { env.api.get<JsonElement>("/blog/ai-cover").asObject?.boolOrNull("enabled") }.getOrNull() ?: false
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "加载失败")
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun openModel(row: JsonObject?) {
        editId = row?.longOrNull("id")
        formName = row?.string("name") ?: ""
        formType = row?.string("type") ?: "LLM"
        formProvider = row?.string("provider") ?: "OPENAI"
        if (formType != "ASR") formProvider = "OPENAI"
        formBaseUrl = row?.string("baseUrl") ?: ""
        formModel = row?.string("model") ?: ""
        formTimeout = row?.longOrNull("timeoutMs")?.toString() ?: ""
        formApiKey = ""
        formSecretKey = ""
        apiKeySet = row?.bool("apiKeySet") == true
        secretKeySet = row?.bool("secretKeySet") == true
        dialogVisible = true
    }

    fun saveModel() {
        if (formName.isBlank() || formType.isBlank() || formModel.isBlank()) {
            context.toast("请填写模型名称、类型与模型标识")
            return
        }
        if (savingModel) return
        savingModel = true
        scope.launch {
            try {
                val baseUrl = if (formProvider == "BAIDU" && formBaseUrl.isBlank()) "https://vop.baidu.com/server_api" else formBaseUrl
                val body = buildJsonObject {
                    put("name", formName)
                    put("type", formType)
                    put("provider", if (formType == "ASR") formProvider.ifBlank { "OPENAI" } else "OPENAI")
                    put("baseUrl", baseUrl)
                    put("model", formModel)
                    put("timeoutMs", formTimeout.trim())
                    if (formApiKey.isNotBlank()) put("apiKey", formApiKey)
                    if (formSecretKey.isNotBlank()) put("secretKey", formSecretKey)
                }
                val id = editId
                if (id != null) {
                    env.api.put<JsonElement, JsonElement>("/ai/models/$id", body)
                } else {
                    env.api.post<JsonElement, JsonElement>("/ai/models", body)
                }
                context.toast("已保存")
                dialogVisible = false
                load()
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingModel = false
            }
        }
    }

    fun setAssistant(next: Boolean) {
        if (savingAssistant || assistantEnabled == null) return
        savingAssistant = true
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>("/ai/assistant/settings", buildJsonObject { put("enabled", next) })
                assistantEnabled = next
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingAssistant = false
            }
        }
    }

    fun setCaption(next: Boolean) {
        if (savingCaption || photoCaptionEnabled == null) return
        savingCaption = true
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>("/photo/ai-caption/settings", buildJsonObject { put("enabled", next) })
                photoCaptionEnabled = next
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingCaption = false
            }
        }
    }

    fun setBlogCover(next: Boolean) {
        if (savingBlog || blogCoverEnabled == null) return
        savingBlog = true
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>("/blog/ai-cover/settings", buildJsonObject { put("enabled", next) })
                blogCoverEnabled = next
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
            } finally {
                savingBlog = false
            }
        }
    }

    fun bindFeature(featureCode: String, modelId: String?, fallbackModelId: String?) {
        scope.launch {
            try {
                val body = buildJsonObject {
                    put("modelId", if (modelId.isNullOrBlank()) JsonNull else JsonPrimitive(modelId.toLong()))
                    put("fallbackModelId", if (fallbackModelId.isNullOrBlank()) JsonNull else JsonPrimitive(fallbackModelId.toLong()))
                }
                env.api.put<JsonElement, JsonElement>("/ai/features/$featureCode", body)
                context.toast("已保存")
                load()
            } catch (e: Exception) {
                context.toast((e as? ApiError)?.userMessage ?: "保存失败")
                load()
            }
        }
    }

    SettingsCard(title = "家庭 AI 配置(模型池 + 功能绑定)") {
        HintText("先添加模型，再给每个功能选一个模型；Key 保存后不再显示。")
        Spacer(Modifier.height(8.dp))
        SettingsSwitchRow(
            title = "启用本家庭的 AI 助手",
            checked = assistantEnabled == true,
            onCheckedChange = { setAssistant(it) },
            enabled = assistantEnabled != null && !savingAssistant,
        )
        SettingsSwitchRow(
            title = "为新上传照片自动生成标题描述",
            checked = photoCaptionEnabled == true,
            onCheckedChange = { setCaption(it) },
            enabled = photoCaptionEnabled != null && !savingCaption,
        )
        HintText("开启后，新上传的照片会由 AI 看图补上标题和描述；单张照片也可以在相册里手动生成。需要先在下方「功能绑定」里给「照片看图」选一个支持图片输入的语言模型。")
        Spacer(Modifier.height(4.dp))
        SettingsSwitchRow(
            title = "允许博客使用 AI 生成封面",
            checked = blogCoverEnabled == true,
            onCheckedChange = { setBlogCover(it) },
            enabled = blogCoverEnabled != null && !savingBlog,
        )
        HintText("开启后，博客编辑页的封面上传框右侧会出现 AI 生图按钮，按标题与正文生成一张横版封面。需要先在下方「功能绑定」里为「图片生成」选好图片模型。")

        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("模型池", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            EpButton(text = "添加模型", onClick = { openModel(null) }, kind = EpButtonKind.Primary, plain = true, small = true)
        }
        Spacer(Modifier.height(8.dp))
        if (models.isEmpty()) {
            SettingsEmpty("暂无模型")
        } else {
            EpTable(
                headers = listOf(
                    "模型名称" to 1.2f,
                    "类型" to 1.1f,
                    "模型标识" to 1.2f,
                    "服务地址(OpenAI 兼容,不含路径)" to 1.4f,
                    "操作" to 0.8f,
                ),
                rowCount = models.size,
            ) { index ->
                val m = models[index]
                Text(m.string("name") ?: "", color = palette.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.2f).padding(end = 6.dp))
                Row(modifier = Modifier.weight(1.1f).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    EpTag(aiTypeLabel(m.string("type")), EpTagKind.Default)
                    if (m.string("provider") == "BAIDU") {
                        EpTag("百度短语音", EpTagKind.Info)
                    } else if (m.bool("builtin")) {
                        EpTag("内置", EpTagKind.Info)
                    }
                }
                Text(m.string("model") ?: "", color = palette.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.2f).padding(end = 6.dp))
                Text(m.string("baseUrl") ?: "", color = palette.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f).padding(end = 6.dp))
                Row(modifier = Modifier.weight(0.8f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (m.bool("builtin")) {
                        Text("—", color = palette.text3, fontSize = 12.sp)
                    } else {
                        BoxIconButton(glyph = EpGlyph.Edit, onClick = { openModel(m) })
                        BoxIconButton(glyph = EpGlyph.Delete, danger = true, onClick = { deleteTarget = m })
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("功能绑定", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        features.forEach { feature ->
            val code = feature.string("featureCode") ?: ""
            val types = feature.array("modelTypes").mapNotNull { (it as? JsonPrimitive)?.content }
            val candidates = models.filter { types.isEmpty() || types.contains(it.string("type")) }
            val currentId = feature.longOrNull("modelId")?.toString() ?: ""
            val fallbackId = feature.longOrNull("fallbackModelId")?.toString() ?: ""
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(aiFeatureLabel(code), color = palette.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    EpGlyphIcon(
                        if (feature.bool("available")) EpGlyph.Check else EpGlyph.Delete,
                        if (feature.bool("available")) palette.brand else palette.text3,
                        size = 16.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (feature.bool("available")) "可用" else "未配置",
                        color = if (feature.bool("available")) palette.brand else palette.text3,
                        fontSize = 11.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSelect(
                        value = currentId,
                        options = candidates.map { it.long("id").toString() to "${it.string("name") ?: ""} (${it.string("model") ?: ""})" },
                        onSelect = { bindFeature(code, it, fallbackId) },
                        modifier = Modifier.weight(1.2f),
                        placeholder = "未选择(该功能停用)",
                        clearable = true,
                    )
                    SettingsSelect(
                        value = fallbackId,
                        options = candidates.filter { it.long("id").toString() != currentId }.map { it.long("id").toString() to "${it.string("name") ?: ""} (${it.string("model") ?: ""})" },
                        onSelect = { bindFeature(code, currentId.ifBlank { null }, it) },
                        modifier = Modifier.weight(1f),
                        placeholder = "兜底模型(可选)",
                        clearable = true,
                    )
                }
            }
        }
    }

    if (dialogVisible) {
        EpDialog(
            title = if (editId != null) "编辑" else "添加模型",
            onDismiss = { if (!savingModel) dialogVisible = false },
            width = 480.dp,
            footer = {
                EpButton(text = "取消", onClick = { dialogVisible = false }, enabled = !savingModel, dialog = true)
                EpButton(text = "确定", onClick = { saveModel() }, kind = EpButtonKind.Primary, loading = savingModel, enabled = !savingModel, dialog = true)
            },
        ) {
            EpField(label = "模型名称") {
                EpInput(value = formName, onValueChange = { formName = it }, placeholder = "如 GLM 快模型")
            }
            EpField(label = "类型") {
                SettingsSelect(
                    value = formType,
                    options = listOf("LLM" to "语言模型", "IMAGE" to "图片模型", "ASR" to "语音模型"),
                    onSelect = {
                        formType = it
                        if (it != "ASR") formProvider = "OPENAI"
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (formType == "ASR") {
                EpField(label = "协议/服务商") {
                    SettingsSelect(
                        value = formProvider,
                        options = listOf("OPENAI" to "OpenAI 兼容", "BAIDU" to "百度短语音"),
                        onSelect = { formProvider = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val baidu = formType == "ASR" && formProvider == "BAIDU"
            EpField(label = if (baidu) "识别接口地址(百度 server_api)" else "服务地址(OpenAI 兼容,不含路径)") {
                EpInput(
                    value = formBaseUrl,
                    onValueChange = { formBaseUrl = it },
                    placeholder = if (baidu) "https://vop.baidu.com/server_api" else "https://api.deepseek.com",
                )
            }
            EpField(label = "API Key") {
                EpInput(
                    value = formApiKey,
                    onValueChange = { formApiKey = it },
                    placeholder = if (apiKeySet) "已配置,留空保留原值" else "必填",
                    password = true,
                )
            }
            if (baidu) {
                EpField(label = "Secret Key") {
                    EpInput(
                        value = formSecretKey,
                        onValueChange = { formSecretKey = it },
                        placeholder = if (secretKeySet) "已配置,留空保留原值" else "百度 Secret Key(换 access_token)",
                        password = true,
                    )
                }
            }
            EpField(label = "模型标识") {
                EpInput(
                    value = formModel,
                    onValueChange = { formModel = it },
                    placeholder = if (baidu) "dev_pid 如 1537(普通话)" else "如 deepseek-chat",
                )
            }
            EpField(label = "调用超时(毫秒)") {
                EpInput(
                    value = formTimeout,
                    onValueChange = { formTimeout = it.filter(Char::isDigit) },
                    placeholder = "缺省 30000",
                )
            }
        }
    }

    deleteTarget?.let { m ->
        EpConfirmDialog(
            title = "删除",
            message = "删除该模型后,绑定它的功能将变为未配置(停用)。确定删除?",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                scope.launch {
                    try {
                        env.api.delete<JsonElement>("/ai/models/${m.long("id")}")
                        context.toast("模型已删除")
                        deleteTarget = null
                        load()
                    } catch (e: Exception) {
                        context.toast((e as? ApiError)?.userMessage ?: "删除失败")
                        deleteTarget = null
                    }
                }
            },
        )
    }
}

@Composable
internal fun BoxIconButton(
    glyph: EpGlyph,
    onClick: () -> Unit,
    danger: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 28.dp,
) {
    val palette = LocalPalette.current
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(7.dp))
            .epClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EpGlyphIcon(glyph, if (danger) palette.danger else palette.text2, size = 15.dp)
    }
}

private fun aiTypeLabel(type: String?): String = when (type) {
    "LLM" -> "语言模型"
    "IMAGE" -> "图片模型"
    "ASR" -> "语音模型"
    "LOCAL" -> "本地规则"
    else -> type.orEmpty()
}

private fun aiFeatureLabel(code: String): String = when (code) {
    "ITEM_FIND" -> "物品寻找"
    "ITEM_PUT" -> "物品放物"
    "CHAT" -> "AI 对话"
    "IMAGE" -> "图片生成"
    "WEATHER_IMAGE" -> "天气生图"
    "ASR" -> "语音识别"
    "OSS_UPGRADE_EVAL" -> "升级评估"
    "ASSISTANT" -> "AI 助手"
    "PHOTO_CAPTION" -> "照片看图"
    else -> code
}
