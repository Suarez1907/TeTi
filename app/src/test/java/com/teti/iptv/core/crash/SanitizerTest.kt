package com.teti.iptv.core.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException

class SanitizerTest {
    @Test
    fun `exception messages are dropped, classes and cause chain kept`() {
        val original = IllegalStateException("http://host:8080/live/user/secret/1.ts", IOException("password=hunter2"))
        val clean = SanitizedException.of(original)
        assertEquals("java.lang.IllegalStateException", clean.message)
        assertEquals("java.io.IOException", clean.cause?.message)
        assertEquals(original.stackTrace.toList(), clean.stackTrace.toList())
        var t: Throwable? = clean
        while (t != null) {
            assertFalse(t.message.orEmpty().contains("secret"))
            assertFalse(t.message.orEmpty().contains("hunter2"))
            t = t.cause
        }
    }

    @Test
    fun `self referencing cause does not loop`() {
        val e =
            object : RuntimeException("x") {
                override val cause: Throwable get() = this
            }
        SanitizedException.of(e)
    }

    @Test
    fun `scrubber removes urls and credentials`() {
        val s = LogScrubber.scrub("open http://a.b:80/get.php?username=u&password=p failed; token=abc")
        assertFalse(s.contains("a.b"))
        assertFalse(s.contains("abc"))
        assertEquals("open <url> failed; token=<redacted>", s)
    }
}
