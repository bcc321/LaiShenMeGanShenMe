package com.jingping.clean;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 心跳守护。
 * 系统把进程清掉后，靠一个独立于 App 的闹钟把服务重新拉起来。
 * 每 10 分钟检查一次；息屏/锁屏时也能触发，不依赖 App 存活。
 */
public final class Watchdog {

    static final String ACTION = "com.jingping.clean.WATCHDOG";
    private static final long INTERVAL = 3 * 60 * 1000L;    // 3 分钟

    private Watchdog() {}

    private static PendingIntent pi(Context c) {
        Intent i = new Intent(c, KeepAliveReceiver.class).setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 100, i, flags);
    }

    static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long when = System.currentTimeMillis() + INTERVAL;
            PendingIntent p = pi(c);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // Doze 下也允许唤醒，不需要精确闹钟权限
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, when, p);
            }
        } catch (Throwable ignored) {}
    }

    static void cancel(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pi(c));
        } catch (Throwable ignored) {}
    }

    /** 立刻检查一次并安排下一轮 */
    static void tick(Context c) {
        schedule(c);
        if (!Prefs.wantOn(c)) return;
        if (AdBlockService.isRunning()) return;
        LogBook.add(c, "alive", "心跳发现服务未运行，尝试拉起");
        startService(c);
    }

    /** 划掉后台后系统随时会清进程，用一个几秒后的闹钟把自己拉回来 */
    static void quickRestart(Context c, long delayMs, int code) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, KeepAliveReceiver.class).setAction(ACTION);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent p = PendingIntent.getBroadcast(c, code, i, flags);
            long when = System.currentTimeMillis() + delayMs;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, when, p);
                }
            } catch (Throwable t) {
                am.set(AlarmManager.RTC_WAKEUP, when, p);
            }
        } catch (Throwable ignored) {}
    }

    static void startService(Context c) {
        try {
            if (android.net.VpnService.prepare(c) != null) return;  // 没授权，等用户手动开
        } catch (Throwable ignored) {
            return;
        }
        Intent i = new Intent(c, AdBlockService.class).setAction(AdBlockService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            LogBook.add(c, "alive", "心跳拉起服务失败(1): " + t);
            try { c.startService(i); } catch (Throwable t2) {
                LogBook.add(c, "alive", "心跳拉起服务失败(2): " + t2);
            }
        }
    }
}