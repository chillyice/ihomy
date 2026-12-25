package top.ihomy.app.nativeclient.features.tools

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpCard
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.EpScaffold
import top.ihomy.app.nativeclient.core.design.EpTabletToolbarActions
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.SectionLabel
import top.ihomy.app.nativeclient.core.design.ToolbarRight
import top.ihomy.app.nativeclient.core.design.WebToolbar
import top.ihomy.app.nativeclient.core.design.epClickable

/**
 * 工具箱首页:1:1 移植 Web `views/tools/Tools.vue`。
 * 工具清单、顺序与中文文案对齐 `frontend/src/tools/registry.js` 的 `TOOLBOX_TOOLS`(只出 toolbox 为 true 的条目),
 * 末尾固定追加「比特口袋 · 在线工具」「咔哒」入口卡与「更多工具，敬请期待」占位卡。
 * 排序模式:进入后卡片变虚线并只显示右上角拖拽手柄,拖动卡片到目标卡片上即调换顺序(同 Web moveToolTo),
 * 分组切换与排序互斥,排序状态与分组状态分别持久化到 SharedPreferences。
 */
@Composable
fun ToolsScreen(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenAi: () -> Unit = {},
    onOpenTool: (String, Long?) -> Unit = { _, _ -> },
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(TOOLS_PREFS_NAME, Context.MODE_PRIVATE)
    }

    var orderedIds by remember {
        mutableStateOf(
            mergeToolOrder(
                saved = prefs.getString(KEY_TOOL_ORDER, null)?.split(',')?.filter { it.isNotBlank() },
                defaults = TOOLBOX_IDS,
            ),
        )
    }
    var grouped by remember { mutableStateOf(prefs.getBoolean(KEY_GROUPED, false)) }
    var sorting by remember { mutableStateOf(false) }
    var dragId by remember { mutableStateOf<String?>(null) }
    val cardBounds = remember { mutableStateMapOf<String, Rect>() }
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }

    fun persistOrder(next: List<String>) {
        orderedIds = next
        prefs.edit().putString(KEY_TOOL_ORDER, next.joinToString(",")).apply()
    }

    fun setGrouped(next: Boolean) {
        grouped = next
        prefs.edit().putBoolean(KEY_GROUPED, next).apply()
    }

    fun toggleGrouped() {
        if (sorting) sorting = false
        setGrouped(!grouped)
    }

    fun startSort() {
        setGrouped(false)
        sorting = true
    }

    fun finishSort() {
        sorting = false
    }

    fun resetOrder() {
        persistOrder(TOOLBOX_IDS)
        Toast.makeText(context, "已恢复默认顺序", Toast.LENGTH_SHORT).show()
    }

    fun moveToolTo(id: String, targetId: String) {
        if (id == targetId) return
        val current = orderedIds.filter { TOOLBOX_BY_ID.containsKey(it) }
        val from = current.indexOf(id)
        val to = current.indexOf(targetId)
        if (from < 0 || to < 0) return
        val next = current.toMutableList()
        val moved = next.removeAt(from)
        next.add(to, moved)
        persistOrder(next)
    }

    val tools = orderedIds.mapNotNull { TOOLBOX_BY_ID[it] }

    fun openTool(tool: ToolboxTool) {
        if (sorting) return
        when (tool.id) {
            AI_PLAYGROUND_ID -> onOpenAi()
            "mindmap", "pdf", "image", "file", "color", "unit", "world-time", "almanac", "markdown", "loan" ->
                onOpenTool(tool.id, null)
            else -> onOpenWeb(tool.path, tool.title)
        }
    }

    fun openEntry(entry: ToolboxEntry) {
        if (sorting) return
        onOpenWeb(entry.path, entry.title)
    }

    val gridSpacing = 16.dp
    val minCellWidth = 240.dp

    val renderGridItem: @Composable (ToolsGridItem) -> Unit = { item ->
        when (item) {
            is ToolsGridItem.Heading -> Unit
            is ToolsGridItem.Tool -> ToolboxCard(
                tool = item.tool,
                sorting = sorting,
                dragging = dragId == item.tool.id,
                onClick = { openTool(item.tool) },
                onBounds = { rect -> cardBounds[item.tool.id] = rect },
            )
            is ToolsGridItem.Entry -> EntryCard(
                entry = item.entry,
                sorting = sorting,
                onClick = { openEntry(item.entry) },
            )
            ToolsGridItem.More -> MoreCard()
        }
    }

    val gridItems = buildList {
        if (grouped) {
            TOOL_CATEGORIES.forEach { category ->
                val group = tools.filter { it.category == category.key }
                if (group.isNotEmpty()) {
                    add(ToolsGridItem.Heading(category.label, group.size))
                    group.forEach { add(ToolsGridItem.Tool(it)) }
                }
            }
        } else {
            tools.forEach { add(ToolsGridItem.Tool(it)) }
        }
        TOOL_ENTRIES.forEach { add(ToolsGridItem.Entry(it)) }
        add(ToolsGridItem.More)
    }

    fun toolAt(rootPoint: Offset, excludeId: String? = null): ToolboxTool? =
        tools.firstOrNull { tool ->
            if (tool.id == excludeId) return@firstOrNull false
            cardBounds[tool.id]?.contains(rootPoint) == true
        }

    EpScaffold(
        title = "工具箱",
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        webPath = "/tools",
    ) {
        WebToolbar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .epClickable { toggleGrouped() }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SectionLabel("工具箱")
                        EpGlyphIcon(
                            glyph = EpGlyph.ArrowDown,
                            tint = palette.text2,
                            size = 14.dp,
                            modifier = Modifier.rotate(if (grouped) 180f else 0f),
                        )
                    }
                    when {
                        grouped -> Text(
                            text = "按分类展示",
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 2,
                        )
                        sorting -> Text(
                            text = "拖动卡片调整顺序",
                            color = palette.text2,
                            fontSize = 12.sp,
                            maxLines = 2,
                        )
                    }
                }
                ToolbarRight {
                    if (device.isTablet) {
                        EpTabletToolbarActions(
                            title = "工具箱",
                            webPath = "/tools",
                            onOpenWeb = onOpenWeb,
                            onRefresh = null,
                        )
                    }
                    if (sorting) {
                        EpButton(
                            text = "恢复默认",
                            onClick = { resetOrder() },
                            small = true,
                        )
                        EpButton(
                            text = "完成",
                            onClick = { finishSort() },
                            small = true,
                            kind = EpButtonKind.Primary,
                        )
                    } else {
                        EpButton(
                            text = "排序",
                            onClick = { startSort() },
                            small = true,
                        )
                    }
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { gridOrigin = it.positionInRoot() }
                .pointerInput(sorting, tools) {
                    if (!sorting) return@pointerInput
                    // 排序模式下整张卡片不再可点,由父容器统一识别「按住手柄拖动」并落到目标卡片上调序。
                    detectDragGestures(
                        onDragStart = { local ->
                            val rootPoint = local + gridOrigin
                            val hit = tools.firstOrNull { tool ->
                                val rect = cardBounds[tool.id] ?: return@firstOrNull false
                                val gripWidth = GRIP_HIT_SIZE.toPx()
                                rootPoint.x >= rect.right - gripWidth - 10.dp.toPx() &&
                                    rootPoint.y <= rect.top + gripWidth + 10.dp.toPx() &&
                                    rect.contains(rootPoint)
                            }
                            dragId = hit?.id
                        },
                        onDrag = { change, _ ->
                            val current = dragId ?: return@detectDragGestures
                            val rootPoint = change.position + gridOrigin
                            toolAt(rootPoint, excludeId = current)?.let { target ->
                                moveToolTo(current, target.id)
                            }
                        },
                        onDragEnd = { dragId = null },
                        onDragCancel = { dragId = null },
                    )
                },
        ) {
            val columns = floor((maxWidth + gridSpacing) / (minCellWidth + gridSpacing))
                .toInt()
                .coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(gridSpacing)) {
                var index = 0
                while (index < gridItems.size) {
                    val item = gridItems[index]
                    if (item is ToolsGridItem.Heading) {
                        ToolGroupHeading(label = item.label, count = item.count)
                        index += 1
                        continue
                    }
                    val rowItems = mutableListOf<ToolsGridItem>()
                    while (index < gridItems.size && rowItems.size < columns && gridItems[index] !is ToolsGridItem.Heading) {
                        rowItems.add(gridItems[index])
                        index += 1
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                    ) {
                        rowItems.forEach { rowItem ->
                            Box(modifier = Modifier.weight(1f)) {
                                renderGridItem(rowItem)
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private const val TOOLS_PREFS_NAME = "ihomy_tools"
private const val KEY_TOOL_ORDER = "tool_order"
private const val KEY_GROUPED = "grouped"
private const val AI_PLAYGROUND_ID = "ai-playground"

private fun mergeToolOrder(saved: List<String>?, defaults: List<String>): List<String> {
    if (saved.isNullOrEmpty()) return defaults
    val existing = defaults.toSet()
    val result = saved.filter { it in existing }.distinct().toMutableList()
    defaults.forEach { id ->
        if (id !in result) result.add(id)
    }
    return result
}

private enum class ToolboxGlyph(val paths: List<String>) {
    Tools(
        listOf(
            "M764.416 254.72a351.7 351.7 0 0 1 86.336 149.184H960v192.064H850.752a351.7 351.7 0 0 1-86.336 149.312l54.72 94.72-166.272 96-54.592-94.72a352.64 352.64 0 0 1-172.48 0L371.136 936l-166.272-96 54.72-94.72a351.7 351.7 0 0 1-86.336-149.312H64v-192h109.248a351.7 351.7 0 0 1 86.336-149.312L204.8 160l166.208-96h.192l54.656 94.592a352.64 352.64 0 0 1 172.48 0L652.8 64h.128L819.2 160l-54.72 94.72zM704 499.968a192 192 0 1 0-384 0 192 192 0 0 0 384 0",
        ),
    ),
    MagicStick(
        listOf(
            "M512 64h64v192h-64zm0 576h64v192h-64zM160 480v-64h192v64zm576 0v-64h192v64zM249.856 199.04l45.248-45.184L430.848 289.6 385.6 334.848 249.856 199.104zM657.152 606.4l45.248-45.248 135.744 135.744-45.248 45.248zM114.048 923.2 68.8 877.952l316.8-316.8 45.248 45.248zM702.4 334.848 657.152 289.6l135.744-135.744 45.248 45.248z",
        ),
    ),
    Document(
        listOf(
            "M832 384H576V128H192v768h640zm-26.496-64L640 154.496V320zM160 64h480l256 256v608a32 32 0 0 1-32 32H160a32 32 0 0 1-32-32V96a32 32 0 0 1 32-32m160 448h384v64H320zm0-192h160v64H320zm0 384h384v64H320z",
        ),
    ),
    Picture(
        listOf(
            "M160 160v704h704V160zm-32-64h768a32 32 0 0 1 32 32v768a32 32 0 0 1-32 32H128a32 32 0 0 1-32-32V128a32 32 0 0 1 32-32",
            "M384 288q64 0 64 64t-64 64-64-64 64-64M185.408 876.992l-50.816-38.912L350.72 556.032a96 96 0 0 1 134.592-17.856l1.856 1.472 122.88 99.136a32 32 0 0 0 44.992-4.864l216-269.888 49.92 39.936-215.808 269.824-.256.32a96 96 0 0 1-135.04 14.464l-122.88-99.072-.64-.512a32 32 0 0 0-44.8 5.952z",
        ),
    ),
    FolderOpened(
        listOf(
            "M878.08 448H241.92l-96 384h636.16zM832 384v-64H485.76L357.504 192H128v448l57.92-231.744A32 32 0 0 1 216.96 384zm-24.96 512H96a32 32 0 0 1-32-32V160a32 32 0 0 1 32-32h287.872l128.384 128H864a32 32 0 0 1 32 32v96h23.04a32 32 0 0 1 31.04 39.744l-112 448A32 32 0 0 1 807.04 896",
        ),
    ),
    Brush(
        listOf(
            "M896 448H128v192a64 64 0 0 0 64 64h192v192h256V704h192a64 64 0 0 0 64-64zm-770.752-64c0-47.552 5.248-90.24 15.552-128 14.72-54.016 42.496-107.392 83.2-160h417.28l-15.36 70.336L736 96h211.2c-24.832 42.88-41.92 96.256-51.2 160a664 664 0 0 0-6.144 128H960v256a128 128 0 0 1-128 128H704v160a32 32 0 0 1-32 32H352a32 32 0 0 1-32-32V768H192A128 128 0 0 1 64 640V384zm64 0h636.544c-2.048-45.824.256-91.584 6.848-137.216 4.48-30.848 10.688-59.776 18.688-86.784h-96.64l-221.12 141.248L561.92 160H256.512c-25.856 37.888-43.776 75.456-53.952 112.832-8.768 32.064-13.248 69.12-13.312 111.168",
        ),
    ),
    ScaleToOriginal(
        listOf(
            "M813.176 180.706a60.235 60.235 0 0 1 60.236 60.235v481.883a60.235 60.235 0 0 1-60.236 60.235H210.824a60.235 60.235 0 0 1-60.236-60.235V240.94a60.235 60.235 0 0 1 60.236-60.235h602.352zm0-60.235H210.824A120.47 120.47 0 0 0 90.353 240.94v481.883a120.47 120.47 0 0 0 120.47 120.47h602.353a120.47 120.47 0 0 0 120.471-120.47V240.94a120.47 120.47 0 0 0-120.47-120.47zm-120.47 180.705a30.12 30.12 0 0 0-30.118 30.118v301.177a30.118 30.118 0 0 0 60.236 0V331.294a30.12 30.12 0 0 0-30.118-30.118m-361.412 0a30.12 30.12 0 0 0-30.118 30.118v301.177a30.118 30.118 0 1 0 60.236 0V331.294a30.12 30.12 0 0 0-30.118-30.118M512 361.412a30.12 30.12 0 0 0-30.118 30.117v30.118a30.118 30.118 0 0 0 60.236 0V391.53A30.12 30.12 0 0 0 512 361.412M512 512a30.12 30.12 0 0 0-30.118 30.118v30.117a30.118 30.118 0 0 0 60.236 0v-30.117A30.12 30.12 0 0 0 512 512",
        ),
    ),
    Clock(
        listOf(
            "M512 896a384 384 0 1 0 0-768 384 384 0 0 0 0 768m0 64a448 448 0 1 1 0-896 448 448 0 0 1 0 896",
            "M480 256a32 32 0 0 1 32 32v256a32 32 0 0 1-64 0V288a32 32 0 0 1 32-32",
            "M480 512h256q32 0 32 32t-32 32H480q-32 0-32-32t32-32",
        ),
    ),
    Calendar(
        listOf(
            "M128 384v512h768V192H768v32a32 32 0 1 1-64 0v-32H320v32a32 32 0 0 1-64 0v-32H128v128h768v64zm192-256h384V96a32 32 0 1 1 64 0v32h160a32 32 0 0 1 32 32v768a32 32 0 0 1-32 32H96a32 32 0 0 1-32-32V160a32 32 0 0 1 32-32h160V96a32 32 0 0 1 64 0zm-32 384h64a32 32 0 0 1 0 64h-64a32 32 0 0 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m192-192h64a32 32 0 0 1 0 64h-64a32 32 0 0 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m192-192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64m0 192h64a32 32 0 1 1 0 64h-64a32 32 0 1 1 0-64",
        ),
    ),
    VideoPlay(
        listOf(
            "M512 64a448 448 0 1 1 0 896 448 448 0 0 1 0-896m0 832a384 384 0 0 0 0-768 384 384 0 0 0 0 768m-48-247.616L668.608 512 464 375.616zm10.624-342.656 249.472 166.336a48 48 0 0 1 0 79.872L474.624 718.272A48 48 0 0 1 400 678.336V345.6a48 48 0 0 1 74.624-39.936z",
        ),
    ),
    Coin(
        listOf(
            "m161.92 580.736 29.888 58.88C171.328 659.776 160 681.728 160 704c0 82.304 155.328 160 352 160s352-77.696 352-160c0-22.272-11.392-44.16-31.808-64.32l30.464-58.432C903.936 615.808 928 657.664 928 704c0 129.728-188.544 224-416 224S96 833.728 96 704c0-46.592 24.32-88.576 65.92-123.264",
            "m161.92 388.736 29.888 58.88C171.328 467.84 160 489.792 160 512c0 82.304 155.328 160 352 160s352-77.696 352-160c0-22.272-11.392-44.16-31.808-64.32l30.464-58.432C903.936 423.808 928 465.664 928 512c0 129.728-188.544 224-416 224S96 641.728 96 512c0-46.592 24.32-88.576 65.92-123.264",
            "M512 544c-227.456 0-416-94.272-416-224S284.544 96 512 96s416 94.272 416 224-188.544 224-416 224m0-64c196.672 0 352-77.696 352-160S708.672 160 512 160s-352 77.696-352 160 155.328 160 352 160",
        ),
    ),
}

private data class ToolboxTool(
    val id: String,
    val path: String,
    val title: String,
    val tag: String,
    val desc: String,
    val category: String,
    val glyph: ToolboxGlyph,
)

private val TOOLBOX_TOOLS = listOf(
    ToolboxTool(
        id = "mindmap",
        path = "/tools/mindmap",
        title = "脑图设计",
        tag = "家庭共享",
        desc = "与家人共同创作思维导图",
        category = "design",
        glyph = ToolboxGlyph.Tools,
    ),
    ToolboxTool(
        id = "ai-playground",
        path = "/tools/ai-playground",
        title = "AI 测试台",
        tag = "AI",
        desc = "对话 / 图片 / 语音模型输入输出调试",
        category = "dev",
        glyph = ToolboxGlyph.MagicStick,
    ),
    ToolboxTool(
        id = "pdf",
        path = "/tools/pdf",
        title = "PDF 转换",
        tag = "本地处理",
        desc = "PDF 转图片 / 图片合成 PDF / 提取文字",
        category = "document",
        glyph = ToolboxGlyph.Document,
    ),
    ToolboxTool(
        id = "image",
        path = "/tools/image",
        title = "图片工具",
        tag = "本地处理",
        desc = "压缩 / ICO 图标 / EXIF 查看",
        category = "document",
        glyph = ToolboxGlyph.Picture,
    ),
    ToolboxTool(
        id = "file",
        path = "/tools/file",
        title = "文件工具",
        tag = "本地处理",
        desc = "类型识别 / ZIP 打包与解压",
        category = "document",
        glyph = ToolboxGlyph.FolderOpened,
    ),
    ToolboxTool(
        id = "color",
        path = "/tools/color",
        title = "颜色与前端设计",
        tag = "本地处理",
        desc = "格式互转 / 对比度 / 配色 / CSS",
        category = "design",
        glyph = ToolboxGlyph.Brush,
    ),
    ToolboxTool(
        id = "unit",
        path = "/tools/unit",
        title = "单位换算",
        tag = "纯前端",
        desc = "长度 / 重量 / 温度 / 数据量等",
        category = "life",
        glyph = ToolboxGlyph.ScaleToOriginal,
    ),
    ToolboxTool(
        id = "world-time",
        path = "/tools/world-time",
        title = "世界时间",
        tag = "纯前端",
        desc = "全球主要城市与地区的当前时间、日期与 UTC 偏移",
        category = "life",
        glyph = ToolboxGlyph.Clock,
    ),
    ToolboxTool(
        id = "almanac",
        path = "/tools/almanac",
        title = "老黄历",
        tag = "纯前端",
        desc = "农历、干支、宜忌、冲煞与时辰吉凶，离线可查的传统黄历",
        category = "life",
        glyph = ToolboxGlyph.Calendar,
    ),
    ToolboxTool(
        id = "markdown",
        path = "/tools/markdown",
        title = "Markdown 阅读器",
        tag = "本地处理",
        desc = "本地阅读 .md 文件，支持标题 / 代码块 / 列表 / 链接等语法",
        category = "document",
        glyph = ToolboxGlyph.Document,
    ),
    ToolboxTool(
        id = "flash",
        path = "/tools/flash",
        title = "Flash 播放器",
        tag = "本地播放",
        desc = "本地加载 .swf 怀旧小游戏（Ruffle 模拟器）",
        category = "fun",
        glyph = ToolboxGlyph.VideoPlay,
    ),
    ToolboxTool(
        id = "loan",
        path = "/tools/loan",
        title = "贷款计算器",
        tag = "纯前端",
        desc = "房贷试算 / 组合贷 / 提前还款对比 / 利率反推",
        category = "life",
        glyph = ToolboxGlyph.Coin,
    ),
    ToolboxTool(
        id = "gba",
        path = "/tools/gba",
        title = "模拟器",
        tag = "本地播放",
        desc = "本地打开 GBA / GB / NES / SNES / MD / 街机 / NDS 的 ROM（EmulatorJS）",
        category = "fun",
        glyph = ToolboxGlyph.VideoPlay,
    ),
)

private val TOOLBOX_IDS = TOOLBOX_TOOLS.map { it.id }
private val TOOLBOX_BY_ID = TOOLBOX_TOOLS.associateBy { it.id }

private data class ToolCategory(val key: String, val label: String)

private val TOOL_CATEGORIES = listOf(
    ToolCategory("design", "设计与实验"),
    ToolCategory("document", "文档处理"),
    ToolCategory("dev", "开发调试"),
    ToolCategory("life", "生活计算"),
    ToolCategory("fun", "怀旧娱乐"),
)

private enum class EntryMark { BitPouch, Kada }

private data class ToolboxEntry(
    val key: String,
    val path: String,
    val title: String,
    val tag: String,
    val desc: String,
    val mark: EntryMark,
)

private val TOOL_ENTRIES = listOf(
    ToolboxEntry(
        key = "bit-pouch",
        path = "/bit-pouch/tools",
        title = "比特口袋 · 在线工具",
        tag = "在线工具",
        desc = "24 个工具：开发调试、格式化（JSON / XML / HTML）、格式与协议、配色、PDF、图片、文件、单位换算",
        mark = EntryMark.BitPouch,
    ),
    ToolboxEntry(
        key = "kada",
        path = "/kada",
        title = "咔哒",
        tag = "独立产品",
        desc = "跨平台快捷键工具，查看下载与更新",
        mark = EntryMark.Kada,
    ),
)

private sealed interface ToolsGridItem {
    data class Heading(val label: String, val count: Int) : ToolsGridItem
    data class Tool(val tool: ToolboxTool) : ToolsGridItem
    data class Entry(val entry: ToolboxEntry) : ToolsGridItem
    data object More : ToolsGridItem
}

private val GRIP_HIT_SIZE = 44.dp

@Composable
private fun ToolGroupHeading(label: String, count: Int) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = palette.text2,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.28.sp,
        )
        Text(
            text = count.toString(),
            color = palette.text2.copy(alpha = 0.75f),
            fontSize = 11.sp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolboxCard(
    tool: ToolboxTool,
    sorting: Boolean,
    dragging: Boolean,
    onClick: () -> Unit,
    onBounds: (Rect) -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dragging) 0.5f else 1f)
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .then(if (sorting) Modifier else Modifier.epClickable(onClick = onClick)),
    ) {
        EpCard(
            modifier = Modifier.heightIn(min = 190.dp),
            padding = PaddingValues(20.dp),
            dashed = sorting,
        ) {
            ToolIconBox(background = palette.brand.copy(alpha = 0.14f)) {
                ToolboxGlyphIcon(glyph = tool.glyph, tint = palette.accent, size = 30.dp)
            }
            Spacer(Modifier.height(14.dp))
            ToolNameRow(name = tool.title, tag = tool.tag)
            Spacer(Modifier.height(6.dp))
            Text(
                text = tool.desc,
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 19.5.sp,
            )
            EnterHint(tint = palette.accent)
        }
        if (sorting) {
            ToolGrip(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            )
        }
    }
}

@Composable
private fun EntryCard(
    entry: ToolboxEntry,
    sorting: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (sorting) Modifier else Modifier.epClickable(onClick = onClick)),
    ) {
        EpCard(
            modifier = Modifier.heightIn(min = 190.dp),
            padding = PaddingValues(20.dp),
            dashed = sorting,
        ) {
            ToolIconBox(background = palette.brand.copy(alpha = 0.14f)) {
                EntryMarkIcon(mark = entry.mark, size = 30.dp)
            }
            Spacer(Modifier.height(14.dp))
            ToolNameRow(name = entry.title, tag = entry.tag)
            Spacer(Modifier.height(6.dp))
            Text(
                text = entry.desc,
                color = palette.text2,
                fontSize = 13.sp,
                lineHeight = 19.5.sp,
            )
            EnterHint(tint = palette.accent)
        }
    }
}

