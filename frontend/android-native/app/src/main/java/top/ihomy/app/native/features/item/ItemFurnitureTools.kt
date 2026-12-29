package top.ihomy.app.nativeclient.features.item

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.design.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanFurnitureShelf(
    plan: FloorPlanData,
    library: List<Furniture>,
    activeType: String?,
    activeId: Long?,
    locked: Set<Long>,
    arm: (FurnPreset) -> Unit,
    armExisting: (Furniture) -> Unit,
    manage: (Furniture) -> Unit,
    add: () -> Unit,
) {
    val palette = LocalPalette.current
    var search by remember(plan.houseId,plan.floor) { mutableStateOf("") }
    val rooms = remember(plan.rooms) { plan.rooms.associateBy { it.id } }
    val counts = remember(plan.items) { plan.items.groupingBy { it.furnitureId }.eachCount() }
    val presets = remember { FURN_PRESETS + FurnPreset("自定义",80f,40f) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("点选后在图上放置", color = palette.text, modifier = Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        EpButton("添加家具", add, small = true, modifier = Modifier.heightIn(min = 40.dp))
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        maxItemsInEachRow = 3,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (preset in presets) {
            val active = activeType == preset.type
            Column(
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) palette.leafWash else palette.card2)
                    .epClickable { arm(preset) }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(preset.type, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (active) palette.leafInk else palette.text)
                val hint = if (preset.type == "自定义") "填写宽深" else "${fmtMeters(preset.w/100)} × ${fmtMeters(preset.h/100)} m"
                Text(hint, fontSize = 11.sp, color = if (active) palette.leafInk else palette.text2)
            }
        }
    }
    PlanNote("预设为示例尺寸，放下前可以修改。")
    EpInput(search, { search = it }, placeholder = "按家具名、房间或类型筛选", clearable = true)
    val groups = remember(plan.furnitures,rooms,library,search) {
        fun matches(f: Furniture) = listOf(f.name, f.type, rooms[f.roomId]?.name, f.note, "#${f.id}").any { it?.contains(search.trim(),true) == true }
        val onFloor = plan.furnitures.filter(::matches)
        val (placed,unplaced) = onFloor.partition(Furniture::placed)
        val (ready,outside) = placed.partition { fitFurniture(it,parsePoly(rooms[it.roomId]?.geometry)) }
        listOf("待调整" to outside, "已摆放" to ready, "本层未摆放" to unplaced, "家具库" to library.filter(::matches))
    }
    for ((name,rows) in groups) {
        if (rows.isEmpty() && (name == "待调整" || search.isNotBlank())) continue
        Text("$name · ${rows.size}",color = palette.text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 12.dp,bottom = 4.dp))
        for (f in rows) {
            val isLocked = f.id in locked
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(9.dp))
                .epClickable { manage(f) }.padding(horizontal = 4.dp,vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, color = if (activeId == f.id) palette.brand else palette.text, fontSize = 14.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val hint = listOfNotNull(rooms[f.roomId]?.name, f.type?.takeUnless { it.isBlank() || it == f.name },
                        if (f.roomId != null) "${counts[f.id] ?: 0} 件物品" else null,
                        if (!f.placed()) "#${f.id}" else null,
                        if (!f.placed()) f.note?.takeIf { it.isNotBlank() }?.take(40) else null,
                        if (isLocked) "已锁定" else null).joinToString(" · ")
                    if (hint.isNotEmpty()) Text(hint,color = palette.text2,fontSize = 12.sp)
                }
                if (!f.placed()) EpButton(if (activeId == f.id) "取消摆放" else "摆放",
                    { armExisting(f) }, small = true, modifier = Modifier.heightIn(min = 40.dp))
                EpButton("详情", { manage(f) }, small = true, modifier = Modifier.heightIn(min = 40.dp))
            }
        }
    }
    if (groups.all { it.second.isEmpty() } && search.isNotBlank()) PlanNote("没有符合条件的家具")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanFurnitureActions(
    furniture: Furniture, plan: FloorPlanData, floors: List<Int>, locked: Boolean,
    onDismiss: () -> Unit, onLock: () -> Unit, onEdit: () -> Unit, onContents: () -> Unit,
    onAdjust: () -> Unit, onRotate: () -> Unit, onMove: (Int) -> Unit, onShelve: () -> Unit, onDelete: () -> Unit,
) {
    val room = plan.rooms.find { it.id == furniture.roomId }
    val placed = furniture.placed()
    var target by remember { mutableStateOf(plan.floor) }
    var more by remember { mutableStateOf(false) }
    EpDialog(title = furniture.name, onDismiss = onDismiss, width = 428.dp) {
        val label = room?.let { "${it.floor}F · ${it.name}" } ?: "家具库"
        PlanNote(listOfNotNull(label, furniture.type?.takeIf { it.isNotBlank() }, furniture.note?.takeIf { it.isNotBlank() }).joinToString(" · "))
        if (placed && room != null) {
            val scale = plan.scale.toFloat()
            PlanNote("${fmtMeters(furniture.fw()/scale)} × ${fmtMeters(furniture.fh()/scale)} m · ${furniture.rotation ?: 0}°", true)
            if (!fitFurniture(furniture,parsePoly(room.geometry))) PlanNote("家具已超出房间范围，请重新摆放。", true)
        }
        EpButton("柜内物品", onContents, modifier = Modifier.fillMaxWidth(), kind = EpButtonKind.Primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            EpButton("编辑资料", onEdit, enabled = !locked)
            if (placed) {
                EpButton(if (locked) "解锁" else "锁定",onLock)
                EpButton("调整尺寸", onAdjust, enabled = !locked)
                EpButton("顺时针转 90°", onRotate, enabled = !locked)
            }
        }
        if (locked) PlanNote("本层编辑期间不会误拖这件家具，移动整个房间时仍跟随。")
        else {
            if (floors.size > 1) {
                PlanNote("选择目标楼层，再在图上点选位置。")
                PlanOptions(floors.map { "${it}F" }, floors.indexOf(target)) { target = floors[it] }
            }
            EpButton(if (target != plan.floor) "移动到 ${target}F" else if (placed) "重新摆放" else "在图上摆放",
                { onMove(target) }, modifier = Modifier.fillMaxWidth())
            if (room != null) EpButton("移回家具库", onShelve, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            if (!more) EpButton("更多操作", { more = true }, modifier = Modifier.padding(top = 6.dp))
            else {
                PlanNote("删除后，柜内物品会保留并进入待整理。")
                EpButton("删除家具",onDelete,modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
