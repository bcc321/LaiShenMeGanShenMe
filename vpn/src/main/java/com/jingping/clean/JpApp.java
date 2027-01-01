package com.jingping.clean;

import android.app.Application;

/** 进程入口：第一件事就是把崩溃钩子挂上，后面怎么炸都能留下记录 */
public class JpApp extends Application {

    @Override public void onCreate() {
        super.onCreate();
        LogBook.add(this, "start", "app start · " + android.os.Build.MANUFACTURER + " "
                + android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE
                + "（API " + android.os.Build.VERSION.SDK_INT + "）");

        final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread th, Throwable ex) {
                try {
                    LogBook.add(JpApp.this, "crash-thread", th == null ? "?" : th.getName());
                    LogBook.crash(JpApp.this, ex);
                } catch (Throwable ignored) {}
                if (def != null) def.uncaughtException(th, ex);
            }
        });
    }
}