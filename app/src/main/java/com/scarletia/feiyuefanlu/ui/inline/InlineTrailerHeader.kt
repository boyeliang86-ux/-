package com.scarletia.feiyuefanlu.ui.inline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.ui.components.toLandscapeCoverData
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeDetailHeader
import com.scarletia.feiyuefanlu.ui.landscape.LandscapeRatio
import com.scarletia.feiyuefanlu.ui.landscape.PortraitFallback
import kotlinx.coroutines.delay

@Composable
fun InlineTrailerHeader(
    item: AnimeItem,
    state: InlineTrailerUiState,
    onPlayClick: () -> Unit,
    onClosePlayer: () -> Unit,
    onToggleMute: () -> Unit,
    onPlayerFailure: (String) -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val coverData = remember(item) { item.toLandscapeCoverData() }
    val playing = state is InlineTrailerUiState.Playing || state is InlineTrailerUiState.SwitchingFallback
    var controlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(playing, controlsVisible) {
        if (playing && controlsVisible) {
            delay(3000)
            controlsVisible = false
        }
    }

    LandscapeDetailHeader(
        data = coverData,
        ratio = LandscapeRatio.WIDE_16_9,
        title = null,
        subtitle = null,
        badges = emptyList(),
        fallback = PortraitFallback.SIDE_BLENDED,
        showScrim = false,
        enableRemoteEnrichment = true,
        applyStatusBarPadding = false,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !playing, onClick = onPlayClick),
        overlay = {
            when (state) {
                is InlineTrailerUiState.Playing -> {
                    InlineTrailerPlayer(
                        playable = state.activeSource,
                        isMuted = state.isMuted,
                        onReady = {},
                        onFailure = onPlayerFailure,
                        onFullscreenChanged = onFullscreenChanged,
                        onToggleMute = onToggleMute,
                        modifier = Modifier.matchParentSize().clickable { controlsVisible = true },
                    )
                    if (state.activeSource.kind == InlineSourceKind.YOUTUBE) {
                        InlinePlayerControls(
                            isMuted = state.isMuted,
                            onClose = onClosePlayer,
                            onToggleMute = onToggleMute,
                            onToggleFullscreen = { onFullscreenChanged(!state.isFullscreen) },
                            visible = controlsVisible,
                        )
                    } else {
                        Text(
                            "关闭",
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .clickable(onClick = onClosePlayer)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                is InlineTrailerUiState.SwitchingFallback -> {
                    Box(Modifier.matchParentSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                    }
                }
                else -> {
                    val resolving = state is InlineTrailerUiState.Resolving
                    val unavailable = state is InlineTrailerUiState.Unavailable
                    val playRequested = (state as? InlineTrailerUiState.Resolving)?.playRequested == true
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = if (unavailable) 0.35f else 0.55f))
                            .clickable(enabled = !unavailable, onClick = onPlayClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (resolving && playRequested) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        } else {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "播放预告", tint = Color.White)
                        }
                    }
                    if (resolving && !playRequested) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.align(Alignment.Center).size(22.dp),
                        )
                    }
                }
            }
        },
    )
}
