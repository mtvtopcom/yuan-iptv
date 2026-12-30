# 源直播TV（YuanZhiBoTV）项目 AI 协作基础文档

> **文件定位**：本文件是本项目给所有 AI 编码工具（Trae / Cursor / Claude Code / Windsurf / Codex 等）使用的统一协作上下文与开发约束文档。
> 在 Trae 中可将其加入「项目规则」（或用 `@AGENTS.md` 附加到对话）；在其他工具中可直接作为 `AGENTS.md` 自动加载。
> **要求：任何 AI 在本工程做任何修改前，必须先完整阅读本文件第 1～3 节；修改涉及的模块后再对照第 5～7 节；交付前按第 9 节 SOP 验证。**
> **多智能体协同**：本项目有多个 AI 智能体并行工作，开工前必须阅读根目录 [`智能体留言板.md`](智能体留言板.md) 末尾最近 20 条留言与「当前认领看板」，改共享文件/红线/发版前先留言认领或同步，交付后追加结果留言（只追加，不改写他人留言）。
>
> 文档维护基线：2026-12-30，正式版 `v1.0.6`（versionCode 7，正式签名，Git tag `v1.0.6`）、根目录 APK `源直播TV-1.0.6-release.apk`（md5 `e983cde45275a1c121b2dd4e34f08ca8`）、GitHub Release `v1.0.6`。
> 更细的历史截图与逐次实测数据见 `tvapp/README.md`（开发日志 一 ～ 一·二十二）、`.workbuddy/memory/` 与 `docs/`。

---

## 1. 项目身份与物理环境

| 项 | 值 |
|---|---|
| 应用名 / 包名 | 源直播TV / `com.hongtv.tv` |
| 定位 | 纯 Android TV 横屏直播播放器（1920×1080，布局基准 960×540 dp），遥控器 DPAD 全流程可操作；不开发手机端、不做平板触控适配 |
| 工程根目录 | `/Users/H/TV端项目/IPTV播放器` |
| Android 工程 | `/Users/H/TV端项目/IPTV播放器/tvapp` |
| 交付 APK | `/Users/H/TV端项目/IPTV播放器/源直播TV-1.0.6-release.apk`（正式签名，25,701,885 字节；历史 `源直播TV-1.0.5-release.apk`、`源直播TV-1.0.4-release.apk`、`源直播TV-1.0.3-release.apk`、`源直播TV-1.0.2-release.apk`、`源直播TV-1.0.1-release.apk`、`源直播TV-1.0.0-debug.apk` 保留） |
| 正式签名密钥 | `tvapp/release/yuanzhibo-release.jks`（RSA 4096，别名 `yuanzhibo`，证书 SHA-256 `001bd8ab08486de0e4e846001b32026cc9273373274f6fa400a2d99679abe4dc`），密码在 `tvapp/release/keystore.properties`，D2 切换前数据备份在 `tvapp/release/d2-pre-v1.0.1-data-backup.tar`；三者均被 gitignore，详见 `RELEASE.md`；**后续升级必须复用同一密钥，丢失即无法发布同签名升级包** |
| 构建环境 | JDK 17、Android SDK Platform 35、Build-Tools 36、Gradle Wrapper 8.11.1；`tvapp/local.properties` 中 `sdk.dir` 指向本机 SDK（已 gitignore） |
| 编译配置 | `minSdk 23`、`targetSdk 34`、`compileSdk 35`；`abiFilters = armeabi-v7a, arm64-v8a`（**优先 32 位**） |
| 测试电视 D2 | `192.168.1.88:5555`，小米电视 / Android 14 / `armeabi-v7a` 纯 32 位 / 1920×1080 density 320 / 上次已装正式版 v1.0.5，v1.0.6 待覆盖安装（2026-12-30 发版时离线） |
| 测试电视 D1 | `192.168.1.123:5555`，MiTV-MFTR0 / Android 11 / `armeabi-v7a` 纯 32 位 / 上次已装正式版 v1.0.3；2026-12-26 发版时离线，v1.0.4 待唤醒后覆盖安装 |
| 测试 Wi-Fi | SSID `7789`，电视 D2 `192.168.1.88`、D1 `192.168.1.123`、测试手机 `192.168.1.37` |
| 开源仓库 | `https://github.com/mtvtopcom/yuan-iptv`（`origin`，默认分支 `main`）；Release `v1.0.1` 资产 `YuanZhiBoTV-v1.0.1-release.apk`（保留历史 `v1.0.0` debug 版） |
| 项目许可 | 原创代码与文档：`MIT OR Apache-2.0`（`LICENSE` / `LICENSE-MIT` / `LICENSE-APACHE`，Copyright (c) 2026 mtvtopcom）；第三方组件不在双许可范围，见第 10 节 |
| 台标库 | `https://github.com/mtvtopcom/myTVlogo`（fork 自 `mytv-android/myTVlogo`，上游 AGPL-3.0） |

**技术栈（当前实际版本，见 `tvapp/app/build.gradle.kts`）**：Kotlin 2.1.0、Jetpack Compose BOM `2025.06.00`（foundation/ui/runtime 1.8.2，Material3）、Media3 1.5.1（exoplayer / hls / ui）、IJKPlayer 0.8.9-beta（debugly fork，FFmpeg 4.0 + OpenSSL 1.1.1w，每 ABI 单 so）、Coil 2.7.0、ZXing core 3.5.3、Coroutines 1.9.0、Activity-Compose 1.9.3、Core-KTX 1.15.0。网络用 `HttpURLConnection`，推送用纯 Java `ServerSocket` + UDP，本地持久化用 SharedPreferences + JSON 文件（未使用 Room）。

---

## 2. 最高优先级强制约定（红线，禁止擅自改动）

以下约定均为用户明确确认、并经 D2 实机反复验证的最终口径。**修改任何播放器、焦点、UI、生命周期代码前必须逐条核对；如与旧开发日志冲突，以本节为准。**

### 2.1 弱线卡顿判定：固定"双条件"，禁止看门狗 / 纯超时

- 唯一判据：`buffering == true` **且** `currentPosition` 不推进，持续超过 `STALL_TIMEOUT_MS = 12_000L` 才触发 `onCoreFailure(..., "播放卡顿，自动重连")` 并降级/换线。
- `buffering == false` **一律不计时**，直接重置计时（直播 FLV / 边缘 HLS 的 `currentPosition` 本来就可能停滞，绝不能据此判卡）。
- 明确禁止：
  - 纯超时看门狗（会误杀正常播放）；
  - 只看 `bufferedPosition` 是否增长（bpos 缓慢增长但画面定格的弱线会永远不判卡）；
  - 把 `checkStall` 改回单条件或缩短阈值。
- 后台期间（`backgroundPaused = true`）不判卡、不判连接超时；seek 宽限期内不判卡。
- 代码注释中统一称"弱线卡顿判定（双条件）"，不要再出现"卡顿看门狗"措辞。
- 触发后的处理策略（v1.0.5）：先在当前线路同线重连最多 2 次（`MAX_STALL_RECONNECT_SAME_LINE = 2`），仍失败才换线；频道已出过画面且仅因卡顿重连失败时保持本台，不自动跳下一频道。此处只改「触发后的重试次数」，判据与 12 秒基础阈值不变。
- 弱线自适应与手动缓冲模式（v1.0.6）：仍严格使用上述「双条件」判据，基础阈值 `STALL_TIMEOUT_MS = 12_000L` 不变；有近期数据流入（22s）、手动锁线且有数据流入（45s）或缓冲等级 1/2（30s/60s）时**只放宽、不缩短**等待时间。设置页「缓冲模式」可选 AUTO（自适应）/ NORMAL / WEAK / VERY_WEAK，手动模式固定等级并停止自适应升级；AUTO 模式下 HLS（`.m3u8`/`.m3u`）在 Media3 失败后跳过 IJK 兜底直接换线。

