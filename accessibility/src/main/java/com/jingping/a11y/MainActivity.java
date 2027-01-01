package com.jingping.a11y;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DecimalFormat;

public class MainActivity extends BaseActivity {

    private LinearLayout powerBtn;
    private TextView powerText, powerSub, tvToday, tvTotal, tvRate, tvInfo, tvDns, tvBattery, tvLive;
    private ImageView powerIcon;
    private Switch swAuto;
    private final DecimalFormat rateFmt = new DecimalFormat("0.0");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            refreshLive();
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        powerBtn = (LinearLayout) findViewById(R.id.powerBtn);
        powerIcon = (ImageView) findViewById(R.id.powerIcon);
        powerText = (TextView) findViewById(R.id.powerText);
        powerSub = (TextView) findViewById(R.id.powerSub);
        tvToday = (TextView) findViewById(R.id.tvToday);
        tvTotal = (TextView) findViewById(R.id.tvTotal);
        tvRate = (TextView) findViewById(R.id.tvRate);
        tvInfo = (TextView) findViewById(R.id.tvInfo);
        tvDns = (TextView) findViewById(R.id.tvDns);
        tvBattery = (TextView) findViewById(R.id.tvBattery);
        tvLive = (TextView) findViewById(R.id.tvLive);
        swAuto = (Switch) findViewById(R.id.swAuto);

