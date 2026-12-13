package com.teti.iptv.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class StreamUrlResolverTest {
    private val creds = StreamUrlResolver.Credentials("http://host:8080/", "us er", "p@ss")

    @Test
    fun tokensCarryNoCredentialsAndResolveAtPlayTime() {
        val token = StreamUrlResolver.xtreamToken("live", "123.ts")
        assertFalse(token.contains("us er") || token.contains("p@ss"))
        assertEquals("http://host:8080/live/us%20er/p%40ss/123.ts", StreamUrlResolver.resolve(token, creds))
    }

    @Test
    fun plainM3uUrlsPassThrough() {
        val url = "http://cdn/x/index.m3u8"
        assertTrue(!StreamUrlResolver.isToken(url))
        assertEquals(url, StreamUrlResolver.resolve(url, creds))
    }

    @Test
    fun xtreamCatchupFormat() {
        val utc = TimeZone.getTimeZone("UTC")
        val start = 1_767_225_600_000L // 2026-01-01 00:00 UTC
        assertEquals(
            "http://host:8080/timeshift/us%20er/p%40ss/90/2026-01-01:00-00/55.ts",
            StreamUrlResolver.xtreamCatchup(creds, "55", start, start + 90 * 60_000L, utc),
        )
    }

    @Test
    fun m3uCatchupVariants() {
        val start = 1_767_225_600_000L
        val end = start + 3_600_000L
        val now = end + 60_000L
        assertEquals(
            "http://a/b.m3u8?utc=1767225600&lutc=1767229260",
            StreamUrlResolver.m3uCatchup("http://a/b.m3u8", "shift", null, start, end, now),
        )
        assertEquals(
            "http://a/b.ts?start=1767225600&dur=3600",
            StreamUrlResolver.m3uCatchup("http://a/b.ts", "append", "?start={utc}&dur={duration}", start, end, now),
        )
        assertEquals(
            "http://arc/2026/01/01/00.ts",
            StreamUrlResolver.m3uCatchup("http://a/b.ts", "default", "http://arc/\${Y}/{m}/{d}/{H}.ts", start, end, now),
        )
        assertEquals(
            "http://fs/ch1/index-1767225600-3600.m3u8",
            StreamUrlResolver.m3uCatchup("http://fs/ch1/index.m3u8", "flussonic", null, start, end, now),
        )
    }
}
