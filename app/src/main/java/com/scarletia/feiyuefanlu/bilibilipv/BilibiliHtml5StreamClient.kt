package com.scarletia.feiyuefanlu.bilibilipv

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BilibiliHtml5StreamClient(
    private val http: BilibiliHttp = UrlConnectionBilibiliHttp(),
) {
    suspend fun resolveMp4(bvid: String?, episodeId: Int?): String? = withContext(Dispatchers.IO) {
        val headers = requestHeaders()
        if (!bvid.isNullOrBlank()) {
            val view = runCatching { http.get(BilibiliHtml5PlayUrl.viewUrl(bvid), headers) }.getOrNull()
            val cid = view?.body?.let(BilibiliHtml5PlayUrl::parseViewCid)
            if (cid != null) {
                val play = runCatching { http.get(BilibiliHtml5PlayUrl.playUrl(bvid, cid), headers) }.getOrNull()
                play?.body?.let(BilibiliHtml5PlayUrl::parseMp4Url)?.let { return@withContext it }
            }
        }
        if (episodeId != null && episodeId > 0) {
            val play = runCatching { http.get(BilibiliHtml5PlayUrl.episodePlayUrl(episodeId.toLong()), headers) }.getOrNull()
            play?.body?.let(BilibiliHtml5PlayUrl::parseMp4Url)?.let { return@withContext it }
        }
        null
    }

    private fun requestHeaders(): Map<String, String> {
        val cookie = runCatching {
            CookieManager.getInstance().getCookie("https://www.bilibili.com")
        }.getOrNull().orEmpty()
        return buildMap {
            put("User-Agent", BilibiliHtml5PlayUrl.USER_AGENT)
            put("Referer", BilibiliHtml5PlayUrl.REFERER)
            put("Accept", "application/json, text/plain, */*")
            if (cookie.isNotBlank()) put("Cookie", cookie)
        }
    }
}
