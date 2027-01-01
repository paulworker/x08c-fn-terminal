package com.x08c.fnterminal;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 全局配色：原色（浅蓝渐变玻璃） / 深色（午夜蓝玻璃）。
 * 所有界面颜色都从这里取，Theme.toggle() 后由 MainActivity recreate() 生效。
 */
public class Theme {
    public static boolean dark = false;

    // 背景渐变
    public static int BG1, BG2, BG3, BG4, BG_SOLID;
    // 首页背景光晕
    public static int GLOW_TOP, GLOW_TOP_END, GLOW_SIDE, GLOW_SIDE_END, GLOW_BOTTOM, GLOW_BOTTOM_END;
    // 玻璃卡片 / 面板 / 行
    public static int CARD_FILL, CARD_STROKE, GLASS_STRONG, GLASS_TINT, PANEL_FILL, ROW_FILL, PLAYING_ROW, SOFT_FILL, CHIP_FILL, DOCK_STROKE, SOFT_STROKE;
    // 导航
    public static int NAV_ACTIVE_1, NAV_ACTIVE_2, NAV_STROKE;
    // 文字
    public static int TEXT_PRIMARY, TEXT_SECONDARY, TEXT_TERTIARY, TEXT_MUTED, TEXT_HINT, NAV_TEXT;
    // 强调色
    public static int ACCENT, ACCENT_DARK;
    // 其他
    public static int DIVIDER, COVER_FALLBACK;
    public static int[] PLACEHOLDERS;
    public static int OVERLAY_FILL, OVERLAY_BG;

    static { apply(); }

    public static void init(Context c) {
        SharedPreferences p = c.getSharedPreferences("fnterm", Context.MODE_PRIVATE);
        dark = p.getBoolean("theme_dark", false);
        apply();
    }

    public static void setDark(Context c, boolean d) {
        c.getSharedPreferences("fnterm", Context.MODE_PRIVATE).edit().putBoolean("theme_dark", d).apply();
        dark = d;
        apply();
    }

    public static void toggle(Context c) {
        setDark(c, !dark);
    }

    private static void apply() {
        if (!dark) {
            // 原色：浅蓝渐变 + 柔和白玻璃 + 墨蓝文字
            BG1 = 0xFFE9F2FF; BG2 = 0xFFF3F8FF; BG3 = 0xFFE7F0FE; BG4 = 0xFFDCE9FC; BG_SOLID = 0xFFF3F8FF;
            GLOW_TOP = 0xB8FFFFFF; GLOW_TOP_END = 0x00FFFFFF;
            GLOW_SIDE = 0x55C9DCFF; GLOW_SIDE_END = 0x00C9DCFF;
            GLOW_BOTTOM = 0x40789BD8; GLOW_BOTTOM_END = 0x00789BD8;
            CARD_FILL = 0x80FFFFFF; CARD_STROKE = 0xB3FFFFFF;
            GLASS_STRONG = 0x99FFFFFF; GLASS_TINT = 0x66EAF3FF;
            PANEL_FILL = 0x73FFFFFF; ROW_FILL = 0x73FFFFFF; PLAYING_ROW = 0x99FFFFFF;
            SOFT_FILL = 0x66FFFFFF; CHIP_FILL = 0x4DFFFFFF;
            DOCK_STROKE = 0x80FFFFFF; SOFT_STROKE = 0x99FFFFFF;
            NAV_ACTIVE_1 = 0xFFFFFFFF; NAV_ACTIVE_2 = 0xFFEEF4FF; NAV_STROKE = 0xCCFFFFFF;
            TEXT_PRIMARY = 0xFF18243C; TEXT_SECONDARY = 0xFF33425C; TEXT_TERTIARY = 0xFF64748B;
            TEXT_MUTED = 0xFF7E8EA8; TEXT_HINT = 0xFF94A3B8; NAV_TEXT = 0xFF445470;
            ACCENT = 0xFF4F6BF0; ACCENT_DARK = 0xFF3350D4;
            DIVIDER = 0x30809AC2; COVER_FALLBACK = 0xFF92A3BF;
            PLACEHOLDERS = new int[]{0xFFDCE7FA, 0xFFD7DBFB, 0xFFE6DCF7, 0xFFD6F0E8, 0xFFFBE3CF, 0xFFD9E2FA};
            OVERLAY_FILL = 0xF2FFFFFF; OVERLAY_BG = 0xE0E9F2FF;
        } else {
            // 深色：午夜蓝渐变 + 暗色玻璃 + 柔光文字
            BG1 = 0xFF0B1324; BG2 = 0xFF0F1A2E; BG3 = 0xFF0E1830; BG4 = 0xFF091120; BG_SOLID = 0xFF0F1A2E;
            GLOW_TOP = 0x2ABFD4FF; GLOW_TOP_END = 0x00BFD4FF;
            GLOW_SIDE = 0x336E8FFF; GLOW_SIDE_END = 0x006E8FFF;
            GLOW_BOTTOM = 0x33466FF0; GLOW_BOTTOM_END = 0x00466FF0;
            CARD_FILL = 0x1AFFFFFF; CARD_STROKE = 0x2EFFFFFF;
            GLASS_STRONG = 0x24FFFFFF; GLASS_TINT = 0x143B5C8F;
            PANEL_FILL = 0x1AFFFFFF; ROW_FILL = 0x1AFFFFFF; PLAYING_ROW = 0x263B5C8F;
            SOFT_FILL = 0x26FFFFFF; CHIP_FILL = 0x1FFFFFFF;
            DOCK_STROKE = 0x33FFFFFF; SOFT_STROKE = 0x33FFFFFF;
            NAV_ACTIVE_1 = 0xFF36496E; NAV_ACTIVE_2 = 0xFF2D4266; NAV_STROKE = 0x40FFFFFF;
            TEXT_PRIMARY = 0xFFEDF3FF; TEXT_SECONDARY = 0xFFC5D2E8; TEXT_TERTIARY = 0xFF93A5C2;
            TEXT_MUTED = 0xFF7C90B0; TEXT_HINT = 0xFF6E82A2; NAV_TEXT = 0xFFA9B9D4;
            ACCENT = 0xFF5F7CF7; ACCENT_DARK = 0xFF9DB2FF;
            DIVIDER = 0x26809AC2; COVER_FALLBACK = 0xFF3A4E72;
            PLACEHOLDERS = new int[]{0xFF263A5C, 0xFF2E3560, 0xFF3A2F5C, 0xFF244A4A, 0xFF4A3A2C, 0xFF2B365C};
            OVERLAY_FILL = 0xF21B2740; OVERLAY_BG = 0xE61B2740;
        }
    }
}
