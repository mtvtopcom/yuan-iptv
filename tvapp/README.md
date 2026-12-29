# 源直播TV（TV 端自研版）

- 应用名：源直播TV　包名：`com.hongtv.tv`
- 定位：只做 TV 端（leanback 横屏 1920×1080，按 960×540 dp 布局），提取 mytv-android TV 端的布局与信息架构，单个精简工程实现，不引入其 ijkplayer / webview / rust-core / cast-native / python 等重模块
- 技术栈：Kotlin 2.1.0 + Jetpack Compose（BOM 2025.06.00 / foundation·ui·runtime 1.8.2）+ Media3 1.5.1 + IJKplayer 0.8.9-beta（debugly fork，FFmpeg 4.0 + OpenSSL 1.1.1w，单 so）+ Coil 2.7.0（台标加载）+ ZXing core 3.5.3（推送页二维码）
- minSdk 23，targetSdk 34，compileSdk 35；仅打包 `armeabi-v7a` + `arm64-v8a`

## 一、本期已实现（对应要求 1 / 2 / 4 / 5 / 6）

| 模块 | 实现内容 |
|---|---|
| 首启 | 使用须知（同意 / 退出），TV 焦点按钮 |
| 首页 | 顶部订阅源切换胶囊 + 日期时钟；左侧「从直播开始」引导大卡；右侧 3×3 导航（直播 / 全部频道 / 收藏 / 节目单 BETA / 搜索 / 设置 / 多屏同播 / 推送 / 关于）；底部最近观看横滑 |
| 播放（模块 2） | Media3 默认 + IJK 兜底自动降级；多线路频道轮询；播放内核 / 画面比例 / 换台先黑屏 / 播放器音量 / 静音；底部信息栏三行：身份层（频道号、名称、线路 x/y、FHD/HD、声道、码率、实时速率、内核徽标）+ 当前节目进度 + 下一档预告（起播/换台出现，2 秒后自动收起，打开选台抽屉时隐藏）；缓冲与错误覆盖层；菜单键收藏 / 错误时重试；当前频道全部线路都失败时自动切到本分组下一个频道（整组都无可用源则停止并提示） |
| 选台与频道列表（模块 4） | 全部频道页：返回 + 标题 + 源信息 + 新建融合频道占位；分组胶囊横滑（自动定位当前分组）；频道卡片网格（真实台标 / 首字占位、频道号、线路数角标、当前节目与进度条）；收藏页；选台抽屉（左侧收藏/最近观看/全部分组，右侧当前频道卡 + 频道列表，自动定位当前台）；显示订阅源列表 / 显示频道详情 / 节目单一直展开 / 频道号和台标一起显示 / 经典与紧凑样式 / 显示台标 / 优先使用标准台标库 / 台标源地址 / 恢复默认台标源 |
| 订阅源与节目单（模块 1） | 订阅源管理页（添加、切换、刷新、删除、源统计）；M3U/M3U8 解析（`#EXTINF` 属性、`#EXTGRP`、`#EXTVLCOPT` UA/Referer、`url|Header=...`、同名合并多线路）；本地缓存与按周期刷新；XMLTV 节目单地址配置与加载（.xml / .xml.gz）、显示节目单开关、立即刷新 |
| 外观（模块 5） | 浅色（默认，还原参考界面）/ 深色 / 跟随系统；界面大小 小/标准/大（整体密度缩放）；打开应用时进入 首页/直播 |
| 遥控与手势（模块 6） | 播放中上/下/左/右键动作可配置（上/下一频道、上/下一分组、无操作）；跨分组换台；到头后从另一端继续；返回键两级逻辑与参考端一致：播放态按返回呼出选台抽屉，再按一次退出播放回首页 |
| 数据 | `AppSettings` 全部持久化（SharedPreferences），订阅源列表 JSON，频道缓存 `files/channels_<subId>.json`，收藏、历史、上次频道持久化 |

导航里的节目单（独立节目表界面）、搜索、多屏同播留了原生 TV 入口，点击展示占位页（不影响布局完整性）；「关于」同占位页。首页「推送」已实装（见一·七）。

## 一·五、台标加载（参考 mytv-android 的做法）

### 参考项目怎么做的

| 环节 | mytv-android（stable 分支）的做法 |
|---|---|
| 数据 | `Channel` 同时存 `logo`（订阅源 `tvg-logo`）和 `standardName`（由内嵌 `channel_name_alias.json` 做后缀裁剪 + 别名映射，如 `CCTV-1 综合` → `CCTV1`） |
| 台标库 | 可配置模板 `iptvChannelLogoProvider`，默认 `https://gitee.com/mytv-android/myTVlogo/raw/main/img/{name|uppercase}.png`；支持 `{name}` / `{name|lowercase}` / `{name|uppercase}` |
| 优先级 | 开关 `iptvChannelLogoOverride` 默认开：优先按标准名取台标库；失败或关闭时才用订阅源 `tvg-logo`；再失败显示占位 |
| 缓存 | 模板 URL 追加 10 天周期参数 `_t=epoch10d`，让 Coil 磁盘缓存定期自然失效，避免台标库更新后本地永远旧图 |
| 安全 | `loadableChannelLogo()` 只放行 http/https/file/content/data，非法值不丢给图片库，避免 `Resources.NotFoundException` 崩溃 |
| 加载 | Coil 3 `AsyncImage`；**单个** AsyncImage + `onState` 失败切 fallback URL（不嵌套 `SubcomposeAsyncImage`）；占位层放底层，成功后才被覆盖；内存缓存约 50MB / 磁盘约 100MB；关闭 crossfade；列表滚动中延迟发起加载（`LocalListScrolling` 门控）降低 TV 列表压力 |

### 本项目落地

- 图片库用 **Coil 2.7.0**（`coil-compose`，复用已缓存的 okhttp 4.12）：`TvApp` 实现 `ImageLoaderFactory`，内存缓存 50MB、磁盘缓存 100MB（`cache/image_cache`）、`respectCacheHeaders(false)`、默认不淡入。
- **台标库放到自己的 GitHub 仓库**：已把 `mytv-android/myTVlogo` fork 到 **`https://github.com/mtvtopcom/myTVlogo`**（GitHub fork 保留原仓库 AGPL-3.0 许可与全部历史，内容与上游一致）。默认台标源改为：
  `https://raw.githubusercontent.com/mtvtopcom/myTVlogo/main/img/{name}.png`
  - 备用 host 自动轮换：**自己的 GitHub → Gitee → 上游 GitHub**（任一个 404 / 超时 / 连接被重置自动换下一个）；
  - 模板用 `{name}` 而不是 `{name|uppercase}`：台标库里有 1888 个含小写字母的文件名（`TVB Plus`、`NewTV魅力云南`、`iHOT爱玩具`、`cctv12`、`Dox映画`…），统一转大写会 404；别名表已经把台名归一成与图片文件名一致的大小写。自定义模板仍支持 `{name|uppercase}` / `{name|lowercase}`；
  - 名称里的空格、`+`、中文等会做路径编码（`TVB%20Plus`、`CCTV5%2B`、`%E5%87%A4%E5%87%B0%E4%B8%AD%E6%96%87`），D2 实测均 200；
  - fork 不会自动跟随上游更新，需要时在 GitHub 点「Sync fork」或执行 `gh repo sync mtvtopcom/myTVlogo`。
- **频道别名表** `app/src/main/assets/channel_alias.json`（约 260 KB，由 `tools/gen_channel_alias.py` 生成）：
  - 覆盖台标库**全部 6239 个标准名**（6773 个 PNG 按大小写去重后）与 **8228 条别名**；
  - **人工整理 575 条**：央视 1–17 / 5+（`CCTV-1 综合`、`央视新闻`、`CCTV-4 中文国际（欧）`→`CCTV4欧洲`、`（美）`→`CCTV4美洲` 等）、CGTN 各语种、CETV1–4 与 `中国教育电视台N频道`、省级卫视带省市前缀（`上海东方卫视`→`东方卫视`、`广东深圳卫视`→`深圳卫视` 等）、上海文广 SiTV / 上视系列（`SiTV劲爆体育`、`上视新闻综合`、`全纪实`→`乐游`…）、港澳台与境外华语（`凤凰卫视中文台`、`TVB翡翠台`、`无线新闻台`、`TVB Plus`、`纬来日本`、`蒙语卫视`→`内蒙古蒙语卫视` 等）；
  - **冷门台名自动派生 7392 条**：从 6773 个台标文件名批量生成去空格/连字符、补或去「频道」「台」等常见写法（如 `湖南都市频道`→`湖南都市`、`北京新闻频道`→`北京新闻`、`云南都市频道` 等），与标准名冲突的变体不覆盖标准名；
  - 解析顺序（`data/LogoResolver.kt`）：剪掉清晰度/编码/标记后缀（`-HD / -高码 / -50-FPS / -HEVC / -UHD / -IPV4 / -IPV6 / 高清频道 / 高清 / 超清 / 蓝光 / Ⓢ Ⓣ Ⓨ Ⓖ` 等，支持叠加）→ 小写别名查表（再试去空白紧凑形式）→ CCTV 正则兜底 → 原台名；`TvApp.onCreate` 调 `LogoResolver.init` 载入，读不到资源时退化为规则归一；
  - 台标库更新后可重跑 `python3 tools/gen_channel_alias.py` 重新生成别名表，无需手改 JSON。
- **回退链**（`ChannelLogo` 组件，见 `ui/Components.kt`）：配置的台标源 → 另外两个镜像 host → 订阅源自带 `tvg-logo` → 台名首字彩色色块占位。任一环节 404/超时/连接被重置都自动换下一个候选地址。
- **视觉**：加载中/失败/关闭台标开关时显示原来的「首字色块」；加载成功后底板切换为深色（浅色主题 `inverseSurface`，深色主题 `surfaceContainerLowest`）并 `ContentScale.Fit` 铺台标，适配标准台标库「透明底 + 白字」的横版图，不会在浅色底上消失。
- **默认台标源调整**：参考项目默认的 `gitee.com` 在 D2 实测被 DNS 解析到 `baiduads.com`（180.76.199.13），图片请求全部失败；GitHub raw 在 D2 正常，因此默认源改为自己的 GitHub fork，Gitee 与上游 GitHub 作为自动备用。设备里若存过旧默认模板（Gitee / 上游 / `{name|uppercase}` 写法），读取设置时自动迁移到新默认。
- **设置项**（外观旁的「选台与频道列表 → 台标」）：
  - 显示台标（关闭后只显示首字色块，不发起任何图片请求）
  - 优先使用标准台标库（关闭后优先用订阅源 `tvg-logo`，无 `tvg-logo` 才用台标库）
  - 台标源地址（可编辑模板，支持三个占位符；留空恢复默认）
  - 恢复默认台标源
- 与参考项目的差异：别名表没有直接复制其 `channel_name_alias.json`，而是由 `tools/gen_channel_alias.py` 从台标库文件名 + 人工映射独立生成；不做滚动门控（Lazy 列表只组合可见项，单屏最多十几个请求）；App 不做 SVG 解码（标准台标库是 PNG）。
- 许可提示：`mtvtopcom/myTVlogo` 是 `mytv-android/myTVlogo` 的 fork，沿用上游 **AGPL-3.0**；自用/学习无碍，若对外分发 App 或公开再分发台标库内容，需按 AGPL-3.0 履行相应义务（或换成自己拥有版权的台标源）。

### 实测（D2 实机）

- 内置源 China 组：`CCTV-4 中文国际（亚）`→CCTV4 中文国际、`（欧）`→CCTV4欧洲、`（美）`→CCTV4美洲，三个不同台标分别加载成功（`CCTV4欧洲.png` 14493 字节写入磁盘缓存），CCTV1/2/3/6/7/8 同样命中
- 别名表专项测试（临时本地订阅源 12 个频道，测完已删除并恢复内置源）：`上海东方卫视`→东方卫视、`中国教育电视台1频道`→CETV1、`湖南都市频道`→湖南都市、`蒙语卫视`→内蒙古蒙语卫视、`北京新闻频道`→北京新闻、`TVB Plus`（大小写混合）、`CCTV-4 中文国际（欧）`→CCTV4欧洲、`CCTV-13 新闻`→CCTV13、`SiTV劲爆体育`→SITV劲爆体育、`纬来日本`、`凤凰卫视中文台`、`CCTV-1 综合`→CCTV1 —— 12/12 显示真实台标，全部来自 `raw.githubusercontent.com/mtvtopcom/myTVlogo`
- FZTV-1 等不在台标库且 `tvg-logo` 为 imgur（D2 上连接被重置）：依次尝试 台标库 → Gitee → 上游 → imgur 后回落首字色块，无崩溃、无白块卡死
- 关闭「显示台标」后全部频道只显示首字色块，无图片请求；恢复开启后立即从磁盘缓存渲染
- 台标设置区四行渲染与开关状态正确

