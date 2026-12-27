package top.ihomy.app.nativeclient.features.kitchen

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import java.io.File

internal enum class ClipStatus { OPENING, READY, STARTING, RECORDING, FINISHING }

internal fun recipeClipRotation(sensor: Int, display: Int, front: Boolean): Int =
    (sensor + (if (front) display else -display) + 360) % 360

/**
 * 预览不打开麦克风。点击录制后增加编码输出，应用内直接得到可在三端回看的 H.264 / AAC MP4。
 * 设备、会话和临时文件归同一条工作线程管理，退出后到达的相机回调只负责释放资源。
 */
internal class RecipeCamera(
    private val context: Context,
    private val onStatus: (ClipStatus) -> Unit,
    private val onResult: (File?) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("recipe-video").apply { start() }
    private val worker = Handler(thread.looper)
    @Volatile private var closed = false
    @Volatile private var displayDegrees = 0
    private var done = false
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var finder: Surface? = null
    private var recording = false
    private var file: File? = null
    private var recorder: MediaRecorder? = null
    private var front = false
    private var autoFocus = false
    private var sensor = 0
    private lateinit var size: Size

    @SuppressLint("MissingPermission") // 调用方已获得相机及录音授权，设备撤销权限时按拍摄失败处理。
    fun open(texture: SurfaceTexture, view: TextureView) = enqueue {
        val manager = checkNotNull(context.getSystemService(CameraManager::class.java))
        val ids = manager.cameraIdList
        val id = ids.firstOrNull {
            manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK
        } ?: ids.first()
        val info = manager.getCameraCharacteristics(id)
        front = info[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_FRONT
        sensor = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0
        autoFocus = info[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]
            ?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) == true
        val map = checkNotNull(info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP])
        val preview = map.getOutputSizes(SurfaceTexture::class.java).toSet()
        val choices = map.getOutputSizes(MediaRecorder::class.java).filter { it in preview }.sortedBy { it.width * it.height }
        size = choices.lastOrNull { it.width <= 1280 && it.height <= 720 } ?: choices.first()
        texture.setDefaultBufferSize(size.width, size.height)
        finder = Surface(texture)
        main.post { if (!closed) fit(view) }
        manager.openCamera(id, context.mainExecutor, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                if (closed || !worker.post {
                    if (done || closed) camera.close()
                    else {
                        device = camera
                        configure(false)
                    }
                }) camera.close()
            }
            override fun onDisconnected(camera: CameraDevice) { camera.close(); finish() }
            override fun onError(camera: CameraDevice, error: Int) { camera.close(); finish() }
        })
    }

    /** TextureView 默认按视图拉伸。保留完整取景范围，横竖屏不挤压食材。 */
    fun fit(view: TextureView) {
        displayDegrees = (view.display?.rotation ?: Surface.ROTATION_0) * 90
        if (!::size.isInitialized || view.width == 0 || view.height == 0) return
        val width = view.width.toFloat()
        val height = view.height.toFloat()
        val w = if (sensor % 180 == 0) size.width else size.height
        val h = if (sensor % 180 == 0) size.height else size.width
        val scale = if (displayDegrees % 180 == 0) minOf(width / w, height / h) else minOf(width / h, height / w)
        view.setTransform(Matrix().apply {
            setScale(w * scale / width, h * scale / height, width / 2, height / 2)
            postRotate(-displayDegrees.toFloat(), width / 2, height / 2)
        })
    }

    @Suppress("DEPRECATION")
    fun start() = enqueue {
        if (recorder != null) return@enqueue
        val path = File.createTempFile("recipe_", ".mp4", context.cacheDir)
        file = path
        val clip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        recorder = clip
        clip.apply {
            setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(path)
            setVideoEncodingBitRate(3_000_000)
            setVideoFrameRate(30)
            setVideoSize(size.width, size.height)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(96_000)
            setAudioSamplingRate(44_100)
            setOrientationHint(recipeClipRotation(sensor, displayDegrees, front))
            setOnErrorListener { _, _, _ -> finish() }
            prepare()
        }
        configure(true)
    }

    @Suppress("DEPRECATION")
    private fun configure(withSound: Boolean) = enqueue {
        val camera = checkNotNull(device)
        val outputs = mutableListOf(checkNotNull(finder))
        if (withSound) outputs.add(checkNotNull(recorder).surface)
        val template = if (withSound) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
        val request = camera.createCaptureRequest(template).apply {
            outputs.forEach { addTarget(it) }
            if (autoFocus) set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
        }.build()
        session?.close()
        camera.createCaptureSession(outputs, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(next: CameraCaptureSession) {
                if (done || closed) { next.close(); return }
                session = next
                enqueue {
                    next.setRepeatingRequest(request, null, worker)
                    if (withSound) {
                        checkNotNull(recorder).start()
                        recording = true
                        worker.postDelayed({ complete(true) }, 120_000L)
                    }
                    main.post { if (!closed) onStatus(if (withSound) ClipStatus.RECORDING else ClipStatus.READY) }
                }
            }
            override fun onConfigureFailed(next: CameraCaptureSession) { next.close(); finish() }
        }, worker)
    }

    fun finish() { worker.post { complete(true) } }

    fun close() {
        closed = true
        worker.post {
            complete(false)
            thread.quitSafely()
        }
    }

    private fun enqueue(work: () -> Unit) {
        worker.post {
            if (!closed && !done) {
                try { work() } catch (e: Exception) {
                    Log.w("RecipeCamera", "无法打开或录制步骤视频", e)
                    complete(false)
                }
            }
        }
    }

    private fun complete(keep: Boolean) {
        if (done) return
        done = true
        runCatching { session?.stopRepeating() }
        val saved = recording && runCatching { recorder?.stop() }.isSuccess && keep
        runCatching { session?.close() }
        runCatching { device?.close() }
        runCatching { recorder?.release() }
        finder?.release()
        val clip = file?.takeIf { saved && it.length() > 0 }
        if (clip == null) file?.delete()
        main.post {
            if (closed) clip?.delete() else onResult(clip)
        }
    }
}
