package com.scarletia.feiyuefanlu.ui.landscape

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

enum class LandscapeRatio(val value: Float) {
    WIDE_16_9(16f / 9f),
    WIDE_16_10(16f / 10f)
}

enum class PortraitFallback {
    /** 模糊背景 + 完整居中海报 */
    BLURRED_BACKDROP,
    /** 模糊背景 + 左侧完整海报，边缘渐变融合 */
    SIDE_BLENDED,
    /** 铺满容器，裁剪位置偏上，尽量保留人物头部 */
    TOP_BIASED_CROP
}

enum class CoverOrientation { LANDSCAPE, PORTRAIT_OR_SQUARE, UNKNOWN }

enum class CoverUsage { CARD, DETAIL }

enum class TmdbMediaType { TV, MOVIE }

enum class CoverSource(val expectsLandscape: Boolean) {
    EXPLICIT_LANDSCAPE(true),
    ANILIST_BANNER(true),
    TMDB_BACKDROP(true),
    BILIBILI(true),
    TRAILER_THUMBNAIL(true),
    POSTER(false),
    BANGUMI_POSTER(false),
    ANILIST_POSTER(false),
    RELATED_POSTER(false)
}

data class CoverCandidate(
    val url: String,
    val source: CoverSource
)

/**
 * 与现有 AnimeItem 解耦的输入模型。
 * 除特别说明外，字段对应 assets/fallback/season_*.json。
 */
data class LandscapeCoverData(
    val id: String,
    val title: String = "",
    val bangumiId: Int? = null,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val coverUrl: String? = null,
    val coverLargeUrl: String? = null,
    val coverColor: String? = null,
    val trailerThumbnailUrl: String? = null,
    val youtubeId: String? = null,
    val externalLinks: List<String> = emptyList(),
    // 以下为可选扩展字段，当前 APK 的两份季度 JSON 中不存在。
    val landscapeUrl: String? = null,
    val bannerImage: String? = null,
    val tmdbId: Int? = null,
    val tmdbMediaType: TmdbMediaType = TmdbMediaType.TV,
    val tmdbBackdropPath: String? = null,
    val bilibiliSeasonId: Int? = null,
    val bilibiliEpisodeId: Int? = null,
    val bilibiliBvid: String? = null,
    val relatedCoverUrl: String? = null
) {
    companion object {
        fun fromJson(json: JSONObject): LandscapeCoverData {
            val trailer = json.optJSONObject("trailer")
            val links = json.optJSONArray("externalLinks")
            val urls = buildList {
                if (links != null) {
                    for (i in 0 until links.length()) {
                        links.optJSONObject(i)?.text("url")?.let(::add)
                    }
                }
            }
            val bangumi = json.positiveInt("bangumiId")
            return LandscapeCoverData(
                id = json.text("id") ?: bangumi?.let { "bgm:" + it } ?: "",
                title = json.text("titleCn") ?: json.text("titleJa") ?: "",
                bangumiId = bangumi,
                anilistId = json.positiveInt("anilistId"),
                malId = json.positiveInt("malId"),
                coverUrl = json.text("coverUrl"),
                coverLargeUrl = json.text("coverLargeUrl"),
                coverColor = json.text("coverColor"),
                trailerThumbnailUrl = trailer?.text("thumbnailUrl"),
                youtubeId = trailer?.text("youtubeId"),
                externalLinks = urls,
                // 向前兼容：现有数据没有这些横图字段。
                landscapeUrl = json.text("landscapeUrl"),
                bannerImage = json.text("bannerImage"),
                tmdbBackdropPath = json.text("backdrop_path"),
                tmdbId = json.positiveInt("tmdbId"),
                tmdbMediaType = if (json.text("tmdbMediaType") == "movie") {
                    TmdbMediaType.MOVIE
                } else {
                    TmdbMediaType.TV
                },
                relatedCoverUrl = json.text("relatedCoverUrl")
            )
        }

        fun seasonFromJson(text: String): List<LandscapeCoverData> {
            val items = JSONObject(text).optJSONArray("items") ?: return emptyList()
            return buildList {
                for (i in 0 until items.length()) {
                    items.optJSONObject(i)?.let { add(fromJson(it)) }
                }
            }
        }
    }
}

