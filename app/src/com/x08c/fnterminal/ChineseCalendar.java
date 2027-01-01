package com.x08c.fnterminal;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * 中国农历节气与国内节假日：
 *  - 二十四节气：1900–2100 通用公式（返回当天对应的节气名）
 *  - 国内节假日：2025–2027 国务院放假安排（含调休上班标记）；其他年份回退到固定公历节日与清明
 */
public class ChineseCalendar {
    private static final String[] TERMS = {
            "小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨",
            "立夏", "小满", "芒种", "夏至", "小暑", "大暑", "立秋", "处暑",
            "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"
    };
    private static final int[] TERM_MIN = {
            0, 21208, 42467, 63836, 85337, 107014, 128867, 150921,
            173149, 195551, 218072, 240693, 263343, 285989, 308563, 331033,
            353350, 375494, 397447, 419210, 440795, 462224, 483532, 504758
    };
    private static final String HOLIDAY_RAW = "2025-01-01|元旦|1;2025-01-26|春节|0;2025-01-28|春节|1;2025-01-29|春节|1;2025-01-30|春节|1;2025-01-31|春节|1;2025-02-01|春节|1;2025-02-02|春节|1;2025-02-03|春节|1;2025-02-04|春节|1;2025-02-08|春节|0;2025-04-04|清明节|1;2025-04-05|清明节|1;2025-04-06|清明节|1;2025-04-27|劳动节|0;2025-05-01|劳动节|1;2025-05-02|劳动节|1;2025-05-03|劳动节|1;2025-05-04|劳动节|1;2025-05-05|劳动节|1;2025-05-31|端午节|1;2025-06-01|端午节|1;2025-06-02|端午节|1;2025-09-28|国庆节、中秋节|0;2025-10-01|国庆节、中秋节|1;2025-10-02|国庆节、中秋节|1;2025-10-03|国庆节、中秋节|1;2025-10-04|国庆节、中秋节|1;2025-10-05|国庆节、中秋节|1;2025-10-06|国庆节、中秋节|1;2025-10-07|国庆节、中秋节|1;2025-10-08|国庆节、中秋节|1;2025-10-11|国庆节、中秋节|0;2026-01-01|元旦|1;2026-01-02|元旦|1;2026-01-03|元旦|1;2026-01-04|元旦|0;2026-02-14|春节|0;2026-02-15|春节|1;2026-02-16|春节|1;2026-02-17|春节|1;2026-02-18|春节|1;2026-02-19|春节|1;2026-02-20|春节|1;2026-02-21|春节|1;2026-02-22|春节|1;2026-02-23|春节|1;2026-02-28|春节|0;2026-04-04|清明节|1;2026-04-05|清明节|1;2026-04-06|清明节|1;2026-05-01|劳动节|1;2026-05-02|劳动节|1;2026-05-03|劳动节|1;2026-05-04|劳动节|1;2026-05-05|劳动节|1;2026-05-09|劳动节|0;2026-06-19|端午节|1;2026-06-20|端午节|1;2026-06-21|端午节|1;2026-09-20|国庆节|0;2026-09-25|中秋节|1;2026-09-26|中秋节|1;2026-09-27|中秋节|1;2026-10-01|国庆节|1;2026-10-02|国庆节|1;2026-10-03|国庆节|1;2026-10-04|国庆节|1;2026-10-05|国庆节|1;2026-10-06|国庆节|1;2026-10-07|国庆节|1;2026-10-10|国庆节|0;2027-01-01|元旦|1;2027-01-02|元旦|1;2027-01-03|元旦|1;2027-01-31|春节|0;2027-02-05|春节|1;2027-02-06|春节|1;2027-02-07|春节|1;2027-02-08|春节|1;2027-02-09|春节|1;2027-02-10|春节|1;2027-02-11|春节|1;2027-02-12|春节|1;2027-02-13|春节|1;2027-02-14|春节|0;2027-04-03|清明节|1;2027-04-04|清明节|1;2027-04-05|清明节|1;2027-05-01|劳动节|1;2027-05-02|劳动节|1;2027-05-03|劳动节|1;2027-05-04|劳动节|1;2027-05-05|劳动节|1;2027-05-08|劳动节|0;2027-06-09|端午节|1;2027-09-15|中秋节|1;2027-09-26|国庆节|0;2027-10-01|国庆节|1;2027-10-02|国庆节|1;2027-10-03|国庆节|1;2027-10-04|国庆节|1;2027-10-05|国庆节|1;2027-10-06|国庆节|1;2027-10-07|国庆节|1;2027-10-09|国庆节|0";
    private static final Map<String, String> HOLIDAYS = new HashMap<String, String>();

    static {
        String[] arr = HOLIDAY_RAW.split(";");
        for (String s : arr) {
            String[] p = s.split("\\|");
            if (p.length == 3) HOLIDAYS.put(p[0], p[1] + "|" + p[2]);
        }
    }

    public static String solarTerm(Calendar cal) {
        int y = cal.get(Calendar.YEAR);
        int m = cal.get(Calendar.MONTH) + 1;
        int d = cal.get(Calendar.DAY_OF_MONTH);
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
        for (int n = (m - 1) * 2; n <= m * 2 - 1; n++) {
            long ms = (long) (31556925974.7 * (y - 1900) + TERM_MIN[n] * 60000.0) + Date.UTC(1900, 0, 6, 2, 5, 0);
            u.setTimeInMillis(ms);
            if (u.get(Calendar.MONTH) + 1 == m && u.get(Calendar.DAY_OF_MONTH) == d) return TERMS[n];
        }
        return "";
    }

    public static String holidayName(Calendar cal) {
        String key = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
        String v = HOLIDAYS.get(key);
        if (v != null) {
            String[] p = v.split("\\|");
            if (p.length == 2) return p[0] + ("1".equals(p[1]) ? "假期" : "调休上班");
        }
        int m = cal.get(Calendar.MONTH) + 1;
        int d = cal.get(Calendar.DAY_OF_MONTH);
        if (m == 1 && d == 1) return "元旦";
        if (m == 5 && d == 1) return "劳动节";
        if (m == 10 && d == 1) return "国庆节";
        String term = solarTerm(cal);
        if ("清明".equals(term)) return "清明节";
        return "";
    }

    /** 日期副标题：节气 + 国内节假日，去重后用 " · " 连接 */
    public static String suffix(Calendar cal) {
        String hol = holidayName(cal);
        String term = solarTerm(cal);
        StringBuilder sb = new StringBuilder();
        if (!hol.isEmpty()) sb.append(hol);
        if (!term.isEmpty() && !hol.contains(term)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(term);
        }
        return sb.toString();
    }
}
