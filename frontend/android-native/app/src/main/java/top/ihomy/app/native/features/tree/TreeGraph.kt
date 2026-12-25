package top.ihomy.app.nativeclient.features.tree

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.roundToInt
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EmptyState
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpGlyph
import top.ihomy.app.nativeclient.core.design.EpGlyphIcon
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable

private const val MIN_SCALE = 0.2f
private const val MAX_SCALE = 2.5f

private val SPOUSE_PINK = Color(0xFFE85D75)
private val MALE_BLUE = Color(0xFF5B8DEF)
private val FEMALE_PINK = Color(0xFFE87A9B)

/**
 * 家谱关系图:Canvas 画关系线 + 绝对定位卡片,支持拖动平移与双指缩放。
 * 点击卡片选中(最多两人),由父组件计算称谓;右上角小铅笔进入编辑。
 * 手势简化:Web 的「拖动手柄连线」改为点击手柄进入点选连线态,再点另一位成员。
 */
@Composable
fun FamilyTreeGraph(
    members: List<TreeMember>,
    graph: FamilyGraph,
    selected: List<Long>,
    connectFrom: Long?,
    onToggle: (Long) -> Unit,
    onEdit: (TreeMember) -> Unit,
    onNodeMenu: (TreeMember) -> Unit,
    onCanvasMenu: () -> Unit,
    onCanvasTap: () -> Unit,
    onLinkRequest: (Long, Long) -> Unit,
    onStartConnect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    val isPhone = device.isPhone
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val viewportHeight = if (isPhone) {
        (configuration.screenHeightDp * 0.60f).coerceIn(340f, 640f).dp
    } else {
        (configuration.screenHeightDp * 0.68f).coerceIn(420f, 780f).dp
    }

    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var userAdjusted by remember { mutableStateOf(false) }

    fun fit() {
        val vw = viewport.width.toFloat()
        val vh = viewport.height.toFloat()
        val gw = graph.width.toFloat() * density.density
        val gh = graph.height.toFloat() * density.density
        if (gw <= 0f || gh <= 0f || vw <= 0f || vh <= 0f) return
        val fitScale = (minOf(vw / gw, vh / gh) * 0.96f).coerceIn(MIN_SCALE, MAX_SCALE)
        scale = fitScale
        offsetX = (vw - gw * fitScale) / 2f
        offsetY = (vh - gh * fitScale) / 2f
        userAdjusted = false
    }

    fun zoomAt(factor: Float, anchorX: Float, anchorY: Float) {
        val next = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val ratio = next / scale
        if (ratio == 1f) return
        offsetX = anchorX - (anchorX - offsetX) * ratio
        offsetY = anchorY - (anchorY - offsetY) * ratio
        scale = next
        userAdjusted = true
    }

    fun zoomBy(factor: Float) {
        zoomAt(factor, viewport.width / 2f, viewport.height / 2f)
    }

    LaunchedEffect(members, graph.width, graph.height, viewport) {
        if (!userAdjusted) fit()
    }

    val memberById = remember(members) { members.associateBy { it.id } }
    val nodeEntries = remember(members, graph) {
        members.mapNotNull { member ->
            val node = graph.nodes[member.id] ?: return@mapNotNull null
            member to node
        }
    }

    // 选中恰好两人时,按关系跳数(BFS)找最近的连线;不是屏幕几何距离
    val pathInfo = remember(graph, selected) {
        if (selected.size == 2) {
            shortestRelationEdgeKeys(graph, selected[0], selected[1]).takeIf { it.distance > 0 }
        } else {
            null
        }
    }
    // 当前聚焦的单元:有路径时以路径为准,否则以已选中的人为准
    val focusUnits = remember(graph, selected, pathInfo) {
        val units = HashSet<Long>()
        if (pathInfo == null) {
            for (id in selected) {
                graph.nodes[id]?.let { units.add(it.unitId) }
            }
        }
        units
    }

    fun isDim(id: Long): Boolean {
        if (pathInfo != null) return !pathInfo.nodeIds.contains(id) && !selected.contains(id)
        if (focusUnits.isEmpty()) return false
        val unitId = graph.nodes[id]?.unitId ?: return false
        return !focusUnits.contains(unitId)
    }

    val currentCanvasTap by rememberUpdatedState(onCanvasTap)
    val currentCanvasMenu by rememberUpdatedState(onCanvasMenu)

    val viewportShape = RoundedCornerShape(14.dp)

    Column(modifier = modifier.fillMaxWidth()) {
        // 缩放工具条
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                EpButton(text = "−", onClick = { zoomBy(1f / 1.2f) }, small = true)
                EpButton(text = "适应", onClick = { fit() }, small = true)
                EpButton(text = "+", onClick = { zoomBy(1.2f) }, small = true)
            }
            Text(
                text = "${(scale * 100).roundToInt()}%",
                color = palette.text2,
                fontSize = 12.sp,
                modifier = Modifier.widthIn(min = 40.dp),
            )
            if (!isPhone) {
                Text(
                    text = if (connectFrom != null) "点另一位成员完成连线，点空白处取消" else "拖动画布平移，滚轮或双指缩放",
                    color = palette.text2,
                    fontSize = 12.sp,
                    modifier = Modifier.alpha(0.75f),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(viewportHeight)
                .clip(viewportShape)
                .drawBehind {
                    drawRect(palette.card)
                    val step = 22.dp.toPx()
                    val dotColor = palette.border.copy(alpha = 0.55f)
                    val radius = 1.dp.toPx()
                    var y = 0f
                    while (y < size.height) {
                        var x = 0f
                        while (x < size.width) {
                            drawCircle(dotColor, radius = radius, center = Offset(x, y))
                            x += step
                        }
                        y += step
                    }
                }
                .border(1.dp, palette.border, viewportShape)
                .onSizeChanged { viewport = it }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                        val ratio = if (scale > 0f) next / scale else 1f
                        if (ratio != 1f) {
                            offsetX = centroid.x - (centroid.x - offsetX) * ratio
                            offsetY = centroid.y - (centroid.y - offsetY) * ratio
                            scale = next
                        }
                        offsetX += pan.x
                        offsetY += pan.y
                        userAdjusted = true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { currentCanvasTap() },
                        onLongPress = { currentCanvasMenu() },
                    )
                },
        ) {
            if (members.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState("还没有家谱成员，点击「添加成员」录入第一位家人吧")
                }
            } else if (graph.width > 0.0 && graph.height > 0.0) {
                Box(
                    modifier = Modifier.fillMaxSize().wrapContentSize(Alignment.TopStart, unbounded = true),
                ) {
                    Box(
                        modifier = Modifier
                            .size(graph.width.toFloat().dp, graph.height.toFloat().dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                                transformOrigin = TransformOrigin(0f, 0f)
                            },
                    ) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            drawGraphEdges(
                                edges = graph.edges,
                                palette = palette,
                                focusUnits = focusUnits,
                                pathEdgeKeys = pathInfo?.edgeKeys,
                            )
                        }
                        for ((member, node) in nodeEntries) {
                            val source = connectFrom
                            TreeNodeCard(
                                member = member,
                                node = node,
                                selected = selected.contains(member.id),
                                dim = isDim(member.id),
                                pathNode = pathInfo?.nodeIds?.contains(member.id) == true,
                                connectSource = source == member.id,
                                onTap = {
                                    if (source != null) {
                                        if (member.id != source) onLinkRequest(source, member.id)
                                    } else {
                                        onToggle(member.id)
                                    }
                                },
                                onLongPress = { onNodeMenu(member) },
                                onEdit = { onEdit(member) },
                                onStartConnect = { onStartConnect(member.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGraphEdges(
    edges: List<GraphEdge>,
    palette: top.ihomy.app.nativeclient.core.theme.Palette,
    focusUnits: Set<Long>,
    pathEdgeKeys: Set<String>?,
) {
    val unit = 1.dp.toPx()
    edges.forEach { edge ->
        val onPath = pathEdgeKeys?.contains(edge.key) == true
        val dim = if (pathEdgeKeys != null) !onPath else !edgeTouchesFocus(edge, focusUnits)
        val alpha = if (dim) 0.18f else 1f
        val color = if (edge.type == "spouse") SPOUSE_PINK else palette.primary
        val baseWidth = if (edge.type == "spouse") 2.5.dp.toPx() else 2.dp.toPx()
        val strokeWidth = when {
            onPath -> 3.6.dp.toPx()
            dim -> baseWidth
            else -> 2.6.dp.toPx()
        }
        val x1 = edge.x1.toFloat() * unit
        val y1 = edge.y1.toFloat() * unit
        val x2 = edge.x2.toFloat() * unit
        val y2 = edge.y2.toFloat() * unit

        val path: Path? = when {
            edge.type == "spouse" && edge.curveTop != null -> {
                val top = edge.curveTop.toFloat() * unit
                Path().apply {
                    moveTo(x1, y1)
                    cubicTo(x1 + 18f * unit, top, x2 - 18f * unit, top, x2, y2)
                }
            }
            edge.type == "parent" && edge.points.isNotEmpty() ->
                roundedPolylinePath(edge.points, 8f, unit)
            else -> null
        }

        // 路径边用一层淡色外描边模拟 Web 的 drop-shadow 微光
        if (onPath) {
            val glowWidth = strokeWidth * 2.2f
            val glowColor = color.copy(alpha = 0.22f)
            if (path != null) {
                drawPath(
                    path,
                    glowColor,
                    style = Stroke(width = glowWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            } else {
                drawLine(
                    glowColor,
                    Offset(x1, y1),
                    Offset(x2, y2),
                    strokeWidth = glowWidth,
                    cap = StrokeCap.Round,
                )
            }
        }

        val strokeColor = color.copy(alpha = alpha)
        if (path != null) {
            drawPath(
                path,
                strokeColor,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        } else {
            drawLine(strokeColor, Offset(x1, y1), Offset(x2, y2), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        }

        if (edge.type == "spouse") {
            val paint = android.graphics.Paint().apply {
                this.color = android.graphics.Color.rgb(232, 93, 117)
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
                textSize = (if (onPath) 15f else 11f) * unit
                this.alpha = ((if (dim) 0.18f else 1f) * 255f).roundToInt()
                isFakeBoldText = onPath
            }
            drawContext.canvas.nativeCanvas.drawText(
                "♥",
                edge.heartX.toFloat() * unit,
                edge.heartY.toFloat() * unit,
                paint,
            )
        }
    }
}

private fun edgeTouchesFocus(edge: GraphEdge, focus: Set<Long>): Boolean {
    if (focus.isEmpty()) return true
    return if (edge.type == "spouse") {
        edge.unitId != null && focus.contains(edge.unitId)
    } else {
        (edge.fromUnitId != null && focus.contains(edge.fromUnitId)) ||
            (edge.toUnitId != null && focus.contains(edge.toUnitId))
    }
}

/** 把折线点串成 Compose Path,转角用二次贝塞尔圆角,避免生硬的直角。 */
private fun roundedPolylinePath(points: List<GraphPoint>, radius: Float, unit: Float): Path {
    val path = Path()
    if (points.size < 2) return path
    path.moveTo(points[0].x.toFloat() * unit, points[0].y.toFloat() * unit)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val cur = points[i]
        val next = points.getOrNull(i + 1)
        val segLen = graphSegmentLength(prev, cur)
        val cx = cur.x.toFloat() * unit
        val cy = cur.y.toFloat() * unit
        if (next == null || segLen < 1e-6) {
            path.lineTo(cx, cy)
            continue
        }
        val nLen = graphSegmentLength(cur, next)
        if (nLen < 1e-6) {
            path.lineTo(cx, cy)
            continue
        }
        val r = minOf(radius, (segLen / 2).toFloat(), (nLen / 2).toFloat())
        val ux = ((cur.x - prev.x) / segLen).toFloat()
        val uy = ((cur.y - prev.y) / segLen).toFloat()
        val vx = ((next.x - cur.x) / nLen).toFloat()
        val vy = ((next.y - cur.y) / nLen).toFloat()
        val beforeX = (cur.x - ux * r).toFloat() * unit
        val beforeY = (cur.y - uy * r).toFloat() * unit
        val afterX = (cur.x + vx * r).toFloat() * unit
        val afterY = (cur.y + vy * r).toFloat() * unit
        path.lineTo(beforeX, beforeY)
        path.quadraticTo(cx, cy, afterX, afterY)
    }
    return path
}

@Composable
private fun TreeNodeCard(
    member: TreeMember,
    node: GraphNode,
    selected: Boolean,
    dim: Boolean,
    pathNode: Boolean,
    connectSource: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onEdit: () -> Unit,
    onStartConnect: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    val borderColor = when {
        selected || connectSource -> palette.brand
        pathNode -> lerp(palette.border, palette.brand, 0.6f)
        else -> palette.border
    }
    val borderWidth = if (selected) 2.dp else 1.dp
    val genderColor = when (member.gender) {
        1 -> MALE_BLUE
        2 -> FEMALE_PINK
        else -> null
    }
    val birthYear = member.birthDate?.trim()?.take(4).orEmpty().takeIf { it.isNotEmpty() }
    val accountName = member.userName?.takeIf { it.isNotBlank() }

    val currentTap by rememberUpdatedState(onTap)
    val currentLongPress by rememberUpdatedState(onLongPress)
    val currentEdit by rememberUpdatedState(onEdit)
    val currentStartConnect by rememberUpdatedState(onStartConnect)

    Box(
        modifier = Modifier
            .offset(x = node.x.toFloat().dp, y = node.y.toFloat().dp)
            .size(node.width.toFloat().dp, node.height.toFloat().dp)
            .alpha(if (dim) 0.4f else 1f)
            .pointerInput(member.id) {
                detectTapGestures(
                    onTap = { currentTap() },
                    onLongPress = { currentLongPress() },
                )
            },
    ) {
        // 卡片底:圆角、边框、阴影与顶部性别色条
        Box(
            modifier = Modifier
                .matchParentSize()
                .shadow(elevation = if (selected) 6.dp else 2.dp, shape = shape, clip = false)
                .clip(shape)
                .background(palette.card, shape)
                .then(
                    if (connectSource) {
                        Modifier.dashedBorder(palette.brand, 12.dp, 2.dp)
                    } else {
                        Modifier.border(borderWidth, borderColor, shape)
                    },
                ),
        ) {
            if (genderColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(genderColor),
                )
            }
        }

        // 内容
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 6.dp, end = 6.dp, top = 9.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(42.dp).clip(CircleShape).background(palette.card2),
                contentAlignment = Alignment.Center,
            ) {
                val photoUrl = AppConfig.fileUrl(member.photo)
                if (photoUrl != null) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = member.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = when (member.gender) {
                            1 -> "👨"
                            2 -> "👩"
                            else -> "🧑"
                        },
                        fontSize = 20.sp,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = member.name,
                color = palette.text,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (birthYear != null) {
                Text(
                    text = birthYear,
                    color = palette.text2,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                )
            }
            if (accountName != null) {
                Row(
                    modifier = Modifier.widthIn(max = 96.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    EpGlyphIcon(EpGlyph.UserFilled, palette.accent, size = 9.dp)
                    Text(
                        text = accountName,
                        color = palette.accent,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 右上角铅笔:进入编辑
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 3.dp, end = 3.dp)
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.text.copy(alpha = 0.08f))
                .epClickable { currentEdit() },
            contentAlignment = Alignment.Center,
        ) {
            EpGlyphIcon(
                glyph = EpGlyph.Edit,
                tint = if (selected) palette.brand else palette.text2.copy(alpha = 0.85f),
                size = 11.dp,
            )
        }

        // 右侧连线手柄:点击进入「连接到…」点选态
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset(x = 14.dp)
                .size(28.dp)
                .alpha(if (selected || connectSource) 1f else 0.85f)
                .clip(CircleShape)
                .background(palette.card, CircleShape)
                .border(1.dp, if (selected || connectSource) palette.brand else palette.border, CircleShape)
                .epClickable { currentStartConnect() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "↔",
                color = if (selected || connectSource) palette.brand else palette.text2,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** 虚线圆角边框,用于关系选择里的性别提示与图谱选中提示卡。 */
internal fun Modifier.dashedBorder(color: Color, radius: Dp, strokeWidth: Dp = 1.dp): Modifier = drawBehind {
    val sw = strokeWidth.toPx()
    val r = radius.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(sw / 2f, sw / 2f),
        size = Size(size.width - sw, size.height - sw),
        cornerRadius = CornerRadius(r, r),
        style = Stroke(
            width = sw,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f),
        ),
    )
}
