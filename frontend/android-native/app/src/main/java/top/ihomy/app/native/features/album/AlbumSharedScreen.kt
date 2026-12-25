package top.ihomy.app.nativeclient.features.album

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import top.ihomy.app.nativeclient.core.design.LocalDeviceLayout
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.PageHeader
import top.ihomy.app.nativeclient.core.design.paperGround

/**
 * 公开相册分享页(免登录 `/album/shared/:token`,对应 Web `AlbumDetail.vue` 的 shared 模式)。
 * 只读展示,支持打开同一分享树里的子相册;不写本机「最近相册」记忆。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun AlbumSharedScreen(
    token: String,
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) {
    val palette = LocalPalette.current
    val device = LocalDeviceLayout.current
    // first = null 表示根分享相册(走 share token);否则为从其下钻的子相册 id
    val stack = remember(token) { mutableStateListOf<Pair<Long?, String>>(null to "相册分享") }
    val active = stack.last()

    fun handleBack() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else onBack()
    }

    BackHandler { handleBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (!device.isTablet) Modifier.paperGround(palette) else Modifier),
    ) {
        if (!device.isTablet) {
            PageHeader(title = active.second, onBack = { handleBack() })
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            key(active.first, active.second) {
                AlbumDetailContent(
                    albumId = active.first ?: 0L,
                    initialName = active.second,
                    shareToken = if (active.first == null) token else null,
                    inline = false,
                    onOpenChild = { id, name -> stack.add(id to name) },
                    onBack = onBack,
                    onTitleChange = { name ->
                        if (name.isNotBlank()) stack[stack.lastIndex] = active.first to name
                    },
                )
            }
        }
    }
}
