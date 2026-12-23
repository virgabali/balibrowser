package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.PlayerView
import com.example.engine.GeckoFetchInterceptor
import okhttp3.OkHttpClient

/** Pemutar ExoPlayer (HLS, DASH, file lokal). DRM sengaja tidak dikonfigurasi. */
@OptIn(UnstableApi::class)
class ExoVideoView(context: Context) : FrameLayout(context) {
    var onReady: () -> Unit = {}
    var onBuffering: (Boolean) -> Unit = {}
    var onEnd: () -> Unit = {}
    var onError: (String) -> Unit = {}

    // Permintaan jaringan lewat Gecko agar cookie login ikut terkirim
    private val http = OkHttpClient.Builder().addInterceptor(GeckoFetchInterceptor).build()
    private val player = ExoPlayer.Builder(context)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(context, OkHttpDataSource.Factory(http)),
                DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
            )
        )
        .build()
    private var released = false

    init {
        addView(PlayerView(context).also {
            it.useController = false
            it.player = player
        })
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                onBuffering(state == Player.STATE_BUFFERING)
                if (state == Player.STATE_READY) onReady()
                if (state == Player.STATE_ENDED) onEnd()
            }

            override fun onPlayerError(error: PlaybackException) = onError(error.errorCodeName)
        })
    }

    val duration: Int get() = if (released) 0 else player.duration.coerceAtLeast(0L).toInt()
    val currentPosition: Int get() = if (released) 0 else player.currentPosition.toInt()
    val isPlaying: Boolean get() = !released && player.playWhenReady && player.playbackState != Player.STATE_ENDED

    var isLooping: Boolean = false
        set(value) {
            field = value
            if (!released) player.repeatMode = if (value) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        }

    fun setVideoURI(uri: Uri) {
        if (released) return
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.playWhenReady = true
    }

    fun start() {
        if (released) return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    fun pause() { if (!released) player.pause() }
    fun seekTo(ms: Int) { if (!released) player.seekTo(ms.toLong()) }
    fun setVolume(volume: Float) { if (!released) player.volume = volume }
    fun setSpeed(speed: Float) { if (!released) player.setPlaybackSpeed(speed) }

    fun stopPlayback() { if (!released) player.stop() }

    fun release() {
        if (released) return
        released = true
        player.release()
    }
}
