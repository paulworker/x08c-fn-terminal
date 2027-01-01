package com.x08c.fnterminal;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.View;
import android.view.View.OnClickListener;

import java.util.List;
import java.util.Locale;

/**
 * 全屏自绘音乐播放器：大封面 + 动态取色背景 + 歌词 + 大号触控按钮。
 */
public class MusicView extends View {

    public interface Listener {
        void onLoginRequested();

        void onOpenLibrary();
    }

    private final MusicPlayerManager pm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private boolean visible = false;

    private float W, H;
    private final RectF rPlay = new RectF();
    private final RectF rPrev = new RectF();
    private final RectF rNext = new RectF();
    private final RectF rMode = new RectF();
    private final RectF rLibrary = new RectF();
    private final RectF rPlaylist = new RectF();
    private final RectF rLogin = new RectF();
    private final RectF rProgress = new RectF();
    private final RectF rLyricMinus = new RectF();
    private final RectF rLyricPlus = new RectF();
    private float lyricScale = 1.0f;

    private boolean dragging = false;
    private float dragProgress = 0f;
    private String accentId = "";
    private int accent = Theme.ACCENT;
    private String requestedCoverId = "";

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (visible) {
                invalidate();
                ui.postDelayed(this, 500);
            }
        }
    };

    public MusicView(Context context) {
        super(context);
        pm = MusicPlayerManager.get(context);
        lyricScale = pm.prefs().getFloat("lyric_scale", 1.0f);
        if (lyricScale < 0.7f) lyricScale = 0.7f;
        if (lyricScale > 1.4f) lyricScale = 1.4f;
        setBackgroundColor(0x00000000);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setVisible(boolean v) {
        if (visible == v) return;
        visible = v;
        ui.removeCallbacks(tick);
        if (v) {
            invalidate();
            ui.postDelayed(tick, 500);
        }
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

    private float sp(float sp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics());
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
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

    private void drawNote(Canvas c, float cx, float cy, float size, int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        float r = size * 0.17f;
        c.drawCircle(cx - size * 0.12f, cy + size * 0.28f, r, paint);
        c.drawCircle(cx + size * 0.22f, cy + size * 0.20f, r, paint);
        Path p = new Path();
        float sw = size * 0.075f;
        p.addRect(cx - size * 0.12f + r * 0.55f, cy - size * 0.32f, cx - size * 0.12f + r * 0.55f + sw, cy + size * 0.28f, Path.Direction.CW);
        p.addRect(cx + size * 0.22f + r * 0.55f, cy - size * 0.40f, cx + size * 0.22f + r * 0.55f + sw, cy + size * 0.20f, Path.Direction.CW);
        p.moveTo(cx - size * 0.12f + r * 0.55f, cy - size * 0.32f);
        p.lineTo(cx + size * 0.22f + r * 0.55f + sw, cy - size * 0.41f);
        p.lineTo(cx + size * 0.22f + r * 0.55f + sw, cy - size * 0.32f);
        p.lineTo(cx - size * 0.12f + r * 0.55f, cy - size * 0.23f);
        p.close();
        c.drawPath(p, paint);
    }

    private void drawCover(Canvas c, RectF dst, Bitmap bmp, float radius, int accentColor) {
        RectF save = new RectF(dst);
        Path clip = new Path();
        clip.addRoundRect(dst, radius, radius, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        if (bmp != null) {
            float bw = bmp.getWidth(), bh = bmp.getHeight();
            float dstRatio = dst.width() / dst.height();
            float srcRatio = bw / bh;
            float sw, sh, sl, st;
            if (srcRatio > dstRatio) {
                sh = bh;
                sw = bh * dstRatio;
                sl = (bw - sw) / 2f;
                st = 0;
            } else {
                sw = bw;
                sh = bw / dstRatio;
                sl = 0;
                st = (bh - sh) / 2f;
            }
            paint.setShader(null);
            paint.setAlpha(255);
            c.drawBitmap(bmp, new Rect((int) sl, (int) st, (int) (sl + sw), (int) (st + sh)), save, paint);
        } else {
            LinearGradient g = new LinearGradient(dst.left, dst.top, dst.right, dst.bottom,
                    accentColor, Theme.COVER_FALLBACK, Shader.TileMode.CLAMP);
            paint.setShader(g);
            c.drawRect(dst, paint);
            paint.setShader(null);
            drawNote(c, dst.centerX(), dst.centerY(), dst.width() * 0.42f, Theme.SOFT_FILL);
        }
        c.restore();
    }

    private void drawTriangle(Canvas c, float cx, float cy, float size, boolean left, int color) {
        Path p = new Path();
        float h = size * 0.5f;
        float w = size * 0.42f;
        if (!left) {
            p.moveTo(cx - w, cy - h);
            p.lineTo(cx - w, cy + h);
            p.lineTo(cx + w * 1.15f, cy);
        } else {
            p.moveTo(cx + w, cy - h);
            p.lineTo(cx + w, cy + h);
            p.lineTo(cx - w * 1.15f, cy);
        }
        p.close();
        paint.setShader(null);
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        c.drawPath(p, paint);
    }

    private void drawSkip(Canvas c, float cx, float cy, float r, boolean next) {
        paint.setShader(null);
        paint.setColor(Theme.SOFT_FILL);
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r, paint);
        paint.setColor(Theme.TEXT_SECONDARY);
        float size = r * 0.9f;
        float dir = next ? 1 : -1;
        // two triangles + bar
        drawTriangle(c, cx - dir * size * 0.20f, cy, size * 0.72f, !next, Theme.TEXT_SECONDARY);
        drawTriangle(c, cx + dir * size * 0.16f, cy, size * 0.72f, !next, Theme.TEXT_SECONDARY);
        paint.setColor(Theme.TEXT_SECONDARY);
        float bw = size * 0.14f;
        float bx = cx + dir * size * 0.42f;
        c.drawRoundRect(new RectF(bx - bw / 2, cy - size * 0.34f, bx + bw / 2, cy + size * 0.34f), bw / 2, bw / 2, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (W <= 0 || H <= 0) return;
        final float x0 = W * 0.055f;
        final float right = W - W * 0.055f;

        // 背景
        c.drawColor(Theme.BG2);
        MusicPlayerManager.Track t = pm.currentTrack();
        Bitmap cover = null;
        if (pm.loggedIn && t != null) {
            cover = pm.cachedCover(t.coverId);
            if (cover == null && t.coverId != null && !t.coverId.isEmpty()) {
                if (!t.coverId.equals(requestedCoverId)) {
                    requestedCoverId = t.coverId;
                    pm.requestCover(t.coverId, new MusicPlayerManager.CoverCallback() {
                        @Override
                        public void onCover(Bitmap bmp) {
                            invalidate();
                        }
                    });
                }
            }
            if (cover != null) {
                String id = t.coverId == null ? "" : t.coverId;
                if (!id.equals(accentId)) {
                    accentId = id;
                    accent = pm.accentColor(id, cover);
                }
            }
        }
        if (cover != null) {
            paint.setShader(null);
            paint.setAlpha(14);
            float bw = cover.getWidth(), bh = cover.getHeight();
            float ratio = W / H;
            if (bw / bh > ratio) {
                float sw = bh * ratio;
                float sl = (bw - sw) / 2;
                c.drawBitmap(cover, new Rect((int) sl, 0, (int) (sl + sw), (int) bh), new RectF(0, 0, W, H), paint);
            } else {
                float sh = bw / ratio;
                float st = (bh - sh) / 2;
                c.drawBitmap(cover, new Rect(0, (int) st, (int) bw, (int) (st + sh)), new RectF(0, 0, W, H), paint);
            }
            paint.setAlpha(255);
        }
        paint.setShader(new LinearGradient(0, 0, W, H, new int[]{Theme.BG1, Theme.BG2, Theme.BG3, Theme.BG4}, new float[]{0f, 0.42f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(null);
        int glow = (accent & 0x00FFFFFF) | 0x18000000;
        paint.setShader(new RadialGradient(W * 0.84f, H * 0.05f, Math.max(W * 0.55f, 1f),
                new int[]{glow, 0x00000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        paint.setShader(null);

        // 未登录飞牛音乐且没有正在播放的网易云歌曲时，显示登录引导
        if (!pm.loggedIn && t == null) {
            drawLogin(c);
            return;
        }
        if (t == null && pm.tracks.isEmpty()) {
            drawCenterMessage(c, pm.loadingLibrary ? "正在读取音乐库…" : "音乐库是空的",
                    pm.status.isEmpty() ? "点下方按钮打开曲库搜索网易云 VIP 歌曲" : pm.status);
            return;
        }
        if (t == null) {
            drawCenterMessage(c, "飞牛音乐", "在「曲库」里选一首歌开始播放吧");
            return;
        }

        // 左侧大封面
        float coverSize = Math.min(H * 0.72f, W * 0.35f);
        RectF coverRect = new RectF(x0, (H - coverSize) / 2f - H * 0.01f, x0 + coverSize, (H - coverSize) / 2f + coverSize - H * 0.01f);
        // 专辑封面：干净的原图，不加阴影、不加边框、不加任何叠加效果
        float coverRad = H * 0.032f;
        drawCover(c, coverRect, cover, coverRad, accent);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);

        // 右侧信息
        float rx = coverRect.right + W * 0.045f;
        float maxW = right - rx;
        if (maxW < W * 0.30f) maxW = W * 0.30f;

        float titleSize = sp(34);
        float titleY = coverRect.top + H * 0.075f;
        // 顶部小标签
        setText(sp(11), accent, true);
        tp.setLetterSpacing(0.12f);
        c.drawText("正在播放", rx, titleY - titleSize * 1.35f, tp);
        tp.setLetterSpacing(0f);

        // 歌词字体大小调节按钮（A- / A+），位置在右栏右上角
        float lbR = sp(24);
        float lbCy = titleY - titleSize * 1.35f - sp(6);
        rLyricPlus.set(right - lbR * 2, lbCy - lbR, right, lbCy + lbR);
        rLyricMinus.set(right - lbR * 4.4f, lbCy - lbR, right - lbR * 2.4f, lbCy + lbR);
        paint.setShader(null);
        paint.setColor(Theme.SOFT_FILL);
        c.drawRoundRect(rLyricMinus, lbR, lbR, paint);
        c.drawRoundRect(rLyricPlus, lbR, lbR, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(Theme.CARD_STROKE);
        c.drawRoundRect(rLyricMinus, lbR, lbR, paint);
        c.drawRoundRect(rLyricPlus, lbR, lbR, paint);
        paint.setStyle(Paint.Style.FILL);
        setText(sp(12.5f), Theme.TEXT_PRIMARY, true);
        String mm = "A-";
        c.drawText(mm, rLyricMinus.centerX() - tp.measureText(mm) / 2, rLyricMinus.centerY() + sp(4.5f), tp);
        String pp = "A+";
        c.drawText(pp, rLyricPlus.centerX() - tp.measureText(pp) / 2, rLyricPlus.centerY() + sp(4.5f), tp);

        setText(titleSize, Theme.TEXT_PRIMARY, true);
        c.drawText(fit(t.title, titleSize, true, maxW), rx, titleY, tp);

        float artistSize = sp(17);
        String artist = (t.artist == null || t.artist.isEmpty()) ? "未知歌手" : t.artist;
        setText(artistSize, Theme.TEXT_SECONDARY, false);
        c.drawText(fit(artist, artistSize, false, maxW), rx, titleY + sp(27), tp);

        float albumSize = sp(12.5f);
        float metaY = titleY + sp(27) + sp(22);
        String album = (t.album == null || t.album.isEmpty()) ? "" : t.album;
        setText(albumSize, Theme.TEXT_SECONDARY, false);
        c.drawText(fit("专辑：" + (album.isEmpty() ? "未知" : album), albumSize, false, maxW), rx, metaY, tp);
        String rel = t.releaseDate == null ? "" : t.releaseDate.trim();
        setText(albumSize, Theme.TEXT_SECONDARY, false);
        c.drawText(fit("发行时间：" + (rel.isEmpty() ? "未知" : rel), albumSize, false, maxW), rx, metaY + sp(21), tp);

        // 歌词
        float lyricY = metaY + sp(21) + H * 0.068f;
        int pos = dragging ? (int) (dragProgress * pm.durationMs) : pm.positionMs();
        String[] lyr = pm.currentLyrics(pos);
        if (lyr == null) {
            setText(sp(14), Theme.TEXT_PRIMARY, false);
            c.drawText("暂无歌词", rx, lyricY, tp);
        } else {
            float curSize = sp(20) * lyricScale;
            float nextSize = sp(15) * lyricScale;
            if (lyr[0] != null && !lyr[0].isEmpty()) {
                setText(curSize, Theme.TEXT_PRIMARY, true);
                c.drawText(fit(lyr[0], curSize, true, maxW), rx, lyricY, tp);
            }
            if (lyr[1] != null && !lyr[1].isEmpty()) {
                setText(nextSize, Theme.TEXT_PRIMARY, false);
                c.drawText(fit(lyr[1], nextSize, false, maxW), rx, lyricY + Math.max(sp(28), curSize * 1.45f), tp);
            }
        }
        if (pm.status != null && !pm.status.isEmpty()) {
            setText(sp(11.5f), 0xFFB91C1C, false);
            c.drawText(fit(pm.status, sp(11.5f), false, maxW), rx, lyricY + sp(64), tp);
        }

        // 进度条
        float progY = H * 0.735f;
        rProgress.set(rx - 10, progY - sp(20), right + 10, progY + sp(30));
        float barH = Math.max(4f, H * 0.011f);
        paint.setShader(null);
        paint.setColor(Theme.SOFT_FILL);
        c.drawRoundRect(new RectF(rx, progY - barH / 2, right, progY + barH / 2), barH / 2, barH / 2, paint);
        int dur = Math.max(pm.durationMs, 1);
        float frac = dragging ? dragProgress : Math.max(0f, Math.min(1f, pos / (float) dur));
        float px = rx + (right - rx) * frac;
        paint.setColor(accent);
        c.drawRoundRect(new RectF(rx, progY - barH / 2, px, progY + barH / 2), barH / 2, barH / 2, paint);
        paint.setColor(Color.WHITE);
        c.drawCircle(px, progY, barH * 1.55f, paint);

        setText(sp(11.5f), Theme.TEXT_TERTIARY, false);
        c.drawText(fmtTime(pos), rx, progY + sp(24), tp);
        String rt = fmtTime(dur);
        c.drawText(rt, right - tp.measureText(rt), progY + sp(24), tp);

        // 控制按钮
        float cy = H * 0.885f;
        float playR = H * 0.072f;
        float skipR = playR * 0.74f;
        float gap = playR * 1.95f;

        // 曲库 / 播放列表按钮组：整体靠右对齐
        float plX = right - sp(48);
        float libX = plX - sp(48) - sp(8) - sp(42);
        float libLeft = libX - sp(42);

        // 模式按钮（左）：固定在右栏左边缘，文字左缘与进度条左缘对齐
        setText(sp(12), Theme.NAV_TEXT, false);
        String modeTxt = pm.modeName();
        float mw = tp.measureText(modeTxt);
        float modeX = rx + sp(50);
        rMode.set(modeX - sp(50), cy - sp(26), modeX + sp(50), cy + sp(26));
        float modeRight = modeX + mw / 2f;
        c.drawText(modeTxt, modeX - mw / 2, cy + sp(4), tp);

        // 上一首 / 播放 / 下一首：在“列表循环”右缘与“曲库”左缘之间视觉居中
        float centerX = (modeRight + libLeft) / 2f;
        rPlay.set(centerX - playR * 1.35f, cy - playR * 1.35f, centerX + playR * 1.35f, cy + playR * 1.35f);
        rPrev.set(centerX - gap - skipR * 1.4f, cy - skipR * 1.4f, centerX - gap + skipR * 1.4f, cy + skipR * 1.4f);
        rNext.set(centerX + gap - skipR * 1.4f, cy - skipR * 1.4f, centerX + gap + skipR * 1.4f, cy + skipR * 1.4f);

        rLibrary.set(libX - sp(42), cy - sp(23), libX + sp(42), cy + sp(23));
        paint.setColor(Theme.SOFT_FILL);
        c.drawRoundRect(rLibrary, sp(20), sp(20), paint);
        setText(sp(13), Theme.TEXT_PRIMARY, true);
        String libTxt = "曲库";
        float lw = tp.measureText(libTxt);
        c.drawText(libTxt, libX - lw / 2, cy + sp(5), tp);

        // 播放列表按钮（曲库右侧，最右对齐）
        rPlaylist.set(plX - sp(48), cy - sp(23), plX + sp(48), cy + sp(23));
        paint.setColor(Theme.SOFT_FILL);
        c.drawRoundRect(rPlaylist, sp(20), sp(20), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(Theme.CARD_STROKE);
        c.drawRoundRect(rPlaylist, sp(20), sp(20), paint);
        paint.setStyle(Paint.Style.FILL);
        setText(sp(13), Theme.TEXT_PRIMARY, true);
        String plTxt = "播放列表";
        c.drawText(plTxt, plX - tp.measureText(plTxt) / 2, cy + sp(5), tp);

        // 上一首 / 下一首
        drawSkip(c, rPrev.centerX(), cy, skipR, false);
        drawSkip(c, rNext.centerX(), cy, skipR, true);

        // 播放键
        paint.setShader(null);
        paint.setColor(accent);
        c.drawCircle(centerX, cy, playR, paint);
        // 高光
        paint.setColor(0x22FFFFFF);
        c.drawCircle(centerX - playR * 0.22f, cy - playR * 0.25f, playR * 0.55f, paint);
        if (pm.preparing) {
            setText(playR * 0.8f, 0xFFFFFFFF, true);
            String dots = "…";
            c.drawText(dots, centerX - tp.measureText(dots) / 2, cy + playR * 0.28f, tp);
        } else if (pm.playing) {
            paint.setColor(0xFFFFFFFF);
            float bw = playR * 0.20f, bh = playR * 0.78f;
            c.drawRoundRect(new RectF(centerX - playR * 0.30f - bw / 2, cy - bh / 2, centerX - playR * 0.30f + bw / 2, cy + bh / 2), bw / 2, bw / 2, paint);
            c.drawRoundRect(new RectF(centerX + playR * 0.30f - bw / 2, cy - bh / 2, centerX + playR * 0.30f + bw / 2, cy + bh / 2), bw / 2, bw / 2, paint);
        } else {
            drawTriangle(c, centerX + playR * 0.08f, cy, playR * 0.86f, false, 0xFFFFFFFF);
        }
    }

    private void drawLogin(Canvas c) {
        float cx = W * 0.5f;
        float cy = H * 0.36f;
        paint.setShader(null);
        paint.setColor(accent & 0x00FFFFFF | 0x33000000);
        c.drawCircle(cx, cy, H * 0.12f, paint);
        drawNote(c, cx, cy, H * 0.15f, 0xFFFFFFFF);

        setText(sp(24), Theme.TEXT_PRIMARY, true);
        String title = "登录飞牛音乐";
        c.drawText(title, cx - tp.measureText(title) / 2, cy + H * 0.21f, tp);

        setText(sp(13), Theme.TEXT_TERTIARY, false);
        String sub = "登录一次，就能在音箱上全屏播放 NAS 里的音乐";
        c.drawText(sub, cx - tp.measureText(sub) / 2, cy + H * 0.21f + sp(32), tp);

        float bw = sp(160), bh = sp(48);
        rLogin.set(cx - bw / 2, cy + H * 0.21f + sp(56), cx + bw / 2, cy + H * 0.21f + sp(56) + bh);
        paint.setColor(accent);
        c.drawRoundRect(rLogin, bh / 2, bh / 2, paint);
        setText(sp(17), 0xFFFFFFFF, true);
        String btn = "立即登录";
        c.drawText(btn, cx - tp.measureText(btn) / 2, rLogin.centerY() + sp(6), tp);

        setText(sp(11), Theme.TEXT_MUTED, false);
        String srv = "音乐服务器：" + pm.baseUrl();
        c.drawText(srv, cx - tp.measureText(srv) / 2, rLogin.bottom + sp(34), tp);

        // 不登录飞牛音乐也可以直接打开曲库使用网易云 VIP 搜索
        float bw2 = sp(230), bh2 = sp(40);
        rLibrary.set(cx - bw2 / 2, rLogin.bottom + sp(54), cx + bw2 / 2, rLogin.bottom + sp(54) + bh2);
        paint.setShader(null);
        paint.setColor(Theme.SOFT_FILL);
        c.drawRoundRect(rLibrary, bh2 / 2, bh2 / 2, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setColor(Theme.CARD_STROKE);
        c.drawRoundRect(rLibrary, bh2 / 2, bh2 / 2, paint);
        paint.setStyle(Paint.Style.FILL);
        setText(sp(13), Theme.TEXT_PRIMARY, true);
        String btn2 = "打开曲库 · 网易云 VIP";
        c.drawText(btn2, cx - tp.measureText(btn2) / 2, rLibrary.centerY() + sp(5), tp);

        if (pm.status != null && !pm.status.isEmpty()) {
            setText(sp(11.5f), 0xFFB91C1C, false);
            String st = fit(pm.status, sp(11.5f), false, W * 0.8f);
            c.drawText(st, cx - tp.measureText(st) / 2, rLibrary.bottom + sp(24), tp);
        }
    }

    private void drawCenterMessage(Canvas c, String title, String sub) {
        setText(sp(24), Theme.TEXT_PRIMARY, true);
        c.drawText(title, W / 2 - tp.measureText(title) / 2, H * 0.44f, tp);
        setText(sp(13), Theme.TEXT_TERTIARY, false);
        String s = fit(sub == null ? "" : sub, sp(13), false, W * 0.8f);
        c.drawText(s, W / 2 - tp.measureText(s) / 2, H * 0.44f + sp(36), tp);
        if (!pm.loadingLibrary) {
            float bw = sp(230), bh = sp(42);
            rLogin.set(W / 2 - bw / 2, H * 0.60f, W / 2 + bw / 2, H * 0.60f + bh);
            paint.setColor(accent);
            c.drawRoundRect(rLogin, bh / 2, bh / 2, paint);
            setText(sp(14), 0xFFFFFFFF, true);
            String btn = "打开曲库 · 网易云 VIP";
            c.drawText(btn, W / 2 - tp.measureText(btn) / 2, rLogin.centerY() + sp(5), tp);
        }
    }

    private static String fmtTime(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void updateDrag(float x) {
        float rx = rProgress.left + sp(10);
        float rright = rProgress.right - sp(10);
        if (rright <= rx) return;
        dragProgress = Math.max(0f, Math.min(1f, (x - rx) / (rright - rx)));
    }

    private void showPlaylistDialog() {
        final List<MusicPlayerManager.Track> q = pm.queue;
        if (q == null || q.isEmpty()) return;
        final Dialog d = new Dialog(getContext());
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.BG_SOLID);
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        box.setBackground(bg);
        box.setPadding(dp(18), dp(14), dp(18), dp(14));

        TextView title = new TextView(getContext());
        title.setText("播放列表 · 共 " + q.size() + " 首");
        title.setTextColor(Theme.TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(title);

        ScrollView sv = new ScrollView(getContext());
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(10), 0, dp(4));
        int cur = pm.index;
        int max = Math.min(q.size(), 300);
        for (int i = 0; i < max; i++) {
            final int idx = i;
            final MusicPlayerManager.Track t = q.get(i);
            boolean playing = (i == cur);
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            GradientDrawable rbg = new GradientDrawable();
            rbg.setColor(playing ? Theme.PLAYING_ROW : Theme.ROW_FILL);
            rbg.setCornerRadius(dp(14));
            if (playing) rbg.setStroke(dp(1), Theme.ACCENT);
            row.setBackground(rbg);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(6);
            TextView num = new TextView(getContext());
            num.setText(playing ? "♪" : String.valueOf(i + 1));
            num.setTextColor(playing ? Theme.ACCENT_DARK : Theme.TEXT_MUTED);
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            num.setGravity(Gravity.CENTER);
            row.addView(num, new LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView nm = new TextView(getContext());
            nm.setText(t.title == null ? "未知歌曲" : t.title);
            nm.setTextColor(playing ? Theme.ACCENT_DARK : Theme.TEXT_PRIMARY);
            nm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            nm.setTypeface(Typeface.DEFAULT_BOLD);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(nm);
            TextView sub = new TextView(getContext());
            String ar = t.artist == null || t.artist.isEmpty() ? "未知歌手" : t.artist;
            if (t.album != null && !t.album.isEmpty()) ar += " · " + t.album;
            sub.setText(ar);
            sub.setTextColor(Theme.TEXT_TERTIARY);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(sub);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.setClickable(true);
            row.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    pm.playQueue(q, idx);
                    d.dismiss();
                    invalidate();
                }
            });
            list.addView(row, rlp);
        }
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(430)));

        TextView close = new TextView(getContext());
        close.setText("关闭");
        close.setTextColor(Theme.TEXT_PRIMARY);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setGravity(Gravity.CENTER);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Theme.SOFT_FILL);
        cbg.setCornerRadius(dp(19));
        close.setBackground(cbg);
        close.setClickable(true);
        close.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { d.dismiss(); }});
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        clp.topMargin = dp(10);
        box.addView(close, clp);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(dp(660), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!pm.loggedIn && pm.currentTrack() == null) {
                    if (rLogin.contains(x, y) && listener != null) listener.onLoginRequested();
                    else if (rLibrary.contains(x, y) && listener != null) listener.onOpenLibrary();
                    return true;
                }
                if (pm.currentTrack() == null) {
                    // 未有正在播放的歌曲时，画面中央的胶囊按钮统一打开曲库（不论曲库是否为空）
                    if ((rLogin.contains(x, y) || rLibrary.contains(x, y)) && listener != null) {
                        listener.onOpenLibrary();
                    }
                    return true;
                }
                if (rLyricMinus.contains(x, y) || rLyricPlus.contains(x, y)) {
                    float delta = rLyricPlus.contains(x, y) ? 0.1f : -0.1f;
                    lyricScale = Math.round((lyricScale + delta) * 10f) / 10f;
                    if (lyricScale < 0.7f) lyricScale = 0.7f;
                    if (lyricScale > 1.4f) lyricScale = 1.4f;
                    pm.prefs().edit().putFloat("lyric_scale", lyricScale).apply();
                    invalidate();
                    return true;
                }
                if (rProgress.contains(x, y)) {
                    dragging = true;
                    updateDrag(x);
                    invalidate();
                    return true;
                }
                if (rPlay.contains(x, y)) {
                    pm.toggle();
                } else if (rPrev.contains(x, y)) {
                    pm.prev();
                } else if (rNext.contains(x, y)) {
                    pm.next(false);
                } else if (rMode.contains(x, y)) {
                    pm.cycleMode();
                } else if (rLibrary.contains(x, y)) {
                    if (listener != null) listener.onOpenLibrary();
                } else if (rPlaylist.contains(x, y)) {
                    showPlaylistDialog();
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    updateDrag(x);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    pm.seekTo((int) (dragProgress * pm.durationMs));
                    invalidate();
                }
                return true;
        }
        return super.onTouchEvent(e);
    }
}
