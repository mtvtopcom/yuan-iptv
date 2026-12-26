package com.hongtv.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hongtv.tv.AppViewModel
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.hongtv.tv.data.Channel
import com.hongtv.tv.data.LogoResolver
import com.hongtv.tv.ui.theme.LocalAppSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun TvCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    background: Color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    else MaterialTheme.colorScheme.surface,
    focusedOverride: Boolean? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactive = onClick != null
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    // 无点击行为的容器卡片（如首页大引导卡）不参与焦点高亮，否则内部按钮聚焦时整卡也会亮蓝框
    val colors = MaterialTheme.colorScheme
    val showFocus = focusedOverride ?: (interactive && focused)
    val borderColor = when {
        showFocus -> colors.primary
        selected -> colors.primary.copy(alpha = 0.6f)
        else -> colors.outlineVariant
    }
    val borderWidth = when {
        showFocus -> 3.dp
        selected -> 1.5.dp
        else -> 1.dp
    }
    // 聚焦不缩放卡片：只加高对比边框，保证焦点框与卡片边界严格对齐（上下移动不出现大小/位置错位）
    var m = modifier
        .clip(shape)
        .background(background)
        .border(borderWidth, borderColor, shape)
        .onFocusChanged { focused = interactive && it.isFocused }
    if (onClick != null) {
        m = m.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick
        )
    }
    Box(modifier = m.padding(contentPadding), content = content)
}

