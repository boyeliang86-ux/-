package com.scarletia.feiyuefanlu.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TitleNormalizer {
    private val stripRegex = Regex("[\\s\\p{Punct}「」『』【】（）()・：:！!？?～~—\\-]+")

    fun normalize(title: String): String =
        title.lowercase(Locale.ROOT).replace(stripRegex, "").trim()

    fun similarityKey(title: String): String =
        normalize(title)
            .replace("第二季", "2")
            .replace("第2期", "2")
            .replace("season2", "2")
            .replace("第三季", "3")
            .replace("第3期", "3")
}

object WeekdayParser {
    private val labels = mapOf(
        1 to "周一",
        2 to "周二",
        3 to "周三",
        4 to "周四",
        5 to "周五",
        6 to "周六",
        7 to "周日",
    )

    fun label(weekday: Int?): String = weekday?.let { labels[it] } ?: "待定"
}

enum class SeasonSort(val zh: String) {
    HEAT("热度"),
    SCORE("评分"),
    PREMIERE("首播时间"),
}

enum class LibrarySort(val zh: String) {
    UPDATED("最近更新"),
    SCORE("我的评分"),
    PROGRESS("进度"),
}

data class SeasonFilters(
    val query: String = "",
    val weekday: Int? = null,
    val tag: String? = null,
    val onlyWithTrailer: Boolean = false,
    val sort: SeasonSort = SeasonSort.HEAT,
)

object SeasonFilterEngine {
    fun apply(items: List<AnimeItem>, filters: SeasonFilters): List<AnimeItem> {
        val q = filters.query.trim().lowercase(Locale.ROOT)
        val filtered = items.filter { item ->
            val matchQuery = q.isBlank() ||
                item.titleCn.lowercase(Locale.ROOT).contains(q) ||
                item.titleJa.lowercase(Locale.ROOT).contains(q) ||
                item.aliases.any { it.lowercase(Locale.ROOT).contains(q) } ||
                item.studios.any { it.lowercase(Locale.ROOT).contains(q) } ||
                item.tags.any { it.lowercase(Locale.ROOT).contains(q) }
            val matchWeekday = filters.weekday == null || item.airWeekday == filters.weekday
            val matchTag = filters.tag.isNullOrBlank() || item.tags.contains(filters.tag)
            val matchTrailer = !filters.onlyWithTrailer || item.trailer.hasAnyPlayable
            matchQuery && matchWeekday && matchTag && matchTrailer
        }
        return when (filters.sort) {
            SeasonSort.HEAT -> filtered.sortedByDescending { it.heat }
            SeasonSort.SCORE -> filtered.sortedByDescending { it.score ?: 0.0 }
            SeasonSort.PREMIERE -> filtered.sortedBy { it.premiereDate ?: "9999-99-99" }
        }
    }
}

object TrailerFilterEngine {
    fun apply(items: List<AnimeItem>, filter: String, records: List<WatchRecord>): List<AnimeItem> {
        val recordMap = records.associateBy { it.animeId }
        val base = items.filter { it.trailer.hasAnyPlayable || it.titleCn.isNotBlank() }
        return when (filter) {
            "热门" -> base.sortedByDescending { it.heat }.take(24)
            "在追" -> base.filter { recordMap[it.id]?.status == WatchStatus.WATCHING }
            "想看" -> base.filter { recordMap[it.id]?.status == WatchStatus.PLAN }
            else -> base
        }
    }
}

