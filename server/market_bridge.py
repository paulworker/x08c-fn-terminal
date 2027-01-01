# -*- coding: utf-8 -*-
"""X08C 飞牛市场桥接服务（运行在 NAS 上，默认端口 3014）

用 trim-cli（已保存登录会话）查询飞牛应用中心商店 / 分类 / 已安装应用 / 系统更新，
用 appcenter-cli（经 sudo -n）执行一键安装。只依赖 Python 标准库。

环境变量：
  X08C_MARKET_DIR  工作目录，默认 /vol1/1000/docker/x08c-market
  TRIM_CLI         trim-cli 路径，默认 $X08C_MARKET_DIR/bin/trim-cli
  APPCENTER_CLI    appcenter-cli 路径，默认 /usr/local/bin/appcenter-cli
  FNOS_HOST        飞牛 NAS 地址，默认 192.168.1.10
  FNOS_PORT        飞牛 Web 端口，默认 5666
  BRIDGE_PORT      本服务监听端口，默认 3014
  BIND_ADDR        本服务绑定地址，默认 0.0.0.0
  X08C_DISK_HELPER 只读 SMART 查询脚本，默认 /usr/local/bin/x08c-disk-health
"""
import json
import os
import re
import subprocess
import threading
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# 可通过环境变量覆盖，默认值以 fnOS 常见部署为准
BASE = os.environ.get("X08C_MARKET_DIR", "/vol1/1000/docker/x08c-market")
TRIM_CLI = os.environ.get("TRIM_CLI", os.path.join(BASE, "bin", "trim-cli"))
APPCENTER_CLI = os.environ.get("APPCENTER_CLI", "/usr/local/bin/appcenter-cli")
CACHE_FILE = os.path.join(BASE, "store_cache.json")
HOST = os.environ.get("FNOS_HOST", "192.168.1.10")      # 改成你的飞牛 NAS 地址
PORT = int(os.environ.get("FNOS_PORT", "5666"))
BRIDGE_PORT = int(os.environ.get("BRIDGE_PORT", "3014"))
BIND_ADDR = os.environ.get("BIND_ADDR", "0.0.0.0")
CURRENT_VERSION_FILE = os.environ.get("FNOS_VERSION_FILE", "/usr/trim/etc/version")
# 本机访问 fnOS 音乐流；Hi-Res 曲目转码用到
FNOS_LOCAL_URL = os.environ.get("FNOS_LOCAL_URL", "http://127.0.0.1:5666").rstrip("/")
FFMPEG = os.environ.get("FFMPEG", "/usr/bin/ffmpeg")

_lock = threading.Lock()
_store_cache = {"ts": 0, "items": []}
_base_cache = {"ts": 0, "data": None}
_install_tasks = {}  # app -> {"status": "running|done|failed", "output": "..."}
_disk_cache = {"ts": 0, "data": None}
DISK_HELPER = os.environ.get("X08C_DISK_HELPER", "/usr/local/bin/x08c-disk-health")
_gpu_lock = threading.Lock()
_gpu_prev = {"t": None, "rc6": None}


def trim_call(args, timeout=90):
    env = dict(os.environ)
    env["TRIM_CLI_SESSION_STORAGE"] = "file"
    cmd = [TRIM_CLI, "--host", HOST, "--port", str(PORT), "--scheme", "ws", "--allow-insecure-ws"] + args
    p = subprocess.run(cmd, cwd=BASE, env=env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout)
    out = p.stdout.decode("utf-8", "replace").strip()
    err = p.stderr.decode("utf-8", "replace").strip()
    if p.returncode != 0:
        raise RuntimeError((err or out or ("trim-cli rc=%d" % p.returncode))[:300])
    return json.loads(out)


def current_system_version():
    try:
        with open(CURRENT_VERSION_FILE, "r", encoding="utf-8") as f:
            return f.read().strip()
    except Exception:
        return ""