## 一·六、无可播源自动换台

直播播放时，如果当前频道的全部线路（Media3→IJK 兜底、全部线路、IJK 全部 IPv4 轮询）都测试完且没有可用源，不再停在错误层，而是自动切到本分组的下一个频道起播。

- **触发条件**：`LiveScreen` 监听 `controller.status.error`（`LivePlayerController` 走完所有失败分支后写入）；频道没有线路（`lines.isEmpty()`）也算，且控制器会先释放上一个频道的播放器/声音（`play(emptyList)` 分支）。
- **切台顺序**：取当前频道所在分组 `channel.group` 的频道列表，按列表顺序取下一个（到末尾回到组首）；不跨分组。切台后顶部提示 2.4 秒：「X」无可用源，自动切换至下一台（`autoHint`，位于顶部居中，不与底部信息栏冲突）。
- **防死循环**：记录本轮连续自动跳过过的频道 id（`autoTriedIds`）；整组每个频道都试过一轮后停止自动跳转，停在最后一个频道并显示错误层「无法播放「X」/ 已自动尝试本分组全部 N 个频道，均无可用源（错误原因）/ 按 OK 打开选台抽屉换组 · 按菜单键重试当前频道」。中间失败的频道不显示错误层（`autoPending` 时隐藏）。
- **计数复位**：新频道真正出画面（`status.ready`）、手动切台（选台抽屉/方向键/跨组）、按菜单键重试、切换播放内核都会清空计数，重新开始自动换台。
- **最近观看**：自动跳过的死台不写入历史（`vm.selectChannel(next, addHistory = false)`）；只有真正播出来的频道才写入最近观看与 `lastChannel`。
- **边界**：打开选台抽屉时若失败，不自动跳台（交给用户手动选），直接显示错误层；用户不选关掉抽屉后仍可手动重试。

**D2 实机验证（临时本地测试源，测完已删除并恢复内置源）**
- 分组「自动换台测试」顺序 `坏台A(不可达) → 坏台B(不可达) → 好台FZTV-1(可用) → 坏台C`：进入后截图依次看到顶部提示「坏台A」无可用源 → 底部信息栏 02 坏台B 加载 → 顶部提示「坏台B」无可用源 → 底部信息栏 03 好台FZTV-1 加载 → 正常出画面；`lastChannel` 停在好台FZTV-1，`history` 只新增好台FZTV-1，坏台A/B 没进历史。
- 分组「全坏分组」3 个频道（均不可达）：依次自动跳过全坏1→全坏2→全坏3 后停止，错误层显示「无法播放「全坏3」/ 已自动尝试本分组全部 3 个频道，均无可用源（IJK 错误 -10000/0）」；按菜单键重试后计数复位，再次自动轮询 全坏3→全坏1→全坏2 后停止。
- 截图：`21_autoskip_hint_loading_next.png`（提示+切到好台加载中）、`22_autoskip_playing_fztv.png`（自动切换到的好台正常出画面）、`23_autoskip_group_exhausted.png`（整组全坏错误层）。

## 一·七、首页推送（局域网网页 + 二维码）

首页「推送」不再是占位页：电视打开该页后启动一个内置局域网 HTTP 服务并显示二维码/访问地址，手机或电脑连着同一个 Wi-Fi 扫码或输入地址打开网页，粘贴 M3U 订阅地址或上传本地 `.m3u/.m3u8` 文件，提交后电视自动新增订阅源、设为当前源并加载频道。

**使用流程**
1. 电视首页点「推送」：左侧显示二维码与 `http://<电视IP>:10592`，右侧是 4 步说明和「等待推送…」。
2. 手机/电脑打开地址 → 移动端适配网页（标签切换「订阅地址」/「上传 m3u 文件」，含可选源名称，单个「推送到电视」按钮）。
3. 提交成功后网页提示「已推送到电视：<源名>」，电视右侧转为「正在加载…」→「已接收：<源名> / X 个分组 · N 个频道 · 已设为当前源」，并出现「查看频道」「返回首页」按钮（焦点自动到「查看频道」）。
4. 源地址无法解析时右侧显示「「<源名>」加载失败」+ 具体原因 + 重试提示。

**实现要点**
- `push/PushServer.kt`：纯 Java `ServerSocket` 实现（不引第三方 HTTP 库），仅在 `PushScreen` 显示期间运行，离开页面 `onDispose` 立即 `stop()` 关闭监听。
  - 端口优先 `10592`，被占则顺序尝试 `10593`～`10600`，再退回系统分配；地址由 `findLanIp()` 枚举网卡取局域网 IPv4（优先 `wlan/eth/en` 网卡）。
  - 路由：`GET /`（手机端网页，内嵌 HTML/CSS/JS 单页，无外链资源）、`POST /api/push`（JSON）、`GET /favicon.ico`（204）、其余 404。
  - 请求限制：请求头 16KB、请求体 4MB 上限；只接受 `http://`/`https://` 订阅地址；上传文本必须含 `#EXTM3U` 或 `#EXTINF`，自动去 BOM。
  - 名称规则：优先用户填写的源名；否则 URL 用域名、上传文件用文件名（去扩展名）；都为空则 `推送源 MM-dd HH:mm`；最长 30 字符。
  - 接口返回 JSON：`{"ok":true,"name":"..."}` 或 `{"ok":false,"message":"..."}`（400/413/404）。
- `ui/PushScreen.kt`：
  - 二维码用 ZXing `QRCodeWriter` 生成 `BitMatrix`，Compose `Canvas` 逐行合并连续黑块绘制（白底卡片，深浅主题都清晰）；同时大字显示 URL 便于手动输入。
  - 状态机：等待推送 → 正在加载（`vm.activeSubId == pushId` 且 `lastUpdated == 0`）→ 已接收（`lastUpdated > 0` 且非 loading，显示 `groupCount`/`channelCount`）或失败（`vm.loadError` 非空）。
  - `DisposableEffect` 管理服务生命周期；推送回调经主线程 Handler 投递到 `vm.addPushedSubscription(...)`；`BackHandler` 返回首页。
- `AppViewModel`：新增 `addPushedSubscription(name, url?, content?)`：
  - URL 推送：新增远程订阅 `id=push_<时间戳>`，设为 `activeSub`、清空 `lastChannel`/`currentGroup`/`loadError`，`loadChannels(force=true)`；
  - 文件推送：写入 `files/pushed/<id>.m3u`，订阅地址记为 `file://...`，加载时 `readSourceText()` 识别 `file://` 读本地文件（不走 HTTP）；
  - 删除订阅时同步删除 `files/pushed/` 下的本地文件；设置里订阅源标签改为显示 `本地文件 / HTTPS / HTTP`；
  - 新推送源首次加载失败时用真实错误信息（`sub.lastUpdated == 0` 时走「加载失败」分支）。
- 路由：`AppRoot` 新增 `AppScreen.Push`；首页 `HomeScreen` 的「推送」格子从占位改为 `onOpenPush`。

**手机打开页面空白 / 无反应时的排查（已内置诊断）**
- 服务器对每个请求写 logcat：`PushServer: GET / from <手机IP> ua=<UA>`；手机打开网页后，电视右侧会从「等待推送…」变成蓝色「已检测到手机访问（<手机IP>）/ 网页已打开，等待在手机上提交直播源地址…」。
- 若手机浏览器/扫码工具把 `http://` 自动升级成 `https://`（TLS ClientHello 首字节 `0x16`），服务端立即识别并让电视显示红色提示「检测到手机用 https:// 访问…请在手机浏览器手动输入 http:// 地址，不要加 s」，不用再白等 8 秒超时。
- 常见原因与处理：
  1. 手机与电视不在同一 Wi-Fi / 手机走了流量或 VPN：连同一 SSID、关流量/VPN/代理；路由器访客网络或 AP 隔离会让设备互不可访。
  2. 扫码工具（微信/手机自带扫码）把链接改写成 https 或缺参数：改用手机浏览器直接输入 `http://<电视IP>:10592`（不要加 s）；iOS 若用微信扫码，还要确认 设置→微信→本地网络 已允许。
  3. 电视已离开「推送」页（服务随之关闭）：回到电视「推送」页再试，左侧应显示二维码和地址。
- 渲染层验证：网页在桌面 Chrome 500px 宽窗口完整渲染、iPhone UA 的 curl 200 + 正确 `Content-Length`、脚本 `node --check` 通过；补了 `Date` 响应头、移动端 `overflow-x` 与 `noscript` 提示。
- **真机复测（华为 TAS-AN00 / HarmonyOS 12 / 华为浏览器 17.10.3）**：手机连上电视同一 Wi-Fi `7789` 后 IP 为 `192.168.1.37`，`ping 192.168.1.88` 通；若手机此前访问失败停留在 `ERR_ADDRESS_UNREACHABLE` 页面，华为浏览器再次打开同一地址可能出现白屏转圈（屏幕下方加载条不消失），**强制停止华为浏览器并重新打开**后页面 4.5 秒内正常渲染。实测在手机页面输入远程订阅地址提交 → 电视 logcat 记录 `POST /api/push from 192.168.1.37`，电视显示「已接收：192.168.1.215 / 1 个分组 · 2 个频道 · 已设为当前源」，端到端通过；测试源随后已删除，用户自己推送的「第一个」（`http://7789.cn/y/tv/1217.m3u`）保留。
- 复测建议：遇到 `ERR_ADDRESS_UNREACHABLE (-109)` 先确认手机 WLAN 详情 IP 为 `192.168.1.x`（连 `7789`）且关闭移动数据/加速器；能打开但白屏时先强制关闭手机浏览器（或清该页缓存）再重新输入 `http://192.168.1.88:10592`。

**安全说明（按选定的无密码方案）**
- 服务只绑定局域网、只在推送页打开时存在、离开页面即关闭；无鉴权，同一 Wi-Fi 下任何人都能提交，仅供家庭局域网使用。
- 已限制请求体大小与内容格式，但未做 CSRF/来源校验；不要把推送页长期开着暴露在公共网络。
- 网页内文件读取在手机浏览器本地完成（`FileReader`），只把文本 POST 给电视局域网地址，不经过外网。

**D2 实机验证（临时本地测试源，测完已清理并恢复内置源）**
- 打开「推送」：显示 `http://192.168.1.88:10592` + 二维码；电脑 `GET /` 返回 200（7275 字节 HTML），脚本 `node --check` 语法通过；`POST ftp://` 返回 400 提示"订阅地址需以 http:// 或 https:// 开头"。
- URL 推送：`POST /api/push {"name":"Mac推送源","url":"http://192.168.1.215:8770/push.m3u"}` → 返回 `{"ok":true,"name":"Mac推送源"}`；电视显示「已接收：Mac推送源 / 1 个分组 · 3 个频道 · 已设为当前源」，`activeSub=push_...`，生成 `channels_push_*.json`。
- 文件推送：`{"filename":"我的上传源.m3u","content":"#EXTM3U..."}` → 名称「我的上传源」；电视写入 `files/pushed/push_*.m3u`（206 字节），订阅 URL 为 `file://.../pushed/push_*.m3u`，显示「1 个分组 · 2 个频道」；点「查看频道」进入全部频道页，分组「上传测试」、2 张频道卡片正常显示。
- 失败态：推 `http://127.0.0.1:9/nope.m3u` → 电视显示「「坏源」加载失败 / Failed to connect to /127.0.0.1:9 / 检查地址后重新推送」。
- 离开页面（返回首页）后 `curl http://192.168.1.88:10592/` 连接失败，端口已关闭；全程无崩溃日志。
- 诊断验证：以 iPhone Safari UA 从电脑 `GET /` → logcat `GET / from 192.168.1.215`、电视显示「已检测到手机访问（192.168.1.215）」；`curl -k https://…:10592/` → logcat `TLS request`、电视显示红色 https 提示（截图 `28_push_visit_detected.png`、`29_push_tls_hint.png`）。
- 截图：`24_push_page.png`（推送页）、`25_push_url_success.png`（URL 推送成功）、`26_push_file_channels.png`（上传文件源频道页）、`27_push_error.png`（失败提示）、`28_push_visit_detected.png`、`29_push_tls_hint.png`（访问/TLS 诊断）。

## 一·八、切源残留旧频道 / 添加源校验修复（12-18）

现场检查（D2）：订阅列表只有「精选直播源」和「第一个」（`http://7789.cn/y/tv/1217.m3u`），没有新增源；「第一个」远端可访问（418 KB / 2571 条 `#EXTINF` → 解析 1710 频道），首页最近观看、全部频道、首页/管理页切回「第一个」均能正常显示。手机推送今天无 `PushServer` 请求日志（推送服务只在电视停留在「推送」页时开启，离开即关闭）。

