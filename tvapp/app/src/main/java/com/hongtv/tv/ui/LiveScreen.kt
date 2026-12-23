package com.hongtv.tv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.Surface
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.hongtv.tv.AppViewModel
import com.hongtv.tv.data.AppSettings
import com.hongtv.tv.data.Channel
import com.hongtv.tv.data.EpgProgram
import com.hongtv.tv.data.currentAt
import com.hongtv.tv.data.nextAt
import com.hongtv.tv.data.programsFor
import com.hongtv.tv.player.LivePlayerController
import com.hongtv.tv.player.PlaybackStatus
import kotlinx.coroutines.delay

/** 最近观看门槛：同一频道单次连续正常播放满 5 分钟才记入最近观看 */
private const val RECENT_WATCH_THRESHOLD_MS = 5 * 60 * 1000L

@Composable
fun LiveScreen(vm: AppViewModel, onBackHome: () -> Unit) {
    val context = LocalContext.current
    val settings = vm.settings
    val controller = remember { LivePlayerController(context) }
    DisposableEffect(Unit) {
        controller.onLineEnded = { idx ->
            vm.activeChannel?.let { vm.clearWorkingLine(it, idx) }
        }
        onDispose {
            controller.onLineEnded = null
            controller.release()
        }
    }

    val channel = vm.activeChannel
    val channels = vm.channels
    var drawerOpen by remember { mutableStateOf(false) }
    var infoVisible by remember { mutableStateOf(true) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val status = controller.status

    // 自动换台：当前频道全部线路都失败时切到本分组下一个频道
    var playChannelId by remember { mutableStateOf<String?>(null) }
    var autoTriedIds by remember { mutableStateOf(setOf<String>()) }
    var autoGaveUp by remember { mutableStateOf(false) }
    var autoHint by remember { mutableStateOf<String?>(null) }

    // 千寻快捷键复刻相关状态
    var numericInput by remember { mutableStateOf<String?>(null) }
    var noticeText by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuCategory by remember { mutableIntStateOf(0) }
    var menuFocusOptions by remember { mutableStateOf(false) }
    var menuOption by remember { mutableIntStateOf(0) }
    var lastBackAt by remember { mutableLongStateOf(0L) }

    fun exitToDesktop() {
        runCatching { context.findActivity()?.finish() }
    }

    fun resetAutoSkip() {
        autoTriedIds = emptySet()
        autoGaveUp = false
    }

    fun playChannel(ch: Channel) {
        // 已记住的死台直接跳过：不重新测试，循环找本分组下一个尚未尝试的频道
        var target = ch
        var skipped = 0
        while (vm.isChannelDead(target)) {
            if (target.id in autoTriedIds) {
                // 轮回到本轮已跳过的死台：整组无可播频道，停在当前台显示已记住的错误
                autoGaveUp = true
                autoHint = "已跳过 $skipped 个无可用源频道"
                playChannelId = target.id
                controller.showCachedFailure(target.lines, vm.savedLineIndex(target), vm.settings, "已记住无可用源")
                return
            }
            autoTriedIds = autoTriedIds + target.id
            skipped++
            val groupList = channels.filter { it.group == target.group }
            val idx = groupList.indexOfFirst { it.id == target.id }
            val next = if (idx >= 0 && groupList.size > 1) groupList[(idx + 1) % groupList.size] else null
            if (next == null) {
                // 单台分组或找不到下一个频道：停在当前台，不发起网络请求
                autoGaveUp = true
                autoHint = if (skipped == 1) "「${target.name}」上次无可用源（已记住）" else "已跳过 $skipped 个无可用源频道"
                playChannelId = target.id
                controller.showCachedFailure(target.lines, vm.savedLineIndex(target), vm.settings, "已记住无可用源")
                return
            }
            vm.selectChannel(next, addHistory = false)
            target = next
        }
        if (skipped > 0) {
            autoHint = if (skipped == 1) "「${ch.name}」上次无可用源，已自动跳过"
            else "已跳过 $skipped 个上次无可用源的频道"
        }
        playChannelId = target.id
        // 优先用该频道上次播放成功的线路起播
        controller.play(target.lines, vm.savedLineIndex(target), vm.settings)
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        rootFocus.requestFocusWhenReady()
    }
    LaunchedEffect(drawerOpen) {
        if (!drawerOpen) {
            rootFocus.requestFocusWhenReady()
        }
    }

    // 直播信息框：查找有效源期间常显；真正出画面后 2 秒自动关闭；打开选台抽屉时隐藏
    LaunchedEffect(channel?.id, playChannelId, status.ready, status.error, drawerOpen, menuOpen) {
        if (channel == null || drawerOpen || menuOpen) {
            infoVisible = false
            return@LaunchedEffect
        }
        infoVisible = true
        if (status.ready) {
            delay(2000)
            infoVisible = false
        }
    }

    // 切换频道 → 重新起播（switchTo 内已同步起播的跳过，避免重复起播）
    LaunchedEffect(channel?.id) {
        val ch = channel
        if (ch == null) {
            playChannelId = null
            resetAutoSkip()
        } else if (playChannelId != ch.id) {
            resetAutoSkip()
            playChannel(ch)
        }
    }

    // 真正出画面后：清空自动换台计数；稳定播放 20 秒且期间缓冲 ≤1 次才记住该线路
    // （避免刚出画面就卡顿、或频繁缓冲的弱网线路被保存，下次进入又命中卡顿源）
    // 最近观看不再在出画面时立即记录，改由下方“连续正常播放满 5 分钟”计时决定。
    LaunchedEffect(status.ready, channel?.id, playChannelId, controller.lineIndex) {
        val ch = channel
        if (ch != null && status.ready && playChannelId == ch.id) {
            resetAutoSkip()
            vm.selectChannel(ch, addHistory = false)
            val idx = controller.lineIndex
            delay(20000)
            val st = controller.status
            if (st.ready && st.error == null && controller.lineIndex == idx && vm.activeChannel?.id == ch.id
                && controller.bufferingCount <= 1) {
                vm.saveWorkingLine(ch, idx)
            }
        }
    }

    // 最近观看规则：只有“单次连续正常播放满 5 分钟”的频道才写入当前源的最近观看；
    // 切台/退出直播页即清零重新计时；缓冲、无画面、出错以及应用退后台期间不计时。
    LaunchedEffect(channel?.id) {
        val ch = channel ?: return@LaunchedEffect
        val lifecycle = (context.findActivity() as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        var watchedMs = 0L
        var lastTick = System.currentTimeMillis()
        var recorded = false
        while (true) {
            delay(1000L)
            val nowMs = System.currentTimeMillis()
            val dt = (nowMs - lastTick).coerceIn(0L, 2500L)
            lastTick = nowMs
            if (!recorded && vm.activeChannel?.id == ch.id && playChannelId == ch.id) {
                val st = controller.status
                // 应用退到后台（HOME/系统页面）期间不计时，避免非观看时间凑满 5 分钟
                val resumed = lifecycle?.currentState
                    ?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) ?: true
                if (resumed && st.ready && !st.buffering && st.error == null) {
                    watchedMs += dt
                    if (watchedMs >= RECENT_WATCH_THRESHOLD_MS) {
                        recorded = true
                        vm.recordRecentWatch(ch)
                    }
                }
            }
        }
    }

    // 当前频道全部线路测试完且都失败 → 自动切到本分组下一个频道；整组都试完则停下显示错误
    LaunchedEffect(channel?.id, status.error, playChannelId) {
        val ch = channel ?: return@LaunchedEffect
        if (playChannelId != ch.id) return@LaunchedEffect
        if (controller.status.error == null) return@LaunchedEffect
        // 只有从未出现过真实直播画面的频道才记为死台：出过画面后的网络/卡顿中断不记；仅播放片头/宣传片后“播放结束”的也不算可用直播源
        if (!controller.everLiveSource) vm.markChannelDead(ch)
        if (autoGaveUp || ch.id in autoTriedIds) return@LaunchedEffect

        val groupList = channels.filter { it.group == ch.group }
        val idx = groupList.indexOfFirst { it.id == ch.id }
        val next = if (idx >= 0 && groupList.size > 1) groupList[(idx + 1) % groupList.size] else null
        val tried = autoTriedIds + ch.id
        autoTriedIds = tried
        if (drawerOpen || next == null || tried.size >= groupList.size) {
            // 用户正在选台，或本分组所有频道都试完了：不再自动跳，交给错误层提示
            autoGaveUp = true
            return@LaunchedEffect
        }
        autoHint = "「${ch.name}」无可用源，自动切换至下一台"
        vm.selectChannel(next, addHistory = false)
        playChannel(next)
    }

    // 自动换台提示短暂显示
    LaunchedEffect(autoHint) {
        if (autoHint != null) {
            delay(2400)
            autoHint = null
        }
    }
    // 音量等实时设置
    LaunchedEffect(settings.muted, settings.playerVolume, settings.aspectRatio) {
        controller.updateSettings(settings)
    }
    // 内核/软硬解设置变更 → 立即重试
    var lastCorePref by remember { mutableStateOf(settings.playerCore + "|" + settings.ijkSoftDecode) }
    LaunchedEffect(settings.playerCore, settings.ijkSoftDecode) {
        val cur = settings.playerCore + "|" + settings.ijkSoftDecode
        if (lastCorePref != cur) {
            lastCorePref = cur
            controller.updateSettings(settings)
            vm.activeChannel?.let { vm.clearChannelDead(it) }
            resetAutoSkip()
            controller.retry()
        }
    }

    // 返回逻辑：有面板先关面板；无面板时第一次提示“再按一次返回首页”，2 秒内再按回到软件首页
    BackHandler {
        when {
            menuOpen -> menuOpen = false
            drawerOpen -> drawerOpen = false
            numericInput != null -> numericInput = null
            else -> {
                val t = System.currentTimeMillis()
                if (t - lastBackAt in 0..2000L) onBackHome()
                else {
                    lastBackAt = t
                    noticeText = "再按一次返回首页"
                }
            }
        }
    }

    fun groupChannels(ch: Channel): List<Channel> = channels.filter { it.group == ch.group }

    fun switchTo(target: Channel, auto: Boolean = false) {
        drawerOpen = false
        if (!auto) resetAutoSkip()
        if (target.id != vm.lastChannelId) {
            vm.selectChannel(target, addHistory = false)
        }
        playChannel(target)
    }

    fun stepChannel(dir: Int) {
        val ch = vm.activeChannel ?: return
        val g = groupChannels(ch)
        if (g.isEmpty()) return
        val idx = g.indexOfFirst { it.id == ch.id }
        if (idx < 0) return
        val ni = idx + dir
        var target: Channel? = null
        if (ni in g.indices) {
            target = g[ni]
        } else if (vm.settings.wrapAround) {
            target = g[if (ni < 0) g.lastIndex else 0]
        } else if (vm.settings.crossGroupSwitch) {
            val groups = vm.groups
            val gi = groups.indexOf(ch.group)
            val ngi = gi + dir
            if (ngi in groups.indices) {
                target = channels.firstOrNull { it.group == groups[ngi] }
            }
        }
        if (target != null) switchTo(target)
    }

    fun stepGroup(dir: Int) {
        val ch = vm.activeChannel ?: return
        val groups = vm.groups
        if (groups.isEmpty()) return
        val gi = groups.indexOf(ch.group)
        if (gi < 0) return
        var ni = gi + dir
        if (ni !in groups.indices) {
            if (!vm.settings.wrapAround) return
            ni = if (ni < 0) groups.lastIndex else 0
        }
        val target = channels.firstOrNull { it.group == groups[ni] } ?: return
        switchTo(target)
    }

    // 手动切源：清死台记录并停留在本台错误层（不自动跳台），出画面后自动恢复
    fun selectLine(index: Int) {
        val ch = vm.activeChannel ?: return
        if (index !in ch.lines.indices) return
        vm.clearChannelDead(ch)
        resetAutoSkip()
        autoGaveUp = true
        controller.switchToLine(index)
        val tag = qualityTag(ch.lines[index].url)
        noticeText = "已切换到线路 ${index + 1}/${ch.lines.size}" + if (tag == "线路") "" else " · $tag"
    }

    // 左右键换源：在 current 频道的线路列表里切上一个/下一个源
    fun switchLineBy(dir: Int) {
        val ch = vm.activeChannel ?: return
        val total = ch.lines.size
        if (total <= 0) {
            noticeText = "当前频道没有可用线路"
            return
        }
        if (total == 1) {
            noticeText = "当前频道只有一个源"
            return
        }
        val next = ((controller.lineIndex + dir) % total + total) % total
        selectLine(next)
    }

    fun runAction(action: String) {
        when (action) {
            "NEXT_CHANNEL" -> stepChannel(1)
            "PREV_CHANNEL" -> stepChannel(-1)
            "NEXT_GROUP" -> stepGroup(1)
            "PREV_GROUP" -> stepGroup(-1)
            "TIME_REWIND" -> {
                val r = controller.seekRelative(-15000L)
                noticeText = r.message
            }
            "TIME_FORWARD" -> {
                val r = controller.seekRelative(15000L)
                noticeText = r.message
            }
            "PREV_LINE" -> switchLineBy(-1)
            "NEXT_LINE" -> switchLineBy(1)
            else -> {}
        }
    }

    // 数字选台：4 位全局编号 = 分组序号(2位) + 组内序号(2位)，不足左侧补 0
    fun confirmNumeric(input: String) {
        val pad = input.padStart(4, '0').takeLast(4)
        val gi = pad.take(2).toIntOrNull() ?: return
        val seq = pad.takeLast(2).toIntOrNull() ?: return
        val groupName = vm.groups.getOrNull(gi)
        val target = if (groupName != null && seq > 0) {
            vm.channels.firstOrNull { it.group == groupName && it.number == seq }
        } else null
        numericInput = null
        if (target != null) {
            switchTo(target, auto = false)
        } else {
            noticeText = "无此频道：$pad"
        }
    }
    LaunchedEffect(numericInput) {
        val value = numericInput ?: return@LaunchedEffect
        delay(1500)
        confirmNumeric(value)
    }
    // 提示 OSD 自动隐藏
    LaunchedEffect(noticeText) {
        if (noticeText != null) {
            delay(2200)
            noticeText = null
        }
    }

    // 菜单面板子项（依分类实时计算）
    val menuCategories = listOf("切换线路", "播放解码", "画面比例", "其他设置")
    val menuEntries: List<MenuItemUi> = when (menuCategory) {
        0 -> channel?.lines?.mapIndexed { i, line ->
            MenuItemUi(
                label = "%02d %s".format(i + 1, qualityTag(line.url)),
                checked = i == controller.lineIndex,
                onSelect = {
                    channel?.let {
                        selectLine(i)
                    }
                }
            )
        } ?: emptyList()
        1 -> listOf(
            MenuItemUi("IJK硬解", checked = settings.playerCore == "IJK" && !settings.ijkSoftDecode) {
                vm.updateSettings(vm.settings.copy(playerCore = "IJK", ijkSoftDecode = false))
            },
            MenuItemUi("IJK软解", checked = settings.playerCore == "IJK" && settings.ijkSoftDecode) {
                vm.updateSettings(vm.settings.copy(playerCore = "IJK", ijkSoftDecode = true))
            },
            MenuItemUi("EXO解码", checked = settings.playerCore != "IJK") {
                vm.updateSettings(vm.settings.copy(playerCore = "MEDIA3"))
            }
        )
        2 -> listOf(
            MenuItemUi("全屏拉伸", checked = settings.aspectRatio == "FILL") {
                vm.updateSettings(vm.settings.copy(aspectRatio = "FILL"))
            },
            MenuItemUi("原始比例", checked = settings.aspectRatio == "FIT" || settings.aspectRatio == "ZOOM") {
                vm.updateSettings(vm.settings.copy(aspectRatio = "FIT"))
            },
            MenuItemUi("4 : 3", checked = settings.aspectRatio == "FIX_4_3") {
                vm.updateSettings(vm.settings.copy(aspectRatio = "FIX_4_3"))
            },
            MenuItemUi("16 : 9", checked = settings.aspectRatio == "FIX_16_9") {
                vm.updateSettings(vm.settings.copy(aspectRatio = "FIX_16_9"))
            }
        )
        else -> listOf(
            MenuItemUi("开机自启", checked = settings.autoStartOnBoot) {
                vm.updateSettings(vm.settings.copy(autoStartOnBoot = !vm.settings.autoStartOnBoot))
            },
            MenuItemUi("换台反转", checked = settings.reverseChannelSwitch) {
                vm.updateSettings(vm.settings.copy(reverseChannelSwitch = !vm.settings.reverseChannelSwitch))
            },
            MenuItemUi("屏显时间", checked = settings.showLiveClock) {
                vm.updateSettings(vm.settings.copy(showLiveClock = !vm.settings.showLiveClock))
            },
            MenuItemUi("清空缓存") {
                vm.clearCaches()
                noticeText = "缓存已清空"
            },
            MenuItemUi("退出应用") {
                exitToDesktop()
            }
        )
    }

    val programs = if (settings.showEpg && channel != null) vm.epg.programsFor(channel) else emptyList()
    val autoPending = channel != null && status.error != null && playChannelId == channel.id && !autoGaveUp
    val showError = status.error != null && !autoPending
    val groupTotal = if (channel != null) channels.count { it.group == channel.group } else 0
    val groupAllTried = autoGaveUp && channel != null && groupTotal > 0 && autoTriedIds.size >= groupTotal

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val kc = event.nativeKeyEvent.keyCode
                // 返回键：有面板先关面板；无面板时第一次提示“再按一次返回首页”，2 秒内再按回到软件首页
                // （直接在此处理，避免焦点在面板子项时返回键被按键分发吞掉）
                if (kc == AndroidKeyEvent.KEYCODE_BACK) {
                    when {
                        menuOpen -> menuOpen = false
                        drawerOpen -> drawerOpen = false
                        numericInput != null -> numericInput = null
                        else -> {
                            val t = System.currentTimeMillis()
                            if (t - lastBackAt in 0..2000L) onBackHome()
                            else {
                                lastBackAt = t
                                noticeText = "再按一次返回首页"
                            }
                        }
                    }
                    return@onPreviewKeyEvent true
                }
                if (drawerOpen) return@onPreviewKeyEvent false
                if (menuOpen) {
                    // 播放设置面板（照千寻）：MENU/数字/频道键无效；上下选分类或子项、左进子项、右回分类、OK 应用
                    when {
                        kc == AndroidKeyEvent.KEYCODE_MENU -> return@onPreviewKeyEvent true
                        kc == AndroidKeyEvent.KEYCODE_INFO -> return@onPreviewKeyEvent true
                        kc in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> return@onPreviewKeyEvent true
                        kc == AndroidKeyEvent.KEYCODE_CHANNEL_UP || kc == AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> return@onPreviewKeyEvent true
                        event.key == Key.DirectionUp -> {
                            if (menuFocusOptions) {
                                menuOption = (menuOption - 1).coerceAtLeast(0)
                            } else {
                                menuCategory = (menuCategory - 1).coerceIn(0, menuCategories.lastIndex)
                                menuOption = 0
                            }
                            true
                        }
                        event.key == Key.DirectionDown -> {
                            if (menuFocusOptions) {
                                menuOption = (menuOption + 1).coerceAtMost((menuEntries.size - 1).coerceAtLeast(0))
                            } else {
                                menuCategory = (menuCategory + 1).coerceIn(0, menuCategories.lastIndex)
                                menuOption = 0
                            }
                            true
                        }
                        event.key == Key.DirectionLeft -> {
                            if (!menuFocusOptions && menuEntries.isNotEmpty()) {
                                menuFocusOptions = true
                                menuOption = 0
                            }
                            true
                        }
                        event.key == Key.DirectionRight -> {
                            if (menuFocusOptions) menuFocusOptions = false
                            true
                        }
                        event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                            if (menuFocusOptions) menuEntries.getOrNull(menuOption)?.onSelect?.invoke()
                            true
                        }
                        else -> true
                    }
                } else {
                    if (numericInput != null &&
                        kc !in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 &&
                        event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter
                    ) {
                        numericInput = null
                    }
                    when {
                        kc in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                val d = kc - AndroidKeyEvent.KEYCODE_0
                                numericInput = ((numericInput ?: "") + d).takeLast(4)
                            }
                            true
                        }
                        kc == AndroidKeyEvent.KEYCODE_MENU -> {
                            numericInput = null
                            menuOpen = true
                            menuCategory = 0
                            menuFocusOptions = false
                            menuOption = 0
                            true
                        }
                        kc == AndroidKeyEvent.KEYCODE_INFO -> {
                            val ch = vm.activeChannel
                            if (ch != null) {
                                val kbps = if (status.speedKBps > 0) status.speedKBps * 8.0 else status.bitrateMbps * 1000.0
                                noticeText = "${ch.name}  ${"%.1f".format(kbps)}Kb/s"
                            }
                            true
                        }
                        event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                            // 千寻：数字输入中按 OK 不确认数字，直接打开频道列表
                            numericInput = null
                            drawerOpen = true
                            true
                        }
                        kc == AndroidKeyEvent.KEYCODE_CHANNEL_UP -> {
                            numericInput = null
                            runAction(if (settings.reverseChannelSwitch) settings.keyDown else settings.keyUp)
                            true
                        }
                        kc == AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            numericInput = null
                            runAction(if (settings.reverseChannelSwitch) settings.keyUp else settings.keyDown)
                            true
                        }
                        event.key == Key.DirectionUp -> {
                            numericInput = null
                            runAction(if (settings.reverseChannelSwitch) settings.keyDown else settings.keyUp)
                            true
                        }
                        event.key == Key.DirectionDown -> {
                            numericInput = null
                            runAction(if (settings.reverseChannelSwitch) settings.keyUp else settings.keyDown)
                            true
                        }
                        event.key == Key.DirectionLeft -> {
                            numericInput = null
                            runAction(settings.keyLeft)
                            true
                        }
                        event.key == Key.DirectionRight -> {
                            numericInput = null
                            runAction(settings.keyRight)
                            true
                        }
                        else -> false
                    }
                }
            }
    ) {
        if (channel == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (vm.loading) "正在加载频道…" else vm.loadError ?: "暂无频道，请到设置里添加订阅源",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 15.sp
                )
            }
        } else {
            val fixedRatio: Float? = when (settings.aspectRatio) {
                "FIX_4_3" -> 4f / 3f
                "FIX_16_9" -> 16f / 9f
                else -> null
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = if (fixedRatio != null) Modifier.aspectRatio(fixedRatio) else Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    LiveVideoSurface(
                        controller = controller,
                        settings = settings,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // 换台黑屏遮罩：新画面出现前不显示上一个台的残影
            if (settings.blackBeforeSwitch && !status.ready && status.error == null) {
                Box(Modifier.fillMaxSize().background(Color.Black))
            }

            if (status.error == null && !status.ready) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        when (status.core) {
                            "MEDIA3" -> "Media3 加载中…"
                            "IJK" -> "IJK 兜底加载中…"
                            else -> "正在打开直播…"
                        },
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp
                    )
                }
            }

            if (showError) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xE61A1A22))
                        .padding(horizontal = 26.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("无法播放「${channel.name}」", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (groupAllTried) {
                            "已自动尝试本分组全部 $groupTotal 个频道，均无可用源（${status.error}）"
                        } else {
                            "已尝试该频道全部 ${channel.lines.size} 条线路（${status.error}）"
                        },
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (groupAllTried) "按 OK 打开选台抽屉换组 · 按菜单键打开播放设置"
                        else "按 OK 打开选台抽屉换台 · 按菜单键打开播放设置",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp
                    )
                }
            }

            // 底部三行信息栏：出现后 2 秒自动收起
            if (infoVisible) {
                LiveInfoBar(
                    channel = channel,
                    lines = channel.lines.size,
                    lineIndex = controller.lineIndex,
                    status = status,
                    settings = settings,
                    programs = programs,
                    now = now,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        if (drawerOpen) {
            ChannelDrawer(
                vm = vm,
                current = channel,
                now = (now / 30_000L) * 30_000L,
                onDismiss = { drawerOpen = false },
                onSelect = { ch -> switchTo(ch) }
            )
        }
        // 抽屉打开时右上角时钟会被不透明抽屉遮挡一半，隐藏避免残字
        if (settings.showLiveClock && !drawerOpen) {
            Text(
                "${formatDate(now)}  ${formatClock(now)}",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 26.dp)
            )
        }

        // 菜单键-播放设置（照千寻：右侧双栏，左=当前分类子项，右=主分类）
        if (menuOpen) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(top = 14.dp, bottom = 14.dp, end = 16.dp)
                    .width(430.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xF016161E))
                    .padding(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (menuEntries.isEmpty()) {
                        Text(
                            "该频道暂无可用线路",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    menuEntries.forEachIndexed { idx, entry ->
                        val focused = menuFocusOptions && menuOption == idx
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) Color(0xFF2B62D9) else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                (if (entry.checked) "● " else "") + entry.label,
                                color = if (focused) Color.White else if (entry.checked) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.86f),
                                fontSize = 14.sp,
                                fontWeight = if (focused || entry.checked) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .width(150.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x22FFFFFF))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    menuCategories.forEachIndexed { idx, label ->
                        val focused = !menuFocusOptions && menuCategory == idx
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) Color(0xFF2B62D9) else Color.Transparent)
                                .padding(horizontal = 10.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                label,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = if (focused) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 数字选台输入 OSD
        val numeric = numericInput
        if (numeric != null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xE616161E))
                        .padding(horizontal = 36.dp, vertical = 18.dp)
                ) {
                    Text(numeric, color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // 临时提示 OSD：时移回看/信息键/再按一次退出/数字无此频道等
        val notice = noticeText
        if (notice != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (autoHint != null) 66.dp else 22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xDD1A1A22))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(notice, color = Color.White, fontSize = 14.sp)
            }
        }

        val hint = autoHint
        if (hint != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC1A1A22))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(hint, color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun LiveInfoBar(
    channel: Channel,
    lines: Int,
    lineIndex: Int,
    status: PlaybackStatus,
    settings: AppSettings,
    programs: List<EpgProgram>,
    now: Long,
    modifier: Modifier = Modifier
) {
    val current = programs.currentAt(now)
    val next = programs.nextAt(now)
    val white = Color.White
    val dim = Color.White.copy(alpha = 0.72f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xF0181820))
            .padding(horizontal = 22.dp, vertical = 12.dp)
    ) {
        // 身份层
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "%02d".format(channel.number),
                    color = white,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "%02d  %s".format(channel.number, channel.name),
                    color = white,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (lines > 1) DarkBadge("${lineIndex + 1}/$lines")
                if (status.resolution.isNotBlank()) DarkBadge(status.resolution)
                DarkBadge(status.audio)
                if (status.bitrateMbps > 0) DarkBadge("%.2fMbps".format(status.bitrateMbps))
                if (status.speedKBps > 0) DarkBadge("${status.speedKBps}KB/s")
                if (status.core.isNotBlank()) {
                    DarkBadge(if (status.core == "MEDIA3") "Media3" else "IJK", highlight = true)
                }
            }
        }

        if (settings.showEpg) {
            Spacer(Modifier.height(10.dp))
            if (current != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatHm(current.startMs)} — ${formatHm(current.endMs)}", color = dim, fontSize = 12.sp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        current.title,
                        color = white,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val remain = ((current.endMs - now) / 60000L).coerceAtLeast(0L)
                    Text("还剩 $remain 分钟", color = dim, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                val fraction = ((now - current.startMs).toFloat() / (current.endMs - current.startMs).coerceAtLeast(1L))
                    .coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.2f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceAtLeast(0.01f))
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFFB9CCFF))
                    )
                }
            } else {
                Text("暂无节目信息", color = dim, fontSize = 13.sp)
            }
            if (next != null) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatHm(next.startMs)} — ${formatHm(next.endMs)}", color = dim, fontSize = 12.sp)
                    Spacer(Modifier.width(12.dp))
                    Text("稍后播放", color = dim, fontSize = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        next.title,
                        color = white.copy(alpha = 0.9f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkBadge(text: String, highlight: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (highlight) Color(0xFF3E5FA8) else Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text, color = Color.White, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun ChannelDrawer(
    vm: AppViewModel,
    current: Channel?,
    now: Long,
    onDismiss: () -> Unit,
    onSelect: (Channel) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val channels = vm.channels
    val favorites = vm.favorites
    val history = vm.history
    val groups = remember(channels) { channels.map { it.group }.distinct() }
    var selected by remember { mutableStateOf(current?.group ?: groups.firstOrNull() ?: "收藏") }
    val drawerGroups = remember(groups) { listOf("收藏", "最近观看") + groups }
    LaunchedEffect(groups) {
        if (selected !in drawerGroups) selected = current?.group ?: groups.firstOrNull() ?: "收藏"
    }
    val list: List<Channel> = remember(selected, channels, favorites, history) {
        when (selected) {
            "收藏" -> vm.favoriteChannels()
            "最近观看" -> vm.historyChannels()
            else -> channels.filter { it.group == selected }
        }
    }
    // 节目单展示按 30 秒粒度更新（调用方传入的 now 已按 30 秒对齐），避免每秒刷新触发抽屉/频道行重组
    val slowNow = now
    val targetIndex = list.indexOfFirst { it.id == current?.id }.let { if (it >= 0) it else 0 }
    val channelFocus = remember { FocusRequester() }
    val groupListState = rememberLazyListState(
        initialFirstVisibleItemIndex = (drawerGroups.indexOf(selected) - 1).coerceAtLeast(0)
    )
    val channelListState = rememberLazyListState()
    // 只有首次打开抽屉、以及用户按 OK 选中某个分组时才把焦点交给右侧列表；
    // 焦点在分组列上下移动时绝不抢焦点（否则快速移动会被反复拉回频道行）
    var focusToListTicket by remember { mutableIntStateOf(0) }
    var appliedFocusTicket by remember { mutableIntStateOf(-1) }

    LaunchedEffect(selected, focusToListTicket, list.firstOrNull()?.id) {
        val idx = drawerGroups.indexOf(selected)
        if (idx >= 0) groupListState.scrollToItem((idx - 1).coerceAtLeast(0))
        if (list.isNotEmpty()) {
            channelListState.scrollToItem(targetIndex.coerceAtLeast(0))
            if (appliedFocusTicket != focusToListTicket) {
                appliedFocusTicket = focusToListTicket
                channelFocus.requestFocusWhenReady(attempts = 20)
            }
        }
    }

    // 抽屉遮罩使用不透明背景：半透明遮罩叠在视频 SurfaceView 上会让每帧多一次整屏混合合成，
    // 低端电视上快速上下移动时掉帧明显加重；不透明底同时让抽屉内容更清晰。
    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.84f)
                .clip(RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
                .background(colors.background)
                .padding(start = 18.dp, top = 16.dp, bottom = 16.dp, end = 18.dp)
        ) {
            // 左侧：分组
            LazyColumn(state = groupListState, modifier = Modifier.width(156.dp).fillMaxHeight()) {
                itemsIndexed(drawerGroups, key = { _, g -> g }) { _, g ->
                    DrawerGroupItem(
                        text = g,
                        selected = g == selected,
                        onClick = {
                            selected = g
                            focusToListTicket++
                        }
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            // 右侧：当前频道 + 频道列表
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (current != null) {
                    CurrentChannelCard(vm = vm, channel = current, now = slowNow)
                    Spacer(Modifier.height(10.dp))
                }
                if (list.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无频道", color = colors.onSurfaceVariant, fontSize = 14.sp)
                    }
                } else {
                    LazyColumn(
                        state = channelListState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        itemsIndexed(list, key = { _, c -> c.id }) { index, ch ->
                            val prog = if (vm.settings.showEpg) vm.epg.programsFor(ch).currentAt(slowNow)?.title else null
                            DrawerChannelRow(
                                channel = ch,
                                program = prog,
                                selected = ch.id == current?.id,
                                modifier = if (index == targetIndex) Modifier.focusRequester(channelFocus) else Modifier,
                                onClick = { onSelect(ch) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerGroupItem(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(shape)
            .background(
                when {
                    selected -> colors.primary
                    focused -> colors.primaryContainer
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (focused) 2.dp else 0.dp,
                // 选中分组蓝底：聚焦时用 onSurface 对比边，避免焦点框与背景同色看不见
                color = when {
                    !focused -> Color.Transparent
                    selected -> colors.onSurface
                    else -> colors.primary
                },
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            color = when {
                selected -> colors.onPrimary
                focused -> colors.onPrimaryContainer
                else -> colors.onSurfaceVariant
            },
            fontSize = 14.sp,
            fontWeight = if (selected || focused) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CurrentChannelCard(vm: AppViewModel, channel: Channel, now: Long) {
    val colors = MaterialTheme.colorScheme
    val current = if (vm.settings.showEpg) vm.epg.programsFor(channel).currentAt(now) else null
    TvCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel = channel, modifier = Modifier.size(60.dp), corner = 14.dp, fontSize = 20)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "%02d".format(channel.number),
                        color = colors.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        channel.name,
                        color = colors.onSurface,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (channel.id in vm.favorites) {
                        Text("★", color = colors.primary, fontSize = 16.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (current != null) {
                    Text(
                        "${formatHm(current.startMs)} — ${formatHm(current.endMs)}  ${current.title}",
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    val fraction = ((now - current.startMs).toFloat() / (current.endMs - current.startMs).coerceAtLeast(1L))
                        .coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.outlineVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction.coerceAtLeast(0.02f))
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(colors.primary)
                        )
                    }
                } else {
                    Text("暂无节目信息", color = colors.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun DrawerChannelRow(
    channel: Channel,
    program: String?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)
    // 选台抽屉行专用轻量实现：不用 TvCard 的 graphicsLayer/缩放动画/多层容器，
    // 快速上下移动时每次焦点变化只更新该行的背景与边框，避免独立图层重绘叠加掉帧
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(
                when {
                    focused -> colors.primaryContainer.copy(alpha = 0.55f)
                    selected -> colors.primaryContainer.copy(alpha = 0.35f)
                    else -> colors.surface
                }
            )
            .border(
                width = when {
                    focused -> 3.dp
                    selected -> 1.5.dp
                    else -> 1.dp
                },
                color = when {
                    focused -> colors.primary
                    selected -> colors.primary.copy(alpha = 0.6f)
                    else -> colors.outlineVariant
                },
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 快速滚过的行停留很短，延迟 260ms 再请求台标，避免滚动时爆发大量图片加载
        ChannelLogo(
            channel = channel,
            modifier = Modifier.size(38.dp),
            corner = 10.dp,
            fontSize = 14,
            deferLoadMs = 260L
        )
        Spacer(Modifier.width(10.dp))
        Text(
            "%02d".format(channel.number),
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                channel.name,
                color = colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!program.isNullOrBlank()) {
                Text(
                    program,
                    color = colors.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (channel.lines.size > 1) {
            Badge("${channel.lines.size} 线路")
        }
    }
}

// 按线路地址猜测清晰度标签
private fun qualityTag(url: String): String {
    val u = url.lowercase()
    return when {
        u.contains("2160") || u.contains("4k") -> "4K"
        u.contains("1080") -> "1080P"
        u.contains("720") -> "720P"
        u.contains("576") -> "576P"
        u.contains("480") -> "480P"
        else -> "线路"
    }
}

private data class MenuItemUi(
    val label: String,
    val checked: Boolean = false,
    val onSelect: () -> Unit
)

private fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
