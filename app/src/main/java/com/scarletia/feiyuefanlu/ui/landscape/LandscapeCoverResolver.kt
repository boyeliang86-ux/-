package com.scarletia.feiyuefanlu.ui.landscape

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

interface LandscapeCoverProvider {
    /** 每个不同的数据源配置使用唯一、稳定且不含密钥的标识。 */
    val cacheId: String

    /** false 表示该条目没有可查询的 ID，直接跳过。 */
    fun supports(data: LandscapeCoverData): Boolean = true

    /** 未找到时返回空列表；网络或服务错误时抛出异常，由解析器短暂缓存失败。 */
    suspend fun fetch(data: LandscapeCoverData): List<CoverCandidate>
}

data class CachedCoverResult(
    val candidates: List<CoverCandidate>,
    val expiresAtMillis: Long
)

interface LandscapeCoverCache {
    suspend fun get(key: String): CachedCoverResult?
    suspend fun put(key: String, value: CachedCoverResult)
    suspend fun clear()
}

class MemoryLandscapeCoverCache(
    private val maxEntries: Int = 256
) : LandscapeCoverCache {
    init {
        require(maxEntries > 0)
    }

    private val entries = object : LinkedHashMap<String, CachedCoverResult>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, CachedCoverResult>?
        ): Boolean = size > maxEntries
    }

    override suspend fun get(key: String): CachedCoverResult? =
        synchronized(entries) { entries[key] }

    override suspend fun put(key: String, value: CachedCoverResult) {
        synchronized(entries) { entries[key] = value }
    }

    override suspend fun clear() {
        synchronized(entries) { entries.clear() }
    }
}

/** 有界磁盘缓存。图片二进制仍由应用现有的 Coil 缓存负责。 */
class DiskLandscapeCoverCache(
    private val directory: File,
    private val maxEntries: Int = 300
) : LandscapeCoverCache {
    init {
        require(maxEntries > 0)
    }

    constructor(context: Context) : this(
        File(context.applicationContext.cacheDir, "landscape_cover_metadata")
    )

    private val memory = MemoryLandscapeCoverCache(maxEntries)
    private val mutex = Mutex()

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, hash + ".json")
    }

    override suspend fun get(key: String): CachedCoverResult? =
        memory.get(key) ?: withContext(Dispatchers.IO) {
            mutex.withLock {
                // Another request may have filled the cache while this one waited.
                memory.get(key)?.let { return@withLock it }
                val file = fileFor(key)
                try {
                    if (!file.isFile) return@withLock null
                    val obj = JSONObject(file.readText())
                    val array = obj.getJSONArray("candidates")
                    val candidates = buildList {
                        for (i in 0 until array.length()) {
                            val c = array.getJSONObject(i)
                            val url = LandscapeCoverMapper.normalizeUrl(c.text("url"))
                            val source = CoverSource.entries.firstOrNull {
                                it.name == c.text("source")
                            }
                            if (url != null && source != null) add(CoverCandidate(url, source))
                        }
                    }
                    CachedCoverResult(candidates, obj.getLong("expiresAt")).also {
                        memory.put(key, it)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    file.delete()
                    null
                }
            }
        }

    override suspend fun put(key: String, value: CachedCoverResult) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                memory.put(key, value)
                try {
                    directory.mkdirs()
                    val array = JSONArray()
                    value.candidates.forEach {
                        array.put(JSONObject().put("url", it.url).put("source", it.source.name))
                    }
                    val json = JSONObject()
                        .put("expiresAt", value.expiresAtMillis)
                        .put("candidates", array)
                    val target = fileFor(key)
                    val atomic = android.util.AtomicFile(target)
                    val stream = atomic.startWrite()
                    try {
                        stream.write(json.toString().toByteArray(Charsets.UTF_8))
                        atomic.finishWrite(stream)
                    } catch (e: Exception) {
                        atomic.failWrite(stream)
                        throw e
                    }
                    val files = directory.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                    if (files != null && files.size > maxEntries) {
                        files.map { it to it.lastModified() }
                            .sortedBy { it.second }
                            .take(files.size - maxEntries)
                            .forEach { it.first.delete() }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 磁盘不可用时继续使用内存缓存。
                }
            }
        }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            memory.clear()
            directory.listFiles()?.forEach { if (it.isFile) it.delete() }
            Unit
        }
    }
}

