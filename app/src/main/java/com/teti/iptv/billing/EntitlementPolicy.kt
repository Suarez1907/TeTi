package com.teti.iptv.billing

/** Play'den gelen bir satın almanın karar için gereken özeti (test edilebilir, Billing'e bağımsız). */
data class PurchaseSnapshot(
    val productId: String,
    val purchased: Boolean,
    val pending: Boolean,
    val acknowledged: Boolean,
)

/**
 * Pro hakkının tek karar noktası.
 *  - Ömür boyu: onaylanmış satın alma varsa süresiz.
 *  - Yıllık abonelik: Play yalnızca AKTİF abonelikleri döndürür; bu yüzden "şimdi + 365 gün"
 *    yazılmaz. Hak, son başarılı doğrulamadan itibaren [OFFLINE_GRACE_MS] boyunca geçerli
 *    sayılır ve her açılışta Play'e yeniden sorulur. İptal/iade edilen abonelik en geç bu
 *    sürenin sonunda (çevrimdışı cihazda bile) düşer.
 *  - Onaylanmamış (acknowledge başarısız) satın alma Pro vermez: Play onaylanmayanı 3 gün
 *    içinde iade eder; onay bir sonraki doğrulamada tekrar denenir.
 *  - Bekleyen (PENDING) ödeme Pro vermez.
 */
object EntitlementPolicy {
    const val OFFLINE_GRACE_MS = 7L * 24 * 60 * 60 * 1000

    fun fromPlay(
        purchases: List<PurchaseSnapshot>,
        nowMs: Long,
    ): ProEntitlement {
        val valid = purchases.filter { it.purchased && it.acknowledged && !it.pending }
        valid.firstOrNull { it.productId == EntitlementRepository.PRODUCT_LIFETIME }?.let {
            return ProEntitlement(isPro = true, productId = it.productId, expiresAtMs = null)
        }
        valid.firstOrNull { it.productId == EntitlementRepository.PRODUCT_YEARLY }?.let {
            return ProEntitlement(isPro = true, productId = it.productId, expiresAtMs = nowMs + OFFLINE_GRACE_MS)
        }
        return ProEntitlement()
    }

    /** Onay gerektiren satın almalar (onaylanınca Pro verilir). */
    fun needsAcknowledgement(purchases: List<PurchaseSnapshot>): List<PurchaseSnapshot> =
        purchases.filter { it.purchased && !it.pending && !it.acknowledged }
}
