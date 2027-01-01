package com.jingping.a11y;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Locale;

/**
 * 广告点击服务（v3，规则扩充版）。
 *
 * 判定分四路，任意一路命中就点：
 *  1. 文字是「跳过 / 跳过广告 / 关闭广告 / Skip」这类明确指令
 *  2. 无障碍描述里写明「跳过 / 关闭广告 / close ad」
 *  3. 控件 id 里带 skip / close / ad_close 这类命名（绝大多数广告 SDK 都这么命名）
 *  4. 屏幕上有「广告」字样，且找到右上角的 × 或「关闭」
 *
 * 仍然不碰：输入法、桌面、设置、android 本体。
 */
public class AdA11yService extends AccessibilityService {

    private static volatile boolean sConnected = false;
    public static boolean isConnected() { return sConnected; }

    static volatile long sLastAt = 0;
    static volatile String sLastApp = "";
    static volatile String sLastHit = "";
    public static int ruleCount() { return SKIP_WORDS.length + ID_WORDS.length; }
    public static long lastAt() { return sLastAt; }
    public static String lastApp() { return sLastApp; }
    public static String lastHit() { return sLastHit; }

    /** 明确的跳过类文案 */
    private static final String[] SKIP_WORDS = {
            "跳过", "跳過", "跳过广告", "跳过此广告", "点击跳过", "直接跳过",
            "关闭广告", "关闭此广告", "关闭推广", "跳过推广",
            "skip", "skip ad", "skip ads", "close ad", "close ads",
            "不感兴趣", "屏蔽此广告", "对此广告不感兴趣"
    };

    /** 控件 id 关键词：广告 SDK 的习惯命名 */
    private static final String[] ID_WORDS = {
            "skip", "adskip", "ad_skip", "splash_skip", "tt_splash_skip",
            "ad_close", "adclose", "close_ad", "closead", "iv_close", "img_close",
            "btn_close", "ad_close_btn", "splash_close", "gdt_skip", "ksad_skip",
            "ad_skip_view", "skip_view", "adskipview"
    };

    /** 关闭符号 */
    private static final String[] CLOSE_MARKS = {"×", "✕", "x", "X", "╳", "✖", "❌"};

    private static final String[] DENY_EXACT = {"android", "com.android.settings"};

    private HashSet<String> imeCache;
    private long imeCacheAt = 0;
    private String homePkg;

