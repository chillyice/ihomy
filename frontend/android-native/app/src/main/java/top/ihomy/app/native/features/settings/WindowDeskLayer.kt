package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.warmMaterialSeed
import top.ihomy.app.nativeclient.core.models.HomeModule
import top.ihomy.app.nativeclient.features.chat.LocalChatController
import top.ihomy.app.nativeclient.features.home.PublicHomePhoto
import top.ihomy.app.nativeclient.features.home.TodayResponse
import top.ihomy.app.nativeclient.features.main.LocalNavGates
import java.time.LocalDateTime

/** 一次会话中设置和桌面共用同一批物件。切换成员或家庭时随外壳销毁，不持久化家庭内容。 */
internal class WindowDeskScene {
    var seed by mutableIntStateOf(warmMaterialSeed)
        private set
    var plan by mutableStateOf(sampleDeskSlots())
        private set
    var editing by mutableStateOf(false)
    var photos by mutableStateOf<List<PublicHomePhoto>>(emptyList())
    var today by mutableStateOf<TodayResponse?>(null)
    var notices by mutableIntStateOf(0)

    fun rearrange() {
        seed++
        plan = sampleDeskSlots(minimumCount = 1)
    }
}

internal val LocalWindowDesk = staticCompositionLocalOf<WindowDeskScene?> { null }

@Composable
private fun WindowDeskScene.visibleObjects(
    prefs: WindowDeskPrefs, modules: List<HomeModule>, gates: FeatureGates, child: Boolean, familyId: Long?,
): List<DeskObject> {
    val messages = LocalChatController.current?.totalUnread ?: 0L
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(this) {
        while (true) {
            delay(60_000)
            now = LocalDateTime.now()
        }
    }
    return remember(prefs, modules, gates, child, familyId, seed, now, photos, today, notices, messages) {
        deskObjects(prefs, modules, gates, child, seed, now, familyId, photos, today, notices, messages)
    }
}

// html.dark .desk-illustration: brightness(.92) saturate(.92)
private val duskArt = ColorFilter.colorMatrix(ColorMatrix().apply {
    setToSaturation(.92f)
    for (i in 0..2) for (j in 0..2) this[i, j] = this[i, j] * .92f
})

