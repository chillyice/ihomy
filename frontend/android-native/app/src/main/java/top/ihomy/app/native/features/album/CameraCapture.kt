package top.ihomy.app.nativeclient.features.album

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import java.io.File

internal fun hasCameraApp(context: Context): Boolean =
    Intent(MediaStore.ACTION_IMAGE_CAPTURE).resolveActivity(context.packageManager) != null

/** 随手拍与相册共用原图拍摄。将临时文件保留至上传结束，相机返回的预览图不能作为原片。 */
@Composable
internal fun rememberCameraCapture(onCaptured: suspend (File) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }

    fun failed() {
        Toast.makeText(context, AlbumText.CAPTURE_FAILED, Toast.LENGTH_SHORT).show()
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingPath?.let(::File) ?: return@rememberLauncherForActivityResult
        pendingPath = null
        if (!success || file.length() == 0L) {
            file.delete()
            if (success) failed()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                onCaptured(file)
            } finally {
                file.delete()
            }
        }
    }

    fun takePicture() {
        if (pendingPath != null) return
        try {
            val directory = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile("capture_", ".jpg", directory)
            pendingPath = file.absolutePath
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
        } catch (_: Exception) {
            pendingPath?.let { File(it).delete() }
            pendingPath = null
            failed()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) takePicture()
        else Toast.makeText(context, "拍照需要相机权限，也可以从相册选择照片", Toast.LENGTH_SHORT).show()
    }
    return {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            takePicture()
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }
}
