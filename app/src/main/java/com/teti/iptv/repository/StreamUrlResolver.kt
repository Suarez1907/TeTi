package com.teti.iptv.repository

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Veritabanında şifresiz saklanan akış belirteçlerini oynatma anında tam adrese çevirir.
 * Xtream: "xt:live/123.ts" → "{sunucu}/live/{kullanıcı}/{şifre}/123.ts".
 * M3U adresleri sağlayıcının verdiği gibi saklanır (içine gömülü bilgi bizim elimizde değildir).
 */
object StreamUrlResolver {
    private const val PREFIX = "xt:"

    data class Credentials(
        val serverUrl: String,
        val username: String?,
        val password: String?,
    )

    fun xtreamToken(
        kind: String,
        file: String,
    ): String = "$PREFIX$kind/$file"

    fun isToken(stored: String): Boolean = stored.startsWith(PREFIX)

    fun resolve(
        stored: String,
        credentials: Credentials,
    ): String {
        if (!isToken(stored)) return stored
        val rest = stored.removePrefix(PREFIX)
        val kind = rest.substringBefore('/')
        val file = rest.substringAfter('/')
        return "${base(credentials)}/$kind/${enc(credentials.username)}/${enc(credentials.password)}/$file"
    }

    fun xtreamEpisode(
        credentials: Credentials,
        episodeId: String,
        extension: String,
    ): String {
        val ext = extension.trim().removePrefix(".").ifBlank { "mp4" }
        return "${base(credentials)}/series/${enc(credentials.username)}/${enc(credentials.password)}/$episodeId.$ext"
    }

    /** Xtream arşiv: {sunucu}/timeshift/{u}/{p}/{süre-dk}/{yyyy-MM-dd:HH-mm}/{akış}.ts */
    fun xtreamCatchup(
        credentials: Credentials,
        rawStreamId: String,
        startMs: Long,
        endMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val minutes = ((endMs - startMs) / 60_000L).coerceAtLeast(1L)
        val start = format("yyyy-MM-dd:HH-mm", startMs, timeZone)
        return "${base(credentials)}/timeshift/${enc(credentials.username)}/${enc(credentials.password)}/$minutes/$start/$rawStreamId.ts"
    }

    /**
     * M3U catchup (tvg-catchup / catchup="..."): default, append, shift/timeshift, flussonic/fs.
     * Şablon yer tutucuları: {utc} {start} {utcend} {end} {lutc} {now} {duration} {offset}
     * ve {Y} {m} {d} {H} {M} {S} (başlangıç, UTC). ${...} yazımı da desteklenir.
     */
    fun m3uCatchup(
        liveUrl: String,
        type: String?,
        source: String?,
        startMs: Long,
        endMs: Long,
        nowMs: Long,
    ): String? {
        val start = startMs / 1000
        val end = endMs / 1000
        val now = nowMs / 1000
        fun fill(template: String): String {
            var t = template.replace("\${", "{")
            val utc = TimeZone.getTimeZone("UTC")
            val values =
                mapOf(
                    "{utc}" to "$start",
                    "{start}" to "$start",
                    "{timestamp}" to "$start",
                    "{utcend}" to "$end",
                    "{end}" to "$end",
                    "{lutc}" to "$now",
                    "{now}" to "$now",
                    "{duration}" to "${end - start}",
                    "{offset}" to "${now - start}",
                    "{Y}" to format("yyyy", startMs, utc),
                    "{m}" to format("MM", startMs, utc),
                    "{d}" to format("dd", startMs, utc),
                    "{H}" to format("HH", startMs, utc),
                    "{M}" to format("mm", startMs, utc),
                    "{S}" to format("ss", startMs, utc),
                )
            values.forEach { (k, v) -> t = t.replace(k, v) }
            return t
        }
        return when (type?.lowercase(Locale.ROOT)) {
            "default" -> source?.takeIf { it.isNotBlank() }?.let(::fill)
            "append" -> source?.takeIf { it.isNotBlank() }?.let { liveUrl + fill(it) }
            "shift", "timeshift" -> liveUrl + (if ('?' in liveUrl) "&" else "?") + "utc=$start&lutc=$now"
            "flussonic", "flussonic-hls", "fs" -> {
                val base = liveUrl.substringBeforeLast('/')
                val last = liveUrl.substringAfterLast('/').substringBefore('?')
                if (last.endsWith(".m3u8")) "$base/index-$start-${end - start}.m3u8" else "$base/timeshift_abs-$start.ts"
            }
            else -> source?.takeIf { it.isNotBlank() }?.let(::fill)
        }
    }

    private fun base(credentials: Credentials): String = credentials.serverUrl.trim().trimEnd('/')

    private fun enc(value: String?): String = URLEncoder.encode(value.orEmpty(), "UTF-8").replace("+", "%20")

    private fun format(
        pattern: String,
        ms: Long,
        zone: TimeZone,
    ): String = SimpleDateFormat(pattern, Locale.US).apply { timeZone = zone }.format(Date(ms))
}