internal fun JSONObject.text(key: String): String? {
    val value = opt(key) as? String ?: return null
    return value.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

internal fun JSONObject.positiveInt(key: String): Int? {
    val value = opt(key) ?: return null
    val number = when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull()
        else -> null
    } ?: return null
    return number.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
}

/** assets/idmap/bangumi_data_slim.json：b=Bangumi，a=AniList，m=MyAnimeList。 */
class LandscapeIdMap private constructor(
    private val byBangumi: Map<Int, Entry>
) {
    data class Entry(val bangumiId: Int, val anilistId: Int?, val malId: Int?)

    /** 条目自身的 ID 优先，仅补齐缺失值。 */
    fun enrich(data: LandscapeCoverData): LandscapeCoverData {
        val bgm = data.bangumiId?.takeIf { it > 0 }
            ?: data.id.removePrefix("bgm:").takeIf { data.id.startsWith("bgm:") }?.toIntOrNull()
        val entry = bgm?.let { byBangumi[it] }
        return data.copy(
            bangumiId = bgm?.takeIf { it > 0 },
            anilistId = data.anilistId?.takeIf { it > 0 } ?: entry?.anilistId,
            malId = data.malId?.takeIf { it > 0 } ?: entry?.malId
        )
    }

    companion object {
        val Empty = LandscapeIdMap(emptyMap())

        fun fromJson(text: String): LandscapeIdMap {
            val array = JSONArray(text)
            val map = LinkedHashMap<Int, Entry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val b = obj.positiveInt("b") ?: continue
                val old = map[b]
                // 映射表存在重复的 b，合并时保留已有的非空 ID。
                map[b] = Entry(
                    bangumiId = b,
                    anilistId = old?.anilistId ?: obj.positiveInt("a"),
                    malId = old?.malId ?: obj.positiveInt("m")
                )
            }
            return LandscapeIdMap(map)
        }

        suspend fun loadFromAssets(context: Context): LandscapeIdMap =
            withContext(Dispatchers.IO) {
                try {
                    val text = context.applicationContext.assets
                        .open("idmap/bangumi_data_slim.json")
                        .bufferedReader(Charsets.UTF_8)
                        .use { it.readText() }
                    fromJson(text)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Empty
                }
            }
    }
}

data class BilibiliCoverIds(
    val seasonId: Int? = null,
    val episodeId: Int? = null,
    val bvid: String? = null,
    /** md 是媒体 ID，不能当作 ss 季度 ID 使用。 */
    val mediaId: Long? = null
)

object LandscapeCoverMapper {
    private val youtubePattern = Regex("[A-Za-z0-9_-]{11}")
    private val tmdbPathPattern = Regex("/[A-Za-z0-9_-]+\\.(jpg|jpeg|png|webp)", RegexOption.IGNORE_CASE)

    fun normalizeUrl(raw: String?): String? {
        var value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (value.equals("null", ignoreCase = true)) return null
        if (value.startsWith("//")) value = "https:" + value
        val uri = parse(value) ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host?.lowercase() ?: return null
        // B站部分剧集封面仍返回 HTTP，CDN 支持 HTTPS。
        if (scheme == "http" && matchesHost(host, "hdslb.com")) {
            value = "https:" + value.substring(value.indexOf(':') + 1)
        }
        return value
    }

    internal fun parse(value: String): URI? = try {
        URI(value)
    } catch (_: Exception) {
        null
    }

    internal fun matchesHost(host: String, domain: String): Boolean =
        host == domain || host.endsWith("." + domain)

    fun tmdbImageUrl(path: String?, size: String = "w1280"): String? {
        val value = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (tmdbPathPattern.matches(value)) {
            val safeSize = size.takeIf { it in setOf("w780", "w1280", "original") } ?: "w1280"
            return "https://image.tmdb.org/t/p/" + safeSize + value
        }
        return normalizeUrl(value)
    }

