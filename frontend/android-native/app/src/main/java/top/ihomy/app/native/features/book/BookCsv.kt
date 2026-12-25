package top.ihomy.app.nativeclient.features.book

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

// 银行流水 CSV 导入/导出的纯函数口径:逐项对齐 Web utils/csvLite.js 与 utils/bookLedger.js ledgerCsvRows。

internal const val CSV_MAX_ROWS = 2000
internal const val CSV_MAX_BYTES = 2 * 1024 * 1024

/** 列映射:列号从 0 起,-1 表示不映射;日期与金额必填;headerRows 默认 1(首行是表头)。 */
internal data class CsvMapping(
    val dateCol: Int = -1,
    val typeCol: Int = -1,
    val amountCol: Int = -1,
    val categoryCol: Int = -1,
    val accountCol: Int = -1,
    val remarkCol: Int = -1,
    val headerRows: Int = 1,
)

internal data class CsvRow(val line: Int, val cells: List<String>)

internal data class CsvData(
    val headers: List<String> = emptyList(),
    val rows: List<CsvRow> = emptyList(),
)

internal data class CsvPreviewData(
    val date: String,
    val type: String,
    val amount: Double,
    val category: String,
    val account: String?,
    val remark: String?,
)

internal data class CsvPreviewSample(
    val line: Int,
    val cells: List<String>,
    val ok: Boolean,
    val message: String? = null,
)

internal data class CsvPreview(
    val total: Int,
    val valid: Int,
    val invalid: Int,
    val samples: List<CsvPreviewSample>,
)

internal val CSV_IMPORT_ERROR_TEXT = mapOf(
    "dateEmpty" to "日期为空",
    "dateBad" to "日期无法识别",
    "amountEmpty" to "金额为空",
    "amountBad" to "金额无法识别",
    "amountZero" to "金额不能为 0",
    "typeBad" to "类型无法识别",
    "transferUnsupported" to "暂不支持导入转账",
    "categoryTooLong" to "分类最多 30 字",
    "remarkTooLong" to "备注最多 200 字",
)

internal fun csvImportErrorText(key: String?): String = CSV_IMPORT_ERROR_TEXT[key] ?: key.orEmpty()

/** 表头关键词 → 映射字段(小写包含匹配,先命中先得) */
private val CSV_HEADER_HINTS: List<Pair<String, List<String>>> = listOf(
    "dateCol" to listOf("日期", "交易时间", "交易日期", "记账日期", "date", "time"),
    "typeCol" to listOf("类型", "收支", "方向", "type"),
    "amountCol" to listOf("金额", "发生额", "amount", "money"),
    "categoryCol" to listOf("分类", "类别", "category"),
    "accountCol" to listOf("账户", "账号", "卡号", "account"),
    "remarkCol" to listOf("备注", "摘要", "说明", "商品", "remark", "memo", "note"),
)

internal fun guessCsvMapping(headers: List<String>): CsvMapping {
    var mapping = CsvMapping()
    val used = HashSet<Int>()
    for ((key, words) in CSV_HEADER_HINTS) {
        val idx = headers.indices.firstOrNull { i ->
            i !in used && words.any { w -> headers[i].lowercase().contains(w) }
        } ?: -1
        if (idx >= 0) {
            used.add(idx)
            mapping = when (key) {
                "dateCol" -> mapping.copy(dateCol = idx)
                "typeCol" -> mapping.copy(typeCol = idx)
                "amountCol" -> mapping.copy(amountCol = idx)
                "categoryCol" -> mapping.copy(categoryCol = idx)
                "accountCol" -> mapping.copy(accountCol = idx)
                "remarkCol" -> mapping.copy(remarkCol = idx)
                else -> mapping
            }
        }
    }
    return mapping
}

/**
 * 解码上传的 CSV 字节:先看 BOM,再按 UTF-8 严格解码,
 * 失败(抛错)时按 GBK 解码,兼容老银行导出的中文 CSV;GBK 也不可用时退回 UTF-8 替换符。
 */
internal fun decodeCsvBuffer(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
        return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
    }
    return try {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: Throwable) {
        try {
            String(bytes, Charset.forName("GBK"))
        } catch (_: Throwable) {
            String(bytes, StandardCharsets.UTF_8)
        }
    }
}

