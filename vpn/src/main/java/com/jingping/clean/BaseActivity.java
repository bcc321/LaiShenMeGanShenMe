package com.jingping.clean;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;

/** 统一处理主题选择与状态栏配色 */
public abstract class BaseActivity extends Activity {

    protected Palette palette;

    @Override protected void onCreate(Bundle savedInstanceState) {
        setTheme(Prefs.dark(this) ? R.style.AppTheme : R.style.AppTheme_Light);
        super.onCreate(savedInstanceState);
        palette = Palette.of(this);
        applySystemBars();
    }

    protected void applySystemBars() {
        try {
            Window w = getWindow();
            w.setStatusBarColor(palette.bg);
            w.setNavigationBarColor(palette.bg);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                View d = w.getDecorView();
                int flags = d.getSystemUiVisibility();
                if (Prefs.dark(this)) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                } else {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                d.setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) {}
    }

    /** 切换深浅色，调用方自行 recreate() */
    protected void toggleTheme() {
        Prefs.setDark(this, !Prefs.dark(this));
    }
}