internal object LandscapeHttp {
    class HttpException(val status: Int) : IOException("HTTP " + status)

    @Volatile
    private var anilistBlockedUntil = 0L
    private val anilistMutex = Mutex()
    private var nextAnilistRequest = 0L

    suspend fun json(
        url: String,
        body: JSONObject? = null,
        headers: Map<String, String> = emptyMap(),
        anilist: Boolean = false
    ): JSONObject? {
        if (anilist) {
            anilistMutex.withLock {
                val now = System.currentTimeMillis()
                if (now < anilistBlockedUntil) throw HttpException(429)
                val wait = nextAnilistRequest - now
                if (wait > 0) delay(wait)
                nextAnilistRequest = System.currentTimeMillis() + 2_000L
            }
        }
        return withContext(Dispatchers.IO) {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 4_000
                connection.readTimeout = 4_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "ScarletiaFeiyuefanlu/1.1.1")
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                if (body != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    val bytes = body.toString().toByteArray(Charsets.UTF_8)
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val status = connection.responseCode
                currentCoroutineContext().ensureActive()
                if (status == 404) return@withContext null
                if (status == 429 && anilist) {
                    val seconds = connection.getHeaderField("Retry-After")
                        ?.toLongOrNull()?.coerceIn(1L, 300L) ?: 60L
                    anilistBlockedUntil = System.currentTimeMillis() + seconds * 1000L
                }
                if (status !in 200..299) throw HttpException(status)
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(8_192)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > 2 * 1024 * 1024) {
                            throw IOException("Response too large")
                        }
                        output.write(buffer, 0, count)
                    }
                }
                JSONObject(output.toString("UTF-8"))
            } finally {
                connection.disconnect()
            }
        }
    }
}

private fun MutableList<CoverCandidate>.addCover(url: String?, source: CoverSource) {
    LandscapeCoverMapper.normalizeUrl(url)?.let { add(CoverCandidate(it, source)) }
}

class AniListLandscapeProvider : LandscapeCoverProvider {
    override val cacheId = "anilist-v1"

    override fun supports(data: LandscapeCoverData): Boolean =
        (data.anilistId ?: 0) > 0 || (data.malId ?: 0) > 0

    override suspend fun fetch(data: LandscapeCoverData): List<CoverCandidate> {
        val ani = data.anilistId?.takeIf { it > 0 }
        val mal = data.malId?.takeIf { it > 0 }
        var media: JSONObject? = null
        if (ani != null) media = queryMedia("id", ani)
        if (media == null && mal != null) media = queryMedia("idMal", mal)
        val found = media ?: return emptyList()

        return buildList {
            addCover(found.text("bannerImage"), CoverSource.ANILIST_BANNER)
            val cover = found.optJSONObject("coverImage")
            addCover(
                cover?.text("extraLarge") ?: cover?.text("large"),
                CoverSource.ANILIST_POSTER
            )
        }
    }

    private suspend fun queryMedia(field: String, id: Int): JSONObject? {
        val variable = "\$" + "id"
        val query = "query(" + variable + ": Int) { Media(" + field + ": " + variable +
            ", type: ANIME) { id idMal bannerImage coverImage { extraLarge large } } }"
        val response = LandscapeHttp.json(
            url = "https://graphql.anilist.co",
            body = JSONObject()
                .put("query", query)
                .put("variables", JSONObject().put("id", id)),
            anilist = true
        ) ?: return null
        val media = response.optJSONObject("data")?.optJSONObject("Media")
        if (media == null) {
            val errors = response.optJSONArray("errors")
            if (errors != null && errors.length() > 0) {
                if (errors.optJSONObject(0)?.optInt("status") == 404) return null
                throw IOException("AniList GraphQL error")
            }
        }
        return media
    }
}

/**
 * TMDB 需要明确的影视 ID。建议通过自有后端代理提供 accessToken，
 * 或由后端实现 LandscapeCoverProvider；不要把密钥硬编码进 APK。
 */
