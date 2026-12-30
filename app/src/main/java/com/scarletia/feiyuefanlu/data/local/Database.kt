package com.scarletia.feiyuefanlu.data.local

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import com.scarletia.feiyuefanlu.domain.EpisodeCache
import com.scarletia.feiyuefanlu.domain.Season
import com.scarletia.feiyuefanlu.domain.StaffBundle
import com.scarletia.feiyuefanlu.domain.WatchRecord
import com.scarletia.feiyuefanlu.domain.WatchStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Entity(tableName = "watch_records")
data class WatchRecordEntity(
    @PrimaryKey @ColumnInfo(name = "anime_id") val animeId: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "title_original") val titleOriginal: String,
    @ColumnInfo(name = "cover_url") val coverUrl: String,
    @ColumnInfo(name = "season_year") val seasonYear: Int?,
    @ColumnInfo(name = "season") val season: String?,
    @ColumnInfo(name = "total_episodes") val totalEpisodes: Int?,
    @ColumnInfo(name = "genres_json") val genresJson: String,
    @ColumnInfo(name = "airing_weekday") val airingWeekday: Int?,
    @ColumnInfo(name = "airing_time") val airingTime: String?,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "watched_episodes") val watchedEpisodes: Int,
    @ColumnInfo(name = "episode_duration_min") val episodeDurationMin: Int?,
    @ColumnInfo(name = "score") val score: Int?,
    @ColumnInfo(name = "note") val note: String,
    @ColumnInfo(name = "started_at") val startedAt: String?,
    @ColumnInfo(name = "completed_at") val completedAt: String?,
    @ColumnInfo(name = "rewatch_count") val rewatchCount: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "season_cache")
data class SeasonCacheEntity(
    @PrimaryKey @ColumnInfo(name = "season_key") val seasonKey: String,
    @ColumnInfo(name = "json") val json: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
    @ColumnInfo(name = "source_status") val sourceStatus: String,
)

private val dbJson = Json { ignoreUnknownKeys = true }

fun WatchRecordEntity.toDomain(): WatchRecord = WatchRecord(
    animeId = animeId,
    title = title,
    titleOriginal = titleOriginal,
    coverUrl = coverUrl,
    seasonYear = seasonYear,
    season = season?.let { runCatching { Season.valueOf(it) }.getOrNull() },
    totalEpisodes = totalEpisodes,
    genres = runCatching { dbJson.decodeFromString<List<String>>(genresJson) }.getOrDefault(emptyList()),
    airingWeekday = airingWeekday,
    airingTime = airingTime,
    status = runCatching { WatchStatus.valueOf(status) }.getOrDefault(WatchStatus.PLAN),
    watchedEpisodes = watchedEpisodes,
    episodeDurationMin = episodeDurationMin,
    score = score,
    note = note,
    startedAt = startedAt,
    completedAt = completedAt,
    rewatchCount = rewatchCount,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun WatchRecord.toEntity(): WatchRecordEntity = WatchRecordEntity(
    animeId = animeId,
    title = title,
    titleOriginal = titleOriginal,
    coverUrl = coverUrl,
    seasonYear = seasonYear,
    season = season?.name,
    totalEpisodes = totalEpisodes,
    genresJson = dbJson.encodeToString(genres),
    airingWeekday = airingWeekday,
    airingTime = airingTime,
    status = status.name,
    watchedEpisodes = watchedEpisodes,
    episodeDurationMin = episodeDurationMin,
    score = score,
    note = note,
    startedAt = startedAt,
    completedAt = completedAt,
    rewatchCount = rewatchCount,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

@Dao
interface WatchRecordDao {
    @Query("SELECT * FROM watch_records ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<WatchRecordEntity>>

    @Query("SELECT * FROM watch_records WHERE anime_id = :animeId LIMIT 1")
    fun observeById(animeId: String): Flow<WatchRecordEntity?>

    @Query("SELECT * FROM watch_records ORDER BY updated_at DESC")
    suspend fun getAll(): List<WatchRecordEntity>

    @Query("SELECT * FROM watch_records WHERE anime_id = :animeId LIMIT 1")
    suspend fun getById(animeId: String): WatchRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<WatchRecordEntity>)

    @Update
    suspend fun update(entity: WatchRecordEntity)

    @Query("DELETE FROM watch_records WHERE anime_id = :animeId")
    suspend fun delete(animeId: String)

    @Query("DELETE FROM watch_records")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(entities: List<WatchRecordEntity>) {
        deleteAll()
        upsertAll(entities)
    }
}

@Dao
interface SeasonCacheDao {
    @Query("SELECT * FROM season_cache WHERE season_key = :seasonKey LIMIT 1")
    suspend fun get(seasonKey: String): SeasonCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SeasonCacheEntity)
}

@Database(
    entities = [WatchRecordEntity::class, SeasonCacheEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchRecordDao(): WatchRecordDao
    abstract fun seasonCacheDao(): SeasonCacheDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "feiyuefanlu.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}

class DetailCache(context: Context) {
    private val dir: File = File(context.filesDir, "detail_cache").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    private fun sanitize(input: String): String = input.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    fun readEpisodes(animeId: String): EpisodeCache? =
        File(dir, "${sanitize(animeId)}_episodes.json")
            .takeIf { it.exists() }
            ?.let { runCatching { json.decodeFromString<EpisodeCache>(it.readText()) }.getOrNull() }

    fun writeEpisodes(cache: EpisodeCache) {
        runCatching {
            File(dir, "${sanitize(cache.animeId)}_episodes.json").writeText(json.encodeToString(cache))
        }
    }

    fun readStaff(animeId: String): StaffBundle? =
        File(dir, "${sanitize(animeId)}_staff.json")
            .takeIf { it.exists() }
            ?.let { runCatching { json.decodeFromString<StaffBundle>(it.readText()) }.getOrNull() }

    fun writeStaff(bundle: StaffBundle) {
        runCatching {
            File(dir, "${sanitize(bundle.animeId)}_staff.json").writeText(json.encodeToString(bundle))
        }
    }
}
