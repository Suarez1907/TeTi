package com.teti.iptv.data.remote.parser

data class CleanedTitle(
    val title: String,
    val year: Int?,
)

object TitleCleaner {
    private val PREFIX_REGEX = """^(\[[^\]]*\]|\([^)]*\)|[A-Z]{2,4}\s*[:|\-–—])\s*""".toRegex(RegexOption.IGNORE_CASE)
    private val YEAR_REGEX = """[\(\[\s]((?:19|20)\d{2})[\)\]\s]?""".toRegex()
    private val QUALITY_TAGS_REGEX =
        """\b(4K|UHD|FHD|HD|SD|1080p|720p|2160p|HEVC|H\.?265|H\.?264|x264|x265|HDR10?\+?|DV|WEB-?DL|BluRay|DUBLAJ|ALTYAZI|DUAL|MULTI|TR|EN|VIP|RAW)\b"""
            .toRegex(
                RegexOption.IGNORE_CASE,
            )
    private val CLEANUP_CHARS_REGEX = """[\[\]\(\)\{\}\|]""".toRegex()
    private val MULTI_SPACE_REGEX = """\s+""".toRegex()

    fun clean(rawTitle: String): CleanedTitle {
        var text = rawTitle.trim()

        // 1. Strip country/group prefixes like "[TR] ", "(TR) ", "TR - "
        // Loop so stacked prefixes ("[TR] [HD] ...") are all removed.
        while (true) {
            val stripped = text.replace(PREFIX_REGEX, "")
            if (stripped == text) break
            text = stripped
            if (text.isBlank()) break
        }

        // 2. Remove quality and codec tags BEFORE locating the year.
        // Removing tags shortens the text, so a year range computed before
        // this step would point at the wrong characters afterwards.
        text = text.replace(QUALITY_TAGS_REGEX, " ")

        // 3. Extract year from the current (already shortened) text and
        // remove exactly that range from it.
        val yearMatch = YEAR_REGEX.find(text)
        val year = yearMatch?.groupValues?.get(1)?.toIntOrNull()
        if (yearMatch != null && yearMatch.range.first >= 0 && yearMatch.range.last < text.length) {
            text = text.removeRange(yearMatch.range)
        }

        // 4. Clean punctuation and excess spaces
        text = text.replace(CLEANUP_CHARS_REGEX, " ")
        text = text.replace(MULTI_SPACE_REGEX, " ").trim()

        // A title consisting only of prefixes/tags legitimately cleans to
        // an empty title (with no year); do not fall back to the raw input
        // and never throw on the empty result.
        return CleanedTitle(
            title = text,
            year = year,
        )
    }
}
