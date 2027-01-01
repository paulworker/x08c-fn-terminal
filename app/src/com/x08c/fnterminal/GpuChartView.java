package com.x08c.fnterminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 监控页 GPU 使用率曲线：0–100%，最近 60 个采样点（约 3 分钟）。 */
public class GpuChartView extends View {
    public static final int MAX_POINTS = 60;
    private static final long DURATION_MS = 3000L; // 与 MonitorView 采样周期一致，用于标注时间跨度

    private final List<Float> data = new ArrayList<Float>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final Path fill = new Path();
    private final RectF area = new RectF();
    private long lastUpdateMs = 0;

    public GpuChartView(Context context) {
        super(context);
        setBackgroundColor(0x00000000);
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10, getResources().getDisplayMetrics()));
    }

    public synchronized void setSeries(List<Float> values) {
        data.clear();
        if (values != null) {
            int from = Math.max(0, values.size() - MAX_POINTS);
            for (int i = from; i < values.size(); i++) {
                Float f = values.get(i);
                data.add(f == null ? Float.NaN : f);
            }
        }
        lastUpdateMs = SystemClock.uptimeMillis();
        invalidate();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float left = dp(42), right = w - dp(4), top = dp(8), bottom = h - dp(18);
        area.set(left, top, right, bottom);
        float cw = Math.max(1f, area.width());
        float ch = Math.max(1f, area.height());

        // 网格与 Y 轴刻度
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        text.setColor(Theme.TEXT_MUTED);
        text.setTextAlign(Paint.Align.RIGHT);
        float[] levels = {100f, 75f, 50f, 25f, 0f};
        String[] marks = {"100%", "", "50%", "", "0%"};
        for (int i = 0; i < levels.length; i++) {
            float y = area.top + (1f - levels[i] / 100f) * ch;
            paint.setColor(Theme.DIVIDER);
            c.drawLine(area.left, y, area.right, y, paint);
            if (!marks[i].isEmpty()) {
                text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9.5f, getResources().getDisplayMetrics()));
                c.drawText(marks[i], area.left - dp(5), y + dp(3.2f), text);
            }
        }
        paint.setColor(Theme.DIVIDER);
        c.drawLine(area.left, area.top, area.left, area.bottom, paint);

        // 时间标注
        text.setTextAlign(Paint.Align.RIGHT);
        text.setColor(Theme.TEXT_MUTED);
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9.5f, getResources().getDisplayMetrics()));
        long span = Math.max(DURATION_MS, (long) data.size() * DURATION_MS);
        int sec = (int) (span / 1000);
        String spanText = data.size() <= 1 ? "刚刚开始采集" : (sec < 60 ? ("最近 " + sec + " 秒") : String.format(Locale.US, "最近 %d 分 %02d 秒", sec / 60, sec % 60));
        c.drawText(spanText, area.right, h - dp(2.5f), text);

        synchronized (this) {
            int n = data.size();
            if (n == 0) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(Theme.TEXT_MUTED);
                text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11.5f, getResources().getDisplayMetrics()));
                c.drawText("正在采集 GPU 使用率…", area.centerX(), area.centerY() + dp(4), text);
                return;
            }

            line.reset();
            float firstX = 0, lastX = 0, lastY = 0;
            boolean started = false;
            float lastValidY = area.bottom;
            for (int i = 0; i < n; i++) {
                float v = data.get(i);
                if (Float.isNaN(v)) continue;
                float x = area.left + (n == 1 ? cw / 2f : cw * i / (float) (MAX_POINTS - 1));
                float y = area.top + (1f - Math.max(0f, Math.min(100f, v)) / 100f) * ch;
                if (!started) {
                    line.moveTo(x, y);
                    firstX = x;
                    started = true;
                } else {
                    line.lineTo(x, y);
                }
                lastX = x;
                lastY = y;
                lastValidY = y;
            }
            if (!started) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setColor(Theme.TEXT_MUTED);
                c.drawText("正在采集 GPU 使用率…", area.centerX(), area.centerY() + dp(4), text);
                return;
            }

            // 渐变面积
            fill.reset();
            fill.addPath(line);
            fill.lineTo(lastX, area.bottom);
            fill.lineTo(firstX, area.bottom);
            fill.close();
            int accent = Theme.ACCENT;
            int topAlpha = (accent & 0x00FFFFFF) | 0x55000000;
            int bottomAlpha = (accent & 0x00FFFFFF) | 0x05000000;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, area.top, 0, area.bottom, topAlpha, bottomAlpha, Shader.TileMode.CLAMP));
            c.drawPath(fill, paint);
            paint.setShader(null);

            // 曲线
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.2f));
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(accent);
            c.drawPath(line, paint);

            // 当前点 + 柔光
            paint.setStyle(Paint.Style.FILL);
            paint.setColor((accent & 0x00FFFFFF) | 0x33000000);
            c.drawCircle(lastX, lastY, dp(7f), paint);
            paint.setColor(accent);
            c.drawCircle(lastX, lastY, dp(3.2f), paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(lastX, lastY, dp(1.5f), paint);
        }
    }
}