发现并修复的问题：
1. **切换到加载失败的新源时残留旧源频道**：`addSubscription` / `addPushedSubscription` / `setActiveSubscription` 切源时立即 `channels = emptyList()`、清 `lastChannelId/currentGroup/loadError`；新源失败后全部频道页显示「加载失败：<原因>」，不再把旧源的频道当成新源内容显示。
2. **并发加载互相覆盖**：`loadChannels` 增加 `loadRequestId` 请求号，旧请求返回后不再 `applyChannels`、不再改 `loading/loadError`；`loading` 改为在发起请求时同步置位。
3. **首页源切换里点当前源无反应**：`SourceSwitcherDialog` 点到已是当前的源时改为 `refreshActive(true)` 重新拉取；`SourceActionDialog` 的「设为当前并刷新」同样可重载当前源。
4. **添加订阅源弹窗静默失败**：`AddSourceDialog` 自动 trim 名称/链接；链接为空提示「请填写直播源链接」，非 http/https 提示「链接需以 http:// 或 https:// 开头」；保持弹窗等待修改。输入变化时清除提示。
5. 实测（D2，修复版 APK 已安装）：经 UI 添加不可达源 `BAD (http://127.0.0.1:9/bad.m3u)` → 保存为 active、`分组0/频道0/尚未更新`，源管理切回后首页源名变 `BAD` 且无旧源最近观看；全部频道显示「加载失败：Failed to connect to /127.0.0.1:9」（截图 `32_failed_new_source_error.png`）；通过首页源切换回「第一个」→ 最近观看恢复 CCTV-4 中文国际（欧）/Diadora，1710 频道正常。测试用的 `NEWSRC`/`BAD` 源及缓存已删除，电视保留「精选直播源」+「第一个（当前）」。

> 注意：手机网页「推送到电视」只能在电视打开首页「推送」页（局域网服务运行中）时成功；电视离开该页后服务关闭，网页提交会连接失败。若继续出现“切到第一个不显示”，请提供当时的新源地址、导入方式与电视画面截图。

## 一·九、切台卡死/闪退修复：IJK reset 阻塞主线程 ANR（12-18）

**现象**：切到「第一个」源后进入直播 / 在选台抽屉上下换台，遥控器无反应数秒，随后应用闪退。

**根因（系统 ANR 栈实锤）**：`/data/anr/com.hongtv.tv_2026-12-18-12-27-19-368`
```
"main" tid=1 Native
  ... SDL_WaitThread
  ... ffp_wait_stop_l
  ... ijkmp_shutdown
  ... IjkMediaPlayer.reset / _reset
  -> LivePlayerController.releaseIjk
  -> LivePlayerController.startMedia3
  -> LivePlayerController.startLine / play
  -> LiveScreen$playChannel
```
`LivePlayerController.releaseIjk()` 原实现直接在主线程调用 `IjkMediaPlayer.reset()`。该版本 IJK 的 `reset()` 会在 native 层 `SDL_WaitThread` 等待 FFmpeg 读线程退出；当上一个频道正处于 IJK 兜底（例如线路不可达、连接阻塞）时，reset 可阻塞超过 10 秒，Android 判定 `Input dispatching timed out`（ANR）并杀掉应用。之前 12-17 20:12、21:30 两次 ANR 是同一原因。

**修复**（`player/LivePlayerController.kt`）：
- `releaseIjk()` 不再同步 reset：主线程只做 `val p = ijk; ijk = null`，把 `setSurface(null)` / `reset()` / `release()` 丢到专用后台线程池（`ijkReleaseExecutor`，线程名 `ijk-release`，daemon）；
- 即使某个 reset 被死线路卡住，也不会阻塞主线程，也不影响后续释放（cached 线程池避免队头阻塞）；
- 另修「选台抽屉打开时左侧分组列表未定位到当前频道分组」：`groupListState` 用 `initialFirstVisibleItemIndex` 初始化并监听 `selected/drawerGroups` 滚动到 `idx-1`（上次截图停在 Armenia 的问题）。

**D2 实机回归（临时测试源：死台A(10.255.255.1) → 好台FZTV-1 → 死台B，测完已删并恢复「第一个」源）**：
- 进入「死台A」：Media3 8 秒失败 → 自动切 IJK 兜底（logcat `IjkMediaPlayer_native_setup`，连接挂起）；
- 在 IJK 兜底进行中用遥控器按 OK 打开选台抽屉：抽屉 1.2 秒内正常打开（左组「ANR回归测试」+ 列表 死台A / 好台FZTV-1），随后 下 + OK 切到 好台FZTV-1；
- 切换瞬间 logcat：`ExoPlayerImpl: Init ...` 在主线程，`IJKMEDIA: IjkMediaPlayer_release` 在后台线程 `26661`（不是主线程），无新 ANR / crash，很快出画面（FZTV 新闻综合直播画面正常）；
- `events` 日志最新 am_anr 仍停留在修复前的 12-18 12:27，无新增。

**关于“切到「第一个」后画面像精选源”**：已核对 prefs `activeSub=push_1797513563826`（第一个），全部频道页右上角显示「第一个 · 1710 个频道」，分组面板为「第一个」源的分组（央视频道/卫视频道/…/China 位于 Chile 与 Croatia 之间）；此源恰好也含 `China` 组且只有 1 个频道 `CCTV-4 中文国际（欧）`（线路 `https://dash2.antik.sk/live/test_cctv_tizen/playlist.m3u8`），与精选源同名频道重合，所以看起来相似，实际已是新源内容。

**交付**：新 APK 已覆盖（约 33 MB），截图 `33_anr_fix_drawer_during_ijk.png`、`34_anr_fix_switched_playing.png`、`35_first_source_channels.png`。

## 一·十、频道页方向键卡死/闪退修复：Compose 懒布局焦点搜索无上限重测（12-18）

**现象**：在频道页用遥控器左右（或方向键）移动焦点时，界面卡死数秒后应用闪退（系统 ANR）。

**根因（系统 ANR 栈实锤）**：`/data/anr/com.hongtv.tv_2026-12-18-13-04-30-774`，主线程：
```
TwoDimensionalFocusSearchKt.twoDimensionalFocusSearch
  -> generateAndSearchChildren
  -> searchBeyondBounds
  -> LazyLayoutBeyondBoundsModifierLocal.layout (line 105)
  -> addNextInterval (line 155)
  -> LazyLayoutBeyondBoundsInfo.addInterval -> Interval.<init>
```
对照 Compose Foundation 1.7.6 源码（`LazyLayoutBeyondBoundsModifierLocal.kt`）：焦点在懒布局边界外继续找候选时，`while (found == null && interval.hasMoreContent(direction))` 每轮只多测 1 个 item 并 `state.remeasure()` 整个懒布局，没有迭代上限。分组/频道数量大、列表已滚动时，一次方向键可能触发几十~上百轮“扩一项→全量重排”，ANR 记录显示进程 CPU 持续 108%、主线程 100% 用户态卡在该循环 10 秒以上。

**修复**：把 Compose BOM 从 `2024.12.01`（foundation 1.7.6）升级到 `2025.06.00`（foundation / ui / runtime **1.8.2**）。1.8.0 起该循环加上上限：
```
val maxItemsToLayout = (BeyondBoundsViewportFactor * state.itemsPerViewport())
    .coerceAtMost(state.itemCount)   // BeyondBoundsViewportFactor = 2
```
即一次焦点搜索最多额外布局约 2 个视口量的 item，不再随频道总数线性重排。

**D2 回归（升级版 33 MB 安装后）**
- 精选源 Italy 分组（440 频道）：向下 120 次滚到深处后连续 LEFT×10 / RIGHT×10，每键 0.14~0.25s；再连续 UP×80，无 ANR、进程存活；
- 第一个源（133 分组 / 1710 频道）：全部频道页进入后混合 RIGHT/DOWN/LEFT/UP 连续导航正常；分组胶囊行大批量左右移动正常；
- 选台抽屉（Italy 153 频道）：开抽屉、切换分组、列表内连续左右上下移动，每键 0.18~0.45s，无卡死；后台播放正常；
- 首页 / 全部频道 / 设置页面渲染正常（Material3 同步升级），无 FATAL；系统 `am_anr` 最新记录仍为修复前的 12-18 13:04。

**交付**：`app/build.gradle.kts` 仅 `compose-bom` 一行升级；APK 已覆盖（约 33 MB），截图 `36_compose18_home.png`、`37_compose18_channel_drawer.png`、`38_compose18_settings.png`。

## 一·十一、信息框按“出画面”关闭 + 记住每台上次成功线路（12-18）

### 1. 信息框显示/关闭规则
- 原逻辑：换台后无条件显示信息栏、2 秒后隐藏（即使还在找源）。
- 现逻辑（`ui/LiveScreen.kt`）：
  ```kotlin
  LaunchedEffect(channel?.id, playChannelId, status.ready, status.error, drawerOpen) {
      if (channel == null || drawerOpen) { infoVisible = false; return@LaunchedEffect }
      infoVisible = true
      if (status.ready) { delay(2000); infoVisible = false }   // 只在真正出画面后开始 2 秒倒计时
  }
  ```
  - 查找有效源期间（Media3 加载 / IJK 兜底 / 自动换台 / 菜单重试 / 切换内核 / 切换线路）信息框常显，不关闭；
  - 真正出画面（`status.ready = true`）后 2 秒自动关闭；
  - 2 秒内若又切台、重试或掉线重新查找（`ready` 变 false / `channel.id` 变化），倒计时取消并保持显示；
  - 打开选台抽屉隐藏；关闭抽屉后若仍在找源继续显示，已在播放则显示 2 秒后隐藏；最终失败显示错误层时信息框也保持可见。

### 2. 记住每个台上次播放成功的线路
- `AppViewModel` 新增 prefs `workingLines`（JSON：`channelId -> {"i": 线路序号, "u": 线路 URL}`）：
  - `saveWorkingLine(channel, index)`：通道真正出画面（`status.ready`）时记录当前 `controller.lineIndex` 与对应 URL，相同值不重复写；
  - `savedLineIndex(channel)`：先校验保存的序号+URL 是否仍匹配；不匹配时按 URL 在 `channel.lines` 里重新定位；都找不到回退第 0 条。
- `LiveScreen.playChannel` 改为 `controller.play(ch.lines, vm.savedLineIndex(ch), vm.settings)`，进入该台（含重启后、自动换台到该台）直接优先用上次成功的线路。
- `LivePlayerController` 线路轮询加回绕：`linesTried` 统计本轮已失败线路数，`linesTried < lines.size` 时下一条为 `(lineIndex + 1) % lines.size`，保证从记住的中间线路起播失败后仍会试完它之前的所有线路，而不是直接报错；`play / retry / switchLine` 重置计数。Media3→IJK 兜底、IJK 多 IPv4 轮询仍算同一条线路，不重复计数。

### D2 实机验证（临时测试源：死台A 10.255.255.1 / 好台FZTV-1 / 多线台[127.0.0.1:9 死线 + FZTV 好线]，测完已删并恢复用户 prefs）
- **查找源时信息框不关闭**：进入「死台A」：约 +5s 截图底部信息栏 `01 死台A · 立体声 · Media3`（中央 `Media3 加载中…`）；+13s（Media3 8.2s 超时切 IJK 后）仍显示 `01 死台A · IJK`（中央 `IJK 兜底加载中…`）；IJK 10s 超时后自动跳到「好台FZTV-1」，出画面约 2 秒后信息栏消失（+24s 截图已无信息栏、视频正常播放）。截图 `39_infobar_stays_while_finding_media3.png`、`40_infobar_stays_while_finding_ijk.png`。
- **正常起播后 2 秒关闭**：重启进入「好台FZTV-1」：+1.2s 截图信息栏可见（`02 好台FZTV-1 · FHD · 立体声 · Media3`），+4.7s 截图信息栏已隐藏。
- **记住并优先使用上次成功线路**：从抽屉切到「多线台」：先试第 1 条（127.0.0.1:9）失败后自动切第 2 条 FZTV 并出画面；prefs `workingLines["inftest|信息框测试|多线台"] = {"i":1,"u":"http://live.zohi.tv/..."}`。强停应用后重新进入（lastChannel 为多线台）：logcat 仅 1 次 `ExoPlayerImpl: Init`（没有先试死线的 Release/Init），+1.4s 截图中央加载中、底部信息栏 `03 多线台 · 2/2 · 立体声 · Media3`，+5s 已出画面且信息栏隐藏。截图 `41_saved_line_2of2_direct_start.png`。
- 恢复：测试源缓存 `channels_inftest.json` 已删，prefs 还原为用户原配置（`activeSub=push_1797513563826`、`lastChannel=push_1797513563826|港澳台|凤凰中文`），电视停在首页。

