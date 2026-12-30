package com.scarletia.feiyuefanlu.bilibilipv

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 预告片视频源抽象。
 *
 * 设计目标：保留 App 原有的预告片源（YouTube / AniList / Tenrai，以及已有的 B 站直链 bilibiliBvid），
 * 把「按动画名搜索 B 站 PV」作为新增的一条可插拔源接入，二者并存、可切换、可兜底。
 */

/** 源类型。EXISTING_* 对应主工程 domain.TrailerSource（ANILIST / TENRAI / NONE）及已有 B 站直链。 */
enum class TrailerSourceType(val label: String) {
    EXISTING_YOUTUBE("原有预告片"),
    EXISTING_BILIBILI_DIRECT("B 站已有直链"),
    BILIBILI_NAME_SEARCH("B 站按名搜索 PV"),
}

/** 解析后的可播放预告片。 */
data class ResolvedTrailer(
    val type: TrailerSourceType,
    /** 可直接放进 WebView 的地址。 */
    val embedUrl: String,
    /** 外部打开地址（浏览器 / 对应 App）。 */
    val externalUrl: String?,
    val title: String?,
    val thumbnailUrl: String? = null,
    val bvid: String? = null,
    val youtubeId: String? = null,
    /** 匹配置信度（仅按名搜索源有）。 */
    val score: Double? = null,
    /** 同一来源的其它候选（仅按名搜索源有），供 UI 展示「换一个」。 */
    val alternatives: List<BilibiliPvCandidate> = emptyList(),
)

/** 解析一部动画所需的全部信息。existing 由主工程从 domain.Trailer 映射而来。 */
data class TrailerRequest(
    val query: AnimePvQuery,
    val existing: ExistingTrailerInfo? = null,
)

/**
 * 主工程现有 Trailer 的镜像（避免模块直接依赖主工程类）。
 * 对应字段：youtubeId / embedUrl / watchUrl / thumbnailUrl / source / bilibiliBvid / bilibiliEpisodeId / bilibiliWebUrl。
 */
data class ExistingTrailerInfo(
    val youtubeId: String? = null,
    val embedUrl: String? = null,
    val watchUrl: String? = null,
    val thumbnailUrl: String? = null,
    /** 原有来源名，如 ANILIST / TENRAI / NONE。 */
    val sourceName: String? = null,
    val bilibiliBvid: String? = null,
    val bilibiliEpisodeId: Int? = null,
    val bilibiliWebUrl: String? = null,
)

interface TrailerVideoSource {
    val type: TrailerSourceType
    val label: String get() = type.label

    /** 不发网络请求，仅根据已有数据判断该源是否可能可用。 */
    fun isAvailable(request: TrailerRequest): Boolean

    /** 解析为可播放结果；不可用返回 null。可能抛出异常（网络错误）。 */
    suspend fun resolve(request: TrailerRequest): ResolvedTrailer?
}

/** 原有源：YouTube 预告片（AniList / Tenrai 提供的 youtubeId）。不发请求，不改变原有行为。 */
class ExistingYoutubeTrailerSource : TrailerVideoSource {
    override val type = TrailerSourceType.EXISTING_YOUTUBE

    override fun isAvailable(request: TrailerRequest): Boolean {
        val e = request.existing ?: return false
        return !e.youtubeId.isNullOrBlank() || !e.embedUrl.isNullOrBlank()
    }

    override suspend fun resolve(request: TrailerRequest): ResolvedTrailer? {
        val e = request.existing ?: return null
        val embed = e.embedUrl?.takeIf { it.isNotBlank() }
            ?: e.youtubeId?.takeIf { it.isNotBlank() }?.let { "https://www.youtube-nocookie.com/embed/$it?playsinline=1&rel=0" }
            ?: return null
        return ResolvedTrailer(
            type = type,
            embedUrl = embed,
            externalUrl = e.watchUrl ?: e.youtubeId?.let { "https://youtu.be/$it" },
            title = null,
            thumbnailUrl = e.thumbnailUrl,
            youtubeId = e.youtubeId,
        )
    }
}

/** 原有源：主工程已经拿到的 B 站直链（bilibiliBvid / bilibiliEpisodeId），例如番剧时间线匹配到的 PV。 */
class ExistingBilibiliDirectTrailerSource : TrailerVideoSource {
    override val type = TrailerSourceType.EXISTING_BILIBILI_DIRECT

    override fun isAvailable(request: TrailerRequest): Boolean {
        val e = request.existing ?: return false
        return !e.bilibiliBvid.isNullOrBlank() || (e.bilibiliEpisodeId ?: 0) > 0
    }

    override suspend fun resolve(request: TrailerRequest): ResolvedTrailer? {
        val e = request.existing ?: return null
        val ep = e.bilibiliEpisodeId
        if (ep != null && ep > 0) {
            return ResolvedTrailer(
                type = type,
                embedUrl = "https://www.bilibili.com/blackboard/webplayer/mbplayer.html?episodeId=$ep&page=1&high_quality=1&danmaku=0&autoplay=0&as_wide=1",
                externalUrl = "https://www.bilibili.com/bangumi/play/ep$ep",
                title = null,
                bvid = e.bilibiliBvid,
            )
        }
        val bvid = e.bilibiliBvid?.takeIf { it.isNotBlank() } ?: return null
        return ResolvedTrailer(
            type = type,
            embedUrl = BilibiliPvUrls.embed(bvid),
            externalUrl = "https://www.bilibili.com/video/$bvid",
            title = null,
            bvid = bvid,
        )
    }
}

