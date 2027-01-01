package com.jingping.a11y;

import android.content.Context;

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
 * 不联网、不上传，只在本机留一份，方便出问题时导出。
 */
public final class LogBook {

    private static final String FILE = "log.txt";
    private static final long MAX = 256 * 1024;   // 超过 256KB 自动截断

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
            String line = TS.format(new Date()) + " [" + tag + "] " + msg + "\n";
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

    /** 设备与版本信息，反馈时一起带上 */
    public static String env(Context c) {
        String ver = "?";
        try {
            ver = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable ignored) {}
        return "机型：" + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                + "\n系统：Android " + android.os.Build.VERSION.RELEASE
                + "（API " + android.os.Build.VERSION.SDK_INT + "）"
                + "\n应用：v" + ver
                + "\n无障碍：" + (AdA11yService.isConnected() ? "已连接" : "未连接");
    }
}