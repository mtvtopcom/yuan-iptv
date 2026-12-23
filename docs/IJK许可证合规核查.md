# IJK 播放内核（源直播TV 现用版本）许可证核查与确认方法

> 核查日期：2026-12-17　核查对象：`源直播TV-1.0.0-debug.apk` 中的 IJK 内核
> 所用版本：`debugly/ijkplayer` 发布 `k0.8.9-beta-260526101841` → 资产 `ijkplayer-cmake-release.aar`
> 说明：本文是工程侧核查记录与操作手册，不构成法律意见；对外商用/量产前请法务复核。

---

## 一、先给结论

| 使用场景 | 结论 |
|---|---|
| **仅自己/内部测试，不把 APK 交给他人** | 不触发对外分发义务，可放心用；仍建议保留本文记录 |
| **对外分发 APK（免费/收费/预装/上架/发给朋友）** | **有条件合规**：需完成 LGPLv2.1 系列义务（声明、源码、可替换性），并先解决「fork 许可证声明不完整」这一待澄清点 |

**该版本实际包含的开源组件（已从二进制与仓库核实）**

| 组件 | 版本 / 证据 | 许可证（核实结果） | 义务要点 |
|---|---|---|---|
| ijkplayer（含 Java 封装） | tag `k0.8.9-beta-260526101841`，commit `2a5114f6b2…`（2026-05-26）；so 内版本串 `2a5114f` 与 tag 一致 | 上游 Bilibili/ijkplayer README 明确 **LGPLv2.1 or later**；当前 fork 仓库根目录同时保留 `COPYING.LGPLv2.1`、`COPYING.GPLv2`、`COPYING.GPLv3` 等文件，README 没有单独许可证段落 | 署名 + 许可证全文 + 对应源码 + 允许替换/重链接库 + 允许反向工程调试 |
| FFmpeg | 4.0（`ff4.0--ijk0.8.8--20210426--001`）；so 内编译参数含 `--disable-gpl`、`--disable-nonfree`，无 `--enable-version3`、无 `--enable-gpl` | **LGPLv2.1+**（未启用 GPL / 非自由组件） | 同 LGPL；须提供对应源码（含所用构建脚本/补丁） |
| OpenSSL | 1.1.1w（`OpenSSL 1.1.1w 11 Sep 2023`）；编译参数含 `--enable-openssl` | **OpenSSL License + SSLeay License 双许可**（1.1.1 系列不是 Apache-2.0；3.x 才是 Apache-2.0） | 保留版权声明；包含 OpenSSL/SSLeay 致谢句（advertising acknowledgement） |
| SoundTouch | 2.3.3（fork README 声明；so 内含 `soundtouch-armv7a` 源文件路径） | LGPLv2.1（SoundTouch 上游许可，分发前再对一遍其 COPYING） | 同 LGPL |
| libyuv | fork README 声明静态编译（so 内可见 libyuv 相关符号） | BSD-3-Clause | 保留版权与免责声明 |

**两条不能跳过的风险点**

1. **fork 声明缺失**：GitHub License API 对 `debugly/ijkplayer` 和上游都识别成 `GPL-2.0`，原因是仓库根目录放了多个 `COPYING.*` 文件、GitHub 取了 `COPYING.GPLv2` 作为主文件——**这不能单独作为定性依据**。上游 README 明确写的是 LGPLv2.1+，fork 保留全部上游许可文件但自己没再写一句声明。对外分发前应拿到 fork 作者的书面确认（issue / 邮件回复截图存档），或改由上游源码自行编译；否则严格法务可能按更严格的 GPLv2 看待（GPL 会要求整个衍生作品开源，闭源分发不成立）。
2. **当前 APK 还没有任何第三方声明/许可文本**。现在只用于自测没问题；一旦对外分发，必须补 `THIRD_PARTY_NOTICES` + LGPLv2.1 全文 + 源码获取方式。

---

## 二、五步确认法（以后换库/升级都照这个走）

### 第 0 步：先确定「发布边界」

- 只在你这台电视/自己电脑用 → 无分发义务
- 给同事/朋友装、发到群里、上应用商店、随硬件出货 → 属于分发（convey），LGPL 义务全部触发
- 这一步决定后面要做到什么程度，先写清楚

### 第 1 步：盘点二进制成分（别信 README 的「特性列表」，要看包）