### 2.2 线路记忆与死台记忆

- **成功线路**（`workingLines`，prefs JSON `channelId -> {"i": 序号, "u": URL}`）：仅在**稳定播放 20 秒且期间 `bufferingCount <= 1`** 才写入；刚出画面就卡顿的弱线绝不能记住。
- **片头/宣传片撤销**：线路以"播放结束"（Media3 `STATE_ENDED` / IJK `MEDIA_INFO_VIDEO_COMPLETE`）终止时，须通过 `onLineEnded(lineIndex)` → `vm.clearWorkingLine()` 撤销成功源；且只有 `everLiveSource == true`（真实直播流出画面后网络/卡顿/协议中断）才算真实成功。
- **死台记忆**（`deadChannels`，`channelId -> {"t": 时间戳, "h": 全部线路 URL 指纹}`）：TTL 24 小时；仅"全程未出过画面"的频道才 `markChannelDead`；已出过画面的台临时中断不记死台。线路指纹不匹配或过期自动失效。
- 记忆清除入口：手动重试 / 切换播放内核 / 手动切线路清该台死台；订阅源刷新成功清该源全部死台；频道真正出画面时移除死台记录。
- 线路轮询必须回绕：`linesTried < lines.size` 时下一条取 `(lineIndex + 1) % lines.size`，保证从记忆的中间线路起播失败后仍试完其余线路；Media3→IJK 兜底与 IJK 多 IPv4 轮询算同一条线路，不重复计数。

### 2.3 焦点与视觉对齐

- 所有页面/弹窗/抽屉的初始焦点**一律**调用 `ui/FocusUtils.kt` 的 `FocusRequester.requestFocusWhenReady()`；禁止单次 `delay + runCatching { requestFocus() }`，**禁止 `withFrameNanos` 等帧**（静态界面无帧调度，协程会永久挂起）。Dialog 独立窗口需传 `view = LocalView.current`，等 `hasWindowFocus()` 后再请求并补发。
- **禁止聚焦缩放**：`TvCard` / `TvPill` 不得恢复 `graphicsLayer` / `scale` 动画，聚焦只加 3dp 高对比边框，否则焦点框比相邻项大一圈、显得错位，且低端电视图层开销高。
- 焦点边框配色：primary 按钮聚焦用 `onSurface`；设置左栏 / 抽屉左栏选中项（蓝底）聚焦也用 `onSurface`，未选中项用 `primary`；无点击行为的 `TvCard` 不显示焦点高亮（`interactive = onClick != null`）。
- 跨容器上下移动必须用 `focusProperties` 显式绑定：
  - 首页「进入直播」：`down -> 第一张最近观看卡片`（无记录时取消）、`right -> 导航「直播」格`；首张最近观看卡片 `up -> 进入直播`。底部「最近观看」标题为纯文本，无独立焦点；最近观看管理入口在右侧导航第三行第一格「最近播放」。
  - 全部频道：`返回 <-> 首个分组胶囊 <-> 频道网格首卡`（网格首行 `index < 3` 的卡片 `up -> 首个分组胶囊`）；收藏页返回 `down -> 收藏网格首卡`。
- **弹窗不要用独立 `Dialog` 窗口**（AddSourceDialog 带 IME 除外）：D2 上独立 Dialog 窗口重组后不重绘、`onFocusChanged` 不回调，表现为方向键焦点实际在移动但焦点框不跟随（看似"按方向键无反应"）。切换订阅源、订阅源操作、选项选择、单行输入弹窗统一改为页面内遮罩浮层（`BackHandler` + `Box(0x99000000)` 居中），方向键用挂在**焦点节点自身**的 `onPreviewKeyEvent` 手动 `requestFocus`，焦点高亮用`TvCard`/`TvPill` 的 `focusedOverride` 显式索引驱动（不依赖 `onFocusChanged`）。注意 `onPreviewKeyEvent` 挂普通父容器收不到按键。

### 2.4 播放页 OK 选台：半透明浮层，浏览不中断播放

- 固定为参考图样式的**左侧半透明悬浮面板**（`ui/LiveScreen.kt` 的 `ChannelDrawer`）：左间距 40dp、上下 24dp、宽 456dp、圆角 22dp，深蓝渐变 `0xD9101B2E -> 0xC40A1220` + 1dp 浅描边；不得改回全屏不透明抽屉，也不得恢复旧的 `CurrentChannelCard` + `DrawerChannelRow` 样式。
- 左侧 118dp 分组列（我的收藏 / 最近观看 / 各分组）；右侧频道行：聚焦行蓝底 `#2F6BFF` + 白边 + 左侧三条均衡器竖条，非聚焦行显示 2 位台号描边框 + 频道名 + 当前节目（无 EPG 时回退分组名）+ 线路数；当前播放频道未聚焦时保留淡底色。
- **焦点与播放解耦**：打开浮层定位当前频道并聚焦；在频道列表上下浏览**只移动焦点**，不改 `vm.activeChannel`、不切源、不暂停/黑屏当前播放；按 OK 才换台并关闭浮层。分组列聚焦时实时切换右侧列表但不抢焦点，按 OK 或 RIGHT 回频道列表。
- 打开浮层时底部信息栏隐藏、右上角时钟保留；抽屉行用轻量 `DrawerChannelRow`（无 `graphicsLayer` 缩放），`ChannelLogo(deferLoadMs = 260)`，列表/分组 `remember` 缓存，节目时间按 30 秒粒度。

### 2.5 信息栏显示/隐藏

- 找源期间（Media3 加载 / IJK 兜底 / 自动换台 / 菜单重试 / 切内核 / 切线路）底部信息栏**常显**；只有 `status.ready == true`（真正出画面）后才启动 2 秒倒计时自动收起；倒计时期间若 `ready` 变 false 或换台则取消并保持显示；打开选台浮层隐藏；最终失败错误层时信息栏保持可见。

### 2.6 最近观看：5 分钟 + 每源独立 + 首页小窗

- 只有**同一频道单次连续正常播放满 5 分钟**才记入最近观看（`RECENT_WATCH_THRESHOLD_MS = 300_000L`）。
- 正常播放定义：`ready && !buffering && error == null` 且前台 `Lifecycle.RESUMED` 才计时；缓冲、无画面、出错、退后台不计时；切台 / 退出直播页清零重新计时。
- 每源独立保存：`recentBySub`（`subId -> [channelId]`，最新在前，上限 30）；首页只显示当前源记录；`recentSchema = 2` 只迁移清空一次旧全局 `history`；`selectChannel`/`markWatched` 不再写最近观看，只有 `LiveScreen` 满 5 分钟调用 `vm.recordRecentWatch(ch)`；删源同步清理。
- 首页「直播开始」卡片：当前源有最近观看时，卡片内 `MiniLivePreview` 小窗**自动播放最新台（带声音）**，点小窗或「进入直播」全屏播该台；无记录时保持默认引导并停在首页，不自动播放。全屏与小窗共用 `ui/LiveVideoSurface.kt`。
- **最近观看管理页**（`ui/RecentManageScreen.kt`，入口为首页右侧导航「最近播放」格，点击进入）：当前源最近观看列表逐行显示序号/台标/频道名/当前节目 + 「▲ 上移 / ▼ 下移 / ✕ 删除」；`vm.moveRecentChannel(id, ±1)` 调整 `recentBySub` 顺序（第一位即首页小窗自动播放的台）、`vm.removeRecentChannel(id)` 只移出最近观看，不动收藏/频道列表/工作线路/死台；首行上移、末行下移按 OK 提示「已经是第一个/最后一个」；删除后焦点落到原位置的下一行「删除」（无下一行则上一行），清空后回「返回」；删除/排序即时写入 prefs 并同步首页。

