package com.scarletia.feiyuefanlu.ui.inline

import com.scarletia.feiyuefanlu.bilibilipv.AnimePvQuery
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliNameSearchTrailerSource
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvCandidate
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvFinder
import com.scarletia.feiyuefanlu.bilibilipv.BilibiliPvSearchResult
import com.scarletia.feiyuefanlu.domain.AnimeItem
import com.scarletia.feiyuefanlu.domain.TrailerFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InlineTrailerResolverTest {
    @Test
    fun legacyUnfilteredDonghuaPvSearchIsRemoved() {
        val roots = listOf(
            File("src/main/java/com/scarletia/feiyuefanlu/data/remote/ApiClients.kt"),
            File("app/src/main/java/com/scarletia/feiyuefanlu/data/remote/ApiClients.kt"),
        )
        val source = roots.first { it.exists() }.readText()
        assertFalse(source.contains("动画PV"))
        assertFalse(source.contains("extractFirstBvidFromSearch"))
        assertTrue(source.contains("BilibiliPvFinder"))
    }

    @Test
    fun playerFirstBvidEqualsHardGateSelectedBvidForThreeDeviceCases() = runBlocking {
        val cases = listOf(
            Case("bgm:705345", "恶女不才，请多关照 ～雏宫蝶鼠换身传～ 第2部分", "BV1jr1kz5EFn", "BV1V4CJzBEBr", "虽然我是不完美恶女 ～雏宫蝶鼠替换传～Part2正式PV"),
            Case("bgm:538296", "在意的人不是他", "BV1YQ2rzkE6r", "BV1E5nt6FEgZ", "【官方/海外情报】《在意的人不是他》第 1 弹 PV 公开"),
            Case("bgm:609634", "既然要画恋爱漫画", "BV1Ag26zQEgM", "BV1PfU7B2Ekb", "漫画《既然要画恋爱漫画》宣布改编为电视动画，并公开先导 PV"),
        )
        for (case in cases) {
            val item = AnimeItem(id = case.id, titleCn = case.title, titleJa = case.title)
            val resolver = InlineTrailerResolver(
                resolveDirect = { original ->
                    // 模拟旧链路：未过滤搜索把错误 BV 写进 trailer，且没有 episodeId。
                    original.copy(trailer = TrailerFactory.withBilibiliVideo(original.trailer, case.wrongBvid, null))
                },
                nameSearch = BilibiliNameSearchTrailerSource(BilibiliPvFinder()),
                searchOverride = { gatedResult(case) },
            )
            val queue = resolver.resolve(item, forceRefresh = true)
            val bilibili = queue.filter { it.kind != InlineSourceKind.YOUTUBE }
            assertEquals(case.selectedBvid, bilibili.first().videoKey)
            assertEquals(case.selectedBvid, resolver.lastSearchResult?.best?.bvid)
            assertFalse(bilibili.any { it.videoKey == case.wrongBvid })
            assertEquals(resolver.lastSearchResult?.passedCount, bilibili.size)
            assertTrue(bilibili.all { it.kind == InlineSourceKind.BILIBILI_NAME_SEARCH })
        }
    }

    @Test
    fun nativeBilibiliItemPlaysItsOwnBvid() = runBlocking {
        val item = AnimeItem(
            id = "bili:BV1Xd2Cz2Epq",
            titleCn = "金牌得主",
            trailer = TrailerFactory.withBilibiliVideo(TrailerFactory.create(null, com.scarletia.feiyuefanlu.domain.TrailerSource.NONE, "金牌得主"), "BV1Xd2Cz2Epq", null),
        )
        val resolver = InlineTrailerResolver(
            resolveDirect = { it },
            nameSearch = BilibiliNameSearchTrailerSource(BilibiliPvFinder()),
            searchOverride = { error("native BV item must not name-search") },
        )
        val queue = resolver.resolve(item, forceRefresh = true)
        assertEquals("BV1Xd2Cz2Epq", queue.first().videoKey)
        assertEquals(InlineSourceKind.BILIBILI_DIRECT, queue.first().kind)
    }

    private data class Case(
        val id: String,
        val title: String,
        val wrongBvid: String,
        val selectedBvid: String,
        val selectedTitle: String,
    )

    private fun gatedResult(case: Case): BilibiliPvSearchResult {
        val best = BilibiliPvCandidate(
            bvid = case.selectedBvid,
            aid = 1L,
            title = case.selectedTitle,
            author = "官方",
            durationSeconds = 92,
            playCount = 9,
            picUrl = "",
            score = 88.0,
            embedUrl = "",
            matchReasons = listOf("hard-gate"),
        )
        return BilibiliPvSearchResult(
            query = AnimePvQuery(titleCn = case.title, animeId = case.id),
            searches = emptyList(),
            best = best,
            candidates = listOf(best),
            rejected = emptyList(),
            matchedQuery = case.title + " PV",
            candidateCount = 2,
            passedCount = 1,
            rejectSummary = "filtered_by_title=1",
        )
    }
}
