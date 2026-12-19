package com.example.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.R

@OptIn(UnstableApi::class)
class StreamTubeAudioService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private fun updateScreenOffLocks(shouldHold: Boolean) {
        if (shouldHold) {
            if (cpuWakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                cpuWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StreamTube:AudioPlayback")
                    ?.apply { setReferenceCounted(false) }
            }
            if (cpuWakeLock?.isHeld == false) {
                runCatching { cpuWakeLock?.acquire(6 * 60 * 60 * 1000L) }
            }
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "StreamTube:AudioWifi")
                    ?.apply { setReferenceCounted(false) }
            }
            if (wifiLock?.isHeld == false) {
                runCatching { wifiLock?.acquire() }
            }
        } else {
            if (cpuWakeLock?.isHeld == true) {
                runCatching { cpuWakeLock?.release() }
            }
            if (wifiLock?.isHeld == true) {
                runCatching { wifiLock?.release() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        runCatching {
            val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.audio_notification_channel_name)
                .build()
            setMediaNotificationProvider(notificationProvider)
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(DEFAULT_AUDIO_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(20_000)
        val resolvingFactory = ResolvingDataSource.Factory(
            DefaultDataSource.Factory(this, httpFactory),
        ) { dataSpec: DataSpec ->
            val headers = StreamTubeAudioHeaderStore.lookupOrFallback(dataSpec.uri)
            if (headers != null && dataSpec.uri.scheme?.startsWith("http", ignoreCase = true) == true) {
                val hdrMap = LinkedHashMap<String, String>(dataSpec.httpRequestHeaders)
                hdrMap["User-Agent"] = headers.userAgent
                if (!headers.refererUrl.isNullOrBlank()) {
                    hdrMap["Referer"] = headers.refererUrl
                }
                if (!headers.cookiesHeader.isNullOrBlank()) {
                    hdrMap["Cookie"] = headers.cookiesHeader
                }
                dataSpec.withAdditionalHeaders(hdrMap)
            } else {
                dataSpec
            }
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(15_000, false)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(resolvingFactory)
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(12))
            )
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                updateScreenOffLocks(player.playWhenReady && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED)
                StreamTubeAudioController.onServicePlayerStateChanged(
                    playbackState = playbackState,
                    isPlaying = player.isPlaying,
                    durationMs = player.duration.coerceAtLeast(0L),
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                )
                if (playbackState == Player.STATE_ENDED) {
                    StreamTubeAudioController.onTrackEnded(applicationContext)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateScreenOffLocks(isPlaying || player.playWhenReady)
                StreamTubeAudioController.onServicePlayerStateChanged(
                    playbackState = player.playbackState,
                    isPlaying = isPlaying,
                    durationMs = player.duration.coerceAtLeast(0L),
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                updateScreenOffLocks(false)
                StreamTubeAudioController.onServicePlaybackError(
                    error.localizedMessage ?: "Audio stream playback failed."
                )
            }
        })

        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> StreamTubeAudioController.hasNextInQueue()
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> StreamTubeAudioController.hasPreviousInQueue()
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean = StreamTubeAudioController.hasNextInQueue()

            override fun hasPreviousMediaItem(): Boolean = StreamTubeAudioController.hasPreviousInQueue()

            override fun seekToNext() {
                StreamTubeAudioController.skipToNext(applicationContext)
            }

            override fun seekToNextMediaItem() {
                StreamTubeAudioController.skipToNext(applicationContext)
            }

            override fun seekToPrevious() {
                if (player.currentPosition > 4_000L) {
                    player.seekTo(0L)
                } else {
                    StreamTubeAudioController.skipToPrevious(applicationContext)
                }
            }

            override fun seekToPreviousMediaItem() {
                StreamTubeAudioController.skipToPrevious(applicationContext)
            }
        }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            1001,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_AUDIO_PLAYER, true)
                data = "streamtube://audio".toUri()
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        exoPlayer = player
        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        updateScreenOffLocks(false)
        runCatching {
            @Suppress("DEPRECATION")
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        runCatching {
            mediaSession?.run {
                runCatching { player.stop() }
                runCatching { player.release() }
                runCatching { release() }
                mediaSession = null
            }
        }
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "streamtube_audio_playback"
        const val EXTRA_OPEN_AUDIO_PLAYER = "extra_open_audio_player"
        private const val DEFAULT_AUDIO_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}
