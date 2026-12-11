package com.teti.iptv.ui.viewmodel

import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.player.BufferProfile
import com.teti.iptv.repository.IptvRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository: IptvRepository = mockk()
    private val preferences: AppPreferences = mockk(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { repository.getAllProfiles() } returns flowOf(emptyList())
        every { repository.getActiveProfile() } returns flowOf(null)
        every { preferences.bufferProfile } returns kotlinx.coroutines.flow.MutableStateFlow(BufferProfile.BALANCED)
        every { preferences.useSoftwareDecoder } returns kotlinx.coroutines.flow.MutableStateFlow(false)
        every { preferences.omdbApiKey } returns kotlinx.coroutines.flow.MutableStateFlow("")
        every { preferences.tmdbApiKey } returns kotlinx.coroutines.flow.MutableStateFlow("")
        every { preferences.userAgent } returns kotlinx.coroutines.flow.MutableStateFlow("TeTi-IPTV/1.0")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `buffer profile change is delegated to preferences`() {
        val vm = SettingsViewModel(repository, preferences)
        vm.setBufferProfile(BufferProfile.LOW_LATENCY)
        verify { preferences.setBufferProfile(BufferProfile.LOW_LATENCY) }
        assertEquals(BufferProfile.BALANCED, vm.bufferProfile.value)
    }

    @Test
    fun `software decoder toggle is delegated`() {
        val vm = SettingsViewModel(repository, preferences)
        vm.setSoftwareDecoder(true)
        verify { preferences.setSoftwareDecoder(true) }
    }
}
