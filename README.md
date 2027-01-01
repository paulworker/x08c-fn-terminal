# X08C · 飞牛终端（FnTerminal）

> 把 8 英寸 X08C 智能屏，改造成飞牛 NAS 的家庭音乐、应用与监控终端。

浅蓝 Liquid Glass 设计 · 原生 Canvas 播放器 · 飞牛音乐 × 网易云 · 飞牛官方应用中心 · 系统更新 · 原色 / 深色

![首页 · 原色](docs/screenshots/home-light.png)

![版本](https://img.shields.io/badge/version-v2.4.4-4F6BF0) ![平台](https://img.shields.io/badge/Android-9%20%2F%20API%2028-18243C) ![屏幕](https://img.shields.io/badge/1280×800-landscape-64748B) ![License](https://img.shields.io/badge/license-MIT-10B981)

## 项目简介

这是一个为 **X08C 智能屏（8 英寸 · 1280×800 · Android 9 官方系统）** 打造的全屏家庭终端应用，配合飞牛 NAS（fnOS）使用。界面完全由原生 Canvas 与 Android 原生控件绘制，不依赖 WebView，在 1GB 内存的设备上也能流畅运行。

- 首页：时间、天气、正在播放、NAS 状态、飞牛系统更新，一屏总览
- 音乐：内置原生播放器，同时接入飞牛音乐与网易云音乐
- 市场：按飞牛官方应用中心呈现分类、来源筛选、搜索与一键安装
- 监控：直连 Glances 展示 CPU / 内存 / 负载 / 温度 / 存储 / 网络
- 主题：首页一键切换「原色 / 深色」，整套界面同步换肤并记住选择

## 功能特性

| 模块 | 能力 |
|---|---|
| 首页 | 四张玻璃卡片：时钟天气 / 正在播放 / NAS 状态 / 飞牛系统；正在播放卡支持上一首 / 暂停 / 下一首；「原色 / 深色」一键切换 |
| 音乐播放 | 大封面、逐行同步歌词、`A- / A+` 歌词字号调节（0.7–1.4×）、进度拖动、随机 / 循环 / 单曲循环 |
| 播放引擎 | 飞牛音乐走本机缓存代理边下边播 + 后台整首缓存 + 下一首预缓存；连接提前结束自动从断点续播；Hi-Res（>192kHz）自动由 NAS ffmpeg 转成 16bit/48kHz FLAC 后播放 |
| 专辑信息 | 播放页显示专辑名称与发行时间（网易云读取专辑 `publishTime`，飞牛读取专辑 `releaseDate`） |
| 播放列表 | 曲库右侧一键打开当前队列，当前播放项高亮，点选即播；播放控制按钮在循环模式与曲库按钮之间自动居中 |
| 曲库 | 每日推荐 / 我创建的歌单 / 飞牛音乐 / 飞牛专辑 / 按歌手；专辑 6 列封面网格，年份正 / 反序 |
| 飞牛市场 | 左侧 10 个官方分类 + 已安装；来源筛选（全部 / 飞牛官方 / 社区 / 开源）；搜索、刷新、一键安装；顶部系统更新检查 |
| 运行监控 | CPU / 内存 / 负载 / 温度 / 存储 / 网络 / 主机信息，5 秒刷新；底部「飞牛系统更新」卡 |
| 系统体验 | 横屏全屏 Kiosk、设为桌面、开机自启、屏幕常亮、离开终端时显示「返回终端」悬浮按钮 |
| 双主题 | 原色：浅蓝渐变 + 白玻璃 + 墨蓝文字；深色：午夜蓝渐变 + 暗玻璃 + 柔光文字；持久化保存 |

## 界面截图

| 首页 · 原色 | 音乐播放 |
|---|---|
| ![首页](docs/screenshots/home-light.png) | ![播放页](docs/screenshots/player-light.png) |

| 播放列表 | 曲库 |
|---|---|
| ![播放列表](docs/screenshots/playlist-light.png) | ![曲库](docs/screenshots/library-light.png) |

| 飞牛市场 · 官方分类 | 运行监控 |
|---|---|
| ![市场](docs/screenshots/market-light.png) | ![监控](docs/screenshots/monitor-light.png) |

| 深色 · 首页 | 深色 · 播放页 |
|---|---|
| ![深色首页](docs/screenshots/home-dark.png) | ![深色播放页](docs/screenshots/player-dark.png) |

## 宣传海报

仓库自带整套宣传物料（1600px 宽 PNG，位于 [`docs/posters/`](docs/posters/)）：

- 全场景长海报：[`docs/posters/long-poster.png`](docs/posters/long-poster.png)（1600×4400）
- 8 张紧凑版分图：`00-overview.png` ～ `07-themes.png`

![全场景长海报](docs/posters/long-poster.png)

## 系统架构

```mermaid
flowchart LR
    X08C["X08C 智能屏<br/>Android 9 · 飞牛终端 App v2.4.4"]
    MARKET["market_bridge.py<br/>:3014（NAS 上）"]
    TRIM["trim-cli / appcenter-cli<br/>（fnOS 登录会话 + sudo）"]
    FN["飞牛 NAS · fnOS<br/>:5666 Web / 飞牛音乐 API"]
    GL["Glances<br/>:61208"]
    NCM["网易云音乐 API 桥接<br/>Docker :3010"]
    EXT["天气：Open-Meteo"]

    X08C -->|首页 / 系统更新 / 应用中心| MARKET
    MARKET --> TRIM
    TRIM --> FN
    X08C -->|登录 / 曲库 / 专辑 / 歌手 / 歌词| FN
    X08C -->|Hi-Res >192kHz 转 16bit/48kHz FLAC| MARKET
    X08C -->|每日推荐 / 歌单 / 搜索 / 播放地址| NCM
    X08C -->|监控指标| GL
    X08C -->|天气| EXT
```

- **App 完全原生**：`HomeView` / `MusicView` 使用 Canvas 绘制；`MarketView` / `MonitorView` / `MusicLibraryView` 使用原生 Android 控件。
- **不依赖 WebView**：适合系统 WebView 版本较旧的 Android 9 设备。
- **NAS 侧只需要两个轻量服务**：飞牛市场桥接（单文件 Python 标准库，无第三方依赖）与网易云 API 桥接（Docker）。

## 目录结构

```text
x08c-fn-terminal/
├─ app/
│  ├─ AndroidManifest.xml
│  ├─ res/                                 # 图标与主题
│  ├─ src/com/x08c/fnterminal/             # 11 个 Java 源文件（含本地缓存代理 AudioCacheServer）
│  ├─ config/fnterm_prefs.example.xml      # 配置示例（不含任何 Cookie）
│  └─ dist/x08c-fn-terminal-v2.4.4.apk    # 预编译 APK
├─ server/
│  ├─ market_bridge.py                     # 飞牛市场 / 系统更新 / Hi-Res 转码桥接（:3014）
│  └─ netease/docker-compose.yml           # 网易云 API 桥接（:3010）
├─ scripts/build_apk.sh                    # 无 Gradle 构建脚本
├─ docs/
│  ├─ DEPLOY.md                            # NAS 服务部署说明
│  ├─ BUILD.md                             # 从源码编译 APK
│  ├─ ARCHITECTURE.md                      # 模块与接口说明
│  ├─ screenshots/                         # 实机截图
│  └─ posters/                             # 宣传海报
├─ CHANGELOG.md
├─ LICENSE                                 # MIT
└─ README.md
```

## 快速开始

### 1. 安装 Android 终端

预编译 APK 位于 [`app/dist/x08c-fn-terminal-v2.4.4.apk`](app/dist/x08c-fn-terminal-v2.4.4.apk)（约 117 KB，Android 9 / API 28，横屏 1280×800）。

```bash
adb install -r app/dist/x08c-fn-terminal-v2.4.4.apk

# 悬浮「返回终端」按钮权限
adb shell appops set com.x08c.fnterminal SYSTEM_ALERT_WINDOW allow

# 可选：设为默认桌面 / 屏幕常亮
adb shell cmd package set-home-activity com.x08c.fnterminal/.MainActivity
adb shell settings put global stay_on_while_plugged_in 7
```

首次打开后进入底部导航 **设置**，把服务器地址改成你自己的 NAS 地址（源码默认值 `192.168.1.10` 仅为示例）：

| 设置项 | 说明 | 示例 |
|---|---|---|
| 飞牛 fnOS 网页地址 | fnOS 地址，用于市场等 | `http://192.168.1.10:5666` |
| Glances 监控地址 | Glances API 地址 | `http://192.168.1.10:61208` |
| 飞牛音乐服务器地址 | 飞牛音乐同 fnOS 地址 | `http://192.168.1.10:5666` |
| 网易云桥接地址 | 网易云 API 桥接 | `http://192.168.1.10:3010` |
| 市场桥接地址 | `market_bridge.py` 地址（预置 `market_url`） | `http://192.168.1.10:3014` |
| 天气城市 / 经纬度 | Open-Meteo 天气查询 | 重庆 / `29.563` / `106.551` |

> 网易云 VIP Cookie 目前通过本地 `SharedPreferences` 的 `ncm_cookie` 提供（见 [`app/config/fnterm_prefs.example.xml`](app/config/fnterm_prefs.example.xml)），**请勿提交真实 Cookie**；App 暂未内置扫码登录界面。飞牛音乐可在「曲库」右上角「登录飞牛音乐」直接登录。

### 2. 部署 NAS 侧服务

- **飞牛市场桥接**：见 [`docs/DEPLOY.md`](docs/DEPLOY.md)。需要 fnOS 上的 `trim-cli` 登录会话与 `appcenter-cli` 的免密 sudo。
- **网易云桥接**：`cd server/netease && docker compose up -d`（默认映射 `3010:3000`，请确认你使用的镜像端口一致）。

### 3. 从源码构建 APK

无 Gradle 依赖，只需要 JDK 17 + Android SDK（platform 34 / build-tools 34.0.0）：

```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk17
export KEYSTORE=/path/to/your.keystore KS_PASS=*** KEY_ALIAS=*** KEY_PASS=***
bash scripts/build_apk.sh
```

详细说明见 [`docs/BUILD.md`](docs/BUILD.md)。

## 配置项说明

App 的持久化配置保存在 `SharedPreferences("fnterm")` 中（键名见 [`app/config/fnterm_prefs.example.xml`](app/config/fnterm_prefs.example.xml)）：

| 键名 | 默认值 | 说明 |
|---|---|---|
| `fnos_url` | `http://192.168.1.10:5666` | 飞牛 fnOS 地址 |
| `music_url` | `http://192.168.1.10:5666` | 飞牛音乐服务器 |
| `ncm_url` | `http://192.168.1.10:3010` | 网易云 API 桥接 |
| `ncm_cookie` | 空 | 网易云 VIP Cookie（仅本地保存） |
| `market_url` | `http://192.168.1.10:3014` | 市场桥接 |
| `glances_url` | `http://192.168.1.10:61208` | Glances |
| `weather_city` / `weather_lat` / `weather_lon` | 重庆 / 29.563 / 106.551 | 天气位置 |
| `theme_dark` | `false` | 是否深色模式 |
| `lyric_scale` | `1.0` | 歌词字号倍率 0.7–1.4 |
| `default_tab` | `home` | 启动默认页 home / music / monitor |

## 已知限制与说明

- **设备适配**：主要针对 X08C（1280×800、1GB 内存、Android 9 官方系统）调校；其他 Android 9+ 横屏设备需要自行调整布局与分辨率。
- **不刷机**：项目只使用 X08C 官方 Android 9 系统，不涉及 GSI 刷机或解锁。
- **飞牛商店接口上限**：`trim-cli app store list` 单次最多返回 1000 条（官方总量约 1414 条），分类与来源筛选不受影响；`trim-cli` 接口随 fnOS 版本可能变化。
- **播放解码上限**：X08C 的 Android 9 MediaPlayer 无法解码 24bit/352.8kHz 等超高采样率 FLAC。本项目对采样率 >192kHz 的曲目自动改走 NAS ffmpeg 转码（输出 16bit/48kHz FLAC），因此首次播放这类曲目需要等待约 8 秒转码（同专辑后续曲目会预转码）；NAS 需安装 `ffmpeg`。
- **本地缓存**：普通飞牛曲目通过本机 `127.0.0.1` 缓存代理边下边播并整首缓存，最多保留 2 首 / 560MB；Hi-Res 转码文件单独以 `.ds.flac` 缓存。
- **一键安装**：依赖 NAS 上为运行桥接的用户配置 `appcenter-cli` 的 `sudo -n` 权限；请自行评估安全边界，不要将桥接端口直接暴露到公网。
- **网易云音乐**：VIP / 版权限制由网易云接口决定；`/song/url/v1` 可能触发风控，本项目使用旧版 `/song/url` 接口并依赖有效 Cookie。
- **系统更新状态**：`latest != current || pendingCount > 0` 判断为有更新，实际语义以 fnOS 版本为准。
- **第三方接口与商标**：本项目为个人兴趣项目，与飞牛（fnOS）、网易云音乐、小米均无关联；请使用自己的账号并遵守相关服务条款。

## 更新记录

见 [`CHANGELOG.md`](CHANGELOG.md)。

## 开源协议

[MIT](LICENSE) © 2027 X08C FnTerminal contributors

---

## English Overview

**X08C FnTerminal** turns an 8-inch X08C smart display (Android 9, 1280×800) into a native home terminal for a Feiniu (fnOS) NAS: a Canvas-based music player for Feiniu Music and NetEase Cloud Music, the official App Center with category/source filters and one-click install, Glances monitoring, system update checks, and a light-blue Liquid Glass design with light/dark themes. A single-file Python bridge on the NAS (`server/market_bridge.py`) exposes the official store and update endpoints. Prebuilt APK, posters, and screenshots are included. MIT licensed.
