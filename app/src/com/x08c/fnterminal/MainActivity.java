package com.x08c.fnterminal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * 飞牛终端 v2.0：X08C 专用极简 Kiosk。
 * 首页（时钟/天气/正在播放/NAS/飞牛系统）· 音乐（内置原生播放器）· 市场 · 监控 · 设置。
 */
public class MainActivity extends Activity implements HomeView.Listener, MusicView.Listener, MusicLibraryView.Listener {

    private static final String PREFS = "fnterm";
    private static final String DEF_FNOS = "http://192.168.1.10:5666";
    private static final String DEF_GLANCES = "http://192.168.1.10:61208";
    private static final String DEF_MUSIC = "http://192.168.1.10:5666";

    private static final int PAGE_HOME = 0;
    private static final int PAGE_MUSIC = 1;
    private static final int PAGE_MIJIA = 2;
    private static final int PAGE_MESSAGES = 3;
    private static final int PAGE_MONITOR = 4;
    private static final int PAGE_LIBRARY = 5;

    private SharedPreferences prefs;
    private MusicPlayerManager player;

    private HomeView homeView;
    private MusicView musicView;
    private MarketView marketView;
    private MijiaView mijiaView;
    private MonitorView monitorView;
    private MusicLibraryView libraryView;
    private TextView sectionView;
    private TextView clockView;
    private final ArrayList<TextView> navViews = new ArrayList<TextView>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int currentPage = PAGE_HOME;
    private boolean resumed = false;

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (clockView != null) {
                clockView.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
            }
            handler.postDelayed(this, 10000);
        }
    };

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.init(this);
        AlarmScheduler.rescheduleAll(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        player = MusicPlayerManager.get(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
        String def = prefs.getString("default_tab", "home");
        int start = PAGE_HOME;
        if ("music".equals(def)) start = PAGE_MUSIC;
        else if ("monitor".equals(def)) start = PAGE_MONITOR;
        int extra = getIntent().getIntExtra("start_page", -1);
        if (extra >= 0) { start = extra; getIntent().removeExtra("start_page"); }
        showPage(start);
        handler.post(clockTick);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        GradientDrawable rootBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Theme.BG1, Theme.BG2, Theme.BG3, Theme.BG4});
        root.setBackground(rootBg);

        homeView = new HomeView(this);
        homeView.setListener(this);
        musicView = new MusicView(this);
        musicView.setListener(this);
        marketView = new MarketView(this);
        mijiaView = new MijiaView(this);
        monitorView = new MonitorView(this);
        libraryView = new MusicLibraryView(this);
        libraryView.setListener(this);

        addPage(root, homeView);
        addPage(root, musicView);
        addPage(root, mijiaView);
        addPage(root, marketView);
        addPage(root, monitorView);
        addPage(root, libraryView);

        // 顶部状态条
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(0x00FFFFFF);
        top.setPadding(dp(44), 0, dp(44), 0);

        TextView title = new TextView(this);
        title.setText("飞牛终端");
        title.setTextColor(Theme.TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title);

        sectionView = new TextView(this);
        sectionView.setText("");
        sectionView.setTextColor(Theme.TEXT_TERTIARY);
        sectionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sectionView.setPadding(dp(10), 0, 0, 0);
        top.addView(sectionView);

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, dp(1), 1f));

        clockView = new TextView(this);
        clockView.setTextColor(Theme.TEXT_PRIMARY);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        clockView.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(clockView);

        root.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40), Gravity.TOP));

        // 底部导航
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);
        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(Theme.CHIP_FILL);
        dockBg.setCornerRadius(dp(20));
        dockBg.setStroke(dp(1), Theme.DOCK_STROKE);
        bottom.setBackground(dockBg);
        bottom.setPadding(dp(8), dp(8), dp(8), dp(8));

        addNav(bottom, "首页", new Runnable() {
            @Override
            public void run() { showPage(PAGE_HOME); }
        });
        addNav(bottom, "音乐", new Runnable() {
            @Override
            public void run() { showPage(PAGE_MUSIC); }
        });
        addNav(bottom, "米家", new Runnable() {
            @Override
            public void run() { showPage(PAGE_MIJIA); }
        });
        addNav(bottom, "市场", new Runnable() {
            @Override
            public void run() { showPage(PAGE_MESSAGES); }
        });
        addNav(bottom, "监控", new Runnable() {
            @Override
            public void run() { showPage(PAGE_MONITOR); }
        });
        addNav(bottom, "设置", new Runnable() {
            @Override
            public void run() { showSettings(); }
        });

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(70), Gravity.BOTTOM);
        blp.leftMargin = dp(44);
        blp.rightMargin = dp(44);
        blp.bottomMargin = dp(14);
        root.addView(bottom, blp);
        setContentView(root);
    }

    private void addPage(FrameLayout root, View v) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.topMargin = dp(40);
        lp.bottomMargin = dp(96);
        v.setVisibility(View.GONE);
        root.addView(v, lp);
    }

    private void addNav(LinearLayout bar, String label, final Runnable onClick) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setClickable(true);
        tv.setFocusable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x00000000);
        bg.setCornerRadius(dp(14));
        tv.setBackground(bg);
        tv.setTextColor(Theme.NAV_TEXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(54), 1f);
        lp.setMargins(dp(5), 0, dp(5), 0);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { onClick.run(); }
        });
        navViews.add(tv);
        bar.addView(tv);
    }

    private void updateNav(int page) {
        for (int i = 0; i < navViews.size(); i++) {
            TextView tv = navViews.get(i);
            boolean active = (i == page);
            GradientDrawable bg = new GradientDrawable();
            if (active) {
                bg.setColors(new int[]{Theme.NAV_ACTIVE_1, Theme.NAV_ACTIVE_2});
                bg.setOrientation(GradientDrawable.Orientation.TL_BR);
            } else {
                bg.setColor(0x00000000);
            }
            bg.setCornerRadius(dp(14));
            if (active) bg.setStroke(dp(1), Theme.NAV_STROKE);
            tv.setBackground(bg);
            tv.setTextColor(active ? Theme.TEXT_PRIMARY : Theme.NAV_TEXT);
        }
    }

    private void stopAllTimers() {
        homeView.setVisible(false);
        musicView.setVisible(false);
        marketView.stop();
        mijiaView.stop();
        monitorView.stop();
        libraryView.setVisible(false);
    }

    private void showPage(int page) {
        stopAllTimers();
        homeView.setVisibility(View.GONE);
        musicView.setVisibility(View.GONE);
        marketView.setVisibility(View.GONE);
        mijiaView.setVisibility(View.GONE);
        monitorView.setVisibility(View.GONE);
        libraryView.setVisibility(View.GONE);

        currentPage = page;
        String name = "首页";
        if (page == PAGE_HOME) {
            homeView.setVisibility(View.VISIBLE);
            homeView.refreshNow();
            homeView.setVisible(true);
            name = "首页";
        } else if (page == PAGE_MUSIC) {
            // 还没有正在播放的歌曲时，点「音乐」直接进入曲库，避免停在空播放页
            if (player.currentTrack() == null && (player.loggedIn || player.neteaseLoggedIn())) {
                showPage(PAGE_LIBRARY);
                return;
            }
            musicView.setVisibility(View.VISIBLE);
            musicView.setVisible(true);
            name = "音乐";
        } else if (page == PAGE_MIJIA) {
            mijiaView.setVisibility(View.VISIBLE);
            mijiaView.start();
            name = "米家";
        } else if (page == PAGE_MESSAGES) {
            marketView.setVisibility(View.VISIBLE);
            marketView.start();
            name = "市场";
        } else if (page == PAGE_MONITOR) {
            monitorView.setVisibility(View.VISIBLE);
            monitorView.start();
            name = "监控";
        } else if (page == PAGE_LIBRARY) {
            libraryView.setVisibility(View.VISIBLE);
            libraryView.setVisible(true);
            name = "曲库";
        }
        if (sectionView != null) sectionView.setText("· " + name);
        updateNav(page <= 4 ? page : PAGE_MUSIC);
    }

    // ------------------------------------------------------------ listeners

    @Override
    public void onThemeChanged() {
        getIntent().putExtra("start_page", PAGE_HOME);
        recreate();
    }

    @Override
    public void openTab(int tab) {
        if (tab >= PAGE_HOME && tab <= PAGE_MONITOR) showPage(tab);
    }

    @Override
    public void musicPrev() {
        player.prev();
    }

    @Override
    public void musicToggle() {
        player.toggle();
    }

    @Override
    public void musicNext() {
        player.next(false);
    }

    @Override
    public void onLoginRequested() {
        showMusicLogin();
    }

    @Override
    public void onOpenLibrary() {
        showPage(PAGE_LIBRARY);
    }

    @Override
    public void onBackToPlayer() {
        if (player.currentTrack() != null) showPage(PAGE_MUSIC);
        else showPage(PAGE_HOME);
    }

    // ------------------------------------------------------------ dialogs

    private EditText addField(LinearLayout box, String label, String value, int inputType) {
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(Theme.TEXT_HINT);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lbl.setPadding(0, dp(10), 0, dp(3));
        box.addView(lbl);

        EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setInputType(inputType);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        et.setTextColor(Color.WHITE);
        et.setText(value == null ? "" : value);
        box.addView(et);
        return et;
    }

    private String normalizeUrl(String s, String def) {
        s = s == null ? "" : s.trim();
        if (s.isEmpty()) return def;
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private void showMusicLogin() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        box.setPadding(p, dp(4), p, dp(4));

        final EditText eUrl = addField(box, "音乐服务器地址", prefs.getString("music_url", DEF_MUSIC), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText eUser = addField(box, "飞牛音乐账号", prefs.getString("music_user", ""), InputType.TYPE_CLASS_TEXT);
        final EditText ePass = addField(box, "密码", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        ePass.setImeOptions(EditorInfo.IME_ACTION_DONE);

        TextView tip = new TextView(this);
        tip.setText("在 fnOS「音乐」里创建/使用的音乐账号，不是 NAS 登录密码。登录一次后自动保持，下次打开直接播放。");
        tip.setTextColor(Theme.TEXT_TERTIARY);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tip.setPadding(0, dp(12), 0, 0);
        tip.setLineSpacing(dp(3), 1f);
        box.addView(tip);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        final AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("登录飞牛音乐")
                .setView(sv)
                .setPositiveButton("登录", null)
                .setNegativeButton("取消", null)
                .create();
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String url = normalizeUrl(eUrl.getText().toString(), DEF_MUSIC);
                final String user = eUser.getText().toString().trim();
                final String pass = ePass.getText().toString();
                if (user.isEmpty() || pass.isEmpty()) {
                    toast("请填写账号和密码");
                    return;
                }
                prefs.edit().putString("music_url", url).apply();
                dlg.dismiss();
                toast("正在登录…");
                player.login(user, pass, new MusicPlayerManager.Callback() {
                    @Override
                    public void onDone(boolean ok, String message) {
                        toast(ok ? "登录成功，正在读取曲库" : "登录失败：" + message);
                        if (ok) {
                            libraryView.preferFnLibrary();
                            showPage(PAGE_LIBRARY);
                        }
                    }
                });
            }
        });
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        box.setPadding(p, dp(4), p, dp(4));

        final EditText eFnos = addField(box, "飞牛 fnOS 网页地址", prefs.getString("fnos_url", DEF_FNOS), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText eGla = addField(box, "Glances 监控地址（默认 :61208）", prefs.getString("glances_url", DEF_GLANCES), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText eMus = addField(box, "飞牛音乐服务器地址（默认 :5666）", prefs.getString("music_url", DEF_MUSIC), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText eNcm = addField(box, "网易云桥接地址（默认 192.168.1.10:3010）", prefs.getString("ncm_url", "http://192.168.1.10:3010"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText eCity = addField(box, "天气城市名（默认 上海）", prefs.getString("weather_city", "上海"), InputType.TYPE_CLASS_TEXT);
        final EditText eLat = addField(box, "天气纬度（默认 31.230）", prefs.getString("weather_lat", "31.230"), InputType.TYPE_CLASS_TEXT);
        final EditText eLon = addField(box, "天气经度（默认 121.474）", prefs.getString("weather_lon", "121.474"), InputType.TYPE_CLASS_TEXT);

        TextView lbl = new TextView(this);
        lbl.setText("启动时默认显示");
        lbl.setTextColor(Theme.TEXT_HINT);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lbl.setPadding(0, dp(14), 0, dp(4));
        box.addView(lbl);

        final RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton rbHome = new RadioButton(this);
        rbHome.setText("首页");
        rbHome.setId(View.generateViewId());
        final RadioButton rbMusic = new RadioButton(this);
        rbMusic.setText("音乐");
        rbMusic.setId(View.generateViewId());
        final RadioButton rbMonitor = new RadioButton(this);
        rbMonitor.setText("监控");
        rbMonitor.setId(View.generateViewId());
        rg.addView(rbHome);
        rg.addView(rbMusic);
        rg.addView(rbMonitor);
        String defTab = prefs.getString("default_tab", "home");
        if ("music".equals(defTab)) rbMusic.setChecked(true);
        else if ("monitor".equals(defTab)) rbMonitor.setChecked(true);
        else rbHome.setChecked(true);
        box.addView(rg);

        TextView tip = new TextView(this);
        tip.setText("提示：修改音乐服务器地址后需要在「音乐」页重新登录音乐账号；曲库入口在音乐播放页右下角。");
        tip.setTextColor(Theme.TEXT_TERTIARY);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tip.setPadding(0, dp(12), 0, dp(4));
        box.addView(tip);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("飞牛终端设置")
                .setView(sv)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String oldMusic = prefs.getString("music_url", DEF_MUSIC);
                        String newMusic = normalizeUrl(eMus.getText().toString(), DEF_MUSIC);
                        prefs.edit()
                                .putString("fnos_url", normalizeUrl(eFnos.getText().toString(), DEF_FNOS))
                                .putString("glances_url", normalizeUrl(eGla.getText().toString(), DEF_GLANCES))
                                .putString("music_url", newMusic)
                                .putString("ncm_url", normalizeUrl(eNcm.getText().toString(), "http://192.168.1.10:3010"))
                                .putString("weather_city", eCity.getText().toString().trim().isEmpty() ? "上海" : eCity.getText().toString().trim())
                                .putString("weather_lat", eLat.getText().toString().trim().isEmpty() ? "31.230" : eLat.getText().toString().trim())
                                .putString("weather_lon", eLon.getText().toString().trim().isEmpty() ? "121.474" : eLon.getText().toString().trim())
                                .putString("default_tab", rbMusic.isChecked() ? "music" : (rbMonitor.isChecked() ? "monitor" : "home"))
                                .apply();
                        if (!oldMusic.equals(newMusic)) player.logout();
                        homeView.refreshNow();
                        marketView.stop();
                        toast("已保存");
                        showPage(currentPage == PAGE_LIBRARY ? PAGE_MUSIC : currentPage);
                    }
                })
                .setNeutralButton("系统设置", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            startActivity(new Intent(Settings.ACTION_SETTINGS));
                        } catch (Exception e) {
                            toast("无法打开系统设置");
                        }
                    }
                })
                .setNegativeButton("关闭", null)
                .create();
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ lifecycle

    private void hideSystemUi() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("from_overlay", false)) {
            // 从悬浮“返回终端”按钮回来：直接回首页
            showPage(PAGE_HOME);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        Overlay.hide();
        hideSystemUi();
        // 恢复当前页的定时刷新（音乐继续后台播放，不因切页中断）
        if (currentPage == PAGE_HOME) homeView.setVisible(true);
        else if (currentPage == PAGE_MUSIC) musicView.setVisible(true);
        else if (currentPage == PAGE_MIJIA) mijiaView.start();
        else if (currentPage == PAGE_MESSAGES) marketView.start();
        else if (currentPage == PAGE_MONITOR) monitorView.start();
        else if (currentPage == PAGE_LIBRARY) libraryView.setVisible(true);
    }

    @Override
    protected void onPause() {
        resumed = false;
        stopAllTimers();
        // 离开飞牛终端（打开系统设置等）时显示“返回终端”悬浮按钮
        try { Overlay.show(this); } catch (Exception ignored) {}
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (currentPage == PAGE_LIBRARY) {
            if (player.currentTrack() != null) showPage(PAGE_MUSIC);
            else showPage(PAGE_HOME);
        } else if (currentPage != PAGE_HOME) {
            showPage(PAGE_HOME);
        }
        // 首页按返回键不退出，避免误触离开终端
    }

    @Override
    protected void onDestroy() {
        Overlay.hide();
        handler.removeCallbacksAndMessages(null);
        if (homeView != null) homeView.setVisible(false);
        if (musicView != null) musicView.setVisible(false);
        if (marketView != null) marketView.stop();
        if (mijiaView != null) mijiaView.stop();
        if (monitorView != null) monitorView.stop();
        super.onDestroy();
    }
}
