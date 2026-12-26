package top.ihomy.app.nativeclient.features.diary

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.ihomy.app.nativeclient.LocalEnvironment
import top.ihomy.app.nativeclient.core.config.AppConfig
import top.ihomy.app.nativeclient.core.design.EpButton
import top.ihomy.app.nativeclient.core.design.LocalPalette
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.core.net.uploadPickedImage

@Composable
internal fun DiaryPhotoEditor(
    photos: List<String>,
    saving: Boolean,
    uploading: Boolean,
    onUploading: (Boolean) -> Unit,
    onPhotos: (List<String>) -> Unit,
) {
    val env = LocalEnvironment.current
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val generation = remember { env.session.sessionGeneration }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || saving || uploading || generation != env.session.sessionGeneration) {
            return@rememberLauncherForActivityResult
        }
        onUploading(true)
        scope.launch {
            try {
                val path = env.api.uploadPickedImage(context, uri) { generation == env.session.sessionGeneration }
                check(DiaryPhotos.valid(path))
                onPhotos(photos + path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == env.session.sessionGeneration) {
                    Toast.makeText(context, (e as? ApiError)?.userMessage ?: "照片上传失败，请重试。", Toast.LENGTH_SHORT).show()
                }
            } finally {
                onUploading(false)
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EpButton(text = "添加照片", onClick = { picker.launch("image/*") }, enabled = !saving, loading = uploading)
        if (photos.isNotEmpty()) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                photos.forEachIndexed { index, path ->
                    Box(Modifier.size(72.dp)) {
                        AsyncImage(
                            model = AppConfig.fileUrl(path),
                            contentDescription = "第 ${index + 1} 张照片",
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        IconButton(
                            onClick = { onPhotos(photos.filterIndexed { i, _ -> i != index }) },
                            enabled = !saving && !uploading,
                            modifier = Modifier.align(Alignment.TopEnd).size(44.dp),
                        ) {
                            Icon(
                                Icons.Default.Close, contentDescription = "移除第 ${index + 1} 张照片",
                                tint = palette.text,
                                modifier = Modifier.background(palette.card, CircleShape).padding(2.dp).size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 与 Web 和 iOS 相同，照片独占正文后的信纸，每张纸放四张，不占用笔画的坐标。 */
@Composable
internal fun DiaryImagePage(photos: List<String>) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        photos.chunked(2).forEachIndexed { row, items ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items.forEachIndexed { column, path ->
                    AsyncImage(
                        model = AppConfig.fileUrl(path),
                        contentDescription = "第 ${row * 2 + column + 1} 张照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(214.dp, 220.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
            }
        }
    }
}
