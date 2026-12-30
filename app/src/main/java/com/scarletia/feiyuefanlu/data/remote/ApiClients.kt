package com.scarletia.feiyuefanlu.data.remote

import android.os.SystemClock
import com.scarletia.feiyuefanlu.data.settings.NetworkSettings
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.DataSourceMode
import com.scarletia.feiyuefanlu.domain.EpisodeInfo
import com.scarletia.feiyuefanlu.domain.SeasonCalendar
import com.scarletia.feiyuefanlu.domain.SeasonRef
import com.scarletia.feiyuefanlu.domain.StaffBundle
import com.scarletia.feiyuefanlu.domain.StaffCatalog
import com.scarletia.feiyuefanlu.domain.StaffCredit
import com.scarletia.feiyuefanlu.domain.StaffGroup
import com.scarletia.feiyuefanlu.domain.TitleNormalizer
import com.scarletia.feiyuefanlu.domain.TrailerFactory
import com.scarletia.feiyuefanlu.domain.WeekdayParser
import com.scarletia.feiyuefanlu.usagelog.UsageLoadStatus
import com.scarletia.feiyuefanlu.usagelog.UsageLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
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

    private val bootstrapClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .dns(AliDns(bootstrapClient) { networkProvider().dohEnabled })
        .addInterceptor(UsageLogNetworkInterceptor())
        .build()

    private fun bangumiBase(): String {
        val custom = networkProvider().customApiBase.trim().trimEnd('/')
        return custom.ifBlank { "https://api.bgm.tv" }
    }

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

    suspend fun fetchSeasonItems(ref: SeasonRef): List<AnimeItem> = withContext(Dispatchers.IO) {
        val mode = networkProvider().dataSourceMode
        val bangumi = if (mode != DataSourceMode.BILIBILI) fetchBangumiSeason(ref) else emptyList()
        if (bangumi.isNotEmpty()) return@withContext bangumi
        if (mode == DataSourceMode.BANGUMI && !networkProvider().autoFailover) return@withContext emptyList()
        fetchBilibiliSeason(ref)
    }

    suspend fun searchSubjects(keyword: String): List<AnimeItem> = withContext(Dispatchers.IO) {
        val escaped = keyword.replace("\\", "\\\\").replace("\"", "\\\"")
        val body = postJson(
            "${bangumiBase()}/v0/search/subjects?limit=20&offset=0",
            """{"keyword":"$escaped","sort":"match","filter":{"type":[2]}}""",
        ) ?: return@withContext emptyList()
        parseBangumiPage(body, SeasonRef(2026, com.scarletia.feiyuefanlu.domain.Season.FALL)).second
    }

    suspend fun fetchEpisodes(animeId: String, bangumiId: Int): List<EpisodeInfo> = withContext(Dispatchers.IO) {
        if (bangumiId <= 0) return@withContext emptyList()
        val collected = mutableListOf<EpisodeInfo>()
        var offset = 0
        var total = Int.MAX_VALUE
        while (offset < total && offset < 400) {
            val raw = getText("${bangumiBase()}/v0/episodes?subject_id=$bangumiId&type=0&limit=100&offset=$offset")
                ?: break
            val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: break
            val data = root["data"] as? JsonArray ?: break
            val page = data.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                EpisodeInfo(
                    id = id,
                    sort = obj["sort"]?.jsonPrimitive?.doubleOrNull
                        ?: obj["ep"]?.jsonPrimitive?.doubleOrNull
                        ?: 0.0,
                    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    airdate = obj["airdate"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    duration = obj["duration"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    desc = obj["desc"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }.sortedBy { it.sort }
            total = root["total"]?.jsonPrimitive?.intOrNull ?: page.size
            collected += page
            offset += 100
            if (page.isEmpty()) break
        }
        collected.distinctBy { it.id }
    }

    suspend fun fetchStaff(animeId: String, bangumiId: Int): StaffBundle = withContext(Dispatchers.IO) {
        if (bangumiId <= 0) {
            return@withContext StaffBundle(animeId, System.currentTimeMillis(), emptyList())
        }
        val raw = getText("${bangumiBase()}/v0/subjects/$bangumiId/persons")
        val credits = mutableListOf<StaffCredit>()
        if (!raw.isNullOrBlank()) {
            val arr = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull()
            arr?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val relation = obj["relation"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                credits += StaffCredit(name, relation)
            }
        }
        val groups = credits.groupBy { StaffCatalog.normalizeRelation(it.role) }
            .map { (label, list) -> StaffGroup(label, list) }
            .sortedBy { group ->
                val idx = StaffCatalog.primaryRelations.indexOfFirst { group.label.contains(it) }
                if (idx >= 0) idx else 100
            }
        StaffBundle(animeId, System.currentTimeMillis(), groups)
    }

    suspend fun testConnectivity(): String = withContext(Dispatchers.IO) {
        val start = android.os.SystemClock.elapsedRealtime()
        val bangumi = postJson(
            "${bangumiBase()}/v0/search/subjects?limit=1&offset=0",
            """{"keyword":"","sort":"heat","filter":{"type":[2]}}""",
        )
        val yt = getText("https://www.youtube.com/generate_204")
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        val bangumiOk = !bangumi.isNullOrBlank()
        val ytOk = yt != null
        buildString {
            append(if (bangumiOk) "Bangumi 可用" else "Bangumi 失败")
            append(" · ")
            append(if (ytOk) "YouTube 可用" else "YouTube 失败")
            append(" · ${elapsed}ms")
        }
    }

    private fun fetchBangumiSeason(ref: SeasonRef): List<AnimeItem> {
        val (start, end) = SeasonCalendar.dateRange(ref)
        val collected = mutableListOf<AnimeItem>()
        var offset = 0
        var total = Int.MAX_VALUE
        while (offset < total) {
            val body = postJson(
                "${bangumiBase()}/v0/search/subjects?limit=20&offset=$offset",
                """{"keyword":"","sort":"heat","filter":{"type":[2],"air_date":[">=$start","<$end"]}}""",
            ) ?: break
            val (pageTotal, items) = parseBangumiPage(body, ref)
            total = pageTotal
            collected += items
            offset += 20
            if (items.isEmpty()) break
            Thread.sleep(250)
        }
        return collected.distinctBy { it.id }
    }

    private fun fetchBilibiliSeason(ref: SeasonRef): List<AnimeItem> {
        val month = ref.season.monthRange.first
        val raw = getText(
            "https://api.bilibili.com/pgc/season/index/result?season_type=1&page=1&pagesize=50&season_version=-1&is_finish=-1&copyright=-1&season_status=-1&season_month=$month&year=${ref.year}&order=3&style_id=-1&sort=0",
            referer = "https://www.bilibili.com",
        ) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val list = root["data"]?.jsonObject?.get("list") as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val sid = obj["season_id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val cover = obj["cover"]?.jsonPrimitive?.contentOrNull.orEmpty()
            AnimeItem(
                id = "bili:$sid",
                titleCn = title,
                titleJa = title,
                coverUrl = cover,
                platform = "TV",
                summary = obj["subtitle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                seasonYear = ref.year,
                season = ref.season,
                trailer = TrailerFactory.create(null, com.scarletia.feiyuefanlu.domain.TrailerSource.NONE, title),
            )
        }
    }

    private fun parseBangumiPage(raw: String, ref: SeasonRef): Pair<Int, List<AnimeItem>> {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return 0 to emptyList()
        val total = root["total"]?.jsonPrimitive?.intOrNull ?: 0
        val data = root["data"] as? JsonArray ?: return total to emptyList()
        val items = data.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val nameCn = obj["name_cn"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val images = obj["images"] as? JsonObject
            val cover = images?.get("large")?.jsonPrimitive?.contentOrNull
                ?: images?.get("common")?.jsonPrimitive?.contentOrNull
                ?: ""
            val rating = obj["rating"] as? JsonObject
            val date = obj["date"]?.jsonPrimitive?.contentOrNull
            val tags = (obj["tags"] as? JsonArray)?.mapNotNull {
                (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            AnimeItem(
                id = "bgm:$id",
                bangumiId = id,
                titleCn = nameCn.ifBlank { name },
                titleJa = name,
                coverUrl = cover,
                coverLargeUrl = images?.get("large")?.jsonPrimitive?.contentOrNull,
                platform = obj["platform"]?.jsonPrimitive?.contentOrNull ?: "TV",
                episodes = obj["eps"]?.jsonPrimitive?.intOrNull ?: obj["total_episodes"]?.jsonPrimitive?.intOrNull,
                premiereDate = date,
                airWeekday = WeekdayParser.fromDate(date),
                tags = tags,
                summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                score = rating?.get("score")?.jsonPrimitive?.doubleOrNull,
                heat = rating?.get("total")?.jsonPrimitive?.intOrNull ?: 0,
                seasonYear = ref.year,
                season = ref.season,
                trailer = TrailerFactory.create(null, com.scarletia.feiyuefanlu.domain.TrailerSource.NONE, nameCn.ifBlank { name }, name),
            )
        }
        return total to items
    }

    private fun postJson(url: String, body: String): String? {
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
            )
            .header("Accept", "application/json")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        return runCatching {
            okHttp.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }
}

private class AliDns(
    private val bootstrap: OkHttpClient,
    private val enabled: () -> Boolean,
) : Dns {
    private val doh by lazy {
        DnsOverHttps.Builder()
            .client(bootstrap)
            .url("https://dns.alidns.com/dns-query".toHttpUrl())
            .includeIPv6(false)
            .build()
    }

    override fun lookup(hostname: String) = try {
        if (enabled()) doh.lookup(hostname) else Dns.SYSTEM.lookup(hostname)
    } catch (_: Exception) {
        Dns.SYSTEM.lookup(hostname)
    }
}
