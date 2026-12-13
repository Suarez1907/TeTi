package com.teti.iptv.data.remote.parser

import android.util.Xml
import com.teti.iptv.data.local.entity.EpgProgramEntity
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.zip.GZIPInputStream

/**
 * XMLTV'yi akış halinde okur (gzip otomatik). Yalnızca [keepChannel] tarafından kabul edilen
 * kanalların, [windowStartMs]..[windowEndMs] aralığına değen programları döner: sağlayıcıların
 * çoğu binlerce kanallık dosya gönderir ama listede bunların küçük bir kısmı vardır.
 * Dış varlıklar (XXE) açılmaz: Android'in XmlPullParser'ı DOCTYPE varlıklarını çözmez.
 */
class StreamingXmltvParser {
    companion object {
        private const val BATCH_SIZE = 500
    }

    suspend fun parse(
        rawInputStream: InputStream,
        profileId: Long = 0L,
        keepChannel: (String) -> Boolean = { true },
        windowStartMs: Long = Long.MIN_VALUE,
        windowEndMs: Long = Long.MAX_VALUE,
        onBatchReady: suspend (List<EpgProgramEntity>) -> Unit,
    ) {
        val stream = checkGzip(rawInputStream)
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        val batch = ArrayList<EpgProgramEntity>(BATCH_SIZE)
        var eventType = parser.eventType
        var channel: String? = null
        var keep = false
        var start = 0L
        var end = 0L
        var title = ""
        var desc: String? = null

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG ->
                    when (parser.name) {
                        "programme" -> {
                            channel = parser.getAttributeValue(null, "channel")
                            start = XmltvTime.parse(parser.getAttributeValue(null, "start"))
                            end = XmltvTime.parse(parser.getAttributeValue(null, "stop"))
                            keep = !channel.isNullOrBlank() && keepChannel(channel) &&
                                end > windowStartMs && start < windowEndMs
                            title = ""
                            desc = null
                        }
                        // Gereksiz programların metnini okumaya bile gerek yok.
                        "title" -> if (keep && title.isEmpty()) title = parser.nextText().trim()
                        "desc" -> if (keep && desc == null) desc = parser.nextText().trim().ifBlank { null }
                    }
                XmlPullParser.END_TAG ->
                    if (parser.name == "programme" && keep && title.isNotBlank() && end > start) {
                        batch.add(
                            EpgProgramEntity(
                                profileId = profileId,
                                epgChannelId = channel!!,
                                title = title,
                                description = desc,
                                startTimeMs = start,
                                endTimeMs = end,
                            ),
                        )
                        if (batch.size >= BATCH_SIZE) {
                            onBatchReady(batch.toList())
                            batch.clear()
                        }
                    }
            }
            eventType = parser.next()
        }
        if (batch.isNotEmpty()) onBatchReady(batch)
    }

    private fun checkGzip(input: InputStream): InputStream {
        val pushback = PushbackInputStream(input, 2)
        val header = ByteArray(2)
        val read = pushback.read(header, 0, 2)
        if (read == 2) {
            pushback.unread(header, 0, 2)
            val magic = (header[0].toInt() and 0xff) or ((header[1].toInt() and 0xff) shl 8)
            if (magic == GZIPInputStream.GZIP_MAGIC) return GZIPInputStream(pushback, 64 * 1024)
        } else if (read > 0) {
            pushback.unread(header, 0, read)
        }
        return pushback
    }
}

/**
 * XMLTV zaman damgası: "yyyyMMddHHmmss +HHMM" (saniye ve dilim isteğe bağlı). Elle ayrıştırılır;
 * SimpleDateFormat senkronize ve yüz binlerce programda yavaştı. Hatalı değerde 0 döner.
 */
object XmltvTime {
    private val CUMULATIVE_DAYS = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)

    fun parse(value: String?): Long {
        if (value == null) return 0L
        val s = value.trim()
        if (s.length < 12) return 0L
        val year = digits(s, 0, 4)
        val month = digits(s, 4, 2)
        val day = digits(s, 6, 2)
        val hour = digits(s, 8, 2)
        val minute = digits(s, 10, 2)
        val second = if (s.length >= 14 && s[12].isDigit()) digits(s, 12, 2) else 0
        if (year < 0 || month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..60) return 0L

        var offsetMinutes = 0
        val signIndex = s.indexOfFirst { it == '+' || it == '-' }
        if (signIndex > 0 && signIndex + 5 <= s.length) {
            val hh = digits(s, signIndex + 1, 2)
            val mm = digits(s, signIndex + 3, 2)
            if (hh >= 0 && mm >= 0) {
                offsetMinutes = (hh * 60 + mm) * if (s[signIndex] == '-') -1 else 1
            }
        }
        val days = daysFromEpoch(year, month, day)
        val utcSeconds = days * 86_400L + hour * 3_600L + minute * 60L + second - offsetMinutes * 60L
        return utcSeconds * 1000L
    }

    private fun daysFromEpoch(
        year: Int,
        month: Int,
        day: Int,
    ): Long {
        val y = year.toLong()
        val leapDays = (y - 1) / 4 - (y - 1) / 100 + (y - 1) / 400 - (1969 / 4 - 1969 / 100 + 1969 / 400)
        var days = (y - 1970) * 365 + leapDays + CUMULATIVE_DAYS[month - 1] + (day - 1)
        val leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
        if (leap && month > 2) days += 1
        return days
    }

    private fun digits(
        s: String,
        from: Int,
        count: Int,
    ): Int {
        if (from + count > s.length) return -1
        var v = 0
        for (i in from until from + count) {
            val c = s[i]
            if (c !in '0'..'9') return -1
            v = v * 10 + (c - '0')
        }
        return v
    }
}
