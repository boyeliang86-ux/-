package com.scarletia.feiyuefanlu.data.remote

import com.scarletia.feiyuefanlu.domain.FeedClassifier
import com.scarletia.feiyuefanlu.domain.FeedItem
import com.scarletia.feiyuefanlu.domain.FeedSource
import com.scarletia.feiyuefanlu.domain.FeedSourceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

data class FeedFetchResult(
    val items: List<FeedItem>,
    val status: FeedSourceStatus,
)

class FeedRemoteClient(
    base: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val biliClient = base.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val otherClient = base.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    private val uaMobile =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
    private val uaX =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"

    suspend fun fetchAll(): Triple<FeedFetchResult, FeedFetchResult, FeedFetchResult> = coroutineScope {
        val bili = async { withTimeoutOrNull(22_000) { fetchBilibili() } ?: timeout(FeedSource.BILIBILI, "B 站请求超时") }
        val yt = async { withTimeoutOrNull(12_000) { fetchYoutube() } ?: timeout(FeedSource.YOUTUBE, "YouTube 请求超时") }
        val x = async { withTimeoutOrNull(12_000) { fetchX() } ?: timeout(FeedSource.X, "X 请求超时") }
        Triple(bili.await(), yt.await(), x.await())
    }

    suspend fun fetchBilibili(): FeedFetchResult = withContext(Dispatchers.IO) {
        val keywords = listOf("动画 正式预告", "动画 PV", "动画 定档", "新番 视觉图", "动画 制作决定")
        val collected = mutableListOf<FeedItem>()
        var lastFail = "B 站搜索暂时没有返回内容"
        var saw412 = false
        for (kw in keywords) {
            val encoded = URLEncoder.encode(kw, StandardCharsets.UTF_8.name())
            val endpoints = listOf(
                "https://api.bilibili.com/x/web-interface/search/all/v2?keyword=$encoded&page=1",
                "https://api.bilibili.com/x/web-interface/search/type?search_type=video&keyword=$encoded&page=1",
            )
            var body: String? = null
            for (ep in endpoints) {
                body = getWithRetry(biliClient, ep, uaMobile, "https://search.bilibili.com")
                if (!body.isNullOrBlank()) break
            }
            if (body.isNullOrBlank()) {
                lastFail = "B 站公开搜索暂时不可用"
                continue
            }
            if (body.contains("\"code\":-412") || body.contains("\"code\": -412")) saw412 = true
            collected += parseBilibili(body)
        }
        val items = collected
            .filter { FeedClassifier.looksRelevant(it.title, it.summary) }
            .distinctBy { it.id }
            .sortedByDescending { it.publishedAt }
        val status = if (items.isNotEmpty()) {
            FeedSourceStatus(FeedSource.BILIBILI, ok = true, message = "国内可直连，主力动态源", count = items.size)
        } else {
            val msg = when {
                saw412 -> "B 站公开搜索间歇 412，重试后仍不可用"
                else -> lastFail
            }
            FeedSourceStatus(FeedSource.BILIBILI, ok = false, message = msg, count = 0)
        }
        FeedFetchResult(items, status)
    }

    suspend fun fetchYoutube(): FeedFetchResult = withContext(Dispatchers.IO) {
        val channels = listOf(
            "UC14QT5j2nQI8lKBCGtrrBQA" to "アニプレックス",
            "UC14Yc2Qv92DMuyNRlHvpo2Q" to "TOHO animation",
            "UCGbshtvS9t-8CW11W7TooQg" to "Muse Asia",
        )
        var rssReachable = false
        val items = mutableListOf<FeedItem>()
        for ((id, author) in channels) {
            val body = get(otherClient, "https://www.youtube.com/feeds/videos.xml?channel_id=$id", uaMobile, null).second
            if (body.isNullOrBlank() || !body.contains("<feed")) continue
            rssReachable = true
            items += parseYoutube(body, author)
        }
        val merged = items.distinctBy { it.id }.sortedByDescending { it.publishedAt }
        val status = when {
            merged.isNotEmpty() -> FeedSourceStatus(
                FeedSource.YOUTUBE, true, message = "已从官方频道 RSS 更新，并按预告关键词过滤", count = merged.size,
            )
            rssReachable -> FeedSourceStatus(
                FeedSource.YOUTUBE, false, message = "官方频道 RSS 可访问，但没有符合预告关键词的条目",
            )
            else -> FeedSourceStatus(FeedSource.YOUTUBE, false, message = "YouTube 当前网络不可达")
        }
        FeedFetchResult(merged, status)
    }

    suspend fun fetchX(): FeedFetchResult = withContext(Dispatchers.IO) {
        val accounts = listOf("aniplex_jp", "TOHOanimation", "MuseAsia_anime")
        var saw429 = false
        val items = mutableListOf<FeedItem>()
        for (name in accounts) {
            val (code, body) = get(
                otherClient,
                "https://syndication.twitter.com/srv/timeline-profile/screen-name/$name",
                uaX,
                null,
            )
            if (code == 429) saw429 = true
            if (body.isNullOrBlank()) continue
            items += parseX(body, name)
        }
        val merged = items.distinctBy { it.id }.sortedByDescending { it.publishedAt }
        val newest = merged.maxOfOrNull { it.publishedAt } ?: 0L
        val status = when {
            merged.isNotEmpty() && FeedClassifier.xLooksStale(newest) ->
                FeedSourceStatus(FeedSource.X, true, message = "X 来源更新可能不完整", count = merged.size)
            merged.isNotEmpty() ->
                FeedSourceStatus(FeedSource.X, true, message = "补充源，已从公开嵌入页更新", count = merged.size)
            saw429 ->
                FeedSourceStatus(FeedSource.X, false, message = "X 公开嵌入页返回 429，补充源暂时不可用")
            else ->
                FeedSourceStatus(FeedSource.X, false, message = "X 暂无稳定免登录最新时间线")
        }
        FeedFetchResult(merged, status)
    }

    private fun timeout(source: FeedSource, message: String) =
        FeedFetchResult(emptyList(), FeedSourceStatus(source, ok = false, message = message))

    private fun getWithRetry(client: OkHttpClient, url: String, ua: String, referer: String?): String? {
        repeat(2) { attempt ->
            val (code, body) = get(client, url, ua, referer)
            if (code in 200..299 && !body.isNullOrBlank()) return body
            if (code == 412 || code == 429) {
                Thread.sleep(if (attempt == 0) 450L else 900L)
            }
        }
        return null
    }

    private fun get(client: OkHttpClient, url: String, ua: String, referer: String?): Pair<Int, String?> {
        return try {
            val builder = Request.Builder().url(url).header("User-Agent", ua)
            if (!referer.isNullOrBlank()) builder.header("Referer", referer)
            client.newCall(builder.build()).execute().use { resp ->
                resp.code to resp.body?.string()
            }
        } catch (_: Exception) {
            0 to null
        }
    }

    private fun parseBilibili(body: String): List<FeedItem> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val code = root["code"]?.jsonPrimitive?.intOrNull ?: 0
        if (code != 0) return emptyList()
        val result = root["data"]?.jsonObject?.get("result") as? JsonArray ?: return emptyList()
        val videos = mutableListOf<JsonObject>()
        for (el in result) {
            val obj = el as? JsonObject ?: continue
            if (obj["result_type"]?.jsonPrimitive?.contentOrNull == "video") {
                (obj["data"] as? JsonArray)?.forEach { v -> (v as? JsonObject)?.let { videos += it } }
            } else if (!obj["bvid"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) {
                videos += obj
            }
        }
        return videos.mapNotNull { v ->
            val bvid = v["bvid"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (bvid.isBlank()) return@mapNotNull null
            val title = cleanHtml(v["title"]?.jsonPrimitive?.contentOrNull.orEmpty())
            if (title.isBlank()) return@mapNotNull null
            val summary = cleanHtml(
                v["description"]?.jsonPrimitive?.contentOrNull
                    ?: v["desc"]?.jsonPrimitive?.contentOrNull
                    ?: "",
            )
            val cover = httpsUrl(
                v["pic"]?.jsonPrimitive?.contentOrNull
                    ?: v["cover"]?.jsonPrimitive?.contentOrNull
                    ?: "",
            )
            val seconds = v["pubdate"]?.jsonPrimitive?.longOrNull
                ?: v["senddate"]?.jsonPrimitive?.longOrNull
                ?: 0L
            val author = v["author"]?.jsonPrimitive?.contentOrNull
                ?: v["uname"]?.jsonPrimitive?.contentOrNull
                ?: ""
            FeedItem(
                id = "bili:$bvid",
                source = FeedSource.BILIBILI,
                kind = FeedClassifier.kindOf(title, summary),
                title = title,
                coverUrl = cover,
                publishedAt = seconds * 1000L,
                url = "https://www.bilibili.com/video/$bvid",
                author = author,
                bilibiliBvid = bvid,
                summary = summary.take(180),
            )
        }
    }

    private fun parseYoutube(body: String, author: String): List<FeedItem> {
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            val doc = factory.newDocumentBuilder().parse(body.byteInputStream())
            val entries = doc.getElementsByTagName("entry")
            buildList {
                for (i in 0 until entries.length) {
                    val entry = entries.item(i) as? Element ?: continue
                    val videoId = textOf(entry, "videoId").ifBlank { textOf(entry, "yt:videoId") }
                    if (videoId.isBlank()) continue
                    val title = textOf(entry, "title").ifBlank { "YouTube 预告" }
                    val published = runCatching { Instant.parse(textOf(entry, "published")).toEpochMilli() }.getOrDefault(0L)
                    val description = textOf(entry, "description").ifBlank {
                        textOf(entry, "media:description")
                    }
                    val link = firstHref(entry)
                    if (!FeedClassifier.keepYoutubeItem(title, description, link)) continue
                    val thumb = attrOf(entry, "media:thumbnail", "url")
                        .ifBlank { attrOf(entry, "thumbnail", "url") }
                        .ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
                    add(
                        FeedItem(
                            id = "yt:$videoId",
                            source = FeedSource.YOUTUBE,
                            kind = FeedClassifier.kindOf(title, description),
                            title = title,
                            coverUrl = thumb,
                            publishedAt = published,
                            url = link.ifBlank { "https://www.youtube.com/watch?v=$videoId" },
                            author = author,
                            youtubeId = videoId,
                            summary = description.take(180),
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseX(html: String, screenName: String): List<FeedItem> {
        val marker = "<script id=\"__NEXT_DATA__\" type=\"application/json\">"
        val start = html.indexOf(marker)
        if (start < 0) return emptyList()
        val jsonStart = start + marker.length
        val end = html.indexOf("</script>", jsonStart)
        if (end < 0) return emptyList()
        val payload = html.substring(jsonStart, end)
        val root = runCatching { json.parseToJsonElement(payload) }.getOrNull() ?: return emptyList()
        val tweets = mutableListOf<JsonObject>()
        collectTweets(root, tweets)
        return tweets.mapNotNull { tweet ->
            val id = tweet["id_str"]?.jsonPrimitive?.contentOrNull
                ?: tweet["id"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val text = unescape(
                tweet["full_text"]?.jsonPrimitive?.contentOrNull
                    ?: tweet["text"]?.jsonPrimitive?.contentOrNull
                    ?: "",
            )
            if (text.isBlank()) return@mapNotNull null
            val user = tweet["user"] as? JsonObject
            val userScreen = user?.get("screen_name")?.jsonPrimitive?.contentOrNull ?: screenName
            val author = user?.get("name")?.jsonPrimitive?.contentOrNull ?: userScreen
            val cover = firstMediaUrl(tweet)
                ?: user?.get("profile_image_url_https")?.jsonPrimitive?.contentOrNull
                ?: ""
            val permalink = tweet["permalink"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val url = when {
                permalink.startsWith("http") -> permalink
                permalink.isNotBlank() -> "https://x.com$permalink"
                userScreen.isBlank() -> "https://x.com/i/status/$id"
                else -> "https://x.com/$userScreen/status/$id"
            }
            val title = text.split(Regex("\\r\\n|\\n|\\r")).firstOrNull { it.isNotBlank() }?.trim()?.take(80)
                ?: text.take(80)
            FeedItem(
                id = "x:$id",
                source = FeedSource.X,
                kind = FeedClassifier.kindOf(text),
                title = title,
                coverUrl = httpsUrl(cover),
                publishedAt = parseTweetTime(tweet["created_at"]?.jsonPrimitive?.contentOrNull),
                url = url,
                author = author,
                summary = text.take(220),
            )
        }
    }

    private fun collectTweets(el: JsonElement, out: MutableList<JsonObject>) {
        when (el) {
            is JsonObject -> {
                val hasText = el.containsKey("full_text")
                val hasId = el.containsKey("id_str") || el.containsKey("id")
                if (hasText && hasId) out += el
                el.values.forEach { collectTweets(it, out) }
            }
            is JsonArray -> el.forEach { collectTweets(it, out) }
            else -> Unit
        }
    }

    private fun firstMediaUrl(tweet: JsonObject): String? {
        val media = ((tweet["extended_entities"] as? JsonObject)?.get("media") as? JsonArray)
            ?: ((tweet["entities"] as? JsonObject)?.get("media") as? JsonArray)
            ?: return null
        val first = media.firstOrNull() as? JsonObject ?: return null
        return first["media_url_https"]?.jsonPrimitive?.contentOrNull
            ?: first["media_url"]?.jsonPrimitive?.contentOrNull
    }

    private fun parseTweetTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val twitter = DateTimeFormatter.ofPattern("EEE MMM dd HH:mm:ss Z yyyy", Locale.US)
        return runCatching { ZonedDateTime.parse(raw, twitter).toInstant().toEpochMilli() }.getOrElse {
            runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L)
        }
    }

    private fun cleanHtml(raw: String): String =
        unescape(raw.replace(Regex("<[^>]+>"), "")).trim()

    private fun unescape(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    private fun httpsUrl(raw: String): String = when {
        raw.startsWith("//") -> "https:$raw"
        raw.startsWith("http://") -> "https://" + raw.removePrefix("http://")
        else -> raw
    }

    private fun textOf(parent: Element, tag: String): String {
        val nodes = parent.getElementsByTagName(tag)
        if (nodes.length == 0) {
            val local = tag.substringAfter(':')
            val all = parent.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val n = all.item(i)
                if (n.nodeName == tag || n.localName == local) return n.textContent?.trim().orEmpty()
            }
            return ""
        }
        return nodes.item(0)?.textContent?.trim().orEmpty()
    }

    private fun attrOf(parent: Element, tag: String, attr: String): String {
        val nodes = parent.getElementsByTagName(tag)
        if (nodes.length > 0) {
            val el = nodes.item(0) as? Element
            val v = el?.getAttribute(attr).orEmpty()
            if (v.isNotBlank()) return v
        }
        val local = tag.substringAfter(':')
        val all = parent.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val n = all.item(i)
            if ((n.nodeName == tag || n.localName == local) && n is Element) {
                val v = n.getAttribute(attr)
                if (v.isNotBlank()) return v
            }
        }
        return ""
    }

    private fun firstHref(entry: Element): String {
        val links = entry.getElementsByTagName("link")
        for (i in 0 until links.length) {
            val node = links.item(i)
            val href = (node as? Element)?.getAttribute("href").orEmpty()
            if (href.isNotBlank()) return href
            if (node.nodeType == Node.ELEMENT_NODE) {
                val text = node.textContent?.trim().orEmpty()
                if (text.startsWith("http")) return text
            }
        }
        return ""
    }
}
