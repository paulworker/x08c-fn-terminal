package com.x08c.fnterminal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 首页（床头信息中心）Liquid Glass 版：2x2 网格
 * 左上 时钟+天气卡 · 左下 正在播放卡 · 右上 NAS 状态卡 · 右下 飞牛系统卡
 */
public class HomeView extends View {

    public interface Listener {
        void openTab(int tab);
        void onThemeChanged();
        void musicPrev();
        void musicToggle();
        void musicNext();
    }

    private final MusicPlayerManager pm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private boolean visible = false;
    private float W, H;

    private final RectF rClock = new RectF();
    private final RectF rThemeToggle = new RectF();
    private final RectF rNow = new RectF();
    private final RectF rNas = new RectF();
    private final RectF rMsg = new RectF();
    private final RectF rMusicPrev = new RectF();
    private final RectF rMusicPlay = new RectF();
    private final RectF rMusicNext = new RectF();

    private volatile double cpuPct = Double.NaN, memPct = Double.NaN, tempC = Double.NaN;
    private volatile boolean fetchingGlances = false;
    private volatile boolean glancesOk = false;
    private long lastGlancesFetch = 0;

    private volatile String sysCurrent = "", sysLatest = "", sysState = "", latestApp = "";
    private volatile boolean hasUpdate = false;
    private volatile boolean msgOk = false;
    private volatile int installedCount = 0, storeCount = 0, categoryCount = 0, installableCount = 0;
    private volatile boolean fetchingMsg = false;
    private long lastMsgFetch = 0;

