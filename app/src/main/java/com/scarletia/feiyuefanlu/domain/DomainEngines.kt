package com.scarletia.feiyuefanlu.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object TitleNormalizer {
    private val stripRegex = Regex("[\\s\\p{Punct}]+")

    fun key(title: String?): String {
        if (title.isNullOrBlank()) return ""
        val nfkc = Normalizer.normalize(title, Normalizer.Form.NFKC)
        return nfkc.lowercase(Locale.ROOT).replace(stripRegex, "")
    }

    fun normalize(title: String): String = key(title)

    fun similarityKey(title: String): String =
        normalize(title)
            .replace("第二季", "2")
            .replace("第2期", "2")
            .replace("season2", "2")
            .replace("第三季", "3")
            .replace("第3期", "3")

    fun matchesQuery(item: AnimeItem, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        val haystack = buildList {
            add(item.titleCn)
            add(item.titleJa)
            addAll(item.aliases)
            addAll(item.studios)
        }.joinToString(" ").lowercase(Locale.ROOT)
        if (haystack.contains(q.lowercase(Locale.ROOT))) return true
        val qKey = key(q)
        if (qKey.isEmpty()) return false
        if (key(item.titleCn).contains(qKey) || key(item.titleJa).contains(qKey)) return true
        if (item.aliases.any { key(it).contains(qKey) }) return true
        if (item.studios.any { key(it).contains(qKey) }) return true
        return item.tags.any { it.lowercase(Locale.ROOT).contains(q.lowercase(Locale.ROOT)) }
    }
}

object WeekdayParser {
    val ZONE_UTC8: ZoneId = ZoneId.of("Asia/Taipei")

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

    fun zhLabel(weekday: Int?): String = when (weekday) {
        1 -> "周一"
        2 -> "周二"
        3 -> "周三"
        4 -> "周四"
        5 -> "周五"
        6 -> "周六"
        7 -> "周日"
        else -> "日期未定"
    }

    fun todayWeekday(now: LocalDate = LocalDate.now(ZONE_UTC8)): Int = now.dayOfWeek.value

    fun todayIso(now: LocalDate = LocalDate.now(ZONE_UTC8)): String = now.toString()

    fun parseDate(raw: String?): LocalDate? {
        if (raw.isNullOrBlank()) return null
        return runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()
    }

    fun fromDate(raw: String?): Int? = parseDate(raw)?.dayOfWeek?.value
}

enum class SeasonSort(val zh: String) {
    HEAT("热度优先"),
    SCORE("评分最高"),
    DATE("开播时间"),
    WEEKDAY("更新星期"),
    PREMIERE("开播时间"),
}

enum class LibrarySort(val zh: String) {
    UPDATED("最近更新"),
    SCORE("我的评分"),
    PROGRESS("进度"),
    TITLE("标题"),
}

data class SeasonFilters(
    val weekday: Int? = null,
    val todayOnly: Boolean = false,
    val movieOva: Boolean = false,
    val genres: Set<String> = emptySet(),
    val watchFilter: String = "all",
    val hasPvOnly: Boolean = false,
    val sort: SeasonSort = SeasonSort.HEAT,
    val query: String = "",
    val tag: String? = null,
    val onlyWithTrailer: Boolean = false,
)

object GenreCatalog {
    val filters: List<String> = listOf(
        "动作", "冒险", "奇幻", "科幻", "恋爱", "日常", "喜剧",
        "悬疑", "治愈", "校园", "运动", "异世界", "机战", "音乐",
    )
    private val noise = setOf(
        "TV", "WEB", "OVA", "剧场版", "日本", "中国", "美国",
        "漫画改", "小说改", "游戏改", "漫改", "轻改", "原创",
    )
    private val yearPrefix = Regex("\\d{4}.*")

    fun isGenreLike(tag: String): Boolean {
        if (tag.isBlank() || tag in noise) return false
        return !yearPrefix.matches(tag)
    }

    fun matches(itemTags: List<String>, selected: Set<String>): Boolean {
        if (selected.isEmpty()) return true
        return selected.any { sel ->
            itemTags.any { tag -> tag.contains(sel, ignoreCase = true) || sel.contains(tag, ignoreCase = true) }
        }
    }
}

object SeasonFilterEngine {
    fun apply(
        items: List<AnimeItem>,
        filters: SeasonFilters,
        records: List<WatchRecord> = emptyList(),
        today: Int = WeekdayParser.todayWeekday(),
    ): List<AnimeItem> {
        val recordMap = records.associateBy { it.animeId }
        val filtered = items.filter { item ->
            val weekdayOk = when {
                filters.movieOva -> item.isMovieOrOva
                filters.todayOnly -> item.airWeekday == today && !item.isMovieOrOva
                filters.weekday != null -> item.airWeekday == filters.weekday && !item.isMovieOrOva
                else -> true
            }
            val genreOk = GenreCatalog.matches(item.tags, filters.genres) &&
                (filters.tag.isNullOrBlank() || item.tags.any { it.contains(filters.tag, true) })
            val pvOk = if (filters.hasPvOnly || filters.onlyWithTrailer) item.trailer.hasYoutube || item.trailer.hasAnyPlayable else true
            val queryOk = TitleNormalizer.matchesQuery(item, filters.query)
            val rec = recordMap[item.id]
            val watchOk = when (filters.watchFilter) {
                "all" -> true
                "unmarked" -> rec == null
                else -> rec?.status?.storage == filters.watchFilter || rec?.status?.name.equals(filters.watchFilter, true)
            }
            weekdayOk && genreOk && pvOk && queryOk && watchOk
        }
        val sort = if (filters.sort == SeasonSort.PREMIERE) SeasonSort.DATE else filters.sort
        return when (sort) {
            SeasonSort.HEAT -> filtered.sortedByDescending { it.heat }
            SeasonSort.SCORE -> filtered.sortedByDescending { it.score ?: -1.0 }
            SeasonSort.DATE, SeasonSort.PREMIERE -> filtered.sortedBy { it.premiereDate ?: "9999" }
            SeasonSort.WEEKDAY -> filtered.sortedBy { it.airWeekday ?: 8 }
        }
    }
}

