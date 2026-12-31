package com.scarletia.feiyuefanlu.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliNavigationPolicy
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvPlayer
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliWebCookies
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeCoverData
import com.scarletia.feiyuefanlu.ui.theme.LocalFeiyueColors
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLoadStatus
import com.scarletia.feiyuefanlu.usagelog.UsageLogger

/** Default landscape cover aspect ratio (16:9). */
const val DEFAULT_COVER_ASPECT_RATIO = 16f / 9f

fun AnimeItem.toLandscapeCoverData(): LandscapeCoverData = LandscapeCoverData(
    id = id,
    title = displayTitle,
    bangumiId = bangumiId.takeIf { it > 0 },
    anilistId = anilistId,
    malId = malId,
    coverUrl = coverUrl.takeIf { it.isNotBlank() },
    coverLargeUrl = coverLargeUrl?.takeIf { it.isNotBlank() },
    coverColor = coverColor?.takeIf { it.isNotBlank() },
    trailerThumbnailUrl = trailer.thumbnailUrl?.takeIf { it.isNotBlank() },
    youtubeId = trailer.youtubeId?.takeIf { it.isNotBlank() },
    externalLinks = externalLinks.map { it.url },
    bilibiliEpisodeId = trailer.bilibiliEpisodeId,
    bilibiliBvid = trailer.bilibiliBvid,
)

fun WatchRecord.toLandscapeCoverData(): LandscapeCoverData = LandscapeCoverData(
    id = animeId,
    title = title,
    bangumiId = animeId.removePrefix("bgm:").toIntOrNull(),
    coverUrl = coverUrl.takeIf { it.isNotBlank() },
)

@Composable
fun AnimeCover(
    coverUrl: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    aspectRatio: Float = DEFAULT_COVER_ASPECT_RATIO,
    cornerRadiusDp: Int = 12,
    animeId: String? = null,
) {
    val colors = LocalFeiyueColors.current
    var startMs by remember(coverUrl) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    AsyncImage(
        model = coverUrl,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        onLoading = { startMs = SystemClock.elapsedRealtime() },
        onSuccess = {
            UsageLogger.logCoverLoad(
                url = coverUrl,
                durationMs = SystemClock.elapsedRealtime() - startMs,
                status = UsageLoadStatus.SUCCESS,
                animeId = animeId,
            )
        },
        onError = { err ->
            UsageLogger.logCoverLoad(
                url = coverUrl,
                durationMs = SystemClock.elapsedRealtime() - startMs,
                status = UsageLoadStatus.FAILURE,
                animeId = animeId,
                error = err.result.throwable,
            )
        },
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(cornerRadiusDp.dp))
            .background(colors.surfaceElevated),
    )
}

@Composable
fun FeiyuePillButton(
    text: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFeiyueColors.current
    val bg = if (primary) colors.accent else colors.surfaceElevated
    val fg = if (primary) Color.White else colors.textPrimary
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .border(
                width = 1.dp,
                color = if (primary) Color.Transparent else colors.cardBorder,
                shape = RoundedCornerShape(999.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun StatusBadge(
    status: WatchStatus,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFeiyueColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.accent.copy(alpha = 0.88f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = status.zh,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFeiyueColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
    ) {
        Text(title, color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = colors.textSecondary, fontSize = 13.sp)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BilibiliWebPlayer(
    bvid: String?,
    episodeId: Int?,
    modifier: Modifier = Modifier,
    title: String? = null,
    onError: () -> Unit = {},
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val videoId = remember(bvid, episodeId) {
        bvid?.takeIf { it.isNotBlank() } ?: episodeId?.let { "ep$it" } ?: "unknown"
    }

    DisposableEffect(lifecycleOwner, videoId) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    UsageLogger.logBilibiliPvPlayback(videoId, BilibiliPvPlaybackEvent.PAUSE, title = title)
                    webViewRef?.onPause()
                    webViewRef?.evaluateJavascript("document.querySelector('video')?.pause();", null)
                }
                Lifecycle.Event.ON_RESUME -> {
                    UsageLogger.logBilibiliPvPlayback(videoId, BilibiliPvPlaybackEvent.RESUME, title = title)
                    webViewRef?.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    val queryParam = remember(bvid, episodeId) {
        if (episodeId != null && episodeId > 0) {
            "episodeId=$episodeId"
        } else if (!bvid.isNullOrBlank()) {
            val cleaned = bvid.trim().filter { it.isLetterOrDigit() }
            val normalized = if (cleaned.startsWith("BV", ignoreCase = true)) {
                "BV" + cleaned.drop(2)
            } else {
                cleaned
            }
            "bvid=$normalized"
        } else {
            ""
        }
    }

    var cookieReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        BilibiliWebCookies.ensureBuvid3()
        cookieReady = true
    }

    if (!cookieReady) {
        Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = LocalFeiyueColors.current.accent)
        }
        return
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.userAgentString =
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.setSupportMultipleWindows(false)
                settings.javaScriptCanOpenWindowsAutomatically = false
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            UsageLogger.logBilibiliPvPlayback(
                                videoId = videoId,
                                event = BilibiliPvPlaybackEvent.ERROR,
                                title = title,
                            )
                            onError()
                        }
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        return BilibiliNavigationPolicy.shouldBlock(request?.url?.toString())
                    }

                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        return BilibiliNavigationPolicy.shouldBlock(url)
                    }
                }
                val embedUrl = "https://www.bilibili.com/blackboard/webplayer/mbplayer.html?$queryParam&page=1&high_quality=1&danmaku=0&autoplay=1&as_wide=1"
                loadUrl(embedUrl, mapOf("Referer" to "https://www.bilibili.com/"))
                webViewRef = this
            }
        },
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeWebPlayer(
    embedUrl: String,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = WebViewClient()
                loadUrl(embedUrl)
            }
        },
    )
}

fun openExternalUrl(context: Context, primaryUrl: String?, fallbackUrl: String? = null) {
    val candidates = listOfNotNull(primaryUrl, fallbackUrl).filter { it.isNotBlank() }
    for (url in candidates) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
}
