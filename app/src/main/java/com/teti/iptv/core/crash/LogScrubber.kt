package com.teti.iptv.core.crash

/** Serbest metindeki URL'leri ve kimlik bilgisine benzeyen parçaları siler. */
object LogScrubber {
    private val url = Regex("""(?i)\b(?:https?|rtmp|rtsp|udp|content|file)://\S+""")
    private val credentials = Regex("""(?i)\b(username|password|user|pass|token|api_key|apikey)=[^&\s]+""")

    fun scrub(text: String): String =
        text
            .replace(url, "<url>")
            .replace(credentials) { "${it.groupValues[1]}=<redacted>" }
            .take(500)
}
