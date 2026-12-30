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
        assertTrue(queries.any { it.contains("MyGO Ave Mujica") })
        assertFalse(queries.any { it.contains("!!!!!") || it.contains("//") })
    }

    @Test
    fun genericTvAnimeTitleProducesNoQueries() {
        val queries = BilibiliPvMatcher.searchQueries(AnimePvQuery(titleCn = "TVアニメ"))
        assertTrue(queries.isEmpty())
    }
}
