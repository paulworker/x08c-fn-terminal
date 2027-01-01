package com.x08c.fnterminal;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** 闹钟响铃界面：大号时间 + 标签 + 稍后再响 / 关闭闹钟。 */
public class AlarmActivity extends Activity {
    private MediaPlayer player;
    private int alarmId = -1;
    private int hour = 7, minute = 0;
    private String label = "";

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private TextView tv(String s, int color, float sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView pill(String text, int bg, int fg, float sp) {
        TextView t = tv(text, fg, sp, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(26), dp(14), dp(26), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg); g.setCornerRadius(dp(24));
        t.setBackground(g);
        t.setClickable(true);
        return t;
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.init(this);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        alarmId = getIntent().getIntExtra("alarm_id", -1);
        boolean isSnooze = getIntent().getBooleanExtra("snooze", false);
        if (isSnooze) {
            hour = getIntent().getIntExtra("hour", 7);
            minute = getIntent().getIntExtra("minute", 0);
            label = getIntent().getStringExtra("label");
            if (label == null) label = "";
        } else {
            // 正常响铃：从存储读取当前闹钟，仅一次则自动关闭，重复则安排下一次
            java.util.List<AlarmStore.Alarm> list = AlarmStore.load(this);
            AlarmStore.Alarm found = null;
            for (AlarmStore.Alarm a : list) {
                if (a.id == alarmId) { found = a; break; }
            }
            if (found == null || !found.enabled) { finish(); return; }
            hour = found.hour;
            minute = found.minute;
            label = found.label == null ? "" : found.label;
            if (found.repeatMask == 0) {
                found.enabled = false;
                AlarmStore.save(this, list);
                AlarmScheduler.cancelAlarm(this, found.id);
            } else {
                AlarmScheduler.scheduleAlarm(this, found);
            }
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(40), dp(30), dp(40), dp(30));
        GradientDrawable bg = new GradientDrawable();
        bg.setColors(new int[]{Theme.BG1, Theme.BG2, Theme.BG3, Theme.BG4});
        bg.setOrientation(GradientDrawable.Orientation.TL_BR);
        root.setBackground(bg);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(54), dp(34), dp(54), dp(34));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Theme.CARD_FILL);
        cbg.setCornerRadius(dp(28));
        cbg.setStroke(dp(1), Theme.CARD_STROKE);
        card.setBackground(cbg);

        TextView kicker = tv("闹钟时间到了", Theme.ACCENT, 20, true);
        card.addView(kicker);
        TextView time = tv(String.format(Locale.US, "%02d:%02d", hour, minute), Theme.TEXT_PRIMARY, 96, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(4); tlp.bottomMargin = dp(4);
        card.addView(time, tlp);
        if (!label.isEmpty()) {
            TextView lb = tv(label, Theme.TEXT_SECONDARY, 24, true);
            card.addView(lb);
        }

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(24);
        TextView snooze = pill("稍后再响 · 5 分钟", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 18);
        snooze.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AlarmScheduler.scheduleSnooze(AlarmActivity.this, alarmId, hour, minute, label, 5 * 60 * 1000L);
                stopSound();
                finish();
            }
        });
        btns.addView(snooze);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = dp(16);
        TextView close = pill("关闭闹钟", Theme.ACCENT, Color.WHITE, 18);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AlarmScheduler.cancelSnooze(AlarmActivity.this, alarmId);
                stopSound();
                finish();
            }
        });
        btns.addView(close, slp);
        card.addView(btns, blp);

        root.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        playSound();
    }

    private void playSound() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                int cur = am.getStreamVolume(AudioManager.STREAM_ALARM);
                int target = Math.max(cur, (int) (max * 0.8f));
                am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0);
            }
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri == null) return;
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            player.setDataSource(this, uri);
            player.setLooping(true);
            player.prepare();
            player.start();
        } catch (Exception ignored) {
            stopSound();
        }
    }

    private void stopSound() {
        try {
            if (player != null) {
                if (player.isPlaying()) player.stop();
                player.release();
            }
        } catch (Exception ignored) {}
        player = null;
    }

    @Override public void onBackPressed() {
        // 按返回键也关闭本次闹钟并停止响铃
        AlarmScheduler.cancelSnooze(this, alarmId);
        stopSound();
        finish();
    }

    @Override protected void onDestroy() {
        stopSound();
        super.onDestroy();
    }
}