object WatchRules {
    private fun todayStr(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun sanitize(record: WatchRecord): WatchRecord {
        val maxEp = record.totalEpisodes
        val clampedEp = when {
            record.watchedEpisodes < 0 -> 0
            maxEp != null && maxEp > 0 && record.watchedEpisodes > maxEp -> maxEp
            else -> record.watchedEpisodes
        }
        val clampedScore = record.score?.coerceIn(1, 10)
        return record.copy(
            watchedEpisodes = clampedEp,
            score = clampedScore,
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun fromAnime(item: AnimeItem, status: WatchStatus): WatchRecord {
        val now = System.currentTimeMillis()
        return sanitize(
            WatchRecord(
                animeId = item.id,
                title = item.displayTitle,
                titleOriginal = item.titleJa,
                coverUrl = item.coverUrl,
                seasonYear = item.seasonYear,
                season = item.season,
                totalEpisodes = item.episodes,
                genres = item.tags,
                airingWeekday = item.airWeekday,
                status = status,
                watchedEpisodes = if (status == WatchStatus.COMPLETED) item.episodes ?: 0 else 0,
                startedAt = if (status == WatchStatus.WATCHING) todayStr() else null,
                completedAt = if (status == WatchStatus.COMPLETED) todayStr() else null,
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    fun incrementEpisode(record: WatchRecord, delta: Int = 1): WatchRecord {
        val next = (record.watchedEpisodes + delta).coerceAtLeast(0)
        val total = record.totalEpisodes
        val nextStatus = when {
            total != null && total > 0 && next >= total -> WatchStatus.COMPLETED
            next > 0 && record.status == WatchStatus.PLAN -> WatchStatus.WATCHING
            else -> record.status
        }
        return sanitize(
            record.copy(
                watchedEpisodes = next,
                status = nextStatus,
                startedAt = record.startedAt ?: if (next > 0) todayStr() else null,
                completedAt = if (nextStatus == WatchStatus.COMPLETED) (record.completedAt ?: todayStr()) else record.completedAt,
            )
        )
    }
}

@Serializable
data class BackupRecordDto(
    val animeId: String,
    val title: String,
    val titleOriginal: String = "",
    val coverUrl: String = "",
    val seasonYear: Int? = null,
    val season: String? = null,
    val totalEpisodes: Int? = null,
    val genres: List<String> = emptyList(),
    val airingWeekday: Int? = null,
    val airingTime: String? = null,
    val status: String = WatchStatus.PLAN.name,
    val watchedEpisodes: Int = 0,
    val episodeDurationMin: Int? = null,
    val score: Int? = null,
    val note: String = "",
    val startedAt: String? = null,
    val completedAt: String? = null,
    val rewatchCount: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupFile(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val app: String = "feiyuefanlu",
    val records: List<BackupRecordDto> = emptyList(),
)

enum class ImportMode { MERGE, OVERWRITE }

data class ImportPlan(
    val totalInFile: Int,
    val toUpsert: List<WatchRecord>,
    val mode: ImportMode,
)

class BackupValidationException(message: String) : IllegalArgumentException(message)

object BackupEngine {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportJson(records: List<WatchRecord>): String {
        val dtos = records.map { r ->
            BackupRecordDto(
                animeId = r.animeId,
                title = r.title,
                titleOriginal = r.titleOriginal,
                coverUrl = r.coverUrl,
                seasonYear = r.seasonYear,
                season = r.season?.name,
                totalEpisodes = r.totalEpisodes,
                genres = r.genres,
                airingWeekday = r.airingWeekday,
                airingTime = r.airingTime,
                status = r.status.name,
                watchedEpisodes = r.watchedEpisodes,
                episodeDurationMin = r.episodeDurationMin,
                score = r.score,
                note = r.note,
                startedAt = r.startedAt,
                completedAt = r.completedAt,
                rewatchCount = r.rewatchCount,
                createdAt = r.createdAt,
                updatedAt = r.updatedAt,
            )
        }
        return json.encodeToString(BackupFile(records = dtos))
    }

    fun planImport(rawJson: String, existing: List<WatchRecord>, mode: ImportMode): ImportPlan {
        val parsed = runCatching { json.decodeFromString<BackupFile>(rawJson) }
            .getOrElse { throw BackupValidationException("备份文件格式无效：${it.message}") }
        val existingMap = existing.associateBy { it.animeId }
        val incoming = parsed.records.map { d ->
            WatchRules.sanitize(
                WatchRecord(
                    animeId = d.animeId,
                    title = d.title,
                    titleOriginal = d.titleOriginal,
                    coverUrl = d.coverUrl,
                    seasonYear = d.seasonYear,
                    season = d.season?.let { s -> runCatching { Season.valueOf(s) }.getOrNull() },
                    totalEpisodes = d.totalEpisodes,
                    genres = d.genres,
                    airingWeekday = d.airingWeekday,
                    airingTime = d.airingTime,
                    status = runCatching { WatchStatus.valueOf(d.status) }.getOrDefault(WatchStatus.PLAN),
                    watchedEpisodes = d.watchedEpisodes,
                    episodeDurationMin = d.episodeDurationMin,
                    score = d.score,
                    note = d.note,
                    startedAt = d.startedAt,
                    completedAt = d.completedAt,
                    rewatchCount = d.rewatchCount,
                    createdAt = d.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    updatedAt = d.updatedAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                )
            )
        }
        val toUpsert = when (mode) {
            ImportMode.OVERWRITE -> incoming
            ImportMode.MERGE -> incoming.map { rec ->
                val prev = existingMap[rec.animeId]
                if (prev != null && prev.updatedAt > rec.updatedAt) prev else rec
            }
        }
        return ImportPlan(totalInFile = incoming.size, toUpsert = toUpsert, mode = mode)
    }
}

data class KpiStats(
    val totalCount: Int,
    val watchingCount: Int,
    val completedCount: Int,
    val planCount: Int,
    val totalEpisodesWatched: Int,
    val totalHours: Double,
    val avgScore: Double?,
)

data class GenreStat(val genre: String, val count: Int)
data class CalendarEntry(val weekday: Int, val items: List<WatchRecord>)

object StatsCalculator {
    fun computeKpi(
        records: List<WatchRecord>,
        includePlan: Boolean,
        defaultDurationMin: Int = 24,
    ): KpiStats {
        val scoped = if (includePlan) records else records.filter { it.status != WatchStatus.PLAN }
        val totalEp = scoped.sumOf { it.watchedEpisodes }
        val totalMin = scoped.sumOf { it.watchedEpisodes * (it.episodeDurationMin ?: defaultDurationMin) }
        val scored = scoped.mapNotNull { it.score }
        return KpiStats(
            totalCount = scoped.size,
            watchingCount = records.count { it.status == WatchStatus.WATCHING },
            completedCount = records.count { it.status == WatchStatus.COMPLETED },
            planCount = records.count { it.status == WatchStatus.PLAN },
            totalEpisodesWatched = totalEp,
            totalHours = totalMin / 60.0,
            avgScore = if (scored.isNotEmpty()) scored.average() else null,
        )
    }

    fun topGenres(records: List<WatchRecord>, limit: Int = 8): List<GenreStat> =
        records.flatMap { it.genres }
            .filter { it.isNotBlank() && it != "TV" && it != "日本" }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { GenreStat(it.key, it.value) }

    fun weeklyCalendar(records: List<WatchRecord>): List<CalendarEntry> {
        val active = records.filter { it.status == WatchStatus.WATCHING || it.status == WatchStatus.PLAN }
        return (1..7).map { day ->
            CalendarEntry(day, active.filter { it.airingWeekday == day })
        }.filter { it.items.isNotEmpty() }
    }
}
