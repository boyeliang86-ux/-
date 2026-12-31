package com.scarletia.feiyuefanlu.bilibilipv

import com.scarletia.feiyuefanlu.domain.FeedText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliPvHardGateTest {
    private fun video(
        bvid: String,
        title: String,
        duration: Int,
        author: String = "test",
    ) = BilibiliSearchVideo(
        bvid = bvid,
        aid = 1L,
        title = title,
        author = author,
        mid = 1L,
        durationSeconds = duration,
        playCount = 1000,
        picUrl = "",
        pubdate = null,
    )

    @Test
    fun rejectWrongAnimeXiaohuaxianForZaiyi() {
        val query = AnimePvQuery(
            titleCn = "在意的人不是他",
            titleJa = "気になってる人が男じゃなかった",
        )
        val ranked = BilibiliPvMatcher.rank(
            listOf(video("BV1YQ2rzkE6r", "《小花仙》全新动画剧集制作决定PV", 151, "淘米梦想学院")),
            query,
        )
        assertTrue(ranked.candidates.isEmpty())
        assertNull(BilibiliPvMatcher.pickBest(ranked.candidates))
        assertTrue(ranked.rejected.single().matchReasons.any { it.contains("标题未命中") })
    }

    @Test
    fun rejectThirteenHourCompilationForENu() {
        val query = AnimePvQuery(titleCn = "恶女不才，请多关照 ～雏宫蝶鼠换身传～ 第2部分")
        val ranked = BilibiliPvMatcher.rank(
            listOf(video("BV1jr1kz5EFn", "4K简中【恶女不才 请多关照 雏宫蝶鼠换身传】全11话（无删减）", 47261)),
            query,
        )
        assertTrue(ranked.candidates.isEmpty())
        assertNull(BilibiliPvMatcher.pickBest(ranked.candidates))
    }

    @Test
    fun rejectHiResLyricThemeSongForKusuriya() {
        val query = AnimePvQuery(titleCn = "アニメ『#薬屋のひとりごと』", titleJa = "薬屋のひとりごと")
        val ranked = BilibiliPvMatcher.rank(
            listOf(
                video(
                    "BV1n3C9z2EoA",
                    "【Hi-Res·中日歌词】米津玄師《春が灯り - When Spring Glows》|药屋少女的呢喃剧场版主题曲",
                    205,
                    "狡兔音乐",
                ),
            ),
            query,
        )
        assertTrue(ranked.candidates.isEmpty())
        assertNull(BilibiliPvMatcher.pickBest(ranked.candidates))

        val chinese = BilibiliPvMatcher.rank(
            listOf(
                video(
                    "BV1n3C9z2EoA",
                    "【Hi-Res·中日歌词】米津玄師《春が灯り - When Spring Glows》|药屋少女的呢喃剧场版主题曲",
                    205,
                    "狡兔音乐",
                ),
            ),
            AnimePvQuery(titleCn = "药屋少女的呢喃"),
        )
        assertTrue(chinese.candidates.isEmpty())
        assertNull(BilibiliPvMatcher.pickBest(chinese.candidates))
    }

    @Test
    fun youtubeUrlIsNotASearchTitle() {
        val url = "https://www.youtube.com/watch?v=u6Yv_lqIdn8"
        assertTrue(FeedText.isUrlLike(url))
        assertFalse(FeedText.isSearchableAnimeTitle(url))
        assertTrue(BilibiliPvMatcher.searchQueries(AnimePvQuery(titleCn = url)).isEmpty())
    }

    @Test
    fun officialPvPassesHardGates() {
        val query = AnimePvQuery(titleCn = "在意的人不是他", titleJa = "気になってる人が男じゃなかった")
        val ranked = BilibiliPvMatcher.rank(
            listOf(video("BV1E5nt6FEgZ", "【官方/海外情报】《在意的人不是他》第 1 弹 PV 公开", 61, "Aniplex_Official")),
            query,
        )
        val best = BilibiliPvMatcher.pickBest(ranked.candidates)
        assertEquals("BV1E5nt6FEgZ", best?.bvid)
    }

    @Test
    fun noQualifiedCandidateReturnsEmpty() {
        val query = AnimePvQuery(titleCn = "在意的人不是他")
        val ranked = BilibiliPvMatcher.rank(
            listOf(
                video("BV1YQ2rzkE6r", "《小花仙》全新动画剧集制作决定PV", 151),
                video("BV1jr1kz5EFn", "4K简中【恶女不才 请多关照 雏宫蝶鼠换身传】全11话（无删减）", 47261),
            ),
            query,
        )
        assertTrue(ranked.candidates.isEmpty())
        assertNull(BilibiliPvMatcher.pickBest(ranked.candidates))
        assertTrue(BilibiliPvMatcher.rejectSummary(ranked.rejected).contains("filtered_by_title="))
    }
}
