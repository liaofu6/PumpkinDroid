# Changelog

All notable changes to PumpkinDroid are documented here.
All dates use ISO 8601 (local build date).

**[English](#english)** · **[简体中文](#简体中文)**

---

## English

### 0.12.1 — 2026-12-26

**Changed**

- UI restyle inspired by *Arknights: Endfield* (industrial sci-fi): flat graphite/warm-white palette with signal-yellow accent, cut-corner panels, thin grid ring pattern and hazard stripes in the backdrop, darker console panel, and a matching bottom navigation bar.
- New launcher icon: dark graphite grid background with a cut-corner server rack, signal-yellow top cap, three blade bays with status LEDs and hazard-stripe base; notification icon updated to a matching monochrome server silhouette.

### 0.12.0 — 2026-12-26

**Added**

- World card on every server page: import your own save as a `.zip` or folder (locates `level.dat` anywhere inside, rejects unsafe paths), export the current save as a zip, shows the world size. The old world is kept as `<level>.bak` after an import; stop the server first.
- Shizuku integration: Settings now has a **Shizuku boost** card showing install/running/authorization state with one-tap authorize; silent APK install via `pm install -r`; keep-alive hardening (battery whitelist, background appops, active standby bucket); automatic keep-alive when a server starts. Falls back to the normal system installer when unavailable.
- Port check before starting a server (plain `ServerSocket` probe, works without Shizuku) warns when another app already listens on the port.

**Known notes**

- On some Xiaomi/Redmi HyperOS devices Shizuku's UserService fails to start with an upstream NullPointerException in `LoadedApk` (Shizuku issue #2871/#2800). On those devices silent install and keep-alive hardening are unavailable; the app shows the reason and falls back cleanly.

### 0.11.1 — 2026-12-26

**Fixed**

- Update downloads failed with "下载不完整（0/16166099 字节）" when mirror sources did not support HTTP Range. The fallback now never discards downloaded progress: non-resumable sources stream to a temporary file, and the final file is only replaced once complete.
- Chunked downloads now cap each part to its requested byte range, verify `Content-Range` starts, detect HTML error pages returned by mirrors, and fall back to a single connection if chunking fails.
- Source failures are listed per host in the error message so it is clear which mirrors rejected or stalled the download.
- Stricter size verification for single-connection downloads; incomplete transfers are reported instead of being saved silently.

### 0.11.0 — 2026-12-23

**Added**

- Fabric support for Java servers: pick Fabric as the loader when creating or editing a server, and the official Fabric installer runs on first start (with a BMCLAPI mirror for China) to set up the loader and libraries.
- Mods card on every server page: import `.jar` mods from the system file picker, toggle them on/off (renames to `.disabled`), or delete them. Files live in that server's `mods` folder.
- Warnings when a server uses the vanilla loader or the Pumpkin engine, where Java mods cannot load.

### 0.10.0 — 2026-12-23

**Added**

- Multiple servers can run at the same time. Each keeps its own console, live status, memory readout and auto-restart behaviour.
- The foreground notification summarises how many servers are running.
- New monitoring dashboard on the home tab: fleet totals (active servers, players, memory against device RAM, average CPU) plus per-server panels with segmented memory/CPU/slot gauges, uptime and a 24-sample memory trend.

**Changed**

- Starting a server now checks for port conflicts and tells you which server already uses that port instead of blocking all multi-start.
- A warning appears when the combined heap of all running servers exceeds 65% of the device RAM.

### 0.9.2 — 2026-12-17

**Changed**

- Downloads are now segmented across mirrors: the file is split into parts, each mirror gets a share proportional to its measured speed, and all capable mirrors download different parts at the same time. A part that slows down keeps its progress and continues from another mirror.
- Falls back automatically to a single connection with resume when no mirror supports HTTP Range.
- Added a "Download in browser (fallback)" button next to the update, for using an external download manager when every mirror is slow.

### 0.9.1 — 2026-12-17

**Added**

- A **Link download** page: paste any http(s) URL and the file itself is downloaded (like the PCL download page), with an optional file name, progress, live speed, and open/delete actions afterwards.
- Files are saved to the app download folder `Android/data/app.pumpkindroid/files/downloads`.

**Changed**

- Downloads now speed-test every candidate source in parallel and start from the fastest one, instead of sticking with the first reachable mirror. Applies to app updates, engine builds, server jars and Java packages.
- The update card shows the source currently in use and a live MB/s readout.
- Added `gh.llkk.cc` and `ghproxy.cc` as extra mirrors; Auto mode is now "probe everything, use the fastest".
- Custom download links no longer ask for an update manifest; only the optional GitHub accelerator prefix remains, and it is clearly limited to updates and engine downloads.

### 0.9.0 — 2026-12-17

**Added**

- Liquid glass appearance: cards become translucent frosted glass with a highlight rim; a chosen wallpaper is blurred behind them, and without a wallpaper soft accent-coloured blobs fill the background.
- Custom download links: set your own accelerator prefix (tried before every built-in mirror) and an optional JSON update manifest.
- Multi-threaded downloads: files are split into parts with HTTP Range requests (1/2/4/8 threads, configurable) and fall back to a single connection automatically.

**Changed**

- App updates, Pumpkin engine downloads, server jars and Java runtime packages all use the new downloader.

### 0.8.3 — 2026-12-12

**Changed**

- Added two more Termux mirrors (BFSU, NJU) and the last working mirror is now cached and retried first.
- Package requests use an apt-style User-Agent, and the cached mirror is dropped after a failed install so the next attempt re-probes.

### 0.8.2 — 2026-12-12

**Fixed**

- Java runtime install failed with `dlopen failed: library "libc++_shared.so" not found`. The `libc++` and `libandroid-support` packages are not listed in openjdk's dependencies, so they are now installed explicitly.

### 0.8.1 — 2026-12-12

**Changed**

- Java runtime install is much faster: mirrors are probed in parallel and the first responding one is used, packages download and extract three at a time, and the audio plugins are skipped (about 15 MB less).
- Download buffer raised to 256 KB and the Java screen now shows the current download speed.

### 0.8.0 — 2026-12-12

**Added**

- Bilingual UI (English / 简体中文) with a language switch under Settings; also follows the system language by default.
- Server console, engine screen, device info, dialogs and runtime messages are all translated.

**Changed**

- Accent and background preset names are localised as well.

### 0.7.1 — 2026-12-12

**Added**

- Download source setting: `Auto` (direct, then mirrors), `GitHub` (official only), `Mirror` (mirrors first). Applies to both app updates and Pumpkin engine downloads.
- Java runtime selection between Java 21 and Java 25; switching to a version that is not installed prompts a reinstall.

**Changed**

- When a Java server exits unexpectedly, the console hints that the runtime may be too old. Exit code 6 is typical when the server version is newer than the runtime.

**Docs**

- README is now bilingual (English / 简体中文).

### 0.7.0 — 2026-12-12

**Added**

- Background image or background video: pick a picture or a clip from the device, video plays muted and loops.
- Scrim intensity slider (0–95%) to keep text readable over busy backgrounds.

**Changed**

- Cards, navigation bar and top app bar become translucent while a backdrop is active.
- Background images are downsampled (2ⁿ sample size, 1600 px long edge) so large photos do not exhaust memory.

### 0.6.1 — 2026-12-02

**Added**

- Mirror fallback for update checks (`api.kkgithub.com`, `gh-proxy`, `ghfast`) and APK downloads (`gh-proxy`, `ghfast`, `ghproxy`).
- Mirror fallback for Pumpkin engine metadata and binary downloads.

**Fixed**

- Downloaded APKs are size-checked, so an interrupted transfer no longer leaves a truncated installer.

### 0.6.0 — 2026-12-02

**Added**

- Custom background colour with RGB sliders or a hex value.
- Dark-mode variant is derived from the same hue instead of falling back to a generic dark colour.

**Changed**

- Text, surface and outline colours are now derived from the background luminance, so any background colour stays readable.

### 0.5.0 — 2026-12-02

**Added**

- In-app updater: checks the latest GitHub release at launch, downloads and hands the APK to the system installer.
- Install diagnostics log plus a "Copy diagnostics" button on the Engine tab.

**Changed**

- Java runtime installs the full recursive dependency set of `openjdk-21` instead of a hand-written package list.
- `LD_LIBRARY_PATH` covers every directory containing shared libraries inside the extracted JDK.
- ELF binaries are preferred over shell wrappers, which cannot be executed on Android.
- Java server starts with `-XX:+UseSerialGC`, `-Xshare:auto`, an explicit `-Duser.home` and a per-server temp directory.
- Gradle memory is capped (1 GB heap, no parallel execution) to keep builds friendly on low-memory machines.

### 0.4.0 — 2026-12-02

**Removed**

- Bedrock (Geyser-style) connectivity and all related settings.
- Canary and Nightly engine channels; only stable Pumpkin releases are offered.

**Added**

- Appearance tab: 9 accent colours, 8 flat background presets, system/light/dark mode, persisted locally.

**Fixed**

- Java runtime detection and launch path (still experimental).

### Earlier versions

- `0.1.0` – `0.3.3`: initial Pumpkin engine support, server profiles, console, foreground keep-alive service, Java runtime groundwork, in-app server editing.

---

## 简体中文

### 0.12.1 — 2026-12-26

**变更**

- 界面整体改为工业科幻风（参考明日方舟：终末地视觉语言）：石墨灰 / 终末白配色 + 信号黄点缀，切角卡片与按钮、背景细网格与警示斜纹、深色控制台，底部导航栏同步换装。
- 全新应用图标：深石墨网格底 + 切角服务器机柜，信号黄顶盖、三层刀片与状态灯、底部警示斜纹；通知栏小图标同步改为单色机柜剪影。

### 0.12.0 — 2026-12-26

**新增**

- 每台服务器的「存档」卡片：支持导入自己的存档（zip 或文件夹，自动定位其中的 `level.dat`，拦截越界路径）、导出当前存档为 zip，并显示存档大小。导入前需停止服务器，原存档会自动备份为 `<关卡名>.bak`。
- 接入 Shizuku：设置页新增「Shizuku 增强」卡片，显示安装/运行/授权状态并一键授权；支持静默安装更新（`pm install -r`）、保活加固（电池优化白名单、后台 appops、待机桶 active），启动服务器时自动加固。不可用时自动回退系统安装器。
- 启动服务器前会探测端口是否被其他应用占用（普通 `ServerSocket` 探测，不依赖 Shizuku 也能用）。

**已知说明**

- 部分小米/红米 HyperOS 机型上 Shizuku 的 UserService 会因 `LoadedApk` 空指针启动失败（Shizuku 上游 issue #2871/#2800）；这些机型上静默安装与保活加固不可用，App 会给出原因并正常降级。

### 0.11.1 — 2026-12-26

**修复**

- 修复镜像不支持 HTTP Range 时更新下载报「下载不完整（0/16166099 字节）」的问题：兜底下载不再清空已有进度，不支持续传的源会先下到临时文件，完整后才替换。
- 分段下载现在会把每段读取限制在请求的字节范围内，校验 `Content-Range` 起点，识别镜像返回的 HTML 错误页，分段失败时自动退回单连接。
- 失败时按源列出原因（域名 + 错误信息），能看出是哪个镜像拒绝或卡住了。
- 单连接下载也增加了严格的大小校验，下不完整会报错而不是悄悄保存。

### 0.11.0 — 2026-12-23

**新增**

- Java 服务端支持 Fabric：创建或编辑服务器时把加载器选为 Fabric，首次启动会自动运行官方安装器（国内走 BMCLAPI 镜像），装好加载器和依赖库。
- 每台服务器的「模组」卡片：从系统文件选择器导入 `.jar` 模组、开关启用/禁用（改名为 `.disabled`）、删除。文件放在该服务器的 mods 目录。
- 原版加载器或 Pumpkin 引擎下会提示模组无法生效。

### 0.10.0 — 2026-12-23

**新增**

- 支持同时运行多个服务器，每台都有独立的控制台、运行状态、内存占用和自动重启。
- 前台通知会显示当前正在运行的服务器数量。
- 主页改为监控仪表盘：顶部是集群总览（运行数、在线玩家、内存/机身内存、平均 CPU），每台服务器一张面板，带分段式的内存、CPU、玩家刻度，运行时长和 24 次采样的内存趋势条。

**变更**

- 启动时改为检查端口冲突，提示是哪个服务器占用了该端口，不再整体禁止多开。
- 多台服务器的分配内存合计超过机身内存 65% 时会给出提醒。

### 0.9.2 — 2026-12-17

**变更**

- 下载改为跨镜像分段：文件切成多段，按每个镜像的实测速度分配段数，支持分段的镜像同时各下一段；某一段变慢会保留进度换镜像接着下。
- 没有镜像支持 HTTP Range 时，自动退回单连接 + 断点换源续传。
- 更新旁新增「用浏览器下载（备用）」，镜像都慢时可以用外部下载器。

### 0.9.1 — 2026-12-17

**新增**

- 「链接下载」页：粘贴任意 http(s) 下载链接，把那个文件本身下下来（和 PCL 的下载页一样），可自定义文件名、查看进度与实时速度，下载完可直接打开或删除。
- 下载文件保存在应用下载目录 `Android/data/app.pumpkindroid/files/downloads`。

**变更**

- 下载前并行给所有候选源测速，直接选最快的一个，不再“第一个能连上就用它”。应用更新、引擎、服务端 jar 和 Java 包都生效。
- 更新卡片显示当前使用的源和实时 MB/s。
- 新增 `gh.llkk.cc`、`ghproxy.cc` 两个镜像；「自动」模式改为“全部测速取最快”。
- 「自定义下载链接」不再要求填更新清单；只保留可选的 GitHub 加速前缀，且明确只作用于更新和引擎下载。

### 0.9.0 — 2026-12-17

**新增**

- 液态玻璃外观：卡片变为半透明磨砂玻璃并带高光描边，背景壁纸自动柔化模糊；没设置壁纸时用主色调色斑铺底。
- 自定义下载链接：可填写自己的加速前缀（优先于所有内置镜像）和可选的 JSON 更新清单。
- 多线程下载：按 HTTP Range 把文件切成多段并发下载（1/2/4/8 线程可调），服务器不支持时自动退回单线程。

**变更**

- 应用更新、Pumpkin 引擎、服务端 jar 和 Java 运行时的下载全部改用新的多线程下载器。

### 0.8.3 — 2026-12-12

**变更**

- 新增北外、南大两个 Termux 镜像；记住上次成功的镜像并优先复用。
- 包请求改用 apt 风格的 User-Agent；安装失败时清除已选镜像，下次重新探测。

### 0.8.2 — 2026-12-12

**修复**

- Java 运行时安装报 `dlopen failed: library "libc++_shared.so" not found`：openjdk 的依赖里没有列出 `libc++` 和 `libandroid-support`，现在显式安装。

### 0.8.1 — 2026-12-12

**变更**

- Java 运行时安装明显变快：并行探测镜像取最快的一个、最多三个包同时下载解包、跳过用不到的声音插件（少下约 15 MB）。
- 下载缓冲提升到 256 KB，引擎页会显示当前下载速度。

### 0.8.0 — 2026-12-12

**新增**

- 界面中英双语，可在「设置 → 界面语言」切换，默认跟随系统语言。
- 服务器控制台、引擎页、设备页、各种弹窗与运行时提示全部支持双语。

**变更**

- 主色调与背景预设的名称也做了本地化。

### 0.7.1 — 2026-12-12

**新增**

- 下载源设置：`自动`（先直连再镜像）、`GitHub`（只走官方）、`镜像`（优先镜像）。应用更新与 Pumpkin 引擎下载都遵循该选择。
- Java 运行时可在 Java 21 与 Java 25 之间切换；切到未安装的版本时会提示重新安装。

**变更**

- Java 服务端异常退出时，控制台提示可能是运行时版本过低。服务端版本比运行时新时，常见退出码 6。

**文档**

- README 改为中英双语。

### 0.7.0 — 2026-12-12

**新增**

- 背景图片 / 背景视频：从手机选图或选视频，视频静音循环播放。
- 遮罩浓度滑块（0–95%），背景再花也能看清文字。

**变更**

- 背景媒体启用时，卡片、底部导航栏、顶栏自动半透明。
- 背景图片按 2 的幂降采样（长边 1600 px），避免大图把手机内存打爆。

### 0.6.1 — 2026-12-02

**新增**

- 更新检查增加镜像回退（`api.kkgithub.com`、`gh-proxy`、`ghfast`），APK 下载增加镜像回退（`gh-proxy`、`ghfast`、`ghproxy`）。
- Pumpkin 引擎的版本查询与二进制下载同样支持镜像。

**修复**

- 下载的 APK 会校验大小，网络中断不再留下半个安装包。

### 0.6.0 — 2026-12-02

**新增**

- 自定义背景色：RGB 滑块或直接输入十六进制。
- 深色模式由同一色相压暗派生，不再退回通用深色。

**变更**

- 文字、卡片、分割线的颜色改为按背景亮度自动计算，任意背景色都能看清。

### 0.5.0 — 2026-12-02

**新增**

- 应用内更新：启动时检查 GitHub 最新 Release，下载后交给系统安装器。
- 安装诊断日志，引擎页新增「复制诊断信息」。

**变更**

- Java 运行时改为递归安装 `openjdk-21` 的完整依赖，不再手工维护包列表。
- `LD_LIBRARY_PATH` 覆盖解包目录内所有含动态库的路径。
- 优先使用 ELF 二进制，跳过无法在 Android 上执行的脚本包装器。
- Java 服务端启动参数加入 `-XX:+UseSerialGC`、`-Xshare:auto`，并显式指定 `-Duser.home` 与独立临时目录。
- Gradle 内存受限（1 GB 堆、关闭并行），低配置电脑上编译更稳。

### 0.4.0 — 2026-12-02

**移除**

- 基岩版互通功能及相关设置。
- Canary / Nightly 体验版通道，只保留 Pumpkin 稳定版。

**新增**

- 外观页：9 种主色调、8 种纯色背景、跟随系统 / 浅色 / 深色模式，本地持久化。

**修复**

- Java 运行时的识别与启动路径（仍属试验状态）。

### 更早版本

- `0.1.0` – `0.3.3`：Pumpkin 引擎支持、服务器配置、控制台、前台保活服务、Java 运行时基础、服务器参数编辑。
