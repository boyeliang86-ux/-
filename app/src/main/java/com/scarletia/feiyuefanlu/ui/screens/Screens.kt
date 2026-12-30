package com.scarletia.feiyuefanlu.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scarletia.feiyuefanlu.data.settings.AppSettings
import com.scarletia.feiyuefanlu.data.settings.NetworkSettings
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.FeedLoadState
import com.scarletia.feiyuefanlu.domain.SeasonFilters
import com.scarletia.feiyuefanlu.domain.SeasonRef
import com.scarletia.feiyuefanlu.domain.SeasonSort
import com.scarletia.feiyuefanlu.domain.StatsCalculator
import com.scarletia.feiyuefanlu.domain.ThemeMode
import com.scarletia.feiyuefanlu.domain.TrailerFilterEngine
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.domain.WeekdayParser
import com.scarletia.feiyuefanlu.ui.components.EmptyStateView
import com.scarletia.feiyuefanlu.ui.components.FeiyuePillButton
import com.scarletia.feiyuefanlu.ui.components.StatusBadge
import com.scarletia.feiyuefanlu.ui.components.openExternalUrl
import com.scarletia.feiyuefanlu.ui.components.toLandscapeCoverData
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeCoverCard
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeDetailHeader
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeRatio
import com.scarletia.feiyuefanlu.ui.landscape.PortraitFallback
import com.scarletia.feiyuefanlu.ui.theme.LocalFeiyueColors
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLogExportCard
import com.scarletia.feiyuefanlu.usagelog.UsageLogger

