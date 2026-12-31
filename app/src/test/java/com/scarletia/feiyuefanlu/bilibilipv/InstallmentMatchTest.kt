package com.scarletia.feiyuefanlu.bilibilipv

import org.junit.Assert.*
import org.junit.Test

class InstallmentMatchTest {
    private val matcher = BilibiliPvMatcher
    private val title = "恶女不才，请多关照 ～雏宫蝶鼠换身传～"
    private val sequel = AnimePvQuery("$title 第2部分", animeId = "bgm:705345")
    private fun video(id: String, title: String) = BilibiliSearchVideo(
        id, null, title, "官方", null, 81, 10000L, "", null,
    )

    @Test fun incorrectPvFromDeviceCannotWinOrBecomeFallback() {
        val wrong = video("BV17QwyzVE68", "【7月/石见舞菜香】恶女不才，请多关照 ~雏宫蝶鼠换身传~ 正式PV1【糖心蛋字幕组】")
        val explicit = video("test-positive", "$title Part2 正式PV")
        val ranked = matcher.rank(listOf(wrong, explicit), sequel)
        assertEquals(listOf(explicit.bvid), ranked.candidates.map { it.bvid })
        assertNull(matcher.pickBest(matcher.rank(listOf(wrong), sequel).candidates))
        assertTrue(matcher.searchQueries(sequel).first().contains("Part2"))
    }

    @Test fun trailerNumberDoesNotImplyPartOrSeason() {
        for (suffix in listOf("PV2", "第2弹 PV", "第二季 PV", "Part 1 PV")) {
            assertFalse(matcher.matchesInstallment(sequel, "$title $suffix"))
        }
        for (suffix in listOf("第２部分", "第二部分", "Part 2", "第2クール")) {
            assertTrue(matcher.matchesInstallment(sequel, "$title $suffix PV"))
        }
        val secondSeason = AnimePvQuery("世界顶尖的暗杀者转生为异世界贵族 第二季")
        assertFalse(matcher.matchesInstallment(secondSeason, "世界顶尖的暗杀者转生为异世界贵族 先导PV"))
        assertTrue(matcher.matchesInstallment(secondSeason, "世界顶尖的暗杀者转生为异世界贵族 第二季 PV"))
        assertFalse(matcher.matchesInstallment(AnimePvQuery(title), "$title Part2 PV"))
    }
}
