package com.scarletia.feiyuefanlu.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.scarletia.feiyuefanlu.domain.DataSourceMode
import com.scarletia.feiyuefanlu.domain.Season
import com.scarletia.feiyuefanlu.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "feiyue_settings")

data class NetworkSettings(
    val autoFailover: Boolean = true,
    val customApiBase: String = "",
    val customCoverBase: String = "",
    val dataSourceMode: DataSourceMode = DataSourceMode.AUTO,
    val dohEnabled: Boolean = true,
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val haptics: Boolean = true,
    val defaultDurationMin: Int = 24,
    val includePlanStats: Boolean = false,
    val lastSeasonYear: Int = 2027,
    val lastSeason: Season = Season.WINTER,
    val network: NetworkSettings = NetworkSettings(),
    val searchHistory: List<String> = emptyList(),
)

class SettingsStore(private val context: Context) {
    private val keyThemeMode = stringPreferencesKey("theme_mode")
    private val keyHaptics = booleanPreferencesKey("haptics")
    private val keyDefaultDuration = intPreferencesKey("default_duration_min")
    private val keyIncludePlanStats = booleanPreferencesKey("include_plan_stats")
    private val keyLastSeasonYear = intPreferencesKey("last_season_year")
    private val keyLastSeason = stringPreferencesKey("last_season")
    private val keyAutoFailover = booleanPreferencesKey("auto_failover")
    private val keyCustomApiBase = stringPreferencesKey("custom_api_base")
    private val keyCustomCoverBase = stringPreferencesKey("custom_cover_base")
    private val keyDataSourceMode = stringPreferencesKey("data_source_mode")
    private val keyDohEnabled = booleanPreferencesKey("doh_enabled")
    private val keySearchHistory = stringPreferencesKey("search_history")

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[keyThemeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            haptics = prefs[keyHaptics] ?: true,
            defaultDurationMin = prefs[keyDefaultDuration] ?: 24,
            includePlanStats = prefs[keyIncludePlanStats] ?: false,
            lastSeasonYear = prefs[keyLastSeasonYear] ?: 2027,
            lastSeason = prefs[keyLastSeason]?.let { runCatching { Season.valueOf(it) }.getOrNull() } ?: Season.WINTER,
            network = NetworkSettings(
                autoFailover = prefs[keyAutoFailover] ?: true,
                customApiBase = prefs[keyCustomApiBase] ?: "",
                customCoverBase = prefs[keyCustomCoverBase] ?: "",
                dataSourceMode = DataSourceMode.fromStorage(prefs[keyDataSourceMode]),
                dohEnabled = prefs[keyDohEnabled] ?: true,
            ),
            searchHistory = prefs[keySearchHistory]
                ?.split('\u0001')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty(),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[keyThemeMode] = mode.name }
    }

    suspend fun setHaptics(enabled: Boolean) {
        context.dataStore.edit { it[keyHaptics] = enabled }
    }

    suspend fun setIncludePlanStats(include: Boolean) {
        context.dataStore.edit { it[keyIncludePlanStats] = include }
    }

    suspend fun setDefaultDurationMin(minutes: Int) {
        context.dataStore.edit { it[keyDefaultDuration] = minutes.coerceIn(1, 180) }
    }

    suspend fun setLastSeason(year: Int, season: Season) {
        context.dataStore.edit {
            it[keyLastSeasonYear] = year
            it[keyLastSeason] = season.name
        }
    }

    suspend fun setNetworkSettings(network: NetworkSettings) {
        context.dataStore.edit {
            it[keyAutoFailover] = network.autoFailover
            it[keyCustomApiBase] = network.customApiBase.trim()
            it[keyCustomCoverBase] = network.customCoverBase.trim()
            it[keyDataSourceMode] = network.dataSourceMode.storage
            it[keyDohEnabled] = network.dohEnabled
        }
    }

    suspend fun addSearchHistory(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[keySearchHistory]
                ?.split('\u0001')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val next = (listOf(q) + current.filter { it != q }).take(6)
            prefs[keySearchHistory] = next.joinToString("\u0001")
        }
    }

    suspend fun clearSearchHistory() {
        context.dataStore.edit { it.remove(keySearchHistory) }
    }
}
