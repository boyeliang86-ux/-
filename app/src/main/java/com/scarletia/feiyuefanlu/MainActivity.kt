package com.scarletia.feiyuefanlu

import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.scarletia.feiyuefanlu.domain.ImportMode
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.ui.components.FeiyueMeshBackground
import com.scarletia.feiyuefanlu.ui.components.FloatingGlassNav
import com.scarletia.feiyuefanlu.ui.inline.InlineTrailerUiState
import com.scarletia.feiyuefanlu.ui.landscape.LocalLandscapeCoverResolver
import com.scarletia.feiyuefanlu.ui.screens.ConfirmReplaceDialog
import com.scarletia.feiyuefanlu.ui.screens.DetailScreen
import com.scarletia.feiyuefanlu.ui.screens.FilterSheet
import com.scarletia.feiyuefanlu.ui.screens.ImportModeDialog
import com.scarletia.feiyuefanlu.ui.screens.LibraryScreen
import com.scarletia.feiyuefanlu.ui.screens.SearchOverlay
import com.scarletia.feiyuefanlu.ui.screens.SeasonPickerSheet
import com.scarletia.feiyuefanlu.ui.screens.SeasonScreen
import com.scarletia.feiyuefanlu.ui.screens.SettingsScreen
import com.scarletia.feiyuefanlu.ui.screens.StatsScreen
import com.scarletia.feiyuefanlu.ui.screens.TrailerHubScreen
import com.scarletia.feiyuefanlu.ui.theme.FeiyueTheme
import com.scarletia.feiyuefanlu.ui.viewmodel.MainViewModel
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UsageLogger.logLifecycle("MainActivity", "create")
        enableEdgeToEdge()
        setContent { FeiyueRoot() }
    }

    override fun onStop() {
        UsageLogger.logLifecycle("MainActivity", "stop")
        UsageLogger.flush()
        super.onStop()
    }
}

private enum class MainTab { SEASON, FEED, LIBRARY, STATS }

