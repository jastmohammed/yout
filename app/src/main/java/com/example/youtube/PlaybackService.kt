package com.example.youtube

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object PlaybackBus {
    @Volatile
    var onCommand: ((String) -> Unit)? = null

    fun dispatch(cmd: String) {
        onCommand?.invoke(cmd)
    }
}

class PlaybackService : Service() {

    companion object {
        const val CHANNEL_ID = "yt_clean_media"
        const val NOTIF_ID = 1001

        const val ACTION_UPDATE = "com.example.youtube.ACTION_UPDATE"
        const val ACTION_TOGGLE = "com.example.youtube.ACTION_TOGGLE"
        const val ACTION_REW = "com.example.youtube.ACTION_REW"
        const val ACTION_FF = "com.example.youtube.ACTION_FF"
        const val ACTION_STOP = "com.example.youtube.ACTION_STOP"

        const val EXTRA_VIDEO_ID = "video_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_PLAYING = "playing"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_DURATION_MS = "duration_ms"
        const val EXTRA_SPEED = "speed"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSession: MediaSession? = null

    private var currentVideoId = ""
    private var currentTitle = "YouTube"
    private var currentArtist = "Background playback"
    private var isPlaying = true
    private var currentPositionMs = 0L
    private var currentDurationMs = 0L
    private var currentSpeed = 1.0f
    private var lastPositionUpdateElapsed = 0L

    private var currentArtVideoId = ""
    private var currentArtBitmap: Bitmap? = null
    private var isForegroundStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        initMediaSession()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun estimatedPositionMs(): Long {
        if (!isPlaying || lastPositionUpdateElapsed <= 0L) return currentPositionMs
        val delta = ((SystemClock.elapsedRealtime() - lastPositionUpdateElapsed) * currentSpeed).toLong()
        val est = (currentPositionMs + delta).coerceAtLeast(0L)
        return if (currentDurationMs > 0L) est.coerceAtMost(currentDurationMs) else est
    }

    private fun initMediaSession() {
        mediaSession = MediaSession(this, "YouTubeCleanSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    currentPositionMs = estimatedPositionMs()
                    isPlaying = true
                    lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                    PlaybackBus.dispatch("play")
                    updateMediaSessionAndNotification()
                }

                override fun onPause() {
                    currentPositionMs = estimatedPositionMs()
                    isPlaying = false
                    lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                    PlaybackBus.dispatch("pause")
                    updateMediaSessionAndNotification()
                }

                override fun onRewind() {
                    val target = (estimatedPositionMs() - 10_000L).coerceAtLeast(0L)
                    currentPositionMs = target
                    lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                    PlaybackBus.dispatch("rew")
                    updateMediaSessionAndNotification()
                }

                override fun onFastForward() {
                    val raw = estimatedPositionMs() + 10_000L
                    currentPositionMs = if (currentDurationMs > 0L) raw.coerceAtMost(currentDurationMs) else raw
                    lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                    PlaybackBus.dispatch("ff")
                    updateMediaSessionAndNotification()
                }

                override fun onSkipToNext() = onFastForward()
                override fun onSkipToPrevious() = onRewind()

                override fun onSeekTo(pos: Long) {
                    val clamped = pos.coerceAtLeast(0L).let {
                        if (currentDurationMs > 0L) it.coerceAtMost(currentDurationMs) else it
                    }
                    currentPositionMs = clamped
                    lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                    PlaybackBus.dispatch("seek:$clamped")
                    updateMediaSessionAndNotification()
                }

                override fun onStop() {
                    PlaybackBus.dispatch("pause")
                    stopSelf()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> {
                currentPositionMs = estimatedPositionMs()
                isPlaying = !isPlaying
                lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                PlaybackBus.dispatch(if (isPlaying) "play" else "pause")
                updateMediaSessionAndNotification()
            }
            ACTION_REW -> {
                currentPositionMs = (estimatedPositionMs() - 10_000L).coerceAtLeast(0L)
                lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                PlaybackBus.dispatch("rew")
                updateMediaSessionAndNotification()
            }
            ACTION_FF -> {
                val raw = estimatedPositionMs() + 10_000L
                currentPositionMs = if (currentDurationMs > 0L) raw.coerceAtMost(currentDurationMs) else raw
                lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                PlaybackBus.dispatch("ff")
                updateMediaSessionAndNotification()
            }
            ACTION_STOP -> {
                PlaybackBus.dispatch("pause")
                stopForeground(STOP_FOREGROUND_REMOVE)
                isForegroundStarted = false
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val newVid = intent?.getStringExtra(EXTRA_VIDEO_ID).orEmpty()
                if (newVid.isNotBlank() && newVid != currentVideoId) {
                    currentVideoId = newVid
                    fetchThumbnailAsync(newVid)
                }
                intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }?.let { currentTitle = it }
                intent?.getStringExtra(EXTRA_ARTIST)?.takeIf { it.isNotBlank() }?.let { currentArtist = it }
                if (intent?.hasExtra(EXTRA_PLAYING) == true) {
                    isPlaying = intent.getBooleanExtra(EXTRA_PLAYING, true)
                }
                if (intent?.hasExtra(EXTRA_POSITION_MS) == true) {
                    currentPositionMs = intent.getLongExtra(EXTRA_POSITION_MS, currentPositionMs).coerceAtLeast(0L)
                    lastPositionUpdateElapsed = SystemClock.elapsedRealtime()
                }
                if (intent?.hasExtra(EXTRA_DURATION_MS) == true) {
                    val d = intent.getLongExtra(EXTRA_DURATION_MS, 0L)
                    if (d >= 0L) currentDurationMs = d
                }
                if (intent?.hasExtra(EXTRA_SPEED) == true) {
                    val spd = intent.getFloatExtra(EXTRA_SPEED, 1.0f)
                    if (spd > 0f) currentSpeed = spd
                }
                updateMediaSessionAndNotification()
            }
        }
        return START_NOT_STICKY
    }

