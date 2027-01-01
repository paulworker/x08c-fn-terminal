package com.x08c.fnterminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 飞牛 NAS 运行监控（原生界面）：直接请求 Glances v4 REST API，不依赖 WebView。
 */
public class MonitorView extends LinearLayout {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private volatile boolean running = false;
    private Thread worker;

    private TextView status, cpu, cpuSub, mem, memSub, load, loadSub, temp, tempSub;
    private TextView gpuUsage, gpuTemp, gpuSub;
    private GpuChartView gpuChart;
    private final ArrayList<Float> gpuHistory = new ArrayList<Float>();
    private TextView storage, net, host;
    private TextView sysVersion, sysBadge;
    private TextView sysBtn;
    private volatile String lastSysJson = "";

    public MonitorView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("fnterm", Context.MODE_PRIVATE);
        setOrientation(VERTICAL);
        setBackgroundColor(0x00000000);
        setPadding(dp(18), dp(10), dp(18), dp(8));
        build();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView txt(String s, int color, float sp, boolean bold) {
        TextView tv = new TextView(getContext());
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout cardBg() {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(VERTICAL);
        card.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.PANEL_FILL);
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        bg.setCornerRadius(dp(20));
        card.setBackground(bg);
        return card;
    }

    private LinearLayout metricCard(String label, TextView[] valOut, TextView[] subOut) {
        LinearLayout card = cardBg();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(txt(label, Theme.TEXT_TERTIARY, 14, false));
        TextView v = txt("--", Theme.TEXT_PRIMARY, 32, true);
        v.setPadding(0, dp(4), 0, dp(2));
        card.addView(v);
        TextView s = txt("", Theme.TEXT_TERTIARY, 12, false);
        s.setMaxLines(2);
        s.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(s);
        valOut[0] = v;
        subOut[0] = s;
        return card;
    }

    private void addWeight(LinearLayout parent, View child, float weight, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.setMargins(gap, 0, gap, 0);
        parent.addView(child, lp);
    }

    private void build() {
        // 标题行
        LinearLayout head = new LinearLayout(getContext());
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(txt("飞牛 NAS 运行监控", Theme.TEXT_PRIMARY, 20, true));
        View sp = new View(getContext());
        head.addView(sp, new LinearLayout.LayoutParams(0, dp(1), 1f));
        status = txt("正在连接 Glances...", Theme.TEXT_TERTIARY, 13, false);
        head.addView(status);
        addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 指标行
        LinearLayout row1 = new LinearLayout(getContext());
        row1.setOrientation(HORIZONTAL);
        TextView[] va = new TextView[1], sa = new TextView[1];
        addWeight(row1, metricCard("CPU 使用率", va, sa), 1f, dp(6));
        cpu = va[0]; cpuSub = sa[0];

        addWeight(row1, metricCard("内存", va = new TextView[1], sa = new TextView[1]), 1f, dp(6));
        mem = va[0]; memSub = sa[0];

        addWeight(row1, metricCard("系统负载 (1m)", va = new TextView[1], sa = new TextView[1]), 1f, dp(6));
        load = va[0]; loadSub = sa[0];

        addWeight(row1, metricCard("最高温度", va = new TextView[1], sa = new TextView[1]), 1f, dp(6));
        temp = va[0]; tempSub = sa[0];

        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(128));
        p1.topMargin = dp(8);
        addView(row1, p1);