class TmdbLandscapeProvider(
    private val accessToken: () -> String?
) : LandscapeCoverProvider {
    override val cacheId = "tmdb-v1"

    override fun supports(data: LandscapeCoverData): Boolean =
        !accessToken().isNullOrBlank() && LandscapeCoverMapper.tmdbReference(data) != null

    override suspend fun fetch(data: LandscapeCoverData): List<CoverCandidate> {
        val token = accessToken()?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val (id, type) = LandscapeCoverMapper.tmdbReference(data) ?: return emptyList()
        val path = if (type == TmdbMediaType.MOVIE) "movie" else "tv"
        val response = LandscapeHttp.json(
            url = "https://api.themoviedb.org/3/" + path + "/" + id,
            headers = mapOf("Authorization" to "Bearer " + token)
        ) ?: return emptyList()
        return buildList {
            addCover(
                LandscapeCoverMapper.tmdbImageUrl(response.text("backdrop_path")),
                CoverSource.TMDB_BACKDROP
            )
        }
    }
}

/** 仅查询明确的 B站季度、剧集或视频 ID；不会把搜索链接当作 PV。 */
class BilibiliLandscapeProvider : LandscapeCoverProvider {
    override val cacheId = "bilibili-v1"

    override fun supports(data: LandscapeCoverData): Boolean {
        val ids = LandscapeCoverMapper.bilibiliIds(data)
        return ids.seasonId != null || ids.episodeId != null || ids.bvid != null
    }

    override suspend fun fetch(data: LandscapeCoverData): List<CoverCandidate> {
        val ids = LandscapeCoverMapper.bilibiliIds(data)
        val headers = mapOf("Referer" to "https://www.bilibili.com/")
        val output = mutableListOf<CoverCandidate>()
        var failure: Exception? = null

        suspend fun attempt(block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
            }
        }

        if (ids.seasonId != null || ids.episodeId != null) {
            attempt {
                val url = if (ids.seasonId != null) {
                    "https://api.bilibili.com/pgc/view/web/season?season_id=" + ids.seasonId
                } else {
                    "https://api.bilibili.com/pgc/view/web/season?ep_id=" + ids.episodeId
                }
                val response = LandscapeHttp.json(url, headers = headers)
                if (response != null) {
                    val code = response.optInt("code", -1)
                    if (code != 0) throw IOException("Bilibili code " + code)
                    val season = response.optJSONObject("result")
                    if (season != null) {
                        // B站季度 cover 也可能是竖图，由 UI 根据实际尺寸判断。
                        output.addCover(season.text("cover"), CoverSource.BILIBILI)
                        val episodes = season.optJSONArray("episodes")
                        if (episodes != null) {
                            var added = 0
                            for (i in 0 until episodes.length()) {
                                val ep = episodes.optJSONObject(i) ?: continue
                                val cover = LandscapeCoverMapper.normalizeUrl(ep.text("cover"))
                                if (cover != null) {
                                    output.addCover(cover, CoverSource.BILIBILI)
                                    added++
                                    if (added >= 2) break
                                }
                            }
                        }
                    }
                }
            }
        }

        ids.bvid?.let { bvid ->
            attempt {
                val response = LandscapeHttp.json(
                    "https://api.bilibili.com/x/web-interface/view?bvid=" + bvid,
                    headers = headers
                )
                if (response != null) {
                    val code = response.optInt("code", -1)
                    if (code != 0) throw IOException("Bilibili code " + code)
                    output.addCover(
                        response.optJSONObject("data")?.text("pic"),
                        CoverSource.BILIBILI
                    )
                }
            }
        }
        if (output.isEmpty()) failure?.let { throw it }
        return output.distinctBy { it.url }
    }
}

/** Bangumi 只作为无封面条目的补充海报来源，不把其海报标记为横图。 */
class BangumiPosterProvider : LandscapeCoverProvider {
    override val cacheId = "bangumi-v1"

    override fun supports(data: LandscapeCoverData): Boolean =
        (data.bangumiId ?: 0) > 0 &&
            LandscapeCoverMapper.normalizeUrl(data.coverUrl) == null &&
            LandscapeCoverMapper.normalizeUrl(data.coverLargeUrl) == null