object TrailerFilterEngine {
    fun apply(items: List<AnimeItem>, filter: String, records: List<WatchRecord>): List<AnimeItem> {
        val recordMap = records.associateBy { it.animeId }
        val base = when (filter) {
            "热门" -> items.sortedByDescending { it.heat }.take(40)
            "未看" -> items.filter { recordMap[it.id] == null }
            "在追" -> items.filter { recordMap[it.id]?.status == WatchStatus.WATCHING }
            "想看" -> items.filter { recordMap[it.id]?.status == WatchStatus.PLAN }
            else -> items
        }
        return base.filter { it.platform.isBlank() || it.platform in setOf("TV", "WEB", "剧场版", "OVA") }
    }
}

object StaffCatalog {
    val primaryRelations: List<String> = listOf(
        "导演", "监督", "总导演", "系列构成", "人物设定", "角色设计", "音乐", "动画制作", "原作",
    )

    fun isPrimary(relation: String): Boolean =
        primaryRelations.any { relation.contains(it, ignoreCase = true) }

    fun normalizeRelation(relation: String): String = when {
        relation.contains("总导演") -> "总导演"
        relation.contains("导演") || relation.contains("监督") -> "导演"
        relation.contains("系列构成") -> "系列构成"
        relation.contains("人物设定") || relation.contains("角色设计") -> "角色设计"
        relation == "音乐" || (relation.contains("音乐") && !relation.contains("制作") && !relation.contains("助理")) -> "音乐"
        relation.contains("动画制作") -> "动画制作"
        relation.contains("原作") -> "原作"
        else -> relation
    }
}

object SeasonCalendar {
    fun current(today: LocalDate = LocalDate.now(WeekdayParser.ZONE_UTC8)): SeasonRef =
        SeasonRef(today.year, Season.fromMonth(today.monthValue))

    fun next(ref: SeasonRef): SeasonRef = when (ref.season) {
        Season.WINTER -> SeasonRef(ref.year, Season.SPRING)
        Season.SPRING -> SeasonRef(ref.year, Season.SUMMER)
        Season.SUMMER -> SeasonRef(ref.year, Season.FALL)
        Season.FALL -> SeasonRef(ref.year + 1, Season.WINTER)
    }

    fun previous(ref: SeasonRef): SeasonRef = when (ref.season) {
        Season.WINTER -> SeasonRef(ref.year - 1, Season.FALL)
        Season.SPRING -> SeasonRef(ref.year, Season.WINTER)
        Season.SUMMER -> SeasonRef(ref.year, Season.SPRING)
        Season.FALL -> SeasonRef(ref.year, Season.SUMMER)
    }

    fun isCurrentOrNext(ref: SeasonRef, today: LocalDate = LocalDate.now(WeekdayParser.ZONE_UTC8)): Boolean {
        val cur = current(today)
        return ref == cur || ref == next(cur)
    }

    fun recentSeasons(count: Int = 8, today: LocalDate = LocalDate.now(WeekdayParser.ZONE_UTC8)): List<SeasonRef> {
        val list = mutableListOf<SeasonRef>()
        var cursor = current(today)
        repeat(count) {
            list += cursor
            cursor = previous(cursor)
        }
        return list.reversed()
    }

    fun ttlMillis(ref: SeasonRef, today: LocalDate = LocalDate.now(WeekdayParser.ZONE_UTC8)): Long =
        if (isCurrentOrNext(ref, today)) 28_800_000L else 2_592_000_000L

    fun dateRange(ref: SeasonRef): Pair<String, String> {
        val start = when (ref.season) {
            Season.WINTER -> LocalDate.of(ref.year, 1, 1)
            Season.SPRING -> LocalDate.of(ref.year, 4, 1)
            Season.SUMMER -> LocalDate.of(ref.year, 7, 1)
            Season.FALL -> LocalDate.of(ref.year, 10, 1)
        }
        val end = when (ref.season) {
            Season.WINTER -> LocalDate.of(ref.year, 4, 1)
            Season.SPRING -> LocalDate.of(ref.year, 7, 1)
            Season.SUMMER -> LocalDate.of(ref.year, 10, 1)
            Season.FALL -> LocalDate.of(ref.year + 1, 1, 1)
        }
        return start.toString() to end.toString()
    }

    fun availableSeasons(fromYear: Int = 2018, toYear: Int = 2027): List<SeasonRef> =
        (toYear downTo fromYear).flatMap { year ->
            listOf(Season.FALL, Season.SUMMER, Season.SPRING, Season.WINTER).map { SeasonRef(year, it) }
        }
}

object DockDrag {
    const val EDGE_RESISTANCE = 0.32f

    fun slotOffset(index: Int, width: Float, count: Int): Float {
        if (count <= 0 || width <= 0f) return 0f
        return index.coerceIn(0, count - 1) * (width / count)
    }

