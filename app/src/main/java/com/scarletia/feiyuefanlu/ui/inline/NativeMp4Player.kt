package com.scarletia.feiyuefanlu.ui.inline

import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliHtml5PlayUrl
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.delay

@Composable
fun NativeMp4Player(
    url: String,
    videoKey: String,
    title: String?,
    isMuted: Boolean,
    onReady: () -> Unit,
    onFailure: (String) -> Unit,
    onToggleMute: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var prepared by remember(url) { mutableStateOf(false) }
    var playing by remember(url) { mutableStateOf(true) }
    var position by remember(url) { mutableIntStateOf(0) }
    var duration by remember(url) { mutableIntStateOf(0) }
    var failed by remember(url) { mutableStateOf(false) }
    val holder = remember(url) { NativePlayerHolder() }

    DisposableEffect(url) {
        onDispose { holder.release() }
    }

    LaunchedEffect(isMuted, prepared) {
        holder.player?.setVolume(if (isMuted) 0f else 1f, if (isMuted) 0f else 1f)
    }

    LaunchedEffect(prepared, playing) {
        while (prepared && playing) {
            holder.player?.let {
                position = it.currentPosition
                duration = it.duration.coerceAtLeast(0)
            }
            delay(400)
        }
    }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    holder.textureView = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            holder.start(ctx, url, Surface(surface), isMuted, {
                                prepared = true
                                playing = true
                                duration = holder.player?.duration ?: 0
                                UsageLogger.logBilibiliPvPlayback(videoKey, BilibiliPvPlaybackEvent.PLAY, title)
                                onReady()
                            }, { reason ->
                                if (!failed) {
                                    failed = true
                                    UsageLogger.logBilibiliPvPlayback(
                                        videoKey,
                                        BilibiliPvPlaybackEvent.ERROR,
                                        title,
                                        error = IllegalStateException(reason),
                                    )
                                    onFailure(reason)
                                }
                            })
                        }

                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            holder.player?.pause()
                            return true
                        }
                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            },
        )
        if (!prepared && !failed) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(8.dp),
        ) {
            Slider(
                value = if (duration > 0) position / duration.toFloat() else 0f,
                onValueChange = { fraction ->
                    val target = (fraction * duration).toInt()
                    holder.player?.seekTo(target)
                    position = target
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (playing) "暂停" else "播放",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        val player = holder.player ?: return@clickable
                        if (player.isPlaying) {
                            player.pause()
                            playing = false
                            UsageLogger.logBilibiliPvPlayback(videoKey, BilibiliPvPlaybackEvent.PAUSE, title, player.currentPosition.toLong())
                        } else {
                            player.start()
                            playing = true
                            UsageLogger.logBilibiliPvPlayback(videoKey, BilibiliPvPlaybackEvent.RESUME, title, player.currentPosition.toLong())
                        }
                    },
                )
                Text(
                    formatMs(position) + " / " + formatMs(duration),
                    color = Color.White,
                    fontSize = 11.sp,
                )
                Text(
                    if (isMuted) "取消静音" else "静音",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onToggleMute),
                )
                Text(
                    "全屏",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onToggleFullscreen),
                )
            }
        }
    }
}

private class NativePlayerHolder {
    var textureView: TextureView? = null
    var player: MediaPlayer? = null
    private var surface: Surface? = null

    fun start(
        context: android.content.Context,
        url: String,
        surface: Surface,
        muted: Boolean,
        onReady: () -> Unit,
        onFailure: (String) -> Unit,
    ) {
        releasePlayer()
        this.surface = surface
        val media = MediaPlayer()
        player = media
        try {
            media.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            media.setSurface(surface)
            media.setDataSource(
                context,
                Uri.parse(url),
                mapOf(
                    "User-Agent" to BilibiliHtml5PlayUrl.USER_AGENT,
                    "Referer" to BilibiliHtml5PlayUrl.REFERER,
                ),
            )
            media.setOnPreparedListener {
                it.setVolume(if (muted) 0f else 1f, if (muted) 0f else 1f)
                it.start()
                onReady()
            }
            media.setOnErrorListener { _, what, extra ->
                onFailure("原生播放失败 $what/$extra")
                true
            }
            media.setOnCompletionListener {
                UsageLogger.logBilibiliPvPlayback(
                    videoId = url.take(24),
                    event = BilibiliPvPlaybackEvent.COMPLETE,
                )
            }
            media.prepareAsync()
        } catch (e: Exception) {
            onFailure(e.message ?: "原生播放启动失败")
        }
    }

    fun release() {
        releasePlayer()
        surface?.release()
        surface = null
        textureView = null
    }

    private fun releasePlayer() {
        player?.runCatching {
            stop()
            reset()
            release()
        }
        player = null
    }
}

private fun formatMs(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
