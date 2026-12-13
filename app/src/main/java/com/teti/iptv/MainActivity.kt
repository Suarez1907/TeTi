package com.teti.iptv

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Rational
import com.teti.iptv.player.PipState
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.teti.iptv.ui.navigation.MainShell
import com.teti.iptv.ui.navigation.NavArgs
import com.teti.iptv.ui.navigation.Screen
import com.teti.iptv.ui.screen.GuideScreen
import com.teti.iptv.ui.screen.PaywallScreen
import com.teti.iptv.ui.screen.PlayerScreen
import com.teti.iptv.ui.screen.SeriesDetailScreen
import com.teti.iptv.ui.screen.VodDetailScreen
import com.teti.iptv.ui.theme.TeTiTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @javax.inject.Inject
    lateinit var playerManager: com.teti.iptv.player.TeTiPlayerManager

    /** Ana Ekran tuşu: oynatıcı açık ve oynuyorsa resim içinde resme geç (Pro). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (PipState.enabled && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            runCatching {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            }
        }
    }

    /** Bellek baskısında sıcak tutulan oynatıcıyı bırak (oynatıcı ekranı açık değilse). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && !PipState.enabled) {
            playerManager.release()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TeTiTheme {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = Screen.Main.route,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable(Screen.Main.route) {
                        MainShell(navController)
                    }

                    composable(Screen.Guide.route) {
                        GuideScreen(
                            onBack = { navController.popBackStack() },
                            onPlay = { target -> navController.navigate(Screen.Player.createRoute(target)) { launchSingleTop = true } },
                            onOpenPaywall = { navController.navigate(Screen.Paywall.route) { launchSingleTop = true } },
                        )
                    }

                    composable(Screen.Paywall.route) {
                        PaywallScreen(onBack = { navController.popBackStack() })
                    }

                    composable(
                        route = Screen.VodDetail.route,
                        arguments = listOf(navArgument("streamId") { type = NavType.StringType }),
                    ) { entry ->
                        val streamId = entry.arguments?.getString("streamId").orEmpty()
                        VodDetailScreen(
                            streamId = streamId,
                            onBack = { navController.popBackStack() },
                            onPlay = { target ->
                                navController.navigate(Screen.Player.createRoute(target)) { launchSingleTop = true }
                            },
                        )
                    }

                    composable(
                        route = Screen.SeriesDetail.route,
                        arguments = listOf(navArgument("seriesId") { type = NavType.StringType }),
                    ) { entry ->
                        val seriesId = entry.arguments?.getString("seriesId").orEmpty()
                        SeriesDetailScreen(
                            seriesId = seriesId,
                            onBack = { navController.popBackStack() },
                            onPlayEpisode = { target ->
                                navController.navigate(Screen.Player.createRoute(target)) { launchSingleTop = true }
                            },
                        )
                    }

                    composable(
                        route = Screen.Player.route,
                        arguments = listOf(navArgument("payload") { type = NavType.StringType }),
                    ) { entry ->
                        val target = NavArgs.decodePlayback(entry.arguments?.getString("payload").orEmpty())
                        if (target == null) {
                            androidx.compose.runtime.LaunchedEffect(Unit) { navController.popBackStack() }
                        } else {
                            PlayerScreen(target = target, onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}
