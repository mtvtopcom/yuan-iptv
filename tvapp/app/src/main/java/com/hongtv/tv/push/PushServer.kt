package com.hongtv.tv.push

import android.util.Log
import com.hongtv.tv.data.M3uParser
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class PushPayload(
    val name: String,
    val url: String? = null,
    val content: String? = null
)

/**
 * 电视端局域网推送服务：
 * - 仅在「推送」页面打开期间启动，离开页面即关闭；
 * - GET / 提供手机端推送网页（粘贴订阅地址、上传本地文件或粘贴播放列表文本）；
 * - POST /api/push 接收 JSON {name, url} 或 {name, content, filename}，校验后回调 [onPush]。
 * 纯 Java ServerSocket 实现，不引入额外 HTTP 库；无鉴权，仅面向家庭局域网使用。
 */
class PushServer(
    private val onPush: (PushPayload) -> Unit,
    private val onVisit: ((String) -> Unit)? = null,
    private val onTls: (() -> Unit)? = null
) {

    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private var announcerSocket: DatagramSocket? = null
    private val seenClients = ConcurrentHashMap<String, Long>()
    @Volatile
    private var running = false
    @Volatile
    private var announcing = false

    val port: Int get() = serverSocket?.localPort ?: 0

    /** 启动并返回实际监听端口；10592 被占用时顺序尝试后面几个端口，最后退回系统分配 */
    fun start(): Int {
        val ss = bindAnyPort()
        serverSocket = ss
        running = true
        val pool = Executors.newCachedThreadPool()
        executor = pool
        Thread({ acceptLoop(ss, pool) }, "push-server-accept").apply {
            isDaemon = true
            start()
        }
        startAnnouncer(ss.localPort)
        return ss.localPort
    }

    fun stop() {
        running = false
        announcing = false
        runCatching { announcerSocket?.close() }
        announcerSocket = null
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        try {
            executor?.shutdownNow()
        } catch (_: Throwable) {
        }
        executor = null
    }

    /**
     * 局域网主动邻居通告：
     * 部分路由器/电视 Wi-Fi 组合下，手机端对电视 IP 的 ARP 会长时间停留在 FAILED
     * （手机主动发 ARP 请求得不到及时响应），导致手机扫二维码后打不开 http://<电视IP>:10592，
     * 而电视主动访问手机却是通的；多台手机会同时中招。
     * 广播帧不会让手机刷新单播 ARP 条目，且 Android 应用沙箱无法读取 /proc/net/arp，
     * 因此推送页打开期间，电视主动向同网段逐个发单播 UDP 小包（首次立即全扫一轮，
     * 之后每 10 秒一轮；已访问过的手机每 2 秒定向保活）。
     * 手机内核收到来自电视 IP 的单播帧后会自动学习/刷新 IP→MAC，
     * 随后打开推送页即可直接二层转发，不再卡在 ARP 请求上。
     */
    private fun startAnnouncer(httpPort: Int) {
        val sock = try {
            DatagramSocket().also {
                it.broadcast = true
                announcerSocket = it
            }
        } catch (t: Throwable) {
            Log.w(TAG, "announcer socket failed: ${t.message}")
            return
        }
        announcing = true
        Thread({
            val payload = "YUANZHIBO-TV-PUSH|$httpPort".toByteArray(Charsets.US_ASCII)
            var lastFullScan = 0L
            while (announcing) {
                try {
                    val selfIp = findLanIp()
                    if (selfIp != null) {
                        val now = System.currentTimeMillis()
                        // 已访问过的客户端每轮定向单播保活（60 秒内活跃）
                        val recent = seenClients.entries
                            .filter { now - it.value < 60_000L }
                            .map { it.key }
                        for (ip in recent) {
                            if (!announcing) break
                            sendUdp(sock, ip, payload)
                        }
                        // 首次立即全子网单播，之后每 10 秒一轮，覆盖尚未访问过电视的手机
                        if (lastFullScan == 0L || now - lastFullScan >= 10_000L) {
                            announceSubnet(sock, selfIp, payload)
                            lastFullScan = now
                        }
                    }
                } catch (_: Throwable) {
                }
                try {
                    Thread.sleep(2000L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "push-announcer").apply {
            isDaemon = true
            start()
        }
    }

    private fun sendUdp(sock: DatagramSocket, ip: String, payload: ByteArray) {
        try {
            sock.send(DatagramPacket(payload, payload.size, InetAddress.getByName(ip), ANNOUNCE_PORT))
        } catch (_: Throwable) {
        }
    }

    private fun announceSubnet(sock: DatagramSocket, selfIp: String, payload: ByteArray) {
        val octets = selfIp.split('.')
        if (octets.size != 4) return
        val prefix = "${octets[0]}.${octets[1]}.${octets[2]}."
        val selfLast = octets[3].toIntOrNull() ?: return
        for (host in 1..254) {
            if (!announcing) break
            if (host == selfLast) continue
            sendUdp(sock, prefix + host, payload)
        }
    }

    private fun bindAnyPort(): ServerSocket {
        val candidates = (PREFERRED_PORT..PREFERRED_PORT + 8).toList() + listOf(0)
        var last: Throwable? = null
        for (p in candidates) {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(p))
                return ss
            } catch (t: Throwable) {
                last = t
            }
        }
        throw IllegalStateException("无法绑定局域网端口：${last?.message ?: "未知错误"}")
    }

    private fun acceptLoop(ss: ServerSocket, pool: ExecutorService) {
        while (running && !ss.isClosed) {
            try {
                val client = ss.accept()
                pool.execute { handleSocket(client) }
            } catch (t: Throwable) {
                if (running) Log.w(TAG, "accept failed: ${t.message}")
            }
        }
    }

    private fun handleSocket(client: Socket) {
        try {
            client.use { socket ->
                socket.soTimeout = 8000
                val input = java.io.BufferedInputStream(socket.getInputStream())
                val output = socket.getOutputStream()
                val remoteIp = socket.inetAddress?.hostAddress ?: "?"
                if (remoteIp != "?") seenClients[remoteIp] = System.currentTimeMillis()

                // TLS ClientHello：说明对方用 https:// 打开了（浏览器 HTTPS 自动升级 / 扫码工具改写），
                // 直接关闭并通知界面给出改用 http:// 的提示，避免白等 8 秒。
                input.mark(1)
                val firstByte = input.read()
                if (firstByte == 0x16) {
                    Log.w(TAG, "TLS request from $remoteIp (https not supported)")
                    runCatching { onTls?.invoke() }
                    return
                }
                input.reset()

                val headerBytes = readHeaderBytes(input) ?: return
                val lines = String(headerBytes, Charsets.ISO_8859_1).split("\r\n")
                val requestLine = lines.firstOrNull().orEmpty()
                val parts = requestLine.split(" ")
                if (parts.size < 2) {
                    Log.w(TAG, "bad request from $remoteIp: $requestLine")
                    respond(output, 400, "application/json; charset=utf-8", jsonError("Invalid request"))
                    return
                }
                val method = parts[0].uppercase(Locale.ROOT)
                val path = parts[1].substringBefore('?')
                val userAgent = lines.firstOrNull { it.startsWith("User-Agent:", ignoreCase = true) }
                    ?.substringAfter(':')?.trim()?.take(120).orEmpty()
                Log.i(TAG, "$method $path from $remoteIp ua=$userAgent")
                var contentLength = 0
                for (i in 1 until lines.size) {
                    val idx = lines[i].indexOf(':')
                    if (idx <= 0) continue
                    val key = lines[i].substring(0, idx).trim().lowercase(Locale.ROOT)
                    if (key == "content-length") {
                        contentLength = lines[i].substring(idx + 1).trim().toIntOrNull() ?: 0
                    }
                }
                if (contentLength < 0) contentLength = 0
                if (contentLength > MAX_BODY_BYTES) {
                    respond(output, 413, "application/json; charset=utf-8", jsonError("内容过大（上限 4MB）"))
                    return
                }
                val body = if (contentLength > 0) readExactly(input, contentLength) else ByteArray(0)

                when {
                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        runCatching { onVisit?.invoke(remoteIp) }
                        respond(output, 200, "text/html; charset=utf-8", PAGE_HTML.toByteArray(Charsets.UTF_8))
                    }

                    method == "GET" && path == "/favicon.ico" ->
                        respond(output, 204, "image/x-icon", ByteArray(0))

                    method == "POST" && path == "/api/push" ->
                        handlePush(body, output)

                    else ->
                        respond(output, 404, "application/json; charset=utf-8", jsonError("Not found"))
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "handleSocket failed: ${t.message}")
        }
    }

    private fun handlePush(body: ByteArray, output: java.io.OutputStream) {
        val obj = try {
            JSONObject(String(body, Charsets.UTF_8))
        } catch (_: Throwable) {
            respond(output, 400, "application/json; charset=utf-8", jsonError("请求格式错误"))
            return
        }
        val rawName = obj.optString("name").trim()
        val url = obj.optString("url").trim()
        val content = obj.optString("content").removePrefix("\uFEFF")
        val filename = obj.optString("filename").trim()

        when {
            url.isNotEmpty() -> {
                if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                    respond(output, 400, "application/json; charset=utf-8", jsonError("订阅地址需以 http:// 或 https:// 开头"))
                    return
                }
                val host = runCatching { URI(url).host }.getOrNull().orEmpty()
                val finalName = rawName.ifBlank { host.ifBlank { defaultName() } }.take(30)
                notify(PushPayload(finalName, url = url))
                respond(output, 200, "application/json; charset=utf-8", jsonOk(finalName))
            }

            content.isNotBlank() -> {
                // 按内容识别格式，不再限定扩展名或 #EXTM3U 头
                val parsed = runCatching { M3uParser.parse("probe", content) }.getOrDefault(emptyList())
                if (parsed.isEmpty()) {
                    respond(output, 400, "application/json; charset=utf-8", jsonError("未识别到可播放的直播源（支持 M3U/M3U8/TXT/PLS/XSPF/ASX 等格式）"))
                    return
                }
                val baseName = filename.substringBeforeLast('.').trim()
                val finalName = rawName.ifBlank { baseName.ifBlank { defaultName() } }.take(30)
                notify(PushPayload(finalName, content = content))
                respond(output, 200, "application/json; charset=utf-8", jsonOk(finalName))
            }

            else -> respond(output, 400, "application/json; charset=utf-8", jsonError("请填写订阅地址、上传播放列表文件或粘贴直播源文本"))
        }
    }

    private fun notify(payload: PushPayload) {
        try {
            onPush(payload)
        } catch (t: Throwable) {
            Log.w(TAG, "onPush failed: ${t.message}")
        }
    }

    private fun defaultName(): String =
        "推送源 " + SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date())

    private fun readHeaderBytes(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var b1 = -1
        var b2 = -1
        var b3 = -1
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) {
                return if (out.size() == 0) null else out.toByteArray()
            }
            out.write(b)
            if (b1 == '\r'.code && b2 == '\n'.code && b3 == '\r'.code && b == '\n'.code) {
                return out.toByteArray()
            }
            b1 = b2
            b2 = b3
            b3 = b
        }
        return null
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray {
        val data = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = input.read(data, off, length - off)
            if (n < 0) break
            off += n
        }
        return if (off == length) data else data.copyOf(off)
    }

    private fun respond(output: java.io.OutputStream, code: Int, contentType: String, body: ByteArray) {
        val reason = when (code) {
            200 -> "OK"
            204 -> "No Content"
            400 -> "Bad Request"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            else -> "Error"
        }
        val date = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("GMT") }
            .format(Date())
        val head = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Date: ").append(date).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun jsonOk(name: String): ByteArray =
        JSONObject().put("ok", true).put("name", name).toString().toByteArray(Charsets.UTF_8)

    private fun jsonError(message: String): ByteArray =
        JSONObject().put("ok", false).put("message", message).toString().toByteArray(Charsets.UTF_8)

    companion object {
        private const val TAG = "PushServer"
        const val PREFERRED_PORT = 10592
        private const val ANNOUNCE_PORT = 10593
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 4 * 1024 * 1024

        /** 取电视在局域网中的 IPv4 地址（优先 Wi-Fi / 有线网卡） */
        fun findLanIp(): String? {
            return try {
                val candidates = ArrayList<Pair<String, String>>()
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
                for (nif in Collections.list(ifaces)) {
                    if (!nif.isUp || nif.isLoopback) continue
                    for (addr in Collections.list(nif.inetAddresses)) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            candidates.add(nif.name to (addr.hostAddress ?: continue))
                        }
                    }
                }
                val preferred = candidates.firstOrNull {
                    val n = it.first.lowercase(Locale.ROOT)
                    n.startsWith("wlan") || n.startsWith("eth") || n.startsWith("en")
                }
                (preferred ?: candidates.firstOrNull())?.second
            } catch (_: Throwable) {
                null
            }
        }

        private val PAGE_HTML = """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>源直播TV · 推送直播源</title>
<style>
:root{--bg:#f3f1fa;--card:#ffffff;--primary:#2b62d9;--text:#1c1c24;--sub:#6b6b7b;--line:#e4e1f0;--ok:#1f8a5b;--err:#c63f3f}
*{box-sizing:border-box}
html,body{max-width:100%;overflow-x:hidden}
body{margin:0;background:var(--bg);color:var(--text);font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif;-webkit-text-size-adjust:100%}
.wrap{width:100%;max-width:560px;margin:0 auto;padding:22px 16px 30px}
header{display:flex;align-items:center;gap:12px;margin:6px 4px 16px}
.logo{width:44px;height:44px;border-radius:12px;background:var(--primary);color:#fff;display:flex;align-items:center;justify-content:center;font-weight:700;font-size:18px}
h1{font-size:20px;margin:0}
header p{margin:2px 0 0;color:var(--sub);font-size:13px}
.card{background:var(--card);border-radius:18px;padding:18px;box-shadow:0 6px 24px rgba(43,98,217,.08)}
.tabs{display:flex;background:var(--bg);border-radius:12px;padding:4px;gap:4px;margin-bottom:16px}
.tab{flex:1;border:0;background:transparent;color:var(--sub);font-size:15px;padding:10px 6px;border-radius:9px;cursor:pointer}
.tab.active{background:var(--card);color:var(--primary);font-weight:600;box-shadow:0 1px 4px rgba(0,0,0,.08)}
label{display:block;font-size:14px;font-weight:600;margin:0 0 7px}
input[type=url],input[type=text],textarea{width:100%;border:1px solid var(--line);border-radius:12px;padding:13px 12px;font-size:16px;background:#fbfaff;color:var(--text);outline:none;font-family:inherit}
input[type=url]:focus,input[type=text]:focus,textarea:focus{border-color:var(--primary);box-shadow:0 0 0 3px rgba(43,98,217,.14)}
textarea{min-height:150px;resize:vertical;line-height:1.5}
input[type=file]{width:100%;font-size:14px;padding:10px;border:1px dashed #c9c4e2;border-radius:12px;background:#fbfaff}
.hint{color:var(--sub);font-size:12px;margin:7px 0 0;line-height:1.5}
.chips{display:flex;flex-wrap:wrap;gap:8px;margin-top:9px}
.chip{border:1px solid var(--line);background:#fbfaff;color:var(--primary);border-radius:999px;padding:7px 13px;font-size:14px;font-weight:600;cursor:pointer;font-family:inherit;-webkit-tap-highlight-color:transparent}
.chip:active{background:#eef3ff}
.panel{margin-bottom:14px}
.hidden{display:none}
.field{margin:0 0 16px}
.submit{width:100%;border:0;border-radius:12px;background:var(--primary);color:#fff;font-size:17px;font-weight:600;padding:14px;cursor:pointer}
.submit:disabled{opacity:.65}
.result{margin-top:14px;border-radius:12px;padding:12px 14px;font-size:14px;line-height:1.55;word-break:break-all}
.result.ok{background:#eaf7f1;color:var(--ok)}
.result.err{background:#fdeeee;color:var(--err)}
.tip{color:var(--sub);font-size:12px;line-height:1.6;margin:16px 2px 0}
footer{text-align:center;color:#9a97ab;font-size:12px;margin-top:16px}
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div class="logo">TV</div>
    <div>
      <h1>源直播TV</h1>
      <p>推送直播源到电视</p>
    </div>
  </header>
  <main class="card">
    <div class="tabs">
      <button id="tabUrl" class="tab active" type="button">订阅地址</button>
      <button id="tabFile" class="tab" type="button">上传文件</button>
      <button id="tabText" class="tab" type="button">粘贴文本</button>
    </div>
    <form id="form">
      <div id="panelUrl" class="panel">
        <label for="url">直播源订阅地址</label>
        <input id="url" type="url" inputmode="url" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="https://example.com/live.txt">
        <div class="chips" id="urlChips">
          <button type="button" class="chip" data-v="https://">https://</button>
          <button type="button" class="chip" data-v="http://">http://</button>
          <button type="button" class="chip" data-v=".txt">.txt</button>
          <button type="button" class="chip" data-v=".m3u">.m3u</button>
          <button type="button" class="chip" data-v=".m3u8">.m3u8</button>
          <button type="button" class="chip" data-v=".">.</button>
          <button type="button" class="chip" data-v="/">/</button>
          <button type="button" class="chip" data-v=":">:</button>
        </div>
        <p class="hint">支持 http:// 或 https:// 开头的订阅地址，.m3u / .m3u8 / .txt / 无后缀均可</p>
      </div>
      <div id="panelFile" class="panel hidden">
        <label for="file">选择本地播放列表文件</label>
        <input id="file" type="file">
        <p class="hint" id="fileHint">支持 .m3u / .m3u8 / .txt / .pls / .xspf / .asx 等文本格式；文件只在手机浏览器读取后推送到电视</p>
      </div>
      <div id="panelText" class="panel hidden">
        <label for="text">粘贴直播源内容</label>
        <textarea id="text" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="每行一个地址，或「频道名,地址」&#10;例：CCTV-1,http://example.com/live.m3u8"></textarea>
        <p class="hint">支持 M3U / M3U8 / TXT / PLS / XSPF / ASX 等格式</p>
      </div>
      <div class="field">
        <label for="name">源名称（可选）</label>
        <input id="name" type="text" maxlength="30" autocomplete="off" placeholder="例如：家里的直播源">
      </div>
      <button id="submit" class="submit" type="submit">推送到电视</button>
    </form>
    <div id="result" class="result hidden"></div>
    <p class="tip">推送成功后，电视会自动添加该直播源并设为当前源。请保持电视停留在「推送」页面。</p>
    <noscript><p class="tip" style="color:#c63f3f">当前浏览器未启用 JavaScript，无法提交；请换用系统浏览器打开本页。</p></noscript>
  </main>
  <footer>同一 Wi-Fi 下访问本页面即可推送</footer>
</div>
<script>
(function(){
  var mode = 'url';
  var fileText = '';
  var fileName = '';
  var tabUrl = document.getElementById('tabUrl');
  var tabFile = document.getElementById('tabFile');
  var tabText = document.getElementById('tabText');
  var panelUrl = document.getElementById('panelUrl');
  var panelFile = document.getElementById('panelFile');
  var panelText = document.getElementById('panelText');
  var fileInput = document.getElementById('file');
  var fileHint = document.getElementById('fileHint');
  var textInput = document.getElementById('text');
  var urlInput = document.getElementById('url');
  var urlChips = document.getElementById('urlChips');
  if (urlChips && urlInput) {
    urlChips.addEventListener('click', function(e){
      var btn = e.target && e.target.closest ? e.target.closest('.chip') : null;
      if (!btn) return;
      urlInput.value = urlInput.value + (btn.getAttribute('data-v') || '');
      urlInput.focus();
      try { urlInput.setSelectionRange(urlInput.value.length, urlInput.value.length); } catch (err) {}
    });
  }
  var form = document.getElementById('form');
  var submit = document.getElementById('submit');
  var result = document.getElementById('result');
  function setMode(m) {
    mode = m;
    tabUrl.className = 'tab' + (m === 'url' ? ' active' : '');
    tabFile.className = 'tab' + (m === 'file' ? ' active' : '');
    tabText.className = 'tab' + (m === 'text' ? ' active' : '');
    panelUrl.className = 'panel' + (m === 'url' ? '' : ' hidden');
    panelFile.className = 'panel' + (m === 'file' ? '' : ' hidden');
    panelText.className = 'panel' + (m === 'text' ? '' : ' hidden');
    result.className = 'result hidden';
  }
  tabUrl.onclick = function(){ setMode('url'); };
  tabFile.onclick = function(){ setMode('file'); };
  tabText.onclick = function(){ setMode('text'); };
  function decodeBuffer(buf) {
    try { return new TextDecoder('utf-8', { fatal: true }).decode(buf); } catch (e) {}
    try { return new TextDecoder('gb18030').decode(buf); } catch (e) {}
    return new TextDecoder('utf-8').decode(buf);
  }
  fileInput.onchange = function(){
    fileText = '';
    fileName = '';
    var f = fileInput.files && fileInput.files[0];
    if (!f) { fileHint.textContent = '支持 .m3u / .m3u8 / .txt / .pls / .xspf / .asx 等文本文件'; return; }
    fileName = f.name;
    var reader = new FileReader();
    reader.onload = function(){
      fileText = typeof reader.result === 'string' ? reader.result : decodeBuffer(reader.result);
      fileHint.textContent = '已读取：' + f.name + '（' + fileText.length + ' 字符）';
    };
    reader.onerror = function(){ fileHint.textContent = '读取文件失败，请重试'; };
    if (typeof TextDecoder === 'undefined') reader.readAsText(f, 'utf-8');
    else reader.readAsArrayBuffer(f);
  };
  function showResult(ok, msg) {
    result.className = 'result ' + (ok ? 'ok' : 'err');
    result.textContent = msg;
  }
  form.onsubmit = function(e){
    e.preventDefault();
    var name = document.getElementById('name').value.trim();
    var payload = { name: name };
    if (mode === 'url') {
      var url = document.getElementById('url').value.trim();
      if (!url) { showResult(false, '请填写订阅地址'); return; }
      payload.url = url;
    } else if (mode === 'text') {
      var txt = textInput.value.trim();
      if (!txt) { showResult(false, '请先粘贴直播源内容'); return; }
      payload.content = textInput.value;
      payload.filename = 'pasted.txt';
    } else {
      if (!fileText.trim()) { showResult(false, '请先选择播放列表文件'); return; }
      payload.content = fileText;
      payload.filename = fileName;
    }
    submit.disabled = true;
    submit.textContent = '正在推送…';
    fetch('/api/push', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) })
      .then(function(r){ return r.json().catch(function(){ return { ok: false, message: '电视返回异常（HTTP ' + r.status + '）' }; }); })
      .then(function(d){
        if (d && d.ok) {
          showResult(true, '已推送到电视：「' + (d.name || '') + '」，请查看电视屏幕。');
          document.getElementById('url').value = '';
        } else {
          showResult(false, (d && d.message) ? d.message : '推送失败，请重试');
        }
      })
      .catch(function(){ showResult(false, '连接电视失败，请确认与电视在同一 Wi-Fi 且电视仍停留在推送页'); })
      .then(function(){ submit.disabled = false; submit.textContent = '推送到电视'; });
  };
})();
</script>
</body>
</html>
""".trimIndent()
    }
}