```bash
# APK 里到底打进了哪些原生库 / jar
unzip -l 源直播TV-1.0.0-debug.apk | grep -E 'lib/.*\.so|classes'

# Gradle 依赖树（区分直接依赖 / 传递依赖）
cd tvapp && ./gradlew :app:dependencies --configuration debugRuntimeClasspath | grep -i ijk

# 记录指纹，作为存证
shasum -a 256 app/libs/ijkplayer-java-0.8.9.jar \
  app/src/main/jniLibs/armeabi-v7a/libijkplayer.so \
  app/src/main/jniLibs/arm64-v8a/libijkplayer.so
```

本次结果：
- `ijkplayer-java-0.8.9.jar`：`a441dd1f60251dc4f2c6dc5d885d7a446964412be68dd2fb068b7a23d4a90f7a`
- `armeabi-v7a/libijkplayer.so`：`6070c560264097dfb44e289c61f6b22dd2dacf154ad770358599210430d2318a`
- `arm64-v8a/libijkplayer.so`：`d9f16bbcb68c5fd8ba0f56a8b6f788962631a6749e82511f0f18305527e2d10b`

### 第 2 步：把二进制版本对齐到源码 tag

```bash
# 二进制里的版本串
strings app/src/main/jniLibs/armeabi-v7a/libijkplayer.so | grep -E '^2a5114f$|ff4\.0--ijk|OpenSSL 1\.'

# 对应仓库 tag 是否真实存在、指向哪个 commit
curl -s https://api.github.com/repos/debugly/ijkplayer/git/ref/tags/k0.8.9-beta-260526101841
```

本次：so 打印的 `ijkplayer : 2a5114f` 与 tag `k0.8.9-beta-260526101841` 指向的 commit `2a5114f6b276744159769f17b38bfab1e74ed5ad` 一致 → **二进制与公开源码 tag 可对应**，这是满足 LGPL 源码义务的前提。若对不上，就不能说「我提供了对应源码」。

### 第 3 步：用源码与编译参数判定许可证（不靠印象）

要查四类证据：
1. **仓库许可证文件 / README 声明**：`COPYING.LGPLv2.1`、README「License / Commercial Use」段落（上游明确 LGPLv2.1+）。
2. **FFmpeg 编译开关**（GPL 传染与否看这里）：
   ```bash
   strings libijkplayer.so | grep -oE -- '--[a-z0-9=-]*(gpl|version3|nonfree)[a-z0-9=-]*' | sort -u
   ```
   本次只出现 `--disable-gpl`、`--disable-nonfree`，没有 `--enable-version3` → FFmpeg 为 LGPLv2.1，不是 GPL；且没编入 x264 等 GPL 编码器。
3. **OpenSSL 版本与许可**：`strings | grep "OpenSSL 1"` → `OpenSSL 1.1.1w`。注意 1.1.1 是 OpenSSL/SSLeay 双许可（带致谢条款），不是 3.x 的 Apache-2.0。
4. **静态夹带的三方库**：fork README 列了 soundtouch 2.3.3、libyuv、ffmpeg 静态; so 里能看到 `soundtouch-armv7a` 源路径 → 逐个补许可证（SoundTouch LGPL、libyuv BSD-3）。

### 第 4 步：对照许可证逐条核义务（以 LGPLv2.1 为例）

对外分发时，LGPLv2.1 的硬要求通常是：

| 要求 | 落地动作 |
|---|---|
| 保留版权与许可声明 | APK 内「关于 / 开源许可」页 + `THIRD_PARTY_NOTICES.txt`；附 LGPLv2.1、OpenSSL/SSLeay、BSD、SoundTouch 全文 |
| 提供对应源码 | 打包：ijkplayer 该 tag 源码 + FFmpeg 4.0 + OpenSSL 1.1.1w + SoundTouch 2.3.3 + libyuv + 实际使用的构建脚本/补丁；与二进制同版本，随安装包提供下载地址或至少 3 年有效书面要约 |
| 允许替换/重链接库（§6） | 保持 `.so` / jar 为独立可替换文件（动态加载，不静态合并进业务 so、不混淆）；提供替换与重打包说明（解包→替换 libijkplayer.so→重签 APK，或提供可重打包工程/构建脚本）。注意：加固/加壳/强制完整性校验可能被认定为阻碍替换 |
| 允许反向工程用于调试修改 | EULA / 用户协议中不能写「禁止反向工程、禁止修改」这类与 LGPL 冲突的条款（或加「法律强制允许的除外」） |
| 不把 LGPL 代码改写/闭源化 | 不要修改/重命名 IJK Java 包名规避，不要删除版权头 |
| 存档 | 保留版本、哈希、源码包、下载记录、核查日期与核查人（SBOM 表，本文即第一版） |

