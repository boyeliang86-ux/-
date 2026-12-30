package com.scarletia.feiyuefanlu.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.FeedItem
import com.scarletia.feiyuefanlu.domain.FeedLoadState
import com.scarletia.feiyuefanlu.domain.TrailerFilterEngine
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.ui.components.GlassSurface
import com.scarletia.feiyuefanlu.ui.components.PageHeader
import com.scarletia.feiyuefanlu.ui.components.RestoredChip
import com.scarletia.feiyuefanlu.ui.components.RestoredEmptyState
import com.scarletia.feiyuefanlu.ui.components.bottomDockClearance
import com.scarletia.feiyuefanlu.ui.components.openExternalUrl
import com.scarletia.feiyuefanlu.ui.components.toLandscapeCoverData
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeCoverCard
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeRatio
import com.scarletia.feiyuefanlu.ui.landscape.PortraitFallback
import com.scarletia.feiyuefanlu.ui.theme.LocalFeiyueColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TrailerHubScreen(
    seasonLabel: String,
    section: String,
    feedFilter: String,
    trailerFilter: String,
    feedState: FeedLoadState,
    seasonItems: List<AnimeItem>,
    watchRecords: List<WatchRecord>,
    onSection: (String) -> Unit,
    onFeedFilter: (String) -> Unit,
    onTrailerFilter: (String) -> Unit,
    onRefresh: () -> Unit,
    onMarkSeen: () -> Unit,
    onOpenFeed: (FeedItem) -> Unit,
    onOpenDetail: (AnimeItem) -> Unit,
    onPlayTrailer: (AnimeItem) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        PageHeader(eyebrow = "官方预告", title = seasonLabel)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            RestoredChip("动态", section == "动态") { onSection("动态") }
            RestoredChip("本季预告", section == "本季预告") { onSection("本季预告") }
        }
        Spacer(Modifier.height(8.dp))
        if (section == "动态") {
            FeedTimelineScreen(
                feedState = feedState,
                filter = feedFilter,
                onFilter = onFeedFilter,
                onRefresh = onRefresh,
                onMarkSeen = onMarkSeen,
                onOpenFeed = onOpenFeed,
            )
        } else {
            SeasonTrailerScreen(
                items = seasonItems,
                records = watchRecords,
                filter = trailerFilter,
                onFilter = onTrailerFilter,
                onOpenDetail = onOpenDetail,
                onPlayTrailer = onPlayTrailer,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedTimelineScreen(
    feedState: FeedLoadState,
    filter: String,
    onFilter: (String) -> Unit,
    onRefresh: () -> Unit,
    onMarkSeen: () -> Unit,
    onOpenFeed: (FeedItem) -> Unit,
) {
    val colors = LocalFeiyueColors.current
    val items = remember(feedState.snapshot.items, filter) {
        feedState.snapshot.items.filter { item ->
            when (filter) {
                "X" -> item.source.zh == "X"
                "B站" -> item.source.zh == "B站"
                "YouTube" -> item.source.zh == "YouTube"
                "预告" -> item.kind.zh == "预告"
                "情报" -> item.kind.zh == "情报"
                else -> true
            }
        }
    }
    val listState = rememberLazyListState()
    val nearTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 12 }
    }
    val displayUnread = when {
        feedState.unread <= 0 -> 0
        nearTop -> 0
        else -> feedState.unread
    }
    LaunchedEffect(nearTop, feedState.unread) {
        if (nearTop && feedState.unread > 0) onMarkSeen()
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            listOf("全部", "X", "B站", "YouTube", "预告", "情报").forEach { f ->
                RestoredChip(f, filter == f) { onFilter(f) }
            }
        }
        Spacer(Modifier.height(8.dp))
        feedState.snapshot.sources.forEach { st ->
            val line = if (st.ok) {
                "${st.source.zh} · 已更新 ${st.count} 条 · ${st.message}"
            } else {
                "${st.source.zh} 来源暂时不可用 · ${st.message}"
            }
            Text(
                line,
                color = if (st.ok) colors.textMuted else colors.accent,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp),
            )
        }
        if (displayUnread > 0) {
            Text(
                "有 $displayUnread 条新动态",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.accent)
                    .clickable {
                        onMarkSeen()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        PullToRefreshBox(
            isRefreshing = feedState.refreshing || feedState.loading,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                feedState.loading && items.isEmpty() -> RestoredEmptyState(
                    "正在追踪最新预告与情报…",
                    "会同时查看 B 站、YouTube 和 X。",
                )
                items.isEmpty() -> RestoredEmptyState(
                    feedState.error ?: "这一栏暂时没有动态。",
                    "下拉可以再追踪一次。失败的来源会单独标明，不会整页空白。",
                    action = "重新追踪",
                    onAction = onRefresh,
                )
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomDockClearance()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items, key = { it.id }) { item ->
                        FeedCard(item = item, onOpen = { onOpenFeed(item) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedCard(item: FeedItem, onOpen: () -> Unit) {
    val colors = LocalFeiyueColors.current
    val context = LocalContext.current
    val cover = item.coverUrl.ifBlank { item.relatedCoverUrl.orEmpty() }
    GlassSurface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                LandscapeCoverCard(
                    data = remember(item) {
                        com.scarletia.feiyuefanlu.ui.landscape.LandscapeCoverData(
                            id = item.id,
                            title = item.title,
                            coverUrl = cover.takeIf { it.isNotBlank() },
                            trailerThumbnailUrl = cover.takeIf { it.isNotBlank() },
                            youtubeId = item.youtubeId,
                            bilibiliBvid = item.bilibiliBvid,
                        )
                    },
                    ratio = LandscapeRatio.WIDE_16_9,
                    title = null,
                    subtitle = null,
                    badges = emptyList(),
                    fallback = PortraitFallback.BLURRED_BACKDROP,
                    showScrim = false,
                    modifier = Modifier.width(132.dp),
                )
                Text(
                    "${item.kind.zh} · ${item.source.zh}",
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xAD0B0B0D))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                val time = if (item.publishedAt > 0) {
                    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(item.publishedAt))
                } else ""
                val related = item.relatedTitle?.let { "关联 $it" } ?: "未关联到本季番剧"
                val meta = listOf(item.author, time, related).filter { it.isNotBlank() }.joinToString(" · ")
                Text(meta, color = colors.textMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RestoredChip(if (item.youtubeId != null) "播放" else "打开", selected = true, onClick = onOpen)
                    RestoredChip("原平台", selected = false) { openExternalUrl(context, item.url) }
                }
            }
        }
    }
}

