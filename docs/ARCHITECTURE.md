# 架构与接口说明

## 一、Android 客户端

包名：`com.x08c.fnterminal`，minSdk 28 / targetSdk 28，纯 Java + 系统控件 + Canvas，无第三方依赖、无原生库。

| 文件 | 职责 |
|---|---|
| `MainActivity.java` | 单 Activity Kiosk：顶部状态条、底部 5 项导航（首页/音乐/市场/监控/设置）、设置对话框、各页面显示与定时器启停、`recreate()` 换肤 |
| `HomeView.java` | 首页自绘：时钟天气卡、正在播放卡、NAS 状态卡、飞牛系统卡；「原色/深色」分段切换；点击卡片进入对应页面 |
| `MusicView.java` | 全屏自绘播放器：大封面、动态取色背景、歌词同步滚动、A-/A+ 字号、进度拖动、播放控制、曲库与播放列表按钮、播放列表弹窗 |
| `MusicLibraryView.java` | 原生控件曲库：搜索、每日推荐 / 我的歌单 / 飞牛音乐 / 飞牛专辑 / 按歌手、专辑 6 列网格与年份排序、歌曲列表与播放按钮 |
| `MusicPlayerManager.java` | 播放核心：MediaPlayer 播放、播放队列与模式、封面 / 歌词获取、飞牛音乐 API 与网易云桥接调用；负责本地缓存调度、下一首预取与 Hi-Res 转码路由 |
| `AudioCacheServer.java` | 本机 `127.0.0.1` 随机端口音频代理：把下载中的缓存文件按 MediaPlayer 读取进度送出，支持 Range 与 chunked，实现边下边播 |
| `MarketView.java` | 飞牛市场：系统更新卡、左侧官方分类栏、来源筛选、搜索、应用列表与图标缓存、一键安装轮询、已安装列表 |
| `MonitorView.java` | 运行监控：Glances 指标（5 秒轮询）与飞牛系统更新卡（20 秒轮询） |
| `Theme.java` | 全局双主题调色板（原色 / 深色）与持久化（`theme_dark`） |
| `Overlay.java` | 离开终端（如进入系统设置）时显示「返回终端」悬浮圆钮（`SYSTEM_ALERT_WINDOW`） |
| `BootReceiver.java` | 开机广播接收器，用于 Kiosk 自启动 |
| `MessagesView.java` | 已废弃（原 Windows 消息看板），不包含在开源仓库中 |

### 1.1 主题系统

- `Theme` 提供语义化颜色字段：背景渐变 `BG1..BG4`、玻璃 `CARD_FILL / CARD_STROKE / PANEL_FILL / ROW_FILL`、文字 `TEXT_PRIMARY..TEXT_HINT`、强调色 `ACCENT / ACCENT_DARK`、占位色 `PLACEHOLDERS[]` 等。
- 浅色（原色）：浅蓝渐变 `#E9F2FF → #DCE9FC`，白色半透明玻璃，墨蓝文字。
- 深色：午夜蓝渐变 `#0B1324 → #091120`，暗色玻璃，柔光文字。
- 切换流程：`HomeView` 点击分段控件 → `Theme.toggle(context)` 写 `SharedPreferences("fnterm").theme_dark` → `MainActivity.onThemeChanged()` 保存当前页并 `recreate()`。

### 1.2 首页数据流

- `/api/overview`（market bridge）→ 飞牛系统卡：当前/最新版本、状态、可安装数、分类数
- Glances `/api/4/cpu`、`/api/4/mem`、`/api/4/sensors` → NAS 状态卡
- Open-Meteo `current` + `daily` → 天气
- `MusicPlayerManager` → 正在播放卡

### 1.3 音乐数据流

- 飞牛音乐：`<music_url>/music/api/v1/`（登录凭证在请求时提交，token 持久化在 App 私有存储）
- 网易云：`<ncm_url>` 代理（`/search`、`/recommend/songs`、`/user/playlist`、`/playlist/track/all`、`/song/url`、`/song/detail`、`/album`、`/lyric`）
- 播放地址：优先无损/320k/192k 依次尝试 `/song/url?id=&br=...&cookie=...`
- 飞牛音乐播放：先查本地缓存（`audio_cache`）；未命中则通过 `AudioCacheServer` 边下边播并整首缓存；采样率 >192kHz 的 Hi-Res 曲目走 NAS 桥接 `/api/audio/transcode-stream` 转成 16bit/48kHz FLAC 后缓存为 `.ds.flac`；当前曲目播放时预取下一首
- 歌词：飞牛歌曲先取自带歌词，空则用「歌名+歌手」在网易云搜索取匹配 LRC；按时间轴二分/遍历定位当前句
- 封面：飞牛 `coverId` 通过音乐服务器获取；网易云搜索缺 `picUrl` 时播放前用 `/song/detail` 补全

