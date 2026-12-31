package com.scarletia.feiyuefanlu.bilibilipv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

/**
 * B 站免登录视频搜索客户端。
 *
 * 实测结论（2026-12-31，详见 README）：
 * - wbi/search/type 不带任何 Cookie 时稳定返回结果；
 * - 同一个 WBI 接口一旦带上 buvid3（无论来自 finger/spi 还是首页 Set-Cookie），会返回 code=0 但 data 只有 v_voucher，没有 result；
 * - 非 WBI 的 search/type 间歇性返回 HTTP 412 / code -412，search/all/v2 较稳定，作为降级。
 * 因此链路为：WBI（无 Cookie）→ 刷新密钥重试一次 → 非 WBI search/type → search/all/v2。
 */
class BilibiliPvSearchClient(
    private val http: BilibiliHttp = UrlConnectionBilibiliHttp(),
    private val userAgent: String = DEFAULT_UA,
    /** 两次请求之间的最小间隔，降低触发风控的概率。 */
    private val minIntervalMs: Long = 600L,
) {
    data class SearchPage(val videos: List<BilibiliSearchVideo>, val endpoint: String)

    private val mutex = Mutex()
    private var wbiKeys: BilibiliWbiSigner.WbiKeys? = null
    private var wbiFetchedAt = 0L
    private var lastRequestAt = 0L

    private val baseHeaders = mapOf(
        "User-Agent" to userAgent,
        "Referer" to "https://search.bilibili.com/",
        "Accept" to "application/json, text/plain, */*",
        "Accept-Language" to "zh-CN,zh;q=0.9",
        "Accept-Encoding" to "gzip",
    )

    /**
     * 搜索视频。order 为 null 表示综合排序；可选 click（播放量）、pubdate 等。
     * @throws BilibiliSearchException 所有链路都失败时抛出。
     */
    suspend fun searchVideos(keyword: String, order: String? = null, page: Int = 1): SearchPage = mutex.withLock {
        withContext(Dispatchers.IO) {
            val errors = mutableListOf<String>()
            var risk = false
            val params = linkedMapOf("search_type" to "video", "keyword" to keyword, "page" to page.toString())
            if (order != null) params["order"] = order

            for (attempt in 0 until 2) {
                try {
                    val keys = wbiKeys(force = attempt > 0)
                    val url = "https://api.bilibili.com/x/web-interface/wbi/search/type?" +
                        BilibiliWbiSigner.sign(params, keys)
                    val videos = parseSearch(throttledGet(url), allV2 = false)
                    return@withContext SearchPage(videos, "wbi/search/type")
                } catch (e: RiskControlException) {
                    risk = true
                    errors += "wbi#$attempt: " + e.message
                    delay(700L * (attempt + 1))
                } catch (e: Exception) {
                    errors += "wbi#$attempt: " + e.message
                    break
                }
            }

            val plainQuery = params.entries.joinToString("&") { (k, v) ->
                BilibiliWbiSigner.encode(k) + "=" + BilibiliWbiSigner.encode(v)
            }
            val fallbacks = listOf(
                "search/type" to "https://api.bilibili.com/x/web-interface/search/type?$plainQuery",
                "search/all/v2" to ("https://api.bilibili.com/x/web-interface/search/all/v2?keyword=" +
                    BilibiliWbiSigner.encode(keyword) + "&page=$page"),
            )
            for ((name, url) in fallbacks) {
                try {
                    val videos = parseSearch(throttledGet(url), allV2 = name == "search/all/v2")
                    return@withContext SearchPage(videos, name)
                } catch (e: RiskControlException) {
                    risk = true
                    errors += name + ": " + e.message
                    delay(900L)
                } catch (e: Exception) {
                    errors += name + ": " + e.message
                }
            }
            throw BilibiliSearchException("B 站搜索不可用: " + errors.joinToString("; "), riskControlled = risk)
        }
    }

    private fun throttledGet(url: String): HttpResult {
        val wait = minIntervalMs - (System.currentTimeMillis() - lastRequestAt)
        if (wait > 0) Thread.sleep(wait)
        try {
            return http.get(url, baseHeaders)
        } finally {
            lastRequestAt = System.currentTimeMillis()
        }
    }

    private fun wbiKeys(force: Boolean): BilibiliWbiSigner.WbiKeys {
        val cached = wbiKeys
        if (cached != null && !force && System.currentTimeMillis() - wbiFetchedAt < WBI_TTL_MS) return cached
        val res = throttledGet("https://api.bilibili.com/x/web-interface/nav")
        // 未登录时 nav 返回 code=-101，但 data.wbi_img 仍然有效。
        val wbi = try {
            JSONObject(res.body).optJSONObject("data")?.optJSONObject("wbi_img")
        } catch (e: Exception) {
            null
        } ?: throw IOException("nav 未返回 wbi_img (HTTP " + res.status + ")")
        val keys = BilibiliWbiSigner.WbiKeys(
            BilibiliWbiSigner.keyFromUrl(wbi.getString("img_url")),
            BilibiliWbiSigner.keyFromUrl(wbi.getString("sub_url")),
        )
        wbiKeys = keys
        wbiFetchedAt = System.currentTimeMillis()
        return keys
    }

    private class RiskControlException(message: String) : Exception(message)

    private fun parseSearch(res: HttpResult, allV2: Boolean): List<BilibiliSearchVideo> {
        if (res.status == 412 || res.status == 403) throw RiskControlException("HTTP " + res.status)
        val json = try {
            JSONObject(res.body)
        } catch (e: Exception) {
            throw RiskControlException("非 JSON 响应 HTTP " + res.status)
        }
        val code = json.optInt("code", -1)
        val data = json.optJSONObject("data")
        if (code == -412 || code == -352 || code == -403 || code == -509) {
            throw RiskControlException("code=$code " + json.optString("message"))
        }
        if (code == 0 && data != null && data.has("v_voucher") && !data.has("result")) {
            throw RiskControlException("v_voucher 风控校验")
        }
        if (code != 0) throw IOException("code=$code " + json.optString("message"))
        val result = data?.optJSONArray("result") ?: return emptyList()
        val items = mutableListOf<JSONObject>()
        if (allV2) {
            for (i in 0 until result.length()) {
                val group = result.optJSONObject(i) ?: continue
                if (group.optString("result_type") != "video") continue
                val arr = group.optJSONArray("data") ?: continue
                for (j in 0 until arr.length()) arr.optJSONObject(j)?.let { items += it }
            }
        } else {
            for (i in 0 until result.length()) result.optJSONObject(i)?.let { items += it }
        }
        return items.mapNotNull { toVideo(it) }
    }

    private fun toVideo(o: JSONObject): BilibiliSearchVideo? {
        val bvid = o.optString("bvid").takeIf { it.startsWith("BV") } ?: return null
        val type = o.optString("type")
        if (type.isNotEmpty() && type != "video") return null
        val pic = o.optString("pic").ifEmpty { o.optString("cover") }
        return BilibiliSearchVideo(
            bvid = bvid,
            aid = if (o.has("aid")) o.optLong("aid") else o.optLong("id").takeIf { it > 0 },
            title = BilibiliPvMatcher.cleanTitle(o.optString("title")),
            author = o.optString("author").ifEmpty { o.optString("uname") },
            mid = o.optString("mid").toLongOrNull(),
            durationSeconds = BilibiliPvMatcher.parseDuration(o.opt("duration")),
            playCount = when (val p = o.opt("play")) {
                is Number -> p.toLong()
                is String -> p.toLongOrNull() ?: 0L
                else -> 0L
            },
            picUrl = if (pic.startsWith("//")) "https:$pic" else pic,
            pubdate = if (o.has("pubdate")) o.optLong("pubdate") else null,
            description = o.optString("description"),
            tag = o.optString("tag"),
        )
    }

    companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val WBI_TTL_MS = 6 * 60 * 60 * 1000L
    }
}
