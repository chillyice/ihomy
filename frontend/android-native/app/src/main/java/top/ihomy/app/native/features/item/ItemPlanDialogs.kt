package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import top.ihomy.app.nativeclient.core.design.*
import top.ihomy.app.nativeclient.core.net.ApiError
import kotlin.math.*

@Composable
internal fun PlanOptions(options: List<String>, selected: Int, onChoice: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { index, label ->
            ChoiceChip(text = label, selected = index == selected, onClick = { onChoice(index) })
        }
    }
}

@Composable
internal fun PlanNote(text: String, important: Boolean = false) {
    val p = LocalPalette.current
    Text(text, fontSize = 14.sp, lineHeight = 22.sp, color = if (important) p.brand else p.text2,
        modifier = Modifier.padding(vertical = 5.dp))
}

@Composable
internal fun PlanNumber(title: String, value: String, change: (String) -> Unit) {
    EpField(title) {
        EpInput(value = value, onValueChange = { change(it.take(12)) }, keyboardType = KeyboardType.Decimal)
    }
}

@Composable
internal fun PlanSketch(shapes: List<List<Pt>>, active: Int = 0, fixed: Pt? = null, edge: Int? = null) {
    val tint = LocalPalette.current.brand
    val secondary = LocalPalette.current.text2
    Canvas(Modifier.fillMaxWidth().height(116.dp).padding(10.dp)) {
        val box = polyBBox(shapes.flatten())
        if (box.w <= 0f || box.h <= 0f) return@Canvas
        val k = min(size.width / box.w, size.height / box.h)
        fun screen(p: Pt) = Offset(center.x + (p.x - box.cx) * k, center.y + (p.y - box.cy) * k)
        shapes.forEachIndexed { index, points ->
            if (points.size < 3) return@forEachIndexed
            val color = if (active == index) tint else secondary
            val path = Path()
            points.forEachIndexed { j, v ->
                val p = screen(v)
                if (j == 0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
            }
            path.close()
            drawPath(path, color.copy(alpha = .14f))
            drawPath(path, color, style = Stroke(1.5.dp.toPx()))
            if (index == active && edge != null && edge in points.indices) {
                drawLine(tint, screen(points[edge]), screen(points[(edge+1)%points.size]), 4.dp.toPx())
            }
        }
        fixed?.let { drawCircle(tint, 5.dp.toPx(), screen(it)) }
    }
}

@Composable
internal fun RoomTemplateDialog(onDismiss: () -> Unit, onPlace: (List<Pt>) -> Unit) {
    var w by remember { mutableStateOf("4") }
    var h by remember { mutableStateOf("3") }
    var cw by remember { mutableStateOf("1") }
    var ch by remember { mutableStateOf("1.5") }
    var notch by remember { mutableIntStateOf(0) }
    var corner by remember { mutableIntStateOf(1) }
    var cm by remember { mutableStateOf(false) }
    fun amount(text: String) = planMetres(text, cm) ?: -1f
    val u = if (cm) "厘米" else "米"
    val poly = roomTemplate(amount(w), amount(h), if (notch == 1) amount(cw) else 0f,
        if (notch == 1) amount(ch) else 0f, listOf("NW","NE","SW","SE")[corner])
    EpDialog(title = "按尺寸绘制", onDismiss = onDismiss, width = 428.dp, footer = {
        EpButton("取消", onClick = onDismiss, dialog = true)
        EpButton("在图上定位", { onPlace(poly) }, dialog = true, kind = EpButtonKind.Primary, enabled = poly.isNotEmpty())
    }) {
        PlanOptions(listOf("矩形", "L 形"), notch) { notch = it }
        PlanOptions(listOf("米", "厘米"), if (cm) 1 else 0) {
            if ((it == 1) != cm) {
                fun convert(s: String) = planMetres(s, cm)?.let { n -> fmtMeters(if (cm) n else n*100f) } ?: s
                w = convert(w)
                h = convert(h)
                cw = convert(cw)
                ch = convert(ch)
                cm = !cm
            }
        }
        if (poly.isNotEmpty()) {
            PlanSketch(listOf(poly))
            PlanNote("估算面积 ${fmtArea(polyArea(poly))} m²", true)
        } else PlanNote("宽深必须大于零，缺口应小于外框。最多三位小数。")
        PlanNumber("外宽（$u）", w) { w = it }
        PlanNumber("进深（$u）", h) { h = it }
        if (notch == 1) {
            PlanOptions(listOf("左上", "右上", "左下", "右下"), corner) { corner = it }
            PlanNumber("缺口宽（$u）", cw) { cw = it }
            PlanNumber("缺口深（$u）", ch) { ch = it }
        }
    }
}

@Composable
internal fun WallLengthDialog(
    rooms: List<Room>, room: Room, index: Int, scale: Double, onDismiss: () -> Unit,
    onApply: (List<Pt>, Boolean) -> Unit,
) {
    val originals = remember(rooms) { rooms.associate { it.id to parsePoly(it.geometry) } }
    val shape = originals[room.id] ?: return
    if (index !in shape.indices || scale <= 0) return
    val a = shape[index]
    val b = shape[(index+1) % shape.size]
    val current = fmtMeters(hypot(a.x-b.x, a.y-b.y) / scale.toFloat())
    var value by remember(room, index) { mutableStateOf(current) }
    var fixed by remember { mutableIntStateOf(0) }
    var isolated by remember { mutableIntStateOf(0) }
    var insert by remember { mutableStateOf(false) }
    var cm by remember { mutableStateOf(false) }
    val length = planMetres(value, cm) ?: 0f
    val metres = hypot(a.x-b.x, a.y-b.y) / scale.toFloat()
    var fromStart by remember(room,index) { mutableStateOf(fmtMeters(metres/2)) }
    val split = planMetres(fromStart) ?: 0f
    val ratio = if (metres > 0) split / metres else 0f
    val point = Pt(a.x + (b.x-a.x)*ratio, a.y + (b.y-a.y)*ratio)
    val canInsert = min(split,metres-split) * scale >= .01
    val after = if (insert) shape.toMutableList().apply {
        if (canInsert) add(index+1, point)
    } else resizeWall(shape, index, length * scale.toFloat(), fixed == 1)
    val result = planChange(originals, room.id, after, isolated == 1)
    EpDialog(title = "${room.name} · 墙边 ${index+1}", onDismiss = onDismiss, width = 432.dp, footer = {
        EpButton("取消", onClick = onDismiss, dialog = true)
        EpButton(if (insert) "添加拐点" else "应用尺寸", { onApply(after, isolated == 1 || insert) }, dialog = true, kind = EpButtonKind.Primary,
            enabled = result.valid && (if (insert) canInsert else abs(length - (planMetres(current) ?: 0f)) > .00001f))
    }) {
        PlanSketch(result.changes.values.toList(), fixed = if (insert && canInsert) point else if (fixed == 0) a else b, edge = index)
        PlanOptions(listOf("调整尺寸", "添加拐点"), if (insert) 1 else 0) { insert = it == 1 }
        if (insert) {
            PlanNumber("距起点（米）", fromStart) { fromStart = it }
            PlanNote(if (canInsert) "新拐点两侧分别为 ${fmtMeters(split)} m 和 ${fmtMeters(metres-split)} m。" else "请在起点与终点之间选择位置。")
        }
        else {
            PlanOptions(listOf("米", "厘米"), if (cm) 1 else 0) {
                if ((it == 1) != cm) {
                    if (length > 0) value = fmtMeters(if (cm) length else length * 100)
                    cm = !cm
                }
            }
            PlanNumber(if (cm) "边长（厘米）" else "边长（米）", value) { value = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in listOf(-1, 1)) EpButton(if (n < 0) "−1 cm" else "+1 cm", {
                    value = fmtMeters(max(.01f, length + n*.01f) * if (cm) 100 else 1)
                })
            }
            PlanOptions(listOf("固定起点", "固定终点"), fixed) { fixed = it }
            PlanOptions(listOf("联动完整共墙", "仅改本间"), isolated) { isolated = it }
        }
        if (!result.valid) PlanNote("请输入有效长度，避免自交、反向或过短的边。")
        else for ((id, p) in result.changes) {
            val label = rooms.find { it.id == id }?.name.orEmpty()
            fun area(v: List<Pt>) = fmtArea((polyArea(v)/scale/scale).toFloat())
            PlanNote("$label   ${area(originals.getValue(id))} → ${area(p)} m²", true)
        }
        if (result.review.isNotEmpty() || result.overlaps.isNotEmpty()) PlanNote("存在局部共边、分离或重叠，应用前会再次确认。")
    }
}

