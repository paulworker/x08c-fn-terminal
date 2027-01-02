# 部署 NAS 侧服务

飞牛终端 App 本身不包含任何密钥或账号信息，所有服务都运行在你自己的 NAS 上。本文说明如何部署两个可选的桥接服务；只使用 App 的首页 / 设置 / 监控功能时，只需要运行 Glances。

## 1. 飞牛市场桥接（market_bridge.py，默认端口 3014）

这个桥接负责两件事：

1. 用 `trim-cli` 的已保存登录会话查询飞牛应用中心（分类、商店列表、已安装应用、系统更新状态）；
2. 用 `sudo -n appcenter-cli install <应用名>` 执行一键安装。

它只依赖 Python 3 标准库，单文件即可运行；Hi-Res（>192kHz）曲目转码需要 NAS 上安装 `ffmpeg`（默认路径 `/usr/bin/ffmpeg`）。

### 1.1 准备文件

在 NAS 上创建目录（示例为 `/vol1/1000/docker/x08c-market`）：

```bash
mkdir -p /vol1/1000/docker/x08c-market/bin
cd /vol1/1000/docker/x08c-market

# 从本仓库复制桥接服务
cp /path/to/redmi-xiaoai-touch-8-fnterminal/server/market_bridge.py ./bridge.py

# 放入 fnOS 的 trim-cli（本仓库不附带该二进制，需从你的 fnOS 环境获取）
# 假设已放到 ./bin/trim-cli
chmod +x ./bin/trim-cli
```

### 1.2 保存 trim-cli 登录会话

`trim-cli` 连接 fnOS 的 WebSocket 接口（默认 `:5666`）需要已登录会话。使用文件会话存储，并完成一次登录（含二次验证）：

```bash
cd /vol1/1000/docker/x08c-market
export TRIM_CLI_SESSION_STORAGE=file

# 检查 trim-cli 是否可用（具体登录子命令以你的 trim-cli 版本为准）
./bin/trim-cli --host 192.168.1.10 --port 5666 --scheme ws --allow-insecure-ws app --help
./bin/trim-cli --host 192.168.1.10 --port 5666 --scheme ws --allow-insecure-ws app store list | head -c 300
```

按 `trim-cli` 的登录流程（账号密码 + 6 位动态码）完成一次登录，会话文件会保存在 `./bin/` 同目录。之后桥接进程会自动复用这个会话，不需要每次输入动态码。

> 安全提示：`bin/` 下的会话文件等价于你的 fnOS 登录态，请确保权限为仅本人可读，且不要提交到任何仓库。

### 1.3 配置 appcenter-cli 免密 sudo

一键安装由桥接通过 `sudo -n /usr/local/bin/appcenter-cli install <appName>` 调用。为运行桥接的用户（示例为 `youruser`）添加最小权限：

```bash
# 用 visudo 或新建 /etc/sudoers.d/x08c-market：
youruser ALL=(root) NOPASSWD: /usr/local/bin/appcenter-cli
```

如果你的系统里 `appcenter-cli` 路径不同，通过环境变量 `APPCENTER_CLI` 指定即可。

### 1.4 启动桥接

```bash
cd /vol1/1000/docker/x08c-market

export X08C_MARKET_DIR=/vol1/1000/docker/x08c-market
export TRIM_CLI=/vol1/1000/docker/x08c-market/bin/trim-cli
export FNOS_HOST=192.168.1.10      # 你的飞牛 NAS 地址
export FNOS_PORT=5666
export BRIDGE_PORT=3014
export BIND_ADDR=0.0.0.0

nohup python3 bridge.py >> bridge.log 2>&1 &
```

验证：

```bash
curl http://127.0.0.1:3014/api/health
curl http://127.0.0.1:3014/api/system
curl "http://127.0.0.1:3014/api/market/meta"
```

然后在 App「设置」里确认市场桥接地址为 `http://<NAS_IP>:3014`（如果 App 之前没有这个字段，可写入 SharedPreferences 的 `market_url`，或在设置页面查看）。

### 1.5 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `X08C_MARKET_DIR` | `/vol1/1000/docker/x08c-market` | 工作目录（存放 `bridge.log`、`store_cache.json` 与会话文件） |
| `TRIM_CLI` | `$X08C_MARKET_DIR/bin/trim-cli` | trim-cli 可执行文件 |
| `APPCENTER_CLI` | `/usr/local/bin/appcenter-cli` | appcenter-cli 可执行文件 |
| `FNOS_HOST` | `192.168.1.10` | 飞牛 NAS 地址（请改成你的） |
| `FNOS_PORT` | `5666` | fnOS Web 端口 |
| `BRIDGE_PORT` | `3014` | 桥接监听端口 |
| `BIND_ADDR` | `0.0.0.0` | 监听地址；只允许本机访问时可设为 `127.0.0.1` |
| `FNOS_VERSION_FILE` | `/usr/trim/etc/version` | 当前系统版本文件 |
| `FNOS_LOCAL_URL` | `http://127.0.0.1:5666` | NAS 本机访问 fnOS 音乐流（Hi-Res 转码使用） |
| `FFMPEG` | `/usr/bin/ffmpeg` | ffmpeg 可执行文件路径（Hi-Res 转码使用） |