### 2.7 退出与后台音频：绝对不能有残留声音

- `AndroidManifest.xml` 中 `MainActivity` 必须保持 `android:launchMode="singleTask"`。
- 所有退出入口（AppRoot 首页退出、Disclaimer 退出、播放菜单「退出应用」）统一走 `ui/PlaybackLifecycle.kt` 的 `exitAppToHome(activity)`：**先 `LivePlayerController.releaseAll()`，再 `finishAndRemoveTask()`**（异常回退 `finish()`）。
- 任何持有 `LivePlayerController` 的页面（LiveScreen 全屏、HomeScreen `MiniLivePreview`）必须调用 `PlaybackLifecycleEffect(controller)`；`MainActivity.onStop()` 调 `LivePlayerController.pauseAllForBackground()`。
- `pauseForBackground()`：Media3 设 `volume = 0f; playWhenReady = false`，IJK 设 `setVolume(0f, 0f); pause()`，重置卡顿/缓冲计时；`resumeAfterBackground()` 恢复音量并重新播放；后台期间不判连接超时/卡顿、`playWhenReady` 与 IJK `onPrepared` 不自动起播。伴生对象 `activeControllers` 提供全局暂停/释放。
- 验收标准：退出应用 / 按 HOME / 切到电视系统界面 / 熄屏后 `dumpsys audio` 无 `hongtv` 音频条目、Activity 记录为 0；重复 `am start` 实例数仍为 1。

### 2.8 时移回看：回直播边缘必须用 `seekToDefaultPosition()`

- 快进到达/越过直播边缘（1.5s 容差 `SEEK_EDGE_MARGIN_MS`）时，调用 `seekToDefaultPosition()` 回直播，**绝不 `seekTo(liveEdge)` 窗口边界**（Media3 HLS 会停在 buffering，12s 后被双条件误判卡顿降级 IJK）。
- 700ms 内连按以上次 seek 目标累加（`SEEK_MERGE_MS`）；非边缘目标 clamp 到 `liveEdge - 1.5s`；过滤异常巨大 `currentLiveOffset`（实测曾出现 30525595 秒，合理上限 12 小时）。
- seek 后 8s 缓冲宽限（`SEEK_GRACE_MS`），4.5s 仍不推进则主动 `seekToDefaultPosition()` 恢复一次（`SEEK_RECOVER_MS`）并顺延宽限；`BEHIND_LIVE_WINDOW` 重试也进宽限。

### 2.9 默认值与设备偏好差异（勿误判为 bug）

- **代码默认键位**（`SettingsStore.AppSettings`）：`keyUp=NEXT_CHANNEL`、`keyDown=PREV_CHANNEL`、`keyLeft=PREV_LINE`、`keyRight=NEXT_LINE`（上一个源/下一个源），通过 `keyLayoutV2` / `keyLayoutV3` 自动从旧默认迁移，自定义键位保留。
- **D2 当前设备偏好**：`keyLeft=TIME_REWIND`、`keyRight=TIME_FORWARD`（用户自行改回时移），`activeSub` 为 `7789` 源、`lastChannel=CCTV-2 财经`、`playerCore=AUTO`、`recentBySub` 两条。
- 测试新版本前先备份设备 `tvapp.xml`，测试后恢复上述基线，避免污染用户数据。

---

## 3. 当前功能现状与交互矩阵

### 3.1 页面与导航（`AppRoot.kt` 的 `AppScreen`）

| 页面 | 当前状态 | 要点 |
|---|---|---|
| 使用须知 `DisclaimerScreen` | 已实现 | 首次启动同意/退出；同意写 `disclaimer=true`；退出走 `exitAppToHome` |
| 首页 `HomeScreen` | 已实现 | 顶部订阅源切换胶囊 + 日期时钟；左侧「从直播开始」大卡（有最近观看时为 `MiniLivePreview` 小窗自动播放）；右侧 3×3 导航（直播 / 全部频道 / 收藏 / 节目单 BETA / 搜索 / 设置 / 最近播放 / 推送 / 关于）；底部最近观看纯文本标题 + 横滑卡片（原样式，无管理胶囊） |
| 最近观看管理 `RecentManageScreen` | 已实现 | 当前源最近观看列表：上移/下移调整顺序、删除移出最近观看；上下键换行、左右键换操作、OK 执行、返回回首页 |
| 播放页 `LiveScreen` | 已实现 | 全屏视频 + 三行底部信息栏 + 顶部 OSD（时移/数字/INFO/自动跳台提示）+ 半透明选台浮层 + 右侧 MENU 播放设置双栏面板 + 错误覆盖层 + 右上角时钟 + 播放中缓冲诊断框（`BufferInfoPanel`，已出画面后 `ready && buffering` 自动在左上角弹出，显示频道/分组、线路序号+URL、内核+缓冲次数、分辨率/声道/码率/速率、播放位置/缓冲余量/距直播、已缓冲秒数；缓冲恢复保留 3s 收起，切台/出错/选台抽屉打开立即收起） |
| 全部频道 `ChannelsScreen` | 已实现 | 分组胶囊横滑自动定位当前分组；三列频道卡片网格（真实台标/首字占位、频道号、线路数角标、当前节目进度条） |
| 收藏 `FavoritesScreen` | 已实现 | 复用频道卡片网格 |
| 推送 `PushScreen` | 已实现 | 二维码 + `http://<电视IP>:10592` + 4 步说明 + 访问/HTTPS 诊断 + 接收结果状态机 |
| 设置 `SettingsScreen` | 已实现 | 5 大分类：播放 / 订阅源与节目单 / 选台与频道列表 / 外观 / 遥控与手势；含订阅源管理、台标设置、添加源对话框 |
| 节目单 / 搜索 / 关于 | 占位 | `PlaceholderScreen.kt`，保留 TV 导航入口完整性（原「多屏同播」入口已改为「最近播放」） |

### 3.2 播放页遥控键位（最终现状）

| 按键 | 行为 |
|---|---|
| DPAD_UP / CHANNEL_UP | 下一台（默认 `keyUp=NEXT_CHANNEL`；`reverseChannelSwitch` 开启后互换） |
| DPAD_DOWN / CHANNEL_DOWN | 上一台 |
| DPAD_LEFT / RIGHT | 默认 `PREV_LINE` / `NEXT_LINE`（当前频道内切换上一个/下一个源并提示「已切换到线路 N/M」，手动切源清死台记录且停在本台错误层不自动跳台）；可配置为 `TIME_REWIND` / `TIME_FORWARD`（±15s 时移，仅 Media3 支持，IJK/FLV 提示不支持）、`PREV_GROUP` / `NEXT_GROUP`、无操作 |
| OK / 长按 OK | 打开/关闭半透明选台浮层；数字输入中按 OK 取消数字并打开浮层；浮层内按 OK 换台并关闭；分组列按 OK 或 RIGHT 回频道列表 |
| 数字键 0~9 | 居中大字数字 OSD；输入停止 1.5s 自动选台；4 位全局编号 = 分组序号(2位) + 组内序号(2位)，不足补 0（如 `2` -> 0002、`0102` -> 第 2 组第 2 台、`1002` -> 港澳台第 2 台）；无匹配提示「无此频道：xxxx」 |
| MENU | 打开/关闭右侧播放设置双栏（收藏频道 / 切换线路 / 播放解码 / 画面比例 / 其他设置）；浮层或数字输入时忽略；面板打开时 MENU 不关闭 |
| INFO | 顶部 OSD `频道名  xx.xKb/s`（`speedKBps*8`，无则 `bitrateMbps*1000`），2.2s 自动隐藏 |
| BACK | 根布局 `onPreviewKeyEvent` 直接处理：菜单 -> 浮层 -> 数字输入逐级关闭；无面板时第一次提示「再按一次返回首页」，2 秒内再按回首页（Live 销毁释放播放器） |
| 首页 BACK | 第一次提示「再按一次退出应用」，2 秒内再按走 `exitAppToHome` |
| 媒体键 | 无操作（对齐千寻 TV 实测） |

