package top.ihomy.app.nativeclient.features.tools

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

/** 节点绘制/导出共用样式(由主题档位 + 节点自身覆盖得出)。 */
internal data class MmLaidNode(
    val node: MmNode,
    val uid: String,
    val depth: Int,
    val parentUid: String?,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val visual: MmNodeVisual,
    val textWidth: Float,
    val textHeight: Float,
    val exportLines: List<String>,
    val dirRight: Boolean,
    val toggleX: Float,
    val toggleY: Float,
) {
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val hasChildren: Boolean get() = node.children.isNotEmpty()
    val collapsed: Boolean get() = node.children.isNotEmpty() && !node.expand
}

internal data class MmLayoutResult(
    val nodes: List<MmLaidNode>,
    val byUid: Map<String, MmLaidNode>,
    val rootUid: String,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
) {
    val width: Float get() = max(1f, maxX - minX)
    val height: Float get() = max(1f, maxY - minY)

    // 以 dp 计算，首屏优先保留原始字号。只在根节点居中会截断分支时移动或略微缩小。
    fun initialViewport(viewWidth: Float, viewHeight: Float, rootX: Float, rootY: Float): MmViewport {
        val pad = 16f
        val availableX = viewWidth - 2 * pad
        val availableY = viewHeight - 2 * pad
        val zoom = minOf(1f, availableX / width, availableY / height)
        val fitsRoot = minX >= rootX - availableX / 2 && maxX <= rootX + availableX / 2 &&
            minY >= rootY - availableY / 2 && maxY <= rootY + availableY / 2
        if (fitsRoot || zoom < 0.8f) return MmViewport(rootX, rootY, 1f)
        return MmViewport((minX + maxX) / 2, (minY + maxY) / 2, zoom)
    }

    fun allNodesVisible(viewWidth: Int, viewHeight: Int, scale: Float, offsetX: Float, offsetY: Float) =
        nodes.isNotEmpty() && scale > 0f && minX * scale + offsetX >= -1f && minY * scale + offsetY >= -1f &&
            maxX * scale + offsetX <= viewWidth + 1f && maxY * scale + offsetY <= viewHeight + 1f
}

internal data class MmViewport(val centerX: Float, val centerY: Float, val zoom: Float)

internal class MmLayoutHolder {
    var value: MmLayoutResult? = null
}