/** 新增源：按动画名搜索 B 站 PV。 */
class BilibiliNameSearchTrailerSource(
    private val finder: BilibiliPvFinder = BilibiliPvFinder(),
) : TrailerVideoSource {
    override val type = TrailerSourceType.BILIBILI_NAME_SEARCH

    override fun isAvailable(request: TrailerRequest): Boolean =
        request.query.titleCn.isNotBlank() || !request.query.titleJa.isNullOrBlank()

    override suspend fun resolve(request: TrailerRequest): ResolvedTrailer? {
        val result = finder.find(request.query)
        val best = result.best ?: return null
        return ResolvedTrailer(
            type = type,
            embedUrl = best.embedUrl,
            externalUrl = best.watchUrl,
            title = best.title,
            thumbnailUrl = best.picUrl,
            bvid = best.bvid,
            score = best.score,
            alternatives = result.candidates.filter { it.bvid != best.bvid }.take(5),
        )
    }

    suspend fun search(request: TrailerRequest, forceRefresh: Boolean = false): BilibiliPvSearchResult =
        finder.find(request.query, forceRefresh)
}

/** 单个源在 UI 上的状态。 */
sealed interface SourceState {
    data object Idle : SourceState
    data object Loading : SourceState
    data class Ready(val trailer: ResolvedTrailer) : SourceState
    data object NotFound : SourceState
    data class Failed(val message: String, val riskControlled: Boolean = false) : SourceState
}

data class MultiSourceTrailerState(
    val request: TrailerRequest,
    /** 当前展示的源。 */
    val selected: TrailerSourceType?,
    val states: Map<TrailerSourceType, SourceState>,
    /** 可切换的源（按优先级排序）。 */
    val sources: List<TrailerSourceType>,
) {
    val current: SourceState get() = selected?.let { states[it] } ?: SourceState.Idle
    val currentTrailer: ResolvedTrailer? get() = (current as? SourceState.Ready)?.trailer
}

/**
 * 多源协调器：
 * - 默认优先使用原有源；
 * - 原有源不可用 / 无链接时，若开启 autoFallback 则自动兜底到「B 站按名搜索 PV」；
 * - 用户也可以随时手动切换到任意源；按名搜索源只在被选中或兜底时才发请求，结果由 BilibiliPvFinder 缓存。
 */
class TrailerSourceResolver(
    private val sources: List<TrailerVideoSource>,
    private val autoFallback: Boolean = true,
) {
    private val byType = sources.associateBy { it.type }
    private val locks = HashMap<String, Mutex>()

    private val _state = MutableStateFlow<MultiSourceTrailerState?>(null)
    val state: StateFlow<MultiSourceTrailerState?> = _state.asStateFlow()

    /** 进入某部动画：选定默认源并解析；必要时兜底。 */
    suspend fun open(request: TrailerRequest, preferred: TrailerSourceType? = null) {
        val available = sources.filter { it.isAvailable(request) }.map { it.type }
        val initial = preferred?.takeIf { it in byType }
            ?: available.firstOrNull()
            ?: if (autoFallback) TrailerSourceType.BILIBILI_NAME_SEARCH else null
        _state.value = MultiSourceTrailerState(
            request = request,
            selected = initial,
            states = sources.associate { it.type to SourceState.Idle },
            sources = sources.map { it.type },
        )
        if (initial != null) resolveAndMaybeFallback(initial)
    }

    /** 用户手动切换源。 */
    suspend fun select(type: TrailerSourceType) {
        val s = _state.value ?: return
        if (type !in byType) return
        _state.value = s.copy(selected = type)
        val current = _state.value?.states?.get(type)
        if (current is SourceState.Ready || current is SourceState.Loading) return
        resolve(type)
    }

    /** 重试当前源。 */
    suspend fun retry() {
        val s = _state.value ?: return
        val type = s.selected ?: return
        resolve(type)
    }

    private suspend fun resolveAndMaybeFallback(type: TrailerSourceType) {
        resolve(type)
        if (!autoFallback || type == TrailerSourceType.BILIBILI_NAME_SEARCH) return
        val st = _state.value?.states?.get(type)
        if ((st is SourceState.NotFound || st is SourceState.Failed) && TrailerSourceType.BILIBILI_NAME_SEARCH in byType) {
            _state.update { it?.copy(selected = TrailerSourceType.BILIBILI_NAME_SEARCH) }
            resolve(TrailerSourceType.BILIBILI_NAME_SEARCH)
        }
    }

    private suspend fun resolve(type: TrailerSourceType) {
        val s = _state.value ?: return
        val source = byType[type] ?: return
        val lockKey = s.request.query.cacheKey() + "#" + type.name
        val lock = synchronized(locks) { locks.getOrPut(lockKey) { Mutex() } }
        lock.withLock {
            setState(type, SourceState.Loading)
            val next = try {
                val r = source.resolve(s.request)
                if (r != null) SourceState.Ready(r) else SourceState.NotFound
            } catch (e: BilibiliSearchException) {
                SourceState.Failed(e.message ?: "搜索失败", e.riskControlled)
            } catch (e: Exception) {
                SourceState.Failed(e.message ?: "加载失败")
            }
            setState(type, next)
        }
    }

    private fun setState(type: TrailerSourceType, st: SourceState) {
        _state.update { cur -> cur?.copy(states = cur.states + (type to st)) }
    }

    companion object {
        /** 推荐的默认装配：原有 YouTube 源 → 原有 B 站直链源 → 新增的按名搜索源。 */
        fun default(finder: BilibiliPvFinder = BilibiliPvFinder(), autoFallback: Boolean = true) =
            TrailerSourceResolver(
                listOf(
                    ExistingYoutubeTrailerSource(),
                    ExistingBilibiliDirectTrailerSource(),
                    BilibiliNameSearchTrailerSource(finder),
                ),
                autoFallback = autoFallback,
            )
    }
}
