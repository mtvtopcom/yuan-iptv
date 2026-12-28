package com.hongtv.tv.ui

import android.app.Activity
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
import androidx.compose.ui.graphics.Brush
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
    // 退到电视桌面/熄屏时暂停声音，回前台恢复
    PlaybackLifecycleEffect(controller)

    val channel = vm.activeChannel
    val channels = vm.channels
    var drawerOpen by remember { mutableStateOf(false) }
    var infoVisible by remember { mutableStateOf(true) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val status = controller.status
    // 播放中缓冲诊断信息框：已出画面后出现缓冲时自动弹出，缓冲结束后短暂保留再收起
    var bufferInfoVisible by remember { mutableStateOf(false) }
    var bufferSinceMs by remember { mutableLongStateOf(0L) }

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
        exitAppToHome(context.findActivity())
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

    // 播放中缓冲：弹出播放信息框（线路 / 内核 / 缓冲与速率等），方便排查弱线或线路问题。
    // 缓冲结束（恢复播放）后保留 3 秒再收起；切台 / 出错 / 退到加载中立即收起。
    LaunchedEffect(channel?.id, playChannelId, status.ready, status.buffering, status.error) {
        val ch = channel
        val same = ch != null && playChannelId == ch.id && status.error == null
        if (same && status.ready && status.buffering) {
            if (!bufferInfoVisible) {
                bufferSinceMs = System.currentTimeMillis()
                bufferInfoVisible = true
            }
            return@LaunchedEffect
        }
        if (!bufferInfoVisible) return@LaunchedEffect
        if (same && status.ready && !status.buffering) {
            delay(3000)
            val st = controller.status
            if (!(st.ready && st.buffering && st.error == null)) {
                bufferInfoVisible = false
                bufferSinceMs = 0L
            }
        } else {
            bufferInfoVisible = false
            bufferSinceMs = 0L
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
        // 用户手动锁定了某条线路：失败后停留当前频道，避免自动换台造成“乱切换源”。
        if (controller.isManualLineLocked) {
            autoGaveUp = true
            autoHint = "已锁定当前线路，停止自动换台"
            return@LaunchedEffect
        }
        // 当前频道已出过画面且仅因卡顿重连失败：停留本台，避免自动跳到下一频道造成误切。
        if (controller.everLiveSource && controller.status.error == "播放卡顿，自动重连") {
            autoGaveUp = true
            autoHint = "当前频道网络波动，已保持本台"
            return@LaunchedEffect
        }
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

    // 菜单面板子项（依分类实时计算）；分类 0「收藏频道」无二级菜单，直接在分类上按 OK 收藏/取消收藏
    val menuCategories = listOf("收藏频道", "切换线路", "播放解码", "画面比例", "其他设置")
    val currentFavorite = channel != null && channel.id in vm.favorites
    fun toggleCurrentFavorite() {
        val ch = vm.activeChannel ?: return
        val add = ch.id !in vm.favorites
        vm.toggleFavorite(ch.id)
        noticeText = if (add) "已加入收藏：${ch.name}" else "已取消收藏：${ch.name}"
    }
    val menuEntries: List<MenuItemUi> = when (menuCategory) {
        0 -> emptyList()
        1 -> channel?.lines?.mapIndexed { i, line ->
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
        2 -> listOf(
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
        3 -> listOf(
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
                            when {
                                menuFocusOptions -> menuEntries.getOrNull(menuOption)?.onSelect?.invoke()
                                // 分类 0「收藏频道」：无二级菜单，直接在分类上按 OK 收藏 / 取消收藏
                                menuCategory == 0 -> toggleCurrentFavorite()
                            }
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
                        if (groupAllTried) "按 OK 打开选台换组 · 按菜单键打开播放设置"
                        else "按 OK 打开选台换台 · 按菜单键打开播放设置",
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
                    isFavorite = currentFavorite,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            // 播放中缓冲：自动弹出播放信息框（左上角，避开右上角时钟与底部信息栏）
            if (bufferInfoVisible && !drawerOpen) {
                BufferInfoPanel(
                    channel = channel,
                    lineIndex = controller.lineIndex,
                    lineCount = channel.lines.size,
                    status = status,
                    settings = settings,
                    bufferingCount = controller.bufferingCount,
                    weakLineLevel = controller.currentWeakLineLevel,
                    bufferedSec = if (bufferSinceMs > 0) ((now - bufferSinceMs) / 1000L).coerceAtLeast(0L) else 0L,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 24.dp, top = 72.dp)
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
        // 选台浮层不覆盖右上角，时钟保持显示（浮层打开时提示当前仍在播放）
        if (settings.showLiveClock) {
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
                run {
                    val menuListState = rememberLazyListState()
                    // 焦点项变化时自动滚动到可见区域
                    LaunchedEffect(menuOption, menuFocusOptions, menuCategory) {
                        if (menuFocusOptions && menuEntries.isNotEmpty()) {
                            menuListState.animateScrollToItem(menuOption.coerceIn(0, menuEntries.lastIndex))
                        }
                    }
                    LazyColumn(
                        state = menuListState,
                        modifier = Modifier.weight(1f).fillMaxHeight().padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (menuCategory == 0) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        channel?.name ?: "",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (currentFavorite) "★ 已收藏" else "未收藏",
                                        color = if (currentFavorite) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.7f),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        if (currentFavorite) "再按 OK 取消收藏" else "按 OK 加入收藏",
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else if (menuEntries.isEmpty()) {
                            item {
                                Text(
                                    "该频道暂无可用线路",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        itemsIndexed(menuEntries) { idx, entry ->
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
                        val favLabel = idx == 0 && currentFavorite
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) Color(0xFF2B62D9) else Color.Transparent)
                                .padding(horizontal = 10.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                if (favLabel) "★ $label" else label,
                                color = if (favLabel && !focused) Color(0xFFFFD54F) else Color.White,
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
                    .align(if (menuOpen) Alignment.TopStart else Alignment.TopCenter)
                    .padding(
                        start = if (menuOpen) 40.dp else 0.dp,
                        top = if (autoHint != null) 66.dp else 22.dp
                    )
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
    isFavorite: Boolean = false,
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
                if (isFavorite) DarkBadge("★ 已收藏", highlight = true)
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
private fun BufferInfoPanel(
    channel: Channel,
    lineIndex: Int,
    lineCount: Int,
    status: PlaybackStatus,
    settings: AppSettings,
    bufferingCount: Int,
    weakLineLevel: Int = 0,
    bufferedSec: Long,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val lineUrl = channel.lines.getOrNull(lineIndex)?.url.orEmpty()
    val coreLabel = when (status.core) {
        "MEDIA3" -> "Media3 (EXO)"
        "IJK" -> if (settings.ijkSoftDecode) "IJK 软解" else "IJK 硬解"
        else -> "—"
    }
    val visualText = listOfNotNull(
        status.resolution.ifBlank { "分辨率未知" },
        status.audio,
        if (status.bitrateMbps > 0) "%.2fMbps".format(status.bitrateMbps) else null,
        if (status.speedKBps > 0) "${status.speedKBps}KB/s" else null
    ).joinToString(" · ")
    val positionText = buildString {
        append("播放 ").append(formatPlaybackPos(status.positionMs))
        if (status.bufferedMs >= 0) {
            val ahead = (status.bufferedMs - status.positionMs).coerceAtLeast(0L)
            append(" · 缓冲余量 ").append(formatPlaybackPos(ahead))
        }
        if (status.liveOffsetMs >= 0) {
            append(" · 距直播 ").append(status.liveOffsetMs / 1000L).append("s")
        }
    }
    Column(
        modifier = modifier
            .width(430.dp)
            .clip(shape)
            .background(Color(0xE816161E))
            .border(1.dp, Color(0xFFFFB74D).copy(alpha = 0.6f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(color = Color(0xFFFFD54F), strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
            Text("缓冲中 · 播放信息", color = Color(0xFFFFD54F), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text("已缓冲 ${bufferedSec} 秒", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
        }
        BufferInfoRow("频道", "${channel.name}（${channel.group}）")
        BufferInfoRow("线路", "${lineIndex + 1}/$lineCount · ${qualityTag(lineUrl)} · $lineUrl")
        val weakLabel = when (weakLineLevel) {
            1 -> " · ⚡弱线模式"
            2 -> " · ⚡⚡极弱线模式"
            else -> ""
        }
        BufferInfoRow("内核", "$coreLabel · 缓冲次数 $bufferingCount$weakLabel")
        BufferInfoRow("画面", visualText)
        BufferInfoRow("位置", positionText)
        val stallHint = when (weakLineLevel) {
            1 -> "30"
            2 -> "60"
            else -> "12"
        }
        BufferInfoRow("状态", if (status.ready) "已出画面 · 持续缓冲不推进 ${stallHint}s 将自动重连" else "加载中…")
    }
}

@Composable
private fun BufferInfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(label, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, modifier = Modifier.width(36.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            value,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun formatPlaybackPos(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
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
    // 节目单展示按 30 秒粒度更新（调用方传入的 now 已按 30 秒对齐）
    val slowNow = now
    val targetIndex = list.indexOfFirst { it.id == current?.id }.let { if (it >= 0) it else 0 }
    val channelFocus = remember { FocusRequester() }
    val groupListState = rememberLazyListState(
        initialFirstVisibleItemIndex = (drawerGroups.indexOf(selected) - 1).coerceAtLeast(0)
    )
    val channelListState = rememberLazyListState()
    // 首次打开 / 按 OK 选中分组时把焦点交给频道列表；在分组列上下移动只切换列表，绝不抢焦点
    var focusToListTicket by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val gi = drawerGroups.indexOf(selected)
        if (gi >= 0) groupListState.scrollToItem((gi - 1).coerceAtLeast(0))
        if (list.isNotEmpty()) {
            channelListState.scrollToItem(targetIndex.coerceAtLeast(0))
            channelFocus.requestFocusWhenReady(attempts = 20)
        }
    }
    LaunchedEffect(selected) {
        if (list.isNotEmpty()) {
            val idx = list.indexOfFirst { it.id == current?.id }.let { if (it >= 0) it else 0 }
            channelListState.scrollToItem(idx)
        }
    }
    LaunchedEffect(focusToListTicket) {
        if (focusToListTicket > 0 && list.isNotEmpty()) {
            channelFocus.requestFocusWhenReady(attempts = 20)
        }
    }

    val panelShape = RoundedCornerShape(22.dp)
    // 半透明悬浮选台：只盖住左侧约一半画面，右侧及面板背后仍能看到正在播放的视频；
    // 浏览频道只移动焦点，不切换也不停止当前播放，按 OK 才换台。
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 40.dp, top = 24.dp, bottom = 24.dp)
                .width(456.dp)
                .fillMaxHeight()
                .clip(panelShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xD9101B2E), Color(0xC40A1220))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), panelShape)
                .padding(8.dp)
        ) {
            // 左侧：收藏 / 最近观看 / 分组
            LazyColumn(
                state = groupListState,
                modifier = Modifier.width(118.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(drawerGroups, key = { _, g -> g }) { _, g ->
                    DrawerGroupItem(
                        text = if (g == "收藏") "我的收藏" else g,
                        selected = g == selected,
                        onFocused = { if (selected != g) selected = g },
                        onClick = {
                            selected = g
                            focusToListTicket++
                        }
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            if (list.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Text("暂无频道", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    state = channelListState,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    itemsIndexed(list, key = { _, c -> c.id }) { index, ch ->
                        val prog = if (vm.settings.showEpg) {
                            vm.epg.programsFor(ch).currentAt(slowNow)?.title
                        } else null
                        ChannelOverlayRow(
                            channel = ch,
                            subtitle = prog?.takeIf { it.isNotBlank() } ?: ch.group,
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

@Composable
private fun DrawerGroupItem(
    text: String,
    selected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(shape)
            .background(
                when {
                    focused -> Color(0xFF2F6BFF)
                    selected -> Color(0x262F6BFF)
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) Color.White.copy(alpha = 0.85f) else Color.Transparent,
                shape = shape
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            color = when {
                focused -> Color.White
                selected -> Color(0xFF7FB2FF)
                else -> Color.White.copy(alpha = 0.78f)
            },
            fontSize = 13.sp,
            fontWeight = if (focused || selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChannelOverlayRow(
    channel: Channel,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(
                when {
                    focused -> Color(0xFF2F6BFF)
                    selected -> Color.White.copy(alpha = 0.07f)
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (focused) 1.5.dp else 0.dp,
                color = if (focused) Color.White.copy(alpha = 0.85f) else Color.Transparent,
                shape = shape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(42.dp), contentAlignment = Alignment.CenterStart) {
            if (focused) {
                // 聚焦行左侧的三条均衡器竖条（参考图样式）
                Row(
                    modifier = Modifier.padding(start = 8.dp).height(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Box(Modifier.width(3.dp).height(9.dp).clip(RoundedCornerShape(1.dp)).background(Color.White))
                    Box(Modifier.width(3.dp).height(16.dp).clip(RoundedCornerShape(1.dp)).background(Color.White))
                    Box(Modifier.width(3.dp).height(12.dp).clip(RoundedCornerShape(1.dp)).background(Color.White))
                }
            } else {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(24.dp)
                        .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "%02d".format(channel.number),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                channel.name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                subtitle,
                color = if (focused) Color.White.copy(alpha = 0.86f) else Color.White.copy(alpha = 0.58f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (channel.lines.size > 1) {
            Text(
                "${channel.lines.size} 线",
                color = if (focused) Color.White.copy(alpha = 0.86f) else Color.White.copy(alpha = 0.45f),
                fontSize = 10.sp,
                maxLines = 1
            )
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
