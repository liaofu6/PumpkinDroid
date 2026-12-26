# PumpkinDroid

![version](https://img.shields.io/badge/version-0.12.0-orange)
![platform](https://img.shields.io/badge/platform-Android%208.0%2B%20arm64-green)
![ui](https://img.shields.io/badge/UI-Jetpack%20Compose-blue)
![license](https://img.shields.io/badge/license-source--available-lightgrey)

**[English](#english)** · **[简体中文](#简体中文)**

---

## English

Run a Minecraft server on an Android phone — no root, no PC, no paid hosting. PumpkinDroid downloads the Rust-based [Pumpkin](https://github.com/Pumpkin-MC/Pumpkin) engine or installs a vanilla Java server, then keeps it running in the background while you watch live memory, CPU and player stats.

> Author: liaofu6 · Not affiliated with Mojang or the Pumpkin project. Please follow the Minecraft EULA.
>
> **Java server status: work in progress.** On some devices/ROMs the Java server still fails to start. Pumpkin is the recommended engine for now.

**Highlights**

- Multiple servers at once, each with its own console and live dashboard panel.
- Runs in the background with a foreground service and wake locks.
- Bilingual UI, liquid-glass appearance, built-in multi-source downloads.

### Features

- **Two engines**
  - Pumpkin (Rust): fetches the latest stable Android build from GitHub Releases. Light on memory.
  - Java vanilla: installs an Android OpenJDK (21 or 25) and downloads `server.jar` from Mojang's manifest. Still being adapted — see Known issues.
- **Server management**: create, start, stop, restart, delete, edit settings anytime. Several servers can run at the same time as long as their ports differ.
- **Fabric & mods**: pick Fabric as the Java loader and the official installer runs on first start; the Mods card imports `.jar` mods, toggles them on/off and deletes them.
- **World import & export**: import a Minecraft save from a zip or folder into a server (old world kept as `.bak`), or export the current world as a zip.
- **Shizuku boost** (optional): silent update install, keep-alive tuning and port checks when Shizuku is available; falls back cleanly otherwise.
- **Monitoring dashboard**: fleet totals for active servers, players, memory against device RAM and average CPU, plus a per-server panel with segmented memory/CPU/slot gauges, uptime and a 24-sample memory trend.
- **Console**: live logs, command input, quick commands (`list`, `save-all`, `whitelist`, …).
- **Live status**: player count, version, memory usage, uptime, pinged every 3 seconds.
- **Keep-alive**: foreground service + wake lock + high-performance Wi-Fi lock, so the server survives screen-off.
- **Auto restart**: up to three restarts within five minutes after a crash.
- **Appearance**: background image or looping muted video with adjustable scrim, 9 accent colours, 8 flat background presets or a custom colour, system/light/dark mode, and a liquid-glass mode (translucent frosted cards with blurred wallpaper).
- **In-app updates**: checks the latest GitHub release on launch and installs it in place. A download-source switch (Auto / GitHub / Mirror) and an optional custom accelerator prefix handle networks where GitHub is unreachable.
- **Multi-threaded downloads**: app updates, engine builds, server jars and the Java runtime are split into HTTP Range parts (1/2/4/8 threads) with automatic single-connection fallback, and every source is speed-tested before use.
- **Link download**: paste any http(s) URL to download that file itself (like the PCL download page), with progress, live speed, open and delete actions.
- **Bilingual UI**: English and 简体中文, switchable in Settings or following the system language.

### Install

1. Download the latest `PumpkinDroid-x.y.z-debug.apk` from [Releases](https://github.com/liaofu6/PumpkinDroid/releases/latest).
   If GitHub is slow or blocked, open the mirror of the release page:
   `https://gh-proxy.com/https://github.com/liaofu6/PumpkinDroid/releases/latest`
   or point the mirror at the APK directly, e.g.
   `https://gh-proxy.com/https://github.com/liaofu6/PumpkinDroid/releases/download/v0.11.1/PumpkinDroid-0.11.1-debug.apk`
2. Allow installing from unknown sources, then install.
3. Open the app → **Engine** tab to download an engine → **Server** tab to create and start a server.
4. Future releases can be installed from **Settings → Software update**.

Requirements: Android 8.0 (API 26) or newer, **arm64** device (Pumpkin only ships arm64 builds, and the Java runtime uses aarch64 packages).

### Known issues

- **Java vanilla server is still experimental**: it may fail to start, and behaviour differs between devices. Switching the runtime to Java 25 under **Engine** often helps with newer server versions. A failure report is shown after installation; use **Copy diagnostics** on the Engine tab when filing an issue.
- Pumpkin only supports arm64 devices.
- Several servers can run at once when ports differ; they share the device's memory and CPU, so an overload may be killed by the system.
- Fabric servers download about 100 MB of libraries on first start; mods must match that Minecraft version.
- The app targets API 28 on purpose: Android 10+ forbids executing files from an app's private directory, and both the Java runtime and the Pumpkin binary run from there. That is why the app is distributed as a sideload APK, not through app stores.

### Build from source

Requires JDK 17 and the Android SDK (compileSdk 35). Set `sdk.dir` in `local.properties`, then:

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

### Project layout

```
app/src/main/java/app/pumpkindroid/
├── MainActivity.kt / PumpkinApp.kt   entry point and singletons
├── data/                             models, appearance, download source
├── engine/                           engine download, JRE install, .deb extraction
├── net/                              LAN address, server status ping
├── server/                           config files, process lifecycle, console
├── service/                          foreground keep-alive service
├── ui/                               Compose screens
└── update/                           in-app updater
```

### Changelog

Full history, including dates and removed features: [CHANGELOG.md](CHANGELOG.md)

#### 0.7.1

- New **Download source** setting: Auto / GitHub only / Mirror first; applies to app updates and engine downloads.
- Java runtime can be 21 or 25; switching to an uninstalled version prompts a reinstall.
- Java server crashes now hint that the runtime may be too old.

#### 0.7.0

- Background image or video (muted, looping) with adjustable scrim.
- Cards, navigation bar and top bar turn translucent over a backdrop.
- Images are downsampled, so huge photos do not exhaust memory.

#### 0.6.1

- Mirror fallback for update checks and downloads (gh-proxy / ghfast / ghproxy, kkgithub API).
- Integrity check on downloaded APKs.

#### 0.6.0

- Custom background colour via RGB sliders or a hex value.
- Text and surface colours derived from background luminance.

#### 0.5.0

- In-app updater backed by GitHub Releases.
- Java runtime: mirror fallback for Termux packages, full `LD_LIBRARY_PATH` scan, ELF-only binary selection, `java -version` self-test, diagnostics log.

#### 0.4.0

- Removed Bedrock support and the Canary/Nightly channels.
- Attempted fixes for the Java runtime.
- Appearance page: accent colours, backgrounds, light/dark mode.

### License

No license specified yet. Please credit the author and link back to this repository when redistributing.

---

## 简体中文

在 Android 手机上直接运行 Minecraft 服务端——不用 root、不用电脑、不用买服务器。PumpkinDroid 会下载 Rust 编写的 [Pumpkin](https://github.com/Pumpkin-MC/Pumpkin) 引擎，或者安装官方 Java 原版服务端，然后把它挂在后台运行，同时实时显示内存、CPU 和在线玩家。

> 作者：liaofu6 · 本项目与 Mojang、Pumpkin 官方无关联，请自行遵守 Minecraft EULA。
>
> **Java 原版状态：适配中。** 部分机型/系统上仍可能无法启动，建议优先使用 Pumpkin 引擎。

**亮点**

- 多台服务器同时运行，每台都有独立控制台和仪表盘面板。
- 前台服务 + WakeLock 保活，息屏后继续跑。
- 界面中英双语、液态玻璃外观、内置多源分段下载。

### 功能

- **两种服务端引擎**
  - Pumpkin（Rust）：从 GitHub Releases 获取最新稳定版 Android 构建，轻量、省内存
  - Java 原版：自动安装 OpenJDK 21 或 25，从 Mojang 官方清单下载 server.jar（仍在适配中）
- **服务器管理**：创建、启动、停止、重启、删除，参数随时编辑；端口不冲突时可以同时运行多个服务器
- **Fabric 与模组**：Java 服务端可以把加载器切到 Fabric，首次启动自动运行官方安装器；服务器页的「模组」卡片可导入 `.jar`、启用/禁用和删除
- **存档导入与导出**：从 zip 或文件夹导入自己的 Minecraft 存档（旧存档自动备份为 `.bak`），也能把当前存档导出成 zip
- **Shizuku 增强**（可选）：有 Shizuku 时可静默安装更新、自动保活加固和端口检查；不可用时自动降级
- **监控仪表盘**：顶部显示运行数、在线玩家、内存/机身内存、平均 CPU；每台服务器一张面板，带分段式的内存、CPU、玩家刻度、运行时长和 24 次采样的内存趋势
- **控制台**：实时日志、命令输入、快捷命令（list / save-all / whitelist 等）
- **运行状态**：在线人数、版本、内存占用、运行时长，3 秒一次状态 ping
- **保活**：前台服务 + WakeLock + Wi-Fi 高性能锁，息屏后继续运行
- **自动重启**：崩溃后 5 分钟内最多自动拉起 3 次
- **外观自定义**：背景图片或静音循环视频（遮罩浓度可调）、9 种主色调、8 种纯色背景或任意自定义背景色、跟随系统/浅色/深色模式、液态玻璃模式（半透明磨砂卡片 + 壁纸柔化）
- **应用内更新**：启动时检查 GitHub 最新 Release，一键下载安装；提供「自动 / GitHub / 镜像」下载源切换和可选的加速前缀
- **多线程下载**：应用更新、引擎、服务端 jar 和 Java 运行时都按 HTTP Range 分段并发下载（1/2/4/8 线程可调），下载前自动测速选最快的源
- **链接下载**：粘贴任意 http(s) 链接就能把那个文件下下来（类似 PCL 的下载页），支持进度、实时速度、打开与删除
- **界面中英双语**：可在「设置」里切换，默认跟随系统语言

### 安装

1. 到 [Releases](https://github.com/liaofu6/PumpkinDroid/releases/latest) 下载最新的 `PumpkinDroid-x.y.z-debug.apk`
   GitHub 访问困难时，可以打开镜像后的 Release 页面：`https://gh-proxy.com/https://github.com/liaofu6/PumpkinDroid/releases/latest`
   或用镜像直链下载，例如 `https://gh-proxy.com/https://github.com/liaofu6/PumpkinDroid/releases/download/v0.11.1/PumpkinDroid-0.11.1-debug.apk`
2. 允许「安装未知来源应用」后安装
3. 打开应用 →「引擎」页下载引擎 →「服务器」页新建并启动
4. 之后有新版本时，「设置 → 软件更新」里可以直接下载安装

系统要求：Android 8.0（API 26）及以上，**arm64 设备**。

### 已知问题

- **Java 原版服务端仍在适配中**：可能启动失败，不同机型表现不一致。较新的服务端版本建议在「引擎」页把运行时切到 Java 25 再试。安装失败的原因会显示在界面上，可在「引擎」页点「复制诊断信息」后反馈。
- Pumpkin 引擎只支持 arm64 设备。
- 端口不冲突时可以同时运行多个服务器；它们共享机身内存和 CPU，负担过重会被系统回收。
- Fabric 服务端首次启动要下载约 100 MB 依赖库；模组必须和该服务器的 Minecraft 版本匹配。
- `targetSdk` 故意保持为 28：Android 10+ 禁止从应用私有目录执行文件，而 Java 运行时和 Pumpkin 引擎都需要从那里启动。因此本项目只做侧载分发，不上架应用商店。

### 从源码构建

需要 JDK 17 和 Android SDK（compileSdk 35）。在 `local.properties` 里配置 `sdk.dir` 后执行：

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

### 项目结构

```
app/src/main/java/app/pumpkindroid/
├── MainActivity.kt / PumpkinApp.kt   入口与全局依赖
├── data/                             数据模型、外观设置、下载源
├── engine/                           引擎下载、JRE 安装、deb 解包
├── net/                              局域网地址、服务器状态 ping
├── server/                           服务器配置、进程生命周期、控制台
├── service/                          前台保活服务
├── ui/                               Compose 界面
└── update/                           应用内更新
```

### 更新日志

含日期与移除项的完整记录见 [CHANGELOG.md](CHANGELOG.md)。

#### 0.7.1

- 新增「下载源」设置：自动 / 只用 GitHub / 优先镜像，更新与引擎下载都遵循该选择
- Java 运行时可选 21 或 25，切换到未安装的版本时会提示重新下载
- Java 服务端异常退出时，控制台提示可能是 Java 版本过低并给出操作指引

#### 0.7.0

- 新增背景图片 / 背景视频：选一张图或一段视频铺满界面，视频静音循环播放
- 新增遮罩浓度调节（0–95%），背景再花也能看清文字
- 卡片、导航栏、顶栏在背景媒体下自动半透明，背景能透出来

#### 0.6.1

- 更新检查与下载增加国内镜像兜底（gh-proxy / ghfast / ghproxy，kkgithub API）
- 下载完整性校验，避免网络中断留下半个安装包

#### 0.6.0

- 新增自定义背景色：RGB 滑块或直接输入十六进制
- 文字颜色改为按背景明暗自动计算，任意背景色都能看清

#### 0.5.0

- 新增应用内自动更新：启动时检查 GitHub Release，「设置」页一键下载安装
- 改进 Java 运行时安装与启动：Termux 软件源镜像回退、全量 `LD_LIBRARY_PATH` 扫描、优先 ELF 二进制、`java -version` 自检、诊断日志

#### 0.4.0

- 移除基岩版互通与 Canary / Nightly 通道
- 尝试修复 Java 原版运行问题
- 新增外观页：主色调、背景、显示模式

### 许可证

暂未指定许可证，转载请注明作者与仓库地址。
