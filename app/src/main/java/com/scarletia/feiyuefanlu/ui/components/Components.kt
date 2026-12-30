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
import com.scarletia.feiyuefanlu.ui.viewmodel.NameSearchPvUiState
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

private enum class ActiveTrailerSource {
    BILIBILI_DIRECT,
    BILIBILI_NAME_SEARCH,
    YOUTUBE,
}

private fun formatDurationSec(seconds: Int): String {
    if (seconds <= 0) return ""
    val m = seconds / 60
    val s = seconds % 60
    return String.format("%d:%02d", m, s)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailerPlayerSheet(
    item: AnimeItem,
    isResolvingBilibili: Boolean,
    nameSearchPvState: NameSearchPvUiState = NameSearchPvUiState.Idle,
    onSearchBilibiliPvByName: (forceRefresh: Boolean) -> Unit = {},
    onSelectNameSearchCandidate: (Int) -> Unit = {},
    onDismiss: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onWant: () -> Unit,
    onWatching: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalFeiyueColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var bilibiliFailed by remember(item.id, item.trailer.bilibiliBvid, item.trailer.bilibiliEpisodeId) {
        mutableStateOf(false)
    }
    var activeSource by remember(item.id) {
        mutableStateOf(
            when {
                item.trailer.hasBilibiliVideo -> ActiveTrailerSource.BILIBILI_DIRECT
                item.trailer.hasYoutube -> ActiveTrailerSource.YOUTUBE
                else -> ActiveTrailerSource.BILIBILI_DIRECT
            }
        )
    }
    var autoFallbackDone by remember(item.id) { mutableStateOf(false) }

    // 当默认「哔哩哔哩预告」解析完成后仍无直链时，自动兜底切换到「B 站按名搜 PV」
    LaunchedEffect(item.id, isResolvingBilibili, item.trailer.hasBilibiliVideo) {
        if (!autoFallbackDone &&
            activeSource == ActiveTrailerSource.BILIBILI_DIRECT &&
            !isResolvingBilibili &&
            !item.trailer.hasBilibiliVideo
        ) {
            autoFallbackDone = true
            activeSource = ActiveTrailerSource.BILIBILI_NAME_SEARCH
            if (nameSearchPvState is NameSearchPvUiState.Idle) {
                onSearchBilibiliPvByName(false)
            }
        }
    }

    // 手动切到「B 站按名搜 PV」时若尚未检索则自动发起搜索
    LaunchedEffect(item.id, activeSource) {
        if (activeSource == ActiveTrailerSource.BILIBILI_NAME_SEARCH &&
            nameSearchPvState is NameSearchPvUiState.Idle
        ) {
            onSearchBilibiliPvByName(false)
        }
    }

    val selectedNameCandidate = (nameSearchPvState as? NameSearchPvUiState.Ready)?.selected
    val bilibiliSearchFallbackUrl = remember(item.displayTitle) {
        "https://search.bilibili.com/all?keyword=" + Uri.encode("${item.displayTitle} PV")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = item.displayTitle,
                color = colors.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FeiyuePillButton(
                    text = "哔哩哔哩预告",
                    primary = activeSource == ActiveTrailerSource.BILIBILI_DIRECT,
                    onClick = {
                        bilibiliFailed = false
                        activeSource = ActiveTrailerSource.BILIBILI_DIRECT
                    },
                )
                FeiyuePillButton(
                    text = "B 站按名搜 PV",
                    primary = activeSource == ActiveTrailerSource.BILIBILI_NAME_SEARCH,
                    onClick = {
                        activeSource = ActiveTrailerSource.BILIBILI_NAME_SEARCH
                        if (nameSearchPvState is NameSearchPvUiState.Idle) {
                            onSearchBilibiliPvByName(false)
                        }
                    },
                )
                if (item.trailer.hasYoutube) {
                    FeiyuePillButton(
                        text = "YouTube 预告",
                        primary = activeSource == ActiveTrailerSource.YOUTUBE,
                        onClick = { activeSource = ActiveTrailerSource.YOUTUBE },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black),
            ) {
                when (activeSource) {
                    ActiveTrailerSource.YOUTUBE -> {
                        val embed = item.trailer.embedUrl
                        if (!embed.isNullOrBlank()) {
                            key(item.id, embed) {
                                YouTubeWebPlayer(
                                    embedUrl = embed,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else {
                            Text("暂时没有可内嵌的 YouTube 预告。", color = Color.White, fontSize = 13.sp)
                        }
                    }

                    ActiveTrailerSource.BILIBILI_NAME_SEARCH -> {
                        when (val st = nameSearchPvState) {
                            is NameSearchPvUiState.Idle,
                            is NameSearchPvUiState.Loading -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = colors.accent)
                                    Spacer(Modifier.height(8.dp))
                                    Text("正在按动画名搜索 B 站 PV…", color = Color.White, fontSize = 12.sp)
                                }
                            }

                            is NameSearchPvUiState.Ready -> {
                                val candidate = st.selected
                                if (candidate != null) {
                                    key(item.id, candidate.bvid) {
                                        BilibiliPvPlayer(
                                            bvid = candidate.bvid,
                                            embedUrl = candidate.embedUrl,
                                            title = candidate.title,
                                            autoplay = true,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                } else {
                                    Text("暂时没找到合适的 B 站 PV。", color = Color.White, fontSize = 13.sp)
                                }
                            }

                            is NameSearchPvUiState.NotFound -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                ) {
                                    Text(
                                        text = "暂时没找到《${st.queryTitle}》合适的 PV，去哔哩哔哩看看吧",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FeiyuePillButton(
                                            text = "重新搜索",
                                            primary = true,
                                            onClick = { onSearchBilibiliPvByName(true) },
                                        )
                                        FeiyuePillButton(
                                            text = "去 B 站搜索",
                                            onClick = {
                                                UsageLogger.logBilibiliPvPlayback(
                                                    videoId = item.id,
                                                    event = BilibiliPvPlaybackEvent.OPEN_EXTERNAL,
                                                    title = item.displayTitle,
                                                )
                                                openExternalUrl(context, bilibiliSearchFallbackUrl)
                                            },
                                        )
                                    }
                                }
                            }

                            is NameSearchPvUiState.Failed -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                ) {
                                    Text(st.message, color = Color.White, fontSize = 13.sp)
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FeiyuePillButton(
                                            text = "重试",
                                            primary = true,
                                            onClick = { onSearchBilibiliPvByName(true) },
                                        )
                                        FeiyuePillButton(
                                            text = "去 B 站搜索",
                                            onClick = {
                                                UsageLogger.logBilibiliPvPlayback(
                                                    videoId = item.id,
                                                    event = BilibiliPvPlaybackEvent.OPEN_EXTERNAL,
                                                    title = item.displayTitle,
                                                )
                                                openExternalUrl(context, bilibiliSearchFallbackUrl)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ActiveTrailerSource.BILIBILI_DIRECT -> {
                        if (item.trailer.hasBilibiliVideo && !bilibiliFailed) {
                            key(item.id, item.trailer.bilibiliBvid, item.trailer.bilibiliEpisodeId) {
                                BilibiliWebPlayer(
                                    bvid = item.trailer.bilibiliBvid,
                                    episodeId = item.trailer.bilibiliEpisodeId,
                                    title = item.displayTitle,
                                    modifier = Modifier.fillMaxSize(),
                                    onError = { bilibiliFailed = true },
                                )
                            }
                        } else if (isResolvingBilibili) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = colors.accent)
                                Spacer(Modifier.height(8.dp))
                                Text("正在直连哔哩哔哩查找可播放预告。", color = Color.White, fontSize = 12.sp)
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Text("暂时没有可内嵌的哔哩哔哩直链预告。", color = Color.White, fontSize = 13.sp)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FeiyuePillButton(
                                        text = "改用 B 站按名搜 PV",
                                        primary = true,
                                        onClick = {
                                            activeSource = ActiveTrailerSource.BILIBILI_NAME_SEARCH
                                            if (nameSearchPvState is NameSearchPvUiState.Idle) {
                                                onSearchBilibiliPvByName(false)
                                            }
                                        },
                                    )
                                    FeiyuePillButton(
                                        text = "在哔哩哔哩打开",
                                        onClick = {
                                            UsageLogger.logBilibiliPvPlayback(
                                                videoId = item.trailer.bilibiliBvid ?: item.id,
                                                event = BilibiliPvPlaybackEvent.OPEN_EXTERNAL,
                                                title = item.displayTitle,
                                            )
                                            openExternalUrl(context, item.trailer.bilibiliAppUrl, item.trailer.bilibiliWebUrl)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 按名搜 PV 命中后，展示视频标题、UP 主/时长及候选切换条
            if (activeSource == ActiveTrailerSource.BILIBILI_NAME_SEARCH && nameSearchPvState is NameSearchPvUiState.Ready) {
                val selected = nameSearchPvState.selected
                if (selected != null) {
                    Spacer(Modifier.height(8.dp))
                    val dur = formatDurationSec(selected.durationSeconds)
                    val meta = listOfNotNull(
                        selected.author.takeIf { it.isNotBlank() },
                        dur.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    Text(
                        text = if (meta.isNotBlank()) "${selected.title}（$meta）" else selected.title,
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (nameSearchPvState.candidates.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        nameSearchPvState.candidates.take(5).forEachIndexed { idx, _ ->
                            FeiyuePillButton(
                                text = "候选 PV ${idx + 1}",
                                primary = idx == nameSearchPvState.selectedIndex,
                                onClick = { onSelectNameSearchCandidate(idx) },
                            )
                        }
                        FeiyuePillButton(
                            text = "重新搜索",
                            onClick = { onSearchBilibiliPvByName(true) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            val statusText = when (activeSource) {
                ActiveTrailerSource.YOUTUBE -> "正在应用内播放 YouTube 预告。"
                ActiveTrailerSource.BILIBILI_NAME_SEARCH -> when (nameSearchPvState) {
                    is NameSearchPvUiState.Loading, is NameSearchPvUiState.Idle ->
                        "正在哔哩哔哩搜索《${item.displayTitle}》的 PV…"
                    is NameSearchPvUiState.Ready ->
                        "正在应用内播放按名匹配的 B 站 PV（共 ${nameSearchPvState.candidates.size} 个候选）。"
                    is NameSearchPvUiState.NotFound ->
                        "未找到高匹配度 PV，可重试或前往哔哩哔哩搜索。"
                    is NameSearchPvUiState.Failed ->
                        nameSearchPvState.message
                }
                ActiveTrailerSource.BILIBILI_DIRECT -> when {
                    item.trailer.hasBilibiliVideo && !bilibiliFailed -> "正在应用内播放哔哩哔哩预告。"
                    isResolvingBilibili -> "正在直连哔哩哔哩查找可播放预告。"
                    else -> "可切换到「B 站按名搜 PV」或直接打开哔哩哔哩观看。"
                }
            }
            Text(statusText, color = colors.textSecondary, fontSize = 12.sp)

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeiyuePillButton(
                    text = "在哔哩哔哩打开",
                    primary = true,
                    onClick = {
                        if (activeSource == ActiveTrailerSource.BILIBILI_NAME_SEARCH && selectedNameCandidate != null) {
                            UsageLogger.logBilibiliPvPlayback(
                                videoId = selectedNameCandidate.bvid,
                                event = BilibiliPvPlaybackEvent.OPEN_EXTERNAL,
                                title = selectedNameCandidate.title,
                            )
                            openExternalUrl(context, selectedNameCandidate.appUrl, selectedNameCandidate.watchUrl)
                        } else {
                            UsageLogger.logBilibiliPvPlayback(
                                videoId = item.trailer.bilibiliBvid ?: item.id,
                                event = BilibiliPvPlaybackEvent.OPEN_EXTERNAL,
                                title = item.displayTitle,
                            )
                            openExternalUrl(context, item.trailer.bilibiliAppUrl, item.trailer.bilibiliWebUrl)
                        }
                    },
                )
                item.trailer.watchUrl?.let { ytUrl ->
                    FeiyuePillButton(
                        text = "用 YouTube 打开",
                        onClick = { openExternalUrl(context, ytUrl) },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeiyuePillButton(text = "上一支", onClick = onPrev)
                FeiyuePillButton(text = "下一支", onClick = onNext)
                FeiyuePillButton(text = "+ 想看", onClick = onWant)
                FeiyuePillButton(text = "在追", onClick = onWatching)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