        findViewById(R.id.powerArea).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onToggle(); }
        });

        findViewById(R.id.btnLog).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, LogActivity.class)); }
        });
        findViewById(R.id.btnRules).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, RulesActivity.class)); }
        });
        findViewById(R.id.btnTest).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selfTest(); }
        });

        findViewById(R.id.btnTheme).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Prefs.setDark(MainActivity.this, !Prefs.dark(MainActivity.this));
                Toast.makeText(MainActivity.this,
                        Prefs.dark(MainActivity.this) ? "已切换为深色" : "已切换为浅色",
                        Toast.LENGTH_SHORT).show();
                recreate();
            }
        });

        findViewById(R.id.rowDns).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openA11ySettings(); }
        });
        findViewById(R.id.rowCustom).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, RulesActivity.class)); }
        });
        findViewById(R.id.rowFeedback).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, FeedbackActivity.class));
            }
        });
        findViewById(R.id.rowBattery).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openBatterySetting(); }
        });
        findViewById(R.id.rowKeepAlive).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openKeepAlive(); }
        });

        swAuto.setChecked(Prefs.autoStart(this));
        swAuto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.setAutoStart(MainActivity.this, checked);
                if (checked) {
                    if (a11yEnabled()) {
                        Prefs.setWantOn(MainActivity.this, true);
                        GuardService.start(MainActivity.this);
                    }
                } else {
                    GuardService.stop(MainActivity.this);
                }
                lastSig = "";
            }
        });

        tvLive.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openA11ySettings(); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (a11yEnabled() && Prefs.autoStart(this)) {
            Prefs.setWantOn(this, true);
            GuardService.start(this);
        } else if (!a11yEnabled()) {
            GuardService.stop(this);
        } else if (Prefs.wantOn(this) && !askedReenable) {
            // 覆盖安装后系统会强制关掉无障碍，这里必须提醒，否则看着像"失效了"
            askedReenable = true;
            new AlertDialog.Builder(this)
                    .setTitle("无障碍被系统关掉了")
                    .setMessage("安卓在应用升级后会自动关闭无障碍服务，这是系统行为，不是软件坏了。\n\n"
                            + "点「去重新开启」，找到「来什么干什么 无障碍版」打开即可。")
                    .setPositiveButton("去重新开启", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) { openA11ySettings(); }
                    })
                    .setNegativeButton("稍后", null)
                    .show();
        }
        refresh();
        refreshLive();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    // ---------------------------------------------------------------- 开关

    /** 判断自己的无障碍服务是否被系统启用 */
    private boolean a11yEnabled() {
        if (AdA11yService.isConnected()) return true;
        try {
            String s = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (s == null) return false;
            String me = getPackageName() + "/" + AdA11yService.class.getName();
            String me2 = getPackageName() + "/.AdA11yService";
            return s.contains(me) || s.contains(me2);
        } catch (Throwable t) {
            return false;
        }
    }

    private void openA11ySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Toast.makeText(this, "在「无障碍 / 已下载的服务」里找到「来什么干什么」并打开",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "请到 设置 → 无障碍 里手动开启", Toast.LENGTH_LONG).show();
        }
    }

    private void onToggle() {
        if (a11yEnabled()) {
            new AlertDialog.Builder(this)
                    .setTitle("关闭广告点击")
                    .setMessage("无障碍服务只能由系统开关。点「去关闭」跳到设置页，把「来什么干什么」关掉即可。")
                    .setPositiveButton("去关闭", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) { openA11ySettings(); }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        openA11ySettings();
    }

    // ---------------------------------------------------------------- 刷新

    private boolean askedReenable = false;
    private String lastSig = "";
    private long batAt = 0;
    private boolean batCache = false;

    private boolean batteryCached() {
        long now = System.currentTimeMillis();
        if (now - batAt > 5000) {
            batCache = batteryIgnored();
            batAt = now;
        }
        return batCache;
    }

    private void refresh() {
        boolean on = a11yEnabled();
        boolean bat = batteryCached();
        long today = Prefs.todayBlocked(this);
        long total = Prefs.totalBlocked(this);
        long seen = Prefs.totalQueries(this);

        String sig = on + "|" + bat + "|" + today + "|" + total + "|" + seen;
        if (sig.equals(lastSig)) return;
        lastSig = sig;

        palette = Palette.of(this);

        powerBtn.setBackgroundResource(on ? R.drawable.bg_power_on : R.drawable.bg_power_off);
        powerIcon.setAlpha(on ? 1f : 0.5f);
        try { powerIcon.setColorFilter(palette.accent); } catch (Throwable ignored) {}
        powerText.setText(on ? R.string.power_on : R.string.power_off);
        powerText.setTextColor(on ? palette.accent : palette.muted);
        powerSub.setText(on ? "自动点掉跳过 · 点击关闭" : "点击去开启无障碍");
        powerSub.setTextColor(palette.subtle);

        tvToday.setText(fmt(today));
        tvTotal.setText(fmt(total));
        if (seen > 0) {
            tvRate.setText(rateFmt.format(total * 100.0 / seen) + "%");
        } else {
            tvRate.setText("—");
        }

        tvDns.setText(on ? "已开启" : "去开启");
        tvDns.setTextColor(on ? palette.accent : palette.muted);

        tvBattery.setText(bat ? "已加入" : "去设置");
        tvBattery.setTextColor(bat ? palette.accent : palette.muted);

        String state = on ? "运行中" : "待机";
        tvInfo.setText("关键词 " + (AdA11yService.ruleCount() + Prefs.userBlock(this).size())
                + " 条 · " + state + " · 只点屏幕，不碰网络");
    }


    private String lastLive = "";

    private void refreshLive() {
        String t;
        if (!a11yEnabled()) {
            t = "无障碍未开启 · 点这里去开启";
        } else {
            long at = AdA11yService.lastAt();
            if (at == 0) {
                t = "已就绪 · 还没遇到广告弹窗";
            } else {
                long sec = (System.currentTimeMillis() - at) / 1000;
                if (sec < 0) sec = 0;
                String ago = sec < 60 ? (sec + " 秒前") : ((sec / 60) + " 分钟前");
                t = "最近点掉：" + AdA11yService.lastApp() + "（" + AdA11yService.lastHit() + "）· " + ago;
            }
        }
        if (!t.equals(lastLive)) {
            lastLive = t;
            if (tvLive != null) tvLive.setText(t);
        }
    }

    private void selfTest() {
        boolean on = a11yEnabled();
        long at = AdA11yService.lastAt();
        String last = (at == 0) ? "还没有" :
                (AdA11yService.lastApp() + " / " + AdA11yService.lastHit() + " / "
                        + ((System.currentTimeMillis() - at) / 1000) + " 秒前");
        String msg = "① 无障碍服务：" + (on ? "已连接" : "未连接")
                + "\n② 处理引擎：" + (AdA11yService.isConnected() ? "在跑" : "没在跑（可能被系统挂了）")
                + "\n③ 内置关键词：" + AdA11yService.ruleCount() + " 条，自定义：" + Prefs.userBlock(this).size() + " 条"
                + "\n④ 白名单应用：" + Prefs.userAllow(this).size() + " 个"
                + "\n⑤ 今日点掉：" + Prefs.todayBlocked(this) + " 次，累计：" + Prefs.totalBlocked(this)
                + "\n⑥ 最近一次命中：" + last
                + "\n\n如果是「已连接」但从来不命中，多半是那个 App 的广告没有可点的关闭按钮"
                + "（纯信息流广告就是这种），无障碍也点不了。";
        new AlertDialog.Builder(this)
                .setTitle("自检")
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    private String fmt(long v) {
        if (v < 1000) return String.valueOf(v);
        return new DecimalFormat("#,###").format(v);
    }

    // ---------------------------------------------------------------- 电池白名单

    private boolean batteryIgnored() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private void openBatterySetting() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            Toast.makeText(this, "当前系统无需该设置", Toast.LENGTH_SHORT).show();
            return;
        }
        if (batteryIgnored()) {
            Toast.makeText(this, "已在白名单中，无需重复设置", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable e1) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable e2) {
                Toast.makeText(this, "请在 系统设置 → 电池 → 后台管理 中允许本应用", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openKeepAlive() {
        final String[] items = {
                "① 加入电池白名单（防止服务被休眠）",
                "② 打开自启动权限",
                "③ 最近任务里锁定本应用",
                "④ 无障碍设置里确认服务仍开启"
        };
        new AlertDialog.Builder(this)
                .setTitle("保活设置")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) openBatterySetting();
                        else if (which == 1) openAutoStart();
                        else if (which == 2) showRecentsTip();
                        else openA11ySettings();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void showRecentsTip() {
        new AlertDialog.Builder(this)
                .setTitle("锁定后台")
                .setMessage("打开最近任务，长按本应用的卡片，点右上角的锁图标。锁定后划屏不会把它清掉，"
                        + "无障碍服务也更不容易被系统回收。")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void openAutoStart() {
        String m = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(java.util.Locale.US);
        String[][] table = {
                {"xiaomi", "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"redmi", "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"huawei", "com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"honor", "com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"oppo", "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"realme", "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"vivo", "com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"iqoo", "com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"meizu", "com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"},
                {"oneplus", "com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"},
                {"samsung", "com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"},
        };
        for (String[] row : table) {
            if (!m.contains(row[0])) continue;
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(row[1], row[2]));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Throwable ignored) {}
        }
        Toast.makeText(this, "请到 设置 → 应用管理 → 自启动 里允许本应用", Toast.LENGTH_LONG).show();
    }
}