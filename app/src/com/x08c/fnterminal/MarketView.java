package com.x08c.fnterminal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 飞牛市场：仿官方应用中心——左侧官方分类栏 + 来源筛选 + 应用列表 + 系统更新检查 + 一键安装。 */
public class MarketView extends LinearLayout {
    private static final String CAT_INSTALLED = "__installed__";
    private final MusicPlayerManager pm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LinearLayout sidebarBox, listBox, chipsRow;
    private final ScrollView listScroll;
    private final TextView status, sysCurrent, sysDetail, sysBadge, checkBtn, listStatus;
    private final EditText searchInput;
    private final LinearLayout searchRow;
    private final Map<String, LinearLayout> catRowViews = new LinkedHashMap<String, LinearLayout>();
    private final Map<String, String> catNames = new LinkedHashMap<String, String>();
    private final Map<String, TextView> chipViews = new LinkedHashMap<String, TextView>();
    private TextView installedCountView;
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> iconCache = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap v) { return v == null ? 0 : v.getByteCount() / 1024; }
    };
    private volatile boolean running = false, loadingStore = false, loadingInstalled = false;
    private String currentCat = "";      // "" 全部 / "__installed__" 已安装 / 官方分类 key
    private String currentSource = "";   // "" 全部 / official / thirdparty / opensource
    private String query = "";

    public MarketView(Context context) {
        super(context);
        pm = MusicPlayerManager.get(context);
        setOrientation(VERTICAL);
        setBackgroundColor(0x00000000);
        setPadding(dp(22), dp(10), dp(22), dp(6));

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tv("飞牛市场", Theme.TEXT_PRIMARY, 24, true));
        status = tv("正在连接飞牛市场服务…", Theme.TEXT_TERTIARY, 13, false);
        status.setSingleLine(true); status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setPadding(dp(12), 0, 0, 0);
        head.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = pill("刷新", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 13.5f);
        refresh.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) {
            toast("正在刷新…"); loadOverview(); loadMeta();
            if (CAT_INSTALLED.equals(currentCat)) loadInstalled(); else loadStore(true);
        }});
        head.addView(refresh);
        addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        // 系统更新卡片
        LinearLayout sysCard = new LinearLayout(context);
        sysCard.setOrientation(HORIZONTAL); sysCard.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColors(new int[]{Theme.GLASS_STRONG, Theme.GLASS_TINT});
        sbg.setOrientation(GradientDrawable.Orientation.TL_BR);
        sbg.setCornerRadius(dp(20)); sbg.setStroke(dp(1), Theme.CARD_STROKE);
        sysCard.setBackground(sbg); sysCard.setPadding(dp(16), dp(9), dp(12), dp(9));
        LinearLayout sysLeft = new LinearLayout(context); sysLeft.setOrientation(VERTICAL);
        LinearLayout sysTop = new LinearLayout(context); sysTop.setOrientation(HORIZONTAL); sysTop.setGravity(Gravity.CENTER_VERTICAL);
        sysTop.addView(tv("飞牛系统更新", Theme.TEXT_TERTIARY, 12, true));
        sysBadge = tv("检查中…", 0xFFFFFFFF, 11, true);
        sysBadge.setPadding(dp(9), dp(2), dp(9), dp(3));
        GradientDrawable bbg = new GradientDrawable(); bbg.setColor(Theme.TEXT_MUTED); bbg.setCornerRadius(dp(10)); sysBadge.setBackground(bbg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.leftMargin = dp(8); sysTop.addView(sysBadge, bLp);
        sysLeft.addView(sysTop);
        sysCurrent = tv("当前版本 v--", Theme.TEXT_PRIMARY, 18, true);
        sysCurrent.setPadding(0, dp(3), 0, 0); sysLeft.addView(sysCurrent);
        sysDetail = tv("正在读取版本信息…", Theme.TEXT_TERTIARY, 12, false);
        sysDetail.setSingleLine(true); sysDetail.setEllipsize(android.text.TextUtils.TruncateAt.END); sysLeft.addView(sysDetail);
        sysCard.addView(sysLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        checkBtn = pill("检查更新", Theme.ACCENT, Color.WHITE, 13.5f);
        checkBtn.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { checkSystemUpdate(); }});
        sysCard.addView(checkBtn);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.topMargin = dp(2); sclp.bottomMargin = dp(8); addView(sysCard, sclp);

        // 主体：左侧官方分类栏 + 右侧内容
        LinearLayout main = new LinearLayout(context);
        main.setOrientation(HORIZONTAL);

        ScrollView sideScroll = new ScrollView(context);
        sideScroll.setVerticalScrollBarEnabled(false);
        sideScroll.setBackground(round(Theme.PANEL_FILL, Theme.CARD_STROKE, 18));
        sidebarBox = new LinearLayout(context);
        sidebarBox.setOrientation(VERTICAL);
        sidebarBox.setPadding(dp(6), dp(6), dp(6), dp(6));
        sideScroll.addView(sidebarBox);
        LinearLayout.LayoutParams sideLp = new LinearLayout.LayoutParams(dp(166), ViewGroup.LayoutParams.MATCH_PARENT);
        main.addView(sideScroll, sideLp);

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rightLp.leftMargin = dp(12);

        // 搜索行
        searchRow = new LinearLayout(context);
        searchRow.setOrientation(HORIZONTAL); searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchInput = new EditText(context);
        searchInput.setHint("搜索应用名称（如 音乐、下载、网盘）");
        searchInput.setHintTextColor(Theme.TEXT_HINT);
        searchInput.setTextColor(Theme.TEXT_PRIMARY);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        searchInput.setSingleLine(true);
        searchInput.setPadding(dp(14), 0, dp(10), 0);
        searchInput.setBackground(round(Theme.CARD_FILL, Theme.CARD_STROKE, 15));
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                    doSearch(); return true;
                }
                return false;
            }
        });
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, dp(38), 1f));
        TextView searchBtn = pill("搜索", Theme.SOFT_FILL, Theme.TEXT_PRIMARY, 13.5f);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        sblp.leftMargin = dp(8); searchBtn.setPadding(dp(16), 0, dp(16), 0); searchBtn.setGravity(Gravity.CENTER);
        searchBtn.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { doSearch(); }});
        searchRow.addView(searchBtn, sblp);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srlp.bottomMargin = dp(5); right.addView(searchRow, srlp);

        // 来源筛选（飞牛官方 / 社区 / 开源）
        chipsRow = new LinearLayout(context);
        chipsRow.setOrientation(HORIZONTAL); chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crlp.bottomMargin = dp(4); right.addView(chipsRow, crlp);

        listStatus = tv("正在加载应用中心…", Theme.TEXT_TERTIARY, 12, false);
        listStatus.setPadding(dp(2), dp(2), 0, dp(4));
        right.addView(listStatus, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        listScroll = new ScrollView(context); listScroll.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(context); listBox.setOrientation(VERTICAL); listBox.setPadding(0, dp(1), 0, dp(24));
        listScroll.addView(listBox);
        right.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        main.addView(right, rightLp);
        addView(main, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private GradientDrawable round(int color, int stroke, int radiusDp) {
        GradientDrawable bg = new GradientDrawable(); bg.setColor(color);
        if (stroke != 0) bg.setStroke(dp(1), stroke);
        bg.setCornerRadius(dp(radiusDp)); return bg;
    }
    private TextView tv(String s, int color, float sp, boolean bold) {
        TextView t = new TextView(getContext()); t.setText(s); t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
    }
    private TextView pill(String text, int bgColor, int textColor, float sizeSp) {
        TextView tv = tv(text, textColor, sizeSp, true); tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(bgColor); bg.setCornerRadius(dp(18));
        tv.setBackground(bg); tv.setClickable(true); return tv;
    }
    private String bridge() {
        String b = pm.prefs().getString("market_url", "http://192.168.1.10:3014").trim();
        if (b.isEmpty()) b = "http://192.168.1.10:3014";
        if (!b.startsWith("http://") && !b.startsWith("https://")) b = "http://" + b;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }
    private String nasBase() {
        String b = pm.prefs().getString("fnos_url", "http://192.168.1.10:5666").trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }
    private String http(String url, String method, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout); c.setReadTimeout(timeout + 8000); c.setRequestMethod(method);
        if ("POST".equals(method)) { c.setDoOutput(true); c.getOutputStream().close(); }
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) { byte[] buf = new byte[4096]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close(); }
        c.disconnect();
        String text = new String(bo.toByteArray(), "UTF-8");
        if (code < 200 || code >= 400) throw new Exception("HTTP " + code);
        return text;
    }
    private void toast(final String s) { ui.post(new Runnable() { public void run() { Toast.makeText(getContext(), s, Toast.LENGTH_SHORT).show(); } }); }
    private void setStatus(final String s, final int color) { ui.post(new Runnable() { public void run() { status.setTextColor(color); status.setText(s); } }); }
    public void start() {
        if (running) return; running = true;
        loadOverview(); loadMeta();
        if (CAT_INSTALLED.equals(currentCat)) loadInstalled(); else loadStore(false);
    }
    public void stop() { running = false; }

    // ---------- 分类栏与来源筛选 ----------
    private void loadMeta() {
        io.execute(new Runnable() { @Override public void run() {
            try {
                JSONObject meta = new JSONObject(http(bridge() + "/api/market/meta", "GET", 4000));
                final JSONArray cats = meta.optJSONArray("categories");
                final JSONArray srcs = meta.optJSONArray("sources");
                final int instCount = meta.optInt("installedCount", 0);
                ui.post(new Runnable() { public void run() {
                    if (running) { buildSidebar(cats, instCount); buildSourceChips(srcs); }
                }});
            } catch (Exception ignored) {}
        }});
    }
    private void buildSidebar(JSONArray cats, int instCount) {
        sidebarBox.removeAllViews(); catRowViews.clear(); catNames.clear();
        addCatRow("", "全部", "");
        addCatRow(CAT_INSTALLED, "已安装", String.valueOf(instCount));
        if (installedCountView != null) installedCountView.setText(String.valueOf(instCount));
        catNames.put(CAT_INSTALLED, "已安装");
        if (cats != null) {
            for (int i = 0; i < cats.length(); i++) {
                JSONObject c = cats.optJSONObject(i); if (c == null) continue;
                String key = c.optString("key", ""), val = c.optString("value", key);
                catNames.put(key, val);
                addCatRow(key, val, String.valueOf(c.optInt("count", 0)));
            }
        }
        updateCatStyles();
    }
    private void addCatRow(final String key, String name, String count) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(8), 0);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(39));
        rlp.bottomMargin = dp(2);
        TextView nm = tv(name, Theme.TEXT_SECONDARY, 13.5f, false);
        nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView ct = tv(count, Theme.TEXT_HINT, 10.5f, false);
        row.addView(ct);
        if (CAT_INSTALLED.equals(key)) installedCountView = ct;
        row.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { selectCat(key); }});
        catRowViews.put(key, row);
        sidebarBox.addView(row, rlp);
    }
    private void updateCatStyles() {
        for (Map.Entry<String, LinearLayout> e : catRowViews.entrySet()) {
            boolean active = e.getKey().equals(currentCat);
            LinearLayout row = e.getValue();
            TextView nm = (TextView) row.getChildAt(0), ct = (TextView) row.getChildAt(1);
            if (active) {
                row.setBackground(round(Theme.ACCENT, 0, 12));
                nm.setTextColor(Color.WHITE); nm.setTypeface(Typeface.DEFAULT_BOLD);
                ct.setTextColor(0xCCFFFFFF);
            } else {
                row.setBackgroundColor(0x00000000);
                nm.setTextColor(Theme.TEXT_SECONDARY); nm.setTypeface(Typeface.DEFAULT);
                ct.setTextColor(Theme.TEXT_HINT);
            }
        }
    }
    private void buildSourceChips(JSONArray srcs) {
        chipsRow.removeAllViews(); chipViews.clear();
        addSourceChip("", "全部");
        if (srcs != null) {
            for (int i = 0; i < srcs.length(); i++) {
                JSONObject s = srcs.optJSONObject(i); if (s == null) continue;
                addSourceChip(s.optString("key", ""), s.optString("value", ""));
            }
        }
        updateChipStyles();
    }
    private void addSourceChip(final String key, String label) {
        TextView c = tv(label, Theme.TEXT_SECONDARY, 12.5f, true);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(13), dp(5), dp(13), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(7);
        c.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) {
            if (CAT_INSTALLED.equals(currentCat)) return;
            currentSource = key; updateChipStyles(); loadStore(false);
        }});
        chipViews.put(key, c); chipsRow.addView(c, lp);
    }
    private void updateChipStyles() {
        for (Map.Entry<String, TextView> e : chipViews.entrySet()) {
            boolean active = e.getKey().equals(currentSource);
            TextView c = e.getValue();
            c.setBackground(round(active ? Theme.ACCENT : Theme.PANEL_FILL, active ? 0 : Theme.SOFT_STROKE, 15));
            c.setTextColor(active ? Color.WHITE : Theme.TEXT_SECONDARY);
        }
    }
    private void selectCat(String key) {
        if (key == null) key = "";
        currentCat = key; updateCatStyles();
        boolean inst = CAT_INSTALLED.equals(key);
        searchRow.setVisibility(inst ? GONE : VISIBLE);
        chipsRow.setVisibility(inst ? GONE : VISIBLE);
        if (inst) loadInstalled(); else loadStore(false);
    }
    private void doSearch() {
        query = searchInput.getText().toString().trim();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        searchInput.clearFocus();
        if (CAT_INSTALLED.equals(currentCat)) selectCat(""); else loadStore(false);
    }

    // ---------- 系统更新 ----------
    private void loadOverview() {
        io.execute(new Runnable() { @Override public void run() {
            try {
                JSONObject root = new JSONObject(http(bridge() + "/api/overview", "GET", 3000));
                final JSONObject sys = root.optJSONObject("system");
                final int inst = root.optInt("installedCount", 0);
                ui.post(new Runnable() { public void run() {
                    if (!running) return;
                    if (sys != null) renderSystem(sys);
                    if (installedCountView != null) installedCountView.setText(String.valueOf(inst));
                }});
            } catch (final Exception e) { setStatus("未连接飞牛市场服务（" + bridge() + "）", 0xFFB91C1C); }
        }});
    }
    private void renderSystem(JSONObject sys) {
        if (sys == null) return;
        String cur = sys.optString("current", ""), latest = sys.optString("latest", cur);
        boolean up = sys.optBoolean("hasUpdate", false);
        String state = sys.optString("stateText", up ? "发现新版本" : "已是最新版本");
        sysCurrent.setText("当前版本 v" + (cur.isEmpty() ? "--" : cur));
        String detail = "最新版本 v" + (latest.isEmpty() ? "--" : latest) + " · " + state;
        if (sys.optBoolean("hasPendingReboot", false)) detail += " · 待重启生效";
        sysDetail.setText(detail); sysBadge.setText(state);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(up ? 0xFFE11D48 : 0xFF10B981); bg.setCornerRadius(dp(10));
        sysBadge.setBackground(bg); sysBadge.setTextColor(Color.WHITE);
    }
    private void checkSystemUpdate() {
        checkBtn.setText("检查中…"); checkBtn.setEnabled(false);
        io.execute(new Runnable() { @Override public void run() {
            try {
                final JSONObject sys = new JSONObject(http(bridge() + "/api/system/check", "POST", 8000));
                ui.post(new Runnable() { public void run() {
                    checkBtn.setText("检查更新"); checkBtn.setEnabled(true); renderSystem(sys);
                    toast(sys.optBoolean("hasUpdate", false) ? ("发现新版本 v" + sys.optString("latest", "")) : "已是最新版本");
                }});
            } catch (final Exception e) { ui.post(new Runnable() { public void run() { checkBtn.setText("检查更新"); checkBtn.setEnabled(true); toast("检查失败"); }}); }
        }});
    }

    // ---------- 应用列表 ----------
    private void showHint(String s) {
        listBox.removeAllViews(); TextView t = tv(s, Theme.TEXT_MUTED, 15, false);
        t.setGravity(Gravity.CENTER); t.setLineSpacing(dp(6), 1f); t.setPadding(dp(20), dp(60), dp(20), 0); listBox.addView(t);
    }
    private void loadStore(final boolean force) {
        if (loadingStore) return; loadingStore = true; setStatus("正在读取应用中心…", Theme.TEXT_TERTIARY);
        listStatus.setText("正在加载…");
        final String cat = currentCat, src = currentSource, qq = query;
        io.execute(new Runnable() { @Override public void run() {
            try {
                String url = bridge() + "/api/store?limit=60" + (force ? "&refresh=1" : "");
                if (!cat.isEmpty() && !CAT_INSTALLED.equals(cat)) url += "&tag=" + URLEncoder.encode(cat, "UTF-8");
                if (!src.isEmpty()) url += "&source=" + URLEncoder.encode(src, "UTF-8");
                if (!qq.isEmpty()) url += "&q=" + URLEncoder.encode(qq, "UTF-8");
                JSONObject root = new JSONObject(http(url, "GET", 4000));
                final JSONArray apps = root.optJSONArray("apps"); final int total = root.optInt("total", 0);
                ui.post(new Runnable() { public void run() {
                    loadingStore = false; if (!running || !currentCat.equals(cat) || !currentSource.equals(src) || !query.equals(qq)) return;
                    setStatus("飞牛应用中心 · 官方分类", Theme.TEXT_TERTIARY);
                    String catLabel = cat.isEmpty() ? "全部应用" : catNames.containsKey(cat) ? catNames.get(cat) : cat;
                    String srcLabel = sourceLabel(src);
                    if (!qq.isEmpty()) listStatus.setText("搜索「" + qq + "」找到 " + total + " 个应用");
                    else if (!src.isEmpty()) listStatus.setText(catLabel + " · " + srcLabel + " · 共 " + total + " 个");
                    else listStatus.setText(catLabel + " · 共 " + total + " 个 · 最近更新优先");
                    renderStore(apps, qq);
                }});
            } catch (final Exception e) {
                ui.post(new Runnable() { public void run() { loadingStore = false; setStatus("应用中心读取失败", 0xFFB91C1C);
                    listStatus.setText("读取失败"); if (listBox.getChildCount() == 0) showHint("无法连接飞牛市场服务\n请确认 NAS 桥接服务 :3014 已启动"); }});
            }
        }});
    }
    private String sourceLabel(String src) {
        if ("official".equals(src)) return "飞牛官方";
        if ("thirdparty".equals(src)) return "社区";
        if ("opensource".equals(src)) return "开源";
        return "全部来源";
    }
    private void loadInstalled() {
        if (loadingInstalled) return; loadingInstalled = true; setStatus("正在读取已安装应用…", Theme.TEXT_TERTIARY);
        listStatus.setText("正在加载…");
        io.execute(new Runnable() { @Override public void run() {
            try {
                JSONObject root = new JSONObject(http(bridge() + "/api/installed", "GET", 3000));
                final JSONArray apps = root.optJSONArray("apps");
                ui.post(new Runnable() { public void run() {
                    loadingInstalled = false; if (!running || !CAT_INSTALLED.equals(currentCat)) return;
                    int n = apps == null ? 0 : apps.length();
                    setStatus("飞牛应用中心 · 官方分类", Theme.TEXT_TERTIARY);
                    listStatus.setText("已安装 " + n + " 个应用");
                    if (installedCountView != null) installedCountView.setText(String.valueOf(n));
                    renderInstalled(apps);
                }});
            } catch (final Exception e) { ui.post(new Runnable() { public void run() { loadingInstalled = false; setStatus("已安装列表读取失败", 0xFFB91C1C); }}); }
        }});
    }
    private String fmtSize(long b) {
        if (b <= 0) return "";
        if (b >= 1073741824L) return String.format(Locale.US, "%.1fGB", b / 1073741824.0);
        if (b >= 1048576L) return String.format(Locale.US, "%.0fMB", b / 1048576.0);
        if (b >= 1024L) return String.format(Locale.US, "%.0fKB", b / 1024.0);
        return b + "B";
    }
    private void renderStore(JSONArray apps, String qq) {
        listBox.removeAllViews();
        if (apps == null || apps.length() == 0) { showHint(qq.isEmpty() ? "这个分类暂时没有应用" : ("没有找到包含「" + qq + "」的应用")); return; }
        int[] colors = {Theme.PLACEHOLDERS[0], Theme.PLACEHOLDERS[1], Theme.PLACEHOLDERS[2], Theme.PLACEHOLDERS[3], Theme.PLACEHOLDERS[4], Theme.PLACEHOLDERS[5]};
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i); if (a == null) continue;
            final String appName = a.optString("appName", "");
            String name = a.optString("name", appName), version = a.optString("version", "");
            boolean installed = a.optBoolean("installed", false);
            String changelog = a.optString("changelog", "");
            String srcLabel = sourceLabel(a.optString("source", ""));
            StringBuilder sub = new StringBuilder();
            if (!srcLabel.isEmpty()) sub.append(srcLabel);
            if (!version.isEmpty()) { if (sub.length() > 0) sub.append(" · "); sub.append("v").append(version); }
            String size = fmtSize(a.optLong("download", 0));
            if (!size.isEmpty()) { if (sub.length() > 0) sub.append(" · "); sub.append(size); }
            if (!changelog.isEmpty()) { if (sub.length() > 0) sub.append(" · "); sub.append(changelog); }
            final TextView btn = pill(installed ? "已安装" : "安装", installed ? Theme.CHIP_FILL : Theme.ACCENT, installed ? Theme.TEXT_TERTIARY : 0xFFFFFFFF, 13f);
            btn.setEnabled(!installed);
            if (!installed) btn.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { startInstall(appName, btn); }});
            LinearLayout row = buildRow(name, sub.toString(), a.optString("icon", ""), btn, colors[i % colors.length]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(7);
            listBox.addView(row, lp);
        }
        listScroll.scrollTo(0, 0);
    }
    private void renderInstalled(JSONArray apps) {
        listBox.removeAllViews();
        if (apps == null || apps.length() == 0) { showHint("没有已安装的应用"); return; }
        int[] colors = {Theme.PLACEHOLDERS[0], Theme.PLACEHOLDERS[1], Theme.PLACEHOLDERS[2], Theme.PLACEHOLDERS[3], Theme.PLACEHOLDERS[4], Theme.PLACEHOLDERS[5]};
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.optJSONObject(i); if (a == null) continue;
            String name = a.optString("name", a.optString("appName", "")), version = a.optString("version", ""), st = a.optString("status", "");
            String statusText = "running".equals(st) ? "运行中" : ("stopped".equals(st) ? "已停止" : ("nostart".equals(st) ? "未启动" : st));
            TextView badge = tv(statusText, 0xFFFFFFFF, 12, true); badge.setPadding(dp(10), dp(5), dp(10), dp(6));
            GradientDrawable bg = new GradientDrawable(); bg.setColor("running".equals(st) ? 0xFF10B981 : Theme.TEXT_MUTED); bg.setCornerRadius(dp(14)); badge.setBackground(bg);
            LinearLayout row = buildRow(name, "v" + version, a.optString("icon", ""), badge, colors[i % colors.length]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(7);
            listBox.addView(row, lp);
        }
        listScroll.scrollTo(0, 0);
    }
    private LinearLayout buildRow(String name, String sub, String iconUrl, View rightView, int color) {
        LinearLayout row = new LinearLayout(getContext()); row.setOrientation(HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(12), dp(8));
        row.setBackground(round(Theme.ROW_FILL, 0, 16));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(7);
        FrameLayout iconBox = new FrameLayout(getContext());
        ImageView iv = new ImageView(getContext()); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setClipToOutline(true);
        GradientDrawable ph = new GradientDrawable(); ph.setColor(color); ph.setCornerRadius(dp(13)); iv.setBackground(ph);
        iconBox.addView(iv, new FrameLayout.LayoutParams(dp(48), dp(48)));
        TextView initial = tv(name.isEmpty() ? "?" : name.substring(0, 1), Theme.TEXT_SECONDARY, 19, true);
        initial.setGravity(Gravity.CENTER); iconBox.addView(initial, new FrameLayout.LayoutParams(dp(48), dp(48)));
        row.addView(iconBox, new LinearLayout.LayoutParams(dp(48), dp(48)));
        if (iconUrl != null && !iconUrl.isEmpty()) loadIcon(iconUrl, iv, initial);
        LinearLayout texts = new LinearLayout(getContext()); texts.setOrientation(VERTICAL); texts.setPadding(dp(11), 0, dp(8), 0);
        TextView title = tv(name, Theme.TEXT_PRIMARY, 15.5f, true); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); texts.addView(title);
        TextView subView = tv(sub, Theme.TEXT_TERTIARY, 10.5f, false); subView.setSingleLine(true); subView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subView.setPadding(0, dp(2), 0, 0); texts.addView(subView);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(rightView);
        row.setTag(rlp);
        return row;
    }
    private void loadIcon(final String rawUrl, final ImageView iv, final TextView placeholder) {
        String url = rawUrl; if (url.startsWith("/")) url = nasBase() + url;
        final String key = url; Bitmap cached = iconCache.get(key);
        if (cached != null) { iv.setImageBitmap(cached); placeholder.setVisibility(GONE); return; }
        io.execute(new Runnable() { @Override public void run() {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(key).openConnection();
                c.setConnectTimeout(3000); c.setReadTimeout(6000); c.setRequestProperty("User-Agent", "Mozilla/5.0");
                if (c.getResponseCode() == 200) {
                    final Bitmap bmp = BitmapFactory.decodeStream(c.getInputStream()); c.disconnect();
                    if (bmp != null) { iconCache.put(key, bmp); ui.post(new Runnable() { public void run() { iv.setImageBitmap(bmp); placeholder.setVisibility(GONE); }}); }
                } else c.disconnect();
            } catch (Exception ignored) {}
        }});
    }
    private void startInstall(final String appName, final TextView btn) {
        btn.setEnabled(false); btn.setText("安装中…"); toast("开始安装：" + appName);
        io.execute(new Runnable() { @Override public void run() {
            try {
                JSONObject r = new JSONObject(http(bridge() + "/api/install?app=" + URLEncoder.encode(appName, "UTF-8"), "POST", 4000));
                if (!r.optBoolean("ok", false)) throw new Exception(r.optString("error", "请求失败"));
                pollInstall(appName, btn, 0);
            } catch (final Exception e) {
                ui.post(new Runnable() { public void run() { btn.setEnabled(true); btn.setText("安装"); toast("安装启动失败：" + e.getMessage()); }});
            }
        }});
    }
    private void pollInstall(final String appName, final TextView btn, final int n) {
        if (n > 150) { ui.post(new Runnable() { public void run() { btn.setEnabled(true); btn.setText("重试"); toast("安装超时，请稍后刷新已安装列表查看"); }}); return; }
        ui.postDelayed(new Runnable() { @Override public void run() {
            io.execute(new Runnable() { @Override public void run() {
                try {
                    JSONObject r = new JSONObject(http(bridge() + "/api/install/status?app=" + URLEncoder.encode(appName, "UTF-8"), "GET", 3000));
                    JSONObject task = r.optJSONObject("task");
                    String st = task == null ? "" : task.optString("status", "");
                    if ("done".equals(st)) {
                        ui.post(new Runnable() { public void run() { btn.setText("已安装"); toast(appName + " 安装完成"); loadOverview(); }});
                    } else if ("failed".equals(st)) {
                        final String out = task == null ? "" : task.optString("output", "");
                        ui.post(new Runnable() { public void run() { btn.setEnabled(true); btn.setText("重试"); toast("安装失败：" + out); }});
                    } else {
                        pollInstall(appName, btn, n + 1);
                    }
                } catch (Exception e) { pollInstall(appName, btn, n + 1); }
            }});
        }}, 2500);
    }
}