def system_status(check=False):
    try:
        if check:
            res = trim_call(["raw", "appcgi.updatemgr.v1.check"], timeout=60)
        else:
            res = trim_call(["raw", "appcgi.updatemgr.v1.status.get"], timeout=45)
        data = (res or {}).get("data") or {}
        su = data.get("systemUpdate") or {}
        pu = data.get("patchUpdate") or {}
        current = current_system_version()
        latest = str(su.get("version") or "")
        available = bool(su.get("available"))
        pending = int(pu.get("pendingCount") or 0)
        is_updating = bool(data.get("isUpdating"))
        has_update = bool(latest and current and latest != current and available) or pending > 0
        state_text = "正在更新" if is_updating else ("发现新版本" if has_update else "已是最新版本")
        return {
            "ok": True,
            "current": current,
            "latest": latest or current,
            "available": available,
            "hasUpdate": has_update,
            "isUpdating": is_updating,
            "pendingCount": pending,
            "hasPendingReboot": bool(pu.get("hasPendingReboot")),
            "important": bool(su.get("important")),
            "releaseNotes": su.get("releaseNotes") or "",
            "lastChecked": int(su.get("lastCheckedTime") or 0),
            "stateText": state_text,
        }
    except Exception as e:
        return {"ok": False, "error": str(e), "current": current_system_version(), "latest": "",
                "hasUpdate": False, "stateText": "检查失败"}


def _clean_text(s, limit=160):
    if not s:
        return ""
    s = re.sub(r"<br\s*/?>", " ", s, flags=re.I)
    s = re.sub(r"<[^>]+>", "", s)
    s = re.sub(r"\s+", " ", s).strip()
    return s[:limit]


def installed_apps(use_cache=False):
    res = trim_call(["app", "list"], timeout=60)
    apps = []
    for a in (res or {}).get("list", []):
        apps.append({
            "appName": a.get("appName", ""),
            "name": a.get("name", a.get("appName", "")),
            "version": a.get("version", ""),
            "status": a.get("status", ""),
            "icon": a.get("icon", ""),
            "source": a.get("source", ""),
            "tags": a.get("tags") or [],
            "isSystem": str(a.get("source", "")).startswith("trim") or str(a.get("appName", "")).startswith("trim."),
        })
    apps.sort(key=lambda x: (x["isSystem"], x["name"].lower()))
    return apps


def store_apps(force=False):
    global _store_cache
    with _lock:
        if not force and _store_cache["items"] and time.time() - _store_cache["ts"] < 600:
            return _store_cache["items"]
    res = trim_call(["app", "store", "list"], timeout=120)
    items = []
    for a in (res or {}).get("list", []):
        lup = a.get("lastUpgradeInfo") or {}
        items.append({
            "appName": a.get("appName", ""),
            "name": a.get("name", a.get("appName", "")),
            "version": a.get("version", ""),
            "icon": a.get("icon", ""),
            "source": a.get("source", ""),
            "sourceID": a.get("sourceID", ""),
            "tags": a.get("tags") or [],
            "download": a.get("download", 0),
            "publishAt": int(lup.get("publishAt") or 0),
            "changelog": _clean_text(lup.get("changeLog") or "", 160),
            "beta": bool(a.get("beta")),
        })
    with _lock:
        _store_cache = {"ts": time.time(), "items": items}
        try:
            tmp = CACHE_FILE + ".tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(_store_cache, f, ensure_ascii=False)
            os.replace(tmp, CACHE_FILE)
        except Exception:
            pass
    return items


def base_data(force=False):
    """官方应用中心分类/来源（trim-cli app base-data）。"""
    global _base_cache
    if not force and _base_cache["data"] and time.time() - _base_cache["ts"] < 3600:
        return _base_cache["data"]
    res = trim_call(["app", "base-data"], timeout=60) or {}
    cats = []
    for c in res.get("sidebars") or []:
        cats.append({"key": c.get("key", ""), "value": c.get("value", c.get("key", "")), "icon": c.get("icon", "")})
    sources = []
    for c in res.get("sources") or []:
        sources.append({"key": c.get("key", ""), "value": c.get("value", c.get("key", ""))})
    data = {"categories": cats, "sources": sources}
    _base_cache = {"ts": time.time(), "data": data}
    return data


