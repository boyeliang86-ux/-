package com.scarletia.feiyuefanlu.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.flow.collect
import com.scarletia.feiyuefanlu.usagelog.UsageLogCategory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scarletia.feiyuefanlu.data.settings.AppSettings
import com.scarletia.feiyuefanlu.data.settings.NetworkSettings
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.CalendarEntry
import com.scarletia.feiyuefanlu.domain.DataSourceMode
import com.scarletia.feiyuefanlu.domain.EpisodeInfo
import com.scarletia.feiyuefanlu.domain.GenreCatalog
import com.scarletia.feiyuefanlu.domain.GenreStat
import com.scarletia.feiyuefanlu.domain.KpiStats
import com.scarletia.feiyuefanlu.domain.RecapCopy
import com.scarletia.feiyuefanlu.domain.ScoreHistogram
import com.scarletia.feiyuefanlu.domain.SeasonCalendar
import com.scarletia.feiyuefanlu.domain.SeasonCompletion
import com.scarletia.feiyuefanlu.domain.SeasonFilters
import com.scarletia.feiyuefanlu.domain.SeasonRef
import com.scarletia.feiyuefanlu.domain.SeasonSort
import com.scarletia.feiyuefanlu.domain.SeasonTrendPoint
import com.scarletia.feiyuefanlu.domain.StaffBundle
import com.scarletia.feiyuefanlu.domain.StatsCalculator
import com.scarletia.feiyuefanlu.domain.ThemeMode
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.domain.WeekdayParser
import com.scarletia.feiyuefanlu.ui.components.AddWatchButton
import com.scarletia.feiyuefanlu.ui.components.GlassSurface
import com.scarletia.feiyuefanlu.ui.components.HomeTopBar
import com.scarletia.feiyuefanlu.ui.components.PageHeader
import com.scarletia.feiyuefanlu.ui.components.RestoredChip
import com.scarletia.feiyuefanlu.ui.components.RestoredEmptyState
import com.scarletia.feiyuefanlu.ui.components.RestoredPortraitAnimeCard
import com.scarletia.feiyuefanlu.ui.components.RestoredStatusBadge
import com.scarletia.feiyuefanlu.ui.components.RestoredWeekdayRow
import com.scarletia.feiyuefanlu.ui.components.bottomDockClearance
import com.scarletia.feiyuefanlu.ui.components.openExternalUrl
import com.scarletia.feiyuefanlu.ui.components.toLandscapeCoverData
import com.scarletia.feiyuefanlu.ui.inline.InlineTrailerHeader
import com.scarletia.feiyuefanlu.ui.inline.InlineTrailerUiState
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeCoverCard
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeRatio
import com.scarletia.feiyuefanlu.ui.landscape.PortraitFallback
import com.scarletia.feiyuefanlu.ui.theme.LocalFeiyueColors
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLogExportCard
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import java.util.Locale

