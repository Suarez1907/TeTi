package com.teti.iptv.data.remote.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleCleanerTest {
    @Test
    fun `combined prefix quality tag and year`() {
        val result = TitleCleaner.clean("[TR] The Matrix 4K (1999)")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `prefix is stripped and year is null when absent`() {
        val result = TitleCleaner.clean("[TR] The Matrix")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    @Test
    fun `year in parentheses is extracted and removed from title`() {
        val result = TitleCleaner.clean("The Matrix (1999)")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `quality tag is removed and year is null when absent`() {
        val result = TitleCleaner.clean("The Matrix 4K")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    @Test
    fun `tag only title yields empty title without exception`() {
        val result = TitleCleaner.clean("4K")

        assertEquals("", result.title)
        assertNull(result.year)
    }
}
