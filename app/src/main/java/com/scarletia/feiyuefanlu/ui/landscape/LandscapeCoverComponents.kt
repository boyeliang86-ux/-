package com.scarletia.feiyuefanlu.ui.landscape

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.Coil
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 在应用根部提供同一个解析器，以共享 ID 映射和缓存。 */
val LocalLandscapeCoverResolver = staticCompositionLocalOf {
    LandscapeCoverResolver.Local
}

/**
 * 横版番剧卡片。默认 16:9；列表中默认只使用本地数据，
 * 可通过 enableRemoteEnrichment 开启远程补图。
 */
@Composable
fun LandscapeCoverCard(
    data: LandscapeCoverData,
    modifier: Modifier = Modifier,
    ratio: LandscapeRatio = LandscapeRatio.WIDE_16_9,
    title: String? = data.title,
    subtitle: String? = null,
    badges: List<String> = emptyList(),
    fallback: PortraitFallback = PortraitFallback.BLURRED_BACKDROP,
    showScrim: Boolean = true,
    enableRemoteEnrichment: Boolean = false,
    preserveUltraWide: Boolean = false,
    shape: Shape = RoundedCornerShape(12.dp),
    resolver: LandscapeCoverResolver = LocalLandscapeCoverResolver.current,
    imageLoader: ImageLoader? = null,
    onClick: (() -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    val sizeModifier = modifier.fillMaxWidth().aspectRatio(ratio.value).clip(shape)
    AdaptiveCoverFrame(
        data = data,
        usage = CoverUsage.CARD,
        modifier = if (onClick != null) {
            sizeModifier.clickable(role = Role.Button, onClick = onClick)
        } else {
            sizeModifier
        },
        title = title,
        subtitle = subtitle,
        badges = badges,
        fallback = fallback,
        showScrim = showScrim,
        enableRemoteEnrichment = enableRemoteEnrichment,
        preserveUltraWide = preserveUltraWide,
        resolver = resolver,
        imageLoader = imageLoader,
        parallaxOffset = { 0f },
        navigationIcon = null,
        overlay = overlay
    )
}

/**
 * 详情页无圆角头图。传入 height 可使用固定高度，否则按 ratio 布局。
 *
 * @param parallaxOffset 页面向上滚动的距离（像素，非负）。
 * 适用于随内容一起滚出屏幕的头图；固定不动的头图保持默认值。
 */
@Composable
fun LandscapeDetailHeader(
    data: LandscapeCoverData,
    modifier: Modifier = Modifier,
    ratio: LandscapeRatio = LandscapeRatio.WIDE_16_9,
    height: Dp? = null,
    title: String? = data.title,
    subtitle: String? = null,
    badges: List<String> = emptyList(),
    fallback: PortraitFallback = PortraitFallback.SIDE_BLENDED,
    showScrim: Boolean = true,
    enableRemoteEnrichment: Boolean = true,
    preserveUltraWide: Boolean = false,
    parallaxOffset: () -> Float = { 0f },
    applyStatusBarPadding: Boolean = false,
    resolver: LandscapeCoverResolver = LocalLandscapeCoverResolver.current,
    imageLoader: ImageLoader? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    val sizeModifier = if (height != null) {
        modifier.fillMaxWidth().height(height)
    } else {
        modifier.fillMaxWidth().aspectRatio(ratio.value)
    }
    AdaptiveCoverFrame(
        data = data,
        usage = CoverUsage.DETAIL,
        modifier = sizeModifier.clipToBounds(),
        title = title,
        subtitle = subtitle,
        badges = badges,
        fallback = fallback,
        showScrim = showScrim,
        enableRemoteEnrichment = enableRemoteEnrichment,
        preserveUltraWide = preserveUltraWide,
        resolver = resolver,
        imageLoader = imageLoader,
        parallaxOffset = parallaxOffset,
        applyBadgeStatusBarPadding = applyStatusBarPadding,
        navigationIcon = if (navigationIcon != null && applyStatusBarPadding) {
            {
                Box(Modifier.statusBarsPadding()) { navigationIcon() }
            }
        } else {
            navigationIcon
        },
        overlay = overlay
    )
}

private class RenderedCover(
    val candidate: CoverCandidate,
    val image: androidx.compose.ui.graphics.ImageBitmap,
    val background: androidx.compose.ui.graphics.ImageBitmap?,
    val width: Int,
    val height: Int,
    var priority: Int = 100
) {
    val orientation: CoverOrientation
        get() = LandscapeCoverMapper.classify(width, height)
}

private enum class CoverStatus { LOADING, SUCCESS, EMPTY, ERROR }

private class FrameState(
    val status: CoverStatus,
    val cover: RenderedCover? = null
)

@Composable
private fun AdaptiveCoverFrame(
    data: LandscapeCoverData,
    usage: CoverUsage,
    modifier: Modifier,
    title: String?,
    subtitle: String?,
    badges: List<String>,
    fallback: PortraitFallback,
    showScrim: Boolean,
    enableRemoteEnrichment: Boolean,
    preserveUltraWide: Boolean,
    resolver: LandscapeCoverResolver,
    imageLoader: ImageLoader?,
    parallaxOffset: () -> Float,
    navigationIcon: (@Composable () -> Unit)?,
    overlay: @Composable BoxScope.() -> Unit,
    applyBadgeStatusBarPadding: Boolean = false
) {
    val context = LocalContext.current.applicationContext
    val loader = imageLoader ?: Coil.imageLoader(context)

    key(data, usage, resolver, loader, enableRemoteEnrichment) {
        var retry by remember { mutableIntStateOf(0) }
        var state by remember { mutableStateOf(FrameState(CoverStatus.LOADING)) }

        LaunchedEffect(retry) {
            state = FrameState(CoverStatus.LOADING)
            val reserves = mutableListOf<RenderedCover>()
            val attempted = mutableMapOf<String, RenderedCover?>()

            suspend fun load(candidate: CoverCandidate): RenderedCover? {
                if (attempted.containsKey(candidate.url)) return attempted[candidate.url]
                val result = loadCover(context, loader, candidate, usage)
                currentCoroutineContext().ensureActive()
                attempted[candidate.url] = result
                return result
            }

            fun publish(cover: RenderedCover, priority: Int) {
                val current = state.cover
                if (current == null || priority < current.priority) {
                    // 使用独立对象保存优先级，避免修改正在显示或复用的对象。
                    val displayed = RenderedCover(
                        candidate = cover.candidate,
                        image = cover.image,
                        background = cover.background,
                        width = cover.width,
                        height = cover.height,
                        priority = priority
                    )
                    state = FrameState(CoverStatus.SUCCESS, displayed)
                }
            }

            val local = resolver.localCandidates(data, usage)
            var explicitFound = false
            for (candidate in local.filter { it.source == CoverSource.EXPLICIT_LANDSCAPE }) {
                val cover = load(candidate) ?: continue
                if (cover.orientation == CoverOrientation.LANDSCAPE) {
                    publish(cover, 0)
                    explicitFound = true
                    break
                } else {
                    reserves += cover
                }
            }

            var hadCandidates = local.isNotEmpty()
            if (!explicitFound) {
                coroutineScope {
                    val useRemote = enableRemoteEnrichment && resolver.hasRemoteProviders
                    val remoteSettled = CompletableDeferred<Unit>()
                    var remoteLandscapeFound = false

                    val remoteJob = launch(start = CoroutineStart.LAZY) {
                        try {
                            withTimeoutOrNull(20_000L) {
                                resolver.remoteCandidates(data).firstOrNull { batch ->
                                    hadCandidates = true
                                    for (candidate in batch) {
                                        val cover = load(candidate) ?: continue
                                        if (candidate.source.expectsLandscape &&
                                            cover.orientation == CoverOrientation.LANDSCAPE
                                        ) {
                                            publish(cover, 10)
                                            remoteLandscapeFound = true
                                            break
                                        } else {
                                            reserves += cover
                                        }
                                    }
                                    remoteLandscapeFound
                                }
                            }
                        } finally {
                            remoteSettled.complete(Unit)
                        }
                    }

                    if (useRemote) remoteJob.start() else remoteSettled.complete(Unit)

                    val localJob = launch {
                        // 给远程高优先级横图一个短暂的先行窗口，减少列表图片跳变。
                        if (useRemote) {
                            withTimeoutOrNull(350L) { remoteSettled.await() }
                        }
                        if (remoteLandscapeFound) return@launch

                        for (candidate in local) {
                            if (remoteLandscapeFound) break
                            if (candidate.source == CoverSource.EXPLICIT_LANDSCAPE) continue
                            if (candidate.source == CoverSource.RELATED_POSTER) continue
                            val cover = load(candidate) ?: continue
                            if (remoteLandscapeFound) break

                            if (candidate.source.expectsLandscape) {
                                if (cover.orientation == CoverOrientation.LANDSCAPE) {
                                    publish(cover, 20)
                                    break
                                } else {
                                    reserves += cover
                                }
                            } else {
                                // 海报也可能实际是横图，渲染时仍按真实尺寸决定。
                                publish(cover, 30)
                                break
                            }
                        }
                    }

                    remoteJob.join()
                    if (remoteLandscapeFound) localJob.cancel()
                    localJob.join()
                }

                if (state.cover == null) {
                    val reserve = reserves.firstOrNull {
                        it.orientation == CoverOrientation.LANDSCAPE
                    } ?: reserves.firstOrNull()
                    if (reserve != null) {
                        publish(reserve, 40)
                    } else {
                        for (candidate in local.filter {
                            it.source == CoverSource.RELATED_POSTER
                        }) {
                            val cover = load(candidate) ?: continue
                            publish(cover, 50)
                            break
                        }
                    }
                }
            }

            if (state.cover == null) {
                state = FrameState(
                    if (hadCandidates) CoverStatus.ERROR else CoverStatus.EMPTY
                )
            }
        }

        val baseColor = remember(data.coverColor) { parseCoverColor(data.coverColor) }
        Box(modifier = modifier.background(baseColor)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = parallaxOffset().coerceAtLeast(0f) * 0.4f
                    }
            ) {
                Crossfade(
                    targetState = state,
                    animationSpec = tween(durationMillis = 220),
                    label = "landscapeCover"
                ) { current ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val cover = current.cover
                        when {
                            cover != null -> CoverImage(
                                cover = cover,
                                contentDescription = title?.takeIf { it.isNotBlank() }
                                    ?: data.title.takeIf { it.isNotBlank() },
                                fallback = fallback,
                                preserveUltraWide = preserveUltraWide
                            )
                            current.status == CoverStatus.LOADING -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = Color.White.copy(alpha = 0.85f),
                                    strokeWidth = 2.dp
                                )
                            }
                            else -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (current.status == CoverStatus.ERROR) {
                                            "封面加载失败"
                                        } else {
                                            "暂无封面"
                                        },
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    if (current.status == CoverStatus.ERROR) {
                                        TextButton(onClick = { retry++ }) {
                                            Text("重试", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val hasTitle = !title.isNullOrBlank()
            val hasSubtitle = !subtitle.isNullOrBlank()
            if (showScrim) {
                if (badges.isNotEmpty() || navigationIcon != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.35f)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.48f), Color.Transparent)
                                )
                            )
                    )
                }
                if (hasTitle || hasSubtitle || usage == CoverUsage.DETAIL) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.62f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = if (usage == CoverUsage.DETAIL) 0.82f else 0.72f)
                                    )
                                )
                            )
                    )
                }
            }

            if (navigationIcon != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    navigationIcon()
                }
            }

            if (badges.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(if (navigationIcon != null) Alignment.TopEnd else Alignment.TopStart)
                        .then(
                            if (applyBadgeStatusBarPadding) {
                                Modifier.statusBarsPadding()
                            } else {
                                Modifier
                            }
                        )
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    badges.take(3).forEach { badge ->
                        if (badge.isNotBlank()) {
                            Text(
                                text = badge,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (hasTitle || hasSubtitle) {
                val sideBlendedPortrait = state.cover?.let {
                    it.orientation == CoverOrientation.PORTRAIT_OR_SQUARE &&
                        fallback == PortraitFallback.SIDE_BLENDED
                } == true
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .fillMaxWidth(if (sideBlendedPortrait) 0.58f else 1f)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (hasTitle) {
                        Text(
                            text = title.orEmpty(),
                            color = Color.White,
                            style = if (usage == CoverUsage.DETAIL) {
                                MaterialTheme.typography.titleLarge
                            } else {
                                MaterialTheme.typography.titleSmall
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (usage == CoverUsage.DETAIL) 2 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (hasSubtitle) {
                        Text(
                            text = subtitle.orEmpty(),
                            color = Color.White.copy(alpha = 0.88f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            overlay()
        }
    }
}

@Composable
private fun CoverImage(
    cover: RenderedCover,
    contentDescription: String?,
    fallback: PortraitFallback,
    preserveUltraWide: Boolean
) {
    val landscape = cover.orientation == CoverOrientation.LANDSCAPE
    val ultraWide = landscape && cover.width.toFloat() / cover.height.toFloat() > 2.8f

    if (landscape && !(preserveUltraWide && ultraWide)) {
        Image(
            bitmap = cover.image,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center
        )
        return
    }

    if (!landscape && fallback == PortraitFallback.TOP_BIASED_CROP) {
        Image(
            bitmap = cover.image,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(horizontalBias = 0f, verticalBias = -0.35f)
        )
        return
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val background = cover.background
        if (background != null) {
            Image(
                bitmap = background,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.12f
                        scaleY = 1.12f
                    },
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High
            )
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))

        if (ultraWide) {
            Image(
                bitmap = cover.image,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        } else if (fallback == PortraitFallback.SIDE_BLENDED) {
            val ratio = cover.width.toFloat() / cover.height.toFloat()
            Image(
                bitmap = cover.image,
                contentDescription = contentDescription,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
                    .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Transparent,
                                0.08f to Color.Black,
                                0.72f to Color.Black,
                                1f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    },
                contentScale = ContentScale.Fit
            )
        } else {
            val ratio = cover.width.toFloat() / cover.height.toFloat()
            val shape = if (ratio > 0f) RoundedCornerShape(6.dp) else RectangleShape
            Image(
                bitmap = cover.image,
                contentDescription = contentDescription,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(vertical = 10.dp)
                    .fillMaxHeight()
                    .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                    .shadow(8.dp, shape)
                    .clip(shape),
                contentScale = ContentScale.Fit
            )
        }
    }
}

private fun parseCoverColor(value: String?): Color {
    val text = value?.trim()
    return if (text != null && Regex("#[0-9a-fA-F]{6}").matches(text)) {
        Color((0xFF000000L or text.substring(1).toLong(16)).toInt())
    } else {
        Color(0xFF292B33)
    }
}

private suspend fun loadCover(
    context: Context,
    loader: ImageLoader,
    candidate: CoverCandidate,
    usage: CoverUsage
): RenderedCover? {
    return try {
        val size = if (usage == CoverUsage.DETAIL) 1600 else 800
        val builder = ImageRequest.Builder(context)
            .data(candidate.url)
            .size(size, size)
            .scale(Scale.FIT)
            .allowHardware(false)
            .crossfade(false)
        val host = try {
            URI(candidate.url).host?.lowercase().orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (LandscapeCoverMapper.matchesHost(host, "hdslb.com")) {
            builder.setHeader("Referer", "https://www.bilibili.com/")
        }

        val result = withTimeoutOrNull(12_000L) {
            loader.execute(builder.build())
        } as? SuccessResult ?: return null

        withContext(Dispatchers.Default) {
            val original = drawableBitmap(result.drawable) ?: return@withContext null
            if (original.width <= 0 || original.height <= 0) return@withContext null
            val software = if (original.config == Bitmap.Config.HARDWARE) {
                original.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext null
            } else {
                original
            }
            val bitmap = trimYoutubeLetterbox(software, candidate.url)
            val orientation = LandscapeCoverMapper.classify(bitmap.width, bitmap.height)
            val needsBackground =
                orientation == CoverOrientation.PORTRAIT_OR_SQUARE ||
                    bitmap.width.toFloat() / bitmap.height.toFloat() > 2.8f
            val background = if (needsBackground) blurredBackground(bitmap) else null
            RenderedCover(
                candidate = candidate,
                image = bitmap.asImageBitmap(),
                background = background?.asImageBitmap(),
                width = bitmap.width,
                height = bitmap.height
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

private fun drawableBitmap(drawable: Drawable): Bitmap? {
    if (drawable is BitmapDrawable) return drawable.bitmap
    val w = drawable.intrinsicWidth
    val h = drawable.intrinsicHeight
    if (w <= 0 || h <= 0) return null
    val scale = min(1f, 1600f / max(w, h).toFloat())
    val width = max(1, (w * scale).roundToInt())
    val height = max(1, (h * scale).roundToInt())
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        copy.setBounds(0, 0, width, height)
        copy.draw(canvas)
    }
}

/** YouTube hqdefault 常为 4:3，去除实际存在的上下黑边。 */
private fun trimYoutubeLetterbox(bitmap: Bitmap, url: String): Bitmap {
    val file = LandscapeCoverMapper.youtubeIdFromThumbnail(url)?.second ?: return bitmap
    if (file != "hqdefault.jpg" && file != "sddefault.jpg") return bitmap
    val w = bitmap.width
    val h = bitmap.height
    if (abs(w.toFloat() / h.toFloat() - 4f / 3f) > 0.05f) return bitmap

    val contentHeight = (w * 9f / 16f).roundToInt()
    val top = (h - contentHeight) / 2
    if (top < 2) return bitmap

    fun isDarkBand(start: Int, end: Int): Boolean {
        var dark = 0
        var total = 0
        for (y in start until end step max(1, (end - start) / 6)) {
            for (x in 0 until w step max(1, w / 24)) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 255
                val g = (pixel shr 8) and 255
                val b = pixel and 255
                if (r < 24 && g < 24 && b < 24) dark++
                total++
            }
        }
        return total > 0 && dark >= total * 0.95f
    }

    return if (isDarkBand(0, top - 1) && isDarkBand(h - top + 1, h)) {
        Bitmap.createBitmap(bitmap, 0, top, w, contentHeight)
    } else {
        bitmap
    }
}

/** 小尺寸软件模糊，Android 8.0（API 26）起效果一致。 */
private fun blurredBackground(source: Bitmap): Bitmap {
    val maxSide = 64
    val scale = min(1f, maxSide.toFloat() / max(source.width, source.height).toFloat())
    val w = max(1, (source.width * scale).roundToInt())
    val h = max(1, (source.height * scale).roundToInt())
    val small = Bitmap.createScaledBitmap(source, w, h, true)
    var pixels = IntArray(w * h)
    var buffer = IntArray(w * h)
    small.getPixels(pixels, 0, w, 0, 0, w, h)

    val radius = 4
    repeat(3) {
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0
                var r = 0
                var g = 0
                var b = 0
                for (k in -radius..radius) {
                    val p = pixels[y * w + (x + k).coerceIn(0, w - 1)]
                    a += (p ushr 24) and 255
                    r += (p shr 16) and 255
                    g += (p shr 8) and 255
                    b += p and 255
                }
                val n = radius * 2 + 1
                buffer[y * w + x] =
                    ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        for (y in 0 until h) {
            for (x in 0 until w) {
                var a = 0
                var r = 0
                var g = 0
                var b = 0
                for (k in -radius..radius) {
                    val p = buffer[(y + k).coerceIn(0, h - 1) * w + x]
                    a += (p ushr 24) and 255
                    r += (p shr 16) and 255
                    g += (p shr 8) and 255
                    b += p and 255
                }
                val n = radius * 2 + 1
                pixels[y * w + x] =
                    ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}