@Composable
private fun MoreCard() {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(0.55f),
    ) {
        EpCard(
            modifier = Modifier.heightIn(min = 190.dp),
            padding = PaddingValues(20.dp),
            dashed = true,
        ) {
            ToolIconBox(background = palette.brand.copy(alpha = 0.14f)) {
                ToolboxGlyphIcon(glyph = ToolboxGlyph.MagicStick, tint = palette.accent, size = 30.dp)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "更多工具，敬请期待",
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 22.sp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolNameRow(name: String, tag: String) {
    val palette = LocalPalette.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = name,
            color = palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 22.sp,
        )
        ToolTag(text = tag)
    }
}

@Composable
private fun ToolTag(text: String) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .padding(top = 1.dp)
            .clip(shape)
            .background(palette.accent.copy(alpha = if (palette.isDark) 0.12f else 0.10f))
            .border(1.dp, palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.18f), shape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = palette.accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 16.5.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun EnterHint(tint: Color) {
    Row(
        modifier = Modifier.padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "进入",
            color = tint,
            fontSize = 13.sp,
        )
        EpGlyphIcon(
            glyph = EpGlyph.ArrowRight,
            tint = tint,
            size = 12.dp,
        )
    }
}

@Composable
private fun ToolIconBox(
    background: Color,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ToolGrip(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape),
        contentAlignment = Alignment.Center,
    ) {
        RankIcon(tint = palette.text3, size = 16.dp)
    }
}

