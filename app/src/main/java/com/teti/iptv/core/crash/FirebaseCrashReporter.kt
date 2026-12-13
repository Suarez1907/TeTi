package com.teti.iptv.core.crash

import com.google.firebase.crashlytics.FirebaseCrashlytics
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firebase Crashlytics backed reporter. Every call is guarded: if Firebase was
 * never initialised (missing/placeholder google-services.json) this is a no-op
 * instead of crashing the app at startup.
 */
@Singleton
class FirebaseCrashReporter
    @Inject
    constructor() : CrashReporter {
        private val crashlytics: FirebaseCrashlytics?
            get() = runCatching { FirebaseCrashlytics.getInstance() }.getOrNull()

        override fun setCustomKey(
            key: String,
            value: String,
        ) {
            runCatching { crashlytics?.setCustomKey(key, LogScrubber.scrub(value)) }
        }

        override fun setCustomKey(
            key: String,
            value: Boolean,
        ) {
            runCatching { crashlytics?.setCustomKey(key, value) }
        }

        override fun setCustomKey(
            key: String,
            value: Long,
        ) {
            runCatching { crashlytics?.setCustomKey(key, value) }
        }

        override fun recordException(
            throwable: Throwable,
            keys: Map<String, String>,
        ) {
            runCatching {
                val cl = crashlytics ?: return
                keys.forEach { (k, v) -> cl.setCustomKey(k, LogScrubber.scrub(v)) }
                cl.recordException(SanitizedException.of(throwable))
            }
        }

        override fun log(message: String) {
            runCatching { crashlytics?.log(LogScrubber.scrub(message)) }
        }
    }
