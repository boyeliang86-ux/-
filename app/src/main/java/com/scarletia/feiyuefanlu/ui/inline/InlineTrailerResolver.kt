package com.scarletia.feiyuefanlu.ui.inline

import com.scarletia.feiyuefanlu.bilibilipv.AnimePvQuery
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliNameSearchTrailerSource
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvUrls
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliWebCookies
import com.scarletia.feiyuefanlu.bilibilipv.TrailerRequest
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.FeedText
import kotlinx.coroutines.async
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
    private data class CacheEntry(val queue: List<InlinePlayable>, val at: Long, val failed: Boolean)

    private val cache = mutableMapOf<String, CacheEntry>()
    private val locks = mutableMapOf<String, Mutex>()

    @Volatile
    var lastSearchResult: com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvSearchResult? = null
        private set

    suspend fun resolve(item: AnimeItem, forceRefresh: Boolean = false): List<InlinePlayable> {
        val key = "inline:v2:" + item.id
        val lock = synchronized(locks) { locks.getOrPut(key) { Mutex() } }
        return lock.withLock {
            if (!forceRefresh) {
                cache[key]?.let { entry ->
                    val ttl = if (entry.failed) 120_000L else config.memoryTtlMs
                    if (System.currentTimeMillis() - entry.at < ttl) return@withLock entry.queue
                }
            }
            lastSearchResult = null
            val queue = resolveFresh(item)
            cache[key] = CacheEntry(queue, System.currentTimeMillis(), queue.isEmpty())
            if (queue.any { it.kind != InlineSourceKind.YOUTUBE }) {
                runCatching { BilibiliWebCookies.ensureBuvid3() }
            }
            queue
        }
    }

    private suspend fun resolveFresh(item: AnimeItem): List<InlinePlayable> = coroutineScope {
        val direct = async {
            withTimeoutOrNull(config.directResolveTimeoutMs) {
                runCatching { resolveDirect(item) }.getOrDefault(item)
            } ?: item
        }
        val searchTitle = FeedText.coreAnimeTitle(item.titleCn).ifBlank { FeedText.coreAnimeTitle(item.displayTitle) }
        val alreadyHasBilibili = item.trailer.hasBilibiliVideo ||
            item.id.startsWith("bili:BV") ||
            !item.trailer.bilibiliBvid.isNullOrBlank()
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
                    }.getOrNull().also { lastSearchResult = it }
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

        val originalHasNativeBv = item.trailer.hasBilibiliVideo ||
            item.id.startsWith("bili:BV") ||
            !item.trailer.bilibiliBvid.isNullOrBlank()
        // 只有条目自带 BV，或番剧时间线给出的官方 episode，才能作为直链源。
        // 旧的未过滤片名搜索只会塞一个裸 BV，不能进入播放队列，更不能排在硬门槛结果前面。
        val pgcOfficial = !originalHasNativeBv && (resolvedItem.trailer.bilibiliEpisodeId ?: 0) > 0
        val trailer = if (originalHasNativeBv) item.trailer else resolvedItem.trailer
        if (originalHasNativeBv || pgcOfficial) {
            val key = trailer.bilibiliBvid ?: "ep${trailer.bilibiliEpisodeId}"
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
        queue
    }
}
