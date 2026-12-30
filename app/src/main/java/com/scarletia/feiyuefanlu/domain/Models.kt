package com.scarletia.feiyuefanlu.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@Serializable
enum class Season(val zh: String, val monthRange: IntRange) {
    WINTER("冬番", 1..3),
    SPRING("春番", 4..6),
    SUMMER("夏番", 7..9),
    FALL("秋番", 10..12);

    companion object {
        fun fromMonth(month: Int): Season = when (month) {
            in 1..3 -> WINTER
            in 4..6 -> SPRING
            in 7..9 -> SUMMER
            else -> FALL
        }
    }
}

@Serializable
data class SeasonRef(
    val year: Int,
    val season: Season,
) {
    val key: String get() = "${year}_${season.name.lowercase()}"
    val label: String get() = "${year} ${season.zh}"
}

@Serializable
enum class TrailerSource {
    ANILIST,
    TENRAI,
    NONE,
}

@Serializable
data class Trailer(
    val youtubeId: String? = null,
    val embedUrl: String? = null,
    val watchUrl: String? = null,
    val thumbnailUrl: String? = null,
    val source: TrailerSource = TrailerSource.NONE,
    val bilibiliAppUrl: String? = null,
    val bilibiliWebUrl: String? = null,
    val bilibiliBvid: String? = null,
    val bilibiliEpisodeId: Int? = null,
) {
    val hasYoutube: Boolean
        get() = !youtubeId.isNullOrBlank() || !embedUrl.isNullOrBlank()

    val hasBilibiliVideo: Boolean
        get() = !bilibiliBvid.isNullOrBlank() || (bilibiliEpisodeId != null && bilibiliEpisodeId > 0)

    val hasAnyPlayable: Boolean
        get() = hasBilibiliVideo || hasYoutube
}

object TrailerFactory {
    fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    fun create(
        youtubeId: String?,
        source: TrailerSource,
        titleCn: String,
        titleJa: String = "",
    ): Trailer {
        val cleanYt = youtubeId?.trim()?.takeIf { it.isNotBlank() }
        val searchTitle = titleCn.trim().ifBlank { titleJa.trim() }
        val query = encode(if (searchTitle.isNotBlank()) "$searchTitle PV 官方" else "动画 PV")
        return Trailer(
            youtubeId = cleanYt,
            embedUrl = cleanYt?.let { "https://www.youtube-nocookie.com/embed/$it?playsinline=1&rel=0" },
            watchUrl = cleanYt?.let { "https://youtu.be/$it" },
            thumbnailUrl = cleanYt?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" },
            source = if (cleanYt != null) source else TrailerSource.NONE,
            bilibiliAppUrl = "bilibili://search?keyword=$query",
            bilibiliWebUrl = "https://m.bilibili.com/search?keyword=$query",
        )
    }

    fun withBilibiliVideo(
        trailer: Trailer,
        bvid: String? = null,
        episodeId: Int? = null,
    ): Trailer {
        val cleanBvid = bvid?.trim().orEmpty()
        val validEp = episodeId?.takeIf { it > 0 }
        if (cleanBvid.isBlank() && validEp == null) return trailer
        val webUrl = if (validEp != null) {
            "https://www.bilibili.com/bangumi/play/ep$validEp"
        } else {
            "https://www.bilibili.com/video/$cleanBvid"
        }
        val appUrl = if (validEp != null) {
            "bilibili://bangumi/season/ep/$validEp"
        } else {
            "bilibili://video/$cleanBvid"
        }
        return trailer.copy(
            bilibiliAppUrl = appUrl,
            bilibiliWebUrl = webUrl,
            bilibiliBvid = cleanBvid.ifBlank { trailer.bilibiliBvid },
            bilibiliEpisodeId = validEp ?: trailer.bilibiliEpisodeId,
        )
    }
}

@Serializable
data class ExternalLink(
    val site: String,
    val url: String,
)