    fun highlightOffset(fingerX: Float, width: Float, count: Int): Float {
        if (count <= 0 || width <= 0f) return 0f
        val slot = width / count
        val raw = fingerX - slot / 2f
        val min = 0f
        val max = (width - slot).coerceAtLeast(0f)
        return when {
            raw < min -> min + (raw - min)
            raw > max -> max + (raw - max)
            else -> raw
        }
    }

    fun highlightCenter(offset: Float, width: Float, count: Int): Float {
        if (count <= 0 || width <= 0f) return 0f
        return offset + (width / count) / 2f
    }

    fun resistedFingerX(x: Float, width: Float, count: Int): Float {
        if (count <= 0 || width <= 0f) return x
        val half = (width / count) / 2f
        val right = width - half
        return when {
            x < half -> (x - half) * EDGE_RESISTANCE + half
            x > right -> (x - right) * EDGE_RESISTANCE + right
            else -> x
        }
    }

    fun stretchPx(slotWidth: Float, delta: Float): Float {
        if (slotWidth <= 0f) return 0f
        return (kotlin.math.abs(delta) * 0.18f).coerceIn(0f, slotWidth * 0.16f)
    }

    fun tabIndexAt(x: Float, width: Float, count: Int): Int {
        if (count <= 0 || width <= 0f) return 0
        return (x / (width / count)).toInt().coerceIn(0, count - 1)
    }

    fun snapIndexFromHighlight(offset: Float, width: Float, count: Int): Int =
        tabIndexAt(highlightCenter(offset, width, count), width, count)

    fun isClick(dx: Float, dy: Float, slop: Float): Boolean =
        kotlin.math.abs(dx) < slop && kotlin.math.abs(dy) < slop

    fun isHorizontalDrag(dx: Float, dy: Float, slop: Float): Boolean =
        kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy)

    fun isVerticalGesture(dx: Float, dy: Float, slop: Float): Boolean =
        kotlin.math.abs(dy) > slop && kotlin.math.abs(dy) >= kotlin.math.abs(dx)
}

object FeedText {
    private val decorativeLine = Regex("^[\\s\\p{Punct}／＼【】「」『』（）()\\[\\]・…—\\-~～|/\\\\]+$")
    private val genericTitles = setOf(
        "tvアニメ", "アニメ", "动画", "動畫", "新番", "pv", "预告", "予告", "正式pv", "ティザー",
    )

    fun meaningfulCharCount(text: String): Int {
        val stripped = text.replace(Regex("[\\s\\p{Punct}／＼【】「」『』（）()\\[\\]・…—\\-~～|/\\\\]+"), "")
        return TitleNormalizer.key(stripped).length
    }

    fun isGenericAnimeTitle(title: String?): Boolean {
        val key = TitleNormalizer.key(cleanSearchTitle(title.orEmpty()))
        return key.isBlank() || key in genericTitles
    }

    fun isSearchableAnimeTitle(title: String?): Boolean =
        meaningfulCharCount(title.orEmpty()) >= 2 && !isGenericAnimeTitle(title) && !isUrlLike(title)

    fun isUrlLike(text: String?): Boolean {
        val s = text?.trim().orEmpty()
        if (s.isEmpty()) return false
        val lower = s.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("www.") ||
            lower.contains("youtube.com") || lower.contains("youtu.be") || lower.contains("bilibili.com") ||
            lower.contains("b23.tv") || lower.contains("x.com/") || lower.contains("twitter.com")
    }

    fun cleanSearchTitle(title: String): String =
        title.replace(Regex("[!！?？#＃/／\\\\|:：~～・『』「」【】\\[\\]()（）\"“”'‘’《》]+"), " ")
            .replace(Regex("(?i)tvアニメ|アニメ|动画|動畫"), " ")
            .replace(Regex("第\\s*(?:[0-9]+|[一二三四五六七八九十])\\s*(?:季|期|部分|クール)"), " ")
            .replace(Regex("(?i)(?:season\\s*[0-9]+|part\\s*[0-9]+)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun coreAnimeTitle(title: String?): String {
        val raw = title?.trim().orEmpty()
        if (raw.isBlank() || isUrlLike(raw)) return ""
        val quoted = Regex("[『「《](.+?)[』」》]").find(raw)?.groupValues?.getOrNull(1)
        val base = quoted?.takeIf { it.isNotBlank() } ?: raw
        return cleanSearchTitle(base)
    }

    fun extractTweetTitle(text: String): String {
        val lines = text.split(Regex("\\r\\n|\\n|\\r"))
        for (line in lines) {
            val cleaned = line.trim()
            if (cleaned.isBlank() || decorativeLine.matches(cleaned)) continue
            if (meaningfulCharCount(cleaned) < 2 || isGenericAnimeTitle(cleaned)) continue
            return cleaned.take(80)
        }
        val quoted = Regex("[『「](.+?)[』」]").find(text)?.groupValues?.getOrNull(1)?.trim()
        if (!quoted.isNullOrBlank() && isSearchableAnimeTitle(quoted)) return quoted.take(80)
        val fallback = lines.map { it.trim() }.filter { isSearchableAnimeTitle(it) }.joinToString(" ")
        return fallback.take(80).ifBlank { text.trim().take(80) }
    }
}

object FeedFilter {
    fun apply(items: List<FeedItem>, filter: String): List<FeedItem> = items.filter { item ->
        when (filter) {
            "X" -> item.source == FeedSource.X
            "B站" -> item.source == FeedSource.BILIBILI
            "YouTube" -> item.source == FeedSource.YOUTUBE
            "预告" -> item.kind == FeedKind.TRAILER
            "情报" -> item.kind == FeedKind.NEWS
            else -> true
        }
    }
}

object FeedClassifier {
    private val trailerTokens = listOf(
        "pv", "cm", "预告", "予告", "正式预告", "本预告", "先导", "特报",
        "ティザー", "メインpv", "本pv", "trailer", "teaser", "宣传片",
    )
    private val newsTokens = listOf(
        "定档", "公布", "解禁", "制作决定", "视觉图", "主视觉", "キービジュアル",
        "新作", "续篇", "続編", "放送", "情报", "情報", "ビジュアル",
    )