    fun youtubeThumbnail(id: String?, quality: String = "mqdefault"): String? {
        val value = id?.trim()?.takeIf { youtubePattern.matches(it) } ?: return null
        val safeQuality = quality.takeIf {
            it in setOf("mqdefault", "hqdefault", "maxresdefault")
        } ?: "mqdefault"
        return "https://i.ytimg.com/vi/" + value + "/" + safeQuality + ".jpg"
    }

    internal fun youtubeIdFromThumbnail(url: String): Pair<String, String>? {
        val uri = parse(url) ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (!matchesHost(host, "ytimg.com")) return null
        val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        if (parts.size != 3 || parts[0] != "vi") return null
        if (!youtubePattern.matches(parts[1])) return null
        return parts[1] to parts[2]
    }

    fun classify(width: Int, height: Int): CoverOrientation = when {
        width <= 0 || height <= 0 -> CoverOrientation.UNKNOWN
        width > height -> CoverOrientation.LANDSCAPE
        else -> CoverOrientation.PORTRAIT_OR_SQUARE
    }

    fun classify(bitmap: Bitmap): CoverOrientation = classify(bitmap.width, bitmap.height)

    fun bilibiliIds(data: LandscapeCoverData): BilibiliCoverIds {
        var result = BilibiliCoverIds(
            seasonId = data.bilibiliSeasonId?.takeIf { it > 0 },
            episodeId = data.bilibiliEpisodeId?.takeIf { it > 0 },
            bvid = data.bilibiliBvid?.takeIf { Regex("BV[A-Za-z0-9]{10}").matches(it) }
        )
        for (link in data.externalLinks) {
            val uri = parse(normalizeUrl(link) ?: continue) ?: continue
            val host = uri.host?.lowercase() ?: continue
            // bilibili.tv 是国际版，其媒体 ID 与国内站不通用。
            if (!matchesHost(host, "bilibili.com")) continue
            val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            for (i in 1 until parts.size) {
                val prev = parts[i - 1]
                val part = parts[i]
                when {
                    prev == "play" && Regex("ss[0-9]+").matches(part) -> {
                        if (result.seasonId == null) {
                            result = result.copy(
                                seasonId = part.drop(2).toIntOrNull()?.takeIf { it > 0 }
                            )
                        }
                    }
                    prev == "play" && Regex("ep[0-9]+").matches(part) -> {
                        if (result.episodeId == null) {
                            result = result.copy(
                                episodeId = part.drop(2).toIntOrNull()?.takeIf { it > 0 }
                            )
                        }
                    }
                    prev == "media" && Regex("md[0-9]+").matches(part) -> {
                        if (result.mediaId == null) {
                            result = result.copy(
                                mediaId = part.drop(2).toLongOrNull()?.takeIf { it > 0 }
                            )
                        }
                    }
                    prev == "video" && Regex("BV[A-Za-z0-9]{10}").matches(part) -> {
                        if (result.bvid == null) result = result.copy(bvid = part)
                    }
                }
            }
        }
        return result
    }

    fun tmdbReference(data: LandscapeCoverData): Pair<Int, TmdbMediaType>? {
        data.tmdbId?.takeIf { it > 0 }?.let { return it to data.tmdbMediaType }
        for (link in data.externalLinks) {
            val uri = parse(normalizeUrl(link) ?: continue) ?: continue
            if (!matchesHost(uri.host?.lowercase() ?: continue, "themoviedb.org")) continue
            val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            for (i in 0 until parts.size - 1) {
                val type = when (parts[i]) {
                    "tv" -> TmdbMediaType.TV
                    "movie" -> TmdbMediaType.MOVIE
                    else -> continue
                }
                val id = Regex("^([0-9]+)(?:-.*)?$")
                    .matchEntire(parts[i + 1])?.groupValues?.get(1)?.toIntOrNull()
                if (id != null && id > 0) return id to type
            }
        }
        return null
    }
}
