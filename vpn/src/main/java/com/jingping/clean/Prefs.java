package com.jingping.clean;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** 轻量配置中心 */
public final class Prefs {

    private static final String NAME = "jingping";
    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static boolean isOn(Context c)      { return sp(c).getBoolean("on", false); }
    public static void setOn(Context c, boolean v) { sp(c).edit().putBoolean("on", v).apply(); }

    public static boolean wantOn(Context c)      { return sp(c).getBoolean("want", false); }
    public static void setWantOn(Context c, boolean v) { sp(c).edit().putBoolean("want", v).apply(); }

    public static boolean autoStart(Context c) { return sp(c).getBoolean("auto", true); }
    public static void setAutoStart(Context c, boolean v) { sp(c).edit().putBoolean("auto", v).apply(); }

    public static int upstream(Context c)      { return sp(c).getInt("upstream", 0); }
    public static void setUpstream(Context c, int v) { sp(c).edit().putInt("upstream", v).apply(); }

    /** 主题：true=深色（默认），false=浅色 */
    public static boolean dark(Context c)      { return sp(c).getBoolean("dark", true); }
    public static void setDark(Context c, boolean v) { sp(c).edit().putBoolean("dark", v).apply(); }

    /** 累计统计 */
    public static long totalQueries(Context c) { return sp(c).getLong("tq", 0); }
    public static long totalBlocked(Context c) { return sp(c).getLong("tb", 0); }

    public static String todayKey() {
        java.util.Calendar cd = java.util.Calendar.getInstance();
        return String.format(java.util.Locale.US, "%04d%02d%02d",
                cd.get(java.util.Calendar.YEAR),
                cd.get(java.util.Calendar.MONTH) + 1,
                cd.get(java.util.Calendar.DAY_OF_MONTH));
    }

    public static long todayBlocked(Context c) {
        if (!todayKey().equals(sp(c).getString("day", ""))) return 0;
        return sp(c).getLong("tdb", 0);
    }

    public static void flushStats(Context c, long queries, long blocked, long todayAdd) {
        SharedPreferences p = sp(c);
        String key = todayKey();
        long today = key.equals(p.getString("day", "")) ? p.getLong("tdb", 0) : 0;
        p.edit()
                .putLong("tq", p.getLong("tq", 0) + queries)
                .putLong("tb", p.getLong("tb", 0) + blocked)
                .putString("day", key)
                .putLong("tdb", today + todayAdd)
                .apply();
    }

    /** 自定义黑名单 */
    public static List<String> userBlock(Context c) {
        return split(sp(c).getString("ub", ""));
    }
    public static void addUserBlock(Context c, String d) {
        List<String> l = userBlock(c);
        if (!l.contains(d)) { l.add(d); save(c, "ub", l); }
    }
    public static void removeUserBlock(Context c, String d) {
        List<String> l = userBlock(c); l.remove(d); save(c, "ub", l);
    }

    /** 白名单（放行） */
    public static List<String> userAllow(Context c) {
        return split(sp(c).getString("ua", ""));
    }
    public static void addUserAllow(Context c, String d) {
        List<String> l = userAllow(c);
        if (!l.contains(d)) { l.add(d); save(c, "ua", l); }
    }
    public static void removeUserAllow(Context c, String d) {
        List<String> l = userAllow(c); l.remove(d); save(c, "ua", l);
    }

    private static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.length() == 0) return out;
        for (String x : s.split("\n")) if (x.trim().length() > 0) out.add(x.trim());
        return out;
    }

    private static void save(Context c, String key, List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String x : l) sb.append(x).append('\n');
        sp(c).edit().putString(key, sb.toString()).apply();
    }
}