package com.scarletia.feiyuefanlu.bilibilipv

import java.net.URLEncoder
import java.security.MessageDigest

/**
 * B 站 WBI 签名。
 *
 * 算法：取 nav 接口 wbi_img 中 img_url / sub_url 文件名（去扩展名），拼接后按 MIXIN_KEY_ENC_TAB 重排取前 32 位得到 mixin_key；
 * 参数加上 wts（秒级时间戳），按 key 排序后 URL 编码（去掉 !'()*），末尾拼接 mixin_key 做 MD5 得到 w_rid。
 */
object BilibiliWbiSigner {
    private val MIXIN_KEY_ENC_TAB = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
    )

    data class WbiKeys(val imgKey: String, val subKey: String)

    /** 从 https://i0.hdslb.com/bfs/wbi/<key>.png 提取 key。 */
    fun keyFromUrl(url: String): String =
        url.substringAfterLast('/').substringBefore('.')

    fun mixinKey(keys: WbiKeys): String {
        val raw = keys.imgKey + keys.subKey
        val sb = StringBuilder()
        for (i in MIXIN_KEY_ENC_TAB) if (i < raw.length) sb.append(raw[i])
        return sb.substring(0, minOf(32, sb.length))
    }

    /** 返回已签名的 query string（含 wts 与 w_rid）。 */
    fun sign(params: Map<String, String>, keys: WbiKeys, nowSeconds: Long = System.currentTimeMillis() / 1000): String {
        val mixin = mixinKey(keys)
        val all = sortedMapOf<String, String>()
        all.putAll(params)
        all["wts"] = nowSeconds.toString()
        val query = all.entries.joinToString("&") { (k, v) ->
            encode(k) + "=" + encode(v.filterNot { it in "!'()*" })
        }
        return query + "&w_rid=" + md5(query + mixin)
    }

    /** 与 Python urllib.parse.quote(safe="") / JS encodeURIComponent 一致的编码。 */
    fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8")
            .replace("+", "%20")
            .replace("*", "%2A")
            .replace("%7E", "~")

    fun md5(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
