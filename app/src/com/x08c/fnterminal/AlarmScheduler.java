package com.x08c.fnterminal;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/** 使用 AlarmManager 精确调度闹钟与“稍后再响”。 */
public class AlarmScheduler {
    public static final String ACTION_FIRE = "com.x08c.fnterminal.ALARM_FIRE";
    private static final int SNOOZE_OFFSET = 10000;

    public static void scheduleAlarm(Context c, AlarmStore.Alarm a) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        cancelAlarm(c, a.id);
        if (!a.enabled) return;
        long at = AlarmStore.nextTrigger(a, System.currentTimeMillis());
        Intent i = new Intent(c, AlarmActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        i.putExtra("alarm_id", a.id);
        i.putExtra("snooze", false);
        PendingIntent pi = PendingIntent.getActivity(c, a.id, i, PendingIntent.FLAG_UPDATE_CURRENT);
        setExact(am, at, pi);
    }

    public static void cancelAlarm(Context c, int id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        // 取消新的 Activity PendingIntent
        Intent ni = new Intent(c, AlarmActivity.class);
        PendingIntent npi = PendingIntent.getActivity(c, id, ni, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(npi);
        // 兼容旧版广播 PendingIntent
        Intent li = new Intent(c, AlarmReceiver.class);
        li.setAction(ACTION_FIRE);
        PendingIntent lpi = PendingIntent.getBroadcast(c, id, li, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(lpi);
    }

    public static void scheduleSnooze(Context c, int id, int hour, int minute, String label, long delayMs) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, AlarmActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        i.putExtra("alarm_id", id);
        i.putExtra("snooze", true);
        i.putExtra("hour", hour);
        i.putExtra("minute", minute);
        i.putExtra("label", label);
        PendingIntent pi = PendingIntent.getActivity(c, id + SNOOZE_OFFSET, i, PendingIntent.FLAG_UPDATE_CURRENT);
        setExact(am, System.currentTimeMillis() + delayMs, pi);
    }

    public static void cancelSnooze(Context c, int id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent ni = new Intent(c, AlarmActivity.class);
        PendingIntent npi = PendingIntent.getActivity(c, id + SNOOZE_OFFSET, ni, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(npi);
        Intent li = new Intent(c, AlarmReceiver.class);
        li.setAction(ACTION_FIRE);
        PendingIntent lpi = PendingIntent.getBroadcast(c, id + SNOOZE_OFFSET, li, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(lpi);
    }

    public static void rescheduleAll(Context c) {
        List<AlarmStore.Alarm> list = AlarmStore.load(c);
        for (AlarmStore.Alarm a : list) {
            if (a.enabled) scheduleAlarm(c, a);
            else cancelAlarm(c, a.id);
        }
    }

    private static void setExact(AlarmManager am, long at, PendingIntent pi) {
        if (Build.VERSION.SDK_INT >= 23) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } else {
            am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }
}
