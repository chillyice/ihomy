package top.ihomy.app.nativeclient.features.settings

import top.ihomy.app.nativeclient.core.design.LocalPalette
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpConfirmDialog
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpTable
import top.ihomy.app.nativeclient.core.design.EpTag
import top.ihomy.app.nativeclient.core.net.ApiError

@Composable
internal fun SettingsBackupPanel() {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var jobs by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var showCreateConfirm by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<JsonObject?>(null) }
    var downloadingId by remember { mutableStateOf<Long?>(null) }

    val running = jobs.any { it.string("status") == "RUNNING" }

    suspend fun load() {
        loading = true
        try {
            val data = env.api.get<JsonElement>("/backup/jobs", mapOf("current" to "1", "size" to "10"))
            val root = data.asObject
            jobs = when {
                data is kotlinx.serialization.json.JsonArray -> data.mapNotNull { it as? JsonObject }
                root != null -> root.objects("records").ifEmpty { root.objects("list") }
                else -> emptyList()
            }
        } catch (e: Exception) {
            context.toast((e as? ApiError)?.userMessage ?: "加载失败")
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (true) {
            delay(5000)
            try {
                val data = env.api.get<JsonElement>("/backup/jobs", mapOf("current" to "1", "size" to "10"))
                val root = data.asObject
                jobs = when {
                    data is kotlinx.serialization.json.JsonArray -> data.mapNotNull { it as? JsonObject }
                    root != null -> root.objects("records").ifEmpty { root.objects("list") }
                    else -> emptyList()
                }
                if (jobs.none { it.string("status") == "RUNNING" }) break
            } catch (_: Exception) {
                break
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsCard(title = "家庭数据导出") {
            HintText("把本家庭的成员、内容与上传文件打成一个迁移包,换服务器或换家庭实例时用它带走数据。")
            Spacer(Modifier.height(8.dp))
            NoticeInfo("包里包含:家庭成员与账号关系、全部内容记录(博客/日记/照片/视频/愿望/图书/记账/日程等)、被这些记录引用的上传文件,以及一份恢复说明。不包含系统级配置与其他家庭的数据。")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EpButton(
                    text = "生成数据包",
                    onClick = { showCreateConfirm = true },
                    kind = EpButtonKind.Primary,
                    loading = creating,
                    enabled = !running && !creating,
                )
                EpButton(text = "刷新", onClick = { scope.launch { load() } }, loading = loading)
            }
            if (running) {
                Spacer(Modifier.height(6.dp))
                HintText("正在生成,完成后可在列表中下载…")
            }
            Spacer(Modifier.height(12.dp))
            if (jobs.isEmpty()) {
                SettingsEmpty("还没有导出记录")
            } else {
                EpTable(
                    headers = listOf(
                        "开始时间" to 1.5f,
                        "大小" to 0.9f,
                        "文件数" to 0.7f,
                        "状态" to 0.9f,
                        "信息" to 1.6f,
                        "操作" to 0.7f,
                    ),
                    rowCount = jobs.size,
                ) { index ->
                    val job = jobs[index]
                    val id = job.long("id")
                    val status = job.string("status")
                    Text(formatDateTime(job.string("startedAt")).ifBlank { "—" }, color = LocalPalette.current.text2, fontSize = 11.sp, modifier = Modifier.weight(1.5f).padding(end = 4.dp))
                    Text(formatBytes(job.longOrNull("sizeBytes")), color = LocalPalette.current.text2, fontSize = 11.sp, modifier = Modifier.weight(0.9f).padding(end = 4.dp))
                    Text(job.long("fileCount").toString(), color = LocalPalette.current.text2, fontSize = 11.sp, modifier = Modifier.weight(0.7f).padding(end = 4.dp))
                    androidx.compose.foundation.layout.Box(modifier = Modifier.weight(0.9f).padding(end = 4.dp)) {
                        EpTag(backupStatusLabel(status), statusTagKind(status))
                    }
                    Text(job.string("message") ?: "", color = LocalPalette.current.text2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.6f).padding(end = 4.dp))
                    Row(modifier = Modifier.weight(0.7f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (status == "SUCCESS") {
                            BoxIconButton(glyph = EpGlyph.ArrowDown, onClick = {
                                if (downloadingId == null) {
                                    downloadingId = id
                                    scope.launch {
                                        val result = downloadApiFile(
                                            context,
                                            env,
                                            "/backup/jobs/$id/download",
                                            filename = "ihomy-family-$id.zip",
                                            mime = "application/zip",
                                        )
                                        downloadingId = null
                                        if (result.ok) context.toast("已保存到 ${result.path}")
                                        else context.toast(result.error.ifBlank { "下载失败" })
                                    }
                                }
                            })
                        }
                        if (status != "RUNNING") {
                            BoxIconButton(glyph = EpGlyph.Delete, danger = true, onClick = { deleteTarget = job })
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            HintText("恢复方式:下载后按包内的 RESTORE.md 在服务器上导入;站内不提供直接覆盖恢复,避免误操作。导出包由运维按保留策略清理,重要的请下载到本地保存。")
        }
    }

    if (showCreateConfirm) {
        EpConfirmDialog(
            title = "提示",
            message = "将把本家庭的数据库记录与引用文件打包,数据较多时需要几分钟。确定现在生成吗?",
            onDismiss = { showCreateConfirm = false },
            onConfirm = {
                showCreateConfirm = false
                creating = true
                scope.launch {
                    try {
                        env.api.post<JsonElement, JsonElement>("/backup/jobs", buildJsonObject {})
                        context.toast("已开始生成,完成后可在列表下载")
                        load()
                    } catch (e: Exception) {
                        context.toast((e as? ApiError)?.userMessage ?: "创建失败")
                    } finally {
                        creating = false
                    }
                }
            },
            busy = creating,
        )
    }

    deleteTarget?.let { job ->
        EpConfirmDialog(
            title = "提示",
            message = "删除后该数据包无法再下载,确定删除吗?",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                scope.launch {
                    try {
                        env.api.delete<JsonElement>("/backup/jobs/${job.long("id")}")
                        context.toast("已删除数据包")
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
private fun NoticeInfo(text: String) {
    val palette = LocalPalette.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.brand.copy(alpha = 0.08f))
            .border(1.dp, palette.brand.copy(alpha = 0.18f), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, color = palette.text2, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

private fun backupStatusLabel(status: String?): String = when (status) {
    "RUNNING" -> "生成中"
    "SUCCESS" -> "已完成"
    "FAILED" -> "失败"
    "PURGED" -> "已清理"
    else -> status.orEmpty()
}