def overview():
    sysinfo = system_status(False)
    try:
        inst = installed_apps()
    except Exception:
        inst = []
    try:
        store = store_apps(False)
    except Exception:
        store = []
    inst_names = {a["appName"] for a in inst}
    newest = sorted([s for s in store if s["publishAt"] > 0 and s["appName"] not in inst_names], key=lambda x: -x["publishAt"])[:5]
    return {
        "ok": True,
        "system": sysinfo,
        "installedCount": len(inst),
        "storeCount": len(store),
        "installableCount": len([s for s in store if s["appName"] not in inst_names]),
        "categoryCount": len(base_data().get("categories") or []),
        "latestApps": newest,
    }


def start_install(app_name):
    if not re.match(r"^[A-Za-z0-9._-]{2,64}$", app_name or ""):
        raise ValueError("非法应用名")

    def work():
        try:
            cmd = ["sudo", "-n", APPCENTER_CLI, "install", app_name]
            p = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=900)
            out = p.stdout.decode("utf-8", "replace")
            _install_tasks[app_name] = {"status": "done" if p.returncode == 0 else "failed",
                                        "output": _clean_text(out, 400), "rc": p.returncode}
        except Exception as e:
            _install_tasks[app_name] = {"status": "failed", "output": str(e)[:400]}

    _install_tasks[app_name] = {"status": "running", "output": "正在下载并安装…", "started": time.time()}
    threading.Thread(target=work, daemon=True).start()


def proxy_transcode_flac(handler, guid, auth):
    """把 FNOS 音乐流用 ffmpeg 实时转成 16bit/48k FLAC 并流式回传，供 X08C 播放 352.8kHz 等 Hi-Res 曲目。"""
    if not auth:
        handler._send({"ok": False, "error": "missing authorization"}, 401)
        return
    src = FNOS_LOCAL_URL + "/music/api/v1/track/stream?guid=" + urllib.parse.quote(guid)
    cmd = [FFMPEG, "-hide_banner", "-loglevel", "error",
           "-headers", "Authorization: " + auth + "\r\n",
           "-i", src, "-vn", "-map_metadata", "-1",
           "-c:a", "flac", "-sample_fmt", "s16", "-ar", "48000", "-ac", "2",
           "-compression_level", "1", "-f", "flac", "pipe:1"]
    try:
        proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    except Exception as e:
        handler._send({"ok": False, "error": "ffmpeg start failed: " + str(e)[:100]}, 500)
        return
    try:
        handler.send_response(200)
        handler.send_header("Content-Type", "audio/flac")
        handler.send_header("Cache-Control", "no-store")
        handler.send_header("Connection", "close")
        handler.end_headers()
        while True:
            chunk = proc.stdout.read(65536)
            if not chunk:
                break
            try:
                handler.wfile.write(chunk)
                handler.wfile.flush()
            except Exception:
                break
    except Exception:
        pass
    finally:
        try:
            proc.stdout.close()
        except Exception:
            pass
        try:
            proc.kill()
        except Exception:
            pass


def _read_int_file(path):
    with open(path, "r") as f:
        return int(f.read().strip())


def _gpu_package_temp():
    """Intel iGPU 与 CPU 同封装，无独立 hwmon；优先读取 x86_pkg_temp / coretemp 封装传感器。"""
    import glob
    for z in sorted(glob.glob("/sys/class/thermal/thermal_zone*")):
        try:
            t = open(os.path.join(z, "type")).read().strip().lower()
            if "x86_pkg_temp" in t or t == "pkg_temp":
                v = _read_int_file(os.path.join(z, "temp")) / 1000.0
                return round(v, 1), "x86_pkg_temp"
        except Exception:
            pass
    for h in sorted(glob.glob("/sys/class/hwmon/hwmon*")):
        try:
            if open(os.path.join(h, "name")).read().strip() == "coretemp":
                v = _read_int_file(os.path.join(h, "temp1_input")) / 1000.0
                return round(v, 1), "coretemp"
        except Exception:
            pass
    return None, None