    private long lastScanAt = 0;
    private long lastClickAt = 0;
    private String lastClickKey = "";
    private long lastClickKeyAt = 0;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        sConnected = true;
        LogBook.add(this, "a11y", "service connected");
        try {
            Prefs.setWantOn(this, true);
            GuardService.start(this);
        } catch (Throwable ignored) {}
    }

    @Override public boolean onUnbind(Intent intent) {
        sConnected = false;
        LogBook.add(this, "a11y", "unbind");
        Prefs.setWantOn(this, false);
        GuardService.stop(this);
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        sConnected = false;
        LogBook.add(this, "a11y", "destroy");
        Prefs.setWantOn(this, false);
        GuardService.stop(this);
        super.onDestroy();
    }

    @Override public void onInterrupt() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        try {
            CharSequence cp = event.getPackageName();
            if (cp == null) return;
            String pkg = cp.toString();

            if (pkg.equals(getPackageName())) return;
            if (!Prefs.autoStart(this)) return;
            if (denied(pkg)) return;
            if (Prefs.userAllow(this).contains(pkg)) return;

            long now = System.currentTimeMillis();
            if (now - lastScanAt < 180) return;
            lastScanAt = now;

            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;

            scan(root, pkg, now);
        } catch (Throwable ignored) {}
    }

    private void scan(AccessibilityNodeInfo root, String pkg, long now) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenH = dm.heightPixels, screenW = dm.widthPixels;

        ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
        q.add(root);

        AccessibilityNodeInfo best = null;
        String bestHit = null;
        AccessibilityNodeInfo closeNode = null;
        boolean adMark = false;
        int visited = 0;

        while (!q.isEmpty() && visited < 800) {
            AccessibilityNodeInfo n = q.poll();
            visited++;
            if (n == null) continue;

            String text = str(n.getText());
            String desc = str(n.getContentDescription());
            String vid = str(n.getViewIdResourceName());
            String all = (text + " " + desc).trim();

            if (all.contains("广告") || all.toLowerCase().contains("advert")
                    || all.contains("推广") || all.contains("赞助")) adMark = true;

            if (best == null) {
                String hit = matchRule(text, desc, vid);
                if (hit != null) {
                    best = n;
                    bestHit = hit;
                }
            }

            if (closeNode == null && isCloseMark(text, desc, vid)) {
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                boolean topRight = r.top < screenH * 0.30 && r.left > screenW * 0.40;
                if (topRight) closeNode = n;
            }

            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo c = n.getChild(i);
                if (c != null) q.add(c);
            }
        }

        if (best != null) {
            doClick(best, pkg, bestHit, now);
            return;
        }
        if (closeNode != null && adMark) {
            doClick(closeNode, pkg, "×", now);
        }
    }

    /** 四路匹配：文字、描述、控件 id、用户自定义关键词 */
    private String matchRule(String text, String desc, String vid) {
        String t = text == null ? "" : text.trim();
        String d = desc == null ? "" : desc.trim();
        String v = vid == null ? "" : vid.toLowerCase(Locale.US);
        String tl = t.toLowerCase(Locale.US);
        String dl = d.toLowerCase(Locale.US);

        // 1. 用户自定义，优先
        for (String kw : Prefs.userBlock(this)) {
            if (kw.length() == 0) continue;
            String k = kw.toLowerCase(Locale.US);
            if (tl.contains(k) || dl.contains(k) || v.contains(k)) return kw;
        }

        // 2. 文字 / 描述里的明确指令
        if (t.length() <= 16) {
            for (String w : SKIP_WORDS) {
                if (tl.contains(w.toLowerCase(Locale.US))) return w;
            }
        }
        if (d.length() <= 20) {
            for (String w : SKIP_WORDS) {
                if (dl.contains(w.toLowerCase(Locale.US))) return w;
            }
        }

        // 3. 控件 id 命名
        if (v.length() > 0) {
            for (String w : ID_WORDS) {
                if (v.contains(w)) return "id:" + w;
            }
        }
        return null;
    }

    private boolean isCloseMark(String text, String desc, String vid) {
        String t = text == null ? "" : text.trim();
        String d = desc == null ? "" : desc.trim();
        String v = vid == null ? "" : vid.toLowerCase(Locale.US);

        for (String m : CLOSE_MARKS) if (t.equals(m)) return true;
        if (t.length() <= 2 && (t.contains("×") || t.contains("✕"))) return true;
        if (t.equals("关闭") || d.equals("关闭")) return true;
        if (d.contains("关闭广告") || d.toLowerCase(Locale.US).contains("close ad")) return true;
        if (v.length() > 0 && (v.contains("close") || v.contains("cancel"))) return true;
        return false;
    }

    private void doClick(AccessibilityNodeInfo node, String pkg, String hit, long now) {
        String key = pkg + "|" + hit + "|" + node.getViewIdResourceName();
        if (key.equals(lastClickKey) && now - lastClickKeyAt < 2000) return;
        if (now - lastClickAt < 400) return;

        AccessibilityNodeInfo clickable = node;
        int up = 0;
        while (clickable != null && !clickable.isClickable() && up < 4) {
            clickable = clickable.getParent();
            up++;
        }
        if (clickable == null) return;

        boolean ok = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        lastClickAt = now;
        lastClickKey = key;
        lastClickKeyAt = now;

        sLastAt = now;
        sLastApp = label(pkg);
        sLastHit = hit;

        Prefs.flushStats(this, 1, ok ? 1 : 0, ok ? 1 : 0);
        BlockLog.record(sLastApp, ok);
    }

    // ---------------------------------------------------------------- 保护名单

    private boolean denied(String pkg) {
        for (String d : DENY_EXACT) if (pkg.equals(d)) return true;
        if (pkg.equals(homePkg())) return true;
        return isIme(pkg);
    }

    private boolean isIme(String pkg) {
        long now = System.currentTimeMillis();
        if (imeCache == null || now - imeCacheAt > 60000) {
            HashSet<String> set = new HashSet<String>();
            try {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    for (InputMethodInfo i : imm.getEnabledInputMethodList()) {
                        set.add(i.getPackageName());
                    }
                }
            } catch (Throwable ignored) {}
            imeCache = set;
            imeCacheAt = now;
        }
        return imeCache.contains(pkg);
    }

    private String homePkg() {
        if (homePkg == null) {
            try {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_HOME);
                ResolveInfo ri = getPackageManager().resolveActivity(i, 0);
                homePkg = (ri == null || ri.activityInfo == null) ? "" : ri.activityInfo.packageName;
            } catch (Throwable t) {
                homePkg = "";
            }
        }
        return homePkg;
    }

    private String label(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Throwable t) {
            return pkg;
        }
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString();
    }
}