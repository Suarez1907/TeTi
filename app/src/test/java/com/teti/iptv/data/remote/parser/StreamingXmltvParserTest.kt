package com.teti.iptv.data.remote.parser

import com.teti.iptv.data.local.entity.EpgProgramEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParserException
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamingXmltvParserTest {
    private val parser = StreamingXmltvParser()

    /** InputStream that never returns more than [chunkSize] bytes per read. */
    private class ChunkedInputStream(
        private val bytes: ByteArray,
        private val chunkSize: Int,
    ) : InputStream() {
        private var pos = 0

        override fun read(): Int = if (pos < bytes.size) bytes[pos++].toInt() and 0xFF else -1

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            if (pos >= bytes.size) return -1
            val n = minOf(len, chunkSize, bytes.size - pos)
            System.arraycopy(bytes, pos, b, off, n)
            pos += n
            return n
        }
    }

    private fun streamOf(
        xml: String,
        chunkSize: Int? = null,
    ): InputStream {
        val bytes = xml.toByteArray(Charsets.UTF_8)
        return if (chunkSize == null) {
            java.io.ByteArrayInputStream(bytes)
        } else {
            ChunkedInputStream(bytes, chunkSize)
        }
    }

    private fun expectedTime(value: String): Long = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).parse(value)!!.time

    private val normalXml =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <channel id="ch1"><display-name>Channel One</display-name></channel>
          <programme channel="ch1" start="20240101120000 +0300" stop="20240101130000 +0300">
            <title>Morning News</title>
            <desc>Daily bulletin</desc>
          </programme>
          <programme channel="ch1" start="20240101130000 +0300" stop="20240101140000 +0300">
            <title>Cartoon</title>
          </programme>
        </tv>
        """.trimIndent()

    @Test
    fun `normal input parses multiple programmes in order with mapped fields`() =
        runTest {
            val programmes = mutableListOf<EpgProgramEntity>()
            parser.parse(streamOf(normalXml)) { programmes.addAll(it) }

            assertEquals(2, programmes.size)

            val first = programmes[0]
            assertEquals("ch1", first.epgChannelId)
            assertEquals("Morning News", first.title)
            assertEquals("Daily bulletin", first.description)
            assertEquals(expectedTime("20240101120000 +0300"), first.startTimeMs)
            assertEquals(expectedTime("20240101130000 +0300"), first.endTimeMs)

            val second = programmes[1]
            assertEquals("ch1", second.epgChannelId)
            assertEquals("Cartoon", second.title)
            assertNull(second.description)
            assertEquals(expectedTime("20240101130000 +0300"), second.startTimeMs)
            assertEquals(expectedTime("20240101140000 +0300"), second.endTimeMs)
        }

    @Test
    fun `empty input produces no programmes and does not hang`() =
        runTest {
            val programmes = mutableListOf<EpgProgramEntity>()
            var batches = 0
            parser.parse(streamOf("")) {
                batches++
                programmes.addAll(it)
            }
            assertEquals(0, batches)
            assertTrue(programmes.isEmpty())
        }

    @Test
    fun `xml without programmes produces no programmes`() =
        runTest {
            val programmes = mutableListOf<EpgProgramEntity>()
            parser.parse(streamOf("<tv><channel id=\"ch1\"/></tv>")) { programmes.addAll(it) }
            assertTrue(programmes.isEmpty())
        }

    @Test
    fun `truncated xml throws XmlPullParserException and emits nothing`() =
        runTest {
            val truncated =
                "<tv><programme channel=\"ch1\" start=\"20240101120000 +0300\">" +
                    "<title>Unfinished"
            val programmes = mutableListOf<EpgProgramEntity>()
            try {
                parser.parse(streamOf(truncated)) { programmes.addAll(it) }
                fail("Expected XmlPullParserException for truncated XML")
            } catch (expected: XmlPullParserException) {
                // expected contract: malformed XML surfaces as XmlPullParserException
            }
            assertTrue(programmes.isEmpty())
        }

    @Test
    fun `malformed xml throws XmlPullParserException`() =
        runTest {
            val malformed = "<tv><programme channel=>broken</programme></tv>"
            try {
                parser.parse(streamOf(malformed)) { }
                fail("Expected XmlPullParserException for malformed XML")
            } catch (expected: XmlPullParserException) {
                // expected contract
            }
        }

    @Test
    fun `programmes missing channel or title are skipped while valid ones are kept`() =
        runTest {
            val xml =
                """
                <tv>
                  <programme start="20240101120000 +0300" stop="20240101130000 +0300">
                    <title>No channel</title>
                  </programme>
                  <programme channel="ch1" start="20240101120000 +0300" stop="20240101130000 +0300">
                    <desc>No title</desc>
                  </programme>
                  <programme channel="ch1" start="20240101120000 +0300" stop="20240101130000 +0300">
                    <title>Valid One</title>
                  </programme>
                  <programme channel="  " start="20240101120000 +0300" stop="20240101130000 +0300">
                    <title>Blank channel</title>
                  </programme>
                  <programme channel="ch2">
                    <title>Valid Two Without Times</title>
                    <desc></desc>
                  </programme>
                </tv>
                """.trimIndent()

            val programmes = mutableListOf<EpgProgramEntity>()
            parser.parse(streamOf(xml)) { programmes.addAll(it) }

            assertEquals(2, programmes.size)
            assertEquals("Valid One", programmes[0].title)
            assertEquals("ch1", programmes[0].epgChannelId)

            // Missing start/stop default to 0, empty desc defaults to null.
            assertEquals("Valid Two Without Times", programmes[1].title)
            assertEquals("ch2", programmes[1].epgChannelId)
            assertEquals(0L, programmes[1].startTimeMs)
            assertEquals(0L, programmes[1].endTimeMs)
            assertNull(programmes[1].description)
        }

    @Test
    fun `turkish characters in channel title and description are preserved`() =
        runTest {
            val xml =
                """
                <tv>
                  <programme channel="kanal-çğıöşü" start="20240101120000 +0300" stop="20240101130000 +0300">
                    <title>ÇĞİÖŞÜ çğıöşü Programı</title>
                    <desc>Şekerli çay içen öğrenci, öğle yemeğinde ızgara yedi.</desc>
                  </programme>
                </tv>
                """.trimIndent()

            val programmes = mutableListOf<EpgProgramEntity>()
            parser.parse(streamOf(xml)) { programmes.addAll(it) }

            val programme = programmes.single()
            assertEquals("kanal-çğıöşü", programme.epgChannelId)
            assertEquals("ÇĞİÖŞÜ çğıöşü Programı", programme.title)
            assertEquals("Şekerli çay içen öğrenci, öğle yemeğinde ızgara yedi.", programme.description)
        }

    @Test
    fun `chunked stream with tiny chunks yields identical programmes`() =
        runTest {
            val xml =
                """
                <tv>
                  <programme channel="ch1" start="20240101120000 +0300" stop="20240101130000 +0300">
                    <title>ÇĞİÖŞÜ çğıöşü</title>
                    <desc>Türkçe açıklama</desc>
                  </programme>
                  <programme channel="ch2" start="20240101130000 +0300" stop="20240101140000 +0300">
                    <title>İkinci Program</title>
                  </programme>
                </tv>
                """.trimIndent()

            for (chunkSize in listOf(1, 2, 3, 7)) {
                val programmes = mutableListOf<EpgProgramEntity>()
                parser.parse(streamOf(xml, chunkSize)) { programmes.addAll(it) }

                assertEquals("chunkSize=$chunkSize", 2, programmes.size)
                assertEquals("chunkSize=$chunkSize", "ÇĞİÖŞÜ çğıöşü", programmes[0].title)
                assertEquals("chunkSize=$chunkSize", "Türkçe açıklama", programmes[0].description)
                assertEquals("chunkSize=$chunkSize", "İkinci Program", programmes[1].title)
                assertEquals("chunkSize=$chunkSize", "ch2", programmes[1].epgChannelId)
            }
        }

    @Test
    fun `gzipped xmltv input is decompressed and parsed`() =
        runTest {
            val compressed = ByteArrayOutputStream()
            GZIPOutputStream(compressed).use { it.write(normalXml.toByteArray(Charsets.UTF_8)) }

            val programmes = mutableListOf<EpgProgramEntity>()
            parser.parse(java.io.ByteArrayInputStream(compressed.toByteArray())) {
                programmes.addAll(it)
            }

            assertEquals(2, programmes.size)
            assertEquals("Morning News", programmes[0].title)
            assertEquals("Cartoon", programmes[1].title)
        }

    @Test
    fun `more than batch size programmes are emitted in multiple batches without loss`() =
        runTest {
            val xml =
                buildString {
                    append("<tv>")
                    for (i in 0 until 501) {
                        append(
                            "<programme channel=\"ch$i\" " +
                                "start=\"20240101120000 +0300\" stop=\"20240101130000 +0300\">" +
                                "<title>Program $i</title></programme>",
                        )
                    }
                    append("</tv>")
                }

            val batchSizes = mutableListOf<Int>()
            val programmes = mutableListOf<EpgProgramEntity>()
            parser.parse(streamOf(xml)) {
                batchSizes.add(it.size)
                programmes.addAll(it)
            }

            assertEquals(listOf(500, 1), batchSizes)
            assertEquals(501, programmes.size)
            assertEquals(501, programmes.map { it.epgChannelId }.distinct().size)
            assertEquals("Program 0", programmes.first().title)
            assertEquals("Program 500", programmes.last().title)
        }
}
