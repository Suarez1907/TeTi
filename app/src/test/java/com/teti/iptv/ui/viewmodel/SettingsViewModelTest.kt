package com.teti.iptv.ui.viewmodel

import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.core.metrics.PerfMetrics
import com.teti.iptv.data.backup.BackupManager
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.player.BufferProfile
import com.teti.iptv.repository.AddProfileResult
import com.teti.iptv.repository.IptvRepository
import com.teti.iptv.repository.ProfileRepository
import com.teti.iptv.repository.SyncRepository
import com.teti.iptv.worker.AutoSyncScheduler
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val profiles: ProfileRepository = mockk(relaxed = true)
    private val sync: SyncRepository = mockk(relaxed = true)
    private val catalog: IptvRepository = mockk(relaxed = true)
    private val preferences: AppPreferences = mockk(relaxed = true)
    private val entitlement: EntitlementRepository = mockk(relaxed = true)
    private val scheduler: AutoSyncScheduler = mockk(relaxed = true)
    private val backup: BackupManager = mockk(relaxed = true)
    private val metrics: PerfMetrics = mockk(relaxed = true)

    private val profile = PlaylistProfileEntity(name = "Ev", type = PlaylistType.M3U_URL, serverUrl = "http://x/list.m3u")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { profiles.getAllProfiles() } returns flowOf(emptyList())
        every { profiles.getActiveProfile() } returns flowOf(null)
        every { preferences.bufferProfile } returns MutableStateFlow(BufferProfile.BALANCED)
        every { entitlement.isPro } returns MutableStateFlow(false)
        every { metrics.summaries } returns MutableStateFlow(emptyList())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = SettingsViewModel(mockk(relaxed = true), profiles, sync, catalog, preferences, entitlement, scheduler, backup, metrics)

    @Test
    fun `buffer profile change is delegated to preferences`() {
        val vm = vm()
        vm.setBufferProfile(BufferProfile.LOW_LATENCY)
        verify { preferences.setBufferProfile(BufferProfile.LOW_LATENCY) }
        assertEquals(BufferProfile.BALANCED, vm.bufferProfile.value)
    }

    @Test
    fun `added profile is synced by its own id`() =
        runTest(dispatcher) {
            coEvery { profiles.addProfile(any()) } returns AddProfileResult.Added(42L)
            var added = false
            var limited = false
            vm().addProfile(profile, onAdded = { added = true }, onLimitReached = { limited = true })
            advanceUntilIdle()
            assertTrue(added)
            assertFalse(limited)
            coVerify { sync.syncProfile(42L, any()) }
        }

    @Test
    fun `limit reached opens paywall and does not sync`() =
        runTest(dispatcher) {
            coEvery { profiles.addProfile(any()) } returns AddProfileResult.LimitReached
            var limited = false
            vm().addProfile(profile, onAdded = {}, onLimitReached = { limited = true })
            advanceUntilIdle()
            assertTrue(limited)
            coVerify(exactly = 0) { sync.syncProfile(any(), any()) }
        }

    @Test
    fun `auto sync interval change reschedules work`() {
        vm().setAutoSyncHours(12)
        verify { preferences.setAutoSyncHours(12) }
        verify { scheduler.apply() }
    }
}