### 1.6 可选的 systemd 服务

如果 NAS 支持 systemd，可创建 `/etc/systemd/system/x08c-market.service`：

```ini
[Unit]
Description=FnTerminal Market Bridge (Redmi XiaoAi Touch Screen Speaker 8)
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
WorkingDirectory=/vol1/1000/docker/x08c-market
Environment=X08C_MARKET_DIR=/vol1/1000/docker/x08c-market
Environment=TRIM_CLI=/vol1/1000/docker/x08c-market/bin/trim-cli
Environment=FNOS_HOST=192.168.1.10
Environment=FNOS_PORT=5666
Environment=BRIDGE_PORT=3014
ExecStart=/usr/bin/python3 /vol1/1000/docker/x08c-market/bridge.py
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now x08c-market.service
```

> 安全提醒：桥接服务本身没有鉴权，只适合放在家庭局域网内。**不要**把 3014 端口映射到公网；一键安装拥有安装应用的权限，请自行评估信任边界。

## 2. 网易云音乐 API 桥接（Docker，默认端口 3010）

项目使用开源镜像 `binaryify/netease_cloud_music_api` 作为网易云接口代理：

```bash
cd server/netease
docker compose up -d
# 默认映射 3010:3000；如镜像实际监听端口不同，请调整 docker-compose.yml
curl http://127.0.0.1:3010/banner | head -c 200
```

登录网易云 VIP 账号（扫码 / 手机号登录由该镜像的接口完成），拿到包含 `MUSIC_U=...` 的 Cookie 后：

- 在 App 里打开曲库，网易云数据的请求会携带 `ncm_cookie`；
- 目前 App 没有内置扫码登录界面，需要把 Cookie 写入设备本地配置（见 `app/config/fnterm_prefs.example.xml` 的 `ncm_cookie`，**只写入你的设备，不要提交到任何地方**）。

> 说明：`/song/url/v1` 容易被网易云风控返回 `-460`，本项目的 App 使用 `/song/url` 获取播放地址；VIP 歌曲需要有效 Cookie，版权限制由网易云决定。

## 3. Glances 监控（默认端口 61208）

在 NAS 上以 Web 模式运行 Glances 即可，App 直接请求 Glances v4 REST API（`/api/4/cpu`、`/api/4/mem`、`/api/4/sensors` 等）。App 设置中的「Glances 监控地址」填 `http://<NAS_IP>:61208`。

## 4. 天气

App 使用 Open-Meteo 免费接口，无需 API Key；在设置里填城市名和经纬度即可（示例默认上海 `31.230, 121.474`（本地使用请在 App 设置中改为自己的城市/经纬度或保留真机默认值））。设备需要能访问外网 `api.open-meteo.com`。

## 5. 常见问题

- **市场显示「未连接飞牛市场服务」**：检查 `market_url` 是否指向桥接 `:3014`、NAS 防火墙是否允许该端口、`bridge.log` 是否报错。
- **市场读取失败 / 401**：trim-cli 会话过期，重新完成一次登录并重启桥接。
- **一键安装失败**：检查 sudoers 配置、`APPCENTER_CLI` 路径以及 `bridge.log` 中的安装输出。
- **系统更新检查失败**：确认 `trim-cli raw appcgi.updatemgr.v1.status.get` 在 NAS 本机可用（需要已登录会话）。


### GPU 使用率与温度（可选，`:3014` 的 `/api/gpu`）

监控页的 GPU 卡片不需要 root 或额外软件包，桥接直接读取内核 sysfs：

- 使用率：`/sys/class/drm/card0/power/rc6_residency_ms`（i915 核显 RC6 空闲驻留毫秒数），按两次采样的差值估算 `100 × (1 − ΔRC6/Δt)`。仅 Intel i915 核显适用；其他平台或没有该节点时返回 `usage: null`。
- 温度：优先 `/sys/class/thermal/thermal_zone*/type` 为 `x86_pkg_temp` 的温度，其次 `hwmon*/name=coretemp` 的 `temp1_input`。Intel 核显与 CPU 同封装，没有独立 GPU 温度传感器时显示的是封装温度，界面标注「iGPU · 封装温度与 CPU 共用」。
- 验证：`curl -s http://127.0.0.1:3014/api/gpu` 应返回 `{"ok": true, "usage": ..., "temp": ...}`。
- 若桥接用户无法读取上述 sysfs 文件，请检查文件权限（通常为 444，普通用户可读）。


### 米家快捷控制与门锁联动（`:3015` 的 `home_bridge.py`）

`server/home_bridge.py` 仅使用 Python 标准库，负责向 Redmi 小爱触屏音箱 8 上的飞牛终端提供米家页面数据与门锁开门事件。默认是**演示模式**：不需要 Home Assistant，页面标题旁会显示「演示模式」。

