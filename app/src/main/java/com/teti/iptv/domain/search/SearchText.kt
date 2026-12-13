package com.teti.iptv.domain.search

import java.text.Normalizer

/**
 * Türkçe duyarlı arama metni. SQLite'ın LIKE ve FTS'i yalnızca ASCII harflerde büyük/küçük
 * harf eşler; "istanbul" ile "İSTANBUL" eşleşmez. Kayıtlar ve sorgular aynı biçime
 * getirilir: küçük harf, İ/I/ı → i, Türkçe ve diğer aksanlar kaldırılır (ş→s, ç→c, ğ→g, ö→o, ü→u).
 */
object SearchText {
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^a-z0-9]+")

    fun normalize(text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(
                when (ch) {
                    'İ', 'I', 'ı' -> 'i'
                    else -> ch.lowercaseChar()
                },
            )
        }
        val stripped = Normalizer.normalize(sb, Normalizer.Form.NFD).replace(DIACRITICS, "")
        return stripped.replace(NON_ALNUM, " ").trim()
    }

    /** Ad + kategori: kategori adıyla da bulunabilsin. */
    fun key(vararg parts: String?): String = parts.filterNotNull().joinToString(" ") { normalize(it) }.trim()

    /** FTS4 MATCH ifadesi: her kelime önek araması, hepsi zorunlu. Anlamlı kelime yoksa null. */
    fun ftsQuery(raw: String): String? {
        val tokens = normalize(raw).split(' ').filter { it.isNotEmpty() }.take(6)
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }

    /** Bir harf hatasına izin veren basit benzerlik (Levenshtein ≤ 1, uzun kelimede ≤ 2). */
    fun fuzzyMatches(
        query: String,
        candidate: String,
    ): Boolean {
        val q = normalize(query)
        if (q.length < 3) return false
        val allowed = if (q.length >= 7) 2 else 1
        return normalize(candidate).split(' ').any { word ->
            word.length >= q.length - allowed && editDistanceWithin(q, word.take(q.length + allowed), allowed)
        }
    }

    /** Damerau (OSA) uzaklığı: komşu iki harfin yer değiştirmesi tek hata sayılır ("hbaer" ~ "haber"). */
    private fun editDistanceWithin(
        a: String,
        b: String,
        max: Int,
    ): Boolean {
        if (kotlin.math.abs(a.length - b.length) > max) return false
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
                }
            }
        }
        return d[a.length][b.length] <= max
    }
}