## 一·十二、死台也跳过：记住“全部线路失败”的结果（12-18）

在「一·十一」记住成功线路的基础上，把**死台结果**也持久化：一个频道所有线路都试完仍失败后记入 `deadChannels`，下次进入该台直接跳过，不再花 8~18 秒重测；整组都是死台时直接给出错误层，不空转。

### 规则
- **存储**：prefs `deadChannels`：`channelId -> {"t": 记录时间戳, "h": 全部线路 URL 的指纹(hashCode)}`；有效期 **24 小时**。线路列表变化（指纹不符）或过期后自动失效，下次重新实测。
- **标记时机**：`LiveScreen` 自动换台 effect 在 `controller.status.error != null`（所有线路 Media3→IJK→IPv4 轮询都失败）时调用 `vm.markChannelDead(ch)`，重复标记不刷新时间。
- **跳过逻辑**（`playChannel(ch)`）：进入频道时若 `vm.isChannelDead(ch)` 为真，不调用播放器，按同分组顺序循环跳到下一个「未被记住且本轮未试过」的频道；跳过 1 个提示「「死台A」上次无可用源，已自动跳过」，跳过多个提示「已跳过 N 个上次无可用源的频道」；途中把跳过的台加入 `autoTriedIds`，回到已跳过的台时说明本组都不可用。
- **整组已记住/只有单台**：`controller.showCachedFailure(lines, lineIdx, settings, "已记住无可用源")` —— 不发网络请求、直接以错误态显示错误层，文字为「已自动尝试本分组全部 N 个频道，均无可用源（已记住无可用源）」，按 OK 开抽屉换组；该接口保留了 `lines/lineIndex`，所以菜单键 `retry()` 仍可真实重测。
- **清除入口**：
  - 手动按菜单键重试错误频道 / 切换播放内核：先 `vm.clearChannelDead(activeChannel)` 再 `controller.retry()`，真实重测；若仍失败会再次记住；
  - 订阅源刷新成功：`clearDeadForSubscription(subId)` 清空该源下全部死台记录（线路可能已更新）；
  - 频道真正出画面：`saveWorkingLine` 顺带移除该死台记录。
- **历史/最近观看**：手动选到已记住的死台会被立即跳过，不再把死台写进最近观看（`switchTo` 改为 `selectChannel(target, addHistory=false)`，真正出画面时再由 ready effect 写入）。

### D2 实机验证（临时源 `deadt`：死台记忆[死台A 10.255.255.1 / 好台FZTV-1 / 死台B 127.0.0.1:9]、全死分组[全死1/全死2 127.0.0.1:9]；测完已删并恢复用户 prefs）
- 首次进入「死台A」：实测 Media3(8s)→IJK→全部失败后自动跳到「好台FZTV-1」；`deadChannels` 写入 `死台A {t,h}`，`lastChannel=好台FZTV-1`，`workingLines` 写入好台 i=0。
- 切到「死台B」：实测失败（3.2s Media3 + IJK 快速失败）→ 立即跳过已记住的「死台A」到「好台FZTV-1」，logcat 无死台A 的 ExoPlayer Init；`deadChannels` 记下 A、B 两个。
- 手动在抽屉选已记住的「死台A」：约 0.9 秒截图已显示顶部提示「「死台A」上次无可用源，已自动跳过」+ 底部 `02 好台FZTV-1` 正在播放；logcat 仅 1 次好台的 `ExoPlayerImpl: Init`，无死台A 网络请求（截图 `42_dead_cached_auto_skip_hint.png`）。
- 「全死分组」首次进入：全死1、全死2 依次实测失败（约 3.2s+3.2s）后停止，错误层「已自动尝试本分组全部 2 个频道，均无可用源（IJK 错误 -10000/0）」，两台记入 `deadChannels`（截图 `44_dead_group_real_fail_remembered.png`）。
- 重启后把 lastChannel 设为「全死1」再进入：**0.9 秒内**直接出现顶部「已跳过 2 个无可用源频道」+ 错误层「无法播放「全死1」/ 已自动尝试本分组全部 2 个频道，均无可用源（已记住无可用源）」，logcat 无任何 `ExoPlayerImpl: Init`（完全没有网络测试，截图 `43_dead_group_all_remembered_error.png`）。
- 在该错误层按菜单键重试：清掉「全死1」记录并真实重测（logcat 出现 1 次 Init→Release→IJK），仍然失败后时间戳更新并再次走缓存跳过；验证重试入口有效。

## 一·十三、学习千寻 TV 遥控操作并在本项目复刻（12-18）

实测记录见 `docs/千寻TV遥控操作记录.md`（千寻 `com.tv.qx 1.0.9` 带 FLAG_SECURE 无法截图，用 UIAutomator 控件树 + 按键注入 + 日志实测；含按键矩阵、频道/菜单面板结构、官方操作引导原文与未验证限制）。

**复刻结果（按确认方案）**：
- **上下/频道键**：下一台/上一台（默认一致；`换台反转` 开启后互换）。CH+/CH- 与方向键统一走 keyUp/keyDown 动作。
- **左右键 = 时移回看**：默认 keyLeft=TIME_REWIND / keyRight=TIME_FORWARD，Media3 窗口内 ±15 秒 seek，顶部提示「时移回看 -15秒 · 距直播 N秒 / 时移 +15秒… / 已回到直播」；IJK/FLV/不可 seek 源提示「当前频道不支持时移回看」；过滤异常巨大 liveOffset（曾出现 30525595 秒）避免错误距离。旧用户键位 `PREV_GROUP/NEXT_GROUP` 通过 `keyLayoutV2` 自动迁移并写回 prefs（自定义键位不动）。
- **OK 键**：选台抽屉（保留项目原有收藏/最近/分组 + 当前频道卡样式）；打开时自动定位当前台；左/右键跨列、上下选台、OK 切台关闭。数字输入中按 OK 取消数字并打开列表。
- **数字键 0~9**：居中大字数字 OSD；停止输入 1.5s 自动选台；**4 位全局编号 = 分组序号(2位)+组内序号(2位)**，不足补 0（2→0002、0102→卫视频道第2台、1002→港澳台第2台）；无匹配提示「无此频道：xxxx」。
- **MENU 键 = 播放设置**：右侧深色双栏面板（右列 4 分类；左列当前分类子项；默认 切换线路；上下选、左进子项归第 1 项、右回分类、OK 应用且面板不关闭、MENU/数字/CH键忽略、BACK 关闭；选中项 ● 标记）：
  - 切换线路：列出频道线路 `01 1080P/720P/线路`，OK 切指定线路重新起播并提示「已切换线路 N」，清死台记录；
  - 播放解码：IJK硬解 / IJK软解（新增 ijkSoftDecode，mediacodec=0 走软解）/ EXO解码（playerCore=MEDIA3）；
  - 画面比例：全屏拉伸(FILL)/原始比例(FIT)/4:3/16:9（后两者固定比例居中容器 + RESIZE_MODE_FILL，设置页同步新增选项）；
  - 其他设置：开机自启（autoStartOnBoot + BootReceiver/BOOT_COMPLETED）、换台反转、屏显时间（右上角时钟）、清空缓存（删除 channels_*.json 与 cacheDir，保留数据/记录，提示「缓存已清空」）、退出应用（finish）。
- **信息键**：顶部 OSD `频道名  xx.xKb/s`（speedKBps×8 或码率×1000），2.2s 隐藏。
- **返回键**：根预览键直接处理 KEYCODE_BACK（防止子焦点吞键）：菜单→抽屉→数字输入逐级关闭；无面板第一次弹「再按一次退出应用」，2 秒内双击 `Activity.finish()` 退出；原“返回开抽屉/退首页”逻辑移除。
- **媒体键**：无操作（与千寻一致）。错误层提示文案改为「按 OK 打开选台抽屉… · 按菜单键打开播放设置」，手动重试走 播放设置→切换线路（会清死台标记）。

**D2 实机验证**：上键凤凰中文→凤凰资讯；数字 `5`→CCTV16、`0102`→山西卫视、`1002`→凤凰资讯（跨分组），OSD 居中显示输入数字；数字+OK 打开抽屉；MENU 面板/切换线路 02（提示+●更新+菜单保持，线路失败自动回绕恢复）、4:3 画面信箱居中、换台反转后上键改为上一台；INFO OSD；时移：FLV 提示不支持、浙江卫视 HLS 左键 -15 秒/右键 +15 秒画面持续播放；BACK 单关面板、单按提示、2 秒内双击退出；退出应用生效。测试后恢复用户 prefs（aspect FIT/playerCore AUTO/reverse off/键位已迁移），APK 33 MB 已覆盖；截图 `45`～`51`。

## 一·十四、左右键换源、返回回首页 + 修复“原来能用的源无法播放/播放后卡住”（12-18 晚）

按新要求调整交互并修复播放稳定性：

- **左右键 = 上一个源 / 下一个源**：`keyLeft` 默认 `PREV_LINE`、`keyRight` 默认 `NEXT_LINE`（`keyLayoutV3` 把旧默认 `TIME_REWIND/TIME_FORWARD` 自动迁移，设置页遥控键位选项同步新增“上一个源/下一个源”）。播放中左/右键在当前频道线路列表循环切换并提示「已切换到线路 N/M · 清晰度」，手动切源清该台死台记录、停留本台错误层不自动跳台；单源频道提示「当前频道只有一个源」。时移回看仍保留为设置里的可选项（默认不再绑定左右键）。
- **返回键**：播放界面（无面板时）第一次提示「再按一次返回首页」，2 秒内再按回到软件首页（Live 销毁释放播放器）；软件首页连续两次返回才退出软件（`Activity.finish()`）。有菜单/抽屉/数字输入时第一次返回仍先关闭面板。
- **修复“原来可以用的源无法播放”**：
  1. 启动超时从 Media3 8s / IJK 10s 放宽为 12s，连接 10s / 读 15s；IJK `onPrepared` 后立即取消启动超时（原逻辑会把已正常起播的 IJK 在 10 秒时误杀并记成死台）。
  2. 纯音频线路识别：Media3 无视频轨（1s 复核）、IJK 无视频尺寸（prepared 后 2.5s 复核）一律按「无视频画面」失败并换线，不再出现黑屏有声还写入 `workingLines`（同时禁止无用 IP 重试）；清理历史误存的音频线路 workingLine。
  3. 死台记忆纠偏：只有“全程未出过画面”的频道才 `markChannelDead`；已播放过的台临时中断不记死台。升级后 `deadSchema=1` 清空一次旧版本误记的 `deadChannels`（CCTV1/CCTV4 等恢复重新检测）。
  4. `workingLines` 改为稳定播放 5 秒后才保存，避免刚出画面就卡顿的线路被记住，下次进入又命中卡顿源。
- **修复“播放一段时间后卡着不动”**：
  1. 新增播放卡顿看门狗：`status.ready` 后若进度连续 6 秒不前进，判为卡死并自动 `播放卡顿，自动重连`（Media3 先降级 IJK 同线重试，再轮询其余线路/换台），不再停在最后一帧。
  2. Media3 遇到 HLS 直播 `ERROR_CODE_BEHIND_LIVE_WINDOW` 不再直接判失败，先 `seekToDefaultPosition + prepare` 回到直播边缘重试（最多 2 次）再降级。
- **D2 实测**：大湾区卫视 line 0 稳定播放 30s+ 逐帧变化、无卡顿日志；左右键切 2/7、循环回 7/7 提示正确；播放界面 0.4s 内两次返回回软件首页（截图 53）；首页 2 秒内两次返回退出到 TV 桌面。凤凰中文 FLV 线路（43.152.224.209）在本机网络下约 5s 后确实会卡帧（Media3/IJK 均复现），新看门狗 6s 内识别并跳出，自动继续试线，不再永久卡死/误记死台；测试后已清理误存的 workingLine 并恢复用户偏好（lastChannel=凤凰中文、deadChannels={}、playerCore=AUTO）。APK 33 MB 已覆盖；截图 `52_left_right_switch_source.png`、`53_double_back_to_home.png`。

## 一·十五、全线路复测 + 修复“片头/宣传片被误存为成功源”（12-18 深夜）

对源内频道逐条线路实机复测（大湾区/三沙/兵团/浙江/山西/内蒙古/凤凰中文/凤凰资讯/凤凰香港），确认无卡死、无误记死台，并修掉一个新发现的问题：

