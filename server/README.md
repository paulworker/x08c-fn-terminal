# 飞牛市场桥接服务

`market_bridge.py` 是运行在 NAS 上的单文件 Python 服务（默认端口 3014），把飞牛应用中心、系统更新和 `appcenter-cli` 安装能力包装成 HTTP JSON 接口，供 X08C 飞牛终端调用。

## 快速启动

```bash
mkdir -p /vol1/1000/docker/x08c-market/bin
cp market_bridge.py /vol1/1000/docker/x08c-market/
cd /vol1/1000/docker/x08c-market

export X08C_MARKET_DIR=/vol1/1000/docker/x08c-market
export TRIM_CLI=/vol1/1000/docker/x08c-market/bin/trim-cli
export FNOS_HOST=192.168.1.10
export BRIDGE_PORT=3014

nohup python3 market_bridge.py >> bridge.log 2>&1 &
```

完整部署步骤（trim-cli 会话登录、sudoers 配置、systemd 服务、安全提醒）见 [`../docs/DEPLOY.md`](../docs/DEPLOY.md)。

## 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `X08C_MARKET_DIR` | `/vol1/1000/docker/x08c-market` | 工作目录 |
| `TRIM_CLI` | `$X08C_MARKET_DIR/bin/trim-cli` | trim-cli 路径 |
| `APPCENTER_CLI` | `/usr/local/bin/appcenter-cli` | appcenter-cli 路径 |
| `FNOS_HOST` | `192.168.1.10` | 飞牛 NAS 地址 |
| `FNOS_PORT` | `5666` | fnOS Web 端口 |
| `BRIDGE_PORT` | `3014` | 本服务监听端口 |
| `BIND_ADDR` | `0.0.0.0` | 绑定地址 |
| `FNOS_VERSION_FILE` | `/usr/trim/etc/version` | 版本文件 |

## 接口

- `GET /api/health`
- `GET /api/overview`
- `GET /api/system` / `POST /api/system/check`
- `GET /api/installed`
- `GET /api/market/meta`
- `GET /api/store?limit=60&tag=&source=&q=&refresh=1&all=1&hide_installed=1`
- `POST /api/install?app=NAME` / `GET /api/install/status?app=NAME`
- `POST /api/store/refresh`

更详细的字段说明见 [`../docs/ARCHITECTURE.md`](../docs/ARCHITECTURE.md)。

## 安全须知

- 不包含任何鉴权，仅用于家庭局域网，不要暴露到公网。
- trim-cli 会话文件、`store_cache.json`、`bridge.log` 已在 `.gitignore` 中忽略，切勿提交。