```bash
# 在 NAS 上（示例目录，可按需调整）
mkdir -p /vol1/1000/docker/x08c-home
cp server/home_bridge.py /vol1/1000/docker/x08c-home/
cp server/camera_demo.jpg /vol1/1000/docker/x08c-home/camera_demo.jpg
cd /vol1/1000/docker/x08c-home
nohup python3 home_bridge.py >> home_bridge.log 2>&1 &
curl -s http://127.0.0.1:3015/api/home/state | head -c 400
```

- 手机/终端配置：X08C **设置 → 家居服务地址（`home_url`）** 保持默认 `http://<NAS_IP>:3015` 即可；端口可用环境变量 `HOME_BRIDGE_PORT` 修改。
- 演示模式：长按米家页门锁卡的「远程开锁」会模拟一次有人开门，首页右下「飞牛系统」卡随即切换为门锁监控；点「知道了」或约 30 秒后恢复。也可用 `curl -X POST http://127.0.0.1:3015/api/home/demo/trigger` 触发。
- 切换 Home Assistant：在同目录创建 `config.json`（参考下方），把 `enabled` 设为 `true`，填入 HA 长期令牌 `ha_token` 与实体 ID（`lock`、`lock_camera`、`lamp`、`bath_*`、`robot`、`scenes`、`extras`），重启 `home_bridge.py`。标题会变为「米家已连接」。
- 门锁画面：HA 模式优先代理 `entities.lock_camera` 对应摄像头；没有配置摄像头时回退到 `camera_demo.jpg` 并标注“示意画面/实时画面”由桥接状态决定。

```json
{
  "enabled": true,
  "ha_url": "http://127.0.0.1:8123",
  "ha_token": "在 Home Assistant 个人资料页创建的长期访问令牌",
  "entities": {
    "lock": "lock.front_door",
    "lock_camera": "camera.front_door",
    "lamp": "light.bedside_lamp",
    "bath_heat": "switch.bath_heater_heat",
    "bath_vent": "switch.bath_heater_vent",
    "bath_wind": "switch.bath_heater_wind",
    "bath_light": "switch.bath_heater_light",
    "robot": "vacuum.robot_vacuum",
    "scenes": {"home": "scene.home", "away": "scene.away", "sleep": "scene.sleep", "movie": "scene.movie"},
    "extras": {"ceiling": "light.living_room", "socket": "switch.socket", "curtain": "cover.bedroom_curtain"}
  }
}
```

- 注意：`home_bridge.py` 的 HA 模式按上述实体映射工作；添加米家设备后请把实际 `entity_id` 填入。门锁/摄像头实体需真实存在；远程开锁默认需要长按 2 秒确认。

### 硬盘温度与健康度（可选，`:3014` 的 `/api/disks`）

首页「飞牛 NAS 状态」卡需要 NAS 提供只读 SMART 查询。`smartctl` 需要 root 权限读取 `/dev/sdX`，桥接本身不保存密码，而是通过一个只读包装脚本 + sudoers 精确授权：

```bash
# 1) 只读查询脚本（root:root, 755）
sudo tee /usr/local/bin/x08c-disk-health >/dev/null <<'SH'
#!/bin/sh
# Read-only disk SMART query helper for x08c-market bridge.
case "$1" in
  /dev/sd[a-z]) ;;
  *) echo "invalid device" >&2; exit 2 ;;
esac
exec /usr/sbin/smartctl -j -H -A -i -n standby "$1"
SH
sudo chmod 755 /usr/local/bin/x08c-disk-health

# 2) sudoers 精确授权（把 YOUR_USER 换成运行 bridge.py 的用户，440 权限）
echo 'YOUR_USER ALL=(root) NOPASSWD: /usr/local/bin/x08c-disk-health' | sudo tee /etc/sudoers.d/x08c-disks >/dev/null
sudo chmod 440 /etc/sudoers.d/x08c-disks
sudo visudo -cf /etc/sudoers       # 必须显示 parsed OK

# 3) 验证（应输出 smartctl JSON）
sudo -n /usr/local/bin/x08c-disk-health /dev/sda | head
curl -s http://127.0.0.1:3014/api/disks | head -c 600
```

- 需要系统已安装 `smartmontools`（fnOS 通常自带 `/usr/sbin/smartctl`）；若没有：`sudo apt-get install -y smartmontools`。
- 若硬盘处于待机，`-n standby` 会跳过唤醒并返回「待机 / 未知」，不会影响硬盘健康检查；桥接每 60 秒刷新一次缓存，避免频繁唤醒。
- 返回的 `health`：`good`=良好，`warn`=良好但存在重映射/待映射/不可校正扇区等关注项（注意），`bad`=SMART 自检未通过（异常），`unknown`=待机或未获取到。



## 门锁猫眼原生实时画面

见 [`LIVE_VIEW.md`](LIVE_VIEW.md)：NAS 上用 go2rtc（CS2 协议，仅监听 127.0.0.1）连接门锁，`home_bridge.py` 按需调用 ffmpeg 输出实时 JPEG 帧缓存。