- **问题**：部分线路是 19 秒左右的片头/宣传片（Media3 `STATE_ENDED`、IJK `MEDIA_INFO_VIDEO_COMPLETE`），旧逻辑把“出过画面且播放结束”当成成功源写进 `workingLines`，下次进入该台会再次播放这段片头，而不是真直播。
- **修复**：新增 `everLiveSource`（仅“真实直播流出画面后网络/卡顿/协议中断”才算；`播放结束` 不算）。线路以“播放结束”终止时通过 `onLineEnded(lineIndex)` 回调 `vm.clearWorkingLine()` 撤销该台保存的成功源；全部线路都失败时只有 `everLiveSource==false` 的频道才记死台（片头台不会既误存成功源又漏记死台）。`Phase 状态` 里市场常见的宣传片不再污染下次进入。
- **复测结论**：
  - 大湾区卫视、浙江卫视、山西卫视、凤凰资讯等有真实直播源的线路稳定播放，逐帧有变化，无卡顿日志；成功线路稳定 5s 后才写入 `workingLines`。
  - 三沙卫视两条线均为片头（日志 `core failure MEDIA3/IJK msg=播放结束 line=2/2 hadReady=true`），修复后 `workingLines` 不含三沙、按全片头台记死台跳过，不再反复播放片头。
  - 兵团卫视、内蒙古卫视（经电视直连 `nc` 实测服务器能连但分片数据不足/超时）无可用直播源 → 记死台跳过，属正确行为非误记。
  - 凤凰中文、凤凰香港 FLV（43.152.224.209）仍约 5s 卡帧，均为真实直播源中断，由 6s 看门狗自动换线，不被记死台。
- **收尾**：测试污染的工作线路/死台/最近观看已全部恢复基线（lastChannel=凤凰中文、workingLines 仅凤凰中文/凤凰香港/大湾区、deadChannels={}）；修复版 APK 已覆盖根目录，md5 一致。

## 一·十六、修复“正常播放一会儿又被切到下一个源 / 无端降级 IJK”（12-19 早）

- **问题**：凤凰中文等频道开始正常播放后，十几秒又被切到下一个源，画面正常时 IJK 又开始尝试。
- **根因**：上一轮为修复“播放后卡住”加的卡顿看门狗 `checkStall()` 用 `currentPosition` 是否前进判断卡死。但**直播流（尤其 FLV、直播边缘 HLS）的 `currentPosition` 本来就会停滞**，导致正常播放被误判成“播放卡顿，自动重连”→ 降级 IJK → 再误判 → 换线。实机日志证据：`playback stalled at 5534 ms (MEDIA3)` / `4459 ms (IJK)` 触发时，逐帧截图 MD5 一直在变、画面是正常直播内容。
- **修复**：卡顿判据从 `currentPosition` 改为“**持续缓冲中 + 完全没有新数据流入**”。
  - 正常播放（`status.buffering == false`，含 position 停滞的直播）一律不检测，直接重置计时。
  - 仅在 `buffering == true` 期间，Media3 看 `bufferedPosition` 是否推进、IJK 看 `tcpSpeed > 0`；有数据流入重置计时，完全无进展持续 12s（6s→12s，避免短暂网络抖动误伤）才判卡死并重连。
  - 真卡死仍可兜底（缓冲中且无数据 → 12s 后自动重连/降级/换线），但不再错杀正常播放。
- **D2 实测**：修复版进入凤凰中文 FLV 线路后连续约 100 秒，全程零 `LivePlayer` 降级日志（无卡顿重连、无 IJK 降级、无换线、无播放结束），频道保持凤凰中文、死台记录 `{}`，画面正常渲染（人物访谈直播）。测试污染已清理、偏好恢复基线，交付 APK 已覆盖根目录（md5 一致）。

## 一·十七、修复“播放几十秒画面卡住”（12-19 上午）

- **问题**：凤凰中文等频道播放几十秒后画面定格不动，长时间不恢复。
- **根因（诊断日志实证）**：加每秒诊断日志复现抓到——凤凰中文 line 4（43.152.224.209 FLV）等弱网线路带宽严重不足，播放器陷入“攒几秒→播几秒→再缓冲几十秒”循环：`state=2/buf=true`、`position` 卡死在 11174 长达 37 秒而 `bufferedPosition` 仍缓慢增长。上一轮（一·十六）把看门狗改为“只依据 bufferedPosition 是否推进”，这些弱线 bpos 一直慢慢涨，于是**永远不判卡死**，画面就定格几十秒。
- **修复**：卡顿看门狗改为“**持续缓冲 + 播放位置不推进**”双条件：
  - 正常播放（`buffering=false`）一律不计时（不误杀 position 本就停滞的直播/FLV）；
  - 进入缓冲后，只有 `currentPosition` 也卡住超过 12 秒才判“播放卡顿，自动重连”并降级/换线；边播边缓冲（position 仍推进）不判。
  - 新增 `bufferingCount` 统计本次线路缓冲次数；成功线路的记忆条件从“稳定 5 秒”收紧为“稳定 20 秒且期间缓冲 ≤1 次”，避免把频繁缓冲的弱线记成下次首选。
- **D2 实测**：
  - 弱线场景：凤凰中文 line 4 缓冲 12 秒后 `buffering stalled` 自动换线（修复前定格 37 秒才被动），随后逐线尝试直到找到能播线路，画面恢复变化。
  - 正常场景：大湾区卫视 line 0 连续 90 秒逐帧 MD5 一直变化、零卡顿/换线日志、频道不被误切。
  - 诊断用临时日志已全部移除。偏好恢复基线、死台记录 `{}`，交付 APK 已覆盖根目录（md5 b3bbdec0…）。

### 一·十七·约定、弱线卡顿判定固定为“双条件”（12-19 确认）

> 后续所有弱网/卡顿判定一律沿用此方案，不再改用看门狗/纯超时判卡。

- `checkStall()` 固定为“**持续缓冲（buffering=true）+ 播放位置（currentPosition）不推进**”双条件，缺一不可。`buffering=false` 一律不计时（不误杀 position 本就停滞的直播/FLV）。
- 不使用看门狗（纯超时/单看 bufferedPosition 增长）判卡：前者会错杀正常播放，后者会让 bpos 缓慢增长但画面定格的弱线永远不判卡。
- 代码注释中的“卡顿看门狗”措辞已统一改为“弱线卡顿判定（双条件）”，判定逻辑保持不变（阈值 `STALL_TIMEOUT_MS=12s`）。

## 一·十八、修复“多台手机微信扫码提示无法打开页面”（12-23）

- **现象**：D2 停在推送页，二维码 `http://192.168.1.88:10592`；电脑访问 HTTP 200 正常，但多台手机扫码均提示“无法打开页面”。
- **根因（非 app 服务/二维码问题）**：手机、D1、D2 与电脑都连在同一 AP（BSSID `16:89:cb:bb:e5:04`，5GHz 5180MHz），排除 AP 隔离与跨频段；但手机侧对 D2 的 ARP 邻居条目反复停在 `FAILED`（手机 `ping 192.168.1.88` 100% 丢包），而 D2→手机、手机→D1/电脑/网关均通。手机发 ARP 请求拿不到 D2 的及时响应，自然连不上 `192.168.1.88:10592`。
- **软件修复（`push/PushServer.kt`）**：推送页打开期间启动 `push-announcer` 守护线程，主动向同网段逐个发单播 UDP 小包（端口 10593，首次立即全扫 1..254，之后每 10 秒一轮；已访问过的手机每 2 秒定向保活）。手机内核收到来自电视 IP 的单播帧后自动学习/刷新 IP→MAC，打开推送页时不再卡在 ARP 请求。
  - 关键实现点：广播帧不会刷新手机的单播 ARP 条目，且 Android 应用沙箱读 `/proc/net/arp` 为 `Permission denied`，故必须主动单播扫描；`seenClients` 记录访问过的手机 IP 做定向保活；离开推送页 `stop()` 一并关闭 UDP socket 与线程。
- **D2 实测**：进入推送页后手机 `Udp: NoPorts` 77→78（收到电视定向单播），ARP `192.168.1.88` 由 `STALE` → `REACHABLE`；强制停止手机浏览器后 3 次独立重开推送页全部成功（`PushServer: GET / from 192.168.1.37`），ARP 全程 `REACHABLE`，无 FATAL/ANR。交付 APK md5 `2e5f03ce…`。

## 一·十九、导入支持 TXT 等多种播放列表格式（12-23 晚）

- **现象**：此前导入电视源只认 `#EXTM3U` / `#EXTINF`，推送 `.txt` 文件被 `looksLikeM3u` 直接拒绝；即便推送 `.txt` 订阅地址（如 `http://7789.cn/y/tv/001.txt`），解析器也会因缺少 `#EXTINF` 而“未解析到频道”。
- **`data/M3uParser.kt` 升级为通用播放列表解析器**（按内容自动识别，不依赖扩展名）：
  - M3U / M3U8（`#EXTINF` / `#EXTGRP` / `#EXTVLCOPT`、`url|User-Agent=...&Referer=...`）；
  - TXT 行式清单：每行纯 URL、`频道名,地址`、`频道名 地址`、`频道名\t地址`、`频道名|地址`、`分组,频道名,地址`、`序号,频道名,地址`、以及带 `#EXTINF` 的 `.txt`；纯 URL 用路径末段/主机名兜底命名；
  - PLS（`[playlist]` / `FileN=` / `TitleN=`）、XSPF（`<track><location><title>`）、ASX（`<asx><entry><ref href=>`）；
  - 支持 http/https/rtmp/rtsp/udp/rtp/srt/mms 等流地址，单条直播流地址也可直接作为订阅导入。
- **`data/TextCodec.kt`**：读取本地或远程列表时 UTF-8 严格解码失败自动回退 GB18030，解决国内 GBK 编码 txt 中文台名乱码。
- **`push/PushServer.kt`**：`looksLikeM3u` 改为按通用解析器探测频道；手机网页新增「粘贴文本」标签，上传文件取消格式限制并改用 `TextDecoder` 自动识别 UTF-8/GB18030，支持 `.m3u / .m3u8 / .txt / .pls / .xspf / .asx` 等文件与任意后缀订阅地址。电视端「推送」「添加订阅源」文案同步更新。
- **D2 实测**：TXT 纯 URL（2 频道）、TXT 频道名+分组+序号（3 频道 2 组）、TXT 带 `#EXTINF`、PLS、XSPF、ASX、远程 UTF-8/GBK `.txt`、单条流全部解析正确；无效内容返回 400 提示；用户已推送的 `http://7789.cn/y/tv/001.txt` 成功解析出 230 个频道（CCTV-1 综合等台名正常）；无 FATAL/ANR。交付 APK md5 `a5475289…`。

## 一·二十、修复遥控焦点/选台抽屉/时移快进到直播（12-23 晚）

### 1. 遥控选择框经常不显示、要多移动几次
- **根因 A（初始焦点请求不可靠）**：各页面/弹窗/抽屉均靠 `LaunchedEffect { delay(150~250); runCatching { requestFocus() } }` 一次性请求，低端电视首帧布局未完成时抛异常被吞或静默失败，进入页面后没有任何选择框，要按方向键焦点才出现（实测：从直播回首页/进设置页 2 秒后仍无焦点框）。
- **修复**：新增 `ui/FocusUtils.kt` 的 `FocusRequester.requestFocusWhenReady()`：等待两帧+150ms 让首次布局完成，`requestFocus()` 抛异常时每 100ms 重试（最多 24 次），并在成功/失败时打 `FocusUtil` 日志。已替换首页、设置页及子页、全部弹窗（ChoiceDialog/AddSourceDialog/SingleInputDialog）、全部频道网格、推送页、占位页、使用须知、直播页 `rootFocus` 与选台抽屉 `channelFocus`。注意**不能用 `withFrameNanos` 等帧**：静态界面无可调度帧时协程会一直挂起（第一版踩坑，焦点请求根本没执行）。
- **根因 B（焦点框看不见）**：
  - `TvPill` primary 按钮（如首页「进入直播」）聚焦时边框原为 `onPrimary` 白边 + 浅色底，几乎不可见 → 改为 `onSurface` 深/浅对比边框；
  - 设置左侧 `SettingsNavItem`、抽屉左侧 `DrawerGroupItem` 选中项蓝底时原 `focused && !selected` 才画框 → 改为选中项聚焦也用 `onSurface` 对比边，未选中用 `primary` 边；
  - 无点击行为的 `TvCard`（首页大引导卡）不再把内部按钮的聚焦聚合为整卡蓝框（`interactive = onClick != null`）。
- **实测（D2）**：冷启动后焦点直接在「进入直播」且深色边清晰；进入设置页蓝色选中项带白/深对比边；`FocusUtil requestFocus ok attempt=0`；首页/设置导航焦点框逐项可见。

