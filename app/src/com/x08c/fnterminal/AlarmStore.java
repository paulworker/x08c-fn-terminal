package com.x08c.fnterminal;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** 闹钟数据：保存在 SharedPreferences("fnterm") 的 alarms JSON 数组里。 */
public class AlarmStore {
    public static class Alarm {
        public int id = 0;
        public int hour = 7;
        public int minute = 0;
        public int repeatMask = 0; // bit0=周一 ... bit6=周日；0=仅一次
        public boolean enabled = true;
        public String label = "";

        public String timeText() {
            return String.format(Locale.US, "%02d:%02d", hour, minute);
        }

        public String repeatText() {
            if (repeatMask == 0) return "仅一次";
            if (repeatMask == 0x7F) return "每天";
            if (repeatMask == 0x1F) return "周一至周五";
            if (repeatMask == 0x60) return "周末";
            String[] names = {"一", "二", "三", "四", "五", "六", "日"};
            StringBuilder sb = new StringBuilder("每周");
            for (int i = 0; i < 7; i++) {
                if ((repeatMask & (1 << i)) != 0) {
                    if (sb.length() > 2) sb.append("、");
                    sb.append(names[i]);
                }
            }
            return sb.toString();
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("fnterm", Context.MODE_PRIVATE);
    }

    public static List<Alarm> load(Context c) {
        List<Alarm> out = new ArrayList<Alarm>();
        String raw = prefs(c).getString("alarms", "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Alarm a = new Alarm();
                a.id = o.optInt("id", i + 1);
                a.hour = Math.max(0, Math.min(23, o.optInt("hour", 7)));
                a.minute = Math.max(0, Math.min(59, o.optInt("minute", 0)));
                a.repeatMask = o.optInt("repeatMask", 0) & 0x7F;
                a.enabled = o.optBoolean("enabled", true);
                a.label = o.optString("label", "");
                out.add(a);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static void save(Context c, List<Alarm> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Alarm a : list) {
                JSONObject o = new JSONObject();
                o.put("id", a.id);
                o.put("hour", a.hour);
                o.put("minute", a.minute);
                o.put("repeatMask", a.repeatMask);
                o.put("enabled", a.enabled);
                o.put("label", a.label == null ? "" : a.label);
                arr.put(o);
            }
        } catch (Exception ignored) {}
        prefs(c).edit().putString("alarms", arr.toString()).apply();
    }

    public static int nextId(List<Alarm> list) {
        int max = 0;
        for (Alarm a : list) max = Math.max(max, a.id);
        return max + 1;
    }

    /** 计算下一次响铃时间戳（毫秒）：按星期重复或仅一次。 */
    public static long nextTrigger(Alarm a, long now) {
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(now);
        t.set(Calendar.HOUR_OF_DAY, a.hour);
        t.set(Calendar.MINUTE, a.minute);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (a.repeatMask == 0) {
            if (t.getTimeInMillis() <= now) t.add(Calendar.DAY_OF_MONTH, 1);
            return t.getTimeInMillis();
        }
        for (int i = 0; i < 8; i++) {
            if (t.getTimeInMillis() > now) {
                int idx = (t.get(Calendar.DAY_OF_WEEK) + 5) % 7; // 周一=0 ... 周日=6
                if ((a.repeatMask & (1 << idx)) != 0) return t.getTimeInMillis();
            }
            t.add(Calendar.DAY_OF_MONTH, 1);
        }
        return t.getTimeInMillis();
    }
}