MENU「播放设置」双栏规则：右列 5 主分类，左列当前分类子项；打开默认分类 0（收藏频道）、焦点在右列；上下选分类/子项、左进子项（归第 1 项）、右回分类、OK 应用且面板保持、BACK 关闭；选中项用 `●` 标注。菜单打开时顶部提示 OSD 改到左上角显示，避免与右侧面板重叠。
- 收藏频道（分类 0，**无二级菜单**）：焦点在右列该分类上直接按 OK 即 `vm.toggleFavorite(channel.id)`（prefs `favorites` StringSet），再按一次取消；左列只显示当前频道名 +「★ 已收藏 / 未收藏」+「按 OK 加入收藏 / 再按 OK 取消收藏」提示，已收藏时右列标签显示黄色「★ 收藏频道」；顶部提示「已加入收藏：X」/「已取消收藏：X」，面板保持；已收藏的台在底部信息栏显示「★ 已收藏」徽章，选台浮层「我的收藏」分组同步可见。该分类上按 LEFT 不进入子项（无操作）。
- 切换线路：按 URL 含 2160/4k/1080/720/576/480 推断清晰度，OK 调 `controller.switchToLine(index)` 重播、清死台、顶部提示「已切换线路 N」。
- 播放解码：`EXO解码`（`playerCore=MEDIA3`）、`IJK硬解`、`IJK软解`（`ijkSoftDecode=true`，`mediacodec=0`），变更后自动重试。
- 画面比例：`全屏拉伸(FILL)` / `原始比例(FIT)` / `4:3(FIX_4_3)` / `16:9(FIX_16_9)`（后两者固定比例居中容器 + RESIZE_MODE_FILL），设置页同步。
- 其他设置：`开机自启`（`autoStartOnBoot` + `BootReceiver`）、`换台反转`、`屏显时间`（`showLiveClock`）、`清空缓存`（删 `files/channels_*.json` 与 `cacheDir`，保留订阅/收藏/历史/工作线路/死台）、`退出应用`（`exitAppToHome`）。

### 3.3 订阅源、EPG、台标、推送

- **订阅源**：多源添加/切换/刷新/删除，远程按 `refreshHours`（默认 1 小时）刷新；切源/加源失败立即清空旧频道与 `lastChannelId/currentGroup/loadError`；`loadRequestId` 防止并发加载旧请求覆盖新源；首次启动预置一个可删除的公开示例源「精选直播源」（`DEFAULT_PLAYLIST = https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8`）；删除源同步清理 `recentBySub`、`files/pushed/` 与频道缓存。
- **播放列表解析**（`data/M3uParser.kt` + `data/TextCodec.kt`）：按**内容**识别，不看扩展名。支持 M3U/M3U8（`#EXTINF` 属性、`#EXTGRP`、`#EXTVLCOPT` UA/Referer、`url|Header=...`、同名合并多线路）、TXT（纯 URL、`频道名,URL`、空格/Tab/竖线分隔、`分组,频道名,URL`、`序号,频道名,URL`、**`分组,#genre#` 分组标记行**（DIYP/TVBox 格式，分组持续生效至下一个标记；必须在 `#` 注释过滤前识别）、**同一行 `#` / `;` / `$` / `|` 拼接的多条地址**（`splitMultiUrls` 仅当分隔符后紧跟协议头才切分，避免误伤 URL 参数与 `Referer` 头）**、带 `#EXTINF` 的 txt）、PLS、XSPF、ASX、单条流地址；支持 http/https/rtmp/rtsp/udp/rtp/srt/mms；UTF-8 严格解码失败回退 GB18030。
- **EPG**：`data/EpgParser.kt` 解析 XMLTV `.xml` / `.xml.gz`，按 `±` 时间窗裁剪；`EpgUtil.kt` 选当前/下一节目；信息栏、频道卡片、最近观看、选台浮层展示；可配置地址、立即刷新、开关显示。
- **台标**（`data/LogoResolver.kt` + `ui/Components.kt` 的 `ChannelLogo`）：`assets/channel_alias.json`（6239 标准名 + 8228 别名，由 `tools/gen_channel_alias.py` 生成）归一台名，剪后缀（`-HD/-高码/-50-FPS/-HEVC/-UHD/-IPV4/-IPV6/高清/超清/蓝光/ⓈⓉⓎⒼ` 可叠加）-> 小写别名查表 -> CCTV 正则 -> 原名。默认模板 `https://raw.githubusercontent.com/mtvtopcom/myTVlogo/main/img/{name}.png`（用 `{name}` 不是 `{name|uppercase}`，库内有 1888 个含小写文件名）；镜像轮换 自有 GitHub -> Gitee -> 上游 GitHub -> `tvg-logo` -> 台名首字色块。Coil 2.7.0 内存 50MB / 磁盘 100MB，`respectCacheHeaders(false)`，关闭淡入。台标库更新后跑 `python3 tools/gen_channel_alias.py` 重生成别名表。
- **订阅源添加页面**（`ui/SettingsScreen.kt` 的 `AddSourceScreen`，由订阅源管理页「＋ 添加订阅源」进入，不再用独立弹窗）：右上角「手机扫码添加」进入 `QrAddSourcePanel` 扫码模式（复用 `PushServer`，二维码内容 `http://<电视IP>:<port>`，手机扫码提交后 `vm.addPushedSubscription` 自动入库、设为当前源并返回订阅源列表、全局提示「已添加「X」」）；表单顺序为**链接（必填）→ 快捷输入键 → 名称（选填，留空自动命名「我的直播源」）**，链接框使用 `UrlInputField`（`TextFieldValue` 控制光标），`URL_SHORTCUTS = https:// / http:// / .txt / .m3u / .m3u8 / . / / / :` 快捷输入胶囊点击追加到末尾且光标停在末尾（手机推送页同款）；显式焦点链：手机扫码添加 ↓ 链接框，链接框 ↓ 首个快捷键 / ↑ 手机扫码添加，快捷键 ↑ 链接框 / ↓ 名称，名称 ↑ 快捷键 / ↓ 取消，取消/添加上移到名称；两个输入框 `showKeyboardOnFocus=false`，D-pad 移动焦点不自动弹输入法（避免挡住快捷键），按 OK 才弹键盘，IME「完成」提交。切换源浮层「管理订阅源」经 `AppScreen.SourceManager` 直达订阅源管理页（`SettingsScreen(initialSubPage="sources")`），无需在设置分类页再点一次。
- **推送**（`push/PushServer.kt` + `ui/PushScreen.kt`）：纯 Java `ServerSocket`，优先 10592（占用顺延 10593～10600），`findLanIp()` 枚举网卡；`GET /` 内嵌手机端单页（订阅地址 / 上传文件 / 粘贴文本三标签，订阅地址输入框下方同样有 `https://` `http://` `.txt` `.m3u` `.m3u8` 快捷输入胶囊，点击追加到 `#url` 并聚焦末尾）、`POST /api/push`（JSON）、`GET /favicon.ico` 204；请求头 16KB、请求体 4MB 上限；只接受 http/https 订阅地址，文本内容按通用解析器校验；离开推送页 `onDispose` 立即停止服务。`push-announcer` 守护线程向同网段 1..254 每 10s 发单播 UDP（10593，首次立即全扫），对 `seenClients` 每 2s 定向保活，解决手机侧 ARP `FAILED` 导致打不开页面。logcat 标记 `PushServer`，访问时电视显示「已检测到手机访问」，TLS ClientHello（`0x16`）显示红色 https 提示。无鉴权、明文 HTTP，仅供家庭局域网。