    fun kindOf(title: String, summary: String = ""): FeedKind {
        val t = (title + " " + summary).lowercase(Locale.ROOT)
        return if (trailerTokens.any { it in t }) FeedKind.TRAILER else FeedKind.NEWS
    }

    fun keepYoutubeItem(title: String, summary: String = "", link: String = ""): Boolean {
        val t = (title + " " + summary + " " + link).lowercase(Locale.ROOT)
        if ("/shorts/" in t || "#shorts" in t || " shorts" in t) return false
        return trailerTokens.any { it in t }
    }

    fun looksRelevant(title: String, summary: String = ""): Boolean {
        val t = (title + " " + summary).lowercase(Locale.ROOT)
        return trailerTokens.any { it in t } || newsTokens.any { it in t } ||
            "动画" in t || "アニメ" in t || "anime" in t
    }

    fun xLooksStale(newest: Long, now: Long = System.currentTimeMillis(), windowMs: Long = 1_209_600_000L): Boolean =
        newest > 0 && now - newest > windowMs
}

object FeedLinker {
    fun match(text: String, catalog: List<AnimeItem>): AnimeItem? {
        val key = TitleNormalizer.key(text)
        if (key.length < 2) return null
        var best: AnimeItem? = null
        var bestScore = 0
        for (anime in catalog) {
            val names = (listOf(anime.titleCn, anime.titleJa) + anime.aliases)
                .map { TitleNormalizer.key(it) }
                .filter { it.length >= 2 }
            val hits = names.filter { name ->
                key.contains(name) || (name.contains(key) && key.length >= 4)
            }
            val score = hits.maxOfOrNull { it.length } ?: 0
            if (score > bestScore) {
                bestScore = score
                best = anime
            }
        }
        return best
    }
}

object WatchRules {
    fun todayStr(): String = WeekdayParser.todayIso()

    fun sanitize(record: WatchRecord): WatchRecord {
        val score = record.score?.takeIf { it in 1..10 }
        val duration = record.episodeDurationMin?.takeIf { it > 0 }
        return record.copy(
            status = record.status,
            watchedEpisodes = record.watchedEpisodes.coerceAtLeast(0),
            rewatchCount = record.rewatchCount.coerceAtLeast(0),
            score = score,
            episodeDurationMin = duration,
            note = record.note.take(500),
        )
    }

    fun fromAnime(item: AnimeItem, status: WatchStatus = WatchStatus.PLAN, now: Long = System.currentTimeMillis()): WatchRecord {
        return WatchRecord(
            animeId = item.id,
            title = item.displayTitle,
            titleOriginal = item.titleJa,
            coverUrl = item.coverUrl,
            seasonYear = item.seasonYear,
            season = item.season,
            totalEpisodes = item.episodes,
            genres = item.tags.filter { GenreCatalog.isGenreLike(it) },
            airingWeekday = item.airWeekday,
            status = WatchStatus.PLAN,
            watchedEpisodes = 0,
            createdAt = now,
            updatedAt = now,
        ).let { if (status == WatchStatus.PLAN) it else setStatus(it, status) }
    }

    fun effectiveEpisodes(record: WatchRecord): Int {
        val watched = record.watchedEpisodes.coerceAtLeast(0)
        val rewatch = record.rewatchCount.coerceAtLeast(0)
        val base = record.totalEpisodes?.takeIf { it > 0 } ?: watched
        return rewatch * base + watched
    }

    fun effectiveDurationMin(record: WatchRecord, defaultDurationMin: Int): Int {
        val d = record.episodeDurationMin
        if (d != null && d > 0) return d
        return defaultDurationMin.coerceAtLeast(1)
    }