internal class MmLayoutEngine(
    private val measurer: TextMeasurer,
    private val density: Density,
    private val theme: MmTheme,
) {
    private val maxTextWidth = 260f

    private class Draft(
        val node: MmNode,
        val depth: Int,
        val parent: Draft?,
        val visual: MmNodeVisual,
        val width: Float,
        val height: Float,
        val textWidth: Float,
        val textHeight: Float,
        val exportLines: List<String>,
    ) {
        val kids = ArrayList<Draft>()
        var span = 0f
        var x = 0f
        var y = 0f
        var dirRight = true
        var toggleX = 0f
        var toggleY = 0f
        val centerX: Float get() = x + width / 2f
        val centerY: Float get() = y + height / 2f
    }

    fun layout(root: MmNode, layoutType: String): MmLayoutResult {
        val draftRoot = buildDraft(root, 0, null)
        computeSpans(draftRoot)
        val all = ArrayList<Draft>()
        when (layoutType) {
            MmLayouts.MINDMAP -> layoutMindMap(draftRoot, all)
            MmLayouts.ORGANIZATION -> layoutOrganization(draftRoot, all)
            MmLayouts.CATALOG -> layoutCatalog(draftRoot, all)
            MmLayouts.FISHBONE -> layoutFishbone(draftRoot, all)
            else -> layoutLogical(draftRoot, all)
        }
        assignToggles(all, layoutType)
        val laid = all.map { d ->
            MmLaidNode(
                node = d.node,
                uid = d.node.uid,
                depth = d.depth,
                parentUid = d.parent?.node?.uid,
                x = d.x,
                y = d.y,
                width = d.width,
                height = d.height,
                visual = d.visual,
                textWidth = d.textWidth,
                textHeight = d.textHeight,
                exportLines = d.exportLines,
                dirRight = d.dirRight,
                toggleX = d.toggleX,
                toggleY = d.toggleY,
            )
        }
        val byUid = laid.associateBy { it.uid }
        val minX = laid.minOfOrNull { it.x } ?: 0f
        val minY = laid.minOfOrNull { it.y } ?: 0f
        val maxX = laid.maxOfOrNull { it.right } ?: 1f
        val maxY = laid.maxOfOrNull { it.bottom } ?: 1f
        return MmLayoutResult(laid, byUid, root.uid, minX, minY, maxX, maxY)
    }

    // ---------- 节点测量 ----------

    private fun measureNode(node: MmNode, depth: Int): Draft {
        val visual = MmThemes.resolveNodeVisual(node, depth, theme)
        val plain = node.plainText.ifEmpty { " " }.replace("\r\n", "\n").replace('\r', '\n')
        val weight = if (visual.bold) FontWeight.Bold else FontWeight.Normal
        val fontStyle = if (visual.italic) FontStyle.Italic else FontStyle.Normal
        val decoration = when {
            visual.underline && visual.strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
            visual.underline -> TextDecoration.Underline
            visual.strike -> TextDecoration.LineThrough
            else -> null
        }
        val style = TextStyle(
            color = visual.textColor,
            fontSize = visual.fontSize.sp,
            fontWeight = weight,
            fontStyle = fontStyle,
            textDecoration = decoration,
            lineHeight = (visual.fontSize * 1.5f).sp,
        )
        val maxWpx = with(density) { maxTextWidth.dp.roundToPx() }
        val measured = runCatching {
            measurer.measure(
                text = AnnotatedString(plain),
                style = style,
                softWrap = true,
                maxLines = 200,
                constraints = Constraints(maxWidth = maxWpx),
            )
        }.getOrNull()
        val densityValue = density.density
        val textW = ((measured?.size?.width ?: 0).toFloat() / densityValue).coerceAtLeast(4f)
        val textH = ((measured?.size?.height ?: 0).toFloat() / densityValue).coerceAtLeast(visual.fontSize * 1.5f)

        val icons = node.icons
        val tags = node.tags
        val iconSize = theme.iconSize.coerceIn(12f, 30f) * 0.9f
        val iconBlock = if (icons.isEmpty()) 0f else icons.size * (iconSize + 3f) + 4f
        val noteBlock = if (!node.note.isNullOrBlank()) 18f else 0f
        val linkBlock = if (!node.hyperlink.isNullOrBlank()) 18f else 0f
        val tagLineHeight = 18f
        val tagWidth = if (tags.isEmpty()) 0f else tags.sumOf { tag ->
            max(22f, tag.length * 10.5f * 0.95f + 12f).toDouble()
        }.toFloat() + max(0, tags.size - 1) * 4f
        val contentW = textW + iconBlock + noteBlock + linkBlock
        val clampedTagWidth = if (tagWidth > 0f) min(tagWidth, maxTextWidth) else 0f
        val width = max(24f, max(contentW, clampedTagWidth) + visual.paddingX * 2f)
        val height = textH + visual.paddingY * 2f + if (tags.isNotEmpty()) tagLineHeight + 3f else 0f
        val textAreaForWrap = max(24f, width - visual.paddingX * 2f - iconBlock - noteBlock - linkBlock)
        val exportLines = mmWrapLines(plain.trimEnd('\n'), visual.fontSize, textAreaForWrap)
        return Draft(node, depth, null, visual, width, height, textW, textH, exportLines)
    }

    private fun buildDraft(node: MmNode, depth: Int, parent: Draft?): Draft {
        val draft = measureNode(node, depth)
        val withParent = Draft(
            draft.node, draft.depth, parent, draft.visual, draft.width, draft.height,
            draft.textWidth, draft.textHeight, draft.exportLines,
        )
        if (node.expand) {
            node.children.forEach { child ->
                withParent.kids.add(buildDraft(child, depth + 1, withParent))
            }
        }
        return withParent
    }

    // ---------- 尺寸/跨度 ----------

    private fun gapXForChildDepth(childDepth: Int): Float {
        val m = if (childDepth == 1) theme.second.marginX else theme.node.marginX
        return max(8f, m + 16f)
    }

    private fun gapYForChildDepth(childDepth: Int): Float {
        val m = if (childDepth == 1) theme.second.marginY else theme.node.marginY
        return max(40f, m + 8f).let { if (childDepth == 1) it else max(18f, it) }
    }

    /** 横向结构用的纵向跨度(含上下留白),组织图用横向跨度。 */
    private fun computeSpans(d: Draft) {
        d.kids.forEach { computeSpans(it) }
        if (d.kids.isEmpty()) {
            d.span = d.height
        } else {
            val gap = gapYForChildDepth(d.kids.first().depth)
            d.span = d.kids.sumOf { it.span.toDouble() }.toFloat() + gap * (d.kids.size + 1)
        }
    }

    private fun computeOrgSpans(d: Draft) {
        d.kids.forEach { computeOrgSpans(it) }
        if (d.kids.isEmpty()) {
            d.span = d.width
        } else {
            val gap = gapYForChildDepth(d.kids.first().depth)
            d.span = d.kids.sumOf { it.span.toDouble() }.toFloat() + gap * (d.kids.size + 1)
        }
    }

    // ---------- 布局 1:逻辑结构图 ----------

    private fun layoutLogical(root: Draft, out: MutableList<Draft>) {
        root.x = 0f
        root.y = -root.height / 2f
        root.dirRight = true
        placeLogical(root, out)
    }

    private fun placeLogical(d: Draft, out: MutableList<Draft>) {
        out.add(d)
        if (d.kids.isEmpty()) return
        val gapX = gapXForChildDepth(d.kids.first().depth)
        val gapY = gapYForChildDepth(d.kids.first().depth)
        val total = d.kids.sumOf { it.span.toDouble() }.toFloat() + gapY * (d.kids.size + 1)
        var top = d.centerY - total / 2f + gapY
        d.kids.forEach { kid ->
            kid.dirRight = true
            kid.x = d.x + d.width + gapX
            kid.y = top + (kid.span - kid.height) / 2f
            placeLogical(kid, out)
            top += kid.span + gapY
        }
    }

    // ---------- 布局 2:思维导图(左右交替) ----------

    private fun layoutMindMap(root: Draft, out: MutableList<Draft>) {
        root.x = 0f
        root.y = -root.height / 2f
        root.dirRight = true
        out.add(root)
        if (root.kids.isEmpty()) return
        val rightKids = ArrayList<Draft>()
        val leftKids = ArrayList<Draft>()
        root.kids.forEachIndexed { index, kid ->
            if (index % 2 == 0) rightKids.add(kid) else leftKids.add(kid)
        }
        placeMindSide(root, rightKids, true, out)
        placeMindSide(root, leftKids, false, out)
    }

    private fun placeMindSide(root: Draft, kids: List<Draft>, right: Boolean, out: MutableList<Draft>) {
        if (kids.isEmpty()) return
        val gapX = gapXForChildDepth(kids.first().depth)
        val gapY = gapYForChildDepth(kids.first().depth)
        val total = kids.sumOf { it.span.toDouble() }.toFloat() + gapY * (kids.size + 1)
        var top = root.centerY - total / 2f + gapY
        kids.forEach { kid ->
            kid.dirRight = right
            kid.x = if (right) root.x + root.width + gapX else root.x - gapX - kid.width
            kid.y = top + (kid.span - kid.height) / 2f
            placeMindBranch(kid, right, out)
            top += kid.span + gapY
        }
    }

    private fun placeMindBranch(d: Draft, right: Boolean, out: MutableList<Draft>) {
        out.add(d)
        if (d.kids.isEmpty()) return
        val gapX = gapXForChildDepth(d.kids.first().depth)
        val gapY = gapYForChildDepth(d.kids.first().depth)
        val total = d.kids.sumOf { it.span.toDouble() }.toFloat() + gapY * (d.kids.size + 1)
        var top = d.centerY - total / 2f + gapY
        d.kids.forEach { kid ->
            kid.dirRight = right
            kid.x = if (right) d.x + d.width + gapX else d.x - gapX - kid.width
            kid.y = top + (kid.span - kid.height) / 2f
            placeMindBranch(kid, right, out)
            top += kid.span + gapY
        }
    }

    // ---------- 布局 3:组织结构图(自上而下) ----------

    private fun layoutOrganization(root: Draft, out: MutableList<Draft>) {
        computeOrgSpans(root)
        root.x = -root.width / 2f
        root.y = 0f
        root.dirRight = true
        placeOrg(root, out)
    }

    private fun placeOrg(d: Draft, out: MutableList<Draft>) {
        out.add(d)
        if (d.kids.isEmpty()) return
        val gapX = gapYForChildDepth(d.kids.first().depth)
        val gapY = gapXForChildDepth(d.kids.first().depth)
        val total = d.kids.sumOf { it.span.toDouble() }.toFloat() + gapX * (d.kids.size + 1)
        var cursor = d.centerX - total / 2f + gapX
        d.kids.forEach { kid ->
            kid.x = cursor + (kid.span - kid.width) / 2f
            kid.y = d.y + d.height + gapY
            kid.dirRight = true
            placeOrg(kid, out)
            cursor += kid.span + gapX
        }
    }

    // ---------- 布局 4:目录组织图 ----------

    private class CatalogInfo(var spanWidth: Float = 0f, var childDepthTop: Float = 0f)

    private fun catalogWidth(d: Draft, depth: Int): Float {
        if (d.kids.isEmpty()) return d.width
        return if (depth == 1) {
            // 二级节点:子节点叠在自身下方,横向占位取自身宽度与子节点最宽者
            var maxW = d.width
            var maxChildW = 0f
            d.kids.forEach { kid ->
                val w = catalogWidth(kid, depth + 1)
                maxChildW = max(maxChildW, w)
            }
            max(maxW, d.width * 0.5f + maxChildW)
        } else {
            // 更深层级:子节点纵向堆叠,宽度取最宽
            var maxW = d.width
            d.kids.forEach { kid -> maxW = max(maxW, catalogWidth(kid, depth + 1)) }
            maxW
        }
    }

    private fun layoutCatalog(root: Draft, out: MutableList<Draft>) {
        root.x = -catalogWidth(root, 0).let { max(it, root.width) } / 2f
        root.y = -root.height / 2f
        root.dirRight = true
        out.add(root)
        if (root.kids.isEmpty()) return
        val gapX = gapXForChildDepth(1)
        val widths = root.kids.map { catalogWidth(it, 1) }
        val total = widths.sum() + gapX * (root.kids.size + 1)
        var cursor = root.centerX - total / 2f + gapX
        val top = root.y + root.height + gapX
        root.kids.forEachIndexed { index, kid ->
            kid.x = cursor
            kid.y = top
            kid.dirRight = true
            placeCatalogKid(kid, out)
            cursor += widths[index] + gapX
        }
    }

    private fun placeCatalogKid(d: Draft, out: MutableList<Draft>) {
        out.add(d)
        if (d.kids.isEmpty()) return
        val gapY = gapYForChildDepth(d.kids.first().depth)
        // Web: 子节点左对齐到父节点中心,再按纵向依次排开
        var top = d.y + d.height + gapY
        d.kids.forEach { kid ->
            kid.x = d.x + d.width * 0.5f
            kid.y = top
            kid.dirRight = true
            placeCatalogKid(kid, out)
            top += kid.height + gapY
        }
    }

    // ---------- 布局 5:鱼骨图 ----------

    private fun layoutFishbone(root: Draft, out: MutableList<Draft>) {
        root.x = 0f
        root.y = -root.height / 2f
        root.dirRight = false
        out.add(root)
        if (root.kids.isEmpty()) return
        val topKids = ArrayList<Draft>()
        val bottomKids = ArrayList<Draft>()
        root.kids.forEachIndexed { index, kid ->
            if (index % 2 == 0) topKids.add(kid) else bottomKids.add(kid)
        }
        var cursor = root.x - 90f
        fun placeSide(kids: List<Draft>, side: Int) {
            kids.forEach { kid ->
                val rows = max(1, kid.kids.size)
                val sideOffset = 120f + (rows - 1) * 18f
                kid.x = cursor - kid.width
                kid.y = side * sideOffset - kid.height / 2f
                kid.dirRight = side < 0
                out.add(kid)
                var leftMost = kid.x
                if (kid.kids.isNotEmpty()) {
                    val gap = 28f
                    val totalH = kid.kids.sumOf { it.height.toDouble() }.toFloat() + gap * (kid.kids.size - 1)
                    var top = kid.centerY - totalH / 2f
                    kid.kids.forEach { grand ->
                        grand.x = kid.x - 70f - grand.width
                        grand.y = top
                        grand.dirRight = false
                        out.add(grand)
                        // 鱼骨图仅展开二级分支,更深层跟随主分支继续纵向排列
                        var subTop = grand.y + grand.height + 10f
                        grand.kids.forEach { sub ->
                            sub.x = grand.x
                            sub.y = subTop
                            sub.dirRight = false
                            out.add(sub)
                            subTop += sub.height + 10f
                        }
                        leftMost = min(leftMost, grand.x)
                        top += grand.height + gap
                    }
                }
                cursor = leftMost - 70f
            }
        }
        placeSide(topKids, -1)
        placeSide(bottomKids, 1)
    }

    // ---------- 展开/收起按钮位置 ----------

    private fun assignToggles(all: List<Draft>, layoutType: String) {
        all.forEach { d ->
            if (d.node.children.isEmpty()) {
                d.toggleX = Float.NaN
                d.toggleY = Float.NaN
                return@forEach
            }
            when (layoutType) {
                MmLayouts.ORGANIZATION -> {
                    d.toggleX = d.centerX
                    d.toggleY = d.y + d.height + 12f
                }
                MmLayouts.MINDMAP -> {
                    if (d.dirRight) {
                        d.toggleX = d.x + d.width + 12f
                        d.toggleY = d.centerY
                    } else {
                        d.toggleX = d.x - 12f
                        d.toggleY = d.centerY
                    }
                }
                MmLayouts.FISHBONE -> {
                    d.toggleX = d.centerX
                    d.toggleY = d.y + d.height + 12f
                }
                else -> {
                    d.toggleX = d.x + d.width + 12f
                    d.toggleY = d.centerY
                }
            }
        }
    }
}

/** 对外暴露的快捷方法(编辑器内每次树版本变化时调用)。 */
internal fun computeMindMapLayout(
    root: MmNode,
    layoutType: String,
    theme: MmTheme,
    measurer: TextMeasurer,
    density: Density,
): MmLayoutResult = MmLayoutEngine(measurer, density, theme).layout(root, layoutType)

/** 当前主题下某节点的绘制样式(供节点渲染、编辑器样式表单回显)。 */
internal fun mmNodeVisualOf(node: MmNode, depth: Int, theme: MmTheme): MmNodeVisual =
    MmThemes.resolveNodeVisual(node, depth, theme)

internal fun mmResolvedColor(color: Color?): Color? = color
