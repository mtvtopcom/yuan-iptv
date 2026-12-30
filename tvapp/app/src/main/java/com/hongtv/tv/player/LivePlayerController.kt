package com.hongtv.tv.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.hongtv.tv.data.AppSettings
import com.hongtv.tv.data.StreamLine
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import tv.danmaku.ijk.media.player.IMediaPlayer
import tv.danmaku.ijk.media.player.IjkMediaPlayer

data class TimeShiftResult(val applied: Boolean, val message: String)

data class PlaybackStatus(
    val core: String = "",
    val ready: Boolean = false,
    val buffering: Boolean = false,
    val error: String? = null,
    val bitrateMbps: Double = 0.0,
    val speedKBps: Int = 0,
    val resolution: String = "",
    val audio: String = "立体声",
    /** 当前播放位置（毫秒），用于缓冲诊断信息框 */
    val positionMs: Long = 0L,
    /** 已缓冲到的位置（毫秒），IJK 不支持时为 -1 */
    val bufferedMs: Long = -1L,
    /** 距直播边缘的延迟（毫秒），非直播/不支持时为 -1 */
    val liveOffsetMs: Long = -1L
)

/**
 * 播放控制器：Media3 优先，失败自动降级 IJKplayer（32 位原生库），
 * 再失败则切下一条线路；全部失败通过 status.error 暴露。
 */
class LivePlayerController(private val context: Context) {

    var status by mutableStateOf(PlaybackStatus())
        private set

    var media3 by mutableStateOf<ExoPlayer?>(null)
        private set
    var ijk by mutableStateOf<IjkMediaPlayer?>(null)
        private set

    var onAllFailed: ((String) -> Unit)? = null
    /** 某条线路以“播放结束”终止（点播/宣传片/片尾，非直播流）时回调，用于撤销该台保存的“成功源” */
    var onLineEnded: ((Int) -> Unit)? = null

    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0
    private var lines: List<StreamLine> = emptyList()
    var lineIndex: Int = 0
        private set
    private var settings = AppSettings()
    private var ijkTried = false
    private var linesTried = 0
    private var ijkIps: List<String> = emptyList()
    private var ijkIpIndex = 0
    private var ijkHostHeader: String? = null
    /** IJK 线路路由策略：优先域名，失败后再切 IPv4 直连轮询。 */
    private var ijkUseIpRoute = false
    /** IJK 硬解失败后，当前线路是否已切到软解重试。 */
    private var ijkForceSoftDecode = false
    private var ijkLibsOk = true
    private var currentSurface: Surface? = null
    private var lastBuffered = 0L
    private var lastTick = 0L
    private var released = false
    /** 应用退到后台/退出时暂停播放：不显示画面也不出声，回到前台后恢复 */
    private var backgroundPaused = false

    init {
        activeControllers.add(this)
    }

    /** 本次频道播放是否真正出过画面（仅日志/诊断用） */
    var everReadyInPlay: Boolean = false
        private set

    /** 本次频道播放是否出现过“真实直播流”播放（出画面后因网络/卡顿/协议错误中断）；
     *  仅点播/宣传片播完（播放结束）不算，全部线路都失败时据此决定是否记死台 */
    var everLiveSource: Boolean = false
        private set
    // 弱线卡顿判定状态：固定采用“持续缓冲 + 播放位置不推进”双条件，不使用看门狗/纯超时判卡。
    // 不用单纯的 currentPosition 停滞判断（直播流 position 本就停滞，会误杀正常播放），
    // 也不能只看 bufferedPosition 增长（弱网线路 bpos 缓慢增长但画面定格几十秒）。
    private var stallPos = -1L
    private var stallSince = 0L
    private var lastBuffering = false
    /** 本次线路播放中进入缓冲的次数（用于判断线路是否稳定，避免记住频繁缓冲的弱线） */
    var bufferingCount: Int = 0
        private set
    /** 本条线路因“缓冲且位置不推进”触发的同线重连次数。 */
    private var stallReconnectCount = 0
    /** 手动切线后锁定当前线路：失败停在本线错误层，不自动跳到其他线路。 */
    private var manualLineLocked = false
    /** 当前是否处于“手动锁线”状态（供上层决定是否禁止自动换台）。 */
    val isManualLineLocked: Boolean
        get() = manualLineLocked
    /** 最近一次检测到有效下载速率（>0KB/s）的时间戳，用于区分“断流”与“慢流”。 */
    // ── 弱线路自适应缓冲（Weak Source Adaptive Buffering） ──
    // 检测到慢线（起播后频繁缓冲/速率持续低于消耗码率）时自动切换到大缓冲模式，
    // 用更长的起播前缓冲 + 更大的缓冲池 + 更宽松的卡顿判定阈值来换取播放连续性。
    /**
     * 弱线模式等级：
     * - 0 = 正常模式（默认参数）
     * - 1 = 弱线模式（首次检测到慢源：加大缓冲，拉长卡顿阈值）
     * - 2 = 极弱线模式（反复缓冲：进一步加大缓冲池，最大限度容忍）
     */
    private var weakLineLevel = 0
    /** 弱线模式下的滑动窗口平均速率（KB/s），按指数移动平均计算 */
    private var avgSpeedKBps = 0.0
    /** 进入弱线模式后是否已经用新参数重建过播放器 */
    private var weakLineRebuffered = false
    /** 上一次弱线重建时间戳，防止短时间内反复重建（冷却 10 秒） */
    private var weakLineLastRebuildAtMs = 0L
    /** 当前生效的缓冲等级（供上层 UI 诊断显示） */
    val currentWeakLineLevel: Int get() = effectiveBufferLevel()

    private var lastDataFlowAtMs = 0L
    private var behindLiveRetries = 0
    // 时移快进/回看状态：连按合并目标、seek 后期宽限与回直播恢复
    private var lastSeekTargetMs = -1L
    private var lastSeekAtMs = 0L
    private var seekGraceUntilMs = 0L
    private var seekRecovered = false

    private val timeoutRunnable = object : Runnable {
        override fun run() {
            val g = generation
            if (status.error != null || status.ready) return
            if (backgroundPaused) {
                // 退后台期间不计连接超时，回前台后继续计时
                handler.postDelayed(this, 1000L)
                return
            }
            when (status.core) {
                "MEDIA3" -> onCoreFailure(g, "MEDIA3", "连接超时")
                "IJK" -> onCoreFailure(g, "IJK", "连接超时")
            }
        }
    }

