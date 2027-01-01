package com.jingping.clean;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.net.VpnService;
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

    private static final int REQ_VPN = 1001;
    private static final int REQ_NOTI = 1002;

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

    private final String[] DNS_NAMES = {"阿里 DNS 223.5.5.5", "腾讯 DNS 119.29.29.29",
            "114 DNS 114.114.114.114", "Cloudflare 1.1.1.1"};
    private final String[] DNS_IPS = {"223.5.5.5", "119.29.29.29", "114.114.114.114", "1.1.1.1"};

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        LogBook.add(this, "ui", "打开首页");

        powerBtn = (LinearLayout) findViewById(R.id.powerBtn);
        powerText = (TextView) findViewById(R.id.powerText);
        powerSub = (TextView) findViewById(R.id.powerSub);
        powerIcon = (ImageView) findViewById(R.id.powerIcon);
        tvToday = (TextView) findViewById(R.id.tvToday);
        tvTotal = (TextView) findViewById(R.id.tvTotal);
        tvRate = (TextView) findViewById(R.id.tvRate);
        tvInfo = (TextView) findViewById(R.id.tvInfo);
        tvDns = (TextView) findViewById(R.id.tvDns);
        tvLive = (TextView) findViewById(R.id.tvLive);
        findViewById(R.id.btnTest).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selfTest(); }
        });
        tvLive.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS));
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "请到 设置 - 网络 - 私人 DNS 中关闭", Toast.LENGTH_LONG).show();
                }
            }
        });
        tvBattery = (TextView) findViewById(R.id.tvBattery);
        swAuto = (Switch) findViewById(R.id.swAuto);

        View.OnClickListener toggle = new View.OnClickListener() {
            @Override public void onClick(View v) { onToggle(); }
        };
        findViewById(R.id.powerArea).setOnClickListener(toggle);
        powerBtn.setOnClickListener(toggle);

        findViewById(R.id.btnLog).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, LogActivity.class));
            }
        });
        findViewById(R.id.btnTest).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selfTest(); }
        });

        findViewById(R.id.btnRules).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, RulesActivity.class));
            }
        });
        findViewById(R.id.rowCustom).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, RulesActivity.class));
            }
        });
        findViewById(R.id.rowDns).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseDns(); }
        });
        findViewById(R.id.rowBattery).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openBatterySetting(); }
        });
        findViewById(R.id.rowKeepAlive).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openKeepAlive(); }
        });
        findViewById(R.id.rowFeedback).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, FeedbackActivity.class));
            }
        });
        findViewById(R.id.btnTheme).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                toggleTheme();
                Toast.makeText(MainActivity.this,
                        Prefs.dark(MainActivity.this) ? "已切换为深色" : "已切换为浅色",
                        Toast.LENGTH_SHORT).show();
                recreate();
            }
        });

        swAuto.setChecked(Prefs.autoStart(this));
        swAuto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.setAutoStart(MainActivity.this, checked);
            }
        });

        // 预热规则库，避免第一次点开关时卡顿
        new Thread(new Runnable() {
            @Override public void run() { DomainMatcher.get(MainActivity.this); }
        }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Prefs.wantOn(this) && !AdBlockService.isRunning()) Watchdog.startService(this);
        refresh();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private void chooseDns() {
        new AlertDialog.Builder(this)
                .setTitle("选择上游 DNS")
                .setSingleChoiceItems(DNS_NAMES, Prefs.upstream(this),
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                Prefs.setUpstream(MainActivity.this, which);
                                updateDnsLabel();
                                d.dismiss();
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void updateDnsLabel() {
        int i = Prefs.upstream(this);
        if (i < 0 || i >= DNS_IPS.length) i = 0;
        tvDns.setText(DNS_IPS[i]);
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

    // ---------------------------------------------------------------- 开关

    private void onToggle() {
        LogBook.add(this, "ui", AdBlockService.isRunning() ? "用户点击关闭拦截" : "用户点击开启拦截");
        if (AdBlockService.isRunning()) {
            stopVpn();
            return;
        }
        askNotifyPermission();
        try {
            Intent prep = VpnService.prepare(this);
            if (prep != null) {
                startActivityForResult(prep, REQ_VPN);
            } else {
                startVpn();
            }
        } catch (Throwable t) {
            LogBook.add(this, "ui", "准备 VPN 授权失败: " + t);
            Toast.makeText(this, "系统不支持本地拦截：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void askNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTI);
            }
        }
    }

    private void startVpn() {
        Prefs.setWantOn(this, true);
        Intent i = new Intent(this, AdBlockService.class).setAction(AdBlockService.ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i);
            else startService(i);
        } catch (Throwable t) {
            LogBook.add(this, "ui", "启动服务失败(1): " + t);
            try { startService(i); } catch (Throwable ignored) {
                LogBook.add(this, "ui", "启动服务失败(2): " + ignored);
            }
        }
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                refresh();
                maybeAskBattery();
            }
        }, 900);
    }

    private void stopVpn() {
        LogBook.add(this, "ui", "stopVpn");
        Prefs.setWantOn(this, false);
        Watchdog.cancel(this);
        Intent i = new Intent(this, AdBlockService.class).setAction(AdBlockService.ACTION_STOP);
        try { startService(i); } catch (Throwable ignored) {}
        Prefs.setOn(this, false);
        handler.postDelayed(new Runnable() {
            @Override public void run() { refresh(); }
        }, 300);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VPN) {
            LogBook.add(this, "ui", "VPN 授权结果: " + (res == RESULT_OK ? "同意" : "拒绝"));
            if (res == RESULT_OK) startVpn();
            else Toast.makeText(this, "需要授权本地过滤才能拦截广告", Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- 刷新

    /** 一键自检：规则库、本地判定、真实解析、会话计数，四条线一起看 */
    private void selfTest() {
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("自检结果")
                .setMessage("检测中…")
                .setPositiveButton("关闭", null)
                .create();
        dlg.show();

        new Thread(new Runnable() {
            @Override public void run() {
                final StringBuilder sb = new StringBuilder();
                DomainMatcher dm = DomainMatcher.peek();
                int n = (dm == null) ? -1 : dm.size();
                sb.append("规则库：").append(n < 0 ? "未加载" : (fmt(n) + " 条")).append("\n");
                if (n >= 0 && n < 1000) sb.append("⚠ 规则库几乎为空，加载可能失败\n");
                if (dm != null) {
                    sb.append("本地判定 ad.doubleclick.net：")
                            .append(dm.isBlocked("ad.doubleclick.net") ? "命中拦截" : "未命中").append("\n");
                }
                sb.append("本次会话：收到 ").append(AdBlockService.recvCount())
                        .append(" 条，拦截 ").append(AdBlockService.sessionBlockedCount()).append(" 条\n");

                String res;
                try {
                    java.net.InetAddress[] arr = java.net.InetAddress.getAllByName("ad.doubleclick.net");
                    res = (arr.length > 0) ? arr[0].getHostAddress() : "空结果";
                } catch (Throwable t) {
                    res = "解析失败";
                }
                sb.append("系统解析 ad.doubleclick.net：").append(res).append("\n\n");

                boolean ok = res.startsWith("0.0.0.0") || res.startsWith("127.")
                        || res.equals("解析失败") || res.equals("空结果");
                sb.append(ok ? "判定：拦截通道正常，域名确实被掐断了"
                             : "判定：通道没生效，解析还拿得到真实 IP");
                LogBook.add(MainActivity.this, "selftest", (ok ? "OK" : "FAIL")
                        + " 规则库=" + n + " 会话收包=" + AdBlockService.recvCount()
                        + " 会话拦截=" + AdBlockService.sessionBlockedCount()
                        + " 解析=" + res + " 私人DNS=" + privateDnsOn());
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        try { dlg.setMessage(sb.toString()); } catch (Throwable ignored) {}
                    }
                });
            }
        }, "jp-selftest").start();
    }

    private String lastLive = "";

    /** 私人 DNS（DoT）开启时，系统会绕开本机 53 端口的拦截 */
    private boolean privateDnsOn() {
        try {
            String m = android.provider.Settings.Global.getString(getContentResolver(), "private_dns_mode");
            return "hostname".equals(m);
        } catch (Throwable t) {
            return false;
        }
    }

    private void refreshLive() {
        String t;
        if (privateDnsOn()) {
            t = "\u26a0 私人 DNS 已开启，会绕过拦截 · 点这里去关闭";
        } else if (!AdBlockService.isRunning()) {
            t = "拦截未开启，点上面的大圆开启";
        } else {
            long at = AdBlockService.lastQueryAt();
            if (at == 0) {
                t = "还没收到 DNS 请求 · 随便打开一个 App 试试";
            } else {
                long sec = (System.currentTimeMillis() - at) / 1000;
                if (sec < 0) sec = 0;
                String ago = sec < 60 ? (sec + " 秒前") : ((sec / 60) + " 分钟前");
                t = "最近请求：" + AdBlockService.lastQueryName()
                        + (AdBlockService.lastBlocked() ? "（已拦截）" : "（放行）")
                        + " · " + ago;
            }
        }
        if (!t.equals(lastLive)) {
            lastLive = t;
            if (tvLive != null) tvLive.setText(t);
        }
    }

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
        boolean on = AdBlockService.isRunning();
        boolean bat = batteryCached();
        DomainMatcher dm = DomainMatcher.peek();
        int size = (dm == null) ? -1 : dm.size();
        long today = Prefs.todayBlocked(this);
        long total = Prefs.totalBlocked(this);
        long queries = Prefs.totalQueries(this);

        // 值没变就整帧跳过，避免每秒重设背景/文字触发重绘
        String sig = on + "|" + bat + "|" + size + "|" + today + "|" + total + "|" + queries;
        if (sig.equals(lastSig)) return;
        lastSig = sig;

        palette = Palette.of(this);

        powerBtn.setBackgroundResource(on ? R.drawable.bg_power_on : R.drawable.bg_power_off);
        powerIcon.setAlpha(on ? 1f : 0.5f);
        try { powerIcon.setColorFilter(palette.accent); } catch (Throwable ignored) {}
        powerText.setText(on ? R.string.power_on : R.string.power_off);
        powerText.setTextColor(on ? palette.accent : palette.muted);
        powerSub.setText(on ? "过滤中 · 点击关闭" : "点击开启");
        powerSub.setTextColor(palette.subtle);

        tvToday.setText(fmt(today));
        tvTotal.setText(fmt(total));
        if (queries > 0) {
            tvRate.setText(rateFmt.format(total * 100.0 / queries) + "%");
        } else {
            tvRate.setText("—");
        }

        updateDnsLabel();

        tvBattery.setText(bat ? "已加入" : "去设置");
        tvBattery.setTextColor(bat ? palette.accent : palette.muted);

        String ruleTxt = (size < 0) ? "规则库加载中…" : ("规则库 " + fmt(size) + " 条");
        String state = on ? "运行中" : "待机";
        tvInfo.setText(ruleTxt + " · " + state + " · 纯本地过滤，0 流量消耗");
    }

    // ---------------------------------------------------------------- 保活设置

    private void maybeAskBattery() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        if (batteryIgnored()) return;
        if (getSharedPreferences("jingping", Context.MODE_PRIVATE)
                .getBoolean("askedBat", false)) return;
        getSharedPreferences("jingping", Context.MODE_PRIVATE)
                .edit().putBoolean("askedBat", true).apply();
        new AlertDialog.Builder(this)
                .setTitle("建议开启电池白名单")
                .setMessage("不加白名单，系统休眠后可能把拦截服务清掉，广告又会回来。")
                .setPositiveButton("去设置", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { openBatterySetting(); }
                })
                .setNegativeButton("以后再说", null)
                .show();
    }

    private void openKeepAlive() {
        final String[] items = {
                "① 加入电池白名单（最关键）",
                "② 打开自启动权限",
                "③ 最近任务里锁定本应用"
        };
        new AlertDialog.Builder(this)
                .setTitle("保活设置")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) openBatterySetting();
                        else if (which == 1) openAutoStart();
                        else showRecentsTip();
                    }
                })
                .setNegativeButton("关闭", null)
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
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
            Toast.makeText(this, "在该页面找到「自启动 / 后台运行」并允许", Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "请到系统设置 → 应用管理 → 本应用，开启自启动权限", Toast.LENGTH_LONG).show();
        }
    }

    private void showRecentsTip() {
        new AlertDialog.Builder(this)
                .setTitle("锁定后台")
                .setMessage("打开最近任务（多任务键），找到本应用卡片，长按或下拉，选择「锁定 / 加锁」。\n\n"
                        + "锁定后，清理后台时系统不会清掉它。各品牌位置略有不同，小米在卡片右上角，"
                        + "OPPO / vivo 在卡片下拉菜单里。")
                .setPositiveButton("知道了", null)
                .show();
    }

    private String fmt(long v) {
        return String.format(java.util.Locale.CHINA, "%,d", v);
    }
}