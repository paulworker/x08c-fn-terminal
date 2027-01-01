package com.x08c.fnterminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** 米家页面用的小型开关。 */
public class MijiaSwitch extends View {
    public interface OnToggle { void onToggle(boolean on); }
    private boolean on;
    private boolean small;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private OnToggle listener;

    public MijiaSwitch(Context c, boolean on, boolean small) {
        super(c);
        this.on = on;
        this.small = small;
        setClickable(true);
        setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { toggle(); }
        });
    }

    public void setOn(boolean v) {
        if (on != v) { on = v; invalidate(); }
    }

    public boolean isOn() { return on; }

    public void setOnToggle(OnToggle l) { listener = l; }

    private void toggle() {
        on = !on;
        invalidate();
        if (listener != null) listener.onToggle(on);
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(dp(small ? 34 : 42), dp(small ? 20 : 24));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        rect.set(0, 0, w, h);
        float r = h / 2f;
        p.setShader(null);
        if (on) {
            int c1 = Theme.dark ? 0xFF6D87FF : 0xFF4F6BF0;
            int c2 = Theme.dark ? 0xFF93A9FF : 0xFF7B95FF;
            p.setShader(new LinearGradient(0, 0, w, h, c1, c2, Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, r, r, p);
            p.setShader(null);
        } else {
            p.setColor(Theme.dark ? 0x33FFFFFF : 0x337A8BA6);
            c.drawRoundRect(rect, r, r, p);
        }
        float kr = small ? dp(7f) : dp(9f);
        float kx = on ? (w - kr - dp(3f)) : (kr + dp(3f));
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(dp(2f), 0, dp(1f), 0x33000000);
        c.drawCircle(kx, h / 2f, kr, p);
        p.clearShadowLayer();
    }
}
