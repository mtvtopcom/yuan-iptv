package com.hongtv.tv.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.hongtv.tv.AppViewModel
import com.hongtv.tv.push.PushServer
import kotlinx.coroutines.delay

/**
 * 首页「推送」：电视开一个局域网小服务并显示二维码/地址，
 * 手机或电脑在同一 Wi-Fi 下打开网页，粘贴订阅地址、上传文件或粘贴播放列表文本，
 * 电视收到后自动新增订阅源、设为当前源并加载频道。
 */
@Composable
fun PushScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenChannels: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    BackHandler { onBack() }

    var serverUrl by remember { mutableStateOf<String?>(null) }
    var serverError by remember { mutableStateOf<String?>(null) }
    var acceptedId by remember { mutableStateOf<String?>(null) }
    var visitIp by remember { mutableStateOf<String?>(null) }
    var tlsWarn by remember { mutableStateOf(false) }

    val backFocus = remember { FocusRequester() }
    val openFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        backFocus.requestFocusWhenReady()
    }

    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val server = PushServer(
            onPush = { payload ->
                main.post {
                    // 收到手机推送：新增订阅源并设为当前源（加载为异步，界面下方显示进度/结果）
                    val sub = vm.addPushedSubscription(payload.name, payload.url, payload.content)
                    if (sub != null) acceptedId = sub.id
                }
            },
            onVisit = { ip ->
                main.post { visitIp = ip }
            },
            onTls = {
                main.post { tlsWarn = true }
            }
        )
        try {
            val port = server.start()
            val ip = PushServer.findLanIp()
            serverUrl = "http://${ip ?: "127.0.0.1"}:$port"
        } catch (t: Throwable) {
            serverError = t.message ?: "无法启动局域网服务"
        }
        onDispose {
            main.removeCallbacksAndMessages(null)
            server.stop()
        }
    }

    val subnetHint = remember(serverUrl) {
        serverUrl?.let { u ->
            Regex("//(\\d+\\.\\d+\\.\\d+)\\.").find(u)?.groupValues?.getOrNull(1)?.let { "$it.x" }
        } ?: "与电视相同网段"
    }
    val pushed = acceptedId?.let { id -> vm.subscriptions.firstOrNull { it.id == id } }
    val activeIsPushed = pushed != null && vm.activeSubId == pushed.id
    val pushError = if (pushed != null && activeIsPushed && !vm.loading && pushed.lastUpdated == 0L) vm.loadError else null
    val pushDone = pushed != null && activeIsPushed && pushed.lastUpdated > 0L && !vm.loading

    LaunchedEffect(pushDone) {
        if (pushDone) {
            delay(160)
            runCatching { openFocus.requestFocus() }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvPill("← 返回", onClick = onBack, modifier = Modifier.focusRequester(backFocus))
            Text("推送", fontSize = 21.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.weight(1f))
            Text("手机 / 电脑上传直播源地址或文件", fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 左：二维码 + 访问地址
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surface)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val url = serverUrl
                if (url != null) {
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        QrCodeView(content = url, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        url,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "手机或电脑连接同一 Wi-Fi，扫码或输入上方地址打开推送网页",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                } else if (serverError != null) {
                    Text("局域网服务启动失败", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.error)
                    Spacer(Modifier.height(6.dp))
                    Text(serverError ?: "", fontSize = 13.sp, color = colors.onSurfaceVariant)
                } else {
                    CircularProgressIndicator(color = colors.primary, strokeWidth = 3.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("正在启动局域网服务…", fontSize = 13.sp, color = colors.onSurfaceVariant)
                }
            }

            // 右：步骤 + 推送状态
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surface)
                    .padding(18.dp)
            ) {
                Text("把直播源推到电视", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                Spacer(Modifier.height(8.dp))
                PushStep("1", "手机或电脑连接与电视相同的 Wi-Fi")
                PushStep("2", "扫码或浏览器输入左侧地址，打开推送网页")
                PushStep("3", "粘贴订阅地址，或上传 / 粘贴 .m3u / .m3u8 / .txt 等播放列表")
                PushStep("4", "点「推送到电视」，电视自动添加并切换到该源")
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.outlineVariant.copy(alpha = 0.45f))
                )
                Spacer(Modifier.height(10.dp))

                when {
                    pushDone && pushed != null -> {
                        Text(
                            "已接收：${pushed.name}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF1F8A5B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${pushed.groupCount} 个分组 · ${pushed.channelCount} 个频道 · 已设为当前源",
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvPill(
                                text = "查看频道",
                                onClick = onOpenChannels,
                                primary = true,
                                modifier = Modifier.focusRequester(openFocus)
                            )
                            TvPill(text = "返回首页", onClick = onBack)
                        }
                    }

                    pushed != null && activeIsPushed && !vm.loading && pushError != null -> {
                        Text(
                            "「${pushed.name}」加载失败",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.error
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            pushError,
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("请检查地址后在手机上重新推送，或仍用左侧网页再试一次", fontSize = 12.sp, color = colors.onSurfaceVariant)
                    }

                    pushed != null && activeIsPushed -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                color = colors.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "正在加载「${pushed.name}」的频道…",
                                fontSize = 14.sp,
                                color = colors.onSurface
                            )
                        }
                    }

                    else -> {
                        Text(
                            if (visitIp != null) "已检测到手机访问（$visitIp）" else "等待推送…",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (visitIp != null) colors.primary else colors.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (visitIp != null) "网页已打开，等待在手机上提交直播源地址…"
                            else "保持本页打开：收到推送后会自动切换到新的直播源",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                if (tlsWarn) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "检测到手机用 https:// 访问（浏览器自动升级）。请在手机浏览器手动输入 http:// 地址，不要加 s。",
                        fontSize = 12.sp,
                        color = colors.error,
                        lineHeight = 17.sp
                    )
                }
                if (!pushDone && pushed == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "打不开网页？手机与电视需连同一个 Wi-Fi，手机 WLAN 详情里的 IP 需属于 $subnetHint 网段；临时关闭手机流量、VPN、代理与加速器，并在手机浏览器手动输入左侧 http:// 地址。",
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant.copy(alpha = 0.8f),
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun PushStep(index: String, text: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(index, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = colors.onPrimaryContainer)
        }
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.sp, color = colors.onSurfaceVariant, lineHeight = 18.sp)
    }
}

@Composable
internal fun QrCodeView(content: String, modifier: Modifier = Modifier) {
    val matrix = remember(content) {
        runCatching {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 0,
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
            )
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        }.getOrNull()
    }
    Canvas(modifier = modifier) {
        drawRect(Color.White)
        val m = matrix ?: return@Canvas
        val cell = minOf(size.width / m.width, size.height / m.height)
        val ox = (size.width - cell * m.width) / 2f
        val oy = (size.height - cell * m.height) / 2f
        val ink = Color(0xFF14141C)
        for (y in 0 until m.height) {
            var x = 0
            while (x < m.width) {
                if (m[x, y]) {
                    val start = x
                    while (x < m.width && m[x, y]) x++
                    drawRect(
                        color = ink,
                        topLeft = Offset(ox + start * cell, oy + y * cell),
                        size = Size((x - start) * cell + 0.3f, cell + 0.3f)
                    )
                } else {
                    x++
                }
            }
        }
    }
}