### 2. 选台抽屉快速上下移动卡顿
- **根因**：抽屉行用 `TvCard` 带 `graphicsLayer` 缩放动画（每个可见行独立层+动画）；`ChannelLogo` 立即发起多镜像网络/解码请求；`now` 每秒变化使整个抽屉及行重组；分组切换后 `delay(180)` 无条件把焦点抢回频道行，快速移动时焦点被反复拉扯；抽屉半透明遮罩叠在视频层上增加合成。
- **修复（`ui/LiveScreen.kt`、`ui/Components.kt`）**：
  - 新增抽屉专用轻量 `DrawerChannelRow`（纯 Row + 背景/边框，不用 `TvCard` 的缩放动画/`graphicsLayer`/多层容器）；
  - `ChannelLogo` 增加 `deferLoadMs`：抽屉行传 260ms，快速滚过的行未停留就离开视口则不发起台标加载；`ImageRequest` 用 `remember` 复用；
  - `ChannelDrawer` 缓存 `groups/drawerGroups/list`（`remember` keys: selected/channels/favorites/history），节目时间按 30 秒粒度（`now = (now / 30_000L) * 30_000L`）；
  - 焦点只在首次打开抽屉或用户按 OK 选中某分组时交给频道列表（`focusToListTicket`/`appliedFocusTicket`），焦点在分组列上下移动时绝不抢焦点；
  - 抽屉遮罩改为不透明主题背景 `colors.background`；打开抽屉时隐藏右上角时钟（原被抽屉遮成残字）。
- **实测（D2）**：抽屉打开初始焦点在 CCTV-13 行；连续 270 键交替上下 + 30 连下/20 连上正常移动与滚动、无 ANR/焦点丢失。该电视 UI 本身较慢（首页纯焦点移动帧 50th 46ms；抽屉 150ms），优化后仍受硬件限制但无卡死；关/开台标对照证明台标非主因。

### 3. 播放时快速前进到当前直播卡死
- **复现日志**：连续快进到直播边缘后 Media3 停在 `buffering`，`currentPosition=102420` 不推进，12s 后被双条件判卡：`LivePlayer: buffering stalled core=MEDIA3 pos=102420 line=1/1 count=2` → `播放卡顿，自动重连` → AUTO 降级 IJK（画面重新起播/时移丢失，用户感知为卡死、不能正常播放）。
- **根因**：`seekRelative` 直接把目标 clamp 到 `liveEdge` 并 `seekTo(liveEdge)`（窗口末尾边界）且快速连按每次基于滞后 `currentPosition` 重复 seek；HLS 直播 seek 到窗口边界后 Media3 停在 buffering；随后被 12s 双条件判卡降级。
- **修复（`player/LivePlayerController.kt`）**：
  - 快进目标到达/越过直播边缘（1.5s 容差）时不再 seek 到边界，改用 `seekToDefaultPosition()`（走 live target offset）回到直播，提示「已回到直播」；
  - 连按合并：700ms 内连续 seek 以上次目标为基准累加；非边缘目标 clamp 到 `liveEdge - 1.5s`；
  - seek 后进入缓冲宽限 `SEEK_GRACE_MS=8s`：宽限内不判卡，4.5s 仍不推进则主动 `seekToDefaultPosition()` 恢复一次再顺延宽限；`BEHIND_LIVE_WINDOW` 重试也进入宽限。
- **实测（D2）**：回看后退 45s（画面 12月23日 20:50）→ 快速快进 ×12 后 OSD「已回到直播」、画面 20:51 继续推进，日志无 `buffering stalled/播放卡顿`、无 `IJKMEDIA Opening`（未降级），连续截屏 MD5 均变化。
- **交付**：APK md5 `d782195c…`，已覆盖根目录并安装 D2；基线偏好已恢复，电视停首页；无 FATAL/ANR。

## 一·二十一、最近观看新规则 + 首页“直播开始”小窗自动播放（12-23 晚）

### 规则（用户确认）
- 只有**同一频道单次连续正常播放满 5 分钟**才写入最近观看；快速切换的台不显示。
- 正常播放 = 出画面后 `ready && !buffering && error == null`；缓冲、无画面、出错不计时；切台/退出直播页清零重新计时；应用退后台期间不计时。
- 每个订阅源独立保存最近观看（`subId -> [channelId...]`，最新在前，每源上限 30）；首页只显示当前源的记录。
- 升级清空旧全局 `history`（旧数据混有快速切台记录），`recentSchema=2` 只迁移一次。
- 首页“直播开始”卡片：当前源有最近观看时，卡片内**小窗自动播放最新台（带声音）**，点击小窗或按“进入直播”全屏播放该台；无记录时保持默认引导并停在首页不自动播。

### 实现
- `AppViewModel.kt`：新增 `recentBySub`（prefs `recentBySub`）与 `recordRecentWatch(channel)` / `recentListFor` / `syncHistoryWithActiveSub`；`selectChannel`/`markWatched` 不再写最近观看（只更新 `lastChannelId`/当前分组）；`loadInitial` 迁移清空旧 `history`；切源/增删源同步当前源 `history`，删源时清理该源记录。`history` 仍作为当前源列表供 UI 使用。
- `LiveScreen.kt`：移除出画面即 `selectChannel(addHistory=true)` 的老逻辑；新增 `LaunchedEffect(channel?.id)` 每秒累计正常播放时长（`RECENT_WATCH_THRESHOLD_MS=300000`，判断前台 `Lifecycle.RESUMED`），满 5 分钟调用一次 `vm.recordRecentWatch(ch)`；切台/退出清零。
- `HomeScreen.kt`：`latestRecent = vm.historyChannels().firstOrNull()`；有记录时卡片显示 `MiniLivePreview`（独立 `LivePlayerController` + 公共 `LiveVideoSurface`，带“直播中 · 台名”角标、加载/失败提示，离开首页释放）+“最近观看 · 自动播放”+台名+“进入直播”；无记录保持“从直播开始”默认卡片；布局切换时重新聚焦按钮；最近观看空提示改为“观看满 5 分钟的频道会出现在这里”。
- `ui/LiveVideoSurface.kt`：抽出 Media3 PlayerView / IJK TextureView 渲染，直播全屏页与首页小窗共用；`LiveScreen` 渲染块改用它。
- 附带：`FocusUtils.requestFocusWhenReady(view=...)` 支持 Dialog 窗口焦点等待；切换订阅源/设置各弹窗的 FocusRequester 挪进 Dialog 组合并尝试初始焦点（该电视上弹窗初始高亮仍不生效，记为已知问题，不影响方向键使用）。

### D2 实测
- 升级首次启动：`recentSchema=2`、`history=[]`、`recentBySub={}`；首页默认引导卡片、无小窗、最近观看空。
- 快速切换：进直播播 CCTV-13 约 8s → 切台 → 约 8s → 回首页：最近观看仍空、无小窗。
- 满 5 分钟：进直播连续播 CCTV-13 320s（全程 Media3 稳定、无 LivePlayer 卡顿/无 IJK 降级）→ `recentBySub={"push_1798025080138":["...|CCTV-13 新闻"]}`；回首页出现“最近观看 CCTV-13”、直播开始卡片小窗自动播放 CCTV-13（画面/角标正常，日志 ExoPlayer Release→Init）；按“进入直播”全屏播同一台（小窗 Release→全屏 Init）。
- 每源独立：切到“第一个”源 → activeSub 改变、首页最近观看空、无小窗，`recentBySub` 仍保留 7789 的记录；切回 7789 → 最近观看与自动小窗恢复。
- 交付清理：测试记录清空（`recentBySub={}`、`history=[]`，保留 `recentSchema=2`），基线 activeSub=7789、lastChannel=CCTV-13、左右键时移、显示台标=true、showSourceList=true；无 FATAL/ANR。APK md5 `b000eefabf1c1f894d314468888e422e`。

## 一·二十二、选台半透明浮层 + 退出静音 + 焦点对齐修复（12-24）

### 1. 播放页 OK 选台改为半透明浮层（参考图样式）
- `LiveScreen.kt` 重写 `ChannelDrawer`：去掉全屏不透明遮罩与 `CurrentChannelCard`/旧 `DrawerChannelRow`，改为悬浮在画面左侧（左间距 40dp、上下 24dp、宽 456dp、圆角 22dp）的半透明深蓝浮层（`D9→C4` 渐变 + 1dp 浅色描边）；右侧和面板背后都能看到正在播放的视频。
- 布局：左侧 118dp 分组列（我的收藏 / 最近观看 / 各分组）；右侧频道列表：聚焦行蓝色 `#2F6BFF` 高亮 + 白边 + 左侧三条均衡器竖条，未聚焦行显示 2 位台号描边小框 + 频道名 + 当前节目（无 EPG/无节目时回退显示分组名）+ 线路数；当前播放频道未聚焦时也有淡淡的底色提示。
- 焦点逻辑：打开浮层定位当前频道并聚焦；在频道列表上下浏览只移动焦点，**不切换、不暂停当前播放**（实测日志无 ExoPlayer Init/Release、无 LivePlayer 日志，画面继续推进）；按 OK 才换台并关闭浮层。分组列聚焦时实时切换右侧列表（`onFocused` 更新 selected，不抢焦点），按 OK 或 RIGHT 回到频道列表；首个频道行挂 `FocusRequester`，selected 变化只滚动频道列表。
- 打开浮层时不再隐藏右上角时钟（新浮层在左侧，不会遮挡时钟）；底部信息栏仍在浮层打开时隐藏。

### 2. 退出应用 / 退到电视界面后后台仍在播放声音
- 根因：`MainActivity` 默认 standard 启动模式，`am start` 或异常路径会出现多个 Activity 实例叠在同一任务；第一次退出只 finish 最上层，下面旧实例/首页小窗继续出声。另外只做 finish 时小窗控制器依赖 Composition dispose 释放，时序不可靠。
- 修复：
  - `AndroidManifest.xml`：MainActivity 加 `android:launchMode="singleTask"`，杜绝重复实例。
  - `MainActivity.onStop()`：调用 `LivePlayerController.pauseAllForBackground()`；退到电视桌面/熄屏/被覆盖时立即静音并暂停。
  - 新增 `ui/PlaybackLifecycle.kt`：`Context.findActivity()`、`PlaybackLifecycleEffect(controller)`（ON_STOP → pauseForBackground，ON_START → resumeAfterBackground）、`exitAppToHome(activity)`（先 `LivePlayerController.releaseAll()` 再 `finishAndRemoveTask()`，失败回退 finish）。`LiveScreen` 全屏控制器与 `HomeScreen` 的 `MiniLivePreview` 都接入该 effect；AppRoot 的退出、Disclaimer 退出、播放菜单「退出应用」统一走 `exitAppToHome`。
  - `LivePlayerController`：新增 `backgroundPaused` 与 `pauseForBackground()`（Media3 音量置 0 + `playWhenReady=false`；IJK `setVolume(0,0)+pause()`；重置卡顿/缓冲计时）、`resumeAfterBackground()`（恢复音量并重新 play/start）；`timeoutRunnable` 在后台期间不判连接超时；`checkStall()` 后台不判卡；Media3 `playWhenReady` 与 IJK `onPrepared` 的 `mp.start()` 在后台时不自动起播；伴生对象维护 `activeControllers` 弱生命周期集合，提供 `pauseAllForBackground()` / `releaseAll()`；`release()` 从集合移除。

### 3. D2 页面遥控上下移动显示错位
- 复现到两类问题：① `TvCard`/`TvPill` 聚焦时用 `graphicsLayer` 缩放（卡片 1.035、胶囊 1.05），焦点框/卡片比相邻项大一圈，且旧焦点项缩放回落动画期间看起来错位；② 首页和全部频道的空间焦点搜索不可控：进入直播按 DOWN 会跳到第二张最近观看卡片、按 RIGHT 会落到「推送」列，频道网格首行上移直接跳到「返回」等。
- 修复：`Components.kt` 的 `TvCard` / `TvPill` 去掉 `animateFloatAsState + graphicsLayer` 缩放（`TvCard` 删除 `animateScale` 参数），聚焦只保留 3dp 高对比边框，焦点框与卡片边界严格对齐（同时减少低端电视图层开销）。
- `HomeScreen`：`进入直播` 按钮 `focusProperties { down = 第一张最近观看卡片; right = 直播导航格 }`，第一张最近观看卡片 `up = 进入直播`，导航第一格「直播」挂 `liveNavFocus`；无最近观看时 down 取消。
- `ChannelsScreen`：`返回` 挂 `backFocus`（down→首个分组胶囊），分组胶囊 `up→返回`、`down→频道网格首卡`（首个胶囊挂 `firstChipFocus`），`ChannelGrid` 复用外部传入的 `firstFocus`，首行（index<3）卡片 `up→首个分组胶囊`；`FavoritesScreen` 返回键 `down→收藏网格首卡`。
- 实机（D2，纯遥控）：首页 DOWN→第一张最近观看（CCTV-2 财经）、UP→进入直播、RIGHT→直播格、UP→顶栏订阅源；全部频道首卡 UP→分组胶囊、UP→返回、DOWN→胶囊→首卡；设置页纯遥控进入初始焦点在「订阅源与节目单」，DOWN→播放→选台与频道列表，焦点框与内容对齐。

