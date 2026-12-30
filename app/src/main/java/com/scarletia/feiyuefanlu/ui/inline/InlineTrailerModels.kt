package com.scarletia.feiyuefanlu.ui.inline

enum class InlineSourceKind { BILIBILI_DIRECT, BILIBILI_NAME_SEARCH, YOUTUBE }

data class InlinePlayable(
    val kind: InlineSourceKind,
    val embedUrl: String,
    val videoKey: String,
    val title: String? = null,
    val externalUrl: String? = null,
    val bvid: String? = null,
    val episodeId: Int? = null,
)

data class InlineTrailerConfig(
    val priority: List<InlineSourceKind> = listOf(
        InlineSourceKind.BILIBILI_DIRECT,
        InlineSourceKind.BILIBILI_NAME_SEARCH,
        InlineSourceKind.YOUTUBE,
    ),
    val directResolveTimeoutMs: Long = 12_000,
    val nameSearchTimeoutMs: Long = 15_000,
    val overallResolveTimeoutMs: Long = 20_000,
    val playerStartTimeoutMs: Long = 12_000,
    val memoryTtlMs: Long = 30 * 60_000,
    val maxNameSearchAlternatives: Int = 3,
    val startMuted: Boolean = false,
)

sealed interface InlineTrailerUiState {
    val animeId: String

    data class Resolving(override val animeId: String, val playRequested: Boolean = false) : InlineTrailerUiState

    data class Ready(
        override val animeId: String,
        val queue: List<InlinePlayable>,
        val playRequested: Boolean = false,
    ) : InlineTrailerUiState

    data class Playing(
        override val animeId: String,
        val activeSource: InlinePlayable,
        val fallbackQueue: List<InlinePlayable>,
        val isMuted: Boolean,
        val isFullscreen: Boolean = false,
        val isBuffering: Boolean = true,
    ) : InlineTrailerUiState

    data class SwitchingFallback(
        override val animeId: String,
        val failed: InlinePlayable,
        val fallbackQueue: List<InlinePlayable>,
        val reason: String,
        val isMuted: Boolean,
        val isFullscreen: Boolean,
    ) : InlineTrailerUiState

    data class Unavailable(
        override val animeId: String,
        val message: String = "暂时没有可播放的预告",
    ) : InlineTrailerUiState
}
