package top.ihomy.app.nativeclient.features.item

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.*

@Serializable
internal data class PlanLayers(
    val style: Int = 0, val furniture: Boolean = true, val labels: Boolean = true,
    val captions: Boolean = false, val background: Boolean = true,
    val measurements: Boolean = true, val overview: Boolean = true,
)

@Composable
internal fun rememberPlanLayers(): MutableState<PlanLayers> {
    val context = LocalContext.current
    val current = LocalEnvironment.current.session.currentUserSnapshot()
    val key = "${current?.familyId}:${current?.id}"
    val prefs = remember(context) { context.getSharedPreferences("item_layers", Context.MODE_PRIVATE) }
    val state = remember(key) {
        mutableStateOf(try {
            itemJson.decodeFromString<PlanLayers>(prefs.getString(key,null) ?: "{}")
        } catch (_: IllegalArgumentException) { PlanLayers() })
    }
    LaunchedEffect(key,state.value) { prefs.edit().putString(key,itemJson.encodeToString(state.value)).apply() }
    return state
}

@Composable
internal fun BoxScope.PlanViewSwitch(
    editing: Boolean, showScene: Boolean, settings: PlanLayers, update: (PlanLayers) -> Unit, scene: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val card = LocalPalette.current.card
    Row(Modifier.align(Alignment.TopStart).padding(10.dp).background(card,RoundedCornerShape(14.dp)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showScene) EpButton("实景 3D",scene,kind = EpButtonKind.Primary,modifier = Modifier.heightIn(min = 48.dp))
        EpButton("图层",{ open = true },modifier = Modifier.heightIn(min = 48.dp))
    }
    if (!open) return
    EpDialog(title = "图层", onDismiss = { open = false }, width = 392.dp, footer = {
        EpButton("完成",{ open = false },dialog = true,kind = EpButtonKind.Primary)
    }) {
        PlanOptions(if (editing) listOf("自然","素描") else listOf("自然","素描","手绘"),
            if (editing && settings.style == 2) 0 else settings.style) { update(settings.copy(style = it)) }
        @Composable fun field(name: String, on: Boolean, change: () -> Unit) {
            EpButton(name + if (on) " · 已显示" else " · 已隐藏",change,
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp).heightIn(min = 48.dp))
        }
        field("房间名称",settings.labels) { update(settings.copy(labels = !settings.labels)) }
        field("家具名称",settings.captions) { update(settings.copy(captions = !settings.captions)) }
        if (!editing) {
            field("家具",settings.furniture) { update(settings.copy(furniture = !settings.furniture)) }
            field("面积",settings.measurements) { update(settings.copy(measurements = !settings.measurements)) }
            field("缩略图",settings.overview) { update(settings.copy(overview = !settings.overview)) }
        }
        field("参考底图",settings.background) { update(settings.copy(background = !settings.background)) }
        PlanNote("仅保存到这台设备。编辑或寻物时自动显示所需图层。")
    }
}
