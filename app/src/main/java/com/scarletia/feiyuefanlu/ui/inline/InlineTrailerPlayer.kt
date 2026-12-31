package com.scarletia.feiyuefanlu.ui.inline

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliHtml5StreamClient
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliNavigationPolicy
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliWebCookies
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLoadStatus
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.delay

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InlineTrailerPlayer(
    playable: InlinePlayable,
    isMuted: Boolean,
    onReady: () -> Unit,
    onFailure: (reason: String) -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    onToggleMute: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    key(playable.videoKey) {
        InlineTrailerPlayerBody(
            playable = playable,
            isMuted = isMuted,
            onReady = onReady,
            onFailure = onFailure,
            onFullscreenChanged = onFullscreenChanged,
            onToggleMute = onToggleMute,
            modifier = modifier,
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InlineTrailerPlayerBody(
    playable: InlinePlayable,
    isMuted: Boolean,
    onReady: () -> Unit,
    onFailure: (reason: String) -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cookieReady by remember { mutableStateOf(playable.kind == InlineSourceKind.YOUTUBE) }
    var buffering by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var nativeUrl by remember { mutableStateOf<String?>(null) }
    var useWebFallback by remember { mutableStateOf(playable.kind == InlineSourceKind.YOUTUBE) }
    val holder = remember { FullscreenBits() }
    val streamClient = remember { BilibiliHtml5StreamClient() }

    LaunchedEffect(playable.videoKey) {
        if (playable.kind != InlineSourceKind.YOUTUBE) {
            BilibiliWebCookies.ensureBuvid3()
            val start = android.os.SystemClock.elapsedRealtime()
            val url = runCatching { streamClient.resolveMp4(playable.bvid ?: playable.videoKey.takeIf { it.startsWith("BV") }, playable.episodeId) }.getOrNull()
            UsageLogger.log(
                com.scarletia.feiyuefanlu.usagelog.UsageLogCategory.BILIBILI_PV,
                "html5_playurl",
                mapOf(
                    "videoId" to playable.videoKey,
                    "status" to if (url.isNullOrBlank()) "FAILURE" else "SUCCESS",
                    "durationMs" to (android.os.SystemClock.elapsedRealtime() - start),
                ),
            )
            if (!url.isNullOrBlank()) {
                nativeUrl = url
            } else {
                useWebFallback = true
            }
        }
        cookieReady = true
        delay(12_000)
        if (buffering && !failed && nativeUrl == null) {
            failed = true
            onFailure("播放启动超时")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val web = holder.webView
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    web?.onPause()
                    web?.evaluateJavascript("document.querySelectorAll('video').forEach(v=>v.pause())", null)
                }
                Lifecycle.Event.ON_RESUME -> web?.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            holder.release(context)
        }
    }

    LaunchedEffect(isMuted, cookieReady) {
        val web = holder.webView ?: return@LaunchedEffect
        applyMute(web, playable, isMuted)
    }

    Box(modifier.background(ComposeColor.Black), contentAlignment = Alignment.Center) {
        val mp4 = nativeUrl
        if (mp4 != null) {
            NativeMp4Player(
                url = mp4,
                videoKey = playable.videoKey,
                title = playable.title,
                isMuted = isMuted,
                onReady = {
                    buffering = false
                    onReady()
                },
                onFailure = { reason ->
                    nativeUrl = null
                    useWebFallback = true
                    UsageLogger.log(
                        com.scarletia.feiyuefanlu.usagelog.UsageLogCategory.BILIBILI_PV,
                        "inline_fallback",
                        mapOf("from" to playable.videoKey, "reason" to reason, "to" to "webview"),
                    )
                },
                onToggleMute = onToggleMute,
                onToggleFullscreen = { onFullscreenChanged(true) },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (cookieReady && useWebFallback) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        holder.webView = this
                        setBackgroundColor(Color.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.setSupportMultipleWindows(false)
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun getDefaultVideoPoster(): Bitmap =
                                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                    UsageLogger.log(
                                        com.scarletia.feiyuefanlu.usagelog.UsageLogCategory.BILIBILI_PV,
                                        "webview_console",
                                        mapOf(
                                            "videoId" to playable.videoKey,
                                            "message" to consoleMessage.message(),
                                            "source" to consoleMessage.sourceId(),
                                            "line" to consoleMessage.lineNumber(),
                                        ),
                                        com.scarletia.feiyuefanlu.usagelog.UsageLogLevel.ERROR,
                                    )
                                }
                                return super.onConsoleMessage(consoleMessage)
                            }

                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                val activity = ctx.findActivity() ?: return
                                val decor = activity.window.decorView as ViewGroup
                                holder.customView = view
                                holder.callback = callback
                                holder.previousOrientation = activity.requestedOrientation
                                val container = FrameLayout(activity).apply {
                                    setBackgroundColor(Color.BLACK)
                                    addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                }
                                holder.container = container
                                decor.addView(container, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                onFullscreenChanged(true)
                            }

                            override fun onHideCustomView() {
                                holder.exitFullscreen(ctx)
                                onFullscreenChanged(false)
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val url = request?.url?.toString()
                                if (playable.kind == InlineSourceKind.YOUTUBE) {
                                    val host = request?.url?.host.orEmpty()
                                    return !(host.contains("youtube") || host.contains("youtu.be") || host.contains("youtube-nocookie"))
                                }
                                return BilibiliNavigationPolicy.shouldBlock(url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                buffering = false
                                UsageLogger.logBilibiliPvPlayback(
                                    videoId = playable.videoKey,
                                    event = BilibiliPvPlaybackEvent.PLAY,
                                    title = playable.title,
                                )
                                onReady()
                                view ?: return
                                applyMute(view, playable, isMuted)
                                view.evaluateJavascript("(function(){return document.body && document.body.innerText || '';})()") { text ->
                                    val body = text.orEmpty()
                                    val fail = body.contains("视频链接失效") || body.contains("非常抱歉") ||
                                        body.contains("视频无法播放") || body.contains("Video unavailable")
                                    if (fail && !failed) {
                                        failed = true
                                        onFailure("页面提示无法播放")
                                    }
                                }
                            }

                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                if (request?.isForMainFrame == true && !failed) {
                                    failed = true
                                    val reason = error?.description?.toString() ?: "加载失败"
                                    UsageLogger.logBilibiliPvPlayback(
                                        videoId = playable.videoKey,
                                        event = BilibiliPvPlaybackEvent.ERROR,
                                        title = playable.title,
                                        error = IllegalStateException(reason),
                                    )
                                    onFailure(reason)
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: WebResourceResponse?,
                            ) {
                                val code = errorResponse?.statusCode ?: 0
                                if (request?.isForMainFrame == true && code >= 400 && !failed) {
                                    failed = true
                                    UsageLogger.logBilibiliPvPlayback(
                                        videoId = playable.videoKey,
                                        event = BilibiliPvPlaybackEvent.ERROR,
                                        title = playable.title,
                                        error = IllegalStateException("HTTP $code"),
                                    )
                                    onFailure("HTTP $code")
                                }
                            }
                        }
                        val headers = if (playable.kind == InlineSourceKind.YOUTUBE) {
                            emptyMap()
                        } else {
                            mapOf("Referer" to "https://www.bilibili.com/")
                        }
                        loadUrl(playable.embedUrl, headers)
                    }
                },
            )
        }
        if (buffering && nativeUrl == null) {
            CircularProgressIndicator(color = ComposeColor.White, strokeWidth = 2.dp)
        }
    }
}

