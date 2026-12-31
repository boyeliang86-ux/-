package com.scarletia.feiyuefanlu.data.repository

import android.content.Context
import com.scarletia.feiyuefanlu.data.local.DetailCache
import com.scarletia.feiyuefanlu.data.local.SeasonCacheDao
import com.scarletia.feiyuefanlu.data.local.SeasonCacheEntity
import com.scarletia.feiyuefanlu.data.local.WatchRecordDao
import com.scarletia.feiyuefanlu.data.local.toDomain
import com.scarletia.feiyuefanlu.data.local.toEntity
import com.scarletia.feiyuefanlu.data.remote.ApiClients
import com.scarletia.feiyuefanlu.data.remote.FeedRemoteClient
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.BackupEngine
import com.scarletia.feiyuefanlu.domain.EpisodeCache
import com.scarletia.feiyuefanlu.domain.FeedLinker
import com.scarletia.feiyuefanlu.domain.FeedLoadState
import com.scarletia.feiyuefanlu.domain.FeedSnapshot
import com.scarletia.feiyuefanlu.domain.FeedSource
import com.scarletia.feiyuefanlu.domain.ImportMode
import com.scarletia.feiyuefanlu.domain.ImportPlan
import com.scarletia.feiyuefanlu.domain.SeasonBundle
import com.scarletia.feiyuefanlu.domain.SeasonCalendar
import com.scarletia.feiyuefanlu.domain.SeasonRef
import com.scarletia.feiyuefanlu.domain.StaffBundle
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchRules
import com.scarletia.feiyuefanlu.domain.WatchStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File

class SeasonRepository(
    private val context: Context,
    private val cacheDao: SeasonCacheDao,
    private val apiClients: ApiClients,
    private val detailCache: DetailCache,
) {
    val availableSeasons: List<SeasonRef> = SeasonCalendar.availableSeasons()

    suspend fun loadSeason(ref: SeasonRef, forceRefresh: Boolean = false): SeasonBundle =
        withContext(Dispatchers.IO) {
            val cachedEntity = cacheDao.get(ref.key)
            val cached = cachedEntity?.let {
                runCatching { apiClients.json.decodeFromString<SeasonBundle>(it.json) }.getOrNull()
            }
            val ttl = SeasonCalendar.ttlMillis(ref)
            val cacheFresh = cached != null &&
                cached.items.isNotEmpty() &&
                System.currentTimeMillis() - cached.fetchedAt < ttl
            if (!forceRefresh && cacheFresh) {
                return@withContext cached!!
            }

            val live = runCatching { apiClients.fetchSeasonItems(ref) }.getOrDefault(emptyList())
            if (live.isNotEmpty()) {
                val bundle = SeasonBundle(
                    seasonYear = ref.year,
                    season = ref.season,
                    fetchedAt = System.currentTimeMillis(),
                    stale = false,
                    items = live,
                )
                cacheDao.upsert(
                    SeasonCacheEntity(
                        seasonKey = ref.key,
                        json = apiClients.json.encodeToString(bundle),
                        fetchedAt = bundle.fetchedAt,
                        sourceStatus = "bangumi",
                    )
                )
                return@withContext bundle
            }

            if (cached != null && cached.items.isNotEmpty()) {
                return@withContext cached.copy(stale = true)
            }

            val fallback = readFallback(ref)
            if (fallback.items.isNotEmpty()) {
                cacheDao.upsert(
                    SeasonCacheEntity(
                        seasonKey = ref.key,
                        json = apiClients.json.encodeToString(fallback),
                        fetchedAt = fallback.fetchedAt,
                        sourceStatus = "fallback",
                    )
                )
            }
            fallback
        }

    suspend fun searchCrossSeason(query: String): List<AnimeItem> =
        apiClients.searchSubjects(query)

    suspend fun resolveTrailerFor(item: AnimeItem): AnimeItem =
        apiClients.resolveBilibiliTrailer(item)

    suspend fun loadEpisodes(item: AnimeItem): EpisodeCache = withContext(Dispatchers.IO) {
        detailCache.readEpisodes(item.id)?.let { cached ->
            if (cached.episodes.isNotEmpty()) return@withContext cached
        }
        val bangumiId = item.bangumiId.takeIf { it > 0 }
            ?: item.id.removePrefix("bgm:").toIntOrNull()
            ?: 0
        val episodes = apiClients.fetchEpisodes(item.id, bangumiId)
        val cache = EpisodeCache(item.id, System.currentTimeMillis(), episodes)
        if (episodes.isNotEmpty()) detailCache.writeEpisodes(cache)
        cache
    }

    suspend fun loadStaff(item: AnimeItem): StaffBundle = withContext(Dispatchers.IO) {
        detailCache.readStaff(item.id)?.let { cached ->
            if (cached.groups.isNotEmpty()) return@withContext cached
        }
        val bangumiId = item.bangumiId.takeIf { it > 0 }
            ?: item.id.removePrefix("bgm:").toIntOrNull()
            ?: 0
        val bundle = apiClients.fetchStaff(item.id, bangumiId)
        if (bundle.groups.isNotEmpty()) detailCache.writeStaff(bundle)
        bundle
    }

    private fun readFallback(ref: SeasonRef): SeasonBundle {
        val assetPath = "fallback/season_${ref.key}.json"
        val fallbackRaw = runCatching {
            context.assets.open(assetPath).bufferedReader().use { it.readText() }
        }.getOrNull()
        val bundle = if (!fallbackRaw.isNullOrBlank()) {
            runCatching { apiClients.json.decodeFromString<SeasonBundle>(fallbackRaw) }.getOrNull()
        } else {
            null
        }
        return (bundle ?: SeasonBundle(
            seasonYear = ref.year,
            season = ref.season,
            fetchedAt = System.currentTimeMillis(),
            stale = true,
            items = emptyList(),
        )).copy(stale = true)
    }
}

