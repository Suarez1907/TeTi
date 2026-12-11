package com.teti.iptv.core.crash

/**
 * Crash reporting abstraction. Implementations must NEVER log secrets:
 * no URLs, usernames, passwords, tokens, playlist ids or stream URLs.
 * Only anonymous enum-like keys (profile_type, parser_type, playback_error_code, ...)
 * and exception class names are allowed.
 */
interface CrashReporter {
    fun setCustomKey(
        key: String,
        value: String,
    )

    fun setCustomKey(
        key: String,
        value: Boolean,
    )

    fun setCustomKey(
        key: String,
        value: Long,
    )

    fun recordException(
        throwable: Throwable,
        keys: Map<String, String> = emptyMap(),
    )

    fun log(message: String)
}

/** No-op reporter used when Firebase is unavailable (local builds, tests, placeholder config). */
object NoOpCrashReporter : CrashReporter {
    override fun setCustomKey(
        key: String,
        value: String,
    ) = Unit

    override fun setCustomKey(
        key: String,
        value: Boolean,
    ) = Unit

    override fun setCustomKey(
        key: String,
        value: Long,
    ) = Unit

    override fun recordException(
        throwable: Throwable,
        keys: Map<String, String>,
    ) = Unit

    override fun log(message: String) = Unit
}
