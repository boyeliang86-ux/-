package com.scarletia.feiyuefanlu.ui.inline

import com.scarletia.feiyuefanlu.bilibilipv.AnimePvQuery
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliNameSearchTrailerSource
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvUrls
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliWebCookies
import com.scarletia.feiyuefanlu.bilibilipv.TrailerRequest
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.FeedText
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvSearchResult
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class InlineTrailerResolver(
    private val resolveDirect: suspend (AnimeItem) -> AnimeItem,
    private val nameSearch: BilibiliNameSearchTrailerSource,
    private val config: InlineTrailerConfig = InlineTrailerConfig(),
    private val searchOverride: (suspend (AnimePvQuery) -> com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvSearchResult?)? = null,
) {
    private data class Resolved(val queue: List<InlinePlayable>, val search: BilibiliPvSearchResult?)
    private data class CacheEntry(val result: Resolved, val at: Long)
    private val cache = object : LinkedHashMap<String, CacheEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > 64
    }
    private val locks = Array(64) { Mutex() }

    @Volatile
    var lastSearchResult: com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvSearchResult? = null
        private set

    suspend fun resolve(item: AnimeItem, forceRefresh: Boolean = false): List<InlinePlayable> {
        val key = listOf(item.id, item.trailer.bilibiliBvid, item.trailer.bilibiliEpisodeId,
            item.trailer.youtubeId, item.trailer.embedUrl, item.titleCn, item.titleJa, item.aliases, item.premiereDate).joinToString("\u0000")
        val lock = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size]
        return lock.withLock {
            if (!forceRefresh) {
                synchronized(cache) { cache[key] }?.let { entry ->
                    val ttl = if (entry.result.queue.isEmpty()) 120_000L else config.memoryTtlMs
                    if (System.currentTimeMillis() - entry.at in 0L until ttl) {
                        lastSearchResult = entry.result.search
                        return@withLock entry.result.queue
                    }
                }
            }
            lastSearchResult = null
            val result = resolveFresh(item)
            currentCoroutineContext().ensureActive()
            val queue = result.queue
            lastSearchResult = result.search
            synchronized(cache) { cache[key] = CacheEntry(result, System.currentTimeMillis()) }
            if (queue.any { it.kind != InlineSourceKind.YOUTUBE }) {
                runCatching { BilibiliWebCookies.ensureBuvid3() }
            }
            queue
        }
    }

    private suspend fun resolveFresh(item: AnimeItem): Resolved = coroutineScope {
        val nativePlayable = (item.trailer.bilibiliEpisodeId ?: 0) > 0 ||
            !item.trailer.bilibiliBvid.isNullOrBlank()
        val direct = async {
            if (nativePlayable) return@async item
            withTimeoutOrNull(config.directResolveTimeoutMs) {
                runCatching { resolveDirect(item) }.getOrDefault(item)
            } ?: item
        }
        val searchTitle = FeedText.coreAnimeTitle(item.titleCn).ifBlank { FeedText.coreAnimeTitle(item.displayTitle) }
        val alreadyHasBilibili = nativePlayable || item.trailer.hasBilibiliVideo || item.id.startsWith("bili:BV")
        val named = async {
            if (alreadyHasBilibili) {
                null
            } else if (!FeedText.isSearchableAnimeTitle(searchTitle) && !FeedText.isSearchableAnimeTitle(FeedText.coreAnimeTitle(item.titleJa))) {
                null
            } else {
                withTimeoutOrNull(config.nameSearchTimeoutMs) {
                    runCatching {
                        val query = AnimePvQuery(
                            titleCn = searchTitle.ifBlank { item.titleCn },
                            titleJa = FeedText.coreAnimeTitle(item.titleJa).ifBlank { null },
                            aliases = item.aliases,
                            premiereDate = item.premiereDate,
                            animeId = item.id,
                        )
                        searchOverride?.invoke(query) ?: nameSearch.search(TrailerRequest(query))
                    }.getOrNull()
                }
            }
        }
        val resolvedItem = direct.await()
        val namedResult = named.await()
        val queue = mutableListOf<InlinePlayable>()
        val seen = mutableSetOf<String>()

        fun add(playable: InlinePlayable) {
            val dedupe = playable.kind.name + ":" + playable.videoKey
            val video = playable.videoKey
            if (video in seen) return
            seen += video
            queue += playable
        }

        val originalHasNativeBv = alreadyHasBilibili
        // 只有条目自带 BV，或番剧时间线给出的官方 episode，才能作为直链源。
        // 旧的未过滤片名搜索只会塞一个裸 BV，不能进入播放队列，更不能排在硬门槛结果前面。
        val pgcOfficial = !originalHasNativeBv && (resolvedItem.trailer.bilibiliEpisodeId ?: 0) > 0
        val trailer = if (originalHasNativeBv) item.trailer else resolvedItem.trailer
        if (originalHasNativeBv || pgcOfficial) {
            val key = trailer.bilibiliBvid?.takeIf { it.isNotBlank() } ?: "ep${trailer.bilibiliEpisodeId}"
            val embed = when {
                trailer.bilibiliEpisodeId != null && trailer.bilibiliEpisodeId > 0 ->
                    "https://www.bilibili.com/blackboard/webplayer/mbplayer.html?episodeId=${trailer.bilibiliEpisodeId}&page=1&high_quality=1&danmaku=0&autoplay=1&as_wide=1"
                !trailer.bilibiliBvid.isNullOrBlank() ->
                    BilibiliPvUrls.mbPlayer(trailer.bilibiliBvid, autoplay = true, danmaku = false)
                else -> null
            }
            if (embed != null) {
                add(
                    InlinePlayable(
                        kind = InlineSourceKind.BILIBILI_DIRECT,
                        embedUrl = embed,
                        videoKey = key,
                        title = resolvedItem.displayTitle,
                        externalUrl = trailer.bilibiliWebUrl,
                        bvid = trailer.bilibiliBvid,
                        episodeId = trailer.bilibiliEpisodeId,
                    )
                )
            }
        }

        val passed = namedResult?.candidates.orEmpty().filter { it.score != null }
        val best = namedResult?.best?.takeIf { bestCand -> passed.any { it.bvid == bestCand.bvid } }
        val bestFirst = listOfNotNull(best) + passed.filter { it.bvid != best?.bvid }
        bestFirst.take(1 + config.maxNameSearchAlternatives).forEach { cand ->
            add(
                InlinePlayable(
                    kind = InlineSourceKind.BILIBILI_NAME_SEARCH,
                    embedUrl = BilibiliPvUrls.mbPlayer(cand.bvid, autoplay = true, danmaku = false),
                    videoKey = cand.bvid,
                    title = cand.title,
                    externalUrl = "https://www.bilibili.com/video/${cand.bvid}",
                    bvid = cand.bvid,
                )
            )
        }

        val yt = item.trailer.youtubeId?.takeIf { it.isNotBlank() }
        val ytEmbed = item.trailer.embedUrl?.takeIf { it.isNotBlank() }
            ?: yt?.let { "https://www.youtube-nocookie.com/embed/$it?playsinline=1&rel=0" }
        if (!ytEmbed.isNullOrBlank()) {
            val withAuto = if (ytEmbed.contains("autoplay=")) ytEmbed else {
                ytEmbed + (if (ytEmbed.contains("?")) "&" else "?") + "autoplay=1&enablejsapi=1&playsinline=1"
            }
            add(
                InlinePlayable(
                    kind = InlineSourceKind.YOUTUBE,
                    embedUrl = withAuto,
                    videoKey = yt ?: ytEmbed,
                    title = item.displayTitle,
                    externalUrl = item.trailer.watchUrl,
                )
            )
        }
        Resolved(queue, namedResult)
    }
}
