package com.jingping.clean;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 多个时机自检：开机、应用升级、解锁屏幕、以及心跳闹钟。
 * 只要用户没主动关，进程被系统清掉也会被重新拉起。
 */
public class KeepAliveReceiver extends BroadcastReceiver {

    @Override public void onReceive(Context ctx, Intent intent) {
        if (ctx == null || intent == null) return;
        String a = intent.getAction();
        if (a == null) return;

        boolean relevant = Intent.ACTION_BOOT_COMPLETED.equals(a)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || "android.intent.action.QUICKBOOT_POWERON".equals(a)
                || Intent.ACTION_USER_PRESENT.equals(a)
                || Watchdog.ACTION.equals(a);
        if (!relevant) return;

        if (Intent.ACTION_BOOT_COMPLETED.equals(a)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || "android.intent.action.QUICKBOOT_POWERON".equals(a)) {
            LogBook.add(ctx, "alive", "系统广播 " + a + "，服务运行=" + AdBlockService.isRunning());
        }

        Watchdog.schedule(ctx);          // 续上下一轮心跳
        Watchdog.tick(ctx);
    }
}