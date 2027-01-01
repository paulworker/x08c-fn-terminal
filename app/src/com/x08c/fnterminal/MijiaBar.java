package com.x08c.fnterminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** 扫地机清扫进度条。 */
public class MijiaBar extends View {
    private float frac = 0.6f;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public MijiaBar(Context c) { super(c); }

    public void setFraction(float f) {
        frac = Math.max(0f, Math.min(1f, f));
        invalidate();
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(getDefaultSize(0, wSpec), (int) dp(7));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float rad = h / 2f;
        r.set(0, 0, w, h);
        p.setShader(null);
        p.setColor(Theme.dark ? 0x33FFFFFF : 0x297A8BA6);
        c.drawRoundRect(r, rad, rad, p);
        if (frac > 0.005f) {
            r.set(0, 0, Math.max(h, w * frac), h);
            p.setShader(new LinearGradient(0, 0, w, 0,
                    Theme.dark ? 0xFF6D87FF : 0xFF4F6BF0, Theme.dark ? 0xFF93A9FF : 0xFF7B95FF, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
        }
    }
}
