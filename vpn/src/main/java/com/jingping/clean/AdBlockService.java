package com.jingping.clean;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.BroadcastReceiver;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 核心拦截服务（前台常驻）。
 *
 * 原理：不开全局代理，只把「DNS 请求」这一条路引到本地。
 *  - 建立虚拟网卡，只挂一条 10.111.222.2/32 路由
 *  - 系统 DNS 指向 10.111.222.2，全机域名解析都会落到本进程
 *  - 命中广告库 → 回 0.0.0.0，广告连不上，正文照常加载
 *  - 未命中 → 转发给公共 DNS 原样返回
 *
 * 所有真实流量仍走设备原本的移动数据 / WiFi，不经过任何服务器。
 */
public class AdBlockService extends VpnService {

    public static final String ACTION_START = "com.jingping.clean.START";
    public static final String ACTION_STOP = "com.jingping.clean.STOP";

    private static final String TUN_ADDR = "10.111.222.1";
    private static final String DNS_ADDR = "10.111.222.2";
    private static final int NOTI_ID = 1001;
    private static final String CHANNEL = "jp_status_v2";

    // 常被 App 硬编码的上游 DNS，全部收进隧道
    private static final String[] PUBLIC_DNS = {
            "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "9.9.9.9",
            "114.114.114.114", "114.114.115.115", "223.5.5.5", "223.6.6.6",
            "119.29.29.29", "182.254.116.116", "180.76.76.76",
            "208.67.222.222", "208.67.220.220"
    };

    private static volatile boolean sRunning = false;
    public static boolean isRunning() { return sRunning; }

    private ParcelFileDescriptor tun;
    private FileOutputStream out;
    private Thread worker;
    private ExecutorService pool;
    private final Object writeLock = new Object();
    private DomainMatcher matcher;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private long pendingQ = 0, pendingB = 0;
    private long sessionBlocked = 0;
    private long lastNotiBlocked = -1;
    private long lastHandleErrLog = 0;
    private int handleErrCount = 0;
    private long lastUpFailLog = 0;
    private int upFailCount = 0;