internal data class PlanWallReview(
    val plan: FloorPlanData, val source: Long, val originals: Map<Long, List<Pt>>,
    val linked: PlanChange, val alone: PlanChange, val detached: Boolean,
)

@Composable
internal fun WallChoiceDialog(review: PlanWallReview, answer: (ItemDecision) -> Unit) {
    var selection by remember(review) { mutableIntStateOf(if (review.detached) 1 else -1) }
    val option = if (selection == 1) review.alone else review.linked
    val plan = review.plan
    val ids = review.linked.changes.keys + review.alone.review + option.overlaps
    val changed = listOf(review.source) + (ids - review.source).sorted()
    val blocked = plan.furnitures.filter { f ->
        val shape = option.changes[f.roomId]
        shape != null && f.placed() && fitFurniture(f, review.originals[f.roomId].orEmpty()) && !fitFurniture(f, shape)
    }
    fun area(shape: List<Pt>) = fmtArea((polyArea(shape)/plan.scale/plan.scale).toFloat())
    EpDialog(title = "核对相邻房间", onDismiss = { answer(ItemDecision.Cancel) }, width = 432.dp, footer = {
        EpButton("取消", { answer(ItemDecision.Cancel) }, dialog = true)
        EpButton("应用", { answer(if (selection == 1) ItemDecision.Alone else ItemDecision.Apply) },
            kind = EpButtonKind.Primary, dialog = true, enabled = selection >= 0 && option.valid && blocked.isEmpty())
    }) {
        PlanOptions(listOf("联动共墙", "仅改本间"), selection) { selection = it }
        PlanSketch(changed.map { option.changes[it] ?: review.originals[it].orEmpty() })
        if (selection < 0) PlanNote("预览联动后的轮廓。请选择如何处理相邻房间。")
        if (!option.valid) PlanNote("联动后会产生无效轮廓，请调整墙边或仅改本间。", true)
        for (rid in changed) {
            val name = plan.rooms.find { it.id == rid }?.name ?: continue
            val before = review.originals[rid].orEmpty()
            val after = option.changes[rid] ?: before
            PlanNote(name+"   "+area(before)+" → "+area(after)+" m²", before != after)
        }
        if (selection == 1) PlanNote("相邻房间保持原位，共墙可能分开。")
        if (option.overlaps.isNotEmpty()) PlanNote("轮廓有重叠，请核对后再应用。", true)
        if (blocked.isNotEmpty()) PlanNote("请先移动越界家具 · "+blocked.joinToString("、") { it.name }, true)
    }
}

