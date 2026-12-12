# PumpkinDroid

在 Android 手机上开 Minecraft 服务端的启动器。支持 Rust 编写的 [Pumpkin](https://github.com/Pumpkin-MC/Pumpkin) 引擎，也可以下载官方 Java 原版服务端在手机本地运行。

> 作者：liaofu6 · 本项目与 Mojang、Pumpkin 官方无关联，请自行遵守 Minecraft EULA。
>
> **Java 原版状态：适配中。** 目前部分机型/系统上仍可能无法启动，相关实现后续还会继续调整，建议优先使用 Pumpkin 引擎。

## 功能

- **两种服务端引擎**
  - Pumpkin（Rust）：从 GitHub Releases 获取最新稳定版 Android 构建，轻量、省内存
  - Java 原版：自动安装 OpenJDK 21 运行时，从 Mojang 官方清单下载 server.jar（仍在适配中，见「已知问题」）
- **服务器管理**：创建、启动、停止、重启、删除，参数随时编辑；同一时间只运行一个服务器
- **控制台**：实时日志、命令输入、快捷命令（list / save-all / whitelist 等）
- **运行状态**：在线人数、版本、内存占用、运行时长，3 秒一次状态 ping
- **保活**：前台服务 + WakeLock + Wi-Fi 高性能锁，息屏后继续运行
- **自动重启**：崩溃后 5 分钟内最多自动拉起 3 次
- **外观自定义**：自定义背景图片 / 视频（静音循环）与遮罩浓度、9 种主色调、8 种纯色背景或任意自定义背景色、跟随系统/浅色/深色模式，改动即时生效并持久化
- **应用内更新**：启动时检查 GitHub 最新 Release，发现新版本可直接下载安装

## 安装

1. 到 [Releases](https://github.com/liaofu6/PumpkinDroid/releases/latest) 下载最新的 `PumpkinDroid-x.y.z-debug.apk`
2. 允许「安装未知来源应用」后安装
3. 打开应用 →「引擎」页下载引擎 →「服务器」页新建并启动
4. 之后有新版本时，「设置」页的「软件更新」可以直接下载安装

系统要求：Android 8.0（API 26）及以上，**arm64 设备**（Pumpkin 官方只发布 arm64 构建，Java 运行时同样使用 aarch64 包）。

## 已知问题

- **Java 原版服务端仍在适配中**：目前实机测试仍有启动失败的情况，不同机型/系统版本表现可能不一致。安装 JRE 后的自检结果会显示在「引擎」页，失败时可以把 `java -version` 的原始报错反馈到 Issues。相关实现后续版本还会改动，暂不保证可用。
- Pumpkin 引擎只支持 arm64 设备。
- 同一时间只允许运行一个服务器。

## 使用提示

- 首次启动会生成世界，耗时较长属正常现象
- 手机建议视距 6–8，内存上限 1024–2048 MB
- 电脑与手机连同一 Wi-Fi，在 Java 版多人游戏里填「手机局域网 IP:端口」加入
- 关掉电池优化，插电运行，避免 CPU 降频
- 外网联机建议用 Tailscale 等免费组网工具，不要直接暴露端口

## 从源码构建

需要 JDK 17 和 Android SDK（compileSdk 35）。`local.properties` 里配置 `sdk.dir` 后执行：

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

> `targetSdk` 故意保持为 28：Android 10+ 对 targetSdk ≥ 29 的应用禁止从应用私有目录执行文件，而 Java 运行时和 Pumpkin 引擎都需要从那里启动。因此本项目面向侧载分发，不发布到应用商店。

## 项目结构

```
app/src/main/java/app/pumpkindroid/
├── MainActivity.kt / PumpkinApp.kt   入口与全局依赖
├── data/                             数据模型、外观设置
├── engine/                           引擎下载、JRE 安装、deb 解包
├── net/                              局域网地址、服务器状态 ping
├── server/                           服务器配置、进程生命周期、控制台
├── service/                          前台保活服务
└── ui/                               Compose 界面
```

## 更新日志

### 0.7.1

- 新增「下载源」设置：自动 / 只用 GitHub / 优先镜像，更新与引擎下载都遵循该选择
- Java 运行时可选 21 或 25，切换到未安装的版本时会提示重新下载
- Java 服务端异常退出时，控制台提示可能是 Java 版本过低并给出操作指引

### 0.7.0

- 新增背景图片 / 背景视频：从手机里选一张图或一段视频铺满界面，视频静音循环播放
- 新增遮罩浓度调节（0–95%），保证背景再花也能看清文字
- 卡片、导航栏、顶栏在背景媒体下自动半透明，背景能透出来

### 0.6.1

- 更新检查与下载增加国内镜像兜底：`api.github.com` 直连失败时自动改用镜像 API，APK 依次尝试直连、gh-proxy、ghfast、ghproxy 下载
- Pumpkin 引擎的版本查询与二进制下载同样支持镜像
- 下载完整性校验，避免网络中断留下半个安装包

### 0.6.0

- 新增自定义背景色：RGB 滑块或直接输入十六进制，深色模式自动派生同色系深色底
- 文字颜色改为按背景明暗自动计算，任意背景色都能看清
- 「设置」页预览区同步显示当前背景、主色与显示模式

### 0.5.0

- 新增应用内自动更新：启动时检查 GitHub Release，可在「设置」页一键下载安装
- 改进 Java 运行时安装与启动：
  - 软件源增加清华、中科大镜像，Termux 官方源不可达时自动切换
  - `LD_LIBRARY_PATH` 改为扫描 JRE 内所有含 `.so` 的目录，不再写死路径
  - 优先选用 ELF 二进制，跳过无法在 Android 上执行的脚本包装器
  - 服务端额外加上 `-XX:+UseSerialGC` 与 `-Xshare:auto`，降低手机端内存压力
  - 新增安装诊断日志，引擎页可一键「复制诊断信息」反馈问题

### 0.4.0

- 移除基岩版互通功能及相关配置项
- 移除 Canary / Nightly 体验版通道，只保留稳定版
- 修复 Java 原版服务端无法在手机上运行的问题（**仍在适配中**，部分机型可能仍无法启动）：
  - 递归解析并安装 OpenJDK 全部依赖
  - 正确设置 `JAVA_HOME` 与 `LD_LIBRARY_PATH`
  - 安装后执行 `java -version` 自检，失败时在界面显示原始报错
- 新增外观页：主色调、背景、显示模式

### 0.3.x

- 增加 Java 原版服务端支持、服务器编辑、崩溃自动重启
- 增加基岩版互通（已在 0.4.0 移除）

## 许可证

暂未指定许可证，转载请注明作者与仓库地址。
