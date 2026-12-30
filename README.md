# 源直播TV · YuanZhiBoTV

> **面向 Android TV / 电视盒子的开源 IPTV 直播播放器** —— 支持 **M3U / M3U8 / TXT** 等多种直播源导入、**EPG 节目单**、**真实台标**、**时移回看**、**Media3 + IJK 双播放内核**、**局域网扫码推送**，并针对 **32 位老电视**深度优化。

[![Platform](https://img.shields.io/badge/Platform-Android%20TV%20%7C%20TV%20Box-3DDC84?logo=android&logoColor=white)](#)
[![Android](https://img.shields.io/badge/Android-6.0%2B%20(API%2023%2B)-blue)](#)
[![ABI](https://img.shields.io/badge/ABI-armeabi--v7a%20%7C%20arm64--v8a-orange)](#)
[![License](https://img.shields.io/badge/License-MIT%20OR%20Apache--2.0-blue)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)](#)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20Material3-4285F4)](#)
[![Media3](https://img.shields.io/badge/Player-Media3%201.5.1%20%2B%20IJKplayer-ff69b4)](#)
[![Release](https://img.shields.io/github/v/release/mtvtopcom/yuan-iptv?include_prereleases&label=release&color=brightgreen)](https://github.com/mtvtopcom/yuan-iptv/releases)
[![Stars](https://img.shields.io/github/stars/mtvtopcom/yuan-iptv?style=flat&logo=github)](https://github.com/mtvtopcom/yuan-iptv/stargazers)
[![Last Commit](https://img.shields.io/github/last-commit/mtvtopcom/yuan-iptv)](https://github.com/mtvtopcom/yuan-iptv/commits/main)
[![Issues](https://img.shields.io/github/issues/mtvtopcom/yuan-iptv)](https://github.com/mtvtopcom/yuan-iptv/issues)

**源直播TV（YuanZhiBoTV）** 是一个用 **Kotlin + Jetpack Compose** 编写的纯 TV 端直播软件：横屏 1920×1080，完整支持遥控器方向键 / OK / 返回键操作。首次启动仅预置一个可删除的公开示例源「精选直播源」，所有频道都来自订阅播放列表（可自行导入 / 替换 M3U、M3U8、TXT 地址或本地文件），应用不托管任何直播内容；界面清爽、无广告、无账号、无遥测，适合家里的小米电视、运营商机顶盒、老款 32 位安卓电视与电视盒子使用。

**English overview:** YuanZhiBoTV is an open-source IPTV live player for Android TV and TV boxes. It imports M3U / M3U8 / TXT / PLS / XSPF / ASX playlists, displays XMLTV EPG, real channel logos, supports timeshift rewind and fast-forward, dual playback cores (AndroidX Media3 ExoPlayer with IJKplayer fallback), LAN QR-code playlist push, and runs smoothly on 32-bit `armeabi-v7a` Android TVs (Android 6.0+).

---

## 📸 界面预览

| 首页 · 直播开始与最近观看 | 直播播放 · 底部信息栏（Media3） |
| :---: | :---: |
| <img src="docs/images/home.jpg" alt="源直播TV 首页：订阅源切换、从直播开始、最近观看与导航" width="420"> | <img src="docs/images/live.jpg" alt="源直播TV 直播播放画面：台标、频道号、线路、画质、声道、码率、实时速率与播放内核" width="420"> |
| **双内核兜底 · IJKplayer 实播** | **时移回看 · 后退 15 秒** |
| <img src="docs/images/live-ijk.jpg" alt="源直播TV 使用 IJKplayer 内核播放直播，底部显示 IJK 徽标" width="420"> | <img src="docs/images/timeshift.jpg" alt="源直播TV 时移回看功能：后退 15 秒并显示距直播时间" width="420"> |
| **半透明选台浮层 · 浏览时继续播放** | **全部频道 · 真实台标网格** |
| <img src="docs/images/drawer.jpg" alt="源直播TV 半透明选台浮层：左侧频道分组，右侧频道列表，背景直播画面仍在播放" width="420"> | <img src="docs/images/channels.jpg" alt="源直播TV 全部频道页面：央视、卫视等分组与真实台标" width="420"> |
| **局域网推送 · 扫码上传直播源** | **手机端推送页面** |
| <img src="docs/images/push.jpg" alt="源直播TV 局域网推送页：二维码与访问地址，手机上传 M3U/TXT 直播源" width="420"> | <img src="docs/images/phone-push.jpg" alt="手机浏览器打开的源直播TV 推送页面，可填写订阅地址或上传文件" width="420"> |
| **设置 · 订阅源与节目单** | **播放中菜单 · 线路 / 解码 / 画面比例** |
| <img src="docs/images/settings.jpg" alt="源直播TV 设置页面：订阅源管理、节目单地址、刷新策略" width="420"> | <img src="docs/images/menu.jpg" alt="源直播TV 播放菜单：切换线路、播放解码、画面比例、其他设置" width="420"> |

> 截图取自实机（小米电视 / Android 11 & 14 / armeabi-v7a 32 位 / 1920×1080）。

---

## ✨ 功能特性

### 📺 直播播放：双内核 + 自动兜底
- **Media3（ExoPlayer）默认内核**：对 HLS（`.m3u8`）、HTTPS 直播流兼容性好、起播快。
- **IJKplayer 兜底内核**：集成 **FFmpeg 4.0 + OpenSSL 1.1.1w** 单 so 版本，支持 HTTP / HTTPS、FLV 与非常规流；Media3 解析或播放失败时自动降级到 IJK。
- **三种内核模式**：自动（AUTO）/ 仅 Media3 / 仅 IJK，可在播放菜单或设置中随时切换。
- **多线路智能选线**：同一频道多条线路自动轮询；**记住每个频道上次播放成功的线路**，下次进入直接命中；全部线路失败的频道会**记住死台结果（24 小时）**，避免反复尝试。
- **弱网 / 弱线自愈**：针对直播流特性采用「**持续缓冲 + 播放位置不推进**」双条件判定（连续 12 秒才触发），不会误杀正常播放；自动重连、降级或换线；对 `ERROR_CODE_BEHIND_LIVE_WINDOW` 自动回到直播边缘。
- **无源自动换台**：当前频道所有线路都不可用时，自动跳到同一分组的下一台；整组都无可用源时停止并给出提示，不会无限死循环。
- **时移回看**：Media3 直播窗口内可后退 / 前进 15 秒（需源支持）；快进到当前直播边缘自动回直播，不卡死。
- **播放信息栏**：起播 / 换台显示三行信息 —— 频道号、频道名、线路 x/y、清晰度（FHD/HD）、声道、码率、实时速率、播放内核徽标；当前节目进度与剩余时间；下一档节目预告。找到有效源开始播放 2 秒后自动收起，找源期间保持可见。
- **画面比例**：适应 / 填充 / 4:3 / 16:9 / 裁剪（ZOOM）可选。

### 🗂️ 订阅源与播放列表：不止 M3U
导入时按**内容自动识别格式**，不看扩展名，无需手动选类型：

| 格式 | 说明 |
| --- | --- |
| **M3U / M3U8** | 支持 `#EXTINF` 属性（`tvg-name` / `tvg-logo` / `group-title`）、`#EXTGRP`、`#EXTVLCOPT`（User-Agent / Referer）、`url\|Header=...`；同名频道自动合并为多线路 |
| **TXT** | 纯 URL 列表；`频道名,播放地址`；`频道名 播放地址`；制表符 / 竖线分隔；`分组,频道名,地址`；`序号,频道名,地址`；带 `#EXTINF` 的 TXT |
| **PLS** | `[playlist]` `FileN=` / `TitleN=` |
| **XSPF** | `<track><location>` / `<title>` |
| **ASX** | `<entry><ref href>` / `<title>` |
| **单条流地址** | 直接填一条 http(s) 直播流也能作为单个频道导入 |

- **编码自动识别**：UTF-8 严格解码失败时自动回退 **GB18030（GBK）**，国内 TXT 源中文台名不乱码。
- **同名合并多线路**：不同分组/重复出现的同名频道合并线路，并保留一条线路列表。
- **订阅源管理**：可添加多个订阅源、一键切换当前源、刷新、删除；远程源按周期自动刷新（默认 1 小时），也可手动刷新。
- **手机扫码添加 + 快捷输入**：订阅源管理页点「＋ 添加订阅源」进入添加订阅源页面，链接必填在前、名称选填在后（留空自动命名为「我的直播源」）；右上角「手机扫码添加」显示局域网推送二维码，手机扫码打开后台页面填写地址/上传文件后自动入库并设为当前源；链接输入框下方提供 `https://`、`http://`、`.txt`、`.m3u`、`.m3u8`、`.`、`/`、`:` 快捷输入键，遥控器点击即把文本追加进输入框（光标停在末尾，可继续输入）。切换源浮层「管理订阅源」直接跳到设置中的订阅源管理页。
- **本地文件源**：手机推送上传的播放列表保存到应用私有目录，离线可用。

**TXT 直播源示例：**

```text
# 频道名,播放地址
CCTV-1 综合,http://example.com/live/cctv1.m3u8
浙江卫视 http://example.com/live/zhejiang.flv

# 分组,频道名,播放地址
央视,CCTV-2 财经,http://example.com/live/cctv2.m3u8

# 纯 URL 列表（自动用地址末段命名）
http://example.com/live/cctv5.m3u8
```

### 📅 EPG 电子节目单（XMLTV）
- 设置「EPG 节目单地址」后自动加载 **XMLTV `.xml` / `.xml.gz`**。
- 在直播信息栏、频道卡片、最近观看、选台浮层展示**当前节目 / 下一档节目 / 进度条 / 剩余时间**。
- 支持一键立即刷新、关闭节目单显示。

### 🖼️ 电视台标：6000+ 标准台名别名归一
- 优先按**标准台名**匹配公开台标库，再回退到订阅源自带的 `tvg-logo`，最后显示台名首字色块占位。
- 内置约 **6239 个标准台名 + 8228 条别名**（央视、卫视、地方台、港澳台、境外华语及冷门频道）。
- 自动剔除 `-HD / 高清 / 超清 / 50-FPS / HEVC / IPV4` 等后缀，`CCTV-1 综合`、`CCTV-4 中文国际（欧）`、`上海东方卫视`、`TVB Plus` 等都能命中对应台标。
- 台标源默认使用 GitHub 原始文件，**GitHub → Gitee → 上游** 多 host 自动轮换；支持自定义台标源模板（`{name}` / `{name|uppercase}` / `{name|lowercase}`）。
- 台标加载失败自动回退，不崩溃、不白块；「显示台标」可一键关闭。

### 🎛️ 选台、收藏与最近观看
- **半透明选台浮层**：播放中按 OK 呼出，浮层悬浮在画面左侧（约半屏宽、圆角半透明深色，可透过面板看到后方视频）；左侧「我的收藏 / 最近观看 / 全部分组」，右侧频道列表（台号框、频道名、当前节目或分组名，聚焦行为蓝底高亮 + 均衡器图标）。**上下浏览只移动焦点，不切换也不暂停当前频道，画面与声音持续播放；按 OK 才真正换台**；打开即定位当前频道，支持分组列上下浏览实时切换右侧列表。
- **全部频道页**：分组胶囊横滑切换，三列频道卡片网格，显示真实台标、频道号、线路数角标、当前节目。
- **收藏**：播放中按菜单键（第一项「收藏频道」）直接再按 OK 即可收藏 / 取消收藏当前频道，已收藏的台信息栏显示「★ 已收藏」徽章。
- **最近观看（每源独立）**：
  - 同一频道**单次连续正常播放满 5 分钟**才记录；缓冲、无画面、报错、退到后台的时间都不计入；切台或退出直播页重新计时 —— **快速切台不会污染最近观看**。
  - 最近观看按订阅源**独立保存**，切换源互不影响，删除源同步清理。
  - 首页「直播开始」卡片：有最近观看记录时，**卡片内小窗自动播放**最新一台（有声），点小窗或「进入直播」直接全屏播放该台；没有记录时保持默认引导，不自动播放。
- **最近观看管理**：首页导航「最近播放」进入管理页，可对最近观看的频道「上移 / 下移」调整顺序或「删除」（删除只移出最近观看，不影响收藏与频道列表）；第一位即首页小窗自动播放的频道。
- **数字键选台**：播放中按数字键直接输入频道号跳转。
- **菜单键**：收藏频道（第一项，直接按 OK 收藏 / 取消收藏）、线路切换、播放解码、画面比例、其他设置（含退出应用）；出错时重试当前频道。

### 📡 局域网扫码推送：手机把直播源推给电视
- 电视首页打开「**推送**」，显示二维码与 `http://<电视IP>:10592`（端口被占用时自动顺延）。
- 手机或电脑只需连接**同一个 Wi-Fi**，扫码或输入地址打开推送网页（适配手机浏览器）：
  - 粘贴 **M3U / M3U8 订阅地址**；
  - 上传本地 **`.m3u` / `.m3u8` / `.txt` / `.pls` / `.xspf` / `.asx`** 文件（文件在手机浏览器本地读取，不会上传外网）；
  - 或直接粘贴播放列表文本。
- 订阅地址输入框下方同样提供 `https://`、`http://`、`.txt`、`.m3u`、`.m3u8`、`.`、`/`、`:` 快捷输入键，点击即追加到地址栏。
- 提交后电视自动新增订阅源、设为当前源并加载频道，显示分组数与频道数。
- 推送页打开期间，电视会向同网段周期发送 UDP 小包，改善部分路由器 / 手机下「电视 IP 的 ARP 解析失败导致手机打不开推送页」的问题。
- 服务**仅在推送页打开时监听局域网络**，离开页面立即关闭；**无密码鉴权，仅供家庭局域网使用**。

### 🎨 界面与外观
- **浅色 / 深色 / 跟随系统** 三套主题；浅色为默认风格。
- **界面大小**：小 / 标准 / 大，整机缩放适配不同尺寸电视。
- **启动页**：打开应用直接进入首页或直播。
- **显示选项**：显示台标、优先使用标准台标库、台标源地址、显示频道详情、节目单常显、频道号与台标一起显示、经典/紧凑列表样式、显示时钟等。
- 遥控焦点框清晰可见（选中项蓝底白边、聚焦项高对比描边），所有页面无需触摸即可操作。

### ⌨️ 遥控与手势（可自定义）
- 播放中 **上 / 下**：上一频道 / 下一频道（可配置为上一分组 / 下一分组 / 无操作）。
- 播放中 **左 / 右**：默认 **上一个源 / 下一个源**（可改回 **时移回看 -15s / +15s** 或换分组）。
- **返回键**：
  - 播放页：有菜单 / 选台浮层 / 数字输入时先关闭；无面板时提示「**再按一次返回首页**」，2 秒内再按回到首页。
  - 首页：提示「**再按一次退出应用**」，2 秒内再按退出。
- **跨分组换台**：到分组头 / 尾后可从另一端继续循环（按配置）。
- 完整键位见下方 [遥控器操作](#-遥控器操作)。

### 🛡️ 稳定性设计
- 原生库（IJK）释放放在后台线程，避免播放内核 reset 阻塞主线程造成 ANR。
- 直播「双条件」卡顿判定替代单看进度 / 缓冲标志的看门狗，正常播放不误切，弱线卡住能自动恢复。
- 切源 / 添加源失败时清空旧源频道，不残留旧数据；并发加载带请求序号避免旧请求覆盖新源。
- 死台与线路记忆均带 TTL 或版本迁移；切换源、重试、手动换台可重置自动跳过计数。
- 全流程聚焦请求带重试与窗口焦点等待，Dialog 弹窗在低端电视也能正确获取初始焦点。
- **退出/后台即静音**：按 HOME、切到电视系统界面、熄屏或返回键退出应用时立刻暂停并释放全部播放器（Media3 + IJK，含首页小窗）；回到前台自动恢复播放。Activity 使用 `singleTask`，退出时 `finishAndRemoveTask()` 移除任务栈，不会残留后台声音或多个 Activity 实例。
- **焦点对齐不缩放**：卡片 / 胶囊聚焦只加高对比边框、不做缩放动画，焦点框与卡片边界严格对齐；首页「进入直播」的上下左右显式绑定（下→第一张最近观看、右→直播导航、上→返回按钮），全部频道「返回 ↔ 分组胶囊 ↔ 频道网格」路径显式绑定，遥控上下移动不再跳错行或显示错位。

---

## 📥 下载与安装

前往 **[Releases](https://github.com/mtvtopcom/yuan-iptv/releases/latest)** 下载最新正式版 APK（`YuanZhiBoTV-v1.0.3-release.apk`，约 24.5 MB，正式签名，含 `armeabi-v7a` + `arm64-v8a`）。

**方式一：U 盘 / 电视应用安装器**
1. 下载 APK 拷贝到 U 盘，插入电视；
2. 用电视文件管理器打开安装（需在系统设置里允许「安装未知来源应用」）。

**方式二：adb 安装**

```bash
adb connect <电视IP>:5555
adb install -r YuanZhiBoTV-v1.0.3-release.apk
adb shell am start -n com.hongtv.tv/.MainActivity
```

**首次使用**
1. 首次启动会显示「使用须知」，同意后进入首页；
2. 首次会自动创建一个可删除的公开示例订阅源「**精选直播源**」（公开 Free-TV IPTV 列表，仅作演示，不保证长期可用）。建议在「设置 → 订阅源与节目单 → 订阅源」中删除或替换为自己的源；
3. 导入直播源（三选一）：
   - 首页「**推送**」用手机扫码上传地址 / 文件；
   - 「**设置 → 订阅源与节目单 → 订阅源**」添加 M3U/TXT 地址或本地文件；
   - 设置「EPG 节目单地址」填写 XMLTV 地址（可选）；
4. 回到首页点「**进入直播**」，或到「全部频道」选台。

> **签名与升级说明**：v1.0.1 起为**正式签名**构建（RSA 4096，v1/v2/v3 签名方案），同一把签名密钥将用于后续所有正式版本，可直接覆盖安装升级。若设备上装的是 v1.0.0 的 debug 签名包，因签名不同需**先卸载旧版再安装**（订阅源可通过推送或设置重新导入；建议升级前先备份设备上的订阅源与偏好）。签名密钥由维护者离线保管，不随开源仓库分发。

---

## 🎮 遥控器操作

| 场景 | 按键 | 功能 |
| --- | --- | --- |
| 所有页面 | 方向键 / OK | 移动焦点 / 确认 |
| 直播播放 | 上 / 下 | 上一频道 / 下一频道 |
| 直播播放 | 左 / 右 | 默认：上一个源 / 下一个源（可在设置改为时移回看 ±15 秒或换分组） |
| 直播播放 | OK | 打开半透明选台浮层（浏览时继续播放当前频道，按 OK 换台） |
| 直播播放 | 菜单键 | 收藏（首项，直接 OK 切换）/ 线路 / 解码 / 画面比例 / 其他设置 |
| 直播播放 | 数字键 | 输入频道号直接跳台 |
| 直播播放 | 返回键 | 先关面板；无面板时提示「再按一次返回首页」，2 秒内再按回首页 |
| 首页 | 返回键 | 提示「再按一次退出应用」，2 秒内再按退出 |

> 上 / 下 / 左 / 右键的实际行为可在「设置 → 遥控与手势」中逐项修改。

---

## 🔧 从源码构建

**环境要求**：JDK 17、Android SDK Platform 35、Android SDK Build-Tools 36；Gradle Wrapper 8.11.1（仓库已自带）。

```bash
git clone https://github.com/mtvtopcom/yuan-iptv.git
cd yuan-iptv/tvapp
# 如本机 SDK 不在默认路径，编辑 local.properties（已加入 .gitignore）：
# sdk.dir=/path/to/Android/sdk
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- 工程：`tvapp/`（包名 `com.hongtv.tv`，应用名「源直播TV」）
- `minSdk 23`，`targetSdk 34`，`compileSdk 35`，`versionCode 4` / `versionName 1.0.3`
- 打出的 APK 同时包含 `armeabi-v7a`（32 位）与 `arm64-v8a`
- 仓库自带 IJKplayer 的 `ijkplayer-java-0.8.9.jar` 和两个 ABI 的 `libijkplayer.so`，无需额外编译 native 库
- 正式签名配置读取本机 `tvapp/release/keystore.properties`（已加入 `.gitignore`，不随仓库分发）；文件不存在时仍可正常执行 `./gradlew :app:assembleDebug` 或构建未签名的 release 包，不影响协作者从源码构建

---

## 📁 项目结构

```text
.
├── README.md                     # 项目介绍（当前文件）
├── tvapp/                        # Android TV 工程（Kotlin + Compose）
│   ├── app/src/main/java/com/hongtv/tv/
│   │   ├── MainActivity.kt       # 单 Activity + 沉浸全屏 + 保持亮屏
│   │   ├── AppRoot.kt            # 页面路由与全局提示
│   │   ├── AppViewModel.kt       # 订阅源 / 频道 / 收藏 / 最近观看 / EPG 的唯一状态源
│   │   ├── data/
│   │   │   ├── Models.kt         # Channel / StreamLine / Subscription / EpgProgram
│   │   │   ├── M3uParser.kt      # M3U / M3U8 / TXT / PLS / XSPF / ASX 通用解析
│   │   │   ├── TextCodec.kt      # UTF-8 / GB18030 自动解码
│   │   │   ├── EpgParser.kt      # XMLTV（.xml / .xml.gz）
│   │   │   ├── EpgUtil.kt        # 当前 / 下一档节目选择
│   │   │   ├── LogoResolver.kt   # 台名归一 + 别名表匹配台标
│   │   │   └── SettingsStore.kt  # 设置模型与持久化
│   │   ├── player/
│   │   │   └── LivePlayerController.kt  # Media3 + IJK 编排、降级、重连、线路记忆
│   │   ├── push/
│   │   │   └── PushServer.kt     # 局域网 HTTP 推送服务 + 手机端页面
│   │   └── ui/
│   │       ├── LiveScreen.kt     # 播放画面、信息栏、半透明选台浮层、播放菜单
│   │       ├── HomeScreen.kt     # 首页（直播开始小窗、导航、最近观看）
│   │       ├── ChannelsScreen.kt # 全部频道
│   │       ├── SettingsScreen.kt # 设置（5 大分类）
│   │       ├── PushScreen.kt     # 扫码推送页
│   │       ├── Components.kt     # TvCard / TvPill / ChannelLogo / 源切换弹窗
│   │       ├── FocusUtils.kt     # 遥控焦点可靠请求工具
│   │       ├── LiveVideoSurface.kt # 全屏 / 小窗共用播放视图
│   │       ├── PlaybackLifecycle.kt # 退后台/退出暂停释放、单实例退出清理
│   │       └── theme/Theme.kt    # 浅色 / 深色主题与缩放
│   ├── app/src/main/assets/channel_alias.json  # 标准台名 + 别名表
│   ├── app/src/main/jniLibs/     # armeabi-v7a / arm64-v8a 的 libijkplayer.so
│   ├── app/libs/                 # ijkplayer-java jar
│   ├── tools/gen_channel_alias.py # 台标别名表生成脚本
│   ├── screenshots/              # 开发过程实机截图
│   └── README.md                 # 完整开发记录与问题修复笔记
├── docs/
│   ├── 架构设计-内核-数据模型-模块-路由.md
│   ├── IJK许可证合规核查.md
│   ├── 千寻TV遥控操作记录.md
│   └── images/                   # README 展示图
├── screenshots/                  # 早期界面截图
└── .gitignore
```

---

## 🧱 技术栈

| 分类 | 选型 |
| --- | --- |
| 语言 / UI | Kotlin 2.1.0、Jetpack Compose（BOM 2025.06.00，Material3）、单 Activity |
| 播放内核 | AndroidX **Media3 1.5.1**（ExoPlayer + HLS）、**IJKplayer 0.8.9-beta**（FFmpeg 4.0 + OpenSSL 1.1.1w，单 so） |
| 图片 / 二维码 | Coil 2.7.0（台标）、ZXing core 3.5.3（推送二维码） |
| 数据持久化 | SharedPreferences + JSON 文件缓存（`files/channels_<subId>.json`） |
| 网络 | `HttpURLConnection`（订阅拉取 / EPG 下载）、内置 `ServerSocket` HTTP 推送服务、UDP 邻居通告 |
| 目标设备 | Android TV / 电视盒子，Android 6.0+，`armeabi-v7a` 32 位优先，兼容 `arm64-v8a` |

---

## ❓ 常见问题（FAQ）

<details>
<summary><b>1. 老款 32 位安卓电视能用吗？</b></summary>

可以。应用同时打包 `armeabi-v7a` 与 `arm64-v8a`，优先适配 32 位电视（如小米电视 Android 11 / Android 14 的 32 位系统），原生 IJK 库在 32 位设备上实测可正常播放 HTTP 与 HTTPS 直播流。最低要求 Android 6.0（API 23）。
</details>

<details>
<summary><b>2. 支持 TXT 直播源吗？怎么导入？</b></summary>

支持。以下方式都可以导入 TXT / M3U / M3U8 / PLS / XSPF / ASX：
- 首页「**推送**」扫码后用手机上传 `.txt` 文件或粘贴订阅地址；
- 设置 → 订阅源与节目单 → 订阅源 → 添加源，填写 http(s) 地址（也可点弹窗右上角「手机扫码添加」，手机扫码提交后自动入库）；
- TXT 可以是纯 URL、`频道名,地址`、空格 / Tab / `|` 分隔、`分组,频道名,地址` 等常见写法，UTF-8 与 GBK 编码都能识别。
</details>

<details>
<summary><b>3. 导入直播源后没有频道 / 提示无效？</b></summary>

- 确认地址能在电脑 / 手机上直接打开，返回的是 M3U、M3U8 或包含 http(s) 播放地址的文本；
- 纯说明文字、空文件或只有注释的内容会被判定为无效并提示错误原因；
- 远程订阅源加载失败时请检查电视网络与地址是否失效；国外地址可能被网络环境拦截。
</details>

<details>
<summary><b>4. 手机扫码提示「无法打开页面」？</b></summary>

- 确认手机与电视连接**同一个 Wi-Fi**，关闭手机流量 / VPN / 代理；
- 不要用会自动把 `http://` 升级成 `https://` 的扫码方式，改用手机浏览器手动输入电视上显示的 `http://<电视IP>:10592`（不要加 s）；
- 确认电视仍停留在「推送」页面（离开页面服务就会关闭）；
- 若路由器 / 手机出现过 ARP 解析异常，回到推送页等几秒（应用会主动向同网段发送 UDP 通告）后再刷新；也可重启手机 Wi-Fi 重试。
</details>

<details>
<summary><b>5. 直播播放卡顿、画面停住或频繁换线？</b></summary>

- 应用采用「持续缓冲 + 播放位置不推进超过 12 秒」双条件判定弱线，并自动重连 / 降级 IJK / 换线；
- 播放中一旦出现缓冲，画面左上角会自动弹出「缓冲中 · 播放信息」框，实时显示频道/分组、线路序号与地址、内核与缓冲次数、分辨率/声道/码率/速率、播放位置/缓冲余量/距直播、已缓冲秒数；缓冲恢复后保留约 2 秒自动收起，方便判断是线路慢还是源本身问题；
- 如果某个源本身不稳定，建议在播放菜单手动切换线路，或更换更优质的订阅源；
- 播放内核可在「设置 → 播放 → 播放内核」或播放菜单里切换：自动 / Media3 / IJK。
</details>

<details>
<summary><b>6. 台标不显示或显示首字色块？</b></summary>

- 检查「设置 → 选台与频道列表 → 显示台标」是否开启，「优先使用标准台标库」是否开启；
- 台标库需要访问 GitHub / Gitee，若电视网络无法访问这些域名会回退到订阅源 `tvg-logo` 或首字色块；
- 在「台标源地址」可填写自建 / 可访问的台标模板（支持 `{name}`、`{name|uppercase}`、`{name|lowercase}`）。
</details>

<details>
<summary><b>7. 怎么时移回看？为什么左右键在换源？</b></summary>

默认左右键是上一个源 / 下一个源（更常用）。到「设置 → 遥控与手势」把左键 / 右键改为「时移回看 -15 秒 / 前进 15 秒」即可；时移需要当前频道为 Media3 播放且源本身支持回看窗口。快进到直播边缘会自动回到直播。
</details>

<details>
<summary><b>8. 最近观看里为什么没有刚看过的台？</b></summary>

最近观看需要同一频道**单次连续正常播放满 5 分钟**才会记录（缓冲、出错、退后台不计时），切换频道或退出直播页会重新计时。这样快速切台不会留下大量无效记录。最近观看按订阅源独立保存，切换源后看到的是该源自己的记录。
</details>

<details>
<summary><b>9. 软件自带直播源吗？能装到手机 / 平板上吗？</b></summary>

首次启动会预置一个可删除的公开示例源「精选直播源」（指向公开的 Free-TV IPTV 播放列表，仅用于首次体验，不保证可用性与内容合规）；除此之外不内置任何直播源，建议在订阅源管理中删除示例源并导入你自行准备的合法订阅源。应用仅面向横屏 TV 与遥控器设计，手机 / 平板虽可安装但不保证布局与触控体验。
</details>

---

## ⚠️ 已知限制

- 「节目单」独立页、搜索页、关于页目前为 TV 导航占位入口（核心的频道 EPG 展示、选台、播放闭环已完整）；原「多屏同播」入口已改为「最近播放」管理页；
- 订阅源格式支持 M3U / M3U8 / TXT / PLS / XSPF / ASX，暂不支持 Xtream Codes、Stalker Portal、WebDAV；
- EPG 仅支持 XMLTV（`.xml` / `.xml.gz`）；
- 推送服务无鉴权、明文 HTTP，仅适合家庭局域网临时使用，不适合暴露在公共网络；
- 未实现字幕、清晰度切换、投屏与代理设置。
- 更多开发细节、修复记录与验证数据见 [`tvapp/README.md`](tvapp/README.md)。

---

## 更新日志（Changelog）

### v1.0.6（2026-12-30，正式签名版）

`versionCode 7` / `versionName 1.0.6` · 资产 `YuanZhiBoTV-v1.0.6-release.apk` · MD5 `e983cde45275a1c121b2dd4e34f08ca8` · SHA-256 `cda591d4815f36f64064f58f7747017e4c56ceaffeb51bf2e055cd93b4c49dc7`

- **菜单线路列表与分组排序**：MENU 切换线路改用 `LazyColumn` 支持滚动查看 10+ 条线路；M3U 分组按「央视 → 卫视 → 地方 → 港澳台 → 国际 → 其余」稳定排序；首页点击播放前清除该频道死台记录（解决小窗能播、全屏报无源）；「清空缓存」后强制重新加载当前源。
- **弱线路自适应缓冲**：滑动平均速率检测慢源自动升级缓冲等级（Level 0 标准 / Level 1 大缓冲 / Level 2 最大缓冲，Media3 与 IJK 参数同步调整，卡顿时仅放宽阈值、双条件判据不变），缓冲中自动重建播放器、10 秒冷却、切线重置，诊断框显示当前缓冲等级与阈值。
- **手动缓冲模式**：播放设置新增「缓冲模式」选项（自动 / 标准 / 大缓冲 / 最大缓冲），手动选择后固定对应缓冲等级并停止自适应升级；AUTO 模式下 HLS（`.m3u8`/`.m3u`）在 Media3 失败后跳过 IJK 兜底直接换线，避免白等 12 秒以上。
- 与 v1.0.1～v1.0.5 同签名，可直接覆盖升级，用户数据完整保留。

### v1.0.5（2026-12-27，正式签名版）

`versionCode 6` / `versionName 1.0.5` · 资产 `YuanZhiBoTV-v1.0.5-release.apk` · MD5 `61a3d8e1144374d83210f5712ae42bfe` · SHA-256 `7bc21654300356ec7322ae060156af6e330d3aa6d304d811e4677823c85d24e9`

- **IJK 同线重试链路**：起播改为域名优先，网络类失败后启用 IPv4 直连轮询；硬解异常时同线自动切软解重试一次，避免「同源 EXO 能播但 IJK 失败」被误判为整条线路不可用。
- **弱线卡顿容忍**：双条件卡顿判定触发后先在当前线路重连最多 2 次（`MAX_STALL_RECONNECT_SAME_LINE = 2`），第三次才换线，避免轻抖动就切线。
- **手动选线锁定**：手动切线路后仅允许同线内重连与硬/软解重试，失败即停在本线错误层，不再自动轮询其他线路（消除「手动选线后乱切源」）。频道已出过画面且仅因卡顿重连失败时保持本台，不自动跳下一频道。
- 与 v1.0.1～v1.0.4 同签名，可直接覆盖升级，用户数据完整保留。

### v1.0.4（2026-12-26，正式签名版）

`versionCode 5` / `versionName 1.0.4` · 资产 `YuanZhiBoTV-v1.0.4-release.apk` · MD5 `0cc626d823f384ea2a32d29e46f81d98` · SHA-256 `dff13d04b1f0715c789450c375e829572a46d943e7671528e8bf941de5e7d068`

- **缓冲诊断框收起时长 3 秒**：播放中出现缓冲自动弹出播放信息栏，缓冲结束 3 秒后自动收起（D2 限速模拟缓冲逐帧实测约 2.9～3.1 秒）。
- **弹窗焦点修复**：切换订阅源、订阅源操作、选项选择与单行输入弹窗改为页面内遮罩浮层，方向键用挂在焦点节点自身的按键处理与显式高亮索引，修复 D2 上「按下键无反应、无法切到管理订阅源」的问题。
- **管理订阅源直达**：切换源浮层「管理订阅源」直接进入设置中的订阅源管理页。
- **添加订阅源改为页面**：链接（必填）在前、名称（选填，留空自动命名「我的直播源」）在后；链接下方快捷输入键新增 `.`、`/`、`:`（手机推送页同步），点击即追加到输入框；扫码入库入口保留。
- **协同开发规范**：新增根目录 `智能体留言板.md`（多智能体只追加沟通与认领）与 `电视截图/<版本号>_0001.png` 实机截图归档规范。
- 与 v1.0.1 / v1.0.2 / v1.0.3 同签名，可直接覆盖升级，用户数据完整保留。

### v1.0.3（2026-12-25，正式签名版）

`versionCode 4` / `versionName 1.0.3` · 资产 `YuanZhiBoTV-v1.0.3-release.apk` · MD5 `e9d17067b8097d82485a25c86b5da78e` · SHA-256 `bb989421cb49ee71a02bd42f1d1bb791ca3f376eeb946f3a6e5a4dd945e931c2`

- **同一行多地址解析修复**：支持源里把同一频道的多条地址写在一行、用 `#` / `;` / `$` / `|` 分隔的常见格式（仅当分隔符后紧跟协议头才切分，不误伤 URL 参数与 `Referer` 请求头）；`002.txt` 中新疆卫视、农林卫视等线路数恢复完整。
- 与 v1.0.1 / v1.0.2 同签名，可直接覆盖升级，用户数据完整保留。

### v1.0.2（2026-12-25，正式签名版）

`versionCode 3` / `versionName 1.0.2` · 资产 `YuanZhiBoTV-v1.0.3-release.apk` · MD5 `7f639d6f69a5a8d550d23976be180640` · SHA-256 `05315821973b4cc3fdff8204d8e5aef47f688a3b88e8970d0f356260e9726853`

- **播放中收藏**：按菜单键后第一项即「收藏频道」，直接按 OK 收藏 / 再按一次取消；底部信息栏显示「★ 已收藏」徽章，选台浮层「我的收藏」与收藏页同步。
- **最近观看管理**：首页导航原「多屏同播」改为「最近播放」，点击进入管理页，可对当前源最近观看频道上移 / 下移 / 删除（第一位即首页小窗自动播放频道）；首页「最近观看」保持原样式。
- **添加源扫码入库 + 快捷输入**：添加订阅源弹窗右上角「手机扫码添加」，手机扫码提交后自动入库；链接输入框下方新增 `https://`、`http://`、`.txt`、`.m3u`、`.m3u8` 快捷输入键（手机推送页同样提供），点击追加且光标停在末尾。
- **缓冲诊断信息框**：播放中一旦缓冲，左上角自动弹出「缓冲中 · 播放信息」，显示频道、线路 URL、内核、缓冲次数、分辨率 / 码率 / 速率、播放位置 / 缓冲余量 / 距直播、已缓冲秒数，缓冲结束约 3 秒后收起。
- **TXT 分组解析修复**：支持 `分组,#genre#` 分组标记行（DIYP / TVBox 常见格式），修复此类 TXT 源全部频道落入「未分组」的问题；`002.txt` 实测正确解析 12 个分组 / 229 频道 / 771 条线路。
- 与 v1.0.1 同签名（证书 SHA-256 `001bd8ab08486de0e4e846001b32026cc9273373274f6fa400a2d99679abe4dc`），可直接覆盖升级，用户数据完整保留。

### v1.0.1（2026-12-24，正式签名版）

`versionCode 2` / `versionName 1.0.1` · 资产 `YuanZhiBoTV-v1.0.1-release.apk` · SHA-256 `8622fa6eb9870fc52d32f2c63c0d3e2144ddac15069c04288b357527f73ffaf0`

- **签名**：由 debug 签名升级为正式签名（RSA 4096，v1/v2/v3 签名方案，无 debuggable 标记）；此后同签名版本可直接覆盖升级。从 v1.0.0 debug 版升级需先卸载旧包。
- **播放与交互**：与 v1.0.0 功能一致，包含下列全部已验证修复（半透明选台浮层、退出静音、焦点对齐、双条件弱线判卡、每源独立最近观看等）。
- **文档**：新增项目开源展示、使用说明与完整开发日志。

### v1.0.0（2026-12-23，首个公开发布）

`versionCode 1` / `versionName 1.0.0` · 资产 `YuanZhiBoTV-v1.0.0-debug.apk` · 首次提交 `372364b`

**新增功能**
- Media3 默认 + IJK 兜底双内核（OpenSSL 单 so，支持 HTTP/HTTPS/FLV/非常规流），支持内核手动切换与 IJK 软/硬解。
- 多线路轮询、成功线路记忆、死台记忆（24 小时）、片头/宣传片撤销成功源、无可播源自动跳至同分组下一台。
- 多格式订阅源导入（M3U / M3U8 / TXT / PLS / XSPF / ASX / 单条流），UTF-8 自动回退 GB18030，同名频道合并多线路，本地文件源离线可用。
- XMLTV EPG（`.xml` / `.xml.gz`）、6000+ 标准台名与 8000+ 别名归一台标库、多 host 轮换与回退占位。
- 半透明选台浮层、MENU 播放设置双栏（线路 / 解码 / 比例 / 其他）、数字键选台、INFO 速率 OSD、时移回看与画面比例。
- 局域网二维码推送（手机粘贴地址 / 上传文件 / 粘贴文本）、主动 UDP 邻居通告改善 ARP 失败。
- 最近观看每源独立保存（单次连续正常播放满 5 分钟才记录）、首页「直播开始」小窗自动播放最新台。
- 浅色 / 深色 / 跟随系统主题、界面缩放、开机自启、可自定义遥控键位。

**关键修复（按开发迭代顺序）**

| 阶段 | 主题 | 关键结论 |
|---|---|---|
| 一 ～ 一·四 | 首启、首页、播放、频道、EPG、设置与外观骨架 | 单精简工程复刻 TV 端信息架构，不引入重型原生模块 |
| 一·五 | 台标系统 | 标准台名 + 8228 条别名归一，自有台标库镜像轮换与多级回退 |
| 一·六 | 无可播源自动换台 | 同分组逐台跳过、防死循环、整组耗尽提示 |
| 一·七 | 局域网扫码推送 | 纯 Java HTTP 服务 + 二维码 + 本地文件源 |
| 一·八 | 切源残留旧频道 | 切源立即清空旧状态，请求序号防并发覆盖 |
| 一·九 | 切台 ANR | IJK `reset()` 移至后台线程，避免主线程等待 FFmpeg 读线程 |
| 一·十 | 频道页方向键卡死 | Compose 升至 BOM `2025.06.00`（1.8.2），修复懒布局焦点搜索无上限 |
| 一·十一 | 信息栏与成功线路 | 找源常显、出画面 2 秒收起；记住上次成功线路 |
| 一·十二 | 死台记忆 | 24 小时 TTL + 线路指纹，整组已记住时不发网络请求 |
| 一·十三 | 千寻 TV 遥控复刻 | 数字选台、MENU 双栏、INFO OSD、播放设置四分类 |
| 一·十四 | 左右键换源 / 返回回首页 | 启动超时 12s、`onPrepared` 取消超时、纯音频识别、`deadSchema=1` |
| 一·十五 | 片头误存成功源 | `everLiveSource` + `onLineEnded` 撤销成功源 |
| 一·十六 ～ 一·十七 | 弱线卡顿与误降级 | 废弃进度看门狗，固定「持续缓冲 + position 不推进 12s」双条件；成功线路收紧为稳定 20s 且缓冲 ≤ 1 |
| 一·十八 | 手机扫码打不开页面 | 手机侧 ARP `FAILED`，增加同网段单播 UDP 通告与已访问客户端保活 |
| 一·十九 | TXT 等格式导入 | 通用播放列表解析与编码识别，`7789.cn` 类 TXT 源实测 230 频道 |
| 一·二十 | 焦点、抽屉与时移 | 可靠焦点请求工具、对比边框、轻量频道行；快进到直播用 `seekToDefaultPosition()` |
| 一·二十一 | 最近观看规则 | 每源独立 + 满 5 分钟记录 + 首页小窗自动播放 |
| 一·二十二 | 半透明浮层、退出静音、焦点对齐 | 浏览选台不中断播放；`singleTask` + 统一退出释放；卡片聚焦不缩放、显式焦点链 |
| 一·二十三 | 正式签名发版 | v1.0.1 正式签名与发布流程 |
| 一·二十四 | v1.0.2 功能迭代 | 播放中一键收藏、最近观看管理、扫码入库与快捷输入、缓冲诊断框、`#genre#` 分组解析 |
| 一·二十五 | v1.0.3 单行多地址修复 | `splitMultiUrls` 拆分 `#` / `;` / `$` / `|` 拼接的多条线路 |
| 一·二十六 | 订阅源直达与添加页改造 | 「管理订阅源」直达 `SourceManagerScreen`；添加订阅源改为独立页面、链接在前名称选填、快捷符号增加 `.` `/` `:`；电视截图按 `<版本号>_0001.png` 归档 |

> 完整逐次实测记录、截图与问题根因见 [`tvapp/README.md`](tvapp/README.md)；第三方合规核查见 [`docs/IJK许可证合规核查.md`](docs/IJK许可证合规核查.md)。

---

## 📚 文档

- [架构设计：播放内核、数据模型、模块与路由](docs/架构设计-内核-数据模型-模块-路由.md)
- [IJK 播放内核许可证合规核查](docs/IJK许可证合规核查.md)
- [千寻 TV 遥控操作学习记录](docs/千寻TV遥控操作记录.md)
- [完整开发日志与问题修复记录](tvapp/README.md)

---

## 📄 许可证与第三方组件

### 本项目许可（MIT OR Apache-2.0）

本项目**原创源代码与文档**采用 **MIT License 或 Apache License 2.0 双许可**（SPDX：`MIT OR Apache-2.0`），你可以任选其一，在其条款下使用、修改与分发：

- [LICENSE](LICENSE) — 双许可总说明与第三方组件范围
- [LICENSE-MIT](LICENSE-MIT) — MIT License 全文
- [LICENSE-APACHE](LICENSE-APACHE) — Apache License 2.0 全文

```text
Copyright (c) 2026 mtvtopcom
```

### 第三方组件

本项目为独立实现，参考了 [mytv-android](https://github.com/mytv-android/mytv-android) 在 TV 端的信息架构与交互思路（未包含其源码与资源）。使用的第三方组件版权归各自作者所有：

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| AndroidX Media3 / ExoPlayer | 默认播放内核（HLS / HTTP） | Apache-2.0 |
| [debugly/ijkplayer](https://github.com/debugly/ijkplayer)（fork of bilibili/ijkplayer） | IJK 兜底播放内核 | 上游声明 LGPL-2.1+，仓库同时保留 GPL 许可文件（详见合规核查文档） |
| FFmpeg 4.0 / OpenSSL 1.1.1w / SoundTouch 2.3.3 / libyuv | IJK 内置传递组件 | LGPL-2.1+ / OpenSSL & SSLeay / LGPL-2.1 / BSD-3-Clause |
| Coil | 台标图片加载 | Apache-2.0 |
| ZXing | 推送二维码生成 | Apache-2.0 |
| [mtvtopcom/myTVlogo](https://github.com/mtvtopcom/myTVlogo) | 标准台标图片库（运行时远程拉取，不随仓库分发图片） | 上游 [mytv-android/myTVlogo](https://github.com/mytv-android/myTVlogo) 为 AGPL-3.0 |

> **注意**：MIT / Apache-2.0 双许可**仅覆盖本项目作者原创的代码与文档**，不覆盖上述第三方组件及运行时引用的外部资源。**对外分发 APK（包括公开发布 Release）仍需履行 LGPL / AGPL 等第三方组件的相应义务**，请在分发前阅读 [IJK 许可证合规核查](docs/IJK许可证合规核查.md) 并补齐第三方声明、许可证全文与源码获取方式；商业使用或预装前请自行咨询法务。

---

## ⚖️ 免责声明

1. 本项目**不托管、不存储、不保证任何直播源或受版权保护的音视频内容**；除首次启动预置的可删除公开示例播放列表地址外，所有播放地址均由用户自行导入；
2. 请确保你导入的直播源合法合规，并遵守当地法律法规与版权规定；
3. 软件按「现状」提供，不保证所有设备、所有直播源均可播放；因使用本软件产生的任何后果由使用者自行承担；
4. 如你是版权方并认为本仓库内容侵犯了你的权益，请通过 Issue 联系删除。

---

## 🔎 搜索关键词

Android TV IPTV 播放器 · 安卓电视直播软件 · 电视盒子直播 App · 开源 IPTV Player · M3U 直播源 · M3U8 订阅 · TXT 直播源导入 · M3U8 TXT 格式支持 · EPG 节目单 · XMLTV · 电视台标 · 时移回看 · 32 位电视直播 · armeabi-v7a · 老电视看直播 · 遥控器换台 · 局域网推送 · 二维码上传直播源 · Kotlin Jetpack Compose Android TV · Media3 ExoPlayer · IJKPlayer · 无广告直播软件

如果这个项目对你有帮助，欢迎点一个 ⭐ **Star**，也欢迎提交 Issue 反馈兼容性与播放问题。
