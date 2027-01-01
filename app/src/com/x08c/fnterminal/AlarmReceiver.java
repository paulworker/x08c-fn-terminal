package com.x08c.fnterminal;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.List;

/** 接收闹钟触发、开机/时间变更广播。 */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            AlarmScheduler.rescheduleAll(c);
            return;
        }
        if (!AlarmScheduler.ACTION_FIRE.equals(action)) return;

        int id = intent.getIntExtra("alarm_id", -1);
        boolean snooze = intent.getBooleanExtra("snooze", false);
        String label;
        int hour, minute;
        if (snooze) {
            label = intent.getStringExtra("label");
            hour = intent.getIntExtra("hour", 7);
            minute = intent.getIntExtra("minute", 0);
        } else {
            List<AlarmStore.Alarm> list = AlarmStore.load(c);
            AlarmStore.Alarm found = null;
            for (AlarmStore.Alarm a : list) {
                if (a.id == id) { found = a; break; }
            }
            if (found == null || !found.enabled) return;
            label = found.label;
            hour = found.hour;
            minute = found.minute;
            if (found.repeatMask == 0) {
                found.enabled = false;
                AlarmStore.save(c, list);
                AlarmScheduler.cancelAlarm(c, found.id);
            } else {
                // 重复闹钟：预先安排下一次
                AlarmScheduler.scheduleAlarm(c, found);
            }
        }
        Intent ai = new Intent(c, AlarmActivity.class);
        ai.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        ai.putExtra("alarm_id", id);
        ai.putExtra("hour", hour);
        ai.putExtra("minute", minute);
        ai.putExtra("label", label == null ? "" : label);
        try {
            c.startActivity(ai);
        } catch (Exception ignored) {}
    }
}
