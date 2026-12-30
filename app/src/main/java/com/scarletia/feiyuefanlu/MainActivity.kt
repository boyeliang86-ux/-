package com.scarletia.feiyuefanlu

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.scarletia.feiyuefanlu.domain.ImportMode
import com.scarletia.feiyuefanlu.domain.WatchStatus
import com.scarletia.feiyuefanlu.ui.components.TrailerPlayerSheet
import com.scarletia.feiyuefanlu.ui.landscape.LocalLandscapeCoverResolver
import com.scarletia.feiyuefanlu.ui.screens.DetailScreen
import com.scarletia.feiyuefanlu.ui.screens.FeedScreen
import com.scarletia.feiyuefanlu.ui.screens.LibraryScreen
import com.scarletia.feiyuefanlu.ui.screens.SeasonScreen
import com.scarletia.feiyuefanlu.ui.screens.SettingsScreen
import com.scarletia.feiyuefanlu.ui.screens.StatsScreen
import com.scarletia.feiyuefanlu.ui.theme.FeiyueTheme
import com.scarletia.feiyuefanlu.ui.theme.LocalFeiyueColors
import com.scarletia.feiyuefanlu.ui.viewmodel.MainViewModel
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UsageLogger.logLifecycle("MainActivity", "create")
        enableEdgeToEdge()
        setContent {
            FeiyueRoot()
        }
    }

    override fun onStop() {
        UsageLogger.logLifecycle("MainActivity", "stop")
        UsageLogger.flush()
        super.onStop()
    }
}

private enum class MainTab(val label: String) {
    SEASON("新番"),
    LIBRARY("追番"),
    FEED("动态"),
    STATS("统计"),
}

@Composable
private fun FeiyueRoot(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val app = context.applicationContext as FeiyueApp
    val scope = rememberCoroutineScope()

    val coverResolver by app.landscapeCoverResolver.collectAsState()
    val settings by vm.settings.collectAsState()
    val selectedSeason by vm.selectedSeason.collectAsState()
    val filteredItems by vm.filteredSeasonItems.collectAsState()
    val filters by vm.filters.collectAsState()
    val watchRecords by vm.watchRecords.collectAsState()
    val feedState by vm.feedState.collectAsState()
    val selectedAnime by vm.selectedAnime.collectAsState()
    val activeTrailer by vm.activeTrailerItem.collectAsState()
    val isResolvingTrailer by vm.isResolvingTrailer.collectAsState()
    val nameSearchPvState by vm.nameSearchPvState.collectAsState()
    val toastMsg by vm.toastMessage.collectAsState()

    var currentTab by remember { mutableStateOf(MainTab.SEASON) }
    var showSettings by remember { mutableStateOf(false) }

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

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = vm.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }.onSuccess {
                    vm.showToast("追番记录已导出。")
                }.onFailure {
                    vm.showToast("导出失败：${it.message}")
                }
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
                if (!raw.isNullOrBlank()) {
                    vm.importBackupJson(raw, ImportMode.MERGE)
                }
            }
        }
    }

    CompositionLocalProvider(LocalLandscapeCoverResolver provides coverResolver) {
        FeiyueTheme(mode = settings.themeMode) {
            val colors = LocalFeiyueColors.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.background),
            ) {
                when {
                    showSettings -> {
                        SettingsScreen(
                            settings = settings,
                            onBack = { showSettings = false },
                            onThemeModeChange = vm::setThemeMode,
                            onHapticsChange = vm::setHaptics,
                            onIncludePlanChange = vm::setIncludePlanStats,
                            onSaveNetwork = vm::setNetworkSettings,
                            onExportBackup = { exportLauncher.launch("feiyuefanlu_backup.json") },
                            onImportBackup = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        )
                    }
                    selectedAnime != null -> {
                        val item = selectedAnime!!
                        DetailScreen(
                            item = item,
                            record = recordMap[item.id],
                            onBack = vm::closeDetail,
                            onPlayTrailer = { vm.openTrailer(item) },
                            onSelectStatus = { status -> vm.setWatchStatus(item, status) },
                        )
                    }
                    else -> {
                        Scaffold(
                            containerColor = colors.background,
                            bottomBar = {
                                NavigationBar(containerColor = colors.surfaceElevated) {
                                    MainTab.entries.forEach { tab ->
                                        val icon = when (tab) {
                                            MainTab.SEASON -> Icons.Default.Explore
                                            MainTab.LIBRARY -> Icons.Default.Bookmark
                                            MainTab.FEED -> Icons.Default.DynamicFeed
                                            MainTab.STATS -> Icons.Default.BarChart
                                        }
                                        NavigationBarItem(
                                            selected = currentTab == tab,
                                            onClick = { currentTab = tab },
                                            icon = { Icon(icon, contentDescription = tab.label) },
                                            label = { Text(tab.label) },
                                        )
                                    }
                                }
                            },
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                when (currentTab) {
                                    MainTab.SEASON -> SeasonScreen(
                                        seasons = vm.availableSeasons,
                                        selectedSeason = selectedSeason,
                                        items = filteredItems,
                                        filters = filters,
                                        watchRecords = recordMap,
                                        onSelectSeason = { vm.loadSeason(it) },
                                        onQueryChange = vm::updateQuery,
                                        onWeekdayToggle = vm::updateWeekday,
                                        onSortChange = vm::updateSort,
                                        onOpenDetail = vm::openDetail,
                                        onPlayTrailer = vm::openTrailer,
                                        onQuickWatch = { vm.setWatchStatus(it, WatchStatus.WATCHING) },
                                        onOpenSettings = { showSettings = true },
                                    )
                                    MainTab.LIBRARY -> LibraryScreen(
                                        records = watchRecords,
                                        onIncrement = vm::incrementEpisode,
                                        onDelete = vm::deleteWatchRecord,
                                    )
                                    MainTab.FEED -> FeedScreen(
                                        seasonItems = filteredItems,
                                        watchRecords = watchRecords,
                                        feedState = feedState,
                                        onPlayTrailer = vm::openTrailer,
                                        onOpenDetail = vm::openDetail,
                                    )
                                    MainTab.STATS -> StatsScreen(
                                        records = watchRecords,
                                        settings = settings,
                                        onExportBackup = { exportLauncher.launch("feiyuefanlu_backup.json") },
                                        onImportBackup = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                                    )
                                }
                            }
                        }
                    }
                }

                activeTrailer?.let { item ->
                    TrailerPlayerSheet(
                        item = item,
                        isResolvingBilibili = isResolvingTrailer,
                        nameSearchPvState = nameSearchPvState,
                        onSearchBilibiliPvByName = { force -> vm.searchBilibiliPvByName(item, force) },
                        onSelectNameSearchCandidate = vm::selectNameSearchPvCandidate,
                        onDismiss = vm::closeTrailer,
                        onPrev = { vm.stepTrailer(-1) },
                        onNext = { vm.stepTrailer(1) },
                        onWant = { vm.setWatchStatus(item, WatchStatus.PLAN) },
                        onWatching = { vm.setWatchStatus(item, WatchStatus.WATCHING) },
                    )
                }
            }
        }
    }
}