    private fun fetchThumbnailAsync(videoId: String) {
        if (videoId == currentArtVideoId && currentArtBitmap != null) return
        thread {
            val bmp = try {
                val conn = (URL("https://i.ytimg.com/vi/$videoId/mqdefault.jpg").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { BitmapFactory.decodeStream(it) }
                } else null
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) {
                mainHandler.post {
                    if (videoId == currentVideoId && mediaSession != null) {
                        val oldBmp = currentArtBitmap
                        currentArtVideoId = videoId
                        currentArtBitmap = bmp
                        if (oldBmp != null && oldBmp != bmp && !oldBmp.isRecycled) oldBmp.recycle()
                        updateMediaSessionAndNotification()
                    }
                }
            }
        }
    }

    private fun actionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, PlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this, reqCode, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun updateMediaSessionAndNotification() {
        val session = mediaSession ?: return

        val stateCode = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val updateTime = if (lastPositionUpdateElapsed > 0L) lastPositionUpdateElapsed else SystemClock.elapsedRealtime()
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(stateCode, currentPositionMs, if (isPlaying) currentSpeed else 0f, updateTime)
                .build()
        )

        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, currentArtist)

        if (currentDurationMs > 0L) {
            metaBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, currentDurationMs)
        }
        if (currentArtBitmap != null && currentArtVideoId == currentVideoId) {
            metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, currentArtBitmap)
        }
        session.setMetadata(metaBuilder.build())

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val rewAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_rew),
            "-10s",
            actionPendingIntent(ACTION_REW, 1)
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            ),
            if (isPlaying) "Pause" else "Play",
            actionPendingIntent(ACTION_TOGGLE, 2)
        ).build()

        val ffAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_ff),
            "+10s",
            actionPendingIntent(ACTION_FF, 3)
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Close",
            actionPendingIntent(ACTION_STOP, 4)
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setContentTitle(currentTitle)
            .setContentText(currentArtist)
            .setSmallIcon(if (isPlaying) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause)
            .setContentIntent(contentPi)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .addAction(rewAction)
            .addAction(playPauseAction)
            .addAction(ffAction)
            .addAction(stopAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )

        if (currentArtBitmap != null && currentArtVideoId == currentVideoId) {
            builder.setLargeIcon(currentArtBitmap)
        }

        val notification = builder.build()

        if (!isForegroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            isForegroundStarted = true
        } else {
            getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        isForegroundStarted = false
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}