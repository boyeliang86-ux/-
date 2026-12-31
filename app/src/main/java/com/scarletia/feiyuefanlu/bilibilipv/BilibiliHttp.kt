package com.scarletia.feiyuefanlu.bilibilipv

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/** 简单 HTTP GET 抽象，便于替换为 OkHttp（主工程已内置 OkHttp）或测试替身。 */
fun interface BilibiliHttp {
    @Throws(IOException::class)
    fun get(url: String, headers: Map<String, String>): HttpResult
}

data class HttpResult(val status: Int, val body: String)

/** 基于 HttpURLConnection 的默认实现，不保存任何 Cookie（搜索链路刻意不带 buvid3，见 README）。 */
class UrlConnectionBilibiliHttp(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
) : BilibiliHttp {
    override fun get(url: String, headers: Map<String, String>): HttpResult {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            useCaches = false
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val status = conn.responseCode
            val stream = if (status >= 400) conn.errorStream else conn.inputStream
            val body = if (stream == null) "" else {
                val decoded = if (conn.contentEncoding?.contains("gzip", true) == true) GZIPInputStream(stream) else stream
                decoded.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            return HttpResult(status, body)
        } finally {
            conn.disconnect()
        }
    }
}
