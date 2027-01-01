package com.jingping.clean;

import android.content.Context;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 极简日志本：把运行事件和崩溃堆栈落到 files/log.txt。
 * 超过 256KB 自动截断，只保留最近 64KB 尾巴。
 * 纯本地，不联网、不上传；出问题时可从「问题反馈 · 错误日志」导出成 txt 文件。
 */
public final class LogBook {

    private static final String FILE = "log.txt";
    private static final long MAX = 256 * 1024;

    private static final SimpleDateFormat TS =
            new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA);

    private LogBook() {}

    public static synchronized void add(Context c, String tag, String msg) {
        if (c == null) return;
        try {
            File f = new File(c.getFilesDir(), FILE);
            if (f.length() > MAX) {
                byte[] keep = new byte[64 * 1024];
                FileInputStream in = new FileInputStream(f);
                long skip = f.length() - keep.length;
                in.skip(skip);
                int n = in.read(keep);
                in.close();
                FileOutputStream out = new FileOutputStream(f, false);
                out.write(keep, 0, Math.max(0, n));
                out.close();
            }
            String line = TS.format(new Date()) + " [" + tag + "] " + String.valueOf(msg) + "\n";
            FileOutputStream out = new FileOutputStream(f, true);
            out.write(line.getBytes("UTF-8"));
            out.close();
        } catch (Throwable ignored) {}
    }

    public static synchronized void crash(Context c, Throwable t) {
        if (t == null) return;
        StringBuilder sb = new StringBuilder("!!! CRASH : ");
        sb.append(t.getClass().getName()).append(": ").append(String.valueOf(t.getMessage())).append("\n");
        for (StackTraceElement e : t.getStackTrace()) {
            sb.append("    at ").append(e.toString()).append("\n");
        }
        Throwable cause = t.getCause();
        int depth = 0;
        while (cause != null && depth < 3) {
            sb.append("  caused by ").append(cause.getClass().getName())
                    .append(": ").append(String.valueOf(cause.getMessage())).append("\n");
            for (StackTraceElement e : cause.getStackTrace()) {
                sb.append("    at ").append(e.toString()).append("\n");
            }
            cause = cause.getCause();
            depth++;
        }
        add(c, "crash", sb.toString());
    }

    public static String read(Context c) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            if (!f.exists()) return "还没有记录。";
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line).append("\n");
            }
            r.close();
            return sb.length() == 0 ? "还没有记录。" : sb.toString();
        } catch (Throwable t) {
            return "读取失败：" + t;
        }
    }

    public static void clear(Context c) {
        try {
            new File(c.getFilesDir(), FILE).delete();
        } catch (Throwable ignored) {}
    }

    /** 设备与运行环境，导出日志时一起带上，方便定位问题 */
    public static String env(Context c) {
        String ver = "?";
        int code = 0;
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            ver = pi.versionName;
            code = pi.versionCode;
        } catch (Throwable ignored) {}

        int rules = -1;
        try {
            DomainMatcher dm = DomainMatcher.peek();
            if (dm != null) rules = dm.size();
        } catch (Throwable ignored) {}

        String dnsMode = "未知";
        try {
            String m = Settings.Global.getString(c.getContentResolver(), "private_dns_mode");
            if ("hostname".equals(m)) dnsMode = "hostname（开启，会绕过拦截）";
            else if ("opportunistic".equals(m)) dnsMode = "opportunistic（自动）";
            else if ("off".equals(m)) dnsMode = "off（关闭）";
            else if (m != null) dnsMode = m;
        } catch (Throwable ignored) {}

        StringBuilder sb = new StringBuilder();
        sb.append("机型：").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL).append("\n");
        sb.append("品牌：").append(android.os.Build.BRAND).append("\n");
        sb.append("系统：Android ").append(android.os.Build.VERSION.RELEASE)
                .append("（API ").append(android.os.Build.VERSION.SDK_INT).append("）\n");
        sb.append("ROM：").append(android.os.Build.DISPLAY).append("\n");
        sb.append("应用：v").append(ver).append("（versionCode ").append(code).append("）\n");
        sb.append("规则库：").append(rules < 0 ? "未加载" : (rules + " 条")).append("\n");
        sb.append("拦截服务：").append(AdBlockService.isRunning() ? "运行中" : "未运行")
                .append(" · 已授权=").append(Prefs.isOn(c) ? "是" : "否")
                .append(" · 开机自启=").append(Prefs.autoStart(c) ? "开" : "关").append("\n");
        sb.append("私人DNS：").append(dnsMode)
                .append(" · 上游序号=").append(Prefs.upstream(c)).append("\n");
        sb.append("累计统计：今日拦截=").append(Prefs.todayBlocked(c))
                .append(" · 累计拦截=").append(Prefs.totalBlocked(c))
                .append(" · 总DNS请求=").append(Prefs.totalQueries(c)).append("\n");
        sb.append("本次会话：收包=").append(AdBlockService.recvCount())
                .append(" · 拦截=").append(AdBlockService.sessionBlockedCount())
                .append(" · 最近请求=").append(AdBlockService.lastQueryName()).append("\n");
        return sb.toString();
    }
}