package top.ihomy.app.nativeclient.features.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.IBinder

/**
 * 音乐后台播放前台服务(使用 Android framework API,不引入 media3):
 * - 仅负责把播放状态挂到 MediaStyle 通知与前台服务,音频播放由 [MusicPlaybackManager] 单例持有;
 * - 通知按钮 / 锁屏 / 耳机按键经 PendingIntent 或 MediaSession 回到管理器;
 * - 需要在 AndroidManifest.xml 声明本 Service(foregroundServiceType="mediaPlayback")及
 *   FOREGROUND_SERVICE / FOREGROUND_SERVICE_MEDIA_PLAYBACK 权限,见任务报告。
 * - 未声明时所有启动都 try/catch 兜底,不影响页内播放;只是没有后台前台服务通知。
 */
class MusicPlaybackService : Service() {
    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                MusicPlaybackManager.stopFromNotification()
                stopForegroundCompat()
                running = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PREV -> MusicPlaybackManager.prev()
            ACTION_TOGGLE -> MusicPlaybackManager.toggle()
            ACTION_NEXT -> MusicPlaybackManager.next()
        }

        val notification = buildNotification(this)
        if (notification == null || MusicPlaybackManager.current == null) {
            stopForegroundCompat()
            running = false
            stopSelf()
            return START_NOT_STICKY
        }
        return try {
            startForeground(NOTIFICATION_ID, notification)
            running = true
            START_NOT_STICKY
        } catch (_: Throwable) {
            // Manifest 未声明 service / 缺少 FOREGROUND_SERVICE_MEDIA_PLAYBACK 等情况
            running = false
            runCatching { stopSelf() }
            START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        running = false
        stopForegroundCompat()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            MusicText.notificationChannelName,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = MusicText.notificationChannelDescription
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun stopForegroundCompat() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    companion object {
        const val CHANNEL_ID = "ihomy_music_playback"
        const val NOTIFICATION_ID = 4106
        const val ACTION_UPDATE = "top.ihomy.app.nativeclient.music.UPDATE"
        const val ACTION_PREV = "top.ihomy.app.nativeclient.music.PREV"
        const val ACTION_TOGGLE = "top.ihomy.app.nativeclient.music.TOGGLE"
        const val ACTION_NEXT = "top.ihomy.app.nativeclient.music.NEXT"
        const val ACTION_STOP = "top.ihomy.app.nativeclient.music.STOP"

        @Volatile
        private var running = false

        /** 管理器状态变化后刷新通知;服务未启动时以 startForegroundService 拉起 */
        fun update(context: Context) {
            val app = context.applicationContext
            val intent = Intent(app, MusicPlaybackService::class.java).setAction(ACTION_UPDATE)
            runCatching {
                if (running) {
                    app.startService(intent)
                } else {
                    app.startForegroundService(intent)
                }
            }.onFailure {
                // running 状态可能偏差,再尝试一次普通 startService(已在前台时允许)
                runCatching {
                    app.startService(intent)
                }
            }
        }

        fun shutdown(context: Context) {
            val app = context.applicationContext
            running = false
            runCatching { app.stopService(Intent(app, MusicPlaybackService::class.java)) }
        }

        fun buildNotification(context: Context): Notification? {
            val track = MusicPlaybackManager.current ?: return null
            val openIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val contentIntent = openIntent?.let {
                PendingIntent.getActivity(
                    context,
                    0,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            val builder = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(track.displayTitle())
                .setContentText(track.artist.orEmpty())
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(MusicPlaybackManager.isPlaying || MusicPlaybackManager.isLoading)
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_media_rew),
                        MusicText.prevTrack,
                        actionIntent(context, ACTION_PREV, 1),
                    ).build(),
                )
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(
                            context,
                            if (MusicPlaybackManager.isPlaying) {
                                android.R.drawable.ic_media_pause
                            } else {
                                android.R.drawable.ic_media_play
                            },
                        ),
                        if (MusicPlaybackManager.isPlaying) MusicText.pauseToggle else MusicText.playToggle,
                        actionIntent(context, ACTION_TOGGLE, 2),
                    ).build(),
                )
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_media_ff),
                        MusicText.nextTrack,
                        actionIntent(context, ACTION_NEXT, 3),
                    ).build(),
                )
                .setDeleteIntent(actionIntent(context, ACTION_STOP, 4))
            if (contentIntent != null) builder.setContentIntent(contentIntent)
            val token = MusicPlaybackManager.mediaSessionToken
            if (token != null) {
                builder.setStyle(
                    Notification.MediaStyle()
                        .setMediaSession(token)
                        .setShowActionsInCompactView(0, 1, 2),
                )
            }
            return builder.build()
        }

        private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MusicPlaybackService::class.java)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