### 第 5 步：把证据存档并定期复查

- 每次升级 IJK / FFmpeg / OpenSSL 重跑第 1～3 步，更新哈希与版本表
- 源码包与构建脚本单独留档（不要只留 GitHub 链接，链接可能失效/仓库可能删）

---

## 三、针对当前项目的处理建议

1. **现在（自用/实测）**：不动，已可用；保留本核查文档即可。
2. **若准备对外发 APK（哪怕免费）**，按优先级：
   - 向 `debugly/ijkplayer` 作者发 issue/邮件确认：`k0.8.9-beta-*` 预编译产物是否按上游 LGPLv2.1+ 授权，保留回复截图；拿不到则改用上游 `Bilibili/ijkplayer` 源码 + OpenSSL 构建脚本自编（上游 README 的 LGPL 声明最清楚），或改用许可证明确的替代内核
   - 生成 `THIRD_PARTY_NOTICES.txt`（含上面每个组件的版权行、许可证全文/链接、OpenSSL 致谢句）
   - 准备 `ijkplayer-source-offer/` 或下载页：列出 5 个组件的精确版本/源码地址 + 我们的构建参数；存档一份本地备份
   - App 内加「开源许可」页（关于 → 第三方开源许可）
   - 检查 EULA、隐私政策里没有与 LGPL 冲突的禁止反向工程条款
   - 若要上架应用商店，同时核对商店对开源许可/源码提供的要求（Google Play / 国内商店各自规则）
3. **OpenSSL 致谢句**（放进 NOTICE/关于页）：
   > This product includes software developed by the OpenSSL Project for use in the OpenSSL Toolkit (http://www.openssl.org/).
   > This product includes cryptographic software written by Eric Young (eay@cryptsoft.com).
4. **若做商业硬件预装/量产**：让法务把本节与源码包一起复核；商用场景建议同时确认 fork 作者的授权与是否愿意提供书面声明。

---

## 四、可复用的存证表（复制到你的合规记录里）

| 项 | 值 |
|---|---|
| 产品 / 版本 | 源直播TV 1.0.0（debug） |
| 组件 | ijkplayer k0.8.9-beta（debugly fork，tag k0.8.9-beta-260526101841，commit 2a5114f6b2…） |
| 传递组件 | FFmpeg 4.0（LGPLv2.1，--disable-gpl --disable-nonfree，未启用 version3）；OpenSSL 1.1.1w（OpenSSL/SSLeay）；SoundTouch 2.3.3（LGPLv2.1）；libyuv（BSD-3-Clause） |
| 获取来源 | https://github.com/debugly/ijkplayer/releases/tag/k0.8.9-beta-260526101841 |
| 二进制哈希 | jar a441dd1f…；armv7a so 6070c560…；arm64 so d9f16bbc…（完整值见第二节） |
| 许可证判定依据 | 上游 README（LGPLv2.1+）、fork 仓库 COPYING 文件、二进制编译参数（无 GPL）、OpenSSL 版本串、tag 与 so 版本串一致 |
| 未决风险 | fork README 无许可证声明；GitHub API 误/保守识别为 GPL-2.0；需作者书面确认或自编替换 |
| 分发前待办 | 声明文件、源码包/要约、可替换性说明、EULA 核对、关于页 |
| 核查日期 / 核查人 | 2026-12-17 / 工程自查（非法务意见） |

---

## 五、一分钟判断口诀

- **自用不分发** → 无需动作
- **对外分发** → 先看「二进制版本 = 源码 tag」是否对得上 → 再看 FFmpeg 是否 `--disable-gpl`（没有 x264）→ 再看 LGPL 三件套（声明、源码、可替换）齐不齐 → 最后把 fork 的许可证书面确认补齐
- 任何一环模糊 → 不要直接商用分发，先补书面确认或换许可证干净的内核
