package top.ihomy.app.nativeclient.features.book

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.ChoiceChip
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpField
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette

private data class CsvImportField(val key: String, val label: String, val required: Boolean)

private val CSV_IMPORT_FIELDS = listOf(
    CsvImportField("dateCol", "日期", true),
    CsvImportField("typeCol", "类型", false),
    CsvImportField("amountCol", "金额", true),
    CsvImportField("categoryCol", "分类", false),
    CsvImportField("accountCol", "账户", false),
    CsvImportField("remarkCol", "备注", false),
)

private fun CsvMapping.col(key: String): Int = when (key) {
    "dateCol" -> dateCol
    "typeCol" -> typeCol
    "amountCol" -> amountCol
    "categoryCol" -> categoryCol
    "accountCol" -> accountCol
    "remarkCol" -> remarkCol
    else -> -1
}

private fun CsvMapping.withCol(key: String, value: Int): CsvMapping = when (key) {
    "dateCol" -> copy(dateCol = value)
    "typeCol" -> copy(typeCol = value)
    "amountCol" -> copy(amountCol = value)
    "categoryCol" -> copy(categoryCol = value)
    "accountCol" -> copy(accountCol = value)
    "remarkCol" -> copy(remarkCol = value)
    else -> this
}

/** 读取 SAF 文件字节;超过 [maxBytes] 时返回 null(不把超大文件整个读进内存) */
private fun readUriLimited(resolver: ContentResolver, uri: Uri, maxBytes: Int): ByteArray? {
    val input = resolver.openInputStream(uri) ?: return ByteArray(0)
    return input.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        var tooBig = false
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) {
                tooBig = true
                break
            }
            out.write(buf, 0, n)
        }
        if (tooBig) null else out.toByteArray()
    }
}

private data class PickedCsvMeta(val name: String, val size: Long?)

private fun queryPickedMeta(resolver: ContentResolver, uri: Uri): PickedCsvMeta {
    var name = uri.lastPathSegment ?: "import.csv"
    var size: Long? = null
    try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && !c.isNull(nameIdx)) {
                    c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
            }
        }
    } catch (_: Throwable) {
        // 个别提供方不支持查询,名称退回 URI 末段,大小在读取时再限制
    }
    return PickedCsvMeta(name, size)
}