        // GPU 使用曲线 + GPU 温度（硬件 iGPU，数据来自 NAS 桥接 /api/gpu）
        LinearLayout gpuCard = cardBg();
        gpuCard.setOrientation(HORIZONTAL);
        gpuCard.setGravity(Gravity.CENTER_VERTICAL);
        gpuCard.setPadding(dp(14), dp(10), dp(14), dp(8));
        LinearLayout gpuLeft = new LinearLayout(getContext());
        gpuLeft.setOrientation(VERTICAL);
        gpuLeft.addView(txt("GPU 使用曲线", Theme.TEXT_TERTIARY, 14, false));
        LinearLayout gpuVals = new LinearLayout(getContext());
        gpuVals.setOrientation(HORIZONTAL);
        LinearLayout gUsageCol = new LinearLayout(getContext());
        gUsageCol.setOrientation(VERTICAL);
        gUsageCol.addView(txt("使用率", Theme.TEXT_TERTIARY, 11.5f, false));
        gpuUsage = txt("--", Theme.TEXT_PRIMARY, 26, true);
        gpuUsage.setPadding(0, dp(1), 0, 0);
        gUsageCol.addView(gpuUsage);
        gpuVals.addView(gUsageCol);
        LinearLayout gTempCol = new LinearLayout(getContext());
        gTempCol.setOrientation(VERTICAL);
        gTempCol.setPadding(dp(22), 0, 0, 0);
        gTempCol.addView(txt("GPU 温度", Theme.TEXT_TERTIARY, 11.5f, false));
        gpuTemp = txt("--", Theme.TEXT_PRIMARY, 26, true);
        gpuTemp.setPadding(0, dp(1), 0, 0);
        gTempCol.addView(gpuTemp);
        gpuVals.addView(gTempCol);
        gpuLeft.addView(gpuVals, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        gpuSub = txt("", Theme.TEXT_MUTED, 10.5f, false);
        gpuSub.setPadding(0, dp(1), dp(6), 0);
        gpuSub.setSingleLine(true);
        gpuSub.setEllipsize(TextUtils.TruncateAt.END);
        gpuLeft.addView(gpuSub);
        gpuCard.addView(gpuLeft, new LinearLayout.LayoutParams(dp(238), ViewGroup.LayoutParams.WRAP_CONTENT));
        gpuChart = new GpuChartView(getContext());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, dp(102), 1f);
        glp.leftMargin = dp(4);
        gpuCard.addView(gpuChart, glp);
        LinearLayout.LayoutParams pg = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(132));
        pg.topMargin = dp(8);
        addView(gpuCard, pg);

        // 存储 + 网络
        LinearLayout row2 = new LinearLayout(getContext());
        row2.setOrientation(HORIZONTAL);

        LinearLayout storeCard = cardBg();
        storeCard.addView(txt("存储空间", Theme.TEXT_TERTIARY, 14, false));
        storage = txt("--", Theme.TEXT_SECONDARY, 16, false);
        storage.setPadding(0, dp(6), 0, 0);
        storage.setLineSpacing(dp(4), 1f);
        storeCard.addView(storage);
        addWeight(row2, storeCard, 1.15f, dp(6));

        LinearLayout netCard = cardBg();
        netCard.addView(txt("网络速率", Theme.TEXT_TERTIARY, 14, false));
        net = txt("--", Theme.TEXT_SECONDARY, 16, false);
        net.setPadding(0, dp(6), 0, 0);
        net.setLineSpacing(dp(8), 1f);
        netCard.addView(net);
        addWeight(row2, netCard, 1f, dp(6));

        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(132));
        p2.topMargin = dp(8);
        addView(row2, p2);

        // 主机
        LinearLayout hostCard = cardBg();
        hostCard.setPadding(dp(14), dp(7), dp(14), dp(7));
        hostCard.addView(txt("主机", Theme.TEXT_TERTIARY, 14, false));
        host = txt("--", Theme.TEXT_SECONDARY, 14, false);
        host.setPadding(0, dp(3), 0, 0);
        host.setLineSpacing(dp(2), 1f);
        hostCard.addView(host);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p3.topMargin = dp(8);
        addView(hostCard, p3);

        // 飞牛系统更新卡片
        LinearLayout sysCard = cardBg();
        sysCard.setOrientation(HORIZONTAL);
        sysCard.setGravity(Gravity.CENTER_VERTICAL);
        sysCard.setPadding(dp(16), dp(12), dp(12), dp(12));
        LinearLayout sysLeft = new LinearLayout(getContext());
        sysLeft.setOrientation(VERTICAL);
        sysLeft.addView(txt("飞牛系统更新", Theme.TEXT_TERTIARY, 14, false));
        sysVersion = txt("正在读取版本信息…", Theme.TEXT_PRIMARY, 17, true);
        sysVersion.setPadding(0, dp(4), 0, 0);
        sysVersion.setSingleLine(true);
        sysVersion.setEllipsize(TextUtils.TruncateAt.END);
        sysLeft.addView(sysVersion);
        sysCard.addView(sysLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sysBadge = txt("检查中", 0xFFFFFFFF, 12, true);
        sysBadge.setPadding(dp(10), dp(4), dp(10), dp(5));
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(Theme.TEXT_MUTED);
        sb.setCornerRadius(dp(13));
        sysBadge.setBackground(sb);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.rightMargin = dp(8);
        sysCard.addView(sysBadge, sbLp);

        sysBtn = txt("检查更新", 0xFFFFFFFF, 13.5f, true);
        sysBtn.setPadding(dp(14), dp(8), dp(14), dp(9));
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(Theme.ACCENT);
        bb.setCornerRadius(dp(18));
        sysBtn.setBackground(bb);
        sysBtn.setClickable(true);
        sysBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { checkSystemUpdate(); }
        });
        sysCard.addView(sysBtn);

        LinearLayout.LayoutParams p4 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p4.topMargin = dp(8);
        addView(sysCard, p4);
    }

    private String marketBase() {
        String b = prefs.getString("market_url", "http://192.168.1.10:3014").trim();
        if (b.isEmpty()) b = "http://192.168.1.10:3014";
        if (!b.startsWith("http://") && !b.startsWith("https://")) b = "http://" + b;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    private String httpRequest(String url, String method, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout + 8000);
        c.setRequestMethod(method);
        if ("POST".equals(method)) {
            c.setDoOutput(true);
            c.getOutputStream().close();
        }
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
        }
        c.disconnect();
        if (code < 200 || code >= 400) throw new Exception("HTTP " + code);
        return new String(bo.toByteArray(), "UTF-8");
    }

    private void renderSystem(final JSONObject sys) {
        if (sys == null) return;
        ui.post(new Runnable() {
            @Override public void run() {
                if (!running) return;
                String cur = sys.optString("current", "--");
                String latest = sys.optString("latest", cur);
                boolean up = sys.optBoolean("hasUpdate", false);
                String state = sys.optString("stateText", up ? "发现新版本" : "已是最新版本");
                String v = "当前 v" + cur + "  ·  最新 v" + latest;
                if (sys.optBoolean("hasPendingReboot", false)) v += "  ·  待重启";
                sysVersion.setText(v);
                sysBadge.setText(state);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(up ? 0xFFE11D48 : 0xFF10B981);
                bg.setCornerRadius(dp(13));
                sysBadge.setBackground(bg);
            }
        });
    }

    private void checkSystemUpdate() {
        sysBtn.setEnabled(false);
        sysBtn.setText("检查中…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final String text = httpRequest(marketBase() + "/api/system/check", "POST", 8000);
                    final JSONObject sys = new JSONObject(text);
                    lastSysJson = text;
                    renderSystem(sys);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            sysBtn.setEnabled(true);
                            sysBtn.setText("检查更新");
                            android.widget.Toast.makeText(getContext(),
                                    sys.optBoolean("hasUpdate", false) ? ("发现新版本 v" + sys.optString("latest", "")) : "已是最新版本",
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            sysBtn.setEnabled(true);
                            sysBtn.setText("检查更新");
                            android.widget.Toast.makeText(getContext(), "检查更新失败，请确认市场服务已启动", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        }).start();
    }

    private void startSystemWorker() {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (running) {
                    try {
                        final String text = httpRequest(marketBase() + "/api/system", "GET", 3000);
                        if (!text.equals(lastSysJson)) {
                            lastSysJson = text;
                            renderSystem(new JSONObject(text));
                        }
                    } catch (Exception ignored) {
                    }
                    for (int i = 0; i < 150 && running; i++) {
                        try { Thread.sleep(100); } catch (InterruptedException ie) { break; }
                    }
                }
            }
        });
        t.start();
    }

    public void start() {
        if (running) return;
        running = true;
        gpuHistory.clear();
        if (gpuChart != null) gpuChart.setSeries(gpuHistory);
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                while (running) {
                    try {
                        final Snap s = fetch();
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                if (running) render(s);
                            }
                        });
                    } catch (final Exception e) {
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                if (running) {
                                    status.setTextColor(0xFFF87171);
                                    status.setText("无法连接 Glances，重试中…");
                                }
                            }
                        });
                    }
                    for (int i = 0; i < 30 && running; i++) {
                        try {
                            Thread.sleep(100);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
        });
        worker.start();
        startSystemWorker();
    }

    public void stop() {
        running = false;
        worker = null;
    }

    private static class Snap {
        double cpuPct, memPct, swapPct, load1, load5, load15, tempMax = Double.NaN;
        long memUsed, memTotal, swapUsed, swapTotal;
        int cores;
        double gpuPct = Double.NaN, gpuTemp = Double.NaN;
        String gpuTempSource = "";
        String tempText = "", fsText = "", netText = "", uptime = "", hostText = "";
    }

    private String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(2500);
        c.setReadTimeout(2500);
        c.setRequestMethod("GET");
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        c.disconnect();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static String fmtBytes(long b) {
        if (b >= 1073741824L) return String.format(Locale.US, "%.1f GB", b / 1073741824.0);
        if (b >= 1048576L) return String.format(Locale.US, "%.0f MB", b / 1048576.0);
        return String.format(Locale.US, "%.0f KB", b / 1024.0);
    }

    private static String fmtRate(double bps) {
        if (bps >= 1048576) return String.format(Locale.US, "%.2f MB/s", bps / 1048576.0);
        return String.format(Locale.US, "%.0f KB/s", bps / 1024.0);
    }

    private String base() {
        String b = prefs.getString("glances_url", "http://192.168.1.10:61208");
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    private Snap fetch() throws Exception {
        String base = base();
        Snap s = new Snap();

        JSONObject cpu = new JSONObject(httpGet(base + "/api/4/cpu"));
        s.cpuPct = cpu.optDouble("total", 0);
        s.cores = cpu.optInt("cpucore", 0);

        JSONObject mem = new JSONObject(httpGet(base + "/api/4/mem"));
        s.memPct = mem.optDouble("percent", 0);
        s.memUsed = mem.optLong("used", 0);
        s.memTotal = mem.optLong("total", 0);

        JSONObject sw = new JSONObject(httpGet(base + "/api/4/memswap"));
        s.swapPct = sw.optDouble("percent", 0);
        s.swapUsed = sw.optLong("used", 0);
        s.swapTotal = sw.optLong("total", 0);

        JSONObject ld = new JSONObject(httpGet(base + "/api/4/load"));
        s.load1 = ld.optDouble("min1", 0);
        s.load5 = ld.optDouble("min5", 0);
        s.load15 = ld.optDouble("min15", 0);
        if (s.cores == 0) s.cores = ld.optInt("cpucore", 0);

        JSONArray sens = new JSONArray(httpGet(base + "/api/4/sensors"));
        double cpuTemp = Double.NaN;
        StringBuilder drives = new StringBuilder();
        for (int i = 0; i < sens.length(); i++) {
            JSONObject o = sens.getJSONObject(i);
            String type = o.optString("type", "");
            String unit = o.optString("unit", "");
            if (!"C".equals(unit) || !type.toLowerCase(Locale.US).contains("temp")) continue;
            double v = o.optDouble("value", Double.NaN);
            if (Double.isNaN(v)) continue;
            if (Double.isNaN(s.tempMax) || v > s.tempMax) s.tempMax = v;
            String label = o.optString("label", "");
            if (label.toLowerCase(Locale.US).contains("drivetemp")) {
                if (drives.length() > 0) drives.append(" / ");
                drives.append(Math.round(v)).append("°");
            } else if (Double.isNaN(cpuTemp) || v > cpuTemp) {
                cpuTemp = v;
            }
        }
        StringBuilder tt = new StringBuilder();
        if (!Double.isNaN(cpuTemp)) tt.append("CPU ").append(Math.round(cpuTemp)).append("°C");
        if (drives.length() > 0) {
            if (tt.length() > 0) tt.append("   ");
            tt.append("硬盘 ").append(drives);
        }
        s.tempText = tt.toString();

        JSONArray fs = new JSONArray(httpGet(base + "/api/4/fs"));
        Map<String, String> seen = new LinkedHashMap<String, String>();
        for (int i = 0; i < fs.length(); i++) {
            JSONObject f = fs.getJSONObject(i);
            long size = f.optLong("size", 0);
            if (size < 1000000000L) continue;
            String dev = f.optString("device_name", "");
            String key = dev.isEmpty() ? f.optString("mnt_point", "?") : dev;
            if (!seen.containsKey(key)) {
                String disp = key;
                if (key.startsWith("/dev/mapper/trim")) disp = "数据卷";
                else if (key.startsWith("/dev/sd")) disp = "系统盘 (" + key + ")";
                seen.put(key, String.format(Locale.US, "%s   已用 %s / %s  (%d%%)",
                        disp, fmtBytes(f.optLong("used", 0)), fmtBytes(size),
                        Math.round(f.optDouble("percent", 0))));
            }
        }
        StringBuilder fss = new StringBuilder();
        for (String line : seen.values()) {
            if (fss.length() > 0) fss.append("\n");
            fss.append(line);
        }
        s.fsText = fss.length() == 0 ? "无数据" : fss.toString();

        JSONArray nets = new JSONArray(httpGet(base + "/api/4/network"));
        double bestGauge = -1;
        double rxRate = 0, txRate = 0;
        String bestName = "";
        for (int i = 0; i < nets.length(); i++) {
            JSONObject n = nets.getJSONObject(i);
            String nm = n.optString("interface_name", "");
            if ("lo".equals(nm) || nm.startsWith("veth") || nm.startsWith("br-")) continue;
            double gauge = n.optDouble("bytes_recv_gauge", 0);
            if (gauge > bestGauge) {
                bestGauge = gauge;
                rxRate = n.optDouble("bytes_recv_rate_per_sec", 0);
                txRate = n.optDouble("bytes_sent_rate_per_sec", 0);
                bestName = nm;
            }
        }
        s.netText = "网卡 " + bestName + "\n↓ 下行 " + fmtRate(rxRate) + "      ↑ 上行 " + fmtRate(txRate);

        s.uptime = httpGet(base + "/api/4/uptime").replace("\"", "").trim();
        JSONObject sys = new JSONObject(httpGet(base + "/api/4/system"));
        s.hostText = sys.optString("hostname", "") + " · " + sys.optString("linux_distro", "") + "\n" + sys.optString("hr_name", "") + " · CPU " + sys.optString("os_name", "");

        // GPU 负载（iGPU RC6 估算）与 GPU 温度（封装传感器）：来自 NAS 桥接
        try {
            JSONObject gpu = new JSONObject(httpGet(marketBase() + "/api/gpu"));
            if (gpu.optBoolean("ok", false)) {
                if (!gpu.isNull("usage")) s.gpuPct = gpu.optDouble("usage", Double.NaN);
                if (!gpu.isNull("temp")) s.gpuTemp = gpu.optDouble("temp", Double.NaN);
                s.gpuTempSource = gpu.optString("tempSource", "");
            }
        } catch (Exception ignored) {}
        return s;
    }

    private void render(Snap s) {
        String now = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        status.setTextColor(Theme.TEXT_TERTIARY);
        status.setText("已连接 Glances · 更新 " + now + " · 已运行 " + s.uptime);

        cpu.setText(String.format(Locale.US, "%.1f%%", s.cpuPct));
        cpuSub.setText(s.cores + " 核");
        mem.setText(String.format(Locale.US, "%.1f%%", s.memPct));
        memSub.setText(fmtBytes(s.memUsed) + " / " + fmtBytes(s.memTotal) + "\nSwap " + fmtBytes(s.swapUsed));
        load.setText(String.format(Locale.US, "%.2f", s.load1));
        loadSub.setText(String.format(Locale.US, "5m %.2f · 15m %.2f", s.load5, s.load15));
        temp.setText(Double.isNaN(s.tempMax) ? "--" : String.format(Locale.US, "%.0f°C", s.tempMax));
        tempSub.setText(s.tempText);
        storage.setText(s.fsText);
        net.setText(s.netText);
        host.setText(s.hostText);
        gpuUsage.setText(Double.isNaN(s.gpuPct) ? "--" : String.format(Locale.US, "%.1f%%", s.gpuPct));
        gpuTemp.setText(Double.isNaN(s.gpuTemp) ? "--" : String.format(Locale.US, "%.0f°C", s.gpuTemp));
        gpuSub.setText("iGPU · 封装温度与 CPU 共用");
        if (!Double.isNaN(s.gpuPct)) {
            gpuHistory.add((float) s.gpuPct);
            while (gpuHistory.size() > GpuChartView.MAX_POINTS) gpuHistory.remove(0);
        }
        if (gpuChart != null) gpuChart.setSeries(gpuHistory);
    }
}