    private volatile boolean weatherOk = false;
    private volatile double weatherTemp = Double.NaN, weatherMax = Double.NaN, weatherMin = Double.NaN;
    private volatile String weatherText = "";
    private volatile boolean fetchingWeather = false;
    private long lastWeatherFetch = 0;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!visible) return;
            long now = System.currentTimeMillis();
            if (!fetchingGlances && now - lastGlancesFetch > 5000) fetchGlances();
            if (!fetchingMsg && now - lastMsgFetch > 3000) fetchMessages();
            if (!fetchingWeather && now - lastWeatherFetch > 600000) fetchWeather();
            invalidate();
            ui.postDelayed(this, 1000);
        }
    };

    public HomeView(Context context) {
        super(context);
        pm = MusicPlayerManager.get(context);
        setBackgroundColor(0x00000000);
    }

    public void setListener(Listener l) { listener = l; }

    public void setVisible(boolean v) {
        if (visible == v) return;
        visible = v;
        ui.removeCallbacks(tick);
        if (v) ui.post(tick);
    }

    public void refreshNow() {
        lastGlancesFetch = 0;
        lastMsgFetch = 0;
        lastWeatherFetch = 0;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        visible = false;
        ui.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        W = w;
        H = h;
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    private void setText(float size, int color, boolean bold) {
        tp.setTextSize(size);
        tp.setColor(color);
        tp.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private String fit(String s, float size, boolean bold, float maxW) {
        tp.setTextSize(size);
        tp.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        CharSequence cs = TextUtils.ellipsize(s == null ? "" : s, tp, maxW, TextUtils.TruncateAt.END);
        return cs.toString();
    }

    private String getStr(String key, String def) { return pm.prefs().getString(key, def); }

    private String glancesBase() {
        String b = getStr("glances_url", "http://192.168.1.10:61208").trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }


    private String httpGet(String url, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout + 800);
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

    private void fetchGlances() {
        fetchingGlances = true;
        lastGlancesFetch = System.currentTimeMillis();
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String base = glancesBase();
                    JSONObject cpu = new JSONObject(httpGet(base + "/api/4/cpu", 1500));
                    JSONObject mem = new JSONObject(httpGet(base + "/api/4/mem", 1500));
                    cpuPct = cpu.optDouble("total", 0);
                    memPct = mem.optDouble("percent", 0);
                    try {
                        JSONArray sens = new JSONArray(httpGet(base + "/api/4/sensors", 1500));
                        double max = Double.NaN;
                        for (int i = 0; i < sens.length(); i++) {
                            JSONObject o = sens.getJSONObject(i);
                            String unit = o.optString("unit", "");
                            String type = o.optString("type", "");
                            if (!"C".equals(unit) || !type.toLowerCase(Locale.US).contains("temp")) continue;
                            double v = o.optDouble("value", Double.NaN);
                            if (Double.isNaN(v)) continue;
                            if (Double.isNaN(max) || v > max) max = v;
                        }
                        tempC = max;
                    } catch (Exception ignored) {}
                    glancesOk = true;
                } catch (Exception e) {
                    glancesOk = false;
                } finally {
                    fetchingGlances = false;
                }
            }
        });
    }

    private String marketBase() {
        String b = getStr("market_url", "http://192.168.1.10:3014").trim();
        if (b.isEmpty()) b = "http://192.168.1.10:3014";
        if (!b.startsWith("http://") && !b.startsWith("https://")) b = "http://" + b;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    /** 首页卡片数据：飞牛系统更新 + 新上架应用（来自 NAS 市场桥接 :3014）。 */
    private void fetchMessages() {
        fetchingMsg = true;
        lastMsgFetch = System.currentTimeMillis();
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject root = new JSONObject(httpGet(marketBase() + "/api/overview", 2500));
                    JSONObject sys = root.optJSONObject("system");
                    if (sys != null) {
                        sysCurrent = sys.optString("current", "");
                        sysLatest = sys.optString("latest", sysCurrent);
                        sysState = sys.optString("stateText", "已是最新版本");
                        hasUpdate = sys.optBoolean("hasUpdate", false);
                    }
                    installedCount = root.optInt("installedCount", 0);
                    storeCount = root.optInt("storeCount", 0);
                    installableCount = root.optInt("installableCount", 0);
                    categoryCount = root.optInt("categoryCount", 0);
                    JSONArray latest = root.optJSONArray("latestApps");
                    latestApp = "";
                    if (latest != null && latest.length() > 0) {
                        JSONObject a = latest.optJSONObject(0);
                        if (a != null) latestApp = a.optString("name", a.optString("appName", ""));
                    }
                    msgOk = sys != null;
                } catch (Exception e) {
                    msgOk = false;
                } finally {
                    fetchingMsg = false;
                }
            }
        });
    }

    private void fetchWeather() {
        fetchingWeather = true;
        lastWeatherFetch = System.currentTimeMillis();
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String lat = getStr("weather_lat", "29.563");
                    String lon = getStr("weather_lon", "106.551");
                    String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                            + "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1";
                    JSONObject root = new JSONObject(httpGet(url, 4000));
                    JSONObject cur = root.optJSONObject("current");
                    if (cur == null) throw new Exception("no current");
                    weatherTemp = cur.optDouble("temperature_2m", Double.NaN);
                    weatherText = weatherDesc(cur.optInt("weather_code", -1));
                    JSONObject daily = root.optJSONObject("daily");
                    if (daily != null) {
                        JSONArray mx = daily.optJSONArray("temperature_2m_max");
                        JSONArray mn = daily.optJSONArray("temperature_2m_min");
                        if (mx != null && mx.length() > 0) weatherMax = mx.optDouble(0, Double.NaN);
                        if (mn != null && mn.length() > 0) weatherMin = mn.optDouble(0, Double.NaN);
                    }
                    weatherOk = true;
                } catch (Exception e) {
                    weatherOk = false;
                } finally {
                    fetchingWeather = false;
                }
            }
        });
    }

    private static String weatherDesc(int code) {
        if (code == 0) return "晴";
        if (code == 1 || code == 2) return "多云";
        if (code == 3) return "阴";
        if (code == 45 || code == 48) return "雾";
        if (code >= 51 && code <= 57) return "毛毛雨";
        if (code >= 61 && code <= 67) return "雨";
        if (code >= 71 && code <= 77) return "雪";
        if (code >= 80 && code <= 82) return "阵雨";
        if (code >= 85 && code <= 86) return "阵雪";
        if (code >= 95) return "雷雨";
        return "多云";
    }

    private static String weekdayCN(int day) {
        String[] w = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
        return w[day % 7];
    }

    private void drawCard(Canvas c, RectF r, int fill, int stroke) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        float rad = sp(20);
        c.drawRoundRect(r, rad, rad, paint);
        if (stroke != 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.4f);
            paint.setColor(stroke);
            c.drawRoundRect(r, rad, rad, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawNote(Canvas c, float cx, float cy, float size, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        float r = size * 0.17f;
        c.drawCircle(cx - size * 0.12f, cy + size * 0.28f, r, paint);
        c.drawCircle(cx + size * 0.22f, cy + size * 0.20f, r, paint);
        float sw = size * 0.075f;
        c.drawRect(cx - size * 0.12f + r * 0.55f, cy - size * 0.32f, cx - size * 0.12f + r * 0.55f + sw, cy + size * 0.28f, paint);
        c.drawRect(cx + size * 0.22f + r * 0.55f, cy - size * 0.40f, cx + size * 0.22f + r * 0.55f + sw, cy + size * 0.20f, paint);
        Path p = new Path();
        p.moveTo(cx - size * 0.12f + r * 0.55f, cy - size * 0.32f);
        p.lineTo(cx + size * 0.22f + r * 0.55f + sw, cy - size * 0.41f);
        p.lineTo(cx + size * 0.22f + r * 0.55f + sw, cy - size * 0.32f);
        p.lineTo(cx - size * 0.12f + r * 0.55f, cy - size * 0.23f);
        p.close();
        c.drawPath(p, paint);
    }

    private void drawTriangle(Canvas c, float cx, float cy, float size, int color) {
        Path p = new Path();
        float h = size * 0.5f, w = size * 0.42f;
        p.moveTo(cx - w, cy - h);
        p.lineTo(cx - w, cy + h);
        p.lineTo(cx + w * 1.15f, cy);
        p.close();
        paint.setShader(null);
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        c.drawPath(p, paint);
    }

    private void drawSkip(Canvas c, float cx, float cy, float r, boolean next) {
        paint.setShader(null);
        paint.setColor(Theme.SOFT_FILL);
        c.drawCircle(cx, cy, r, paint);
        float dir = next ? 1 : -1;
        float size = r * 0.85f;
        drawTriangle(c, cx - dir * size * 0.18f, cy, size * 0.62f, Theme.TEXT_SECONDARY);
        drawTriangle(c, cx + dir * size * 0.16f, cy, size * 0.62f, Theme.TEXT_SECONDARY);
        paint.setColor(Theme.TEXT_SECONDARY);
        float bw = size * 0.13f;
        float bx = cx + dir * size * 0.40f;
        c.drawRoundRect(new RectF(bx - bw / 2, cy - size * 0.30f, bx + bw / 2, cy + size * 0.30f), bw / 2, bw / 2, paint);
    }

    private void drawHeart(Canvas c, float cx, float cy, float size, int color) {
        Path p = new Path();
        float s = size;
        p.moveTo(cx, cy + s * 0.36f);
        p.cubicTo(cx - s * 0.55f, cy + s * 0.02f, cx - s * 0.42f, cy - s * 0.40f, cx, cy - s * 0.14f);
        p.cubicTo(cx + s * 0.42f, cy - s * 0.40f, cx + s * 0.55f, cy + s * 0.02f, cx, cy + s * 0.36f);
        p.close();
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawPath(p, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (W <= 0 || H <= 0) return;

        // 暖灰液态玻璃背景
        c.drawColor(Theme.BG2);
        paint.setShader(new LinearGradient(0, 0, W, H, new int[]{Theme.BG1, Theme.BG2, Theme.BG3, Theme.BG4},
                new float[]{0f, 0.42f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(new RadialGradient(W * 0.18f, H * 0.20f, Math.max(W * 0.38f, 1f),
                new int[]{Theme.GLOW_TOP, Theme.GLOW_TOP_END}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(new RadialGradient(W * 0.82f, H * 0.30f, Math.max(W * 0.30f, 1f),
                new int[]{Theme.GLOW_SIDE, Theme.GLOW_SIDE_END}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(new RadialGradient(W * 0.70f, H * 0.82f, Math.max(W * 0.34f, 1f),
                new int[]{Theme.GLOW_BOTTOM, Theme.GLOW_BOTTOM_END}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(null);

        // 统一间距：左右 44px、上下 18px、模块间隙 20px
        float side = 44f;
        float gap = 20f;
        float top = 18f;
        float bottom = H - 18f;
        float col1 = Math.round((W - side * 2 - gap) * 0.6229f);
        float row1 = Math.min(238f, Math.round((bottom - top - gap) * 0.40f));
        float col2X = side + col1 + gap;
        rClock.set(side, top, side + col1, top + row1);
        rNow.set(side, top + row1 + gap, side + col1, bottom);
        rNas.set(col2X, top, W - side, top + row1);
        rMsg.set(col2X, top + row1 + gap, W - side, bottom);

        drawClockCard(c);
        drawNowPlaying(c);
        drawNas(c);
        drawMessage(c);
    }

    private void drawClockCard(Canvas c) {
        drawCard(c, rClock, Theme.CARD_FILL, Theme.CARD_STROKE);
        float pad = 24f;
        Calendar now = Calendar.getInstance();
        Date date = now.getTime();
        int hour = now.get(Calendar.HOUR_OF_DAY);
        String greet = hour < 6 ? "夜深了" : (hour < 11 ? "早上好" : (hour < 13 ? "中午好" : (hour < 18 ? "下午好" : "晚上好")));
        setText(sp(13), Theme.ACCENT, true);
        tp.setLetterSpacing(0.08f);
        c.drawText(greet, rClock.left + pad, rClock.top + pad + sp(14), tp);
        float greetW = tp.measureText(greet);
        tp.setLetterSpacing(0f);

        // 主题切换：原色 / 深色
        float tgH = sp(26), tgW = sp(114);
        float tgX = rClock.left + pad + greetW + sp(18);
        float tgY = rClock.top + pad - sp(9);
        rThemeToggle.set(tgX - sp(6), tgY - sp(6), tgX + tgW + sp(6), tgY + tgH + sp(6));
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.SOFT_FILL);
        c.drawRoundRect(new RectF(tgX, tgY, tgX + tgW, tgY + tgH), tgH / 2f, tgH / 2f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(Theme.CARD_STROKE);
        c.drawRoundRect(new RectF(tgX, tgY, tgX + tgW, tgY + tgH), tgH / 2f, tgH / 2f, paint);
        paint.setStyle(Paint.Style.FILL);
        float tgHalf = tgW / 2f;
        for (int k = 0; k < 2; k++) {
            boolean sel = (k == 0) ? !Theme.dark : Theme.dark;
            String label = (k == 0) ? "原色" : "深色";
            if (sel) {
                float sx = tgX + (k == 0 ? 2f : tgHalf + 1f);
                float ex = tgX + (k == 0 ? tgHalf - 1f : tgW - 2f);
                paint.setColor(Theme.ACCENT);
                c.drawRoundRect(new RectF(sx, tgY + 2f, ex, tgY + tgH - 2f), (tgH - 4f) / 2f, (tgH - 4f) / 2f, paint);
            }
            setText(sp(11.5f), sel ? 0xFFFFFFFF : Theme.TEXT_TERTIARY, true);
            float lcx = tgX + (k == 0 ? tgHalf / 2f : tgHalf + tgHalf / 2f);
            c.drawText(label, lcx - tp.measureText(label) / 2f, tgY + tgH / 2f + sp(4f), tp);
        }

        String hhmm = new SimpleDateFormat("HH:mm", Locale.US).format(date);
        float clockSize = sp(82);
        setText(clockSize, Theme.TEXT_PRIMARY, true);
        c.drawText(hhmm, rClock.left + pad - clockSize * 0.03f, rClock.top + rClock.height() * 0.72f, tp);

        String dateStr = new SimpleDateFormat("M 月 d 日", Locale.CHINA).format(date) + " · " + weekdayCN(now.get(Calendar.DAY_OF_WEEK) - 1);
        setText(sp(15), Theme.TEXT_SECONDARY, true);
        c.drawText(dateStr, rClock.left + pad, rClock.bottom - pad - sp(2), tp);

        // 天气（平铺在时钟卡右侧，用细分割线，不再嵌套玻璃）
        float wW = 226f;
        float wx = rClock.right - pad - wW;
        paint.setShader(null);
        paint.setColor(Theme.DIVIDER);
        paint.setStrokeWidth(1.2f);
        c.drawLine(wx - sp(16), rClock.top + pad, wx - sp(16), rClock.bottom - pad, paint);

        // 太阳/天气小图标
        paint.setColor(0xFFF5A524);
        c.drawCircle(wx + wW - sp(18), rClock.top + pad + sp(14), sp(11), paint);
        paint.setColor(0x55F5A524);
        c.drawCircle(wx + wW - sp(18), rClock.top + pad + sp(14), sp(16), paint);

        String city = getStr("weather_city", "重庆");
        setText(sp(14), Theme.TEXT_SECONDARY, true);
        c.drawText(city, wx, rClock.top + pad + sp(18), tp);

        if (weatherOk && !Double.isNaN(weatherTemp)) {
            String wt = String.format(Locale.US, "%.0f°", weatherTemp);
            float tempY = rClock.top + rClock.height() * 0.67f;
            setText(sp(44), Theme.TEXT_PRIMARY, true);
            c.drawText(wt, wx - sp(2), tempY, tp);
            float ww = tp.measureText(wt);
            setText(sp(15), Theme.TEXT_TERTIARY, false);
            c.drawText(weatherText, wx + ww + sp(10), tempY - sp(4), tp);
            if (!Double.isNaN(weatherMax) && !Double.isNaN(weatherMin)) {
                setText(sp(11.5f), Theme.TEXT_TERTIARY, false);
                c.drawText(String.format(Locale.US, "最高 %.0f° · 最低 %.0f°", weatherMax, weatherMin), wx, rClock.bottom - pad - sp(2), tp);
            }
        } else {
            setText(sp(12.5f), Theme.TEXT_MUTED, false);
            c.drawText("天气暂未获取（需联网）", wx, rClock.top + rClock.height() * 0.62f, tp);
        }
    }

    private void drawNowPlaying(Canvas c) {
        drawCard(c, rNow, Theme.CARD_FILL, Theme.CARD_STROKE);
        float pad = 20f;
        MusicPlayerManager.Track t = pm.currentTrack();
        Bitmap cover = t == null ? null : pm.cachedCover(t.coverId);
        if (t != null && cover == null && t.coverId != null && !t.coverId.isEmpty()) {
            pm.requestCover(t.coverId, new MusicPlayerManager.CoverCallback() {
                @Override public void onCover(Bitmap bmp) { invalidate(); }
            });
        }
        int accent = (cover != null && t != null) ? pm.accentColor(t.coverId, cover) : Theme.ACCENT;
        // 避免过浅的封面色在浅底上看不见
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        if (hsv[2] > 0.82f) hsv[2] = 0.82f;
        if (hsv[1] < 0.5f) hsv[1] = 0.55f;
        accent = Color.HSVToColor(hsv);

        float coverSize = Math.min(rNow.height() - pad * 2f, 236f);
        float coverTop = rNow.top + (rNow.height() - coverSize) / 2f;
        RectF cr = new RectF(rNow.left + pad, coverTop, rNow.left + pad + coverSize, coverTop + coverSize);

        Path clip = new Path();
        clip.addRoundRect(cr, sp(18), sp(18), Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        paint.setShader(null);
        paint.setAlpha(255);
        if (cover != null) {
            float bw = cover.getWidth(), bh = cover.getHeight();
            float dstRatio = cr.width() / cr.height();
            float srcRatio = bw / bh;
            if (srcRatio > dstRatio) {
                float sw = bh * dstRatio, sl = (bw - sw) / 2f;
                c.drawBitmap(cover, new android.graphics.Rect((int) sl, 0, (int) (sl + sw), (int) bh), cr, paint);
            } else {
                float sh = bw / dstRatio, st = (bh - sh) / 2f;
                c.drawBitmap(cover, new android.graphics.Rect(0, (int) st, (int) bw, (int) (st + sh)), cr, paint);
            }
        } else {
            paint.setShader(new LinearGradient(cr.left, cr.top, cr.right, cr.bottom, Theme.PLACEHOLDERS[0], Theme.COVER_FALLBACK, Shader.TileMode.CLAMP));
            c.drawRect(cr, paint);
            paint.setShader(null);
            drawNote(c, cr.centerX(), cr.centerY(), coverSize * 0.42f, 0xCCFFFFFF);
        }
        c.restore();

        float tx = cr.right + 22f;
        float maxW = rNow.right - pad - tx;
        float startY = rNow.top + (rNow.height() - 246f) / 2f;
        if (startY < rNow.top + 28f) startY = rNow.top + 28f;

        setText(sp(10.5f), accent, true);
        tp.setLetterSpacing(0.08f);
        c.drawText("正在播放", tx, startY, tp);
        tp.setLetterSpacing(0f);

        if (t == null) {
            setText(sp(17), Theme.TEXT_PRIMARY, true);
            c.drawText("还没有播放歌曲", tx, startY + sp(38), tp);
            setText(sp(12), Theme.TEXT_TERTIARY, false);
            c.drawText("点这里去「音乐」选一首", tx, startY + sp(64), tp);
            rMusicPrev.setEmpty();
            rMusicPlay.setEmpty();
            rMusicNext.setEmpty();
            return;
        }
        float titleSize = sp(26);
        setText(titleSize, Theme.TEXT_PRIMARY, true);
        c.drawText(fit(t.title, titleSize, true, maxW), tx, startY + sp(42), tp);
        setText(sp(15), Theme.TEXT_SECONDARY, true);
        String artist = (t.artist == null || t.artist.isEmpty()) ? "未知歌手" : t.artist;
        c.drawText(fit(artist, sp(15), true, maxW), tx, startY + sp(68), tp);
        String lyric = "";
        String[] lyr = pm.currentLyrics(pm.positionMs());
        if (lyr != null && lyr[0] != null && !lyr[0].isEmpty()) lyric = lyr[0];
        else if (t.album != null && !t.album.isEmpty()) lyric = t.album;
        if (t.album != null && !t.album.isEmpty() && !lyric.equals(t.album)) lyric = lyric + " · " + t.album;
        setText(sp(12.5f), Theme.TEXT_TERTIARY, false);
        c.drawText(fit(lyric, sp(12.5f), false, maxW), tx, startY + sp(92), tp);

        // 进度条
        float progY = startY + sp(126);
        float barH = 8f;
        paint.setShader(null);
        paint.setColor(Theme.SOFT_FILL);
        c.drawRoundRect(new RectF(tx, progY - barH / 2f, rNow.right - pad, progY + barH / 2f), barH / 2f, barH / 2f, paint);
        int dur = Math.max(pm.durationMs, 1);
        int pos = Math.min(pm.positionMs(), dur);
        float frac = Math.max(0f, Math.min(1f, pos / (float) dur));
        float px = tx + (rNow.right - pad - tx) * frac;
        paint.setColor(accent);
        c.drawRoundRect(new RectF(tx, progY - barH / 2f, px, progY + barH / 2f), barH / 2f, barH / 2f, paint);
        paint.setColor(Color.WHITE);
        c.drawCircle(px, progY, 10f, paint);
        setText(sp(10.5f), Theme.TEXT_TERTIARY, false);
        c.drawText(fmtTime(pos), tx, progY + sp(22), tp);
        String rt = fmtTime(dur);
        c.drawText(rt, rNow.right - pad - tp.measureText(rt), progY + sp(22), tp);

        // 控制按钮（实色/纯白控件，单层）
        float cy = startY + sp(190);
        float playR = 27f, skipR = 20f;
        float playX = tx + playR + 6f;
        rMusicPlay.set(playX - playR * 1.35f, cy - playR * 1.35f, playX + playR * 1.35f, cy + playR * 1.35f);
        float prevX = playX + 58f;
        float nextX = playX + 108f;
        rMusicPrev.set(prevX - 24f, cy - 24f, prevX + 24f, cy + 24f);
        rMusicNext.set(nextX - 24f, cy - 24f, nextX + 24f, cy + 24f);

        paint.setShader(null);
        paint.setColor(accent);
        c.drawCircle(playX, cy, playR, paint);
        if (pm.preparing) {
            setText(playR * 0.8f, 0xFFFFFFFF, true);
            c.drawText("…", playX - tp.measureText("…") / 2, cy + playR * 0.28f, tp);
        } else if (pm.playing) {
            paint.setColor(0xFFFFFFFF);
            float bw = playR * 0.20f, bh = playR * 0.78f;
            c.drawRoundRect(new RectF(playX - playR * 0.30f - bw / 2, cy - bh / 2, playX - playR * 0.30f + bw / 2, cy + bh / 2), bw / 2, bw / 2, paint);
            c.drawRoundRect(new RectF(playX + playR * 0.30f - bw / 2, cy - bh / 2, playX + playR * 0.30f + bw / 2, cy + bh / 2), bw / 2, bw / 2, paint);
        } else {
            drawTriangle(c, playX + playR * 0.08f, cy, playR * 0.86f, 0xFFFFFFFF);
        }
        drawSkip(c, prevX, cy, skipR, false);
        drawSkip(c, nextX, cy, skipR, true);

        // 点赞
        drawHeart(c, rNow.right - pad - 8f, cy, 26f, 0xFFF43F5E);
        setText(sp(16), Theme.TEXT_SECONDARY, true);
        String lk = (t.isFavorite ? "已收藏" : "收藏");
        c.drawText(lk, rNow.right - pad - 30f - tp.measureText(lk), cy + sp(5), tp);
    }

    private static String fmtTime(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void drawNas(Canvas c) {
        drawCard(c, rNas, Theme.CARD_FILL, Theme.CARD_STROKE);
        float pad = 20f;
        setText(sp(11), Theme.TEXT_TERTIARY, true);
        tp.setLetterSpacing(0.06f);
        c.drawText("飞牛 NAS 状态", rNas.left + pad, rNas.top + pad + sp(12), tp);
        tp.setLetterSpacing(0f);
        if (!glancesOk) {
            setText(sp(13), Theme.TEXT_MUTED, false);
            c.drawText("监控未连接", rNas.left + pad, rNas.top + rNas.height() * 0.55f, tp);
            return;
        }
        // 右上角运行状态
        paint.setShader(null);
        paint.setColor(0xFF10B981);
        c.drawCircle(rNas.right - pad - 58f, rNas.top + pad + sp(7), 4.5f, paint);
        setText(sp(11), Theme.TEXT_SECONDARY, true);
        c.drawText("运行良好", rNas.right - pad - 49f, rNas.top + pad + sp(11), tp);

        String[] labels = {"CPU", "内存", "温度"};
        String[] vals = {
                String.format(Locale.US, "%.0f%%", Double.isNaN(cpuPct) ? 0 : cpuPct),
                String.format(Locale.US, "%.0f%%", Double.isNaN(memPct) ? 0 : memPct),
                Double.isNaN(tempC) ? "--" : String.format(Locale.US, "%.0f°", tempC)
        };
        double[] fracs = {
                Double.isNaN(cpuPct) ? 0 : cpuPct / 100.0,
                Double.isNaN(memPct) ? 0 : memPct / 100.0,
                Double.isNaN(tempC) ? 0 : Math.max(0, Math.min(1, (tempC - 20) / 60.0))
        };
        int[] cols = {Theme.ACCENT, 0xFF0EA5E9, 0xFFF97316};
        float colW = (rNas.width() - pad * 2f) / 3f;
        float baseY = rNas.top + rNas.height() * 0.42f;
        for (int i = 0; i < 3; i++) {
            float x = rNas.left + pad + i * colW;
            if (i > 0) {
                paint.setShader(null);
                paint.setColor(Theme.DIVIDER);
                paint.setStrokeWidth(1.2f);
                c.drawLine(x - 8f, baseY - 4f, x - 8f, baseY + 52f, paint);
            }
            setText(sp(10.5f), Theme.TEXT_TERTIARY, true);
            c.drawText(labels[i], x + (i > 0 ? 6f : 0f), baseY, tp);
            setText(sp(24), Theme.TEXT_PRIMARY, true);
            c.drawText(vals[i], x + (i > 0 ? 6f : 0f), baseY + 30f, tp);
            float bw = colW - 20f;
            float by = baseY + 42f;
            paint.setShader(null);
            paint.setColor(Theme.SOFT_FILL);
            c.drawRoundRect(new RectF(x, by, x + bw, by + 5f), 2.5f, 2.5f, paint);
            paint.setColor(cols[i]);
            c.drawRoundRect(new RectF(x, by, x + (float) (bw * fracs[i]), by + 5f), 2.5f, 2.5f, paint);
        }
    }

    private void drawMessage(Canvas c) {
        drawCard(c, rMsg, Theme.CARD_FILL, Theme.CARD_STROKE);
        float pad = 20f;
        setText(sp(11), Theme.TEXT_TERTIARY, true);
        tp.setLetterSpacing(0.06f);
        c.drawText("飞牛系统", rMsg.left + pad, rMsg.top + pad + sp(12), tp);
        tp.setLetterSpacing(0f);
        setText(sp(11), Theme.TEXT_MUTED, true);
        String more = "飞牛市场 ›";
        c.drawText(more, rMsg.right - pad - tp.measureText(more), rMsg.top + pad + sp(11), tp);

        if (!msgOk) {
            setText(sp(15), Theme.TEXT_SECONDARY, true);
            c.drawText("飞牛市场服务未连接", rMsg.left + pad, rMsg.top + rMsg.height() * 0.46f, tp);
            setText(sp(11.5f), Theme.TEXT_MUTED, false);
            c.drawText("请确认 NAS 桥接服务 :3014 已启动", rMsg.left + pad, rMsg.top + rMsg.height() * 0.46f + sp(24), tp);
            return;
        }
        // 状态徽章
        float cy = rMsg.top + rMsg.height() * 0.40f;
        int stateColor = hasUpdate ? 0xFFE11D48 : 0xFF10B981;
        paint.setShader(null);
        paint.setColor(stateColor);
        c.drawRoundRect(new RectF(rMsg.left + pad, cy - 13f, rMsg.left + pad + 74f, cy + 13f), 13f, 13f, paint);
        setText(sp(11), 0xFFFFFFFF, true);
        String badge = hasUpdate ? "可更新" : "最新";
        c.drawText(badge, rMsg.left + pad + 37f - tp.measureText(badge) / 2, cy + 4f, tp);

        setText(sp(19), Theme.TEXT_PRIMARY, true);
        c.drawText("v" + (sysCurrent.isEmpty() ? "--" : sysCurrent), rMsg.left + pad + 86f, cy + 7f, tp);

        float tx = rMsg.left + pad;
        float maxW = rMsg.right - pad - tx - 20f;
        setText(sp(12.5f), Theme.TEXT_SECONDARY, false);
        String line2 = "最新版本 v" + (sysLatest.isEmpty() ? "--" : sysLatest) + " · " + sysState;
        c.drawText(fit(line2, sp(12.5f), false, maxW), tx, cy + 34f, tp);

        setText(sp(12.5f), Theme.TEXT_TERTIARY, false);
        String line3;
        if (latestApp != null && !latestApp.isEmpty()) line3 = "新上架：" + latestApp + " · " + categoryCount + " 个分类";
        else if (categoryCount > 0) line3 = "官方应用中心 " + categoryCount + " 个分类 · " + installableCount + " 个可安装";
        else line3 = "应用中心 " + storeCount + " 个应用 · 已装 " + installedCount + " 个";
        c.drawText(fit(line3, sp(12.5f), false, maxW), tx, cy + 56f, tp);

        setText(sp(10.5f), Theme.TEXT_MUTED, false);
        c.drawText("点这里打开飞牛市场 ›", tx, rMsg.bottom - pad, tp);
    }

    private void remainingDraw(Canvas c, String s, float x, float y, float maxW, float size, int maxLines) {
        setText(size, Theme.TEXT_SECONDARY, false);
        String rem = s;
        float lineH = size + 6f;
        for (int line = 0; line < maxLines && !rem.isEmpty(); line++) {
            int n = tp.breakText(rem, true, maxW, null);
            if (n <= 0) break;
            String part = rem.substring(0, n);
            if (line == maxLines - 1 && n < rem.length()) {
                part = fit(rem, size, false, maxW);
            }
            c.drawText(part, x, y + line * lineH, tp);
            rem = rem.substring(Math.min(n, rem.length()));
        }
    }

    private static String appShort(String app) {
        String a = app == null ? "" : app.toLowerCase(Locale.US);
        if (a.contains("wechat") || a.contains("weixin") || a.contains("微信")) return "微信";
        if (a.contains("qq")) return "QQ";
        if (a.contains("ykz") || a.contains("渝快政") || a.contains("gov")) return "渝快政";
        if (a.contains("ding")) return "钉钉";
        return app == null || app.isEmpty() ? "消息" : app;
    }

    private static int appColor(String app) {
        String a = app == null ? "" : app.toLowerCase(Locale.US);
        if (a.contains("wechat") || a.contains("weixin") || a.contains("微信")) return 0xFF22C55E;
        if (a.contains("qq")) return 0xFF38BDF8;
        if (a.contains("ykz") || a.contains("渝快政") || a.contains("gov")) return 0xFFE11D48;
        if (a.contains("ding")) return 0xFF3B82F6;
        return Theme.TEXT_TERTIARY;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            float x = e.getX(), y = e.getY();
            if (rThemeToggle.contains(x, y)) {
                Theme.toggle(getContext());
                if (listener != null) listener.onThemeChanged();
            } else if (rMusicPlay.contains(x, y)) {
                if (listener != null) listener.musicToggle();
            } else if (rMusicPrev.contains(x, y)) {
                if (listener != null) listener.musicPrev();
            } else if (rMusicNext.contains(x, y)) {
                if (listener != null) listener.musicNext();
            } else if (rNow.contains(x, y)) {
                if (listener != null) listener.openTab(1);
            } else if (rNas.contains(x, y)) {
                if (listener != null) listener.openTab(3);
            } else if (rMsg.contains(x, y)) {
                if (listener != null) listener.openTab(2);
            }
            return true;
        }
        return true;
    }
}
