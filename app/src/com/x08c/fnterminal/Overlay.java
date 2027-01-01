package com.x08c.fnterminal;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * 离开飞牛终端（如打开安卓系统设置）时，在屏幕右侧显示一个“返回终端”悬浮按钮。
 * 系统设置界面没有任何返回键/导航栏，这个悬浮按钮保证随时可以回到飞牛终端首页。
 */
public class Overlay {

    private static View overlayView;
    private static WindowManager wm;

    private static int dp(Context ctx, int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static void show(final Context activityCtx) {
        if (overlayView != null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(activityCtx)) {
                return; // 没有悬浮窗权限时不崩溃，只是不显示
            }
            final Context app = activityCtx.getApplicationContext();
            wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return;

            TextView tv = new TextView(app);
            tv.setText("返回\n终端");
            tv.setTextColor(Theme.TEXT_PRIMARY);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setLineSpacing(dp(app, 2), 1f);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColors(new int[]{Theme.OVERLAY_FILL, Theme.OVERLAY_BG});
            bg.setOrientation(GradientDrawable.Orientation.TL_BR);
            bg.setStroke(dp(app, 1), 0xCCFFFFFF);
            tv.setBackground(bg);
            tv.setElevation(dp(app, 8));

            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    dp(app, 82), dp(app, 82), type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            lp.x = dp(app, 6);
            lp.y = dp(app, 30);

            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        Intent it = new Intent(app, MainActivity.class);
                        it.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        it.putExtra("from_overlay", true);
                        app.startActivity(it);
                    } catch (Exception ignored) {
                    }
                }
            });

            wm.addView(tv, lp);
            overlayView = tv;
        } catch (Exception e) {
            overlayView = null;
        }
    }

    public static void hide() {
        if (overlayView != null) {
            try {
                if (wm != null) wm.removeView(overlayView);
            } catch (Exception ignored) {
            }
            overlayView = null;
        }
    }
}
