package com.teti.iptv.ui.navigation

import com.teti.iptv.repository.PlaybackKind
import com.teti.iptv.repository.PlaybackTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavArgsTest {
    @Test
    fun playbackRoundTripCarriesNoUrlAndNoReservedCharacters() {
        val target = PlaybackTarget(PlaybackKind.CATCHUP, "7_series/42_1", "100% Ölçü & Şov / Sezon", "1767225600000:1767229200000")
        val encoded = NavArgs.encodePlayback(target)
        listOf("/", "?", "&", "%", " ", "+").forEach { assertFalse(it, encoded.contains(it)) }
        assertEquals(target, NavArgs.decodePlayback(encoded))
    }

    @Test
    fun playerRouteHoldsOnlyKindIdAndTitle() {
        val route = Screen.Player.createRoute(PlaybackTarget(PlaybackKind.LIVE, "3_99", "Kanal"))
        assertTrue(route.startsWith("player/"))
        val decoded = NavArgs.decodePlayback(route.removePrefix("player/"))!!
        assertEquals(PlaybackKind.LIVE, decoded.kind)
        assertTrue(decoded.isLive)
        assertEquals("3_99", decoded.contentId)
    }

    @Test
    fun idRoundTripAndRouteHelpers() {
        val id = "12/34 56%&"
        val encoded = NavArgs.encodeId(id)
        assertEquals(id, NavArgs.decodeId(encoded))
        assertEquals("vod_detail/$encoded", Screen.VodDetail.createRoute(id))
        assertEquals("series_detail/$encoded", Screen.SeriesDetail.createRoute(id))
    }

    @Test
    fun corruptPayloadDoesNotThrow() {
        assertNull(NavArgs.decodePlayback("@@@"))
        assertNull(NavArgs.decodePlayback(""))
    }

    @Test
    fun backFromSecondaryTabReturnsToLive() {
        assertEquals(Screen.TAB_LIVE, Screen.backTab(Screen.TAB_SERIES))
        assertNull(Screen.backTab(Screen.TAB_LIVE))
    }
}