/** Element Plus `Rank` 图标(Web 排序手柄同款四向箭头)。 */
@Composable
private fun RankIcon(tint: Color, size: Dp) {
    val path = remember {
        runCatching {
            PathParser()
                .parsePathString(
                    "m186.496 544 41.408 41.344a32 32 0 1 1-45.248 45.312l-96-96a32 32 0 0 1 0-45.312l96-96a32 32 0 1 1 45.248 45.312L186.496 480h290.816V186.432l-41.472 41.472a32 32 0 1 1-45.248-45.184l96-96.128a32 32 0 0 1 45.312 0l96 96.064a32 32 0 0 1-45.248 45.184l-41.344-41.28V480H832l-41.344-41.344a32 32 0 0 1 45.248-45.312l96 96a32 32 0 0 1 0 45.312l-96 96a32 32 0 0 1-45.248-45.312L832 544H541.312v293.44l41.344-41.28a32 32 0 1 1 45.248 45.248l-96 96a32 32 0 0 1-45.312 0l-96-96a32 32 0 1 1 45.312-45.248l41.408 41.408V544z",
                )
                .toPath()
        }.getOrNull()
    }
    Canvas(modifier = Modifier.size(size)) {
        val scaleFactor = this.size.minDimension / 1024f
        scale(scaleFactor, scaleFactor, pivot = Offset.Zero) {
            path?.let { drawPath(it, tint) }
        }
    }
}

