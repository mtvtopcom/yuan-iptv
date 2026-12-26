package com.hongtv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongtv.tv.AppViewModel
import com.hongtv.tv.data.Channel
import com.hongtv.tv.data.currentAt
import com.hongtv.tv.data.programsFor
import com.hongtv.tv.player.LivePlayerController
import kotlinx.coroutines.delay

private data class NavItem(
    val title: String,
    val icon: ImageVector,
    val badge: String? = null,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onOpenLive: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecentManage: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSourceManager: () -> Unit,
    onOpenEpg: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenPush: () -> Unit,
    onOpenPlaceholder: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onExitApp: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    var showSwitcher by remember { mutableStateOf(false) }
    var lastBackAt by remember { mutableStateOf(0L) }
    val enterFocus = remember { FocusRequester() }
    // 首页显式指定上下左右去向，避免空间搜索把焦点落到第二张最近观看卡片或底部导航最右列
    val firstRecentFocus = remember { FocusRequester() }
    val liveNavFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        enterFocus.requestFocusWhenReady(attempts = 30)
    }
    // 当前源的最近观看（仅单次连续正常播放满 5 分钟的台，最新在前）
    val recentChannels = vm.historyChannels()
    val latestRecent = recentChannels.firstOrNull()
    // 卡片在“小窗播放 / 默认引导”两种布局间切换会重建“进入直播”按钮，切换时重新聚焦该按钮
    val hasRecent = latestRecent != null
    var prevHasRecent by remember { mutableStateOf(hasRecent) }
    LaunchedEffect(hasRecent) {
        if (prevHasRecent != hasRecent) {
            prevHasRecent = hasRecent
            enterFocus.requestFocusWhenReady(attempts = 24)
        }
    }
    BackHandler {
        val t = System.currentTimeMillis()
        if (t - lastBackAt < 2000) {
            onExitApp()
        } else {
            lastBackAt = t
            vm.say("再按一次退出应用")
        }
    }

    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部：订阅源切换 + 日期时钟
            Row(verticalAlignment = Alignment.CenterVertically) {
                TvPill(
                    text = "⇄  ${vm.activeSubscription?.name ?: "未选择订阅源"}",
                    onClick = {
                        if (vm.settings.showSourceList) showSwitcher = true else onOpenSourceManager()
                    }
                )
                if (vm.loading) {
                    Spacer(Modifier.width(12.dp))
                    Text("正在刷新频道…", fontSize = 12.sp, color = colors.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        "${formatDate(now)}   ${formatClock(now)}",
                        fontSize = 13.sp,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            // 主区：左引导大卡 + 右 3x3 导航
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TvCard(
                    modifier = Modifier.weight(1.04f).fillMaxHeight(),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(22.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (latestRecent != null) {
                            // 当前源有最近观看：卡片内小窗自动播放最新台（带声音），点击/进入直播全屏同一台
                            MiniLivePreview(
                                vm = vm,
                                channel = latestRecent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .pointerInput(latestRecent.id) {
                                        detectTapGestures { onPlayChannel(latestRecent) }
                                    }
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "最近观看 · 自动播放",
                                        fontSize = 12.sp,
                                        color = colors.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        latestRecent.name,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                TvPill(
                                    text = "▶  进入直播",
                                    onClick = { onPlayChannel(latestRecent) },
                                    primary = true,
                                    modifier = Modifier
                                        .focusRequester(enterFocus)
                                        .focusProperties {
                                            down = firstRecentFocus
                                            right = liveNavFocus
                                        },
                                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                                )
                            }
                        } else {
                            // 没有观看满 5 分钟的台：保持默认引导，不自动播放
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(Modifier.height(18.dp))
                            Text(
                                "从直播开始",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "观看满 5 分钟的频道会在这里自动播放。",
                                fontSize = 13.sp,
                                color = colors.onSurfaceVariant
                            )
                            Spacer(Modifier.weight(1f))
                            TvPill(
                                text = "▶  进入直播",
                                onClick = onOpenLive,
                                primary = true,
                                modifier = Modifier
                                    .focusRequester(enterFocus)
                                    .focusProperties {
                                        down = if (hasRecent) firstRecentFocus else FocusRequester.Cancel
                                        right = liveNavFocus
                                    },
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        "导航",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    )
                    val items = listOf(
                        NavItem("直播", Icons.Default.PlayArrow, onClick = onOpenLive),
                        NavItem("全部频道", Icons.Default.List, onClick = onOpenChannels),
                        NavItem("收藏", Icons.Default.FavoriteBorder, onClick = onOpenFavorites),
                        NavItem("节目单", Icons.Default.DateRange, badge = "BETA", onClick = onOpenEpg),
                        NavItem("搜索", Icons.Default.Search, onClick = onOpenSearch),
                        NavItem("设置", Icons.Default.Settings, onClick = onOpenSettings),
                        NavItem("最近播放", Icons.Default.Menu, onClick = onOpenRecentManage),
                        NavItem("推送", Icons.Default.Notifications, onClick = onOpenPush),
                        NavItem("关于", Icons.Default.Info, onClick = { onOpenPlaceholder("关于") })
                    )
                    items.chunked(3).forEachIndexed { rowIndex, rowItems ->
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEachIndexed { colIndex, item ->
                                val cellModifier = Modifier.weight(1f).fillMaxHeight().then(
                                    if (rowIndex == 0 && colIndex == 0) Modifier.focusRequester(liveNavFocus) else Modifier
                                )
                                NavCell(item = item, modifier = cellModifier)
                            }
                        }
                        if (rowIndex < 2) Spacer(Modifier.height(10.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 最近观看（标题保持原样纯文本；管理入口在右侧导航「最近播放」）
            Text(
                "最近观看",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            val recent = recentChannels
            if (recent.isEmpty()) {
                Text(
                    "观看满 5 分钟的频道会出现在这里",
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(recent, key = { _, ch -> ch.id }) { index, ch ->
                        RecentCard(
                            channel = ch,
                            program = if (vm.settings.showEpg) {
                                vm.epg.programsFor(ch).currentAt(now)?.title
                            } else null,
                            modifier = if (index == 0) {
                                Modifier.focusRequester(firstRecentFocus).focusProperties { up = enterFocus }
                            } else Modifier,
                            onClick = { onPlayChannel(ch) }
                        )
                    }
                }
            }
        }

        if (showSwitcher) {
            SourceSwitcherDialog(
                vm = vm,
                onDismiss = { showSwitcher = false },
                onManage = { showSwitcher = false; onOpenSourceManager() }
            )
        }
    }
}

@Composable
private fun NavCell(item: NavItem, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    TvCard(modifier = modifier, onClick = item.onClick, contentPadding = PaddingValues(10.dp)) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    item.title,
                    fontSize = 13.sp,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
            if (item.badge != null) {
                Badge(item.badge, Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

@Composable
private fun RecentCard(
    channel: Channel,
    program: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TvCard(
        modifier = modifier.width(236.dp).height(64.dp),
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel = channel, modifier = Modifier.size(44.dp), fontSize = 16)
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    channel.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    program ?: "暂无节目信息",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * 首页“直播开始”卡片内小窗：自动播放当前源最近观看的最新台（带声音）。
 * 独立的小型播放控制器，离开首页即释放；重置/换线沿用 LivePlayerController 的 Media3→IJK 兜底，
 * 但失败时只在小窗显示提示，不写死台记忆、不影响成功源记录。
 */
@Composable
private fun MiniLivePreview(
    vm: AppViewModel,
    channel: Channel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val controller = remember(channel.id) { LivePlayerController(context) }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    PlaybackLifecycleEffect(controller)
    LaunchedEffect(channel.id, vm.settings.playerCore, vm.settings.ijkSoftDecode) {
        controller.play(channel.lines, vm.savedLineIndex(channel), vm.settings)
    }
    LaunchedEffect(vm.settings.muted, vm.settings.playerVolume, vm.settings.aspectRatio) {
        controller.updateSettings(vm.settings)
    }
    val status = controller.status
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        LiveVideoSurface(
            controller = controller,
            settings = vm.settings,
            modifier = Modifier.fillMaxSize()
        )
        if (status.error == null && !status.ready) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp)
            )
        } else if (status.error != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    channel.name,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text("暂无可用线路", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFE5484D))
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "直播中 · ${channel.name}",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
