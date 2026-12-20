package io.github.sudantha1.nexus.core.media

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import io.github.sudantha1.nexus.MainActivity
import io.github.sudantha1.nexus.R
import io.github.sudantha1.nexus.core.model.MediaSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Foreground media playback service (FOREGROUND_SERVICE_MEDIA_PLAYBACK) providing
 * clean dark MediaSession + MediaStyle system media controls with Previous, Play/Pause, Next, and Stop,
 * artwork thumbnail loading, seekbar duration/position sync, and CPU wake-lock during active audio.
 */
class MediaPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSessionCompat? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var artworkJob: Job? = null
    private var lastArtworkUrl: String = ""
    private var currentArtworkBitmap: Bitmap? = null
    private var fallbackArtworkBitmap: Bitmap? = null
    private var isInForeground = false

    private val artworkCache = object : LruCache<String, Bitmap>(4) {}

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        fallbackArtworkBitmap = buildMonochromeFallbackArtwork()

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSessionCompat(this, "NexusMediaSession").apply {
            setSessionActivity(sessionActivityIntent)
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    NexusMediaController.dispatchCommand(MediaCommand.Play)
                }

                override fun onPause() {
                    NexusMediaController.dispatchCommand(MediaCommand.Pause)
                }

                override fun onSkipToPrevious() {
                    NexusMediaController.dispatchCommand(MediaCommand.Previous)
                }

                override fun onSkipToNext() {
                    NexusMediaController.dispatchCommand(MediaCommand.Next)
                }

                override fun onStop() {
                    NexusMediaController.dispatchCommand(MediaCommand.Stop)
                    shutdownForegroundService()
                }

                override fun onSeekTo(pos: Long) {
                    NexusMediaController.dispatchCommand(MediaCommand.SeekTo(pos))
                }
            })
            isActive = true
        }

        serviceScope.launch {
            NexusMediaController.state.collectLatest { mediaState ->
                if (!mediaState.hasMedia && isInForeground) {
                    shutdownForegroundService()
                } else if (mediaState.hasMedia) {
                    updateWakeLock(mediaState.isPlaying)
                    refreshSessionAndNotification(mediaState)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MediaButtonReceiver.handleIntent(mediaSession, intent)
        when (intent?.action) {
            ACTION_PREVIOUS -> NexusMediaController.dispatchCommand(MediaCommand.Previous)
            ACTION_PLAY_PAUSE -> NexusMediaController.dispatchCommand(MediaCommand.TogglePlayPause)
            ACTION_NEXT -> NexusMediaController.dispatchCommand(MediaCommand.Next)
            ACTION_STOP -> {
                NexusMediaController.dispatchCommand(MediaCommand.Stop)
                shutdownForegroundService()
                return START_NOT_STICKY
            }
            else -> {
                val state = NexusMediaController.state.value
                refreshSessionAndNotification(state)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        NexusMediaController.dispatchCommand(MediaCommand.Stop)
        shutdownForegroundService()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releaseWakeLock()
        mediaSession?.run {
            isActive = false
            release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun refreshSessionAndNotification(state: MediaSessionState) {
        val session = mediaSession ?: return

        if (state.artworkUrl.isNotBlank() && state.artworkUrl != lastArtworkUrl) {
            lastArtworkUrl = state.artworkUrl
            val cached = artworkCache.get(state.artworkUrl)
            if (cached != null) {
                currentArtworkBitmap = cached
            } else {
                loadArtworkAsync(state.artworkUrl)
            }
        } else if (state.artworkUrl.isBlank()) {
            lastArtworkUrl = ""
            currentArtworkBitmap = null
        }

        val art = currentArtworkBitmap ?: fallbackArtworkBitmap
        val displayTitle = state.title.ifBlank { "Web Media" }
        val displayHostOrArtist = buildSubtitle(state.artist, state.pageHost)

        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, displayTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, displayHostOrArtist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, state.pageHost.ifBlank { "Nexus" })
            .putLong(
                MediaMetadataCompat.METADATA_KEY_DURATION,
                if (state.durationMs > 0L) state.durationMs else -1L,
            )

        if (art != null) {
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, art)
        }
        session.setMetadata(metadataBuilder.build())

        val playbackActions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_SEEK_TO

        val pbState = PlaybackStateCompat.Builder()
            .setActions(playbackActions)
            .setState(
                if (state.isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                state.positionMs,
                if (state.isPlaying) 1.0f else 0.0f,
            )
            .build()
        session.setPlaybackState(pbState)

        val notification = buildMediaNotification(session, state, displayTitle, displayHostOrArtist, art)

        if (!isInForeground) {
            runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    } else {
                        0
                    },
                )
                isInForeground = true
            }
        } else if (canPostNotifications()) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildMediaNotification(
        session: MediaSessionCompat,
        state: MediaSessionState,
        displayTitle: String,
        displaySubtitle: String,
        artwork: Bitmap?,
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevAction = NotificationCompat.Action.Builder(
            R.drawable.ic_media_previous,
            getString(R.string.action_previous),
            serviceActionPendingIntent(ACTION_PREVIOUS, 11),
        ).build()

        val playPauseAction = NotificationCompat.Action.Builder(
            if (state.isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play,
            getString(if (state.isPlaying) R.string.action_pause else R.string.action_play),
            serviceActionPendingIntent(ACTION_PLAY_PAUSE, 12),
        ).build()

        val nextAction = NotificationCompat.Action.Builder(
            R.drawable.ic_media_next,
            getString(R.string.action_next),
            serviceActionPendingIntent(ACTION_NEXT, 13),
        ).build()

        val stopAction = NotificationCompat.Action.Builder(
            R.drawable.ic_media_stop,
            getString(R.string.action_stop),
            serviceActionPendingIntent(ACTION_STOP, 14),
        ).build()

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_media_notification)
            .setContentTitle(displayTitle)
            .setContentText(displaySubtitle)
            .setSubText(state.pageHost.ifBlank { getString(R.string.app_name) })
            .setLargeIcon(artwork)
            .setContentIntent(openAppIntent)
            .setDeleteIntent(serviceActionPendingIntent(ACTION_STOP, 15))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColor(0xFF111419.toInt())
            .setColorized(true)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(
                MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MediaPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun loadArtworkAsync(url: String) {
        if (!url.startsWith("https://", ignoreCase = true) &&
            !url.startsWith("http://", ignoreCase = true)
        ) {
            return
        }
        artworkJob?.cancel()
        artworkJob = serviceScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5_000
                        readTimeout = 5_000
                        setRequestProperty("User-Agent", "NexusBrowser/1.0")
                    }
                    try {
                        if (conn.responseCode !in 200..299) return@runCatching null
                        val bytes = conn.inputStream.use { it.readBytes() }
                        if (bytes.size > 3 * 1024 * 1024) return@runCatching null
                        decodeDownsampledBitmap(bytes, 256)
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
            }
            if (bmp != null && lastArtworkUrl == url) {
                artworkCache.put(url, bmp)
                currentArtworkBitmap = bmp
                refreshSessionAndNotification(NexusMediaController.state.value)
            }
        }
    }

    private fun decodeDownsampledBitmap(bytes: ByteArray, maxDimPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDimPx * 2 || bounds.outHeight / sample > maxDimPx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun buildMonochromeFallbackArtwork(): Bitmap {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14181F.toInt() }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33F1F3F5
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(RectF(36f, 36f, 156f, 156f), 22f, 22f, borderPaint)

        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE9ECEF.toInt()
            style = Paint.Style.FILL
        }
        val path = android.graphics.Path().apply {
            moveTo(78f, 66f)
            lineTo(126f, 96f)
            lineTo(78f, 126f)
            close()
        }
        canvas.drawPath(path, glyphPaint)
        return bmp
    }

    private fun buildSubtitle(artist: String, host: String): String {
        val cleanArtist = artist.trim()
        val cleanHost = host.trim().removePrefix("www.")
        return when {
            cleanArtist.isNotEmpty() && cleanHost.isNotEmpty() &&
                !cleanArtist.equals(cleanHost, ignoreCase = true) -> "$cleanArtist • $cleanHost"
            cleanArtist.isNotEmpty() -> cleanArtist
            cleanHost.isNotEmpty() -> cleanHost
            else -> "Nexus Background Media"
        }
    }

    private fun updateWakeLock(isPlaying: Boolean) {
        if (isPlaying) {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Nexus:MediaPlaybackWakeLock",
                )?.apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                // Bounded 4-hour timeout prevents stuck wake locks if a renderer hangs
                wakeLock?.acquire(4 * 60 * 60 * 1000L)
            }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun shutdownForegroundService() {
        releaseWakeLock()
        isInForeground = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "nexus_media_playback"
        private const val NOTIFICATION_ID = 4101

        const val ACTION_PREVIOUS = "io.github.sudantha1.nexus.media.PREVIOUS"
        const val ACTION_PLAY_PAUSE = "io.github.sudantha1.nexus.media.PLAY_PAUSE"
        const val ACTION_NEXT = "io.github.sudantha1.nexus.media.NEXT"
        const val ACTION_STOP = "io.github.sudantha1.nexus.media.STOP"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.media_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = context.getString(R.string.media_channel_desc)
                        setShowBadge(false)
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun startOrUpdate(context: Context) {
            runCatching {
                val intent = Intent(context, MediaPlaybackService::class.java)
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopService(context: Context) {
            runCatching {
                context.stopService(Intent(context, MediaPlaybackService::class.java))
            }
        }
    }
}
