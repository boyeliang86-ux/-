package com.scarletia.feiyuefanlu.bilibilipv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliPvQueryCleanTest {
    @Test
    fun searchQueriesCleanMyGoPunctuationAndAddFallback() {
        val queries = BilibiliPvMatcher.searchQueries(
            AnimePvQuery(titleCn = "BanG Dream! MyGO!!!!! // Ave Mujica"),
        )
        assertTrue(queries.any { it.contains("BanG Dream MyGO Ave Mujica") && it.contains("PV") })
        assertFalse(queries.any { it.contains("!!!!!") || it.contains("//") })
        assertTrue(queries.size <= 3)
    }

    @Test
    fun genericTvAnimeTitleProducesNoQueries() {
        val queries = BilibiliPvMatcher.searchQueries(AnimePvQuery(titleCn = "TVアニメ"))
        assertTrue(queries.isEmpty())
    }
}
