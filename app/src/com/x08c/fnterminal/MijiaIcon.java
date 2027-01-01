package com.x08c.fnterminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** 米家页面线性图标：用 Canvas 画简洁描边图标，避免引入额外图片资源。 */
public class MijiaIcon extends View {
    public static final String LOCK = "lock";
    public static final String BULB = "bulb";
    public static final String BATH = "bath";
    public static final String ROBOT = "robot";
    public static final String GRID = "grid";
    public static final String HOME = "home";
    public static final String LEAVE = "leave";
    public static final String MOON = "moon";
    public static final String FILM = "film";
    public static final String PULSE = "pulse";

    private final String name;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    public MijiaIcon(Context context, String name, int color) {
        super(context);
        this.name = name;
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        setWillNotDraw(false);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = Math.min(w, h) / 24f;
        c.save();
        c.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f);
        c.scale(s, s);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.9f);
        path.reset();
        if (LOCK.equals(name)) {
            rect.set(5, 11, 19, 21);
            c.drawRoundRect(rect, 2.5f, 2.5f, p);
            path.moveTo(8, 11); path.lineTo(8, 8);
            path.cubicTo(8, 5.7f, 9.8f, 4, 12, 4);
            path.cubicTo(14.2f, 4, 16, 5.7f, 16, 8);
            path.lineTo(16, 11);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(12, 16, 1.4f, p);
        } else if (BULB.equals(name)) {
            path.moveTo(9.2f, 18); path.lineTo(14.8f, 18);
            path.moveTo(10.2f, 21); path.lineTo(13.8f, 21);
            path.moveTo(12, 3);
            path.cubicTo(8.7f, 3, 6, 5.7f, 6, 9);
            path.cubicTo(6, 11.2f, 7.2f, 12.6f, 8.6f, 14);
            path.cubicTo(9.3f, 14.7f, 9.8f, 15.5f, 10, 16.5f);
            path.lineTo(14, 16.5f);
            path.cubicTo(14.2f, 15.5f, 14.7f, 14.7f, 15.4f, 14);
            path.cubicTo(16.8f, 12.6f, 18, 11.2f, 18, 9);
            path.cubicTo(18, 5.7f, 15.3f, 3, 12, 3);
            c.drawPath(path, p);
        } else if (BATH.equals(name)) {
            rect.set(4, 5.5f, 20, 14.5f);
            c.drawRoundRect(rect, 2.2f, 2.2f, p);
            c.drawLine(8, 9.5f, 16, 9.5f, p);
            for (int i = 0; i < 3; i++) {
                float x = 6.5f + i * 4f;
                path.reset();
                path.moveTo(x, 18.5f);
                path.cubicTo(x + 0.7f, 17.1f, x + 1.4f, 17.1f, x + 2f, 18.5f);
                c.drawPath(path, p);
            }
        } else if (ROBOT.equals(name)) {
            c.drawCircle(12, 13, 7, p);
            c.drawCircle(12, 13, 2.2f, p);
            c.drawLine(5, 7.2f, 19, 7.2f, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(17, 7.2f, 1.0f, p);
        } else if (GRID.equals(name)) {
            rect.set(4, 4, 10.4f, 10.4f); c.drawRoundRect(rect, 1.6f, 1.6f, p);
            rect.set(13.6f, 4, 20, 10.4f); c.drawRoundRect(rect, 1.6f, 1.6f, p);
            rect.set(4, 13.6f, 10.4f, 20); c.drawRoundRect(rect, 1.6f, 1.6f, p);
            rect.set(13.6f, 13.6f, 20, 20); c.drawRoundRect(rect, 1.6f, 1.6f, p);
        } else if (HOME.equals(name)) {
            path.moveTo(4, 11.5f); path.lineTo(12, 5); path.lineTo(20, 11.5f);
            path.moveTo(6, 10); path.lineTo(6, 19); path.lineTo(18, 19); path.lineTo(18, 10);
            c.drawPath(path, p);
        } else if (LEAVE.equals(name)) {
            path.moveTo(10, 4); path.lineTo(6, 4); path.lineTo(6, 20); path.lineTo(10, 20);
            path.moveTo(14, 8); path.lineTo(18, 12); path.lineTo(14, 16);
            path.moveTo(18, 12); path.lineTo(9, 12);
            c.drawPath(path, p);
        } else if (MOON.equals(name)) {
            path.moveTo(20, 14.5f);
            path.cubicTo(18.3f, 16.9f, 14.8f, 18.6f, 11.2f, 17.4f);
            path.cubicTo(6.8f, 16.0f, 4.7f, 11.7f, 6.4f, 7.9f);
            path.cubicTo(7.4f, 5.6f, 9.5f, 4.2f, 11.8f, 4);
            path.cubicTo(9.0f, 6.2f, 8.4f, 10.2f, 10.4f, 13.0f);
            path.cubicTo(12.3f, 15.5f, 15.8f, 16.4f, 20, 14.5f);
            path.close();
            c.drawPath(path, p);
        } else if (FILM.equals(name)) {
            rect.set(3.5f, 5, 20.5f, 19);
            c.drawRoundRect(rect, 2f, 2f, p);
            c.drawLine(8, 5, 8, 19, p);
            c.drawLine(16, 5, 16, 19, p);
            c.drawLine(3.5f, 9.5f, 8, 9.5f, p);
            c.drawLine(3.5f, 14.5f, 8, 14.5f, p);
            c.drawLine(16, 9.5f, 20.5f, 9.5f, p);
            c.drawLine(16, 14.5f, 20.5f, 14.5f, p);
        } else if (PULSE.equals(name)) {
            path.moveTo(3, 12); path.lineTo(7, 12); path.lineTo(9.5f, 6);
            path.lineTo(13.5f, 18); path.lineTo(16, 12); path.lineTo(21, 12);
            c.drawPath(path, p);
        }
        c.restore();
    }
}
