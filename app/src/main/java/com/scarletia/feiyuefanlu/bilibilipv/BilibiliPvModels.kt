package com.scarletia.feiyuefanlu.bilibilipv

/**
 * 一部动画的检索输入。字段与 APK 内 assets/fallback/season_*.json 的 items[] 对齐：
 * titleCn / titleJa / aliases / premiereDate。
 */
data class AnimePvQuery(
    val titleCn: String,
    val titleJa: String? = null,
    val aliases: List<String> = emptyList(),
    /** ISO 日期 yyyy-MM-dd，可选；目前仅用于调试展示。 */
    val premiereDate: String? = null,
    /** 稳定 id（如 "bgm:554779"），可选，用于缓存键。 */
    val animeId: String? = null,
) {
    fun cacheKey(): String = "pv-gate-v2:" + (animeId ?: listOf(titleCn, titleJa.orEmpty()).joinToString("|"))
}

/** B 站搜索接口返回的一条视频（标题已清洗）。 */
data class BilibiliSearchVideo(
    val bvid: String,
    val aid: Long?,
    val title: String,
    val author: String,
    val mid: Long?,
    val durationSeconds: Int,
    val playCount: Long,
    val picUrl: String,
    val pubdate: Long?,
    val description: String = "",
    val tag: String = "",
)

/** 打分后的 PV 候选。score 为 null 表示被过滤。 */
data class BilibiliPvCandidate(
    val bvid: String,
    val aid: Long?,
    val title: String,
    val author: String,
    val durationSeconds: Int,
    val playCount: Long,
    val picUrl: String,
    val score: Double?,
    val embedUrl: String,
    val matchReasons: List<String>,
) {
    val watchUrl: String get() = "https://www.bilibili.com/video/$bvid"
    val appUrl: String get() = "bilibili://video/$bvid"
}

/** 一次按名搜索 PV 的完整结果。 */
data class BilibiliPvSearchResult(
    val query: AnimePvQuery,
    /** 实际发出的搜索词及所用接口。 */
    val searches: List<SearchAttempt>,
    /** 最佳匹配；没有达到阈值的候选时为 null。 */
    val best: BilibiliPvCandidate?,
    /** 通过过滤的候选，按得分降序。 */
    val candidates: List<BilibiliPvCandidate>,
    /** 被过滤掉的结果（含过滤原因），便于调试。 */
    val rejected: List<BilibiliPvCandidate>,
    val fromCache: Boolean = false,
    val matchedQuery: String? = null,
    val candidateCount: Int = 0,
    val passedCount: Int = 0,
    val rejectSummary: String = "",
) {
    val found: Boolean get() = best != null
}

data class SearchAttempt(
    val keyword: String,
    val order: String,
    val endpoint: String,
    val resultCount: Int,
    val error: String? = null,
)

/** 搜索失败（网络错误或风控）。 */
class BilibiliSearchException(
    message: String,
    val riskControlled: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

object BilibiliPvUrls {
    /**
     * 外链播放器。实测在移动 UA 下会跳转到
     * https://www.bilibili.com/blackboard/webplayer/mbplayer.html（与主工程现有内嵌播放器相同的页面）。
     */
    fun embed(bvid: String, autoplay: Boolean = false, danmaku: Boolean = false): String =
        "https://player.bilibili.com/player.html?bvid=$bvid&page=1&isOutside=true&high_quality=1" +
            "&danmaku=${if (danmaku) 1 else 0}&autoplay=${if (autoplay) 1 else 0}"

    /** 直接使用主工程现有的 mbplayer 页面。 */
    fun mbPlayer(bvid: String, autoplay: Boolean = false, danmaku: Boolean = false): String =
        "https://www.bilibili.com/blackboard/webplayer/mbplayer.html?bvid=$bvid&page=1&high_quality=1" +
            "&danmaku=${if (danmaku) 1 else 0}&autoplay=${if (autoplay) 1 else 0}&as_wide=1"
}