@Composable
fun SeasonScreen(
    seasons: List<SeasonRef>,
    selectedSeason: SeasonRef,
    items: List<AnimeItem>,
    filters: SeasonFilters,
    watchRecords: Map<String, WatchRecord>,
    onSelectSeason: (SeasonRef) -> Unit,
    onQueryChange: (String) -> Unit,
    onWeekdayToggle: (Int?) -> Unit,
    onSortChange: (SeasonSort) -> Unit,
    onOpenDetail: (AnimeItem) -> Unit,
    onPlayTrailer: (AnimeItem) -> Unit,
    onQuickWatch: (AnimeItem) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalFeiyueColors.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column {
                Text("绯月番录", color = colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("每一季好番，都有处安放。", color = colors.textSecondary, fontSize = 12.sp)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Default.Settings, contentDescription = "设置", tint = colors.textPrimary)
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            seasons.forEach { ref ->
                FeiyuePillButton(
                    text = ref.label,
                    primary = ref == selectedSeason,
                    onClick = { onSelectSeason(ref) },
                )
            }
            SeasonSort.entries.forEach { sort ->
                FeiyuePillButton(
                    text = sort.zh,
                    primary = filters.sort == sort,
                    onClick = { onSortChange(sort) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = filters.query,
            onValueChange = onQueryChange,
            singleLine = true,
            placeholder = { Text("搜索番剧名、制作公司、标签…") },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            FeiyuePillButton(
                text = "全部",
                primary = filters.weekday == null,
                onClick = { onWeekdayToggle(null) },
            )
            (1..7).forEach { day ->
                FeiyuePillButton(
                    text = WeekdayParser.label(day),
                    primary = filters.weekday == day,
                    onClick = { onWeekdayToggle(day) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        if (items.isEmpty()) {
            EmptyStateView(title = "暂无匹配的新番", subtitle = "试试切换季度或清空筛选条件。")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 300.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { item ->
                    val rec = watchRecords[item.id]
                    val coverData = remember(item) { item.toLandscapeCoverData() }
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                            .clickable { onOpenDetail(item) }
                            .padding(10.dp),
                    ) {
                        Box {
                            LandscapeCoverCard(
                                data = coverData,
                                ratio = LandscapeRatio.WIDE_16_9,
                                title = null,
                                subtitle = null,
                                badges = emptyList(),
                                fallback = PortraitFallback.BLURRED_BACKDROP,
                                showScrim = false,
                                enableRemoteEnrichment = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (rec != null) {
                                StatusBadge(
                                    status = rec.status,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp),
                                )
                            }
                            if (item.trailer.hasAnyPlayable) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.Black.copy(alpha = 0.68f))
                                        .clickable { onPlayTrailer(item) },
                                ) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "播放预告",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = item.displayTitle,
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "${WeekdayParser.label(item.airWeekday)} · ${item.platform} · 热度 ${item.heat}",
                                color = colors.textMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (rec == null) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "+ 追番",
                                    color = colors.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onQuickWatch(item) },
                                )
                            }
                        }
                    }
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
) {
    val colors = LocalFeiyueColors.current
    var selectedStatus by remember { mutableStateOf(WatchStatus.WATCHING) }
    val counts = remember(records) { records.groupingBy { it.status }.eachCount() }
    val filtered = remember(records, selectedStatus) { records.filter { it.status == selectedStatus } }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "追番",
            color = colors.textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            WatchStatus.entries.forEach { status ->
                FeiyuePillButton(
                    text = "${status.zh} ${counts[status] ?: 0}",
                    primary = selectedStatus == status,
                    onClick = { selectedStatus = status },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            EmptyStateView(title = "「${selectedStatus.zh}」还没有作品", subtitle = "去新番页挑几部喜欢的加进来吧。")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.animeId }) { rec ->
                    val coverData = remember(rec) { rec.toLandscapeCoverData() }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                    ) {
                        LandscapeCoverCard(
                            data = coverData,
                            ratio = LandscapeRatio.WIDE_16_9,
                            title = null,
                            subtitle = null,
                            badges = emptyList(),
                            fallback = PortraitFallback.TOP_BIASED_CROP,
                            showScrim = false,
                            enableRemoteEnrichment = false,
                            modifier = Modifier.width(132.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                rec.title,
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            val epTotal = rec.totalEpisodes?.toString() ?: "?"
                            Text(
                                "已看 ${rec.watchedEpisodes} / $epTotal 话",
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FeiyuePillButton(text = "+1 话", primary = true, onClick = { onIncrement(rec.animeId, 1) })
                                FeiyuePillButton(text = "-1", onClick = { onIncrement(rec.animeId, -1) })
                                FeiyuePillButton(text = "移除", onClick = { onDelete(rec.animeId) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FeedScreen(
    seasonItems: List<AnimeItem>,
    watchRecords: List<WatchRecord>,
    feedState: FeedLoadState,
    onPlayTrailer: (AnimeItem) -> Unit,
    onOpenDetail: (AnimeItem) -> Unit,
) {
    val colors = LocalFeiyueColors.current
    var trailerFilter by remember { mutableStateOf("全部") }
    val trailerList = remember(seasonItems, trailerFilter, watchRecords) {
        TrailerFilterEngine.apply(seasonItems, trailerFilter, watchRecords)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "本季预告与动态",
            color = colors.textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            listOf("全部", "热门", "在追", "想看").forEach { f ->
                FeiyuePillButton(
                    text = f,
                    primary = trailerFilter == f,
                    onClick = { trailerFilter = f },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        when (feedState) {
            FeedLoadState.Loading -> EmptyStateView("正在追踪最新预告与情报…", "会同时查看 B 站、YouTube 和 X。")
            is FeedLoadState.Error -> EmptyStateView("动态加载失败", feedState.message)
            is FeedLoadState.Ready -> {
                if (trailerList.isEmpty()) {
                    EmptyStateView("这季或这部作品暂时还没放出官方预告。", "可以先收进「想看」，等后续更新。")
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(trailerList, key = { it.id }) { anime ->
                            val coverData = remember(anime) { anime.toLandscapeCoverData() }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                                    .clickable { onOpenDetail(anime) }
                                    .padding(10.dp),
                            ) {
                                LandscapeCoverCard(
                                    data = coverData,
                                    ratio = LandscapeRatio.WIDE_16_9,
                                    title = null,
                                    subtitle = null,
                                    badges = emptyList(),
                                    fallback = PortraitFallback.BLURRED_BACKDROP,
                                    showScrim = false,
                                    enableRemoteEnrichment = false,
                                    modifier = Modifier.width(140.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        anime.displayTitle,
                                        color = colors.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    FeiyuePillButton(
                                        text = "播放预告",
                                        primary = true,
                                        onClick = { onPlayTrailer(anime) },
                                    )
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
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    val colors = LocalFeiyueColors.current
    val kpi = remember(records, settings) {
        StatsCalculator.computeKpi(records, settings.includePlanStats, settings.defaultDurationMin)
    }
    val genres = remember(records) { StatsCalculator.topGenres(records) }
    val calendar = remember(records) { StatsCalculator.weeklyCalendar(records) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("你的追番画像", color = colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard("总追番", "${kpi.totalCount}", Modifier.weight(1f))
            StatCard("在追", "${kpi.watchingCount}", Modifier.weight(1f))
            StatCard("累计话数", "${kpi.totalEpisodesWatched}", Modifier.weight(1f))
            StatCard("时长(h)", String.format("%.1f", kpi.totalHours), Modifier.weight(1f))
        }

        if (genres.isNotEmpty()) {
            Text("常看题材", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                genres.forEach { g ->
                    FeiyuePillButton(text = "${g.genre} · ${g.count}", onClick = {})
                }
            }
        }

        Text("每周追番日历", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (calendar.isEmpty()) {
            Text("暂无排期记录", color = colors.textSecondary, fontSize = 13.sp)
        } else {
            calendar.forEach { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .padding(10.dp),
                ) {
                    Text(WeekdayParser.label(entry.weekday), color = colors.accent, fontWeight = FontWeight.Bold)
                    entry.items.forEach { r ->
                        Text("• ${r.title}", color = colors.textPrimary, fontSize = 13.sp)
                    }
                }
            }
        }

        Text("本地数据备份", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeiyuePillButton(text = "导出备份", primary = true, onClick = onExportBackup)
            FeiyuePillButton(text = "导入备份", onClick = onImportBackup)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalFeiyueColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(12.dp))
            .padding(vertical = 12.dp, horizontal = 6.dp),
    ) {
        Text(value, color = colors.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, color = colors.textSecondary, fontSize = 11.sp)
    }
}

@Composable
fun DetailScreen(
    item: AnimeItem,
    record: WatchRecord?,
    onBack: () -> Unit,
    onPlayTrailer: () -> Unit,
    onSelectStatus: (WatchStatus) -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalFeiyueColors.current
    val coverData = remember(item) { item.toLandscapeCoverData() }
    val badges = remember(item) {
        buildList {
            add(item.platform)
            add(WeekdayParser.label(item.airWeekday))
            item.score?.let { add("★ ${String.format("%.1f", it)}") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = colors.textPrimary)
            }
            Text(
                item.displayTitle,
                color = colors.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        LandscapeDetailHeader(
            data = coverData,
            ratio = LandscapeRatio.WIDE_16_9,
            title = item.displayTitle,
            subtitle = item.titleJa.takeIf { it.isNotBlank() && it != item.titleCn },
            badges = badges,
            fallback = PortraitFallback.SIDE_BLENDED,
            showScrim = true,
            enableRemoteEnrichment = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp)),
        )

        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "首播：${item.premiereDate ?: "待定"} · 热度 ${item.heat}",
                color = colors.textMuted,
                fontSize = 12.sp,
            )
            if (item.studios.isNotEmpty()) {
                Text("制作：${item.studios.joinToString(" / ")}", color = colors.textSecondary, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            FeiyuePillButton(text = "播放预告", primary = true, onClick = onPlayTrailer)
            FeiyuePillButton(
                text = "去 B 站看官方 PV",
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

        Spacer(Modifier.height(14.dp))
        Text(
            "追番状态",
            color = colors.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            WatchStatus.entries.forEach { st ->
                FeiyuePillButton(
                    text = st.zh,
                    primary = record?.status == st,
                    onClick = { onSelectStatus(st) },
                )
            }
        }

        if (item.summary.isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            Text(
                "简介",
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                item.summary,
                color = colors.textSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onIncludePlanChange: (Boolean) -> Unit,
    onSaveNetwork: (NetworkSettings) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    val colors = LocalFeiyueColors.current
    var coverMirror by remember(settings.network.customCoverBase) {
        mutableStateOf(settings.network.customCoverBase)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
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

        Text("主题外观", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            ThemeMode.entries.forEach { mode ->
                FeiyuePillButton(
                    text = mode.zh,
                    primary = settings.themeMode == mode,
                    onClick = { onThemeModeChange(mode) },
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("触觉反馈", color = colors.textPrimary, fontSize = 14.sp)
            Switch(checked = settings.haptics, onCheckedChange = onHapticsChange)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("统计包含「想看」", color = colors.textPrimary, fontSize = 14.sp)
            Switch(checked = settings.includePlanStats, onCheckedChange = onIncludePlanChange)
        }

        Text("网络与镜像设置", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Bangumi 只直连。B 站列表、动态和官方 PV 走本地直连。YouTube 与 X 开 VPN 可用，失败会单独标明，不会伪造动态。",
            color = colors.textSecondary,
            fontSize = 12.sp,
        )
        OutlinedTextField(
            value = coverMirror,
            onValueChange = { coverMirror = it },
            singleLine = true,
            label = { Text("自定义封面镜像 URL") },
            placeholder = { Text("https://lain.chii.in") },
            modifier = Modifier.fillMaxWidth(),
        )
        FeiyuePillButton(
            text = "保存网络设置",
            primary = true,
            onClick = { onSaveNetwork(settings.network.copy(customCoverBase = coverMirror)) },
        )

        Text("本地数据备份", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeiyuePillButton(text = "导出备份", primary = true, onClick = onExportBackup)
            FeiyuePillButton(text = "导入备份", onClick = onImportBackup)
        }

        Text("使用日志与诊断", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        UsageLogExportCard(useTextExtension = true)
        Spacer(Modifier.height(16.dp))
    }
}
