package com.scarletia.feiyuefanlu.bilibilipv

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 为 WebView 准备 buvid3 Cookie。
 *
 * 实测：播放器页面会请求 x/web-interface/view，没有 buvid3 时该接口返回 412，页面显示「视频链接失效」；
 * 先访问 bilibili 首页（或写入 spi 返回的 b_3）拿到 buvid3 后即可正常播放。
 * 注意：搜索接口相反，WBI 搜索带 buvid3 会触发 v_voucher，所以搜索客户端不使用这里的 Cookie。
 */
object BilibiliWebCookies {
    @Volatile
    private var ensured = false

    fun hasBuvid3(): Boolean {
        val cm = CookieManager.getInstance()
        val c = cm.getCookie("https://www.bilibili.com") ?: return false
        return c.split(';').any { it.trim().startsWith("buvid3=") && it.trim().length > "buvid3=".length }
    }

    /** 若 WebView Cookie 中没有 buvid3，则通过 finger/spi 获取并写入。失败时静默返回 false。 */
    suspend fun ensureBuvid3(): Boolean = withContext(Dispatchers.IO) {
        try {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            if (ensured && hasBuvid3()) return@withContext true
            if (hasBuvid3()) {
                ensured = true
                return@withContext true
            }
            val conn = (URL("https://api.bilibili.com/x/frontend/finger/spi").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", BilibiliPvSearchClient.DEFAULT_UA)
                setRequestProperty("Referer", "https://www.bilibili.com/")
            }
            val body = try {
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
            val data = JSONObject(body).optJSONObject("data") ?: return@withContext false
            val b3 = data.optString("b_3")
            val b4 = data.optString("b_4")
            if (b3.isNullOrEmpty()) return@withContext false
            val attrs = "; Domain=.bilibili.com; Path=/; Secure"
            cm.setCookie("https://www.bilibili.com", "buvid3=$b3$attrs")
            cm.setCookie("https://player.bilibili.com", "buvid3=$b3$attrs")
            if (!b4.isNullOrEmpty()) {
                cm.setCookie("https://www.bilibili.com", "buvid4=$b4$attrs")
                cm.setCookie("https://player.bilibili.com", "buvid4=$b4$attrs")
            }
            cm.setCookie("https://www.bilibili.com", "b_nut=" + (System.currentTimeMillis() / 1000) + attrs)
            cm.flush()
            ensured = true
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** 判断 WebView 内的跳转是否应该被拦截（防止跳出到 B 站 App / 视频页 / 下载页）。 */
object BilibiliNavigationPolicy {
    fun shouldBlock(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        if (lower.startsWith("about:") || lower.startsWith("blob:") || lower.startsWith("data:")) return false
        val uri = try { Uri.parse(url) } catch (e: Exception) { return true }
        val scheme = uri.scheme?.lowercase() ?: return true
        // bilibili:// intent:// market:// 等一律拦截
        if (scheme != "http" && scheme != "https") return true
        val host = uri.host?.lowercase() ?: return true
        val path = uri.path ?: ""
        if (host == "player.bilibili.com") return false
        if ((host == "www.bilibili.com" || host == "m.bilibili.com") && path.startsWith("/blackboard/")) return false
        // 其余 bilibili 页面（视频页、番剧页、下载引导页等）以及外部站点都拦截
        return true
    }
}

private class FullscreenHolder {
    var customView: View? = null
    var callback: WebChromeClient.CustomViewCallback? = null
    var container: FrameLayout? = null
    var previousOrientation: Int? = null
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * B 站 PV 内嵌播放器（WebView）。
 *
 * @param bvid BV 号；与 embedUrl 二选一。
 * @param embedUrl 直接指定内嵌地址（例如 ResolvedTrailer.embedUrl）。
 * @param onOpenExternal 可选：用户点击「在 B 站打开」时回调，参数为 https://www.bilibili.com/video/BVxxx。
 * @param onBlockedNavigation 可选：拦截到跳 App / 视频页等导航时回调，便于统计或提示。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BilibiliPvPlayer(
    bvid: String? = null,
    embedUrl: String? = null,
    modifier: Modifier = Modifier,
    title: String? = null,
    autoplay: Boolean = false,
    danmaku: Boolean = false,
    onOpenExternal: ((String) -> Unit)? = null,
    onBlockedNavigation: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val url = embedUrl ?: bvid?.let { BilibiliPvUrls.embed(it, autoplay, danmaku) } ?: return
    var reloadKey by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var cookieReady by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    val holder = remember { FullscreenHolder() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        BilibiliWebCookies.ensureBuvid3()
        cookieReady = true
    }

    val webView = remember {
        WebView(context).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = !autoplay
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        }
    }

    DisposableEffect(webView) {
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url?.toString()
                val block = BilibiliNavigationPolicy.shouldBlock(target)
                if (block && target != null) onBlockedNavigation?.invoke(target)
                return block
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean {
                val block = BilibiliNavigationPolicy.shouldBlock(url)
                if (block && url != null) onBlockedNavigation?.invoke(url)
                return block
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                loading = true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                loading = false
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, err: WebResourceError) {
                if (request.isForMainFrame) {
                    loading = false
                    error = "播放器加载失败（" + err.errorCode + "）"
                    UsageLogger.logBilibiliPvPlayback(videoId = bvid ?: url, event = BilibiliPvPlaybackEvent.ERROR, title = title)
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                val activity = context.findActivity()
                if (activity == null || holder.customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                val decor = activity.window.decorView as ViewGroup
                val container = FrameLayout(activity).apply {
                    setBackgroundColor(Color.BLACK)
                    addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                decor.addView(container, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                holder.customView = view
                holder.callback = callback
                holder.container = container
                holder.previousOrientation = activity.requestedOrientation
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                isFullscreen = true
            }

            override fun onHideCustomView() {
                exitFullscreen(context, holder)
                isFullscreen = false
            }
        }
        onDispose {
            exitFullscreen(context, holder)
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.onPause()
            webView.pauseTimers()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeAllViews()
            webView.destroy()
        }
    }

    // 页面进入后台时暂停 WebView，避免继续播放声音
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    UsageLogger.logBilibiliPvPlayback(videoId = bvid ?: url, event = BilibiliPvPlaybackEvent.PAUSE, title = title)
                    webView.onPause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    UsageLogger.logBilibiliPvPlayback(videoId = bvid ?: url, event = BilibiliPvPlaybackEvent.RESUME, title = title)
                    webView.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(url, reloadKey, cookieReady) {
        if (!cookieReady) return@LaunchedEffect
        error = null
        loading = true
        webView.loadUrl(url, mapOf("Referer" to "https://www.bilibili.com/"))
    }

    BackHandler(enabled = isFullscreen) {
        webView.webChromeClient?.onHideCustomView()
    }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(androidx.compose.ui.graphics.Color.Black),
        ) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            if (loading && error == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            error?.let { msg ->
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(msg, color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = {
                        scope.launch {
                            BilibiliWebCookies.ensureBuvid3()
                            reloadKey++
                        }
                    }) { Text("重试") }
                }
            }
        }
        if (onOpenExternal != null && bvid != null) {
            TextButton(onClick = { onOpenExternal("https://www.bilibili.com/video/$bvid") }) {
                Text("在 B 站打开")
            }
        }
    }
}

private fun exitFullscreen(context: Context, holder: FullscreenHolder) {
    val activity = context.findActivity() ?: return
    val container = holder.container ?: return
    (activity.window.decorView as? ViewGroup)?.removeView(container)
    holder.previousOrientation?.let { activity.requestedOrientation = it }
    holder.callback?.onCustomViewHidden()
    holder.customView = null
    holder.callback = null
    holder.container = null
    holder.previousOrientation = null
}
