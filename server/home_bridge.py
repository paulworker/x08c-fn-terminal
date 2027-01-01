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
import sys
import threading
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
    st["demo"] = False
    # 门锁
    lock_ent = ent.get("lock")
    if lock_ent and lock_ent in by:
        ls = by[lock_ent]
        raw_state = str(ls.get("state", "")).lower()
        attrs = ls.get("attributes") or {}
        prev = HA_LOCK_STATE["_state"]
        unlocked = raw_state in ("unlocked", "open", "opening", "unlocking")
        st["lock"]["locked"] = not unlocked
        if "battery_level" in attrs:
            try:
                st["lock"]["battery"] = int(float(attrs["battery_level"]))
            except Exception:
                pass
        if prev is not None and prev != raw_state and (unlocked or raw_state == "open"):
            t = now_ms()
            st["lock"]["alert"] = True
            st["lock"]["alertAt"] = t
            st["lock"]["lastEventAt"] = t
            st["lock"]["lastEventText"] = "有人从门外开门"
            st["lock"]["cameraTs"] = t
            add_event(st, "入户门锁已打开 · 玄关有人开门", t)
        HA_LOCK_STATE["_state"] = raw_state
    # 台灯
    lamp_ent = ent.get("lamp")
    if lamp_ent and lamp_ent in by:
        ls = by[lamp_ent]
        attrs = ls.get("attributes") or {}
        st["devices"]["lamp"]["on"] = str(ls.get("state", "")).lower() == "on"
        if "brightness" in attrs:
            try:
                st["devices"]["lamp"]["brightness"] = max(1, min(100, round(float(attrs["brightness"]) * 100 / 255.0)))
            except Exception:
                pass
        if "color_temp_kelvin" in attrs:
            try:
                st["devices"]["lamp"]["tempK"] = int(attrs["color_temp_kelvin"])
            except Exception:
                pass
    # 浴霸各功能（switch / light）
    bath = st["devices"]["bath"]
    for key, ekey in (("heat", "bath_heat"), ("vent", "bath_vent"), ("wind", "bath_wind"), ("light", "bath_light")):
        eid = ent.get(ekey)
        if eid and eid in by:
            bath[key] = str(by[eid].get("state", "")).lower() == "on"
    # 扫地机
    rob_ent = ent.get("robot")
    if rob_ent and rob_ent in by:
        rs = by[rob_ent]
        ra = str(rs.get("state", "")).lower()
        attrs = rs.get("attributes") or {}
        if "battery_level" in attrs:
            try:
                st["devices"]["robot"]["battery"] = int(float(attrs["battery_level"]))
            except Exception:
                pass
        if ra in ("cleaning", "on"):
            st["devices"]["robot"]["state"] = "cleaning"
        elif ra in ("docked", "charging", "returning"):
            st["devices"]["robot"]["state"] = "charge_done" if ra == "docked" else "charging"
        elif ra in ("paused", "idle"):
            st["devices"]["robot"]["state"] = "paused"
    # 其他设备（按 extras 的 id 映射）
    emap = ent.get("extras") or {}
    for ex in st["devices"].get("extras", []):
        eid = emap.get(ex.get("id"))
        if eid and eid in by:
            on = str(by[eid].get("state", "")).lower() in ("on", "open", "opening")
            ex["on"] = on
            if ex.get("type") == "light":
                ex["sub"] = ("已开启 · 亮度 %d%%" % ex.get("brightness", 80)) if on else "已关闭"
            elif ex.get("type") == "cover":
                ex["position"] = 100 if on else 0
                ex["sub"] = "已打开" if on else "已关闭"
            else:
                ex["sub"] = "已开启" if on else "已关闭"
    # 提醒超时自动收起
    lk = st["lock"]
    if lk.get("alert") and lk.get("alertAt") and now_ms() - lk["alertAt"] > ALERT_SECONDS * 1000:
        lk["alert"] = False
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
    if dev == "lock":
        eid = ent.get("lock")
        if act == "ack":
            with STATE_LOCK:
                st = load_state()
                st["lock"]["alert"] = False
                save_state(st)
            return {"ok": True}
        if not eid:
            return {"ok": False, "error": "未配置门锁实体"}
        if act == "unlock":
            if not cmd.get("confirm"):
                return {"ok": False, "error": "远程开锁需要长按确认"}
            call("lock", "unlock", {"entity_id": eid})
            return {"ok": True}
        if act == "lock":
            call("lock", "lock", {"entity_id": eid})
            return {"ok": True}
    elif dev == "lamp":
        eid = ent.get("lamp")
        if not eid:
            return {"ok": False, "error": "未配置台灯实体"}
        if act == "toggle":
            cur = bool(st.get("devices", {}).get("lamp", {}).get("on", False))
            call("light", "turn_off" if cur else "turn_on", {"entity_id": eid})
        elif act == "preset":
            presets = {"read": (80, 4000, "read"), "sleep": (30, 2700, "sleep"), "night": (10, 2200, "night")}
            br, tk, md = presets.get(str(cmd.get("mode", "sleep")), (60, 3000, "sleep"))
            call("light", "turn_on", {"entity_id": eid, "brightness_pct": br, "color_temp_kelvin": tk})
        else:
            data = {"entity_id": eid}
            if "on" in cmd:
                if not cmd["on"]:
                    call("light", "turn_off", {"entity_id": eid})
                    return {"ok": True}
            if "brightness" in cmd:
                data["brightness_pct"] = int(cmd["brightness"])
            if "tempK" in cmd:
                data["color_temp_kelvin"] = int(cmd["tempK"])
            call("light", "turn_on", data)
        return {"ok": True}
    elif dev == "bath":
        mode = str(cmd.get("mode", ""))
        eid = ent.get({"heat": "bath_heat", "vent": "bath_vent", "wind": "bath_wind", "light": "bath_light"}.get(mode, ""))
        if act == "toggle_mode" and eid:
            cur = bool(st.get("devices", {}).get("bath", {}).get(mode, False))
            call("switch", "turn_off" if cur else "turn_on", {"entity_id": eid})
            return {"ok": True}
        return {"ok": False, "error": "未配置浴霸实体"}
    elif dev == "robot":
        eid = ent.get("robot")
        if not eid:
            return {"ok": False, "error": "未配置扫地机实体"}
        if act == "pause":
            cur = st.get("devices", {}).get("robot", {}).get("state", "")
            call("vacuum", "start" if cur == "paused" else "pause", {"entity_id": eid})
        elif act == "charge":
            call("vacuum", "return_to_base", {"entity_id": eid})
        elif act == "clean":
            call("vacuum", "start", {"entity_id": eid})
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
        eid = (ent.get("scenes") or {}).get(sid)
        if not eid:
            return {"ok": False, "error": "未配置场景实体"}
        call("scene", "turn_on", {"entity_id": eid})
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
