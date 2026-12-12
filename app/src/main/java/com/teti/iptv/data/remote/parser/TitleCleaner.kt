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
        //    (loop so stacked prefixes such as "[TR] [HD] " are all removed)
        while (text.isNotBlank()) {
            val stripped = text.replace(PREFIX_REGEX, "")
            if (stripped == text) break
            text = stripped
        }

        // 2. Remove quality and codec tags BEFORE locating the year.
        //    Removing tags shortens the text, so a year range computed
        //    before this step would point at the wrong characters.
        text = text.replace(QUALITY_TAGS_REGEX, " ")

        // 3. Extract the year from the current (already shortened) text,
        //    so yearMatch.range is valid for this exact string.
        val yearMatch = YEAR_REGEX.find(text)
        val year = yearMatch?.groupValues?.getOrNull(1)?.toIntOrNull()

        // 4. Remove the year using the up-to-date range (guarded).
        if (yearMatch != null &&
            yearMatch.range.first >= 0 &&
            yearMatch.range.last < text.length
        ) {
            text = text.removeRange(yearMatch.range)
        }

        // 5. Clean punctuation and excess spaces, including any
        //    trailing separators left behind by the removals above.
        text = text.replace(CLEANUP_CHARS_REGEX, " ")
        text = text.replace(MULTI_SPACE_REGEX, " ").trim()
        text = text.trimEnd(' ', '-', '–', '—', ':', '|').trim()
        text = text.replace(MULTI_SPACE_REGEX, " ").trim()

        return CleanedTitle(
            title = text,
            year = year,
        )
    }
}
