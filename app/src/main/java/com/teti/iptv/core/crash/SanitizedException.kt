package com.teti.iptv.core.crash

/**
 * Crash raporuna gidecek kopya: mesajlar (URL, kullanıcı adı, şifre içerebilir) atılır, yalnızca
 * sınıf adları ve yığın izleri kalır. Neden zinciri en fazla [MAX_DEPTH] seviye korunur.
 */
class SanitizedException private constructor(
    originalClass: String,
    cause: SanitizedException?,
) : RuntimeException(originalClass, cause) {
    companion object {
        private const val MAX_DEPTH = 8

        fun of(throwable: Throwable): SanitizedException = build(throwable, 0)

        private fun build(
            t: Throwable,
            depth: Int,
        ): SanitizedException {
            val cause = t.cause?.takeIf { depth < MAX_DEPTH && it !== t }?.let { build(it, depth + 1) }
            return SanitizedException(t.javaClass.name, cause).also { it.stackTrace = t.stackTrace }
        }
    }
}
