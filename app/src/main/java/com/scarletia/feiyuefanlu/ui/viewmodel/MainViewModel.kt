package com.scarletia.feiyuefanlu.ui.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scarletia.feiyuefanlu.FeiyueApp
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliNameSearchTrailerSource
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvFinder
import com.scarletia.feiyuefanlu.data.settings.AppSettings
import com.scarletia.feiyuefanlu.data.settings.NetworkSettings
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.EpisodeInfo
import com.scarletia.feiyuefanlu.domain.FeedItem
import com.scarletia.feiyuefanlu.domain.FeedLoadState
import com.scarletia.feiyuefanlu.domain.ImportMode
import com.scarletia.feiyuefanlu.domain.SeasonCalendar
import com.scarletia.feiyuefanlu.domain.SeasonFilterEngine
import com.scarletia.feiyuefanlu.domain.SeasonFilters
import com.scarletia.feiyuefanlu.domain.SeasonRef
import com.scarletia.feiyuefanlu.domain.StaffBundle
import com.scarletia.feiyuefanlu.domain.ThemeMode
import com.scarletia.feiyuefanlu.domain.TitleNormalizer
import com.scarletia.feiyuefanlu.domain.TrailerFactory
import com.scarletia.feiyuefanlu.domain.TrailerSource
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchRules
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.ui.inline.InlinePlayable
import com.scarletia.feiyuefanlu.ui.inline.InlineSourceKind
import com.scarletia.feiyuefanlu.ui.inline.InlineTrailerResolver
import com.scarletia.feiyuefanlu.ui.inline.InlineTrailerUiState
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLoadStatus
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FeiyueApp
    private val seasonRepo = app.seasonRepository
    private val watchRepo = app.watchRepository
    private val feedRepo = app.feedRepository
    private val settingsStore = app.settingsStore

    val availableSeasons: List<SeasonRef> = seasonRepo.availableSeasons

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val watchRecords: StateFlow<List<WatchRecord>> = watchRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _selectedSeason = MutableStateFlow(SeasonCalendar.current())
    val selectedSeason: StateFlow<SeasonRef> = _selectedSeason.asStateFlow()

    private val _seasonBundle = MutableStateFlow<com.scarletia.feiyuefanlu.domain.SeasonBundle?>(null)
    val seasonBundle: StateFlow<com.scarletia.feiyuefanlu.domain.SeasonBundle?> = _seasonBundle.asStateFlow()

    private val _seasonLoading = MutableStateFlow(false)
    val seasonLoading: StateFlow<Boolean> = _seasonLoading.asStateFlow()

    private val _filters = MutableStateFlow(SeasonFilters())
    val filters: StateFlow<SeasonFilters> = _filters.asStateFlow()

    val filteredSeasonItems: StateFlow<List<AnimeItem>> = combine(_seasonBundle, _filters, watchRecords) { bundle, f, records ->
        SeasonFilterEngine.apply(bundle?.items.orEmpty(), f, records)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val feedState: StateFlow<FeedLoadState> = feedRepo.state

    private val _feedSection = MutableStateFlow("动态")
    val feedSection: StateFlow<String> = _feedSection.asStateFlow()

    private val _feedFilter = MutableStateFlow("全部")
    val feedFilter: StateFlow<String> = _feedFilter.asStateFlow()

    private val _trailerFilter = MutableStateFlow("全部")
    val trailerFilter: StateFlow<String> = _trailerFilter.asStateFlow()

    private val _selectedAnime = MutableStateFlow<AnimeItem?>(null)
    val selectedAnime: StateFlow<AnimeItem?> = _selectedAnime.asStateFlow()

    private val _inlineTrailerState = MutableStateFlow<InlineTrailerUiState>(InlineTrailerUiState.Unavailable(""))
    val inlineTrailerState: StateFlow<InlineTrailerUiState> = _inlineTrailerState.asStateFlow()

    private val _episodes = MutableStateFlow<List<EpisodeInfo>>(emptyList())
    val episodes: StateFlow<List<EpisodeInfo>> = _episodes.asStateFlow()
    private val _episodesLoading = MutableStateFlow(false)
    val episodesLoading: StateFlow<Boolean> = _episodesLoading.asStateFlow()

    private val _staff = MutableStateFlow<StaffBundle?>(null)
    val staff: StateFlow<StaffBundle?> = _staff.asStateFlow()
    private val _staffLoading = MutableStateFlow(false)
    val staffLoading: StateFlow<Boolean> = _staffLoading.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _searchResults = MutableStateFlow<List<AnimeItem>>(emptyList())
    val searchResults: StateFlow<List<AnimeItem>> = _searchResults.asStateFlow()

    private val _connectivity = MutableStateFlow<String?>(null)
    val connectivity: StateFlow<String?> = _connectivity.asStateFlow()
    private val _testingConnectivity = MutableStateFlow(false)
    val testingConnectivity: StateFlow<Boolean> = _testingConnectivity.asStateFlow()

    private val resolver = InlineTrailerResolver(
        resolveDirect = { seasonRepo.resolveTrailerFor(it) },
        nameSearch = BilibiliNameSearchTrailerSource(BilibiliPvFinder()),
    )
    private var seasonJob: Job? = null
    private var detailJob: Job? = null
    private var searchJob: Job? = null
    private var inlineJob: Job? = null
    private var searchLogJob: Job? = null
    private var unavailableToasted = false

    init {
        viewModelScope.launch {
            // Wait for persisted settings instead of loading the StateFlow placeholder.
            val saved = runCatching { settingsStore.settingsFlow.first() }.getOrDefault(AppSettings())
            if (isActive && seasonJob == null) {
                loadSeason(SeasonRef(saved.lastSeasonYear, saved.lastSeason))
            }
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun loadSeason(ref: SeasonRef, forceRefresh: Boolean = false) {
        if (!forceRefresh && _selectedSeason.value == ref && seasonJob?.isActive == true) return
        seasonJob?.cancel()
        if (_selectedSeason.value != ref) _seasonBundle.value = null
        _selectedSeason.value = ref
        _seasonLoading.value = true
        seasonJob = viewModelScope.launch {
            try {
                runCatching { settingsStore.setLastSeason(ref.year, ref.season) }
                if (!isActive) return@launch
                val bundle = seasonRepo.loadSeason(ref, forceRefresh)
                if (!isActive) return@launch
                _seasonBundle.value = bundle
                if (bundle.items.isNotEmpty()) refreshFeed(false)
            } catch (error: Exception) {
                if (isActive) showToast("季度加载失败，请重试")
            } finally {
                if (isActive) _seasonLoading.value = false
            }
        }
    }

    fun updateQuery(q: String) {
        _filters.value = _filters.value.copy(query = q)
        searchLogJob?.cancel()
        if (q.isNotBlank()) {
            searchLogJob = viewModelScope.launch {
                delay(450)
                val count = SeasonFilterEngine.apply(_seasonBundle.value?.items.orEmpty(), _filters.value, watchRecords.value).size
                UsageLogger.logAnimeSearch(q, count)
            }
        }
    }

    fun updateFilters(next: SeasonFilters) {
        _filters.value = next
        logCurrentFilters()
    }

    fun resetFilters() {
        _filters.value = SeasonFilters()
        logCurrentFilters()
    }

    fun setFeedSection(section: String) {
        _feedSection.value = section
    }

    fun setFeedFilter(filter: String) {
        _feedFilter.value = filter
        val count = com.scarletia.feiyuefanlu.domain.FeedFilter.apply(feedState.value.snapshot.items, filter).size
        UsageLogger.logAnimeFilter(mapOf("feedFilter" to filter), count)
    }

    fun setTrailerFilter(filter: String) {
        _trailerFilter.value = filter
    }

    fun refreshFeed(force: Boolean) {
        viewModelScope.launch {
            val start = SystemClock.elapsedRealtime()
            feedRepo.refresh(_seasonBundle.value?.items.orEmpty(), force)
            val snap = feedRepo.state.value.snapshot
            UsageLogger.log(
                com.scarletia.feiyuefanlu.usagelog.UsageLogCategory.NETWORK,
                "feed_refresh",
                mapOf(
                    "bilibili" to snap.sources.firstOrNull { it.source.zh == "B站" }?.count,
                    "youtube" to snap.sources.firstOrNull { it.source.zh == "YouTube" }?.count,
                    "x" to snap.sources.firstOrNull { it.source.zh == "X" }?.count,
                    "force" to force,
                    "durationMs" to (SystemClock.elapsedRealtime() - start),
                ),
            )
        }
    }

    fun markFeedSeen() {
        viewModelScope.launch { feedRepo.markSeen() }
    }

    fun openFeedItem(item: FeedItem) {
        UsageLogger.logAnimeClick(item.relatedAnimeId ?: item.id, item.relatedTitle ?: item.title, "feed")
        val catalog = _seasonBundle.value?.items.orEmpty()
        val related = item.relatedAnimeId?.let { id -> catalog.find { it.id == id } }
        val anime = related ?: synthesizeFromFeed(item)
        openDetail(anime, autoPlay = true)
    }

    private fun synthesizeFromFeed(item: FeedItem): AnimeItem {
        val feedText = com.scarletia.feiyuefanlu.domain.FeedText
        val structuredTitle = listOf(item.relatedTitle, item.title, feedText.extractTweetTitle(item.summary))
            .mapNotNull { it?.trim()?.takeIf { title -> title.isNotBlank() && !feedText.isUrlLike(title) } }
            .firstOrNull()
            .orEmpty()
        val cleanedTitle = feedText.coreAnimeTitle(structuredTitle).ifBlank { structuredTitle }
        var trailer = TrailerFactory.create(item.youtubeId, TrailerSource.NONE, cleanedTitle.ifBlank { item.title }, item.title)
            .copy(
                watchUrl = item.youtubeId?.let { "https://www.youtube.com/watch?v=$it" } ?: item.url,
                thumbnailUrl = item.coverUrl.ifBlank { item.relatedCoverUrl },
            )
        if (!item.bilibiliBvid.isNullOrBlank()) {
            trailer = TrailerFactory.withBilibiliVideo(trailer, item.bilibiliBvid, null)
        }
        return AnimeItem(
            id = item.relatedAnimeId ?: item.id,
            titleCn = cleanedTitle.ifBlank { structuredTitle.ifBlank { item.title } },
            titleJa = item.title.takeUnless { feedText.isUrlLike(it) }.orEmpty(),
            coverUrl = item.coverUrl.ifBlank { item.relatedCoverUrl.orEmpty() },
            summary = item.summary,
            trailer = trailer,
        )
    }

    private fun logCurrentFilters() {
        val f = _filters.value
        val count = SeasonFilterEngine.apply(_seasonBundle.value?.items.orEmpty(), f, watchRecords.value).size
        UsageLogger.logAnimeFilter(
            filters = linkedMapOf(
                "weekday" to f.weekday,
                "todayOnly" to f.todayOnly,
                "movieOva" to f.movieOva,
                "watchFilter" to f.watchFilter,
                "sort" to f.sort.name,
            ),
            resultCount = count,
        )
    }

    fun openDetail(item: AnimeItem, autoPlay: Boolean = false) {
        UsageLogger.logAnimeClick(item.id, item.displayTitle, "detail")
        _selectedAnime.value = item
        unavailableToasted = false
        prepareInlineTrailer(item, autoPlay)
        loadDetailExtras(item)
    }

    fun closeDetail() {
        detailJob?.cancel()
        _episodesLoading.value = false
        _staffLoading.value = false
        inlineJob?.cancel()
        _selectedAnime.value = null
        _inlineTrailerState.value = InlineTrailerUiState.Unavailable("")
        _episodes.value = emptyList()
        _staff.value = null
    }

    private fun loadDetailExtras(item: AnimeItem) {
        detailJob?.cancel()
        _episodes.value = emptyList()
        _staff.value = null
        _episodesLoading.value = true
        _staffLoading.value = true
        detailJob = viewModelScope.launch {
            launch {
                val episodes = runCatching { seasonRepo.loadEpisodes(item).episodes }.getOrDefault(emptyList())
                if (isActive) {
                    _episodes.value = episodes
                    _episodesLoading.value = false
                }
            }
            launch {
                val staff = runCatching { seasonRepo.loadStaff(item) }.getOrNull()
                if (isActive) {
                    _staff.value = staff
                    _staffLoading.value = false
                }
            }
        }
    }

    fun prepareInlineTrailer(item: AnimeItem, autoPlay: Boolean = false) {
        inlineJob?.cancel()
        _inlineTrailerState.value = InlineTrailerUiState.Resolving(item.id, playRequested = autoPlay)
        inlineJob = viewModelScope.launch {
            val start = SystemClock.elapsedRealtime()
            val queue = runCatching { resolver.resolve(item) }.getOrDefault(emptyList())
            if (!isActive) return@launch
            val search = resolver.lastSearchResult
            val best = search?.best
            UsageLogger.logBilibiliPvSearch(
                query = item.displayTitle,
                resultCount = queue.size,
                durationMs = SystemClock.elapsedRealtime() - start,
                status = if (queue.isEmpty()) UsageLoadStatus.FAILURE else UsageLoadStatus.SUCCESS,
                selectedBvid = queue.firstOrNull { it.kind != InlineSourceKind.YOUTUBE }?.bvid
                    ?: best?.bvid
                    ?: queue.firstOrNull()?.bvid,
                selectedTitle = queue.firstOrNull { it.kind != InlineSourceKind.YOUTUBE }?.title
                    ?: best?.title
                    ?: queue.firstOrNull()?.title,
                selectedDurationSec = best?.durationSeconds,
                matchedQuery = search?.matchedQuery,
                candidateCount = search?.candidateCount,
                passedCount = search?.passedCount,
                rejectSummary = search?.rejectSummary,
            )
            if (_selectedAnime.value?.id != item.id) return@launch
            val requested = (_inlineTrailerState.value as? InlineTrailerUiState.Resolving)?.playRequested == true || autoPlay
            _inlineTrailerState.value = when {
                queue.isEmpty() -> InlineTrailerUiState.Unavailable(item.id)
                requested -> InlineTrailerUiState.Playing(item.id, queue.first(), queue.drop(1), isMuted = false)
                else -> InlineTrailerUiState.Ready(item.id, queue)
            }
            if (queue.isNotEmpty() && requested) {
                UsageLogger.logBilibiliPvPlayback(queue.first().videoKey, BilibiliPvPlaybackEvent.START, item.displayTitle)
            }
        }
    }

    fun requestInlinePlay() {
        val item = _selectedAnime.value ?: return
        when (val state = _inlineTrailerState.value) {
            is InlineTrailerUiState.Resolving -> _inlineTrailerState.value = state.copy(playRequested = true)
            is InlineTrailerUiState.Ready -> {
                _inlineTrailerState.value = InlineTrailerUiState.Playing(
                    item.id, state.queue.first(), state.queue.drop(1), isMuted = false,
                )
                UsageLogger.logBilibiliPvPlayback(state.queue.first().videoKey, BilibiliPvPlaybackEvent.START, item.displayTitle)
            }
            is InlineTrailerUiState.Unavailable -> {
                if (!unavailableToasted) {
                    unavailableToasted = true
                    _toastMessage.value = state.message
                }
            }
            else -> Unit
        }
    }

    fun onInlinePlayerError(reason: String) {
        val state = _inlineTrailerState.value as? InlineTrailerUiState.Playing ?: return
        UsageLogger.logBilibiliPvPlayback(state.activeSource.videoKey, BilibiliPvPlaybackEvent.ERROR, _selectedAnime.value?.displayTitle)
        UsageLogger.log(
            com.scarletia.feiyuefanlu.usagelog.UsageLogCategory.BILIBILI_PV,
            "inline_fallback",
            mapOf(
                "from" to state.activeSource.videoKey,
                "reason" to reason,
                "remaining" to state.fallbackQueue.size,
            ),
        )
        if (state.fallbackQueue.isEmpty()) {
            _inlineTrailerState.value = InlineTrailerUiState.Unavailable(state.animeId)
            if (!unavailableToasted) {
                unavailableToasted = true
                _toastMessage.value = "暂时没有可播放的预告"
            }
        } else {
            _inlineTrailerState.value = InlineTrailerUiState.SwitchingFallback(
                animeId = state.animeId,
                failed = state.activeSource,
                fallbackQueue = state.fallbackQueue,
                reason = reason,
                isMuted = state.isMuted,
                isFullscreen = state.isFullscreen,
            )
            val next = state.fallbackQueue.first()
            _inlineTrailerState.value = InlineTrailerUiState.Playing(
                animeId = state.animeId,
                activeSource = next,
                fallbackQueue = state.fallbackQueue.drop(1),
                isMuted = state.isMuted,
                isFullscreen = state.isFullscreen,
            )
            UsageLogger.logBilibiliPvPlayback(next.videoKey, BilibiliPvPlaybackEvent.START, _selectedAnime.value?.displayTitle)
        }
    }

    fun closeInlinePlayer() {
        val item = _selectedAnime.value ?: return
        val playing = _inlineTrailerState.value as? InlineTrailerUiState.Playing
        playing?.let {
            UsageLogger.logBilibiliPvPlayback(it.activeSource.videoKey, BilibiliPvPlaybackEvent.STOP, item.displayTitle)
        }
        viewModelScope.launch {
            val queue = runCatching { resolver.resolve(item) }.getOrDefault(emptyList())
            _inlineTrailerState.value = if (queue.isEmpty()) InlineTrailerUiState.Unavailable(item.id)
            else InlineTrailerUiState.Ready(item.id, queue)
        }
    }

    fun setInlineMuted(muted: Boolean) {
        val state = _inlineTrailerState.value as? InlineTrailerUiState.Playing ?: return
        _inlineTrailerState.value = state.copy(isMuted = muted)
    }

    fun setInlineFullscreen(fullscreen: Boolean) {
        val state = _inlineTrailerState.value as? InlineTrailerUiState.Playing ?: return
        _inlineTrailerState.value = state.copy(isFullscreen = fullscreen)
    }

    fun setWatchStatus(item: AnimeItem, status: WatchStatus) {
        viewModelScope.launch {
            watchRepo.upsertFromAnime(item, status)
            UsageLogger.logAnimeClick(item.id, item.displayTitle, "status_${status.name.lowercase()}")
            _toastMessage.value = "已加入「${status.zh}」"
        }
    }

    fun saveWatchRecord(record: WatchRecord) {
        viewModelScope.launch { watchRepo.saveRecord(record) }
    }

    fun incrementEpisode(animeId: String, delta: Int = 1) {
        viewModelScope.launch {
            watchRepo.incrementEpisode(animeId, delta)
            val rec = watchRepo.getById(animeId)
            if (rec != null && delta > 0) {
                _toastMessage.value = if (rec.status == WatchStatus.COMPLETED && rec.totalEpisodes != null) {
                    "全 ${rec.totalEpisodes} 话看完啦，已归入「看完」"
                } else {
                    "已追至第 ${rec.watchedEpisodes} 话"
                }
            }
        }
    }

    fun updateProgress(delta: Int) {
        val item = _selectedAnime.value ?: return
        viewModelScope.launch {
            if (watchRepo.getById(item.id) == null) watchRepo.upsertFromAnime(item, WatchStatus.WATCHING)
            watchRepo.incrementEpisode(item.id, delta)
        }
    }

    fun markWatchedTo(episode: Int) {
        val item = _selectedAnime.value ?: return
        viewModelScope.launch {
            val current = watchRepo.getById(item.id) ?: WatchRules.fromAnime(item)
            watchRepo.saveRecord(WatchRules.markWatchedTo(current, episode))
        }
    }

    fun setScore(score: Int?) {
        val item = _selectedAnime.value ?: return
        viewModelScope.launch {
            val current = watchRepo.getById(item.id) ?: WatchRules.fromAnime(item).also { watchRepo.saveRecord(it) }
            watchRepo.saveRecord(current.copy(score = score, updatedAt = System.currentTimeMillis()))
        }
    }

    fun incrementRewatch() {
        val item = _selectedAnime.value ?: return
        viewModelScope.launch {
            val current = watchRepo.getById(item.id) ?: WatchRules.fromAnime(item)
            watchRepo.saveRecord(current.copy(rewatchCount = current.rewatchCount + 1, updatedAt = System.currentTimeMillis()))
        }
    }

    fun saveNote(note: String) {
        val item = _selectedAnime.value ?: return
        viewModelScope.launch {
            val current = watchRepo.getById(item.id) ?: WatchRules.fromAnime(item)
            watchRepo.saveRecord(current.copy(note = note.take(500), updatedAt = System.currentTimeMillis()))
            _toastMessage.value = "短评已保存"
        }
    }

    fun deleteWatchRecord(animeId: String) {
        viewModelScope.launch {
            watchRepo.deleteRecord(animeId)
            _toastMessage.value = "已移除追番记录"
        }
    }

    fun clearSearchResults() {
        searchJob?.cancel()
        _searchResults.value = emptyList()
    }

    fun searchCurrentSeason(query: String) {
        searchJob?.cancel()
        val items = _seasonBundle.value?.items.orEmpty()
        _searchResults.value = items.filter { TitleNormalizer.matchesQuery(it, query) }
    }

    fun searchCrossSeason(query: String) {
        clearSearchResults()
        if (query.isBlank()) return
        rememberSearch(query)
        searchJob = viewModelScope.launch {
            val results = runCatching { seasonRepo.searchCrossSeason(query) }
            if (isActive) {
                _searchResults.value = results.getOrDefault(emptyList())
                if (results.isFailure) showToast("跨季搜索失败，请重试")
            }
        }
    }

    fun rememberSearch(query: String) {
        viewModelScope.launch { settingsStore.addSearchHistory(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { settingsStore.clearSearchHistory() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHaptics(enabled) }
    }

    fun setIncludePlanStats(include: Boolean) {
        viewModelScope.launch { settingsStore.setIncludePlanStats(include) }
    }

    fun setNetworkSettings(network: NetworkSettings) {
        viewModelScope.launch {
            settingsStore.setNetworkSettings(network)
            _toastMessage.value = "网络设置已保存"
        }
    }

    fun testConnectivity() {
        viewModelScope.launch {
            _testingConnectivity.value = true
            _connectivity.value = "测试中…"
            _connectivity.value = runCatching { app.apiClients.testConnectivity() }.getOrElse { "连通性测试失败" }
            _testingConnectivity.value = false
        }
    }

    suspend fun exportBackupJson(): String = watchRepo.exportBackupJson()

    fun importBackupJson(rawJson: String, mode: ImportMode) {
        viewModelScope.launch {
            runCatching { watchRepo.importBackupJson(rawJson, mode) }
                .onSuccess { plan ->
                    _toastMessage.value = "已导入：新增 ${plan.inserted}、更新 ${plan.updated}、跳过 ${plan.skipped}"
                }
                .onFailure { err ->
                    _toastMessage.value = err.message ?: "导入失败，本地数据未改动。"
                }
        }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun findAnime(id: String): AnimeItem? =
        _seasonBundle.value?.items?.find { it.id == id }
}
