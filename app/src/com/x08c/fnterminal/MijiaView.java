package com.x08c.fnterminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 米家快捷控制页（原生界面）：数据来自 NAS home_bridge（默认演示模式，配置 HA 后为真实设备）。 */
public class MijiaView extends LinearLayout {
    private final Context ctx;
    private final SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile boolean running = false;
    private volatile Bitmap camBitmap = null;
    private long lastCamTs = -1;
    private long lastCamAt = 0;

    private TextView statusPill;
    private ImageView lockCam;
    private TextView lockPill, camTag, lockEvent, miniBattery, miniDoor, miniAuto, camNote;
    private TextView btnUnlock;
    private MijiaSwitch lampSwitch;
    private TextView lampNum, lampMeta;
    private MijiaSlider lampSlider;
    private boolean updatingLamp = false;
    private final Map<String, TextView> lampPresets = new HashMap<String, TextView>();
    private TextView bathPill, bathTemp, bathHum, bathSet;
    private final Map<String, TextView> bathModes = new HashMap<String, TextView>();
    private TextView robotPill, robotState, robotSub, robotBatt, btnRobotPause, btnRobotCharge;
    private MijiaBar robotBar;
    private final List<ExtraRow> extraRows = new ArrayList<ExtraRow>();
    private TextView eventsText, extraSub, extraMore;
    private LinearLayout extraList;

    private static class ExtraRow {
        String id;
        View dot;
        TextView name, sub;
        MijiaSwitch sw;
    }

