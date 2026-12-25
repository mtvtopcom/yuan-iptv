package com.hongtv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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

/**
 * 首页导航「最近播放」进入的管理页：对当前订阅源的最近观看列表做删除与上移/下移排序。
 * 顺序即首页最近观看的显示顺序，第一位会在首页小窗自动播放；删除只移出最近观看，不影响收藏/频道列表。
 * 遥控操作：上下键切换频道行、左右键在同一行的「上移 / 下移 / 删除」间切换、OK 执行、返回键回首页。
 */
@Composable
fun RecentManageScreen(vm: AppViewModel, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler { onBack() }
    val recent = vm.historyChannels()
    val recentIds = recent.map { it.id }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15000)
            now = System.currentTimeMillis()
        }
    }
    val backFocus = remember { FocusRequester() }
    val actionFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    // 焦点目标：channelId to 动作序号（0 上移 / 1 下移 / 2 删除）；同一时刻只有目标按钮绑定 actionFocus
    var focusTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var focusNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(recentIds) {
        val cur = focusTarget
        if (cur == null || cur.first !in recentIds) {
            // 首次进入或当前目标已被删除：第一行默认聚焦「下移」（只有 1 条时聚焦「删除」）
            focusTarget = recent.firstOrNull()?.let { it.id to if (recent.size > 1) 1 else 2 }
        }
        if (recent.isEmpty()) {
            backFocus.requestFocusWhenReady(attempts = 30)
        }
    }
    LaunchedEffect(focusTarget, focusNonce, recentIds) {
        if (focusTarget != null) actionFocus.requestFocusWhenReady(attempts = 24)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvPill("← 返回", onClick = onBack, modifier = Modifier.focusRequester(backFocus))
            Text("最近观看管理", fontSize = 21.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.weight(1f))
            Text("共 ${recent.size} 个频道", fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "顺序即首页「最近观看」的显示顺序，第一位会在首页小窗自动播放；删除只移出最近观看，不影响收藏与频道列表。",
            fontSize = 12.sp,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        if (recent.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "暂无最近观看频道\n播放满 5 分钟的频道会出现在这里",
                    fontSize = 15.sp,
                    color = colors.onSurfaceVariant,
                    lineHeight = 24.sp
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                recent.forEachIndexed { index, ch ->
                    key(ch.id) {
                        RecentManageRow(
                            index = index,
                            total = recent.size,
                            channel = ch,
                            program = if (vm.settings.showEpg) {
                                vm.epg.programsFor(ch).currentAt(now)?.title
                            } else null,
                            focusTarget = focusTarget,
                            actionFocus = actionFocus,
                            onMove = { delta ->
                                val moved = vm.moveRecentChannel(ch.id, delta)
                                if (!moved) {
                                    vm.say(if (delta < 0) "已经是第一个了" else "已经是最后一个了")
                                } else {
                                    focusTarget = ch.id to if (delta < 0) 0 else 1
                                    focusNonce++
                                    vm.say(if (delta < 0) "已上移「${ch.name}」" else "已下移「${ch.name}」")
                                }
                            },
                            onDelete = {
                                val idx = recentIds.indexOf(ch.id)
                                vm.removeRecentChannel(ch.id)
                                val remaining = recentIds.filter { it != ch.id }
                                val nextId = remaining.getOrNull(idx) ?: remaining.lastOrNull()
                                focusTarget = nextId?.let { it to 2 }
                                focusNonce++
                                vm.say("已删除「${ch.name}」")
                            }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun RecentManageRow(
    index: Int,
    total: Int,
    channel: Channel,
    program: String?,
    focusTarget: Pair<String, Int>?,
    actionFocus: FocusRequester,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TvCard(
        modifier = Modifier.fillMaxWidth().height(84.dp),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "%02d".format(index + 1),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
                modifier = Modifier.width(34.dp)
            )
            ChannelLogo(
                channel = channel,
                modifier = Modifier.size(52.dp),
                corner = 12.dp,
                fontSize = 17,
                deferLoadMs = 200
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    channel.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    program ?: "暂无节目信息",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RecentActionPill(
                    text = "▲ 上移",
                    modifier = if (focusTarget == (channel.id to 0)) Modifier.focusRequester(actionFocus) else Modifier,
                    onClick = { onMove(-1) }
                )
                RecentActionPill(
                    text = "▼ 下移",
                    modifier = if (focusTarget == (channel.id to 1)) Modifier.focusRequester(actionFocus) else Modifier,
                    onClick = { onMove(1) }
                )
                RecentActionPill(
                    text = "✕ 删除",
                    modifier = if (focusTarget == (channel.id to 2)) Modifier.focusRequester(actionFocus) else Modifier,
                    onClick = onDelete
                )
            }
        }
    }
}

@Composable
private fun RecentActionPill(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // 越界项（首行上移 / 末行下移）仍可聚焦，按下时给出「已经是第一个/最后一个」提示
    TvPill(
        text = text,
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    )
}