private fun applyMute(web: WebView, playable: InlinePlayable, muted: Boolean) {
    if (playable.kind == InlineSourceKind.YOUTUBE) {
        val func = if (muted) "mute" else "unMute"
        web.evaluateJavascript(
            "try{document.querySelector('iframe')&&document.querySelector('iframe').contentWindow.postMessage(JSON.stringify({event:'command',func:'$func',args:[]}),'*')}catch(e){}",
            null,
        )
    } else {
        web.evaluateJavascript("document.querySelectorAll('video').forEach(v=>v.muted=$muted)", null)
    }
}

private class FullscreenBits {
    var webView: WebView? = null
    var customView: View? = null
    var callback: WebChromeClient.CustomViewCallback? = null
    var container: FrameLayout? = null
    var previousOrientation: Int? = null

    fun exitFullscreen(context: Context) {
        val activity = context.findActivity()
        val decor = activity?.window?.decorView as? ViewGroup
        container?.let { decor?.removeView(it) }
        container = null
        customView = null
        callback?.onCustomViewHidden()
        callback = null
        previousOrientation?.let { activity?.requestedOrientation = it }
        previousOrientation = null
    }

    fun release(context: Context) {
        exitFullscreen(context)
        webView?.apply {
            stopLoading()
            loadUrl("about:blank")
            onPause()
            (parent as? ViewGroup)?.removeView(this)
            removeAllViews()
            destroy()
        }
        webView = null
    }
}

@Composable
fun InlinePlayerControls(
    isMuted: Boolean,
    onClose: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleFullscreen: () -> Unit,
    visible: Boolean,
) {
    if (!visible) return
    Box(Modifier.fillMaxSize()) {
        Text(
            "关闭",
            color = ComposeColor.White,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clickable(onClick = onClose)
                .background(ComposeColor.Black.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Text(
            if (isMuted) "取消静音" else "静音",
            color = ComposeColor.White,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 64.dp, bottom = 8.dp)
                .clickable(onClick = onToggleMute)
                .background(ComposeColor.Black.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Text(
            "全屏",
            color = ComposeColor.White,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .clickable(onClick = onToggleFullscreen)
                .background(ComposeColor.Black.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
