package top.ihomy.app.nativeclient.features.settings

import androidx.compose.foundation.layout.padding
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.EpButtonKind
import top.ihomy.app.nativeclient.core.design.EpDialog
import top.ihomy.app.nativeclient.core.design.EpInput
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.design.epClickable
import top.ihomy.app.nativeclient.core.net.ApiError
import android.content.Context
import android.provider.OpenableColumns

@Composable
internal fun SettingsBgmSection(onOpenWeb: (String, String) -> Unit) {
    val env = LocalEnvironment.current
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val user = env.session.currentUserSnapshot()

    var playlists by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    var showNewPlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var albumFiles by remember { mutableStateOf<List<Pair<String, ByteArray>>>(emptyList()) }
    var albumName by remember { mutableStateOf("") }
    var showAlbumDialog by remember { mutableStateOf(false) }
    var uploadingAlbum by remember { mutableStateOf(false) }

    fun load() {
        if (!env.session.isLoggedIn) return
        loading = true
        scope.launch {
            try {
                val result = env.api.get<JsonElement>("/music/playlist/list")
                playlists = when (result) {
                    is kotlinx.serialization.json.JsonArray -> result.mapNotNull { it as? JsonObject }
                    is JsonObject -> result.objects("records").ifEmpty { result.objects("list") }
                    else -> emptyList()
                }
            } catch (_: Exception) {
                playlists = emptyList()
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    val trackPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                uploadUriToApi(context, env, "/music/upload", uri)
                context.toast("已上传到曲库")
                load()
            } catch (_: Exception) {
                context.toast("上传失败")
            }
        }
    }

    val albumPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val files = withContext(Dispatchers.IO) {
                uris.filter { uri ->
                    val mime = context.contentResolver.getType(uri) ?: ""
                    mime.startsWith("audio/") || mime.startsWith("video/") || mime == "application/octet-stream" || mime.isEmpty()
                }.mapNotNull { uri -> readUriFile(context, uri) }
            }
            if (files.isEmpty()) {
                context.toast("文件夹中没有音频文件")
            } else {
                albumFiles = files
                albumName = ""
                showAlbumDialog = true
            }
        }
    }

    fun setBackground(id: Long, name: String) {
        scope.launch {
            try {
                env.api.put<JsonElement, JsonElement>("/music/playlist/$id/set-background", buildJsonObject {})
                context.toast("已将《$name》设为BGM")
                load()
            } catch (_: Exception) {
                context.toast("设置失败")
            }
        }
    }

    SettingsCard(title = "BGM 设置") {
        Text("上传音乐", color = palette.text, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EpButton(text = "上传单曲", onClick = { trackPicker.launch("audio/*") }, small = true)
            EpButton(text = "上传专辑文件夹", onClick = { albumPicker.launch("*/*") }, small = true)
            EpButton(
                text = "新建歌单",
                onClick = { newPlaylistName = ""; showNewPlaylist = true },
                kind = EpButtonKind.Primary, plain = true, small = true,
            )
        }
        Spacer(Modifier.height(14.dp))
        Text("BGM 歌单", color = palette.text, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        if (playlists.isEmpty() && !loading) {
            SettingsEmpty("暂无歌单,创建第一个吧")
        } else {
            playlists.take(5).forEach { playlist ->
                BgmPlaylistRow(playlist) { setBackground(playlist.long("id"), playlist.string("name") ?: "") }
            }
            if (playlists.size > 5) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .epClickable { showAll = true }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("更多 (${playlists.size - 5}) 个歌单", color = palette.brand, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            HintText("歌单是BGM播放的最小单元;播放器只播放当前家庭绑定的BGM歌单。详细配置请", modifier = Modifier.weight(1f, fill = false))
            Text(
                "跳转音乐页面",
                color = palette.brand,
                fontSize = 12.sp,
                modifier = Modifier.epClickable { onOpenWeb("/music", "音乐") },
            )
        }
    }

    if (showAlbumDialog) {
        EpDialog(
            title = "上传专辑",
            onDismiss = { if (!uploadingAlbum) showAlbumDialog = false },
            width = 380.dp,
            footer = {
                EpButton(text = "取消", onClick = { showAlbumDialog = false }, enabled = !uploadingAlbum, dialog = true)
                EpButton(
                    text = "上传",
                    onClick = {
                        val album = albumName.trim()
                        if (album.isEmpty() || uploadingAlbum) return@EpButton
                        uploadingAlbum = true
                        scope.launch {
                            try {
                                uploadFilesToApi(env, "/music/upload-album", "files", albumFiles, mapOf("album" to album))
                                context.toast("已上传专辑《$album》共 ${albumFiles.size} 首")
                                showAlbumDialog = false
                                load()
                            } catch (_: Exception) {
                                context.toast("上传失败")
                            } finally {
                                uploadingAlbum = false
                            }
                        }
                    },
                    kind = EpButtonKind.Primary,
                    enabled = albumName.trim().isNotEmpty() && !uploadingAlbum,
                    loading = uploadingAlbum,
                    dialog = true,
                )
            },
        ) {
            HintText("已选择 ${albumFiles.size} 个音乐文件,请输入专辑名称:")
            Spacer(Modifier.height(8.dp))
            EpInput(value = albumName, onValueChange = { albumName = it }, placeholder = "专辑名称")
        }
    }

    if (showNewPlaylist) {
        EpDialog(
            title = "新建歌单",
            onDismiss = { showNewPlaylist = false },
            width = 380.dp,
            footer = {
                EpButton(text = "取消", onClick = { showNewPlaylist = false }, dialog = true)
                EpButton(
                    text = "创建",
                    onClick = {
                        val name = newPlaylistName.trim()
                        if (name.isEmpty()) return@EpButton
                        scope.launch {
                            try {
                                env.api.post<JsonElement, JsonElement>("/music/playlist", buildJsonObject { put("name", name) })
                                context.toast("歌单已创建")
                                showNewPlaylist = false
                                load()
                            } catch (_: Exception) {
                                context.toast("创建失败")
                            }
                        }
                    },
                    kind = EpButtonKind.Primary,
                    enabled = newPlaylistName.trim().isNotEmpty(),
                    dialog = true,
                )
            },
        ) {
            EpInput(value = newPlaylistName, onValueChange = { newPlaylistName = it }, placeholder = "歌单名称")
        }
    }

    if (showAll) {
        EpDialog(title = "全部歌单", onDismiss = { showAll = false }, width = 560.dp) {
            playlists.forEach { playlist ->
                BgmPlaylistRow(playlist) { setBackground(playlist.long("id"), playlist.string("name") ?: "") }
            }
        }
    }
}

@Composable
private fun BgmPlaylistRow(playlist: JsonObject, onSet: () -> Unit) {
    val palette = LocalPalette.current
    val active = playlist.bool("isBackground")
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(shape)
            .background(if (active) palette.brand.copy(alpha = 0.08f) else palette.card2)
            .border(1.dp, if (active) palette.brand.copy(alpha = 0.25f) else palette.border, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(palette.bg2),
            contentAlignment = Alignment.Center,
        ) {
            val cover = playlist.string("coverUrl")
            if (!cover.isNullOrBlank()) {
                AsyncImage(
                    model = top.ihomy.app.nativeclient.core.config.AppConfig.fileUrl(cover),
                    contentDescription = playlist.string("name") ?: "",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp),
                )
            } else {
                SettingsVectorIcon("media", size = 24.dp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(playlist.string("name") ?: "", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${playlist.int("trackCount")} 首", color = palette.text2, fontSize = 12.sp)
        }
        if (active) {
            Text("当前BGM", color = palette.brand, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        } else {
            EpButton(text = "设为BGM", onClick = onSet, kind = EpButtonKind.Primary, small = true)
        }
    }
}

private fun readUriFile(context: Context, uri: Uri): Pair<String, ByteArray>? {
    return try {
        var name = "audio.bin"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) name = cursor.getString(idx) ?: name
            }
        }
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        name to bytes
    } catch (_: Exception) {
        null
    }
}