---

## 4. 代码地图（文件 -> 职责 -> 关键入口）

总源码约 7689 行，全部位于 `tvapp/app/src/main/java/com/hongtv/tv/`。

| 文件（行数） | 职责 | 关键符号 |
|---|---|---|
| `MainActivity.kt` (64) | 单 Activity、沉浸全屏、keepScreenOn、`onStop()` 全局暂停 | `onCreate`, `onStop` -> `pauseAllForBackground()` |
| `AppRoot.kt` (177) | 路由状态机 `AppScreen`、全局提示、退出 | `AppRoot`, `exitAppToHome` |
| `AppViewModel.kt` (649) | 订阅源/频道/收藏/最近观看/EPG/工作线路/死台/设置唯一状态源 | `loadInitial`, `addSubscription`, `setActiveSubscription`, `selectChannel`, `recordRecentWatch`, `removeRecentChannel`, `moveRecentChannel`, `saveWorkingLine`, `markChannelDead`, `isChannelDead`, `clearChannelDead`, `addPushedSubscription`, `clearCaches`, `readSourceText`; 常量 `DEAD_TTL_MS=24h`, `RECENT_MAX=30`, `RECENT_SCHEMA=2`, `DEFAULT_PLAYLIST` |
| `data/Models.kt` (98) | `Channel` / `StreamLine` / `Subscription` / `EpgProgram` + JSON 序列化 | 数据模型 |
| `data/M3uParser.kt` (348) | 通用播放列表解析（M3U/M3U8/TXT/PLS/XSPF/ASX/单条流） | `parse`, `splitMultiUrls`, `#genre#` 分组标记 |
| `data/TextCodec.kt` (33) | UTF-8 严格解码失败回退 GB18030 | `decode` |
| `data/EpgParser.kt` (116) / `EpgUtil.kt` (15) | XMLTV 解析与当前/下一节目选取 | `parse`, `currentAndNext` |
| `data/LogoResolver.kt` (226) | 台名归一 + 别名表 + 台标 URL 模板 | `DEFAULT_PROVIDER`, `init`, `resolve`, `normalizeConfiguredProvider`, `DEFAULT_PROVIDER` |
| `data/SettingsStore.kt` (145) | `AppSettings` 数据类与 `tvapp.xml` 读写、`keyLayoutV2/V3` 迁移 | `load`, `save` |
| `player/LivePlayerController.kt` (910) | Media3 + IJK 双内核编排、降级、IPv4 改写、卡顿判定、时移、统计、后台暂停 | `play`, `showCachedFailure`, `retry`, `switchLine`, `switchToLine`, `seekRelative`, `pauseForBackground`, `resumeAfterBackground`, `attachIjkSurface`, `updateSettings`, `onCoreFailure`, `checkStall`; 伴生 `activeControllers`, `pauseAllForBackground`, `releaseAll`; 常量见第 5.1 节 |
| `push/PushServer.kt` (604) | 局域网 HTTP 推送服务 + 手机端页面 + UDP 邻居通告 | `start`, `stop`, `findLanIp`, `PREFERRED_PORT=10592`, `ANNOUNCE_PORT=10593`, `MAX_HEADER_BYTES=16KB`, `MAX_BODY_BYTES=4MB` |
| `ui/LiveScreen.kt` (1480) | 播放页全部交互：信息栏、浮层抽屉、MENU 面板、数字选台、INFO OSD、自动换台、缓冲诊断框、5 分钟计时、返回键 | `LiveScreen`, `ChannelDrawer`, `DrawerGroupItem`, `ChannelOverlayRow`, `PlaybackMenuPanel`, `BufferInfoPanel`, `BufferInfoRow`, `RECENT_WATCH_THRESHOLD_MS=300_000L`, `exitAppToHome` |
| `ui/HomeScreen.kt` (487) | 首页 + `MiniLivePreview` 小窗 + 显式焦点链 | `HomeScreen`, `MiniLivePreview`, `liveNavFocus` |
| `ui/RecentManageScreen.kt` (240) | 最近观看管理页（删除 / 上移下移排序） | `RecentManageScreen`, `RecentManageRow`, `RecentActionPill` |
| `ui/ChannelsScreen.kt` (366) | 全部频道 / 收藏网格 + 显式焦点链 | `ChannelsScreen`, `FavoritesScreen`, `ChannelGrid`, `backFocus`, `firstChipFocus` |
| `ui/SettingsScreen.kt` (1609) | 5 大设置分类 + 订阅源管理 + 添加订阅源页 + 遮罩浮层弹窗 | `SettingsScreen(initialSubPage)`, `SourceManagerScreen`, `AddSourceScreen`, `ModalOverlay`, `QrAddSourcePanel`, `UrlInputField`, `URL_SHORTCUTS`, `SourceActionDialog`, `ChoiceDialog`, `SingleInputDialog` |
| `ui/PushScreen.kt` (367) | 二维码（ZXing Canvas 绘制）+ 推送状态机 | `PushScreen` |
| `ui/Components.kt` (422) | `TvCard` / `TvPill` / `ChannelLogo` / `SourceSwitcherDialog`（页面内遮罩浮层） | `TvCard(focusedOverride)`, `TvPill(focusedOverride)`, `ChannelLogo(deferLoadMs)`, `SourceSwitcherDialog` |
| `ui/FocusUtils.kt` (58) | 可靠焦点请求 | `FocusRequester.requestFocusWhenReady(attempts=24, intervalMs=100, view=null)` |
| `ui/LiveVideoSurface.kt` (77) | 全屏 / 小窗共用视频渲染（Media3 PlayerView / IJK TextureView） | `LiveVideoSurface` |
| `ui/PlaybackLifecycle.kt` (52) | 生命周期暂停/恢复与统一退出 | `findActivity`, `PlaybackLifecycleEffect`, `exitAppToHome` |
| `ui/DisclaimerScreen.kt` (82) / `ui/PlaceholderScreen.kt` (55) / `ui/theme/Theme.kt` (73) | 须知、占位页、主题与缩放 | `TvTheme` |
| `BootReceiver.kt` (20) | `BOOT_COMPLETED` 开机自启 | `onReceive` |
| `assets/channel_alias.json` | 6239 标准名 + 8228 别名 | 由 `tools/gen_channel_alias.py` 生成 |
| `jniLibs/{armeabi-v7a,arm64-v8a}/libijkplayer.so` + `app/libs/ijkplayer-java-0.8.9.jar` | OpenSSL 单 so 版 IJK | 替换升级时同时替换 jar + 两个 so |

---

## 5. 核心状态机与算法

### 5.1 播放控制器（`LivePlayerController`）

**关键常量**：`STARTUP_TIMEOUT_MS = 12_000L`、`STALL_TIMEOUT_MS = 12_000L`、`SEEK_GRACE_MS = 8_000L`、`SEEK_RECOVER_MS = 4_500L`、`SEEK_MERGE_MS = 700L`、`SEEK_EDGE_MARGIN_MS = 1_500L`、`UA = "Mozilla/5.0 (Linux; Android TV) YuanZhiBoTV/1.0"`。

**关键状态字段**：`generation`（异步回调防串台）、`lines`、`lineIndex`、`linesTried`、`everReadyInPlay`、`everLiveSource`、`bufferingCount`、`stallPos`、`stallSince`、`lastBuffering`、`behindLiveRetries`、`seekGraceUntilMs`、`seekRecovered`、`backgroundPaused`、`released`、`ijkTried`、`ijkIps`/`ijkIpIndex`/`ijkHostHeader`、`activeControllers`。`status: PlaybackStatus` 含 `core / ready / buffering / error / bitrateMbps / speedKBps / resolution / audio / positionMs / bufferedMs / liveOffsetMs`（后三者每秒在 `updateStats` 更新，供缓冲诊断框显示；IJK 的 bufferedMs/liveOffsetMs 为 -1）。

