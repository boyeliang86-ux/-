package com.scarletia.feiyuefanlu.bilibilipv

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** 源切换条：在原有源与「B 站按名搜索 PV」之间切换。 */
@Composable
fun TrailerSourceSwitcherBar(
    state: MultiSourceTrailerState,
    onSelect: (TrailerSourceType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.sources.forEach { type ->
            val st = state.states[type]
            val suffix = when (st) {
                is SourceState.NotFound -> "（无）"
                is SourceState.Failed -> "（失败）"
                else -> ""
            }
            FilterChip(
                selected = state.selected == type,
                onClick = { onSelect(type) },
                label = { Text(type.label + suffix) },
            )
        }
    }
}

/**
 * 多源预告片区域示例：切换条 + 当前源内容。
 *
 * @param existingPlayer 原有源的播放 UI（直接复用主工程现有的预告片播放组件，不改动它）。
 *   参数为解析出的原有源结果。
 */
@Composable
fun MultiSourceTrailerSection(
    request: TrailerRequest,
    modifier: Modifier = Modifier,
    resolver: TrailerSourceResolver = remember { TrailerSourceResolver.default() },
    onOpenExternal: ((String) -> Unit)? = null,
    existingPlayer: @Composable (ResolvedTrailer) -> Unit,
) {
    val state by resolver.state.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(request.query.cacheKey(), request.existing) {
        resolver.open(request)
    }
    val s = state ?: return
    Column(modifier = modifier) {
        TrailerSourceSwitcherBar(state = s, onSelect = { type -> scope.launch { resolver.select(type) } })
        when (val cur = s.current) {
            is SourceState.Ready -> {
                val t = cur.trailer
                if (t.type == TrailerSourceType.BILIBILI_NAME_SEARCH || t.type == TrailerSourceType.EXISTING_BILIBILI_DIRECT) {
                    BilibiliPvPlayer(
                        bvid = t.bvid,
                        embedUrl = t.embedUrl,
                        onOpenExternal = onOpenExternal,
                    )
                    if (t.type == TrailerSourceType.BILIBILI_NAME_SEARCH && t.title != null) {
                        Text(
                            text = t.title,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    existingPlayer(t)
                }
            }
            is SourceState.Loading -> Text("正在查找预告片…", modifier = Modifier.padding(12.dp))
            is SourceState.NotFound -> FallbackHint(
                text = "该来源没有找到预告片",
                showBilibili = s.selected != TrailerSourceType.BILIBILI_NAME_SEARCH,
                onUseBilibili = { scope.launch { resolver.select(TrailerSourceType.BILIBILI_NAME_SEARCH) } },
                onRetry = { scope.launch { resolver.retry() } },
            )
            is SourceState.Failed -> FallbackHint(
                text = if (cur.riskControlled) "B 站搜索暂时受限，请稍后重试" else "加载失败：" + cur.message,
                showBilibili = s.selected != TrailerSourceType.BILIBILI_NAME_SEARCH,
                onUseBilibili = { scope.launch { resolver.select(TrailerSourceType.BILIBILI_NAME_SEARCH) } },
                onRetry = { scope.launch { resolver.retry() } },
            )
            SourceState.Idle -> Unit
        }
    }
}

@Composable
private fun FallbackHint(
    text: String,
    showBilibili: Boolean,
    onUseBilibili: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(modifier = Modifier.padding(12.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showBilibili) {
                OutlinedButton(onClick = onUseBilibili) { Text("改用 B 站按名搜索 PV") }
            }
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}
