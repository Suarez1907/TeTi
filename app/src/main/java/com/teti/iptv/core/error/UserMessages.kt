package com.teti.iptv.core.error

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Hata için kullanıcıya gösterilecek kısa metin. İstisna mesajı gösterilmez:
 * OkHttp/ExoPlayer mesajları çoğu zaman şifre gömülü tam adresi içerir.
 */
object UserMessages {
    fun sync(error: Throwable): String =
        when (error) {
            is UnknownHostException -> "Sunucuya ulaşılamadı. Adresi ve internet bağlantısını kontrol edin."
            is SocketTimeoutException -> "Sunucu zamanında yanıt vermedi. Biraz sonra tekrar deneyin."
            is SSLException -> "Güvenli bağlantı kurulamadı (SSL)."
            is IOException -> "Bağlantı hatası. İnternet bağlantınızı kontrol edin."
            is IllegalStateException, is IllegalArgumentException ->
                error.message?.takeIf { it.isSafeForUser() } ?: "Liste okunamadı."
            else -> "Senkronizasyon başarısız oldu."
        }

    /** Kendi yazdığımız (adres içermeyen) mesajlara izin ver. */
    private fun String.isSafeForUser(): Boolean = !contains("://") && !contains('/') && length < 160
}
