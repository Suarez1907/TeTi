package com.teti.iptv.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test
    fun turkishLettersFoldTheSameWay() {
        assertEquals(SearchText.normalize("İSTANBUL"), SearchText.normalize("istanbul"))
        assertEquals("isik cocuk sogus", SearchText.normalize("IŞIK Çocuk Söğüş"))
        assertEquals("tr spor 1 hd", SearchText.normalize("TR: Spor-1 [HD]"))
    }

    @Test
    fun ftsQueryUsesPrefixTermsAndDropsOperators() {
        assertEquals("kara* sevda*", SearchText.ftsQuery("Kara Sevda"))
        assertEquals("istanbul* or*", SearchText.ftsQuery("\"İstanbul\" OR"))
        assertNull(SearchText.ftsQuery(" -*\" "))
    }

    @Test
    fun fuzzyToleratesOneTypo() {
        assertTrue(SearchText.fuzzyMatches("hbaer", "Haber Kanalı"))
        assertTrue(SearchText.fuzzyMatches("galatasray", "Galatasaray TV"))
        assertFalse(SearchText.fuzzyMatches("spor", "Haber Kanalı"))
        assertFalse(SearchText.fuzzyMatches("ab", "abc"))
    }
}
