package com.teti.iptv.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import com.teti.iptv.R
import com.teti.iptv.data.local.AppPreferences
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity
import com.teti.iptv.repository.PlaybackKind
import com.teti.iptv.repository.PlaybackTarget
import com.teti.iptv.ui.device.rememberDeviceProfile
import com.teti.iptv.ui.screen.DisclaimerDialog
import com.teti.iptv.ui.screen.LiveTvScreen
import com.teti.iptv.ui.screen.SearchScreen
import com.teti.iptv.ui.screen.SeriesScreen
import com.teti.iptv.ui.screen.SettingsScreen
import com.teti.iptv.ui.screen.VodScreen
import com.teti.iptv.ui.theme.TeTiAmber
import com.teti.iptv.ui.theme.TeTiAmberDeep
import com.teti.iptv.ui.theme.TeTiInk
import com.teti.iptv.ui.theme.TeTiMuted
import com.teti.iptv.ui.theme.TeTiSurface
import com.teti.iptv.ui.viewmodel.MainShellPreferencesViewModel
import kotlinx.coroutines.launch

private data class TabSpec(
    val titleRes: Int,
    val icon: ImageVector,
)

private val tabs =
    listOf(
        TabSpec(R.string.tab_live_tv, Icons.Default.LiveTv),
        TabSpec(R.string.tab_movies, Icons.Default.Movie),
        TabSpec(R.string.tab_series, Icons.Default.Tv),
        TabSpec(R.string.tab_search, Icons.Default.Search),
        TabSpec(R.string.tab_settings, Icons.Default.Settings),
    )

@Composable
fun MainShell(navController: NavHostController) {
    val device = rememberDeviceProfile()
    val preferences: AppPreferences = hiltViewModel<MainShellPreferencesViewModel>().preferences
    val disclaimerAccepted by preferences.disclaimerAccepted.collectAsState()
    var showDisclaimer by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(disclaimerAccepted) {
        if (!disclaimerAccepted) showDisclaimer = true
    }
    if (showDisclaimer) {
        DisclaimerDialog(
            onAccept = {
                preferences.setDisclaimerAccepted(true)
                showDisclaimer = false
            },
        )
    }
    // "Son kanaldan aç": uygulama açılışında bir kez, son izlenen canlı kanalı başlat.
    var resumed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!resumed && preferences.resumeLastChannel.value && disclaimerAccepted) {
            resumed = true
            preferences.lastChannelId?.let { id ->
                navController.navigate(Screen.Player.createRoute(PlaybackTarget(PlaybackKind.LIVE, id, ""))) { launchSingleTop = true }
            }
        }
    }
    val pagerState = rememberPagerState(pageCount = { Screen.TAB_COUNT })
    val scope = rememberCoroutineScope()
    val backTarget = Screen.backTab(pagerState.currentPage)

    BackHandler(enabled = backTarget != null) {
        val target = backTarget ?: return@BackHandler
        scope.launch { pagerState.animateScrollToPage(target) }
    }

    fun openPage(index: Int) {
        scope.launch { pagerState.animateScrollToPage(index) }
    }

    Scaffold(
        containerColor = TeTiInk,
        bottomBar = {
            if (!device.useNavigationRail) {
                NavigationBar(containerColor = TeTiSurface) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = pagerState.currentPage == index
                        NavigationBarItem(
                            selected = selected,
                            onClick = { openPage(index) },
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.titleRes)) },
                            label = { Text(stringResource(tab.titleRes)) },
                            colors =
                                NavigationBarItemDefaults.colors(
                                    selectedIconColor = TeTiAmber,
                                    selectedTextColor = TeTiAmber,
                                    indicatorColor = TeTiAmber.copy(alpha = 0.18f),
                                    unselectedIconColor = TeTiMuted,
                                    unselectedTextColor = TeTiMuted,
                                ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(if (device.isTelevision) 12.dp else 0.dp),
        ) {
            if (device.useNavigationRail) {
                NavigationRail(containerColor = TeTiSurface) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = pagerState.currentPage == index
                        NavigationRailItem(
                            selected = selected,
                            onClick = { openPage(index) },
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.titleRes)) },
                            label = { Text(stringResource(tab.titleRes)) },
                            colors =
                                NavigationRailItemDefaults.colors(
                                    selectedIconColor = TeTiAmberDeep,
                                    selectedTextColor = TeTiAmber,
                                    indicatorColor = TeTiAmber,
                                    unselectedIconColor = TeTiMuted,
                                    unselectedTextColor = TeTiMuted,
                                ),
                        )
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                userScrollEnabled = device.pagerSwipeEnabled,
                beyondViewportPageCount = 0,
            ) { page ->
                when (page) {
                    Screen.TAB_LIVE -> {
                        LiveTvScreen(
                            onPlayChannel = { navController.openPlayer(it) },
                            onOpenGuide = { navController.navigate(Screen.Guide.route) { launchSingleTop = true } },
                        )
                    }

                    Screen.TAB_VOD -> {
                        VodScreen(
                            onMovieClick = { navController.openVod(it) },
                            onPlayMovie = { navController.openMovie(it) },
                        )
                    }

                    Screen.TAB_SERIES -> {
                        SeriesScreen(onSeriesClick = { navController.openSeries(it) })
                    }

                    Screen.TAB_SEARCH -> {
                        SearchScreen(
                            onPlayChannel = { navController.openPlayer(it) },
                            onMovieClick = { navController.openVod(it) },
                            onSeriesClick = { navController.openSeries(it) },
                        )
                    }

                    Screen.TAB_SETTINGS -> {
                        SettingsScreen(onOpenPaywall = {
                            navController.navigate(Screen.Paywall.route) {
                                launchSingleTop =
                                    true
                            }
                        })
                    }
                }
            }
        }
    }
}

private fun NavHostController.openPlayer(channel: ChannelEntity) {
    navigate(Screen.Player.createRoute(PlaybackTarget(PlaybackKind.LIVE, channel.streamId, channel.name))) { launchSingleTop = true }
}

private fun NavHostController.openMovie(movie: VodEntity) {
    navigate(Screen.Player.createRoute(PlaybackTarget(PlaybackKind.MOVIE, movie.streamId, movie.title))) { launchSingleTop = true }
}

private fun NavHostController.openVod(movie: VodEntity) {
    navigate(Screen.VodDetail.createRoute(movie.streamId)) { launchSingleTop = true }
}

private fun NavHostController.openSeries(series: SeriesEntity) {
    navigate(Screen.SeriesDetail.createRoute(series.seriesId)) { launchSingleTop = true }
}
