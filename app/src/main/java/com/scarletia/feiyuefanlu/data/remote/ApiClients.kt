package com.scarletia.feiyuefanlu.data.remote

import android.os.SystemClock
import com.scarletia.feiyuefanlu.data.settings.NetworkSettings
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.FeedItem
import com.scarletia.feiyuefanlu.domain.FeedKind
import com.scarletia.feiyuefanlu.domain.FeedSource
import com.scarletia.feiyuefanlu.domain.FeedSourceStatus
import com.scarletia.feiyuefanlu.domain.TitleNormalizer
import com.scarletia.feiyuefanlu.domain.TrailerFactory
import com.scarletia.feiyuefanlu.usagelog.UsageLoadStatus
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

private class UsageLogNetworkInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val start = SystemClock.elapsedRealtime()
        return try {
            val response = chain.proceed(request)
            UsageLogger.logNetworkRequest(
                method = request.method,
                url = request.url.toString(),
                durationMs = SystemClock.elapsedRealtime() - start,
                statusCode = response.code,
            )
            response
        } catch (e: IOException) {
            UsageLogger.logNetworkRequest(
                method = request.method,
                url = request.url.toString(),
                durationMs = SystemClock.elapsedRealtime() - start,
                status = UsageLoadStatus.FAILURE,
                error = e,
            )
            throw e
        }
    }
}