### 1.4 播放队列

`MusicPlayerManager.queue` 保存当前队列，`index` 为当前索引。`playQueue(q, idx)` 会同步更新 `queue/index` 再 `post` 到主线程 `playCurrent()`，避免 UI 立即读取 `currentTrack()` 时拿到旧值。

## 二、飞牛市场桥接（`server/market_bridge.py`）

运行在 NAS 上（默认 `:3014`），仅用 Python 标准库 `ThreadingHTTPServer`。核心步骤：

1. `base_data()` → `trim-cli app base-data` 获取官方应用中心分类（`sidebars`）与来源（`sources`），缓存 1 小时；
2. `store_apps()` → `trim-cli app store list` 获取应用列表（约 1000 条上限），缓存 10 分钟并落盘 `store_cache.json`；
3. `installed_apps()` → `trim-cli app list`；
4. `system_status()` → `trim-cli raw appcgi.updatemgr.v1.status.get`（检查时用 `...check`），结合 `/usr/trim/etc/version` 计算 `hasUpdate`；
5. `start_install()` → 后台线程执行 `sudo -n appcenter-cli install <appName>`，任务状态记录在内存中，由 App 轮询。

### 2.1 HTTP 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 健康检查 |
| GET | `/api/overview` | 首页用：系统更新状态、已安装数、商店数、可安装数、分类数、最近上架（未安装） |
| GET | `/api/system` | 当前/最新版本、`hasUpdate`、`stateText` 等 |
| POST | `/api/system/check` | 触发 fnOS 检查更新并返回最新状态 |
| GET | `/api/installed` | 已安装应用列表（名称、版本、状态、图标） |
| GET | `/api/market/meta` | 官方分类与来源及各自应用数量 |
| GET | `/api/store` | 应用列表；参数：`limit`（10–200，默认 60）、`tag`、`source`、`q`、`refresh=1`、`all=1`、`hide_installed=1` |
| POST | `/api/install?app=NAME` | 异步安装，返回任务对象 |
| GET | `/api/install/status?app=NAME` | 查询安装任务：`running` / `done` / `failed` |
| POST | `/api/store/refresh` | 强制刷新商店缓存 |
| GET | `/api/audio/transcode-stream?guid=...` | 把 FNOS 音乐流用 ffmpeg 转成 16bit/48kHz FLAC 实时回传（需 `Authorization: <fnos token>` 头），供 X08C 播放 >192kHz 的 Hi-Res 曲目 |

### 2.2 依赖的外部命令

| 命令 | 用途 | 说明 |
|---|---|---|
| `trim-cli app base-data` | 官方分类、来源 | 需要 fnOS 登录会话（`TRIM_CLI_SESSION_STORAGE=file`） |
| `trim-cli app store list` | 商店列表 | 单次最多返回 1000 条 |
| `trim-cli app list` | 已安装应用 | — |
| `trim-cli raw appcgi.updatemgr.v1.status.get` / `check` | 系统更新 | 需登录会话 |
| `sudo -n appcenter-cli install <app>` | 一键安装 | 通过 sudoers 精确授权 |
| `ffmpeg` | Hi-Res 曲目转码 | 系统安装的 `ffmpeg`（默认 `/usr/bin/ffmpeg`，可用环境变量 `FFMPEG` 覆盖） |

## 三、界面层次与交互约定

- 主内容区位于顶部 40dp 状态条与底部 96dp 导航区之间；底部导航栏与内容左右边距一致。
- 主卡片圆角 20dp，普通控件 18dp，封面 16–20dp；卡片内不再嵌套第二层玻璃。
- 首页四卡 2×2 网格：左右 44px、上下 18px、模块间隙 20px。
- 底部导航：首页 / 音乐 / 市场 / 监控 / 设置；「设置」是对话框而非页面。
- 返回逻辑：在系统设置等外部应用时通过悬浮按钮返回终端；在曲库按返回回播放页/首页。

## 四、数据与隐私

- 仓库**不包含**任何真实账号、密码、Cookie、trim-cli 会话、签名 keystore 或 NAS 会话文件。
- App 的所有服务器地址都在本地 `SharedPreferences` 中配置，默认值为示例地址 `192.168.1.10`。
- 市场桥接没有鉴权，仅设计用于可信的家庭局域网。