### D2 验证与交付
- 选台浮层：打开后 CCTV-2 画面继续播放；DOWN x2 焦点到 CCTV-4 未换台（无 ExoPlayer Init/Release、无 LivePlayer 日志）；LEFT→分组列、UP→最近观看列表实时切换、DOWN→未分组恢复；RIGHT→频道列表，DOWN 两次 OK 换到 CCTV-6（ExoPlayer Release+Init）。
- 退出静音：首页 `BACK x2` 后 `ExoPlayerImpl: Release`、`dumpsys audio` 无 hongtv 条目、hongtv Activity 记录 0、`topResumedActivity` 回到系统界面；按 HOME 时音频状态 `paused / clientVolume`；重新用 `am start` 调起后音频 `started`，重复调起去重后实例数仍为 1。
- 基线偏好已恢复（activeSub=7789、lastChannel=CCTV-2 财经、recentBySub 两条、keyLeft/Right=时移、playerCore=AUTO），电视停首页；全程无 FATAL/ANR。
- 最终 APK md5 `b57188ff4792c00a40546030da3669e2`；根 README 截图 `docs/images/{home,live,drawer}.jpg` 同步更新。

## 一·二十三、正式签名发版 v1.0.1（12-24）

- 发版口径（用户确认）：新建正式签名密钥并配置 release 构建、新建 `v1.0.1` 正式 Release（保留 v1.0.0 历史）、协作文档 `AGENTS.md` 暂不提交。
- 签名配置：
  - `tvapp/release/yuanzhibo-release.jks`（PKCS12，RSA 4096，有效期 10000 天，别名 `yuanzhibo`，证书 DN `CN=YuanZhiBoTV, OU=Personal, O=mtvtopcom, C=CN`），证书 SHA-256 `001bd8ab08486de0e4e846001b32026cc9273373274f6fa400a2d99679abe4dc`；jks sha256 `fe420057fd30a22b3029438392d7b777b8d3ad0704fd2b2c5ca5b576e1c285bc`。
  - 密码存本机 `tvapp/release/keystore.properties`，根 `.gitignore` 新增 `/tvapp/release/`、`*.jks`、`*.keystore` 排除，严禁提交；**后续所有正式版必须复用同一把密钥，否则用户无法覆盖升级**。
  - `tvapp/app/build.gradle.kts`：升级 `versionCode=2` / `versionName=1.0.1`；读取 `rootProject.file("release/keystore.properties")`，存在时配置 `signingConfigs.release`（开启 v1/v2/v3 签名）并绑定到 `buildTypes.release`；文件缺失时不影响 debug/未签名 release 构建。
- 正式包校验：`apksigner verify` v1/v2/v3 全部通过、无 debuggable 标记；`aapt dump badging` `versionCode=2 versionName=1.0.1`，ABI `armeabi-v7a` + `arm64-v8a`；根目录交付 `源直播TV-1.0.1-release.apk`（25652738 字节，md5 `1c80f83b90182408f5714ec727ec892c`，sha256 `8622fa6eb9870fc52d32f2c63c0d3e2144ddac15069c04288b357527f73ffaf0`）。
- D2 切换安装与数据保护：正式包不可 debuggable，`run-as` 不可用且电视未 root，故先 `adb exec-out run-as ... tar cf - shared_prefs files` 备份全部用户数据（1.2 MB，3 个订阅源、收藏、3 条最近观看、8 条成功线路、频道缓存），卸载 debug 旧包；用同签名临时 `isDebuggable=true` 包过渡并 `adb push` + `run-as tar xf` 恢复数据；移除临时标志重建干净正式包后覆盖安装（同签名保留数据）。注意 `adb exec-out run-as ... tar xf - -C . < backup.tar` 会挂起，须先 push 到 `/data/local/tmp` 再解压。
- D2 验证：versionName=1.0.1；首页完整显示原 `7789` 源、`直播中 · CCTV-13 新闻` 小窗与 3 条最近观看；首页 `BACK x2` 后 `dumpsys audio` 无 hongtv 条目、无 FATAL/ANR；重新调起停首页，单实例正常。

## 二、32 位播放保障（重点）

1. APK 只打 `armeabi-v7a` 与 `arm64-v8a`。IJK 已换成 **debugly/ijkplayer 的 `k0.8.9-beta-260526101841` 预编译 AAR（`ijkplayer-cmake-release.aar`，日志版本 `2a5114f`，FFmpeg 4.0 + OpenSSL 1.1.1w，每个 ABI 合并为单个 `libijkplayer.so`）**，支持 HTTPS。已固化为 `app/libs/ijkplayer-java-0.8.9.jar`、`app/src/main/jniLibs/armeabi-v7a/libijkplayer.so`（6.9 MB）、`app/src/main/jniLibs/arm64-v8a/libijkplayer.so`（7.9 MB）。
2. `app/build.gradle.kts`：`abiFilters += listOf("armeabi-v7a", "arm64-v8a")`；32 位电视直接取 v7a 目录。
3. 实机（D2：小米电视，Android 14，`ro.product.cpu.abi=armeabi-v7a`，1920×1080，density 320）验证：
   - **Media3（默认）**：FZTV-1、CCTV-4 中文国际（欧）真实播放，1080p，信息栏 `FHD / 立体声 / Media3`
   - **IJK（强制）· HTTPS**：CCTV-4 中文国际（欧）正常播放（日志 `Opening 'https://dash2.antik.sk/...ts'`、`FFP_MSG_VIDEO_RENDERING_START`、1280×720），信息栏 `立体声 / IJK`
   - **IJK（强制）· HTTP**：FZTV-1 正常播放，信息栏 `FHD / 立体声 / 376KB/s / IJK`
   - **自动内核（AUTO）**：Media3 优先，失败自动切 IJK；HTTPS 线路同样允许走 IJK 兜底

### IJK（FFmpeg 4.0 + OpenSSL 1.1.1w 单 so 版）已适配的问题

| 问题 | 处理 |
|---|---|
| HTTPS 需要 TLS；若把 URL 主机改写为 IP，会破坏 SNI / 证书校验 | **HTTPS 线路不做 IPv4 改写**，保留域名直接交给 IJK + OpenSSL（实测通过） |
| HTTP 线路若走该版本 DNS 缓存，可能只取到 IPv6 后 `connect fail` | 仅对 `http://` 线路由应用侧解析全部 IPv4，把 URL 主机改写为 IPv4 并轮询重试；同时用 `X-Pad: \r\nHost: <domain>` 占位头让 FFmpeg 识别自定义 Host 并跳过默认 IP Host（否则 CDN 403） |
| 旧版 IJK 对 `OPT_CATEGORY_FORMAT` 选项敏感 | 仍只设置 `OPT_CATEGORY_PLAYER` 选项（framedrop、mediacodec 系列）；自定义请求头走 `setDataSource(ctx, uri, headers)` |
| 流中断 / 线路失效 | 逐 IPv4、逐线路尝试；全部失败显示错误覆盖层（OK 开抽屉换台，菜单键重试） |

> 结论：Media3 与 IJK 均已在 32 位 D2 电视上实播通过；IJK 现已同时覆盖 HTTP 与 HTTPS 兜底。

## 三、构建与安装

```bash
cd tvapp
# 需要本机 Android SDK（android-35、build-tools 36）与 JDK 17；local.properties 中 sdk.dir 指向本机 SDK
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.hongtv.tv/.MainActivity
```

交付 APK：`../源直播TV-1.0.0-debug.apk`（debug 签名，约 33 MB，含 arm64-v8a + armeabi-v7a、OpenSSL 版 IJK 单 so、Coil 与 ZXing；可安装到 D1/D2 电视）

## 四、目录结构

```
tvapp/
├── app/src/main/java/com/hongtv/tv/
│   ├── MainActivity.kt              # 单 Activity + 沉浸全屏 + keepScreenOn
│   ├── AppRoot.kt                   # 路由状态机（AppScreen）与全局提示
│   ├── AppViewModel.kt              # 订阅源/频道/收藏/历史/EPG/设置的唯一状态源
│   ├── data/
│   │   ├── Models.kt                # Channel / StreamLine / Subscription / EpgProgram + JSON
│   │   ├── M3uParser.kt             # M3U/M3U8 解析与同名合并多线路
│   │   ├── EpgParser.kt             # XMLTV 解析（.xml/.gz，+/- 时间窗裁剪）
│   │   ├── EpgUtil.kt               # 当前/下一节目选择
│   │   └── SettingsStore.kt         # AppSettings 定义与 SharedPreferences 读写
│   ├── player/LivePlayerController.kt # Media3 + IJK 编排、降级、IPv4 改写、统计
│   └── ui/
│       ├── theme/Theme.kt           # 浅色/深色 M3 色板 + 界面缩放
│       ├── Components.kt            # TvCard/TvPill/ChannelLogo/源切换对话框等
│       ├── DisclaimerScreen.kt / HomeScreen.kt / ChannelsScreen.kt
│       ├── LiveScreen.kt            # 播放画面、三行信息栏、选台抽屉、错误层
│       ├── SettingsScreen.kt        # 5 个设置分类 + 订阅源管理 + 选项/输入对话框
│       └── PlaceholderScreen.kt
├── app/src/main/jniLibs/            # OpenSSL 版 IJK 单 so：armeabi-v7a 6.9MB + arm64-v8a 7.9MB
├── app/libs/ijkplayer-java-0.8.9.jar
├── app/src/main/AndroidManifest.xml
└── screenshots/                     # 实机截图（见下）
```

## 五、实机验证记录（D2：192.168.1.88:5555）

| 项目 | 结果 |
|---|---|
| 安装启动 | COLD 启动约 2.0s 显示首页；首次显示使用须知；同意后自动拉取默认源（97 分组 / 2188 频道，约 1~2 秒） |
| 首页 | 顶部源胶囊、日期时钟、引导大卡、3×3 导航、最近观看（有历史后展示频道名 + 当前节目）|
| 播放（AUTO/Media3） | 默认源中大量线路本身已失效（如 CCTV-1 直连被拒）；切到可用频道 FZTV-1 / CCTV-4 欧洲后 1080p 正常播放；错误覆盖层对失效线路正常提示并自动试完所有线路/内核 |
| 播放（强制 IJK） | HTTPS（CCTV-4 欧）与 HTTP（FZTV-1）均正常出画面；信息栏徽标 `IJK` + `FHD`/`立体声`/码率/速率正常 |
| 信息框自动收起 | 进入播放 / 换台时底部信息栏出现，约 2 秒后自动消失；打开选台抽屉时隐藏；连续截图（1.6s 可见 / 6s 已隐藏）验证通过 |
| 节目单 | 用本地 XMLTV（FZTV1.cn / CCTV4Europe.cn）联调：信息栏当前节目/进度/剩余时间/下一档、频道卡片、最近观看、抽屉当前卡均显示正确；测试后已移除本地 EPG 地址 |
| 选台抽屉 | OK/返回打开，自动滚动到当前分组与当前频道并聚焦；分组菜单、当前频道卡、频道列表正常 |
| 全部频道 | 分组胶囊自动定位当前分组（China）；频道卡片三列网格；焦点环正常（遥控器操作） |
| 订阅源管理 | 列表/统计/添加对话框/操作菜单渲染正常；添加走与默认源相同的拉取解析链路 |
| 外观 | 浅色默认；切换深色生效并持久化，已恢复浅色；界面大小、启动页设置持久化 |
| 遥控返回 | 播放 → 返回（呼出抽屉）→ 返回（退出播放回首页）实测通过 |

说明：源里的 2188 个频道来自公开聚合列表，包含大量失效/非 HLS（YouTube 等）线路，属源质量问题；可用频道（FZTV-1、CCTV-4 欧等）已验证正常。台标已接入真实图片加载：自有 GitHub 台标库 fork（mtvtopcom/myTVlogo）+ 6239 个标准名 / 8228 条别名的归一表 → 订阅源 tvg-logo → 台名首字色块占位。

## 六、已知限制与后续

- IJK 采用第三方开源预编译版本（debugly/ijkplayer fork，LGPL/GPL 系许可）；升级时替换 jar + 两个 so 即可。默认内核仍是 Media3
- 未实现：3 字幕与画质、7 投屏与扩展、8 网络与代理；独立节目表/搜索/多屏为占位入口；Xtream / Stalker / WebDAV 订阅源类型尚未解析（当前支持 M3U/M3U8）；EPG 仅 XMLTV
- 数据持久化当前为 SharedPreferences + JSON 缓存（未落 Room；接口已集中在 AppViewModel，后续可无痛替换）
- 二维码分享、融合频道创建、频道排序/隐藏未做
- 建议下一步：补独立节目单与搜索页；补 Room 与 Xtream/Stalker 多源类型；补融合频道创建与设置 3/7/8 模块