class ApiClients(
    private val networkProvider: () -> NetworkSettings = { NetworkSettings() },
) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .addInterceptor(UsageLogNetworkInterceptor())
        .build()

    fun rewriteCoverUrl(url: String): String {
        val custom = networkProvider().customCoverBase.trim().trimEnd('/')
        if (custom.isBlank() || url.isBlank()) return url
        return url
            .replace("https://lain.bgm.tv", custom)
            .replace("https://lain.chii.in", custom)
    }

    private fun getText(url: String, referer: String? = null): String? {
        val reqBuilder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
        if (!referer.isNullOrBlank()) {
            reqBuilder.header("Referer", referer)
        }
        return runCatching {
            okHttp.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    suspend fun resolveBilibiliTrailer(item: AnimeItem): AnimeItem = withContext(Dispatchers.IO) {
        if (item.trailer.hasBilibiliVideo) return@withContext item

        val candidates = listOf(item.titleCn, item.titleJa, *item.aliases.toTypedArray())
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val normKeys = candidates.map { TitleNormalizer.similarityKey(it) }.filter { it.isNotBlank() }

        val timelineBody = getText(
            "https://api.bilibili.com/pgc/web/timeline?types=1&before=6&after=6",
            referer = "https://www.bilibili.com",
        )
        if (!timelineBody.isNullOrBlank()) {
            val seasonId = findMatchingPgcSeasonId(timelineBody, normKeys)
            if (seasonId != null) {
                val seasonBody = getText(
                    "https://api.bilibili.com/pgc/view/web/season?season_id=$seasonId",
                    referer = "https://www.bilibili.com",
                )
                if (!seasonBody.isNullOrBlank()) {
                    val pv = extractPgcSectionPv(seasonBody)
                    if (pv != null) {
                        val updated = TrailerFactory.withBilibiliVideo(
                            item.trailer,
                            bvid = pv.first,
                            episodeId = pv.second,
                        )
                        return@withContext item.copy(trailer = updated)
                    }
                }
            }
        }

        val primary = candidates.firstOrNull().orEmpty()
        val secondary = candidates.getOrNull(1).orEmpty()
        val queries = buildList {
            if (primary.isNotBlank()) add("$primary 动画PV")
            if (secondary.isNotBlank()) add("$secondary 动画PV")
            if (primary.isNotBlank()) add("$primary PV 官方")
            if (item.titleJa.isNotBlank() && item.titleJa.trim() != primary) {
                add("${item.titleJa.trim()} PV")
            }
        }.distinct().take(4)

        for (q in queries) {
            val encoded = URLEncoder.encode(q, StandardCharsets.UTF_8.name())
            val endpoints = listOf(
                "https://api.bilibili.com/x/web-interface/search/all/v2?keyword=$encoded&page=1",
                "https://api.bilibili.com/x/web-interface/search/type?search_type=video&keyword=$encoded&page=1",
            )
            for (ep in endpoints) {
                val body = getText(ep, referer = "https://search.bilibili.com") ?: continue
                val bvid = extractFirstBvidFromSearch(body)
                if (!bvid.isNullOrBlank()) {
                    val updated = TrailerFactory.withBilibiliVideo(item.trailer, bvid = bvid, episodeId = null)
                    return@withContext item.copy(trailer = updated)
                }
            }
        }

        item
    }

    private fun findMatchingPgcSeasonId(raw: String, normKeys: List<String>): Int? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        if (root["code"]?.jsonPrimitive?.intOrNull != 0) return null
        val results = root["result"] as? JsonArray ?: return null
        for (dayEl in results) {
            val episodes = (dayEl as? JsonObject)?.get("episodes") as? JsonArray ?: continue
            for (epEl in episodes) {
                val obj = epEl as? JsonObject ?: continue
                val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val sid = obj["season_id"]?.jsonPrimitive?.intOrNull ?: continue
                val normTitle = TitleNormalizer.similarityKey(title)
                if (normTitle.isNotBlank() && normKeys.any { normTitle.contains(it) || it.contains(normTitle) }) {
                    return sid
                }
            }
        }
        return null
    }

    private fun extractPgcSectionPv(raw: String): Pair<String?, Int?>? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        if (root["code"]?.jsonPrimitive?.intOrNull != 0) return null
        val sections = (root["result"] as? JsonObject)?.get("section") as? JsonArray ?: return null
        for (secEl in sections) {
            val sec = secEl as? JsonObject ?: continue
            val secTitle = sec["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val isPvSection = secTitle.contains("PV", ignoreCase = true) || secTitle.contains("预告")
            if (!isPvSection || secTitle.contains("花絮")) continue
            val eps = sec["episodes"] as? JsonArray ?: continue
            for (epEl in eps) {
                val ep = epEl as? JsonObject ?: continue
                val epId = ep["id"]?.jsonPrimitive?.intOrNull ?: ep["ep_id"]?.jsonPrimitive?.intOrNull
                val bvid = ep["bvid"]?.jsonPrimitive?.contentOrNull
                if (!bvid.isNullOrBlank() || (epId != null && epId > 0)) {
                    return bvid to epId
                }
            }
        }
        return null
    }

    private fun extractFirstBvidFromSearch(raw: String): String? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        if (root["code"]?.jsonPrimitive?.intOrNull != 0) return null
        val data = root["data"] as? JsonObject ?: return null
        val resultArr = data["result"] as? JsonArray ?: return null
        for (el in resultArr) {
            val obj = el as? JsonObject ?: continue
            val directBvid = obj["bvid"]?.jsonPrimitive?.contentOrNull
            if (!directBvid.isNullOrBlank() && directBvid.startsWith("BV", ignoreCase = true)) {
                return directBvid
            }
            if (obj["result_type"]?.jsonPrimitive?.contentOrNull == "video") {
                val videos = obj["data"] as? JsonArray ?: continue
                for (vEl in videos) {
                    val vObj = vEl as? JsonObject ?: continue
                    val bvid = vObj["bvid"]?.jsonPrimitive?.contentOrNull
                    if (!bvid.isNullOrBlank() && bvid.startsWith("BV", ignoreCase = true)) {
                        return bvid
                    }
                }
            }
        }
        return null
    }

    suspend fun fetchSeasonFeed(items: List<AnimeItem>): Pair<List<FeedItem>, List<FeedSourceStatus>> =
        withContext(Dispatchers.IO) {
            val trailerItems = items.filter { it.trailer.hasAnyPlayable }.take(30).map { anime ->
                FeedItem(
                    id = "trailer_${anime.id}",
                    source = if (anime.trailer.hasBilibiliVideo) FeedSource.BILIBILI else FeedSource.YOUTUBE,
                    kind = FeedKind.TRAILER,
                    title = "${anime.displayTitle} 官方预告",
                    summary = anime.summary.take(90),
                    url = anime.trailer.bilibiliWebUrl ?: anime.trailer.watchUrl.orEmpty(),
                    coverUrl = anime.trailer.thumbnailUrl ?: anime.coverUrl,
                    publishedAt = System.currentTimeMillis(),
                    author = anime.studios.firstOrNull() ?: "官方",
                    youtubeId = anime.trailer.youtubeId,
                    bilibiliBvid = anime.trailer.bilibiliBvid,
                    relatedAnimeId = anime.id,
                    relatedTitle = anime.displayTitle,
                    relatedCoverUrl = anime.coverUrl,
                )
            }
            val statuses = listOf(
                FeedSourceStatus(FeedSource.BILIBILI, ok = true, message = "本地直连就绪"),
                FeedSourceStatus(FeedSource.YOUTUBE, ok = trailerItems.any { it.source == FeedSource.YOUTUBE }, message = "已加载本季预告索引"),
                FeedSourceStatus(FeedSource.X, ok = false, skipped = true, message = "需开启 VPN 直连"),
            )
            trailerItems to statuses
        }
}
