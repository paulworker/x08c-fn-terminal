package com.x08c.fnterminal;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** 时钟卡天气区的玻璃拟态动画：按官方天气类型绘制晴、云、雨、雷、雪、雾、霾、雾凇等场景。 */
public class WeatherAnim {
    private static int argb(int a, int r, int g, int b) {
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static float fract(float v) { return v - (float) Math.floor(v); }

    public static void draw(Canvas c, RectF r, int kind, long timeMs, boolean isDay, boolean dark, Paint p) {
        if (r == null || r.width() <= 2 || r.height() <= 2) return;
        float t = timeMs / 1000f;
        float rad = r.height() * 0.24f;
        Path clip = new Path();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        c.save();
        c.clipPath(clip);

        int[] pal = palette(kind, dark);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom, pal[0], pal[1], Shader.TileMode.CLAMP));
        c.drawRect(r, p);
        p.setShader(null);

        // 局部 108 x 82 坐标系，按实际区域等比缩放居中
        float s = Math.min(r.width() / 108f, r.height() / 82f);
        float ox = r.left + (r.width() - 108f * s) / 2f;
        float oy = r.top + (r.height() - 82f * s) / 2f;
        c.save();
        c.translate(ox, oy);
        c.scale(s, s);

        switch (kind) {
            case WeatherTypes.KIND_CLEAR: drawClear(c, p, t, isDay, dark); break;
            case WeatherTypes.KIND_PARTLY: drawPartly(c, p, t, isDay, dark); break;
            case WeatherTypes.KIND_CLOUDY: drawCloudy(c, p, t, isDay, dark); break;
            case WeatherTypes.KIND_OVERCAST: drawOvercast(c, p, t, dark); break;
            case WeatherTypes.KIND_RAIN_LIGHT: drawRain(c, p, t, 9, dark, false); break;
            case WeatherTypes.KIND_RAIN_MOD: drawRain(c, p, t, 15, dark, false); break;
            case WeatherTypes.KIND_RAIN_HEAVY: drawRain(c, p, t, 24, dark, false); break;
            case WeatherTypes.KIND_SHOWER: drawShower(c, p, t, isDay, dark); break;
            case WeatherTypes.KIND_THUNDER: drawThunder(c, p, t, dark); break;
            case WeatherTypes.KIND_SLEET: drawSleet(c, p, t, dark); break;
            case WeatherTypes.KIND_SNOW_LIGHT: drawSnow(c, p, t, 11, dark, false); break;
            case WeatherTypes.KIND_SNOW_MOD: drawSnow(c, p, t, 17, dark, false); break;
            case WeatherTypes.KIND_SNOW_HEAVY: drawSnow(c, p, t, 26, dark, false); break;
            case WeatherTypes.KIND_SNOW_SHOWER: drawSnow(c, p, t, 18, dark, true); break;
            case WeatherTypes.KIND_FOG: drawFog(c, p, t, dark); break;
            case WeatherTypes.KIND_HAZE: drawHaze(c, p, t, dark); break;
            case WeatherTypes.KIND_RIME: drawRime(c, p, t, dark); break;
            default: drawCloudy(c, p, t, isDay, dark); break;
        }
        c.restore();

