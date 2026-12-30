package com.scarletia.feiyuefanlu.data.repository

import android.content.Context
import com.scarletia.feiyuefanlu.data.local.SeasonCacheDao
import com.scarletia.feiyuefanlu.data.local.SeasonCacheEntity
import com.scarletia.feiyuefanlu.data.local.WatchRecordDao
import com.scarletia.feiyuefanlu.data.local.toDomain
import com.scarletia.feiyuefanlu.data.local.toEntity
import com.scarletia.feiyuefanlu.data.remote.ApiClients
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.BackupEngine
import com.scarletia.feiyuefanlu.domain.FeedSnapshot
import com.scarletia.feiyuefanlu.domain.ImportMode
import com.scarletia.feiyuefanlu.domain.Season
import com.scarletia.feiyuefanlu.domain.SeasonBundle
import com.scarletia.feiyuefanlu.domain.SeasonRef
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchRules
import com.scarletia.feiyuefanlu.domain.WatchStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

class SeasonRepository(
    private val context: Context,
    private val cacheDao: SeasonCacheDao,
    private val apiClients: ApiClients,
) {
    val availableSeasons: List<SeasonRef> = listOf(
        SeasonRef(2027, Season.WINTER),
        SeasonRef(2026, Season.FALL),
    )

    suspend fun loadSeason(ref: SeasonRef, forceRefresh: Boolean = false): SeasonBundle =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                val cached = cacheDao.get(ref.key)
                if (cached != null) {
                    val parsed = runCatching {
                        apiClients.json.decodeFromString<SeasonBundle>(cached.json)
                    }.getOrNull()
                    if (parsed != null && parsed.items.isNotEmpty()) {
                        return@withContext parsed
                    }
                }
            }

            // Load bundled fallback JSON from assets/fallback/season_<year>_<season>.json
            val assetPath = "fallback/season_${ref.key}.json"
            val fallbackRaw = runCatching {
                context.assets.open(assetPath).bufferedReader().use { it.readText() }
            }.getOrNull()

            val bundle = if (!fallbackRaw.isNullOrBlank()) {
                runCatching { apiClients.json.decodeFromString<SeasonBundle>(fallbackRaw) }
                    .getOrNull()
            } else {
                null
            } ?: SeasonBundle(
                seasonYear = ref.year,
                season = ref.season,
                fetchedAt = System.currentTimeMillis(),
                stale = true,
                items = emptyList(),
            )

            if (bundle.items.isNotEmpty()) {
                cacheDao.upsert(
                    SeasonCacheEntity(
                        seasonKey = ref.key,
                        json = apiClients.json.encodeToString(bundle),
                        fetchedAt = bundle.fetchedAt,
                        sourceStatus = if (bundle.stale) "fallback" else "live",
                    )
                )
            }
            bundle
        }

    suspend fun resolveTrailerFor(item: AnimeItem): AnimeItem =
        apiClients.resolveBilibiliTrailer(item)
}

class WatchRepository(
    private val dao: WatchRecordDao,
) {
    fun observeAll(): Flow<List<WatchRecord>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getAll(): List<WatchRecord> =
        dao.getAll().map { it.toDomain() }

    suspend fun upsertFromAnime(item: AnimeItem, status: WatchStatus) {
        val existing = dao.getById(item.id)?.toDomain()
        val updated = if (existing != null) {
            WatchRules.sanitize(existing.copy(status = status))
        } else {
            WatchRules.fromAnime(item, status)
        }
        dao.upsert(updated.toEntity())
    }

    suspend fun saveRecord(record: WatchRecord) {
        dao.upsert(WatchRules.sanitize(record).toEntity())
    }

    suspend fun incrementEpisode(animeId: String, delta: Int = 1) {
        val current = dao.getById(animeId)?.toDomain() ?: return
        dao.upsert(WatchRules.incrementEpisode(current, delta).toEntity())
    }

    suspend fun deleteRecord(animeId: String) {
        dao.delete(animeId)
    }

    suspend fun exportBackupJson(): String =
        BackupEngine.exportJson(getAll())

    suspend fun importBackupJson(rawJson: String, mode: ImportMode): Int {
        val existing = getAll()
        val plan = BackupEngine.planImport(rawJson, existing, mode)
        val entities = plan.toUpsert.map { it.toEntity() }
        if (mode == ImportMode.OVERWRITE) {
            dao.replaceAll(entities)
        } else {
            dao.upsertAll(entities)
        }
        return entities.size
    }
}

class FeedRepository(
    private val apiClients: ApiClients,
) {
    suspend fun loadFeed(seasonItems: List<AnimeItem>): FeedSnapshot {
        val (items, statuses) = apiClients.fetchSeasonFeed(seasonItems)
        return FeedSnapshot(
            items = items,
            statuses = statuses,
            fetchedAt = System.currentTimeMillis(),
        )
    }
}
