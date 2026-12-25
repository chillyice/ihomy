package top.ihomy.app.nativeclient.features.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.ihomy.app.nativeclient.core.auth.AuthUser
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.features.album.AlbumDetailScreen
import top.ihomy.app.nativeclient.features.album.AlbumListScreen
import top.ihomy.app.nativeclient.features.home.HomeScreen
import top.ihomy.app.nativeclient.features.me.MeScreen
import top.ihomy.app.nativeclient.features.members.MembersScreen
import top.ihomy.app.nativeclient.features.messages.MessagesScreen
import top.ihomy.app.nativeclient.features.messages.NotificationsScreen
import top.ihomy.app.nativeclient.features.schedule.ScheduleScreen
import top.ihomy.app.nativeclient.features.settings.SettingsScreen
import top.ihomy.app.nativeclient.features.tasks.TasksScreen
import top.ihomy.app.nativeclient.features.web.WebContainerScreen

const val TAB_HOME = 0
const val TAB_ALBUM = 1
const val TAB_SCHEDULE = 2
const val TAB_MESSAGES = 3
const val TAB_ME = 4

private data class TabSpec(val label: String, val icon: ImageVector)

private val TABS = listOf(
    TabSpec("首页", Icons.Filled.Home),
    TabSpec("相册", Icons.Filled.Favorite),
    TabSpec("日程", Icons.Filled.DateRange),
    TabSpec("消息", Icons.Filled.Email),
    TabSpec("我的", Icons.Filled.Person),
)

/**
 * 登录后的主壳:五个原生 Tab 为根,二级页与 WebView 长尾容器压入简单返回栈。
 * 栈非空时显示二级页(自带页头返回),否则显示底部 Tab 栏。
 */
@Composable
fun MainShell(user: AuthUser?) {
    val palette = LocalPalette.current
    val stack = remember { mutableStateListOf<NativeRoute>() }
    var tab by rememberSaveable { mutableIntStateOf(TAB_HOME) }

    val openWeb: (String, String) -> Unit = { path, title ->
        stack.add(NativeRoute.Web(path, title))
    }
    fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }

    val current = stack.lastOrNull()
    if (current != null) {
        when (current) {
            is NativeRoute.Web -> WebContainerScreen(
                path = current.path,
                title = current.title,
                onBack = { pop() },
            )
            is NativeRoute.AlbumDetail -> AlbumDetailScreen(
                albumId = current.albumId,
                initialName = current.name,
                onBack = { pop() },
                onOpenWeb = openWeb,
            )
            NativeRoute.Members -> MembersScreen(
                onBack = { pop() },
                onOpenWeb = openWeb,
            )
            NativeRoute.Notifications -> NotificationsScreen(
                onBack = { pop() },
                onOpenWeb = openWeb,
            )
            NativeRoute.Settings -> SettingsScreen(
                onBack = { pop() },
                onOpenWeb = openWeb,
            )
            NativeRoute.Tasks -> TasksScreen(
                onBack = { pop() },
                onOpenWeb = openWeb,
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                TAB_HOME -> HomeScreen(
                    user = user,
                    onOpenWeb = openWeb,
                    onOpenTab = { tab = it },
                    onOpenTasks = { stack.add(NativeRoute.Tasks) },
                    onOpenMembers = { stack.add(NativeRoute.Members) },
                    onOpenSettings = { stack.add(NativeRoute.Settings) },
                )
                TAB_ALBUM -> AlbumListScreen(
                    onOpenAlbum = { album -> stack.add(NativeRoute.AlbumDetail(album.id, album.name)) },
                    onOpenWeb = openWeb,
                )
                TAB_SCHEDULE -> ScheduleScreen(
                    onOpenWeb = openWeb,
                    onOpenTasks = { stack.add(NativeRoute.Tasks) },
                )
                TAB_MESSAGES -> MessagesScreen(
                    onOpenWeb = openWeb,
                    onOpenNotifications = { stack.add(NativeRoute.Notifications) },
                )
                else -> MeScreen(
                    user = user,
                    onOpenMembers = { stack.add(NativeRoute.Members) },
                    onOpenSettings = { stack.add(NativeRoute.Settings) },
                    onOpenWeb = openWeb,
                )
            }
        }
        BottomBar(selected = tab, onSelect = { tab = it })
    }
}

@Composable
private fun BottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val palette = LocalPalette.current
    Column(modifier = Modifier.fillMaxWidth().background(palette.card)) {
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(62.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TABS.forEachIndexed { index, spec ->
                val active = index == selected
                val tint = if (active) palette.brand else palette.text3
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(index) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = spec.label,
                        tint = tint,
                        modifier = Modifier.height(24.dp).width(24.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = spec.label,
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