@Composable
fun TvPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    primary: Boolean = false,
    focusedOverride: Boolean? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val showFocus = focusedOverride ?: focused
    val bg = when {
        primary -> colors.primary
        selected -> colors.primaryContainer
        else -> colors.surface
    }
    val fg = when {
        primary -> colors.onPrimary
        selected -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    val borderColor = when {
        // primary 按钮本身已是主色填充，聚焦用 onSurface 深/浅对比边框，避免 onPrimary 白边在浅色背景上看不见
        showFocus && primary -> colors.onSurface
        showFocus -> colors.primary
        selected -> colors.primary.copy(alpha = 0.6f)
        else -> colors.outlineVariant
    }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(if (showFocus) 3.dp else 1.dp, borderColor, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (showFocus || primary || selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val logoPalette = listOf(
    Color(0xFF4C6FDC), Color(0xFF2F9E8F), Color(0xFFD9823B), Color(0xFF8A63D2),
    Color(0xFFCB5B7C), Color(0xFF3E8BB8), Color(0xFFB8872F), Color(0xFF5C8F4E)
)

fun channelInitials(name: String): String {
    val clean = name.trim().removePrefix("CCTV-").removePrefix("CCTV")
    if (clean.isEmpty()) return "TV"
    val sb = StringBuilder()
    var count = 0
    for (ch in clean) {
        if (ch.isLetterOrDigit()) {
            sb.append(ch.uppercaseChar())
            count++
            if (count >= 2) break
        }
    }
    return sb.toString().ifEmpty { "TV" }
}

@Composable
fun ChannelLogo(
    channel: Channel,
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp,
    fontSize: Int = 18,
    deferLoadMs: Long = 0L
) {
    val settings = LocalAppSettings.current
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val isLight = colors.surface.luminance() > 0.5f
    val plateColor = if (isLight) colors.inverseSurface else colors.surfaceContainerLowest
    val shape = RoundedCornerShape(corner)

    val candidates: List<String> = remember(channel.name, channel.logoUrl, settings.logoProvider, settings.logoOverride, settings.showChannelLogo) {
        if (!settings.showChannelLogo) {
            emptyList()
        } else {
            val providerUrl = LogoResolver.providerUrl(settings.logoProvider, channel.name)
            val mirrorUrls = LogoResolver.mirrorProviders(settings.logoProvider)
                .mapNotNull { LogoResolver.providerUrl(it, channel.name) }
            val sourceUrl = LogoResolver.loadable(channel.logoUrl)
            val providerChain = (listOfNotNull(providerUrl) + mirrorUrls).distinct()
            if (settings.logoOverride || sourceUrl == null) {
                providerChain + listOfNotNull(sourceUrl)
            } else {
                listOf(sourceUrl)
            }
        }.distinct()
    }
    var candidateIndex by remember(candidates) { mutableStateOf(0) }
    val active = candidates.getOrNull(candidateIndex)
    // 列表快速滚动时延后发起台标请求：停留超过 deferLoadMs 才真正加载，避免每滑过一行都发网络请求
    var loadAllowed by remember(channel.name, deferLoadMs) { mutableStateOf(deferLoadMs <= 0L) }
    LaunchedEffect(channel.name, deferLoadMs) {
        if (!loadAllowed) {
            delay(deferLoadMs)
            loadAllowed = true
        }
    }
    var imageState by remember(active) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    val loaded = loadAllowed && imageState is AsyncImagePainter.State.Success
    val logoModel = remember(active) {
        active?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
    }

    val blockColor = logoPalette[(channel.group.hashCode() * 31 + channel.name.hashCode())
        .let { it xor (it ushr 16) }.mod(logoPalette.size)]

    Box(
        modifier = modifier
            .clip(shape)
            .background(if (loaded) plateColor else blockColor),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded) {
            Text(
                text = channelInitials(channel.name),
                color = Color.White,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        if (loadAllowed && logoModel != null) {
            AsyncImage(
                model = logoModel,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp),
                onState = { state ->
                    imageState = state
                    if (state is AsyncImagePainter.State.Error && candidateIndex + 1 < candidates.size) {
                        candidateIndex++
                    }
                }
            )
        }
    }
}

@Composable
fun SourceSwitcherDialog(vm: AppViewModel, onDismiss: () -> Unit, onManage: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // 该电视上独立 Dialog 窗口重组后不重绘、onFocusChanged 不回调，改为页面内遮罩浮层
    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000)),
        contentAlignment = Alignment.Center
    ) {
        val subs = vm.subscriptions
        val manageIdx = subs.size
        val closeIdx = subs.size + 1
        val total = subs.size + 2
        // 方向键用 onPreviewKeyEvent 手动 requestFocus，焦点高亮用显式索引 focusedOverride 驱动
        val allFocus = remember(subs.size) { List(total) { FocusRequester() } }
        var focusIdx by remember(subs.size) { mutableStateOf(if (subs.isEmpty()) manageIdx else 0) }
        LaunchedEffect(subs.size) {
            allFocus.getOrNull(focusIdx.coerceIn(0, total - 1))
                ?.requestFocusWhenReady(attempts = 30)
        }
        fun moveTo(target: Int) {
            val i = target.coerceIn(0, total - 1)
            if (i == focusIdx) return
            focusIdx = i
            runCatching { allFocus[i].requestFocus() }
        }
        // onPreviewKeyEvent 必须挂在焦点节点自身（TvCard/TvPill 的 modifier）上，挂普通父容器收不到按键
        fun onKey(e: KeyEvent): Boolean {
            if (e.type != KeyEventType.KeyDown) return false
            return when (e.key) {
                Key.DirectionDown -> {
                    moveTo(focusIdx + 1)
                    true
                }
                Key.DirectionUp -> {
                    // 底部按钮行按上键回到订阅源列表最后一项（同排左右切换用 LEFT/RIGHT）
                    if (focusIdx >= manageIdx) moveTo(subs.size - 1) else moveTo(focusIdx - 1)
                    true
                }
                Key.DirectionRight -> {
                    if (focusIdx == manageIdx) moveTo(closeIdx)
                    true
                }
                Key.DirectionLeft -> {
                    if (focusIdx == closeIdx) moveTo(manageIdx)
                    true
                }
                else -> false
            }
        }
        Column(
            modifier = Modifier
                .width(430.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(22.dp)
        ) {
            Text("切换订阅源", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text("当前正在使用的直播源", fontSize = 13.sp, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            if (subs.isEmpty()) {
                Text("还没有订阅源，去设置里添加一个", fontSize = 14.sp, color = colors.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    subs.forEachIndexed { index, sub ->
                        val active = sub.id == vm.activeSubId
                        TvCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(allFocus[index])
                                .onPreviewKeyEvent(::onKey),
                            selected = active,
                            focusedOverride = focusIdx == index,
                            onClick = {
                                if (sub.id == vm.activeSubId) {
                                    // 已是当前源也允许点它重试加载（内容未出来时可手动恢复）
                                    vm.refreshActive(true)
                                } else {
                                    vm.setActiveSubscription(sub.id)
                                }
                                onDismiss()
                            },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        sub.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (active) {
                                        Text("当前", fontSize = 12.sp, color = colors.primary)
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "${sub.groupCount} 个分组 · ${sub.channelCount} 个频道",
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPill(
                    "管理订阅源",
                    onClick = { onDismiss(); onManage() },
                    modifier = Modifier.weight(1f).focusRequester(allFocus[manageIdx]).onPreviewKeyEvent(::onKey),
                    focusedOverride = focusIdx == manageIdx
                )
                TvPill(
                    "关闭",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).focusRequester(allFocus[closeIdx]).onPreviewKeyEvent(::onKey),
                    focusedOverride = focusIdx == closeIdx
                )
            }
        }
    }
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.secondaryContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, fontSize = 10.sp, color = colors.onSecondaryContainer, maxLines = 1)
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val hmFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.getDefault()) }
private val dateFormat = ThreadLocal.withInitial { SimpleDateFormat("M月d日 EEE", Locale.CHINA) }
private val clockFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

fun formatHm(ms: Long): String = hmFormat.get()!!.format(Date(ms))
fun formatDate(ms: Long): String = dateFormat.get()!!.format(Date(ms))
fun formatClock(ms: Long): String = clockFormat.get()!!.format(Date(ms))
