package com.scarletia.feiyuefanlu.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.DockDrag
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeCoverCard
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeRatio
import com.scarletia.feiyuefanlu.ui.landscape.PortraitFallback
import com.scarletia.feiyuefanlu.ui.theme.LocalFeiyueColors
import java.util.Locale

@Composable
fun FeiyueMeshBackground() {
    val c = LocalFeiyueColors.current
    Box(
        Modifier.fillMaxSize()
            .background(c.background)
            .background(Brush.radialGradient(listOf(c.meshA, Color.Transparent), Offset(180f, 220f), 780f))
            .background(Brush.radialGradient(listOf(c.meshB, Color.Transparent), Offset(980f, 420f), 860f))
            .background(Brush.radialGradient(listOf(c.meshC, Color.Transparent), Offset(420f, 1600f), 920f))
    )
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape,
    strong: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = LocalFeiyueColors.current
    Box(
        modifier = modifier
            .shadow(
                elevation = 10.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (c.isDark) 0.35f else 0.08f),
                spotColor = Color.Black,
            )
            .clip(shape)
            .background(if (strong) c.surfaceElevated else c.surface)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(c.rimStart, c.rimEnd, c.rimStart),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
                shape = shape,
            ),
        contentAlignment = Alignment.TopStart,
        content = content,
    )
}

@Composable
fun HomeTopBar(
    seasonLabel: String,
    cacheHint: String?,
    onSeasonClick: () -> Unit,
    onSearch: () -> Unit,
    onFilter: () -> Unit,
) {
    val c = LocalFeiyueColors.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).clickable(onClick = onSeasonClick)) {
                Text("绯月番录", color = c.accentSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(seasonLabel, color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onSearch, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.Search, contentDescription = "搜索", tint = c.textPrimary)
            }
            IconButton(onClick = onFilter, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.FilterList, contentDescription = "筛选", tint = c.textPrimary)
            }
        }
        if (cacheHint != null) {
            Text(
                cacheHint, color = c.accent, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(12.dp))
        } else {
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun PageHeader(
    eyebrow: String,
    title: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = LocalFeiyueColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(eyebrow, color = c.accentSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(title, color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        trailing?.invoke()
    }
}

@Composable
fun RestoredChip(
    text: String,
    selected: Boolean,
    showDot: Boolean = false,
    onClick: () -> Unit,
) {
    val c = LocalFeiyueColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) c.accentSoft else c.glassSubtle)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showDot) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.accent))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            color = if (selected) c.accent else c.textSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