@Composable
private fun ToolboxGlyphIcon(
    glyph: ToolboxGlyph,
    tint: Color,
    size: Dp,
) {
    val parsed = remember(glyph) {
        glyph.paths.map { d -> runCatching { PathParser().parsePathString(d).toPath() }.getOrNull() }
    }
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 1024f
        scale(s, s, pivot = Offset.Zero) {
            parsed.forEach { path ->
                if (path != null) drawPath(path, tint)
            }
        }
    }
}

@Composable
private fun EntryMarkIcon(mark: EntryMark, size: Dp) {
    when (mark) {
        EntryMark.BitPouch -> BitPouchMark(size = size)
        EntryMark.Kada -> KadaMark(size = size)
    }
}

/** Web `components/BitPouchMark.vue`:绿底圆角方块 + 深色 b_ 像素字标 */
@Composable
private fun BitPouchMark(size: Dp = 30.dp) {
    val markPath = remember {
        PathParser()
            .parsePathString("M5 9H7V13H15V21H5Z M7 14H13V20H7Z M16 21H26V22H16Z")
            .toPath()
            .apply { fillType = PathFillType.EvenOdd }
    }
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 32f
        scale(s, s, pivot = Offset.Zero) {
            drawRoundRect(
                color = Color(0xFFB8FF3D),
                topLeft = Offset.Zero,
                size = Size(32f, 32f),
                cornerRadius = CornerRadius(7f, 7f),
            )
            drawPath(markPath, Color(0xFF142000))
        }
    }
}

/** Web `components/KadaMark.vue`:键帽造型 + 字母 K */
@Composable
private fun KadaMark(size: Dp = 30.dp) {
    val kPath = remember {
        PathParser()
            .parsePathString("M9 7h3.6v7.1L18.4 7h4.4l-6.3 7.6L23.4 25h-4.6l-5.1-7.6-1.1 1.3V25H9Z")
            .toPath()
    }
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 32f
        scale(s, s, pivot = Offset.Zero) {
            drawRoundRect(
                color = Color(0xFFE06040),
                topLeft = Offset.Zero,
                size = Size(32f, 32f),
                cornerRadius = CornerRadius(8f, 8f),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.3f),
                topLeft = Offset(0.75f, 0.75f),
                size = Size(30.5f, 30.5f),
                cornerRadius = CornerRadius(7.25f, 7.25f),
                style = Stroke(width = 1.5f),
            )
            drawPath(kPath, Color(0xFF20130A))
        }
    }
}
