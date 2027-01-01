package com.x08c.fnterminal;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 闹钟管理弹窗：闹钟列表、新增/编辑、重复星期、开关。 */
public class AlarmUI {
    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static TextView tv(Context c, String s, int color, float sp, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static TextView pill(Context c, String text, int bg, int fg, float sp) {
        TextView t = tv(c, text, fg, sp, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 9), dp(c, 16), dp(c, 9));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(c, 18));
        t.setBackground(g);
        t.setClickable(true);
        return t;
    }

    private static GradientDrawable round(Context c, int color, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        if (stroke != 0) g.setStroke(dp(c, 1), stroke);
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    private static Dialog baseDialog(Activity act) {
        Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return d;
    }

    private static void finishDialog(Dialog d, int widthDp) {
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(dp(d.getContext(), widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    // ---------------------------- 闹钟列表 ----------------------------
    public static void showListDialog(final Activity act, final Runnable onChanged) {
        final Dialog d = baseDialog(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 22), dp(act, 18), dp(act, 22), dp(act, 16));
        box.setBackground(round(act, Theme.BG_SOLID, Theme.CARD_STROKE, 24));

        TextView title = tv(act, "闹钟", Theme.TEXT_PRIMARY, 21, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        TextView sub = tv(act, "到点会全屏响铃，可稍后再响 5 分钟", Theme.TEXT_TERTIARY, 12.5f, false);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(act, 4); slp.bottomMargin = dp(act, 10);
        box.addView(sub, slp);

        final List<AlarmStore.Alarm> list = AlarmStore.load(act);
        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout rows = new LinearLayout(act);
        rows.setOrientation(LinearLayout.VERTICAL);
        if (list.isEmpty()) {
            TextView empty = tv(act, "还没有闹钟\n点下方「新增闹钟」创建一个", Theme.TEXT_MUTED, 15, false);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(act, 5), 1f);
            empty.setPadding(dp(act, 10), dp(act, 42), dp(act, 10), dp(act, 48));
            rows.addView(empty);
        }
        for (final AlarmStore.Alarm a : list) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(act, 14), dp(act, 10), dp(act, 12), dp(act, 10));
            row.setBackground(round(act, Theme.ROW_FILL, 0, 16));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(act, 8);
            LinearLayout texts = new LinearLayout(act);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView tm = tv(act, a.timeText(), a.enabled ? Theme.TEXT_PRIMARY : Theme.TEXT_MUTED, 30, true);
            texts.addView(tm);
            String subText = a.repeatText() + (a.label == null || a.label.isEmpty() ? "" : " · " + a.label);
            TextView st = tv(act, subText, a.enabled ? Theme.TEXT_TERTIARY : Theme.TEXT_MUTED, 13.5f, false);
            st.setSingleLine(true);
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(st);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView toggle = pill(act, a.enabled ? "已开启" : "已关闭",
                    a.enabled ? Theme.ACCENT : Theme.SOFT_FILL, a.enabled ? Color.WHITE : Theme.TEXT_SECONDARY, 12.5f);
            toggle.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<AlarmStore.Alarm> fresh = AlarmStore.load(act);
                    for (AlarmStore.Alarm x : fresh) {
                        if (x.id == a.id) {
                            x.enabled = !x.enabled;
                            if (x.enabled) AlarmScheduler.scheduleAlarm(act, x);
                            else { AlarmScheduler.cancelAlarm(act, x.id); AlarmScheduler.cancelSnooze(act, x.id); }
                            break;
                        }
                    }
                    AlarmStore.save(act, fresh);
                    if (onChanged != null) onChanged.run();
                    d.dismiss();
                    showListDialog(act, onChanged);
                }
            });
            row.addView(toggle);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    showEditDialog(act, a, onChanged);
                }
            });
            rows.addView(row, rlp);
        }
        sv.addView(rows);
        int maxH = Math.min(dp(act, 360), Math.max(dp(act, 100), list.size() * dp(act, 76) + dp(act, 20)));
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(act, 6);
        TextView add = pill(act, "新增闹钟", Theme.ACCENT, Color.WHITE, 14.5f);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                showEditDialog(act, null, onChanged);
            }
        });
        btns.addView(add);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(act, 10);
        TextView close = pill(act, "关闭", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 14.5f);
        close.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); }});
        btns.addView(close, clp);
        box.addView(btns, blp);

        d.setContentView(box);
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface dialog) { if (onChanged != null) onChanged.run(); }
        });
        finishDialog(d, 560);
        d.show();
    }

    // ---------------------------- 新增 / 编辑 ----------------------------
    private static void tintNumberPicker(View v) {
        if (v instanceof TextView) {
            ((TextView) v).setTextColor(Theme.TEXT_PRIMARY);
            ((TextView) v).setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tintNumberPicker(g.getChildAt(i));
        }
    }

    private static void showEditDialog(final Activity act, final AlarmStore.Alarm existing, final Runnable onChanged) {
        final Dialog d = baseDialog(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 22), dp(act, 18), dp(act, 22), dp(act, 16));
        box.setBackground(round(act, Theme.BG_SOLID, Theme.CARD_STROKE, 24));

        TextView title = tv(act, existing == null ? "新增闹钟" : "编辑闹钟", Theme.TEXT_PRIMARY, 21, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        // 时间选择
        LinearLayout timeRow = new LinearLayout(act);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER);

        final NumberPicker hourPicker = new NumberPicker(act);
        hourPicker.setMinValue(0); hourPicker.setMaxValue(23);
        hourPicker.setValue(existing == null ? 7 : existing.hour);
        hourPicker.setFormatter(new NumberPicker.Formatter() {
            @Override public String format(int value) { return String.format(Locale.US, "%02d", value); }
        });
        hourPicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        hourPicker.setBackgroundColor(Color.TRANSPARENT);

        final NumberPicker minutePicker = new NumberPicker(act);
        minutePicker.setMinValue(0); minutePicker.setMaxValue(59);
        minutePicker.setValue(existing == null ? 0 : existing.minute);
        minutePicker.setFormatter(new NumberPicker.Formatter() {
            @Override public String format(int value) { return String.format(Locale.US, "%02d", value); }
        });
        minutePicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        minutePicker.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(act, 86), dp(act, 128));
        timeRow.addView(hourPicker, plp);
        TextView colon = tv(act, ":", Theme.TEXT_PRIMARY, 32, true);
        colon.setPadding(dp(act, 4), 0, dp(act, 4), 0);
        timeRow.addView(colon);
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(dp(act, 86), dp(act, 128));
        timeRow.addView(minutePicker, plp2);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trlp.topMargin = dp(act, 4);
        box.addView(timeRow, trlp);
        tintNumberPicker(hourPicker);
        tintNumberPicker(minutePicker);

        // 重复星期
        final String[] dayNames = {"一", "二", "三", "四", "五", "六", "日"};
        final boolean[] sel = new boolean[7];
        if (existing != null) {
            for (int i = 0; i < 7; i++) sel[i] = (existing.repeatMask & (1 << i)) != 0;
        }
        TextView repLabel = tv(act, "重复", Theme.TEXT_TERTIARY, 13, true);
        repLabel.setPadding(dp(act, 2), dp(act, 6), 0, dp(act, 4));
        box.addView(repLabel);

        final LinearLayout dayRow = new LinearLayout(act);
        dayRow.setOrientation(LinearLayout.HORIZONTAL);
        dayRow.setGravity(Gravity.CENTER);
        final List<TextView> dayBtns = new ArrayList<TextView>();
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            TextView b = pill(act, dayNames[i], Theme.SOFT_FILL, Theme.TEXT_SECONDARY, 13.5f);
            b.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = i < 6 ? dp(act, 5) : 0;
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { sel[idx] = !sel[idx]; updateDayButtons(act, dayRow, sel); }
            });
            dayBtns.add(b);
            dayRow.addView(b, lp);
        }
        box.addView(dayRow);

        LinearLayout presetRow = new LinearLayout(act);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prlp.topMargin = dp(act, 6);
        String[] presetNames = {"仅一次", "每天", "工作日", "周末"};
        for (int p = 0; p < presetNames.length; p++) {
            final int preset = p;
            TextView pb = pill(act, presetNames[p], Theme.CHIP_FILL, Theme.TEXT_SECONDARY, 12.5f);
            pb.setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6));
            pb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    for (int i = 0; i < 7; i++) sel[i] = false;
                    if (preset == 1) for (int i = 0; i < 7; i++) sel[i] = true;
                    else if (preset == 2) for (int i = 0; i < 5; i++) sel[i] = true;
                    else if (preset == 3) { sel[5] = true; sel[6] = true; }
                    updateDayButtons(act, dayRow, sel);
                }
            });
            LinearLayout.LayoutParams plp3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp3.leftMargin = p == 0 ? 0 : dp(act, 6);
            presetRow.addView(pb, plp3);
        }
        box.addView(presetRow, prlp);
        updateDayButtons(act, dayRow, sel);

        // 标签
        final EditText labelInput = new EditText(act);
        labelInput.setHint("标签（可选，如：起床 / 吃药）");
        labelInput.setHintTextColor(Theme.TEXT_HINT);
        labelInput.setTextColor(Theme.TEXT_PRIMARY);
        labelInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        labelInput.setSingleLine(true);
        labelInput.setBackground(round(act, Theme.SOFT_FILL, Theme.CARD_STROKE, 14));
        labelInput.setPadding(dp(act, 14), dp(act, 10), dp(act, 14), dp(act, 10));
        if (existing != null) labelInput.setText(existing.label == null ? "" : existing.label);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(act, 10);
        box.addView(labelInput, llp);

        // 底部按钮
        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(act, 12);
        TextView save = pill(act, "保存", Theme.ACCENT, Color.WHITE, 14.5f);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int mask = 0;
                for (int i = 0; i < 7; i++) if (sel[i]) mask |= (1 << i);
                if (mask == 0) {
                    // 未选择重复日 -> 仅一次
                }
                List<AlarmStore.Alarm> list = AlarmStore.load(act);
                AlarmStore.Alarm target = null;
                if (existing != null) {
                    for (AlarmStore.Alarm a : list) {
                        if (a.id == existing.id) { target = a; break; }
                    }
                }
                if (target == null) {
                    target = new AlarmStore.Alarm();
                    target.id = AlarmStore.nextId(list);
                    list.add(target);
                }
                target.hour = hourPicker.getValue();
                target.minute = minutePicker.getValue();
                target.repeatMask = mask;
                target.label = labelInput.getText().toString().trim();
                target.enabled = true;
                AlarmStore.save(act, list);
                AlarmScheduler.scheduleAlarm(act, target);
                Toast.makeText(act, "闹钟已保存：" + target.timeText(), Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
                d.dismiss();
                showListDialog(act, onChanged);
            }
        });
        btns.addView(save);
        if (existing != null) {
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = dp(act, 8);
            TextView del = pill(act, "删除", Theme.SOFT_FILL, 0xFFDC2626, 14.5f);
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<AlarmStore.Alarm> list = AlarmStore.load(act);
                    for (int i = list.size() - 1; i >= 0; i--) {
                        if (list.get(i).id == existing.id) list.remove(i);
                    }
                    AlarmStore.save(act, list);
                    AlarmScheduler.cancelAlarm(act, existing.id);
                    AlarmScheduler.cancelSnooze(act, existing.id);
                    if (onChanged != null) onChanged.run();
                    d.dismiss();
                    showListDialog(act, onChanged);
                }
            });
            btns.addView(del, dlp);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(act, 8);
        TextView cancel = pill(act, "取消", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 14.5f);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                showListDialog(act, onChanged);
            }
        });
        btns.addView(cancel, clp);
        box.addView(btns, blp);

        d.setContentView(box);
        finishDialog(d, 600);
        d.show();
    }

    private static void updateDayButtons(Context c, LinearLayout row, boolean[] sel) {
        for (int i = 0; i < row.getChildCount() && i < 7; i++) {
            TextView b = (TextView) row.getChildAt(i);
            boolean on = sel[i];
            GradientDrawable g = new GradientDrawable();
            g.setColor(on ? Theme.ACCENT : Theme.SOFT_FILL);
            g.setCornerRadius(dp(c, 18));
            b.setBackground(g);
            b.setTextColor(on ? Color.WHITE : Theme.TEXT_SECONDARY);
        }
    }
}