/**
 * 解析 CSV 文本:支持引号内逗号/换行、"" 转义、CRLF/LF、BOM;空行跳过。
 * headers 为第一条记录(交给调用方决定是否跳过表头),rows 的 line 从 1 起。
 */
internal fun parseCsv(text: String): CsvData {
    val src = text.removePrefix("\uFEFF")
    val records = ArrayList<CsvRow>()
    var cells = ArrayList<String>()
    val cell = StringBuilder()
    var quoted = false
    var line = 1
    var startLine = 1
    var started = false

    fun pushCell() {
        cells.add(cell.toString())
        cell.setLength(0)
    }

    fun pushRecord() {
        pushCell()
        val blank = cells.size == 1 && cells[0].trim().isEmpty()
        if (!blank) records.add(CsvRow(startLine, cells.toList()))
        cells = ArrayList()
        started = false
    }

    var i = 0
    while (i < src.length) {
        val ch = src[i]
        if (!started) {
            startLine = line
            started = true
        }
        if (quoted) {
            if (ch == '"') {
                if (i + 1 < src.length && src[i + 1] == '"') {
                    cell.append('"')
                    i++
                } else {
                    quoted = false
                }
            } else {
                if (ch == '\n') line++
                cell.append(ch)
            }
            i++
            continue
        }
        when {
            ch == '"' && cell.isEmpty() -> quoted = true
            ch == ',' -> pushCell()
            ch == '\r' || ch == '\n' -> {
                if (ch == '\r' && i + 1 < src.length && src[i + 1] == '\n') i++
                pushRecord()
                line++
            }
            else -> cell.append(ch)
        }
        i++
    }
    if (cell.isNotEmpty() || cells.isNotEmpty()) pushRecord()
    return CsvData(records.firstOrNull()?.cells ?: emptyList(), records)
}

/** 金额解析(与后端同口径):去货币符号/千分位/空格,括号记为负 */
internal fun parseCsvAmount(raw: String?): Double? {
    var s = (raw ?: "").trim()
        .replace(Regex("[¥￥,\\s]"), "")
        .replace('−', '-')
        .replace('－', '-')
    if (s.isEmpty()) return null
    var negative = false
    if (s.startsWith("(") && s.endsWith(")")) {
        negative = true
        s = s.substring(1, s.length - 1)
    }
    if (!Regex("^-?\\d+(\\.\\d+)?$").matches(s)) return null
    val v = s.toDoubleOrNull() ?: return null
    if (!v.isFinite()) return null
    return if (negative) -v else v
}

/** 日期解析:2026-01-05 / 2026/1/5 / 2026.1.5 / 2026年1月5日 / 20260105;非法返回 null */
internal fun parseCsvDate(raw: String?): String? {
    var s = (raw ?: "").trim()
        .replace(Regex("[年月]"), "-")
        .replace("日", "")
        .replace(Regex("[/.]"), "-")
    if (Regex("^\\d{8}$").matches(s)) {
        s = "${s.substring(0, 4)}-${s.substring(4, 6)}-${s.substring(6, 8)}"
    }
    val m = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").matchEntire(s) ?: return null
    val y = m.groupValues[1].toIntOrNull() ?: return null
    val mo = m.groupValues[2].toIntOrNull() ?: return null
    val d = m.groupValues[3].toIntOrNull() ?: return null
    if (mo < 1 || mo > 12 || d < 1) return null
    val date = try {
        LocalDate.of(y, mo, d)
    } catch (_: Throwable) {
        return null
    }
    return String.format(Locale.US, "%04d-%02d-%02d", date.year, date.monthValue, date.dayOfMonth)
}

/** 类型解析:中英文都认;空返回 null(由金额正负推断) */
internal fun parseCsvType(raw: String?): String? {
    val s = (raw ?: "").trim().uppercase(Locale.ROOT)
    if (s.isEmpty()) return null
    if (s in listOf("支出", "出账", "付款", "消费", "EXPENSE", "DEBIT")) return "EXPENSE"
    if (s in listOf("收入", "入账", "收款", "INCOME", "CREDIT")) return "INCOME"
    if (s in listOf("转账", "TRANSFER")) return "TRANSFER"
    return "UNKNOWN"
}

private fun csvCellAt(cells: List<String>, col: Int): String =
    if (col >= 0 && col < cells.size) cells[col] else ""