    override suspend fun fetch(data: LandscapeCoverData): List<CoverCandidate> {
        val id = data.bangumiId?.takeIf { it > 0 } ?: return emptyList()
        val response = LandscapeHttp.json("https://api.bgm.tv/v0/subjects/" + id)
            ?: return emptyList()
        val images = response.optJSONObject("images") ?: return emptyList()
        return buildList {
            addCover(images.text("large"), CoverSource.BANGUMI_POSTER)
            addCover(images.text("common"), CoverSource.BANGUMI_POSTER)
        }
    }
}

class LandscapeCoverResolver(
    private val idMap: LandscapeIdMap = LandscapeIdMap.Empty,
    private val providers: List<LandscapeCoverProvider> = emptyList(),
    private val cache: LandscapeCoverCache = MemoryLandscapeCoverCache(),
    /** 接入原应用的自定义封面镜像；默认不改写 URL。 */
    private val imageUrlTransform: (String) -> String = { it },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val providerTimeoutMillis: Long = 12_000L,
    private val positiveTtlMillis: Long = 7L * 24 * 60 * 60 * 1000,
    private val negativeTtlMillis: Long = 12L * 60 * 60 * 1000,
    private val errorTtlMillis: Long = 10L * 60 * 1000
) {
    init {
        require(providers.map { it.cacheId }.distinct().size == providers.size) {
            "Landscape cover provider cacheId must be unique"
        }
        require(providerTimeoutMillis > 0)
    }

    private val locks = Array(32) { Mutex() }
    private val networkLimit = Semaphore(3)

    val hasRemoteProviders: Boolean
        get() = providers.isNotEmpty()

    fun mapIds(data: LandscapeCoverData): LandscapeCoverData = idMap.enrich(data)

    fun localCandidates(
        data: LandscapeCoverData,
        usage: CoverUsage = CoverUsage.CARD,
        preferHighResolutionTrailer: Boolean = usage == CoverUsage.DETAIL
    ): List<CoverCandidate> {
        val result = mutableListOf<CoverCandidate>()
        fun add(url: String?, source: CoverSource) {
            val normalized = LandscapeCoverMapper.normalizeUrl(url) ?: return
            val transformed = try {
                LandscapeCoverMapper.normalizeUrl(imageUrlTransform(normalized))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: normalized
            if (result.none { it.url == transformed }) {
                result += CoverCandidate(transformed, source)
            }
        }

        add(data.landscapeUrl, CoverSource.EXPLICIT_LANDSCAPE)
        add(data.bannerImage, CoverSource.EXPLICIT_LANDSCAPE)
        add(LandscapeCoverMapper.tmdbImageUrl(data.tmdbBackdropPath), CoverSource.EXPLICIT_LANDSCAPE)

        val stored = LandscapeCoverMapper.normalizeUrl(data.trailerThumbnailUrl)
        val youtube = data.youtubeId?.takeIf {
            LandscapeCoverMapper.youtubeThumbnail(it) != null
        } ?: stored?.let { LandscapeCoverMapper.youtubeIdFromThumbnail(it)?.first }

        if (preferHighResolutionTrailer) {
            add(
                LandscapeCoverMapper.youtubeThumbnail(youtube, "maxresdefault"),
                CoverSource.TRAILER_THUMBNAIL
            )
        }
        add(stored, CoverSource.TRAILER_THUMBNAIL)
        add(LandscapeCoverMapper.youtubeThumbnail(youtube, "mqdefault"), CoverSource.TRAILER_THUMBNAIL)

        if (usage == CoverUsage.DETAIL) {
            add(data.coverLargeUrl, CoverSource.POSTER)
            add(data.coverUrl, CoverSource.POSTER)
        } else {
            add(data.coverUrl, CoverSource.POSTER)
            add(data.coverLargeUrl, CoverSource.POSTER)
        }
        add(data.relatedCoverUrl, CoverSource.RELATED_POSTER)
        return result
    }

    /**
     * 按 providers 顺序逐个发出结果。调用方发现可用横图后可停止收集，
     * 从而避免请求后续数据源。
     */
    fun remoteCandidates(input: LandscapeCoverData): Flow<List<CoverCandidate>> = flow {
        val data = mapIds(input)
        for (provider in providers) {
            val supports = try {
                provider.supports(data)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!supports) continue
            val candidates = cachedFetch(provider, data)
            val transformed = candidates.mapNotNull { candidate ->
                val normalized = LandscapeCoverMapper.normalizeUrl(candidate.url)
                    ?: return@mapNotNull null
                val url = try {
                    LandscapeCoverMapper.normalizeUrl(imageUrlTransform(normalized))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } ?: normalized
                candidate.copy(url = url)
            }.distinctBy { it.url }
            if (transformed.isNotEmpty()) emit(transformed)
        }
    }

    /** 非 UI 调用：获取第一个返回横图候选的数据源；最终方向仍须检查图片尺寸。 */
    suspend fun resolveCandidates(
        data: LandscapeCoverData,
        usage: CoverUsage = CoverUsage.CARD,
        enableRemote: Boolean = true
    ): List<CoverCandidate> {
        val local = localCandidates(data, usage)
        val explicit = local.filter { it.source == CoverSource.EXPLICIT_LANDSCAPE }
        val remote = mutableListOf<CoverCandidate>()
        if (enableRemote && explicit.isEmpty()) {
            for (provider in providers) {
                // 通过单独查询保留与流式接口一致的缓存行为。
                val batch = cachedFetchIfSupported(provider, mapIds(data))
                remote += batch
                if (batch.any { it.source.expectsLandscape }) break
            }
        }
        val transformedRemote = remote.mapNotNull { c ->
            val normalized = LandscapeCoverMapper.normalizeUrl(c.url) ?: return@mapNotNull null
            val transformed = try {
                LandscapeCoverMapper.normalizeUrl(imageUrlTransform(normalized))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: normalized
            c.copy(url = transformed)
        }
        return (
            explicit +
                transformedRemote.filter { it.source.expectsLandscape } +
                local.filter {
                    it.source != CoverSource.EXPLICIT_LANDSCAPE &&
                        it.source != CoverSource.RELATED_POSTER
                } +
                transformedRemote.filter { !it.source.expectsLandscape } +
                local.filter { it.source == CoverSource.RELATED_POSTER }
            ).distinctBy { it.url }
    }

    private suspend fun cachedFetchIfSupported(
        provider: LandscapeCoverProvider,
        data: LandscapeCoverData
    ): List<CoverCandidate> {
        val supported = try {
            provider.supports(data)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        return if (supported) cachedFetch(provider, data) else emptyList()
    }

    private suspend fun cachedFetch(
        provider: LandscapeCoverProvider,
        data: LandscapeCoverData
    ): List<CoverCandidate> {
        val key = JSONArray(
            listOf(
                provider.cacheId,
                data.id,
                data.bangumiId?.toString().orEmpty(),
                data.anilistId?.toString().orEmpty(),
                data.malId?.toString().orEmpty(),
                LandscapeCoverMapper.tmdbReference(data)?.toString().orEmpty(),
                LandscapeCoverMapper.bilibiliIds(data).toString(),
                // Bangumi 补充来源依赖本地是否缺少封面。
                (LandscapeCoverMapper.normalizeUrl(data.coverUrl) != null ||
                    LandscapeCoverMapper.normalizeUrl(data.coverLargeUrl) != null).toString()
            )
        ).toString()

        return locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            val cached = cacheCall { cache.get(key) }
            val now = clock()
            if (cached != null && now < cached.expiresAtMillis) {
                return@withLock cached.candidates
            }

            var candidates: List<CoverCandidate> = emptyList()
            var failed = false
            try {
                val fetched = withTimeoutOrNull(providerTimeoutMillis) {
                    networkLimit.withPermit { provider.fetch(data) }
                }
                if (fetched == null) {
                    failed = true
                } else {
                    candidates = fetched.mapNotNull { candidate ->
                        LandscapeCoverMapper.normalizeUrl(candidate.url)?.let {
                            candidate.copy(url = it)
                        }
                    }.distinctBy { it.url }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
            val ttl = when {
                failed -> errorTtlMillis
                candidates.isEmpty() -> negativeTtlMillis
                else -> positiveTtlMillis
            }
            cacheCall {
                cache.put(key, CachedCoverResult(candidates, clock() + ttl.coerceAtLeast(0)))
            }
            candidates
        }
    }

    private suspend fun <T> cacheCall(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun clearMetadataCache() = cache.clear()

    companion object {
        val Local = LandscapeCoverResolver()
    }
}