@Composable
private fun DeskIllustration(item: DeskObject, size: Float, modifier: Modifier = Modifier) {
    val dark = LocalPalette.current.isDark
    val tint = if (dark) duskArt else null
    Box(modifier.requiredSize(size.dp), contentAlignment = Alignment.Center) {
        if (item.photoUrl != null) {
            val shape = RoundedCornerShape((size * .015f).dp)
            Box(
                Modifier.size((size * .84f).dp, (size * .93f).dp)
                    .background(if (dark) Color(0xFFDDD6C8) else Color(0xFFF0E9DA), shape)
                    .border(1.dp, Color(0x296D572F), shape)
                    .padding((size * .05f).dp),
            ) {
                AsyncImage(
                    model = item.photoUrl,
                    contentDescription = null,
                    colorFilter = tint,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size((size * .74f).dp).background(Color(0xFFD3C9B4)),
                )
            }
        } else {
            AsyncImage(
                model = "file:///android_asset/hd/" + item.art + ".webp",
                contentDescription = null,
                colorFilter = tint,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun DeskPlanPreview(
    scene: WindowDeskScene,
    prefs: WindowDeskPrefs,
    modules: List<HomeModule>,
    gates: FeatureGates,
    child: Boolean,
    familyId: Long?,
    selectKind: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val items = scene.visibleObjects(prefs, modules, gates, child, familyId).take(scene.plan.size)
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        Modifier.padding(bottom = 8.dp).fillMaxWidth().height(116.dp)
            .background(palette.card, shape).border(1.dp, palette.border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (items.isEmpty()) {
            Text("这一批没有桌面小物", color = palette.text3, fontSize = 12.sp)
        } else {
            val size = minOf(88f, maxWidth.value / items.size - 8f).coerceAtLeast(1f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                items.forEachIndexed { index, item ->
                    val slot = scene.plan[index]
                    val option = DESK_OBJECT_OPTIONS.firstOrNull { it.first == item.kind }
                    val label = option?.second ?: item.label
                    DeskIllustration(
                        item, size,
                        Modifier.semantics { contentDescription = label }
                            .then(if (option == null) Modifier else Modifier.clickable(role = Role.Button) { selectKind(item.kind) })
                            .graphicsLayer { rotationZ = slot.angle.toFloat() },
                    )
                }
            }
        }
    }
}

// 外壳与插画共用可见条件，未摆放物件时不缩窄工作区。
@Composable
internal fun activeDeskPrefs(path: String): WindowDeskPrefs? {
    val scene = LocalWindowDesk.current ?: return null
    if (scene.editing || scene.plan.isEmpty() || path.endsWith("/edit") || path.endsWith("/new") ||
        path.startsWith("/vault") || path.startsWith("/games/")) return null
    return rememberSettingsValue("ihomy:window-desk:v1", read = ::loadWindowDeskPrefs).takeIf { it.enabled }
}

/** 界面只为可见的物件建立触控区域，空白处仍由下面的列表和按钮接收手势。 */
@Composable
internal fun WindowDeskLayer(
    user: AuthUser, modules: List<HomeModule>, path: String, studioWidth: Int, prefs: WindowDeskPrefs,
    open: (String, String) -> Unit,
) {
    val scene = LocalWindowDesk.current ?: return
    val gates = LocalNavGates.current
    val items = scene.visibleObjects(prefs, modules, gates, user.role == "CHILD" || gates.displayMode == "child", user.familyId)
    val panel = with(LocalDensity.current) { studioWidth.toDp().value }
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = 62.dp).clipToBounds()) {
        val width = maxWidth.value
        val height = maxHeight.value
        // 按实测工作区宽度定位到栏外。大屏有足够留白时完整显示，小屏仅在边缘露出。
        val margin = ((width - panel) / 2f).coerceAtLeast(0f)
        val withinMargin = path.substringBefore('?') != "/home"
        val seats = remember(items, scene.plan, width, height, margin, withinMargin) {
            deskSeats(items, scene.plan, width, height, 0f, margin, withinMargin)
        }
        for (seat in seats) {
            key(path, scene.seed, seat.item.key, width, height, panel) {
                DeskHandle(seat, width, height) {
                    open(seat.item.path, seat.item.label.substringAfter("打开"))
                }
            }
        }
    }
}

/** 和手机内容共用底栏之上的可用空间。页头和浮窗上方留出完整的操作范围。 */
@Composable
internal fun PhoneWindowDesk(user: AuthUser, modules: List<HomeModule>, path: String, open: (String, String) -> Unit) {
    val scene = LocalWindowDesk.current ?: return
    if (!phoneDeskAllowed(path) || scene.editing || scene.plan.isEmpty()) return
    val prefs = rememberSettingsValue("ihomy:window-desk:v1", read = ::loadWindowDeskPrefs)
    if (!prefs.enabled) return
    val gates = LocalNavGates.current
    val items = scene.visibleObjects(prefs, modules, gates, user.role == "CHILD" || gates.displayMode == "child", user.familyId)
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = 102.dp, bottom = 76.dp).clipToBounds()) {
        val width = maxWidth.value
        val height = maxHeight.value
        val seats = remember(items, scene.plan, width, height) {
            phoneDeskSeats(items, scene.plan, width, height)
        }
        for (seat in seats) {
            key(path, scene.seed, seat.item.key, width, height) {
                DeskHandle(seat, width, height) { open(seat.item.path, seat.item.label.substringAfter("打开")) }
            }
        }
    }
}

@Composable
private fun DeskHandle(original: DeskSeat, width: Float, height: Float, open: () -> Unit) {
    var point by remember { mutableStateOf<Offset?>(null) }
    val seat = point?.let { original.moved(it.x, it.y, 0f, width, height) } ?: original
    Box(
        Modifier.offset {
            IntOffset((seat.centerX - seat.hitWidth / 2).dp.roundToPx(), (seat.centerY - seat.size / 2).dp.roundToPx())
        }
            .size(seat.hitWidth.dp, seat.size.dp)
            .then(if (seat.cropped) Modifier.clipToBounds() else Modifier)
            .semantics { contentDescription = seat.item.label }
            .pointerInput(original, width, height) {
                var cursor = Offset.Zero
                var start: Offset? = null
                detectDragGestures(
                    onDragStart = {
                        start = point
                        // 拖到另一侧时保留原始手指位移，避免每一帧都吸附回起始侧。
                        val last = point?.let { original.moved(it.x, it.y, 0f, width, height) } ?: original
                        cursor = Offset(last.centerX, last.centerY)
                    },
                    onDragCancel = { point = start },
                    onDrag = { change, delta ->
                        change.consume()
                        cursor += delta / density
                        point = cursor
                    },
                )
            }
            .clickable(role = Role.Button, onClick = open),
        contentAlignment = Alignment.Center,
    ) {
        DeskIllustration(seat.item, seat.size, Modifier.graphicsLayer {
            rotationZ = seat.angle.toFloat()
            translationX = seat.shift().dp.toPx()
        })
    }
}