@Composable
private fun FeiyueRoot(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val view = LocalView.current
    val app = context.applicationContext as FeiyueApp
    val scope = rememberCoroutineScope()

    val coverResolver by app.landscapeCoverResolver.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val selectedSeason by vm.selectedSeason.collectAsStateWithLifecycle()
    val filteredItems by vm.filteredSeasonItems.collectAsStateWithLifecycle()
    val filters by vm.filters.collectAsStateWithLifecycle()
    val watchRecords by vm.watchRecords.collectAsStateWithLifecycle()
    val feedState by vm.feedState.collectAsStateWithLifecycle()
    val feedSection by vm.feedSection.collectAsStateWithLifecycle()
    val feedFilter by vm.feedFilter.collectAsStateWithLifecycle()
    val trailerFilter by vm.trailerFilter.collectAsStateWithLifecycle()
    val selectedAnime by vm.selectedAnime.collectAsStateWithLifecycle()
    val inlineState by vm.inlineTrailerState.collectAsStateWithLifecycle()
    val seasonBundle by vm.seasonBundle.collectAsStateWithLifecycle()
    val seasonLoading by vm.seasonLoading.collectAsStateWithLifecycle()
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val episodesLoading by vm.episodesLoading.collectAsStateWithLifecycle()
    val staff by vm.staff.collectAsStateWithLifecycle()
    val staffLoading by vm.staffLoading.collectAsStateWithLifecycle()
    val toastMsg by vm.toastMessage.collectAsStateWithLifecycle()
    val searchResults by vm.searchResults.collectAsStateWithLifecycle()
    val connectivity by vm.connectivity.collectAsStateWithLifecycle()
    val testing by vm.testingConnectivity.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.SEASON) }
    var showSettings by remember { mutableStateOf(false) }
    var showSeasonPicker by remember { mutableStateOf(false) }
    var showFilter by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var crossSeason by remember { mutableStateOf(false) }
    var pendingImportRaw by remember { mutableStateOf<String?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }
    var lastBackAt by remember { mutableLongStateOf(0L) }

    val page = when {
        showSettings -> "settings"
        selectedAnime != null -> "detail/" + selectedAnime!!.id
        else -> "tab/" + currentTab.name
    }
    val previousPage = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(page) {
        if (previousPage[0] != page) {
            UsageLogger.logPageChange(from = previousPage[0], to = page)
            previousPage[0] = page
        }
    }

    val recordMap = remember(watchRecords) { watchRecords.associateBy { it.animeId } }

    LaunchedEffect(toastMsg) {
        toastMsg?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.clearToast()
        }
    }

    fun haptic() {
        if (settings.haptics) view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = vm.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }.onSuccess { vm.showToast("追番记录已导出。") }
                    .onFailure { vm.showToast("导出失败：${it.message}") }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (!raw.isNullOrBlank()) pendingImportRaw = raw
            }
        }
    }

    val playing = inlineState is InlineTrailerUiState.Playing || inlineState is InlineTrailerUiState.SwitchingFallback
    val fullscreen = (inlineState as? InlineTrailerUiState.Playing)?.isFullscreen == true

    BackHandler(enabled = fullscreen) { vm.setInlineFullscreen(false) }
    BackHandler(enabled = !fullscreen && playing) { vm.closeInlinePlayer() }
    // Let Android 14+ own the root gesture, including back-to-home preview.
    BackHandler(enabled = android.os.Build.VERSION.SDK_INT < 34 && !playing &&
        selectedAnime == null && !showSettings && !showSearch && !showFilter &&
        !showSeasonPicker && pendingImportRaw == null) {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 1800) {
            (context as? ComponentActivity)?.finish()
        } else {
            lastBackAt = now
            vm.showToast("再滑一次退出绯月番录")
        }
    }

    CompositionLocalProvider(LocalLandscapeCoverResolver provides coverResolver) {
        FeiyueTheme(mode = settings.themeMode) {
            Box(Modifier.fillMaxSize()) {
                FeiyueMeshBackground()
                Box(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .statusBarsPadding(),
                ) {
                    when (currentTab) {
                        MainTab.SEASON -> SeasonScreen(
                            selectedSeason = selectedSeason,
                            items = filteredItems,
                            filters = filters,
                            watchRecords = recordMap,
                            cacheHint = if (seasonBundle?.stale == true) "显示的是缓存数据" else null,
                            loading = seasonLoading,
                            onSeasonClick = { showSeasonPicker = true },
                            onSearch = { showSearch = true },
                            onFilter = { showFilter = true },
                            onAllDays = { vm.updateFilters(filters.copy(weekday = null, todayOnly = false, movieOva = false)) },
                            onToday = { vm.updateFilters(filters.copy(todayOnly = true, movieOva = false, weekday = null)) },
                            onWeekday = { day ->
                                vm.updateFilters(filters.copy(weekday = day, todayOnly = false, movieOva = false))
                            },
                            onMovieOva = { vm.updateFilters(filters.copy(movieOva = true, todayOnly = false, weekday = null)) },
                            onOpenDetail = vm::openDetail,
                            onPlayTrailer = { vm.openDetail(it, autoPlay = true) },
                            onQuickWatch = { haptic(); vm.setWatchStatus(it, WatchStatus.PLAN) },
                        )
                        MainTab.LIBRARY -> LibraryScreen(
                            records = watchRecords,
                            onIncrement = vm::incrementEpisode,
                            onDelete = vm::deleteWatchRecord,
                            onOpen = { rec ->
                                val anime = vm.findAnime(rec.animeId) ?: com.scarletia.feiyuefanlu.domain.AnimeItem(
                                    id = rec.animeId,
                                    titleCn = rec.title,
                                    titleJa = rec.titleOriginal,
                                    coverUrl = rec.coverUrl,
                                    episodes = rec.totalEpisodes,
                                    airWeekday = rec.airingWeekday,
                                    seasonYear = rec.seasonYear ?: selectedSeason.year,
                                    season = rec.season ?: selectedSeason.season,
                                )
                                vm.openDetail(anime)
                            },
                            onOpenSettings = { showSettings = true },
                        )
                        MainTab.FEED -> TrailerHubScreen(
                            seasonLabel = selectedSeason.label,
                            section = feedSection,
                            feedFilter = feedFilter,
                            trailerFilter = trailerFilter,
                            feedState = feedState,
                            seasonItems = seasonBundle?.items.orEmpty(),
                            watchRecords = watchRecords,
                            onSection = vm::setFeedSection,
                            onFeedFilter = vm::setFeedFilter,
                            onTrailerFilter = vm::setTrailerFilter,
                            onRefresh = { vm.refreshFeed(true) },
                            onMarkSeen = vm::markFeedSeen,
                            onOpenFeed = vm::openFeedItem,
                            onOpenDetail = vm::openDetail,
                            onPlayTrailer = { vm.openDetail(it, autoPlay = true) },
                        )
                        MainTab.STATS -> StatsScreen(
                            records = watchRecords,
                            settings = settings,
                            seasonRef = selectedSeason,
                            onExportBackup = { exportLauncher.launch("feiyuefanlu-backup.json") },
                            onImportBackup = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            onOpenSettings = { showSettings = true },
                            onGoSeason = { currentTab = MainTab.SEASON },
                            onCalendarPlus = { vm.incrementEpisode(it, 1) },
                        )
                    }
                }
                val dockLocked = selectedAnime != null ||
                    showSettings ||
                    showFilter ||
                    showSeasonPicker ||
                    showSearch ||
                    pendingImportRaw != null
                if (selectedAnime != null) {
                    val item = selectedAnime!!
                    BackPreview(enabled = !playing, dismiss = vm::closeDetail) {
                        DetailScreen(
                            item = item,
                            record = recordMap[item.id],
                            inlineState = inlineState,
                            episodes = episodes,
                            episodesLoading = episodesLoading,
                            staff = staff,
                            staffLoading = staffLoading,
                            onBack = vm::closeDetail,
                            onPlayTrailer = vm::requestInlinePlay,
                            onClosePlayer = vm::closeInlinePlayer,
                            onToggleMute = {
                                val muted = (inlineState as? InlineTrailerUiState.Playing)?.isMuted ?: false
                                vm.setInlineMuted(!muted)
                            },
                            onPlayerFailure = vm::onInlinePlayerError,
                            onFullscreenChanged = vm::setInlineFullscreen,
                            onSelectStatus = { vm.setWatchStatus(item, it) },
                            onProgress = vm::updateProgress,
                            onScore = vm::setScore,
                            onRewatch = vm::incrementRewatch,
                            onSaveNote = vm::saveNote,
                            onMarkEpisode = vm::markWatchedTo,
                        )
                    }
                }
                if (!showSettings && !showSearch && selectedAnime == null) {
                    FloatingGlassNav(
                        selectedIndex = currentTab.ordinal,
                        unread = feedState.unread,
                        enabled = !dockLocked,
                        haptics = settings.haptics,
                        onSelect = {
                            currentTab = MainTab.entries[it]
                            if (currentTab == MainTab.FEED) vm.markFeedSeen()
                        },
                    )
                }
                if (showSettings) {
                    BackPreview(enabled = pendingImportRaw == null, dismiss = { showSettings = false }) {
                        SettingsScreen(
                            settings = settings,
                            connectivity = connectivity,
                            testing = testing,
                            onBack = { showSettings = false },
                            onThemeModeChange = { haptic(); vm.setThemeMode(it) },
                            onHapticsChange = vm::setHaptics,
                            onIncludePlanChange = vm::setIncludePlanStats,
                            onSaveNetwork = vm::setNetworkSettings,
                            onTestConnectivity = vm::testConnectivity,
                            onExportBackup = { exportLauncher.launch("feiyuefanlu-backup.json") },
                            onImportBackup = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        )
                    }
                }
                if (showSeasonPicker) {
                    SeasonPickerSheet(vm.availableSeasons, selectedSeason, onSelect = { vm.loadSeason(it) }) {
                        showSeasonPicker = false
                    }
                }
                if (showFilter) {
                    FilterSheet(filters, onChange = vm::updateFilters, onReset = vm::resetFilters) { showFilter = false }
                }
                if (showSearch) {
                    BackPreview(enabled = true, dismiss = { showSearch = false }) {
                        SearchOverlay(
                            query = searchQuery,
                            history = settings.searchHistory,
                            results = if (searchQuery.isBlank()) emptyList() else if (crossSeason) searchResults else searchResults.ifEmpty {
                                filteredItems.filter { it.displayTitle.contains(searchQuery, true) }
                            },
                            crossSeason = crossSeason,
                            onQuery = {
                                searchQuery = it
                                if (crossSeason) vm.clearSearchResults() else vm.searchCurrentSeason(it)
                            },
                            onSubmit = {
                                if (!crossSeason) vm.rememberSearch(searchQuery)
                                if (crossSeason) vm.searchCrossSeason(searchQuery) else vm.searchCurrentSeason(searchQuery)
                            },
                            onToggleCross = {
                                crossSeason = it
                                if (it) vm.clearSearchResults() else vm.searchCurrentSeason(searchQuery)
                            },
                            onHistory = {
                                searchQuery = it
                                if (crossSeason) vm.searchCrossSeason(it) else vm.searchCurrentSeason(it)
                            },
                            onClearHistory = vm::clearSearchHistory,
                            onOpen = {
                                showSearch = false
                                vm.openDetail(it)
                            },
                            onClose = { showSearch = false },
                        )
                    }
                }
                pendingImportRaw?.let { raw ->
                    if (!confirmReplace) {
                        ImportModeDialog(
                            onMerge = {
                                vm.importBackupJson(raw, ImportMode.MERGE)
                                pendingImportRaw = null
                            },
                            onReplace = { confirmReplace = true },
                            onDismiss = { pendingImportRaw = null },
                        )
                    } else {
                        ConfirmReplaceDialog(
                            onConfirm = {
                                vm.importBackupJson(raw, ImportMode.REPLACE)
                                pendingImportRaw = null
                                confirmReplace = false
                            },
                            onDismiss = { confirmReplace = false },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackPreview(
    enabled: Boolean,
    dismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val fraction = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val active by androidx.compose.runtime.rememberUpdatedState(enabled)
    var direction by remember { mutableStateOf(1f) }
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event ->
                direction = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                fraction.snapTo(event.progress.coerceIn(0f, 1f))
            }
            if (active) dismiss() else fraction.snapTo(0f)
        } catch (cancel: CancellationException) {
            // The gesture coroutine is cancelled. The composition owns the return animation.
            scope.launch { fraction.animateTo(0f, tween(160)) }
            throw cancel
        }
    }
    val corners = remember { RoundedCornerShape(22.dp) }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val p = fraction.value
                scaleX = 1f - 0.1f * p
                scaleY = scaleX
                translationX = direction * 28.dp.toPx() * p
                shape = corners
                clip = p > 0f
            }
            // Keep taps in blank regions from reaching the tab underneath.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) { content() }
}