class WatchRepository(
    private val dao: WatchRecordDao,
) {
    fun observeAll(): Flow<List<WatchRecord>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getAll(): List<WatchRecord> =
        dao.getAll().map { it.toDomain() }

    suspend fun getById(animeId: String): WatchRecord? =
        dao.getById(animeId)?.toDomain()

    suspend fun upsertFromAnime(item: AnimeItem, status: WatchStatus) {
        val existing = dao.getById(item.id)?.toDomain()
        val updated = if (existing != null) {
            WatchRules.setStatus(existing, status)
        } else {
            WatchRules.fromAnime(item, status)
        }
        dao.upsert(updated.toEntity())
    }

    suspend fun saveRecord(record: WatchRecord) {
        dao.upsert(WatchRules.sanitize(record).copy(updatedAt = System.currentTimeMillis()).toEntity())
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

    suspend fun importBackupJson(rawJson: String, mode: ImportMode): ImportPlan {
        val existing = getAll()
        val plan = BackupEngine.planImport(rawJson, existing, mode)
        val entities = plan.records.map { it.toEntity() }
        if (mode == ImportMode.OVERWRITE || mode == ImportMode.REPLACE) {
            dao.replaceAll(entities)
        } else {
            dao.replaceAll(plan.records.map { it.toEntity() })
        }
        return plan
    }
}

class FeedRepository(
    context: Context,
    private val remote: FeedRemoteClient,
    private val json: kotlinx.serialization.json.Json,
) {
    private val cacheFile = File(context.filesDir, "feed_cache.json")
    private val seenFile = File(context.filesDir, "feed_seen.txt")
    private val mutex = Mutex()

    private val _state = MutableStateFlow(FeedLoadState())
    val state: StateFlow<FeedLoadState> = _state.asStateFlow()

    suspend fun loadCache() = withContext(Dispatchers.IO) {
        val snapshot = runCatching {
            if (!cacheFile.exists()) return@runCatching null
            json.decodeFromString<FeedSnapshot>(cacheFile.readText())
        }.getOrNull() ?: return@withContext
        _state.value = FeedLoadState(
            snapshot = snapshot,
            unread = countUnread(snapshot),
        )
    }

    suspend fun refresh(catalog: List<AnimeItem>, force: Boolean) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val current = _state.value
            val snap = current.snapshot
            if (!force && snap.fetchedAt > 0 &&
                System.currentTimeMillis() - snap.fetchedAt < 1_200_000 &&
                snap.items.isNotEmpty()
            ) {
                return@withContext
            }
            _state.value = current.copy(
                loading = snap.items.isEmpty(),
                refreshing = snap.items.isNotEmpty(),
                error = null,
            )
            val (bili, yt, x) = remote.fetchAll()
            fun mergeSource(source: FeedSource, fresh: com.scarletia.feiyuefanlu.data.remote.FeedFetchResult) =
                if (fresh.status.ok) fresh.items else snap.items.filter { it.source == source }

            val merged = (mergeSource(FeedSource.BILIBILI, bili) +
                mergeSource(FeedSource.YOUTUBE, yt) +
                mergeSource(FeedSource.X, x))
                .distinctBy { it.id }
                .map { item ->
                    val matched = FeedLinker.match(item.title + " " + item.summary, catalog)
                    if (matched == null) item else item.copy(
                        relatedAnimeId = matched.id,
                        relatedTitle = matched.displayTitle,
                        relatedCoverUrl = matched.posterUrl,
                    )
                }
                .sortedByDescending { it.publishedAt }
                .take(120)

            val sources = listOf(bili.status, yt.status, x.status)
            val nextSnap = if (merged.isNotEmpty()) {
                FeedSnapshot(merged, sources, System.currentTimeMillis()).also {
                    runCatching { cacheFile.writeText(json.encodeToString(it)) }
                }
            } else {
                FeedSnapshot(snap.items, sources, snap.fetchedAt)
            }
            _state.value = FeedLoadState(
                snapshot = nextSnap,
                loading = false,
                refreshing = false,
                error = if (merged.isEmpty()) "三个来源暂时都没有取回新动态。" else null,
                unread = countUnread(nextSnap),
            )
        }
    }

    suspend fun markSeen() = withContext(Dispatchers.IO) {
        val ids = _state.value.snapshot.items.map { it.id }
        runCatching { seenFile.writeText(ids.joinToString("\n")) }
        _state.value = _state.value.copy(unread = 0)
    }

    private fun countUnread(snapshot: FeedSnapshot): Int {
        if (!seenFile.exists() || seenFile.length() == 0L) {
            return snapshot.items.size.coerceAtMost(99)
        }
        val seen = seenFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return snapshot.items.count { it.id !in seen }
    }
}