**单条线路起播与降级链**：
1. `play(lines, startLineIndex, settings)`：`++generation`，重置 `linesTried`、`everReadyInPlay`、`everLiveSource`、`bufferingCount`，从 `startLineIndex` 调 `startLine`。
2. `startLine(index)`：按 `settings.playerCore` 决定先 Media3 还是 IJK；`AUTO` 为 Media3 优先。启动超时 12s；`onPrepared` 后立即取消启动超时（防止误杀已起播的 IJK）。
3. 纯音频识别：Media3 无视频轨（1s 复核）、IJK 无视频尺寸（prepared 后 2.5s 复核）一律判「无视频画面」失败并换线，禁止无用 IP 重试，且不写 `workingLines`。
4. Media3 失败 / 卡顿 -> AUTO 模式下兜底 IJK 同线；IJK 失败 -> 若 HTTP 线有多个 IPv4 则逐 IP 轮询（改写 host 为 IPv4 并加 `X-Pad: \r\nHost: <domain>` 占位头避免 CDN 403）；**HTTPS 不做 IPv4 改写**，保留域名交给 IJK + OpenSSL（保护 SNI/证书校验）。
5. 同一条线路全失败 -> `onCoreFailure` 中 `linesTried++`，回绕试下一条；`linesTried >= lines.size` 时写 `status.error`，触发 `onAllFailed`。
6. `ERROR_CODE_BEHIND_LIVE_WINDOW` 先 `seekToDefaultPosition() + prepare` 回直播边缘重试（最多 2 次）再降级，并进入 seek 宽限。
7. `showCachedFailure()`：死台已记住且整组不可用时，不发网络请求直接显示错误态，但保留 `lines/lineIndex`，菜单键 `retry()` 仍可真实重测。

**IJK ANR 防护**：`releaseIjk()` 绝不在主线程同步 `reset()`；主线程只做 `val p = ijk; ijk = null`，把 `setSurface(null)/reset()/release()` 丢到 `ijkReleaseExecutor`（daemon 缓存线程池，线程名 `ijk-release`）。原因：该 IJK 的 `reset()` 会在 native 层 `SDL_WaitThread` 等 FFmpeg 读线程退出，死线路下可阻塞 >10s 触发系统 ANR。

**外部回调**：`onAllFailed: ((String) -> Unit)?`、`onLineEnded: ((Int) -> Unit)?`。

### 5.2 自动换台与死台跳过（`LiveScreen`）

- `playChannel(ch)`：先查 `vm.isChannelDead(ch)`，命中则不调用播放器，按当前分组顺序循环跳到下一个「未记住且本轮未试过」的台；跳过 1 个提示「「X」上次无可用源，已自动跳过」，多个提示「已跳过 N 个上次无可用源的频道」；跳过台加入 `autoTriedIds`。
- 正常播放中 `controller.status.error != null`：调用 `vm.markChannelDead(ch)`（仅未出过画面者），按同分组顺序切下一台，顶部提示 2.4s「「X」无可用源，自动切换至下一台」；不跨分组。
- 整组试完一轮（`autoTriedIds` 覆盖整组）：停在最后一个频道，显示错误层「已自动尝试本分组全部 N 个频道，均无可用源（原因）」；打开选台浮层时失败不自动跳台。
- 计数复位：新频道 `status.ready`、手动切台、菜单重试、切换内核。
- `switchTo` 使用 `selectChannel(target, addHistory = false)`；真正出画面后才写 `lastChannel` / `workingLines` / 最近观看计时。

### 5.3 最近观看 5 分钟计时（`LiveScreen`）

`LaunchedEffect(channel?.id)` 每秒累计：`activeChannel == ch && playChannelId == ch && lifecycle == RESUMED && status.ready && !status.buffering && status.error == null` 时累加 dt，满 `RECENT_WATCH_THRESHOLD_MS` 调一次 `vm.recordRecentWatch(ch)`；切台/退出清零；`selectChannel` 不写历史。

### 5.4 持久化键表（SharedPreferences `tvapp.xml`）

| 键 | 类型 | 说明 |
|---|---|---|
| `disclaimer` | Boolean | 使用须知已同意 |
| `subscriptions` | JSON 数组 | 订阅源列表（`id/name/url/lastUpdated/groupCount/channelCount/refreshIntervalHours/...`） |
| `activeSub` | String | 当前订阅源 id |
| `lastChannel` | String | 上次频道 id（格式 `<subId>|<group>|<name>`） |
| `history` | JSON 数组 | 当前源最近观看列表（由 `recentBySub` 同步） |
| `recentBySub` | JSON 对象 | `subId -> [channelId]`，上限 30，最新在前（管理页上移/下移/删除直接改写该数组） |
| `recentSchema` | Int | `=2`，首次迁移清空旧全局 `history` |
| `workingLines` | JSON 对象 | `channelId -> {"i": 线路序号, "u": URL}` |
| `deadChannels` | JSON 对象 | `channelId -> {"t": 时间戳, "h": 线路指纹}` |
| `deadSchema` | Int | `=1`，清空一次旧误记死台 |
| `keyLayoutV2` / `keyLayoutV3` | Boolean | 左右键默认迁移标记（切分组 -> 时移 -> 换源） |
| `AppSettings` 29 键 | 见 `SettingsStore.KEY_NAMES` | `playerCore`, `ijkSoftDecode`, `aspectRatio`, `blackBeforeSwitch`, `playerVolume`, `muted`, `channelUiStyle`, `showSourceList`, `showChannelDetail`, `epgAlwaysExpanded`, `showNumberWithLogo`, `showChannelLogo`, `logoOverride`, `logoProvider`, `themeMode`, `uiScale`, `startupPage`, `showLiveClock`, `autoStartOnBoot`, `keyUp`, `keyDown`, `keyLeft`, `keyRight`, `reverseChannelSwitch`, `crossGroupSwitch`, `wrapAround`, `showEpg`, `epgUrl`, `refreshHours` |

文件缓存：`files/channels_<subId>.json`（频道列表缓存）、`files/pushed/<id>.m3u`（手机推送上传的本地播放列表，订阅地址写为 `file://...`）、`cache/image_cache`（Coil 台标磁盘缓存，100MB）。

---

## 6. 开发历史与踩坑档案（按时间线）

> 完整逐次截图、日志与实测数据见 `tvapp/README.md`；下表标注每条结论**当前是否仍有效**，避免沿用已被覆盖的旧规则。

