package com.jingping.a11y;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * 守护服务：自己不做任何事，只是把进程挂在前台。
 * 无障碍服务被系统绑定时进程本来就不容易死，但国产 ROM 照样会清，
 * 挂一个前台通知能显著提高存活率，划掉后台后也更容易被拉回来。
 */
public class GuardService extends Service {

    private static final int NOTI_ID = 3001;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long shownCount = -1;
    private static final String CHANNEL = "jp_a11y_guard";

    public static void start(Context c) {
        try {
            Intent i = new Intent(c, GuardService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable ignored) {}
    }

    /** 关掉拦截时用：撤掉通知、撤掉心跳，彻底不再后台运行 */
    public static void stop(Context c) {
        LogBook.add(c, "guard", "stop");
        try { Watchdog.cancel(c); } catch (Throwable ignored) {}
        try { c.stopService(new Intent(c, GuardService.class)); } catch (Throwable ignored) {}
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        LogBook.add(this, "guard", "start");
        startForegroundSafe();
        Watchdog.schedule(this);
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 2000);
        return START_STICKY;
    }

    /** 每 3 秒对一次拦截数，变了才更新通知，避免频繁 IPC */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!Prefs.wantOn(GuardService.this) || !Prefs.autoStart(GuardService.this)) {
                stopSelf();
                return;
            }
            long n = Prefs.totalBlocked(GuardService.this);
            if (n != shownCount) {
                shownCount = n;
                refresh(n);
            }
            handler.postDelayed(this, 3000);
        }
    };

    private void refresh(long n) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTI_ID, build(n));
        } catch (Throwable ignored) {}
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    private void startForegroundSafe() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL, "运行状态", NotificationManager.IMPORTANCE_MIN);
                ch.setShowBadge(false);
                ch.setSound(null, null);
                nm.createNotificationChannel(ch);
            }

            startForeground(NOTI_ID, build(Prefs.totalBlocked(this)));
        } catch (Throwable ignored) {}
    }

    private Notification build(long n) {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int pf = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, pf);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setContentTitle("小冰在努力给你打工中")
                .setContentText("已拦截 " + n + " 条广告")
                .setSmallIcon(R.drawable.ic_notify)
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(Notification.PRIORITY_MIN);
        return b.build();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (Prefs.wantOn(this) && Prefs.autoStart(this)) {
            Watchdog.quickRestart(this, 1500, 401);
            Watchdog.quickRestart(this, 20000, 402);
        }
    }
}