## 七、会话增量记录（2026-12-27 11:10）

- 会话主要目的：重梳 `EXO / IJK硬解 / IJK软解` 播放流程与“卡顿误跳下一个源”逻辑，解决同源 EXO 正常但 IJK 失败、以及弱线轻卡顿被过早切换的问题（D2 场景）。
- 完成的主要任务：
  - `LivePlayerController` 增加 IJK 同线重试链路：先走域名直连，失败后才启用 IPv4 直连轮询；硬解异常时同线自动切软解重试一次。
  - 卡顿判定触发后新增“同线重连一次”机制，避免首次短时抖动就直接切下一条线路。
  - `LiveScreen` 调整频道级自动换台：当前频道已出过画面且错误为“播放卡顿，自动重连”时保持本台，不再自动切下一频道。
  - 执行 `./gradlew :app:compileDebugKotlin` 编译校验通过。
- 修改文件：
  - `tvapp/app/src/main/java/com/hongtv/tv/player/LivePlayerController.kt`
  - `tvapp/app/src/main/java/com/hongtv/tv/ui/LiveScreen.kt`
  - `智能体留言板.md`

## 八、会话增量记录（2026-12-27 11:37）

- 会话主要目的：在 D2（`192.168.1.88`）上直接实测并复盘“EXO 正常而 IJK 失败”“弱线轻卡顿被过早切线/切台”的真实表现，现场发现问题并修复。
- 完成的主要任务：
  - D2 实测覆盖：凤凰中文第 `5/17/23` 线路，分别验证 `IJK硬解`、`IJK软解`、`EXO` 的行为差异并抓取 `LivePlayer` 日志。
  - 确认现象：`IJK` 下第 17 线路出现 `IJK 错误 -10000/0`（硬解失败后软解重试仍失败），第 23 线路出现连接超时；`EXO` 下对应线路未触发失败日志。
  - 新发现并修复：弱线“卡顿后同线重连”阈值仍偏紧，第二次卡顿就切下一线；将 `MAX_STALL_RECONNECT_SAME_LINE` 从 `1` 调整为 `2`（允许两次同线重连后再换线）。
  - D2 回归结果：第 5 线路实测日志显示 `stall reconnect attempt=1/2`、`attempt=2/2`，第三次卡顿才换到第 6 线路，符合“先保当前源再换线”的预期。
  - 构建与部署：完成 `assembleRelease` 并回装 D2，确保设备实测基于最新代码。
- 修改文件：
  - `tvapp/app/src/main/java/com/hongtv/tv/player/LivePlayerController.kt`
  - `tvapp/README.md`

## 九、会话增量记录（2026-12-27 14:54）

- 会话主要目的：在 D2（`192.168.1.88`）立即开展连续压测，重点排查“播放不流畅”与“乱切换源（线路自动跳转）”。
- 完成的主要任务：
  - 进行多段实机压测并抓取 `LivePlayer` 日志（IJK 硬解、EXO、手动选线场景）。
  - 复现到“手动选线后发生错误仍继续自动轮询下一线”的乱切源行为。
  - 新增“手动选线锁定”机制：手动切线后仍允许同线内重连/硬软解重试，但不会自动跳到其他线路，直接停在当前线错误层。
  - 验证结果：D2 日志出现 `line locked by user, stop auto line switching ...`，确认已阻断手动选线后的自动跳线；同时保留自动模式下的正常自愈重连能力。
  - 同步保留此前卡顿容忍策略：同线卡顿重连上限为 2（`attempt=1/2`、`attempt=2/2` 后再决定后续处理）。
- 修改文件：
  - `tvapp/app/src/main/java/com/hongtv/tv/player/LivePlayerController.kt`
  - `tvapp/README.md`

## 十、会话增量记录（2026-12-27 17:11）

- 会话主要目的：针对 `凤凰中文` 第 5 线路（`http://43.152.224.209/qctv.fengshows.cn/live/0701pcc72.flv`）开展专项实测，定位“秒播后几秒卡顿”的根因，并优化流畅性与稳定性。
- 完成的主要任务：
  - D2 实测对照：同一线路分别在 EXO / IJK 下连续压测，确认两种内核都出现“首开快、随后周期性卡顿”。
  - 关键诊断结论：卡顿发生前后并非固定解码崩溃，IJK 常见 `speed=6~11KB/s` 的低速持续流入，EXO 常见 `speed=0KB/s` 且无近期数据流；说明该线路在电视侧是“突发+长尾低吞吐”特征，秒播不代表后续稳态带宽充足。
  - 播放器侧优化：
    - Media3 增大缓存窗口（`min/max/playback/rebuffer`）以减少弱网抖动；
    - IJK 增加缓冲参数（`packet-buffering/infbuf/max-buffer-size/max_cached_duration/min-frames`）并启用 `reconnect`；
    - IJK 请求补齐通用请求头（`User-Agent/Accept/Connection`），降低被源端默认策略限速概率；
    - 卡顿判定改为“有数据流入时放宽超时”（22s），手动锁线且有数据流入时进一步放宽到 45s。
  - 乱切换治理补强：
    - 新增 `isManualLineLocked` 暴露给上层；
    - `LiveScreen` 在手动锁线失败时禁止自动换台，停留当前频道；
    - D2 日志确认：出现 `line locked by user, stop auto line switching ...`，并保持在 `5/23`。
- 修改文件：
  - `tvapp/app/src/main/java/com/hongtv/tv/player/LivePlayerController.kt`
  - `tvapp/app/src/main/java/com/hongtv/tv/ui/LiveScreen.kt`
  - `tvapp/README.md`

---

## 十一、会话增量记录（2026-12-27 21:35）

- 会话主要目的：修复用户报告的 4 个问题：(1) 同一源导入后多线路频道只显示一个源；(2) TXT 源排序错乱；(3) MENU 菜单线路列表不能滚动；(4) 凤凰新闻台小窗能播但全屏报"无有效源"。
- 完成的主要任务：
  - **问题 1（线路合并）**：经分析和 D2 实测，`M3uParser` 的 `Builder.add()` 合并逻辑正确——同分组同名频道用 `"$group\u0001$name"` 为Key合并。7789 TXT 源中凤凰中文 23 条线路全部正确合并（D2 截图确认角标 23）。用户的问题可能出自缓存未刷新或其他特殊格式源文件。
  - **问题 2（TXT 排序）**：确认 TXT 源排序就是文件中 `#genre#` 分组标记的出现顺序（如超清频道→贵州频道→港澳台→央视频道），与代码逻辑无关。新增 `M3uParser.build()` 中的分组智能排序——按权重排列：央视(0)→卫视(1)→地方(2)→港澳台(3)→国际(4)→其余(5)，同分组内保持原文件顺序。另外 `clearCaches()` 现在会强制重新加载当前源，确保清缓存后排序立即生效。
  - **问题 3（菜单线路滚动）** ✅：MENU→切换线路 左侧列由 `Column + forEachIndexed` 改为 `LazyColumn + itemsIndexed`，加 `rememberLazyListState()` + `LaunchedEffect(menuOption)` 自动滚动到焦点项。D2 实测确认 23 条线路从 01 到 23 全部可滚动访问。
  - **问题 4（小窗播但全屏报无源）** ✅：在 `AppRoot.kt` 的 `onPlayChannel` 回调中，于导航到 Live 页面前先调用 `vm.clearChannelDead(channel)` 清除死台记录。首页 `MiniLivePreview` 独立 Controller 不检查死台、可正常播放，但进入 `LiveScreen` 时 `playChannel()` 会检查死台——之前可能因历史播放失败被标记为死台，导致明明小窗能播但全屏被跳过。
- D2 实测确认：
  - 菜单线路列表可正常上下滚动到底（01→23 全覆盖）
  - 凤凰中文 23 条线路角标显示正确
  - 应用正常播放、退出无残留
- 修改文件：
  - `tvapp/app/src/main/java/com/hongtv/tv/ui/LiveScreen.kt`（菜单 LazyColumn 滚动）
  - `tvapp/app/src/main/java/com/hongtv/tv/AppRoot.kt`（进入播放前清死台）
  - `tvapp/app/src/main/java/com/hongtv/tv/data/M3uParser.kt`（分组智能排序）
  - `tvapp/app/src/main/java/com/hongtv/tv/AppViewModel.kt`（clearCaches 强制刷新）
  - `tvapp/README.md`

---

## 十二、弱线路自适应缓冲优化（2026-12-28 13:20）

- 会话主要目的：优化弱线路（慢源）的播放连续性——某些频道只有一个能用但速度很慢的源，在正常缓冲配置下会频繁卡顿。
- 完成的主要任务：
  - **自适应缓冲策略**：在 `LivePlayerController` 中实现三级弱线检测与缓冲升级机制：
    - **Level 0（正常）**：Media3 min/max=30-60s, playback/rebuffer=2.5-6s；IJK 8MB/30s/100帧。卡顿阈值 12s。
    - **Level 1（弱线）**：Media3 60-120s/8-15s；IJK 16MB/60s/200帧。卡顿阈值最低 30s。
    - **Level 2（极弱线）**：Media3 120-240s/15-25s；IJK 32MB/120s/300帧。卡顿阈值最低 60s。
  - **弱线检测逻辑**（`detectWeakLine`）：每秒在 `updateStats` 中执行
    - 滑动平均速率（指数移动平均 α=0.3）低于 50KB/s 且缓冲次数 ≥2 → 升级到 Level 1
    - 缓冲次数 ≥4 或速率极低（< 25KB/s）→ 升级到 Level 2
    - 检测到升级后在缓冲状态下自动重建播放器，使用更大缓冲参数
  - **安全机制**：
    - 10 秒冷却期防止短时间内反复重建（`WEAK_LINE_REBUILD_COOLDOWN_MS`）
    - 切换线路时重置全部弱线状态
    - 卡顿重连时保留并升级弱线等级，避免降回 Level 0
    - 仅在已出画面（`everReadyInPlay`）后才触发重建
  - **UI 诊断**：缓冲诊断框（`BufferInfoPanel`）新增弱线模式标记（⚡弱线 / ⚡⚡极弱线）和对应卡顿阈值提示
  - **D2 实测验证**：
    - 凤凰中文第 17 线路（当前不可用）：弱线检测正确升级到 L2，重建后仍超时→正确判定为死线
    - CCTV-5 体育等正常线路：不触发弱线检测，快速起播不受影响
    - 应用正常播放/退出无回归
- 修改文件：
  - `tvapp/app/src/main/java/com/hongtv/tv/player/LivePlayerController.kt`（+187 行核心逻辑）
  - `tvapp/app/src/main/java/com/hongtv/tv/ui/LiveScreen.kt`（BufferInfoPanel 弱线显示）
  - `tvapp/README.md`

---

## 十二·补、AUTO 模式 HLS 源跳过 IJK 兜底（2026-12-29 15:30）

- 会话主要目的：分析 Media3 与 IJK 的兜底必要性，优化 AUTO 模式下的失败重试效率。
- 分析结论：
  - 从 D2 全部历史 logcat 和实测记录中，**未找到一例 "Media3 播放 HLS 失败但 IJK 成功" 的案例**
  - 每次 Media3 对 HLS 超时/错误，IJK 兜底也会遇到相同问题（源不可达是网络层问题，不是内核问题）
  - IJK 兜底一条线路额外消耗 12-15 秒，且 `reset()` 有 ANR 风险
  - 非 HLS 源（FLV/RTMP/HTTP-TS）理论上 IJK 的 FFmpeg 更宽容，仍值得保留兜底
- 完成的修改：
  - `onCoreFailure` 中 AUTO 模式 Media3 失败的降级分支增加 `isHlsUrl()` 判断
  - HLS 源（路径以 `.m3u8` / `.m3u` 结尾）：**跳过 IJK 兜底**，直接进入下一条线路轮询
  - 非 HLS 源（FLV/RTMP 等）：**保留 IJK 兜底**，行为不变
  - 用户手动选择 "IJK 硬解" / "IJK 软解" 不受影响（`settings.playerCore != "AUTO"`）
- 预期效果：一条 HLS 死线路从原来的 "Media3 12s + IJK 12s = ~24s" 缩短为 "Media3 12s"，23 条全死线路节省约 4-5 分钟
- 修改文件：
  - `tvapp/app/src/main/java/com/hongtv/tv/player/LivePlayerController.kt`（+15 行）
  - `tvapp/README.md`