    public MijiaView(Context context) {
        super(context);
        ctx = context;
        prefs = context.getSharedPreferences("fnterm", Context.MODE_PRIVATE);
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        setPadding(dp(40), dp(12), dp(40), dp(6));
        build();
    }

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private String homeBase() {
        String b = prefs.getString("home_url", "http://192.168.1.10:3015").trim();
        if (b.isEmpty()) b = "http://192.168.1.10:3015";
        if (!b.startsWith("http://") && !b.startsWith("https://")) b = "http://" + b;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w > 0 && h > 0) {
            bgPaint.setShader(new LinearGradient(0, 0, w, h, new int[]{Theme.BG1, Theme.BG2, Theme.BG3, Theme.BG4},
                    new float[]{0f, 0.42f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, bgPaint);
            bgPaint.setShader(new RadialGradient(w * 0.12f, h * 0.14f, Math.max(w * 0.42f, 1f),
                    new int[]{Theme.GLOW_TOP, Theme.GLOW_TOP_END}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, bgPaint);
            bgPaint.setShader(new RadialGradient(w * 0.88f, h * 0.82f, Math.max(w * 0.42f, 1f),
                    new int[]{Theme.GLOW_SIDE, Theme.GLOW_SIDE_END}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, bgPaint);
            bgPaint.setShader(null);
        }
        super.dispatchDraw(c);
    }

    private int muteColor() { return Theme.dark ? 0xFFA8B8D2 : 0xFF7A8BA6; }

    private GradientDrawable cardDrawable() {
        GradientDrawable g;
        if (Theme.dark) {
            g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xCC1D2F50, 0xCC0F1A2E});
            g.setStroke(dp(1), 0x24FFFFFF);
        } else {
            g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xECFFFFFF, 0xC8F2F7FF});
            g.setStroke(dp(1), 0xFFFFFFFF);
        }
        g.setCornerRadius(dp(20));
        return g;
    }

    private GradientDrawable softDrawable(int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.dark ? 0x1FFFFFFF : 0xA6FFFFFF);
        g.setStroke(dp(1), Theme.dark ? 0x22FFFFFF : 0xE6FFFFFF);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private GradientDrawable pillDrawable(String kind) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(999));
        if ("good".equals(kind)) g.setColor(Theme.dark ? 0x2E10B981 : 0x1F10B981);
        else if ("warn".equals(kind)) g.setColor(Theme.dark ? 0x33F59E0B : 0x24F59E0B);
        else if ("blue".equals(kind)) g.setColor(Theme.dark ? 0x2E6D87FF : 0x1C4F6BF0);
        else if ("red".equals(kind)) g.setColor(Theme.dark ? 0x33EF4444 : 0x1FEF4444);
        else {
            g.setColor(Theme.dark ? 0x24FFFFFF : 0xA6FFFFFF);
            g.setStroke(dp(1), Theme.dark ? 0x22FFFFFF : 0xE6FFFFFF);
        }
        return g;
    }

    private int pillColor(String kind) {
        if ("good".equals(kind)) return Theme.dark ? 0xFF6EE7B7 : 0xFF047857;
        if ("warn".equals(kind)) return Theme.dark ? 0xFFFCD34D : 0xFFB45309;
        if ("blue".equals(kind)) return Theme.dark ? 0xFFA5B6FF : 0xFF3F5BE8;
        if ("red".equals(kind)) return Theme.dark ? 0xFFFCA5A5 : 0xFFDC2626;
        return Theme.TEXT_SECONDARY;
    }

    private void stylePill(TextView tv, String kind) {
        tv.setBackground(pillDrawable(kind));
        tv.setTextColor(pillColor(kind));
    }

    private TextView tv(String s, int color, float sp, boolean bold) {
        TextView v = new TextView(ctx);
        v.setText(s);
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private TextView pillText(String s, String kind, float sp) {
        TextView v = tv(s, pillColor(kind), sp, true);
        v.setBackground(pillDrawable(kind));
        v.setPadding(dp(9), dp(4), dp(9), dp(4));
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private FrameLayout iconBox(String icon, int bgColor, int fgColor, int radius) {
        FrameLayout box = new FrameLayout(ctx);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgColor);
        g.setCornerRadius(dp(radius));
        box.setBackground(g);
        box.addView(new MijiaIcon(ctx, icon, fgColor), new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER));
        return box;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(VERTICAL);
        c.setBackground(cardDrawable());
        return c;
    }

    private LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    private LinearLayout.LayoutParams lpW(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    private void build() {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(65)));
        LinearLayout hl = new LinearLayout(ctx);
        hl.setOrientation(VERTICAL);
        LinearLayout titleRow = new LinearLayout(ctx);
        titleRow.setOrientation(HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(tv("米家", Theme.TEXT_PRIMARY, 29, true));
        statusPill = pillText("连接中…", "neutral", 11);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = dp(10);
        titleRow.addView(statusPill, slp);
        hl.addView(titleRow);
        TextView sub = tv("全屋智控 · 玄关 / 客厅 / 主卧 / 卫浴", muteColor(), 13, false);
        LinearLayout.LayoutParams sublp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sublp.topMargin = dp(3);
        hl.addView(sub, sublp);
        head.addView(hl, lpW(1f));

        LinearLayout scenes = new LinearLayout(ctx);
        scenes.setOrientation(HORIZONTAL);
        scenes.setGravity(Gravity.CENTER_VERTICAL);
        addScene(scenes, "home", "回家", MijiaIcon.HOME);
        addScene(scenes, "away", "离家", MijiaIcon.LEAVE);
        addScene(scenes, "sleep", "晚安", MijiaIcon.MOON);
        addScene(scenes, "movie", "观影", MijiaIcon.FILM);
        head.addView(scenes);
        addView(head);

        LinearLayout main = new LinearLayout(ctx);
        main.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams mlp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(500));
        mlp.topMargin = dp(10);
        addView(main, mlp);
        main.addView(buildLockCard(), lp(dp(430), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(VERTICAL);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        glp.leftMargin = dp(18);
        main.addView(grid, glp);

        LinearLayout row1 = new LinearLayout(ctx);
        row1.setOrientation(HORIZONTAL);
        grid.addView(row1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        row1.addView(buildLampCard(), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        c2.leftMargin = dp(16);
        row1.addView(buildBathCard(), c2);

        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        r2lp.topMargin = dp(16);
        grid.addView(row2, r2lp);
        row2.addView(buildRobotCard(), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams c4 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        c4.leftMargin = dp(16);
        row2.addView(buildExtraCard(), c4);

        LinearLayout events = card();
        events.setOrientation(HORIZONTAL);
        events.setGravity(Gravity.CENTER_VERTICAL);
        events.setPadding(dp(18), 0, dp(18), 0);
        LinearLayout.LayoutParams elp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        elp.topMargin = dp(14);
        addView(events, elp);
        LinearLayout evTitle = new LinearLayout(ctx);
        evTitle.setOrientation(HORIZONTAL);
        evTitle.setGravity(Gravity.CENTER_VERTICAL);
        evTitle.addView(new MijiaIcon(ctx, MijiaIcon.PULSE, Theme.ACCENT), lp(dp(18), dp(18)));
        TextView evt = tv("最近动态", Theme.ACCENT, 13, true);
        LinearLayout.LayoutParams evtlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        evtlp.leftMargin = dp(7);
        evTitle.addView(evt, evtlp);
        events.addView(evTitle);
        eventsText = tv("--", Theme.TEXT_SECONDARY, 12.3f, false);
        eventsText.setSingleLine(true);
        eventsText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams etlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etlp.leftMargin = dp(14);
        events.addView(eventsText, etlp);
        TextView more = tv("全部记录 ›", muteColor(), 11.8f, true);
        LinearLayout.LayoutParams mlp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp2.leftMargin = dp(10);
        events.addView(more, mlp2);
    }

    private void addScene(LinearLayout parent, final String id, String name, String icon) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(13), 0, dp(15), 0);
        b.setBackground(softDrawable(999));
        b.setClickable(true);
        b.addView(new MijiaIcon(ctx, icon, Theme.ACCENT), lp(dp(18), dp(18)));
        TextView t = tv(name, Theme.TEXT_SECONDARY, 13, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(7);
        b.addView(t, tlp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        blp.leftMargin = dp(9);
        parent.addView(b, blp);
        b.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                JSONObject c = new JSONObject();
                try { c.put("device", "scene"); c.put("action", "run"); c.put("scene", id); } catch (Exception ignored) {}
                sendCommand(c);
            }
        });
    }

    // __PART_B__

    private LinearLayout buildLockCard() {
        LinearLayout c = card();
        c.setPadding(dp(18), dp(18), dp(18), dp(16));

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        head.addView(iconBox(MijiaIcon.LOCK, Theme.dark ? 0x33F59E0B : 0x24F59E0B,
                Theme.dark ? 0xFFFBBF24 : 0xFFD97706, 13), lp(dp(38), dp(38)));
        LinearLayout ht = new LinearLayout(ctx);
        ht.setOrientation(VERTICAL);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(10);
        TextView kicker = tv("米家 · 门锁监控", Theme.dark ? 0xFFFDBA74 : 0xFFC2410C, 10.5f, true);
        kicker.setLetterSpacing(0.08f);
        ht.addView(kicker);
        TextView title = tv("入户门锁", Theme.TEXT_PRIMARY, 17.5f, true);
        LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttlp.topMargin = dp(3);
        ht.addView(title, ttlp);
        head.addView(ht, htlp);
        lockPill = pillText("已上锁", "good", 11.5f);
        head.addView(lockPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(26)));
        c.addView(head);

        FrameLayout cam = new FrameLayout(ctx);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(0xFF0F172A);
        cbg.setCornerRadius(dp(14));
        cam.setBackground(cbg);
        cam.setClipToOutline(true);
        LinearLayout.LayoutParams camlp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(222));
        camlp.topMargin = dp(12);
        c.addView(cam, camlp);
        lockCam = new ImageView(ctx);
        lockCam.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cam.addView(lockCam, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams trp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trp.gravity = Gravity.TOP;
        trp.setMargins(dp(10), dp(10), dp(10), 0);
        cam.addView(topRow, trp);
        camTag = tv("最近事件 · --:--", 0xFFFFFFFF, 11.3f, true);
        GradientDrawable tagBg = new GradientDrawable();
        tagBg.setColor(0xB30F172A);
        tagBg.setCornerRadius(dp(999));
        camTag.setBackground(tagBg);
        camTag.setPadding(dp(10), dp(5), dp(10), dp(5));
        topRow.addView(camTag);
        topRow.addView(new View(ctx), new LinearLayout.LayoutParams(0, dp(1), 1f));
        TextView subTag = tv("可视猫眼", 0xFFFFFFFF, 10.5f, true);
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(0x800A0F1C);
        stBg.setCornerRadius(dp(999));
        subTag.setBackground(stBg);
        subTag.setPadding(dp(9), dp(4), dp(9), dp(4));
        topRow.addView(subTag);

        LinearLayout botRow = new LinearLayout(ctx);
        botRow.setOrientation(HORIZONTAL);
        botRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams brp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brp.gravity = Gravity.BOTTOM;
        brp.setMargins(dp(12), 0, dp(12), dp(9));
        cam.addView(botRow, brp);
        TextView loc = tv("玄关 · 门外画面", 0xFFFFFFFF, 12, true);
        loc.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        botRow.addView(loc);
        botRow.addView(new View(ctx), new LinearLayout.LayoutParams(0, dp(1), 1f));
        camNote = tv("示意画面", 0xCCFFFFFF, 10, false);
        botRow.addView(camNote);

        lockEvent = tv("--", Theme.dark ? 0xFFFCD34D : 0xFFB45309, 12.2f, true);
        lockEvent.setSingleLine(true);
        lockEvent.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lelp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lelp.topMargin = dp(10);
        c.addView(lockEvent, lelp);

        LinearLayout acts = new LinearLayout(ctx);
        acts.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams alp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        alp.topMargin = dp(10);
        c.addView(acts, alp);
        TextView live = actionButton("实时画面", true);
        acts.addView(live, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.12f));
        TextView log = actionButton("开门记录", false);
        LinearLayout.LayoutParams loglp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        loglp.leftMargin = dp(8);
        acts.addView(log, loglp);
        btnUnlock = actionButton("远程开锁 · 长按", false);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.05f);
        ulp.leftMargin = dp(8);
        acts.addView(btnUnlock, ulp);
        live.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { Toast.makeText(ctx, "正在查看门外画面", Toast.LENGTH_SHORT).show(); }
        });
        log.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { Toast.makeText(ctx, "最近开门：" + lockEvent.getText(), Toast.LENGTH_SHORT).show(); }
        });
        final Runnable unlockTip = new Runnable() {
            @Override public void run() { Toast.makeText(ctx, "请长按 2 秒确认远程开锁（演示模式下模拟有人开门）", Toast.LENGTH_SHORT).show(); }
        };
        btnUnlock.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { unlockTip.run(); }
        });
        btnUnlock.setOnLongClickListener(new OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "lock"); cmd.put("action", "unlock"); cmd.put("confirm", true); } catch (Exception ignored) {}
                sendCommand(cmd);
                Toast.makeText(ctx, "已发送远程开锁指令", Toast.LENGTH_SHORT).show();
                return true;
            }
        });

        TextView hint = tv("远程开锁需长按 2 秒确认，避免误触", muteColor(), 10.2f, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(6);
        c.addView(hint, hlp);

        c.addView(new View(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout minis = new LinearLayout(ctx);
        minis.setOrientation(HORIZONTAL);
        minis.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        miniBattery = addMini(minis, "电池电量", "86%", false);
        miniDoor = addMini(minis, "门磁状态", "已关闭", true);
        miniAuto = addMini(minis, "自动落锁", "已开启", true);
        c.addView(minis);
        return c;
    }

    private TextView addMini(LinearLayout parent, String label, String value, boolean leftGap) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(softDrawable(12));
        box.setPadding(dp(10), dp(8), dp(8), dp(8));
        TextView l = tv(label, muteColor(), 10.3f, false);
        TextView v = tv(value, Theme.TEXT_PRIMARY, 13.5f, true);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(4);
        box.addView(l);
        box.addView(v, vlp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (leftGap) blp.leftMargin = dp(8);
        parent.addView(box, blp);
        return v;
    }

    private TextView actionButton(String text, boolean primary) {
        TextView b = tv(text, primary ? 0xFFFFFFFF : Theme.TEXT_SECONDARY, 12.8f, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        if (primary) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{Theme.dark ? 0xFF6D87FF : 0xFF4F6BF0, Theme.dark ? 0xFF93A9FF : 0xFF7B95FF});
            g.setCornerRadius(dp(999));
            b.setBackground(g);
        } else {
            b.setBackground(softDrawable(999));
        }
        b.setClickable(true);
        return b;
    }

    private LinearLayout buildLampCard() {
        LinearLayout c = card();
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        head.addView(iconBox(MijiaIcon.BULB, Theme.dark ? 0x33F59E0B : 0x29F59E0B,
                Theme.dark ? 0xFFFBBF24 : 0xFFD97706, 12), lp(dp(36), dp(36)));
        LinearLayout ht = new LinearLayout(ctx);
        ht.setOrientation(VERTICAL);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(10);
        ht.addView(tv("床头台灯", Theme.TEXT_PRIMARY, 16, true));
        TextView sub = tv("主卧 · 米家台灯", muteColor(), 10.8f, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        ht.addView(sub, slp);
        head.addView(ht, htlp);
        lampSwitch = new MijiaSwitch(ctx, true, false);
        lampSwitch.setOnToggle(new MijiaSwitch.OnToggle() {
            @Override public void onToggle(boolean on) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "lamp"); cmd.put("action", "set"); cmd.put("on", on); } catch (Exception ignored) {}
                sendCommand(cmd);
            }
        });
        head.addView(lampSwitch, new LinearLayout.LayoutParams(dp(42), dp(24)));
        c.addView(head);

        LinearLayout val = new LinearLayout(ctx);
        val.setOrientation(HORIZONTAL);
        val.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(10);
        c.addView(val, vlp);
        lampNum = tv("60%", Theme.TEXT_PRIMARY, 32, true);
        val.addView(lampNum);
        LinearLayout meta = new LinearLayout(ctx);
        meta.setOrientation(VERTICAL);
        lampMeta = tv("暖光 · 3000K", Theme.TEXT_PRIMARY, 13, true);
        meta.addView(lampMeta);
        TextView metaSub = tv("已开启 · 亮度 60%", muteColor(), 10.8f, false);
        LinearLayout.LayoutParams mslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mslp.topMargin = dp(3);
        meta.addView(metaSub, mslp);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.leftMargin = dp(10);
        mlp.bottomMargin = dp(3);
        val.addView(meta, mlp);

        lampSlider = new MijiaSlider(ctx);
        LinearLayout.LayoutParams sllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28));
        sllp.topMargin = dp(10);
        c.addView(lampSlider, sllp);
        lampSlider.setListener(new MijiaSlider.Listener() {
            @Override public void onChanging(int value) {
                updatingLamp = true;
                lampNum.setText(value + "%");
                updatingLamp = false;
            }
            @Override public void onChanged(int value) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "lamp"); cmd.put("action", "set"); cmd.put("on", true); cmd.put("brightness", value); } catch (Exception ignored) {}
                sendCommand(cmd);
            }
        });

        c.addView(new View(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout presets = new LinearLayout(ctx);
        presets.setOrientation(HORIZONTAL);
        addLampPreset(presets, "read", "阅读");
        addLampPreset(presets, "sleep", "助眠");
        addLampPreset(presets, "night", "夜灯");
        c.addView(presets, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));
        return c;
    }

    private void addLampPreset(LinearLayout parent, final String mode, String label) {
        TextView b = tv(label, Theme.TEXT_SECONDARY, 12, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(softDrawable(999));
        b.setClickable(true);
        b.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "lamp"); cmd.put("action", "preset"); cmd.put("mode", mode); } catch (Exception ignored) {}
                sendCommand(cmd);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        parent.addView(b, lp);
        lampPresets.put(mode, b);
    }

    private LinearLayout buildBathCard() {
        LinearLayout c = card();
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        head.addView(iconBox(MijiaIcon.BATH, Theme.dark ? 0x2906B6D4 : 0x2906B6D4,
                Theme.dark ? 0xFF67E8F9 : 0xFF0891B2, 12), lp(dp(36), dp(36)));
        LinearLayout ht = new LinearLayout(ctx);
        ht.setOrientation(VERTICAL);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(10);
        ht.addView(tv("浴霸", Theme.TEXT_PRIMARY, 16, true));
        TextView sub = tv("主卫 · 米家浴霸", muteColor(), 10.8f, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        ht.addView(sub, slp);
        head.addView(ht, htlp);
        bathPill = pillText("取暖中", "warn", 11.5f);
        head.addView(bathPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(26)));
        c.addView(head);

        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60));
        ilp.topMargin = dp(10);
        c.addView(info, ilp);
        bathTemp = addBathInfo(info, "当前室温", "24°C", false);
        bathHum = addBathInfo(info, "湿度", "62%", true);
        bathSet = addBathInfo(info, "设定暖风", "28°C", true);

        c.addView(new View(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout modes = new LinearLayout(ctx);
        modes.setOrientation(HORIZONTAL);
        addBathMode(modes, "heat", "取暖");
        addBathMode(modes, "vent", "换气");
        addBathMode(modes, "wind", "吹风");
        addBathMode(modes, "light", "照明");
        c.addView(modes, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        return c;
    }

    private TextView addBathInfo(LinearLayout parent, String label, String value, boolean gap) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(softDrawable(11));
        box.setPadding(dp(9), dp(5), dp(6), dp(5));
        TextView v = tv(value, Theme.TEXT_PRIMARY, 15, true);
        TextView l = tv(label, muteColor(), 10, false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(2);
        box.addView(v);
        box.addView(l, llp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (gap) blp.leftMargin = dp(8);
        parent.addView(box, blp);
        return v;
    }

    private void addBathMode(LinearLayout parent, final String mode, String label) {
        TextView b = tv(label, Theme.TEXT_SECONDARY, 12.5f, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setClickable(true);
        b.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "bath"); cmd.put("action", "toggle_mode"); cmd.put("mode", mode); } catch (Exception ignored) {}
                sendCommand(cmd);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = dp(6);
        parent.addView(b, lp);
        bathModes.put(mode, b);
    }

    // __PART_C__

    private Thread worker;

    private LinearLayout buildRobotCard() {
        LinearLayout c = card();
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        head.addView(iconBox(MijiaIcon.ROBOT, Theme.dark ? 0x336D87FF : 0x1F4F6BF0,
                Theme.dark ? 0xFFA5B6FF : 0xFF4F6BF0, 12), lp(dp(36), dp(36)));
        LinearLayout ht = new LinearLayout(ctx);
        ht.setOrientation(VERTICAL);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(10);
        ht.addView(tv("扫地机器人", Theme.TEXT_PRIMARY, 16, true));
        TextView sub = tv("客厅 · 米家扫拖", muteColor(), 10.8f, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        ht.addView(sub, slp);
        head.addView(ht, htlp);
        robotPill = pillText("清扫中", "blue", 11.5f);
        head.addView(robotPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(26)));
        c.addView(head);

        LinearLayout st = new LinearLayout(ctx);
        st.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.topMargin = dp(10);
        c.addView(st, stlp);
        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(VERTICAL);
        robotState = tv("正在清扫", Theme.TEXT_PRIMARY, 16, true);
        robotSub = tv("剩余约 32 分钟 · 已清扫 18㎡ / 30㎡", muteColor(), 10.8f, false);
        LinearLayout.LayoutParams rslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rslp.topMargin = dp(4);
        left.addView(robotState);
        left.addView(robotSub, rslp);
        st.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        robotBatt = tv("76%", Theme.TEXT_SECONDARY, 13, true);
        st.addView(robotBatt);

        robotBar = new MijiaBar(ctx);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(7));
        blp.topMargin = dp(10);
        c.addView(robotBar, blp);

        c.addView(new View(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout acts = new LinearLayout(ctx);
        acts.setOrientation(HORIZONTAL);
        btnRobotPause = actionButton("暂停", true);
        acts.addView(btnRobotPause, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        btnRobotCharge = actionButton("回充", false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        clp.leftMargin = dp(8);
        acts.addView(btnRobotCharge, clp);
        c.addView(acts, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        btnRobotPause.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "robot"); cmd.put("action", "pause"); } catch (Exception ignored) {}
                sendCommand(cmd);
            }
        });
        btnRobotCharge.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "robot"); cmd.put("action", "charge"); } catch (Exception ignored) {}
                sendCommand(cmd);
            }
        });
        return c;
    }

    private LinearLayout buildExtraCard() {
        LinearLayout c = card();
        c.setPadding(dp(16), dp(16), dp(16), dp(10));
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        head.addView(iconBox(MijiaIcon.GRID, Theme.dark ? 0x24FFFFFF : 0x1F64748B,
                Theme.dark ? 0xFFB6C4DC : 0xFF52627A, 12), lp(dp(36), dp(36)));
        LinearLayout ht = new LinearLayout(ctx);
        ht.setOrientation(VERTICAL);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(10);
        ht.addView(tv("其他设备", Theme.TEXT_PRIMARY, 16, true));
        TextView sub = tv("客厅 / 卧室 · 3 台", muteColor(), 10.8f, false);
        extraSub = sub;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        ht.addView(sub, slp);
        head.addView(ht, htlp);
        TextView more = tv("全部 ›", Theme.ACCENT, 11.5f, true);
        extraMore = more;
        head.addView(more);
        c.addView(head);

        LinearLayout list = new LinearLayout(ctx);
        extraList = list;
        list.setOrientation(VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(6);
        c.addView(list, llp);
        addExtraRow(list, "ceiling", 0xFFF59E0B);
        addExtraRow(list, "socket", 0xFF4F6BF0);
        addExtraRow(list, "curtain", 0xFF8B5CF6);
        return c;
    }

    private void addExtraRow(LinearLayout parent, final String id, int dotColor) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(47)));
        View dot = new View(ctx);
        GradientDrawable dg = new GradientDrawable();
        dg.setColor(dotColor);
        dg.setShape(GradientDrawable.OVAL);
        dot.setBackground(dg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.rightMargin = dp(8);
        row.addView(dot, dlp);
        LinearLayout names = new LinearLayout(ctx);
        names.setOrientation(VERTICAL);
        TextView name = tv("--", Theme.TEXT_PRIMARY, 12.8f, true);
        TextView sub = tv("--", muteColor(), 10.4f, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(3);
        names.addView(name);
        names.addView(sub, slp);
        row.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final MijiaSwitch sw = new MijiaSwitch(ctx, false, true);
        sw.setOnToggle(new MijiaSwitch.OnToggle() {
            @Override public void onToggle(boolean on) {
                JSONObject cmd = new JSONObject();
                try { cmd.put("device", "extra"); cmd.put("action", "toggle"); cmd.put("id", id); } catch (Exception ignored) {}
                sendCommand(cmd);
            }
        });
        row.addView(sw, new LinearLayout.LayoutParams(dp(34), dp(20)));
        parent.addView(row);
        ExtraRow er = new ExtraRow();
        er.id = id; er.dot = dot; er.name = name; er.sub = sub; er.sw = sw;
        extraRows.add(er);
    }

    // ------------------------------------------------------------ theme styling

    private void styleBathMode(TextView b, boolean active, boolean isHeat) {
        if (active) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    isHeat ? new int[]{0xFFFB923C, 0xFFF97316}
                            : new int[]{Theme.dark ? 0xFF6D87FF : 0xFF4F6BF0, Theme.dark ? 0xFF93A9FF : 0xFF7B95FF});
            g.setCornerRadius(dp(13));
            b.setBackground(g);
            b.setTextColor(0xFFFFFFFF);
        } else {
            b.setBackground(softDrawable(13));
            b.setTextColor(Theme.TEXT_SECONDARY);
        }
    }

    private void stylePreset(TextView b, boolean active) {
        if (active) {
            b.setBackground(pillDrawable("warn"));
            b.setTextColor(pillColor("warn"));
        } else {
            b.setBackground(softDrawable(999));
            b.setTextColor(Theme.TEXT_SECONDARY);
        }
    }

    // ------------------------------------------------------------ state render

    private String hm(long ts) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(ts));
    }

    private static String tempLabel(int k) {
        if (k <= 2500) return "暖黄光";
        if (k <= 3300) return "暖光";
        if (k <= 4500) return "中性光";
        return "冷白光";
    }

    private void renderState(JSONObject st) {
        if (st == null) return;
        boolean connected = st.optBoolean("connected", false);
        boolean demo = st.optBoolean("demo", true);
        if (connected) {
            statusPill.setText("米家已连接");
            stylePill(statusPill, "good");
        } else if (demo) {
            statusPill.setText("演示模式");
            stylePill(statusPill, "warn");
        } else {
            statusPill.setText("未连接");
            stylePill(statusPill, "red");
        }
        boolean camLive = st.has("cameraLive") ? st.optBoolean("cameraLive", false) : !demo;
        camNote.setText(camLive ? "实时画面" : "示意画面");

        // 门锁
        JSONObject lock = st.optJSONObject("lock");
        if (lock != null) {
            boolean locked = lock.optBoolean("locked", true);
            lockPill.setText(locked ? "已上锁" : "已打开");
            stylePill(lockPill, locked ? "good" : "warn");
            long lat = lock.optLong("lastEventAt", System.currentTimeMillis());
            String ltxt = lock.optString("lastEventText", "门锁状态正常");
            camTag.setText("最近事件 · " + hm(lat));
            lockEvent.setText(hm(lat) + " " + ltxt);
            miniBattery.setText(lock.optInt("battery", 0) + "%");
            miniDoor.setText(lock.optBoolean("doorClosed", true) ? "已关闭" : "已打开");
            miniAuto.setText(lock.optBoolean("autoLock", true) ? "已开启" : "已关闭");
        }

        // 台灯
        JSONObject devs = st.optJSONObject("devices");
        if (devs != null) {
            JSONObject lamp = devs.optJSONObject("lamp");
            if (lamp != null) {
                updatingLamp = true;
                boolean on = lamp.optBoolean("on", false);
                int br = lamp.optInt("brightness", 60);
                int tk = lamp.optInt("tempK", 3000);
                String mode = lamp.optString("mode", "sleep");
                lampSwitch.setOn(on);
                lampSlider.setValue(br);
                lampNum.setText(br + "%");
                lampMeta.setText(tempLabel(tk) + " · " + tk + "K");
                LinearLayout metaBox = (LinearLayout) ((LinearLayout) lampNum.getParent()).getChildAt(1);
                for (int i = 0; i < metaBox.getChildCount(); i++) {
                    View ch = metaBox.getChildAt(i);
                    if (ch instanceof TextView && ch != lampMeta) {
                        ((TextView) ch).setText((on ? "已开启" : "已关闭") + " · 亮度 " + br + "%");
                    }
                }
                stylePreset(lampPresets.get("read"), "read".equals(mode));
                stylePreset(lampPresets.get("sleep"), "sleep".equals(mode));
                stylePreset(lampPresets.get("night"), "night".equals(mode));
                updatingLamp = false;
            }
            JSONObject bath = devs.optJSONObject("bath");
            if (bath != null) {
                boolean heat = bath.optBoolean("heat", false);
                boolean vent = bath.optBoolean("vent", false);
                boolean wind = bath.optBoolean("wind", false);
                boolean light = bath.optBoolean("light", false);
                if (heat) { bathPill.setText("取暖中"); stylePill(bathPill, "warn"); }
                else if (vent) { bathPill.setText("换气中"); stylePill(bathPill, "blue"); }
                else if (wind) { bathPill.setText("吹风中"); stylePill(bathPill, "blue"); }
                else if (light) { bathPill.setText("照明中"); stylePill(bathPill, "good"); }
                else { bathPill.setText("已关闭"); stylePill(bathPill, "neutral"); }
                bathTemp.setText(Math.round(bath.optDouble("temp", 24)) + "°C");
                bathHum.setText(Math.round(bath.optDouble("humidity", 62)) + "%");
                bathSet.setText(bath.optInt("setTemp", 28) + "°C");
                styleBathMode(bathModes.get("heat"), heat, true);
                styleBathMode(bathModes.get("vent"), vent, false);
                styleBathMode(bathModes.get("wind"), wind, false);
                styleBathMode(bathModes.get("light"), light, false);
            }
            JSONObject robot = devs.optJSONObject("robot");
            if (robot != null) {
                String rs = robot.optString("state", "cleaning");
                int batt = robot.optInt("battery", 76);
                robotBatt.setText("电量 " + batt + "%");
                if ("paused".equals(rs)) {
                    robotPill.setText("已暂停"); stylePill(robotPill, "warn");
                    robotState.setText("已暂停");
                    robotSub.setText("已清扫 " + robot.optInt("areaDone", 0) + "㎡ / " + robot.optInt("areaTotal", 30) + "㎡");
                    btnRobotPause.setText("继续");
                    btnRobotCharge.setText("回充");
                } else if ("charging".equals(rs) || "charge_done".equals(rs)) {
                    boolean done = "charge_done".equals(rs);
                    robotPill.setText(done ? "已回充" : "回充中"); stylePill(robotPill, done ? "good" : "blue");
                    robotState.setText(done ? "已回充" : "回充中");
                    robotSub.setText(done ? "已回到充电座 · 电量 " + batt + "%" : "正在返回充电座…");
                    btnRobotPause.setText("暂停");
                    btnRobotCharge.setText("回充中");
                } else {
                    robotPill.setText("清扫中"); stylePill(robotPill, "blue");
                    robotState.setText("正在清扫");
                    robotSub.setText("剩余约 " + robot.optInt("remainMin", 32) + " 分钟 · 已清扫 "
                            + robot.optInt("areaDone", 0) + "㎡ / " + robot.optInt("areaTotal", 30) + "㎡");
                    btnRobotPause.setText("暂停");
                    btnRobotCharge.setText("回充");
                }
                int total = Math.max(1, robot.optInt("areaTotal", 30));
                robotBar.setFraction(robot.optInt("areaDone", 0) / (float) total);
            }
            JSONArray extras = devs.optJSONArray("extras");
            int exCount = extras == null ? 0 : extras.length();
            if (extraSub != null) extraSub.setText(exCount == 0 ? "当前无可控设备" : ("客厅 / 卧室 · " + exCount + " 台"));
            if (extraList != null) extraList.setVisibility(exCount == 0 ? GONE : VISIBLE);
            if (extraMore != null) extraMore.setVisibility(exCount == 0 ? GONE : VISIBLE);
            if (extras != null) {
                for (int i = 0; i < extraRows.size(); i++) {
                    ExtraRow er = extraRows.get(i);
                    JSONObject ex = null;
                    for (int j = 0; j < extras.length(); j++) {
                        JSONObject o = extras.optJSONObject(j);
                        if (o != null && er.id.equals(o.optString("id"))) { ex = o; break; }
                    }
                    if (ex == null) {
                        er.name.setText("--"); er.sub.setText(""); er.sw.setVisibility(GONE);
                    } else {
                        er.sw.setVisibility(VISIBLE);
                        er.name.setText(ex.optString("name", "--"));
                        er.sub.setText(ex.optString("sub", ""));
                        er.sw.setOn(ex.optBoolean("on", false));
                    }
                }
            }
        }

        JSONArray evs = st.optJSONArray("events");
        StringBuilder sb = new StringBuilder();
        if (evs != null) {
            int n = Math.min(evs.length(), 3);
            for (int i = 0; i < n; i++) {
                JSONObject e = evs.optJSONObject(i);
                if (e == null) continue;
                if (sb.length() > 0) sb.append("   ·   ");
                sb.append(hm(e.optLong("ts", 0))).append(" ").append(e.optString("text", ""));
            }
        }
        eventsText.setText(sb.length() == 0 ? "暂无动态" : sb.toString());
    }

    // ------------------------------------------------------------ network

    private String httpGet(String url, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setRequestMethod("GET");
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
        }
        c.disconnect();
        if (code < 200 || code >= 400) throw new Exception("HTTP " + code);
        return new String(bo.toByteArray(), "UTF-8");
    }

    private byte[] httpGetBytes(String url, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout + 2000);
        int code = c.getResponseCode();
        if (code < 200 || code >= 400) { c.disconnect(); throw new Exception("HTTP " + code); }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        c.disconnect();
        return bo.toByteArray();
    }

    private void sendCommand(final JSONObject cmd) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(homeBase() + "/api/home/command").openConnection();
                    c.setConnectTimeout(2500);
                    c.setReadTimeout(3500);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    c.getOutputStream().write(cmd.toString().getBytes("UTF-8"));
                    int code = c.getResponseCode();
                    InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    if (in != null) {
                        byte[] buf = new byte[4096]; int n;
                        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                        in.close();
                    }
                    c.disconnect();
                    final JSONObject res = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
                    final boolean ok = res.optBoolean("ok", false);
                    final String err = res.optString("error", "");
                    final JSONObject st = res.optJSONObject("state");
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (ok) {
                                if (st != null) renderState(st);
                            } else if (!err.isEmpty()) {
                                Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(ctx, "家居服务未连接：" + homeBase(), Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        }, "MijiaCmd").start();
    }

    // ------------------------------------------------------------ lifecycle

    public void start() {
        if (running) return;
        running = true;
        lastCamTs = -1;
        worker = new Thread(new Runnable() {
            @Override public void run() {
                while (running) {
                    try {
                        String js = httpGet(homeBase() + "/api/home/state", 2500);
                        final JSONObject st = new JSONObject(js);
                        ui.post(new Runnable() {
                            @Override public void run() { if (running) renderState(st); }
                        });
                        JSONObject lock = st.optJSONObject("lock");
                        long cts = lock == null ? 0 : lock.optLong("cameraTs", 0);
                        boolean camLive = st.optBoolean("cameraLive", false);
                        long camNow = System.currentTimeMillis();
                        if (cts != lastCamTs || camBitmap == null || (camLive && camNow - lastCamAt >= 700)) {
                            try {
                                int camTimeout = (camLive && camBitmap != null && cts == lastCamTs) ? 3500 : 9000;
                                byte[] data = httpGetBytes(homeBase() + "/api/home/camera.jpg?ts=" + cts + "&t=" + camNow, camTimeout);
                                final Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                                if (bmp != null) {
                                    camBitmap = bmp;
                                    lastCamTs = cts;
                                    lastCamAt = System.currentTimeMillis();
                                    ui.post(new Runnable() {
                                        @Override public void run() {
                                            if (lockCam != null) lockCam.setImageBitmap(bmp);
                                        }
                                    });
                                }
                            } catch (Exception ignored) {}
                        }
                    } catch (final Exception e) {
                        ui.post(new Runnable() {
                            @Override public void run() {
                                if (running) { statusPill.setText("未连接"); stylePill(statusPill, "red"); }
                            }
                        });
                    }
                    for (int i = 0; i < 15 && running; i++) {
                        try { Thread.sleep(100); } catch (InterruptedException ie) { break; }
                    }
                }
            }
        }, "MijiaPoll");
        worker.start();
    }

    public void stop() {
        running = false;
        worker = null;
    }
}
