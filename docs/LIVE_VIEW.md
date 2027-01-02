# 门锁原生实时画面（go2rtc CS2 + ffmpeg 帧缓存）

> 适用设备：小米智能门锁 2 Pro（`loock.lock.t3pul`，带猫眼摄像头）
> 本文只说明部署方式，**不包含任何真实账号令牌、设备 DID、局域网 IP 或截图**；示例值请替换成自己的。

## 原理

1. 门锁猫眼在省电休眠时，小米云 `/v2/device/miss_get_vendor` 不会返回实时流凭证。
   需要先在米家 App → 门锁 → 设置 → **摄像和屏幕 → 实时画面** 设为 **「任意时间可查看 / 实时监控模式」**，让猫眼保持在线。
2. 猫眼在线后，小米云返回 **vendor=4（CS2）** 的 `p2p_id / license / crc_key / init_string / public_key / sign`。
3. NAS 上的 **go2rtc** 通过 `xiaomi://` 源自动获取这些凭证并建立 CS2 局域网 P2P 连接，解出 **H.265 视频 + PCMA 音频**。
4. `home_bridge.py` 在需要时启动 NAS 的 `ffmpeg`，从 `rtsp://127.0.0.1:8554/lock` 拉流并转成 **约 3fps、640 宽的 JPEG 实时帧缓存**；空闲 20 秒自动停止 ffmpeg，减少功耗。
5. `GET /api/home/camera.jpg` 返回最新实时帧；`/api/home/state` 的 `cameraLive` 只有在最近 12 秒内成功取到实时帧时才为 `true`，此时 App 角标显示「实时画面」，否则回退占位图并显示「示意画面」。
6. App v2.5.7 在米家页、以及首页门锁提醒显示期间，每约 0.7 秒刷新一次画面（约 3fps 实时帧）。

## NAS 部署

以下命令在 NAS 的 `/vol1/1000/docker/x08c-home` 目录执行（x86_64 fnOS，系统自带 `/usr/bin/ffmpeg`）。

### 1. 获取 go2rtc

从 go2rtc GitHub Releases 下载 `go2rtc_linux_amd64`，放到该目录并 `chmod +x go2rtc`。

### 2. 配置 `go2rtc.yaml`

先用 go2rtc WebUI（临时开放 1984 端口）登录小米账号：需要图形验证码 + 短信验证码；登录成功后 token 会写入 `go2rtc.yaml` 的 `xiaomi` 段。

最终配置示例（只监听本机回环，避免局域网未鉴权访问）：

```yaml
log:
  level: info
api:
  listen: "127.0.0.1:1984"
rtsp:
  listen: "127.0.0.1:8554"
webrtc:
  listen: "127.0.0.1:8555"
xiaomi:
  "<你的小米 userID>": "<登录后保存的 V1 token>"
streams:
  lock:
    - xiaomi://<userID>:cn@<门锁局域网IP>?did=<门锁DID>&model=loock.lock.t3pul
```

> go2rtc 的设备列表接口会过滤掉非 `.camera./.cateye./.feeder.` 型号，所以门锁不会出现在 WebUI 列表中；
> 上面的 `streams.lock` 需要**手动写**。只要猫眼处于实时监控/在线状态，这条源就能自动走 CS2 拿到实时流。
> 门锁休眠时连接会失败，等门锁摄像头被唤醒（实时监控模式或有人开门/按门铃）后会自动恢复。

启动：

```bash
nohup ./go2rtc -config go2rtc.yaml > go2rtc.log 2>&1 &
```

验证单帧（依赖 ffmpeg）：

```bash
curl -sS --max-time 20 'http://127.0.0.1:1984/api/frame.jpeg?src=lock' -o /tmp/lock.jpg
```

### 3. 配置 `home_bridge.py`

在 `config.json` 里加入：

```json
"camera_go2rtc": "http://127.0.0.1:1984/api/frame.jpeg?src=lock"
```

`home_bridge.py` 会按需启动：

```bash
/usr/bin/ffmpeg -hide_banner -loglevel error -rtsp_transport tcp -fflags nobuffer -flags low_delay \
  -i rtsp://127.0.0.1:8554/lock -vf fps=3,scale=640:-2 -q:v 4 \
  -f image2pipe -vcodec mjpeg -
```

- 局域网内首次出帧约 4 秒，之后桥接缓存里的帧返回只需几毫秒
- 空闲 20 秒（门锁提醒结束 / 离开米家页）自动结束 ffmpeg 与 RTSP 拉流
- 仅当最近 12 秒内抓到实时帧时 `cameraLive=true`

### 4. 开机自启（可选）

NAS 重启后 go2rtc 与 `home_bridge.py` 需要用 nohup、systemd 或 fnOS 计划任务重新拉起。可参考 [DEPLOY.md](DEPLOY.md) 中 `home_bridge.py` 的服务配置，为 `go2rtc -config /vol1/1000/docker/x08c-home/go2rtc.yaml` 增加同类服务。

## 已知限制

- 必须在米家 App 里把实时画面设为「任意时间可查看 / 实时监控」，事件录像模式下猫眼休眠，桥接会如实回退为「示意画面」
- 实时监控模式会增加猫眼锂电池耗电
- go2rtc 当前为手动配置锁的 stream；其自动设备列表不会显示门锁
- 只在内网由 NAS 访问门锁；不要把 go2rtc 的 1984 / 8554 端口暴露到公网
- 公开仓库不包含真实 token、DID、IP；`go2rtc.yaml` 含登录令牌，请勿提交