@Composable
private fun SeasonTrailerScreen(
    items: List<AnimeItem>,
    records: List<WatchRecord>,
    filter: String,
    onFilter: (String) -> Unit,
    onOpenDetail: (AnimeItem) -> Unit,
    onPlayTrailer: (AnimeItem) -> Unit,
) {
    val filtered = remember(items, filter, records) { TrailerFilterEngine.apply(items, filter, records) }
    Column(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            listOf("全部", "热门", "未看", "想看").forEach { f ->
                RestoredChip(f, filter == f) { onFilter(f) }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (filtered.isEmpty()) {
            RestoredEmptyState("这季暂时还没放出官方预告。", "可以先收进「想看」，等后续更新。")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomDockClearance()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filtered, key = { it.id }) { anime ->
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenDetail(anime) },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column {
                            LandscapeCoverCard(
                                data = remember(anime) { anime.toLandscapeCoverData() },
                                ratio = LandscapeRatio.WIDE_16_9,
                                title = null,
                                subtitle = null,
                                badges = emptyList(),
                                fallback = PortraitFallback.BLURRED_BACKDROP,
                                showScrim = false,
                                enableRemoteEnrichment = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Column(Modifier.padding(12.dp)) {
                                Text(anime.displayTitle, color = LocalFeiyueColors.current.textPrimary, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(8.dp))
                                RestoredChip("播放预告", selected = true) { onPlayTrailer(anime) }
                            }
                        }
                    }
                }
            }
        }
    }
}
