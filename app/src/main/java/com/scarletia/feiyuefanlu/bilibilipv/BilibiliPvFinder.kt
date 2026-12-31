package com.scarletia.feiyuefanlu.bilibilipv

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 结果缓存抽象。默认内存实现；可换成 Room / DataStore 持久化。 */
interface BilibiliPvCache {
    suspend fun get(key: String): BilibiliPvSearchResult?
    suspend fun put(key: String, value: BilibiliPvSearchResult)
    suspend fun remove(key: String)
}

class InMemoryBilibiliPvCache(
    private val ttlMs: Long = 24 * 60 * 60 * 1000L,
    private val negativeTtlMs: Long = 30 * 60 * 1000L,
    private val maxEntries: Int = 200,
) : BilibiliPvCache {
    private data class Entry(val value: BilibiliPvSearchResult, val at: Long)
    private val map = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean = size > maxEntries
    }

    override suspend fun get(key: String): BilibiliPvSearchResult? = synchronized(map) { getLocked(key) }

    private fun getLocked(key: String): BilibiliPvSearchResult? {
        val e = map[key] ?: return null
        val ttl = if (e.value.best != null) ttlMs else negativeTtlMs
        if (System.currentTimeMillis() - e.at > ttl) {
            map.remove(key)
        Unit
            return null
        }
        return e.value.copy(fromCache = true)
    }

    override suspend fun put(key: String, value: BilibiliPvSearchResult) = synchronized(map) {
        map[key] = Entry(value.copy(fromCache = false), System.currentTimeMillis())
    }

    override suspend fun remove(key: String) = synchronized(map) {
        map.remove(key)
        Unit
    }
}

/**
 * 按动画名查找 B 站 PV 的入口：搜索词策略 + 多轮搜索 + 打分 + 缓存。
 */
class BilibiliPvFinder(
    private val client: BilibiliPvSearchClient = BilibiliPvSearchClient(),
    private val cache: BilibiliPvCache = InMemoryBilibiliPvCache(),
    private val maxQueries: Int = 3,
) {
    private val inFlight = HashMap<String, Mutex>()

    /**
     * @param forceRefresh 忽略缓存重新搜索。
     * @throws BilibiliSearchException 所有搜索请求都失败时抛出（不会缓存失败）。
     */
    suspend fun find(query: AnimePvQuery, forceRefresh: Boolean = false): BilibiliPvSearchResult {
        val key = query.cacheKey()
        if (!forceRefresh) cache.get(key)?.let { return it }
        val lock = synchronized(inFlight) { inFlight.getOrPut(key) { Mutex() } }
        return lock.withLock {
            if (!forceRefresh) cache.get(key)?.let { return@withLock it }
            val result = searchAndRank(query)
            cache.put(key, result)
            result
        }
    }

    private suspend fun searchAndRank(query: AnimePvQuery): BilibiliPvSearchResult {
        val queries = BilibiliPvMatcher.searchQueries(query).take(maxQueries)
        val pool = mutableListOf<BilibiliSearchVideo>()
        val attempts = mutableListOf<SearchAttempt>()
        val queryOf = HashMap<String, String>()
        var successes = 0
        var lastError: BilibiliSearchException? = null
        var matchedQuery: String? = null

        loop@ for ((i, q) in queries.withIndex()) {
            for (order in BilibiliPvMatcher.ordersFor(i, q)) {
                try {
                    val page = client.searchVideos(q, order)
                    successes++
                    page.videos.forEach { video ->
                        if (video.bvid !in queryOf) queryOf[video.bvid] = q
                    }
                    pool += page.videos
                    attempts += SearchAttempt(q, order ?: "totalrank", page.endpoint, page.videos.size)
                } catch (e: BilibiliSearchException) {
                    lastError = e
                    attempts += SearchAttempt(q, order ?: "totalrank", "-", 0, e.message)
                }
            }
            val ranked = BilibiliPvMatcher.rank(pool, query)
            val best = BilibiliPvMatcher.pickBest(ranked.candidates)
            if (best != null) {
                matchedQuery = queryOf[best.bvid] ?: q
                break@loop
            }
        }
        if (successes == 0 && lastError != null) throw lastError
        val ranked = BilibiliPvMatcher.rank(pool, query)
        val best = BilibiliPvMatcher.pickBest(ranked.candidates)
        return BilibiliPvSearchResult(
            query = query,
            searches = attempts,
            best = best,
            candidates = ranked.candidates,
            rejected = ranked.rejected,
            matchedQuery = best?.let { matchedQuery ?: queryOf[it.bvid] },
            candidateCount = ranked.candidates.size + ranked.rejected.size,
            passedCount = ranked.candidates.size,
            rejectSummary = BilibiliPvMatcher.rejectSummary(ranked.rejected),
        )
    }
}