    // IJK onPrepared 后仍没收到 RENDERING_START：有视频轨则视为已就绪，纯音频流按不可用处理
    private val ijkReadyFallback = Runnable {
        if (released || status.core != "IJK" || status.error != null || status.ready) return@Runnable
        val p = ijk ?: return@Runnable
        val hasVideo = try {
            p.videoWidth > 0 && p.videoHeight > 0
        } catch (_: Throwable) {
            false
        }
        if (hasVideo) markReady() else onCoreFailure(generation, "IJK", "无视频画面")
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (released) return
            updateStats()
            handler.postDelayed(this, 1000)
        }
    }

    fun play(newLines: List<StreamLine>, startLineIndex: Int, newSettings: AppSettings) {
        if (newLines.isEmpty()) {
            // 空线路频道：停掉上一个频道的画面/声音，并通过 error 触发上层自动换台
            generation++
            lines = emptyList()
            settings = newSettings
            ijkTried = false
            linesTried = 0
            everReadyInPlay = false
            everLiveSource = false
            handler.removeCallbacks(timeoutRunnable)
            handler.removeCallbacks(ijkReadyFallback)
            handler.removeCallbacks(tickRunnable)
            releaseMedia3()
            releaseIjk()
            status = PlaybackStatus(error = "当前频道没有可用线路")
            return
        }
        lines = newLines
        settings = newSettings
        ijkTried = false
        linesTried = 0
        manualLineLocked = false
        everReadyInPlay = false
        everLiveSource = false
        startLine(startLineIndex.coerceIn(0, newLines.lastIndex))
    }

    /** 已记住的死台：不发起网络请求，直接置错误；菜单重试时 retry() 仍可重新测试全部线路 */
    fun showCachedFailure(newLines: List<StreamLine>, startLineIndex: Int, newSettings: AppSettings, msg: String) {
        generation++
        lines = newLines
        settings = newSettings
        lineIndex = if (newLines.isEmpty()) 0 else startLineIndex.coerceIn(0, newLines.lastIndex)
        ijkTried = false
        linesTried = 0
        manualLineLocked = false
        everReadyInPlay = false
        everLiveSource = false
        lastSeekTargetMs = -1L
        lastSeekAtMs = 0L
        seekGraceUntilMs = 0L
        seekRecovered = false
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(ijkReadyFallback)
        handler.removeCallbacks(tickRunnable)
        releaseMedia3()
        releaseIjk()
        status = PlaybackStatus(error = msg)
    }

    /**
     * 应用退到后台（按 HOME、切到电视桌面、退出应用等）时立刻静音并暂停：
     * Media3 用 playWhenReady=false，IJK 用 pause()；同时把音量临时置 0 保证即时无残留声音。
     */
    fun pauseForBackground() {
        if (released) return
        backgroundPaused = true
        try {
            media3?.let { p ->
                p.volume = 0f
                p.playWhenReady = false
            }
        } catch (_: Throwable) {
        }
        try {
            ijk?.let { p ->
                p.setVolume(0f, 0f)
                p.pause()
            }
        } catch (_: Throwable) {
        }
        // 缓冲/卡顿计时复位，避免后台暂停后被误判为卡顿并自动换台
        stallPos = -1L
        stallSince = 0L
        lastBuffering = false
    }

    /** 从后台回到前台：恢复音量与播放。 */
    fun resumeAfterBackground() {
        if (released || !backgroundPaused) return
        backgroundPaused = false
        applyVolume()
        try {
            media3?.let { p ->
                if (!p.playWhenReady) p.playWhenReady = true
            }
        } catch (_: Throwable) {
        }
        try {
            ijk?.let { p ->
                if (!p.isPlaying) p.start()
            }
        } catch (_: Throwable) {
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        val old = settings
        settings = newSettings
        if (old.aspectRatio != newSettings.aspectRatio) {
            // 画面比例由 PlayerView / 容器处理
        }
        applyVolume()
    }

    fun retry() {
        if (lines.isNotEmpty()) {
            linesTried = 0
            startLine(lineIndex)
        }
    }

    fun switchLine(delta: Int) {
        if (lines.isEmpty()) return
        val n = lines.size
        val next = ((lineIndex + delta) % n + n) % n
        linesTried = 0
        manualLineLocked = true
        startLine(next)
    }

    /** 播放设置-切换线路：切到指定线路并重新起播 */
    fun switchToLine(index: Int) {
        if (index !in lines.indices) return
        linesTried = 0
        manualLineLocked = true
        startLine(index)
    }

    /**
     * 时移回看：Media3 直播窗口内相对跳转（负值回退 / 正值快进）。
     * - 连按会以上次 seek 目标为基准合并，避免 currentPosition 尚未跟上时反复 seek 同一处；
     * - 快进到达直播边缘时改用 seekToDefaultPosition() 回到直播，绝不 seek 到窗口末尾边界
     *   （实测 Media3 HLS seek 到边界后会一直停在 buffering、position 不推进，12s 后被误判卡顿并降级 IJK）；
     * - seek 后进入短时宽限：先给播放器缓冲时间，4.5s 仍不推进则自动回到直播边缘恢复，而不是直接判卡换线。
     * IJK 兜底、非直播/不可 seek 的源返回不支持提示。
     */
    fun seekRelative(deltaMs: Long): TimeShiftResult {
        val p = media3 ?: return TimeShiftResult(false, "当前频道不支持时移回看")
        if (status.core != "MEDIA3") return TimeShiftResult(false, "当前频道不支持时移回看")
        return try {
            if (p.mediaItemCount <= 0 || !p.isCurrentMediaItemSeekable) {
                return TimeShiftResult(false, "当前频道不支持时移回看")
            }
            val now = System.currentTimeMillis()
            val pos = p.currentPosition.coerceAtLeast(0L)
            val dur = p.duration
            // 部分 HLS 直播的 liveOffset/时长是异常大值（实测出现过 3 千万秒），超过 12 小时视为不可用
            val rawOffset = p.currentLiveOffset
            val liveOffset = if (rawOffset != C.TIME_UNSET && rawOffset in 0L..SANE_LIVE_LIMIT_MS) rawOffset else -1L
            val liveEdge = when {
                liveOffset >= 0L -> pos + liveOffset
                dur != C.TIME_UNSET && dur in 1L..SANE_LIVE_LIMIT_MS -> dur
                else -> -1L
            }
            // 连按合并：上一次 seek 后短时间内继续按，以上次目标为基准累加
            val base = if (now - lastSeekAtMs in 0..SEEK_MERGE_MS && lastSeekTargetMs >= 0L) {
                lastSeekTargetMs
            } else pos
            val nearEdgeMs = SEEK_EDGE_MARGIN_MS
            if (deltaMs > 0 && liveEdge >= 0L && base + deltaMs >= liveEdge - nearEdgeMs) {
                if (liveEdge - base <= nearEdgeMs) {
                    return TimeShiftResult(false, "已在直播最新画面")
                }
                lastSeekTargetMs = -1L
                lastSeekAtMs = 0L
                seekToLiveEdge(p)
                return TimeShiftResult(true, "已回到直播")
            }
            var target = (base + deltaMs).coerceAtLeast(0L)
            if (liveEdge >= 0L && target > liveEdge - nearEdgeMs) {
                target = (liveEdge - nearEdgeMs).coerceAtLeast(0L)
            }
            if (target == pos) {
                val msg = if (deltaMs < 0) "已到可回看起点" else "已在直播最新画面"
                return TimeShiftResult(false, msg)
            }
            seekToPosition(p, target)
            lastSeekTargetMs = target
            lastSeekAtMs = System.currentTimeMillis()
            val backSec = if (liveEdge < 0L) -1L else ((liveEdge - target).coerceAtLeast(0L) / 1000L)
            val msg = if (deltaMs < 0) {
                val rewind = (-deltaMs) / 1000L
                if (backSec >= 0) "时移回看 -${rewind}秒 · 距直播 ${backSec}秒" else "时移回看 -${rewind}秒"
            } else {
                if (backSec in 0..1) "已回到直播"
                else if (backSec > 1) "时移 +${deltaMs / 1000L}秒 · 距直播 ${backSec}秒"
                else "时移 +${deltaMs / 1000L}秒"
            }
            TimeShiftResult(true, msg)
        } catch (_: Throwable) {
            TimeShiftResult(false, "当前频道不支持时移回看")
        }
    }

    private fun seekToPosition(p: ExoPlayer, targetMs: Long) {
        try {
            p.seekTo(targetMs)
            if (!p.playWhenReady) p.playWhenReady = true
            armSeekGrace()
        } catch (_: Throwable) {
        }
    }

    /** 回到直播：走 live target offset 落到最新分片，避免 seek 到窗口边缘导致 buffering 卡死不推进 */
    private fun seekToLiveEdge(p: ExoPlayer) {
        try {
            p.seekToDefaultPosition()
            if (!p.playWhenReady) p.playWhenReady = true
            armSeekGrace()
        } catch (_: Throwable) {
        }
    }

    private fun armSeekGrace() {
        seekGraceUntilMs = System.currentTimeMillis() + SEEK_GRACE_MS
        seekRecovered = false
        stallPos = -1L
        stallSince = 0L
        behindLiveRetries = 0
    }

    fun attachIjkSurface(surface: Surface?) {
        currentSurface = surface
        ijk?.let { p ->
            try {
                p.setSurface(surface)
            } catch (_: Throwable) {
            }
        }
    }

    private fun applyVolume() {
        val v = if (settings.muted) 0f else settings.playerVolume.coerceIn(0f, 1f)
        try {
            media3?.volume = v
        } catch (_: Throwable) {
        }
        try {
            ijk?.setVolume(v, v)
        } catch (_: Throwable) {
        }
    }

    private fun startLine(index: Int) {
        lineIndex = index
        ijkTried = false
        val line = lines.getOrNull(index) ?: return
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(ijkReadyFallback)
        stallPos = -1L
        stallSince = 0L
        lastBuffering = false
        bufferingCount = 0
        stallReconnectCount = 0
        behindLiveRetries = 0
        lastDataFlowAtMs = 0L
        ijkUseIpRoute = false
        ijkForceSoftDecode = false
        lastSeekTargetMs = -1L
        lastSeekAtMs = 0L
        seekGraceUntilMs = 0L
        seekRecovered = false
        // 切线路时重置弱线自适应状态（同一条线路内因卡顿重建时保留 weakLineLevel）
        weakLineLevel = 0
        avgSpeedKBps = 0.0
        weakLineRebuffered = false
        weakLineLastRebuildAtMs = 0L
        status = PlaybackStatus(core = "", buffering = true)
        when (settings.playerCore) {
            "IJK" -> startIjk(line)
            "MEDIA3" -> startMedia3(line)
            else -> startMedia3(line)
        }
        handler.removeCallbacks(tickRunnable)
        lastBuffered = 0L
        lastTick = 0L
        handler.postDelayed(tickRunnable, 1000)
    }

    private fun startMedia3(line: StreamLine) {
        releaseMedia3()
        releaseIjk()
        val g = ++generation
        status = PlaybackStatus(core = "MEDIA3", buffering = true)
        try {
            val factory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10000)
                .setReadTimeoutMs(15000)
                .setUserAgent(UA)
            if (line.headers.isNotEmpty()) {
                factory.setDefaultRequestProperties(line.headers)
            }
            // 弱线自适应缓冲：根据 weakLineLevel 动态选择缓冲参数
            val bufParams = weakLineMedia3Buffers()
            val p = ExoPlayer.Builder(context)
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        .setBufferDurationsMs(
                            bufParams[0], bufParams[1], bufParams[2], bufParams[3]
                        )
                        .build()
                )
                .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
                .build()
            p.volume = if (settings.muted) 0f else settings.playerVolume.coerceIn(0f, 1f)
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (g != generation) return
                    when (state) {
                        Player.STATE_READY -> checkMedia3Ready(g, p)
                        Player.STATE_BUFFERING -> status = status.copy(buffering = true)
                        Player.STATE_ENDED -> onCoreFailure(g, "MEDIA3", "播放结束")
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (g != generation) return
                    Log.w(TAG, "media3 error ${error.errorCodeName}: ${error.cause?.message}")
                    // HLS 直播窗口滚动导致落后直播窗口：不换线，直接回到直播边缘重试
                    if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && behindLiveRetries < 2) {
                        behindLiveRetries++
                        Log.w(TAG, "behind live window, seek to live edge retry=$behindLiveRetries line=${lineIndex + 1}/${lines.size}")
                        try {
                            status = status.copy(ready = false, buffering = true, error = null)
                            p.seekToDefaultPosition()
                            p.prepare()
                            p.playWhenReady = !backgroundPaused
                            armSeekGrace()
                            handler.postDelayed(timeoutRunnable, STARTUP_TIMEOUT_MS)
                            return
                        } catch (_: Throwable) {
                        }
                    }
                    onCoreFailure(g, "MEDIA3", error.errorCodeName)
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (g != generation) return
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        status = status.copy(resolution = resolutionLabel(videoSize.width, videoSize.height))
                    }
                }

                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                    if (g != generation) return
                    var audioChannels = 0
                    for (group in tracks.groups) {
                        if (group.type == androidx.media3.common.C.TRACK_TYPE_AUDIO) {
                            for (i in 0 until group.length) {
                                if (group.isTrackSupported(i)) {
                                    val f = group.getTrackFormat(i)
                                    if (f.channelCount > audioChannels) audioChannels = f.channelCount
                                }
                            }
                        }
                    }
                    status = status.copy(
                        audio = when {
                            audioChannels >= 6 -> "5.1 声道"
                            audioChannels == 2 -> "立体声"
                            audioChannels == 1 -> "单声道"
                            else -> status.audio
                        }
                    )
                }
            })
            media3 = p
            p.setMediaSource(DefaultMediaSourceFactory(factory).createMediaSource(MediaItem.fromUri(line.url)))
            p.prepare()
            p.playWhenReady = !backgroundPaused
            handler.postDelayed(timeoutRunnable, STARTUP_TIMEOUT_MS)
        } catch (e: Throwable) {
            onCoreFailure(g, "MEDIA3", e.message ?: "创建失败")
        }
    }

    private fun startIjk(line: StreamLine) {
        releaseMedia3()
        releaseIjk()
        val g = ++generation
        status = PlaybackStatus(core = "IJK", buffering = true)
        ijkIps = emptyList()
        ijkIpIndex = 0
        ijkHostHeader = null
        ijkUseIpRoute = false
        if (ijkLibsOk) {
            try {
                IjkMediaPlayer.loadLibrariesOnce(null)
            } catch (t: Throwable) {
                ijkLibsOk = false
            }
        }
        if (!ijkLibsOk) {
            onCoreFailure(g, "IJK", "IJK 原生库不可用")
            return
        }
        // HTTPS 由带 OpenSSL 的 IJK 单 so 直接处理（保留域名以通过 TLS SNI/证书校验）；
        // HTTP 线路仍预解析 IPv4 以绕开 IJK 旧 DNS 缓存只取 IPv6 的问题，并逐条重试。
        Thread {
            val v4s = ArrayList<String>()
            var hostHeader: String? = null
            try {
                val uri = URI(line.url)
                val host = uri.host?.trim().orEmpty()
                if (host.isNotBlank() && !IPV4_REGEX.matches(host) && line.url.startsWith("http://", ignoreCase = true)) {
                    val addrs = InetAddress.getAllByName(host)
                    for (a in addrs) {
                        if (a is Inet4Address) {
                            val ipv4 = a.hostAddress ?: continue
                            if (!v4s.contains(ipv4)) v4s.add(ipv4)
                        }
                    }
                    hostHeader = if (uri.port != -1) "$host:${uri.port}" else host
                }
            } catch (_: Throwable) {
            }
            handler.post {
                if (g != generation || released) return@post
                ijkIps = v4s
                ijkIpIndex = 0
                ijkHostHeader = hostHeader
                prepareIjk(line, g)
            }
        }.start()
    }

    private fun prepareIjk(line: StreamLine, g: Int) {
        if (g != generation || released) return
        try {
            releaseIjk()
            val p = IjkMediaPlayer()
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 1L)
            // 弱线自适应缓冲：根据 weakLineLevel 动态选择 IJK 缓冲参数
            val ijkBuf = weakLineIjkBuffers()
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "packet-buffering", 1L)
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "infbuf", 1L)
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "max-buffer-size", ijkBuf[0])
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "max_cached_duration", ijkBuf[1])
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "min-frames", ijkBuf[2])
            // 弱网下尽量自动续连，降低源端短断流导致的整体重建开销。
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "reconnect", 1L)
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "reconnect_streamed", 1L)
            val useSoftDecode = settings.ijkSoftDecode || ijkForceSoftDecode
            if (useSoftDecode) {
                // 播放设置-IJK软解：关闭 MediaCodec 硬解，走 FFmpeg 软解
                p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec", 0L)
            } else {
                p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec", 1L)
                p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-auto-rotate", 1L)
                p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-handle-resolution-change", 1L)
            }
            p.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "start-on-prepared", 1L)
            val v = if (settings.muted) 0f else settings.playerVolume.coerceIn(0f, 1f)
            p.setVolume(v, v)
            p.setScreenOnWhilePlaying(true)
            p.setOnPreparedListener { mp ->
                if (g != generation) return@setOnPreparedListener
                // 已成功准备：取消“连接超时”，避免正常起播的流被超时误杀
                handler.removeCallbacks(timeoutRunnable)
                if (!backgroundPaused) {
                    try {
                        mp.start()
                    } catch (_: Throwable) {
                    }
                }
                handler.removeCallbacks(ijkReadyFallback)
                handler.postDelayed(ijkReadyFallback, 2500L)
            }
            p.setOnInfoListener { _, what, _ ->
                if (g == generation) {
                    when (what) {
                        IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> markReady()
                        IMediaPlayer.MEDIA_INFO_BUFFERING_START -> status = status.copy(buffering = true)
                        IMediaPlayer.MEDIA_INFO_BUFFERING_END -> status = status.copy(buffering = false)
                    }
                }
                false
            }
            p.setOnErrorListener { _, what, extra ->
                if (g == generation) {
                    Log.w(TAG, "ijk error $what/$extra")
                    onCoreFailure(g, "IJK", "IJK 错误 $what/$extra")
                }
                true
            }
            p.setOnCompletionListener {
                if (g == generation) onCoreFailure(g, "IJK", "播放结束")
            }
            p.setOnVideoSizeChangedListener { _, w, h, _, _ ->
                if (g == generation && w > 0 && h > 0) {
                    status = status.copy(resolution = resolutionLabel(w, h))
                }
            }
            ijk = p

            var url = line.url
            val headers = LinkedHashMap<String, String>()
            val ip = ijkIps.getOrNull(ijkIpIndex)
            if (ijkUseIpRoute && ip != null && ijkHostHeader != null && url.startsWith("http://", ignoreCase = true)) {
                try {
                    val u = URI(url)
                    url = URI(u.scheme, null, ip, u.port, u.path, u.query, u.fragment).toString()
                    // FFmpeg 3.4 只在自定义 headers 中检测 "\r\nHost: " 才跳过默认 IP Host；
                    // IJK 的 Java 层拼接格式为 key + ":" + value + "\r\n"，故借一个占位头带出 CRLF。
                    headers["X-Pad"] = "\r\nHost: ${ijkHostHeader}"
                } catch (_: Throwable) {
                }
            }
            Log.i(
                TAG,
                "ijk prepare line=${lineIndex + 1}/${lines.size} mode=${if (useSoftDecode) "SOFT" else "HARD"} route=" +
                    if (ijkUseIpRoute) "IPV4(${ijkIpIndex + 1}/${ijkIps.size.coerceAtLeast(1)})" else "DOMAIN"
            )
            headers.putAll(line.headers)
            // 部分 CDN 对默认播放器 UA 会限速/拒绝续传，统一补齐常见请求头以减少“秒开后降速卡顿”。
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                headers["User-Agent"] = UA
            }
            if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
                headers["Accept"] = "*/*"
            }
            if (headers.keys.none { it.equals("Connection", ignoreCase = true) }) {
                headers["Connection"] = "keep-alive"
            }
            if (headers.isEmpty()) {
                p.setDataSource(url)
            } else {
                p.setDataSource(context, Uri.parse(url), headers)
            }
            currentSurface?.let {
                try {
                    p.setSurface(it)
                } catch (_: Throwable) {
                }
            }
            p.prepareAsync()
            handler.postDelayed(timeoutRunnable, STARTUP_TIMEOUT_MS)
        } catch (t: Throwable) {
            onCoreFailure(g, "IJK", t.message ?: "创建失败")
        }
    }

    private fun onCoreFailure(g: Int, core: String, msg: String) {
        if (g != generation) return
        Log.w(TAG, "core failure core=$core msg=$msg line=${lineIndex + 1}/${lines.size} hadReady=$everReadyInPlay")
        if (msg == "播放结束") {
            // 点播/宣传片播放结束：不是可用直播源，撤销该线路的“成功源”记录（下次不为它白等片头）
            runCatching { onLineEnded?.invoke(lineIndex) }
        } else if (status.ready) {
            // 正常出过画面后遇到网络/卡顿/协议异常：说明该台有真实直播源，不记死台
            everLiveSource = true
        }
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(ijkReadyFallback)
        if (msg == "播放卡顿，自动重连" && stallReconnectCount < MAX_STALL_RECONNECT_SAME_LINE) {
            val line = lines.getOrNull(lineIndex)
            if (line != null) {
                stallReconnectCount++
                // 卡顿重连时升级弱线等级：保留上一轮检测到的弱线信息，用更大缓冲重建播放器
                if (weakLineLevel < 2) {
                    weakLineLevel = (weakLineLevel + 1).coerceAtMost(2)
                    weakLineRebuffered = false
                    Log.i(TAG, "weak line level upgraded to $weakLineLevel on stall reconnect")
                }
                Log.w(
                    TAG,
                    "stall reconnect line=${lineIndex + 1}/${lines.size} attempt=$stallReconnectCount/$MAX_STALL_RECONNECT_SAME_LINE core=$core weakLevel=$weakLineLevel"
                )
                when (core) {
                    "MEDIA3" -> startMedia3(line)
                    "IJK" -> startIjk(line)
                }
                return
            }
        }
        if (core == "IJK" && shouldRetryIjkWithSoftDecode(msg)) {
            val line = lines.getOrNull(lineIndex)
            if (line != null) {
                ijkForceSoftDecode = true
                val ng = ++generation
                status = PlaybackStatus(core = "IJK", buffering = true)
                Log.w(TAG, "ijk hard decode failed, retry with soft decode line=${lineIndex + 1}/${lines.size} msg=$msg")
                prepareIjk(line, ng)
                return
            }
        }
        if (core == "IJK" && shouldRetryIjkWithIpv4(msg) && !ijkUseIpRoute && ijkIps.isNotEmpty() && lines.getOrNull(lineIndex) != null) {
            ijkUseIpRoute = true
            ijkIpIndex = 0
            val ng = ++generation
            status = PlaybackStatus(core = "IJK", buffering = true)
            Log.w(TAG, "ijk domain route failed, fallback to ipv4 line=${lineIndex + 1}/${lines.size} totalIps=${ijkIps.size} msg=$msg")
            prepareIjk(lines[lineIndex], ng)
            return
        }
        // AUTO 模式下 Media3 失败：非 HLS 源仍降级 IJK 兜底（RTMP/FLV 等 Media3 不擅长的协议），
        // HLS (.m3u8/.m3u) 源则跳过 IJK 直接换线（实测 Media3 对 HLS 支持完善，
        // IJK 对同一条不可达/超时的 HLS 线路同样会失败，白等 12s+ 且增加 ANR 风险）。
        if (core == "MEDIA3" && settings.playerCore == "AUTO" && !ijkTried) {
            val line = lines.getOrNull(lineIndex)
            if (line != null && !isHlsUrl(line.url)) {
                ijkTried = true
                Log.i(TAG, "non-HLS source, fallback to IJK: ${line.url.take(80)}")
                startIjk(line)
                return
            }
            // HLS 源跳过 IJK，直接进入下一条线路轮询
            if (line != null) {
                Log.i(TAG, "HLS source, skip IJK fallback: line=${lineIndex + 1}/${lines.size}")
            }
        }
        // IPv4 多地址轮询：某个 CDN 节点不通时换下一个地址重试
        if (core == "IJK" && ijkUseIpRoute && msg != "无视频画面" && ijkIpIndex + 1 < ijkIps.size && lines.getOrNull(lineIndex) != null) {
            ijkIpIndex++
            handler.removeCallbacks(timeoutRunnable)
            val ng = ++generation
            status = PlaybackStatus(core = "IJK", buffering = true)
            prepareIjk(lines[lineIndex], ng)
            return
        }
        // 本轮线路轮询：从当前线路的下一条继续，到头回到第 0 条，直到全部线路都失败
        if (manualLineLocked) {
            Log.w(TAG, "line locked by user, stop auto line switching at line=${lineIndex + 1}/${lines.size} msg=$msg")
            status = status.copy(core = core, ready = false, buffering = false, error = msg)
            onAllFailed?.invoke(msg)
            return
        }
        linesTried++
        if (linesTried < lines.size) {
            startLine((lineIndex + 1) % lines.size)
            return
        }
        status = status.copy(core = core, ready = false, buffering = false, error = msg)
        onAllFailed?.invoke(msg)
    }

    private fun updateStats() {
        when (status.core) {
            "MEDIA3" -> {
                val p = media3 ?: return
                val vf = p.videoFormat
                val bitrate = (vf?.bitrate ?: 0).coerceAtLeast(0) / 1_000_000.0
                val buffered = p.bufferedPosition
                val now = System.currentTimeMillis()
                var speedKbps = status.speedKBps
                if (lastTick > 0 && now > lastTick) {
                    val delta = (buffered - lastBuffered).coerceAtLeast(0)
                    val dt = (now - lastTick).coerceAtLeast(1)
                    speedKbps = (delta / dt).toInt()
                    if (buffered < lastBuffered) speedKbps = 0
                }
                if (speedKbps > 0) lastDataFlowAtMs = now
                lastBuffered = buffered
                lastTick = now
                val pos = runCatching { p.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
                val liveOffset = runCatching {
                    val raw = p.currentLiveOffset
                    if (raw != C.TIME_UNSET && raw in 0L..SANE_LIVE_LIMIT_MS) raw else -1L
                }.getOrDefault(-1L)
                if (vf != null && vf.width > 0) {
                    status = status.copy(
                        bitrateMbps = bitrate,
                        speedKBps = speedKbps,
                        resolution = status.resolution.ifBlank { resolutionLabel(vf.width, vf.height) },
                        positionMs = pos,
                        bufferedMs = buffered.coerceAtLeast(0L),
                        liveOffsetMs = liveOffset
                    )
                } else {
                    status = status.copy(
                        bitrateMbps = bitrate,
                        speedKBps = speedKbps,
                        positionMs = pos,
                        bufferedMs = buffered.coerceAtLeast(0L),
                        liveOffsetMs = liveOffset
                    )
                }
            }
            "IJK" -> {
                val p = ijk ?: return
                try {
                    val speed = (p.tcpSpeed / 1024L).coerceAtLeast(0L).toInt()
                    val bitrate = p.bitRate.coerceAtLeast(0L) / 1000.0
                    val now = System.currentTimeMillis()
                    if (speed > 0) lastDataFlowAtMs = now
                    val res = if (p.videoWidth > 0 && p.videoHeight > 0) {
                        resolutionLabel(p.videoWidth, p.videoHeight)
                    } else status.resolution
                    val pos = runCatching { p.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
                    status = status.copy(
                        bitrateMbps = bitrate,
                        speedKBps = speed,
                        resolution = res,
                        positionMs = pos,
                        bufferedMs = -1L,
                        liveOffsetMs = -1L
                    )
                } catch (_: Throwable) {
                }
            }
        }
        // 统计本次线路的缓冲次数（false→true 记一次），用于判断线路是否稳定
        if (status.buffering && !lastBuffering) bufferingCount++
        lastBuffering = status.buffering
        // 弱线检测：通过滑动平均速率判断源质量，自动升级缓冲策略
        detectWeakLine()
        checkStall()
    }

    private fun hasMedia3Video(p: ExoPlayer): Boolean {
        val vf = p.videoFormat
        if (vf != null && vf.width > 0 && vf.height > 0) return true
        return p.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
    }

    private fun checkMedia3Ready(g: Int, p: ExoPlayer) {
        if (g != generation) return
        if (hasMedia3Video(p)) {
            markReady()
            return
        }
        // 部分音频流也会进入 READY：短暂确认仍无视频轨则按不可用处理，避免黑屏+有声被当成播放成功
        handler.postDelayed({
            if (g != generation || released) return@postDelayed
            if (hasMedia3Video(p)) markReady()
            else onCoreFailure(g, "MEDIA3", "无视频画面")
        }, 1000L)
    }

    private fun markReady() {
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(ijkReadyFallback)
        everReadyInPlay = true
        stallPos = -1L
        stallSince = 0L
        if (!status.ready || status.error != null || status.buffering) {
            status = status.copy(ready = true, buffering = false, error = null)
        }
    }

    /**
     * 弱线卡顿判定（双条件，固定方案，不再使用看门狗/纯超时判卡）：
     * 只有“持续处于缓冲状态 + 播放位置长时间不推进”才判为卡死。
     * 两个条件缺一不可，避免两类误伤：
     *  - 单看 currentPosition 停滞：直播流（FLV/直播边缘 HLS）position 本就停滞，会误杀正常播放；
     *  - 单看 bufferedPosition 增长：弱网线路 bpos 缓慢增长却画面定格几十秒，会漏判真卡死。
     * 正常播放（buffering=false）一律不计时；一旦进入缓冲且 position 卡住超过阈值即自动重连换线。
     */
    private fun checkStall() {
        if (released || backgroundPaused || !status.ready || status.error != null) return
        if (!status.buffering) {
            stallPos = -1L
            stallSince = 0L
            return
        }
        val pos: Long = when (status.core) {
            "MEDIA3" -> media3?.currentPosition ?: return
            "IJK" -> try { ijk?.currentPosition ?: return } catch (_: Throwable) { return }
            else -> return
        }
        val now = System.currentTimeMillis()
        if (stallPos < 0L || pos > stallPos + 50L) {
            // 缓冲期间播放位置仍在推进（边播边缓冲）→ 正常，重置
            stallPos = pos
            stallSince = now
        } else if (stallSince == 0L) {
            stallSince = now
        }
        // 时移 seek 后的缓冲宽限期：直播 HLS seek 后需等新分片/播放列表刷新，position 暂时停在目标属正常；
        // 4.5 秒仍未推进则主动回到直播边缘恢复一次，避免直接把正常时移操作误判成卡顿并换线/降级。
        if (now < seekGraceUntilMs) {
            if (!seekRecovered && now - stallSince >= SEEK_RECOVER_MS && status.core == "MEDIA3") {
                seekRecovered = true
                val p = media3
                if (p != null) {
                    Log.w(TAG, "seek buffering, recover to live line=${lineIndex + 1}/${lines.size} pos=$pos")
                    try {
                        p.seekToDefaultPosition()
                        if (!p.playWhenReady) p.playWhenReady = true
                    } catch (_: Throwable) {
                    }
                    stallPos = -1L
                    stallSince = 0L
                    seekGraceUntilMs = now + SEEK_GRACE_MS
                }
            }
            return
        }
        val hasRecentDataFlow = lastDataFlowAtMs > 0L && (now - lastDataFlowAtMs) <= STALL_DATA_FLOW_WINDOW_MS
        // 弱线模式下拉长卡顿判定阈值：有数据流入的弱线应给更多缓冲时间
        val baseStallTimeout = when {
            manualLineLocked && hasRecentDataFlow -> STALL_TIMEOUT_LOCKED_LINE_WITH_DATA_MS
            hasRecentDataFlow -> STALL_TIMEOUT_WITH_DATA_MS
            else -> STALL_TIMEOUT_MS
        }
        val bufLevel = effectiveBufferLevel()
        val stallTimeout = when (bufLevel) {
            1 -> (baseStallTimeout * 1.5).toLong().coerceAtLeast(WEAK_LINE_STALL_TIMEOUT_L1_MS)
            2 -> (baseStallTimeout * 2.0).toLong().coerceAtLeast(WEAK_LINE_STALL_TIMEOUT_L2_MS)
            else -> baseStallTimeout
        }
        if (now - stallSince >= stallTimeout) {
            Log.w(
                TAG,
                "buffering stalled core=${status.core} pos=$pos line=${lineIndex + 1}/${lines.size} count=${bufferingCount} " +
                    "speed=${status.speedKBps}KB/s recentData=$hasRecentDataFlow locked=$manualLineLocked timeoutMs=$stallTimeout"
            )
            onCoreFailure(generation, status.core, "播放卡顿，自动重连")
        }
    }

    /** IJK 网络类失败（超时 / IO）先走 IPv4 直连轮询，避免直接切下一条线路。 */
    private fun shouldRetryIjkWithIpv4(msg: String): Boolean {
        if (msg == "无视频画面" || msg == "播放结束") return false
        if (msg == "连接超时" || msg == "播放卡顿，自动重连") return true
        if (!msg.startsWith("IJK 错误")) return false
        return msg.contains("/-1004") || msg.contains("/-110") || msg.contains("/-1001") || msg.contains("/-1000")
    }

    /** IJK 硬解异常优先同线切软解重试一次，避免误判成整条线路不可用。 */
    private fun shouldRetryIjkWithSoftDecode(msg: String): Boolean {
        if (settings.ijkSoftDecode || ijkForceSoftDecode) return false
        if (!msg.startsWith("IJK 错误")) return false
        return !shouldRetryIjkWithIpv4(msg)
    }

    // ── 弱线路自适应缓冲：检测与参数选择 ──

    /**
     * 弱线检测逻辑（每秒在 updateStats 中调用）：
     * 1. 更新滑动平均下载速率（指数移动平均，α=0.3）
     * 2. 已出画面且正在缓冲（buffering=true）时，检查平均速率是否低于阈值
     * 3. 缓冲次数达到阈值时升级弱线等级
     * 4. 升级后标记需要重建播放器（用更大缓冲参数）
     */
    private fun detectWeakLine() {
        // 用户手动选择了固定缓冲模式（非 AUTO）时，不需要自动检测和动态升级
        if (settings.bufferMode != "AUTO") return
        if (!status.ready && !everReadyInPlay) return
        // 更新滑动平均速率
        val speed = status.speedKBps.toDouble()
        avgSpeedKBps = if (avgSpeedKBps <= 0.0) speed else avgSpeedKBps * 0.7 + speed * 0.3

        val shouldUpgrade = when (weakLineLevel) {
            0 -> {
                // 正常模式 → 弱线模式：缓冲次数 ≥2 且平均速率低于阈值
                bufferingCount >= WEAK_LINE_DETECT_REBUF_COUNT &&
                    avgSpeedKBps > 0.0 && avgSpeedKBps < WEAK_LINE_SPEED_THRESHOLD_KBPS
            }
            1 -> {
                // 弱线模式 → 极弱线模式：缓冲次数 ≥4 或速率极低
                bufferingCount >= WEAK_LINE_DETECT_REBUF_COUNT * 2 ||
                    (avgSpeedKBps > 0.0 && avgSpeedKBps < WEAK_LINE_SPEED_THRESHOLD_KBPS / 2)
            }
            else -> false
        }
        if (shouldUpgrade) {
            weakLineLevel = (weakLineLevel + 1).coerceAtMost(2)
            weakLineRebuffered = false
            Log.i(
                TAG,
                "weak line detected: level=$weakLineLevel avgSpeed=${avgSpeedKBps.toInt()}KB/s " +
                    "bufCount=$bufferingCount line=${lineIndex + 1}/${lines.size}"
            )
        }
        // 弱线模式已激活但尚未用新参数重建播放器：在缓冲状态下触发重建（带冷却期）
        val nowMs = System.currentTimeMillis()
        if (weakLineLevel > 0 && !weakLineRebuffered && status.buffering && everReadyInPlay
            && (nowMs - weakLineLastRebuildAtMs) >= WEAK_LINE_REBUILD_COOLDOWN_MS
        ) {
            weakLineRebuffered = true
            weakLineLastRebuildAtMs = nowMs
            val line = this.lines.getOrNull(lineIndex) ?: return
            Log.i(
                TAG,
                "rebuilding player with weak line buffers: level=$weakLineLevel core=${status.core} " +
                    "line=${lineIndex + 1}/${this.lines.size} avgSpeed=${avgSpeedKBps.toInt()}KB/s"
            )
            when (status.core) {
                "MEDIA3" -> startMedia3(line)
                "IJK" -> startIjk(line)
            }
        }
    }


    /**
     * 根据缓冲模式返回 Media3 缓冲参数 [minBuffer, maxBuffer, playbackBuffer, rebufferBuffer]
     * 用户设置优先：NORMAL/WEAK/VERY_WEAK 直接使用对应参数；AUTO 由自适应检测决定。
     */
    private fun weakLineMedia3Buffers(): IntArray {
        val level = effectiveBufferLevel()
        return when (level) {
            1 -> intArrayOf(
                WEAK_L1_MEDIA3_MIN_BUFFER_MS,
                WEAK_L1_MEDIA3_MAX_BUFFER_MS,
                WEAK_L1_MEDIA3_BUFFER_FOR_PLAYBACK_MS,
                WEAK_L1_MEDIA3_BUFFER_FOR_REBUFFER_MS
            )
            2 -> intArrayOf(
                WEAK_L2_MEDIA3_MIN_BUFFER_MS,
                WEAK_L2_MEDIA3_MAX_BUFFER_MS,
                WEAK_L2_MEDIA3_BUFFER_FOR_PLAYBACK_MS,
                WEAK_L2_MEDIA3_BUFFER_FOR_REBUFFER_MS
            )
            else -> intArrayOf(
                MEDIA3_MIN_BUFFER_MS,
                MEDIA3_MAX_BUFFER_MS,
                MEDIA3_BUFFER_FOR_PLAYBACK_MS,
                MEDIA3_BUFFER_FOR_REBUFFER_MS
            )
        }
    }

    /**
     * 根据缓冲模式返回 IJK 缓冲参数 [maxBufferBytes, maxCachedDurationMs, minFrames]
     */
    private fun weakLineIjkBuffers(): LongArray {
        val level = effectiveBufferLevel()
        return when (level) {
            1 -> longArrayOf(
                WEAK_L1_IJK_MAX_BUFFER_BYTES,
                WEAK_L1_IJK_MAX_CACHED_DURATION_MS,
                WEAK_L1_IJK_MIN_FRAMES
            )
            2 -> longArrayOf(
                WEAK_L2_IJK_MAX_BUFFER_BYTES,
                WEAK_L2_IJK_MAX_CACHED_DURATION_MS,
                WEAK_L2_IJK_MIN_FRAMES
            )
            else -> longArrayOf(
                IJK_MAX_BUFFER_BYTES,
                IJK_MAX_CACHED_DURATION_MS,
                IJK_MIN_FRAMES
            )
        }
    }

    /**
     * 生效的缓冲等级：用户手动设置优先，AUTO 模式下由自适应检测决定。
     * - AUTO：weakLineLevel（0/1/2，自适应检测动态升级）
     * - NORMAL：强制 0（标准快速起播）
     * - WEAK：强制 1（大缓冲，适合慢源）
     * - VERY_WEAK：强制 2（最大缓冲，适合极慢源）
     */
    private fun effectiveBufferLevel(): Int = when (settings.bufferMode) {
        "NORMAL" -> 0
        "WEAK" -> 1
        "VERY_WEAK" -> 2
        else -> weakLineLevel  // AUTO：由自适应检测决定
    }

    /** HLS 源判定：URL 路径以 .m3u8 / .m3u 结尾（忽略查询参数） */
    private fun isHlsUrl(url: String): Boolean {
        val path = try { URI(url).path?.lowercase().orEmpty() } catch (_: Throwable) { url.lowercase() }
        return path.endsWith(".m3u8") || path.endsWith(".m3u")
    }

    private fun resolutionLabel(w: Int, h: Int): String {
        val shortSide = minOf(w, h)
        return when {
            shortSide >= 1080 -> "FHD"
            shortSide >= 720 -> "HD"
            shortSide >= 480 -> "SD"
            shortSide > 0 -> "LD"
            else -> ""
        }
    }

    private fun releaseMedia3() {
        try {
            media3?.release()
        } catch (_: Throwable) {
        }
        media3 = null
    }

    private fun releaseIjk() {
        val p = ijk ?: return
        ijk = null
        // IJK 的 reset() 会在 native 层等 FFmpeg 读线程退出：线路连不上时可能阻塞 10 秒以上，
        // 在主线程调用会触发 ANR（Input dispatching timed out）。改为后台线程释放，主线程只解除引用。
        try {
            ijkReleaseExecutor.execute {
                runCatching { p.setSurface(null) }
                runCatching { p.reset() }
                runCatching { p.release() }
            }
        } catch (_: Throwable) {
            runCatching { p.release() }
        }
    }

    fun release() {
        released = true
        activeControllers.remove(this)
        generation++
        handler.removeCallbacksAndMessages(null)
        releaseMedia3()
        releaseIjk()
        currentSurface = null
        status = PlaybackStatus()
    }

    companion object {
        /** 当前进程中存活的控制器，用于退出应用/应用退后台时统一静音释放 */
        private val activeControllers: MutableSet<LivePlayerController> =
            Collections.newSetFromMap(ConcurrentHashMap<LivePlayerController, Boolean>())

        fun pauseAllForBackground() {
            activeControllers.toList().forEach { runCatching { it.pauseForBackground() } }
        }

        fun releaseAll() {
            activeControllers.toList().forEach { runCatching { it.release() } }
        }

        private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        const val UA = "Mozilla/5.0 (Linux; Android TV) YuanZhiBoTV/1.0"
        // 旧 IJK 实例专用释放线程池：某个 reset 卡住也不会挡住后续释放，更不会占用主线程
        private val ijkReleaseExecutor = Executors.newCachedThreadPool { r ->
            Thread(r, "ijk-release").apply { isDaemon = true }
        }
        private const val TAG = "LivePlayer"
        private const val STARTUP_TIMEOUT_MS = 12_000L
        private const val STALL_TIMEOUT_MS = 12_000L
        private const val STALL_TIMEOUT_WITH_DATA_MS = 22_000L
        private const val STALL_TIMEOUT_LOCKED_LINE_WITH_DATA_MS = 45_000L
        private const val STALL_DATA_FLOW_WINDOW_MS = 8_000L
        // 弱线容忍：同一条线路允许多次“卡顿后原线重连”，避免轻度抖动就立刻切下一条源。
        private const val MAX_STALL_RECONNECT_SAME_LINE = 2
        private const val MEDIA3_MIN_BUFFER_MS = 30_000
        private const val MEDIA3_MAX_BUFFER_MS = 60_000
        private const val MEDIA3_BUFFER_FOR_PLAYBACK_MS = 2_500
        private const val MEDIA3_BUFFER_FOR_REBUFFER_MS = 6_000
        private const val IJK_MAX_BUFFER_BYTES = 8L * 1024L * 1024L
        private const val IJK_MAX_CACHED_DURATION_MS = 30_000L
        private const val IJK_MIN_FRAMES = 100L
        private const val SEEK_GRACE_MS = 8_000L
        private const val SEEK_RECOVER_MS = 4_500L
        private const val SEEK_MERGE_MS = 700L
        private const val SEEK_EDGE_MARGIN_MS = 1_500L
        private const val SANE_LIVE_LIMIT_MS = 12L * 3600L * 1000L

        // ── 弱线路自适应缓冲常量 ──
        // 弱线检测阈值
        private const val WEAK_LINE_SPEED_THRESHOLD_KBPS = 50.0  // 平均速率低于此值视为弱线（KB/s）
        private const val WEAK_LINE_DETECT_REBUF_COUNT = 2       // 缓冲次数达到此值触发 Level 1
        private const val WEAK_LINE_REBUILD_COOLDOWN_MS = 10_000L  // 重建冷却 10 秒

        // Level 1 弱线模式 - Media3 缓冲（加大到正常的 2 倍）
        private const val WEAK_L1_MEDIA3_MIN_BUFFER_MS = 60_000       // 60s 最小缓冲
        private const val WEAK_L1_MEDIA3_MAX_BUFFER_MS = 120_000      // 120s 最大缓冲
        private const val WEAK_L1_MEDIA3_BUFFER_FOR_PLAYBACK_MS = 8_000  // 8s 起播前缓冲
        private const val WEAK_L1_MEDIA3_BUFFER_FOR_REBUFFER_MS = 15_000 // 15s 再缓冲阈值

        // Level 2 极弱线模式 - Media3 缓冲（最大限度容忍）
        private const val WEAK_L2_MEDIA3_MIN_BUFFER_MS = 120_000      // 120s 最小缓冲
        private const val WEAK_L2_MEDIA3_MAX_BUFFER_MS = 240_000      // 240s 最大缓冲（4分钟）
        private const val WEAK_L2_MEDIA3_BUFFER_FOR_PLAYBACK_MS = 15_000 // 15s 起播前缓冲
        private const val WEAK_L2_MEDIA3_BUFFER_FOR_REBUFFER_MS = 25_000 // 25s 再缓冲阈值

        // Level 1 弱线模式 - IJK 缓冲
        private const val WEAK_L1_IJK_MAX_BUFFER_BYTES = 16L * 1024L * 1024L  // 16MB
        private const val WEAK_L1_IJK_MAX_CACHED_DURATION_MS = 60_000L         // 60s
        private const val WEAK_L1_IJK_MIN_FRAMES = 200L

        // Level 2 极弱线模式 - IJK 缓冲
        private const val WEAK_L2_IJK_MAX_BUFFER_BYTES = 32L * 1024L * 1024L  // 32MB
        private const val WEAK_L2_IJK_MAX_CACHED_DURATION_MS = 120_000L        // 120s
        private const val WEAK_L2_IJK_MIN_FRAMES = 300L

        // 弱线模式下的卡顿判定最小阈值（即使基础阈值较低，弱线也不会低于此值）
        private const val WEAK_LINE_STALL_TIMEOUT_L1_MS = 30_000L   // 30s
        private const val WEAK_LINE_STALL_TIMEOUT_L2_MS = 60_000L   // 60s
    }
}
