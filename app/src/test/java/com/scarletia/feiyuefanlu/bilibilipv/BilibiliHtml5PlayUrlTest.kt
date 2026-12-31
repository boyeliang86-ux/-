package com.scarletia.feiyuefanlu.bilibilipv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliHtml5PlayUrlTest {
    @Test
    fun parseViewCidAndHtml5Mp4Url() {
        val view = """{"code":0,"data":{"bvid":"BV1GysJ63Eed","cid":43622861304,"pages":[{"cid":43622861304}]}}"""
        assertEquals(43622861304L, BilibiliHtml5PlayUrl.parseViewCid(view))

        val play = """
            {"code":0,"message":"OK","data":{"quality":64,"format":"mp4720","durl":[
              {"url":"https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/demo.mp4?e=1","backup_url":["https://backup.example/demo.mp4"]}
            ]}}
        """.trimIndent()
        val url = BilibiliHtml5PlayUrl.parseMp4Url(play)
        assertTrue(url!!.startsWith("https://"))
        assertTrue(url.contains(".mp4"))
    }

    @Test
    fun parsePlayUrlRejectsErrorPayload() {
        assertNull(BilibiliHtml5PlayUrl.parseMp4Url("""{"code":-404,"message":"啥都木有"}"""))
        assertNull(BilibiliHtml5PlayUrl.parseViewCid("""{"code":-412,"message":"request was banned"}"""))
    }
}
