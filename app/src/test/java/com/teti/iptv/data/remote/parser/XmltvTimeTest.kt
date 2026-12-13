package com.teti.iptv.data.remote.parser

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class XmltvTimeTest {
    private val reference = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)

    @Test
    fun matchesSimpleDateFormatAcrossOffsetsAndLeapYears() {
        listOf(
            "20261213203000 +0300",
            "20240229235959 +0000",
            "20250101000000 -0500",
            "19991231120000 +0530",
            "21000301000000 +0100",
        ).forEach { value ->
            assertEquals(value, reference.parse(value)!!.time, XmltvTime.parse(value))
        }
    }

    @Test
    fun missingOffsetMeansUtcAndBadInputIsZero() {
        assertEquals(reference.parse("20261213203000 +0000")!!.time, XmltvTime.parse("20261213203000"))
        assertEquals(0L, XmltvTime.parse("garbage"))
        assertEquals(0L, XmltvTime.parse(null))
    }
}