internal data class ReshapeChoice(val input: List<Room>, val outlines: List<List<Pt>>, val impact: PlanImpact)

@Composable
internal fun ReshapeReview(plan: FloorPlanData, change: ReshapeChoice, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val commands = LocalItemCommands.current
    val split = change.input.size == 1
    val first = change.input.first()
    var retained by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(first.name) }
    var second by remember { mutableStateOf(first.name.take(46) + " 2") }
    var note by remember { mutableStateOf(first.note.orEmpty()) }
    var otherNote by remember { mutableStateOf("") }
    val furniture = plan.furnitures.filter { f -> change.input.any { it.id == f.roomId } }
    val targets = if (split && retained == 1) change.outlines.reversed() else change.outlines
    val mapping = remember(retained) {
        mutableStateMapOf<Long, Int>().apply {
            for (f in furniture) {
                val centre = Pt(f.fx()+f.fw()/2, f.fy()+f.fh()/2)
                this[f.id] = if (split && f.placed() && containsPoint(targets[1], centre) && !containsPoint(targets[0], centre)) 1 else 0
            }
        }
    }
    var busy by remember { mutableStateOf(false) }
    fun commit() {
        if (busy) return
        busy = true
        val sources = if (split || retained == 0) change.input else change.input.reversed()
        val body = buildJsonObject {
            put("houseId", plan.houseId)
            put("floor", plan.floor)
            put("previewId", change.impact.previewId)
            put("sources", buildJsonArray {
                for (room in sources) add(buildJsonObject { put("id", room.id); put("geometry",room.geometry) })
            })
            put("targets", buildJsonArray {
                targets.forEachIndexed { i, p -> add(buildJsonObject {
                    put("geometry", polyToJson(p))
                    put("name", if (i == 0) name.trim() else second.trim())
                    put("note", if (i == 0) note.trim() else otherNote.trim())
                }) }
            })
            put("assignments", buildJsonObject { mapping.forEach { (id, value) -> put(id.toString(), value) } })
        }
        scope.launch {
            try {
                commands.write("/item/floor-plan/reshape", body, plan.houseId, expected = mapOf(plan.houseId to (plan.planVersion ?: -1)))
                onSaved()
            } catch (e: ApiError) {
                context.itemToast(e.userMessage)
            } finally { busy = false }
        }
    }
    EpDialog(title = if (split) "拆分预览" else "合并预览", width = 450.dp, onDismiss = { if (!busy) onDismiss() }, footer = {
        EpButton("取消", onClick = onDismiss, enabled = !busy, dialog = true)
        EpButton("确认保存", ::commit, kind = EpButtonKind.Primary, dialog = true, loading = busy,
            enabled = !busy && name.isNotBlank() && (!split || (second.isNotBlank() && second.trim() != name.trim())))
    }) {
        PlanSketch(change.outlines, if (split) retained else 0)
        PlanNote(change.impact.description())
        PlanNote("保留原房间编号")
        PlanOptions(if (split) listOf("区域 1","区域 2") else change.input.map { it.name }, retained) {
            retained = it
            if (!split) {
                name = change.input[it].name
                note = change.input[it].note.orEmpty()
            }
        }
        EpField("房间名称") { EpInput(value = name, onValueChange = { name = it.take(50) }) }
        EpField("房间备注") { EpInput(value = note, onValueChange = { note = it.take(255) }) }
        if (split) {
            EpField("新房间名称") { EpInput(value = second, onValueChange = { second = it.take(50) }) }
            EpField("新房间备注") { EpInput(value = otherNote, onValueChange = { otherNote = it.take(255) }) }
            for (f in furniture) {
                PlanNote(f.name + if (f.placed() && !fitFurniture(f, targets[mapping[f.id] ?: 0])) " · 需核对边界" else "")
                PlanOptions(listOf(name, second), mapping[f.id] ?: 0) { mapping[f.id] = it }
            }
        }
        PlanNote("可在 10 分钟内撤销最后一次拆并。后续修改会使本次撤销失效。", true)
    }
}