| 阶段 | 主题 | 根因 / 结论 | 当前有效性 |
|---|---|---|---|
| 架构期 | 内核选型与数据模型（`docs/架构设计-内核-数据模型-模块-路由.md`） | 基线 32 位 armeabi-v7a、1920×1080/density 320；选定 Media3 默认 + IJK 兜底，不做 VLC/MPV/X5；分层与路由设计 | 内核选型有效；**实际实现为单模块 `tvapp/app` + SharedPreferences，未拆多 Gradle 模块/Room**，勿按设计文档臆改现有结构 |
| 一 ～ 一·四 | 首启、首页、播放、频道、EPG、设置、外观、遥控骨架 | 复刻 mytv-android TV 端布局与信息架构，单精简工程 | 有效（后续多次迭代） |
| 一·五 | 台标系统 | 研究 mytv-android 的 `standardName` + 别名 + 模板 + 10 天缓存参数；改用自有 GitHub fork 台标库；`{name}` 大小写问题；别名表 6239 标准名/8228 别名；Gitee DNS 被劫持故默认 GitHub；回退链 | 有效 |
| 一·六 | 无可播源自动换台 | 同分组下一台、防死循环 `autoTriedIds`、整组耗尽提示、计数复位、死台不写历史 | 有效（与一·十二死台记忆合并） |
| 一·七 | 首页局域网推送 | 纯 Java ServerSocket 10592、ZXing 二维码、URL/文件推送、`file://` 本地源、访问/TLS 诊断 | 有效 |
| 一·八 | 切源残留旧频道 / 添加源校验 | 切源立即清空旧频道与状态；`loadRequestId` 防并发覆盖；空链接/非法协议提示 | 有效 |
| 一·九 | IJK reset 阻塞主线程 ANR | ANR 栈 `SDL_WaitThread -> ffp_wait_stop_l -> ijkmp_shutdown -> IjkMediaPlayer.reset`；改 `ijkReleaseExecutor` 后台释放；抽屉分组列表定位修复 | 有效（红线） |
| 一·十 | 频道页方向键卡死/闪退 ANR | Compose Foundation 1.7.6 `LazyLayoutBeyondBoundsModifierLocal` 焦点搜索无迭代上限，每轮扩一项全量重排；升 BOM 到 `2025.06.00`（foundation/ui/runtime 1.8.2）加 2 视口上限 | 有效（勿降级 Compose） |
| 一·十一 | 信息栏出画面 2s 关闭 + 记住成功线路 | 找源期间常显、ready 后 2s 收起；`workingLines` + 线路轮询回绕 | 信息栏有效；成功线路条件**已被一·十七收紧为 20s 且缓冲 ≤1** |
| 一·十二 | 死台记忆 24h | `deadChannels` 时间戳 + 线路指纹；整组已记住用 `showCachedFailure` 不发请求；清死台入口 | 有效，但**"仅未出过画面才记死台"为一·十四补充** |
| 一·十三 | 学习千寻 TV 遥控并复刻 | `docs/千寻TV遥控操作记录.md`：UIAutomator 控件树 + 按键注入实测（FLAG_SECURE 无法截图）；数字选台、MENU 双栏、INFO OSD、INFO/返回键 | 面板与数字选台、INFO 有效；**左右键与返回键已被一·十四/一·二十二覆盖** |
| 一·十四 | 左右键换源、返回回首页、修复旧源失效/卡顿 | 启动超时 8s/10s -> 12s；IJK `onPrepared` 取消启动超时；纯音频识别；`deadSchema=1`；成功线路 5s；曾新增「6s 进度看门狗」 | 左右键换源/返回回首页/纯音频/TIMEOUT 有效；**6s 看门狗、5s 成功线路已废弃，见一·十六、一·十七** |
| 一·十五 | 全线路复测 + 片头误存成功源 | `everLiveSource` + `onLineEnded` 撤销 `workingLines`；片头台按全片头记死台 | 有效 |
| 一·十六 | 正常播放被误切 IJK | 上一轮进度看门狗误杀 position 本就停滞的直播；改为「持续缓冲 + 无新数据流入」 | **已被一·十七取代**（bpos 缓慢增长弱线永不判卡） |
| 一·十七 / 一·十七·约定 | 播放几十秒定格 + 固定双条件 | 「持续缓冲 + `currentPosition` 不推进」双条件 12s；成功线路收紧 20s + `bufferingCount <= 1`；用户明确「以后弱线卡顿就按双条件，别再用看门狗」 | **最终有效口径（红线 2.1）** |
| 一·十八 | 多台手机微信扫码打不开 | 手机侧对 D2 ARP `FAILED`，非 AP 隔离/服务问题；广播不刷新单播 ARP、沙箱读 `/proc/net/arp` 被拒；改主动同网段单播 UDP 10593 + 已访问客户端保活 | 有效 |
| 一·十九 | 导入 TXT 等多种列表 | `M3uParser` 通用解析、`TextCodec` UTF-8->GB18030、PushServer 按解析结果探测、网页增加粘贴文本并放开 accept；`7789.cn/y/tv/001.txt` 实测 230 频道 | 有效 |
| 一·二十 | 焦点框不显示 / 抽屉快速移动卡死 / 快进到直播卡死 | `FocusUtils.requestFocusWhenReady`（禁用 `withFrameNanos`）；对比边框；轻量 `DrawerChannelRow` + 延迟台标 + 30s 粒度 + 不抢焦点；`seekToDefaultPosition()` + 700ms 合并 + 8s 宽限 | 焦点工具、边框、时移修复有效；**抽屉实现已被一·二十二重写为半透明浮层** |
| 一·二十一 | 最近观看 5 分钟 + 每源独立 + 首页小窗 | `recentBySub`、`recentSchema=2`、`recordRecentWatch`、`MiniLivePreview` + `LiveVideoSurface` | 有效（红线 2.6） |
| 一·二十二 | 半透明选台浮层 + 退出静音 + 焦点对齐 | `ChannelDrawer` 重写；`singleTask` + `PlaybackLifecycleEffect` + `exitAppToHome` + `pauseAllForBackground/resumeAfterBackground`；去聚焦缩放 + 显式 `focusProperties` | **当前最终状态（红线 2.4 / 2.7 / 2.3）** |

---

## 7. 关键设计取舍与不要重复踩的坑

1. **32 位优先**：D1/D2 均为纯 `armeabi-v7a`。任何引入 native so 的库必须有 32 位产物；arm64-only AAR 会安装成功但播放崩溃。IJK 使用 debugly fork 的 OpenSSL 单 so 版，HTTPS 线不做 IPv4 改写以保住 SNI 与证书校验，HTTP 线才做 IPv4 轮询 + `X-Pad: Host` 占位头。
2. **不要用 `adb tap` 验证焦点**：点击会让电视进入 touch mode 导致初始焦点请求不显示（非真实遥控问题）；验证焦点必须用纯 DPAD 按键。
3. **不要恢复聚焦缩放动画**：`TvCard`/`TvPill` 的 `graphicsLayer` 缩放是 D2「上下移动显示错位」的直接原因。
4. **不要在主线程释放 IJK / 不要在静态页面用 `withFrameNanos`**：两者分别造成 ANR 与协程永久挂起。
5. **改播放器判卡逻辑前先读红线 2.1**：过去三次反复（进度看门狗 -> bpos -> 双条件）均由用户实测反馈驱动，双条件为最终定论。
6. **改返回/退出逻辑前先读红线 2.7**：多 Activity 实例与小窗释放时序曾导致退出后后台放声，现统一 `singleTask` + `exitAppToHome`。
7. **测试污染必须回滚**：所有临时测试源、缓存文件、`workingLines`/`deadChannels`/`recentBySub` 在交付前清理并恢复基线偏好，电视停首页。
8. **不要凭旧日志改 README 事实**：首次启动确实会预置可删除示例源「精选直播源」，公开表述不能写「不内置任何源」（历史修正提交 `d627973`）。

---

## 8. 已知限制与后续方向

**已实现但为占位入口**：独立节目单页、搜索页、关于页（`PlaceholderScreen`）；原「多屏同播」导航格已替换为「最近播放」（进入最近观看管理页）。
**尚未支持**：Xtream Codes / Stalker Portal / WebDAV 订阅源、字幕与画质选择、DLNA/AirPlay 投屏、网络代理、融合频道创建、频道排序/隐藏、独立 EPG 时间轴页。
**工程债**：所有状态集中在 `AppViewModel` + SharedPreferences + JSON 文件，未落 Room；推送服务无鉴权明文 HTTP；APK 为 debug 签名；独立 Dialog 窗口在 D2 上重绘/焦点异常，新弹窗一律用页面内遮罩浮层。
**许可风险**：原创代码为 `MIT OR Apache-2.0`；IJK/FFmpeg 为 LGPL-2.1+（fork README 声明缺失，GitHub API 保守识别为 GPL-2.0，对外分发前应取得 fork 作者书面确认或改自编）；台标库 AGPL-3.0；公开分发 APK 需补 `THIRD_PARTY_NOTICES` + 许可证全文 + 源码获取方式 + 可替换性说明，详见 `docs/IJK许可证合规核查.md`。

