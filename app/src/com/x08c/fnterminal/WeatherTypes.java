package com.x08c.fnterminal;

/**
 * 天气类型映射：参考中国气象局《地面气象观测规范》常用天气现象
 * （晴、多云、阴、阵雨、雷阵雨、雷阵雨伴有冰雹、雨夹雪/冻雨、小雨、中雨、
 * 大雨、暴雨、阵雪、小雪、中雪、大雪、雾、轻雾、霾、雾凇等）
 * 及能见度/相对湿度判据，将 Open-Meteo 的 WMO 4677 天气码归一为官方中文类型。
 */
public class WeatherTypes {
    public static final int KIND_CLEAR = 0;        // 晴
    public static final int KIND_PARTLY = 1;       // 晴间多云 / 多云
    public static final int KIND_CLOUDY = 2;       // 多云（云量较多）
    public static final int KIND_OVERCAST = 3;     // 阴
    public static final int KIND_RAIN_LIGHT = 4;   // 小雨
    public static final int KIND_RAIN_MOD = 5;     // 中雨
    public static final int KIND_RAIN_HEAVY = 6;   // 大雨 / 暴雨
    public static final int KIND_SHOWER = 7;       // 阵雨
    public static final int KIND_THUNDER = 8;      // 雷阵雨（伴有冰雹）
    public static final int KIND_SLEET = 9;        // 冻雨 / 雨夹雪
    public static final int KIND_SNOW_LIGHT = 10;  // 小雪 / 米雪
    public static final int KIND_SNOW_MOD = 11;    // 中雪
    public static final int KIND_SNOW_HEAVY = 12;  // 大雪 / 暴雪
    public static final int KIND_SNOW_SHOWER = 13; // 阵雪
    public static final int KIND_FOG = 14;         // 雾 / 轻雾
    public static final int KIND_HAZE = 15;        // 霾
    public static final int KIND_RIME = 16;        // 雾凇

    public static class Info {
        public final String label;
        public final int kind;
        public Info(String label, int kind) { this.label = label; this.kind = kind; }
    }

    public static Info classify(int code, boolean isDay, double rh, double visibilityMeters) {
        switch (code) {
            case 0: return new Info("晴", KIND_CLEAR);
            case 1: return new Info("晴间多云", KIND_PARTLY);
            case 2: return new Info("多云", KIND_CLOUDY);
            case 3: return new Info("阴", KIND_OVERCAST);
            case 45: return fogOrHaze("雾", rh, visibilityMeters);
            case 48: return new Info("雾凇", KIND_RIME);
            case 51: case 53: case 55: return new Info("小雨", KIND_RAIN_LIGHT);
            case 56: case 57: case 66: case 67: return new Info("冻雨", KIND_SLEET);
            case 61: return new Info("小雨", KIND_RAIN_LIGHT);
            case 63: return new Info("中雨", KIND_RAIN_MOD);
            case 65: return new Info("大雨", KIND_RAIN_HEAVY);
            case 71: case 77: return new Info("小雪", KIND_SNOW_LIGHT);
            case 73: return new Info("中雪", KIND_SNOW_MOD);
            case 75: return new Info("大雪", KIND_SNOW_HEAVY);
            case 80: case 81: return new Info("阵雨", KIND_SHOWER);
            case 82: return new Info("暴雨", KIND_RAIN_HEAVY);
            case 85: case 86: return new Info("阵雪", KIND_SNOW_SHOWER);
            case 95: return new Info("雷阵雨", KIND_THUNDER);
            case 96: case 99: return new Info("雷阵雨伴有冰雹", KIND_THUNDER);
            default: return new Info("多云", KIND_CLOUDY);
        }
    }

    private static Info fogOrHaze(String fogLabel, double rh, double vis) {
        if (!Double.isNaN(vis) && vis > 0 && vis < 10000) {
            if (rh > 0 && rh < 80) return new Info("霾", KIND_HAZE);
            if (vis >= 1000) return new Info("轻雾", KIND_FOG);
        }
        return new Info(fogLabel, KIND_FOG);
    }

    /** 用于没有降水/雾的天气码：按能见度与相对湿度补充轻雾、霾判据。 */
    public static Info refineDry(Info base, double rh, double vis) {
        if (base == null) return new Info("多云", KIND_CLOUDY);
        if (base.kind == KIND_CLEAR || base.kind == KIND_PARTLY || base.kind == KIND_CLOUDY || base.kind == KIND_OVERCAST) {
            if (!Double.isNaN(vis) && vis > 0 && vis < 1000) return new Info("雾", KIND_FOG);
            if (!Double.isNaN(vis) && vis > 0 && vis < 10000) {
                if (rh > 0 && rh < 80) return new Info("霾", KIND_HAZE);
                return new Info("轻雾", KIND_FOG);
            }
        }
        return base;
    }
}