def gpu_status():
    """i915 集成显卡使用率（RC6 空闲驻留时间差估算）+ GPU 温度（SoC 封装传感器）。"""
    rc6_path = "/sys/class/drm/card0/power/rc6_residency_ms"
    try:
        t0 = time.monotonic() * 1000.0
        rc6 = _read_int_file(rc6_path)
    except Exception as e:
        return {"ok": False, "error": "rc6: %s" % str(e)[:100], "usage": None, "temp": None}
    busy = None
    with _gpu_lock:
        pt, pr = _gpu_prev["t"], _gpu_prev["rc6"]
        need_sample = (pt is None or pr is None or (t0 - pt) < 250)
    if need_sample:
        time.sleep(0.35)
        t1 = time.monotonic() * 1000.0
        try:
            rc1 = _read_int_file(rc6_path)
            dt, drc = t1 - t0, rc1 - rc6
            if dt > 50 and drc >= 0:
                busy = 100.0 * (1.0 - float(drc) / dt)
            with _gpu_lock:
                _gpu_prev["t"], _gpu_prev["rc6"] = t1, rc1
        except Exception:
            pass
    else:
        dt, drc = t0 - pt, rc6 - pr
        if dt > 50 and drc >= 0:
            busy = 100.0 * (1.0 - float(drc) / dt)
        with _gpu_lock:
            _gpu_prev["t"], _gpu_prev["rc6"] = t0, rc6
    if busy is not None:
        busy = round(max(0.0, min(100.0, busy)), 1)
    temp, tsrc = _gpu_package_temp()
    return {"ok": True, "usage": busy, "temp": temp, "tempSource": tsrc, "tempShared": True,
            "usageSource": "i915-rc6"}


def _fmt_disk_size(n):
    if isinstance(n, str):
        m = re.match(r"^([0-9.]+)\s*([TGMK]?)i?B?$", n.strip())
        if m:
            try: n = float(m.group(1)) * {"T": 1e12, "G": 1e9, "M": 1e6, "K": 1e3, "": 1}.get(m.group(2), 1)
            except Exception: return "--"
        else:
            return n.strip() or "--"
    try:
        n = float(n)
    except Exception:
        return "--"
    tb = n / 1e12
    if tb >= 1:
        return ("%.0f TB" % tb) if abs(tb - round(tb)) < 0.08 else ("%.1f TB" % tb)
    gb = n / 1e9
    if gb >= 10:
        return ("%.0f GB" % gb) if abs(gb - round(gb)) < 0.05 else ("%.1f GB" % gb)
    return "%.1f GB" % gb


def _smart_health(d):
    """Return (health, text, issues) from smartctl JSON."""
    msgs = " ".join(str(m.get("string", "")) for m in (d.get("smartctl", {}).get("messages") or []))
    if "STANDBY" in msgs.upper() or d.get("power_mode") == "STANDBY":
        return "unknown", "待机", []
    ss = d.get("smart_status") or {}
    passed = ss.get("passed")
    attrs = {}
    for a in ((d.get("ata_smart_attributes") or {}).get("table") or []):
        try:
            attrs[int(a.get("id"))] = a
        except Exception:
            pass
    def raw(aid):
        try:
            return int((attrs[aid].get("raw") or {}).get("value") or 0)
        except Exception:
            return 0
    issues = []
    if raw(5) > 0: issues.append("重映射扇区 %d" % raw(5))
    if raw(187) > 0: issues.append("不可校正错误 %d" % raw(187))
    if raw(197) > 0: issues.append("待映射扇区 %d" % raw(197))
    if raw(198) > 0: issues.append("离线不可校正 %d" % raw(198))
    wear = None
    for wid in (177, 231, 233):
        if wid in attrs:
            try:
                wear = int(attrs[wid].get("value"))
                break
            except Exception:
                pass
    if passed is True:
        if issues:
            return "warn", "注意", issues
        return "good", "良好", issues
    if passed is False:
        return "bad", "异常", issues
    return "unknown", "未知", issues


