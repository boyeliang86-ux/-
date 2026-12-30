package com.scarletia.feiyuefanlu.ui.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scarletia.feiyuefanlu.FeiyueApp
import com.scarletia.feiyuefanlu.bilibilipv.AnimePvQuery
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliNameSearchTrailerSource
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvCandidate
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvFinder
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvSearchResult
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliSearchException
import com.scarletia.feiyuefanlu.bilibilipv.TrailerRequest
import com.scarletia.feiyuefanlu.data.settings.AppSettings
import com.scarletia.feiyuefanlu.data.settings.NetworkSettings
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.FeedLoadState
import com.scarletia.feiyuefanlu.domain.ImportMode
import com.scarletia.feiyuefanlu.domain.Season
import com.scarletia.feiyuefanlu.domain.SeasonBundle
import com.scarletia.feiyuefanlu.domain.SeasonFilterEngine
import com.scarletia.feiyuefanlu.domain.SeasonFilters
import com.scarletia.feiyuefanlu.domain.SeasonRef
import com.scarletia.feiyuefanlu.domain.SeasonSort
import com.scarletia.feiyuefanlu.domain.ThemeMode
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.usagelog.BilibiliPvPlaybackEvent
import com.scarletia.feiyuefanlu.usagelog.UsageLoadStatus
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface NameSearchPvUiState {
    data object Idle : NameSearchPvUiState
    data object Loading : NameSearchPvUiState
    data class Ready(
        val result: BilibiliPvSearchResult,
        val selectedIndex: Int = 0,
    ) : NameSearchPvUiState {
        val candidates: List<BilibiliPvCandidate> get() = result.candidates
        val selected: BilibiliPvCandidate? get() = candidates.getOrNull(selectedIndex) ?: result.best
    }
    data class NotFound(val queryTitle: String) : NameSearchPvUiState
    data class Failed(val message: String, val riskControlled: Boolean = false) : NameSearchPvUiState
}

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

    private val _selectedSeason = MutableStateFlow(SeasonRef(2027, Season.WINTER))
    val selectedSeason: StateFlow<SeasonRef> = _selectedSeason.asStateFlow()

    private val _seasonBundle = MutableStateFlow<SeasonBundle?>(null)
    val seasonBundle: StateFlow<SeasonBundle?> = _seasonBundle.asStateFlow()

    private val _filters = MutableStateFlow(SeasonFilters())
    val filters: StateFlow<SeasonFilters> = _filters.asStateFlow()

    val filteredSeasonItems: StateFlow<List<AnimeItem>> = combine(_seasonBundle, _filters) { bundle, f ->
        SeasonFilterEngine.apply(bundle?.items.orEmpty(), f)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _feedState = MutableStateFlow<FeedLoadState>(FeedLoadState.Loading)
    val feedState: StateFlow<FeedLoadState> = _feedState.asStateFlow()

    private val _selectedAnime = MutableStateFlow<AnimeItem?>(null)
    val selectedAnime: StateFlow<AnimeItem?> = _selectedAnime.asStateFlow()

    private val _activeTrailerItem = MutableStateFlow<AnimeItem?>(null)
    val activeTrailerItem: StateFlow<AnimeItem?> = _activeTrailerItem.asStateFlow()

    private val _isResolvingTrailer = MutableStateFlow(false)
    val isResolvingTrailer: StateFlow<Boolean> = _isResolvingTrailer.asStateFlow()

    private val bilibiliPvFinder = BilibiliPvFinder()
    private val bilibiliNameSearchSource = BilibiliNameSearchTrailerSource(bilibiliPvFinder)
    private var nameSearchJob: Job? = null

    private val _nameSearchPvState = MutableStateFlow<NameSearchPvUiState>(NameSearchPvUiState.Idle)
    val nameSearchPvState: StateFlow<NameSearchPvUiState> = _nameSearchPvState.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var searchLogJob: Job? = null

    init {
        loadSeason(_selectedSeason.value)
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun loadSeason(ref: SeasonRef, forceRefresh: Boolean = false) {
        _selectedSeason.value = ref
        viewModelScope.launch {
            settingsStore.setLastSeason(ref.year, ref.season)
            val bundle = seasonRepo.loadSeason(ref, forceRefresh)
            _seasonBundle.value = bundle
            _feedState.value = FeedLoadState.Ready(feedRepo.loadFeed(bundle.items))
        }
    }

    fun updateQuery(q: String) {
        _filters.value = _filters.value.copy(query = q)
        searchLogJob?.cancel()
        if (q.isNotBlank()) {
            searchLogJob = viewModelScope.launch {
                delay(450)
                val count = SeasonFilterEngine.apply(_seasonBundle.value?.items.orEmpty(), _filters.value).size
                UsageLogger.logAnimeSearch(q, count)
            }
        }
    }

    fun updateWeekday(day: Int?) {
        _filters.value = _filters.value.copy(weekday = if (_filters.value.weekday == day) null else day)
        logCurrentFilters()
    }

    fun updateSort(sort: SeasonSort) {
        _filters.value = _filters.value.copy(sort = sort)
        logCurrentFilters()
    }

    private fun logCurrentFilters() {
        val f = _filters.value
        val count = SeasonFilterEngine.apply(_seasonBundle.value?.items.orEmpty(), f).size
        UsageLogger.logAnimeFilter(
            filters = linkedMapOf(
                "weekday" to f.weekday,
                "tag" to f.tag,
                "onlyWithTrailer" to f.onlyWithTrailer,
                "sort" to f.sort.name,
            ),
            resultCount = count,
        )
    }

    fun openDetail(item: AnimeItem) {
        UsageLogger.logAnimeClick(item.id, item.displayTitle, "detail")
        _selectedAnime.value = item
    }

    fun closeDetail() {
        _selectedAnime.value = null
    }

    fun openTrailer(item: AnimeItem) {
        logTrailerEvent(item, BilibiliPvPlaybackEvent.START)
        nameSearchJob?.cancel()
        _nameSearchPvState.value = NameSearchPvUiState.Idle
        _activeTrailerItem.value = item
        if (!item.trailer.hasBilibiliVideo) {
            resolveTrailer(item)
        }
    }

    fun closeTrailer() {
        _activeTrailerItem.value?.let { logTrailerEvent(it, BilibiliPvPlaybackEvent.STOP) }
        nameSearchJob?.cancel()
        _nameSearchPvState.value = NameSearchPvUiState.Idle
        _activeTrailerItem.value = null
        _isResolvingTrailer.value = false
    }

    fun searchBilibiliPvByName(item: AnimeItem, forceRefresh: Boolean = false) {
        val primaryTitle = item.titleCn.ifBlank { item.titleJa }
        if (primaryTitle.isBlank()) {
            _nameSearchPvState.value = NameSearchPvUiState.Failed("暂时无法获取动画名称，无法搜索 PV")
            return
        }
        nameSearchJob?.cancel()
        nameSearchJob = viewModelScope.launch {
            _nameSearchPvState.value = NameSearchPvUiState.Loading
            val start = SystemClock.elapsedRealtime()
            val query = AnimePvQuery(
                titleCn = item.titleCn.ifBlank { item.displayTitle },
                titleJa = item.titleJa.ifBlank { null },
                aliases = item.aliases,
                premiereDate = item.premiereDate,
                animeId = item.id,
            )
            try {
                val res = withContext(Dispatchers.IO) {
                    bilibiliNameSearchSource.search(TrailerRequest(query), forceRefresh)
                }
                val duration = SystemClock.elapsedRealtime() - start
                UsageLogger.logBilibiliPvSearch(
                    query = item.displayTitle,
                    resultCount = res.candidates.size,
                    durationMs = duration,
                    status = UsageLoadStatus.SUCCESS,
                )
                if (_activeTrailerItem.value?.id != item.id) return@launch
                val best = res.best
                if (best != null) {
                    _nameSearchPvState.value = NameSearchPvUiState.Ready(res, selectedIndex = 0)
                    UsageLogger.logBilibiliPvPlayback(
                        videoId = best.bvid,
                        event = BilibiliPvPlaybackEvent.START,
                        title = best.title,
                    )
                } else {
                    _nameSearchPvState.value = NameSearchPvUiState.NotFound(item.displayTitle)
                }
            } catch (e: CancellationException) {
                UsageLogger.logBilibiliPvSearch(
                    query = item.displayTitle,
                    durationMs = SystemClock.elapsedRealtime() - start,
                    status = UsageLoadStatus.CANCELLED,
                )
                throw e
            } catch (e: BilibiliSearchException) {
                UsageLogger.logBilibiliPvSearch(
                    query = item.displayTitle,
                    durationMs = SystemClock.elapsedRealtime() - start,
                    status = UsageLoadStatus.FAILURE,
                    error = e,
                )
                if (_activeTrailerItem.value?.id != item.id) return@launch
                _nameSearchPvState.value = NameSearchPvUiState.Failed(
                    message = if (e.riskControlled) "B 站搜索暂时受限，请稍后重试" else "PV 搜索暂时不可用，请稍后重试",
                    riskControlled = e.riskControlled,
                )
            } catch (e: Exception) {
                UsageLogger.logBilibiliPvSearch(
                    query = item.displayTitle,
                    durationMs = SystemClock.elapsedRealtime() - start,
                    status = UsageLoadStatus.FAILURE,
                    error = e,
                )
                if (_activeTrailerItem.value?.id != item.id) return@launch
                _nameSearchPvState.value = NameSearchPvUiState.Failed("网络连接失败，请检查网络后重试")
            }
        }
    }

    fun selectNameSearchPvCandidate(index: Int) {
        val current = _nameSearchPvState.value as? NameSearchPvUiState.Ready ?: return
        val candidate = current.candidates.getOrNull(index) ?: return
        _nameSearchPvState.value = current.copy(selectedIndex = index)
        UsageLogger.logBilibiliPvPlayback(
            videoId = candidate.bvid,
            event = BilibiliPvPlaybackEvent.START,
            title = candidate.title,
        )
    }

    fun resolveTrailer(item: AnimeItem) {
        viewModelScope.launch {
            _isResolvingTrailer.value = true
            val start = SystemClock.elapsedRealtime()
            val resolved = try {
                val res = seasonRepo.resolveTrailerFor(item)
                UsageLogger.logBilibiliPvSearch(
                    query = item.displayTitle,
                    resultCount = if (res.trailer.hasBilibiliVideo) 1 else 0,
                    durationMs = SystemClock.elapsedRealtime() - start,
                )
                res
            } catch (e: CancellationException) {
                UsageLogger.logBilibiliPvSearch(
                    query = item.displayTitle,
                    durationMs = SystemClock.elapsedRealtime() - start,
                    status = UsageLoadStatus.CANCELLED,
                )
                throw e
            } catch (e: Exception) {
                UsageLogger.logBilibiliPvSearch(
                    query = item.displayTitle,
                    durationMs = SystemClock.elapsedRealtime() - start,
                    status = UsageLoadStatus.FAILURE,
                    error = e,
                )
                item
            }
            if (_activeTrailerItem.value?.id == item.id) {
                _activeTrailerItem.value = resolved
            }
            if (_selectedAnime.value?.id == item.id) {
                _selectedAnime.value = resolved
            }
            _seasonBundle.value = _seasonBundle.value?.let { b ->
                b.copy(items = b.items.map { if (it.id == resolved.id) resolved else it })
            }
            _isResolvingTrailer.value = false
        }
    }

    private fun logTrailerEvent(
        item: AnimeItem,
        event: BilibiliPvPlaybackEvent,
        error: Throwable? = null,
    ) {
        val videoId = item.trailer.bilibiliBvid
            ?: item.trailer.bilibiliEpisodeId?.let { "ep$it" }
            ?: item.id
        UsageLogger.logBilibiliPvPlayback(
            videoId = videoId,
            event = event,
            title = item.displayTitle,
            error = error,
        )
    }

    fun stepTrailer(delta: Int) {
        val current = _activeTrailerItem.value ?: return
        val list = filteredSeasonItems.value.ifEmpty { listOf(current) }
        val idx = list.indexOfFirst { it.id == current.id }.takeIf { it >= 0 } ?: 0
        val next = list[(list.size + idx + delta) % list.size]
        openTrailer(next)
    }

    fun setWatchStatus(item: AnimeItem, status: WatchStatus) {
        viewModelScope.launch {
            watchRepo.upsertFromAnime(item, status)
            UsageLogger.logAnimeClick(item.id, item.displayTitle, "status_${status.name.lowercase()}")
            _toastMessage.value = "已加入「${status.zh}」"
        }
    }

    fun saveWatchRecord(record: WatchRecord) {
        viewModelScope.launch {
            watchRepo.saveRecord(record)
        }
    }

    fun incrementEpisode(animeId: String, delta: Int = 1) {
        viewModelScope.launch {
            watchRepo.incrementEpisode(animeId, delta)
        }
    }

    fun deleteWatchRecord(animeId: String) {
        viewModelScope.launch {
            watchRepo.deleteRecord(animeId)
            _toastMessage.value = "已移除追番记录"
        }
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

    suspend fun exportBackupJson(): String = watchRepo.exportBackupJson()

    fun importBackupJson(rawJson: String, mode: ImportMode) {
        viewModelScope.launch {
            runCatching { watchRepo.importBackupJson(rawJson, mode) }
                .onSuccess { count -> _toastMessage.value = "已导入 $count 条追番记录" }
                .onFailure { err -> _toastMessage.value = err.message ?: "导入失败" }
        }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }
}
