package com.hongtv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongtv.tv.AppViewModel
import com.hongtv.tv.data.Channel
import com.hongtv.tv.data.currentAt
import com.hongtv.tv.data.programsFor
import kotlinx.coroutines.delay

@Composable
fun ChannelsScreen(vm: AppViewModel, onBack: () -> Unit, onPlay: (Channel) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler { onBack() }
    val groups = vm.groups
    var selectedGroup by remember { mutableStateOf(vm.currentGroup ?: groups.firstOrNull() ?: "") }
    LaunchedEffect(groups) {
        if (selectedGroup !in groups) {
            selectedGroup = vm.currentGroup?.takeIf { it in groups } ?: groups.firstOrNull() ?: ""
        }
    }
    LaunchedEffect(selectedGroup) {
        if (selectedGroup.isNotBlank()) vm.currentGroup = selectedGroup
    }
    val list = vm.channels.filter { it.group == selectedGroup }
    val backFocus = remember { FocusRequester() }
    val firstChipFocus = remember { FocusRequester() }
    val gridFirstFocus = remember { FocusRequester() }
    val chipState = rememberLazyListState(
        initialFirstVisibleItemIndex = (groups.indexOf(selectedGroup) - 1).coerceAtLeast(0)
    )
    LaunchedEffect(selectedGroup, groups) {
        val idx = groups.indexOf(selectedGroup)
        if (idx >= 0) chipState.scrollToItem((idx - 1).coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvPill(
                "← 返回",
                onClick = onBack,
                modifier = Modifier.focusRequester(backFocus).focusProperties {
                    down = if (groups.isNotEmpty()) firstChipFocus else gridFirstFocus
                }
            )
            Text("全部频道", fontSize = 21.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.weight(1f))
            if (vm.settings.showSourceList) {
                Text(
                    "${vm.activeSubscription?.name ?: ""} · ${vm.channels.size} 个频道",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
            TvPill(
                "＋ 新建融合频道",
                onClick = { vm.say("新建融合频道将在后续版本开放") },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        Spacer(Modifier.height(10.dp))

        if (groups.isNotEmpty()) {
            LazyRow(
                state = chipState,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(groups) { index, g ->
                    TvPill(
                        text = if (g == selectedGroup) "✓ $g" else g,
                        selected = g == selectedGroup,
                        onClick = { selectedGroup = g },
                        modifier = (if (index == 0) Modifier.focusRequester(firstChipFocus) else Modifier)
                            .focusProperties {
                                up = backFocus
                                down = gridFirstFocus
                            },
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        when {
            vm.channels.isEmpty() && vm.loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在加载频道…", fontSize = 15.sp, color = colors.onSurfaceVariant)
                }
            }
            vm.channels.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        vm.loadError?.let { "加载失败：$it" } ?: "暂无频道，请到设置里添加订阅源",
                        fontSize = 15.sp,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    TvPill("重试", onClick = { vm.refreshActive(true) }, primary = true)
                }
            }
            list.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("该分组下没有频道", fontSize = 15.sp, color = colors.onSurfaceVariant)
                }
            }
            else -> {
                ChannelGrid(
                    vm = vm,
                    list = list,
                    onPlay = onPlay,
                    modifier = Modifier.weight(1f),
                    focusKey = selectedGroup,
                    firstFocus = gridFirstFocus,
                    upFocus = firstChipFocus
                )
            }
        }
    }
}

@Composable
fun FavoritesScreen(vm: AppViewModel, onBack: () -> Unit, onPlay: (Channel) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler { onBack() }
    val favorites = vm.favoriteChannels()
    val backFocus = remember { FocusRequester() }
    val gridFirstFocus = remember { FocusRequester() }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvPill(
                "← 返回",
                onClick = onBack,
                modifier = Modifier.focusRequester(backFocus).focusProperties {
                    down = if (favorites.isNotEmpty()) gridFirstFocus else FocusRequester.Cancel
                }
            )
            Text("收藏", fontSize = 21.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.weight(1f))
            Text("共 ${favorites.size} 个频道", fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(14.dp))
        if (favorites.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "还没有收藏的频道\n在播放时按「菜单键」再按 OK 即可收藏当前频道",
                    fontSize = 15.sp,
                    color = colors.onSurfaceVariant,
                    lineHeight = 24.sp
                )
            }
        } else {
            ChannelGrid(
                vm = vm,
                list = favorites,
                onPlay = onPlay,
                modifier = Modifier.weight(1f),
                focusKey = "favorites_${favorites.size}",
                firstFocus = gridFirstFocus
            )
        }
    }
}

@Composable
private fun ChannelGrid(
    vm: AppViewModel,
    list: List<Channel>,
    onPlay: (Channel) -> Unit,
    modifier: Modifier = Modifier,
    focusKey: String,
    firstFocus: FocusRequester,
    upFocus: FocusRequester? = null
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15000)
            now = System.currentTimeMillis()
        }
    }
    LaunchedEffect(focusKey, list.firstOrNull()?.id) {
        // 按帧重试直到卡片节点 attach，避免进入页面/切换分组后没有选择框
        firstFocus.requestFocusWhenReady(attempts = 30)
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(list, key = { _, c -> c.id }) { index, channel ->
            val programs = if (vm.settings.showEpg) vm.epg.programsFor(channel) else emptyList()
            val current = programs.currentAt(now)
            ChannelCard(
                channel = channel,
                currentTitle = current?.title,
                progress = current?.let {
                    val total = (it.endMs - it.startMs).coerceAtLeast(1L)
                    ((now - it.startMs).toFloat() / total).coerceIn(0f, 1f)
                } ?: 0f,
                showNumberWithLogo = vm.settings.showNumberWithLogo,
                showEpg = vm.settings.showEpg,
                modifier = Modifier
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .then(
                        if (upFocus != null && index < 3) {
                            Modifier.focusProperties { up = upFocus }
                        } else Modifier
                    ),
                onClick = { onPlay(channel) }
            )
        }
    }
}

@Composable
private fun ChannelCard(
    channel: Channel,
    currentTitle: String?,
    progress: Float,
    showNumberWithLogo: Boolean,
    showEpg: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TvCard(
        modifier = modifier.fillMaxWidth().height(174.dp),
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(10.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(94.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceVariant)
            ) {
                ChannelLogo(
                    channel = channel,
                    modifier = Modifier.size(54.dp).align(Alignment.Center),
                    corner = 14.dp,
                    fontSize = 18
                )
                if (showNumberWithLogo) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.surface.copy(alpha = 0.85f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "%02d".format(channel.number),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                    }
                }
                if (channel.lines.size > 1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.primary)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "${channel.lines.size}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onPrimary
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                channel.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (showEpg && !currentTitle.isNullOrBlank()) currentTitle else "暂无节目信息",
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            if (showEpg && currentTitle != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.primary)
                    )
                }
            }
        }
    }
}
