package com.teti.iptv.data.remote.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleCleanerTest {
    // --- Combined regression case from the bug report ---

    @Test
    fun `combined prefix quality tag and year`() {
        val result = TitleCleaner.clean("[TR] The Matrix 4K (1999)")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `quality tag before year does not truncate title text`() {
        val result = TitleCleaner.clean("The Matrix 4K (1999) Reloaded")

        assertEquals("The Matrix Reloaded", result.title)
        assertEquals(1999, result.year)
    }

    // --- Prefix handling ---

    @Test
    fun `bracket prefix is stripped`() {
        val result = TitleCleaner.clean("[TR] The Matrix")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    @Test
    fun `parenthesised prefix is stripped`() {
        val result = TitleCleaner.clean("(TR) The Matrix")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    @Test
    fun `dash prefix is stripped`() {
        val result = TitleCleaner.clean("TR - The Matrix")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    @Test
    fun `stacked prefixes are stripped`() {
        val result = TitleCleaner.clean("[TR] [HD] The Matrix")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    // --- Year handling ---

    @Test
    fun `year in parentheses is extracted and removed from title`() {
        val result = TitleCleaner.clean("The Matrix (1999)")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `bare year is extracted and removed from title`() {
        val result = TitleCleaner.clean("The Matrix 1999")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `year in brackets is extracted and removed from title`() {
        val result = TitleCleaner.clean("The Matrix [1999]")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `title without year keeps existing behaviour`() {
        val result = TitleCleaner.clean("The Matrix")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    // --- Quality tag handling ---

    @Test
    fun `quality tag is removed from title`() {
        val result = TitleCleaner.clean("The Matrix 4K")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    @Test
    fun `multiple quality and codec tags are removed`() {
        val result = TitleCleaner.clean("The Matrix 2160p HEVC HDR10")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    @Test
    fun `quality tags combined with year`() {
        val result = TitleCleaner.clean("The Matrix 4K (1999)")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `quality tag after year is removed and year still extracted`() {
        val result = TitleCleaner.clean("The Matrix (1999) 4K")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    // --- Prefix + year / prefix + quality combinations ---

    @Test
    fun `prefix combined with year`() {
        val result = TitleCleaner.clean("[TR] The Matrix (1999)")

        assertEquals("The Matrix", result.title)
        assertEquals(1999, result.year)
    }

    @Test
    fun `prefix combined with quality tag`() {
        val result = TitleCleaner.clean("[TR] The Matrix 4K")

        assertEquals("The Matrix", result.title)
        assertNull(result.year)
    }

    // --- Only-tags / degenerate inputs: must not throw ---

    @Test
    fun `only quality tags produce empty title and no year`() {
        val result = TitleCleaner.clean("4K HD")

        assertEquals("", result.title)
        assertNull(result.year)
    }

    @Test
    fun `only prefix and quality tags produce empty title and no year`() {
        val result = TitleCleaner.clean("[TR] 4K")

        assertEquals("", result.title)
        assertNull(result.year)
    }

    @Test
    fun `empty input produces empty title and no year`() {
        val result = TitleCleaner.clean("")

        assertEquals("", result.title)
        assertNull(result.year)
    }

    @Test
    fun `blank input produces empty title and no year`() {
        val result = TitleCleaner.clean("   ")

        assertEquals("", result.title)
        assertNull(result.year)
    }
}
