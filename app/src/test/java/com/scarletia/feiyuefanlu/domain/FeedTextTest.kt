package com.scarletia.feiyuefanlu.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedTextTest {
    @Test
    fun extractTweetTitleSkipsDecorativeSlashLine() {
        val text = """
            ／
            TVアニメ『サンプル作品』
            2027年1月放送開始
        """.trimIndent()
        assertEquals("TVアニメ『サンプル作品』", FeedText.extractTweetTitle(text))
    }

    @Test
    fun extractTweetTitleSkipsBracketAndPunctuationLines() {
        val text = """
            【】
            ＼
            ……
            正式PV公開
        """.trimIndent()
        assertEquals("正式PV公開", FeedText.extractTweetTitle(text))
    }

    @Test
    fun shortDecorativeTitleIsNotSearchable() {
        assertFalse(FeedText.isSearchableAnimeTitle("／"))
        assertFalse(FeedText.isSearchableAnimeTitle("【】"))
        assertFalse(FeedText.isSearchableAnimeTitle("A"))
        assertTrue(FeedText.isSearchableAnimeTitle("学生会也有洞！"))
        assertFalse(FeedText.isSearchableAnimeTitle("TVアニメ"))
    }

    @Test
    fun cleanSearchTitleStripsRepeatedPunctuation() {
        assertEquals(
            "BanG Dream MyGO Ave Mujica",
            FeedText.cleanSearchTitle("BanG Dream! MyGO!!!!! // Ave Mujica"),
        )
    }

    @Test
    fun extractTweetTitleSkipsGenericTvAnimeLine() {
        val text = """
            TVアニメ
            『薬屋のひとりごと』
            第2期PV公開
        """.trimIndent()
        assertEquals("『薬屋のひとりごと』", FeedText.extractTweetTitle(text))
    }
}
