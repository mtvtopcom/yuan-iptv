package com.hongtv.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongtv.tv.ui.ChannelsScreen
import com.hongtv.tv.ui.exitAppToHome
import com.hongtv.tv.ui.findActivity
import com.hongtv.tv.ui.DisclaimerScreen
import com.hongtv.tv.ui.FavoritesScreen
import com.hongtv.tv.ui.HomeScreen
import com.hongtv.tv.ui.LiveScreen
import com.hongtv.tv.ui.PlaceholderScreen
import com.hongtv.tv.ui.PushScreen
import com.hongtv.tv.ui.RecentManageScreen
import com.hongtv.tv.ui.SettingsScreen
import com.hongtv.tv.ui.theme.TvTheme
import kotlinx.coroutines.delay

sealed interface AppScreen {
    data object Home : AppScreen
    data object Live : AppScreen
    data object Channels : AppScreen
    data object Favorites : AppScreen
    data object Recent : AppScreen
    data object Settings : AppScreen
    data object SourceManager : AppScreen
    data object Epg : AppScreen
    data object Search : AppScreen
    data object Push : AppScreen
    data class Placeholder(val title: String) : AppScreen
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val settings = vm.settings
    val darkOverride: Boolean? = when (settings.themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> null
    }
    val scale = when (settings.uiScale) {
        "SMALL" -> 0.9f
        "LARGE" -> 1.12f
        else -> 1f
    }

    TvTheme(darkOverride = darkOverride, scale = scale, settings = settings) {
        val context = LocalContext.current
        var screen by remember {
            mutableStateOf<AppScreen>(
                if (settings.startupPage == "LIVE" && vm.lastChannelId != null) AppScreen.Live
                else AppScreen.Home
            )
        }
        val colors = MaterialTheme.colorScheme

        Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
            if (!vm.disclaimerAccepted) {
                DisclaimerScreen(
                    onAccept = { vm.acceptDisclaimer() },
                    onExit = { exitAppToHome(context.findActivity()) }
                )
            } else {
                when (val s = screen) {
                    AppScreen.Home -> HomeScreen(
                        vm = vm,
                        onOpenLive = { screen = AppScreen.Live },
                        onOpenChannels = { screen = AppScreen.Channels },
                        onOpenFavorites = { screen = AppScreen.Favorites },
                        onOpenRecentManage = { screen = AppScreen.Recent },
                        onOpenSettings = { screen = AppScreen.Settings },
                        onOpenSourceManager = { screen = AppScreen.SourceManager },
                        onOpenEpg = { screen = AppScreen.Epg },
                        onOpenSearch = { screen = AppScreen.Search },
                        onOpenPush = { screen = AppScreen.Push },
                        onOpenPlaceholder = { title -> screen = AppScreen.Placeholder(title) },
                        onPlayChannel = { channel ->
                            vm.clearChannelDead(channel)
                            vm.markWatched(channel)
                            screen = AppScreen.Live
                        },
                        onExitApp = { exitAppToHome(context.findActivity()) }
                    )

                    AppScreen.Live -> LiveScreen(vm = vm, onBackHome = { screen = AppScreen.Home })

                    AppScreen.Channels -> ChannelsScreen(
                        vm = vm,
                        onBack = { screen = AppScreen.Home },
                        onPlay = { channel ->
                            vm.markWatched(channel)
                            screen = AppScreen.Live
                        }
                    )

                    AppScreen.Favorites -> FavoritesScreen(
                        vm = vm,
                        onBack = { screen = AppScreen.Home },
                        onPlay = { channel ->
                            vm.markWatched(channel)
                            screen = AppScreen.Live
                        }
                    )

                    AppScreen.Recent -> RecentManageScreen(
                        vm = vm,
                        onBack = { screen = AppScreen.Home }
                    )

                    AppScreen.Settings -> SettingsScreen(
                        vm = vm,
                        onBack = { screen = AppScreen.Home }
                    )

                    AppScreen.SourceManager -> SettingsScreen(
                        vm = vm,
                        onBack = { screen = AppScreen.Home },
                        initialSubPage = "sources"
                    )

                    AppScreen.Epg -> PlaceholderScreen(
                        title = "节目单",
                        description = "节目单已在播放信息栏与频道卡片中生效；独立节目表界面将在后续版本开放。",
                        onBack = { screen = AppScreen.Home }
                    )

                    AppScreen.Search -> PlaceholderScreen(
                        title = "搜索",
                        description = "频道搜索将在后续版本开放，可先在「全部频道」按分组切换。",
                        onBack = { screen = AppScreen.Home }
                    )

                    AppScreen.Push -> PushScreen(
                        vm = vm,
                        onBack = { screen = AppScreen.Home },
                        onOpenChannels = { screen = AppScreen.Channels }
                    )

                    is AppScreen.Placeholder -> PlaceholderScreen(
                        title = s.title,
                        description = "该入口保留在 TV 端首页布局中，将在后续版本开放。",
                        onBack = { screen = AppScreen.Home }
                    )
                }
            }

            // 全局提示
            val msg = vm.message
            LaunchedEffect(msg) {
                if (msg != null) {
                    delay(2600)
                    vm.clearMessage()
                }
            }
            if (msg != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.inverseSurface)
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(msg, color = colors.inverseOnSurface, fontSize = 14.sp)
                }
            }
        }
    }
}
