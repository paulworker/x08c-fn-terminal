#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
X08C 米家 / Home Assistant 家居桥接服务（仅标准库）

默认演示模式：无需 Home Assistant 即可预览 X08C 的米家页面与首页门锁联动；
配置 config.json 中的 ha_url / ha_token / entities 后切换为 Home Assistant 模式。

接口：
  GET  /api/home/state       家居状态（锁、场景、设备、动态、是否演示/已连接）
  GET  /api/home/camera.jpg  门锁摄像头画面（演示图为示意画面；HA 模式可代理 camera）
  POST /api/home/command     设备/场景控制 {"device":"lamp","action":"set","on":true,"brightness":60}
  POST /api/home/lock/ack    关闭首页门锁提醒（同 command lock ack）
  GET  /api/health
"""
import json
import os
import shutil
import subprocess
import sys
import threading
import select
import time
import urllib.request
import urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get("HOME_BRIDGE_PORT", "3015"))
BASE = os.path.dirname(os.path.abspath(__file__))
STATE_FILE = os.path.join(BASE, "state.json")
CONFIG_FILE = os.path.join(BASE, "config.json")
CAMERA_FILE = os.path.join(BASE, "camera_demo.jpg")
STATE_LOCK = threading.Lock()
ALERT_SECONDS = 30


def now_ms():
    return int(time.time() * 1000)


def hm(ts_ms):
    return time.strftime("%H:%M", time.localtime(ts_ms / 1000.0))


def default_state():
    now = now_ms()
    return {
        "demo": True,
        "connected": False,
        "ts": now,
        "lock": {
            "locked": True,
            "battery": 86,
            "doorClosed": True,
            "autoLock": True,
            "alert": False,
            "alertAt": 0,
            "lastEventAt": now - 6 * 60 * 1000,
            "lastEventText": "有人从门外开门，门锁已自动上锁",
            "cameraTs": now,
        },
        "scenes": [
            {"id": "home", "name": "回家"},
            {"id": "away", "name": "离家"},
            {"id": "sleep", "name": "晚安"},
            {"id": "movie", "name": "观影"},
        ],
        "devices": {
            "lamp": {"on": True, "brightness": 60, "tempK": 3000, "mode": "sleep"},
            "bath": {"heat": True, "vent": False, "wind": False, "light": False,
                     "temp": 24.0, "humidity": 62, "setTemp": 28},
            "robot": {"state": "cleaning", "battery": 76, "remainMin": 32,
                      "areaDone": 18, "areaTotal": 30},
            "extras": [
                {"id": "ceiling", "name": "客厅吸顶灯", "room": "客厅", "type": "light",
                 "on": True, "brightness": 80, "sub": "已开启 · 亮度 80%"},
                {"id": "socket", "name": "智能插座", "room": "客厅", "type": "switch",
                 "on": False, "sub": "已关闭"},
                {"id": "curtain", "name": "卧室窗帘", "room": "卧室", "type": "cover",
                 "on": False, "position": 0, "sub": "已关闭"},
            ],
        },
        "events": [
            {"ts": now - 20 * 60 * 1000, "text": "床头台灯已开启"},
            {"ts": now - 45 * 60 * 1000, "text": "扫地机器人开始清扫"},
            {"ts": now - 150 * 60 * 1000, "text": "入户门锁已上锁"},
        ],
        "activeScene": "",
    }


def add_event(st, text, ts=None):
    evs = st.setdefault("events", [])
    evs.insert(0, {"ts": ts or now_ms(), "text": text})
    del evs[8:]


def load_config():
    try:
        with open(CONFIG_FILE, "r", encoding="utf-8") as f:
            c = json.load(f)
            return c if isinstance(c, dict) else {}
    except Exception:
        return {}


def ha_ready(cfg):
    return bool(cfg.get("enabled") and cfg.get("ha_url") and cfg.get("ha_token"))


def load_state():
    st = None
    try:
        with open(STATE_FILE, "r", encoding="utf-8") as f:
            st = json.load(f)
    except Exception:
        st = None
    dft = default_state()
    if not isinstance(st, dict):
        return dft
    # 补齐缺失字段，避免旧状态文件升级后 KeyError
    for k, v in dft.items():
        if k not in st:
            st[k] = v
    if not isinstance(st.get("lock"), dict):
        st["lock"] = dft["lock"]
    for k, v in dft["lock"].items():
        st["lock"].setdefault(k, v)
    if not isinstance(st.get("devices"), dict):
        st["devices"] = dft["devices"]
    for k, v in dft["devices"].items():
        st["devices"].setdefault(k, v)
    if not isinstance(st.get("events"), list):
        st["events"] = dft["events"]
    return st


def save_state(st):
    st["ts"] = now_ms()
    tmp = STATE_FILE + ".tmp"
    try:
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(st, f, ensure_ascii=False, indent=1)
        os.replace(tmp, STATE_FILE)
    except Exception as e:
        print("save state failed:", e, flush=True)


def _ha_req(cfg, method, path, body=None, raw=False, timeout=4):
    url = cfg["ha_url"].rstrip("/") + path
    data = None
    headers = {"Authorization": "Bearer " + cfg["ha_token"], "Content-Type": "application/json"}
    if body is not None:
        data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        b = r.read()
        if raw:
            return r.status, b
        return r.status, (json.loads(b.decode("utf-8")) if b.strip() else {})


HA_LOCK_STATE = {"_state": None}
CAMERA_LIVE = {"ok_until": 0}
LIVE_PUMP = {"proc": None, "thread": None, "jpeg": None, "jpeg_at": 0, "last_req": 0, "lock": threading.Lock()}
LIVE_RTSP = "rtsp://127.0.0.1:8554/lock"


def _live_pump_loop():
    """按需启动 ffmpeg：把 go2rtc 的门锁实时 H.265 流解码成 ~3fps JPEG，空闲 20 秒自动停止。"""
    proc = None
    try:
        cmd = ["/usr/bin/ffmpeg", "-hide_banner", "-loglevel", "error", "-rtsp_transport", "tcp",
               "-fflags", "nobuffer", "-flags", "low_delay", "-i", LIVE_RTSP,
               "-vf", "fps=3,scale=640:-2", "-q:v", "4", "-f", "image2pipe", "-vcodec", "mjpeg", "-"]
        proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, bufsize=0)
        LIVE_PUMP["proc"] = proc
        buf = bytearray()
        fd = proc.stdout.fileno()
        while True:
            if now_ms() - LIVE_PUMP["last_req"] > 20000:
                break
            r, _, _ = select.select([fd], [], [], 1.0)
            if not r:
                if proc.poll() is not None:
                    break
                continue
            try:
                chunk = os.read(fd, 65536)
            except Exception:
                break
            if not chunk:
                break
            buf.extend(chunk)
            while True:
                a = buf.find(b"\xff\xd8")
                if a < 0:
                    if len(buf) > 2:
                        del buf[:-1]
                    break
                b = buf.find(b"\xff\xd9", a + 2)
                if b < 0:
                    if a > 0:
                        del buf[:a]
                    break
                jpg = bytes(buf[a:b + 2])
                del buf[:b + 2]
                if len(jpg) > 1000:
                    LIVE_PUMP["jpeg"] = jpg
                    LIVE_PUMP["jpeg_at"] = now_ms()
    except Exception:
        pass
    finally:
        try:
            if proc is not None:
                proc.terminate()
                try:
                    proc.wait(timeout=3)
                except Exception:
                    proc.kill()
        except Exception:
            pass
        LIVE_PUMP["proc"] = None
        LIVE_PUMP["jpeg"] = None


def ensure_live_pump():
    LIVE_PUMP["last_req"] = now_ms()
    with LIVE_PUMP["lock"]:
        th = LIVE_PUMP["thread"]
        proc = LIVE_PUMP["proc"]
        if proc is not None and proc.poll() is None:
            return
        if th is None or not th.is_alive():
            th = threading.Thread(target=_live_pump_loop, name="lock-live-pump", daemon=True)
            LIVE_PUMP["thread"] = th
            th.start()


def ha_pull(cfg, st):
    """尽量从 Home Assistant 读取映射实体；仅覆盖已配置的实体，未配置部分保留演示值。"""
    status, states = _ha_req(cfg, "GET", "/api/states")
    if status != 200 or not isinstance(states, list):
        raise Exception("HA states HTTP %s" % status)
    by = {}
    for s in states:
        if isinstance(s, dict) and s.get("entity_id"):
            by[s["entity_id"]] = s
    ent = cfg.get("entities") or {}
    st["connected"] = True
    # connected=真实 HA 模式；cameraLive 表示是否有真实摄像头画面（本门锁在 HA 中无 camera 实体）。
    live_cam = bool(ent.get("lock_camera")) or (bool(cfg.get("camera_go2rtc")) and now_ms() < CAMERA_LIVE.get("ok_until", 0))
    st["cameraLive"] = live_cam
    st["demo"] = False
    first = not HA_LOCK_STATE.get("init")
    if first:
        # 首次切入真实模式：清掉演示用动态与其他设备，避免残留演示内容
        st["events"] = []
        st["activeScene"] = ""
        st["devices"]["extras"] = []
        st["devices"]["lamp"]["mode"] = ""
        HA_LOCK_STATE["init"] = True
    # 门锁：小米智能门锁在 HA 中是门状态传感器（中文枚举），没有 lock.* 实体
    lk = st["lock"]
    lock_state = ent.get("lock_state")
    lock_ent = ent.get("lock")
    if lock_state and lock_state in by:
        raw_state = str(by[lock_state].get("state", ""))
        prev = HA_LOCK_STATE.get("_door")
        unlocked = ("开锁" in raw_state) and ("已上锁" not in raw_state)
        door_open = ("未关" in raw_state) or ("虚掩" in raw_state)
        lk["locked"] = not unlocked
        lk["doorClosed"] = not door_open
        if first or prev is None:
            t = now_ms()
            lk["lastEventAt"] = t
            lk["lastEventText"] = "门锁状态正常" if not unlocked else "门锁已开锁"
            HA_LOCK_STATE["_door"] = raw_state
        elif prev != raw_state:
            t = now_ms()
            was_unlocked = ("开锁" in str(prev)) and ("已上锁" not in str(prev))
            was_open = ("未关" in str(prev)) or ("虚掩" in str(prev))
            if unlocked and not was_unlocked:
                lk["alert"] = True
                lk["alertAt"] = t
                lk["lastEventAt"] = t
                lk["lastEventText"] = "门锁已开锁 · 有人从门外开门"
                lk["cameraTs"] = t
                add_event(st, "入户门锁已开锁 · 有人开门", t)
            elif was_unlocked and not unlocked and "已上锁" in raw_state:
                lk["lastEventAt"] = t
                lk["lastEventText"] = "入户门锁已上锁"
                add_event(st, "入户门锁已上锁", t)
            if door_open and not was_open and not unlocked:
                lk["lastEventAt"] = t
                lk["lastEventText"] = "门未关，请检查房门"
                add_event(st, "门未关，请检查房门", t)
            elif was_open and not door_open and not unlocked:
                lk["lastEventAt"] = t
                lk["lastEventText"] = "房门已关闭"
            HA_LOCK_STATE["_door"] = raw_state
        bat_ent = ent.get("lock_battery")
        if bat_ent and bat_ent in by:
            try:
                lk["battery"] = int(float(by[bat_ent].get("state")))
            except Exception:
                pass
        lk["autoLock"] = True
    elif lock_ent and lock_ent in by:
        ls = by[lock_ent]
        raw_state = str(ls.get("state", "")).lower()
        attrs = ls.get("attributes") or {}
        prev = HA_LOCK_STATE.get("_state")
        unlocked = raw_state in ("unlocked", "open", "opening", "unlocking")
        lk["locked"] = not unlocked
        if "battery_level" in attrs:
            try:
                lk["battery"] = int(float(attrs["battery_level"]))
            except Exception:
                pass
        if prev is not None and prev != raw_state and unlocked:
            t = now_ms()
            lk["alert"] = True
            lk["alertAt"] = t
            lk["lastEventAt"] = t
            lk["lastEventText"] = "有人从门外开门"
            lk["cameraTs"] = t
            add_event(st, "入户门锁已打开 · 玄关有人开门", t)
        HA_LOCK_STATE["_state"] = raw_state
    # 台灯
    lamp_ent = ent.get("lamp")
    if lamp_ent and lamp_ent in by:
        ls = by[lamp_ent]
        attrs = ls.get("attributes") or {}
        lamp = st["devices"]["lamp"]
        lamp["on"] = str(ls.get("state", "")).lower() == "on"
        if "brightness" in attrs and attrs.get("brightness") is not None:
            try:
                lamp["brightness"] = max(1, min(100, round(float(attrs["brightness"]) * 100 / 255.0)))
            except Exception:
                pass
        if "color_temp_kelvin" in attrs and attrs.get("color_temp_kelvin") is not None:
            try:
                lamp["tempK"] = int(attrs["color_temp_kelvin"])
            except Exception:
                pass
    # 浴霸各功能（switch / light）与温度
    bath = st["devices"]["bath"]
    for key, ekey in (("heat", "bath_heat"), ("vent", "bath_vent"), ("wind", "bath_wind"), ("light", "bath_light")):
        eid = ent.get(ekey)
        if eid and eid in by:
            bath[key] = str(by[eid].get("state", "")).lower() == "on"
    bath_clim = ent.get("bath_climate")
    if bath_clim and bath_clim in by:
        ca = by[bath_clim].get("attributes") or {}
        if ca.get("current_temperature") is not None:
            try:
                bath["temp"] = round(float(ca["current_temperature"]), 1)
            except Exception:
                pass
        if ca.get("temperature") is not None:
            try:
                bath["setTemp"] = int(float(ca["temperature"]))
            except Exception:
                pass
    hum_ent = ent.get("bath_humidity")
    if hum_ent and hum_ent in by:
        try:
            bath["humidity"] = int(float(by[hum_ent].get("state")))
        except Exception:
            pass
    # 扫地机（状态 + 电量 + 充电状态）
    rob_ent = ent.get("robot")
    if rob_ent and rob_ent in by:
        rs = by[rob_ent]
        ra = str(rs.get("state", "")).lower()
        attrs = rs.get("attributes") or {}
        rb = st["devices"]["robot"]
        if "battery_level" in attrs:
            try:
                rb["battery"] = int(float(attrs["battery_level"]))
            except Exception:
                pass
        bat_ent = ent.get("robot_battery")
        if bat_ent and bat_ent in by:
            try:
                rb["battery"] = int(float(by[bat_ent].get("state")))
            except Exception:
                pass
        charging = False
        ch_ent = ent.get("robot_charging")
        if ch_ent and ch_ent in by:
            charging = str(by[ch_ent].get("state", "")).lower().startswith("charging")
        if ra in ("cleaning", "on"):
            rb["state"] = "cleaning"
        elif ra == "returning":
            rb["state"] = "charging"
        elif ra in ("docked", "charging"):
            rb["state"] = "charging" if (ra == "charging" or charging) else "charge_done"
        elif ra == "paused":
            rb["state"] = "paused"
        elif ra == "idle":
            rb["state"] = "charging" if charging else "charge_done"
        rb["areaDone"] = 0
        rb["remainMin"] = 0
    # 其他设备（只保留 config 中配置了实体映射的 extras）
    emap = ent.get("extras") or {}
    if isinstance(emap, dict):
        extras = []
        for ex in st["devices"].get("extras", []):
            eid = emap.get(ex.get("id"))
            if not eid or eid not in by:
                continue
            on = str(by[eid].get("state", "")).lower() in ("on", "open", "opening")
            ex["on"] = on
            if ex.get("type") == "light":
                ex["sub"] = ("已开启 · 亮度 %d%%" % ex.get("brightness", 80)) if on else "已关闭"
            elif ex.get("type") == "cover":
                ex["position"] = 100 if on else 0
                ex["sub"] = "已打开" if on else "已关闭"
            else:
                ex["sub"] = "已开启" if on else "已关闭"
            extras.append(ex)
        st["devices"]["extras"] = extras
    # 提醒超时自动收起
    if lk.get("alert") and lk.get("alertAt") and now_ms() - lk["alertAt"] > ALERT_SECONDS * 1000:
        lk["alert"] = False
    # 门锁打开提醒期间预热门锁实时流；提醒关闭且 20 秒无访问后 ffmpeg 会自动停止
    if cfg.get("camera_go2rtc") and (lk.get("alert") or now_ms() < CAMERA_LIVE.get("ok_until", 0)):
        try:
            ensure_live_pump()
        except Exception:
            pass
    return st


def expire_demo(st):
    lk = st["lock"]
    t = now_ms()
    if lk.get("alert") and lk.get("alertAt") and t - lk["alertAt"] > ALERT_SECONDS * 1000:
        lk["alert"] = False
    # 演示：门打开数秒后自动落锁
    if not lk.get("locked", True) and lk.get("alertAt") and t - lk["alertAt"] > 5000:
        lk["locked"] = True
        lk["doorClosed"] = True
        lk["lastEventAt"] = lk["alertAt"]
        lk["lastEventText"] = "有人从门外开门，门锁已自动上锁"
    return st


def get_state():
    cfg = load_config()
    with STATE_LOCK:
        st = load_state()
        if ha_ready(cfg):
            try:
                ha_pull(cfg, st)
                save_state(st)
            except Exception as e:
                st["connected"] = False
                st["demo"] = False
                st["error"] = "Home Assistant 连接失败：%s" % str(e)[:120]
        else:
            st["connected"] = False
            st["demo"] = True
            st.pop("error", None)
            expire_demo(st)
        st["ok"] = True
        return st


def demo_command(st, cmd):
    dev = str(cmd.get("device", ""))
    act = str(cmd.get("action", ""))
    devs = st["devices"]
    if dev == "lock":
        lk = st["lock"]
        if act == "ack":
            lk["alert"] = False
            return {"ok": True}
        if act == "unlock":
            if not cmd.get("confirm"):
                return {"ok": False, "error": "远程开锁需要长按确认"}
            t = now_ms()
            lk["locked"] = False
            lk["doorClosed"] = False
            lk["alert"] = True
            lk["alertAt"] = t
            lk["lastEventAt"] = t
            lk["lastEventText"] = "有人从门外开门"
            lk["cameraTs"] = t
            add_event(st, "入户门锁已打开 · 玄关有人开门", t)
            return {"ok": True}
        if act == "lock":
            lk["locked"] = True
            lk["doorClosed"] = True
            lk["alert"] = False
            add_event(st, "入户门锁已上锁")
            return {"ok": True}
    elif dev == "lamp":
        lp = devs["lamp"]
        if act == "toggle":
            lp["on"] = not lp["on"]
            add_event(st, "床头台灯" + ("已开启" if lp["on"] else "已关闭"))
        elif act == "set":
            if "on" in cmd:
                was = lp["on"]
                lp["on"] = bool(cmd["on"])
                if was != lp["on"]:
                    add_event(st, "床头台灯" + ("已开启" if lp["on"] else "已关闭"))
            if "brightness" in cmd:
                try:
                    lp["brightness"] = max(1, min(100, int(cmd["brightness"])))
                except Exception:
                    pass
            if "tempK" in cmd:
                try:
                    lp["tempK"] = int(cmd["tempK"])
                except Exception:
                    pass
            lp["mode"] = str(cmd.get("mode", lp.get("mode", "")))
        elif act == "preset":
            mode = str(cmd.get("mode", "sleep"))
            presets = {"read": (80, 4000, "read"), "sleep": (30, 2700, "sleep"), "night": (10, 2200, "night")}
            br, tk, md = presets.get(mode, (60, 3000, "sleep"))
            lp.update({"on": True, "brightness": br, "tempK": tk, "mode": md})
            add_event(st, "床头台灯切换为「%s」" % cmd.get("label", {"read": "阅读", "sleep": "助眠", "night": "夜灯"}.get(mode, mode)))
        return {"ok": True}
    elif dev == "bath":
        bt = devs["bath"]
        if act == "toggle_mode":
            mode = str(cmd.get("mode", ""))
            if mode in ("heat", "vent", "wind", "light"):
                bt[mode] = not bool(bt.get(mode))
                if mode == "heat":
                    add_event(st, "浴霸取暖" + ("已开启" if bt[mode] else "已关闭"))
            return {"ok": True}
        if act == "set_temp":
            try:
                bt["setTemp"] = max(20, min(35, int(cmd.get("value", 28))))
            except Exception:
                pass
            return {"ok": True}
    elif dev == "robot":
        rb = devs["robot"]
        if act == "pause":
            if rb["state"] == "cleaning":
                rb["state"] = "paused"
                add_event(st, "扫地机器人已暂停")
            elif rb["state"] == "paused":
                rb["state"] = "cleaning"
                add_event(st, "扫地机器人继续清扫")
        elif act == "clean":
            rb["state"] = "cleaning"
            rb["remainMin"] = 32
            add_event(st, "扫地机器人开始清扫")
        elif act == "charge":
            rb["state"] = "charging"
            rb["areaDone"] = 0
            add_event(st, "扫地机器人回充中")
        return {"ok": True}
    elif dev == "extra":
        eid = str(cmd.get("id", ""))
        for ex in devs.get("extras", []):
            if ex.get("id") == eid:
                ex["on"] = not bool(ex.get("on"))
                if ex.get("type") == "light":
                    ex["sub"] = ("已开启 · 亮度 %d%%" % ex.get("brightness", 80)) if ex["on"] else "已关闭"
                elif ex.get("type") == "cover":
                    ex["position"] = 100 if ex["on"] else 0
                    ex["sub"] = "已打开" if ex["on"] else "已关闭"
                else:
                    ex["sub"] = "已开启" if ex["on"] else "已关闭"
                add_event(st, ex.get("name", eid) + ("已开启" if ex["on"] else "已关闭"))
                return {"ok": True}
        return {"ok": False, "error": "未找到设备"}
    elif dev == "scene":
        sid = str(cmd.get("scene", ""))
        names = {"home": "回家", "away": "离家", "sleep": "晚安", "movie": "观影"}
        if sid not in names:
            return {"ok": False, "error": "未知场景"}
        lp, bt, rb = devs["lamp"], devs["bath"], devs["robot"]
        if sid == "home":
            lp.update({"on": True, "brightness": 60, "tempK": 3000, "mode": "sleep"})
            bt.update({"heat": False, "vent": False, "wind": False, "light": True})
            st["lock"]["locked"] = True
        elif sid == "away":
            lp.update({"on": False, "mode": "sleep"})
            bt.update({"heat": False, "vent": False, "wind": False, "light": False})
            rb.update({"state": "charging", "areaDone": 0})
            st["lock"]["locked"] = True
        elif sid == "sleep":
            lp.update({"on": True, "brightness": 15, "tempK": 2400, "mode": "night"})
            bt.update({"heat": False, "vent": False, "wind": False, "light": False})
            rb.update({"state": "charging", "areaDone": 0})
            st["lock"]["locked"] = True
        elif sid == "movie":
            lp.update({"on": True, "brightness": 20, "tempK": 2400, "mode": "night"})
            bt.update({"heat": False, "vent": False, "wind": False, "light": False})
            for ex in devs.get("extras", []):
                if ex.get("id") == "curtain":
                    ex["on"] = False
                    ex["position"] = 0
                    ex["sub"] = "已关闭"
        st["activeScene"] = sid
        add_event(st, "执行场景：%s" % names[sid])
        return {"ok": True}
    return {"ok": False, "error": "不支持的设备或操作"}


def ha_command(cfg, st, cmd):
    dev = str(cmd.get("device", ""))
    act = str(cmd.get("action", ""))
    ent = cfg.get("entities") or {}
    def call(domain, service, data):
        _ha_req(cfg, "POST", "/api/services/%s/%s" % (domain, service), data)
    def lamp_temp(k):
        try:
            k = int(k)
        except Exception:
            k = 3000
        lo = int(ent.get("lamp_temp_min", 2700) or 2700)
        hi = int(ent.get("lamp_temp_max", 6500) or 6500)
        return max(lo, min(hi, k))
    def bath_entity(key):
        eid = ent.get({"heat": "bath_heat", "vent": "bath_vent", "wind": "bath_wind", "light": "bath_light"}.get(key, ""))
        if not eid:
            return None, None
        return eid, ("light" if eid.startswith("light.") else "switch")
    if dev == "lock":
        eid = ent.get("lock")
        if act == "ack":
            with STATE_LOCK:
                st = load_state()
                st["lock"]["alert"] = False
                save_state(st)
            return {"ok": True}
        if act in ("unlock", "lock"):
            if not eid:
                # 小米智能门锁2 Pro 在小米官方 HA 集成中没有 lock.* 实体，无法远程开/关锁
                return {"ok": False, "error": "该门锁在 Home Assistant 中不支持远程开锁/上锁"}
            if act == "unlock" and not cmd.get("confirm"):
                return {"ok": False, "error": "远程开锁需要长按确认"}
            call("lock", act, {"entity_id": eid})
            add_event(st, "入户门锁已" + ("打开" if act == "unlock" else "上锁"))
            return {"ok": True}
    elif dev == "lamp":
        eid = ent.get("lamp")
        if not eid:
            return {"ok": False, "error": "未配置台灯实体"}
        lp = st.setdefault("devices", {}).setdefault("lamp", {})
        if act == "toggle":
            cur = bool(lp.get("on", False))
            call("light", "turn_off" if cur else "turn_on", {"entity_id": eid})
            add_event(st, "床头台灯" + ("已开启" if not cur else "已关闭"))
        elif act == "preset":
            presets = {"read": (80, 4000, "read"), "sleep": (30, 2700, "sleep"), "night": (10, 2700, "night")}
            br, tk, md = presets.get(str(cmd.get("mode", "sleep")), (60, 3000, "sleep"))
            tk = lamp_temp(tk)
            call("light", "turn_on", {"entity_id": eid, "brightness_pct": br, "color_temp_kelvin": tk})
            lp["mode"] = md
            add_event(st, "床头台灯切换为「%s」" % cmd.get("label", {"read": "阅读", "sleep": "助眠", "night": "夜灯"}.get(md, md)))
        else:
            data = {"entity_id": eid}
            was = bool(lp.get("on", False))
            if "on" in cmd:
                if not cmd["on"]:
                    call("light", "turn_off", {"entity_id": eid})
                    lp["on"] = False
                    add_event(st, "床头台灯已关闭")
                    return {"ok": True}
                lp["on"] = True
            if "brightness" in cmd:
                data["brightness_pct"] = max(1, min(100, int(cmd["brightness"])))
                lp["brightness"] = data["brightness_pct"]
            if "tempK" in cmd:
                data["color_temp_kelvin"] = lamp_temp(cmd["tempK"])
                lp["tempK"] = data["color_temp_kelvin"]
            if "mode" in cmd:
                lp["mode"] = str(cmd["mode"])
            call("light", "turn_on", data)
            if not was:
                add_event(st, "床头台灯已开启")
        return {"ok": True}
    elif dev == "bath":
        bt = st.setdefault("devices", {}).setdefault("bath", {})
        if act == "toggle_mode":
            mode = str(cmd.get("mode", ""))
            eid, dom = bath_entity(mode)
            if not eid:
                return {"ok": False, "error": "未配置浴霸实体"}
            cur = bool(bt.get(mode, False))
            call(dom, "turn_off" if cur else "turn_on", {"entity_id": eid})
            bt[mode] = not cur
            if mode == "heat":
                add_event(st, "浴霸取暖" + ("已开启" if bt[mode] else "已关闭"))
            elif mode == "light":
                add_event(st, "浴霸照明" + ("已开启" if bt[mode] else "已关闭"))
            return {"ok": True}
        if act == "set_temp":
            clim = ent.get("bath_climate")
            if not clim:
                return {"ok": False, "error": "未配置浴霸温控实体"}
            val = max(20, min(35, int(cmd.get("value", 28))))
            call("climate", "set_temperature", {"entity_id": clim, "temperature": val})
            bt["setTemp"] = val
            add_event(st, "浴霸目标温度设为 %d℃" % val)
            return {"ok": True}
        return {"ok": False, "error": "未配置浴霸实体"}
    elif dev == "robot":
        eid = ent.get("robot")
        if not eid:
            return {"ok": False, "error": "未配置扫地机实体"}
        rb = st.setdefault("devices", {}).setdefault("robot", {})
        if act == "pause":
            cur = rb.get("state", "")
            call("vacuum", "start" if cur == "paused" else "pause", {"entity_id": eid})
            add_event(st, "扫地机器人" + ("继续清扫" if cur == "paused" else "已暂停"))
        elif act == "charge":
            call("vacuum", "return_to_base", {"entity_id": eid})
            rb["state"] = "charging"
            add_event(st, "扫地机器人回充中")
        elif act == "clean":
            call("vacuum", "start", {"entity_id": eid})
            rb["state"] = "cleaning"
            add_event(st, "扫地机器人开始清扫")
        return {"ok": True}
    elif dev == "extra":
        eid = (ent.get("extras") or {}).get(str(cmd.get("id", "")))
        if not eid:
            return {"ok": False, "error": "未配置该设备实体"}
        cur = st.get("devices", {}).get("extras", [])
        on = False
        for ex in cur:
            if ex.get("id") == cmd.get("id"):
                on = bool(ex.get("on"))
        dom = eid.split(".")[0]
        if dom == "cover":
            call("cover", "close_cover" if on else "open_cover", {"entity_id": eid})
        elif dom == "light":
            call("light", "turn_off" if on else "turn_on", {"entity_id": eid})
        else:
            call("switch", "turn_off" if on else "turn_on", {"entity_id": eid})
        return {"ok": True}
    elif dev == "scene":
        sid = str(cmd.get("scene", ""))
        names = {"home": "回家", "away": "离家", "sleep": "晚安", "movie": "观影"}
        if sid not in names:
            return {"ok": False, "error": "未知场景"}
        eid = (ent.get("scenes") or {}).get(sid)
        if eid:
            call("scene", "turn_on", {"entity_id": eid})
            add_event(st, "执行场景：%s" % names[sid])
            st["activeScene"] = sid
            return {"ok": True}
        # 未配置 HA scene 实体时，用真实设备实体组合执行场景
        lamp_eid = ent.get("lamp")
        bath_heat, dom_heat = bath_entity("heat")
        bath_vent, dom_vent = bath_entity("vent")
        bath_wind, dom_wind = bath_entity("wind")
        bath_light, dom_light = bath_entity("light")
        robot_eid = ent.get("robot")
        def lamp_on(pct, tk):
            if lamp_eid:
                call("light", "turn_on", {"entity_id": lamp_eid, "brightness_pct": pct, "color_temp_kelvin": lamp_temp(tk)})
        def lamp_off():
            if lamp_eid:
                call("light", "turn_off", {"entity_id": lamp_eid})
        def bath_off():
            for e, d in ((bath_heat, dom_heat), (bath_vent, dom_vent), (bath_wind, dom_wind), (bath_light, dom_light)):
                if e:
                    call(d, "turn_off", {"entity_id": e})
        if sid == "home":
            lamp_on(60, 3000)
            if bath_heat: call(dom_heat, "turn_off", {"entity_id": bath_heat})
            if bath_vent: call(dom_vent, "turn_off", {"entity_id": bath_vent})
            if bath_wind: call(dom_wind, "turn_off", {"entity_id": bath_wind})
            if bath_light: call(dom_light, "turn_on", {"entity_id": bath_light})
            st["devices"]["lamp"].update({"on": True, "brightness": 60, "tempK": 3000, "mode": "sleep"})
            st["devices"]["bath"].update({"heat": False, "vent": False, "wind": False, "light": True})
        elif sid == "away":
            lamp_off(); bath_off()
            if robot_eid: call("vacuum", "return_to_base", {"entity_id": robot_eid})
            st["devices"]["lamp"].update({"on": False, "mode": "sleep"})
            st["devices"]["bath"].update({"heat": False, "vent": False, "wind": False, "light": False})
            st["devices"]["robot"]["state"] = "charging"
        elif sid == "sleep":
            lamp_on(15, 2700); bath_off()
            if robot_eid: call("vacuum", "return_to_base", {"entity_id": robot_eid})
            st["devices"]["lamp"].update({"on": True, "brightness": 15, "tempK": 2700, "mode": "night"})
            st["devices"]["bath"].update({"heat": False, "vent": False, "wind": False, "light": False})
            st["devices"]["robot"]["state"] = "charging"
        elif sid == "movie":
            lamp_on(20, 2700); bath_off()
            st["devices"]["lamp"].update({"on": True, "brightness": 20, "tempK": 2700, "mode": "night"})
            st["devices"]["bath"].update({"heat": False, "vent": False, "wind": False, "light": False})
        st["activeScene"] = sid
        add_event(st, "执行场景：%s" % names[sid])
        return {"ok": True}
    return {"ok": False, "error": "不支持的设备或操作"}


def handle_command(cmd):
    cfg = load_config()
    with STATE_LOCK:
        st = load_state()
        if ha_ready(cfg):
            try:
                if str(cmd.get("device")) == "lock" and str(cmd.get("action")) == "ack":
                    st["lock"]["alert"] = False
                    save_state(st)
                    return {"ok": True, "state": st}
                res = ha_command(cfg, st, cmd)
                if res.get("ok"):
                    try:
                        st = ha_pull(cfg, st)
                    except Exception:
                        pass
                    save_state(st)
                return {"ok": bool(res.get("ok")), "error": res.get("error", ""), "state": st}
            except Exception as e:
                return {"ok": False, "error": "Home Assistant 操作失败：%s" % str(e)[:120], "state": st}
        res = demo_command(st, cmd)
        if res.get("ok"):
            expire_demo(st)
            save_state(st)
        res["state"] = st
        return res


def camera_bytes():
    cfg = load_config()
    ent = cfg.get("entities") or {}
    if ha_ready(cfg) and ent.get("lock_camera"):
        try:
            st, data = _ha_req(cfg, "GET", "/api/camera_proxy/" + str(ent["lock_camera"]), raw=True, timeout=5)
            if st == 200 and data:
                return data, "image/jpeg"
        except Exception:
            pass
    # 门锁原生实时流：NAS 上 go2rtc 负责 CS2 连接，ffmpeg 按需解码成 ~3fps JPEG（实时帧缓存）
    if cfg.get("camera_go2rtc"):
        try:
            ensure_live_pump()
            deadline = time.monotonic() + 8.0
            while time.monotonic() < deadline:
                jpg = LIVE_PUMP.get("jpeg")
                if jpg and now_ms() - LIVE_PUMP.get("jpeg_at", 0) < 3500:
                    CAMERA_LIVE["ok_until"] = now_ms() + 12000
                    return jpg, "image/jpeg"
                if LIVE_PUMP.get("proc") is None and LIVE_PUMP.get("thread") is not None and not LIVE_PUMP["thread"].is_alive():
                    break
                time.sleep(0.12)
        except Exception:
            pass
    try:
        with open(CAMERA_FILE, "rb") as f:
            return f.read(), "image/jpeg"
    except Exception:
        return None, None


class Handler(BaseHTTPRequestHandler):
    server_version = "X08CHome/1.0"

    def log_message(self, fmt, *args):
        pass

    def _send(self, obj, code=200):
        data = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        path = self.path.split("?")[0]
        try:
            if path == "/api/health":
                self._send({"ok": True, "service": "x08c-home", "ts": now_ms()})
            elif path == "/api/home/state":
                self._send(get_state())
            elif path in ("/api/home/camera.jpg", "/api/home/camera"):
                data, ct = camera_bytes()
                if not data:
                    self.send_response(404)
                    self.end_headers()
                    return
                self.send_response(200)
                self.send_header("Content-Type", ct or "image/jpeg")
                self.send_header("Content-Length", str(len(data)))
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                self.wfile.write(data)
            else:
                self._send({"ok": False, "error": "not found"}, 404)
        except Exception as e:
            self._send({"ok": False, "error": str(e)[:150]}, 500)

    def do_POST(self):
        path = self.path.split("?")[0]
        try:
            n = int(self.headers.get("Content-Length", "0") or 0)
            raw = self.rfile.read(n) if n > 0 else b"{}"
            try:
                body = json.loads(raw.decode("utf-8") or "{}")
            except Exception:
                body = {}
            if path == "/api/home/command":
                self._send(handle_command(body if isinstance(body, dict) else {}))
            elif path == "/api/home/lock/ack":
                self._send(handle_command({"device": "lock", "action": "ack"}))
            elif path == "/api/home/demo/trigger":
                # 方便调试/演示：模拟一次门外开门事件
                self._send(handle_command({"device": "lock", "action": "unlock", "confirm": True}))
            else:
                self._send({"ok": False, "error": "not found"}, 404)
        except Exception as e:
            self._send({"ok": False, "error": str(e)[:150]}, 500)


def main():
    print("x08c home bridge listening on :%d (base=%s)" % (PORT, BASE), flush=True)
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    srv.serve_forever()


if __name__ == "__main__":
    main()