    fun increment(record: WatchRecord, today: String = todayStr()): WatchRecord {
        val sanitized = sanitize(record)
        val total = sanitized.totalEpisodes?.takeIf { it > 0 }
        if (total != null && sanitized.watchedEpisodes >= total) return sanitized
        var watched = sanitized.watchedEpisodes + 1
        var status = sanitized.status
        var started = sanitized.startedAt
        var completed = sanitized.completedAt
        if (status == WatchStatus.PLAN) status = WatchStatus.WATCHING
        if (started.isNullOrBlank() && status == WatchStatus.WATCHING) started = today
        if (total != null && watched >= total) {
            status = WatchStatus.COMPLETED
            if (completed.isNullOrBlank()) completed = today
        }
        if (total != null && watched > total) watched = total
        return sanitized.copy(
            watchedEpisodes = watched,
            status = status,
            startedAt = started,
            completedAt = completed,
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun decrement(record: WatchRecord): WatchRecord {
        val sanitized = sanitize(record)
        return sanitized.copy(
            watchedEpisodes = (sanitized.watchedEpisodes - 1).coerceAtLeast(0),
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun incrementEpisode(record: WatchRecord, delta: Int = 1): WatchRecord =
        if (delta >= 0) {
            var next = record
            repeat(delta) { next = increment(next) }
            next
        } else {
            var next = record
            repeat(-delta) { next = decrement(next) }
            next
        }

    fun markCompleted(record: WatchRecord, today: String = todayStr()): WatchRecord {
        val sanitized = sanitize(record)
        val total = sanitized.totalEpisodes?.takeIf { it > 0 }
        return sanitized.copy(
            status = WatchStatus.COMPLETED,
            watchedEpisodes = total ?: sanitized.watchedEpisodes,
            startedAt = sanitized.startedAt ?: today,
            completedAt = sanitized.completedAt ?: today,
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun markWatchedTo(record: WatchRecord, episode: Int, today: String = todayStr()): WatchRecord {
        val sanitized = sanitize(record)
        val total = sanitized.totalEpisodes?.takeIf { it > 0 }
        var watched = episode.coerceAtLeast(0)
        if (total != null && watched > total) watched = total
        var status = sanitized.status
        var started = sanitized.startedAt
        var completed = sanitized.completedAt
        if (watched > 0 && status == WatchStatus.PLAN) status = WatchStatus.WATCHING
        if (watched > 0 && started.isNullOrBlank()) started = today
        if (total != null && watched >= total) {
            status = WatchStatus.COMPLETED
            if (completed.isNullOrBlank()) completed = today
        } else if (status == WatchStatus.COMPLETED && (total == null || watched < total)) {
            status = WatchStatus.WATCHING
            completed = null
        }
        return sanitized.copy(
            watchedEpisodes = watched,
            status = status,
            startedAt = started,
            completedAt = completed,
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun setStatus(record: WatchRecord, status: WatchStatus, today: String = todayStr()): WatchRecord {
        val sanitized = sanitize(record)
        return when (status) {
            WatchStatus.COMPLETED -> markCompleted(sanitized, today)
            WatchStatus.WATCHING -> sanitized.copy(
                status = status,
                startedAt = sanitized.startedAt ?: today,
                updatedAt = System.currentTimeMillis(),
            )
            else -> sanitized.copy(
                status = status,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }
}

@Serializable
data class BackupRecordDto(
    @SerialName("anime_id") val animeId: String,
    val title: String,
    @SerialName("title_original") val titleOriginal: String = "",
    @SerialName("cover_url") val coverUrl: String = "",
    @SerialName("season_year") val seasonYear: Int? = null,
    val season: String? = null,
    @SerialName("total_episodes") val totalEpisodes: Int? = null,
    val genres: List<String> = emptyList(),
    @SerialName("airing_weekday") val airingWeekday: Int? = null,
    @SerialName("airing_time") val airingTime: String? = null,
    val status: String = WatchStatus.PLAN.storage,
    @SerialName("watched_episodes") val watchedEpisodes: Int = 0,
    @SerialName("episode_duration_min") val episodeDurationMin: Int? = null,
    val score: Int? = null,
    val note: String = "",
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("rewatch_count") val rewatchCount: Int = 0,
    @SerialName("created_at") val createdAt: Long = 0L,
    @SerialName("updated_at") val updatedAt: Long = 0L,
)

@Serializable
data class BackupFile(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val app: String = "scarletia-feiyuefanlu",
    @SerialName("exported_at") val exportedAt: String = Instant.now().toString(),
    val timezone: String = "Asia/Taipei",
    val records: List<BackupRecordDto> = emptyList(),
)

enum class ImportMode { MERGE, REPLACE, OVERWRITE }

data class ImportPlan(
    val records: List<WatchRecord>,
    val inserted: Int,
    val updated: Int,
    val skipped: Int,
) {
    val totalInFile: Int get() = records.size
    val toUpsert: List<WatchRecord> get() = records
    val mode: ImportMode get() = ImportMode.MERGE
}

class BackupValidationException(message: String) : IllegalArgumentException(message)

object BackupEngine {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }
    private val allowedSeasons = setOf("WINTER", "SPRING", "SUMMER", "FALL")

    fun exportJson(records: List<WatchRecord>): String = export(records)

    fun export(records: List<WatchRecord>, exportedAt: Instant = Instant.now()): String {
        val dtos = records.map { it.toDto() }
        return json.encodeToString(
            BackupFile(
                schemaVersion = 1,
                app = "scarletia-feiyuefanlu",
                exportedAt = exportedAt.toString(),
                timezone = "Asia/Taipei",
                records = dtos,
            )
        )
    }

    fun parseAndValidate(raw: String): List<WatchRecord> {
        if (raw.isBlank()) throw BackupValidationException("备份文件是空的。")
        val records = try {
            parseRecords(raw)
        } catch (e: BackupValidationException) {
            throw e
        } catch (e: Exception) {
            throw BackupValidationException("无法解析 JSON：${e.message ?: "格式错误"}")
        }
        records.forEachIndexed { index, rec -> validateRecord(rec, index) }
        val ids = records.map { it.animeId.trim() }
        if (ids.size != ids.toSet().size) throw BackupValidationException("备份里存在重复的 anime_id。")
        return records
    }

    fun planImport(rawJson: String, existing: List<WatchRecord>, mode: ImportMode): ImportPlan {
        val incoming = parseAndValidate(rawJson).map { WatchRules.sanitize(it) }
        val resolved = if (mode == ImportMode.REPLACE || mode == ImportMode.OVERWRITE) {
            ImportPlan(incoming, incoming.size, 0, 0)
        } else {
            merge(existing, incoming)
        }
        return resolved
    }

    fun merge(current: List<WatchRecord>, incoming: List<WatchRecord>): ImportPlan {
        val map = current.associateBy { it.animeId }.toMutableMap()
        var inserted = 0
        var updated = 0
        var skipped = 0
        for (rec in incoming) {
            val prev = map[rec.animeId]
            when {
                prev == null -> {
                    map[rec.animeId] = rec
                    inserted++
                }
                rec.updatedAt > prev.updatedAt -> {
                    map[rec.animeId] = rec
                    updated++
                }
                else -> skipped++
            }
        }
        return ImportPlan(map.values.sortedByDescending { it.updatedAt }, inserted, updated, skipped)
    }

    private fun parseRecords(raw: String): List<WatchRecord> {
        val root = json.parseToJsonElement(raw).jsonObject
        val isV111 = root.containsKey("schema_version")
        if (isV111) {
            val version = root["schema_version"]?.jsonPrimitive?.intOrNull ?: 0
            if (version != 1) throw BackupValidationException("不支持的备份版本：$version")
            val arr = root["records"]?.jsonArray ?: throw BackupValidationException("备份文件格式无效：缺少 records")
            return arr.map { el -> dtoToRecord(json.decodeFromJsonElement(BackupRecordDto.serializer(), el)) }
        }
        val arr = root["records"]?.jsonArray ?: throw BackupValidationException("备份文件格式无效：缺少 records")
        return arr.map { el -> parseFlexibleRecord(el.jsonObject) }
    }

    private fun parseFlexibleRecord(obj: JsonObject): WatchRecord {
        fun str(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { obj[it]?.jsonPrimitive?.contentOrNull }
        fun int(vararg keys: String): Int? =
            keys.firstNotNullOfOrNull { obj[it]?.jsonPrimitive?.intOrNull }
        fun long(vararg keys: String): Long? =
            keys.firstNotNullOfOrNull { obj[it]?.jsonPrimitive?.longOrNull }
        val animeId = str("anime_id", "animeId").orEmpty()
        val title = str("title").orEmpty()
        val statusRaw = str("status") ?: WatchStatus.PLAN.storage
        val seasonRaw = str("season")
        return WatchRecord(
            animeId = animeId,
            title = title,
            titleOriginal = str("title_original", "titleOriginal").orEmpty(),
            coverUrl = str("cover_url", "coverUrl").orEmpty(),
            seasonYear = int("season_year", "seasonYear"),
            season = seasonRaw?.let { runCatching { Season.valueOf(it) }.getOrNull() },
            totalEpisodes = int("total_episodes", "totalEpisodes"),
            genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            airingWeekday = int("airing_weekday", "airingWeekday"),
            airingTime = str("airing_time", "airingTime"),
            status = WatchStatus.fromStorage(statusRaw),
            watchedEpisodes = int("watched_episodes", "watchedEpisodes") ?: 0,
            episodeDurationMin = int("episode_duration_min", "episodeDurationMin"),
            score = int("score"),
            note = str("note").orEmpty(),
            startedAt = str("started_at", "startedAt"),
            completedAt = str("completed_at", "completedAt"),
            rewatchCount = int("rewatch_count", "rewatchCount") ?: 0,
            createdAt = long("created_at", "createdAt") ?: 0L,
            updatedAt = long("updated_at", "updatedAt") ?: 0L,
        )
    }

    private fun dtoToRecord(dto: BackupRecordDto): WatchRecord = WatchRecord(
        animeId = dto.animeId.trim(),
        title = dto.title,
        titleOriginal = dto.titleOriginal,
        coverUrl = dto.coverUrl,
        seasonYear = dto.seasonYear,
        season = dto.season?.let { runCatching { Season.valueOf(it) }.getOrNull() },
        totalEpisodes = dto.totalEpisodes,
        genres = dto.genres,
        airingWeekday = dto.airingWeekday,
        airingTime = dto.airingTime,
        status = WatchStatus.fromStorage(dto.status),
        watchedEpisodes = dto.watchedEpisodes,
        episodeDurationMin = dto.episodeDurationMin,
        score = dto.score,
        note = dto.note,
        startedAt = dto.startedAt,
        completedAt = dto.completedAt,
        rewatchCount = dto.rewatchCount,
        createdAt = dto.createdAt,
        updatedAt = dto.updatedAt,
    )

    private fun validateRecord(record: WatchRecord, index: Int) {
        val n = index + 1
        if (record.animeId.isBlank()) throw BackupValidationException("第 $n 条记录缺少 anime_id。")
        if (record.title.isBlank()) throw BackupValidationException("第 $n 条记录缺少标题。")
        if (record.watchedEpisodes < 0) throw BackupValidationException("第 $n 条记录集数不能为负。")
        if (record.rewatchCount < 0) throw BackupValidationException("第 $n 条记录二刷次数不能为负。")
        if (record.score != null && record.score !in 1..10) throw BackupValidationException("第 $n 条记录评分必须是 1–10。")
        if (record.episodeDurationMin != null && record.episodeDurationMin <= 0) {
            throw BackupValidationException("第 $n 条记录单集时长必须大于 0。")
        }
        if (record.season != null && record.season.name !in allowedSeasons) {
            throw BackupValidationException("第 $n 条记录季度无效：${record.season}")
        }
        if (record.airingWeekday != null && record.airingWeekday !in 1..7) {
            throw BackupValidationException("第 $n 条记录放送星期无效。")
        }
        if (record.note.length > 500) throw BackupValidationException("第 $n 条记录短评超过 500 字。")
    }

    private fun WatchRecord.toDto(): BackupRecordDto = BackupRecordDto(
        animeId = animeId,
        title = title,
        titleOriginal = titleOriginal,
        coverUrl = coverUrl,
        seasonYear = seasonYear,
        season = season?.name,
        totalEpisodes = totalEpisodes,
        genres = genres,
        airingWeekday = airingWeekday,
        airingTime = airingTime,
        status = status.storage,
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
}

data class KpiStats(
    val totalAnime: Int,
    val watching: Int,
    val completed: Int,
    val planned: Int,
    val onHold: Int,
    val dropped: Int,
    val totalEpisodes: Int,
    val rewatchEpisodes: Int,
    val totalMinutes: Int,
    val averageScore: Double?,
    val scoredCount: Int,
) {
    val totalCount: Int get() = totalAnime
    val watchingCount: Int get() = watching
    val completedCount: Int get() = completed
    val planCount: Int get() = planned
    val totalEpisodesWatched: Int get() = totalEpisodes
    val totalHours: Double get() = totalMinutes / 60.0
    val totalDays: Double get() = totalMinutes / 1440.0
    val avgScore: Double? get() = averageScore
}

data class GenreStat(
    val name: String,
    val count: Int,
    val averageScore: Double? = null,
) {
    val genre: String get() = name
}

data class ScoreHistogram(
    val counts: IntArray,
    val mode: Int?,
    val median: Double?,
)

data class SeasonTrendPoint(
    val ref: SeasonRef,
    val completed: Int,
    val watching: Int,
    val dropped: Int,
    val hours: Double,
)

data class SeasonCompletion(
    val watchedEpisodes: Int,
    val denominatorEpisodes: Int,
    val completedCount: Int,
    val trackingCount: Int,
) {
    val episodeRate: Double
        get() = if (denominatorEpisodes <= 0) 0.0 else (watchedEpisodes.toDouble() / denominatorEpisodes).coerceIn(0.0, 1.0)
    val titleRate: Double
        get() = if (trackingCount <= 0) 0.0 else (completedCount.toDouble() / trackingCount).coerceIn(0.0, 1.0)
}

data class CalendarEntry(
    val record: WatchRecord,
    val behind: Int? = null,
)

data class WeekdayCalendarGroup(
    val weekday: Int,
    val items: List<WatchRecord>,
)

object RecapCopy {
    fun build(kpi: KpiStats, genres: List<GenreStat>): String {
        if (kpi.totalAnime == 0) return "等你标记几部番，这里就会长出你的观影档案。"
        val hours = StatsCalculator.formatHours(kpi.totalHours)
        val episodeLine = when {
            kpi.totalEpisodes < 20 -> "这一阶段一共看了 ${kpi.totalEpisodes} 话，属于慢悠悠挑精品的佛系节奏。"
            kpi.totalEpisodes <= 80 -> "累计刷了 ${kpi.totalEpisodes} 话，折合大约 $hours 小时，追番步调稳稳当当。"
            else -> "已经看满 ${kpi.totalEpisodes} 话（约 $hours 小时），这一季的屏幕时间基本都被二次元承包了。"
        }
        val genreLine = when {
            genres.size >= 2 -> "「${genres[0].name}」和「${genres[1].name}」是你最常点开的类型，口味相当鲜明。"
            genres.size == 1 -> "「${genres[0].name}」是你最常点开的类型，口味相当鲜明。"
            else -> "类型偏好还在慢慢成形，多看几部就会更清晰。"
        }
        val statusLine = when {
            kpi.planned > kpi.watching * 2 -> "「想看」里已经囤了 ${kpi.planned} 部，颇有“先收藏就当看过了”的大将之风。"
            kpi.completed >= 5 && kpi.dropped == 0 -> "看一部完结一部，至今零弃番，耐心和选番眼光都在线。"
            kpi.dropped >= 3 -> "果断弃掉不合胃口的 ${kpi.dropped} 部，把时间留给真正喜欢的作品，很明智。"
            kpi.watching >= 8 -> "同时在追 ${kpi.watching} 部新番，每周的更新表排得比课表还满。"
            else -> "目前手头正追着 ${kpi.watching} 部，慢慢看，好故事不赶时间。"
        }
        return episodeLine + genreLine + statusLine
    }
}

object StatsCalculator {
    fun formatHours(hours: Double): String = String.format(Locale.US, "%.1f", hours)

    fun percent(rate: Double): Int = (rate * 100).roundToInt().coerceIn(0, 100)

    fun kpi(records: List<WatchRecord>, defaultDurationMin: Int = 24): KpiStats {
        val sanitized = records.map { WatchRules.sanitize(it) }
        var totalEpisodes = 0
        var rewatchEpisodes = 0
        var totalMinutes = 0
        val scores = mutableListOf<Int>()
        for (record in sanitized) {
            val effective = WatchRules.effectiveEpisodes(record)
            val watched = record.watchedEpisodes.coerceAtLeast(0)
            totalEpisodes += effective
            rewatchEpisodes += (effective - watched).coerceAtLeast(0)
            totalMinutes += WatchRules.effectiveDurationMin(record, defaultDurationMin) * effective
            record.score?.let { scores += it }
        }
        return KpiStats(
            totalAnime = sanitized.size,
            watching = sanitized.count { it.status == WatchStatus.WATCHING },
            completed = sanitized.count { it.status == WatchStatus.COMPLETED },
            planned = sanitized.count { it.status == WatchStatus.PLAN },
            onHold = sanitized.count { it.status == WatchStatus.ON_HOLD },
            dropped = sanitized.count { it.status == WatchStatus.DROPPED },
            totalEpisodes = totalEpisodes,
            rewatchEpisodes = rewatchEpisodes,
            totalMinutes = totalMinutes,
            averageScore = scores.takeIf { it.isNotEmpty() }?.average(),
            scoredCount = scores.size,
        )
    }

    fun computeKpi(
        records: List<WatchRecord>,
        includePlan: Boolean,
        defaultDurationMin: Int = 24,
    ): KpiStats = kpi(records, defaultDurationMin)

    fun topGenres(records: List<WatchRecord>, includePlan: Boolean = false, limit: Int = 8): List<GenreStat> {
        val scoped = if (includePlan) records else records.filter { it.status != WatchStatus.PLAN }
        val buckets = linkedMapOf<String, MutableList<Int?>>()
        for (record in scoped) {
            record.genres.filter { GenreCatalog.isGenreLike(it) }.distinct().forEach { tag ->
                buckets.getOrPut(tag) { mutableListOf() }.add(record.score)
            }
        }
        return buckets.map { (name, scores) ->
            val valid = scores.filterNotNull()
            GenreStat(name, scores.size, valid.takeIf { it.isNotEmpty() }?.average())
        }.sortedWith(compareByDescending<GenreStat> { it.count }.thenBy { it.name }).take(limit)
    }

    fun scoreHistogram(records: List<WatchRecord>): ScoreHistogram {
        val counts = IntArray(10)
        val scores = mutableListOf<Int>()
        for (record in records) {
            val score = record.score ?: continue
            if (score in 1..10) {
                counts[score - 1]++
                scores += score
            }
        }
        if (scores.isEmpty()) return ScoreHistogram(counts, null, null)
        val maxCount = counts.maxOrNull() ?: 0
        val mode = (1..10).first { counts[it - 1] == maxCount }
        val sorted = scores.sorted()
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2].toDouble()
        } else {
            (sorted[sorted.size / 2] + sorted[sorted.size / 2 - 1]) / 2.0
        }
        return ScoreHistogram(counts, mode, median)
    }

    fun seasonCompletion(
        records: List<WatchRecord>,
        year: Int,
        season: Season,
        airedEpisodes: Map<String, Int> = emptyMap(),
    ): SeasonCompletion {
        val sample = records.filter {
            it.seasonYear == year && it.season == season &&
                it.status in setOf(WatchStatus.WATCHING, WatchStatus.COMPLETED, WatchStatus.ON_HOLD)
        }
        var watched = 0
        var denominator = 0
        for (record in sample) {
            val w = record.watchedEpisodes.coerceAtLeast(0)
            watched += w
            val total = record.totalEpisodes?.takeIf { it > 0 }
            denominator += total ?: max(airedEpisodes[record.animeId] ?: 0, max(w, 1))
        }
        return SeasonCompletion(
            watchedEpisodes = watched,
            denominatorEpisodes = denominator,
            completedCount = sample.count { it.status == WatchStatus.COMPLETED },
            trackingCount = sample.size,
        )
    }

    fun seasonTrend(
        records: List<WatchRecord>,
        seasons: List<SeasonRef> = SeasonCalendar.recentSeasons(8),
        defaultDuration: Int = 24,
    ): List<SeasonTrendPoint> = seasons.map { ref ->
        val scoped = records.filter { it.seasonYear == ref.year && it.season == ref.season }
        val minutes = scoped.sumOf {
            WatchRules.effectiveDurationMin(it, defaultDuration) * WatchRules.effectiveEpisodes(it)
        }
        SeasonTrendPoint(
            ref = ref,
            completed = scoped.count { it.status == WatchStatus.COMPLETED },
            watching = scoped.count { it.status == WatchStatus.WATCHING },
            dropped = scoped.count { it.status == WatchStatus.DROPPED },
            hours = minutes / 60.0,
        )
    }

    fun calendarForWeekday(
        records: List<WatchRecord>,
        weekday: Int,
        airedEpisodes: Map<String, Int> = emptyMap(),
    ): List<CalendarEntry> {
        val members = records.filter {
            it.airingWeekday == weekday && it.status in setOf(WatchStatus.WATCHING, WatchStatus.PLAN)
        }.sortedWith(compareBy<WatchRecord> { it.airingTime ?: "99:99" }.thenBy { it.title })
        return members.map { record ->
            val aired = airedEpisodes[record.animeId]
            val behind = aired?.let { (it - record.watchedEpisodes).coerceAtLeast(0) }?.takeIf { it > 0 }
            CalendarEntry(record, behind)
        }
    }

    fun weeklyCalendar(records: List<WatchRecord>): List<WeekdayCalendarGroup> {
        val active = records.filter { it.status == WatchStatus.WATCHING || it.status == WatchStatus.PLAN }
        return (1..7).map { day ->
            WeekdayCalendarGroup(day, active.filter { it.airingWeekday == day })
        }.filter { it.items.isNotEmpty() }
    }
}