def disk_health(force=False):
    now = time.time()
    if not force and _disk_cache["data"] is not None and now - _disk_cache["ts"] < 60:
        return _disk_cache["data"]
    with _lock:
        if not force and _disk_cache["data"] is not None and now - _disk_cache["ts"] < 60:
            return _disk_cache["data"]
        try:
            out = subprocess.check_output(
                ["lsblk", "-J", "-d", "-o", "NAME,MODEL,SERIAL,SIZE,ROTA,TRAN"],
                timeout=8).decode("utf-8", "replace")
            devices = json.loads(out).get("blockdevices") or []
        except Exception as e:
            return {"ok": False, "error": "lsblk: %s" % str(e)[:120], "disks": []}
        disks = []
        for dev in devices:
            name = str(dev.get("name") or "")
            if not re.match(r"^sd[a-z]$", name):
                continue
            full = "/dev/" + name
            item = {
                "name": name,
                "model": (str(dev.get("model") or "").strip()),
                "size": dev.get("size") or 0,
                "sizeText": _fmt_disk_size(dev.get("size") or 0),
                "type": "HDD" if str(dev.get("rota")) in ("1", "true", "True") else "SSD",
                "temp": None,
                "health": "unknown",
                "healthText": "未知",
                "issues": [],
            }
            try:
                p = subprocess.run(["sudo", "-n", DISK_HELPER, full], stdout=subprocess.PIPE,
                                   stderr=subprocess.PIPE, timeout=12)
                rawtxt = p.stdout.decode("utf-8", "replace").strip()
                d = json.loads(rawtxt) if rawtxt.startswith("{") else {}
                t = (d.get("temperature") or {}).get("current")
                if t is None:
                    attrs = ((d.get("ata_smart_attributes") or {}).get("table") or [])
                    for a in attrs:
                        if a.get("id") == 194:
                            try: t = int((a.get("raw") or {}).get("value") or 0) & 0xFF
                            except Exception: t = None
                            break
                if t is not None:
                    item["temp"] = int(t)
                h, ht, issues = _smart_health(d)
                item["health"], item["healthText"], item["issues"] = h, ht, issues
                if d.get("model_name"):
                    item["model"] = str(d.get("model_name"))
                if d.get("smartctl", {}).get("messages") and h == "unknown":
                    item["note"] = str(d["smartctl"]["messages"][0].get("string", ""))[:100]
            except Exception as e:
                item["note"] = str(e)[:100]
            disks.append(item)
        data = {"ok": True, "ts": int(now * 1000), "disks": disks}
        _disk_cache["ts"] = now
        _disk_cache["data"] = data
        return data