---

## 9. 构建、验证与交付 SOP

### 9.1 构建与安装

```bash
cd "/Users/H/TV端项目/IPTV播放器/tvapp"
./gradlew :app:assembleRelease      # 需本机 tvapp/release/keystore.properties 才带正式签名
# 产物：tvapp/app/build/outputs/apk/release/app-release.apk
cp app/build/outputs/apk/release/app-release.apk "../源直播TV-1.0.6-release.apk"
/Users/H/Library/Android/sdk/build-tools/36.0.0/apksigner verify --print-certs "../源直播TV-1.0.6-release.apk"
md5 -q "../源直播TV-1.0.6-release.apk"

adb connect 192.168.1.88:5555        # D2（主测机，已装正式版）
adb connect 192.168.1.123:5555       # D1（旧 debug 包，签名不同须先 uninstall）
adb -s 192.168.1.88:5555 install -r "../源直播TV-1.0.6-release.apk"
adb -s 192.168.1.88:5555 shell am start -n com.hongtv.tv/.MainActivity
```

> 正式包不可 debuggable，`run-as` 不可用；如需备份/恢复 D2 用户数据，须在 debug 或同签名临时 debuggable 包下用 `adb push` 到 `/data/local/tmp` 再 `run-as tar xf` 恢复，切勿用 `adb exec-out ... tar xf - -C . < file`（会挂起）。

### 9.2 实机调试常用命令

**电视截图归档规范（强制）**：测试期间对电视截取的所有截图，统一保存到工程根目录 `电视截图/` 文件夹，文件名格式为 `<版本号>_<4位流水号>.png`（例如 `1.2.2_0001.png`、`1.0.3_0002.png`），版本号取当前测试 APK 的 `versionName`，流水号按同一版本内递增。命令示例：

```bash
mkdir -p "/Users/H/TV端项目/IPTV播放器/电视截图"
# 先查当前版本号：adb -s 192.168.1.88:5555 shell dumpsys package com.hongtv.tv | grep versionName
adb -s 192.168.1.88:5555 shell screencap -p /sdcard/tvcap.png
adb -s 192.168.1.88:5555 pull /sdcard/tvcap.png "/Users/H/TV端项目/IPTV播放器/电视截图/1.0.3_0001.png"
adb -s 192.168.1.88:5555 shell rm -f /sdcard/tvcap.png
```

```bash
# 偏好备份 / 恢复（debug 包可 run-as）
adb -s 192.168.1.88:5555 shell run-as com.hongtv.tv cat shared_prefs/tvapp.xml > /tmp/tvapp-baseline.xml
adb -s 192.168.1.88:5555 shell run-as com.hongtv.tv cat shared_prefs/tvapp.xml

# 关键 logcat 过滤
adb -s 192.168.1.88:5555 logcat -v time | grep -E "LivePlayer|FocusUtil|PushServer|IJKMEDIA|ExoPlayerImpl|AndroidRuntime|am_anr"
# 卡顿判定关键字：buffering stalled / 播放卡顿，自动重连 / core failure
# 推送访问关键字：PushServer: GET / from <IP>、TLS request

# 遥控按键注入（纯 DPAD 验证焦点，勿用 tap）
adb -s 192.168.1.88:5555 shell input keyevent 19   # UP
adb -s 192.168.1.88:5555 shell input keyevent 20   # DOWN
adb -s 192.168.1.88:5555 shell input keyevent 21   # LEFT
adb -s 192.168.1.88:5555 shell input keyevent 22   # RIGHT
adb -s 192.168.1.88:5555 shell input keyevent 23   # OK / DPAD_CENTER
adb -s 192.168.1.88:5555 shell input keyevent 4    # BACK
adb -s 192.168.1.88:5555 shell input keyevent 82   # MENU

# 退出静音 / 实例检查
adb -s 192.168.1.88:5555 shell dumpsys audio | grep -i hongtv
adb -s 192.168.1.88:5555 shell dumpsys activity activities | grep -i hongtv
adb -s 192.168.1.88:5555 shell ls /data/anr/       # 确认无新增 ANR
```

### 9.3 回归验收清单（每次改动至少抽查）

1. 正常频道连续播放：逐帧画面变化，零 `buffering stalled / 播放卡顿`、无误降级 IJK、不误换台。
2. 弱线频道：持续 buffering + position 不推进 12s 后自动换线，不永久定格。
3. OK 选台浮层：打开后当前频道继续播放（无 ExoPlayer Init/Release），上下浏览不换台，按 OK 才换台。
4. 信息栏：找源常显，出画面 2s 后收起。
5. 退出静音：首页 BACK×2 / HOME 后无音频残留、Activity 为 0、重复启动单实例。
6. 焦点：纯 DPAD 验证首页与频道页焦点框可见、上下移动不错位。
7. 最近观看：快速切台不记录；满 5 分钟才记录且每源独立；首页小窗自动播放最新台；管理页上移/下移/删除即时生效且重启后保持。
8. 推送（若改动）：`GET /` 200、URL/文本/文件推送、ARP 通告后手机可达、离开页面端口关闭。
9. 无 FATAL / ANR；测试临时数据清理，恢复基线偏好，电视停首页。

### 9.4 交付与发布同步

1. 覆盖根目录 `源直播TV-1.0.0-debug.apk`，记录 md5 / sha256 与字节数。
2. 更新 `tvapp/README.md` 开发日志与 `.workbuddy/memory/` 当日记录；若功能/文案有变化，同步根 `README.md` 与 `docs/images/` 截图。
3. `git add` + commit + `git push origin main`（当前 `origin` 为 `https://github.com/mtvtopcom/yuan-iptv.git`，repo-local 身份 `mtvtopcom <171756422+mtvtopcom@users.noreply.github.com>`）。
4. 更新 GitHub Release `v1.0.0` 资产 `YuanZhiBoTV-v1.0.0-debug.apk` 与 Release notes（含新 md5）；校验本地与远端 digest 一致。
5. 同步安装到 D2（必要时 D1）；确认 `.gitignore` 排除 `local.properties`、build 目录、`.workbuddy`、`*.apk`、个人 txt 与 `apk/` 原始第三方包。
6. 在根目录 `智能体留言板.md` 追加一条 `[完成]` 留言（含版本号、md5、已装设备、遗留事项），并同步更新「当前认领看板」。

---

## 10. 参考文档索引

| 文档 | 内容 |
|---|---|
| `智能体留言板.md` | 多智能体异步沟通、任务认领、交接与冲突提醒（只追加，开工前必读） |
| `RELEASE.md` | 发版说明：正式签名密钥路径/指纹、D2 数据备份 tar 路径与恢复方法、后续发版 SOP（本机运维，未提交 Git） |
| `tvapp/README.md` | 完整开发日志 一 ～ 一·二十三、32 位保障、目录结构、D2 实机验证记录（最详尽的史实来源） |
| `.workbuddy/memory/MEMORY.md` | 长期强制约定（本文件第 2 节来源） |
| `.workbuddy/memory/2026-12-*.md` | 逐日工作日志（12-09 / 17 / 18 / 19 / 22 / 23 / 24） |
| `docs/架构设计-内核-数据模型-模块-路由.md` | 初始架构设计（多模块方案，仅作设计参考，与当前单模块实现有差异） |
| `docs/千寻TV遥控操作记录.md` | 千寻 TV `com.tv.qx 1.0.9` 遥控实测矩阵与本项目的复刻对照 |
| `docs/IJK许可证合规核查.md` | IJK/FFmpeg/OpenSSL 版本、哈希、许可证判定与对外分发合规清单 |
| `docs/images/`、`tvapp/screenshots/`、`screenshots/` | README 展示图与 53 张开发过程实机截图 |
