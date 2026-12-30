package com.scarletia.feiyuefanlu.usagelog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageLogFormatTest {
    @Test
    fun publicQueryParamsStayVisible() {
        val redacted = UsageLogFormat.redactUrl(
            "https://api.bgm.tv/v0/episodes?subject_id=705345&type=0&limit=100&offset=0&channel_id=UC123&token=abc",
        )
        assertTrue(redacted.contains("subject_id=705345"))
        assertTrue(redacted.contains("limit=100"))
        assertTrue(redacted.contains("offset=0"))
        assertTrue(redacted.contains("channel_id=UC123"))
        assertTrue(redacted.contains("type=0"))
        assertFalse(redacted.contains("token=abc"))
        assertTrue(redacted.contains("token=[REDACTED]"))
    }
}