@Composable
internal fun PlacementReview(
    plan: FloorPlanData, f: Furniture, saving: Boolean, onCancel: () -> Unit, onRepick: (Furniture) -> Unit,
    onAdjust: (Furniture) -> Unit, onSaved: () -> Unit,
) {
    var chosenId by remember(f,plan.houseId,plan.floor) { mutableStateOf(f.roomId) }
    if (chosenId == null) {
        val options = placementRooms(plan.rooms, Pt(f.fx()+f.fw()/2, f.fy()+f.fh()/2))
        ChoiceDialog("这里有多间房，请选所属房间", options.map { it.id to "${it.floor}F · ${it.name}" },
            null, onDismiss = { if (chosenId == null) onCancel() }, onSelect = { chosenId = it })
        return
    }
    val room = plan.rooms.firstOrNull { it.id == chosenId } ?: return
    val scale = plan.scale.toFloat()
    val shape = remember(room) { parsePoly(room.geometry) }
    val commands = LocalItemCommands.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var x by remember { mutableFloatStateOf(f.fx() + f.fw()/2) }
    var y by remember { mutableFloatStateOf(f.fy() + f.fh()/2) }
    var width by remember { mutableStateOf(fmtMeters(f.fw()/scale)) }
    var depth by remember { mutableStateOf(fmtMeters(f.fh()/scale)) }
    var name by remember { mutableStateOf(f.name) }
    var category by remember { mutableStateOf(f.type ?: "其他") }
    var rotation by remember { mutableIntStateOf(f.rotation ?: 0) }
    var busy by remember { mutableStateOf(false) }
    val w = (planMetres(width) ?: 0f) * scale
    val h = (planMetres(depth) ?: 0f) * scale
    val draft = f.copy(name = name.trim(), type = category, rotation = rotation, roomId = room.id, x = (x - w/2).toDouble(), y = (y - h/2).toDouble(), w = w.toDouble(), h = h.toDouble())
    val walls = remember(draft,shape) { nearbyFurnitureWalls(draft, shape) }
    val overlaps = remember(draft,plan.furnitures) { furnitureOverlaps(draft,plan.furnitures) }
    val current = plan.furnitures.firstOrNull { it.id == f.id && it.placed() }
    val fits = fitFurniture(draft, shape)
    fun place() {
        if (busy || saving || !fits) return
        if (current != null) { onAdjust(draft); return }
        busy = true
        scope.launch {
            try {
                val fields = FurniturePayload(room.id, name.trim(), draft.type, draft.x, draft.y, draft.w, draft.h).itemFields().withFields { put("rotation", rotation) }
                if (f.id > 0) commands.write("/item/furniture/${f.id}/placement", fields.withFields { put("action", "PLACE") }, plan.houseId)
                else commands.write("/item/furniture", fields, plan.houseId, "CREATE")
                onSaved()
            } catch (e: ApiError) {
                context.itemToast(e.userMessage)
            } finally { busy = false }
        }
    }
    EpDialog(title = "${room.name} · 摆放家具", width = 412.dp, onDismiss = { if (!busy && !saving) onCancel() }, footer = {
        EpButton("重选位置", { onRepick(draft) }, enabled = !busy && !saving && w > 0 && h > 0, dialog = true)
        EpButton(if (overlaps.isEmpty()) "放在这里" else "确认叠放", ::place, dialog = true, kind = EpButtonKind.Primary, enabled = fits && !busy && !saving && name.isNotBlank(), loading = busy || saving)
    }) {
        PlanSketch(listOf(shape) + overlaps.take(4).map { rectCorners(it) } + listOf(rectCorners(draft)), active = overlaps.take(4).size + 1)
        if (overlaps.isNotEmpty()) {
            PlanNote("与${overlaps.joinToString("、", limit = 3) { it.name }}重叠。可以微调或确认叠放。", true)
        }
        if (!fits) PlanNote("需把家具完整放进房间，可微调或重新点选。", true)
        if (f.id > 0) PlanNote("$name · 保留原家具和柜内物品")
        else {
            EpField("名称") { EpInput(value = name, onValueChange = { name = it.take(50) }) }
            EpField("家具类型") {
                PlanOptions(FURNITURE_TYPES, FURNITURE_TYPES.indexOf(category)) { category = FURNITURE_TYPES[it] }
            }
        }
        PlanNumber("宽（米）", width) { width = it }
        PlanNumber("深（米）", depth) { depth = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EpButton("旋转 90° · 当前 $rotation°", {
                val temp = width; width = depth; depth = temp
                rotation = (rotation + 90) % 360
            })
        }
        walls.forEach { wall ->
            EpButton("贴${wall.side}墙 · ${fmtMeters(wall.distance/scale)} m", {
                x = wall.box.fx() + w/2
                y = wall.box.fy() + h/2
            }, enabled = wall.distance > .001f, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
        }
        PlanNote("微调 1 厘米")
        PlanOptions(listOf("←", "↑", "↓", "→"), -1) {
            when (it) {
                0 -> x -= scale/100
                1 -> y -= scale/100
                2 -> y += scale/100
                else -> x += scale/100
            }
        }
    }
}

@Composable
internal fun SegmentLengthDialog(scale: Double, onDismiss: () -> Unit, onAdd: (Pt) -> Unit) {
    var length by remember { mutableStateOf("") }
    var angle by remember { mutableStateOf("0") }
    val pixels = ((planMetres(length) ?: 0f) * scale).toFloat()
    val degrees = angle.toDoubleOrNull()?.takeIf { it.isFinite() && it in -360.0..360.0 }
    EpDialog(title = "沿墙画下一段", width = 428.dp, onDismiss = onDismiss, footer = {
        EpButton("取消", onClick = onDismiss, dialog = true)
        EpButton("添加", { degrees?.let { onAdd(segmentVector(pixels, it)) } }, enabled = pixels > 0 && degrees != null,
            dialog = true, kind = EpButtonKind.Primary)
    }) {
        PlanNumber("长度（米）", length) { length = it }
        PlanOptions(listOf("向右", "向下", "向左", "向上"), listOf(0.0,90.0,180.0,270.0).indexOf(degrees)) {
            angle = (90 * it).toString()
        }
        PlanNumber("角度（向右为 0°，顺时针）", angle) { angle = it }
    }
}

@Composable
internal fun CornerDialog(
    rooms: List<Room>, room: Room, index: Int, scale: Double, onDismiss: () -> Unit, onApply: (List<Pt>, Boolean) -> Unit,
) {
    val originals = remember(rooms) { rooms.associate { it.id to parsePoly(it.geometry) } }
    val shape = originals[room.id] ?: return
    val p = shape.getOrNull(index) ?: return
    var dx by remember { mutableIntStateOf(0) }
    var dy by remember { mutableIntStateOf(0) }
    var step by remember { mutableIntStateOf(0) }
    var direction by remember { mutableIntStateOf(0) }
    var isolated by remember { mutableIntStateOf(0) }
    val remove = direction == 2
    val next = Pt(p.x + dx*scale.toFloat()/100, p.y + dy*scale.toFloat()/100)
    val after = if (remove) shape.filterIndexed { i,_ -> i != index } else moveCorner(shape, index, next, direction == 0)
    val single = isolated == 1 || remove
    val result = planChange(originals, room.id, after, single)
    EpDialog(title = "${room.name} · 拐角 ${index+1}", onDismiss = onDismiss, width = 428.dp, footer = {
        EpButton("取消", onClick = onDismiss, dialog = true)
        EpButton(if (remove) "移除拐角" else "应用", { onApply(after, single) }, dialog = true,
            kind = EpButtonKind.Primary, enabled = result.valid && shape != after)
    }) {
        PlanSketch(result.changes.values.toList(), fixed = if (remove) null else next)
        PlanOptions(listOf("保持直角", "自由调整", "移除拐角"), direction) { direction = it }
        if (remove) PlanNote(if (shape.size <= 3) "房间至少保留三个拐角。" else "将连接相邻两条墙，仅影响本间。")
        else {
            PlanOptions(listOf("1 cm", "10 cm", "1 m"), step) { step = it }
            PlanOptions(listOf("← 左","↑ 上","↓ 下","→ 右"), -1) { n ->
                val delta = listOf(1,10,100)[step]
                dx += listOf(-1,0,0,1)[n] * delta
                dy += listOf(0,-1,1,0)[n] * delta
            }
            PlanNote("横向 $dx cm    纵向 $dy cm", true)
            PlanOptions(listOf("联动完整共墙", "仅改本间"), isolated) { isolated = it }
        }
        if (!result.valid) PlanNote("调整后轮廓无效，请减小移动距离或换个方向。")
        if (result.changes.size > 1) PlanNote("一起调整 " +
            rooms.filter { it.id in result.changes && it.id != room.id }.joinToString("、") { it.name })
    }
}

@Composable
internal fun PlanLevelsDialog(
    floors: List<Int>,
    current: Int,
    edit: Boolean,
    close: () -> Unit,
    select: (Int) -> Unit,
    add: (Int) -> Unit,
    swap: (Int, Int) -> Unit,
    rename: (Int) -> Unit,
    delete: (Int) -> Unit,
) {
    val commands = LocalItemCommands.current
    var value by remember { mutableStateOf(((floors.maxOrNull() ?: 0).toLong() + 1).toString()) }
    val next = value.trim().toIntOrNull()
    val rowHeight = Modifier.heightIn(min = 48.dp)
    EpDialog(title = if (edit) "楼层管理" else "切换楼层", width = 428.dp, onDismiss = close) {
        PlanNote("当前 ${current}F" + if (edit) " · 可用负数和 0，改号时会保留本层资料。" else "")
        floors.forEachIndexed { index, floor ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EpButton("${floor}F", { close(); select(floor) }, modifier = rowHeight.widthIn(min = 64.dp),
                    kind = if (floor == current) EpButtonKind.Primary else EpButtonKind.Default)
                if (edit) {
                    EpButton("上移", { swap(floor, floors[index - 1]) }, modifier = rowHeight,
                        kind = EpButtonKind.Text, enabled = !commands.active && index > 0)
                    EpButton("下移", { swap(floor, floors[index + 1]) }, modifier = rowHeight,
                        kind = EpButtonKind.Text, enabled = !commands.active && index < floors.lastIndex)
                    EpButton("改号", { close(); rename(floor) }, modifier = rowHeight,
                        kind = EpButtonKind.Text, enabled = !commands.active)
                    EpButton("删除", { close(); delete(floor) }, modifier = rowHeight,
                        kind = EpButtonKind.Text, enabled = !commands.active && floors.size > 1)
                }
            }
        }
        if (edit) {
            if (floors.size == 1) PlanNote("需保留最后一层。")
            EpField("新楼层编号") {
                EpInput(value = value, onValueChange = { value = it.take(11) }, keyboardType = KeyboardType.Text)
            }
            if (value.isNotBlank() && (next == null || next in floors)) {
                PlanNote(if (next == null) "请填写整数楼层编号。" else "该楼层已存在。")
            }
            EpButton("添加楼层", { if (next != null) { close(); add(next) } },
                modifier = rowHeight.fillMaxWidth(), kind = EpButtonKind.Primary,
                enabled = !commands.active && next != null && next !in floors)
        }
    }
}

@Composable
internal fun PlanRoomMove(points: List<Pt>, scale: Float, onApply: (Float, Float) -> Unit) {
    var open by remember(points) { mutableStateOf(false) }
    var x by remember(points) { mutableIntStateOf(0) }
    var y by remember(points) { mutableIntStateOf(0) }
    if (!open) {
        EpButton("移动整间", { open = true }, modifier = Modifier.fillMaxWidth())
        return
    }
    val dx = x * scale / 100f
    val dy = y * scale / 100f
    PlanNote("每次移动 1 厘米，柜子和标点会跟随。")
    PlanOptions(listOf("向左", "向上", "向下", "向右"), -1) {
        when (it) {
            0 -> x--
            1 -> y--
            2 -> y++
            else -> x++
        }
    }
    PlanNote("横向 $x cm · 纵向 $y cm", true)
    if (x != 0 || y != 0) PlanSketch(listOf(points, points.map { Pt(it.x+dx,it.y+dy) }), active = 1)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EpButton("取消", { open = false; x = 0; y = 0 })
        EpButton("应用位移", { onApply(dx,dy) }, kind = EpButtonKind.Primary, enabled = x != 0 || y != 0)
    }
}