class Handler(BaseHTTPRequestHandler):
    server_version = "X08CMarketBridge/1.0"

    def log_message(self, fmt, *args):
        pass

    def _send(self, obj, code=200):
        data = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        try:
            self.wfile.write(data)
        except Exception:
            pass

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(u.query)
        try:
            if u.path == "/api/audio/transcode-stream":
                guid = q.get("guid", [""])[0]
                if not re.match(r"^[0-9A-Za-z_-]{8,64}$", guid or ""):
                    self._send({"ok": False, "error": "bad guid"}, 400)
                    return
                proxy_transcode_flac(self, guid, self.headers.get("Authorization", ""))
                return
            if u.path == "/api/health":
                self._send({"ok": True, "time": int(time.time() * 1000)})
            elif u.path == "/api/overview":
                self._send(overview())
            elif u.path == "/api/system":
                self._send(system_status(False))
            elif u.path == "/api/disks":
                self._send(disk_health(q.get("refresh", ["0"])[0] == "1"))
            elif u.path == "/api/gpu":
                self._send(gpu_status())
            elif u.path == "/api/installed":
                self._send({"ok": True, "apps": installed_apps()})
            elif u.path == "/api/market/meta":
                meta = base_data(False)
                items = store_apps(False)
                try:
                    inst_count = len(installed_apps())
                except Exception:
                    inst_count = 0
                cats = []
                for c in meta["categories"]:
                    d = dict(c)
                    d["count"] = sum(1 for s in items if c["key"] in (s.get("tags") or []))
                    cats.append(d)
                srcs = []
                for src in meta["sources"]:
                    d = dict(src)
                    d["count"] = sum(1 for s in items if s.get("source") == src["key"])
                    srcs.append(d)
                self._send({"ok": True, "total": len(items), "installedCount": inst_count, "categories": cats, "sources": srcs})
            elif u.path == "/api/store":
                force = q.get("refresh", ["0"])[0] == "1"
                items = store_apps(force)
                try:
                    inst = installed_apps()
                    inst_map = {a["appName"]: a for a in inst}
                except Exception:
                    inst_map = {}
                out = []
                for s in items:
                    d = dict(s)
                    d["installed"] = s["appName"] in inst_map
                    out.append(d)
                out.sort(key=lambda x: (-(x["publishAt"] or 0), x["name"].lower()))
                if q.get("hide_installed", ["0"])[0] == "1":
                    out = [x for x in out if not x["installed"]]
                tag = q.get("tag", [""])[0]
                if tag:
                    out = [x for x in out if tag in (x.get("tags") or [])]
                src = q.get("source", [""])[0]
                if src:
                    out = [x for x in out if x.get("source") == src]
                kw = q.get("q", [""])[0].strip().lower()
                if kw:
                    out = [x for x in out if kw in x["name"].lower() or kw in x["appName"].lower()]
                limit = 80
                try:
                    limit = max(10, min(200, int(q.get("limit", ["60"])[0])))
                except Exception:
                    pass
                self._send({"ok": True, "total": len(out), "apps": out[:limit]})
            elif u.path == "/api/install/status":
                app = q.get("app", [""])[0]
                self._send({"ok": True, "app": app, "task": _install_tasks.get(app)})
            else:
                self._send({"ok": False, "error": "not found"}, 404)
        except Exception as e:
            self._send({"ok": False, "error": str(e)[:300]}, 500)

    def do_POST(self):
        u = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(u.query)
        # 读完 body，避免连接残留
        try:
            n = int(self.headers.get("Content-Length", "0") or 0)
            if n > 0:
                self.rfile.read(min(n, 65536))
        except Exception:
            pass
        try:
            if u.path == "/api/system/check":
                self._send(system_status(True))
            elif u.path == "/api/install":
                app = q.get("app", [""])[0]
                start_install(app)
                self._send({"ok": True, "app": app, "task": _install_tasks.get(app)})
            elif u.path == "/api/store/refresh":
                store_apps(True)
                self._send({"ok": True})
            else:
                self._send({"ok": False, "error": "not found"}, 404)
        except Exception as e:
            self._send({"ok": False, "error": str(e)[:300]}, 500)


if __name__ == "__main__":
    try:
        with open(CACHE_FILE, "r", encoding="utf-8") as f:
            c = json.load(f)
            if isinstance(c, dict) and c.get("items"):
                _store_cache = c
    except Exception:
        pass
    print("x08c market bridge on :%d" % BRIDGE_PORT, flush=True)
    srv = ThreadingHTTPServer((BIND_ADDR, BRIDGE_PORT), Handler)
    srv.daemon_threads = True
    srv.serve_forever()