@Composable
fun SeasonScreen(
    selectedSeason: SeasonRef,
    items: List<AnimeItem>,
    filters: SeasonFilters,
    watchRecords: Map<String, WatchRecord>,
    cacheHint: String?,
    loading: Boolean,
    onSeasonClick: () -> Unit,
    onSearch: () -> Unit,
    onFilter: () -> Unit,
    onAllDays: () -> Unit,
    onToday: () -> Unit,
    onWeekday: (Int) -> Unit,
    onMovieOva: () -> Unit,
    onOpenDetail: (AnimeItem) -> Unit,
    onPlayTrailer: (AnimeItem) -> Unit,
    onQuickWatch: (AnimeItem) -> Unit,
) {
    val widthDp = LocalConfiguration.current.screenWidthDp
    val columns = when {
        widthDp < 320 -> 1
        widthDp < 600 -> 2
        widthDp < 800 -> 3
        else -> 4
    }
    val gridState = androidx.compose.runtime.key(selectedSeason) { rememberLazyGridState() }
    TrackSeasonScroll(gridState)
    Column(modifier = Modifier.fillMaxSize()) {
        HomeTopBar(
            seasonLabel = selectedSeason.label,
            cacheHint = cacheHint,
            onSeasonClick = onSeasonClick,
            onSearch = onSearch,
            onFilter = onFilter,
        )
        RestoredWeekdayRow(
            selectedWeekday = filters.weekday,
            todayOnly = filters.todayOnly,
            movieOva = filters.movieOva,
            today = WeekdayParser.todayWeekday(),
            onAll = onAllDays,
            onToday = onToday,
            onWeekday = onWeekday,
            onMovieOva = onMovieOva,
        )
        when {
            loading && items.isEmpty() -> RestoredEmptyState("正在取回本季新番…", "会优先读取本地缓存，过期后再联网更新。")
            items.isEmpty() -> RestoredEmptyState("暂无匹配的新番", "试试切换季度或清空筛选条件。")
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomDockClearance()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { item ->
                    RestoredPortraitAnimeCard(
                        item = item,
                        record = watchRecords[item.id],
                        weekdayLabel = { WeekdayParser.zhLabel(it) },
                        onOpen = { onOpenDetail(item) },
                        onPlay = { onPlayTrailer(item) },
                        onAdd = { onQuickWatch(item) },
                    )
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(
    records: List<WatchRecord>,
    onIncrement: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
    onOpen: (WatchRecord) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalFeiyueColors.current
    var selectedStatus by remember { mutableStateOf(WatchStatus.WATCHING) }
    val counts = remember(records) { records.groupingBy { it.status }.eachCount() }
    val filtered = remember(records, selectedStatus) {
        records.filter { it.status == selectedStatus }.sortedByDescending { it.updatedAt }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        PageHeader(
            eyebrow = "我的追番",
            title = "手账进度",
            trailing = {
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Outlined.Settings, contentDescription = "设置", tint = colors.textPrimary)
                }
            },
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            WatchStatus.entries.forEach { status ->
                RestoredChip(
                    text = "${status.zh} ${counts[status] ?: 0}",
                    selected = selectedStatus == status,
                    onClick = { selectedStatus = status },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            RestoredEmptyState("「${selectedStatus.zh}」还没有作品", "去新番页挑几部喜欢的加进来吧。")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomDockClearance()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.animeId }) { rec ->
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(rec) },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            LandscapeCoverCard(
                                data = remember(rec) { rec.toLandscapeCoverData() },
                                ratio = LandscapeRatio.WIDE_16_9,
                                title = null,
                                subtitle = null,
                                badges = emptyList(),
                                fallback = PortraitFallback.TOP_BIASED_CROP,
                                showScrim = false,
                                modifier = Modifier.width(132.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(rec.title, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                Spacer(Modifier.height(4.dp))
                                val score = rec.score?.let { "$it ★" } ?: ""
                                val weekday = rec.airingWeekday?.let { "每周${WeekdayParser.zhLabel(it).removePrefix("周")}更新" }.orEmpty()
                                Text(
                                    listOf(score, "已看 ${rec.watchedEpisodes} / ${rec.totalEpisodes ?: "?"} 话", weekday)
                                        .filter { it.isNotBlank() }.joinToString(" · "),
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RestoredChip("+1 话", true) { onIncrement(rec.animeId, 1) }
                                    RestoredChip("-1", false) { onIncrement(rec.animeId, -1) }
                                    RestoredChip("移除", false) { onDelete(rec.animeId) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatsScreen(
    records: List<WatchRecord>,
    settings: AppSettings,
    seasonRef: SeasonRef,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onOpenSettings: () -> Unit,
    onGoSeason: () -> Unit,
    onCalendarPlus: (String) -> Unit,
) {
    val colors = LocalFeiyueColors.current
    var range by remember { mutableStateOf("本季") }
    var trendMode by remember { mutableStateOf("部数") }
    var weekday by remember { mutableIntStateOf(WeekdayParser.todayWeekday()) }
    val scoped = remember(records, range, seasonRef) {
        when (range) {
            "本季" -> records.filter { it.seasonYear == seasonRef.year && it.season == seasonRef.season }
            "今年" -> records.filter { it.seasonYear == seasonRef.year }
            else -> records
        }
    }
    val kpi = remember(scoped, settings.defaultDurationMin) { StatsCalculator.kpi(scoped, settings.defaultDurationMin) }
    val genres = remember(scoped, settings.includePlanStats) { StatsCalculator.topGenres(scoped, settings.includePlanStats) }
    val histogram = remember(scoped) { StatsCalculator.scoreHistogram(scoped) }
    val completion = remember(records, seasonRef) { StatsCalculator.seasonCompletion(records, seasonRef.year, seasonRef.season) }
    val trend = remember(records, settings.defaultDurationMin) { StatsCalculator.seasonTrend(records, defaultDuration = settings.defaultDurationMin) }
    val calendar = remember(records, weekday) { StatsCalculator.calendarForWeekday(records, weekday) }
    val recap = remember(kpi, genres) { RecapCopy.build(kpi, genres) }

    if (records.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            PageHeader("观看统计", "绯月档案", trailing = {
                IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "设置", tint = colors.textPrimary) }
            })
            RestoredEmptyState(
                "等你标记几部番，这里就会长出你的观影档案。",
                "先去当季新番里挑一部开始记录吧。",
                action = "去选新番",
                onAction = onGoSeason,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomDockClearance()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            PageHeader("观看统计", "绯月档案", trailing = {
                IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "设置", tint = colors.textPrimary) }
            })
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("本季", "今年", "全部").forEach { RestoredChip(it, range == it) { range = it } }
            }
        }
        item { KpiGrid(kpi) }
        item { CompletionCard(completion) }
        item { TrendCard(trend, trendMode) { trendMode = it } }
        item { GenreCard(genres) }
        item { HistogramCard(histogram) }
        item {
            Column {
                Text("每周追番日历", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (1..7).forEach { day ->
                        val mark = day == WeekdayParser.todayWeekday() &&
                            records.any { it.airingWeekday == day && it.status == WatchStatus.WATCHING }
                        RestoredChip(WeekdayParser.zhLabel(day), weekday == day, showDot = mark) { weekday = day }
                    }
                }
                calendar.forEach { entry ->
                    CalendarRow(entry, onClick = { onCalendarPlus(entry.record.animeId) })
                }
            }
        }
        item {
            GlassSurface(
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                strong = true,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("你的追番画像", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(recap, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RestoredChip("导出备份", true, onClick = onExportBackup)
                RestoredChip("导入备份", false, onClick = onImportBackup)
            }
        }
    }
}

@Composable
private fun KpiGrid(kpi: KpiStats) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard("总追番", "${kpi.totalAnime}", "在看 ${kpi.watching} · 看完 ${kpi.completed} · 想看 ${kpi.planned}", Modifier.weight(1f))
            KpiCard("累计集数", "${kpi.totalEpisodes}", if (kpi.rewatchEpisodes > 0) "含二刷 ${kpi.rewatchEpisodes} 集" else "含二刷折算", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard("总时长", "${StatsCalculator.formatHours(kpi.totalHours)} 小时", "约 ${StatsCalculator.formatHours(kpi.totalDays)} 天", Modifier.weight(1f))
            KpiCard("均分", kpi.averageScore?.let { String.format(Locale.US, "%.1f", it) } ?: "--", "已评 ${kpi.scoredCount} 部", Modifier.weight(1f))
        }
    }
}

@Composable
private fun KpiCard(label: String, value: String, hint: String, modifier: Modifier) {
    val colors = LocalFeiyueColors.current
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(16.dp), strong = true) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = colors.textMuted, fontSize = 12.sp)
            Text(value, color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(hint, color = colors.textSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun CompletionCard(completion: SeasonCompletion) {
    val colors = LocalFeiyueColors.current
    GlassSurface(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), RoundedCornerShape(16.dp), strong = true) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawArc(colors.glassSubtle, -90f, 360f, false, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(colors.accent, -90f, 360f * completion.episodeRate.toFloat(), false, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
                }
                Text("${StatsCalculator.percent(completion.episodeRate)}%", color = colors.textPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text("当季完成率", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("已看 ${completion.watchedEpisodes} / ${completion.denominatorEpisodes} 集", color = colors.textSecondary, fontSize = 13.sp)
                Text("已完结 ${completion.completedCount} / ${completion.trackingCount} 部", color = colors.textSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun TrendCard(points: List<SeasonTrendPoint>, mode: String, onMode: (String) -> Unit) {
    val colors = LocalFeiyueColors.current
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("季度追番节奏", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RestoredChip("部数", mode == "部数") { onMode("部数") }
                RestoredChip("小时", mode == "小时") { onMode("小时") }
            }
        }
        GlassSurface(Modifier.padding(16.dp).fillMaxWidth().height(180.dp), RoundedCornerShape(16.dp)) {
            Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                if (points.isEmpty()) return@Canvas
                val slot = size.width / points.size
                if (mode == "小时") {
                    val maxH = points.maxOf { it.hours }.coerceAtLeast(1.0)
                    points.forEachIndexed { i, p ->
                        val h = (p.hours / maxH * 0.8 * size.height).toFloat()
                        val w = slot * 0.5f
                        drawRoundRect(
                            colors.accent,
                            Offset(i * slot + slot * 0.25f, size.height - h),
                            Size(w, h),
                            CornerRadius(8.dp.toPx()),
                        )
                    }
                } else {
                    val maxStack = points.maxOf { it.completed + it.watching + it.dropped }.coerceAtLeast(1)
                    points.forEachIndexed { i, p ->
                        val w = slot * 0.5f
                        val x = i * slot + slot * 0.25f
                        var y = size.height
                        listOf(
                            p.completed to colors.accent,
                            p.watching to colors.accentSecondary,
                            p.dropped to colors.textMuted,
                        ).forEach { (count, color) ->
                            val h = count / maxStack.toFloat() * size.height * 0.8f
                            y -= h
                            drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(6.dp.toPx()))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreCard(genres: List<GenreStat>) {
    val colors = LocalFeiyueColors.current
    Column {
        Text("最常看的类型", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        GlassSurface(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (genres.isEmpty()) {
                    Text("还没有足够的类型数据。", color = colors.textSecondary, fontSize = 13.sp)
                } else {
                    val max = genres.maxOf { it.count }.coerceAtLeast(1)
                    genres.forEach { g ->
                        val avg = g.averageScore?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
                        Text("${g.name} · ${g.count} 部 · 均分 $avg", color = colors.textPrimary, fontSize = 13.sp)
                        Box(Modifier.fillMaxWidth().height(8.dp).background(colors.glassSubtle, RoundedCornerShape(99.dp))) {
                            Box(Modifier.fillMaxWidth(g.count / max.toFloat()).height(8.dp).background(colors.accent, RoundedCornerShape(99.dp)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistogramCard(histogram: ScoreHistogram) {
    val colors = LocalFeiyueColors.current
    val median = histogram.median?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val mode = histogram.mode?.toString() ?: "--"
    Column {
        Text("个人评分分布", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Text("最高频 $mode 分 · 中位数 $median", color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        GlassSurface(Modifier.padding(16.dp).fillMaxWidth().height(160.dp), RoundedCornerShape(16.dp)) {
            Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                val max = (histogram.counts.maxOrNull() ?: 0).coerceAtLeast(1)
                val slot = size.width / 10f
                histogram.counts.forEachIndexed { i, count ->
                    val h = (count / max.toFloat() * size.height).coerceAtLeast(2f)
                    val w = slot * 0.6f
                    drawRoundRect(colors.accent, Offset(i * slot + slot * 0.2f, size.height - h), Size(w, h), CornerRadius(6.dp.toPx()))
                }
            }
        }
    }
}

@Composable
private fun CalendarRow(entry: CalendarEntry, onClick: () -> Unit) {
    val colors = LocalFeiyueColors.current
    GlassSurface(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(entry.record.title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            val progress = entry.behind?.let { "待看 $it 集" } ?: "已看 ${entry.record.watchedEpisodes} 集"
            Text(progress, color = colors.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
fun DetailScreen(
    item: AnimeItem,
    record: WatchRecord?,
    inlineState: InlineTrailerUiState,
    episodes: List<EpisodeInfo>,
    episodesLoading: Boolean,
    staff: StaffBundle?,
    staffLoading: Boolean,
    onBack: () -> Unit,
    onPlayTrailer: () -> Unit,
    onClosePlayer: () -> Unit,
    onToggleMute: () -> Unit,
    onPlayerFailure: (String) -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    onSelectStatus: (WatchStatus) -> Unit,
    onProgress: (Int) -> Unit,
    onScore: (Int?) -> Unit,
    onRewatch: () -> Unit,
    onSaveNote: (String) -> Unit,
    onMarkEpisode: (Int) -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalFeiyueColors.current
    var summaryExpanded by remember { mutableStateOf(false) }
    var staffExpanded by remember { mutableStateOf(false) }
    var note by remember(record?.note) { mutableStateOf(record?.note.orEmpty()) }
    val resolved = when (inlineState) {
        is InlineTrailerUiState.Playing -> inlineState.activeSource
        is InlineTrailerUiState.Ready -> inlineState.queue.firstOrNull()
        else -> null
    }
    val resolvedBvid = resolved?.bvid ?: item.trailer.bilibiliBvid
    val resolvedEpisode = resolved?.episodeId ?: item.trailer.bilibiliEpisodeId
    val totalEpisodes = record?.totalEpisodes ?: item.episodes
    val watched = record?.watchedEpisodes ?: 0
    val seasonShort = item.season.zh.removeSuffix("番")

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.38f))
                .clickable(onClick = onBack),
        )
        GlassSurface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .pointerInput(onBack) {
                    var totalDy = 0f
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (totalDy > 140f) onBack()
                            totalDy = 0f
                        },
                        onVerticalDrag = { _, dragAmount -> totalDy += dragAmount },
                    )
                },
            shape = RoundedCornerShape(22.dp),
            strong = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 20.dp),
            ) {
                InlineTrailerHeader(
                    item = item,
                    state = inlineState,
                    onPlayClick = onPlayTrailer,
                    onClosePlayer = onClosePlayer,
                    onToggleMute = onToggleMute,
                    onPlayerFailure = onPlayerFailure,
                    onFullscreenChanged = onFullscreenChanged,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    item.displayTitle,
                    color = colors.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                if (item.titleJa.isNotBlank() && item.titleJa != item.titleCn) {
                    Text(
                        item.titleJa,
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
                Text(
                    listOf(
                        "${item.seasonYear} $seasonShort",
                        WeekdayParser.zhLabel(item.airWeekday),
                        totalEpisodes?.let { "全 $it 话" } ?: "集数未定",
                        item.score?.let { "Bangumi ${String.format(Locale.US, "%.1f", it)}" },
                    ).filterNotNull().joinToString(" · "),
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RestoredChip("播放预告", true, onClick = onPlayTrailer)
                    RestoredChip(if (resolvedBvid.isNullOrBlank()) "去 B 站搜索" else "去 B 站看官方 PV", false) {
                        UsageLogger.logBilibiliPvPlayback(
                            videoId = resolvedBvid
                                ?: resolvedEpisode?.takeIf { it > 0 }?.let { "ep$it" }
                                ?: resolved?.videoKey
                                ?: item.trailer.youtubeId
                                ?: item.id,
                            event = BilibiliPvPlaybackEvent.OPEN_EXTERNAL,
                            title = item.displayTitle,
                        )
                        val searchTitle = com.scarletia.feiyuefanlu.domain.FeedText.coreAnimeTitle(item.displayTitle)
                            .ifBlank { item.displayTitle }
                        val web = resolvedBvid?.let { "https://www.bilibili.com/video/$it" }
                            ?: item.trailer.bilibiliWebUrl
                            ?: "https://search.bilibili.com/all?keyword=${java.net.URLEncoder.encode("$searchTitle PV", "UTF-8")}"
                        openExternalUrl(context, item.trailer.bilibiliAppUrl, web)
                    }
                }
                if (inlineState is InlineTrailerUiState.Unavailable) {
                    Text(
                        "暂无匹配预告",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text("追番状态", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WatchStatus.entries.forEach { st ->
                        RestoredChip(st.zh, record?.status == st) { onSelectStatus(st) }
                    }
                }
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RestoredChip("-", false) { onProgress(-1) }
                    Text("$watched / ${totalEpisodes ?: "?"}", color = colors.textPrimary, fontWeight = FontWeight.Bold)
                    RestoredChip("+1", true) { onProgress(1) }
                    RestoredChip("满集", false) { onMarkEpisode(totalEpisodes ?: watched) }
                }
                if (totalEpisodes != null && totalEpisodes > 0) {
                    Spacer(Modifier.height(12.dp))
                    Text("集数菜单", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (1..totalEpisodes).chunked(6).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { ep ->
                                    Box(Modifier.weight(1f)) {
                                        RestoredChip("$ep", watched >= ep) { onMarkEpisode(ep) }
                                    }
                                }
                                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("个人评分", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (1..10).forEach { score ->
                        RestoredChip("$score", record?.score == score) {
                            onScore(if (record?.score == score) null else score)
                        }
                    }
                }
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("二刷 ${record?.rewatchCount ?: 0}", color = colors.textPrimary)
                    RestoredChip("+1 二刷", true, onClick = onRewatch)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 500) note = it },
                    placeholder = { Text("一句话短评") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
                Box(Modifier.padding(horizontal = 16.dp)) {
                    RestoredChip("保存短评", true, onClick = { onSaveNote(note) })
                }
                if (item.summary.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text("剧情简介", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                    Text(
                        item.summary,
                        color = colors.textSecondary,
                        fontSize = 13.sp,
                        maxLines = if (summaryExpanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    Text(
                        if (summaryExpanded) "收起" else "展开全部",
                        color = colors.accent,
                        modifier = Modifier.padding(horizontal = 16.dp).clickable { summaryExpanded = !summaryExpanded },
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("制作人员", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
                when {
                    staffLoading -> Text("正在取回制作人员…", color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                    staff == null || staff.groups.isEmpty() -> Text("暂时没有制作人员名单。", color = colors.textSecondary, modifier = Modifier.padding(16.dp))
                    else -> {
                        val groups = if (staffExpanded) staff.groups else staff.primaryGroups.ifEmpty { staff.groups.take(6) }
                        groups.forEach { group ->
                            Text(group.label, color = colors.accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                            Text(group.credits.joinToString("、") { it.name }, color = colors.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        if (staff.groups.size > groups.size || staffExpanded) {
                            Text(
                                if (staffExpanded) "收起完整名单" else "展开完整名单",
                                color = colors.accent,
                                modifier = Modifier.padding(16.dp).clickable { staffExpanded = !staffExpanded },
                            )
                        }
                    }
                }
                if (item.tags.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item.tags.take(8).forEach { RestoredChip(it, false) {} }
                    }
                }
                item.officialSite?.takeIf { it.isNotBlank() }?.let { site ->
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        RestoredChip("官方网站", false) { openExternalUrl(context, site) }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    connectivity: String?,
    testing: Boolean,
    onBack: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onIncludePlanChange: (Boolean) -> Unit,
    onSaveNetwork: (NetworkSettings) -> Unit,
    onTestConnectivity: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    val colors = LocalFeiyueColors.current
    var coverMirror by remember(settings.network.customCoverBase) { mutableStateOf(settings.network.customCoverBase) }
    var apiMirror by remember(settings.network.customApiBase) { mutableStateOf(settings.network.customApiBase) }
    var network by remember(settings.network) { mutableStateOf(settings.network) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = colors.textPrimary)
            }
            Text("轻设置", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text("外观", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { RestoredChip(it.zh, settings.themeMode == it) { onThemeModeChange(it) } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("触感反馈", color = colors.textPrimary)
            Switch(checked = settings.haptics, onCheckedChange = onHapticsChange)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("统计包含「想看」", color = colors.textPrimary)
            Switch(checked = settings.includePlanStats, onCheckedChange = onIncludePlanChange)
        }
        Text("网络与镜像", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
        DataSourceMode.entries.forEach { mode ->
            RestoredChip(mode.zh, network.dataSourceMode == mode) { network = network.copy(dataSourceMode = mode) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("自动切换（推荐）", color = colors.textPrimary)
            Switch(checked = network.autoFailover, onCheckedChange = { network = network.copy(autoFailover = it) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("阿里 DoH（失败回退系统 DNS）", color = colors.textPrimary)
            Switch(checked = network.dohEnabled, onCheckedChange = { network = network.copy(dohEnabled = it) })
        }
        OutlinedTextField(apiMirror, { apiMirror = it }, label = { Text("自定义 Bangumi API 镜像 URL") }, placeholder = { Text("https://api.chii.in") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(coverMirror, { coverMirror = it }, label = { Text("自定义封面镜像 URL") }, placeholder = { Text("https://lain.chii.in") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        RestoredChip("保存镜像", true) {
            onSaveNetwork(network.copy(customApiBase = apiMirror, customCoverBase = coverMirror))
        }
        RestoredChip(if (testing) "测试中…" else "测试连通性", false, onClick = onTestConnectivity)
        connectivity?.let { Text(it, color = colors.textSecondary, fontSize = 12.sp) }
        Text("本地数据备份", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RestoredChip("导出备份", true, onClick = onExportBackup)
            RestoredChip("导入备份", false, onClick = onImportBackup)
        }
        Text("使用日志与诊断", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
        UsageLogExportCard(useTextExtension = true)
        Text("绯月番录 · Scarletia", color = colors.textMuted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeasonPickerSheet(seasons: List<SeasonRef>, selected: SeasonRef, onSelect: (SeasonRef) -> Unit, onDismiss: () -> Unit) {
    val colors = LocalFeiyueColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surfaceElevated) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
            Text("选择季度", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            seasons.forEach { ref ->
                RestoredChip(ref.label, ref == selected) { onSelect(ref); onDismiss() }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(
    filters: SeasonFilters,
    onChange: (SeasonFilters) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalFeiyueColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surfaceElevated) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("筛选与排序", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("排序", color = colors.textSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(SeasonSort.HEAT, SeasonSort.SCORE, SeasonSort.DATE, SeasonSort.WEEKDAY).forEach {
                    RestoredChip(it.zh, filters.sort == it || (it == SeasonSort.DATE && filters.sort == SeasonSort.PREMIERE)) {
                        onChange(filters.copy(sort = it))
                    }
                }
            }
            Text("类型", color = colors.textSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GenreCatalog.filters.forEach { g ->
                    RestoredChip(g, g in filters.genres) {
                        val next = filters.genres.toMutableSet()
                        if (!next.add(g)) next.remove(g)
                        onChange(filters.copy(genres = next))
                    }
                }
            }
            Text("观看状态", color = colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "全部", "unmarked" to "未标记", WatchStatus.WATCHING.storage to "在追", WatchStatus.PLAN.storage to "想看").forEach { (k, label) ->
                    RestoredChip(label, filters.watchFilter == k) { onChange(filters.copy(watchFilter = k)) }
                }
            }
            RestoredChip("仅看有官方 PV", filters.hasPvOnly) { onChange(filters.copy(hasPvOnly = !filters.hasPvOnly)) }
            RestoredChip("重置", false, onClick = onReset)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun SearchOverlay(
    query: String,
    history: List<String>,
    results: List<AnimeItem>,
    crossSeason: Boolean,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onToggleCross: (Boolean) -> Unit,
    onHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpen: (AnimeItem) -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalFeiyueColors.current
    Column(
        Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.96f)).statusBarsPadding().imePadding().padding(16.dp),
    ) {
        OutlinedTextField(query, onQuery, modifier = Modifier.fillMaxWidth(), placeholder = { Text("搜番名、原名或制作公司…") }, singleLine = true)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RestoredChip("搜索当前季", !crossSeason) { onToggleCross(false); onSubmit() }
            RestoredChip("跨季搜索", crossSeason) { onToggleCross(true); onSubmit() }
            RestoredChip("关闭", false, onClick = onClose)
        }
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                history.forEach { RestoredChip(it, false) { onHistory(it) } }
                RestoredChip("清空", false, onClick = onClearHistory)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (query.isNotBlank() && results.isEmpty()) {
            RestoredEmptyState("没找到和「$query」相关的番剧。", "换个中文译名或日文原名试试。")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(results, key = { it.id }) { item ->
                    Text(item.displayTitle, color = colors.textPrimary, modifier = Modifier.fillMaxWidth().clickable { onOpen(item) }.padding(8.dp))
                }
            }
        }
    }
}

@Composable
fun ImportModeDialog(
    onMerge: () -> Unit,
    onReplace: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导入备份") },
        text = { Text("请选择合并导入或覆盖导入。覆盖会替换当前全部追番记录。") },
        confirmButton = { TextButton(onClick = onMerge) { Text("合并导入") } },
        dismissButton = { TextButton(onClick = onReplace) { Text("覆盖导入") } },
    )
}

@Composable
fun ConfirmReplaceDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认覆盖导入？") },
        text = { Text("将清空现有追番记录并写入备份。失败时会回滚，不会破坏本地数据。") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("覆盖导入") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// Frame-clock gaps, not GPU timings. Emit one summary per gesture including its fling.
@Composable
private fun TrackSeasonScroll(grid: LazyGridState) {
    val view = LocalView.current
    LaunchedEffect(grid, view) {
        snapshotFlow { grid.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) return@collect
            val hz = view.display?.refreshRate?.takeIf { it > 0f } ?: 60f
            val thresholdNs = (1_500_000_000.0 / hz).toLong()
            var previous = withFrameNanos { it }
            var worstNs = 0L
            var intervals = 0
            var slow = 0
            var longGaps = 0
            while (grid.isScrollInProgress) {
                val now = withFrameNanos { it }
                val delta = now - previous
                previous = now
                intervals++
                if (delta > thresholdNs) slow++
                if (delta >= 32_000_000L) longGaps++
                worstNs = maxOf(worstNs, delta)
            }
            if (intervals >= 2) {
                UsageLogger.log(UsageLogCategory.APP, "season_scroll", mapOf(
                    "displayHz" to hz, "intervals" to intervals,
                    "over1_5Periods" to slow, "gaps32ms" to longGaps,
                    "maxGapMs" to worstNs / 1_000_000.0,
                ))
            }
        }
    }
}
