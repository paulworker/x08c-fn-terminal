package com.x08c.fnterminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** 台灯亮度滑条（0–100），松手后回调 onChanged。 */
public class MijiaSlider extends View {
    public interface Listener {
        void onChanging(int value);
        void onChanged(int value);
    }
    private int value = 60;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final RectF fill = new RectF();
    private Listener listener;

    public MijiaSlider(Context c) {
        super(c);
        setFocusable(true);
    }

    public void setValue(int v) {
        value = Math.max(0, Math.min(100, v));
        invalidate();
    }

    public void setListener(Listener l) { listener = l; }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        super.onMeasure(wSpec, hSpec);
        setMeasuredDimension(getMeasuredWidth(), (int) dp(28));
    }

    private void updateFromX(float x) {
        float pad = dp(10);
        float usable = Math.max(1f, getWidth() - pad * 2f);
        int v = Math.round(Math.max(0f, Math.min(1f, (x - pad) / usable)) * 100f);
        if (v != value) {
            value = v;
            invalidate();
            if (listener != null) listener.onChanging(value);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(e.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                updateFromX(e.getX());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                updateFromX(e.getX());
                if (e.getActionMasked() == MotionEvent.ACTION_UP && listener != null) listener.onChanged(value);
                performClick();
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() { super.performClick(); return true; }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float pad = dp(10), th = dp(8);
        float cy = h / 2f;
        track.set(pad, cy - th / 2f, w - pad, cy + th / 2f);
        p.setShader(null);
        p.setColor(Theme.dark ? 0x38FFFFFF : 0x477A8BA6);
        c.drawRoundRect(track, th / 2f, th / 2f, p);
        float kx = pad + (w - pad * 2f) * value / 100f;
        if (kx > pad + 1f) {
            fill.set(pad, cy - th / 2f, kx, cy + th / 2f);
            p.setShader(new LinearGradient(pad, 0, w - pad, 0, 0xFFFDE68A, 0xFFF59E0B, Shader.TileMode.CLAMP));
            c.drawRoundRect(fill, th / 2f, th / 2f, p);
            p.setShader(null);
        }
        float kr = dp(9);
        p.setColor(0x38F59E0B);
        c.drawCircle(kx, cy, kr + dp(3), p);
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(dp(3), 0, dp(1.5f), 0x3378500A);
        c.drawCircle(kx, cy, kr, p);
        p.clearShadowLayer();
    }
}
