package com.teti.iptv.ui.viewmodel

import com.teti.iptv.data.local.dao.RecentLiveChannelRow
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.data.local.entity.WatchHistoryEntity
import com.teti.iptv.repository.IptvRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveTvViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository: IptvRepository = mockk()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { repository.saveWatchProgress(any()) } returns Unit
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun profile(id: Long) =
        PlaylistProfileEntity(
            id = id,
            name = "Profil $id",
            type = PlaylistType.XTREAM,
            serverUrl = "http://127.0.0.1",
            isActive = true,
        )

    private fun channel(
        streamId: String,
        profileId: Long = 1L,
        isHidden: Boolean = false,
    ) = ChannelEntity(
        streamId = streamId,
        profileId = profileId,
        name = "Kanal $streamId",
        categoryName = "Genel",
        streamUrl = "http://127.0.0.1/$streamId",
        isHidden = isHidden,
    )

    private fun row(
        streamId: String,
        lastWatchedAt: Long,
        profileId: Long = 1L,
        contentType: String = "LIVE",
        channelProfileId: Long = profileId,
        isHidden: Boolean = false,
    ) = RecentLiveChannelRow(
        channel = channel(streamId, profileId = channelProfileId, isHidden = isHidden),
        lastWatchedAt = lastWatchedAt,
        contentType = contentType,
        historyProfileId = profileId,
    )

    private fun stubProfileAndRecent(
        activeProfile: MutableStateFlow<PlaylistProfileEntity?>,
        recentByProfile: Map<Long, List<RecentLiveChannelRow>>,
    ) {
        every { repository.getActiveProfile() } returns activeProfile
        every { repository.getChannelCategories(any()) } returns flowOf(emptyList())
        every { repository.getChannelsPaged(any(), any()) } returns flowOf(androidx.paging.PagingData.empty())
        every { repository.getRecentLiveChannels(any(), any()) } answers {
            val profileId = firstArg<Long>()
            flowOf(recentByProfile[profileId].orEmpty())
        }
    }

    @Test
    fun `recent channels are sorted by most recently watched`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(profile(1))
            stubProfileAndRecent(
                active,
                mapOf(
                    1L to
                        listOf(
                            row("a", lastWatchedAt = 100),
                            row("b", lastWatchedAt = 300),
                            row("c", lastWatchedAt = 200),
                        ),
                ),
            )
            val vm = LiveTvViewModel(repository)
            val collected = mutableListOf<List<ChannelEntity>>()
            val job = launch { vm.recentChannels.toList(collected) }
            advanceUntilIdle()

            assertEquals(listOf("b", "c", "a"), vm.recentChannels.value.map { it.streamId })
            job.cancel()
        }

    @Test
    fun `duplicate channel history yields one card and limit applies after de-duplication`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(profile(1))
            // 12 rows: "dup" watched 3 times (latest at 1000), plus 9 other channels.
            // De-duplicated there are 10 channels, so all of them fit the limit of 10;
            // if the limit were applied before de-duplication, "dup" would crowd out others.
            val rows =
                mutableListOf(
                    row("dup", lastWatchedAt = 10),
                    row("dup", lastWatchedAt = 20),
                    row("dup", lastWatchedAt = 1000),
                )
            for (i in 1..9) {
                rows += row("ch$i", lastWatchedAt = 100L * i)
            }
            stubProfileAndRecent(active, mapOf(1L to rows))
            val vm = LiveTvViewModel(repository)
            val job = launch { vm.recentChannels.toList(mutableListOf()) }
            advanceUntilIdle()

            val ids = vm.recentChannels.value.map { it.streamId }
            assertEquals(10, ids.size)
            assertEquals(1, ids.count { it == "dup" })
            assertEquals("dup", ids.first())
            job.cancel()
        }

    @Test
    fun `more than ten valid channels are capped at ten`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(profile(1))
            val rows = (1..15).map { row("ch$it", lastWatchedAt = 100L * it) }
            stubProfileAndRecent(active, mapOf(1L to rows))
            val vm = LiveTvViewModel(repository)
            val job = launch { vm.recentChannels.toList(mutableListOf()) }
            advanceUntilIdle()

            assertEquals(10, vm.recentChannels.value.size)
            assertEquals(
                "ch15",
                vm.recentChannels.value
                    .first()
                    .streamId,
            )
            assertEquals(
                "ch6",
                vm.recentChannels.value
                    .last()
                    .streamId,
            )
            job.cancel()
        }

    @Test
    fun `other profile non-live and hidden channel rows are excluded`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(profile(1))
            stubProfileAndRecent(
                active,
                mapOf(
                    1L to
                        listOf(
                            row("ok", lastWatchedAt = 100),
                            row("other-profile", lastWatchedAt = 400, profileId = 2L),
                            row("movie", lastWatchedAt = 300, contentType = "VOD"),
                            row("episode", lastWatchedAt = 250, contentType = "EPISODE"),
                            row("hidden", lastWatchedAt = 200, isHidden = true),
                            row("cross-profile-channel", lastWatchedAt = 150, channelProfileId = 2L),
                        ),
                ),
            )
            val vm = LiveTvViewModel(repository)
            val job = launch { vm.recentChannels.toList(mutableListOf()) }
            advanceUntilIdle()

            assertEquals(listOf("ok"), vm.recentChannels.value.map { it.streamId })
            job.cancel()
        }

    @Test
    fun `empty history yields empty list`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(profile(1))
            stubProfileAndRecent(active, mapOf(1L to emptyList()))
            val vm = LiveTvViewModel(repository)
            val job = launch { vm.recentChannels.toList(mutableListOf()) }
            advanceUntilIdle()

            assertTrue(vm.recentChannels.value.isEmpty())
            job.cancel()
        }

    @Test
    fun `no active profile yields empty list`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(null)
            stubProfileAndRecent(active, emptyMap())
            val vm = LiveTvViewModel(repository)
            val job = launch { vm.recentChannels.toList(mutableListOf()) }
            advanceUntilIdle()

            assertTrue(vm.recentChannels.value.isEmpty())
            job.cancel()
        }

    @Test
    fun `profile switch cancels old flow and publishes new profile results`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(profile(1))
            stubProfileAndRecent(
                active,
                mapOf(
                    1L to listOf(row("p1-a", lastWatchedAt = 100)),
                    2L to listOf(row("p2-a", lastWatchedAt = 100, profileId = 2L)),
                ),
            )
            val vm = LiveTvViewModel(repository)
            val job = launch { vm.recentChannels.toList(mutableListOf()) }
            advanceUntilIdle()
            assertEquals(listOf("p1-a"), vm.recentChannels.value.map { it.streamId })

            active.value = profile(2)
            advanceUntilIdle()

            assertEquals(listOf("p2-a"), vm.recentChannels.value.map { it.streamId })
            job.cancel()
        }

    @Test
    fun `selecting a channel records live watch history`() =
        runTest(dispatcher) {
            val active = MutableStateFlow<PlaylistProfileEntity?>(profile(1))
            stubProfileAndRecent(active, mapOf(1L to emptyList()))
            val saved = mutableListOf<WatchHistoryEntity>()
            coEvery { repository.saveWatchProgress(any()) } coAnswers {
                saved += firstArg<WatchHistoryEntity>()
                Unit
            }
            val vm = LiveTvViewModel(repository)
            val job = launch { vm.recentChannels.toList(mutableListOf()) }
            advanceUntilIdle()

            vm.selectChannel(channel("ch1"))
            advanceUntilIdle()

            assertEquals(1, saved.size)
            assertEquals("ch1", saved.single().contentId)
            assertEquals("LIVE", saved.single().contentType)
            assertEquals(1L, saved.single().profileId)
            assertEquals(channel("ch1"), vm.selectedChannel.value)
            job.cancel()
        }
}
