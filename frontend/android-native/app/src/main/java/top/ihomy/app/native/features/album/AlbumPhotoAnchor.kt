package top.ihomy.app.nativeclient.features.album

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

// 列数和卡片高度都会变。保存一张照片及其已滚过的比例，返回时按新布局换算。
internal data class AlbumPhotoAnchor(val albumId: Long, val photoId: Long, val fraction: Float) {
    fun target(album: Long, cell: PhotoCell?): Int? {
        if (album != albumId || cell == null || cell.id != photoId) return null
        return (cell.top + cell.height * fraction).roundToInt()
    }
}

internal data class PhotoCell(val id: Long, val top: Int, val height: Int)

internal fun photoAnchorAt(
    albumId: Long, scroll: Int, count: Int, cell: (Int) -> PhotoCell?,
): AlbumPhotoAnchor? {
    if (scroll <= 0 || count == 0) return null
    // 网格同排顶部相同，备注行数可能不同。按顶部定位后回到该排第一张。
    var lo = 0
    var hi = count
    while (lo < hi) {
        val mid = (lo + hi) / 2
        val top = cell(mid)?.top ?: return null
        if (top <= scroll) lo = mid + 1 else hi = mid
    }
    if (lo == 0) return null
    var first = cell(lo - 1) ?: return null
    while (lo > 1) {
        val previous = cell(lo - 2) ?: break
        if (previous.top != first.top) break
        first = previous
        lo--
    }
    val fraction = (scroll - first.top).toFloat() / first.height.coerceAtLeast(1)
    return AlbumPhotoAnchor(albumId, first.id, fraction.coerceIn(0f, .9f))
}

// 坐标只留在当前照片墙。仅在手势结束时读位置，不在滚动过程中逐帧写状态。
internal class PhotoPositions {
    private var root: LayoutCoordinates? = null
    private val cells = mutableMapOf<Long, LayoutCoordinates>()
    var width by mutableIntStateOf(0)
        private set

    val content = Modifier.onPlaced { root = it }.onSizeChanged { width = it.width }
    fun item(id: Long) = Modifier.onPlaced { cells[id] = it }

    fun cell(id: Long): PhotoCell? {
        val parent = root?.takeIf { it.isAttached } ?: return null
        val child = cells[id]?.takeIf { it.isAttached } ?: return null
        val y = parent.localPositionOf(child, Offset.Zero).y
        return PhotoCell(id, y.roundToInt(), child.size.height)
    }
}

@Composable
internal fun rememberPhotoPositions(
    albumId: Long, photos: List<PhotoRow>, mode: String, scroll: ScrollState,
    saved: MutableState<AlbumPhotoAnchor?>?,
): PhotoPositions? {
    if (saved == null || photos.isEmpty()) return null
    val positions = remember(albumId, photos, mode) { PhotoPositions() }
    val width = positions.width
    LaunchedEffect(positions, width, scroll) {
        if (width <= 0) return@LaunchedEffect
        val anchor = saved.value
        if (anchor != null && anchor.albumId == albumId) {
            // 网格子项由 BoxWithConstraints 布局，等新一轮放置完成后再取位置。
            withFrameNanos { }
            anchor.target(albumId, positions.cell(anchor.photoId))?.let { scroll.scrollTo(it) }
        }
        // 恢复滚动不替换原来的照片。连转两次屏后仍跟随最初那一张。
        snapshotFlow { scroll.isScrollInProgress }.drop(1).collect { moving ->
            if (!moving) {
                saved.value = photoAnchorAt(albumId, scroll.value, photos.size) { positions.cell(photos[it].id) }
            }
        }
    }
    return positions
}