    // 熄屏后 Doze 会把 CPU 挂起，DNS 收不到也回不去，因此熄屏期间持一个局部唤醒锁
    private PowerManager.WakeLock wake;
    private boolean screenRxOn = false;
    private final BroadcastReceiver screenRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) holdCpu(true);
            else if (Intent.ACTION_SCREEN_ON.equals(a)) holdCpu(false);
        }
    };

    // 给界面做「到底有没有在拦截」的实时探针
    private static volatile long sLastAt = 0;
    private static volatile String sLastName = "";
    private static volatile boolean sLastBlocked = false;
    private static volatile long sBlockedTotal = 0;
    public static long lastQueryAt() { return sLastAt; }
    public static String lastQueryName() { return sLastName; }
    public static boolean lastBlocked() { return sLastBlocked; }
    private static volatile long sRecv = 0;
    public static long recvCount() { return sRecv; }
    public static long sessionBlockedCount() { return sBlockedTotal; }
    private int retries = 0;
    private int ticks = 0;

    private final String[][] UPSTREAMS = {
            {"223.5.5.5", "阿里 DNS"},
            {"119.29.29.29", "腾讯 DNS"},
            {"114.114.114.114", "114 DNS"},
            {"1.1.1.1", "Cloudflare"}
    };

    private final Runnable flushTick = new Runnable() {
        @Override public void run() {
            flushStats();
            ticks++;
            // 拦截数没变就不重建通知，减少一次跨进程 IPC
            if (sessionBlocked != lastNotiBlocked || ticks % 6 == 0) {
                lastNotiBlocked = sessionBlocked;
                updateNotification();
            }
            if (sRunning) handler.postDelayed(this, 2500);
        }
    };

    @Override public IBinder onBind(Intent intent) {
        return super.onBind(intent);
    }

    @Override public void onCreate() {
        super.onCreate();
        LogBook.add(this, "svc", "AdBlockService onCreate");
        pool = Executors.newFixedThreadPool(6);
        // 规则库在后台线程预热，主线程绝不阻塞
        new Thread(new Runnable() {
            @Override public void run() { DomainMatcher.get(AdBlockService.this); }
        }, "jp-preload").start();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String act = intent == null ? null : intent.getAction();
        LogBook.add(this, "svc", "onStartCommand action=" + act);
        if (ACTION_STOP.equals(act)) {
            Prefs.setWantOn(this, false);      // 用户主动关闭，守护不再拉起
            Watchdog.cancel(this);
            shutdown();
            return START_NOT_STICKY;
        }
        startForegroundSafe();
        if (!sRunning) startVpn();
        return START_STICKY;
    }

    // ---------------------------------------------------------------- 前台常驻通知

    private Notification buildNotification() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int pf = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, pf);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        long ago = (sLastAt == 0) ? -1 : (System.currentTimeMillis() - sLastAt) / 1000;
        String tail;
        if (ago < 0) tail = "等待第一条请求";
        else if (ago < 90) tail = ago + " 秒前还在接收请求";
        else if (ago < 3600) tail = (ago / 60) + " 分钟前还在接收请求";
        else tail = "很久没有请求了";

        b.setContentTitle("广告拦截运行中 · 已拦 " + sessionBlocked + " 次")
                .setContentText(tail)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(Notification.PRIORITY_MIN);
        return b.build();
    }

    private void startForegroundSafe() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL, "拦截状态", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                ch.setSound(null, null);
                nm.createNotificationChannel(ch);
            }
            startForeground(NOTI_ID, buildNotification());
        } catch (Throwable ignored) {
            // 个别 ROM 限制通知，服务仍可工作
        }
    }

    private void updateNotification() {
        if (!sRunning) return;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTI_ID, buildNotification());
        } catch (Throwable ignored) {}
    }

    // ---------------------------------------------------------------- 启动隧道

    private void startVpn() {
        if (sRunning) return;
        LogBook.add(this, "vpn", "startVpn 开始建立隧道");
        try {
            Builder b = new Builder();
            b.setSession("来什么干什么·本地广告过滤");
            b.addAddress(TUN_ADDR, 24);
            b.addDnsServer(DNS_ADDR);
            b.addRoute(DNS_ADDR, 32);
            // 很多 App 硬编码公共 DNS，绕开系统设置。把这些地址也接进来，
            // 它们的 53 端口请求同样落到本进程，等于多抓一大票解析。
            for (String dns : PUBLIC_DNS) {
                try { b.addRoute(dns, 32); } catch (Throwable ignored) {}
            }
            b.setMtu(1500);
            // 不排除自身：自检需要让本应用的解析也走本地黑洞
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try { b.setMetered(false); } catch (Throwable ignored) {}
            }

            Intent cfg = new Intent(this, MainActivity.class);
            int pf = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                    : PendingIntent.FLAG_UPDATE_CURRENT;
            b.setConfigureIntent(PendingIntent.getActivity(this, 0, cfg, pf));

            tun = b.establish();
            if (tun == null) {
                LogBook.add(this, "vpn", "establish() 返回 null，retry=" + retries);
                // 偶发建立失败，退避重试两次
                if (retries < 2) {
                    retries++;
                    handler.postDelayed(new Runnable() {
                        @Override public void run() { startVpn(); }
                    }, 1500);
                } else {
                    retries = 0;
                    Prefs.setOn(this, false);
                    shutdown();
                }
                return;
            }
            retries = 0;
            LogBook.add(this, "vpn", "隧道建立成功");

            sRunning = true;
            Prefs.setOn(this, true);
            Prefs.setWantOn(this, true);
            Watchdog.schedule(this);           // 安排下一轮心跳
            worker = new Thread(new Runnable() {
                @Override public void run() { loop(); }
            }, "jp-dns");
            worker.setDaemon(true);
            worker.start();
            handler.post(flushTick);
            watchScreen();
        } catch (Throwable t) {
            LogBook.add(this, "vpn", "startVpn 异常: " + t);
            sRunning = false;
            Prefs.setOn(this, false);
            if (retries < 2) {
                retries++;
                handler.postDelayed(new Runnable() {
                    @Override public void run() { startVpn(); }
                }, 1500);
            } else {
                retries = 0;
                shutdown();
            }
        }
    }

    // ---------------------------------------------------------------- 收包主循环

    private void loop() {
        byte[] buf = new byte[32768];
        try {
            FileInputStream in = new FileInputStream(tun.getFileDescriptor());
            out = new FileOutputStream(tun.getFileDescriptor());
            while (sRunning) {
                int n;
                try {
                    n = in.read(buf);
                } catch (Throwable e) {
                    break;
                }
                if (n <= 0) continue;
                try {
                    handle(buf, n);
                } catch (Throwable t) {
                    logHandleError(t);
                }
            }
        } catch (Throwable t) {
            LogBook.add(this, "dns", "读包循环异常退出: " + t);
        } finally {
            boolean unexpected = sRunning;
            sRunning = false;
            if (unexpected) LogBook.add(this, "dns", "拦截隧道被系统断开，准备重连");
            try { if (tun != null) tun.close(); } catch (Throwable ignored) {}
            tun = null;
            if (unexpected && Prefs.wantOn(this)) {
                // 隧道被系统掐断：不要傻等 10 分钟心跳，直接重连
                try { stopForeground(true); } catch (Throwable ignored) {}
                handler.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (!sRunning && Prefs.wantOn(AdBlockService.this)) startVpn();
                    }
                }, 1200);
            }
        }
    }

    private void handle(byte[] buf, int n) {
        if (n < 28) return;
        if ((buf[0] & 0xF0) != 0x40) return;          // 只处理 IPv4
        int ihl = (buf[0] & 0x0F) * 4;
        if (ihl < 20 || n < ihl + 8) return;
        if ((buf[9] & 0xFF) != 17) return;            // 只处理 UDP

        int srcPort = ((buf[ihl] & 0xFF) << 8) | (buf[ihl + 1] & 0xFF);
        int dstPort = ((buf[ihl + 2] & 0xFF) << 8) | (buf[ihl + 3] & 0xFF);
        if (dstPort != 53) return;

        int plen = n - ihl - 8;
        if (plen < 12) return;
        byte[] q = new byte[plen];
        System.arraycopy(buf, ihl + 8, q, 0, plen);

        byte[] srcIp = new byte[4];
        byte[] dstIp = new byte[4];
        System.arraycopy(buf, 12, srcIp, 0, 4);
        System.arraycopy(buf, 16, dstIp, 0, 4);

        String name = Dns.qname(q, plen);
        if (name == null) return;

        DomainMatcher m = matcher;
        if (m == null) {
            m = DomainMatcher.get(this);
            matcher = m;
        }
        sLastAt = System.currentTimeMillis();
        sLastName = name;
        sRecv++;
        boolean blocked = m.isBlocked(name);
        sLastBlocked = blocked;
        if (blocked) sBlockedTotal++;
        count(blocked);
        BlockLog.record(name, blocked);

        if (blocked) {
            byte[] resp = Dns.blockedResponse(q, plen);
            if (resp != null) send(resp, dstIp, srcIp, srcPort);
        } else {
            final byte[] fq = q;
            final byte[] fDst = dstIp, fSrc = srcIp;
            final int fSrcPort = srcPort;
            try {
                pool.execute(new Runnable() {
                    @Override public void run() {
                        byte[] resp = upstream(fq);
                        if (resp == null) {
                            resp = Dns.failResponse(fq, fq.length);
                            logUpstreamFail();
                        }
                        if (resp != null) send(resp, fDst, fSrc, fSrcPort);
                    }
                });
            } catch (Throwable ignored) {}
        }
    }

    private void send(byte[] payload, byte[] srcIp, byte[] dstIp, int dstPort) {
        if (!sRunning) return;
        byte[] pkt = new byte[28 + payload.length];
        int len = Dns.buildUdp(pkt, srcIp, 53, dstIp, dstPort, payload, payload.length);
        synchronized (writeLock) {
            try {
                if (out != null) out.write(pkt, 0, len);
            } catch (Throwable ignored) {}
        }
    }

    /** 向上游 DNS 转发，多路兜底 */
    private byte[] upstream(byte[] q) {
        int start = Prefs.upstream(this);
        for (int k = 0; k < UPSTREAMS.length; k++) {
            String ip = UPSTREAMS[(start + k) % UPSTREAMS.length][0];
            DatagramSocket ds = null;
            try {
                InetAddress addr = InetAddress.getByName(ip);
                ds = new DatagramSocket();
                protect(ds);
                ds.setSoTimeout(2200);
                ds.send(new DatagramPacket(q, q.length, addr, 53));
                byte[] rb = new byte[4096];
                DatagramPacket rp = new DatagramPacket(rb, rb.length);
                ds.receive(rp);
                byte[] res = new byte[rp.getLength()];
                System.arraycopy(rb, 0, res, 0, res.length);
                return res;
            } catch (Throwable ignored) {
            } finally {
                if (ds != null) try { ds.close(); } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 日志限流

    /** 处理单个请求时出错：30 秒内只记一条，避免刷屏把日志撑爆 */
    private void logHandleError(Throwable t) {
        long now = System.currentTimeMillis();
        handleErrCount++;
        if (now - lastHandleErrLog > 30000) {
            LogBook.add(this, "dns", "处理请求异常 ×" + handleErrCount + "：" + t);
            lastHandleErrLog = now;
            handleErrCount = 0;
        }
    }

    /** 上游 DNS 全部失败：30 秒内只记一条 */
    private synchronized void logUpstreamFail() {
        long now = System.currentTimeMillis();
        upFailCount++;
        if (now - lastUpFailLog > 30000) {
            LogBook.add(this, "dns", "上游 DNS 全部超时 ×" + upFailCount
                    + "（最近域名：" + sLastName + "）");
            lastUpFailLog = now;
            upFailCount = 0;
        }
    }

    // ---------------------------------------------------------------- 统计

    private void count(boolean blocked) {
        pendingQ++;
        if (blocked) {
            pendingB++;
            sessionBlocked++;
        }
        if (pendingQ >= 12) flushStats();
    }

    private void flushStats() {
        long q = pendingQ, b = pendingB;
        if (q == 0 && b == 0) return;
        pendingQ = 0;
        pendingB = 0;
        Prefs.flushStats(this, q, b, b);
    }

    // ---------------------------------------------------------------- 停止

    @Override public void onRevoke() {
        LogBook.add(this, "svc", "onRevoke（被其他 VPN 占用或用户撤销）");
        shutdown();
        super.onRevoke();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        LogBook.add(this, "svc", "onTaskRemoved wantOn=" + Prefs.wantOn(this));
        super.onTaskRemoved(rootIntent);
        // 划掉最近任务时系统马上就会清进程，先埋一个几秒后的自启闹钟
        if (Prefs.wantOn(this)) {
            Watchdog.quickRestart(this, 1500, 201);
            Watchdog.quickRestart(this, 25000, 202);
        }
    }

    @Override public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    private void watchScreen() {
        if (screenRxOn) return;
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenRx, f);
            screenRxOn = true;
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            holdCpu(pm != null && !pm.isInteractive());
        } catch (Throwable ignored) {}
    }

    private void holdCpu(boolean on) {
        try {
            if (on) {
                if (wake == null) {
                    PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                    if (pm == null) return;
                    wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jp:dns");
                    wake.setReferenceCounted(false);
                }
                if (!wake.isHeld()) wake.acquire();
            } else {
                if (wake != null && wake.isHeld()) wake.release();
            }
        } catch (Throwable ignored) {}
    }

    private void shutdown() {
        boolean wasRunning = sRunning;
        if (wasRunning) LogBook.add(this, "svc", "shutdown 停止拦截");
        sRunning = false;
        retries = 0;
        handler.removeCallbacks(flushTick);
        if (wasRunning) flushStats();
        try { if (pool != null) pool.shutdownNow(); } catch (Throwable ignored) {}
        try { if (tun != null) tun.close(); } catch (Throwable ignored) {}
        tun = null;
        out = null;
        holdCpu(false);
        try { if (screenRxOn) unregisterReceiver(screenRx); } catch (Throwable ignored) {}
        screenRxOn = false;
        try { stopForeground(true); } catch (Throwable ignored) {}
        try { Prefs.setOn(this, false); } catch (Throwable ignored) {}
        try { stopSelf(); } catch (Throwable ignored) {}
    }
}