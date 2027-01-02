# Redmi 小爱触屏音箱 8 · 飞牛终端（FnTerminal）

> 把 **Redmi 小爱触屏音箱 8**（8 英寸触屏音箱）改造成飞牛 NAS 的家庭音乐、应用与监控终端。
>
> **动手前必看：需要先刷机！** 原厂零售系统默认不能自由安装第三方 APK，本项目实际先通过 BROM 刷入 **小米官方 2.10.61 测试版（Android 9）**，再安装终端 APK。完整傻瓜教程（含备份、解锁、刷写、救砖）见 **[docs/FLASHING.md](docs/FLASHING.md)**；本项目**不刷 LineageOS/GSI**。

浅蓝 Liquid Glass 设计 · 原生 Canvas 播放器 · 飞牛音乐 × 网易云扫码登录 · 飞牛官方应用中心 · 系统更新 · 闹钟与节假日 · 硬盘健康 · GPU 监控 · 米家快捷控制 · 原色 / 深色

![首页 · 原色](docs/screenshots/home-light.png)

![版本](https://img.shields.io/badge/version-v2.5.7-4F6BF0) ![平台](https://img.shields.io/badge/Android-9%20%2F%20API%2028-18243C) ![屏幕](https://img.shields.io/badge/1280×800-landscape-64748B) ![License](https://img.shields.io/badge/license-MIT-10B981)

## 项目简介

这是一个为 **Redmi 小爱触屏音箱 8**（8 英寸 · 1280×800 · Android 9 官方 2.10.61 测试版系统）打造的全屏家庭终端应用，配合飞牛 NAS（fnOS）使用。界面完全由原生 Canvas 与 Android 原生控件绘制，不依赖 WebView，在 1GB 内存的设备上也能流畅运行。

- 首页：时钟（含秒）、节气/节假日、实时天气（简洁静态太阳图标）、闹钟、正在播放（更大的专辑封面）、NAS 状态（CPU 占用与 CPU 温度成组、内存占用，以及各硬盘温度与健康度）、飞牛系统更新，一屏总览
- 音乐：内置原生播放器，同时接入飞牛音乐与网易云音乐（支持扫码登录）
- 市场：按飞牛官方应用中心呈现分类、来源筛选、搜索与一键安装
- 监控：直连 Glances 展示 CPU / 内存 / 负载 / 温度 / 存储 / 网络，以及 GPU 使用率曲线和 GPU 温度
- 米家：底部「米家」快捷控制页（场景、门锁、台灯、浴霸、扫地机器人、其他设备与最近动态），默认演示模式，配置 `home_bridge.py` 的 `config.json` 后可切换为 Home Assistant 真实模式（台灯、浴霸、扫地机真实控制；门锁通过门状态实体触发首页提醒）；门锁猫眼另通过 NAS 上的 go2rtc（小米云 CS2 凭证）+ ffmpeg 帧缓存输出真实实时画面，米家页与首页门锁提醒期间约每 0.7 秒刷新，需在米家 App 把实时画面设为「任意时间可查看 / 实时监控模式」，否则回退占位图并如实标注「示意画面」（见 [docs/LIVE_VIEW.md](docs/LIVE_VIEW.md)）
- 主题：首页一键切换「原色 / 深色」，整套界面同步换肤并记住选择

## 关于设备名称

本项目面向的硬件官方名称为 **Redmi 小爱触屏音箱 8**（8 英寸触屏版）。代码包名（`com.x08c.fnterminal`）、历史 APK 文件名中的 `x08c` 仅为兼容既有安装与发布记录保留的技术标识，不改变设备官方名称。

## 刷机与安装前提（必须）

本项目**不是免刷机项目**。Redmi 小爱触屏音箱 8（X08C）原厂系统默认不允许自由安装第三方 APK，需要先完成刷机：

1. 准备 Micro-USB 数据线、Windows 电脑、mtkclient、UsbDk、官方 2.10.61 测试版固件 `payload_2.10.61_5373b.bin` 与 payload_dumper。
2. 撬开底部脚垫，按住【屏幕开关键 + 右侧音量+】进入 BROM，**先完整备份关键分区并复制到其他磁盘**。
3. 执行 `seccfg unlock` 解锁 Bootloader（会清数据）。
4. 用 mtkclient 将官方 2.10.61 测试版的 `boot / system / vendor / dtbo / tee / lk` 写入 A/B 两个槽位（不写 preloader / nvram / userdata）。
5. 刷完开机进入测试版系统，打开 USB 调试，安装本项目的 APK 并设为默认桌面。

> 本项目实际使用的是 **路线 B：官方 2.10.61 测试版 + Android 9**，**不使用 LineageOS 18.1 GSI**。
> 详细到每一步按什么键、每条命令、如何备份/救砖的教程：[`docs/FLASHING.md`](docs/FLASHING.md)。
> 风险提示：刷机有变砖风险；`nvram / proinfo / seccfg` 备份只留本地，不要外传；不要刷 X08A/X08E 的镜像。

## 功能特性

| 模块 | 能力 |
|---|---|
| 米家 | 底部工具栏新增「米家」页（原色 / 深色）：回家 / 离家 / 晚安 / 观影场景；门锁大卡（门外画面、最近事件、实时画面 / 开门记录 / 长按远程开锁、电量 / 门磁 / 自动落锁）；床头台灯（开关 / 亮度 / 色温 / 阅读助眠夜灯）、浴霸（取暖 / 换气 / 吹风 / 照明）、扫地机器人（暂停继续 / 回充 / 电量 / 清扫进度）、其他设备列表与最近动态；数据来自 NAS `home_bridge`（`:3015`），默认演示模式，配置 Home Assistant 后控制真实设备 |
| 门锁联动 | 米家门锁上报开门后，首页右下「飞牛系统」卡自动切换为门锁监控（与周围卡片同款玻璃底，仅保留橙色锁图标与红色「有人开门」提示）；点「查看回放」跳到米家页，点「知道了」或约 30 秒自动切回飞牛系统卡 |
| 首页 | 四张玻璃卡片：时钟天气 / 正在播放 / NAS 状态 / 飞牛系统；时钟带秒、日期行显示节气与国内节假日；天气区保留简洁的静态太阳图标与官方天气类型 / 温度 / 最高最低；「闹钟」胶囊打开闹钟管理；正在播放卡使用更大的专辑封面（最大 300px），支持上一首 / 暂停 / 下一首；「原色 / 深色」一键切换 |
| 天气 | 保留简洁的静态太阳图标样式（不使用动态特效）；显示官方天气类型（晴 / 晴间多云 / 多云 / 阴 / 小雨 / 中雨 / 大雨 / 暴雨 / 阵雨 / 雷阵雨 / 雷阵雨伴有冰雹 / 冻雨 / 小雪 / 中雪 / 大雪 / 阵雪 / 雾 / 轻雾 / 霾 / 雾凇，按中国气象局常用天气现象与能见度/相对湿度判据映射）及最高 / 最低温 |
| 硬盘健康 | 首页「飞牛 NAS 状态」卡底部显示各硬盘名称、容量、温度与 SMART 健康状态（良好 / 注意 / 异常）；数据来自 NAS 桥接 `/api/disks`（`lsblk` + 只读 `smartctl`）；有硬盘异常时卡片状态优先提示 |
| GPU 监控 | 监控页新增 GPU 卡片：实时 GPU 使用率（0–100%）、GPU 温度，以及最近约 3 分钟的 GPU 使用曲线（每 3 秒采样，60 点，带 0/50/100% 刻度与时间标注）；使用率由 i915 RC6 空闲驻留时间差估算，GPU 温度读取 SoC 封装传感器（Intel 核显与 CPU 共用封装温度）；数据来自 NAS 桥接 `/api/gpu`，不需要额外权限 |
| 闹钟 | 支持新增/编辑/删除、时分选择、重复星期（周一～周日 / 每天 / 工作日 / 周末）、标签、开关；到点全屏响铃，可「稍后再响 5 分钟」或关闭；一次性闹钟响后自动关闭，重复闹钟自动排下一次；开机/改时间后自动重排 |
| 日历 | 内置 2025–2027 国内法定节假日与调休安排，日期行显示「元旦假期」「春节假期」「调休上班」等；二十四节气按公式计算，无节假日时显示节气（如「冬至」） |
| 音乐播放 | 更大的专辑封面（播放页约 448px，占屏幕约三分之一）、逐行同步歌词、`A- / A+` 歌词字号调节（0.7–1.4×）、进度拖动、随机 / 循环 / 单曲循环 |
| 播放引擎 | 飞牛音乐与网易云音乐均走本机缓存代理边下边播 + 后台整首缓存 + 下一首预缓存（网易云先解析直链再本地缓存，避免远程流中途断开导致短暂中断）；缓存下载会校验 Content-Length，未下完不会转正；Hi-Res（>192kHz）自动由 NAS ffmpeg 转成 16bit/48kHz FLAC 后播放 |
| 专辑信息 | 播放页显示专辑名称与发行时间（网易云读取专辑 `publishTime`，飞牛读取专辑 `releaseDate`） |
| 播放列表 | 曲库右侧一键打开当前队列，当前播放项高亮，点选即播；播放控制按钮在循环模式与曲库按钮之间自动居中 |
| 曲库 | 每日推荐 / 我创建的歌单 / 飞牛音乐 / 飞牛专辑 / 按歌手；专辑 6 列封面网格，年份正 / 反序；右上角「扫码登录网易云」弹窗（二维码自动轮询、过期刷新、退出登录） |
| 飞牛市场 | 左侧 10 个官方分类 + 已安装；来源筛选（全部 / 飞牛官方 / 社区 / 开源）；搜索、刷新、一键安装；顶部系统更新检查 |
| 运行监控 | CPU / 内存 / 负载 / 温度 / 存储 / 网络 / 主机信息，3 秒刷新；新增 GPU 使用曲线与 GPU 温度；底部「飞牛系统更新」卡；首页温度取 CPU 传感器，不再混入硬盘温度 |
| 系统体验 | 横屏全屏 Kiosk、设为桌面、开机自启、屏幕常亮、离开终端时显示「返回终端」悬浮按钮；闹钟响铃全屏亮屏 |
| 双主题 | 原色：浅蓝渐变 + 白玻璃 + 墨蓝文字；深色：午夜蓝渐变 + 暗玻璃 + 柔光文字；持久化保存 |

## 界面截图

| 首页 · 原色（v2.5.6 最新效果） | 米家 · 真实模式（实机） |
|---|---|
| ![首页](docs/screenshots/home-light.png) | ![米家真实模式](docs/screenshots/mijia.png) |

| 首页 · 门锁监控联动（v2.5.6 效果） | 米家 · 原色（v2.5.6 效果） |
|---|---|
| ![门锁联动](docs/screenshots/home-alert.png) | ![米家原色](docs/screenshots/mijia-light.png) |

| 米家 · 深色（v2.5.6 效果） | 音乐播放 |
|---|---|
| ![米家深色](docs/screenshots/home-dark.png) | ![播放页](docs/screenshots/player-light.png) |

| 飞牛市场 · 官方分类 | 运行监控 |
|---|---|
| ![市场](docs/screenshots/market-light.png) | ![监控](docs/screenshots/monitor-dark.png) |

| 播放列表 | 曲库 |
|---|---|
| ![播放列表](docs/screenshots/playlist-light.png) | ![曲库](docs/screenshots/library-light.png) |

> 首页、米家与门锁联动为 v2.5.6/v2.5.7 最新设计效果或实机画面（公开仓库中的门锁监控画面已做模糊/示意处理）；音乐、市场、监控、播放列表、曲库为 v2.5.3 实机截图（页面功能未变）。公开仓库中的天气城市、NAS 主机名与家居数据均为示例或已做匿名化处理。

## 宣传海报

仓库附带整套宣传物料（1600px 宽 PNG，已全部更新为 **v2.5.7 最新界面与官方设备名称**，位于 [`docs/posters/`](docs/posters/)）：

- 全场景长海报：[`docs/posters/long-poster.png`](docs/posters/long-poster.png)（1600×4400，已重新制作，含米家真实控制与门锁联动）
- 9 张分图：`00-overview.png` ～ `08-mijia.png`（封面总览、首页、播放、播放列表、曲库、市场、监控、主题、米家）

![全场景长海报](docs/posters/long-poster.png)

![米家 · 真实控制](docs/posters/08-mijia.png)

## 系统架构

```mermaid
flowchart LR
    SPEAKER["Redmi 小爱触屏音箱 8<br/>Android 9 · 飞牛终端 App v2.5.7"]
    MARKET["market_bridge.py<br/>:3014（NAS 上）"]
    TRIM["trim-cli / appcenter-cli<br/>（fnOS 登录会话 + sudo）"]
    FN["飞牛 NAS · fnOS<br/>:5666 Web / 飞牛音乐 API"]
    GL["Glances<br/>:61208"]
    NCM["网易云音乐 API 桥接<br/>Docker :3010"]
    EXT["天气：Open-Meteo"]

    SPEAKER -->|首页 / 系统更新 / 应用中心| MARKET
    MARKET --> TRIM
    TRIM --> FN
    SPEAKER -->|登录 / 曲库 / 专辑 / 歌手 / 歌词| FN
    SPEAKER -->|Hi-Res >192kHz 转 16bit/48kHz FLAC| MARKET
    SPEAKER -->|每日推荐 / 歌单 / 搜索 / 播放地址| NCM
    SPEAKER -->|监控指标| GL
    SPEAKER -->|天气| EXT
```

- **App 完全原生**：`HomeView` / `MusicView` 使用 Canvas 绘制；`MarketView` / `MonitorView` / `MusicLibraryView` 使用原生 Android 控件。
- **不依赖 WebView**：适合系统 WebView 版本较旧的 Android 9 设备。
- **NAS 侧只需要两个轻量服务**：飞牛市场桥接（单文件 Python 标准库，无第三方依赖；硬盘健康查询额外依赖系统自带的 `smartctl` 与一个只读包装脚本）与网易云 API 桥接（Docker）。

## 目录结构

```text
redmi-xiaoai-touch-8-fnterminal/
├─ app/
│  ├─ AndroidManifest.xml
│  ├─ res/                                 # 图标与主题
│  ├─ src/com/x08c/fnterminal/             # 25 个 Java 源文件（含缓存代理、闹钟、节假日/节气、天气类型、GPU 曲线、米家页面与控件；WeatherAnim 为保留但未启用的旧动画实现）
│  ├─ config/fnterm_prefs.example.xml      # 配置示例（不含任何 Cookie）
│  └─ dist/x08c-fn-terminal-v2.5.7.apk    # 预编译 APK
├─ server/
│  ├─ market_bridge.py                     # 飞牛市场 / 系统更新 / Hi-Res 转码桥接（:3014）
│  └─ netease/docker-compose.yml           # 网易云 API 桥接（:3010）
├─ scripts/build_apk.sh                    # 无 Gradle 构建脚本
├─ docs/
│  ├─ FLASHING.md                          # 傻瓜刷机教程（BROM 备份 / 解锁 / 刷 2.10.61 测试版）
│  ├─ LIVE_VIEW.md                         # 门锁猫眼原生实时画面部署（go2rtc CS2 + ffmpeg 帧缓存）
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

### 0. 先刷机（必须）

按 [`docs/FLASHING.md`](docs/FLASHING.md) 把 X08C 刷到官方 **2.10.61 测试版（Android 9）**，并确认 `adb devices` 能识别设备。

### 1. 安装 Android 终端

预编译 APK 位于 [`app/dist/x08c-fn-terminal-v2.5.7.apk`](app/dist/x08c-fn-terminal-v2.5.7.apk)（约 117 KB，Android 9 / API 28，横屏 1280×800）。

```bash
adb install -r app/dist/x08c-fn-terminal-v2.5.7.apk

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
| 天气城市 / 经纬度 | Open-Meteo 天气查询 | 上海 / `31.230` / `121.474` |

> 网易云音乐：在「曲库」右上角点「扫码登录网易云」，用手机网易云音乐 App 扫码并确认授权即可自动保存 Cookie（仅保存在本机 `ncm_cookie`，**请勿提交真实 Cookie 到仓库**）。也可以在 [`app/config/fnterm_prefs.example.xml`](app/config/fnterm_prefs.example.xml) 中参考配置项。飞牛音乐可在「曲库」右上角「登录飞牛音乐」直接登录。

### 2. 部署 NAS 侧服务

- **飞牛市场桥接**：见 [`docs/DEPLOY.md`](docs/DEPLOY.md)。需要 fnOS 上的 `trim-cli` 登录会话与 `appcenter-cli` 的免密 sudo；如需首页硬盘温度与健康度，还需安装只读 `x08c-disk-health` 包装脚本并配置对应 sudoers 免密（见 DEPLOY）。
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
| `weather_city` / `weather_lat` / `weather_lon` | 上海 / 31.230 / 121.474 | 天气位置 |
| `alarms` | `[]` | 闹钟列表 JSON（id/hour/minute/repeatMask/enabled/label） |
| `theme_dark` | `false` | 是否深色模式 |
| `lyric_scale` | `1.0` | 歌词字号倍率 0.7–1.4 |
| `default_tab` | `home` | 启动默认页 home / music / monitor |

## 已知限制与说明

- **设备适配**：主要针对 **Redmi 小爱触屏音箱 8**（8 英寸 · 1280×800、1GB 内存、Android 9 官方 2.10.61 测试版）调校；其他 Android 9+ 横屏设备需要自行调整布局与分辨率。
- **必须先刷官方 2.10.61 测试版**：原厂零售系统默认不允许自由安装第三方 APK；需要通过 BROM（mtkclient）备份、解锁并写入官方 2.10.61 测试版（A/B 双槽），详见 [`docs/FLASHING.md`](docs/FLASHING.md)。本项目**不使用 LineageOS 18.1 GSI**。
- **飞牛商店接口上限**：`trim-cli app store list` 单次最多返回 1000 条（官方总量约 1414 条），分类与来源筛选不受影响；`trim-cli` 接口随 fnOS 版本可能变化。
- **播放解码上限**：Redmi 小爱触屏音箱 8 的 Android 9 MediaPlayer 无法解码 24bit/352.8kHz 等超高采样率 FLAC。本项目对采样率 >192kHz 的曲目自动改走 NAS ffmpeg 转码（输出 16bit/48kHz FLAC），因此首次播放这类曲目需要等待约 8 秒转码（同专辑后续曲目会预转码）；NAS 需安装 `ffmpeg`。
- **本地缓存**：普通飞牛曲目通过本机 `127.0.0.1` 缓存代理边下边播并整首缓存，最多保留 2 首 / 560MB；Hi-Res 转码文件单独以 `.ds.flac` 缓存。
- **一键安装**：依赖 NAS 上为运行桥接的用户配置 `appcenter-cli` 的 `sudo -n` 权限；请自行评估安全边界，不要将桥接端口直接暴露到公网。
- **网易云音乐**：VIP / 版权限制由网易云接口决定；`/song/url/v1` 可能触发风控，本项目使用旧版 `/song/url` 接口并依赖有效 Cookie。
- **系统更新状态**：`latest != current || pendingCount > 0` 判断为有更新，实际语义以 fnOS 版本为准。
- **第三方接口与商标**：本项目为个人兴趣项目，与飞牛（fnOS）、网易云音乐、小米均无关联；请使用自己的账号并遵守相关服务条款。

## 更新记录

见 [`CHANGELOG.md`](CHANGELOG.md)。

## 开源协议

[MIT](LICENSE) © 2027 FnTerminal contributors

---

## English Overview

**FnTerminal** turns a **Redmi XiaoAi Touch Screen Speaker 8** (X08C, 8-inch display, 1280×800, Android 9) into a native home terminal for a Feiniu (fnOS) NAS. **Flashing is required first:** follow [docs/FLASHING.md](docs/FLASHING.md) to flash Xiaomi's official 2.10.61 test build via BROM/mtkclient (this project does not use a LineageOS GSI). It provides: a Canvas-based music player for Feiniu Music and NetEase Cloud Music, the official App Center with category/source filters and one-click install, Glances monitoring, system update checks, and a light-blue Liquid Glass design with light/dark themes. A single-file Python bridge on the NAS (`server/market_bridge.py`) exposes the official store and update endpoints. Prebuilt APK, posters, and screenshots are included. MIT licensed.