fun PreviewPlayButton(onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape)
                .background(Color(0xC2141016)).padding(1.dp)
        ) {
            Box(
                Modifier.fillMaxSize().clip(CircleShape).background(
                    Brush.linearGradient(
                        listOf(Color(0x66FFFFFF), Color(0x33E0B089), Color(0x22FFFFFF)),
                        start = Offset.Zero,
                        end = Offset.Infinite,
                    )
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "播放预告",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun AddWatchButton(onClick: () -> Unit) {
    val c = LocalFeiyueColors.current
    Text(
        "+ 追番",
        color = c.accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(c.accentSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

fun watchStatusColors(status: WatchStatus, dark: Boolean): Pair<Color, Color> =
    when (status) {
        WatchStatus.WATCHING ->
            if (dark) Color(0x242DD4BF) to Color(0xFF5EEAD4)
            else Color(0xFFE6F5F3) to Color(0xFF0F766E)
        WatchStatus.PLAN ->
            if (dark) Color(0x24FBBF24) to Color(0xFFFCD34D)
            else Color(0xFFFEF3E2) to Color(0xFFB45309)
        WatchStatus.COMPLETED ->
            if (dark) Color(0x2460A5FA) to Color(0xFF93C5FD)
            else Color(0xFFEAEEFA) to Color(0xFF3748A8)
        WatchStatus.ON_HOLD ->
            if (dark) Color(0x24A78BFA) to Color(0xFFC4B5FD)
            else Color(0xFFF1EEF6) to Color(0xFF6D5D8A)
        WatchStatus.DROPPED ->
            if (dark) Color(0x24A8A29E) to Color(0xFFA8A29E)
            else Color(0xFFECEAE6) to Color(0xFF5C5B57)
    }

@Composable
fun RestoredStatusBadge(status: WatchStatus, modifier: Modifier = Modifier) {
    val c = LocalFeiyueColors.current
    val (bg, fg) = watchStatusColors(status, c.isDark)
    Text(
        status.zh, color = fg, fontSize = 11.sp,
        modifier = modifier.clip(RoundedCornerShape(999.dp)).background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun RestoredPortraitAnimeCard(
    item: AnimeItem,
    record: WatchRecord?,
    weekdayLabel: (Int?) -> String,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onAdd: () -> Unit,
) {
    val c = LocalFeiyueColors.current
    val large = item.coverLargeUrl?.takeIf { it.isNotBlank() }
    var useBackup by remember(item.id, large, item.coverUrl) { mutableStateOf(false) }
    val poster = if (useBackup) item.coverUrl else large ?: item.coverUrl
    GlassSurface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column {
            Box {
                AsyncImage(
                    model = poster,
                    onError = {
                        if (poster == large && !item.coverUrl.isNullOrBlank() && item.coverUrl != large) {
                            useBackup = true
                        }
                    },
                    contentDescription = item.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(Color(0xFF2A1218)),
                )
                val badge = when {
                    item.airWeekday != null -> weekdayLabel(item.airWeekday)
                    item.score != null -> String.format(Locale.getDefault(), "★ %.1f", item.score)
                    else -> null
                }
                if (badge != null) {
                    Text(
                        badge, color = Color.White, fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xAD0B0B0D))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Box(Modifier.matchParentSize()) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                        PreviewPlayButton(onClick = onPlay)
                    }
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(
                    item.displayTitle, color = c.textPrimary, fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val genre = remember(item.tags, item.platform) {
                    item.tags.asSequence().filter { it.length <= 6 }.take(2)
                        .joinToString(" · ").ifBlank { item.platform }
                }
                val episodes = item.episodes?.let { "$it 话" } ?: "集数未定"
                Text(
                    "$genre · $episodes",
                    color = c.textMuted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (record == null) {
                    AddWatchButton(onAdd)
                } else {
                    RestoredStatusBadge(record.status)
                }
            }
        }
    }
}

@Composable
fun RestoredLandscapeAnimeCard(
    item: AnimeItem,
    record: WatchRecord?,
    weekdayLabel: (Int?) -> String,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onAdd: () -> Unit,
) {
    val c = LocalFeiyueColors.current
    GlassSurface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column {
            Box {
                LandscapeCoverCard(
                    data = remember(item) { item.toLandscapeCoverData() },
                    ratio = LandscapeRatio.WIDE_16_9,
                    title = null,
                    subtitle = null,
                    badges = emptyList(),
                    fallback = PortraitFallback.BLURRED_BACKDROP,
                    showScrim = false,
                    enableRemoteEnrichment = true,
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                val badge = when {
                    item.airWeekday != null -> weekdayLabel(item.airWeekday)
                    item.score != null -> String.format(Locale.getDefault(), "★ %.1f", item.score)
                    else -> null
                }
                if (badge != null) {
                    Text(
                        badge, color = Color.White, fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xAD0B0B0D))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Box(Modifier.matchParentSize()) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                        PreviewPlayButton(onClick = onPlay)
                    }
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(
                    item.displayTitle, color = c.textPrimary, fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val metadata = (
                    item.tags.filter { it.length <= 6 }.take(2) +
                        listOf(item.episodes?.let { "$it 话" } ?: "集数未定")
                    ).joinToString(" · ")
                Text(
                    metadata, color = c.textMuted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (record == null) {
                    AddWatchButton(onAdd)
                } else {
                    RestoredStatusBadge(record.status)
                }
            }
        }
    }
}

@Composable
fun RestoredEmptyState(
    title: String,
    message: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val c = LocalFeiyueColors.current
    Column(
        Modifier.fillMaxWidth().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(message, color = c.textSecondary, fontSize = 13.sp)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            RestoredChip(action, selected = true, onClick = onAction)
        }
    }
}

private data class DockTab(val label: String, val icon: ImageVector)

private val dockTabs = listOf(
    DockTab("新番", Icons.Outlined.Movie),
    DockTab("预告", Icons.Outlined.PlayCircle),
    DockTab("追番", Icons.Outlined.AutoAwesome),
    DockTab("统计", Icons.Outlined.BarChart),
)

@Composable
fun BoxScope.FloatingGlassNav(
    selectedIndex: Int,
    unread: Int,
    enabled: Boolean = true,
    haptics: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    val c = LocalFeiyueColors.current
    val haptic = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val base = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 10.dp)
        .fillMaxWidth()
        .height(70.dp)
    val gestureModifier =
        if (Build.VERSION.SDK_INT >= 29) base.systemGestureExclusion() else base

    GlassSurface(modifier = gestureModifier, shape = RoundedCornerShape(32.dp), strong = true) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
            val density = LocalDensity.current
            val slot = maxWidth / dockTabs.size
            val slotPx = with(density) { slot.toPx() }
            val widthPx = with(density) { maxWidth.toPx() }
            var dragging by remember { mutableStateOf(false) }
            var fingerX by remember { mutableFloatStateOf(0f) }
            var dragDx by remember { mutableFloatStateOf(0f) }
            var hoverIndex by remember { mutableIntStateOf(selectedIndex) }
            var suppressClick by remember { mutableStateOf(false) }
            val targetOffset = if (dragging) {
                DockDrag.highlightOffset(fingerX, widthPx, dockTabs.size)
            } else {
                DockDrag.slotOffset(selectedIndex, widthPx, dockTabs.size)
            }
            val animatedX by animateFloatAsState(
                targetValue = targetOffset,
                animationSpec = spring(dampingRatio = 1f, stiffness = 1500f, visibilityThreshold = 0.01f),
                label = "dock-highlight",
            )
            val stretchTarget = if (dragging) DockDrag.stretchPx(slotPx, dragDx) else 0f
            val animatedStretch by animateFloatAsState(
                targetValue = stretchTarget,
                animationSpec = spring(dampingRatio = 1f, stiffness = 1500f, visibilityThreshold = 0.01f),
                label = "dock-stretch",
            )
            // Read spring values during draw so animation frames don't resize the Dock.
            Box(Modifier.matchParentSize().drawBehind {
                val extra = if (dragging) stretchTarget else animatedStretch
                val x = if (dragging) targetOffset else animatedX
                val left = if (dragDx < 0f) x - extra else x
                drawRoundRect(
                    color = c.accentSoft,
                    topLeft = Offset(left, 0f),
                    size = Size((slotPx + extra).coerceAtLeast(0f), size.height),
                    cornerRadius = CornerRadius(22.dp.toPx()),
                )
            })
            Row(
                Modifier
                    .fillMaxSize()
                    .pointerInput(enabled, widthPx, haptics, touchSlop) {
                        if (!enabled) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var last = down.position
                            var totalDx = 0f
                            var totalDy = 0f
                            var localDrag = false
                            suppressClick = false
                            dragDx = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                    if (localDrag) {
                                        change.consume()
                                        val snap = DockDrag.snapIndexFromHighlight(
                                            DockDrag.highlightOffset(fingerX, widthPx, dockTabs.size),
                                            widthPx,
                                            dockTabs.size,
                                        )
                                        onSelect(snap)
                                        if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        dragging = false
                                        dragDx = 0f
                                        suppressClick = true
                                    }
                                    break
                                }
                                val dx = change.position.x - last.x
                                val dy = change.position.y - last.y
                                last = change.position
                                totalDx += dx
                                totalDy += dy
                                if (!localDrag) {
                                    if (DockDrag.isVerticalGesture(totalDx, totalDy, touchSlop)) break
                                    if (DockDrag.isHorizontalDrag(totalDx, totalDy, touchSlop)) {
                                        localDrag = true
                                        dragging = true
                                        suppressClick = true
                                        fingerX = DockDrag.resistedFingerX(change.position.x, widthPx, dockTabs.size)
                                        dragDx = dx
                                        hoverIndex = DockDrag.snapIndexFromHighlight(
                                            DockDrag.highlightOffset(fingerX, widthPx, dockTabs.size),
                                            widthPx,
                                            dockTabs.size,
                                        )
                                    }
                                } else {
                                    change.consume()
                                    fingerX = DockDrag.resistedFingerX(change.position.x, widthPx, dockTabs.size)
                                    dragDx = dx
                                    val next = DockDrag.snapIndexFromHighlight(
                                        DockDrag.highlightOffset(fingerX, widthPx, dockTabs.size),
                                        widthPx,
                                        dockTabs.size,
                                    )
                                    if (next != hoverIndex) {
                                        hoverIndex = next
                                        if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        }
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dockTabs.forEachIndexed { index, tab ->
                    val selected = index == selectedIndex
                    val fg by animateColorAsState(
                        targetValue = if (selected) c.accent else c.textMuted,
                        animationSpec = spring(dampingRatio = 1f, stiffness = 1500f),
                        label = "nav",
                    )
                    Column(
                        Modifier.clip(RoundedCornerShape(22.dp))
                            .clickable(enabled = enabled) {
                                if (!suppressClick) {
                                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(index)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Icon(tab.icon, contentDescription = tab.label, tint = fg)
                            if (index == 1 && unread > 0) {
                                Box(
                                    Modifier.align(Alignment.TopEnd).size(7.dp)
                                        .clip(CircleShape).background(c.accent)
                                )
                            }
                        }
                        Text(
                            tab.label,
                            color = fg,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            style = androidx.compose.ui.text.TextStyle(
                                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun bottomDockClearance(): Dp {
    val density = LocalDensity.current
    return with(density) { WindowInsets.navigationBars.getBottom(this).toDp() } + 120.dp
}

@Composable
fun RestoredWeekdayRow(
    selectedWeekday: Int?,
    todayOnly: Boolean,
    movieOva: Boolean,
    today: Int,
    onAll: () -> Unit,
    onToday: () -> Unit,
    onWeekday: (Int) -> Unit,
    onMovieOva: () -> Unit,
) {
    val days = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { RestoredChip("全部", selectedWeekday == null && !todayOnly && !movieOva, onClick = onAll) }
        item { RestoredChip("今天", todayOnly, showDot = true, onClick = onToday) }
        items(days.size) { idx ->
            val day = idx + 1
            RestoredChip(
                days[idx],
                selected = selectedWeekday == day && !todayOnly && !movieOva,
                showDot = day == today,
                onClick = { onWeekday(day) },
            )
        }
        item { RestoredChip("剧场版 / OVA", movieOva, onClick = onMovieOva) }
    }
    Spacer(Modifier.height(8.dp))
}