        // 玻璃高光：左上柔光 + 斜向反射 + 顶部亮边
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(r.left + r.width() * 0.22f, r.top + r.height() * 0.08f,
                Math.max(r.width() * 0.85f, 1f), new int[]{0x55FFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(r, p);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                new int[]{0x33FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x22FFFFFF},
                new float[]{0f, 0.32f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(r, p);
        p.setShader(null);
        p.setColor(0x40FFFFFF);
        c.drawRoundRect(new RectF(r.left + rad, r.top + 2f, r.right - rad, r.top + 3.6f), 0.8f, 0.8f, p);
        c.restore();

        // 玻璃描边（外圈）
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.3f);
        p.setColor(dark ? 0x66FFFFFF : 0xAAFFFFFF);
        c.drawRoundRect(r, rad, rad, p);
        p.setColor(dark ? 0x33FFFFFF : 0x55FFFFFF);
        p.setStrokeWidth(1f);
        c.drawRoundRect(new RectF(r.left + 2.5f, r.top + 2.5f, r.right - 2.5f, r.bottom - 2.5f), rad - 2f, rad - 2f, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static int[] palette(int kind, boolean dark) {
        if (dark) {
            switch (kind) {
                case WeatherTypes.KIND_CLEAR: return new int[]{argb(225, 16, 42, 74), argb(175, 42, 62, 90)};
                case WeatherTypes.KIND_PARTLY: return new int[]{argb(220, 25, 45, 70), argb(175, 60, 78, 102)};
                case WeatherTypes.KIND_CLOUDY: return new int[]{argb(222, 38, 54, 76), argb(180, 75, 92, 116)};
                case WeatherTypes.KIND_OVERCAST: return new int[]{argb(228, 48, 60, 80), argb(192, 82, 96, 116)};
                case WeatherTypes.KIND_RAIN_LIGHT: case WeatherTypes.KIND_RAIN_MOD:
                case WeatherTypes.KIND_RAIN_HEAVY: case WeatherTypes.KIND_SHOWER:
                    return new int[]{argb(228, 26, 52, 84), argb(196, 58, 82, 112)};
                case WeatherTypes.KIND_THUNDER: return new int[]{argb(235, 15, 23, 42), argb(205, 51, 65, 85)};
                case WeatherTypes.KIND_SLEET: return new int[]{argb(225, 34, 58, 86), argb(190, 78, 98, 122)};
                case WeatherTypes.KIND_SNOW_LIGHT: case WeatherTypes.KIND_SNOW_MOD:
                case WeatherTypes.KIND_SNOW_HEAVY: case WeatherTypes.KIND_SNOW_SHOWER:
                    return new int[]{argb(220, 45, 66, 94), argb(185, 96, 116, 140)};
                case WeatherTypes.KIND_FOG: return new int[]{argb(222, 62, 76, 94), argb(192, 112, 126, 144)};
                case WeatherTypes.KIND_HAZE: return new int[]{argb(225, 74, 60, 40), argb(195, 108, 92, 68)};
                case WeatherTypes.KIND_RIME: return new int[]{argb(222, 22, 54, 88), argb(186, 92, 120, 148)};
                default: return new int[]{argb(222, 38, 54, 76), argb(180, 75, 92, 116)};
            }
        }
        switch (kind) {
            case WeatherTypes.KIND_CLEAR: return new int[]{argb(228, 86, 176, 242), argb(178, 200, 236, 255)};
            case WeatherTypes.KIND_PARTLY: return new int[]{argb(226, 118, 194, 248), argb(178, 222, 241, 254)};
            case WeatherTypes.KIND_CLOUDY: return new int[]{argb(226, 148, 190, 230), argb(182, 226, 239, 251)};
            case WeatherTypes.KIND_OVERCAST: return new int[]{argb(230, 146, 162, 184), argb(196, 206, 218, 231)};
            case WeatherTypes.KIND_RAIN_LIGHT: return new int[]{argb(230, 112, 152, 196), argb(200, 190, 224, 247)};
            case WeatherTypes.KIND_RAIN_MOD: return new int[]{argb(232, 92, 132, 178), argb(202, 172, 210, 238)};
            case WeatherTypes.KIND_RAIN_HEAVY: return new int[]{argb(234, 72, 108, 152), argb(204, 152, 188, 220)};
            case WeatherTypes.KIND_SHOWER: return new int[]{argb(228, 108, 166, 214), argb(188, 202, 232, 252)};
            case WeatherTypes.KIND_THUNDER: return new int[]{argb(236, 70, 84, 108), argb(208, 132, 148, 170)};
            case WeatherTypes.KIND_SLEET: return new int[]{argb(228, 118, 152, 190), argb(194, 190, 218, 244)};
            case WeatherTypes.KIND_SNOW_LIGHT: return new int[]{argb(222, 136, 194, 238), argb(186, 228, 243, 255)};
            case WeatherTypes.KIND_SNOW_MOD: return new int[]{argb(226, 120, 182, 232), argb(190, 222, 241, 255)};
            case WeatherTypes.KIND_SNOW_HEAVY: return new int[]{argb(232, 104, 166, 220), argb(198, 216, 238, 255)};
            case WeatherTypes.KIND_SNOW_SHOWER: return new int[]{argb(224, 126, 186, 232), argb(184, 224, 242, 255)};
            case WeatherTypes.KIND_FOG: return new int[]{argb(228, 162, 180, 198), argb(200, 232, 239, 246)};
            case WeatherTypes.KIND_HAZE: return new int[]{argb(230, 204, 174, 132), argb(202, 238, 224, 202)};
            case WeatherTypes.KIND_RIME: return new int[]{argb(224, 128, 188, 236), argb(190, 222, 242, 255)};
            default: return new int[]{argb(226, 148, 190, 230), argb(182, 226, 239, 251)};
        }
    }

    private static int cloudColor(boolean dark, int alpha) {
        return dark ? argb(alpha, 214, 224, 236) : argb(alpha, 255, 255, 255);
    }

    private static void cloud(Canvas c, Paint p, float cx, float cy, float sc, int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawRoundRect(new RectF(cx - 17f * sc, cy - 1f * sc, cx + 21f * sc, cy + 9.5f * sc), 5f * sc, 5f * sc, p);
        c.drawCircle(cx - 8f * sc, cy + 0.5f * sc, 7.5f * sc, p);
        c.drawCircle(cx + 2f * sc, cy - 5f * sc, 9.5f * sc, p);
        c.drawCircle(cx + 12f * sc, cy + 1f * sc, 6.5f * sc, p);
    }

    private static void stars(Canvas c, Paint p, float t, int count) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < count; i++) {
            float x = 8f + ((i * 37) % 92);
            float y = 8f + ((i * 23) % 34);
            int a = (int) (90 + 110 * (0.5 + 0.5 * Math.sin(t * 1.6 + i * 1.7)));
            p.setColor(argb(Math.max(30, Math.min(220, a)), 255, 255, 255));
            c.drawCircle(x, y, 0.9f + (i % 2) * 0.35f, p);
        }
    }

    private static void sun(Canvas c, Paint p, float cx, float cy, float r, float t) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, r * 3.0f, new int[]{0x99FFE08A, 0x33FFD166, 0x00FFD166},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * 3.0f, p);
        p.setShader(null);
        // 旋转光芒
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.8f);
        p.setColor(0xCCFFE08A);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI / 5.0 + t * 0.22;
            float x1 = cx + (float) Math.cos(a) * (r + 3.0f);
            float y1 = cy + (float) Math.sin(a) * (r + 3.0f);
            float rr = r + 5.0f + 1.4f * (float) Math.sin(t * 1.7 + i);
            float x2 = cx + (float) Math.cos(a) * rr;
            float y2 = cy + (float) Math.sin(a) * rr;
            c.drawLine(x1, y1, x2, y2, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFD166);
        c.drawCircle(cx, cy, r, p);
        p.setColor(0x55FFFFFF);
        c.drawCircle(cx - r * 0.32f, cy - r * 0.32f, r * 0.28f, p);
    }

    private static void moon(Canvas c, Paint p, float cx, float cy, float r, float t) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, r * 2.8f, new int[]{0x66E0F2FE, 0x00E0F2FE},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * 2.8f, p);
        p.setShader(null);
        Path m = new Path();
        m.addCircle(cx, cy, r, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(cx + r * 0.46f, cy - r * 0.28f, r * 0.92f, Path.Direction.CW);
        m.op(cut, Path.Op.DIFFERENCE);
        p.setColor(0xFFF1F5F9);
        c.drawPath(m, p);
    }

    /** 柔边椭圆雾气/霾团（径向渐变模拟模糊边缘，避免生硬色块）。 */
    private static void softBlob(Canvas c, Paint p, float cx, float cy, float rx, float alpha, int r, int g, int b) {
        float rr = 10f;
        c.save();
        c.translate(cx, cy);
        c.scale(Math.max(0.1f, rx / rr), 1f);
        int a = (int) Math.max(0, Math.min(255, alpha));
        p.setShader(new RadialGradient(0, 0, rr, new int[]{argb(a, r, g, b), argb((int) (a * 0.55f), r, g, b), argb(0, r, g, b)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(0, 0, rr, p);
        c.restore();
        p.setShader(null);
    }

    private static void drawClear(Canvas c, Paint p, float t, boolean isDay, boolean dark) {
        if (!isDay) {
            stars(c, p, t, 8);
            moon(c, p, 74f, 26f, 10f, t);
            // 飘动的夜云丝
            p.setColor(argb(40, 255, 255, 255));
            p.setStyle(Paint.Style.FILL);
            float x = 6f + ((t * 3.2f) % 100f);
            c.drawRoundRect(new RectF(x, 58f, x + 44f, 63f), 2.5f, 2.5f, p);
            return;
        }
        sun(c, p, 76f, 26f, 10.5f, t);
        // 漂浮光点
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 5; i++) {
            float x = 12f + ((i * 23 + t * (1.5f + i * 0.25f)) % 100f);
            float y = 18f + (i * 13) % 44 + 3f * (float) Math.sin(t * 0.8f + i);
            p.setColor(argb(50 + i * 8, 255, 255, 255));
            c.drawCircle(x, y, 1.2f + (i % 2) * 0.7f, p);
        }
        p.setColor(0x33FFFFFF);
        c.drawOval(new RectF(8f, 66f, 102f, 96f), p);
    }

    private static void drawPartly(Canvas c, Paint p, float t, boolean isDay, boolean dark) {
        if (isDay) sun(c, p, 72f, 23f, 8.5f, t);
        else { stars(c, p, t, 5); moon(c, p, 72f, 23f, 8f, t); }
        float x1 = 12f + ((t * 4.8f) % 92f);
        float x2 = 70f - ((t * 3.2f) % 88f);
        cloud(c, p, x2, 24f, 0.62f, cloudColor(dark, 120));
        cloud(c, p, x1, 44f, 1.05f, cloudColor(dark, 225));
        p.setColor(dark ? 0x3360A5FA : 0x44FFFFFF);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(0, 69f, 108f, 86f), 10f, 10f, p);
    }

    private static void drawCloudy(Canvas c, Paint p, float t, boolean isDay, boolean dark) {
        if (isDay) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x88FFE08A);
            c.drawCircle(76f, 22f, 8.5f, p);
        } else {
            stars(c, p, t, 4);
            moon(c, p, 76f, 22f, 7.5f, t);
        }
        float x1 = 8f + ((t * 3.7f) % 96f);
        float x2 = 74f - ((t * 2.6f) % 92f);
        float x3 = 40f + ((t * 1.6f + 40f) % 80f);
        cloud(c, p, x3, 20f, 0.66f, cloudColor(dark, 120));
        cloud(c, p, x2, 30f, 0.8f, cloudColor(dark, 170));
        cloud(c, p, x1, 47f, 1.12f, cloudColor(dark, 225));
    }

    private static void drawOvercast(Canvas c, Paint p, float t, boolean dark) {
        float x1 = 10f + ((t * 2.8f) % 92f);
        float x2 = 78f - ((t * 2.0f) % 88f);
        float x3 = 32f + ((t * 1.2f + 20f) % 70f);
        cloud(c, p, x2, 20f, 0.85f, cloudColor(dark, 105));
        cloud(c, p, x3, 36f, 0.95f, cloudColor(dark, 165));
        cloud(c, p, x1, 53f, 1.2f, cloudColor(dark, 215));
        p.setColor(dark ? 0x3394A3B8 : 0x557C8BA1);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(0, 72f, 108f, 86f), 8f, 8f, p);
    }

    private static void drawRain(Canvas c, Paint p, float t, int drops, boolean dark, boolean withSun) {
        cloud(c, p, 14f + ((t * 1.2f) % 12f), 24f, 0.75f, cloudColor(dark, 110));
        cloud(c, p, 53f, 26f, 1.12f, cloudColor(dark, 230));
        rainDrops(c, p, t, drops, dark);
        ripples(c, p, t, dark);
    }

    private static void rainDrops(Canvas c, Paint p, float t, int count, boolean dark) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.25f);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < count; i++) {
            float prog = fract(t * (0.85f + (i % 4) * 0.13f) + i * 0.173f);
            float x = 12f + ((i * 29) % 84) + (float) Math.sin(t * 0.7f + i) * 1.6f - prog * 4.5f;
            float y = 34f + prog * 43f;
            int a = 105 + (i % 3) * 35;
            p.setColor(dark ? argb(a, 186, 230, 253) : argb(a, 255, 255, 255));
            c.drawLine(x, y, x - 2.4f, y + 6.2f, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void ripples(Canvas c, Paint p, float t, boolean dark) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.0f);
        for (int k = 0; k < 3; k++) {
            float ph = fract(t * 0.55f + k * 0.31f);
            float rx = 5f + ph * 13f;
            float ry = 1.5f + ph * 3.2f;
            float cx = 20f + k * 31f;
            int a = (int) ((1f - ph) * 115);
            p.setColor(dark ? argb(a, 186, 230, 253) : argb(a, 255, 255, 255));
            c.drawOval(new RectF(cx - rx, 73f - ry, cx + rx, 73f + ry), p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawShower(Canvas c, Paint p, float t, boolean isDay, boolean dark) {
        if (isDay) sun(c, p, 82f, 20f, 7.5f, t);
        else moon(c, p, 82f, 20f, 6.5f, t);
        cloud(c, p, 34f, 24f, 1.0f, cloudColor(dark, 135));
        cloud(c, p, 48f, 29f, 1.08f, cloudColor(dark, 225));
        rainDrops(c, p, t, 17, dark);
        ripples(c, p, t, dark);
    }

    private static void drawThunder(Canvas c, Paint p, float t, boolean dark) {
        cloud(c, p, 18f + ((t * 1.3f) % 10f), 22f, 0.78f, cloudColor(dark, 105));
        cloud(c, p, 56f, 25f, 1.16f, cloudColor(dark, 235));
        float ct = t % 5.6f;
        float flash = 0f;
        if ((ct > 1.75f && ct < 1.92f) || (ct > 2.12f && ct < 2.26f)) flash = 1f;
        else if (ct > 2.44f && ct < 2.52f) flash = 0.45f;
        if (flash > 0f) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(argb((int) (95 * flash), 255, 255, 255));
            c.drawRect(0, 0, 108, 82, p);
            Path bolt = new Path();
            bolt.moveTo(58f, 32f); bolt.lineTo(49f, 49f); bolt.lineTo(58f, 49f);
            bolt.lineTo(50f, 66f); bolt.lineTo(65f, 45f); bolt.lineTo(56f, 45f); bolt.lineTo(64f, 32f);
            bolt.close();
            p.setColor(argb((int) (255 * Math.min(1f, 0.45f + flash)), 255, 241, 118));
            c.drawPath(bolt, p);
        }
        rainDrops(c, p, t, 15, dark);
        ripples(c, p, t, dark);
    }

    private static void drawSleet(Canvas c, Paint p, float t, boolean dark) {
        cloud(c, p, 52f, 25f, 1.1f, cloudColor(dark, 228));
        rainDrops(c, p, t, 7, dark);
        // 雪花点缀
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 8; i++) {
            float prog = fract(t * (0.2f + (i % 3) * 0.05f) + i * 0.31f);
            float x = 10f + ((i * 31) % 88) + (float) Math.sin(t * 1.2f + i) * 4f;
            float y = 34f + prog * 42f;
            p.setColor(argb(180 + (i % 2) * 40, 255, 255, 255));
            c.drawCircle(x, y, 1.3f + (i % 2) * 0.5f, p);
        }
    }

    private static void drawSnow(Canvas c, Paint p, float t, int count, boolean dark, boolean withSunMoon) {
        if (withSunMoon) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x88FFE8A3);
            c.drawCircle(82f, 20f, 7.5f, p);
        }
        cloud(c, p, 52f, 24f, 1.08f, cloudColor(dark, withSunMoon ? 170 : 228));
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < count; i++) {
            float prog = fract(t * (0.14f + (i % 4) * 0.035f) + i * 0.271f);
            float x = 8f + ((i * 23) % 92) + (float) Math.sin(t * 0.9f + i * 1.3f) * 5.5f;
            float y = 30f + prog * 47f;
            float rr = 1.15f + (i % 3) * 0.45f;
            int a = 150 + (i % 3) * 38;
            p.setColor(argb(Math.min(245, a), 255, 255, 255));
            c.drawCircle(x, y, rr, p);
            if (i % 4 == 0) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(0.8f);
                c.drawLine(x - rr - 1f, y, x + rr + 1f, y, p);
                c.drawLine(x, y - rr - 1f, x, y + rr + 1f, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
        // 积雪
        p.setColor(dark ? 0x66E2E8F0 : 0x99FFFFFF);
        c.drawOval(new RectF(-4f, 72f, 112f, 90f), p);
    }

    private static void drawFog(Canvas c, Paint p, float t, boolean dark) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        // 模糊的日光
        p.setColor(dark ? 0x33E2E8F0 : 0x66FFF3D6);
        c.drawCircle(76f, 21f, 9.5f, p);
        // 淡淡的云层，让雾天更有天气语义
        cloud(c, p, 30f + (float) Math.sin(t * 0.22f) * 8f, 25f, 0.78f, cloudColor(dark, 105));
        cloud(c, p, 82f - (float) Math.sin(t * 0.18f + 1f) * 5f, 20f, 0.42f, cloudColor(dark, 65));
        // 远山剪影
        Path hill = new Path();
        hill.moveTo(0, 74f);
        hill.cubicTo(22f, 57f, 34f, 63f, 52f, 68f);
        hill.cubicTo(70f, 72f, 86f, 58f, 108f, 65f);
        hill.lineTo(108f, 86f); hill.lineTo(0, 86f); hill.close();
        p.setColor(dark ? 0x33475569 : 0x3394A3B8);
        c.drawPath(hill, p);
        // 层层飘动的柔边雾团
        for (int i = 0; i < 5; i++) {
            float cx = 12f + i * 20f + (float) Math.sin(t * 0.28f + i * 1.35f) * 13f;
            float cy = 28f + i * 9.5f + (float) Math.cos(t * 0.21f + i) * 2.2f;
            softBlob(c, p, cx, cy, 34f + (i % 2) * 8f, dark ? 88 : 150, 255, 255, 255);
        }
        softBlob(c, p, 20f + (float) Math.sin(t * 0.22f) * 10f, 72f, 46f, dark ? 70 : 130, 255, 255, 255);
        softBlob(c, p, 82f - (float) Math.sin(t * 0.24f + 1f) * 10f, 67f, 42f, dark ? 60 : 110, 255, 255, 255);
    }

    private static void drawHaze(Canvas c, Paint p, float t, boolean dark) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        // 灰黄日光
        p.setShader(new RadialGradient(76f, 24f, 26f, new int[]{0x99F5C26B, 0x00F5C26B},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(76f, 24f, 26f, p);
        p.setShader(null);
        p.setColor(0xAAF5C26B);
        c.drawCircle(76f, 24f, 9f, p);
        for (int i = 0; i < 3; i++) {
            float x = 2f + (float) Math.sin(t * 0.25f + i * 1.8f) * 10f;
            float y = 34f + i * 12f;
            p.setColor(dark ? argb(55, 214, 180, 130) : argb(85, 214, 170, 110));
            c.drawRoundRect(new RectF(x, y, x + 92f, y + 8f), 4f, 4f, p);
        }
        // 悬浮颗粒
        for (int i = 0; i < 9; i++) {
            float x = 6f + ((i * 29 + t * (2.0f + i * 0.4f)) % 98f);
            float y = 16f + ((i * 19) % 54) + (float) Math.sin(t * 0.7f + i) * 2f;
            p.setColor(dark ? argb(100, 245, 194, 107) : argb(120, 180, 131, 70));
            c.drawCircle(x, y, 0.8f + (i % 2) * 0.5f, p);
        }
    }

    private static void drawRime(Canvas c, Paint p, float t, boolean dark) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(dark ? 0x33E0F2FE : 0x66FFFFFF);
        c.drawCircle(78f, 22f, 10f, p);
        for (int i = 0; i < 3; i++) {
            float x = 4f + (float) Math.sin(t * 0.3f + i * 1.6f) * 10f;
            float y = 34f + i * 12f;
            p.setColor(dark ? argb(58, 226, 232, 240) : argb(105, 255, 255, 255));
            c.drawRoundRect(new RectF(x, y, x + 86f, y + 9f), 4.5f, 4.5f, p);
        }
        // 冰晶闪烁
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.9f);
        for (int i = 0; i < 9; i++) {
            float x = 10f + ((i * 31) % 88);
            float y = 14f + ((i * 17) % 50);
            float a = 0.45f + 0.45f * (float) Math.sin(t * 2.0f + i * 1.3f);
            p.setColor(argb((int) (190 * Math.max(0.1f, a)), 255, 255, 255));
            float rr = 2.2f + (i % 2) * 0.8f;
            c.drawLine(x - rr, y, x + rr, y, p);
            c.drawLine(x, y - rr, x, y + rr, p);
            c.drawLine(x - rr * 0.6f, y - rr * 0.6f, x + rr * 0.6f, y + rr * 0.6f, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(dark ? 0x55E0F2FE : 0x88FFFFFF);
        c.drawOval(new RectF(-4f, 73f, 112f, 92f), p);
    }
}