private data class CsvCheckResult(
    val ok: Boolean,
    val message: String? = null,
    val data: CsvPreviewData? = null,
)

private fun validateCsvPreviewRow(cells: List<String>, mapping: CsvMapping): CsvCheckResult {
    val rawDate = csvCellAt(cells, mapping.dateCol)
    if (rawDate.trim().isEmpty()) return CsvCheckResult(false, "dateEmpty")
    val date = parseCsvDate(rawDate) ?: return CsvCheckResult(false, "dateBad")

    val rawAmount = csvCellAt(cells, mapping.amountCol)
    if (rawAmount.trim().isEmpty()) return CsvCheckResult(false, "amountEmpty")
    val signed = parseCsvAmount(rawAmount) ?: return CsvCheckResult(false, "amountBad")
    if (signed == 0.0) return CsvCheckResult(false, "amountZero")

    val type = parseCsvType(csvCellAt(cells, mapping.typeCol))
    if (type == "UNKNOWN") return CsvCheckResult(false, "typeBad")
    if (type == "TRANSFER") return CsvCheckResult(false, "transferUnsupported")

    val category = csvCellAt(cells, mapping.categoryCol).trim().ifEmpty { "其他" }
    if (category.length > 30) return CsvCheckResult(false, "categoryTooLong")

    val account = csvCellAt(cells, mapping.accountCol).trim().ifEmpty { null }
    val remark = csvCellAt(cells, mapping.remarkCol).trim().ifEmpty { null }
    if (remark != null && remark.length > 200) return CsvCheckResult(false, "remarkTooLong")

    return CsvCheckResult(
        ok = true,
        data = CsvPreviewData(
            date = date,
            type = type ?: if (signed < 0) "EXPENSE" else "INCOME",
            amount = abs(signed),
            category = category,
            account = account,
            remark = remark,
        ),
    )
}

/** 预览统计:校验数据行(mapping.headerRows 之后),样本最多 8 条 */
internal fun previewCsvRows(parsed: CsvData, mapping: CsvMapping): CsvPreview {
    val rows = parsed.rows.drop(maxOf(0, mapping.headerRows))
    val samples = ArrayList<CsvPreviewSample>(8)
    var valid = 0
    var invalid = 0
    for (row in rows) {
        val check = validateCsvPreviewRow(row.cells, mapping)
        if (check.ok) valid++ else invalid++
        if (samples.size < 8) {
            samples.add(CsvPreviewSample(row.line, row.cells, check.ok, check.message))
        }
    }
    return CsvPreview(rows.size, valid, invalid, samples)
}

// ==================== 总账 CSV 导出 ====================

internal data class CsvExportRow(
    val label: String,
    val income: Double,
    val expense: Double,
    val balance: Double,
    val count: Long,
    val opening: Double,
    val closing: Double,
)

private fun csvEscapeCell(value: String?): String {
    val s = value ?: ""
    return if (s.any { it == '"' || it == ',' || it == '\r' || it == '\n' }) {
        "\"" + s.replace("\"", "\"\"") + "\""
    } else {
        s
    }
}

private fun csvFixed2(value: Double?): String {
    val n = value?.takeIf { it.isFinite() } ?: 0.0
    val safe = if (n == 0.0) 0.0 else n
    return String.format(Locale.US, "%.2f", safe)
}

internal fun ledgerCsvLines(rows: List<CsvExportRow>, header: List<String>): List<String> {
    val out = ArrayList<String>(rows.size + 1)
    if (header.isNotEmpty()) out.add(header.joinToString(",") { csvEscapeCell(it) })
    for (r in rows) {
        val line = listOf(
            r.label,
            csvFixed2(r.income),
            csvFixed2(r.expense),
            csvFixed2(r.balance),
            (if (r.count < 0) 0 else r.count).toString(),
            csvFixed2(r.opening),
            csvFixed2(r.closing),
        )
        out.add(line.joinToString(",") { csvEscapeCell(it) })
    }
    return out
}

/** BOM + CRLF 只为 Excel 直接双击不乱码/不并成一行 */
internal fun buildLedgerCsv(rows: List<CsvExportRow>, header: List<String>): String =
    "\uFEFF" + ledgerCsvLines(rows, header).joinToString("\r\n")

internal fun ledgerCsvFilename(scopeLabel: String): String = "ihomy-记账本-$scopeLabel.csv"