@Serializable
data class AnimeItem(
    val id: String,
    val bangumiId: Int = 0,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val titleCn: String,
    val titleJa: String = "",
    val aliases: List<String> = emptyList(),
    val coverUrl: String = "",
    val coverLargeUrl: String? = null,
    val coverColor: String? = null,
    val platform: String = "TV",
    val episodes: Int? = null,
    val premiereDate: String? = null,
    val airWeekday: Int? = null,
    val studios: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val summary: String = "",
    val score: Double? = null,
    val heat: Int = 0,
    val officialSite: String? = null,
    val trailer: Trailer = Trailer(),
    val externalLinks: List<ExternalLink> = emptyList(),
    val seasonYear: Int = 2027,
    val season: Season = Season.WINTER,
) {
    val displayTitle: String get() = titleCn.ifBlank { titleJa.ifBlank { id } }
}

@Serializable
data class SeasonBundle(
    val seasonYear: Int,
    val season: Season,
    val fetchedAt: Long,
    val stale: Boolean = false,
    val trailerEnriched: Boolean = false,
    val items: List<AnimeItem> = emptyList(),
)

@Serializable
enum class WatchStatus(val zh: String) {
    PLAN("想看"),
    WATCHING("在追"),
    COMPLETED("看过"),
    ON_HOLD("搁置"),
    DROPPED("抛弃"),
}

@Serializable
data class WatchRecord(
    val animeId: String,
    val title: String,
    val titleOriginal: String = "",
    val coverUrl: String = "",
    val seasonYear: Int? = null,
    val season: Season? = null,
    val totalEpisodes: Int? = null,
    val genres: List<String> = emptyList(),
    val airingWeekday: Int? = null,
    val airingTime: String? = null,
    val status: WatchStatus = WatchStatus.PLAN,
    val watchedEpisodes: Int = 0,
    val episodeDurationMin: Int? = null,
    val score: Int? = null,
    val note: String = "",
    val startedAt: String? = null,
    val completedAt: String? = null,
    val rewatchCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
enum class ThemeMode(val zh: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
    OLED("纯黑 OLED"),
}

@Serializable
enum class DataSourceMode(val zh: String) {
    AUTO("自动"),
    DIRECT("直连"),
    CACHE_ONLY("仅离线缓存"),
}

@Serializable
enum class FeedSource(val label: String) {
    BILIBILI("B站"),
    YOUTUBE("YouTube"),
    X("X"),
}

@Serializable
enum class FeedKind(val label: String) {
    TRAILER("预告"),
    NEWS("情报"),
}

@Serializable
data class FeedItem(
    val id: String,
    val source: FeedSource,
    val kind: FeedKind = FeedKind.NEWS,
    val title: String,
    val summary: String = "",
    val url: String,
    val coverUrl: String = "",
    val publishedAt: Long = 0L,
    val author: String = "",
    val youtubeId: String? = null,
    val bilibiliBvid: String? = null,
    val relatedAnimeId: String? = null,
    val relatedTitle: String? = null,
    val relatedCoverUrl: String? = null,
)

@Serializable
data class FeedSourceStatus(
    val source: FeedSource,
    val ok: Boolean,
    val skipped: Boolean = false,
    val message: String = "",
)

data class FeedSnapshot(
    val items: List<FeedItem> = emptyList(),
    val statuses: List<FeedSourceStatus> = emptyList(),
    val fetchedAt: Long = 0L,
)

sealed interface FeedLoadState {
    data object Loading : FeedLoadState
    data class Ready(val snapshot: FeedSnapshot) : FeedLoadState
    data class Error(val message: String) : FeedLoadState
}

@Serializable
data class EpisodeInfo(
    val id: Int,
    val sort: Double,
    val name: String = "",
    val nameCn: String = "",
    val airdate: String = "",
    val duration: String = "",
)

@Serializable
data class EpisodeCache(
    val animeId: String,
    val fetchedAt: Long,
    val episodes: List<EpisodeInfo> = emptyList(),
)

@Serializable
data class StaffCredit(
    val name: String,
    val role: String,
)

@Serializable
data class StaffGroup(
    val label: String,
    val credits: List<StaffCredit> = emptyList(),
)

@Serializable
data class StaffBundle(
    val animeId: String,
    val fetchedAt: Long,
    val groups: List<StaffGroup> = emptyList(),
)