/**
 * 银行流水 CSV 导入向导(选文件 → 列映射 → 预览校验 → 导入结果),
 * 选项、校验文案、接口载荷与 Web views/book/import/ImportDialog.vue 保持一致。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookCsvImportDialog(
    onDismiss: () -> Unit,
    onImported: () -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(0) }
    var fileName by remember { mutableStateOf("") }
    var fileBytes by remember { mutableStateOf<ByteArray?>(null) }
    var parsed by remember { mutableStateOf(CsvData()) }
    var mapping by remember { mutableStateOf(CsvMapping()) }
    var result by remember { mutableStateOf<BookImportResult?>(null) }
    var importing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }

    val headers = parsed.headers
    val hasHeader = mapping.headerRows > 0
    val columnsReady = mapping.dateCol >= 0 && mapping.amountCol >= 0
    val preview = remember(parsed, mapping, columnsReady) {
        if (columnsReady) previewCsvRows(parsed, mapping) else CsvPreview(0, 0, 0, emptyList())
    }

    fun resetWizard() {
        step = 0
        fileName = ""
        fileBytes = null
        parsed = CsvData()
        mapping = CsvMapping()
        result = null
        importing = false
    }

    fun loadPicked(uri: Uri) {
        if (reading) return
        reading = true
        scope.launch {
            try {
                val resolver = context.contentResolver
                val meta = withContext(Dispatchers.IO) { queryPickedMeta(resolver, uri) }
                if (meta.size != null && meta.size > CSV_MAX_BYTES) {
                    showToast(context, "文件超过 2MB，请拆分后再导入")
                    return@launch
                }
                val bytes = withContext(Dispatchers.IO) { readUriLimited(resolver, uri, CSV_MAX_BYTES) }
                if (bytes == null) {
                    showToast(context, "文件超过 2MB，请拆分后再导入")
                    return@launch
                }
                val text = decodeCsvBuffer(bytes)
                val data = parseCsv(text)
                val skipRows = if (mapping.headerRows > 0) mapping.headerRows else 0
                val dataRows = maxOf(0, data.rows.size - skipRows)
                if (dataRows > CSV_MAX_ROWS) {
                    showToast(context, "文件超过 2000 行，请拆分后再导入")
                    return@launch
                }
                if (data.rows.isEmpty()) {
                    showToast(context, "文件里没有可导入的数据")
                    return@launch
                }
                fileBytes = bytes
                fileName = meta.name
                parsed = data
                mapping = guessCsvMapping(data.headers).copy(headerRows = 1)
                step = 1
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                reading = false
            }
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadPicked(uri)
    }

    fun onImport() {
        if (importing) return
        val bytes = fileBytes ?: return
        importing = true
        scope.launch {
            try {
                val parts = ArrayList<MultipartBody.Part>()
                parts.add(
                    MultipartBody.Part.createFormData(
                        "file",
                        fileName.ifBlank { "import.csv" },
                        bytes.toRequestBody("text/csv".toMediaType()),
                    ),
                )
                // 字段顺序与 Web FormData 一致:六个列号 + 表头行数
                parts.add(MultipartBody.Part.createFormData("dateCol", mapping.dateCol.toString()))
                parts.add(MultipartBody.Part.createFormData("typeCol", mapping.typeCol.toString()))
                parts.add(MultipartBody.Part.createFormData("amountCol", mapping.amountCol.toString()))
                parts.add(MultipartBody.Part.createFormData("categoryCol", mapping.categoryCol.toString()))
                parts.add(MultipartBody.Part.createFormData("accountCol", mapping.accountCol.toString()))
                parts.add(MultipartBody.Part.createFormData("remarkCol", mapping.remarkCol.toString()))
                parts.add(MultipartBody.Part.createFormData("headerRows", mapping.headerRows.toString()))
                val res = env.api.postMultipart<BookImportResult>("/book/import", parts)
                result = res
                step = 3
                onImported()
            } catch (e: Throwable) {
                showToast(context, apiMessage(e))
            } finally {
                importing = false
            }
        }
    }

    fun columnLabel(header: String, index: Int): String {
        val text = header.trim()
        return if (hasHeader && text.isNotEmpty()) "第 ${index + 1} 列：$text" else "第 ${index + 1} 列"
    }

    EpDialog(
        title = "导入银行流水",
        onDismiss = { if (!importing) onDismiss() },
        width = 820.dp,
        footer = {
            EpButton(
                "关闭",
                onClick = onDismiss,
                kind = EpButtonKind.Text,
                dialog = true,
                enabled = !importing,
            )
            if (step == 1) {
                EpButton("上一步", onClick = { step = 0 }, dialog = true, enabled = !importing)
                EpButton(
                    "下一步",
                    onClick = { step = 2 },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    enabled = columnsReady && !importing,
                )
            }
            if (step == 2) {
                EpButton("上一步", onClick = { step = 1 }, dialog = true, enabled = !importing)
                EpButton(
                    "开始导入",
                    onClick = { onImport() },
                    kind = EpButtonKind.Primary,
                    dialog = true,
                    loading = importing,
                    enabled = preview.valid > 0,
                )
            }
            if (step == 3) {
                EpButton("再导入一个文件", onClick = { resetWizard() }, kind = EpButtonKind.Primary, dialog = true)
            }
        },
    ) {
        ImportStepHeader(step = step)
        Spacer(Modifier.height(14.dp))

        if (step == 0) {
            Text(
                text = "支持 UTF-8 / GBK 编码的 CSV，单次最多 2MB、2000 行；第一行可以是表头。",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(12.dp))
            EpButton(
                "选择 CSV 文件",
                onClick = {
                    if (!reading) {
                        pickLauncher.launch(
                            arrayOf(
                                "text/csv",
                                "text/comma-separated-values",
                                "application/csv",
                                "text/plain",
                                "application/vnd.ms-excel",
                                "*/*",
                            ),
                        )
                    }
                },
                kind = EpButtonKind.Primary,
                loading = reading,
                enabled = !reading,
            )
            if (fileName.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "已选择：$fileName",
                    color = palette.text,
                    fontSize = 13.sp,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                )
            }
        } else if (step == 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChoiceChip(
                    text = "首行是表头",
                    selected = hasHeader,
                    onClick = { mapping = mapping.copy(headerRows = if (hasHeader) 0 else 1) },
                )
                Text(
                    text = "把表格的列对应到记账字段，日期与金额必填。",
                    color = palette.text2,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            val fieldBlocks: @Composable (CsvImportField) -> Unit = { field ->
                EpField(if (field.required) "${field.label} *" else field.label) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChoiceChip(
                            text = "不导入该列",
                            selected = mapping.col(field.key) == -1,
                            onClick = { mapping = mapping.withCol(field.key, -1) },
                        )
                        headers.forEachIndexed { index, header ->
                            ChoiceChip(
                                text = columnLabel(header, index),
                                selected = mapping.col(field.key) == index,
                                onClick = { mapping = mapping.withCol(field.key, index) },
                            )
                        }
                    }
                }
            }
            if (LocalDeviceLayout.current.isTablet) {
                CSV_IMPORT_FIELDS.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        pair.forEach { field ->
                            Box(modifier = Modifier.weight(1f)) { fieldBlocks(field) }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                CSV_IMPORT_FIELDS.forEach { field -> fieldBlocks(field) }
            }
            Text(
                text = "类型可以不选：按金额正负自动判断（负数支出、正数收入）。账户按名称匹配家庭账户，匹配不到的行会报错。",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
        } else if (step == 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "数据行 ${preview.total}", color = palette.text2, fontSize = 13.sp)
                Text(
                    text = "可导入 ${preview.valid}",
                    color = palette.green,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "有问题 ${preview.invalid}",
                    color = if (preview.invalid > 0) palette.danger else palette.text2,
                    fontSize = 13.sp,
                    fontWeight = if (preview.invalid > 0) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Spacer(Modifier.height(10.dp))
            if (preview.samples.isNotEmpty()) {
                ImportTableHeader(columns = listOf("行号" to 0.18f, "校验" to 0.32f, "原始内容" to 0.50f))
                preview.samples.forEach { sample ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = sample.line.toString(),
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(0.18f),
                        )
                        Text(
                            text = if (sample.ok) "可以导入" else csvImportErrorText(sample.message),
                            color = if (sample.ok) palette.green else palette.danger,
                            fontSize = 12.sp,
                            fontWeight = if (sample.ok) FontWeight.Normal else FontWeight.Medium,
                            modifier = Modifier.weight(0.32f).padding(end = 8.dp),
                        )
                        Text(
                            text = sample.cells.joinToString(" | "),
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(0.50f),
                        )
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().height(1.dp)
                            .background(palette.border.copy(alpha = 0.35f)),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "这里只预览前几行；导入时全部行都会再校验一次。",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
        } else {
            val res = result
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "成功 ${res?.success ?: 0} 条",
                    color = palette.green,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "失败 ${res?.failed ?: 0} 条",
                    color = if ((res?.failed ?: 0) > 0) palette.danger else palette.text2,
                    fontSize = 14.sp,
                    fontWeight = if ((res?.failed ?: 0) > 0) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            val errors = res?.errors ?: emptyList()
            if (errors.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                ImportTableHeader(columns = listOf("行号" to 0.18f, "原因" to 0.82f))
                errors.forEach { err ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = err.line.toString(),
                            color = palette.text2,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(0.18f),
                        )
                        Text(
                            text = err.message,
                            color = palette.danger,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(0.82f),
                        )
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().height(1.dp)
                            .background(palette.border.copy(alpha = 0.35f)),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "失败的行没有写入，改正后再导入一次即可。",
                color = palette.text2,
                fontSize = 12.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun ImportStepHeader(step: Int) {
    val palette = LocalPalette.current
    val titles = listOf("选择文件", "列映射", "预览", "结果")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val shape = RoundedCornerShape(6.dp)
        titles.forEachIndexed { index, title ->
            val done = index < step
            val active = index == step
            val circleColor = when {
                done -> palette.green
                active -> palette.brand
                else -> palette.border
            }
            val ink = when {
                done || active -> palette.brandText
                else -> palette.text3
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(circleColor)
                        .size(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (done) "✓" else "${index + 1}",
                        color = ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .clip(shape)
                        .background(if (active) palette.leafWash else Color.Transparent)
                        .border(
                            1.dp,
                            if (active) palette.brand.copy(alpha = 0.5f) else Color.Transparent,
                            shape,
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = title,
                        color = if (active) palette.brand else if (done) palette.green else palette.text3,
                        fontSize = 11.sp,
                        fontWeight = if (active || done) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportTableHeader(columns: List<Pair<String, Float>>) {
    val palette = LocalPalette.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            columns.forEach { (label, weight) ->
                Text(
                    text = label,
                    color = palette.text2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(weight).padding(end = 8.dp),
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().height(1.dp)
                .background(palette.border.copy(alpha = 0.6f)),
        )
    }
}
