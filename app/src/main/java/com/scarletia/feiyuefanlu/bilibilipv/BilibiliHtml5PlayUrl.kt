package com.scarletia.feiyuefanlu.bilibilipv

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 解析 B 站 view / HTML5 playurl 响应，取出 cid 与 MP4 直链。 */
object BilibiliHtml5PlayUrl {
    const val USER_AGENT = BilibiliPvSearchClient.DEFAULT_UA
    const val REFERER = "https://www.bilibili.com/"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun viewUrl(bvid: String): String =
        "https://api.bilibili.com/x/web-interface/view?bvid=$bvid"

    fun playUrl(bvid: String, cid: Long): String =
        "https://api.bilibili.com/x/player/playurl?bvid=$bvid&cid=$cid&qn=64&fnval=1&platform=html5&high_quality=1"

    fun episodePlayUrl(episodeId: Long): String =
        "https://api.bilibili.com/pgc/player/web/playurl?ep_id=$episodeId&qn=64&fnval=1&platform=html5&high_quality=1"

    fun parseViewCid(raw: String): Long? {
        val root = parseObject(raw) ?: return null
        val code = root["code"]?.jsonPrimitive?.intOrNull
        if (code != null && code != 0) return null
        val data = root["data"] as? JsonObject ?: return null
        data["cid"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }?.let { return it }
        val pages = data["pages"] as? JsonArray ?: return null
        val first = pages.firstOrNull() as? JsonObject ?: return null
        return first["cid"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }
    }

    fun parseMp4Url(raw: String): String? {
        val root = parseObject(raw) ?: return null
        val code = root["code"]?.jsonPrimitive?.intOrNull
        if (code != null && code != 0) return null
        val data = (root["data"] as? JsonObject) ?: (root["result"] as? JsonObject) ?: return null
        val nested = (data["video_info"] as? JsonObject) ?: data
        val durl = (nested["durl"] as? JsonArray) ?: (data["durl"] as? JsonArray) ?: return null
        val first = durl.firstOrNull() as? JsonObject ?: return null
        val primary = first["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (primary.startsWith("http")) return preferHttps(primary)
        val backup = first["backup_url"]
        val backupUrl = when (backup) {
            is JsonArray -> backup.firstOrNull()?.jsonPrimitive?.contentOrNull
            else -> backup?.jsonPrimitive?.contentOrNull
        }.orEmpty()
        return backupUrl.takeIf { it.startsWith("http") }?.let(::preferHttps)
    }

    private fun parseObject(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()

    private fun preferHttps(url: String): String =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url
}
